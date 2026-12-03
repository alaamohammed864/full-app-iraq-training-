#!/usr/bin/env python3
"""
Admin Control Center Route Handlers (PROMPT 07)
Provides authenticated, RBAC-enforced REST endpoints for:
  - Dashboard analytics & missing content detection
  - Student management (search, detail, ban, reactivate, quiz logs, subscriptions)
  - Curriculum authoring (grades, subjects, curricula, textbooks, chapters, PDF upload, questions & solutions, source review)
  - Pre-publish Content Review Workflow (NEW, PROCESSING, NEEDS_REVIEW, APPROVED, PUBLISHED, REJECTED)
  - Subscription pricing, prepaid code generation, PLUS activation/extension/cancellation & IQD revenue
  - Targeted & automated notifications
  - Two-way Admin <-> Student chats
  - 5-role RBAC staff management & comprehensive AuditLogs
Security: Parameterized SQL everywhere, scrypt password hashing, path-confined PDF uploads, strict RBAC checks.
"""
import base64
import hashlib
import json
import os
import re
import secrets
import sqlite3
import urllib.parse
from datetime import datetime, timedelta

from backend.admin_rbac import (
    ROLE_DEFINITIONS,
    has_permission,
    normalize_admin_role,
    permissions_for_role,
    write_audit_log,
)
from backend.db_init import normalize_arabic
from backend.import_export import VALID_QUESTION_TYPES, safe_resolve_inside
from backend.ocr_pipeline import (
    enqueue_ocr_job,
    process_pending_ocr_jobs,
    promote_ocr_job_to_question,
    run_ocr_on_job,
)
from backend.leaderboard_engine import (
    fetch_competitions_hub,
    review_suspicious_case,
    sanitize_public_display_name,
)

WORKFLOW_STATUSES = {
    "NEW": "جديد",
    "PROCESSING": "قيد المعالجة",
    "NEEDS_REVIEW": "يحتاج مراجعة",
    "APPROVED": "معتمد",
    "PUBLISHED": "منشور",
    "REJECTED": "مرفوض",
}

DEFAULT_UPLOAD_PDF_DIR = "backend/uploads/pdfs"
MAX_PDF_BYTES = 25 * 1024 * 1024  # 25 MB


def _require_permission(handler, conn: sqlite3.Connection, perm: str) -> dict | None:
    ctx = handler._auth_context()
    if not ctx or ctx.get("role") != "ADMIN" or not ctx.get("aid"):
        handler._send_json(403, {"error": "Admin authentication required"})
        return None
    row = conn.execute(
        """SELECT a.id AS admin_id, a.user_id, a.admin_role, a.permissions_json, a.is_active,
                  a.display_name_ar, u.email, u.is_active AS user_active
           FROM Admins a
           JOIN Users u ON a.user_id = u.id
           WHERE a.id = ?""",
        (ctx["aid"],),
    ).fetchone()
    if not row or not row["is_active"] or not row["user_active"]:
        handler._send_json(403, {"error": "Admin account is inactive"})
        return None
    canonical_role = normalize_admin_role(row["admin_role"])
    if not has_permission(canonical_role, perm, row["permissions_json"]):
        write_audit_log(
            conn,
            admin_id=row["admin_id"],
            actor_user_id=row["user_id"],
            action="PERMISSION_DENIED",
            entity_type="RBAC",
            entity_id=perm,
            after_obj={"role": canonical_role, "required_permission": perm},
        )
        conn.commit()
        handler._send_json(403, {"error": f"Insufficient permissions ({perm}) for role {canonical_role}"})
        return None
    return {
        "admin_id": row["admin_id"],
        "user_id": row["user_id"],
        "email": row["email"],
        "display_name_ar": row["display_name_ar"] or row["email"],
        "admin_role": canonical_role,
        "permissions": permissions_for_role(canonical_role),
    }


def _trigger_auto_notification_if_enabled(
    conn: sqlite3.Connection,
    rule_code: str,
    target_grade_code: str | None = None,
    target_user_id: int | None = None,
    actor_admin_id: int | None = None,
) -> int:
    rule = conn.execute(
        "SELECT * FROM AutoNotificationRules WHERE rule_code = ? AND is_enabled = 1",
        (rule_code,),
    ).fetchone()
    if not rule:
        return 0
    recipients: list[int] = []
    if target_user_id:
        recipients = [target_user_id]
    elif target_grade_code:
        rows = conn.execute(
            """SELECT u.id FROM Users u
               JOIN StudentProfiles sp ON sp.user_id = u.id
               JOIN Grades g ON sp.active_grade_id = g.id
               WHERE u.role = 'STUDENT' AND u.is_active = 1 AND g.code = ?""",
            (target_grade_code,),
        ).fetchall()
        recipients = [r[0] for r in rows]
    else:
        rows = conn.execute("SELECT id FROM Users WHERE role = 'STUDENT' AND is_active = 1").fetchall()
        recipients = [r[0] for r in rows]

    for uid in recipients:
        conn.execute(
            "INSERT INTO Notifications(user_id, title_ar, body_ar, category) VALUES (?, ?, ?, 'AUTO')",
            (uid, rule["title_ar"], rule["body_template_ar"]),
        )
    conn.execute(
        """INSERT INTO NotificationCampaigns(target_scope, target_grade_code, target_user_id, title_ar, body_ar, category, recipients_count, created_by_admin_id)
           VALUES ('AUTO', ?, ?, ?, ?, 'AUTO', ?, ?)""",
        (target_grade_code, target_user_id, rule["title_ar"], rule["body_template_ar"], len(recipients), actor_admin_id),
    )
    conn.execute(
        "UPDATE AutoNotificationRules SET trigger_count = trigger_count + 1, last_triggered_at = datetime('now') WHERE id = ?",
        (rule["id"],),
    )
    return len(recipients)


