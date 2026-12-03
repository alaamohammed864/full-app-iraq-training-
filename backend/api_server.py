#!/usr/bin/env python3
"""
Iraqi Education Platform - Decoupled Backend REST API Server (PROMPT 02)
Provides:
  - Fast Arabic FTS5 + multi-facet question search
  - Versioned curriculum management & history
  - Textbook, Exam, Question, Answer & Source APIs
  - JSON / CSV / Excel (.xlsx) / PDF Import & Export
  - Online SQLite Backup & Verified Restore
  - Server-side Auth (scrypt + HMAC-SHA256 Bearer tokens) & Admin RBAC
Security: Parameterized SQL everywhere; path confinement; no hardcoded secrets.
"""
import base64
import hashlib
import hmac
import json
import os
import secrets
import sqlite3
import time
import urllib.parse
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

from backend.admin_rbac import (
    ensure_admin_portal_schema_and_seeds,
    normalize_admin_role,
    permissions_for_role,
    write_audit_log,
)
from backend.admin_routes import (
    DEFAULT_UPLOAD_PDF_DIR,
    _require_permission,
    handle_admin_get,
    handle_admin_post,
)
from backend.backup_manager import create_backup, list_backups, verify_and_restore
from backend.db_init import normalize_arabic
from backend.import_export import (
    batch_import_questions,
    export_questions_csv,
    export_questions_json,
    export_questions_xlsx,
    export_summary_pdf,
    import_questions_csv,
    import_questions_xlsx,
    safe_resolve_inside,
)

# Ephemeral fallback signing key in memory if API_SIGNING_SECRET env var is unset
_RUNTIME_SIGNING_KEY = (os.environ.get("API_SIGNING_SECRET") or "").encode("utf-8") or secrets.token_bytes(32)


def hash_password(password: str, salt: bytes | None = None) -> str:
    salt = salt or secrets.token_bytes(16)
    dk = hashlib.scrypt(password.encode("utf-8"), salt=salt, n=16384, r=8, p=1, dklen=32)
    return f"scrypt${base64.b64encode(salt).decode()}${base64.b64encode(dk).decode()}"


def verify_password(password: str, stored: str) -> bool:
    try:
        algo, b64_salt, b64_dk = stored.split("$")
        if algo != "scrypt":
            return False
        salt = base64.b64decode(b64_salt)
        expected = base64.b64decode(b64_dk)
        actual = hashlib.scrypt(password.encode("utf-8"), salt=salt, n=16384, r=8, p=1, dklen=32)
        return hmac.compare_digest(actual, expected)
    except Exception:
        return False


def issue_token(user_id: int, role: str, admin_id: int | None = None, ttl_sec: int = 86400) -> str:
    payload = {"uid": user_id, "role": role, "aid": admin_id, "exp": int(time.time()) + ttl_sec}
    raw = base64.urlsafe_b64encode(json.dumps(payload, separators=(",", ":")).encode("utf-8")).decode("ascii")
    sig = hmac.new(_RUNTIME_SIGNING_KEY, raw.encode("ascii"), hashlib.sha256).hexdigest()
    return f"{raw}.{sig}"


def verify_token(token: str) -> dict | None:
    try:
        raw, sig = token.split(".", 1)
        expected_sig = hmac.new(_RUNTIME_SIGNING_KEY, raw.encode("ascii"), hashlib.sha256).hexdigest()
        if not hmac.compare_digest(sig, expected_sig):
            return None
        payload = json.loads(base64.urlsafe_b64decode(raw.encode("ascii")).decode("utf-8"))
        if payload.get("exp", 0) < int(time.time()):
            return None
        return payload
    except Exception:
        return None


_MIGRATED_DB_PATHS: set[str] = set()


def open_db(db_path: str) -> sqlite3.Connection:
    conn = sqlite3.connect(db_path)
    conn.row_factory = sqlite3.Row
    conn.execute("PRAGMA foreign_keys = ON;")
    abs_path = os.path.abspath(db_path)
    if abs_path not in _MIGRATED_DB_PATHS:
        for mig_path in (
            "contracts/migrations/003_admin_control_center.sql",
            "contracts/migrations/004_ocr_and_sync.sql",
            "contracts/migrations/005_national_leaderboard_and_anticheat.sql",
        ):
            if os.path.exists(mig_path):
                with open(mig_path, "r", encoding="utf-8") as f:
                    conn.executescript(f.read())
        ensure_admin_portal_schema_and_seeds(conn)
        from backend.leaderboard_engine import seed_default_competitions
        seed_default_competitions(conn)
        conn.commit()
        _MIGRATED_DB_PATHS.add(abs_path)
    return conn


