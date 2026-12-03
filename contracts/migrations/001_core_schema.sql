-- Iraqi Education Platform - Core Relational Schema (SQLite 3.40+ Production/Local Engine)
-- Strictly enforces 32 core tables, foreign keys, curriculum versioning, source provenance, and verification levels.
PRAGMA foreign_keys = ON;

-- 3. EducationalStages
CREATE TABLE IF NOT EXISTS EducationalStages (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    code TEXT NOT NULL UNIQUE,
    name_ar TEXT NOT NULL,
    sort_order INTEGER NOT NULL,
    is_active INTEGER NOT NULL DEFAULT 1 CHECK (is_active IN (0, 1))
);

-- 4. Grades
CREATE TABLE IF NOT EXISTS Grades (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    stage_id INTEGER NOT NULL REFERENCES EducationalStages(id) ON DELETE RESTRICT,
    code TEXT NOT NULL UNIQUE,
    name_ar TEXT NOT NULL,
    sort_order INTEGER NOT NULL,
    is_ministerial INTEGER NOT NULL DEFAULT 0 CHECK (is_ministerial IN (0, 1)),
    is_active INTEGER NOT NULL DEFAULT 1 CHECK (is_active IN (0, 1))
);

-- 5. Branches
CREATE TABLE IF NOT EXISTS Branches (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    code TEXT NOT NULL UNIQUE,
    name_ar TEXT NOT NULL
);

-- 6. Subjects
CREATE TABLE IF NOT EXISTS Subjects (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    code TEXT NOT NULL UNIQUE,
    name_ar TEXT NOT NULL,
    name_en TEXT,
    icon_key TEXT,
    cover_image_url TEXT
);

-- 7. AcademicYears
CREATE TABLE IF NOT EXISTS AcademicYears (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    label TEXT NOT NULL UNIQUE,
    start_year INTEGER NOT NULL,
    end_year INTEGER NOT NULL,
    is_current INTEGER NOT NULL DEFAULT 0 CHECK (is_current IN (0, 1))
);

-- 1. Users
CREATE TABLE IF NOT EXISTS Users (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    firebase_uid TEXT UNIQUE,
    email TEXT UNIQUE,
    phone TEXT,
    password_hash TEXT,
    role TEXT NOT NULL DEFAULT 'STUDENT' CHECK (role IN ('STUDENT', 'TEACHER', 'ADMIN')),
    is_active INTEGER NOT NULL DEFAULT 1 CHECK (is_active IN (0, 1)),
    is_test_account INTEGER NOT NULL DEFAULT 0 CHECK (is_test_account IN (0, 1)),
    created_at TEXT NOT NULL DEFAULT (datetime('now')),
    updated_at TEXT NOT NULL DEFAULT (datetime('now'))
);

-- 31. Admins
CREATE TABLE IF NOT EXISTS Admins (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    user_id INTEGER NOT NULL UNIQUE REFERENCES Users(id) ON DELETE CASCADE,
    display_name_ar TEXT,
    admin_role TEXT NOT NULL CHECK (admin_role IN (
        'SUPER_ADMIN', 'CONTENT_MANAGER', 'TEACHER_REVIEWER', 'SUPPORT', 'FINANCIAL_ADMIN',
        'CONTENT_VERIFIER', 'MODERATOR', 'FINANCE_ADMIN'
    )),
    permissions_json TEXT NOT NULL DEFAULT '[]',
    is_active INTEGER NOT NULL DEFAULT 1 CHECK (is_active IN (0, 1)),
    created_at TEXT NOT NULL DEFAULT (datetime('now'))
);

-- 2. StudentProfiles
CREATE TABLE IF NOT EXISTS StudentProfiles (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    user_id INTEGER NOT NULL UNIQUE REFERENCES Users(id) ON DELETE CASCADE,
    full_name_ar TEXT NOT NULL,
    avatar_url TEXT,
    governorate_ar TEXT,
    active_grade_id INTEGER REFERENCES Grades(id),
    active_branch_id INTEGER REFERENCES Branches(id),
    active_academic_year_id INTEGER REFERENCES AcademicYears(id),
    total_points INTEGER NOT NULL DEFAULT 0,
    streak_days INTEGER NOT NULL DEFAULT 0,
    updated_at TEXT NOT NULL DEFAULT (datetime('now'))
);

