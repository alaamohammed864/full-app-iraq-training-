#!/usr/bin/env python3
"""
Role-Based Access Control (RBAC) & Audit Helpers for the Iraqi Education Admin Control Center.
Defines the 5 canonical roles:
  - SUPER_ADMIN (Super Admin)
  - CONTENT_MANAGER (Content Manager)
  - TEACHER_REVIEWER (Teacher / Reviewer)
  - SUPPORT (Support)
  - FINANCIAL_ADMIN (Financial Admin)
"""
import json
import sqlite3

ROLE_DEFINITIONS: dict[str, dict] = {
    "SUPER_ADMIN": {
        "code": "SUPER_ADMIN",
        "title_en": "Super Admin",
        "title_ar": "المدير العام (Super Admin)",
        "description_ar": "صلاحيات كاملة لإدارة النظام والفريق والمحتوى والمالية والنسخ الاحتياطي.",
        "permissions": ["ALL"],
    },
    "CONTENT_MANAGER": {
        "code": "CONTENT_MANAGER",
        "title_en": "Content Manager",
        "title_ar": "مدير المحتوى والمناهج (Content Manager)",
        "description_ar": "إدارة الصفوف والمواد والمناهج والكتب ورفع PDF واعتماد ونشر المحتوى.",
        "permissions": [
            "dashboard.view",
            "curriculum.view",
            "curriculum.manage",
            "content.review",
            "content.publish",
            "notifications.send",
            "audit.view",
        ],
    },
    "TEACHER_REVIEWER": {
        "code": "TEACHER_REVIEWER",
        "title_en": "Teacher/Reviewer",
        "title_ar": "مدرس ومراجع علمي (Teacher/Reviewer)",
        "description_ar": "مراجعة الأسئلة والحلول النموذجية والمصادر وتحريك حالة المحتوى للمراجعة أو الاعتماد.",
        "permissions": [
            "dashboard.view",
            "curriculum.view",
            "curriculum.author_questions",
            "content.review",
            "students.view",
        ],
    },
    "SUPPORT": {
        "code": "SUPPORT",
        "title_en": "Support",
        "title_ar": "الدعم الفني والطلبة (Support)",
        "description_ar": "الرد على محادثات الطلبة وإرسال الإشعارات الموجهة ومتابعة الحسابات والحظر.",
        "permissions": [
            "dashboard.view",
            "students.view",
            "students.manage",
            "chats.manage",
            "notifications.send",
        ],
    },
    "FINANCIAL_ADMIN": {
        "code": "FINANCIAL_ADMIN",
        "title_en": "Financial Admin",
        "title_ar": "المدير المالي والاشتراكات (Financial Admin)",
        "description_ar": "تسعير الباقات، إنشاء أكواد التفعيل، تفعيل وتمديد وإلغاء اشتراكات PLUS ومراجعة الإيرادات.",
        "permissions": [
            "dashboard.view",
            "students.view",
            "subscriptions.view",
            "subscriptions.manage",
            "notifications.send",
            "audit.view",
        ],
    },
}

# Backwards-compatible mapping for any legacy PROMPT 02 admin_role values
LEGACY_ROLE_MAP = {
    "CONTENT_VERIFIER": "TEACHER_REVIEWER",
    "MODERATOR": "SUPPORT",
    "FINANCE_ADMIN": "FINANCIAL_ADMIN",
}

ALL_ATOMIC_PERMISSIONS = [
    "dashboard.view",
    "students.view",
    "students.manage",
    "curriculum.view",
    "curriculum.manage",
    "curriculum.author_questions",
    "content.review",
    "content.publish",
    "subscriptions.view",
    "subscriptions.manage",
    "notifications.send",
    "chats.manage",
    "admins.manage",
    "audit.view",
    "backups.manage",
]


def normalize_admin_role(raw_role: str | None) -> str:
    code = (raw_role or "").strip().upper()
    code = LEGACY_ROLE_MAP.get(code, code)
    if code not in ROLE_DEFINITIONS:
        raise ValueError(f"Invalid admin role: {raw_role}")
    return code


def permissions_for_role(admin_role: str) -> list[str]:
    canonical = normalize_admin_role(admin_role)
    perms = ROLE_DEFINITIONS[canonical]["permissions"]
    if "ALL" in perms:
        return list(ALL_ATOMIC_PERMISSIONS)
    return list(perms)


def has_permission(admin_role: str, required_permission: str, custom_permissions_json: str | None = None) -> bool:
    canonical = normalize_admin_role(admin_role)
    if canonical == "SUPER_ADMIN":
        return True
    effective = set(permissions_for_role(canonical))
    if custom_permissions_json:
        try:
            extra = json.loads(custom_permissions_json)
            if isinstance(extra, list):
                if "ALL" in extra:
                    return True
                effective.update(str(p) for p in extra)
        except Exception:
            pass
    return required_permission in effective


