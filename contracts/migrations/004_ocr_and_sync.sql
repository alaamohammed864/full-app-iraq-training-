-- Migration 004: Automated OCR Pipeline & Student Sync Extensions
-- Keeps anti-fabrication invariant: OCR outputs always enter NEEDS_REVIEW with is_official_model_answer = 0.

PRAGMA foreign_keys = ON;

CREATE TABLE IF NOT EXISTS OcrJobs (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    exam_id INTEGER,
    textbook_id INTEGER,
    requested_by_user_id INTEGER,
    source_path TEXT NOT NULL,
    sha256 TEXT,
    width INTEGER,
    height INTEGER,
    engine TEXT NOT NULL DEFAULT 'tesseract-ara',
    status TEXT NOT NULL DEFAULT 'QUEUED'
        CHECK (status IN ('QUEUED', 'PROCESSING', 'NEEDS_REVIEW', 'APPROVED', 'PUBLISHED', 'FAILED')),
    confidence REAL NOT NULL DEFAULT 0.0,
    extracted_text_ar TEXT,
    error_message TEXT,
    reviewed_by_admin_id INTEGER,
    created_question_id INTEGER,
    created_at TEXT NOT NULL DEFAULT (datetime('now')),
    updated_at TEXT NOT NULL DEFAULT (datetime('now')),
    FOREIGN KEY (exam_id) REFERENCES Exams(id) ON DELETE SET NULL,
    FOREIGN KEY (textbook_id) REFERENCES Textbooks(id) ON DELETE SET NULL,
    FOREIGN KEY (requested_by_user_id) REFERENCES Users(id) ON DELETE SET NULL,
    FOREIGN KEY (reviewed_by_admin_id) REFERENCES Users(id) ON DELETE SET NULL,
    FOREIGN KEY (created_question_id) REFERENCES Questions(id) ON DELETE SET NULL
);

CREATE INDEX IF NOT EXISTS idx_ocr_jobs_status
    ON OcrJobs(status, created_at DESC);

CREATE INDEX IF NOT EXISTS idx_ocr_jobs_exam
    ON OcrJobs(exam_id, status);

CREATE TABLE IF NOT EXISTS SyncCheckpoints (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    user_id INTEGER NOT NULL,
    device_id TEXT NOT NULL,
    last_question_sync_at TEXT NOT NULL DEFAULT (datetime('now')),
    last_quiz_sync_at TEXT,
    app_version TEXT,
    created_at TEXT NOT NULL DEFAULT (datetime('now')),
    updated_at TEXT NOT NULL DEFAULT (datetime('now')),
    UNIQUE (user_id, device_id),
    FOREIGN KEY (user_id) REFERENCES Users(id) ON DELETE CASCADE
);
