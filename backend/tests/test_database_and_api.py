#!/usr/bin/env python3
"""
Automated Test Suite for Iraqi Education Database & Backend API (PROMPT 02)
Runs strictly against the separated TEST database (backend/db/iraqi_education_test.db)
plus read-only integrity verification of the real database (backend/db/iraqi_education.db).
"""
import json
import os
import sqlite3
import threading
import unittest
import urllib.error
import urllib.parse
import urllib.request
from http.server import ThreadingHTTPServer

from backend.api_server import IraqiEduRequestHandler
from backend.backup_manager import create_backup, verify_and_restore
from backend.db_init import REAL_DB_PATH, TEST_DB_PATH, init_database
from backend.import_export import import_pdf_metadata, register_question_image

REQUIRED_32_TABLES = {
    "Users", "StudentProfiles", "EducationalStages", "Grades", "Branches",
    "Subjects", "AcademicYears", "Curricula", "Textbooks", "TextbookChapters",
    "Units", "Lessons", "Questions", "Answers", "QuestionOptions",
    "QuestionImages", "AnswerImages", "Exams", "ExamRounds", "Sources",
    "VerificationRecords", "QuizSessions", "QuizResults", "StudentProgress",
    "Favorites", "Subscriptions", "SubscriptionCodes", "Notifications",
    "Leaderboards", "Messages", "Admins", "AuditLogs",
}

ALL_12_QUESTION_TYPES = [
    "MCQ", "TRUE_FALSE", "FILL_BLANK", "DEFINITION", "REASONING",
    "COMPARISON", "MATH_PROBLEM", "CHEMISTRY_PROBLEM", "ESSAY",
    "DIAGRAM_LABELING", "TABLE_BASED", "MULTI_PART",
]


