#!/usr/bin/env python3
"""
Automated Integration Test Suite for PROMPT 08:
  - Migration 004 (OcrJobs & SyncCheckpoints)
  - Automated OCR pipeline & strict non-fabrication (NEEDS_REVIEW + is_official_model_answer=0)
  - Student sync REST endpoints (register, login, published questions, plans, voucher redeem, quiz sync,
    anonymized leaderboard without PII leak, notifications, two-way chats, OCR requests)
  - OpenAPI 3.1.0 spec validation
Runs strictly against separated TEST database (backend/db/iraqi_education_test.db).
"""
import json
import os
import sqlite3
import tempfile
import threading
import unittest
import urllib.error
import urllib.request
from http.server import ThreadingHTTPServer
from pathlib import Path

from backend.api_server import IraqiEduRequestHandler, _MIGRATED_DB_PATHS
from backend.db_init import TEST_DB_PATH, init_database
from backend.ocr_pipeline import (
    compute_file_sha256,
    enqueue_ocr_job,
    inspect_image_dimensions,
    promote_ocr_job_to_question,
    run_ocr_on_job,
)

# Valid 1x1 transparent PNG bytes for dimension/SHA-256 inspection tests
SAMPLE_PNG_1X1 = (
    b"\x89PNG\r\n\x1a\n\x00\x00\x00\rIHDR\x00\x00\x00\x01\x00\x00\x00\x01"
    b"\x08\x06\x00\x00\x00\x1f\x15c4\x00\x00\x00\nIDATx\x9cc\x00\x01\x00"
    b"\x00\x05\x00\x01\r\n-\xb4\x00\x00\x00\x00IEND\xaeB`\x82"
)


