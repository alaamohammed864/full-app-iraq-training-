#!/usr/bin/env python3
"""
Iraqi National Student Leaderboard, Competitions & Anti-Cheat Engine (PROMPT 08).
Enforces:
  - 6 leaderboard scopes (IRAQ, GOVERNORATE, STAGE, GRADE, BRANCH, SUBJECT)
  - Strict academic cohort separation (never comparing grades blindly without fairness weight)
  - Server-side answer & score verification (accuracy, difficulty, completion, consistency)
  - Anti-cheat detection: idempotency duplicate blocking, unfair repeat capping,
    impossible speed detection, rapid submission bursts, and client score tampering
  - Admin moderation workflow for suspicious activity cases
  - Daily, Weekly, Monthly, Inter-Governorate, and Inter-Grade competitions
  - Privacy-safe public payloads (no phone numbers, emails, or real names unless opted in)
"""
import hashlib
import json
import re
import sqlite3
from datetime import datetime

SEASON_CODE = "2025-2026"

VALID_SCOPES = {"IRAQ", "GOVERNORATE", "STAGE", "GRADE", "BRANCH", "SUBJECT"}

DIFFICULTY_MULTIPLIERS = {
    "EASY": 1.0,
    "MEDIUM": 1.2,
    "HARD": 1.4,
    "MINISTERIAL": 1.5,
}

# Fair cross-grade normalization factors so the optional General Iraq board
# balances question pool volume & curriculum difficulty fairly across stages.
GRADE_FAIRNESS_WEIGHTS = {
    "G01_PRI": 1.05,
    "G02_PRI": 1.05,
    "G03_PRI": 1.05,
    "G04_PRI": 1.05,
    "G05_PRI": 1.05,
    "G06_PRI": 1.08,
    "G01_INT": 1.04,
    "G02_INT": 1.04,
    "G03_INT": 1.06,
    "G04_PRE": 1.02,
    "G05_PRE": 1.02,
    "G06_PRE": 1.00,
}

GRADE_TO_STAGE = {
    "G01_PRI": "PRIMARY",
    "G02_PRI": "PRIMARY",
    "G03_PRI": "PRIMARY",
    "G04_PRI": "PRIMARY",
    "G05_PRI": "PRIMARY",
    "G06_PRI": "PRIMARY",
    "G01_INT": "INTERMEDIATE",
    "G02_INT": "INTERMEDIATE",
    "G03_INT": "INTERMEDIATE",
    "G04_PRE": "PREPARATORY",
    "G05_PRE": "PREPARATORY",
    "G06_PRE": "PREPARATORY",
}

FAIRNESS_RULE_EXPLANATION_AR = (
    "تُحسب النقاط على الخادم وفق الدقة وصعوبة الاختبار والاستمرارية دون منح نقاط للتكرار غير العادل؛ "
    "وتُفصل الفئات الدراسية في الترتيب التخصصي، بينما يعتمد الترتيب العام على النقاط الموزونة العادلة."
)


def seed_default_competitions(conn: sqlite3.Connection) -> None:
    competitions = [
        (
            "COMP_DAILY_SPRINT",
            "تحدي الدقة اليومي السريع",
            "أكمل اختباراً يومياً بدقة عالية دون أخطاء متكررة لكسب مكافأة التحدي اليومي.",
            "DAILY",
            "اليوم",
            "ALL",
            None,
            "MEDIUM",
            60,
        ),
        (
            "COMP_WEEKLY_MARATHON",
            "سباق التفوق الأسبوعي للمنهج",
            "نافس طلبة صفك وفرعك عبر إتمام 3 اختبارات موثقة هذا الأسبوع بدقة 75% فأكثر.",
            "WEEKLY",
            "هذا الأسبوع",
            "ALL",
            None,
            "HARD",
            150,
        ),
        (
            "COMP_MONTHLY_MINISTERIAL",
            "البطولة الشهرية للأسئلة الوزارية",
            "اختبارات وزارية موزونة لقياس الاستعداد للامتحان الوزاري عبر جميع الفصول.",
            "MONTHLY",
            "الشهر الحالي",
            "G06_PRE",
            None,
            "MINISTERIAL",
            300,
        ),
        (
            "COMP_INTER_GOV",
            "دوري المحافظات العراقية الـ 18",
            "منافسة جماعية بين محافظات العراق تُحسب بمتوسط الدقة ومجموع النقاط الموزونة للطلبة.",
            "INTER_GOVERNORATE",
            "موسم 2025-2026",
            "ALL",
            None,
            "MEDIUM",
            200,
        ),
        (
            "COMP_INTER_GRADE",
            "تحدي التفوق بين الصفوف (بالمعيار الموزون)",
            "مقارنة عادلة بين الصفوف العراقية تعتمد على الدقة والالتزام الموزون لا عدد الأسئلة فقط.",
            "INTER_GRADE",
            "موسم 2025-2026",
            "ALL",
            None,
            "MEDIUM",
            200,
        ),
    ]
    conn.executemany(
        """INSERT OR IGNORE INTO Competitions
           (code, title_ar, description_ar, competition_type, period_label_ar,
            grade_scope_code, subject_code, difficulty_tier, reward_points, is_active)
           VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, 1)""",
        competitions,
    )