-- 8. Curricula (Supports full version history & cross-year syllabus evolution)
CREATE TABLE IF NOT EXISTS Curricula (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    code TEXT NOT NULL UNIQUE,
    grade_id INTEGER NOT NULL REFERENCES Grades(id) ON DELETE RESTRICT,
    branch_id INTEGER NOT NULL REFERENCES Branches(id) ON DELETE RESTRICT,
    subject_id INTEGER NOT NULL REFERENCES Subjects(id) ON DELETE RESTRICT,
    academic_year_id INTEGER NOT NULL REFERENCES AcademicYears(id) ON DELETE RESTRICT,
    version_number INTEGER NOT NULL DEFAULT 1,
    effective_from_year INTEGER NOT NULL,
    effective_to_year INTEGER,
    parent_curriculum_id INTEGER REFERENCES Curricula(id) ON DELETE SET NULL,
    change_notes_ar TEXT,
    is_active INTEGER NOT NULL DEFAULT 1 CHECK (is_active IN (0, 1)),
    created_at TEXT NOT NULL DEFAULT (datetime('now'))
);

-- 20. Sources (Mandatory provenance for all textbooks, exams, questions, answers)
CREATE TABLE IF NOT EXISTS Sources (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    code TEXT NOT NULL UNIQUE,
    source_name TEXT NOT NULL,
    authority_name TEXT NOT NULL,
    source_url TEXT,
    original_filename TEXT,
    classification TEXT NOT NULL CHECK (classification IN (
        'مصدر رسمي',
        'مصدر تعليمي موثوق',
        'مصدر غير رسمي يحتاج مراجعة',
        'محتوى غير مكتمل'
    )),
    file_sha256 TEXT,
    usage_rights TEXT,
    collected_at TEXT NOT NULL DEFAULT (datetime('now'))
);

-- 9. Textbooks
CREATE TABLE IF NOT EXISTS Textbooks (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    external_ref TEXT UNIQUE,
    curriculum_id INTEGER NOT NULL REFERENCES Curricula(id) ON DELETE RESTRICT,
    title_ar TEXT NOT NULL,
    edition_number TEXT,
    edition_year INTEGER,
    part_number INTEGER NOT NULL DEFAULT 1,
    page_count INTEGER,
    pdf_url TEXT,
    local_path TEXT,
    file_size_bytes INTEGER,
    sha256 TEXT,
    source_id INTEGER NOT NULL REFERENCES Sources(id) ON DELETE RESTRICT,
    verification_level TEXT NOT NULL DEFAULT 'SOURCE_ATTACHED' CHECK (verification_level IN (
        'UNVERIFIED', 'SOURCE_ATTACHED', 'PEER_REVIEWED', 'OFFICIAL_VERIFIED', 'NEEDS_REVIEW', 'REJECTED'
    )),
    created_at TEXT NOT NULL DEFAULT (datetime('now'))
);

-- 10. TextbookChapters
CREATE TABLE IF NOT EXISTS TextbookChapters (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    textbook_id INTEGER NOT NULL REFERENCES Textbooks(id) ON DELETE CASCADE,
    chapter_number INTEGER NOT NULL,
    title_ar TEXT NOT NULL,
    start_page INTEGER,
    end_page INTEGER
);

-- 11. Units
CREATE TABLE IF NOT EXISTS Units (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    chapter_id INTEGER REFERENCES TextbookChapters(id) ON DELETE CASCADE,
    curriculum_id INTEGER NOT NULL REFERENCES Curricula(id) ON DELETE CASCADE,
    unit_number INTEGER NOT NULL,
    title_ar TEXT NOT NULL
);

-- 12. Lessons
CREATE TABLE IF NOT EXISTS Lessons (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    unit_id INTEGER NOT NULL REFERENCES Units(id) ON DELETE CASCADE,
    lesson_number INTEGER NOT NULL,
    title_ar TEXT NOT NULL,
    topic_summary_ar TEXT,
    start_page INTEGER,
    end_page INTEGER
);

-- 19. ExamRounds
CREATE TABLE IF NOT EXISTS ExamRounds (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    code TEXT NOT NULL UNIQUE,
    name_ar TEXT NOT NULL,
    sort_order INTEGER NOT NULL
);

