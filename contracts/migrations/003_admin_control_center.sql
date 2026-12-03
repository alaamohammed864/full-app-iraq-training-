-- Iraqi Education Platform - Admin Control Center Migration (PROMPT 07)
PRAGMA foreign_keys = ON;

-- Pre-publish content review pipeline (6 statuses: NEW, PROCESSING, NEEDS_REVIEW, APPROVED, PUBLISHED, REJECTED)
CREATE TABLE IF NOT EXISTS ContentWorkflowItems (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    entity_type TEXT NOT NULL CHECK (entity_type IN ('TEXTBOOK', 'EXAM', 'QUESTION', 'CHAPTER', 'CURRICULUM')),
    entity_id INTEGER NOT NULL,
    title_ar TEXT NOT NULL,
    grade_code TEXT,
    subject_code TEXT,
    source_id INTEGER REFERENCES Sources(id) ON DELETE SET NULL,
    workflow_status TEXT NOT NULL DEFAULT 'NEW' CHECK (workflow_status IN (
        'NEW', 'PROCESSING', 'NEEDS_REVIEW', 'APPROVED', 'PUBLISHED', 'REJECTED'
    )),
    assigned_reviewer_id INTEGER REFERENCES Admins(id) ON DELETE SET NULL,
    submitted_by_admin_id INTEGER REFERENCES Admins(id) ON DELETE SET NULL,
    approved_by_admin_id INTEGER REFERENCES Admins(id) ON DELETE SET NULL,
    published_by_admin_id INTEGER REFERENCES Admins(id) ON DELETE SET NULL,
    review_notes_ar TEXT,
    updated_at TEXT NOT NULL DEFAULT (datetime('now')),
    created_at TEXT NOT NULL DEFAULT (datetime('now')),
    UNIQUE(entity_type, entity_id)
);

CREATE TABLE IF NOT EXISTS ContentWorkflowHistory (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    workflow_item_id INTEGER NOT NULL REFERENCES ContentWorkflowItems(id) ON DELETE CASCADE,
    actor_admin_id INTEGER REFERENCES Admins(id) ON DELETE SET NULL,
    from_status TEXT,
    to_status TEXT NOT NULL,
    notes_ar TEXT,
    created_at TEXT NOT NULL DEFAULT (datetime('now'))
);

-- Subscription pricing catalog & revenue ledger (IQD)
CREATE TABLE IF NOT EXISTS SubscriptionPlans (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    plan_code TEXT NOT NULL UNIQUE,
    title_ar TEXT NOT NULL,
    duration_days INTEGER NOT NULL,
    price_iqd INTEGER NOT NULL DEFAULT 0,
    is_active INTEGER NOT NULL DEFAULT 1 CHECK (is_active IN (0, 1)),
    features_json TEXT NOT NULL DEFAULT '[]',
    updated_at TEXT NOT NULL DEFAULT (datetime('now'))
);

CREATE TABLE IF NOT EXISTS SubscriptionTransactions (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    user_id INTEGER NOT NULL REFERENCES Users(id) ON DELETE CASCADE,
    subscription_id INTEGER REFERENCES Subscriptions(id) ON DELETE SET NULL,
    plan_code TEXT NOT NULL,
    tx_type TEXT NOT NULL CHECK (tx_type IN ('ACTIVATION', 'EXTENSION', 'CODE_REDEEM', 'CANCELLATION_REFUND')),
    amount_iqd INTEGER NOT NULL DEFAULT 0,
    admin_id INTEGER REFERENCES Admins(id) ON DELETE SET NULL,
    notes_ar TEXT,
    created_at TEXT NOT NULL DEFAULT (datetime('now'))
);

-- Targeted & Automated Notification Rules
CREATE TABLE IF NOT EXISTS NotificationCampaigns (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    target_scope TEXT NOT NULL CHECK (target_scope IN ('ALL', 'GRADE', 'SUBJECT', 'STUDENT', 'AUTO')),
    target_grade_code TEXT,
    target_subject_code TEXT,
    target_user_id INTEGER REFERENCES Users(id) ON DELETE SET NULL,
    title_ar TEXT NOT NULL,
    body_ar TEXT NOT NULL,
    category TEXT NOT NULL DEFAULT 'SYSTEM',
    recipients_count INTEGER NOT NULL DEFAULT 0,
    created_by_admin_id INTEGER REFERENCES Admins(id) ON DELETE SET NULL,
    created_at TEXT NOT NULL DEFAULT (datetime('now'))
);

CREATE TABLE IF NOT EXISTS AutoNotificationRules (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    rule_code TEXT NOT NULL UNIQUE,
    title_ar TEXT NOT NULL,
    body_template_ar TEXT NOT NULL,
    trigger_event TEXT NOT NULL,
    target_scope TEXT NOT NULL DEFAULT 'ALL',
    is_enabled INTEGER NOT NULL DEFAULT 1 CHECK (is_enabled IN (0, 1)),
    trigger_count INTEGER NOT NULL DEFAULT 0,
    last_triggered_at TEXT
);

CREATE INDEX IF NOT EXISTS idx_workflow_status
    ON ContentWorkflowItems(workflow_status, entity_type, updated_at);

CREATE INDEX IF NOT EXISTS idx_sub_tx_created
    ON SubscriptionTransactions(created_at, plan_code);

CREATE INDEX IF NOT EXISTS idx_notif_campaigns_created
    ON NotificationCampaigns(created_at, target_scope);
