#!/usr/bin/env python3
"""
Automated Integration & RBAC Test Suite for the Admin Control Center (PROMPT 07).
Runs strictly against the isolated TEST database (backend/db/iraqi_education_test.db)
and an isolated temporary PDF upload directory.
"""
import base64
import json
import os
import shutil
import sqlite3
import threading
import unittest
import urllib.error
import urllib.parse
import urllib.request
from http.server import ThreadingHTTPServer

from backend.api_server import IraqiEduRequestHandler, hash_password, open_db
from backend.db_init import REAL_DB_PATH, TEST_DB_PATH, init_database


class TestAdminControlCenter(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        init_database(TEST_DB_PATH, load_real_data=False)
        cls.test_backup_dir = "backend/backups_test_p07"
        cls.test_upload_pdf_dir = "backend/uploads_test_p07/pdfs"
        os.makedirs(cls.test_backup_dir, exist_ok=True)
        os.makedirs(cls.test_upload_pdf_dir, exist_ok=True)

        IraqiEduRequestHandler.db_path = TEST_DB_PATH
        IraqiEduRequestHandler.backup_dir = cls.test_backup_dir
        IraqiEduRequestHandler.upload_pdf_dir = cls.test_upload_pdf_dir

        cls.server = ThreadingHTTPServer(("127.0.0.1", 0), IraqiEduRequestHandler)
        cls.port = cls.server.server_address[1]
        cls.base_url = f"http://127.0.0.1:{cls.port}"
        cls.thread = threading.Thread(target=cls.server.serve_forever, daemon=True)
        cls.thread.start()

        # 1. Verify initial setup status and claim Super Admin account
        st_status, st_body = cls._req("GET", "/api/v1/auth/status")
        assert st_status == 200 and json.loads(st_body)["needs_initial_setup"] is True

        status, body = cls._req("POST", "/api/v1/auth/admin-setup", {
            "email": "super.admin@iraqiedu.iq",
            "password": "SuperStrongPassword!2026",
            "display_name_ar": "المدير العام للمنصة",
        })
        assert status == 201, f"Super admin setup failed: {status} {body}"
        cls.super_token = json.loads(body)["token"]

        # Seed sample students & quiz history into TEST DB (never touch REAL_DB_PATH)
        conn = open_db(TEST_DB_PATH)
        g_id = conn.execute("SELECT id FROM Grades WHERE code='G06_PRE'").fetchone()[0]
        b_id = conn.execute("SELECT id FROM Branches WHERE code='SCIENTIFIC'").fetchone()[0]
        s_id = conn.execute("SELECT id FROM Subjects WHERE code='PHYSICS'").fetchone()[0]
        pw_hash = hash_password("StudentPass!2026")
        with conn:
            c1 = conn.execute(
                "INSERT INTO Users(email, phone, password_hash, role, is_active) VALUES ('student.ali@test.iq', '07701234567', ?, 'STUDENT', 1)",
                (pw_hash,),
            )
            cls.student_id = c1.lastrowid
            conn.execute(
                """INSERT INTO StudentProfiles(user_id, full_name_ar, governorate_ar, active_grade_id, active_branch_id, total_points, streak_days)
                   VALUES (?, 'علي حسين الكاظمي', 'بغداد', ?, ?, 320, 5)""",
                (cls.student_id, g_id, b_id),
            )
            c2 = conn.execute(
                "INSERT INTO Users(email, phone, password_hash, role, is_active) VALUES ('student.zainab@test.iq', '07809876543', ?, 'STUDENT', 1)",
                (pw_hash,),
            )
            cls.student2_id = c2.lastrowid
            conn.execute(
                """INSERT INTO StudentProfiles(user_id, full_name_ar, governorate_ar, active_grade_id, active_branch_id, total_points, streak_days)
                   VALUES (?, 'زينب محمد البصري', 'البصرة', ?, ?, 450, 8)""",
                (cls.student2_id, g_id, b_id),
            )
            qs_cur = conn.execute(
                "INSERT INTO QuizSessions(user_id, mode, grade_id, branch_id, subject_id, question_count, status) VALUES (?, 'CUSTOM', ?, ?, ?, 10, 'SUBMITTED')",
                (cls.student_id, g_id, b_id, s_id),
            )
            conn.execute(
                "INSERT INTO QuizResults(quiz_session_id, user_id, total_questions, correct_count, wrong_count, score_percent, points_earned, duration_sec) VALUES (?, ?, 10, 9, 1, 90.0, 90, 340)",
                (qs_cur.lastrowid, cls.student_id),
            )
            # Student-initiated support message
            conn.execute(
                "INSERT INTO Messages(thread_id, sender_user_id, thread_type, body_ar) VALUES (?, ?, 'SUPPORT', 'أحتاج المساعدة في تفعيل اشتراك السادس العلمي')",
                (f"support_u{cls.student_id}", cls.student_id),
            )
        conn.close()

    @classmethod
    def tearDownClass(cls):
        cls.server.shutdown()
        cls.server.server_close()
        shutil.rmtree(cls.test_backup_dir, ignore_errors=True)
        shutil.rmtree("backend/uploads_test_p07", ignore_errors=True)

    @classmethod
    def _req(cls, method: str, path: str, payload=None, token: str | None = None):
        headers = {}
        data = None
        if payload is not None:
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

    def _create_staff_and_login(self, email: str, role: str, name_ar: str) -> str:
        pw = "StaffPass!2026"
        st, body = self._req("POST", "/api/v1/admin/staff", {
            "email": email,
            "password": pw,
            "display_name_ar": name_ar,
            "admin_role": role,
        }, token=self.super_token)
        self.assertEqual(st, 201, body.decode())
        lst, lbody = self._req("POST", "/api/v1/auth/login", {"email": email, "password": pw})
        self.assertEqual(lst, 200, lbody.decode())
        data = json.loads(lbody)
        self.assertEqual(data["admin_role"], role)
        return data["token"]

    def test_01_web_portal_static_serving_and_path_traversal_blocked(self):
        for route, expected_bytes in [
            ("/", b"dir=\"rtl\""),
            ("/admin", b"IRAQI EDU ADMIN"),
            ("/admin/styles.css", b"--teal:"),
            ("/admin/app.js", b"initAuthScreen"),
        ]:
            st, body = self._req("GET", route)
            self.assertEqual(st, 200, f"Failed static route {route}")
            self.assertIn(expected_bytes, body)

        # Path traversal attempt must fail safely
        st_bad, _ = self._req("GET", "/api/v1/uploads/pdfs/..%2F..%2Fapi_server.py")
        self.assertIn(st_bad, (403, 404))

    def test_02_five_rbac_roles_and_permission_enforcement(self):
        # Super Admin cannot be overwritten once claimed
        st_dup, _ = self._req("POST", "/api/v1/auth/admin-setup", {
            "email": "attacker@evil.iq",
            "password": "Password!9999",
        })
        self.assertEqual(st_dup, 409)

        cm_tok = self._create_staff_and_login("cm@iraqiedu.iq", "CONTENT_MANAGER", "مدير المحتوى")
        tr_tok = self._create_staff_and_login("reviewer@iraqiedu.iq", "TEACHER_REVIEWER", "المدرس المراجع")
        sup_tok = self._create_staff_and_login("support@iraqiedu.iq", "SUPPORT", "الدعم الفني")
        fin_tok = self._create_staff_and_login("finance@iraqiedu.iq", "FINANCIAL_ADMIN", "المدير المالي")

        # Support cannot set subscription pricing or manage curriculum -> 403
        st1, _ = self._req("POST", "/api/v1/admin/subscriptions/plans", {
            "plan_code": "PLUS_MONTHLY", "title_ar": "شهري", "price_iqd": 1, "duration_days": 30,
        }, token=sup_tok)
        self.assertEqual(st1, 403)

        st2, _ = self._req("POST", "/api/v1/admin/subjects", {
            "code": "HACK_SUBJ", "name_ar": "مادة غير مصرح بها",
        }, token=sup_tok)
        self.assertEqual(st2, 403)

        # Financial Admin cannot author curriculum or ban students -> 403
        st3, _ = self._req("POST", "/api/v1/admin/grades", {
            "stage_code": "PRIMARY", "code": "G01_PRI", "name_ar": "الأول الابتدائي",
        }, token=fin_tok)
        self.assertEqual(st3, 403)

        st4, _ = self._req("POST", f"/api/v1/admin/students/{self.student_id}/ban", {}, token=fin_tok)
        self.assertEqual(st4, 403)

        # Teacher/Reviewer can create a question & approve content, but CANNOT publish or create staff
        st5, q_body = self._req("POST", "/api/v1/admin/questions", {
            "grade_code": "G06_PRE",
            "branch_code": "SCIENTIFIC",
            "subject_code": "PHYSICS",
            "question_type": "DEFINITION",
            "question_text_ar": "عرف سعة المتسعة ذات الصفيحتين المتوازيتين.",
            "answer_text_ar": "نسبة الشحنة المختزنة إلى فرق الجهد الكهربائي.",
            "source_code": "SRC-HALTAELAM-QUS",
        }, token=tr_tok)
        self.assertEqual(st5, 201, q_body.decode())
        wf_id = json.loads(q_body)["workflow_item_id"]

        st6, _ = self._req("POST", f"/api/v1/admin/content-queue/{wf_id}/transition", {
            "to_status": "PUBLISHED",
        }, token=tr_tok)
        self.assertEqual(st6, 403)  # Teacher/Reviewer lacks content.publish

        # Content Manager CAN publish
        st7, pub_body = self._req("POST", f"/api/v1/admin/content-queue/{wf_id}/transition", {
            "to_status": "PUBLISHED",
            "notes_ar": "تمت مطابقة الحل النموذجي الوزاري",
        }, token=cm_tok)
        self.assertEqual(st7, 200, pub_body.decode())
        self.assertEqual(json.loads(pub_body)["to_status"], "PUBLISHED")

    def test_03_curriculum_authoring_pdf_upload_and_6_state_workflow(self):
        # Add grade, subject, curriculum, textbook, chapter
        st_g, _ = self._req("POST", "/api/v1/admin/grades", {
            "stage_code": "PRIMARY", "code": "G05_PRI", "name_ar": "الخامس الابتدائي", "is_active": True,
        }, token=self.super_token)
        self.assertEqual(st_g, 201)

        st_s, _ = self._req("POST", "/api/v1/admin/subjects", {
            "code": "ASTRONOMY", "name_ar": "علم الفلك", "name_en": "Astronomy",
        }, token=self.super_token)
        self.assertEqual(st_s, 201)

        st_c, c_body = self._req("POST", "/api/v1/admin/curricula", {
            "grade_code": "G05_PRI", "branch_code": "GENERAL", "subject_code": "ASTRONOMY", "effective_from_year": 2026,
        }, token=self.super_token)
        self.assertEqual(st_c, 201, c_body.decode())
        cur_id = json.loads(c_body)["id"]

        st_tb, tb_body = self._req("POST", "/api/v1/admin/textbooks", {
            "curriculum_id": cur_id,
            "grade_code": "G05_PRI",
            "subject_code": "ASTRONOMY",
            "title_ar": "كتاب مبادئ الفلك — الخامس الابتدائي",
            "edition_year": 2026,
        }, token=self.super_token)
        self.assertEqual(st_tb, 201, tb_body.decode())
        tb_id = json.loads(tb_body)["id"]

        st_ch, _ = self._req("POST", f"/api/v1/admin/textbooks/{tb_id}/chapters", {
            "chapter_number": 1, "title_ar": "الفصل الأول: المجموعة الشمسية", "start_page": 4, "end_page": 22,
        }, token=self.super_token)
        self.assertEqual(st_ch, 201)

        # Non-PDF rejection
        st_bad_pdf, _ = self._req("POST", "/api/v1/admin/textbooks/upload-pdf", {
            "textbook_id": tb_id, "filename": "fake.pdf", "pdf_base64": base64.b64encode(b"NOT_A_PDF").decode(),
        }, token=self.super_token)
        self.assertEqual(st_bad_pdf, 400)

        # Valid PDF upload & retrieval
        sample_pdf = b"%PDF-1.4\n1 0 obj<<>>endobj\ntrailer<<>>\n%%EOF\n"
        st_pdf, pdf_body = self._req("POST", "/api/v1/admin/textbooks/upload-pdf", {
            "textbook_id": tb_id, "filename": "astronomy_g5.pdf", "pdf_base64": base64.b64encode(sample_pdf).decode(),
        }, token=self.super_token)
        self.assertEqual(st_pdf, 201, pdf_body.decode())
        pdf_url = json.loads(pdf_body)["pdf_url"]
        st_dl, dl_bytes = self._req("GET", pdf_url)
        self.assertEqual(st_dl, 200)
        self.assertTrue(dl_bytes.startswith(b"%PDF-"))

        # Locate workflow item created for textbook and drive all 6 statuses
        _, q_body = self._req("GET", "/api/v1/admin/content-queue?entity_type=TEXTBOOK", token=self.super_token)
        tb_wf = next(it for it in json.loads(q_body)["items"] if it["entity_id"] == tb_id)
        self.assertEqual(tb_wf["workflow_status"], "NEW")
        wf_id = tb_wf["id"]

        for target in ["PROCESSING", "NEEDS_REVIEW", "REJECTED", "APPROVED", "PUBLISHED"]:
            st_t, tr_b = self._req("POST", f"/api/v1/admin/content-queue/{wf_id}/transition", {
                "to_status": target,
                "notes_ar": f"انتقال اختباري إلى {target}",
            }, token=self.super_token)
            self.assertEqual(st_t, 200, tr_b.decode())

        st_h, h_body = self._req("GET", f"/api/v1/admin/content-queue/{wf_id}/history", token=self.super_token)
        self.assertEqual(st_h, 200)
        self.assertGreaterEqual(len(json.loads(h_body)["items"]), 5)

        # Source review
        _, src_body = self._req("GET", "/api/v1/admin/sources", token=self.super_token)
        src_id = json.loads(src_body)["items"][0]["id"]
        st_sr, _ = self._req("POST", "/api/v1/admin/sources/review", {
            "source_id": src_id, "classification": "مصدر رسمي", "notes_ar": "معتمد رسمياً",
        }, token=self.super_token)
        self.assertEqual(st_sr, 200)

    def test_04_students_subscriptions_notifications_chats_dashboard_and_audit(self):
        # Student search, view, ban, reactivate
        st_s, s_body = self._req("GET", "/api/v1/admin/students?q=%D8%B9%D9%84%D9%8A", token=self.super_token)
        self.assertEqual(st_s, 200)
        self.assertGreaterEqual(json.loads(st_s if False else s_body)["count"], 1)

        st_det, det_body = self._req("GET", f"/api/v1/admin/students/{self.student_id}", token=self.super_token)
        self.assertEqual(st_det, 200)
        self.assertEqual(len(json.loads(det_body)["quiz_history"]), 1)

        st_ban, _ = self._req("POST", f"/api/v1/admin/students/{self.student2_id}/ban", {"reason": "اختبار"}, token=self.super_token)
        self.assertEqual(st_ban, 200)
        st_re, _ = self._req("POST", f"/api/v1/admin/students/{self.student2_id}/reactivate", {}, token=self.super_token)
        self.assertEqual(st_re, 200)

        # Subscriptions: price plan, generate prepaid codes, activate/extend/cancel PLUS, check revenue
        st_pl, _ = self._req("POST", "/api/v1/admin/subscriptions/plans", {
            "plan_code": "PLUS_YEARLY", "title_ar": "اشتراك PLUS السنوي", "price_iqd": 80000, "duration_days": 365,
        }, token=self.super_token)
        self.assertEqual(st_pl, 200)

        st_cd, cd_body = self._req("POST", "/api/v1/admin/subscriptions/codes/generate", {
            "plan_code": "PLUS_YEARLY", "count": 4,
        }, token=self.super_token)
        self.assertEqual(st_cd, 201)
        self.assertEqual(len(json.loads(cd_body)["codes"]), 4)

        st_act, _ = self._req("POST", f"/api/v1/admin/students/{self.student_id}/subscription", {
            "action": "ACTIVATE", "plan_code": "PLUS_YEARLY", "amount_iqd": 80000,
        }, token=self.super_token)
        self.assertEqual(st_act, 201)

        st_ext, _ = self._req("POST", f"/api/v1/admin/students/{self.student_id}/subscription", {
            "action": "EXTEND", "duration_days": 30, "amount_iqd": 15000,
        }, token=self.super_token)
        self.assertEqual(st_ext, 200)

        st_can, _ = self._req("POST", f"/api/v1/admin/students/{self.student2_id}/subscription", {
            "action": "ACTIVATE", "plan_code": "PLUS_MONTHLY", "amount_iqd": 15000,
        }, token=self.super_token)
        self.assertEqual(st_can, 201)
        st_can2, _ = self._req("POST", f"/api/v1/admin/students/{self.student2_id}/subscription", {
            "action": "CANCEL",
        }, token=self.super_token)
        self.assertEqual(st_can2, 200)

        # Targeted Notifications (ALL, GRADE, SUBJECT, STUDENT) + Auto rule trigger
        for payload in [
            {"target_scope": "ALL", "title_ar": "تحديث عام", "body_ar": "تمت إضافة أسئلة جديدة"},
            {"target_scope": "GRADE", "target_grade_code": "G06_PRE", "title_ar": "تنبيه السادس", "body_ar": "مراجعة مركزة"},
            {"target_scope": "SUBJECT", "target_subject_code": "ASTRONOMY", "title_ar": "مادة الفلك", "body_ar": "كتاب جديد"},
            {"target_scope": "STUDENT", "target_user_id": self.student_id, "title_ar": "إشعار خاص", "body_ar": "أحسنت في الفيزياء"},
        ]:
            st_n, _ = self._req("POST", "/api/v1/admin/notifications/send", payload, token=self.super_token)
            self.assertEqual(st_n, 201)

        st_ar, ar_body = self._req("POST", "/api/v1/admin/notifications/auto-rules", {
            "rule_code": "AUTO_PLUS_EXPIRING", "is_enabled": True, "trigger_now": True,
        }, token=self.super_token)
        self.assertEqual(st_ar, 200)
        self.assertGreaterEqual(json.loads(ar_body)["triggered_sent"], 2)

        # Two-way Chats: reply to student thread + start new thread with student2
        tid = f"support_u{self.student_id}"
        st_rep, _ = self._req("POST", f"/api/v1/admin/chats/{tid}/reply", {
            "body_ar": "تم تفعيل باقة PLUS السنوية لحسابك بنجاح!",
        }, token=self.super_token)
        self.assertEqual(st_rep, 201)

        st_start, _ = self._req("POST", "/api/v1/admin/chats/start", {
            "student_user_id": self.student2_id,
            "body_ar": "مرحباً زينب، كيف يمكننا مساعدتك اليوم؟",
        }, token=self.super_token)
        self.assertEqual(st_start, 201)

        st_ch, ch_body = self._req("GET", "/api/v1/admin/chats", token=self.super_token)
        self.assertEqual(st_ch, 200)
        threads = json.loads(ch_body)["threads"]
        self.assertGreaterEqual(len(threads), 2)
        self.assertTrue(all(th["student_name"] for th in threads), f"Expected student_name on all threads: {threads}")

        # Dashboard KPIs & Stage/Grade breakdowns
        st_d, d_body = self._req("GET", "/api/v1/admin/dashboard", token=self.super_token)
        self.assertEqual(st_d, 200)
        dash = json.loads(d_body)
        self.assertEqual(dash["kpis"]["total_students"], 2)
        self.assertEqual(dash["kpis"]["active_subscriptions"], 1)
        self.assertEqual(dash["kpis"]["recorded_revenue_iqd"], 110000)
        self.assertGreaterEqual(len(dash["by_stage"]), 3)
        self.assertGreaterEqual(len(dash["by_grade"]), 7)

        # Audit logs recorded across operations
        st_al, al_body = self._req("GET", "/api/v1/admin/audit-logs", token=self.super_token)
        self.assertEqual(st_al, 200)
        actions = {row["action"] for row in json.loads(al_body)["items"]}
        self.assertIn("PERMISSION_DENIED", actions)
        self.assertIn("WORKFLOW_TRANSITION", actions)
        self.assertIn("ACTIVATE_PLUS", actions)
        self.assertIn("SEND_NOTIFICATION", actions)
        self.assertIn("REPLY_CHAT", actions)

    def test_05_real_database_clean_upgrade_without_test_mutation(self):
        # Opening REAL_DB_PATH via open_db must upgrade Admin Control Center schema cleanly without test data
        conn = open_db(REAL_DB_PATH)
        tables = {r[0] for r in conn.execute("SELECT name FROM sqlite_master WHERE type='table'").fetchall()}
        for tbl in [
            "ContentWorkflowItems", "ContentWorkflowHistory", "SubscriptionPlans",
            "SubscriptionTransactions", "NotificationCampaigns", "AutoNotificationRules",
        ]:
            self.assertIn(tbl, tables)
        self.assertEqual(conn.execute("SELECT COUNT(*) FROM Questions WHERE is_test_data = 1").fetchone()[0], 0)
        self.assertGreaterEqual(conn.execute("SELECT COUNT(*) FROM SubscriptionPlans").fetchone()[0], 3)
        self.assertGreaterEqual(conn.execute("SELECT COUNT(*) FROM AutoNotificationRules").fetchone()[0], 3)
        conn.close()


if __name__ == "__main__":
    unittest.main(verbosity=2)
