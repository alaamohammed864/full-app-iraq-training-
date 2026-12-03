-- Iraqi Education Platform - Indexes & Full-Text Search (FTS5)
PRAGMA foreign_keys = ON;

-- High-volume composite & lookup indexes for millions of questions & thousands of textbooks
CREATE INDEX IF NOT EXISTS idx_curricula_lookup
    ON Curricula(grade_id, branch_id, subject_id, academic_year_id, is_active);

CREATE INDEX IF NOT EXISTS idx_textbooks_curriculum
    ON Textbooks(curriculum_id, edition_year, verification_level);

CREATE INDEX IF NOT EXISTS idx_textbooks_sha256
    ON Textbooks(sha256);

CREATE INDEX IF NOT EXISTS idx_chapters_textbook
    ON TextbookChapters(textbook_id, chapter_number);

CREATE INDEX IF NOT EXISTS idx_units_curriculum
    ON Units(curriculum_id, chapter_id, unit_number);

CREATE INDEX IF NOT EXISTS idx_lessons_unit
    ON Lessons(unit_id, lesson_number);

CREATE INDEX IF NOT EXISTS idx_exams_filter
    ON Exams(grade_id, branch_id, subject_id, exam_year, round_id, exam_category);

CREATE INDEX IF NOT EXISTS idx_questions_search_filter
    ON Questions(grade_id, branch_id, subject_id, exam_year, round_id, question_type, verification_level);

CREATE INDEX IF NOT EXISTS idx_questions_chapter
    ON Questions(chapter_id, unit_id, lesson_id);

CREATE INDEX IF NOT EXISTS idx_questions_exam
    ON Questions(exam_id, parent_question_id);

CREATE INDEX IF NOT EXISTS idx_qcm_curriculum
    ON QuestionCurriculumMappings(curriculum_id, relevance_status);

CREATE INDEX IF NOT EXISTS idx_answers_question
    ON Answers(question_id, is_official_model_answer, verification_level);

CREATE INDEX IF NOT EXISTS idx_options_question
    ON QuestionOptions(question_id, option_order);

CREATE INDEX IF NOT EXISTS idx_qimages_question
    ON QuestionImages(question_id);

CREATE INDEX IF NOT EXISTS idx_aimages_answer
    ON AnswerImages(answer_id);

CREATE INDEX IF NOT EXISTS idx_verification_entity
    ON VerificationRecords(entity_type, entity_id, verification_level);

CREATE INDEX IF NOT EXISTS idx_quiz_sessions_user
    ON QuizSessions(user_id, status, started_at);

CREATE INDEX IF NOT EXISTS idx_quiz_results_user
    ON QuizResults(user_id, graded_at);

CREATE INDEX IF NOT EXISTS idx_progress_user_subj
    ON StudentProgress(user_id, subject_id);

CREATE INDEX IF NOT EXISTS idx_favorites_user
    ON Favorites(user_id, entity_type);

CREATE INDEX IF NOT EXISTS idx_subscriptions_user_status
    ON Subscriptions(user_id, status, expires_at);

CREATE INDEX IF NOT EXISTS idx_notifications_user_read
    ON Notifications(user_id, is_read, created_at);

CREATE INDEX IF NOT EXISTS idx_leaderboards_rank
    ON Leaderboards(season_code, scope, grade_id, branch_id, total_points DESC);

CREATE INDEX IF NOT EXISTS idx_messages_thread
    ON Messages(thread_id, created_at);

CREATE INDEX IF NOT EXISTS idx_audit_logs_entity
    ON AuditLogs(entity_type, entity_id, created_at);

-- FTS5 Full-Text Search for Arabic & normalized question text, topic, and math/chemistry metadata
CREATE VIRTUAL TABLE IF NOT EXISTS QuestionsFTS USING fts5(
    question_text_ar,
    question_text_normalized,
    topic_ar,
    content='Questions',
    content_rowid='id',
    tokenize='unicode61 remove_diacritics 2'
);

CREATE TRIGGER IF NOT EXISTS trg_questions_ai AFTER INSERT ON Questions BEGIN
    INSERT INTO QuestionsFTS(rowid, question_text_ar, question_text_normalized, topic_ar)
    VALUES (new.id, new.question_text_ar, new.question_text_normalized, COALESCE(new.topic_ar, ''));
END;

CREATE TRIGGER IF NOT EXISTS trg_questions_ad AFTER DELETE ON Questions BEGIN
    INSERT INTO QuestionsFTS(QuestionsFTS, rowid, question_text_ar, question_text_normalized, topic_ar)
    VALUES ('delete', old.id, old.question_text_ar, old.question_text_normalized, COALESCE(old.topic_ar, ''));
END;

CREATE TRIGGER IF NOT EXISTS trg_questions_au AFTER UPDATE ON Questions BEGIN
    INSERT INTO QuestionsFTS(QuestionsFTS, rowid, question_text_ar, question_text_normalized, topic_ar)
    VALUES ('delete', old.id, old.question_text_ar, old.question_text_normalized, COALESCE(old.topic_ar, ''));
    INSERT INTO QuestionsFTS(rowid, question_text_ar, question_text_normalized, topic_ar)
    VALUES (new.id, new.question_text_ar, new.question_text_normalized, COALESCE(new.topic_ar, ''));
END;