def handle_admin_get(handler, conn: sqlite3.Connection, path: str, qs: dict) -> bool:
    if path == "/api/v1/admin/me":
        admin = _require_permission(handler, conn, "dashboard.view")
        if not admin:
            return True
        handler._send_json(200, admin)
        return True

    if path == "/api/v1/admin/roles":
        admin = _require_permission(handler, conn, "dashboard.view")
        if not admin:
            return True
        handler._send_json(200, {"roles": list(ROLE_DEFINITIONS.values())})
        return True

    if path == "/api/v1/admin/dashboard":
        admin = _require_permission(handler, conn, "dashboard.view")
        if not admin:
            return True

        total_students = conn.execute("SELECT COUNT(*) FROM Users WHERE role = 'STUDENT'").fetchone()[0]
        active_students = conn.execute("SELECT COUNT(*) FROM Users WHERE role = 'STUDENT' AND is_active = 1").fetchone()[0]
        banned_students = conn.execute("SELECT COUNT(*) FROM Users WHERE role = 'STUDENT' AND is_active = 0").fetchone()[0]
        new_students_7d = conn.execute(
            "SELECT COUNT(*) FROM Users WHERE role = 'STUDENT' AND datetime(created_at) >= datetime('now', '-7 days')"
        ).fetchone()[0]

        active_subscriptions = conn.execute("SELECT COUNT(*) FROM Subscriptions WHERE status = 'ACTIVE'").fetchone()[0]
        total_subscriptions = conn.execute("SELECT COUNT(*) FROM Subscriptions").fetchone()[0]
        recorded_revenue_iqd = conn.execute(
            "SELECT COALESCE(SUM(amount_iqd), 0) FROM SubscriptionTransactions WHERE tx_type != 'CANCELLATION_REFUND'"
        ).fetchone()[0]

        total_exams = conn.execute("SELECT COUNT(*) FROM Exams").fetchone()[0]
        total_questions = conn.execute("SELECT COUNT(*) FROM Questions WHERE is_test_data = 0").fetchone()[0]
        total_textbooks = conn.execute("SELECT COUNT(*) FROM Textbooks").fetchone()[0]

        # Missing content breakdown
        exams_needs_review = conn.execute(
            "SELECT COUNT(*) FROM Exams WHERE verification_level IN ('UNVERIFIED', 'NEEDS_REVIEW')"
        ).fetchone()[0]
        questions_missing_answers = conn.execute(
            "SELECT COUNT(*) FROM Questions q WHERE q.is_test_data = 0 AND NOT EXISTS (SELECT 1 FROM Answers a WHERE a.question_id = q.id)"
        ).fetchone()[0]
        textbooks_without_chapters = conn.execute(
            "SELECT COUNT(*) FROM Textbooks t WHERE NOT EXISTS (SELECT 1 FROM TextbookChapters c WHERE c.textbook_id = t.id)"
        ).fetchone()[0]
        grades_without_textbooks = conn.execute(
            """SELECT g.code, g.name_ar FROM Grades g
               WHERE g.is_active = 1 AND NOT EXISTS (
                   SELECT 1 FROM Curricula c JOIN Textbooks t ON t.curriculum_id = c.id WHERE c.grade_id = g.id
               )"""
        ).fetchall()

        missing_gaps = []
        for g in grades_without_textbooks:
            missing_gaps.append({"kind": "GRADE_NO_TEXTBOOKS", "label_ar": f"صف بدون كتب: {g['name_ar']}", "code": g["code"]})
        if exams_needs_review > 0:
            missing_gaps.append({"kind": "EXAMS_NEEDS_REVIEW", "label_ar": f"{exams_needs_review} ورقة امتحان تحتاج مراجعة وتدقيق", "count": exams_needs_review})
        if questions_missing_answers > 0:
            missing_gaps.append({"kind": "QUESTIONS_NO_ANSWERS", "label_ar": f"{questions_missing_answers} سؤالاً بدون إجابة نموذجية", "count": questions_missing_answers})
        if textbooks_without_chapters > 0:
            missing_gaps.append({"kind": "TEXTBOOKS_NO_CHAPTERS", "label_ar": f"{textbooks_without_chapters} كتاباً بدون فهرسة فصول", "count": textbooks_without_chapters})

        missing_total = exams_needs_review + questions_missing_answers + textbooks_without_chapters + len(grades_without_textbooks)

        by_stage = [
            dict(r)
            for r in conn.execute(
                """SELECT es.code, es.name_ar,
                          COUNT(DISTINCT g.id) AS grades_count,
                          (SELECT COUNT(*) FROM Exams e WHERE e.stage_id = es.id) AS exams_count,
                          (SELECT COUNT(*) FROM Questions q WHERE q.stage_id = es.id AND q.is_test_data = 0) AS questions_count,
                          (SELECT COUNT(*) FROM Textbooks t JOIN Curricula c ON t.curriculum_id = c.id JOIN Grades gg ON c.grade_id = gg.id WHERE gg.stage_id = es.id) AS textbooks_count,
                          (SELECT COUNT(*) FROM StudentProfiles sp JOIN Grades gg ON sp.active_grade_id = gg.id WHERE gg.stage_id = es.id) AS students_count
                   FROM EducationalStages es
                   LEFT JOIN Grades g ON g.stage_id = es.id
                   GROUP BY es.id
                   ORDER BY es.sort_order"""
            ).fetchall()
        ]

        by_grade = [
            dict(r)
            for r in conn.execute(
                """SELECT g.code, g.name_ar, es.name_ar AS stage_ar, g.is_active, g.is_ministerial,
                          (SELECT COUNT(*) FROM Textbooks t JOIN Curricula c ON t.curriculum_id = c.id WHERE c.grade_id = g.id) AS textbooks_count,
                          (SELECT COUNT(*) FROM Exams e WHERE e.grade_id = g.id) AS exams_count,
                          (SELECT COUNT(*) FROM Questions q WHERE q.grade_id = g.id AND q.is_test_data = 0) AS questions_count,
                          (SELECT COUNT(*) FROM StudentProfiles sp WHERE sp.active_grade_id = g.id) AS students_count
                   FROM Grades g
                   JOIN EducationalStages es ON g.stage_id = es.id
                   ORDER BY g.sort_order"""
            ).fetchall()
        ]

        wf_rows = conn.execute(
            "SELECT workflow_status, COUNT(*) AS cnt FROM ContentWorkflowItems GROUP BY workflow_status"
        ).fetchall()
        wf_counts = {k: 0 for k in WORKFLOW_STATUSES}
        for r in wf_rows:
            wf_counts[r["workflow_status"]] = r["cnt"]

        handler._send_json(200, {
            "kpis": {
                "total_students": total_students,
                "active_students": active_students,
                "banned_students": banned_students,
                "new_students_7d": new_students_7d,
                "active_subscriptions": active_subscriptions,
                "total_subscriptions": total_subscriptions,
                "recorded_revenue_iqd": recorded_revenue_iqd,
                "total_exams": total_exams,
                "total_questions": total_questions,
                "total_textbooks": total_textbooks,
                "missing_content_count": missing_total,
            },
            "missing_content": {
                "exams_needs_review": exams_needs_review,
                "questions_missing_answers": questions_missing_answers,
                "textbooks_without_chapters": textbooks_without_chapters,
                "grades_without_textbooks_count": len(grades_without_textbooks),
                "gaps": missing_gaps,
            },
            "by_stage": by_stage,
            "by_grade": by_grade,
            "workflow_counts": wf_counts,
        })
        return True

    if path == "/api/v1/admin/students":
        admin = _require_permission(handler, conn, "students.view")
        if not admin:
            return True
        where = ["u.role = 'STUDENT'"]
        args: list = []
        q = (qs.get("q") or "").strip()
        if q:
            like = f"%{q}%"
            where.append("(COALESCE(sp.full_name_ar, '') LIKE ? OR COALESCE(u.email, '') LIKE ? OR COALESCE(u.phone, '') LIKE ? OR COALESCE(sp.governorate_ar, '') LIKE ?)")
            args.extend([like, like, like, like])
        status = (qs.get("status") or "").upper()
        if status == "ACTIVE":
            where.append("u.is_active = 1")
        elif status == "BANNED":
            where.append("u.is_active = 0")
        if qs.get("grade"):
            where.append("g.code = ?")
            args.append(qs["grade"])

        sql = f"""
            SELECT u.id AS user_id, u.email, u.phone, u.is_active, u.created_at,
                   COALESCE(sp.full_name_ar, u.email, u.phone, 'طالب') AS full_name_ar,
                   sp.governorate_ar, sp.total_points, sp.streak_days,
                   g.code AS grade_code, g.name_ar AS grade_ar,
                   b.name_ar AS branch_ar,
                   (SELECT COUNT(*) FROM QuizResults qr WHERE qr.user_id = u.id) AS quizzes_count,
                   (SELECT ROUND(COALESCE(AVG(qr.score_percent), 0), 1) FROM QuizResults qr WHERE qr.user_id = u.id) AS avg_score,
                   (SELECT s.plan_code FROM Subscriptions s WHERE s.user_id = u.id AND s.status = 'ACTIVE' ORDER BY s.id DESC LIMIT 1) AS active_plan_code,
                   (SELECT s.expires_at FROM Subscriptions s WHERE s.user_id = u.id AND s.status = 'ACTIVE' ORDER BY s.id DESC LIMIT 1) AS subscription_expires_at
            FROM Users u
            LEFT JOIN StudentProfiles sp ON sp.user_id = u.id
            LEFT JOIN Grades g ON sp.active_grade_id = g.id
            LEFT JOIN Branches b ON sp.active_branch_id = b.id
            WHERE {' AND '.join(where)}
            ORDER BY u.id DESC
            LIMIT 100
        """
        items = [dict(r) for r in conn.execute(sql, args).fetchall()]
        handler._send_json(200, {"count": len(items), "items": items})
        return True

    if path.startswith("/api/v1/admin/students/") and path.count("/") == 5:
        admin = _require_permission(handler, conn, "students.view")
        if not admin:
            return True
        uid = int(path.rsplit("/", 1)[1])
        student = conn.execute(
            """SELECT u.id AS user_id, u.email, u.phone, u.is_active, u.created_at,
                      sp.full_name_ar, sp.governorate_ar, sp.total_points, sp.streak_days,
                      g.code AS grade_code, g.name_ar AS grade_ar, b.name_ar AS branch_ar
               FROM Users u
               LEFT JOIN StudentProfiles sp ON sp.user_id = u.id
               LEFT JOIN Grades g ON sp.active_grade_id = g.id
               LEFT JOIN Branches b ON sp.active_branch_id = b.id
               WHERE u.id = ? AND u.role = 'STUDENT'""",
            (uid,),
        ).fetchone()
        if not student:
            handler._send_json(404, {"error": "Student not found"})
            return True
        quizzes = [
            dict(r)
            for r in conn.execute(
                """SELECT qr.id, qr.total_questions, qr.correct_count, qr.wrong_count, qr.score_percent,
                          qr.points_earned, qr.duration_sec, qr.graded_at, qs.mode,
                          s.name_ar AS subject_ar
                   FROM QuizResults qr
                   JOIN QuizSessions qs ON qr.quiz_session_id = qs.id
                   LEFT JOIN Subjects s ON qs.subject_id = s.id
                   WHERE qr.user_id = ?
                   ORDER BY qr.graded_at DESC LIMIT 50""",
                (uid,),
            ).fetchall()
        ]
        subs = [
            dict(r)
            for r in conn.execute(
                "SELECT * FROM Subscriptions WHERE user_id = ? ORDER BY id DESC LIMIT 20",
                (uid,),
            ).fetchall()
        ]
        handler._send_json(200, {"student": dict(student), "quiz_history": quizzes, "subscriptions": subs})
        return True

    if path == "/api/v1/admin/sources":
        admin = _require_permission(handler, conn, "curriculum.view")
        if not admin:
            return True
        items = [dict(r) for r in conn.execute("SELECT * FROM Sources ORDER BY id DESC").fetchall()]
        handler._send_json(200, {"items": items})
        return True

    if path == "/api/v1/admin/textbooks/chapters":
        admin = _require_permission(handler, conn, "curriculum.view")
        if not admin:
            return True
        tb_id = qs.get("textbook_id")
        if tb_id:
            rows = conn.execute(
                "SELECT * FROM TextbookChapters WHERE textbook_id = ? ORDER BY chapter_number",
                (int(tb_id),),
            ).fetchall()
        else:
            rows = conn.execute("SELECT * FROM TextbookChapters ORDER BY id DESC LIMIT 100").fetchall()
        handler._send_json(200, {"items": [dict(r) for r in rows]})
        return True

    if path == "/api/v1/admin/content-queue":
        admin = _require_permission(handler, conn, "content.review")
        if not admin:
            return True
        where, args = [], []
        if qs.get("status"):
            where.append("cw.workflow_status = ?")
            args.append(qs["status"].upper())
        if qs.get("entity_type"):
            where.append("cw.entity_type = ?")
            args.append(qs["entity_type"].upper())
        if qs.get("q"):
            where.append("cw.title_ar LIKE ?")
            args.append(f"%{qs['q'].strip()}%")
        sql = """SELECT cw.*, src.source_name, src.classification AS source_classification,
                        a_sub.display_name_ar AS submitted_by_name,
                        a_app.display_name_ar AS approved_by_name,
                        a_pub.display_name_ar AS published_by_name
                 FROM ContentWorkflowItems cw
                 LEFT JOIN Sources src ON cw.source_id = src.id
                 LEFT JOIN Admins a_sub ON cw.submitted_by_admin_id = a_sub.id
                 LEFT JOIN Admins a_app ON cw.approved_by_admin_id = a_app.id
                 LEFT JOIN Admins a_pub ON cw.published_by_admin_id = a_pub.id"""
        if where:
            sql += " WHERE " + " AND ".join(where)
        sql += " ORDER BY cw.updated_at DESC, cw.id DESC LIMIT 150"
        items = [dict(r) for r in conn.execute(sql, args).fetchall()]
        for it in items:
            it["status_label_ar"] = WORKFLOW_STATUSES.get(it["workflow_status"], it["workflow_status"])
        handler._send_json(200, {"statuses": WORKFLOW_STATUSES, "items": items})
        return True

    if path.startswith("/api/v1/admin/content-queue/") and path.endswith("/history"):
        admin = _require_permission(handler, conn, "content.review")
        if not admin:
            return True
        item_id = int(path.split("/")[5])
        rows = conn.execute(
            """SELECT h.*, COALESCE(a.display_name_ar, u.email) AS actor_name
               FROM ContentWorkflowHistory h
               LEFT JOIN Admins a ON h.actor_admin_id = a.id
               LEFT JOIN Users u ON a.user_id = u.id
               WHERE h.workflow_item_id = ?
               ORDER BY h.id DESC""",
            (item_id,),
        ).fetchall()
        handler._send_json(200, {"items": [dict(r) for r in rows]})
        return True

    if path == "/api/v1/admin/subscriptions/overview":
        admin = _require_permission(handler, conn, "subscriptions.view")
        if not admin:
            return True
        plans = [dict(r) for r in conn.execute("SELECT * FROM SubscriptionPlans ORDER BY duration_days").fetchall()]
        codes = [
            dict(r)
            for r in conn.execute(
                """SELECT sc.id, sc.code_prefix, sc.plan_code, sc.duration_days, sc.is_redeemed, sc.redeemed_at, sc.created_at,
                          u.email AS redeemed_by_email
                   FROM SubscriptionCodes sc
                   LEFT JOIN Users u ON sc.redeemed_by_user_id = u.id
                   ORDER BY sc.id DESC LIMIT 50"""
            ).fetchall()
        ]
        recent_subs = [
            dict(r)
            for r in conn.execute(
                """SELECT s.*, COALESCE(sp.full_name_ar, u.email, u.phone) AS student_name, u.email
                   FROM Subscriptions s
                   JOIN Users u ON s.user_id = u.id
                   LEFT JOIN StudentProfiles sp ON sp.user_id = u.id
                   ORDER BY s.id DESC LIMIT 50"""
            ).fetchall()
        ]
        transactions = [
            dict(r)
            for r in conn.execute(
                """SELECT t.*, COALESCE(sp.full_name_ar, u.email) AS student_name
                   FROM SubscriptionTransactions t
                   JOIN Users u ON t.user_id = u.id
                   LEFT JOIN StudentProfiles sp ON sp.user_id = u.id
                   ORDER BY t.id DESC LIMIT 50"""
            ).fetchall()
        ]
        total_rev = conn.execute(
            "SELECT COALESCE(SUM(amount_iqd), 0) FROM SubscriptionTransactions WHERE tx_type != 'CANCELLATION_REFUND'"
        ).fetchone()[0]
        handler._send_json(200, {
            "total_revenue_iqd": total_rev,
            "plans": plans,
            "codes": codes,
            "subscriptions": recent_subs,
            "transactions": transactions,
        })
        return True

    if path == "/api/v1/admin/notifications":
        admin = _require_permission(handler, conn, "notifications.send")
        if not admin:
            return True
        campaigns = [
            dict(r)
            for r in conn.execute(
                "SELECT * FROM NotificationCampaigns ORDER BY id DESC LIMIT 50"
            ).fetchall()
        ]
        auto_rules = [
            dict(r)
            for r in conn.execute("SELECT * FROM AutoNotificationRules ORDER BY id").fetchall()
        ]
        handler._send_json(200, {"campaigns": campaigns, "auto_rules": auto_rules})
        return True

    if path == "/api/v1/admin/chats":
        admin = _require_permission(handler, conn, "chats.manage")
        if not admin:
            return True
        threads = [
            dict(r)
            for r in conn.execute(
                """SELECT m.thread_id,
                          MAX(m.created_at) AS last_message_at,
                          COUNT(*) AS message_count,
                          SUM(CASE WHEN m.is_read = 0 AND u.role = 'STUDENT' THEN 1 ELSE 0 END) AS unread_count,
                          (SELECT body_ar FROM Messages mm WHERE mm.thread_id = m.thread_id ORDER BY mm.id DESC LIMIT 1) AS last_message_ar,
                          COALESCE(
                              MAX(CASE WHEN u.role = 'STUDENT' THEN COALESCE(sp.full_name_ar, u.email, u.phone) END),
                              MAX(CASE WHEN ru.role = 'STUDENT' THEN COALESCE(rsp.full_name_ar, ru.email, ru.phone) END)
                          ) AS student_name,
                          COALESCE(
                              MAX(CASE WHEN u.role = 'STUDENT' THEN u.id END),
                              MAX(CASE WHEN ru.role = 'STUDENT' THEN ru.id END)
                          ) AS student_user_id
                   FROM Messages m
                   JOIN Users u ON m.sender_user_id = u.id
                   LEFT JOIN StudentProfiles sp ON sp.user_id = u.id
                   LEFT JOIN Users ru ON m.recipient_user_id = ru.id
                   LEFT JOIN StudentProfiles rsp ON rsp.user_id = ru.id
                   GROUP BY m.thread_id
                   ORDER BY last_message_at DESC"""
            ).fetchall()
        ]
        handler._send_json(200, {"threads": threads})
        return True

    if path.startswith("/api/v1/admin/chats/") and path.count("/") == 5:
        admin = _require_permission(handler, conn, "chats.manage")
        if not admin:
            return True
        thread_id = urllib.parse.unquote(path.rsplit("/", 1)[1])
        rows = [
            dict(r)
            for r in conn.execute(
                """SELECT m.*, u.role AS sender_role,
                          COALESCE(sp.full_name_ar, a.display_name_ar, u.email, 'مستخدم') AS sender_name_ar
                   FROM Messages m
                   JOIN Users u ON m.sender_user_id = u.id
                   LEFT JOIN StudentProfiles sp ON sp.user_id = u.id
                   LEFT JOIN Admins a ON a.user_id = u.id
                   WHERE m.thread_id = ?
                   ORDER BY m.id ASC""",
                (thread_id,),
            ).fetchall()
        ]
        with conn:
            conn.execute(
                """UPDATE Messages SET is_read = 1
                   WHERE thread_id = ? AND sender_user_id IN (SELECT id FROM Users WHERE role = 'STUDENT')""",
                (thread_id,),
            )
        handler._send_json(200, {"thread_id": thread_id, "messages": rows})
        return True

    if path == "/api/v1/admin/staff":
        admin = _require_permission(handler, conn, "admins.manage")
        if not admin:
            return True
        staff = []
        for r in conn.execute(
            """SELECT a.id AS admin_id, a.user_id, a.display_name_ar, a.admin_role, a.is_active, a.created_at, u.email
               FROM Admins a
               JOIN Users u ON a.user_id = u.id
               ORDER BY a.id ASC"""
        ).fetchall():
            item = dict(r)
            canonical = normalize_admin_role(item["admin_role"])
            item["admin_role"] = canonical
            item["role_title_ar"] = ROLE_DEFINITIONS[canonical]["title_ar"]
            item["permissions"] = permissions_for_role(canonical)
            staff.append(item)
        handler._send_json(200, {"staff": staff, "roles": list(ROLE_DEFINITIONS.values())})
        return True

    if path == "/api/v1/admin/audit-logs":
        admin = _require_permission(handler, conn, "audit.view")
        if not admin:
            return True
        where, args = [], []
        if qs.get("action"):
            where.append("al.action = ?")
            args.append(qs["action"])
        if qs.get("entity_type"):
            where.append("al.entity_type = ?")
            args.append(qs["entity_type"])
        sql = """SELECT al.*, COALESCE(a.display_name_ar, u.email, 'النظام') AS actor_name, a.admin_role
                 FROM AuditLogs al
                 LEFT JOIN Admins a ON al.admin_id = a.id
                 LEFT JOIN Users u ON COALESCE(al.actor_user_id, a.user_id) = u.id"""
        if where:
            sql += " WHERE " + " AND ".join(where)
        sql += " ORDER BY al.id DESC LIMIT 150"
        logs = [dict(r) for r in conn.execute(sql, args).fetchall()]
        handler._send_json(200, {"items": logs})
        return True

    if path == "/api/v1/admin/ocr/jobs":
        admin = _require_permission(handler, conn, "content.review")
        if not admin:
            return True
        where, args = [], []
        if qs.get("status"):
            where.append("oj.status = ?")
            args.append(qs["status"].upper())
        sql = """SELECT oj.*, e.title_ar AS exam_title_ar, t.title_ar AS textbook_title_ar,
                        u.email AS requested_by_email
                 FROM OcrJobs oj
                 LEFT JOIN Exams e ON oj.exam_id = e.id
                 LEFT JOIN Textbooks t ON oj.textbook_id = t.id
                 LEFT JOIN Users u ON oj.requested_by_user_id = u.id"""
        if where:
            sql += " WHERE " + " AND ".join(where)
        sql += " ORDER BY oj.id DESC LIMIT 100"
        items = [dict(r) for r in conn.execute(sql, args).fetchall()]
        counts_rows = conn.execute("SELECT status, COUNT(*) AS cnt FROM OcrJobs GROUP BY status").fetchall()
        counts = {r["status"]: r["cnt"] for r in counts_rows}
        handler._send_json(200, {"items": items, "counts": counts})
        return True

    if path == "/api/v1/admin/leaderboard/suspicious":
        admin = _require_permission(handler, conn, "students.view")
        if not admin:
            return True
        where, args = [], []
        if qs.get("status"):
            where.append("sc.review_status = ?")
            args.append(qs["status"].upper())
        sql = """SELECT sc.*,
                        qa.grade_code, qa.branch_code, qa.subject_code, qa.difficulty_tier,
                        qa.total_questions, qa.verified_correct_count, qa.server_accuracy_percent,
                        qa.client_claimed_points, qa.server_computed_points, qa.final_awarded_points,
                        qa.duration_sec, qa.verification_status, qa.device_id, qa.created_at AS attempt_at,
                        sp.full_name_ar, sp.governorate_ar,
                        slp.display_alias_ar, COALESCE(slp.show_real_name, 1) AS show_real_name
                 FROM SuspiciousActivityCases sc
                 JOIN QuizAttemptAudit qa ON sc.attempt_audit_id = qa.id
                 LEFT JOIN StudentProfiles sp ON sc.user_id = sp.user_id
                 LEFT JOIN StudentLeaderboardPreferences slp ON sc.user_id = slp.user_id"""
        if where:
            sql += " WHERE " + " AND ".join(where)
        sql += " ORDER BY CASE sc.review_status WHEN 'PENDING_REVIEW' THEN 0 ELSE 1 END, sc.id DESC LIMIT 120"
        rows = conn.execute(sql, args).fetchall()
        items = []
        for r in rows:
            d = dict(r)
            d["student_display_name"] = sanitize_public_display_name(
                d.get("full_name_ar"), d.get("display_alias_ar"), bool(d.get("show_real_name", 1)), d["user_id"]
            )
            items.append(d)
        counts_rows = conn.execute(
            "SELECT review_status, COUNT(*) AS cnt FROM SuspiciousActivityCases GROUP BY review_status"
        ).fetchall()
        counts = {r["review_status"]: r["cnt"] for r in counts_rows}
        handler._send_json(200, {"items": items, "counts": counts})
        return True

    if path == "/api/v1/admin/competitions":
        admin = _require_permission(handler, conn, "students.view")
        if not admin:
            return True
        handler._send_json(200, fetch_competitions_hub(conn, user_id=None))
        return True

    return False