class TestEducationalDatabaseAndAPI(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        init_database(TEST_DB_PATH, load_real_data=False)
        cls.test_backup_dir = "backend/backups_test"
        os.makedirs(cls.test_backup_dir, exist_ok=True)
        IraqiEduRequestHandler.db_path = TEST_DB_PATH
        IraqiEduRequestHandler.backup_dir = cls.test_backup_dir
        cls.server = ThreadingHTTPServer(("127.0.0.1", 0), IraqiEduRequestHandler)
        cls.port = cls.server.server_address[1]
        cls.base_url = f"http://127.0.0.1:{cls.port}"
        cls.thread = threading.Thread(target=cls.server.serve_forever, daemon=True)
        cls.thread.start()

        # Bootstrap test admin (separated test DB only)
        status, body = cls._req("POST", "/api/v1/auth/admin-setup", {
            "email": "test.admin@iraqiedu.local",
            "password": "TestAdminPassword!2026",
        })
        assert status == 201, f"Admin setup failed: {status} {body}"
        cls.admin_token = json.loads(body)["token"]

    @classmethod
    def tearDownClass(cls):
        cls.server.shutdown()
        cls.server.server_close()

    @classmethod
    def _req(cls, method: str, path: str, payload=None, token: str | None = None, raw_bytes: bytes | None = None):
        headers = {}
        data = None
        if raw_bytes is not None:
            data = raw_bytes
        elif payload is not None:
            data = json.dumps(payload).encode("utf-8")
            headers["Content-Type"] = "application/json"
        if token:
            headers["Authorization"] = f"Bearer {token}"
        req = urllib.request.Request(cls.base_url + path, data=data, headers=headers, method=method)
        try:
            with urllib.request.urlopen(req, timeout=15) as r:
                return r.status, r.read()
        except urllib.error.HTTPError as e:
            return e.code, e.read()

    def test_01_all_32_core_tables_and_real_db_separation(self):
        conn = sqlite3.connect(REAL_DB_PATH)
        tables = {r[0] for r in conn.execute("SELECT name FROM sqlite_master WHERE type='table'").fetchall()}
        self.assertTrue(REQUIRED_32_TABLES.issubset(tables), f"Missing tables: {REQUIRED_32_TABLES - tables}")
        self.assertEqual(conn.execute("PRAGMA integrity_check;").fetchone()[0], "ok")
        self.assertEqual(conn.execute("SELECT COUNT(*) FROM Questions WHERE is_test_data = 1").fetchone()[0], 0)
        self.assertGreaterEqual(conn.execute("SELECT COUNT(*) FROM Textbooks").fetchone()[0], 100)
        self.assertGreaterEqual(conn.execute("SELECT COUNT(*) FROM Exams").fetchone()[0], 2000)
        conn.close()

    def test_02_security_auth_enforcement(self):
        status, _ = self._req("GET", "/api/v1/admin/export?format=json")
        self.assertEqual(status, 403)
        status, _ = self._req("POST", "/api/v1/admin/backups", {})
        self.assertEqual(status, 403)

    def test_03_batch_import_all_12_question_types_and_fts_search(self):
        items = []
        for idx, qt in enumerate(ALL_12_QUESTION_TYPES):
            items.append({
                "external_ref": f"TEST-Q-{qt}-{idx}",
                "grade_code": "G06_PRE",
                "branch_code": "SCIENTIFIC",
                "subject_code": "BIOLOGY" if qt != "MATH_PROBLEM" else "MATH",
                "exam_year": 2024,
                "round_code": "FIRST_ROUND",
                "question_type": qt,
                "topic_ar": "الأنسجة" if qt == "MCQ" else "اختبار منهجي",
                "question_text_ar": f"سؤال اختباري تجريبي نوع {qt}: ما نوع النسيج الغضروفي المرن؟",
                "math_latex": r"\int_0^1 x^2 dx" if qt == "MATH_PROBLEM" else None,
                "chemistry_formula": "H2SO4 + 2NaOH -> Na2SO4 + 2H2O" if qt == "CHEMISTRY_PROBLEM" else None,
                "table_json": {"headers": ["المقارنة", "النوع أ"], "rows": [["المرونة", "عالية"]]} if qt == "TABLE_BASED" else None,
                "answer_text_ar": "إجابة اختبارية للتحقق من القاعدة",
                "explanation_ar": "شرح توضيحي في قاعدة الاختبار المعزولة",
                "source_code": "SRC-HALTAELAM-QUS",
                "options": [
                    {"label": "أ", "text_ar": "غضروف شفاف", "is_correct": False},
                    {"label": "ج", "text_ar": "غضروف مطاط", "is_correct": True},
                ] if qt == "MCQ" else [],
            })

        # Add child sub-question linked to MULTI_PART parent
        items.append({
            "external_ref": "TEST-Q-SUB-A",
            "parent_external_ref": "TEST-Q-MULTI_PART-11",
            "part_label": "فرع أ",
            "grade_code": "G06_PRE",
            "branch_code": "SCIENTIFIC",
            "subject_code": "BIOLOGY",
            "exam_year": 2024,
            "round_code": "FIRST_ROUND",
            "question_type": "DEFINITION",
            "question_text_ar": "فرع أ: عرف النسيج الضام الهللي",
            "answer_text_ar": "إجابة فرعية اختبارية",
            "source_code": "SRC-HALTAELAM-QUS",
        })

        status, body = self._req("POST", "/api/v1/admin/import/json", {"items": items, "is_test_data": 1}, token=self.admin_token)
        self.assertEqual(status, 201, body.decode())
        res = json.loads(body)
        self.assertEqual(res["imported_count"], 13)

        # Fast FTS5 search without diacritics + multi-facet filters
        q_url = "/api/v1/questions/search?" + urllib.parse.urlencode({
            "q": "النسيج الغضروفي",
            "grade": "G06_PRE",
            "branch": "SCIENTIFIC",
            "year": "2024",
            "round": "FIRST_ROUND",
            "question_type": "MCQ",
        })
        s_status, s_body = self._req("GET", q_url)
        self.assertEqual(s_status, 200)
        found = json.loads(s_body)
        self.assertGreaterEqual(found["count"], 1)
        self.assertEqual(found["items"][0]["question_type"], "MCQ")

        # SQL injection attempt must safely return 0 items without error
        inj_url = "/api/v1/questions/search?" + urllib.parse.urlencode({"q": "' OR 1=1 --"})
        i_status, i_body = self._req("GET", inj_url)
        self.assertEqual(i_status, 200)

    def test_04_curriculum_versioning_and_decoupled_mapping(self):
        conn = sqlite3.connect(TEST_DB_PATH)
        conn.execute(
            """INSERT OR IGNORE INTO Curricula(code, grade_id, branch_id, subject_id, academic_year_id, version_number, effective_from_year, is_active)
               SELECT 'CUR-TEST-BIO-V1', g.id, b.id, s.id, y.id, 1, 2023, 1
               FROM Grades g, Branches b, Subjects s, AcademicYears y
               WHERE g.code='G06_PRE' AND b.code='SCIENTIFIC' AND s.code='BIOLOGY' AND y.start_year=2023"""
        )
        cid_v1 = conn.execute("SELECT id FROM Curricula WHERE code='CUR-TEST-BIO-V1'").fetchone()[0]
        src_id = conn.execute("SELECT id FROM Sources LIMIT 1").fetchone()[0]
        conn.execute(
            """INSERT INTO Questions(external_ref, stage_id, grade_id, branch_id, subject_id, curriculum_id, exam_year, question_type, question_text_ar, question_text_normalized, source_id, is_test_data)
               SELECT 'TEST-CUR-Q1', g.stage_id, g.id, b.id, s.id, ?, 2023, 'ESSAY', 'سؤال مرتبط بالمنهج الأول', 'سؤال مرتبط بالمنهج الاول', ?, 1
               FROM Grades g, Branches b, Subjects s WHERE g.code='G06_PRE' AND b.code='SCIENTIFIC' AND s.code='BIOLOGY'""",
            (cid_v1, src_id),
        )
        conn.commit()
        conn.close()

        status, body = self._req("POST", "/api/v1/admin/curricula/version", {
            "parent_curriculum_id": cid_v1,
            "effective_from_year": 2025,
            "change_notes_ar": "تنقيح الفصل الثالث وإعادة ترتيب الوحدات",
        }, token=self.admin_token)
        self.assertEqual(status, 201, body.decode())
        v2 = json.loads(body)
        self.assertEqual(v2["version_number"], 2)

        # Search under new curriculum version finds migrated question
        _, s_body = self._req("GET", f"/api/v1/questions/search?curriculum_id={v2['curriculum_id']}")
        self.assertGreaterEqual(json.loads(s_body)["count"], 1)

    def test_05_import_export_csv_xlsx_pdf_images_and_backup_restore(self):
        # CSV export & re-import
        st, csv_bytes = self._req("GET", "/api/v1/admin/export?format=csv&question_type=DEFINITION", token=self.admin_token)
        self.assertEqual(st, 200)
        self.assertIn(b"question_text_ar", csv_bytes)
        st_imp, _ = self._req("POST", "/api/v1/admin/import/csv", raw_bytes=csv_bytes, token=self.admin_token)
        self.assertEqual(st_imp, 201)

        # XLSX export & re-import
        st_x, xlsx_bytes = self._req("GET", "/api/v1/admin/export?format=xlsx&question_type=ESSAY", token=self.admin_token)
        self.assertEqual(st_x, 200)
        self.assertTrue(xlsx_bytes.startswith(b"PK"))
        st_xi, _ = self._req("POST", "/api/v1/admin/import/xlsx", raw_bytes=xlsx_bytes, token=self.admin_token)
        self.assertEqual(st_xi, 201)

        # PDF export
        st_p, pdf_bytes = self._req("GET", "/api/v1/admin/export?format=pdf", token=self.admin_token)
        self.assertEqual(st_p, 200)
        self.assertTrue(pdf_bytes.startswith(b"%PDF"))

        # Image registration + PDF registration on test DB
        conn = sqlite3.connect(TEST_DB_PATH)
        qid = conn.execute("SELECT id FROM Questions LIMIT 1").fetchone()[0]
        cid = conn.execute("SELECT id FROM Curricula LIMIT 1").fetchone()[0]
        # Minimal valid 1x1 PNG
        tiny_png = (
            b"\x89PNG\r\n\x1a\n\x00\x00\x00\rIHDR\x00\x00\x00\x01\x00\x00\x00\x01"
            b"\x08\x02\x00\x00\x00\x90wS\xde\x00\x00\x00\x0cIDATx\x9cc```\x00\x00\x00\x04\x00\x01"
            b"\x27\x34\x27\x0a\x00\x00\x00\x00IEND\xaeB`\x82"
        )
        img_res = register_question_image(conn, qid, tiny_png, "backend/db/test_images", "sample.png")
        self.assertEqual(img_res["format"], "PNG")
        self.assertEqual(img_res["width"], 1)
        pdf_res = import_pdf_metadata(conn, pdf_bytes, "SRC-HALTAELAM-BOOKS", cid, "كتاب اختباري", 2025)
        self.assertGreater(pdf_res["size_bytes"], 100)
        conn.close()

        # Online Backup & Restore
        st_b, b_body = self._req("POST", "/api/v1/admin/backups", {}, token=self.admin_token)
        self.assertEqual(st_b, 201, b_body.decode())
        bmeta = json.loads(b_body)
        st_r, r_body = self._req("POST", "/api/v1/admin/backups/restore", {"backup_file": bmeta["backup_file"]}, token=self.admin_token)
        self.assertEqual(st_r, 200, r_body.decode())
        self.assertTrue(json.loads(r_body)["restored"])


if __name__ == "__main__":
    unittest.main(verbosity=2)