-- 18. Exams
CREATE TABLE IF NOT EXISTS Exams (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    external_ref TEXT UNIQUE,
    stage_id INTEGER NOT NULL REFERENCES EducationalStages(id) ON DELETE RESTRICT,
    grade_id INTEGER NOT NULL REFERENCES Grades(id) ON DELETE RESTRICT,
    branch_id INTEGER NOT NULL REFERENCES Branches(id) ON DELETE RESTRICT,
    subject_id INTEGER NOT NULL REFERENCES Subjects(id) ON DELETE RESTRICT,
    curriculum_id INTEGER REFERENCES Curricula(id) ON DELETE SET NULL,
    academic_year_id INTEGER REFERENCES AcademicYears(id) ON DELETE SET NULL,
    exam_year INTEGER,
    round_id INTEGER REFERENCES ExamRounds(id) ON DELETE RESTRICT,
    exam_category TEXT NOT NULL CHECK (exam_category IN (
        'MINISTERIAL', 'FINAL', 'MIDYEAR', 'MONTHLY', 'GENERAL_BANK', 'CUSTOM', 'REVIEW_CANDIDATE'
    )),
    title_ar TEXT NOT NULL,
    paper_url TEXT,
    official_solution_url TEXT,
    source_id INTEGER NOT NULL REFERENCES Sources(id) ON DELETE RESTRICT,
    verification_level TEXT NOT NULL DEFAULT 'SOURCE_ATTACHED' CHECK (verification_level IN (
        'UNVERIFIED', 'SOURCE_ATTACHED', 'PEER_REVIEWED', 'OFFICIAL_VERIFIED', 'NEEDS_REVIEW', 'REJECTED'
    )),
    is_free_preview INTEGER NOT NULL DEFAULT 0 CHECK (is_free_preview IN (0, 1)),
    created_at TEXT NOT NULL DEFAULT (datetime('now'))
);

-- 13. Questions (Supports all 12 Iraqi question types + multi-part hierarchy + decoupled curriculum mapping)
CREATE TABLE IF NOT EXISTS Questions (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    external_ref TEXT UNIQUE,
    stage_id INTEGER NOT NULL REFERENCES EducationalStages(id) ON DELETE RESTRICT,
    grade_id INTEGER NOT NULL REFERENCES Grades(id) ON DELETE RESTRICT,
    branch_id INTEGER NOT NULL REFERENCES Branches(id) ON DELETE RESTRICT,
    subject_id INTEGER NOT NULL REFERENCES Subjects(id) ON DELETE RESTRICT,
    curriculum_id INTEGER REFERENCES Curricula(id) ON DELETE SET NULL,
    chapter_id INTEGER REFERENCES TextbookChapters(id) ON DELETE SET NULL,
    unit_id INTEGER REFERENCES Units(id) ON DELETE SET NULL,
    lesson_id INTEGER REFERENCES Lessons(id) ON DELETE SET NULL,
    topic_ar TEXT,
    exam_id INTEGER REFERENCES Exams(id) ON DELETE SET NULL,
    academic_year_id INTEGER REFERENCES AcademicYears(id) ON DELETE SET NULL,
    exam_year INTEGER,
    round_id INTEGER REFERENCES ExamRounds(id) ON DELETE SET NULL,
    question_number TEXT,
    part_label TEXT,
    parent_question_id INTEGER REFERENCES Questions(id) ON DELETE CASCADE,
    question_type TEXT NOT NULL CHECK (question_type IN (
        'MCQ',
        'TRUE_FALSE',
        'FILL_BLANK',
        'DEFINITION',
        'REASONING',
        'COMPARISON',
        'MATH_PROBLEM',
        'CHEMISTRY_PROBLEM',
        'ESSAY',
        'DIAGRAM_LABELING',
        'TABLE_BASED',
        'MULTI_PART'
    )),
    question_text_ar TEXT NOT NULL,
    question_text_normalized TEXT NOT NULL,
    math_latex TEXT,
    chemistry_formula TEXT,
    table_json TEXT,
    marks REAL NOT NULL DEFAULT 1.0,
    difficulty TEXT DEFAULT 'MEDIUM' CHECK (difficulty IN ('EASY', 'MEDIUM', 'HARD')),
    source_id INTEGER NOT NULL REFERENCES Sources(id) ON DELETE RESTRICT,
    verification_level TEXT NOT NULL DEFAULT 'SOURCE_ATTACHED' CHECK (verification_level IN (
        'UNVERIFIED', 'SOURCE_ATTACHED', 'PEER_REVIEWED', 'OFFICIAL_VERIFIED', 'NEEDS_REVIEW', 'REJECTED'
    )),
    is_test_data INTEGER NOT NULL DEFAULT 0 CHECK (is_test_data IN (0, 1)),
    created_at TEXT NOT NULL DEFAULT (datetime('now')),
    updated_at TEXT NOT NULL DEFAULT (datetime('now'))
);

