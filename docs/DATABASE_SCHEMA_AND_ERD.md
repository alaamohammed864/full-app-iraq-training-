# توثيق قاعدة البيانات المركزية ومخطط العلاقات (ERD)
**منصة التعليم العراقية الشاملة — IRAQI EDUCATION PLATFORM**

---

## 1. نظرة عامة على التصميم
تم بناء قاعدة البيانات الفعلية على محرك **SQLite 3.40+ (وضع WAL + قيود المفاتيح الأجنبية `PRAGMA foreign_keys = ON` + محرك البحث النصي `FTS5`)** مع ملف هجرة مرافق لـ **PostgreSQL 16** للتوسع السحابي إلى ملايين الأسئلة.

### مبدأ فصل البيانات الحقيقية عن بيانات الاختبار
- **قاعدة البيانات الحقيقية (`backend/db/iraqi_education.db`):** تحتوي **حصراً** على البيانات المنهجية والوزارية الحقيقية الموثقة بمصادرها من المرحلة البحثية (`PROMPT 01`)، بدون أي أسئلة أو إجابات مختلقة.
- **قاعدة بيانات الاختبار المعزولة (`backend/db/iraqi_education_test.db`):** قاعدة منفصلة تماماً لتشغيل اختبارات التكامل والـ API والتأكد من صحة الفهارس والاستيراد والتصدير دون تلويث البيانات الحقيقية.

---

## 2. الجداول الأساسية الـ 32 وعلاقاتها

| # | اسم الجدول | الوظيفة الأساسية |
|---|---|---|
| 1 | `Users` | حسابات المستخدمين والأدوار (`STUDENT`, `TEACHER`, `ADMIN`) |
| 2 | `StudentProfiles` | الملف الدراسي للطالب (المحافظة، الصف، الفرع، النقاط، السلسلة) |
| 3 | `EducationalStages` | المراحل التعليمية (ابتدائية، متوسطة، إعدادية) |
| 4 | `Grades` | الصفوف (6 ابتدائي – 6 إعدادي مفعّلة، و1–5 ابتدائي مهيأة للتفعيل) |
| 5 | `Branches` | الفروع (`GENERAL`, `SCIENTIFIC`, `LITERARY`, `BIOLOGICAL`, `APPLIED`) |
| 6 | `Subjects` | المواد الدراسية (الإسلامية، العربية، الإنكليزية، الرياضيات، العلوم، إلخ) |
| 7 | `AcademicYears` | السنوات الدراسية (من `2015-2016` إلى `2025-2026`) |
| 8 | `Curricula` | **إصدارات المناهج وتاريخها** (`version_number`, `effective_from_year`, `effective_to_year`, `parent_curriculum_id`) |
| 9 | `Textbooks` | الكتب المدرسية الرسمية وروابط PDF وبصمة `SHA-256` |
| 10 | `TextbookChapters` | فصول الكتاب المدرسي وأرقام الصفحات |
| 11 | `Units` | الوحدات الدراسية داخل المنهج/الفصل |
| 12 | `Lessons` | الدروس والموضوعات التفصيلية |
| 13 | `Questions` | بنك الأسئلة (يدعم الـ 12 نوعاً + الأسئلة متعددة الأجزاء عبر `parent_question_id`) |
| 14 | `Answers` | الإجابات والشروحات ومعايير التصحيح الوزارية (`is_official_model_answer`) |
| 15 | `QuestionOptions` | خيارات الاختيار من متعدد (`أ، ب، ج، د`) |
| 16 | `QuestionImages` | صور السؤال الأصلية والرسوم والجداول والمخططات |
| 17 | `AnswerImages` | صور الأجوبة النموذجية وخطوات الحل |
| 18 | `Exams` | الأوراق الامتحانية (وزاري، نهائي، نصف سنة، شهري، مرشحات مفصولة) |
| 19 | `ExamRounds` | الأدوار الامتحانية (التمهيدي، الأول، الثاني، الثالث، خارج العراق) |
| 20 | `Sources` | سجل المصادر الرسمية والتعليمية وبصماتها وحقوق الاستخدام |
| 21 | `VerificationRecords` | سجل التحقق والمراجعة لكل كتاب وامتحان وسؤال وإجابة |
| 22 | `QuizSessions` | جلسات الاختبار (عام 500، مخصص، وزاري حسب السنة/الدور) |
| 23 | `QuizResults` | نتائج الاختبارات المصححة على الخادم |
| 24 | `StudentProgress` | تقدم الطالب ومعدل الإتقان حسب المادة والفصل |
| 25 | `Favorites` | المفضلة (كتب، امتحانات، أسئلة) |
| 26 | `Subscriptions` | اشتراكات `PLUS` المدفوعة وحالتها |
| 27 | `SubscriptionCodes` | أكواد التفعيل المسبقة (مخزنة كـ Hash آمن) |
| 28 | `Notifications` | إشعارات الطلبة والنظام |
| 29 | `Leaderboards` | لوحة الشرف والترتيب على مستوى العراق والمحافظات |
| 30 | `Messages` | محادثات الدعم والاستفسارات الدراسية |
| 31 | `Admins` | صلاحيات المشرفين والمراجعين العلميين (`RBAC`) |
| 32 | `AuditLogs` | سجل التدقيق غير القابل للتعديل لجميع عمليات الإدارة والاستيراد |