class TestOcrPipelineAndStudentSync(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        _MIGRATED_DB_PATHS.discard(os.path.abspath(TEST_DB_PATH))
        init_database(TEST_DB_PATH, load_real_data=False)
        cls.test_backup_dir = "backend/backups_test_p8"
        os.makedirs(cls.test_backup_dir, exist_ok=True)
        IraqiEduRequestHandler.db_path = TEST_DB_PATH
        IraqiEduRequestHandler.backup_dir = cls.test_backup_dir
        cls.server = ThreadingHTTPServer(("127.0.0.1", 0), IraqiEduRequestHandler)
        cls.port = cls.server.server_address[1]
        cls.base_url = f"http://127.0.0.1:{cls.port}"
        cls.thread = threading.Thread(target=cls.server.serve_forever, daemon=True)
        cls.thread.start()

        status, body = cls._req("POST", "/api/v1/auth/admin-setup", {
            "email": "ocr.admin@iraqiedu.local",
            "password": "AdminStrongPassword2026!",
            "display_name_ar": "مشرف OCR والمحتوى",
        })
        assert status == 201, f"Admin setup failed: {status} {body}"
        cls.admin_token = json.loads(body)["token"]

    @classmethod
    def tearDownClass(cls):
        cls.server.shutdown()
        cls.server.server_close()

    @classmethod
    def _req(cls, method: str, path: str, payload=None, token: str | None = None):
        data = None
        headers = {}
        if payload is not None:
            data = json.dumps(payload, ensure_ascii=False).encode("utf-8")
            headers["Content-Type"] = "application/json"
        if token:
            headers["Authorization"] = f"Bearer {token}"
        req = urllib.request.Request(cls.base_url + path, data=data, method=method, headers=headers)
        try:
            with urllib.request.urlopen(req, timeout=10) as resp:
                return resp.status, resp.read().decode("utf-8")
        except urllib.error.HTTPError as e:
            return e.code, e.read().decode("utf-8")

    def test_01_ocr_pipeline_inspect_run_and_non_fabrication_promote(self):
        with tempfile.TemporaryDirectory() as tmpdir:
            scan_path = Path(tmpdir) / "ministerial_sample.png"
            scan_path.write_bytes(SAMPLE_PNG_1X1)
            w, h = inspect_image_dimensions(scan_path)
            self.assertEqual((w, h), (1, 1))
            digest = compute_file_sha256(scan_path)
            self.assertEqual(len(digest), 64)

            conn = sqlite3.connect(TEST_DB_PATH)
            conn.row_factory = sqlite3.Row
            try:
                job = enqueue_ocr_job(conn, source_path=str(scan_path))
                self.assertEqual(job["status"], "QUEUED")
                processed = run_ocr_on_job(conn, job["id"])
                self.assertEqual(processed["status"], "NEEDS_REVIEW")
                self.assertEqual(processed["sha256"], digest)
                self.assertEqual((processed["width"], processed["height"]), (1, 1))
                self.assertIn("مسودة", processed["extracted_text_ar"])

                admin_row = conn.execute("SELECT id, user_id FROM Admins LIMIT 1").fetchone()
                promoted = promote_ocr_job_to_question(
                    conn=conn,
                    job_id=job["id"],
                    admin_id=admin_row["id"],
                    admin_user_id=admin_row["user_id"],
                    subject_code="PHYSICS",
                    grade_code="G06_PRE",
                    question_text_ar="احسب السعة المكافئة لمجموعتي متسعات.",
                )
                self.assertEqual(promoted["verification_level"], "NEEDS_REVIEW")
                self.assertFalse(promoted["is_official_model_answer"])

                q_row = conn.execute("SELECT verification_level FROM Questions WHERE id = ?", (promoted["question_id"],)).fetchone()
                a_row = conn.execute("SELECT is_official_model_answer, verification_level FROM Answers WHERE question_id = ?", (promoted["question_id"],)).fetchone()
                self.assertEqual(q_row["verification_level"], "NEEDS_REVIEW")
                self.assertEqual(a_row["is_official_model_answer"], 0)
                self.assertEqual(a_row["verification_level"], "NEEDS_REVIEW")
            finally:
                conn.close()

    def test_02_admin_ocr_http_endpoints_and_missing_file_failure(self):
        with tempfile.TemporaryDirectory() as tmpdir:
            scan_path = Path(tmpdir) / "exam_scan.png"
            scan_path.write_bytes(SAMPLE_PNG_1X1)
            st, body = self._req(
                "POST",
                "/api/v1/admin/ocr/jobs/enqueue",
                {"source_path": str(scan_path), "run_immediately": False},
                token=self.admin_token,
            )
            self.assertEqual(st, 201, body)
            job_id = json.loads(body)["job"]["id"]

            # Missing file fails safely without crashing
            st_m, body_m = self._req(
                "POST",
                "/api/v1/admin/ocr/jobs/enqueue",
                {"source_path": str(Path(tmpdir) / "does_not_exist.png"), "run_immediately": True},
                token=self.admin_token,
            )
            self.assertEqual(st_m, 201, body_m)
            self.assertEqual(json.loads(body_m)["job"]["status"], "FAILED")

            st_b, body_b = self._req("POST", "/api/v1/admin/ocr/jobs/run-batch", {"limit": 10}, token=self.admin_token)
            self.assertEqual(st_b, 200, body_b)

            st_p, body_p = self._req(
                "POST",
                f"/api/v1/admin/ocr/jobs/{job_id}/promote",
                {"grade_code": "G06_PRE", "branch_code": "SCIENTIFIC", "subject_code": "CHEMISTRY"},
                token=self.admin_token,
            )
            self.assertEqual(st_p, 201, body_p)
            self.assertEqual(json.loads(body_p)["verification_level"], "NEEDS_REVIEW")

            st_l, body_l = self._req("GET", "/api/v1/admin/ocr/jobs", token=self.admin_token)
            self.assertEqual(st_l, 200, body_l)
            self.assertGreaterEqual(len(json.loads(body_l)["items"]), 2)

    def test_03_student_sync_flow_redeem_leaderboard_chats_notifications(self):
        # 1. Register student
        st, reg_body = self._req("POST", "/api/v1/auth/register", {
            "email": "ali.student@iraqiedu.local",
            "phone": "07701234567",
            "password": "StudentPass!2026",
            "full_name_ar": "علي محمد العراقي",
            "governorate_ar": "بغداد",
            "grade_code": "G06_PRE",
            "branch_code": "SCIENTIFIC",
        })
        self.assertEqual(st, 201, reg_body)
        reg = json.loads(reg_body)
        student_token = reg["token"]
        student_uid = reg["user_id"]

        # 2. Fetch plans + Admin generates code + Student redeems once (fails on replay)
        st_plans, plans_body = self._req("GET", "/api/v1/subscriptions/plans")
        self.assertEqual(st_plans, 200, plans_body)
        self.assertGreaterEqual(len(json.loads(plans_body)["items"]), 1)

        st_gen, gen_body = self._req(
            "POST",
            "/api/v1/admin/subscriptions/codes/generate",
            {"plan_code": "PLUS_YEARLY", "count": 1},
            token=self.admin_token,
        )
        self.assertEqual(st_gen, 201, gen_body)
        code = json.loads(gen_body)["codes"][0]

        st_red, red_body = self._req("POST", "/api/v1/subscriptions/redeem", {"code": code}, token=student_token)
        self.assertEqual(st_red, 200, red_body)
        self.assertTrue(json.loads(red_body)["activated"])

        st_dup, _ = self._req("POST", "/api/v1/subscriptions/redeem", {"code": code}, token=student_token)
        self.assertEqual(st_dup, 404)

        # 3. Sync quiz result & check privacy-safe leaderboard (must never leak email/phone)
        st_sync, sync_body = self._req("POST", "/api/v1/quizzes/sync", {
            "mode": "CUSTOM",
            "grade_code": "G06_PRE",
            "branch_code": "SCIENTIFIC",
            "subject_code": "PHYSICS",
            "total_questions": 10,
            "correct_count": 9,
            "wrong_count": 1,
            "skipped_count": 0,
            "score_percent": 90.0,
            "points_earned": 120,
            "duration_sec": 310,
            "is_ranked": True,
            "device_id": "robolectric-pixel",
        }, token=student_token)
        self.assertEqual(st_sync, 201, sync_body)
        self.assertGreaterEqual(json.loads(sync_body)["total_points"], 120)

        st_lb, lb_body = self._req("GET", "/api/v1/leaderboard?scope=IRAQ")
        self.assertEqual(st_lb, 200, lb_body)
        self.assertNotIn("07701234567", lb_body)
        self.assertNotIn("ali.student@iraqiedu.local", lb_body)
        self.assertIn("علي محمد العراقي", lb_body)

        # 4. Notifications & two-way chat round-trip + student OCR request
        self._req("POST", "/api/v1/admin/notifications/send", {
            "target_scope": "STUDENT",
            "target_user_id": student_uid,
            "title_ar": "تنبيه مراجعة",
            "body_ar": "أحسنت في اختبار الفيزياء!",
        }, token=self.admin_token)
        st_n, n_body = self._req("GET", "/api/v1/student/notifications", token=student_token)
        self.assertEqual(st_n, 200, n_body)
        self.assertGreaterEqual(len(json.loads(n_body)["items"]), 1)

        st_c1, c1_body = self._req("POST", "/api/v1/student/chats", {"body_ar": "أحتاج شرح مسألة المتسعات"}, token=student_token)
        self.assertEqual(st_c1, 201, c1_body)
        st_c2, c2_body = self._req("GET", "/api/v1/student/chats", token=student_token)
        self.assertEqual(st_c2, 200, c2_body)
        self.assertIn("المتسعات", c2_body)

        st_ocr, ocr_body = self._req("POST", "/api/v1/student/ocr-requests", {"source_path": "data/raw/exams/sample.png"}, token=student_token)
        self.assertEqual(st_ocr, 201, ocr_body)
        self.assertEqual(json.loads(ocr_body)["job"]["status"], "QUEUED")

        st_pub, _ = self._req("GET", "/api/v1/questions/published?grade=G06_PRE")
        self.assertEqual(st_pub, 200)

    def test_04_openapi_spec_present_and_complete(self):
        spec_path = Path("contracts/openapi/v1/api-spec.yaml")
        self.assertTrue(spec_path.exists())
        content = spec_path.read_text(encoding="utf-8")
        self.assertIn("openapi: 3.1.0", content)
        for endpoint in (
            "/api/v1/auth/register:",
            "/api/v1/questions/published:",
            "/api/v1/subscriptions/redeem:",
            "/api/v1/leaderboard:",
            "/api/v1/quizzes/sync:",
            "/api/v1/student/ocr-requests:",
            "/api/v1/admin/ocr/jobs:",
        ):
            self.assertIn(endpoint, content)


if __name__ == "__main__":
    unittest.main()