def sanitize_public_display_name(
    full_name_ar: str | None,
    display_alias_ar: str | None,
    show_real_name: bool,
    user_id: int,
) -> str:
    candidate = (display_alias_ar or "").strip() if display_alias_ar else ""
    if not candidate and show_real_name:
        candidate = (full_name_ar or "").strip()

    if candidate:
        has_email = "@" in candidate
        digits_count = sum(ch.isdigit() for ch in candidate)
        has_iraqi_phone = bool(re.search(r"(?:\+?964|0)?7\d{7,}", candidate.replace(" ", "")))
        if not has_email and digits_count < 4 and not has_iraqi_phone:
            return candidate[:48]
    return f"طالب متفوق #{1000 + (int(user_id) % 8999)}"


def _verify_answers_against_db(
    conn: sqlite3.Connection,
    answers: list,
    fallback_correct: int,
    total_questions: int,
) -> tuple[int, bool]:
    """
    Re-verifies submitted MCQ/TRUE_FALSE answers when question_id exists in the backend Questions table.
    Returns (verified_correct_count, used_db_verification).
    """
    if not isinstance(answers, list) or not answers:
        return min(max(0, fallback_correct), total_questions), False

    verified = 0
    db_checked = 0
    unverified_claimed = 0

    for item in answers:
        if not isinstance(item, dict):
            continue
        qid = item.get("question_id")
        sel_idx = item.get("selected_option_index")
        if isinstance(qid, int) and qid > 0 and isinstance(sel_idx, int):
            opts = conn.execute(
                "SELECT is_correct FROM QuestionOptions WHERE question_id = ? ORDER BY option_order",
                (qid,),
            ).fetchall()
            if opts:
                db_checked += 1
                if 0 <= sel_idx < len(opts) and opts[sel_idx]["is_correct"] == 1:
                    verified += 1
                continue
        if item.get("is_correct") is True:
            unverified_claimed += 1

    if db_checked > 0:
        return min(verified + unverified_claimed, total_questions), True
    return min(max(0, fallback_correct), total_questions), False


def compute_server_score(
    correct_count: int,
    total_questions: int,
    skipped_count: int,
    difficulty_tier: str,
    streak_days: int,
    grade_code: str,
) -> dict:
    safe_total = max(1, int(total_questions))
    safe_correct = min(max(0, int(correct_count)), safe_total)
    accuracy = round((safe_correct * 100.0) / safe_total, 2)
    diff = (difficulty_tier or "MEDIUM").upper()
    if diff not in DIFFICULTY_MULTIPLIERS:
        diff = "MEDIUM"
    mult = DIFFICULTY_MULTIPLIERS[diff]

    base_points = safe_correct * 20
    if safe_total >= 3 and accuracy >= 90.0:
        accuracy_bonus = 35
    elif safe_total >= 3 and accuracy >= 80.0:
        accuracy_bonus = 25
    elif safe_total >= 3 and accuracy >= 70.0:
        accuracy_bonus = 15
    elif safe_total >= 3 and accuracy >= 60.0:
        accuracy_bonus = 8
    else:
        accuracy_bonus = 0

    completion_bonus = 10 if (safe_total >= 5 and int(skipped_count) == 0) else 0
    consistency_bonus = min(max(0, int(streak_days)), 14) * 3
    raw_points = int(round((base_points + accuracy_bonus) * mult)) + completion_bonus + consistency_bonus
    fairness_weight = GRADE_FAIRNESS_WEIGHTS.get(grade_code, 1.0)
    weighted_points = int(round(raw_points * fairness_weight))

    return {
        "difficulty_tier": diff,
        "accuracy_percent": accuracy,
        "raw_points": raw_points,
        "weighted_points": weighted_points,
    }


def _recompute_scope_ranks(conn: sqlite3.Connection, scope: str, cohort_key: str) -> None:
    rows = conn.execute(
        """SELECT id FROM LeaderboardStandings
           WHERE season_code = ? AND scope = ? AND cohort_key = ? AND suspicion_status != 'SUSPENDED'
           ORDER BY weighted_points DESC, accuracy_percent DESC, streak_days DESC, user_id ASC""",
        (SEASON_CODE, scope, cohort_key),
    ).fetchall()
    for idx, r in enumerate(rows, start=1):
        conn.execute("UPDATE LeaderboardStandings SET rank_position = ? WHERE id = ?", (idx, r["id"]))


