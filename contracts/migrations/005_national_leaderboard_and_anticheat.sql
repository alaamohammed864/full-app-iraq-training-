-- Migration 005: Iraqi National Student Leaderboard, Competitions & Anti-Cheat Engine (PROMPT 08)
-- Enforces cohort isolation (stage/grade/branch/subject), standardized global fairness weights,
-- server-side quiz verification, duplicate attempt blocking, anomaly detection, and admin suspicion review.

PRAGMA foreign_keys = ON;

CREATE TABLE IF NOT EXISTS StudentLeaderboardPreferences (
    user_id INTEGER PRIMARY KEY,
    display_alias_ar TEXT,
    avatar_key TEXT NOT NULL DEFAULT 'crest',
    show_real_name INTEGER NOT NULL DEFAULT 0 CHECK (show_real_name IN (0, 1)),
    updated_at TEXT NOT NULL DEFAULT (datetime('now')),
    FOREIGN KEY (user_id) REFERENCES Users(id) ON DELETE CASCADE
);

CREATE TABLE IF NOT EXISTS LeaderboardStandings (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    season_code TEXT NOT NULL DEFAULT '2025-2026',
    scope TEXT NOT NULL CHECK (scope IN ('IRAQ', 'GOVERNORATE', 'STAGE', 'GRADE', 'BRANCH', 'SUBJECT')),
    cohort_key TEXT NOT NULL,
    governorate_ar TEXT NOT NULL DEFAULT '',
    stage_code TEXT NOT NULL DEFAULT 'PREPARATORY',
    grade_code TEXT NOT NULL DEFAULT 'G06_PRE',
    branch_code TEXT NOT NULL DEFAULT 'SCIENTIFIC',
    subject_code TEXT NOT NULL DEFAULT 'ALL',
    user_id INTEGER NOT NULL,
    raw_points INTEGER NOT NULL DEFAULT 0,
    weighted_points INTEGER NOT NULL DEFAULT 0,
    accuracy_percent REAL NOT NULL DEFAULT 0.0,
    quizzes_completed INTEGER NOT NULL DEFAULT 0,
    correct_count INTEGER NOT NULL DEFAULT 0,
    wrong_count INTEGER NOT NULL DEFAULT 0,
    streak_days INTEGER NOT NULL DEFAULT 0,
    suspicion_status TEXT NOT NULL DEFAULT 'CLEAR' CHECK (suspicion_status IN ('CLEAR', 'FLAGGED', 'SUSPENDED')),
    rank_position INTEGER,
    updated_at TEXT NOT NULL DEFAULT (datetime('now')),
    UNIQUE (season_code, scope, cohort_key, user_id),
    FOREIGN KEY (user_id) REFERENCES Users(id) ON DELETE CASCADE
);

CREATE INDEX IF NOT EXISTS idx_lb_standings_lookup
    ON LeaderboardStandings(season_code, scope, cohort_key, suspicion_status, weighted_points DESC);

CREATE TABLE IF NOT EXISTS QuizAttemptAudit (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    quiz_result_id INTEGER REFERENCES QuizResults(id) ON DELETE SET NULL,
    user_id INTEGER NOT NULL REFERENCES Users(id) ON DELETE CASCADE,
    attempt_idempotency_key TEXT UNIQUE,
    quiz_fingerprint TEXT NOT NULL,
    grade_code TEXT NOT NULL,
    branch_code TEXT NOT NULL,
    subject_code TEXT,
    difficulty_tier TEXT NOT NULL DEFAULT 'MEDIUM' CHECK (difficulty_tier IN ('EASY', 'MEDIUM', 'HARD', 'MINISTERIAL')),
    total_questions INTEGER NOT NULL,
    verified_correct_count INTEGER NOT NULL,
    server_accuracy_percent REAL NOT NULL,
    client_claimed_points INTEGER NOT NULL DEFAULT 0,
    server_computed_points INTEGER NOT NULL DEFAULT 0,
    final_awarded_points INTEGER NOT NULL DEFAULT 0,
    duration_sec INTEGER NOT NULL DEFAULT 0,
    verification_status TEXT NOT NULL DEFAULT 'VERIFIED'
        CHECK (verification_status IN ('VERIFIED', 'DUPLICATE_BLOCKED', 'REPEAT_CAPPED', 'FLAGGED', 'APPROVED_AFTER_REVIEW', 'REJECTED')),
    anomaly_flags_json TEXT NOT NULL DEFAULT '[]',
    device_id TEXT,
    created_at TEXT NOT NULL DEFAULT (datetime('now'))
);

