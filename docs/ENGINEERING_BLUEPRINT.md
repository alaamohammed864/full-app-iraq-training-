# الوثيقة الهندسية المرجعية — منصة التعليم العراقية الشاملة
**IRAQI EDUCATION PLATFORM – منصة التعليم العراقية**  
**الإصدار:** 1.0 (المرحلة 0 – التأسيس الهندسي)  
**التاريخ:** 2026-12-02  
**الحالة:** معتمد للانتقال إلى المرحلة الأولى بعد مراجعة المالك التقني

---

## 1. الرؤية والنطاق المنهجي (Scope & Curriculum Flexibility)

تهدف المنصة إلى خدمة الطلبة في جميع أنحاء العراق عبر نظام موحد يغطي المناهج العراقية الرسمية، مع فصل كامل بين واجهات التطبيق (Android / iOS مستقبلاً) والخادم وقاعدة البيانات.

### الصفوف المغطاة والقابلية للتوسع
| المرحلة | الصفوف الحالية (الإطلاق الأساسي) | التوسع المستقبلي المهيأ في البنية |
|---|---|---|
| **المرحلة الابتدائية** | السادس الابتدائي | الأول، الثاني، الثالث، الرابع، الخامس الابتدائي (مفعّل عبر حقل `is_active` دون تعديل الجداول) |
| **المرحلة المتوسطة** | الأول المتوسط، الثاني المتوسط، الثالث المتوسط | — |
| **المرحلة الإعدادية** | الرابع الإعدادي، الخامس الإعدادي، السادس الإعدادي | الفروع المهنية والإسلامية مستقبلاً |

### قاعدة الفروع والتخصصات الديناميكية
لا تفترض المنصة أن جميع الصفوف أو السنوات المنهجية تمتلك الفروع نفسها:
- **السادس الابتدائي والمتوسط (الأول – الثالث):** فرع وحيد `عام (GENERAL)`.
- **الرابع والخامس الإعدادي:** فرعان `علمي (SCIENTIFIC)` و`أدبي (LITERARY)`.
- **السادس الإعدادي:** يدعم تغيّر الفروع حسب **السنة المنهجية** (مثل: `أحيائي` و`تطبيقي` للسنوات 2017–2023، و`علمي` و`أدبي` للسنوات 2024 فما فوق) عبر جدول الربط الثلاثي `grade_year_branches` الذي يربط `(الصف + السنة الدراسية + الفرع)`.

---

## 2. بنية المشروع العامة (System Architecture)

تعتمد المنصة على **بنية متعددة الطبقات مفصولة كلياً (Decoupled Multi-Tier Architecture)** بحيث تكون قواعد البيانات ومنطق التصحيح واحتساب النقاط والاشتراكات معزولة تماماً في طبقة الخادم:

```text
+-------------------------------------------------------------------+
|                        طبقة العملاء (Clients)                      |
|  +-----------------------+  +-------------------+  +-----------+  |
|  |  Android App          |  |  iOS App (مستقبلاً) |  | Admin Web |  |
|  |  Kotlin + Compose     |  |  Swift + SwiftUI  |  | Next.js   |  |
|  +-----------+-----------+  +---------+---------+  +-----+-----+  |
+--------------|------------------------|------------------|--------+
               | HTTPS / REST (OpenAPI 3.1) + WebSocket / FCM
+--------------v------------------------v------------------v--------+
|                    بوابة الخادم (API Gateway & Auth)               |
|         Firebase ID Token / JWT + RBAC + Rate Limiter             |
+-------------------------------------------------------------------+
|                  خدمات الخادم الأساسية (Core Services)              |
|  +----------------+  +------------------+  +-------------------+  |
|  | Curriculum &   |  | Quiz Engine &    |  | Analytics &       |  |
|  | Ministerial API|  | Anti-Cheat Grader|  | Iraq Leaderboard  |  |
|  +----------------+  +------------------+  +-------------------+  |
|  +----------------+  +------------------+  +-------------------+  |
|  | PLUS Billing   |  | Notifications &  |  | Admin Moderation  |  |
|  | & Entitlements |  | Realtime Chat    |  | & Verification    |  |
|  +----------------+  +------------------+  +-------------------+  |
+--------------+------------------------+------------------+--------+
               |                        |                  |
+--------------v--------+  +------------v-------+  +-------v--------+
| PostgreSQL 16         |  | Redis Cluster      |  | Object Storage |
| (البيانات العلائقية)   |  | (الترتيب والمؤقتات)  |  | + CDN (PDF/MP4)|
+-----------------------+  +--------------------+  +----------------+
               ^
               | (تدقيق إلزامي قبل النشر)
+--------------+----------------------------------------------------+
|         خط سحب والتحقق من البيانات (Ingestion & QA Pipeline)        |
|   المصادر الرسمية -> تنزيل وتجزئة SHA-256 -> استخراج -> تدقيق بشري |
+-------------------------------------------------------------------+
```