def update_all_leaderboard_standings(
    conn: sqlite3.Connection,
    user_id: int,
    governorate_ar: str,
    stage_code: str,
    grade_code: str,
    branch_code: str,
    subject_code: str | None,
    raw_points_delta: int,
    weighted_points_delta: int,
    correct_delta: int,
    wrong_delta: int,
    streak_days: int,
    accuracy_percent: float,
    suspicion_status: str = "CLEAR",
) -> None:
    sub_code = (subject_code or "GENERAL").strip().upper() or "GENERAL"
    targets = [
        ("IRAQ", "ALL", "ALL"),
        ("GOVERNORATE", f"GOV:{governorate_ar}", "ALL"),
        ("STAGE", f"STAGE:{stage_code}", "ALL"),
        ("GRADE", f"GRADE:{grade_code}", "ALL"),
        ("BRANCH", f"BRANCH:{grade_code}:{branch_code}", "ALL"),
        ("SUBJECT", f"SUBJECT:{grade_code}:{sub_code}", sub_code),
    ]
    for scope, cohort_key, scoped_subj in targets:
        conn.execute(
            """INSERT INTO LeaderboardStandings
               (season_code, scope, cohort_key, governorate_ar, stage_code, grade_code, branch_code, subject_code,
                user_id, raw_points, weighted_points, accuracy_percent, quizzes_completed, correct_count, wrong_count, streak_days, suspicion_status)
               VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 1, ?, ?, ?, ?)
               ON CONFLICT(season_code, scope, cohort_key, user_id)
               DO UPDATE SET
                 governorate_ar = excluded.governorate_ar,
                 stage_code = excluded.stage_code,
                 grade_code = excluded.grade_code,
                 branch_code = excluded.branch_code,
                 raw_points = LeaderboardStandings.raw_points + excluded.raw_points,
                 weighted_points = LeaderboardStandings.weighted_points + excluded.weighted_points,
                 correct_count = LeaderboardStandings.correct_count + excluded.correct_count,
                 wrong_count = LeaderboardStandings.wrong_count + excluded.wrong_count,
                 quizzes_completed = LeaderboardStandings.quizzes_completed + 1,
                 streak_days = MAX(LeaderboardStandings.streak_days, excluded.streak_days),
                 accuracy_percent = ROUND(
                     ((LeaderboardStandings.correct_count + excluded.correct_count) * 100.0) /
                     MAX(1, LeaderboardStandings.correct_count + excluded.correct_count + LeaderboardStandings.wrong_count + excluded.wrong_count),
                     2
                 ),
                 suspicion_status = CASE
                     WHEN LeaderboardStandings.suspicion_status = 'SUSPENDED' THEN 'SUSPENDED'
                     ELSE excluded.suspicion_status
                 END,
                 updated_at = datetime('now')""",
            (
                SEASON_CODE, scope, cohort_key, governorate_ar, stage_code, grade_code, branch_code, scoped_subj,
                user_id, raw_points_delta, weighted_points_delta, accuracy_percent,
                correct_delta, wrong_delta, streak_days, suspicion_status,
            ),
        )
        _recompute_scope_ranks(conn, scope, cohort_key)