-- Decoupled M:N curriculum version mapping so questions adapt cleanly across curriculum changes
CREATE TABLE IF NOT EXISTS QuestionCurriculumMappings (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    question_id INTEGER NOT NULL REFERENCES Questions(id) ON DELETE CASCADE,
    curriculum_id INTEGER NOT NULL REFERENCES Curricula(id) ON DELETE CASCADE,
    chapter_id INTEGER REFERENCES TextbookChapters(id) ON DELETE SET NULL,
    unit_id INTEGER REFERENCES Units(id) ON DELETE SET NULL,
    lesson_id INTEGER REFERENCES Lessons(id) ON DELETE SET NULL,
    relevance_status TEXT NOT NULL DEFAULT 'INCLUDED' CHECK (relevance_status IN ('INCLUDED', 'MOVED_CHAPTER', 'REMOVED_IN_VERSION')),
    notes_ar TEXT,
    UNIQUE(question_id, curriculum_id)
);

-- 15. QuestionOptions
CREATE TABLE IF NOT EXISTS QuestionOptions (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    question_id INTEGER NOT NULL REFERENCES Questions(id) ON DELETE CASCADE,
    option_label TEXT NOT NULL,
    option_text_ar TEXT NOT NULL,
    option_order INTEGER NOT NULL DEFAULT 1,
    is_correct INTEGER NOT NULL DEFAULT 0 CHECK (is_correct IN (0, 1))
);

-- 16. QuestionImages
CREATE TABLE IF NOT EXISTS QuestionImages (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    question_id INTEGER NOT NULL REFERENCES Questions(id) ON DELETE CASCADE,
    image_url TEXT,
    local_path TEXT,
    sha256 TEXT,
    image_role TEXT NOT NULL DEFAULT 'ORIGINAL_PAPER_SCAN' CHECK (image_role IN (
        'ORIGINAL_PAPER_SCAN', 'QUESTION_DIAGRAM', 'GRAPH', 'TABLE_IMAGE'
    )),
    width INTEGER,
    height INTEGER,
    caption_ar TEXT
);

-- 14. Answers
CREATE TABLE IF NOT EXISTS Answers (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    question_id INTEGER NOT NULL REFERENCES Questions(id) ON DELETE CASCADE,
    answer_text_ar TEXT NOT NULL,
    explanation_ar TEXT,
    marking_rubric_ar TEXT,
    is_official_model_answer INTEGER NOT NULL DEFAULT 0 CHECK (is_official_model_answer IN (0, 1)),
    source_id INTEGER NOT NULL REFERENCES Sources(id) ON DELETE RESTRICT,
    verification_level TEXT NOT NULL DEFAULT 'SOURCE_ATTACHED' CHECK (verification_level IN (
        'UNVERIFIED', 'SOURCE_ATTACHED', 'PEER_REVIEWED', 'OFFICIAL_VERIFIED', 'NEEDS_REVIEW', 'REJECTED'
    )),
    created_at TEXT NOT NULL DEFAULT (datetime('now'))
);

-- 17. AnswerImages
CREATE TABLE IF NOT EXISTS AnswerImages (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    answer_id INTEGER NOT NULL REFERENCES Answers(id) ON DELETE CASCADE,
    image_url TEXT,
    local_path TEXT,
    sha256 TEXT,
    image_role TEXT NOT NULL DEFAULT 'MODEL_SOLUTION_SCAN' CHECK (image_role IN (
        'MODEL_SOLUTION_SCAN', 'SOLUTION_DIAGRAM', 'STEPS_IMAGE'
    )),
    width INTEGER,
    height INTEGER,
    caption_ar TEXT
);