### مبدأ الجاهزية لتطبيق iOS
1. جميع العقود البرمجية معرّفة بملف **OpenAPI 3.1** موحد وتوقيتات **ISO-8601 UTC**.
2. جميع الحسابات الحساسة (التصحيح، احتساب نقاط الترتيب، التحقق من صلاحية اشتراك PLUS، تحديد الفروع المتاحة لكل صف وسنة) تتم في **الخادم فقط**.
3. يمكن إضافة وحدة Kotlin Multiplatform (`:shared`) مستقبلاً لمشاركة نماذج البيانات (DTOs) وقواعد التحقق بين Android وiOS دون المساس بالخادم.

---

## 3. التقنيات المستخدمة وأسباب اختيارها (Tech Stack & Rationale)

| الطبقة | التقنية المختارة | سبب الاختيار الهندسي |
|---|---|---|
| **تطبيق Android** | Kotlin + Jetpack Compose + Material 3 | واجهة حديثة وسريعة الاستجابة تدعم اللغة العربية واتجاه RTL أصلياً، مع التكيف التلقائي للشاشات (هواتف، أجهزة لوحية). |
| **معمارية التطبيق** | Clean Architecture + MVVM + StateFlow | فصل تام بين الواجهة (`ui`) ومنطق المجال (`domain`) ومصادر البيانات (`data`) لتسهيل الصيانة والاختبار. |
| **التنقل والتسلسل** | Navigation Compose (`@Serializable`) + `kotlinx.serialization` | تنقل آمن الأنواع (Type-safe) بين الشاشات وسلاسة تمرير المعاملات (الصف، المادة، السنة، الدور). |
| **الشبكة والبيانات المحلية** | Retrofit + OkHttp + Moshi + Room + DataStore | استهلاك موثوق لـ REST APIs مع تخزين محلي (Offline Cache) للكتب المحمّلة ومسودات الاختبارات وإعدادات الطالب. |
| **الوسائط والرسوم** | Media3 (ExoPlayer) + Coil + Compose Canvas / Vico | تشغيل سلس لمقاطع المراجعة القصيرة (Reels)، تحميل سريع للصور، ورسوم بيانية دقيقة لتحليل أداء الطالب. |
| **المصادقة والدفع** | Credential Manager (Google Sign-In) + Play Billing | مصادقة موثوقة بدون كلمات مرور ضعيفة، مع تحقق خادمي كامل لإيصالات اشتراكات PLUS. |
| **الخادم الخلفي (Backend)** | API REST معزول (Ktor / Node.js TypeScript على Cloud Run) | أداء عالٍ، قابلية توسع تلقائي أوقات ذروة الامتحانات الوزارية، وفصل كامل عن واجهة المستخدم. |
| **قاعدة البيانات الرئيسية** | PostgreSQL 16 | ضمان التكامل المرجعي (ACID & Foreign Keys) بين الصفوف والفروع والمواد والأسئلة والمصادر والحلول الرسمية. |
| **الترتيب الفوري والمؤقتات** | Redis (`Sorted Sets`) | حساب الترتيب على مستوى العراق والمحافظات في أقل من 5 أجزاء من الثانية لمئات الآلاف من الطلبة. |
| **التخزين والبث** | Object Storage (S3/GCS) + CDN | تخزين آمن لملفات PDF للكتب والأسئلة الوزارية الممسوحة ضوئياً ومقاطع الفيديو التعليمية مع تسريع التحميل. |
| **الإشعارات والمحادثات** | Firebase Cloud Messaging (FCM) + WebSockets | إشعارات فورية لمواعيد الامتحانات والمنافسات ومحادثات الدعم والمجموعات الدراسية. |
| **لوحة تحكم الإدارة** | Next.js (TypeScript) + RTL UI | واجهة مراجعة مقسومة الشاشة (ملف الوزارة الأصلي مقابل السؤال والحل) مع سجل تدقيق كامل. |