*(جداول مساعدة إضافية: `QuestionCurriculumMappings` لفك ارتباط الأسئلة بالمنهج الثابت، و`QuestionsFTS` للبحث النصي السريع).*

---

## 3. مخطط العلاقات (ERD)

```text
[EducationalStages] 1──N [Grades]
                            │
                            ├──N [Curricula] N──1 [Branches]
                            │       │   ▲
                            │       │   └── (self FK: parent_curriculum_id لإدارة الإصدارات)
                            │       ├── N──1 [Subjects]
                            │       ├── N──1 [AcademicYears]
                            │       ├── 1──N [Textbooks] 1──N [TextbookChapters] 1──N [Units] 1──N [Lessons]
                            │       └── 1──N [QuestionCurriculumMappings] N──1 [Questions]
                            │
[Sources] 1──N [Textbooks / Exams / Questions / Answers / VerificationRecords]

[ExamRounds] 1──N [Exams] 1──N [Questions] ──1 (self FK: parent_question_id للأسئلة متعددة الأجزاء)
                                    │
                  ┌─────────────────┼─────────────────┐
                  ▼ (1:N)           ▼ (1:N)           ▼ (1:N)
          [QuestionOptions]  [QuestionImages]     [Answers] 1──N [AnswerImages]

[Users] 1──1 [StudentProfiles]
   ├── 1──1 [Admins] 1──N [VerificationRecords / AuditLogs / SubscriptionCodes]
   ├── 1──N [QuizSessions] 1──1 [QuizResults]
   ├── 1──N [StudentProgress]
   ├── 1──N [Favorites]
   ├── 1──N [Subscriptions]
   ├── 1──N [Notifications]
   ├── 1──N [Leaderboards]
   └── 1──N [Messages]
```

---

## 4. إدارة إصدارات المناهج (Curriculum Versioning)
- لا يُربط السؤال بمنهج واحد جامد؛ بل يحمل جدول `Questions` السياق التاريخي `(stage_id, grade_id, branch_id, subject_id, exam_year, round_id)` إضافةً إلى جدول الربط `QuestionCurriculumMappings(question_id, curriculum_id, chapter_id, relevance_status)`.
- عند صدور طبعة منهج جديدة (`version_number = 2`, `parent_curriculum_id = 1`)، تبقى الأسئلة الوزارية التاريخية مرتبطة بسنتها الأصلية مع إمكانية إعادة ربطها أو وسمها بـ `MOVED_CHAPTER` أو `REMOVED_IN_VERSION` في المنهج الأحدث دون كسر الأرشيف.

---

## 5. البحث السريع والفهارس
- فهرسة مركبة `idx_questions_search_filter(grade_id, branch_id, subject_id, exam_year, round_id, question_type, verification_level)`.
- جدول افتراضي **`QuestionsFTS`** (`FTS5` مع `tokenize='unicode61 remove_diacritics 2'`) لإزالة التشكيل العربي تلقائياً والبحث الفوري في نص السؤال والموضوع، مرتبط بـ 3 مشغلات (`Triggers`) لتحديث الفهرس فور أي إدخال أو تعديل أو حذف.
