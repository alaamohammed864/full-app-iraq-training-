#!/usr/bin/env python3
"""
Automated Integration Test Suite for PROMPT 08 - Iraqi National Student Leaderboard & Anti-Cheat:
  - 6 leaderboard scopes (IRAQ, GOVERNORATE, STAGE, GRADE, BRANCH, SUBJECT)
  - Strict academic cohort isolation + weighted fairness for general & inter-grade boards
  - Server-authoritative scoring & client tamper detection
  - Duplicate attempt idempotency blocking + 24h repeat farming prevention
  - Impossible speed & rapid burst anomaly flagging + Admin APPROVE/REJECT workflow
  - 5 competitions (DAILY, WEEKLY, MONTHLY, INTER_GOVERNORATE, INTER_GRADE)
  - Public privacy guarantees (zero email/phone exposure, alias sanitization, avatar selection)
Runs strictly against separated TEST database (backend/db/iraqi_education_test.db).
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
from pathlib import Path

from backend.api_server import IraqiEduRequestHandler, _MIGRATED_DB_PATHS
from backend.db_init import init_database

LEADERBOARD_TEST_DB = "backend/db/iraqi_education_leaderboard_test.db"


class TestNationalLeaderboardAndAntiCheat(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        _MIGRATED_DB_PATHS.discard(os.path.abspath(LEADERBOARD_TEST_DB))
        init_database(LEADERBOARD_TEST_DB, load_real_data=False)
        cls.test_backup_dir = "backend/backups_test_lb"
        os.makedirs(cls.test_backup_dir, exist_ok=True)
        IraqiEduRequestHandler.db_path = LEADERBOARD_TEST_DB
        IraqiEduRequestHandler.backup_dir = cls.test_backup_dir
        cls.server = ThreadingHTTPServer(("127.0.0.1", 0), IraqiEduRequestHandler)
        cls.port = cls.server.server_address[1]
        cls.base_url = f"http://127.0.0.1:{cls.port}"
        cls.thread = threading.Thread(target=cls.server.serve_forever, daemon=True)
        cls.thread.start()

        status, body = cls._req("POST", "/api/v1/auth/admin-setup", {
            "email": "lb.admin@iraqiedu.local",
            "password": "AdminStrongPassword2026!",
            "display_name_ar": "مشرف النزاهة والترتيب",
        })
        assert status == 201, f"Admin setup failed: {status} {body}"
        cls.admin_token = json.loads(body)["token"]

        # Register 3 distinct students across different grades, branches, and governorates
        cls.student_prep_sci = cls._register_student(
            email="student.prep.sci@example.iq",
            phone="07701234561",
            full_name_ar="علي حيدر كاظم",
            governorate_ar="بغداد",
            grade_code="G06_PRE",
            branch_code="SCIENTIFIC",
        )
        cls.student_prep_lit = cls._register_student(
            email="student.prep.lit@example.iq",
            phone="07701234562",
            full_name_ar="زهراء كريم حسن",
            governorate_ar="البصرة",
            grade_code="G06_PRE",
            branch_code="LITERARY",
        )
        cls.student_inter = cls._register_student(
            email="student.inter@example.iq",
            phone="07701234563",
            full_name_ar="مصطفى صادق علي",
            governorate_ar="بغداد",
            grade_code="G03_INT",
            branch_code="GENERAL",
        )

    @classmethod
    def tearDownClass(cls):
        cls.server.shutdown()
        cls.server.server_close()

    @classmethod
    def _register_student(cls, **kwargs) -> dict:
        payload = {"password": "StudentPass123!"}
        payload.update(kwargs)
        st, raw = cls._req("POST", "/api/v1/auth/register", payload)
        assert st == 201, f"Student register failed: {st} {raw}"
        return json.loads(raw)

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

    def test_01_server_scoring_all_six_scopes_and_cohort_isolation(self):
        # Update preferences (custom alias + avatar, also test phone scrubbing on alias)
        st, raw = self._req("POST", "/api/v1/student/leaderboard-preferences", {
            "display_alias_ar": "صقر بغداد العلمي",
            "show_real_name": False,
            "avatar_key": "falcon",
        }, token=self.student_prep_sci["token"])
        self.assertEqual(st, 200, raw)

        # Phone number inside display alias must be masked automatically
        st, raw = self._req("POST", "/api/v1/student/leaderboard-preferences", {
            "display_alias_ar": "07701234562",
            "show_real_name": False,
            "avatar_key": "star",
        }, token=self.student_prep_lit["token"])
        self.assertEqual(st, 200, raw)
        self.assertNotIn("07701234562", json.loads(raw)["display_name_ar"])

        # Submit clean verified attempts across different grades/branches/subjects
        s1, r1 = self._req("POST", "/api/v1/quizzes/sync", {
            "mode": "MINISTERIAL_YEAR",
            "grade_code": "G06_PRE",
            "branch_code": "SCIENTIFIC",
            "subject_code": "PHYSICS",
            "difficulty_tier": "MINISTERIAL",
            "quiz_fingerprint": "fp-phys-001",
            "attempt_idempotency_key": "idem-phys-001",
            "total_questions": 10,
            "correct_count": 9,
            "wrong_count": 1,
            "skipped_count": 0,
            "points_earned": 10,  # underestimated client claim; server computes authoritative score
            "duration_sec": 180,
        }, token=self.student_prep_sci["token"])
        self.assertEqual(s1, 201, r1)
        d1 = json.loads(r1)
        self.assertEqual(d1["verification_status"], "VERIFIED")
        self.assertFalse(d1["duplicate_blocked"])
        self.assertGreater(d1["points_awarded"], 250)

        s2, r2 = self._req("POST", "/api/v1/quizzes/sync", {
            "mode": "CUSTOM",
            "grade_code": "G06_PRE",
            "branch_code": "LITERARY",
            "subject_code": "HISTORY",
            "difficulty_tier": "HARD",
            "quiz_fingerprint": "fp-hist-001",
            "attempt_idempotency_key": "idem-hist-001",
            "total_questions": 10,
            "correct_count": 8,
            "wrong_count": 2,
            "skipped_count": 0,
            "points_earned": 100,
            "duration_sec": 190,
        }, token=self.student_prep_lit["token"])
        self.assertEqual(s2, 201, r2)

        s3, r3 = self._req("POST", "/api/v1/quizzes/sync", {
            "mode": "CUSTOM",
            "grade_code": "G03_INT",
            "branch_code": "GENERAL",
            "subject_code": "MATHEMATICS",
            "difficulty_tier": "MEDIUM",
            "quiz_fingerprint": "fp-math-inter-001",
            "attempt_idempotency_key": "idem-inter-001",
            "total_questions": 10,
            "correct_count": 10,
            "wrong_count": 0,
            "skipped_count": 0,
            "points_earned": 150,
            "duration_sec": 210,
        }, token=self.student_inter["token"])
        self.assertEqual(s3, 201, r3)

        # 1) GRADE scope separates G06_PRE from G03_INT
        st, raw = self._req("GET", "/api/v1/leaderboard?scope=GRADE&grade=G06_PRE")
        self.assertEqual(st, 200, raw)
        g6 = json.loads(raw)
        self.assertFalse(g6["is_cross_grade_weighted"])
        g6_ids = {item["user_id"] for item in g6["items"]}
        self.assertIn(self.student_prep_sci["user_id"], g6_ids)
        self.assertIn(self.student_prep_lit["user_id"], g6_ids)
        self.assertNotIn(self.student_inter["user_id"], g6_ids)

        # 2) BRANCH scope separates SCIENTIFIC from LITERARY within G06_PRE
        st, raw = self._req("GET", "/api/v1/leaderboard?scope=BRANCH&grade=G06_PRE&branch=SCIENTIFIC")
        self.assertEqual(st, 200, raw)
        sci_board = json.loads(raw)
        sci_ids = {item["user_id"] for item in sci_board["items"]}
        self.assertIn(self.student_prep_sci["user_id"], sci_ids)
        self.assertNotIn(self.student_prep_lit["user_id"], sci_ids)

        # 3) STAGE scope groups PREPARATORY only
        st, raw = self._req("GET", "/api/v1/leaderboard?scope=STAGE&stage=INTERMEDIATE")
        self.assertEqual(st, 200, raw)
        inter_stage = json.loads(raw)
        self.assertEqual([i["user_id"] for i in inter_stage["items"]], [self.student_inter["user_id"]])

        # 4) SUBJECT scope isolates PHYSICS in G06_PRE
        st, raw = self._req("GET", "/api/v1/leaderboard?scope=SUBJECT&grade=G06_PRE&subject=PHYSICS")
        self.assertEqual(st, 200, raw)
        phys_board = json.loads(raw)
        self.assertEqual([i["user_id"] for i in phys_board["items"]], [self.student_prep_sci["user_id"]])

        # 5) GOVERNORATE scope (بغداد) + zero PII check
        gov_q = urllib.parse.quote("بغداد")
        st, raw = self._req("GET", f"/api/v1/leaderboard?scope=GOVERNORATE&governorate={gov_q}")
        self.assertEqual(st, 200, raw)
        self.assertNotIn("07701234561", raw)
        self.assertNotIn("student.prep.sci@example.iq", raw)
        bgw_items = json.loads(raw)["items"]
        self.assertTrue(any(i["display_name_ar"] == "صقر بغداد العلمي" and i["avatar_key"] == "falcon" for i in bgw_items))

        # 6) IRAQ general scope with explicit weighted fairness flag
        st, raw = self._req("GET", "/api/v1/leaderboard?scope=IRAQ")
        self.assertEqual(st, 200, raw)
        iraq = json.loads(raw)
        self.assertTrue(iraq["is_cross_grade_weighted"])
        self.assertGreaterEqual(len(iraq["items"]), 3)

    def test_02_duplicate_blocking_and_unfair_repeat_farming_prevention(self):
        tok = self.student_prep_sci["token"]
        # Replay exact idempotency key -> DUPLICATE_BLOCKED and 0 points
        st, raw = self._req("POST", "/api/v1/quizzes/sync", {
            "mode": "MINISTERIAL_YEAR",
            "grade_code": "G06_PRE",
            "branch_code": "SCIENTIFIC",
            "subject_code": "PHYSICS",
            "difficulty_tier": "MINISTERIAL",
            "quiz_fingerprint": "fp-phys-001",
            "attempt_idempotency_key": "idem-phys-001",
            "total_questions": 10,
            "correct_count": 9,
            "wrong_count": 1,
            "skipped_count": 0,
            "points_earned": 999,
            "duration_sec": 180,
        }, token=tok)
        self.assertEqual(st, 200, raw)
        dup_resp = json.loads(raw)
        self.assertTrue(dup_resp["duplicate_blocked"])
        self.assertEqual(dup_resp["verification_status"], "DUPLICATE_BLOCKED")
        self.assertEqual(dup_resp["points_awarded"], 0)

        # Repeat same quiz fingerprint again without improvement -> REPEAT_CAPPED, 0 points
        st, raw = self._req("POST", "/api/v1/quizzes/sync", {
            "mode": "MINISTERIAL_YEAR",
            "grade_code": "G06_PRE",
            "branch_code": "SCIENTIFIC",
            "subject_code": "PHYSICS",
            "difficulty_tier": "MINISTERIAL",
            "quiz_fingerprint": "fp-phys-001",
            "attempt_idempotency_key": "idem-phys-002",
            "total_questions": 10,
            "correct_count": 8,
            "wrong_count": 2,
            "skipped_count": 0,
            "points_earned": 200,
            "duration_sec": 150,
        }, token=tok)
        self.assertEqual(st, 201, raw)
        rep_resp = json.loads(raw)
        self.assertEqual(rep_resp["verification_status"], "REPEAT_CAPPED")
        self.assertEqual(rep_resp["points_awarded"], 0)

        # Repeat a 3rd time within 24h even with 10/10 -> UNFAIR_REPEAT_FARMING, still 0 points
        st, raw = self._req("POST", "/api/v1/quizzes/sync", {
            "mode": "MINISTERIAL_YEAR",
            "grade_code": "G06_PRE",
            "branch_code": "SCIENTIFIC",
            "subject_code": "PHYSICS",
            "difficulty_tier": "MINISTERIAL",
            "quiz_fingerprint": "fp-phys-001",
            "attempt_idempotency_key": "idem-phys-003",
            "total_questions": 10,
            "correct_count": 10,
            "wrong_count": 0,
            "skipped_count": 0,
            "points_earned": 300,
            "duration_sec": 160,
        }, token=tok)
        self.assertEqual(st, 201, raw)
        farm_resp = json.loads(raw)
        self.assertEqual(farm_resp["verification_status"], "REPEAT_CAPPED")
        self.assertEqual(farm_resp["points_awarded"], 0)
        self.assertIn("UNFAIR_REPEAT_FARMING", farm_resp["anomaly_flags"])

    def test_03_impossible_speed_flag_and_admin_review_workflow(self):
        tok = self.student_prep_lit["token"]
        # Submit 10 questions in 4 seconds + tampered client points -> FLAGGED, 0 awarded
        st, raw = self._req("POST", "/api/v1/quizzes/sync", {
            "mode": "CUSTOM",
            "grade_code": "G06_PRE",
            "branch_code": "LITERARY",
            "subject_code": "ARABIC",
            "difficulty_tier": "HARD",
            "quiz_fingerprint": "fp-arab-speed-001",
            "attempt_idempotency_key": "idem-arab-speed-001",
            "total_questions": 10,
            "correct_count": 10,
            "wrong_count": 0,
            "skipped_count": 0,
            "points_earned": 5000,
            "duration_sec": 4,
        }, token=tok)
        self.assertEqual(st, 201, raw)
        flag_resp = json.loads(raw)
        self.assertEqual(flag_resp["verification_status"], "FLAGGED")
        self.assertEqual(flag_resp["points_awarded"], 0)
        self.assertIn("IMPOSSIBLE_SPEED", flag_resp["anomaly_flags"])
        self.assertIn("CLIENT_SCORE_TAMPER", flag_resp["anomaly_flags"])

        # Student sees flagged audit & pending case in /api/v1/student/integrity
        st, raw = self._req("GET", "/api/v1/student/integrity", token=tok)
        self.assertEqual(st, 200, raw)
        integrity = json.loads(raw)
        self.assertGreaterEqual(len(integrity["cases"]), 1)

        # Admin views pending suspicious cases
        st, raw = self._req("GET", "/api/v1/admin/leaderboard/suspicious?status=PENDING_REVIEW", token=self.admin_token)
        self.assertEqual(st, 200, raw)
        cases = json.loads(raw)["items"]
        speed_cases = [c for c in cases if c["reason_code"] == "IMPOSSIBLE_SPEED"]
        tamper_cases = [c for c in cases if c["reason_code"] == "CLIENT_SCORE_TAMPER"]
        self.assertTrue(speed_cases and tamper_cases)

        # Admin REJECTs impossible-speed case
        rej_id = speed_cases[0]["id"]
        st, raw = self._req(
            "POST",
            f"/api/v1/admin/leaderboard/suspicious/{rej_id}/review",
            {"decision": "REJECT", "notes_ar": "سرعة حل مستحيلة 4 ثوان لـ 10 أسئلة"},
            token=self.admin_token,
        )
        self.assertEqual(st, 200, raw)
        self.assertEqual(json.loads(raw)["review_status"], "REJECTED")

        # Another flagged case approved manually releases held points cleanly
        tamper_id = tamper_cases[0]["id"]
        st, raw = self._req(
            "POST",
            f"/api/v1/admin/leaderboard/suspicious/{tamper_id}/review",
            {"decision": "APPROVE", "notes_ar": "تم التحقق من صحة النتيجة يدوياً"},
            token=self.admin_token,
        )
        self.assertEqual(st, 200, raw)
        self.assertEqual(json.loads(raw)["review_status"], "APPROVED")

    def test_04_competitions_hub_and_admin_portal_integration(self):
        # Fetch competitions hub (includes Daily, Weekly, Monthly, Inter-Gov, Inter-Grade)
        st, raw = self._req("GET", "/api/v1/competitions", token=self.student_prep_sci["token"])
        self.assertEqual(st, 200, raw)
        hub = json.loads(raw)
        types = {c["competition_type"] for c in hub["competitions"]}
        self.assertEqual(types, {"DAILY", "WEEKLY", "MONTHLY", "INTER_GOVERNORATE", "INTER_GRADE"})
        self.assertGreaterEqual(len(hub["inter_governorates"]), 2)
        self.assertGreaterEqual(len(hub["inter_grades"]), 2)

        # Student joins first competition explicitly
        comp_id = hub["competitions"][0]["id"]
        st, raw = self._req("POST", "/api/v1/competitions/join", {"competition_id": comp_id}, token=self.student_inter["token"])
        self.assertEqual(st, 200, raw)
        self.assertEqual(json.loads(raw)["status"], "JOINED")

        # Verify Admin Portal JS exposes leaderboard security view
        portal_js = Path("backend/admin_portal/app.js").read_text(encoding="utf-8")
        self.assertIn("leaderboard_security", portal_js)
        self.assertIn("/api/v1/admin/leaderboard/suspicious", portal_js)


if __name__ == "__main__":
    unittest.main()