---

## 4. هيكل المجلدات المعتمد (Repository & Module Structure)

```text
IraqiEducationPlatform/
├── docs/                                # الوثائق الهندسية وسجل المصادر وتقدم المراحل
│   ├── ENGINEERING_BLUEPRINT.md
│   ├── DATA_SOURCES_REGISTRY.md
│   └── PHASE_TRACKER.md
├── contracts/                           # عقود التكامل المشتركة (Android + iOS + Web)
│   ├── openapi/v1/api-spec.yaml
│   └── migrations/001_initial_schema.sql
├── backend/                             # الخادم الخلفي المفصول كلياً عن التطبيق
│   ├── src/modules/
│   │   ├── auth/                        # التحقق من الهوية والصلاحيات
│   │   ├── curriculum/                  # الصفوف، الفروع، السنوات، الكتب المدرسية
│   │   ├── ministerial/                 # الأسئلة الوزارية، الأدوار، الحلول النموذجية
│   │   ├── quizzes/                     # محرك الاختبارات العامة والمخصصة والوزارية
│   │   ├── analytics/                   # تحليل أداء الطالب ونقاط الضعف
│   │   ├── leaderboard/                 # المنافسات والترتيب على مستوى العراق والمحافظة
│   │   ├── subscriptions/               # خطط PLUS والتحقق من الفواتير
│   │   ├── communications/              # الإشعارات (FCM) والمحادثات
│   │   └── admin/                       # بوابة الإدارة وسجل التدقيق
│   └── tests/
├── ingestion/                           # خط سحب وتوثيق المناهج والأسئلة الوزارية
│   ├── collectors/                      # جامعات المصادر الرسمية المسجلة
│   ├── extractors/                      # استخراج النصوص والصور والتحقق من SHA-256
│   └── verification_cli/                # أدوات التحقق قبل الإدخال لقاعدة البيانات
├── admin-web/                           # لوحة تحكم الإدارة (Next.js RTL)
├── ios/                                 # هيكل تطبيق iOS المستقبلي (SwiftUI + OpenAPI)
└── app/                                 # تطبيق Android (Kotlin + Jetpack Compose)
    └── src/main/java/com/example/
        ├── core/
        │   ├── network/                 # Retrofit, Interceptors, DTOs
        │   ├── database/                # Room DAOs, Entities, DataStore
        │   ├── auth/                    # Credential Manager & Token Provider
        │   ├── designsystem/            # Theme, Color (#0F767E), Typography, RTL Components
        │   └── common/                  # Result wrappers, Formatters, Date/Arabic utils
        ├── domain/
        │   ├── model/                   # كيانات المجال النقية
        │   ├── repository/              # واجهات المستودعات
        │   └── usecase/                 # حالات الاستخدام
        ├── data/
        │   └── repository/              # التنفيذ الفعلي (Remote + Local Cache)
        └── feature/
            ├── onboarding/              # اختيار المرحلة والصف والفرع والمحافظة
            ├── feed/                    # شاشة الفيديو التعليمي القصير (Reels)
            ├── library/                 # مكتبة المناهج والكتب المدرسية
            ├── ministerial/             # الأسئلة الوزارية حسب المادة والسنة والدور
            ├── quiz/                    # شاشة الاختبار التفاعلي والحل النموذجي
            ├── analytics/               # لوحة إحصائيات الاختبارات وتحليل الأداء
            ├── leaderboard/             # الترتيب على مستوى العراق والجوائز
            ├── subscription/            # باقات PLUS وإدارة الاشتراك
            ├── chat/                    # المحادثات والإشعارات
            └── profile/                 # الملف الشخصي والإعدادات
```

*(ملاحظة: يظل `namespace` في Android على `com.example` حفاظاً على توافق الموارد، بينما تم تعيين `applicationId` فريد للمشروع).*

---

## 5. تصميم قاعدة البيانات (PostgreSQL Database Schema)