def _sync_competitions_for_attempt(
    conn: sqlite3.Connection,
    user_id: int,
    governorate_ar: str,
    grade_code: str,
    branch_code: str,
    difficulty_tier: str,
    awarded_points: int,
    accuracy_percent: float,
) -> None:
    if awarded_points <= 0:
        return
    seed_default_competitions(conn)
    comps = conn.execute("SELECT id, competition_type, grade_scope_code, difficulty_tier FROM Competitions WHERE is_active = 1").fetchall()
    for c in comps:
        if c["grade_scope_code"] not in ("ALL", grade_code):
            continue
        if c["competition_type"] == "MONTHLY" and difficulty_tier not in ("HARD", "MINISTERIAL"):
            # Monthly championship still records partial progress at half credit if standard difficulty
            comp_pts = max(1, awarded_points // 2)
        else:
            comp_pts = awarded_points
        conn.execute(
            """INSERT INTO CompetitionEntries
               (competition_id, user_id, governorate_ar, grade_code, branch_code, points_earned, best_accuracy_percent, attempts_count, updated_at)
               VALUES (?, ?, ?, ?, ?, ?, ?, 1, datetime('now'))
               ON CONFLICT(competition_id, user_id)
               DO UPDATE SET
                 governorate_ar = excluded.governorate_ar,
                 grade_code = excluded.grade_code,
                 branch_code = excluded.branch_code,
                 points_earned = CompetitionEntries.points_earned + excluded.points_earned,
                 best_accuracy_percent = MAX(CompetitionEntries.best_accuracy_percent, excluded.best_accuracy_percent),
                 attempts_count = CompetitionEntries.attempts_count + 1,
                 updated_at = datetime('now')""",
            (c["id"], user_id, governorate_ar, grade_code, branch_code, comp_pts, accuracy_percent),
        )


def verify_and_record_quiz_submission(
    conn: sqlite3.Connection,
    user_id: int,
    data: dict,
    grade_row,
    branch_row,
    subject_row,
) -> dict:
    """
    Server-authoritative quiz submission handler with anti-cheat verification.
    Never accepts unverified client points blindly; blocks idempotency replays & unfair repeat farming;
    flags anomalous speeds, submission bursts, or score tampering into SuspiciousActivityCases.
    """
    seed_default_competitions(conn)

    mode = (data.get("mode") or "CUSTOM").upper()
    if mode not in ("GENERAL_500", "CUSTOM", "MINISTERIAL_YEAR", "MINISTERIAL_ROUND", "FREE_PREVIEW"):
        mode = "CUSTOM"

    grade_code = (data.get("grade_code") or "G06_PRE").upper()
    branch_code = (data.get("branch_code") or "SCIENTIFIC").upper()
    subject_code = (data.get("subject_code") or "GENERAL").upper()
    stage_code = GRADE_TO_STAGE.get(grade_code, "PREPARATORY")

    total_q = max(1, int(data.get("total_questions") or 1))
    client_correct = max(0, int(data.get("correct_count") or 0))
    wrong_q = max(0, int(data.get("wrong_count") or 0))
    skipped_q = max(0, int(data.get("skipped_count") or 0))
    if client_correct + wrong_q + skipped_q > total_q:
        wrong_q = max(0, total_q - client_correct - skipped_q)
        if client_correct > total_q:
            client_correct = total_q
            wrong_q = 0
            skipped_q = 0

    duration_sec = max(0, int(data.get("duration_sec") or 0))
    client_claimed_points = max(0, int(data.get("points_earned") or 0))
    difficulty_tier = (data.get("difficulty_tier") or ("MINISTERIAL" if "MINISTERIAL" in mode else "MEDIUM")).upper()
    device_id = (data.get("device_id") or "android-client").strip()
    is_ranked = 1 if data.get("is_ranked", True) else 0
    answers = data.get("answers") or []

    idempotency_key = (data.get("attempt_idempotency_key") or "").strip() or None
    if idempotency_key:
        dup = conn.execute(
            "SELECT * FROM QuizAttemptAudit WHERE attempt_idempotency_key = ?",
            (idempotency_key,),
        ).fetchone()
        if dup:
            sp_row = conn.execute("SELECT total_points, streak_days FROM StudentProfiles WHERE user_id = ?", (user_id,)).fetchone()
            return {
                "quiz_session_id": None,
                "quiz_result_id": dup["quiz_result_id"],
                "audit_id": dup["id"],
                "total_points": sp_row["total_points"] if sp_row else 0,
                "streak_days": sp_row["streak_days"] if sp_row else 1,
                "points_awarded": 0,
                "server_computed_points": dup["server_computed_points"],
                "verification_status": "DUPLICATE_BLOCKED",
                "duplicate_blocked": True,
                "anomaly_flags": ["DUPLICATE_SUBMISSION_REPLAY"],
                "notice_ar": "تم حظر تكرار إرسال نفس المحاولة تلقائياً للحفاظ على عدالة الترتيب.",
            }

    # Build deterministic fingerprint if client did not provide one
    raw_fp = (data.get("quiz_fingerprint") or "").strip()
    if not raw_fp:
        qids = sorted(str(a.get("question_id") or a.get("id") or "") for a in answers if isinstance(a, dict))
        fp_src = f"{grade_code}|{branch_code}|{subject_code}|{mode}|{total_q}|{'_'.join(qids)}"
        raw_fp = hashlib.sha256(fp_src.encode("utf-8")).hexdigest()[:24]

    sp_before = conn.execute("SELECT governorate_ar, total_points, streak_days FROM StudentProfiles WHERE user_id = ?", (user_id,)).fetchone()
    governorate_ar = (sp_before["governorate_ar"] if sp_before and sp_before["governorate_ar"] else "بغداد")
    streak_days = max(1, int(sp_before["streak_days"] if sp_before else 1))

    verified_correct, _ = _verify_answers_against_db(conn, answers, client_correct, total_q)
    score_meta = compute_server_score(
        correct_count=verified_correct,
        total_questions=total_q,
        skipped_count=skipped_q,
        difficulty_tier=difficulty_tier,
        streak_days=streak_days,
        grade_code=grade_code,
    )
    server_pts = score_meta["raw_points"]
    server_weighted_pts = score_meta["weighted_points"]
    accuracy_pct = score_meta["accuracy_percent"]

    # Anomaly detection checks
    anomaly_flags: list[str] = []
    suspicious_cases: list[tuple[str, str, str]] = []  # (reason_code, severity, details_ar)

    # 1. Impossible solving speed (< 2 sec per question for multi-question quiz)
    if total_q >= 3 and 0 <= duration_sec < (total_q * 2):
        anomaly_flags.append("IMPOSSIBLE_SPEED")
        suspicious_cases.append((
            "IMPOSSIBLE_SPEED",
            "HIGH",
            f"سرعة حل غير منطقية: {total_q} أسئلة خلال {duration_sec} ثانية فقط (أقل من ثانيتين لكل سؤال).",
        ))

    # 2. Rapid burst of submissions (>= 5 verified/flagged attempts within last 10 minutes)
    recent_burst = conn.execute(
        """SELECT COUNT(*) FROM QuizAttemptAudit
           WHERE user_id = ? AND datetime(created_at) >= datetime('now', '-10 minutes')""",
        (user_id,),
    ).fetchone()[0]
    if recent_burst >= 5:
        anomaly_flags.append("RAPID_SUBMISSION_BURST")
        suspicious_cases.append((
            "RAPID_SUBMISSION_BURST",
            "HIGH",
            f"وتيرة إرسال مفرطة: تم رصد {recent_burst + 1} محاولات خلال آخر 10 دقائق.",
        ))

    # 3. Client points tamper check
    if client_claimed_points > max(int(server_pts * 1.5), server_pts + 60):
        anomaly_flags.append("CLIENT_SCORE_TAMPER")
        suspicious_cases.append((
            "CLIENT_SCORE_TAMPER",
            "HIGH",
            f"تباين مشبوه في النقاط المرسلة ({client_claimed_points} من العميل مقابل {server_pts} المحسوبة بالخادم).",
        ))

    # 4. Unfair quiz repetition in last 24 hours
    repeat_rows = conn.execute(
        """SELECT server_accuracy_percent FROM QuizAttemptAudit
           WHERE user_id = ? AND quiz_fingerprint = ? AND datetime(created_at) >= datetime('now', '-24 hours')
             AND verification_status != 'DUPLICATE_BLOCKED'
           ORDER BY server_accuracy_percent DESC""",
        (user_id, raw_fp),
    ).fetchall()

    awarded_raw_pts = server_pts
    awarded_weighted_pts = server_weighted_pts
    verification_status = "VERIFIED"
    notice_ar = f"تم توثيق النتيجة على الخادم (+{awarded_weighted_pts} نقطة موزونة)."

    if suspicious_cases:
        # Hold suspicious points pending admin review
        verification_status = "FLAGGED"
        awarded_raw_pts = 0
        awarded_weighted_pts = 0
        notice_ar = "تم تسجيل النتيجة مع تعليق النقاط مؤقتاً للمراجعة بسبب مؤشر سلوك غير طبيعي."
    elif len(repeat_rows) >= 2:
        verification_status = "REPEAT_CAPPED"
        awarded_raw_pts = 0
        awarded_weighted_pts = 0
        anomaly_flags.append("UNFAIR_REPEAT_FARMING")
        suspicious_cases.append((
            "UNFAIR_REPEAT_FARMING",
            "LOW",
            f"تكرار نفس الاختبار ({len(repeat_rows) + 1} مرات خلال 24 ساعة)؛ لا تُمنح نقاط إضافية.",
        ))
        notice_ar = "تم حفظ المراجعة، دون نقاط إضافية لتكرار نفس الاختبار بصورة متتالية."
    elif len(repeat_rows) == 1:
        prev_best = float(repeat_rows[0]["server_accuracy_percent"] or 0.0)
        if accuracy_pct <= prev_best:
            verification_status = "REPEAT_CAPPED"
            awarded_raw_pts = 0
            awarded_weighted_pts = 0
            anomaly_flags.append("NO_IMPROVEMENT_REPEAT")
            notice_ar = "تكرار الاختبار دون تحسن في الدقة لا يمنح نقاط ترتيب إضافية."
        else:
            # Fair improvement retry grants partial delta (50%)
            awarded_raw_pts = max(5, server_pts // 2)
            awarded_weighted_pts = max(5, server_weighted_pts // 2)
            notice_ar = f"تحسن أداؤك عن المحاولة السابقة (+{awarded_weighted_pts} نقطة تحسن)."

    with conn:
        sess = conn.execute(
            """INSERT INTO QuizSessions(user_id, mode, grade_id, branch_id, subject_id, is_ranked, question_count, status, submitted_at)
               VALUES (?, ?, ?, ?, ?, ?, ?, 'SUBMITTED', datetime('now'))""",
            (user_id, mode, grade_row["id"], branch_row["id"], subject_row["id"] if subject_row else None, is_ranked, total_q),
        )
        res_cur = conn.execute(
            """INSERT INTO QuizResults(quiz_session_id, user_id, total_questions, correct_count, wrong_count, skipped_count, score_percent, points_earned, duration_sec, answers_json)
               VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""",
            (sess.lastrowid, user_id, total_q, verified_correct, wrong_q, skipped_q, accuracy_pct, awarded_weighted_pts, duration_sec, json.dumps(answers, ensure_ascii=False)),
        )
        audit_cur = conn.execute(
            """INSERT INTO QuizAttemptAudit
               (quiz_result_id, user_id, attempt_idempotency_key, quiz_fingerprint, grade_code, branch_code, subject_code,
                difficulty_tier, total_questions, verified_correct_count, server_accuracy_percent,
                client_claimed_points, server_computed_points, final_awarded_points, duration_sec,
                verification_status, anomaly_flags_json, device_id)
               VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""",
            (
                res_cur.lastrowid, user_id, idempotency_key, raw_fp, grade_code, branch_code, subject_code,
                score_meta["difficulty_tier"], total_q, verified_correct, accuracy_pct,
                client_claimed_points, server_weighted_pts, awarded_weighted_pts, duration_sec,
                verification_status, json.dumps(anomaly_flags, ensure_ascii=False), device_id,
            ),
        )
        audit_id = audit_cur.lastrowid

        for reason_code, severity, details_ar in suspicious_cases:
            held = server_weighted_pts if severity in ("HIGH", "MEDIUM") else 0
            conn.execute(
                """INSERT INTO SuspiciousActivityCases
                   (attempt_audit_id, user_id, reason_code, severity, details_ar, held_points, review_status)
                   VALUES (?, ?, ?, ?, ?, ?, 'PENDING_REVIEW')""",
                (audit_id, user_id, reason_code, severity, details_ar, held),
            )

        if awarded_weighted_pts > 0:
            conn.execute(
                "UPDATE StudentProfiles SET total_points = total_points + ?, streak_days = MAX(streak_days, 1), updated_at = datetime('now') WHERE user_id = ?",
                (awarded_weighted_pts, user_id),
            )
            # Legacy compatibility table update
            conn.execute(
                """INSERT INTO Leaderboards(season_code, scope, governorate_ar, grade_id, branch_id, user_id, total_points, accuracy_percent, correct_count, wrong_count, skipped_count)
                   VALUES (?, 'IRAQ', NULL, ?, ?, ?, ?, ?, ?, ?, ?)
                   ON CONFLICT(season_code, scope, governorate_ar, grade_id, branch_id, user_id)
                   DO UPDATE SET total_points = Leaderboards.total_points + excluded.total_points,
                                 accuracy_percent = excluded.accuracy_percent,
                                 correct_count = Leaderboards.correct_count + excluded.correct_count,
                                 wrong_count = Leaderboards.wrong_count + excluded.wrong_count,
                                 skipped_count = Leaderboards.skipped_count + excluded.skipped_count,
                                 updated_at = datetime('now')""",
                (SEASON_CODE, grade_row["id"], branch_row["id"], user_id, awarded_weighted_pts, accuracy_pct, verified_correct, wrong_q, skipped_q),
            )

        update_all_leaderboard_standings(
            conn=conn,
            user_id=user_id,
            governorate_ar=governorate_ar,
            stage_code=stage_code,
            grade_code=grade_code,
            branch_code=branch_code,
            subject_code=subject_code,
            raw_points_delta=awarded_raw_pts,
            weighted_points_delta=awarded_weighted_pts,
            correct_delta=verified_correct,
            wrong_delta=wrong_q,
            streak_days=streak_days,
            accuracy_percent=accuracy_pct,
            suspicion_status="FLAGGED" if verification_status == "FLAGGED" else "CLEAR",
        )

        if verification_status == "VERIFIED" or awarded_weighted_pts > 0:
            _sync_competitions_for_attempt(
                conn=conn,
                user_id=user_id,
                governorate_ar=governorate_ar,
                grade_code=grade_code,
                branch_code=branch_code,
                difficulty_tier=score_meta["difficulty_tier"],
                awarded_points=awarded_weighted_pts,
                accuracy_percent=accuracy_pct,
            )

        conn.execute(
            """INSERT INTO SyncCheckpoints(user_id, device_id, last_quiz_sync_at, app_version, updated_at)
               VALUES (?, ?, datetime('now'), ?, datetime('now'))
               ON CONFLICT(user_id, device_id)
               DO UPDATE SET last_quiz_sync_at = datetime('now'), app_version = excluded.app_version, updated_at = datetime('now')""",
            (user_id, device_id, data.get("app_version") or "1.0"),
        )

    sp_after = conn.execute("SELECT total_points, streak_days FROM StudentProfiles WHERE user_id = ?", (user_id,)).fetchone()
    return {
        "quiz_session_id": sess.lastrowid,
        "quiz_result_id": res_cur.lastrowid,
        "audit_id": audit_id,
        "total_points": sp_after["total_points"] if sp_after else awarded_weighted_pts,
        "streak_days": sp_after["streak_days"] if sp_after else streak_days,
        "points_awarded": awarded_weighted_pts,
        "server_computed_points": server_weighted_pts,
        "verification_status": verification_status,
        "duplicate_blocked": False,
        "anomaly_flags": anomaly_flags,
        "notice_ar": notice_ar,
    }


def fetch_scoped_leaderboard(conn: sqlite3.Connection, qs: dict) -> dict:
    scope = (qs.get("scope") or "GRADE").strip().upper()
    if scope not in VALID_SCOPES:
        scope = "GRADE"

    gov = (qs.get("governorate") or "").strip()
    stage_code = (qs.get("stage") or "").strip().upper()
    grade_code = (qs.get("grade") or "").strip().upper()
    branch_code = (qs.get("branch") or "").strip().upper()
    subject_code = (qs.get("subject") or "").strip().upper()

    cohort_key = "ALL"
    if scope == "GOVERNORATE" and gov:
        cohort_key = f"GOV:{gov}"
    elif scope == "STAGE" and stage_code:
        cohort_key = f"STAGE:{stage_code}"
    elif scope == "GRADE" and grade_code:
        cohort_key = f"GRADE:{grade_code}"
    elif scope == "BRANCH" and grade_code and branch_code:
        cohort_key = f"BRANCH:{grade_code}:{branch_code}"
    elif scope == "SUBJECT" and grade_code and subject_code:
        cohort_key = f"SUBJECT:{grade_code}:{subject_code}"

    # Query LeaderboardStandings joined safely with Users, StudentProfiles, Grades, Branches, Preferences (NO email/phone!)
    where = ["ls.season_code = ?", "ls.scope = ?", "u.role = 'STUDENT'", "u.is_active = 1", "ls.suspicion_status != 'SUSPENDED'"]
    args: list = [SEASON_CODE, scope]
    if scope != "IRAQ" and cohort_key != "ALL":
        where.append("ls.cohort_key = ?")
        args.append(cohort_key)
    elif scope == "GOVERNORATE" and gov:
        where.append("ls.governorate_ar = ?")
        args.append(gov)
    elif scope == "STAGE" and stage_code:
        where.append("ls.stage_code = ?")
        args.append(stage_code)
    elif scope == "GRADE" and grade_code:
        where.append("ls.grade_code = ?")
        args.append(grade_code)
    elif scope == "BRANCH" and branch_code:
        where.append("ls.branch_code = ?")
        args.append(branch_code)
        if grade_code:
            where.append("ls.grade_code = ?")
            args.append(grade_code)
    elif scope == "SUBJECT" and subject_code:
        where.append("ls.subject_code = ?")
        args.append(subject_code)
        if grade_code:
            where.append("ls.grade_code = ?")
            args.append(grade_code)

    sql = f"""SELECT u.id AS user_id,
                     sp.full_name_ar,
                     slp.display_alias_ar,
                     COALESCE(slp.avatar_key, 'crest') AS avatar_key,
                     COALESCE(slp.show_real_name, 1) AS show_real_name,
                     ls.governorate_ar,
                     ls.stage_code,
                     ls.grade_code,
                     COALESCE(g.name_ar, ls.grade_code) AS grade_ar,
                     ls.branch_code,
                     COALESCE(b.name_ar, ls.branch_code) AS branch_ar,
                     ls.subject_code,
                     ls.raw_points,
                     ls.weighted_points AS total_points,
                     ls.accuracy_percent,
                     ls.quizzes_completed,
                     ls.correct_count,
                     ls.wrong_count,
                     ls.streak_days,
                     ls.suspicion_status
              FROM LeaderboardStandings ls
              JOIN Users u ON ls.user_id = u.id
              LEFT JOIN StudentProfiles sp ON sp.user_id = u.id
              LEFT JOIN StudentLeaderboardPreferences slp ON slp.user_id = u.id
              LEFT JOIN Grades g ON g.code = ls.grade_code
              LEFT JOIN Branches b ON b.code = ls.branch_code
              WHERE {' AND '.join(where)}
              ORDER BY ls.weighted_points DESC, ls.accuracy_percent DESC, ls.streak_days DESC, u.id ASC
              LIMIT 50"""
    rows = conn.execute(sql, args).fetchall()

    # Fallback compatibility if students existed only in StudentProfiles before Migration 005 sync
    if not rows and scope in ("IRAQ", "GOVERNORATE", "GRADE", "BRANCH"):
        fb_where = ["u.role = 'STUDENT'", "u.is_active = 1"]
        fb_args: list = []
        if scope == "GOVERNORATE" and gov:
            fb_where.append("sp.governorate_ar = ?")
            fb_args.append(gov)
        if grade_code and scope in ("GRADE", "BRANCH"):
            fb_where.append("g.code = ?")
            fb_args.append(grade_code)
        if branch_code and scope == "BRANCH":
            fb_where.append("b.code = ?")
            fb_args.append(branch_code)
        fb_sql = f"""SELECT u.id AS user_id,
                            sp.full_name_ar,
                            slp.display_alias_ar,
                            COALESCE(slp.avatar_key, 'crest') AS avatar_key,
                            COALESCE(slp.show_real_name, 1) AS show_real_name,
                            COALESCE(sp.governorate_ar, 'بغداد') AS governorate_ar,
                            COALESCE(g.code, 'G06_PRE') AS grade_code,
                            COALESCE(g.name_ar, 'السادس الإعدادي') AS grade_ar,
                            COALESCE(b.code, 'SCIENTIFIC') AS branch_code,
                            COALESCE(b.name_ar, 'علمي') AS branch_ar,
                            COALESCE(sp.total_points, 0) AS raw_points,
                            COALESCE(sp.total_points, 0) AS total_points,
                            COALESCE(sp.streak_days, 0) AS streak_days
                     FROM Users u
                     LEFT JOIN StudentProfiles sp ON sp.user_id = u.id
                     LEFT JOIN StudentLeaderboardPreferences slp ON slp.user_id = u.id
                     LEFT JOIN Grades g ON sp.active_grade_id = g.id
                     LEFT JOIN Branches b ON sp.active_branch_id = b.id
                     WHERE {' AND '.join(fb_where)}
                     ORDER BY total_points DESC, streak_days DESC, u.id ASC
                     LIMIT 50"""
        rows = conn.execute(fb_sql, fb_args).fetchall()

    entries = []
    for idx, r in enumerate(rows, start=1):
        d = dict(r)
        safe_name = sanitize_public_display_name(
            d.pop("full_name_ar", None),
            d.pop("display_alias_ar", None),
            bool(d.pop("show_real_name", 1)),
            d["user_id"],
        )
        d["display_name_ar"] = safe_name
        d["rank_position"] = idx
        d.setdefault("accuracy_percent", 0.0)
        d.setdefault("quizzes_completed", 0)
        d.setdefault("correct_count", 0)
        d.setdefault("wrong_count", 0)
        d.setdefault("stage_code", GRADE_TO_STAGE.get(d.get("grade_code", "G06_PRE"), "PREPARATORY"))
        d.setdefault("subject_code", subject_code or "ALL")
        entries.append(d)

    return {
        "scope": scope,
        "cohort_key": cohort_key,
        "fairness_rule_ar": FAIRNESS_RULE_EXPLANATION_AR,
        "is_cross_grade_weighted": scope == "IRAQ",
        "governorate": gov or None,
        "grade": grade_code or None,
        "branch": branch_code or None,
        "subject": subject_code or None,
        "items": entries,
    }


def fetch_competitions_hub(conn: sqlite3.Connection, user_id: int | None = None) -> dict:
    seed_default_competitions(conn)
    comps = [dict(r) for r in conn.execute("SELECT * FROM Competitions WHERE is_active = 1 ORDER BY id ASC").fetchall()]
    for c in comps:
        c["participants_count"] = conn.execute(
            "SELECT COUNT(*) FROM CompetitionEntries WHERE competition_id = ?",
            (c["id"],),
        ).fetchone()[0]
        if user_id:
            my_entry = conn.execute(
                "SELECT points_earned, best_accuracy_percent, attempts_count FROM CompetitionEntries WHERE competition_id = ? AND user_id = ?",
                (c["id"], user_id),
            ).fetchone()
            c["joined"] = my_entry is not None
            c["my_points"] = my_entry["points_earned"] if my_entry else 0
            c["my_best_accuracy"] = my_entry["best_accuracy_percent"] if my_entry else 0.0
        else:
            c["joined"] = False
            c["my_points"] = 0
            c["my_best_accuracy"] = 0.0

    # Inter-Governorate Battle Standings (aggregate from LeaderboardStandings scope='GOVERNORATE')
    gov_rows = conn.execute(
        """SELECT ls.governorate_ar,
                  COUNT(DISTINCT ls.user_id) AS students_count,
                  SUM(ls.weighted_points) AS total_points,
                  ROUND(AVG(ls.accuracy_percent), 1) AS avg_accuracy_percent
           FROM LeaderboardStandings ls
           JOIN Users u ON ls.user_id = u.id
           WHERE ls.season_code = ? AND ls.scope = 'GOVERNORATE' AND ls.suspicion_status != 'SUSPENDED' AND u.is_active = 1
           GROUP BY ls.governorate_ar
           ORDER BY total_points DESC, avg_accuracy_percent DESC""",
        (SEASON_CODE,),
    ).fetchall()
    inter_governorates = []
    for idx, r in enumerate(gov_rows, start=1):
        d = dict(r)
        d["rank_position"] = idx
        inter_governorates.append(d)

    # Inter-Grade Weighted Standings (uses fair average weighted points + accuracy instead of raw unscaled totals)
    grade_rows = conn.execute(
        """SELECT ls.grade_code,
                  COALESCE(g.name_ar, ls.grade_code) AS grade_ar,
                  COUNT(DISTINCT ls.user_id) AS students_count,
                  ROUND(AVG(ls.weighted_points), 1) AS avg_weighted_points,
                  ROUND(AVG(ls.accuracy_percent), 1) AS avg_accuracy_percent
           FROM LeaderboardStandings ls
           JOIN Users u ON ls.user_id = u.id
           LEFT JOIN Grades g ON g.code = ls.grade_code
           WHERE ls.season_code = ? AND ls.scope = 'GRADE' AND ls.suspicion_status != 'SUSPENDED' AND u.is_active = 1
           GROUP BY ls.grade_code
           ORDER BY avg_weighted_points DESC, avg_accuracy_percent DESC""",
        (SEASON_CODE,),
    ).fetchall()
    inter_grades = []
    for idx, r in enumerate(grade_rows, start=1):
        d = dict(r)
        d["rank_position"] = idx
        inter_grades.append(d)

    return {
        "competitions": comps,
        "inter_governorates": inter_governorates,
        "inter_grades": inter_grades,
    }


def review_suspicious_case(
    conn: sqlite3.Connection,
    case_id: int,
    admin_id: int,
    decision: str,
    notes_ar: str | None = None,
) -> dict:
    dec = (decision or "").strip().upper()
    if dec not in {"APPROVE", "REJECT"}:
        raise ValueError("decision must be APPROVE or REJECT")

    case = conn.execute("SELECT * FROM SuspiciousActivityCases WHERE id = ?", (case_id,)).fetchone()
    if not case:
        raise ValueError("Suspicious case not found")
    if case["review_status"] != "PENDING_REVIEW":
        raise ValueError(f"Case already reviewed ({case['review_status']})")

    audit = conn.execute("SELECT * FROM QuizAttemptAudit WHERE id = ?", (case["attempt_audit_id"],)).fetchone()
    new_case_status = "APPROVED" if dec == "APPROVE" else "REJECTED"

    with conn:
        conn.execute(
            """UPDATE SuspiciousActivityCases
               SET review_status = ?, reviewed_by_admin_id = ?, review_notes_ar = ?, reviewed_at = datetime('now')
               WHERE id = ?""",
            (new_case_status, admin_id, notes_ar or new_case_status, case_id),
        )
        if audit:
            if dec == "APPROVE":
                credited = int(case["held_points"] or audit["server_computed_points"] or 0)
                conn.execute(
                    """UPDATE QuizAttemptAudit
                       SET verification_status = 'APPROVED_AFTER_REVIEW', final_awarded_points = ?
                       WHERE id = ?""",
                    (credited, audit["id"]),
                )
                if credited > 0:
                    conn.execute(
                        "UPDATE StudentProfiles SET total_points = total_points + ?, updated_at = datetime('now') WHERE user_id = ?",
                        (credited, case["user_id"]),
                    )
                    sp = conn.execute("SELECT governorate_ar, streak_days FROM StudentProfiles WHERE user_id = ?", (case["user_id"],)).fetchone()
                    gov = sp["governorate_ar"] if sp and sp["governorate_ar"] else "بغداد"
                    streak = sp["streak_days"] if sp else 1
                    update_all_leaderboard_standings(
                        conn=conn,
                        user_id=case["user_id"],
                        governorate_ar=gov,
                        stage_code=GRADE_TO_STAGE.get(audit["grade_code"], "PREPARATORY"),
                        grade_code=audit["grade_code"],
                        branch_code=audit["branch_code"],
                        subject_code=audit["subject_code"],
                        raw_points_delta=credited,
                        weighted_points_delta=credited,
                        correct_delta=0,
                        wrong_delta=0,
                        streak_days=streak,
                        accuracy_percent=float(audit["server_accuracy_percent"] or 0.0),
                        suspicion_status="CLEAR",
                    )
                conn.execute(
                    "UPDATE LeaderboardStandings SET suspicion_status = 'CLEAR' WHERE user_id = ? AND suspicion_status = 'FLAGGED'",
                    (case["user_id"],),
                )
            else:
                conn.execute(
                    "UPDATE QuizAttemptAudit SET verification_status = 'REJECTED', final_awarded_points = 0 WHERE id = ?",
                    (audit["id"],),
                )
                conn.execute(
                    "UPDATE LeaderboardStandings SET suspicion_status = 'FLAGGED' WHERE user_id = ?",
                    (case["user_id"],),
                )
                conn.execute(
                    "INSERT INTO Notifications(user_id, title_ar, body_ar, category) VALUES (?, ?, ?, 'SYSTEM')",
                    (
                        case["user_id"],
                        "مراجعة نزاهة الاختبار",
                        "تم استبعاد نقاط محاولة اختبار واحدة لعدم استيفاء معايير التوقيت والنزاهة.",
                    ),
                )

    return {
        "case_id": case_id,
        "review_status": new_case_status,
        "user_id": case["user_id"],
        "held_points": case["held_points"],
    }
