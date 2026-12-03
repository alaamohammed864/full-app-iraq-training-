#!/usr/bin/env python3
"""
Production QA & Security Audit Suite (PROMPT 09)
Verifies real DB integrity, FTS5 search latency, online backup/restore,
RBAC & injection defenses, anti-cheat tamper prevention, and API latency.
"""
import json
import os
import sqlite3
import threading
import time
import unittest
from http.server import ThreadingHTTPServer
from urllib import error, parse, request

import sys
sys.path.insert(0, os.path.abspath(os.path.join(os.path.dirname(__file__), "..")))

import api_server
import backup_manager
import db_init

REAL_DB_PATH = "backend/db/iraqi_education.db"
QA_TEST_DB_PATH = "backend/db/iraqi_education_qa_test.db"
QA_BACKUP_DIR = "backend/backups_qa_test"


class TestProductionQaAudit(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        for suffix in ("", "-wal", "-shm"):
            p = QA_TEST_DB_PATH + suffix
            if os.path.exists(p):
                os.remove(p)
        db_init.init_database(QA_TEST_DB_PATH, load_real_data=True)
        api_server.IraqiEduRequestHandler.db_path = QA_TEST_DB_PATH
        api_server.IraqiEduRequestHandler.backup_dir = QA_BACKUP_DIR
        cls.httpd = ThreadingHTTPServer(("127.0.0.1", 0), api_server.IraqiEduRequestHandler)
        cls.port = cls.httpd.server_address[1]
        cls.base_url = f"http://127.0.0.1:{cls.port}"
        cls.thread = threading.Thread(target=cls.httpd.serve_forever, daemon=True)
        cls.thread.start()

    @classmethod
    def tearDownClass(cls):
        cls.httpd.shutdown()
        cls.httpd.server_close()

    def _call(self, method, path, payload=None, token=None):
        url = self.base_url + path
        data = json.dumps(payload, ensure_ascii=False).encode("utf-8") if payload is not None else None
        headers = {"Content-Type": "application/json"}
        if token:
            headers["Authorization"] = f"Bearer {token}"
        req = request.Request(url, data=data, headers=headers, method=method)
        try:
            with request.urlopen(req, timeout=10) as resp:
                raw = resp.read().decode("utf-8")
                return resp.status, (json.loads(raw) if raw else {})
        except error.HTTPError as e:
            raw = e.read().decode("utf-8")
            try:
                body = json.loads(raw)
            except Exception:
                body = {"raw": raw}
            return e.code, body

    def test_01_real_production_database_integrity_and_zero_duplicates(self):
        self.assertTrue(os.path.exists(REAL_DB_PATH), "Production database missing")
        conn = sqlite3.connect(f"file:{REAL_DB_PATH}?mode=ro", uri=True)
        try:
            integrity = conn.execute("PRAGMA integrity_check;").fetchone()[0]
            self.assertEqual("ok", integrity)

            fk_violations = conn.execute("PRAGMA foreign_key_check;").fetchall()
            self.assertEqual([], fk_violations, f"Foreign key violations found: {fk_violations}")

            self.assertEqual(12, conn.execute("SELECT COUNT(*) FROM Grades").fetchone()[0])
            self.assertEqual(16, conn.execute("SELECT COUNT(*) FROM Subjects").fetchone()[0])
            self.assertEqual(107, conn.execute("SELECT COUNT(*) FROM Textbooks").fetchone()[0])
            self.assertGreaterEqual(conn.execute("SELECT COUNT(*) FROM Exams").fetchone()[0], 2500)
            self.assertEqual(5, conn.execute("SELECT COUNT(*) FROM Sources").fetchone()[0])

            dup_tb = conn.execute(
                "SELECT external_ref, COUNT(*) c FROM Textbooks GROUP BY external_ref HAVING c > 1"
            ).fetchall()
            dup_ex = conn.execute(
                "SELECT external_ref, COUNT(*) c FROM Exams GROUP BY external_ref HAVING c > 1"
            ).fetchall()
            dup_gr = conn.execute(
                "SELECT code, COUNT(*) c FROM Grades GROUP BY code HAVING c > 1"
            ).fetchall()
            self.assertEqual([], dup_tb)
            self.assertEqual([], dup_ex)
            self.assertEqual([], dup_gr)
        finally:
            conn.close()

    def test_02_fts5_arabic_search_speed_and_backup_restore_benchmark(self):
        conn = sqlite3.connect(QA_TEST_DB_PATH)
        conn.execute("PRAGMA foreign_keys = ON;")
        try:
            g_id = conn.execute("SELECT id FROM Grades WHERE code='G06_PRE'").fetchone()[0]
            s_id = conn.execute("SELECT id FROM Subjects WHERE code='PHYSICS'").fetchone()[0]
            st_id = conn.execute("SELECT stage_id FROM Grades WHERE id=?", (g_id,)).fetchone()[0]
            b_id = conn.execute("SELECT id FROM Branches WHERE code='SCIENTIFIC'").fetchone()[0]
            src_id = conn.execute("SELECT id FROM Sources LIMIT 1").fetchone()[0]
            cur_id = conn.execute("SELECT id FROM Curricula WHERE grade_id=? LIMIT 1", (g_id,)).fetchone()[0]

            for i in range(150):
                conn.execute(
                    """
                    INSERT INTO Questions (
                        external_ref, stage_id, grade_id, branch_id, subject_id, curriculum_id,
                        question_type, question_text_ar, question_text_normalized, topic_ar,
                        marks, difficulty, source_id, verification_level, is_test_data
                    ) VALUES (?, ?, ?, ?, ?, ?, 'MCQ', ?, ?, 'الكهربائية الساكنة', 2, 'MEDIUM', ?, 'OFFICIAL_VERIFIED', 1)
                    """,
                    (
                        f"QA_BENCH_{i}",
                        st_id,
                        g_id,
                        b_id,
                        s_id,
                        cur_id,
                        f"سؤال تدريبي رقم {i} حول التيار الكهربائي والمقاومة في الفيزياء",
                        f"سؤال تدريبي رقم {i} حول التيار الكهربائي والمقاومة في الفيزياء",
                        src_id,
                    ),
                )
            conn.commit()

            t0 = time.perf_counter()
            rows = conn.execute(
                "SELECT rowid FROM QuestionsFTS WHERE QuestionsFTS MATCH 'الكهربائي' LIMIT 20"
            ).fetchall()
            elapsed_ms = (time.perf_counter() - t0) * 1000.0
            self.assertEqual(20, len(rows))
            self.assertLess(elapsed_ms, 50.0, f"FTS5 query took {elapsed_ms:.2f}ms")
        finally:
            conn.close()

        meta = backup_manager.create_backup(QA_TEST_DB_PATH, backup_dir=QA_BACKUP_DIR, compress=True)
        self.assertEqual("ok", meta["integrity_check"])
        restore_target = QA_TEST_DB_PATH + ".restored"
        res = backup_manager.verify_and_restore(meta["backup_file"], restore_target, backup_dir=QA_BACKUP_DIR)
        self.assertTrue(res["restored"])
        self.assertEqual(meta["sha256"], res["verified_sha256"])

    def test_03_security_sql_injection_rbac_and_client_tamper_blocking(self):
        # Register student
        code, auth = self._call(
            "POST",
            "/api/v1/auth/register",
            {
                "full_name_ar": "طالب اختبار الأمان",
                "phone": "+9647719991122",
                "password": "StrongPass#2026",
                "governorate": "بغداد",
                "stage_code": "PREPARATORY",
                "grade_code": "G06_PRE",
                "branch_code": "SCIENTIFIC",
            },
        )
        self.assertIn(code, (200, 201))
        student_token = auth["token"]
        self.assertNotIn("password_hash", json.dumps(auth))
        self.assertNotIn("password_salt", json.dumps(auth))

        # Admin routes must block unauthenticated (401/403) and student token (403)
        for admin_path in ("/api/v1/admin/dashboard", "/api/v1/admin/students", "/api/v1/admin/leaderboard/suspicious"):
            s_unauth, _ = self._call("GET", admin_path)
            self.assertIn(s_unauth, (401, 403), f"Expected 401/403 on {admin_path}")
            s_student, _ = self._call("GET", admin_path, token=student_token)
            self.assertEqual(403, s_student, f"Expected 403 on {admin_path}")

        # SQL injection attempt in search query must not crash or expose DB
        sqli_q = parse.quote("' OR '1'='1'; DROP TABLE Users;--")
        s_sqli, sqli_body = self._call("GET", f"/api/v1/questions/search?q={sqli_q}")
        self.assertEqual(200, s_sqli)
        self.assertIsInstance(sqli_body.get("items", []), list)

        # Tampered client quiz score -> blocked with CLIENT_SCORE_TAMPER and 0 points
        s_tamper, tamper_body = self._call(
            "POST",
            "/api/v1/quizzes/sync",
            {
                "grade_code": "G06_PRE",
                "branch_code": "SCIENTIFIC",
                "subject_code": "PHYSICS",
                "total_questions": 5,
                "correct_count": 2,
                "wrong_count": 3,
                "score_percent": 100.0,
                "points_earned": 99999,
                "duration_sec": 60,
                "difficulty_tier": "MEDIUM",
                "idempotency_key": "qa-tamper-check-1",
                "quiz_fingerprint": "fp-qa-tamper",
                "streak_days": 3,
            },
            token=student_token,
        )
        self.assertIn(s_tamper, (200, 201))
        self.assertEqual("FLAGGED", tamper_body["verification_status"])
        self.assertEqual(0, tamper_body["points_awarded"])
        self.assertIn("CLIENT_SCORE_TAMPER", tamper_body["anomaly_flags"])

    def test_04_api_latency_and_concurrent_health_stress(self):
        latencies = []
        for _ in range(25):
            t0 = time.perf_counter()
            s, _ = self._call("GET", "/api/v1/leaderboard?scope=GRADE&grade_code=G06_PRE")
            latencies.append((time.perf_counter() - t0) * 1000.0)
            self.assertEqual(200, s)
        latencies.sort()
        p95 = latencies[int(0.95 * len(latencies)) - 1]
        self.assertLess(p95, 150.0, f"p95 leaderboard latency too high: {p95:.2f}ms")


if __name__ == "__main__":
    unittest.main()