### 5.1 النواة التعليمية الديناميكية (Grades, Academic Years & Branches)
- **`education_stages`**: `id`, `code` (`PRIMARY`, `INTERMEDIATE`, `PREPARATORY`, `VOCATIONAL`), `name_ar`, `sort_order`
- **`grades`**: `id`, `stage_id` (FK), `code` (`G01_PRI`..`G06_PRI`, `G01_INT`..`G03_INT`, `G04_PRE`..`G06_PRE`), `name_ar`, `sort_order`, `is_active` (الصفوف 1–5 ابتدائي `false` حالياً وجاهزة للتفعيل الفوري لاحقاً)
- **`academic_years`**: `id`, `label` (`2024-2025`), `start_year`, `end_year`, `is_current`
- **`branches`**: `id`, `code` (`GENERAL`, `SCIENTIFIC`, `LITERARY`, `BIOLOGICAL`, `APPLIED`), `name_ar`
- **`grade_year_branches`**: `id`, `grade_id` (FK), `academic_year_id` (FK), `branch_id` (FK), `is_active` — `UNIQUE(grade_id, academic_year_id, branch_id)`
- **`subjects`**: `id`, `code`, `name_ar`, `name_en`, `icon_key`, `cover_image_url`
- **`curriculum_offerings`**: `id`, `grade_year_branch_id` (FK), `subject_id` (FK), `is_mandatory`, `max_score`, `passing_score`

### 5.2 سجل المصادر والتحقق (Anti-Fabrication Core)
- **`content_sources`**: `id`, `authority_name` (مثلاً: المديرية العامة للمناهج / المديرية العامة للتقويم والامتحانات), `document_title`, `official_url`, `edition_year`, `file_sha256`, `captured_at`, `notes`
- **`verification_status` (ENUM)**: `DRAFT`, `SOURCE_ATTACHED`, `UNDER_REVIEW`, `PUBLISHED`, `ARCHIVED`

### 5.3 مكتبة المناهج والكتب المدرسية
- **`textbooks`**: `id`, `offering_id` (FK), `title_ar`, `edition_year`, `part_number`, `page_count`, `pdf_url`, `file_size_bytes`, `sha256`, `source_id` (FK NOT NULL), `verification_status`, `verified_by` (FK), `verified_at`
- **`textbook_chapters`**: `id`, `textbook_id` (FK), `chapter_number`, `title_ar`, `start_page`, `end_page`

### 5.4 الأسئلة الوزارية والحلول النموذجية
- **`exam_rounds`**: `id`, `code` (`PRELIMINARY`, `FIRST_ROUND`, `SECOND_ROUND`, `THIRD_ROUND`, `OUTSIDE_IRAQ`), `name_ar`, `sort_order`
- **`ministerial_exams`**: `id`, `offering_id` (FK), `exam_year` (SMALLINT), `round_id` (FK), `exam_date`, `question_paper_pdf_url`, `official_solution_pdf_url`, `is_free_preview`, `source_id` (FK NOT NULL), `verification_status`, `verified_by`
- **`questions`**: `id`, `offering_id` (FK), `chapter_id` (FK nullable), `ministerial_exam_id` (FK nullable), `question_number`, `question_type` (`MCQ`, `ESSAY`, `FILL_BLANK`, `TRUE_FALSE`), `stem_ar`, `stem_media_url`, `marks`, `difficulty`, `source_id` (FK NOT NULL), `verification_status`
- **`question_options`**: `id`, `question_id` (FK), `option_label` (`أ`, `ب`, `ج`, `د`), `option_text_ar`, `option_media_url`, `is_correct`
- **`model_solutions`**: `id`, `question_id` (FK UNIQUE), `official_answer_text_ar`, `solution_steps_ar`, `marking_rubric_ar`, `solution_media_url`, `source_id` (FK NOT NULL), `reviewer_id` (FK NOT NULL), `verification_status`, `verified_at`

> **قيد سلامة البيانات الصارم:** يمنع على مستوى قاعدة البيانات والخادم نشر أي سؤال أو حل نموذجي (`PUBLISHED`) ما لم يكن مرتبطاً بـ `source_id` حقيقي ومراجعاً من قبل `reviewer_id` معتمد.