CREATE INDEX IF NOT EXISTS idx_quiz_audit_user_fp
    ON QuizAttemptAudit(user_id, quiz_fingerprint, created_at DESC);

CREATE INDEX IF NOT EXISTS idx_quiz_audit_user_time
    ON QuizAttemptAudit(user_id, created_at DESC);

CREATE TABLE IF NOT EXISTS SuspiciousActivityCases (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    attempt_audit_id INTEGER REFERENCES QuizAttemptAudit(id) ON DELETE CASCADE,
    user_id INTEGER NOT NULL REFERENCES Users(id) ON DELETE CASCADE,
    reason_code TEXT NOT NULL,
    severity TEXT NOT NULL DEFAULT 'MEDIUM' CHECK (severity IN ('LOW', 'MEDIUM', 'HIGH')),
    details_ar TEXT NOT NULL,
    held_points INTEGER NOT NULL DEFAULT 0,
    review_status TEXT NOT NULL DEFAULT 'PENDING_REVIEW'
        CHECK (review_status IN ('PENDING_REVIEW', 'APPROVED', 'REJECTED', 'DISMISSED')),
    reviewed_by_admin_id INTEGER REFERENCES Admins(id) ON DELETE SET NULL,
    review_notes_ar TEXT,
    created_at TEXT NOT NULL DEFAULT (datetime('now')),
    reviewed_at TEXT
);

CREATE INDEX IF NOT EXISTS idx_suspicious_status
    ON SuspiciousActivityCases(review_status, created_at DESC);

CREATE TABLE IF NOT EXISTS Competitions (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    code TEXT NOT NULL UNIQUE,
    title_ar TEXT NOT NULL,
    description_ar TEXT NOT NULL,
    competition_type TEXT NOT NULL CHECK (competition_type IN ('DAILY', 'WEEKLY', 'MONTHLY', 'INTER_GOVERNORATE', 'INTER_GRADE')),
    period_label_ar TEXT NOT NULL,
    grade_scope_code TEXT NOT NULL DEFAULT 'ALL',
    subject_code TEXT,
    difficulty_tier TEXT NOT NULL DEFAULT 'MEDIUM' CHECK (difficulty_tier IN ('EASY', 'MEDIUM', 'HARD', 'MINISTERIAL')),
    reward_points INTEGER NOT NULL DEFAULT 100,
    start_at TEXT NOT NULL DEFAULT (datetime('now')),
    end_at TEXT NOT NULL DEFAULT (datetime('now', '+30 days')),
    is_active INTEGER NOT NULL DEFAULT 1 CHECK (is_active IN (0, 1)),
    created_at TEXT NOT NULL DEFAULT (datetime('now'))
);

CREATE TABLE IF NOT EXISTS CompetitionEntries (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    competition_id INTEGER NOT NULL REFERENCES Competitions(id) ON DELETE CASCADE,
    user_id INTEGER NOT NULL REFERENCES Users(id) ON DELETE CASCADE,
    governorate_ar TEXT NOT NULL DEFAULT 'بغداد',
    grade_code TEXT NOT NULL DEFAULT 'G06_PRE',
    branch_code TEXT NOT NULL DEFAULT 'SCIENTIFIC',
    points_earned INTEGER NOT NULL DEFAULT 0,
    best_accuracy_percent REAL NOT NULL DEFAULT 0.0,
    attempts_count INTEGER NOT NULL DEFAULT 0,
    updated_at TEXT NOT NULL DEFAULT (datetime('now')),
    UNIQUE (competition_id, user_id)
);

CREATE INDEX IF NOT EXISTS idx_comp_entries_rank
    ON CompetitionEntries(competition_id, points_earned DESC, best_accuracy_percent DESC);