def handle_admin_post(handler, conn: sqlite3.Connection, path: str, body: bytes) -> bool:
    # Student ban / reactivate / direct subscription management
    if path.startswith("/api/v1/admin/students/") and path.endswith("/ban"):
        admin = _require_permission(handler, conn, "students.manage")
        if not admin:
            return True
        uid = int(path.split("/")[5])
        data = json.loads(body.decode("utf-8")) if body else {}
        reason = (data.get("reason") or "مخالفة شروط الاستخدام").strip()
        with conn:
            cur = conn.execute("UPDATE Users SET is_active = 0, updated_at = datetime('now') WHERE id = ? AND role = 'STUDENT'", (uid,))
            if cur.rowcount == 0:
                handler._send_json(404, {"error": "Student not found"})
                return True
            write_audit_log(conn, admin["admin_id"], admin["user_id"], "BAN_STUDENT", "USER", uid, {"is_active": 1}, {"is_active": 0, "reason": reason})
        handler._send_json(200, {"user_id": uid, "is_active": 0})
        return True

    if path.startswith("/api/v1/admin/students/") and path.endswith("/reactivate"):
        admin = _require_permission(handler, conn, "students.manage")
        if not admin:
            return True
        uid = int(path.split("/")[5])
        with conn:
            cur = conn.execute("UPDATE Users SET is_active = 1, updated_at = datetime('now') WHERE id = ? AND role = 'STUDENT'", (uid,))
            if cur.rowcount == 0:
                handler._send_json(404, {"error": "Student not found"})
                return True
            write_audit_log(conn, admin["admin_id"], admin["user_id"], "REACTIVATE_STUDENT", "USER", uid, {"is_active": 0}, {"is_active": 1})
        handler._send_json(200, {"user_id": uid, "is_active": 1})
        return True

    if path.startswith("/api/v1/admin/students/") and path.endswith("/subscription"):
        admin = _require_permission(handler, conn, "subscriptions.manage")
        if not admin:
            return True
        uid = int(path.split("/")[5])
        data = json.loads(body.decode("utf-8"))
        return _execute_subscription_action(handler, conn, admin, uid, data)

    # Curriculum Management
    if path == "/api/v1/admin/grades":
        admin = _require_permission(handler, conn, "curriculum.manage")
        if not admin:
            return True
        data = json.loads(body.decode("utf-8"))
        stage_code = (data.get("stage_code") or "").strip().upper()
        code = (data.get("code") or "").strip().upper()
        name_ar = (data.get("name_ar") or "").strip()
        if not stage_code or not code or not name_ar:
            handler._send_json(400, {"error": "stage_code, code, and name_ar are required"})
            return True
        stage = conn.execute("SELECT id FROM EducationalStages WHERE code = ?", (stage_code,)).fetchone()
        if not stage:
            handler._send_json(404, {"error": "Stage not found"})
            return True
        sort_order = int(data.get("sort_order") or 99)
        is_min = 1 if data.get("is_ministerial") else 0
        is_act = 1 if data.get("is_active", True) else 0
        with conn:
            conn.execute(
                """INSERT INTO Grades(stage_id, code, name_ar, sort_order, is_ministerial, is_active)
                   VALUES (?, ?, ?, ?, ?, ?)
                   ON CONFLICT(code) DO UPDATE SET name_ar=excluded.name_ar, is_ministerial=excluded.is_ministerial, is_active=excluded.is_active""",
                (stage[0], code, name_ar, sort_order, is_min, is_act),
            )
            gid = conn.execute("SELECT id FROM Grades WHERE code = ?", (code,)).fetchone()[0]
            write_audit_log(conn, admin["admin_id"], admin["user_id"], "UPSERT_GRADE", "GRADE", gid, after_obj={"code": code, "name_ar": name_ar})
        handler._send_json(201, {"id": gid, "code": code, "name_ar": name_ar})
        return True

    if path == "/api/v1/admin/subjects":
        admin = _require_permission(handler, conn, "curriculum.manage")
        if not admin:
            return True
        data = json.loads(body.decode("utf-8"))
        code = (data.get("code") or "").strip().upper()
        name_ar = (data.get("name_ar") or "").strip()
        if not code or not name_ar:
            handler._send_json(400, {"error": "code and name_ar are required"})
            return True
        with conn:
            conn.execute(
                """INSERT INTO Subjects(code, name_ar, name_en, icon_key)
                   VALUES (?, ?, ?, ?)
                   ON CONFLICT(code) DO UPDATE SET name_ar=excluded.name_ar, name_en=excluded.name_en""",
                (code, name_ar, data.get("name_en"), data.get("icon_key") or "menu_book"),
            )
            sid = conn.execute("SELECT id FROM Subjects WHERE code = ?", (code,)).fetchone()[0]
            write_audit_log(conn, admin["admin_id"], admin["user_id"], "UPSERT_SUBJECT", "SUBJECT", sid, after_obj={"code": code, "name_ar": name_ar})
        handler._send_json(201, {"id": sid, "code": code, "name_ar": name_ar})
        return True

    if path == "/api/v1/admin/curricula":
        admin = _require_permission(handler, conn, "curriculum.manage")
        if not admin:
            return True
        data = json.loads(body.decode("utf-8"))
        g = conn.execute("SELECT id FROM Grades WHERE code = ?", (data.get("grade_code"),)).fetchone()
        b = conn.execute("SELECT id FROM Branches WHERE code = ?", (data.get("branch_code", "GENERAL"),)).fetchone()
        s = conn.execute("SELECT id FROM Subjects WHERE code = ?", (data.get("subject_code"),)).fetchone()
        if not g or not b or not s:
            handler._send_json(400, {"error": "Valid grade_code, branch_code, and subject_code required"})
            return True
        eff_year = int(data.get("effective_from_year") or 2025)
        yr = conn.execute("SELECT id FROM AcademicYears WHERE start_year = ?", (eff_year,)).fetchone()
        if not yr:
            yr = conn.execute("SELECT id FROM AcademicYears ORDER BY start_year DESC LIMIT 1").fetchone()
        code = (data.get("code") or f"CUR-{data['grade_code']}-{data.get('branch_code', 'GENERAL')}-{data['subject_code']}-{eff_year}-{secrets.token_hex(2).upper()}").upper()
        with conn:
            cur = conn.execute(
                """INSERT INTO Curricula(code, grade_id, branch_id, subject_id, academic_year_id, version_number, effective_from_year, change_notes_ar, is_active)
                   VALUES (?, ?, ?, ?, ?, ?, ?, ?, 1)""",
                (code, g[0], b[0], s[0], yr[0], int(data.get("version_number") or 1), eff_year, data.get("change_notes_ar")),
            )
            cid = cur.lastrowid
            conn.execute(
                """INSERT INTO ContentWorkflowItems(entity_type, entity_id, title_ar, grade_code, subject_code, workflow_status, submitted_by_admin_id)
                   VALUES ('CURRICULUM', ?, ?, ?, ?, 'NEW', ?)""",
                (cid, f"منهج {code}", data["grade_code"], data["subject_code"], admin["admin_id"]),
            )
            write_audit_log(conn, admin["admin_id"], admin["user_id"], "CREATE_CURRICULUM", "CURRICULUM", cid, after_obj={"code": code})
        handler._send_json(201, {"id": cid, "code": code})
        return True

    if path == "/api/v1/admin/textbooks":
        admin = _require_permission(handler, conn, "curriculum.manage")
        if not admin:
            return True
        data = json.loads(body.decode("utf-8"))
        title_ar = (data.get("title_ar") or "").strip()
        if not title_ar:
            handler._send_json(400, {"error": "title_ar is required"})
            return True
        cur_id = data.get("curriculum_id")
        if not cur_id:
            g = conn.execute("SELECT id FROM Grades WHERE code = ?", (data.get("grade_code", "G06_PRE"),)).fetchone()
            b = conn.execute("SELECT id FROM Branches WHERE code = ?", (data.get("branch_code", "SCIENTIFIC"),)).fetchone()
            s = conn.execute("SELECT id FROM Subjects WHERE code = ?", (data.get("subject_code", "PHYSICS"),)).fetchone()
            c_row = conn.execute(
                "SELECT id FROM Curricula WHERE grade_id=? AND branch_id=? AND subject_id=? ORDER BY id DESC LIMIT 1",
                (g[0], b[0], s[0]),
            ).fetchone() if (g and b and s) else None
            if c_row:
                cur_id = c_row[0]
            elif g and b and s:
                y_row = conn.execute("SELECT id FROM AcademicYears ORDER BY start_year DESC LIMIT 1").fetchone()
                code = f"CUR-{data.get('grade_code','G06_PRE')}-{data.get('branch_code','SCIENTIFIC')}-{data.get('subject_code','PHYSICS')}-AUTO"
                conn.execute(
                    "INSERT OR IGNORE INTO Curricula(code, grade_id, branch_id, subject_id, academic_year_id, effective_from_year, is_active) VALUES (?, ?, ?, ?, ?, 2025, 1)",
                    (code, g[0], b[0], s[0], y_row[0]),
                )
                cur_id = conn.execute("SELECT id FROM Curricula WHERE code = ?", (code,)).fetchone()[0]
        src = conn.execute("SELECT id FROM Sources WHERE code = ?", (data.get("source_code") or "SRC-HALTAELAM-BOOKS",)).fetchone()
        if not cur_id or not src:
            handler._send_json(400, {"error": "Valid curriculum and source required"})
            return True
        ext_ref = f"ADM-TB-{secrets.token_hex(4).upper()}"
        with conn:
            cur = conn.execute(
                """INSERT INTO Textbooks(external_ref, curriculum_id, title_ar, edition_year, page_count, pdf_url, local_path, file_size_bytes, sha256, source_id, verification_level)
                   VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 'NEEDS_REVIEW')""",
                (
                    ext_ref,
                    int(cur_id),
                    title_ar,
                    int(data.get("edition_year") or 2025),
                    int(data["page_count"]) if data.get("page_count") else None,
                    data.get("pdf_url"),
                    data.get("local_path"),
                    data.get("file_size_bytes"),
                    data.get("sha256"),
                    src[0],
                ),
            )
            tb_id = cur.lastrowid
            conn.execute(
                """INSERT INTO ContentWorkflowItems(entity_type, entity_id, title_ar, grade_code, subject_code, source_id, workflow_status, submitted_by_admin_id)
                   VALUES ('TEXTBOOK', ?, ?, ?, ?, ?, 'NEW', ?)""",
                (tb_id, title_ar, data.get("grade_code"), data.get("subject_code"), src[0], admin["admin_id"]),
            )
            write_audit_log(conn, admin["admin_id"], admin["user_id"], "CREATE_TEXTBOOK", "TEXTBOOK", tb_id, after_obj={"title_ar": title_ar})
        handler._send_json(201, {"id": tb_id, "external_ref": ext_ref, "title_ar": title_ar})
        return True

    if path.startswith("/api/v1/admin/textbooks/") and path.endswith("/chapters"):
        admin = _require_permission(handler, conn, "curriculum.manage")
        if not admin:
            return True
        tb_id = int(path.split("/")[5])
        data = json.loads(body.decode("utf-8"))
        title_ar = (data.get("title_ar") or "").strip()
        ch_num = int(data.get("chapter_number") or 1)
        if not title_ar:
            handler._send_json(400, {"error": "Chapter title_ar is required"})
            return True
        tb = conn.execute("SELECT id FROM Textbooks WHERE id = ?", (tb_id,)).fetchone()
        if not tb:
            handler._send_json(404, {"error": "Textbook not found"})
            return True
        with conn:
            cur = conn.execute(
                "INSERT INTO TextbookChapters(textbook_id, chapter_number, title_ar, start_page, end_page) VALUES (?, ?, ?, ?, ?)",
                (tb_id, ch_num, title_ar, data.get("start_page"), data.get("end_page")),
            )
            ch_id = cur.lastrowid
            write_audit_log(conn, admin["admin_id"], admin["user_id"], "ADD_CHAPTER", "CHAPTER", ch_id, after_obj={"textbook_id": tb_id, "title_ar": title_ar})
        handler._send_json(201, {"id": ch_id, "textbook_id": tb_id, "chapter_number": ch_num, "title_ar": title_ar})
        return True

    if path == "/api/v1/admin/textbooks/upload-pdf":
        admin = _require_permission(handler, conn, "curriculum.manage")
        if not admin:
            return True
        data = json.loads(body.decode("utf-8"))
        b64 = (data.get("pdf_base64") or "").strip()
        if "," in b64 and b64.startswith("data:"):
            b64 = b64.split(",", 1)[1]
        try:
            pdf_bytes = base64.b64decode(b64, validate=True)
        except Exception:
            handler._send_json(400, {"error": "Invalid base64 PDF payload"})
            return True
        if len(pdf_bytes) == 0 or len(pdf_bytes) > MAX_PDF_BYTES:
            handler._send_json(400, {"error": "PDF file empty or exceeds 25 MB"})
            return True
        if not pdf_bytes.startswith(b"%PDF-"):
            handler._send_json(400, {"error": "Invalid PDF file header (must start with %PDF-)"})
            return True

        upload_dir = getattr(handler, "upload_pdf_dir", DEFAULT_UPLOAD_PDF_DIR)
        os.makedirs(upload_dir, exist_ok=True)
        raw_name = re.sub(r"[^a-zA-Z0-9._-]", "_", data.get("filename") or "book.pdf")
        if not raw_name.lower().endswith(".pdf"):
            raw_name += ".pdf"
        stored_name = f"{int(datetime.utcnow().timestamp())}_{secrets.token_hex(4)}_{raw_name[-48:]}"
        target_path = safe_resolve_inside(upload_dir, os.path.join(upload_dir, stored_name))
        with open(target_path, "wb") as f:
            f.write(pdf_bytes)

        digest = hashlib.sha256(pdf_bytes).hexdigest()
        public_url = f"/api/v1/uploads/pdfs/{stored_name}"
        tb_id = data.get("textbook_id")
        if tb_id:
            with conn:
                conn.execute(
                    "UPDATE Textbooks SET pdf_url = ?, local_path = ?, file_size_bytes = ?, sha256 = ? WHERE id = ?",
                    (public_url, target_path, len(pdf_bytes), digest, int(tb_id)),
                )
        with conn:
            write_audit_log(
                conn,
                admin["admin_id"],
                admin["user_id"],
                "UPLOAD_PDF",
                "TEXTBOOK",
                tb_id or stored_name,
                after_obj={"filename": stored_name, "size_bytes": len(pdf_bytes), "sha256": digest},
            )
        handler._send_json(201, {
            "filename": stored_name,
            "pdf_url": public_url,
            "local_path": target_path,
            "size_bytes": len(pdf_bytes),
            "sha256": digest,
        })
        return True

    if path == "/api/v1/admin/questions":
        admin = _require_permission(handler, conn, "curriculum.author_questions")
        if not admin:
            return True
        data = json.loads(body.decode("utf-8"))
        qtype = data.get("question_type") or "MCQ"
        if qtype not in VALID_QUESTION_TYPES:
            handler._send_json(400, {"error": f"Invalid question_type: {qtype}"})
            return True
        qtext = (data.get("question_text_ar") or "").strip()
        answer_text = (data.get("answer_text_ar") or "").strip()
        if not qtext or not answer_text:
            handler._send_json(400, {"error": "question_text_ar and answer_text_ar are required"})
            return True
        g = conn.execute("SELECT id, stage_id FROM Grades WHERE code = ?", (data.get("grade_code", "G06_PRE"),)).fetchone()
        b = conn.execute("SELECT id FROM Branches WHERE code = ?", (data.get("branch_code", "SCIENTIFIC"),)).fetchone()
        s = conn.execute("SELECT id FROM Subjects WHERE code = ?", (data.get("subject_code", "PHYSICS"),)).fetchone()
        src = conn.execute("SELECT id FROM Sources WHERE code = ?", (data.get("source_code", "SRC-HALTAELAM-QUS"),)).fetchone()
        if not g or not b or not s or not src:
            handler._send_json(400, {"error": "Valid grade_code, branch_code, subject_code, and source_code required"})
            return True
        ext_ref = f"ADM-Q-{secrets.token_hex(4).upper()}"
        with conn:
            cur = conn.execute(
                """INSERT INTO Questions(external_ref, stage_id, grade_id, branch_id, subject_id, topic_ar, exam_year,
                                         question_type, question_text_ar, question_text_normalized, math_latex, chemistry_formula,
                                         marks, source_id, verification_level, is_test_data)
                   VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 'NEEDS_REVIEW', 0)""",
                (
                    ext_ref, g["stage_id"], g["id"], b["id"], s["id"],
                    data.get("topic_ar"), int(data["exam_year"]) if data.get("exam_year") else None,
                    qtype, qtext, normalize_arabic(qtext), data.get("math_latex"), data.get("chemistry_formula"),
                    float(data.get("marks") or 2.0), src[0],
                ),
            )
            qid = cur.lastrowid
            for idx, opt in enumerate(data.get("options") or [], start=1):
                conn.execute(
                    "INSERT INTO QuestionOptions(question_id, option_label, option_text_ar, option_order, is_correct) VALUES (?, ?, ?, ?, ?)",
                    (qid, opt.get("label", str(idx)), opt["text_ar"], idx, 1 if opt.get("is_correct") else 0),
                )
            conn.execute(
                """INSERT INTO Answers(question_id, answer_text_ar, explanation_ar, marking_rubric_ar, is_official_model_answer, source_id, verification_level)
                   VALUES (?, ?, ?, ?, ?, ?, 'NEEDS_REVIEW')""",
                (qid, answer_text, data.get("explanation_ar"), data.get("marking_rubric_ar"), 1 if data.get("is_official_model_answer", True) else 0, src[0]),
            )
            wf_cur = conn.execute(
                """INSERT INTO ContentWorkflowItems(entity_type, entity_id, title_ar, grade_code, subject_code, source_id, workflow_status, submitted_by_admin_id)
                   VALUES ('QUESTION', ?, ?, ?, ?, ?, 'NEEDS_REVIEW', ?)""",
                (qid, qtext[:90], data.get("grade_code"), data.get("subject_code"), src[0], admin["admin_id"]),
            )
            conn.execute(
                "INSERT INTO ContentWorkflowHistory(workflow_item_id, actor_admin_id, from_status, to_status, notes_ar) VALUES (?, ?, NULL, 'NEEDS_REVIEW', 'إضافة سؤال وحل للمراجعة')",
                (wf_cur.lastrowid, admin["admin_id"]),
            )
            write_audit_log(conn, admin["admin_id"], admin["user_id"], "CREATE_QUESTION", "QUESTION", qid, after_obj={"question_type": qtype})
        handler._send_json(201, {"question_id": qid, "workflow_item_id": wf_cur.lastrowid, "external_ref": ext_ref})
        return True

    if path == "/api/v1/admin/sources/review":
        admin = _require_permission(handler, conn, "content.review")
        if not admin:
            return True
        data = json.loads(body.decode("utf-8"))
        src_id = int(data["source_id"])
        classification = data.get("classification")
        allowed = {"مصدر رسمي", "مصدر تعليمي موثوق", "مصدر غير رسمي يحتاج مراجعة", "محتوى غير مكتمل"}
        if classification not in allowed:
            handler._send_json(400, {"error": "Invalid source classification"})
            return True
        old = conn.execute("SELECT classification, usage_rights FROM Sources WHERE id = ?", (src_id,)).fetchone()
        if not old:
            handler._send_json(404, {"error": "Source not found"})
            return True
        with conn:
            conn.execute(
                "UPDATE Sources SET classification = ?, usage_rights = COALESCE(?, usage_rights) WHERE id = ?",
                (classification, data.get("usage_rights"), src_id),
            )
            conn.execute(
                """INSERT INTO VerificationRecords(entity_type, entity_id, source_id, reviewer_admin_id, verification_level, notes_ar)
                   VALUES ('TEXTBOOK', 0, ?, ?, ?, ?)""",
                (src_id, admin["admin_id"], "OFFICIAL_VERIFIED" if classification == "مصدر رسمي" else "PEER_REVIEWED", data.get("notes_ar") or "مراجعة المصدر"),
            )
            write_audit_log(conn, admin["admin_id"], admin["user_id"], "REVIEW_SOURCE", "SOURCE", src_id, dict(old), {"classification": classification})
        handler._send_json(200, {"source_id": src_id, "classification": classification})
        return True

    # Content Pre-Publish Review Workflow
    if path == "/api/v1/admin/content-queue":
        admin = _require_permission(handler, conn, "content.review")
        if not admin:
            return True
        data = json.loads(body.decode("utf-8"))
        etype = (data.get("entity_type") or "").upper()
        eid = int(data.get("entity_id"))
        title_ar = (data.get("title_ar") or f"{etype} #{eid}").strip()
        status = (data.get("workflow_status") or "NEW").upper()
        if etype not in {"TEXTBOOK", "EXAM", "QUESTION", "CHAPTER", "CURRICULUM"} or status not in WORKFLOW_STATUSES:
            handler._send_json(400, {"error": "Invalid entity_type or workflow_status"})
            return True
        if status == "PUBLISHED" and not has_permission(admin["admin_role"], "content.publish"):
            handler._send_json(403, {"error": "Publishing content requires content.publish permission"})
            return True
        with conn:
            conn.execute(
                """INSERT INTO ContentWorkflowItems(entity_type, entity_id, title_ar, grade_code, subject_code, workflow_status, submitted_by_admin_id, review_notes_ar)
                   VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                   ON CONFLICT(entity_type, entity_id) DO UPDATE SET workflow_status=excluded.workflow_status, updated_at=datetime('now')""",
                (etype, eid, title_ar, data.get("grade_code"), data.get("subject_code"), status, admin["admin_id"], data.get("notes_ar")),
            )
            item_id = conn.execute("SELECT id FROM ContentWorkflowItems WHERE entity_type=? AND entity_id=?", (etype, eid)).fetchone()[0]
            conn.execute(
                "INSERT INTO ContentWorkflowHistory(workflow_item_id, actor_admin_id, from_status, to_status, notes_ar) VALUES (?, ?, NULL, ?, ?)",
                (item_id, admin["admin_id"], status, data.get("notes_ar") or "إدراج في طابور المراجعة"),
            )
            write_audit_log(conn, admin["admin_id"], admin["user_id"], "ENQUEUE_CONTENT", "WORKFLOW", item_id, after_obj={"status": status})
        handler._send_json(201, {"id": item_id, "workflow_status": status})
        return True

    if path.startswith("/api/v1/admin/content-queue/") and path.endswith("/transition"):
        item_id = int(path.split("/")[5])
        data = json.loads(body.decode("utf-8"))
        target_status = (data.get("to_status") or "").upper()
        if target_status not in WORKFLOW_STATUSES:
            handler._send_json(400, {"error": "Invalid workflow target status"})
            return True
        req_perm = "content.publish" if target_status == "PUBLISHED" else "content.review"
        admin = _require_permission(handler, conn, req_perm)
        if not admin:
            return True

        item = conn.execute("SELECT * FROM ContentWorkflowItems WHERE id = ?", (item_id,)).fetchone()
        if not item:
            handler._send_json(404, {"error": "Workflow item not found"})
            return True
        notes = (data.get("notes_ar") or "").strip()
        old_status = item["workflow_status"]
        v_map = {
            "NEW": "UNVERIFIED",
            "PROCESSING": "NEEDS_REVIEW",
            "NEEDS_REVIEW": "NEEDS_REVIEW",
            "APPROVED": "PEER_REVIEWED",
            "PUBLISHED": "OFFICIAL_VERIFIED",
            "REJECTED": "REJECTED",
        }
        new_verif = v_map[target_status]
        auto_notified = 0
        with conn:
            conn.execute(
                """UPDATE ContentWorkflowItems
                   SET workflow_status = ?,
                       review_notes_ar = COALESCE(NULLIF(?, ''), review_notes_ar),
                       approved_by_admin_id = CASE WHEN ? = 'APPROVED' THEN ? ELSE approved_by_admin_id END,
                       published_by_admin_id = CASE WHEN ? = 'PUBLISHED' THEN ? ELSE published_by_admin_id END,
                       updated_at = datetime('now')
                   WHERE id = ?""",
                (target_status, notes, target_status, admin["admin_id"], target_status, admin["admin_id"], item_id),
            )
            conn.execute(
                "INSERT INTO ContentWorkflowHistory(workflow_item_id, actor_admin_id, from_status, to_status, notes_ar) VALUES (?, ?, ?, ?, ?)",
                (item_id, admin["admin_id"], old_status, target_status, notes or f"تغيير الحالة إلى {WORKFLOW_STATUSES[target_status]}"),
            )
            if item["entity_type"] == "TEXTBOOK":
                conn.execute("UPDATE Textbooks SET verification_level = ? WHERE id = ?", (new_verif, item["entity_id"]))
            elif item["entity_type"] == "EXAM":
                conn.execute("UPDATE Exams SET verification_level = ? WHERE id = ?", (new_verif, item["entity_id"]))
            elif item["entity_type"] == "QUESTION":
                conn.execute("UPDATE Questions SET verification_level = ? WHERE id = ?", (new_verif, item["entity_id"]))
                conn.execute("UPDATE Answers SET verification_level = ? WHERE question_id = ?", (new_verif, item["entity_id"]))

            write_audit_log(
                conn, admin["admin_id"], admin["user_id"], "WORKFLOW_TRANSITION", item["entity_type"], item["entity_id"],
                {"workflow_status": old_status}, {"workflow_status": target_status, "notes_ar": notes},
            )
            if target_status == "PUBLISHED":
                auto_notified = _trigger_auto_notification_if_enabled(
                    conn, "AUTO_CONTENT_PUBLISHED", target_grade_code=item["grade_code"], actor_admin_id=admin["admin_id"]
                )
        handler._send_json(200, {
            "id": item_id,
            "from_status": old_status,
            "to_status": target_status,
            "status_label_ar": WORKFLOW_STATUSES[target_status],
            "auto_notifications_sent": auto_notified,
        })
        return True

    # Subscriptions & Pricing Management
    if path == "/api/v1/admin/subscriptions/plans":
        admin = _require_permission(handler, conn, "subscriptions.manage")
        if not admin:
            return True
        data = json.loads(body.decode("utf-8"))
        plan_code = (data.get("plan_code") or "").strip().upper()
        title_ar = (data.get("title_ar") or "").strip()
        price_iqd = int(data.get("price_iqd", 0))
        duration_days = int(data.get("duration_days", 30))
        if not plan_code or not title_ar or price_iqd < 0 or duration_days <= 0:
            handler._send_json(400, {"error": "Valid plan_code, title_ar, duration_days > 0, price_iqd >= 0 required"})
            return True
        old = conn.execute("SELECT price_iqd, duration_days FROM SubscriptionPlans WHERE plan_code = ?", (plan_code,)).fetchone()
        with conn:
            conn.execute(
                """INSERT INTO SubscriptionPlans(plan_code, title_ar, duration_days, price_iqd, is_active, updated_at)
                   VALUES (?, ?, ?, ?, 1, datetime('now'))
                   ON CONFLICT(plan_code) DO UPDATE SET title_ar=excluded.title_ar, duration_days=excluded.duration_days, price_iqd=excluded.price_iqd, updated_at=datetime('now')""",
                (plan_code, title_ar, duration_days, price_iqd),
            )
            write_audit_log(
                conn, admin["admin_id"], admin["user_id"], "UPDATE_PLAN_PRICE", "SUBSCRIPTION_PLAN", plan_code,
                dict(old) if old else None, {"price_iqd": price_iqd, "duration_days": duration_days},
            )
        handler._send_json(200, {"plan_code": plan_code, "price_iqd": price_iqd, "duration_days": duration_days})
        return True

    if path == "/api/v1/admin/subscriptions/codes/generate":
        admin = _require_permission(handler, conn, "subscriptions.manage")
        if not admin:
            return True
        data = json.loads(body.decode("utf-8"))
        plan_code = (data.get("plan_code") or "PLUS_YEARLY").strip().upper()
        count = min(max(int(data.get("count", 5)), 1), 100)
        plan = conn.execute("SELECT * FROM SubscriptionPlans WHERE plan_code = ?", (plan_code,)).fetchone()
        duration_days = int(data.get("duration_days") or (plan["duration_days"] if plan else 365))
        generated = []
        with conn:
            for _ in range(count):
                raw_code = f"IRQ-{secrets.token_hex(2).upper()}-{secrets.token_hex(2).upper()}-{secrets.token_hex(2).upper()}"
                code_hash = hashlib.sha256(raw_code.encode("utf-8")).hexdigest()
                conn.execute(
                    """INSERT INTO SubscriptionCodes(code_hash, code_prefix, plan_code, duration_days, created_by_admin_id)
                       VALUES (?, ?, ?, ?, ?)""",
                    (code_hash, raw_code[:10], plan_code, duration_days, admin["admin_id"]),
                )
                generated.append(raw_code)
            write_audit_log(conn, admin["admin_id"], admin["user_id"], "GENERATE_CODES", "SUBSCRIPTION_CODE", plan_code, after_obj={"count": count, "duration_days": duration_days})
        handler._send_json(201, {"plan_code": plan_code, "duration_days": duration_days, "codes": generated})
        return True

    if path == "/api/v1/admin/subscriptions/manage":
        admin = _require_permission(handler, conn, "subscriptions.manage")
        if not admin:
            return True
        data = json.loads(body.decode("utf-8"))
        uid = int(data["user_id"])
        return _execute_subscription_action(handler, conn, admin, uid, data)

    # Notifications & Automated Rules
    if path == "/api/v1/admin/notifications/send":
        admin = _require_permission(handler, conn, "notifications.send")
        if not admin:
            return True
        data = json.loads(body.decode("utf-8"))
        scope = (data.get("target_scope") or "ALL").upper()
        title_ar = (data.get("title_ar") or "").strip()
        body_ar = (data.get("body_ar") or "").strip()
        if scope not in {"ALL", "GRADE", "SUBJECT", "STUDENT"} or not title_ar or not body_ar:
            handler._send_json(400, {"error": "Valid target_scope (ALL/GRADE/SUBJECT/STUDENT), title_ar, and body_ar required"})
            return True
        grade_code = data.get("target_grade_code")
        subject_code = data.get("target_subject_code")
        target_uid = int(data["target_user_id"]) if data.get("target_user_id") else None

        if scope == "STUDENT":
            if not target_uid:
                handler._send_json(400, {"error": "target_user_id required for STUDENT scope"})
                return True
            recipients = [r[0] for r in conn.execute("SELECT id FROM Users WHERE id = ? AND role = 'STUDENT'", (target_uid,)).fetchall()]
        elif scope == "GRADE":
            if not grade_code:
                handler._send_json(400, {"error": "target_grade_code required for GRADE scope"})
                return True
            recipients = [
                r[0]
                for r in conn.execute(
                    """SELECT u.id FROM Users u
                       JOIN StudentProfiles sp ON sp.user_id = u.id
                       JOIN Grades g ON sp.active_grade_id = g.id
                       WHERE u.role = 'STUDENT' AND u.is_active = 1 AND g.code = ?""",
                    (grade_code,),
                ).fetchall()
            ]
        elif scope == "SUBJECT":
            if not subject_code:
                handler._send_json(400, {"error": "target_subject_code required for SUBJECT scope"})
                return True
            recipients = [
                r[0]
                for r in conn.execute(
                    """SELECT DISTINCT u.id FROM Users u
                       JOIN StudentProfiles sp ON sp.user_id = u.id
                       JOIN Curricula c ON c.grade_id = sp.active_grade_id
                       JOIN Subjects s ON c.subject_id = s.id
                       WHERE u.role = 'STUDENT' AND u.is_active = 1 AND s.code = ?""",
                    (subject_code,),
                ).fetchall()
            ]
        else:
            recipients = [r[0] for r in conn.execute("SELECT id FROM Users WHERE role = 'STUDENT' AND is_active = 1").fetchall()]

        with conn:
            for uid in recipients:
                conn.execute(
                    "INSERT INTO Notifications(user_id, title_ar, body_ar, category) VALUES (?, ?, ?, ?)",
                    (uid, title_ar, body_ar, scope),
                )
            camp = conn.execute(
                """INSERT INTO NotificationCampaigns(target_scope, target_grade_code, target_subject_code, target_user_id, title_ar, body_ar, category, recipients_count, created_by_admin_id)
                   VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)""",
                (scope, grade_code, subject_code, target_uid, title_ar, body_ar, scope, len(recipients), admin["admin_id"]),
            )
            write_audit_log(
                conn, admin["admin_id"], admin["user_id"], "SEND_NOTIFICATION", "NOTIFICATION", camp.lastrowid,
                after_obj={"scope": scope, "recipients_count": len(recipients), "title_ar": title_ar},
            )
        handler._send_json(201, {"campaign_id": camp.lastrowid, "recipients_count": len(recipients), "scope": scope})
        return True

    if path == "/api/v1/admin/notifications/auto-rules":
        admin = _require_permission(handler, conn, "notifications.send")
        if not admin:
            return True
        data = json.loads(body.decode("utf-8"))
        rule_code = (data.get("rule_code") or "").strip().upper()
        rule = conn.execute("SELECT * FROM AutoNotificationRules WHERE rule_code = ?", (rule_code,)).fetchone()
        if not rule:
            handler._send_json(404, {"error": "Auto notification rule not found"})
            return True
        is_enabled = 1 if data.get("is_enabled", True) else 0
        sent = 0
        with conn:
            conn.execute(
                """UPDATE AutoNotificationRules
                   SET is_enabled = ?,
                       title_ar = COALESCE(NULLIF(?, ''), title_ar),
                       body_template_ar = COALESCE(NULLIF(?, ''), body_template_ar)
                   WHERE id = ?""",
                (is_enabled, (data.get("title_ar") or "").strip(), (data.get("body_template_ar") or "").strip(), rule["id"]),
            )
            if data.get("trigger_now") and is_enabled == 1:
                sent = _trigger_auto_notification_if_enabled(conn, rule_code, actor_admin_id=admin["admin_id"])
            write_audit_log(conn, admin["admin_id"], admin["user_id"], "UPDATE_AUTO_RULE", "AUTO_NOTIFICATION", rule_code, after_obj={"is_enabled": is_enabled, "triggered_sent": sent})
        handler._send_json(200, {"rule_code": rule_code, "is_enabled": is_enabled, "triggered_sent": sent})
        return True

    # Two-way Admin <-> Student Chats
    if path == "/api/v1/admin/chats/start":
        admin = _require_permission(handler, conn, "chats.manage")
        if not admin:
            return True
        data = json.loads(body.decode("utf-8"))
        student_uid = int(data["student_user_id"])
        text = (data.get("body_ar") or "").strip()
        if not text:
            handler._send_json(400, {"error": "body_ar is required"})
            return True
        thread_id = f"support_u{student_uid}"
        with conn:
            cur = conn.execute(
                "INSERT INTO Messages(thread_id, sender_user_id, recipient_user_id, thread_type, body_ar) VALUES (?, ?, ?, 'SUPPORT', ?)",
                (thread_id, admin["user_id"], student_uid, text),
            )
            write_audit_log(conn, admin["admin_id"], admin["user_id"], "START_CHAT", "MESSAGE", cur.lastrowid, after_obj={"thread_id": thread_id})
        handler._send_json(201, {"thread_id": thread_id, "message_id": cur.lastrowid})
        return True

    if path.startswith("/api/v1/admin/chats/") and path.endswith("/reply"):
        admin = _require_permission(handler, conn, "chats.manage")
        if not admin:
            return True
        thread_id = urllib.parse.unquote(path.split("/")[5])
        data = json.loads(body.decode("utf-8"))
        text = (data.get("body_ar") or "").strip()
        if not text:
            handler._send_json(400, {"error": "Message body_ar is required"})
            return True
        student_row = conn.execute(
            """SELECT CASE WHEN su.role = 'STUDENT' THEN su.id ELSE ru.id END AS student_id
               FROM Messages m
               LEFT JOIN Users su ON m.sender_user_id = su.id
               LEFT JOIN Users ru ON m.recipient_user_id = ru.id
               WHERE m.thread_id = ? AND (su.role = 'STUDENT' OR ru.role = 'STUDENT')
               LIMIT 1""",
            (thread_id,),
        ).fetchone()
        recipient_id = student_row[0] if student_row else None
        with conn:
            cur = conn.execute(
                "INSERT INTO Messages(thread_id, sender_user_id, recipient_user_id, thread_type, body_ar) VALUES (?, ?, ?, 'SUPPORT', ?)",
                (thread_id, admin["user_id"], recipient_id, text),
            )
            write_audit_log(conn, admin["admin_id"], admin["user_id"], "REPLY_CHAT", "MESSAGE", cur.lastrowid, after_obj={"thread_id": thread_id})
        handler._send_json(201, {"thread_id": thread_id, "message_id": cur.lastrowid})
        return True

    # Staff & 5-Role RBAC Management
    if path == "/api/v1/admin/staff":
        admin = _require_permission(handler, conn, "admins.manage")
        if not admin:
            return True
        data = json.loads(body.decode("utf-8"))
        email = (data.get("email") or "").strip().lower()
        password = data.get("password") or ""
        display_name = (data.get("display_name_ar") or email).strip()
        try:
            role_code = normalize_admin_role(data.get("admin_role"))
        except ValueError as ve:
            handler._send_json(400, {"error": str(ve)})
            return True
        if not email or "@" not in email or len(password) < 8:
            handler._send_json(400, {"error": "Valid email and password (min 8 chars) required"})
            return True
        from backend.api_server import hash_password
        pw_hash = hash_password(password)
        perms = json.dumps(permissions_for_role(role_code))
        with conn:
            conn.execute(
                """INSERT INTO Users(email, password_hash, role, is_active) VALUES (?, ?, 'ADMIN', 1)
                   ON CONFLICT(email) DO UPDATE SET password_hash=excluded.password_hash, role='ADMIN', is_active=1""",
                (email, pw_hash),
            )
            uid = conn.execute("SELECT id FROM Users WHERE email = ?", (email,)).fetchone()[0]
            conn.execute(
                """INSERT INTO Admins(user_id, display_name_ar, admin_role, permissions_json, is_active)
                   VALUES (?, ?, ?, ?, 1)
                   ON CONFLICT(user_id) DO UPDATE SET display_name_ar=excluded.display_name_ar, admin_role=excluded.admin_role, permissions_json=excluded.permissions_json, is_active=1""",
                (uid, display_name, role_code, perms),
            )
            new_aid = conn.execute("SELECT id FROM Admins WHERE user_id = ?", (uid,)).fetchone()[0]
            write_audit_log(conn, admin["admin_id"], admin["user_id"], "UPSERT_ADMIN_STAFF", "ADMIN", new_aid, after_obj={"email": email, "admin_role": role_code})
        handler._send_json(201, {"admin_id": new_aid, "email": email, "admin_role": role_code, "display_name_ar": display_name})
        return True

    if path.startswith("/api/v1/admin/staff/") and path.endswith("/update"):
        admin = _require_permission(handler, conn, "admins.manage")
        if not admin:
            return True
        target_aid = int(path.split("/")[5])
        data = json.loads(body.decode("utf-8"))
        old = conn.execute("SELECT admin_role, is_active FROM Admins WHERE id = ?", (target_aid,)).fetchone()
        if not old:
            handler._send_json(404, {"error": "Admin staff member not found"})
            return True
        new_role = normalize_admin_role(data.get("admin_role") or old["admin_role"])
        new_active = 1 if data.get("is_active", old["is_active"]) else 0
        perms = json.dumps(permissions_for_role(new_role))
        with conn:
            conn.execute(
                "UPDATE Admins SET admin_role = ?, permissions_json = ?, is_active = ? WHERE id = ?",
                (new_role, perms, new_active, target_aid),
            )
            write_audit_log(conn, admin["admin_id"], admin["user_id"], "UPDATE_ADMIN_STAFF", "ADMIN", target_aid, dict(old), {"admin_role": new_role, "is_active": new_active})
        handler._send_json(200, {"admin_id": target_aid, "admin_role": new_role, "is_active": new_active})
        return True

    # Automated OCR Queue Management
    if path == "/api/v1/admin/ocr/jobs/enqueue":
        admin = _require_permission(handler, conn, "content.review")
        if not admin:
            return True
        data = json.loads(body.decode("utf-8"))
        source_path = (data.get("source_path") or "").strip()
        if not source_path:
            handler._send_json(400, {"error": "source_path is required"})
            return True
        exam_id = int(data["exam_id"]) if data.get("exam_id") else None
        textbook_id = int(data["textbook_id"]) if data.get("textbook_id") else None
        job = enqueue_ocr_job(
            conn,
            source_path=source_path,
            exam_id=exam_id,
            textbook_id=textbook_id,
            requested_by_user_id=admin["user_id"],
            engine=(data.get("engine") or "tesseract-ara").strip(),
        )
        if data.get("run_immediately"):
            job = run_ocr_on_job(conn, int(job["id"]))
        with conn:
            write_audit_log(
                conn, admin["admin_id"], admin["user_id"], "ENQUEUE_OCR", "OCR_JOB", job["id"],
                after_obj={"source_path": source_path, "status": job["status"]},
            )
        handler._send_json(201, {"job": job})
        return True

    if path == "/api/v1/admin/ocr/jobs/run-batch":
        admin = _require_permission(handler, conn, "content.review")
        if not admin:
            return True
        data = json.loads(body.decode("utf-8")) if body else {}
        limit = int(data.get("limit") or 20)
        processed = process_pending_ocr_jobs(conn, limit=limit)
        with conn:
            write_audit_log(
                conn, admin["admin_id"], admin["user_id"], "RUN_OCR_BATCH", "OCR_JOB", "BATCH",
                after_obj={"processed_count": len(processed)},
            )
        handler._send_json(200, {"processed_count": len(processed), "items": processed})
        return True

    if path.startswith("/api/v1/admin/ocr/jobs/") and path.endswith("/promote"):
        admin = _require_permission(handler, conn, "content.review")
        if not admin:
            return True
        job_id = int(path.split("/")[6])
        data = json.loads(body.decode("utf-8")) if body else {}
        result = promote_ocr_job_to_question(
            conn=conn,
            job_id=job_id,
            admin_id=admin["admin_id"],
            admin_user_id=admin["user_id"],
            subject_code=(data.get("subject_code") or "PHYSICS").strip().upper(),
            grade_code=(data.get("grade_code") or "G06_PRE").strip().upper(),
            branch_code=(data.get("branch_code") or "SCIENTIFIC").strip().upper(),
            question_text_ar=data.get("question_text_ar"),
            question_type=(data.get("question_type") or "ESSAY").strip().upper(),
            difficulty=(data.get("difficulty") or "MEDIUM").strip().upper(),
            source_code=(data.get("source_code") or "SRC-HALTAELAM-QUS").strip(),
        )
        with conn:
            write_audit_log(
                conn, admin["admin_id"], admin["user_id"], "PROMOTE_OCR_JOB", "OCR_JOB", job_id,
                after_obj={"question_id": result["question_id"], "verification_level": "NEEDS_REVIEW"},
            )
        handler._send_json(201, result)
        return True

    if path.startswith("/api/v1/admin/leaderboard/suspicious/") and path.endswith("/review"):
        admin = _require_permission(handler, conn, "students.manage")
        if not admin:
            return True
        case_id = int(path.split("/")[6])
        data = json.loads(body.decode("utf-8")) if body else {}
        decision = (data.get("decision") or "").strip().upper()
        notes_ar = (data.get("notes_ar") or "").strip() or None
        try:
            result = review_suspicious_case(
                conn=conn,
                case_id=case_id,
                admin_id=admin["admin_id"],
                decision=decision,
                notes_ar=notes_ar,
            )
        except ValueError as ve:
            msg = str(ve)
            handler._send_json(404 if "not found" in msg.lower() else 400, {"error": msg})
            return True
        with conn:
            write_audit_log(
                conn,
                admin["admin_id"],
                admin["user_id"],
                "REVIEW_SUSPICIOUS_CASE",
                "SUSPICIOUS_CASE",
                case_id,
                after_obj=result,
            )
        handler._send_json(200, result)
        return True

    return False