### 5.5 المستخدمون، الاختبارات، والتحليل
- **`governorates`**: `id`, `code`, `name_ar` (جميع المحافظات العراقية)
- **`users`**: `id`, `firebase_uid` (UNIQUE), `full_name`, `email`, `avatar_url`, `governorate_id` (FK), `active_grade_year_branch_id` (FK), `role` (`STUDENT`, `TEACHER`, `CONTENT_VERIFIER`, `MODERATOR`, `SUPER_ADMIN`), `created_at`
- **`quiz_sessions`**: `id`, `user_id` (FK), `mode` (`GENERAL_RANDOM`, `CUSTOM_TOPIC`, `MINISTERIAL_YEAR`, `MINISTERIAL_ROUND`, `FREE_PREVIEW`), `offering_id` (FK), `ministerial_exam_id` (FK nullable), `is_ranked`, `question_count`, `status` (`IN_PROGRESS`, `SUBMITTED`, `EXPIRED`), `started_at`, `submitted_at`, `score_percent`, `points_earned`
- **`quiz_answers`**: `id`, `quiz_session_id` (FK), `question_id` (FK), `selected_option_id` (FK nullable), `text_response`, `is_correct`, `time_spent_sec`
- **`student_subject_analytics`**: `user_id`, `offering_id`, `total_quizzes`, `excellent_count`, `passed_count`, `review_needed_count`, `avg_score`, `best_score`, `weak_chapters_json`, `updated_at`

### 5.6 المنافسات، الترتيب، الاشتراكات، التواصل، والتدقيق
- **`competitions`**: `id`, `title_ar`, `grade_id` (FK), `branch_id` (FK nullable), `prize_banner_ar`, `starts_at`, `ends_at`, `status`
- **`leaderboard_entries`**: `id`, `competition_id` (FK), `user_id` (FK), `total_points`, `correct_count`, `wrong_count`, `skipped_count`, `accuracy_percent`, `rank_iraq`, `rank_governorate`, `updated_at`
- **`subscription_plans`**: `id`, `code` (`PLUS_MONTHLY`, `PLUS_ANNUAL`), `name_ar`, `duration_days`, `price_iqd`, `features_json`, `google_product_id`, `apple_product_id`
- **`user_subscriptions`**: `id`, `user_id` (FK), `plan_id` (FK), `provider` (`GOOGLE_PLAY`, `APPLE_IAP`, `LOCAL_VOUCHER`, `ADMIN_GRANT`), `external_transaction_id` (UNIQUE), `status`, `starts_at`, `expires_at`
- **`educational_reels`**: `id`, `offering_id` (FK), `title_ar`, `subtitle_ar`, `video_url`, `thumbnail_url`, `duration_sec`, `source_id` (FK), `verification_status`
- **`notifications`**: `id`, `user_id` (FK nullable للعامة), `title_ar`, `body_ar`, `category`, `deep_link`, `is_read`, `created_at`
- **`chat_threads` / `chat_messages`**: إدارة محادثات الدعم والاستفسارات الدراسية مع إرفاق الصور ومراجعة الإشراف.
- **`admin_audit_logs`**: `id`, `actor_user_id` (FK), `action`, `entity_type`, `entity_id`, `diff_json`, `created_at`

---

## 6. مخطط العلاقات (Entity Relationship Diagram - ERD)

```text
[education_stages] 1───N [grades] 1───N [grade_year_branches] N───1 [academic_years]
                                                  │
                                                  N (via branch_id)
                                                  │
                                             [branches]
                                                  │
[grade_year_branches] 1───N [curriculum_offerings] N───1 [subjects]
                                   │
           ┌───────────────────────┼────────────────────────┐
           ▼ (1:N)                 ▼ (1:N)                  ▼ (1:N)
      [textbooks]         [ministerial_exams]       [educational_reels]
           │                       │
           ▼ (1:N)                 ▼ (1:N)
  [textbook_chapters] 1───N   [questions] N───1 [exam_rounds]
                                   │
                    ┌──────────────┴──────────────┐
                    ▼ (1:N)                       ▼ (1:1)
           [question_options]             [model_solutions]
                    ▲                             ▲
                    └─────── (مرتبطة بـ) ──────────┴─── [content_sources] (مصدر موثق إلزامي)

[governorates] 1───N [users] 1───N [quiz_sessions] 1───N [quiz_answers] N───1 [questions]
                       │
                       ├── 1:N [student_subject_analytics]
                       ├── 1:N [leaderboard_entries] N───1 [competitions]
                       ├── 1:N [user_subscriptions] N───1 [subscription_plans]
                       ├── 1:N [notifications]
                       └── 1:N [chat_messages] N───1 [chat_threads]
```