-- 21. VerificationRecords
CREATE TABLE IF NOT EXISTS VerificationRecords (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    entity_type TEXT NOT NULL CHECK (entity_type IN ('TEXTBOOK', 'EXAM', 'QUESTION', 'ANSWER')),
    entity_id INTEGER NOT NULL,
    source_id INTEGER NOT NULL REFERENCES Sources(id) ON DELETE RESTRICT,
    reviewer_admin_id INTEGER REFERENCES Admins(id) ON DELETE SET NULL,
    verification_level TEXT NOT NULL CHECK (verification_level IN (
        'UNVERIFIED', 'SOURCE_ATTACHED', 'PEER_REVIEWED', 'OFFICIAL_VERIFIED', 'NEEDS_REVIEW', 'REJECTED'
    )),
    checklist_json TEXT NOT NULL DEFAULT '{}',
    notes_ar TEXT,
    verified_at TEXT NOT NULL DEFAULT (datetime('now'))
);

-- 22. QuizSessions
CREATE TABLE IF NOT EXISTS QuizSessions (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    user_id INTEGER NOT NULL REFERENCES Users(id) ON DELETE CASCADE,
    mode TEXT NOT NULL CHECK (mode IN ('GENERAL_500', 'CUSTOM', 'MINISTERIAL_YEAR', 'MINISTERIAL_ROUND', 'FREE_PREVIEW')),
    grade_id INTEGER NOT NULL REFERENCES Grades(id),
    branch_id INTEGER NOT NULL REFERENCES Branches(id),
    subject_id INTEGER REFERENCES Subjects(id),
    exam_id INTEGER REFERENCES Exams(id),
    is_ranked INTEGER NOT NULL DEFAULT 0 CHECK (is_ranked IN (0, 1)),
    question_count INTEGER NOT NULL,
    question_ids_json TEXT NOT NULL DEFAULT '[]',
    status TEXT NOT NULL DEFAULT 'IN_PROGRESS' CHECK (status IN ('IN_PROGRESS', 'SUBMITTED', 'EXPIRED')),
    started_at TEXT NOT NULL DEFAULT (datetime('now')),
    submitted_at TEXT
);

-- 23. QuizResults
CREATE TABLE IF NOT EXISTS QuizResults (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    quiz_session_id INTEGER NOT NULL UNIQUE REFERENCES QuizSessions(id) ON DELETE CASCADE,
    user_id INTEGER NOT NULL REFERENCES Users(id) ON DELETE CASCADE,
    total_questions INTEGER NOT NULL,
    correct_count INTEGER NOT NULL DEFAULT 0,
    wrong_count INTEGER NOT NULL DEFAULT 0,
    skipped_count INTEGER NOT NULL DEFAULT 0,
    score_percent REAL NOT NULL DEFAULT 0.0,
    points_earned INTEGER NOT NULL DEFAULT 0,
    duration_sec INTEGER NOT NULL DEFAULT 0,
    answers_json TEXT NOT NULL DEFAULT '[]',
    graded_at TEXT NOT NULL DEFAULT (datetime('now'))
);

-- 24. StudentProgress
CREATE TABLE IF NOT EXISTS StudentProgress (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    user_id INTEGER NOT NULL REFERENCES Users(id) ON DELETE CASCADE,
    subject_id INTEGER NOT NULL REFERENCES Subjects(id) ON DELETE CASCADE,
    curriculum_id INTEGER REFERENCES Curricula(id) ON DELETE SET NULL,
    chapter_id INTEGER REFERENCES TextbookChapters(id) ON DELETE SET NULL,
    total_attempts INTEGER NOT NULL DEFAULT 0,
    passed_count INTEGER NOT NULL DEFAULT 0,
    review_needed_count INTEGER NOT NULL DEFAULT 0,
    avg_score REAL NOT NULL DEFAULT 0.0,
    best_score REAL NOT NULL DEFAULT 0.0,
    mastery_percent REAL NOT NULL DEFAULT 0.0,
    updated_at TEXT NOT NULL DEFAULT (datetime('now')),
    UNIQUE(user_id, subject_id, curriculum_id, chapter_id)
);

-- 25. Favorites
CREATE TABLE IF NOT EXISTS Favorites (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    user_id INTEGER NOT NULL REFERENCES Users(id) ON DELETE CASCADE,
    entity_type TEXT NOT NULL CHECK (entity_type IN ('TEXTBOOK', 'EXAM', 'QUESTION')),
    entity_id INTEGER NOT NULL,
    created_at TEXT NOT NULL DEFAULT (datetime('now')),
    UNIQUE(user_id, entity_type, entity_id)
);