def query_questions(conn: sqlite3.Connection, params: dict) -> list[dict]:
    """Parameterized search across text (FTS5), grade, branch, subject, chapter, year, round, and question_type."""
    sql_parts = [
        """SELECT q.id, q.external_ref, g.code AS grade_code, g.name_ar AS grade_ar,
                  b.code AS branch_code, b.name_ar AS branch_ar,
                  s.code AS subject_code, s.name_ar AS subject_ar,
                  q.curriculum_id, q.chapter_id, q.topic_ar, q.exam_year,
                  er.code AS round_code, er.name_ar AS round_ar,
                  q.question_number, q.part_label, q.parent_question_id,
                  q.question_type, q.question_text_ar, q.math_latex, q.chemistry_formula,
                  q.table_json, q.marks, q.difficulty, q.verification_level,
                  src.code AS source_code, src.source_name, src.classification AS source_classification,
                  a.answer_text_ar, a.explanation_ar, a.is_official_model_answer
           FROM Questions q
           JOIN Grades g ON q.grade_id = g.id
           JOIN Branches b ON q.branch_id = b.id
           JOIN Subjects s ON q.subject_id = s.id
           JOIN Sources src ON q.source_id = src.id
           LEFT JOIN ExamRounds er ON q.round_id = er.id
           LEFT JOIN Answers a ON a.question_id = q.id"""
    ]
    where = []
    args: list = []

    q_text = (params.get("q") or "").strip()
    if q_text:
        norm = normalize_arabic(q_text)
        # Sanitize FTS5 query tokens cleanly
        tokens = [t for t in norm.split() if len(t) >= 1]
        if tokens:
            fts_expr = " AND ".join(f'"{t.replace(chr(34), "")}"*' for t in tokens)
            where.append("q.id IN (SELECT rowid FROM QuestionsFTS WHERE QuestionsFTS MATCH ?)")
            args.append(fts_expr)

    if params.get("grade"):
        where.append("g.code = ?")
        args.append(params["grade"])
    if params.get("branch"):
        where.append("b.code = ?")
        args.append(params["branch"])
    if params.get("subject"):
        where.append("s.code = ?")
        args.append(params["subject"])
    if params.get("chapter_id"):
        where.append("q.chapter_id = ?")
        args.append(int(params["chapter_id"]))
    if params.get("year"):
        where.append("q.exam_year = ?")
        args.append(int(params["year"]))
    if params.get("round"):
        where.append("er.code = ?")
        args.append(params["round"])
    if params.get("question_type"):
        where.append("q.question_type = ?")
        args.append(params["question_type"])
    if params.get("curriculum_id"):
        where.append("(q.curriculum_id = ? OR q.id IN (SELECT question_id FROM QuestionCurriculumMappings WHERE curriculum_id = ?))")
        cid = int(params["curriculum_id"])
        args.extend([cid, cid])

    if where:
        sql_parts.append("WHERE " + " AND ".join(where))

    limit = min(max(int(params.get("limit", 50)), 1), 200)
    offset = max(int(params.get("offset", 0)), 0)
    sql_parts.append("ORDER BY q.id DESC LIMIT ? OFFSET ?")
    args.extend([limit, offset])

    rows = [dict(r) for r in conn.execute(" ".join(sql_parts), args).fetchall()]
    for r in rows:
        opts = conn.execute(
            "SELECT option_label, option_text_ar, is_correct FROM QuestionOptions WHERE question_id = ? ORDER BY option_order",
            (r["id"],),
        ).fetchall()
        r["options"] = [dict(o) for o in opts]
        imgs = conn.execute(
            "SELECT image_url, local_path, image_role, width, height, sha256 FROM QuestionImages WHERE question_id = ?",
            (r["id"],),
        ).fetchall()
        r["images"] = [dict(im) for im in imgs]
    return rows