---

## 7. بنية الخادم وواجهات البرمجة (Backend & API Architecture)

### نقاط النهاية الرئيسية (REST API v1 — مشتركة لـ Android وiOS)
- **التصنيف والمناهج:**
  - `GET /api/v1/catalog/stages-grades` — يرجع المراحل والصفوف المفعّلة فقط.
  - `GET /api/v1/catalog/grades/{gradeId}/branches?academicYearId=...` — يرجع الفروع المعتمدة لهذا الصف وهذه السنة حصراً.
  - `GET /api/v1/catalog/offerings/{gradeYearBranchId}/subjects`
  - `GET /api/v1/library/textbooks?offeringId=...`
- **الأسئلة الوزارية والحلول:**
  - `GET /api/v1/ministerial/subjects/{offeringId}/years` — السنوات مع نسبة إنجاز الطالب وملفات الدور الأول/الثاني/الثالث/التمهيدي.
  - `GET /api/v1/ministerial/exams/{examId}/paper` — يعرض الأسئلة المعتمدة وروابط أوراق الوزارة الموثقة.
  - `GET /api/v1/questions/{questionId}/model-solution` — متاح بعد التسليم أو في وضع المراجعة مع اسم المصدر وتاريخ الاعتماد.
- **الاختبارات والتحليل:**
  - `POST /api/v1/quizzes/start` — ينشئ جلسة في الخادم بدون إرسال الإجابات الصحيحة مسبقاً في الاختبارات المصنفة (`is_ranked=true`).
  - `POST /api/v1/quizzes/{sessionId}/submit` — يصحح في الخادم، يحدّث `student_subject_analytics`، ويحدّث نقاط الطالب في Redis.
  - `GET /api/v1/analytics/summary?offeringId=...`
- **الترتيب والاشتراكات والتواصل:**
  - `GET /api/v1/leaderboard?competitionId=...&scope=IRAQ|GOVERNORATE&limit=100`
  - `POST /api/v1/subscriptions/verify` — تحقق خادمي مع Google Play / Apple Store / القسائم المحلية.
  - `GET /api/v1/notifications`, `POST /api/v1/chat/threads/{id}/messages`
- **لوحة الإدارة (`/api/v1/admin/...` محمية بصلاحيات RBAC):**
  - إدارة المصادر، طابور تدقيق الأسئلة والحلول النموذجية، إدارة المنافسات والجوائز، وتقارير الاشتراكات.

---

## 8. آلية جمع البيانات والتحقق منها (Data Ingestion & Anti-Fabrication Pipeline)

1. **تسجيل المصدر أولاً:** لا يُقبل أي ملف إلا بعد تسجيل مصدره الرسمي في `content_sources` (المديرية العامة للمناهج `manahj.edu.iq`، المديرية العامة للتقويم والامتحانات، إلخ) وحساب بصمة `SHA-256`.
2. **التخزين الخام غير القابل للتعديل:** يُحفظ ملف PDF الأصلي في دلو التخزين الخام للرجوع إليه أثناء التدقيق.
3. **الاستخراج الهيكلي (Parsing & OCR):** تُستخرج الأسئلة، الخيارات، المعادلات، والأجوبة النموذجية الرسمية فقط. **يُمنع منعاً باتاً استخدام الذكاء الاصطناعي لتوليد أو تخمين حلول وزارية غير موجودة في الوثيقة الرسمية.**
4. **بوابة التدقيق البشري (Human-in-the-Loop):** تعرض لوحة الإدارة الورقة الوزارية الأصلية جنباً إلى جنب مع السؤال والحل المستخرجين، ولا ينتقل السجل لحالة `PUBLISHED` إلا بتوقيع مراجع معتمد (`CONTENT_VERIFIER`).
5. **الوسم الواضح:** إذا وُجدت بيانات تجريبية أو أسئلة تدريبية عامة غير وزارية، تُوسم صراحةً في الحقل `source_type` ولا تُنسب أبداً للامتحانات الوزارية.

---

## 9. خطة التنفيذ المرحلية (Phased Implementation Plan)