def _execute_subscription_action(handler, conn: sqlite3.Connection, admin: dict, uid: int, data: dict) -> bool:
    action = (data.get("action") or "").upper()
    if action not in {"ACTIVATE", "EXTEND", "CANCEL"}:
        handler._send_json(400, {"error": "action must be ACTIVATE, EXTEND, or CANCEL"})
        return True
    student = conn.execute("SELECT id FROM Users WHERE id = ? AND role = 'STUDENT'", (uid,)).fetchone()
    if not student:
        handler._send_json(404, {"error": "Student not found"})
        return True

    plan_code = (data.get("plan_code") or "PLUS_YEARLY").upper()
    plan = conn.execute("SELECT * FROM SubscriptionPlans WHERE plan_code = ?", (plan_code,)).fetchone()
    days = int(data.get("duration_days") or (plan["duration_days"] if plan else 30))
    amount_iqd = int(data["amount_iqd"]) if data.get("amount_iqd") is not None else (plan["price_iqd"] if plan else 0)
    now = datetime.utcnow()

    with conn:
        if action == "ACTIVATE":
            conn.execute("UPDATE Subscriptions SET status = 'EXPIRED' WHERE user_id = ? AND status = 'ACTIVE'", (uid,))
            starts = now.strftime("%Y-%m-%d %H:%M:%S")
            expires = (now + timedelta(days=days)).strftime("%Y-%m-%d %H:%M:%S")
            cur = conn.execute(
                """INSERT INTO Subscriptions(user_id, plan_code, provider, external_tx_id, status, starts_at, expires_at)
                   VALUES (?, ?, 'ADMIN_GRANT', ?, 'ACTIVE', ?, ?)""",
                (uid, plan_code, f"ADM-{secrets.token_hex(6).upper()}", starts, expires),
            )
            sub_id = cur.lastrowid
            conn.execute(
                """INSERT INTO SubscriptionTransactions(user_id, subscription_id, plan_code, tx_type, amount_iqd, admin_id, notes_ar)
                   VALUES (?, ?, ?, 'ACTIVATION', ?, ?, ?)""",
                (uid, sub_id, plan_code, amount_iqd, admin["admin_id"], data.get("notes_ar") or "تفعيل PLUS من لوحة الإدارة"),
            )
            write_audit_log(conn, admin["admin_id"], admin["user_id"], "ACTIVATE_PLUS", "SUBSCRIPTION", sub_id, after_obj={"user_id": uid, "plan_code": plan_code, "amount_iqd": amount_iqd})
            handler._send_json(201, {"subscription_id": sub_id, "status": "ACTIVE", "plan_code": plan_code, "expires_at": expires})
            return True

        if action == "EXTEND":
            existing = conn.execute(
                "SELECT * FROM Subscriptions WHERE user_id = ? AND status = 'ACTIVE' ORDER BY id DESC LIMIT 1",
                (uid,),
            ).fetchone()
            if not existing:
                handler._send_json(404, {"error": "No active subscription to extend"})
                return True
            try:
                cur_exp = datetime.strptime(existing["expires_at"][:19], "%Y-%m-%d %H:%M:%S")
            except Exception:
                cur_exp = now
            new_exp = (max(cur_exp, now) + timedelta(days=days)).strftime("%Y-%m-%d %H:%M:%S")
            conn.execute("UPDATE Subscriptions SET expires_at = ? WHERE id = ?", (new_exp, existing["id"]))
            ext_fee = int(data.get("amount_iqd") or 0)
            if ext_fee > 0:
                conn.execute(
                    """INSERT INTO SubscriptionTransactions(user_id, subscription_id, plan_code, tx_type, amount_iqd, admin_id, notes_ar)
                       VALUES (?, ?, ?, 'EXTENSION', ?, ?, ?)""",
                    (uid, existing["id"], existing["plan_code"], ext_fee, admin["admin_id"], data.get("notes_ar") or f"تمديد {days} يوماً"),
                )
            write_audit_log(conn, admin["admin_id"], admin["user_id"], "EXTEND_PLUS", "SUBSCRIPTION", existing["id"], {"expires_at": existing["expires_at"]}, {"expires_at": new_exp})
            handler._send_json(200, {"subscription_id": existing["id"], "status": "ACTIVE", "expires_at": new_exp})
            return True

        # CANCEL
        existing = conn.execute(
            "SELECT * FROM Subscriptions WHERE user_id = ? AND status = 'ACTIVE' ORDER BY id DESC LIMIT 1",
            (uid,),
        ).fetchone()
        if not existing:
            handler._send_json(404, {"error": "No active subscription to cancel"})
            return True
        conn.execute("UPDATE Subscriptions SET status = 'CANCELLED' WHERE id = ?", (existing["id"],))
        write_audit_log(conn, admin["admin_id"], admin["user_id"], "CANCEL_PLUS", "SUBSCRIPTION", existing["id"], {"status": "ACTIVE"}, {"status": "CANCELLED"})
        handler._send_json(200, {"subscription_id": existing["id"], "status": "CANCELLED"})
        return True