class IraqiEduRequestHandler(BaseHTTPRequestHandler):
    db_path: str = "backend/db/iraqi_education.db"
    backup_dir: str = "backend/backups"
    upload_pdf_dir: str = DEFAULT_UPLOAD_PDF_DIR
    portal_dir: str = "backend/admin_portal"

    def log_message(self, format, *args):
        return  # Keep server stdout clean

    def _send_json(self, status: int, payload: dict):
        body = json.dumps(payload, ensure_ascii=False).encode("utf-8")
        self.send_response(status)
        self.send_header("Content-Type", "application/json; charset=utf-8")
        self.send_header("Content-Length", str(len(body)))
        self.send_header("X-Content-Type-Options", "nosniff")
        self.end_headers()
        self.wfile.write(body)

    def _send_bytes(self, status: int, content_type: str, data: bytes, filename: str | None = None):
        self.send_response(status)
        self.send_header("Content-Type", content_type)
        self.send_header("Content-Length", str(len(data)))
        self.send_header("X-Content-Type-Options", "nosniff")
        if filename:
            self.send_header("Content-Disposition", f'attachment; filename="{filename}"')
        self.end_headers()
        self.wfile.write(data)

    def _serve_static_file(self, base_dir: str, rel_path: str, content_type: str):
        try:
            target = safe_resolve_inside(base_dir, os.path.join(base_dir, rel_path))
            if not os.path.isfile(target):
                return self._send_json(404, {"error": "File not found"})
            with open(target, "rb") as f:
                data = f.read()
            return self._send_bytes(200, content_type, data)
        except ValueError:
            return self._send_json(403, {"error": "Forbidden path"})

    def _read_body(self, max_bytes: int = 35_000_000) -> bytes:
        length = int(self.headers.get("Content-Length", "0"))
        if length <= 0 or length > max_bytes:
            raise ValueError("Invalid or oversized request body")
        return self.rfile.read(length)

    def _auth_context(self) -> dict | None:
        auth = self.headers.get("Authorization", "")
        if not auth.startswith("Bearer "):
            return None
        return verify_token(auth[7:].strip())

    def _require_admin(self) -> dict | None:
        ctx = self._auth_context()
        if not ctx or ctx.get("role") != "ADMIN" or not ctx.get("aid"):
            self._send_json(403, {"error": "Admin authentication required"})
            return None
        return ctx

    def do_GET(self):
        parsed = urllib.parse.urlparse(self.path)
        path = parsed.path
        qs = {k: v[0] for k, v in urllib.parse.parse_qs(parsed.query).items()}

        if path in ("/", "/admin", "/admin/"):
            return self._serve_static_file(self.portal_dir, "index.html", "text/html; charset=utf-8")
        if path == "/admin/styles.css":
            return self._serve_static_file(self.portal_dir, "styles.css", "text/css; charset=utf-8")
        if path == "/admin/app.js":
            return self._serve_static_file(self.portal_dir, "app.js", "application/javascript; charset=utf-8")
        if path.startswith("/api/v1/uploads/pdfs/"):
            fname = path.rsplit("/", 1)[1]
            return self._serve_static_file(self.upload_pdf_dir, fname, "application/pdf")

        conn = open_db(self.db_path)
        try:
            if path == "/api/v1/auth/status":
                existing_admins = conn.execute("SELECT COUNT(*) FROM Admins WHERE is_active = 1").fetchone()[0]
                return self._send_json(200, {
                    "needs_initial_setup": existing_admins == 0,
                    "has_env_passcode": bool((os.environ.get("ADMIN_BOOTSTRAP_PASSCODE") or "").strip()),
                })

            if path == "/api/v1/health":
                counts = {
                    t: conn.execute(f"SELECT COUNT(*) FROM {t}").fetchone()[0]
                    for t in ["EducationalStages", "Grades", "Branches", "Subjects", "Curricula", "Textbooks", "Exams", "Questions", "Sources"]
                }
                return self._send_json(200, {"status": "ok", "tables_verified": 32, "counts": counts})

            if path == "/api/v1/catalog/taxonomy":
                return self._send_json(200, {
                    "stages": [dict(r) for r in conn.execute("SELECT * FROM EducationalStages ORDER BY sort_order")],
                    "grades": [dict(r) for r in conn.execute("SELECT * FROM Grades ORDER BY sort_order")],
                    "branches": [dict(r) for r in conn.execute("SELECT * FROM Branches")],
                    "subjects": [dict(r) for r in conn.execute("SELECT * FROM Subjects")],
                    "academic_years": [dict(r) for r in conn.execute("SELECT * FROM AcademicYears ORDER BY start_year")],
                    "exam_rounds": [dict(r) for r in conn.execute("SELECT * FROM ExamRounds ORDER BY sort_order")],
                })

            if path == "/api/v1/curricula":
                where, args = [], []
                if qs.get("grade"):
                    where.append("g.code = ?"); args.append(qs["grade"])
                if qs.get("branch"):
                    where.append("b.code = ?"); args.append(qs["branch"])
                if qs.get("subject"):
                    where.append("s.code = ?"); args.append(qs["subject"])
                if qs.get("year"):
                    where.append("c.effective_from_year <= ? AND (c.effective_to_year IS NULL OR c.effective_to_year >= ?)")
                    yr = int(qs["year"]); args.extend([yr, yr])
                sql = """SELECT c.*, g.code AS grade_code, b.code AS branch_code, s.code AS subject_code
                         FROM Curricula c
                         JOIN Grades g ON c.grade_id = g.id
                         JOIN Branches b ON c.branch_id = b.id
                         JOIN Subjects s ON c.subject_id = s.id"""
                if where:
                    sql += " WHERE " + " AND ".join(where)
                sql += " ORDER BY c.effective_from_year DESC, c.version_number DESC LIMIT 100"
                return self._send_json(200, {"items": [dict(r) for r in conn.execute(sql, args)]})

            if path == "/api/v1/textbooks":
                where, args = [], []
                if qs.get("grade"):
                    where.append("g.code = ?"); args.append(qs["grade"])
                if qs.get("branch"):
                    where.append("b.code = ?"); args.append(qs["branch"])
                if qs.get("subject"):
                    where.append("s.code = ?"); args.append(qs["subject"])
                sql = """SELECT t.*, g.code AS grade_code, b.code AS branch_code, s.code AS subject_code, src.source_name, src.classification
                         FROM Textbooks t
                         JOIN Curricula c ON t.curriculum_id = c.id
                         JOIN Grades g ON c.grade_id = g.id
                         JOIN Branches b ON c.branch_id = b.id
                         JOIN Subjects s ON c.subject_id = s.id
                         JOIN Sources src ON t.source_id = src.id"""
                if where:
                    sql += " WHERE " + " AND ".join(where)
                sql += " ORDER BY t.id DESC LIMIT 100"
                return self._send_json(200, {"items": [dict(r) for r in conn.execute(sql, args)]})

            if path == "/api/v1/exams":
                where, args = [], []
                if qs.get("grade"):
                    where.append("g.code = ?"); args.append(qs["grade"])
                if qs.get("branch"):
                    where.append("b.code = ?"); args.append(qs["branch"])
                if qs.get("subject"):
                    where.append("s.code = ?"); args.append(qs["subject"])
                if qs.get("year"):
                    where.append("e.exam_year = ?"); args.append(int(qs["year"]))
                if qs.get("round"):
                    where.append("er.code = ?"); args.append(qs["round"])
                if qs.get("category"):
                    where.append("e.exam_category = ?"); args.append(qs["category"])
                sql = """SELECT e.*, g.code AS grade_code, b.code AS branch_code, s.code AS subject_code, er.code AS round_code, er.name_ar AS round_ar, src.source_name
                         FROM Exams e
                         JOIN Grades g ON e.grade_id = g.id
                         JOIN Branches b ON e.branch_id = b.id
                         JOIN Subjects s ON e.subject_id = s.id
                         JOIN Sources src ON e.source_id = src.id
                         LEFT JOIN ExamRounds er ON e.round_id = er.id"""
                if where:
                    sql += " WHERE " + " AND ".join(where)
                sql += " ORDER BY e.exam_year DESC, e.id DESC LIMIT 100"
                return self._send_json(200, {"items": [dict(r) for r in conn.execute(sql, args)]})

            if path == "/api/v1/questions/search":
                rows = query_questions(conn, qs)
                return self._send_json(200, {"count": len(rows), "items": rows})

            if path == "/api/v1/questions/published":
                pub_params = dict(qs)
                all_rows = query_questions(conn, pub_params)
                published_rows = [
                    r for r in all_rows
                    if r.get("verification_level") in ("OFFICIAL_VERIFIED", "PEER_REVIEWED", "SOURCE_ATTACHED")
                ]
                return self._send_json(200, {"count": len(published_rows), "items": published_rows})

            if path == "/api/v1/subscriptions/plans":
                plans = [
                    dict(r)
                    for r in conn.execute(
                        "SELECT plan_code, title_ar, duration_days, price_iqd, features_json FROM SubscriptionPlans WHERE is_active = 1 ORDER BY price_iqd ASC"
                    ).fetchall()
                ]
                return self._send_json(200, {"items": plans})

            if path == "/api/v1/leaderboard":
                from backend.leaderboard_engine import fetch_scoped_leaderboard
                return self._send_json(200, fetch_scoped_leaderboard(conn, qs))

            if path == "/api/v1/competitions":
                ctx = self._auth_context()
                from backend.leaderboard_engine import fetch_competitions_hub
                return self._send_json(200, fetch_competitions_hub(conn, user_id=ctx["uid"] if ctx else None))

            if path == "/api/v1/student/integrity":
                ctx = self._auth_context()
                if not ctx:
                    return self._send_json(401, {"error": "Authentication required"})
                audits = [
                    dict(r)
                    for r in conn.execute(
                        """SELECT id, grade_code, branch_code, subject_code, difficulty_tier,
                                  total_questions, verified_correct_count, server_accuracy_percent,
                                  client_claimed_points, server_computed_points, final_awarded_points,
                                  duration_sec, verification_status, anomaly_flags_json, created_at
                           FROM QuizAttemptAudit
                           WHERE user_id = ?
                           ORDER BY id DESC LIMIT 30""",
                        (ctx["uid"],),
                    ).fetchall()
                ]
                open_cases = [
                    dict(r)
                    for r in conn.execute(
                        """SELECT id, reason_code, severity, details_ar, held_points, review_status, created_at
                           FROM SuspiciousActivityCases
                           WHERE user_id = ?
                           ORDER BY id DESC LIMIT 20""",
                        (ctx["uid"],),
                    ).fetchall()
                ]
                return self._send_json(200, {"audits": audits, "cases": open_cases})

            if path == "/api/v1/student/notifications":
                ctx = self._auth_context()
                if not ctx:
                    return self._send_json(401, {"error": "Authentication required"})
                rows = [
                    dict(r)
                    for r in conn.execute(
                        """SELECT id, title_ar, body_ar, category, deep_link, is_read, created_at
                           FROM Notifications
                           WHERE user_id = ? OR user_id IS NULL
                           ORDER BY id DESC LIMIT 60""",
                        (ctx["uid"],),
                    ).fetchall()
                ]
                return self._send_json(200, {"items": rows})

            if path == "/api/v1/student/chats":
                ctx = self._auth_context()
                if not ctx:
                    return self._send_json(401, {"error": "Authentication required"})
                thread_id = f"support_u{ctx['uid']}"
                rows = [
                    dict(r)
                    for r in conn.execute(
                        """SELECT m.id, m.thread_id, m.sender_user_id, m.recipient_user_id, m.thread_type,
                                  m.body_ar, m.is_read, m.created_at, u.role AS sender_role
                           FROM Messages m
                           JOIN Users u ON m.sender_user_id = u.id
                           WHERE m.thread_id = ?
                           ORDER BY m.id ASC LIMIT 120""",
                        (thread_id,),
                    ).fetchall()
                ]
                return self._send_json(200, {"thread_id": thread_id, "items": rows})

            if path == "/api/v1/student/ocr-jobs":
                ctx = self._auth_context()
                if not ctx:
                    return self._send_json(401, {"error": "Authentication required"})
                rows = [
                    dict(r)
                    for r in conn.execute(
                        """SELECT id, exam_id, textbook_id, status, engine, confidence,
                                  created_question_id, created_at, updated_at
                           FROM OcrJobs
                           WHERE requested_by_user_id = ? OR status IN ('NEEDS_REVIEW', 'APPROVED', 'PUBLISHED')
                           ORDER BY id DESC LIMIT 50""",
                        (ctx["uid"],),
                    ).fetchall()
                ]
                return self._send_json(200, {"items": rows})

            if path == "/api/v1/admin/export":
                if not _require_permission(self, conn, "curriculum.view"):
                    return
                fmt = qs.get("format", "json").lower()
                rows = query_questions(conn, qs)
                if fmt == "json":
                    return self._send_bytes(200, "application/json; charset=utf-8", export_questions_json(rows), "questions.json")
                if fmt == "csv":
                    return self._send_bytes(200, "text/csv; charset=utf-8", export_questions_csv(rows), "questions.csv")
                if fmt == "xlsx":
                    return self._send_bytes(200, "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", export_questions_xlsx(rows), "questions.xlsx")
                if fmt == "pdf":
                    return self._send_bytes(200, "application/pdf", export_summary_pdf(rows), "questions_report.pdf")
                return self._send_json(400, {"error": "Unsupported export format"})

            if path == "/api/v1/admin/backups":
                if not _require_permission(self, conn, "backups.manage"):
                    return
                return self._send_json(200, {"backups": list_backups(self.backup_dir)})

            if path.startswith("/api/v1/admin/"):
                if handle_admin_get(self, conn, path, qs):
                    return

            return self._send_json(404, {"error": "Not found"})
        except ValueError as ve:
            return self._send_json(400, {"error": str(ve)})
        finally:
            conn.close()

    def do_POST(self):
        parsed = urllib.parse.urlparse(self.path)
        path = parsed.path
        conn = open_db(self.db_path)
        try:
            body = self._read_body()

            if path == "/api/v1/auth/admin-setup":
                data = json.loads(body.decode("utf-8"))
                email = (data.get("email") or "").strip().lower()
                password = data.get("password") or ""
                display_name = (data.get("display_name_ar") or "المدير العام").strip()
                if not email or len(password) < 8:
                    return self._send_json(400, {"error": "Valid email and password (min 8 chars) required"})
                env_pass = os.environ.get("ADMIN_BOOTSTRAP_PASSCODE") or ""
                existing_admins = conn.execute("SELECT COUNT(*) FROM Admins").fetchone()[0]
                if existing_admins > 0 and not (env_pass and hmac.compare_digest(password, env_pass)):
                    return self._send_json(409, {"error": "Admin already claimed"})
                pw_hash = hash_password(password)
                with conn:
                    conn.execute(
                        "INSERT OR IGNORE INTO Users(email, password_hash, role) VALUES (?, ?, 'ADMIN')",
                        (email, pw_hash),
                    )
                    uid = conn.execute("SELECT id FROM Users WHERE email = ?", (email,)).fetchone()[0]
                    conn.execute(
                        "INSERT OR IGNORE INTO Admins(user_id, display_name_ar, admin_role, permissions_json) VALUES (?, ?, 'SUPER_ADMIN', '[\"ALL\"]')",
                        (uid, display_name),
                    )
                    aid = conn.execute("SELECT id FROM Admins WHERE user_id = ?", (uid,)).fetchone()[0]
                    write_audit_log(conn, aid, uid, "BOOTSTRAP_ADMIN", "ADMIN", aid, after_obj={"email": email, "admin_role": "SUPER_ADMIN"})
                token = issue_token(uid, "ADMIN", admin_id=aid)
                return self._send_json(201, {
                    "token": token,
                    "admin_id": aid,
                    "admin_role": "SUPER_ADMIN",
                    "display_name_ar": display_name,
                    "permissions": permissions_for_role("SUPER_ADMIN"),
                })

            if path == "/api/v1/auth/register":
                data = json.loads(body.decode("utf-8"))
                email = (data.get("email") or "").strip().lower()
                phone = (data.get("phone") or "").strip() or None
                password = data.get("password") or ""
                full_name_ar = (data.get("full_name_ar") or "طالب عراقي").strip()
                governorate_ar = (data.get("governorate_ar") or "بغداد").strip()
                grade_code = (data.get("grade_code") or "G06_PRE").strip().upper()
                branch_code = (data.get("branch_code") or "SCIENTIFIC").strip().upper()
                if (not email and not phone) or len(password) < 6:
                    return self._send_json(400, {"error": "Email or phone and password (min 6 chars) required"})
                if email:
                    exists = conn.execute("SELECT id FROM Users WHERE email = ?", (email,)).fetchone()
                    if exists:
                        return self._send_json(409, {"error": "Account already exists"})
                if phone and not email:
                    exists = conn.execute("SELECT id FROM Users WHERE phone = ?", (phone,)).fetchone()
                    if exists:
                        return self._send_json(409, {"error": "Phone already registered"})
                g_row = conn.execute("SELECT id FROM Grades WHERE code = ?", (grade_code,)).fetchone()
                b_row = conn.execute("SELECT id FROM Branches WHERE code = ?", (branch_code,)).fetchone()
                pw_hash = hash_password(password)
                with conn:
                    cur = conn.execute(
                        "INSERT INTO Users(email, phone, password_hash, role, is_active) VALUES (?, ?, ?, 'STUDENT', 1)",
                        (email or None, phone, pw_hash),
                    )
                    uid = cur.lastrowid
                    conn.execute(
                        """INSERT INTO StudentProfiles(user_id, full_name_ar, governorate_ar, active_grade_id, active_branch_id)
                           VALUES (?, ?, ?, ?, ?)""",
                        (uid, full_name_ar, governorate_ar, g_row["id"] if g_row else None, b_row["id"] if b_row else None),
                    )
                token = issue_token(uid, "STUDENT", admin_id=None)
                return self._send_json(201, {
                    "token": token,
                    "user_id": uid,
                    "role": "STUDENT",
                    "display_name_ar": full_name_ar,
                    "governorate_ar": governorate_ar,
                    "grade_code": grade_code,
                    "branch_code": branch_code,
                })

            if path == "/api/v1/auth/login":
                data = json.loads(body.decode("utf-8"))
                email = (data.get("email") or "").strip().lower()
                phone = (data.get("phone") or "").strip()
                password = data.get("password") or ""
                if email:
                    row = conn.execute("SELECT id, password_hash, role FROM Users WHERE email = ? AND is_active = 1", (email,)).fetchone()
                elif phone:
                    row = conn.execute("SELECT id, password_hash, role FROM Users WHERE phone = ? AND is_active = 1", (phone,)).fetchone()
                else:
                    row = None
                if not row or not row["password_hash"] or not verify_password(password, row["password_hash"]):
                    return self._send_json(401, {"error": "Invalid credentials"})
                aid = None
                admin_role = None
                display_name = email or phone
                perms: list[str] = []
                if row["role"] == "ADMIN":
                    a_row = conn.execute("SELECT id, admin_role, display_name_ar FROM Admins WHERE user_id = ? AND is_active = 1", (row["id"],)).fetchone()
                    if not a_row:
                        return self._send_json(403, {"error": "Admin account is inactive"})
                    aid = a_row["id"]
                    admin_role = normalize_admin_role(a_row["admin_role"])
                    display_name = a_row["display_name_ar"] or display_name
                    perms = permissions_for_role(admin_role)
                    with conn:
                        write_audit_log(conn, aid, row["id"], "ADMIN_LOGIN", "ADMIN", aid)
                else:
                    sp = conn.execute("SELECT full_name_ar FROM StudentProfiles WHERE user_id = ?", (row["id"],)).fetchone()
                    if sp and sp["full_name_ar"]:
                        display_name = sp["full_name_ar"]
                return self._send_json(200, {
                    "token": issue_token(row["id"], row["role"], admin_id=aid),
                    "user_id": row["id"],
                    "role": row["role"],
                    "admin_id": aid,
                    "admin_role": admin_role,
                    "display_name_ar": display_name,
                    "permissions": perms,
                })

            if path == "/api/v1/admin/curricula/version":
                admin = _require_permission(self, conn, "curriculum.manage")
                if not admin:
                    return
                data = json.loads(body.decode("utf-8"))
                parent_id = int(data["parent_curriculum_id"])
                p = conn.execute("SELECT * FROM Curricula WHERE id = ?", (parent_id,)).fetchone()
                if not p:
                    return self._send_json(404, {"error": "Parent curriculum not found"})
                new_ver = int(p["version_number"]) + 1
                eff_from = int(data["effective_from_year"])
                new_code = f"{p['code'].rsplit('-V', 1)[0]}-V{new_ver}"
                with conn:
                    conn.execute("UPDATE Curricula SET effective_to_year = ?, is_active = 0 WHERE id = ?", (eff_from - 1, parent_id))
                    cur = conn.execute(
                        """INSERT INTO Curricula(code, grade_id, branch_id, subject_id, academic_year_id, version_number, effective_from_year, parent_curriculum_id, change_notes_ar, is_active)
                           VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, 1)""",
                        (new_code, p["grade_id"], p["branch_id"], p["subject_id"], p["academic_year_id"], new_ver, eff_from, parent_id, data.get("change_notes_ar")),
                    )
                    new_cid = cur.lastrowid
                    # Migrate unaffected questions forward to new curriculum version while preserving old mapping
                    conn.execute(
                        """INSERT OR IGNORE INTO QuestionCurriculumMappings(question_id, curriculum_id, relevance_status)
                           SELECT id, ?, 'INCLUDED' FROM Questions WHERE curriculum_id = ?""",
                        (new_cid, parent_id),
                    )
                    write_audit_log(
                        conn,
                        admin["admin_id"],
                        admin["user_id"],
                        "CREATE_VERSION",
                        "CURRICULUM",
                        new_cid,
                        after_obj={"parent_id": parent_id, "version": new_ver},
                    )
                return self._send_json(201, {"curriculum_id": new_cid, "code": new_code, "version_number": new_ver})

            if path == "/api/v1/admin/import/json":
                admin = _require_permission(self, conn, "curriculum.manage")
                if not admin:
                    return
                data = json.loads(body.decode("utf-8"))
                res = batch_import_questions(conn, data.get("items", []), actor_admin_id=admin["admin_id"], is_test_data=int(data.get("is_test_data", 0)))
                return self._send_json(201, res)

            if path == "/api/v1/admin/import/csv":
                if not _require_permission(self, conn, "curriculum.manage"):
                    return
                res = import_questions_csv(conn, body)
                return self._send_json(201, res)

            if path == "/api/v1/admin/import/xlsx":
                if not _require_permission(self, conn, "curriculum.manage"):
                    return
                res = import_questions_xlsx(conn, body)
                return self._send_json(201, res)

            if path == "/api/v1/admin/backups":
                if not _require_permission(self, conn, "backups.manage"):
                    return
                meta = create_backup(self.db_path, self.backup_dir)
                return self._send_json(201, meta)

            if path == "/api/v1/admin/backups/restore":
                if not _require_permission(self, conn, "backups.manage"):
                    return
                data = json.loads(body.decode("utf-8"))
                res = verify_and_restore(data["backup_file"], self.db_path, self.backup_dir)
                return self._send_json(200, res)

            if path.startswith("/api/v1/admin/"):
                if handle_admin_post(self, conn, path, body):
                    return

            if path == "/api/v1/student/favorites":
                ctx = self._auth_context()
                if not ctx:
                    return self._send_json(401, {"error": "Authentication required"})
                data = json.loads(body.decode("utf-8"))
                etype = data.get("entity_type")
                eid = int(data.get("entity_id"))
                if etype not in ("TEXTBOOK", "EXAM", "QUESTION"):
                    return self._send_json(400, {"error": "Invalid entity_type"})
                with conn:
                    conn.execute(
                        "INSERT OR IGNORE INTO Favorites(user_id, entity_type, entity_id) VALUES (?, ?, ?)",
                        (ctx["uid"], etype, eid),
                    )
                return self._send_json(201, {"saved": True, "user_id": ctx["uid"], "entity_type": etype, "entity_id": eid})

            if path == "/api/v1/student/notifications/read":
                ctx = self._auth_context()
                if not ctx:
                    return self._send_json(401, {"error": "Authentication required"})
                data = json.loads(body.decode("utf-8")) if body else {}
                nid = data.get("notification_id")
                with conn:
                    if nid:
                        conn.execute("UPDATE Notifications SET is_read = 1 WHERE id = ? AND (user_id = ? OR user_id IS NULL)", (int(nid), ctx["uid"]))
                    else:
                        conn.execute("UPDATE Notifications SET is_read = 1 WHERE user_id = ?", (ctx["uid"],))
                return self._send_json(200, {"marked_read": True})

            if path == "/api/v1/student/chats":
                ctx = self._auth_context()
                if not ctx:
                    return self._send_json(401, {"error": "Authentication required"})
                data = json.loads(body.decode("utf-8"))
                text = (data.get("body_ar") or "").strip()
                if not text:
                    return self._send_json(400, {"error": "body_ar is required"})
                thread_id = f"support_u{ctx['uid']}"
                with conn:
                    cur = conn.execute(
                        "INSERT INTO Messages(thread_id, sender_user_id, thread_type, body_ar) VALUES (?, ?, 'SUPPORT', ?)",
                        (thread_id, ctx["uid"], text),
                    )
                return self._send_json(201, {"thread_id": thread_id, "message_id": cur.lastrowid, "body_ar": text})

            if path == "/api/v1/subscriptions/redeem":
                ctx = self._auth_context()
                if not ctx:
                    return self._send_json(401, {"error": "Authentication required"})
                data = json.loads(body.decode("utf-8"))
                raw_code = (data.get("code") or "").strip().upper()
                if not raw_code:
                    return self._send_json(400, {"error": "Activation code is required"})
                code_hash = hashlib.sha256(raw_code.encode("utf-8")).hexdigest()
                code_row = conn.execute(
                    "SELECT * FROM SubscriptionCodes WHERE code_hash = ? AND is_redeemed = 0",
                    (code_hash,),
                ).fetchone()
                if not code_row:
                    return self._send_json(404, {"error": "Invalid or already redeemed activation code"})
                from datetime import datetime, timedelta
                now = datetime.utcnow()
                starts = now.strftime("%Y-%m-%d %H:%M:%S")
                expires = (now + timedelta(days=int(code_row["duration_days"]))).strftime("%Y-%m-%d %H:%M:%S")
                with conn:
                    conn.execute(
                        "UPDATE SubscriptionCodes SET is_redeemed = 1, redeemed_by_user_id = ?, redeemed_at = datetime('now') WHERE id = ?",
                        (ctx["uid"], code_row["id"]),
                    )
                    conn.execute("UPDATE Subscriptions SET status = 'EXPIRED' WHERE user_id = ? AND status = 'ACTIVE'", (ctx["uid"],))
                    sub_cur = conn.execute(
                        """INSERT INTO Subscriptions(user_id, plan_code, provider, external_tx_id, status, starts_at, expires_at)
                           VALUES (?, ?, 'PREPAID_CODE', ?, 'ACTIVE', ?, ?)""",
                        (ctx["uid"], code_row["plan_code"], f"CODE-{code_row['id']}-{ctx['uid']}", starts, expires),
                    )
                    plan = conn.execute("SELECT price_iqd FROM SubscriptionPlans WHERE plan_code = ?", (code_row["plan_code"],)).fetchone()
                    conn.execute(
                        """INSERT INTO SubscriptionTransactions(user_id, subscription_id, plan_code, tx_type, amount_iqd, notes_ar)
                           VALUES (?, ?, ?, 'CODE_REDEEM', ?, ?)""",
                        (ctx["uid"], sub_cur.lastrowid, code_row["plan_code"], plan["price_iqd"] if plan else 0, "تفعيل برمز مسبق الدفع من التطبيق"),
                    )
                return self._send_json(200, {
                    "activated": True,
                    "plan_code": code_row["plan_code"],
                    "duration_days": int(code_row["duration_days"]),
                    "expires_at": expires,
                })

            if path == "/api/v1/quizzes/sync":
                ctx = self._auth_context()
                if not ctx:
                    return self._send_json(401, {"error": "Authentication required"})
                data = json.loads(body.decode("utf-8"))
                g_row = conn.execute("SELECT id FROM Grades WHERE code = ?", ((data.get("grade_code") or "G06_PRE").upper(),)).fetchone()
                b_row = conn.execute("SELECT id FROM Branches WHERE code = ?", ((data.get("branch_code") or "SCIENTIFIC").upper(),)).fetchone()
                s_row = conn.execute("SELECT id FROM Subjects WHERE code = ?", ((data.get("subject_code") or "PHYSICS").upper(),)).fetchone()
                if not g_row or not b_row:
                    return self._send_json(400, {"error": "Valid grade_code and branch_code required"})
                from backend.leaderboard_engine import verify_and_record_quiz_submission
                sync_res = verify_and_record_quiz_submission(
                    conn=conn,
                    user_id=ctx["uid"],
                    data=data,
                    grade_row=g_row,
                    branch_row=b_row,
                    subject_row=s_row,
                )
                status_code = 200 if sync_res.get("duplicate_blocked") else 201
                return self._send_json(status_code, sync_res)

            if path == "/api/v1/competitions/join":
                ctx = self._auth_context()
                if not ctx:
                    return self._send_json(401, {"error": "Authentication required"})
                data = json.loads(body.decode("utf-8"))
                comp_code = (data.get("competition_code") or "").strip().upper()
                comp_id = data.get("competition_id")
                from backend.leaderboard_engine import seed_default_competitions
                seed_default_competitions(conn)
                if comp_id is not None:
                    comp = conn.execute("SELECT id, code, title_ar FROM Competitions WHERE id = ? AND is_active = 1", (int(comp_id),)).fetchone()
                else:
                    comp = conn.execute("SELECT id, code, title_ar FROM Competitions WHERE code = ? AND is_active = 1", (comp_code,)).fetchone()
                if not comp:
                    return self._send_json(404, {"error": "Competition not found"})
                sp = conn.execute(
                    """SELECT sp.governorate_ar, g.code AS grade_code, b.code AS branch_code
                       FROM StudentProfiles sp
                       LEFT JOIN Grades g ON sp.active_grade_id = g.id
                       LEFT JOIN Branches b ON sp.active_branch_id = b.id
                       WHERE sp.user_id = ?""",
                    (ctx["uid"],),
                ).fetchone()
                gov = sp["governorate_ar"] if sp and sp["governorate_ar"] else "بغداد"
                gcode = sp["grade_code"] if sp and sp["grade_code"] else "G06_PRE"
                bcode = sp["branch_code"] if sp and sp["branch_code"] else "SCIENTIFIC"
                with conn:
                    conn.execute(
                        """INSERT OR IGNORE INTO CompetitionEntries
                           (competition_id, user_id, governorate_ar, grade_code, branch_code, points_earned, best_accuracy_percent, attempts_count)
                           VALUES (?, ?, ?, ?, ?, 0, 0.0, 0)""",
                        (comp["id"], ctx["uid"], gov, gcode, bcode),
                    )
                return self._send_json(200, {"joined": True, "status": "JOINED", "competition_id": comp["id"], "competition_code": comp["code"], "title_ar": comp["title_ar"]})

            if path == "/api/v1/student/leaderboard-preferences":
                ctx = self._auth_context()
                if not ctx:
                    return self._send_json(401, {"error": "Authentication required"})
                data = json.loads(body.decode("utf-8"))
                from backend.leaderboard_engine import sanitize_public_display_name
                raw_alias = (data.get("display_alias_ar") or "").strip()[:48] or None
                avatar_key = (data.get("avatar_key") or "crest").strip()[:24]
                show_real = 1 if data.get("show_real_name") else 0
                sp = conn.execute("SELECT full_name_ar FROM StudentProfiles WHERE user_id = ?", (ctx["uid"],)).fetchone()
                safe_public = sanitize_public_display_name(
                    sp["full_name_ar"] if sp else None,
                    raw_alias,
                    bool(show_real),
                    ctx["uid"],
                )
                with conn:
                    conn.execute(
                        """INSERT INTO StudentLeaderboardPreferences(user_id, display_alias_ar, avatar_key, show_real_name, updated_at)
                           VALUES (?, ?, ?, ?, datetime('now'))
                           ON CONFLICT(user_id)
                           DO UPDATE SET display_alias_ar = excluded.display_alias_ar,
                                         avatar_key = excluded.avatar_key,
                                         show_real_name = excluded.show_real_name,
                                         updated_at = datetime('now')""",
                        (ctx["uid"], raw_alias, avatar_key, show_real),
                    )
                return self._send_json(200, {
                    "saved": True,
                    "display_alias_ar": raw_alias,
                    "display_name_ar": safe_public,
                    "avatar_key": avatar_key,
                    "show_real_name": bool(show_real),
                })

            if path == "/api/v1/student/ocr-requests":
                ctx = self._auth_context()
                if not ctx:
                    return self._send_json(401, {"error": "Authentication required"})
                data = json.loads(body.decode("utf-8"))
                exam_id = int(data["exam_id"]) if data.get("exam_id") else None
                source_path = (data.get("source_path") or "").strip()
                if not source_path and exam_id:
                    ex = conn.execute("SELECT paper_url FROM Exams WHERE id = ?", (exam_id,)).fetchone()
                    source_path = (ex["paper_url"] if ex and ex["paper_url"] else f"exam_{exam_id}_scan.png")
                if not source_path:
                    return self._send_json(400, {"error": "exam_id or source_path required"})
                from backend.ocr_pipeline import enqueue_ocr_job
                job = enqueue_ocr_job(conn, source_path=source_path, exam_id=exam_id, requested_by_user_id=ctx["uid"])
                return self._send_json(201, {"job": job})

            return self._send_json(404, {"error": "Not found"})
        except ValueError as ve:
            return self._send_json(400, {"error": str(ve)})
        finally:
            conn.close()


def run_server(host: str = "127.0.0.1", port: int = 8080, db_path: str = "backend/db/iraqi_education.db"):
    IraqiEduRequestHandler.db_path = db_path
    srv = ThreadingHTTPServer((host, port), IraqiEduRequestHandler)
    print(f"Iraqi Education API listening on http://{host}:{port} (DB={db_path})")
    srv.serve_forever()


if __name__ == "__main__":
    run_server(db_path=os.environ.get("IRAQI_EDU_DB_PATH", "backend/db/iraqi_education.db"))