| المرحلة | النطاق والأهداف | مخرجات المرحلة والتحقق |
|---|---|---|
| **المرحلة 0 (الحالية)** | تأسيس المشروع، ضبط الهوية، كتابة الوثيقة الهندسية وسجل المصادر وخطة الاختبار. | توثيق كامل في `/docs/` + التحقق من بناء الأساس. |
| **المرحلة 1** | نظام التصميم (RTL، الألوان `#0F767E`، الخطوط)، الهيكل المعماري للتطبيق، شريط التنقل السفلي العائم (5 أقسام)، واختيار الصف/الفرع/السنة/المحافظة. | واجهات تأسيسية معزولة عن البيانات الوهمية + اختبارات تنقل. |
| **المرحلة 2** | طبقة الشبكة (OpenAPI DTOs)، المصادقة (Google Sign-In / Credential Manager)، ومكتبة المناهج والكتب المدرسية مع التخزين المؤقت Room. | قارئ الكتب وتوثيق المصدر + اختبارات Room/API. |
| **المرحلة 3** | الأسئلة الوزارية والحلول النموذجية (المواد، السنوات، الأدوار: أول/ثاني/تمهيدي، وعرض الحل النموذجي الموثق). | تصفح شامل للسنوات والأدوار + فحص عدم وجود حلول بلا مصدر. |
| **المرحلة 4** | محرك الاختبارات التفاعلية (الاختبار العام 500 سؤال، المخصص، اختبار السنة/الدور، المراجعة الفورية، المؤقت، والتصحيح الخادمي). | جلسة اختبار كاملة + اختبارات التصحيح وحساب النتيجة. |
| **المرحلة 5** | تحليل أداء الطالب (نسبة النجاح، المتوسط، أفضل نتيجة، نقاط الضعف) والمنافسات والترتيب على مستوى العراق (المنصة #1–#3 وأفضل 100 طالب). | شاشة التحليل ولوحة الشرف + اختبارات الترتيب. |
| **المرحلة 6** | مقاطع الفيديو التعليمية القصيرة (Media3 Reels)، نظام الإشعارات (FCM)، والمحادثات. | مشغل الفيديو والمحادثات + اختبارات التكامل. |
| **المرحلة 7** | اشتراكات PLUS المدفوعة (Google Play Billing + التحقق الخادمي) ولوحة تحكم الإدارة (Web Admin Portal). | تدفق الاشتراك والتحكم الإداري + اختبارات الصلاحيات. |
| **المرحلة 8** | أتمتة خط سحب البيانات والتدقيق، اختبارات الأداء والأمان الشاملة، ومراجعة جاهزية عقد iOS. | تقرير الجاهزية النهائي للإطلاق. |

---

## 10. خطة الاختبار وضمان الجودة (Comprehensive QA & Test Plan)

1. **اختبارات الوحدة (Unit Tests - JUnit / Kotlin Coroutines Test):**
   - التحقق من منطق ربط `(الصف + السنة + الفرع)` لضمان عدم ظهور فرع غير معتمد لصف معين.
   - التحقق من معادلات احتساب النقاط ونسب النجاح والتصنيف (`ممتاز` / `ناجح` / `مراجعة`).
2. **اختبارات التكامل والعقود (API Contract & Integration Tests):**
   - مطابقة استجابات الخادم مع ملف `OpenAPI 3.1`.
   - التأكد من أن واجهة `/quizzes/start` لا تسرب الإجابات الصحيحة في الاختبارات المصنفة.
   - اختبار الترتيب الفوري في Redis عند تعادل النقاط (كسر التعادل بدقة الإجابات والوقت).
3. **اختبارات واجهة Android وتجربة المستخدم (Robolectric + Compose UI Tests):**
   - التحقق من جميع العناصر التفاعلية عبر `testTag`، ودعم اللغة العربية RTL، وتوافق أحجام اللمس (`>= 48dp`).
   - اختبار زر الرجوع (`BackHandler`) ومسار التنقل عبر جميع الشاشات.
4. **اختبارات سلامة المحتوى التعليمي (Zero-Fabrication Audit):**
   - فحص آلي يمنع أي سجل بحالة `PUBLISHED` بدون `source_id` وبصمة `SHA-256` ومراجع معتمد.
5. **اختبارات الأمان والسياسات (Security & Play Policy):**
   - التحقق من عدم وجود مفاتيح سرية مضمنة في الكود، وتطبيق صلاحيات الحد الأدنى، والتحقق الخادمي من اشتراكات PLUS.