def write_audit_log(
    conn: sqlite3.Connection,
    admin_id: int | None,
    actor_user_id: int | None,
    action: str,
    entity_type: str,
    entity_id: str | int | None = None,
    before_obj: dict | None = None,
    after_obj: dict | None = None,
    ip_address: str | None = None,
) -> None:
    conn.execute(
        """INSERT INTO AuditLogs(admin_id, actor_user_id, action, entity_type, entity_id, before_json, after_json, ip_address)
           VALUES (?, ?, ?, ?, ?, ?, ?, ?)""",
        (
            admin_id,
            actor_user_id,
            action,
            entity_type,
            str(entity_id) if entity_id is not None else None,
            json.dumps(before_obj, ensure_ascii=False) if before_obj is not None else None,
            json.dumps(after_obj, ensure_ascii=False) if after_obj is not None else None,
            ip_address,
        ),
    )


def ensure_admin_portal_schema_and_seeds(conn: sqlite3.Connection) -> None:
    """Safely upgrades older SQLite databases to support all 5 Admin roles & Admin Control Center tables."""
    # Check if Admins table needs CHECK constraint upgrade (older DBs lacked CONTENT_MANAGER, TEACHER_REVIEWER, SUPPORT, FINANCIAL_ADMIN)
    row = conn.execute(
        "SELECT sql FROM sqlite_master WHERE type='table' AND name='Admins'"
    ).fetchone()
    if row and row[0] and "CONTENT_MANAGER" not in row[0]:
        conn.execute("PRAGMA foreign_keys = OFF;")
        conn.executescript(
            """
            CREATE TABLE Admins_new (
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
            INSERT INTO Admins_new(id, user_id, admin_role, permissions_json, is_active, created_at)
            SELECT id, user_id, admin_role, permissions_json, is_active, created_at FROM Admins;
            DROP TABLE Admins;
            ALTER TABLE Admins_new RENAME TO Admins;
            """
        )
        conn.execute("PRAGMA foreign_keys = ON;")

    # Ensure display_name_ar exists if created from an older migration
    cols = {r[1] for r in conn.execute("PRAGMA table_info(Admins)").fetchall()}
    if "display_name_ar" not in cols:
        conn.execute("ALTER TABLE Admins ADD COLUMN display_name_ar TEXT;")

    # Seed default PLUS subscription plans if missing
    default_plans = [
        (
            "PLUS_MONTHLY",
            "اشتراك PLUS الشهري",
            30,
            15000,
            json.dumps(["الاختبارات الوزارية الكاملة", "التحليل الذكي للأخطاء", "خطة الدراسة اليومية"], ensure_ascii=False),
        ),
        (
            "PLUS_TERM",
            "اشتراك PLUS الفصلي",
            120,
            40000,
            json.dumps(["جميع ميزات الشهري", "بنك الأسئلة المحفوظة", "المساعد التعليمي الذكي"], ensure_ascii=False),
        ),
        (
            "PLUS_YEARLY",
            "اشتراك PLUS السنوي الذهبي",
            365,
            75000,
            json.dumps(["وصول كامل لجميع السنوات والأدوار", "أولوية الدعم الأكاديمي", "تحديثات المنهج الفورية"], ensure_ascii=False),
        ),
    ]
    conn.executemany(
        """INSERT OR IGNORE INTO SubscriptionPlans(plan_code, title_ar, duration_days, price_iqd, is_active, features_json)
           VALUES (?, ?, ?, ?, 1, ?)""",
        default_plans,
    )

    # Seed default automated notification rules if missing
    default_rules = [
        (
            "AUTO_WELCOME_STUDENT",
            "ترحيب تلقائي بالطالب الجديد",
            "أهلاً بك في منصة التعليم العراقية! اختر صفك وفرعك وابدأ أول اختبار تشخيصي.",
            "ON_STUDENT_REGISTER",
            "STUDENT",
        ),
        (
            "AUTO_CONTENT_PUBLISHED",
            "إشعار نشر محتوى وزاري جديد",
            "تم اعتماد ونشر أسئلة وكتب منهجية جديدة للصف المستهدف — راجع المكتبة الآن.",
            "ON_CONTENT_PUBLISHED",
            "GRADE",
        ),
        (
            "AUTO_PLUS_EXPIRING",
            "تنبيه قرب انتهاء اشتراك PLUS",
            "باقي أقل من 7 أيام على انتهاء اشتراك PLUS الخاص بك. جدد باقتك للحفاظ على التقدم.",
            "ON_SUBSCRIPTION_EXPIRING",
            "STUDENT",
        ),
    ]
    conn.executemany(
        """INSERT OR IGNORE INTO AutoNotificationRules(rule_code, title_ar, body_template_ar, trigger_event, target_scope, is_enabled)
           VALUES (?, ?, ?, ?, ?, 1)""",
        default_rules,
    )
    conn.commit()