-- 26. Subscriptions
CREATE TABLE IF NOT EXISTS Subscriptions (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    user_id INTEGER NOT NULL REFERENCES Users(id) ON DELETE CASCADE,
    plan_code TEXT NOT NULL,
    provider TEXT NOT NULL CHECK (provider IN ('GOOGLE_PLAY', 'APPLE_IAP', 'PREPAID_CODE', 'ADMIN_GRANT')),
    external_tx_id TEXT UNIQUE,
    status TEXT NOT NULL CHECK (status IN ('ACTIVE', 'EXPIRED', 'CANCELLED', 'PENDING')),
    starts_at TEXT NOT NULL,
    expires_at TEXT NOT NULL,
    created_at TEXT NOT NULL DEFAULT (datetime('now'))
);

-- 27. SubscriptionCodes
CREATE TABLE IF NOT EXISTS SubscriptionCodes (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    code_hash TEXT NOT NULL UNIQUE,
    code_prefix TEXT NOT NULL,
    plan_code TEXT NOT NULL,
    duration_days INTEGER NOT NULL,
    is_redeemed INTEGER NOT NULL DEFAULT 0 CHECK (is_redeemed IN (0, 1)),
    redeemed_by_user_id INTEGER REFERENCES Users(id) ON DELETE SET NULL,
    redeemed_at TEXT,
    expires_at TEXT,
    created_by_admin_id INTEGER REFERENCES Admins(id) ON DELETE SET NULL,
    created_at TEXT NOT NULL DEFAULT (datetime('now'))
);

-- 28. Notifications
CREATE TABLE IF NOT EXISTS Notifications (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    user_id INTEGER REFERENCES Users(id) ON DELETE CASCADE,
    title_ar TEXT NOT NULL,
    body_ar TEXT NOT NULL,
    category TEXT NOT NULL DEFAULT 'SYSTEM',
    deep_link TEXT,
    is_read INTEGER NOT NULL DEFAULT 0 CHECK (is_read IN (0, 1)),
    created_at TEXT NOT NULL DEFAULT (datetime('now'))
);

-- 29. Leaderboards
CREATE TABLE IF NOT EXISTS Leaderboards (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    season_code TEXT NOT NULL,
    scope TEXT NOT NULL CHECK (scope IN ('IRAQ', 'GOVERNORATE')),
    governorate_ar TEXT,
    grade_id INTEGER NOT NULL REFERENCES Grades(id),
    branch_id INTEGER NOT NULL REFERENCES Branches(id),
    user_id INTEGER NOT NULL REFERENCES Users(id) ON DELETE CASCADE,
    total_points INTEGER NOT NULL DEFAULT 0,
    accuracy_percent REAL NOT NULL DEFAULT 0.0,
    correct_count INTEGER NOT NULL DEFAULT 0,
    wrong_count INTEGER NOT NULL DEFAULT 0,
    skipped_count INTEGER NOT NULL DEFAULT 0,
    rank_position INTEGER,
    updated_at TEXT NOT NULL DEFAULT (datetime('now')),
    UNIQUE(season_code, scope, governorate_ar, grade_id, branch_id, user_id)
);

-- 30. Messages
CREATE TABLE IF NOT EXISTS Messages (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    thread_id TEXT NOT NULL,
    sender_user_id INTEGER NOT NULL REFERENCES Users(id) ON DELETE CASCADE,
    recipient_user_id INTEGER REFERENCES Users(id) ON DELETE SET NULL,
    thread_type TEXT NOT NULL DEFAULT 'SUPPORT' CHECK (thread_type IN ('SUPPORT', 'STUDY_QA', 'ANNOUNCEMENT')),
    body_ar TEXT NOT NULL,
    attachment_url TEXT,
    is_read INTEGER NOT NULL DEFAULT 0 CHECK (is_read IN (0, 1)),
    created_at TEXT NOT NULL DEFAULT (datetime('now'))
);

-- 32. AuditLogs
CREATE TABLE IF NOT EXISTS AuditLogs (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    admin_id INTEGER REFERENCES Admins(id) ON DELETE SET NULL,
    actor_user_id INTEGER REFERENCES Users(id) ON DELETE SET NULL,
    action TEXT NOT NULL,
    entity_type TEXT NOT NULL,
    entity_id TEXT,
    before_json TEXT,
    after_json TEXT,
    ip_address TEXT,
    created_at TEXT NOT NULL DEFAULT (datetime('now'))
);
