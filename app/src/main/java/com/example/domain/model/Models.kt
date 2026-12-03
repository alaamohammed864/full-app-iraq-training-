package com.example.domain.model

enum class NetworkMode(val labelAr: String) {
    AUTO("متصل (تلقائي)"),
    OFFLINE("محاكاة انقطاع الإنترنت"),
    CONNECTION_ERROR("محاكاة فشل الاتصال")
}

sealed class AsyncUiState<out T> {
    data object Loading : AsyncUiState<Nothing>()
    data class Success<T>(val data: T, val notice: String? = null) : AsyncUiState<T>()
    data class Empty(val title: String, val message: String) : AsyncUiState<Nothing>()
    data class Offline(val cachedHint: String) : AsyncUiState<Nothing>()
    data class Error(val message: String) : AsyncUiState<Nothing>()
    data class ContentUnavailable(val title: String, val reason: String) : AsyncUiState<Nothing>()
}

data class EducationalStage(
    val code: String,
    val nameAr: String,
    val subtitleAr: String,
    val sortOrder: Int,
    val isActive: Boolean,
)

data class GradeInfo(
    val code: String,
    val nameAr: String,
    val stageCode: String,
    val sortOrder: Int,
    val isMinisterial: Boolean,
    val isActive: Boolean,
)

data class BranchInfo(
    val code: String,
    val nameAr: String,
    val descriptionAr: String,
    val applicableYearsLabel: String,
)

data class SubjectInfo(
    val code: String,
    val nameAr: String,
    val nameEn: String,
    val iconKey: String,
)

data class ExamRoundInfo(
    val code: String,
    val nameAr: String,
    val sortOrder: Int,
)

data class SourceInfo(
    val code: String,
    val sourceName: String,
    val authorityName: String,
    val sourceUrl: String,
    val classification: String,
)

data class TextbookItem(
    val id: String,
    val titleAr: String,
    val editionYear: Int,
    val pageCount: Int?,
    val pdfUrl: String?,
    val fileSizeBytes: Long?,
    val verificationLevel: String,
    val gradeCode: String,
    val gradeAr: String,
    val branchCode: String,
    val branchAr: String,
    val subjectCode: String,
    val subjectAr: String,
    val sourceName: String,
    val sourceClassification: String,
    val sourceUrl: String?,
)

data class ExamItem(
    val id: String,
    val titleAr: String,
    val examYear: Int?,
    val examCategory: String,
    val paperUrl: String?,
    val officialSolutionUrl: String?,
    val verificationLevel: String,
    val isFreePreview: Boolean,
    val gradeCode: String,
    val branchCode: String,
    val subjectCode: String,
    val roundCode: String?,
    val roundAr: String?,
    val sourceName: String,
    val sourceClassification: String,
    val imageUrls: List<String>,
)

enum class QuestionType(val labelAr: String, val isAutoGradable: Boolean) {
    MCQ("اختيار من متعدد", true),
    TRUE_FALSE("صح وخطأ", true),
    FILL_BLANK("أكمل الفراغ", false),
    DEFINITION("تعاريف", false),
    REASONING("تعاليل", false),
    COMPARISON("مقارنات", false),
    MATH_PROBLEM("مسائل رياضية", false),
    CHEMISTRY_PROBLEM("مسائل كيميائية", false),
    ESSAY("أسئلة مقالية", false),
    DIAGRAM_LABELING("رسوم وتأشير", false),
    TABLE_BASED("جداول", false),
    MULTI_PART("متعدد الأجزاء", false),
}

enum class ExamMode(val labelAr: String, val descriptionAr: String) {
    GENERAL("اختبار عام", "أسئلة شاملة لمستوى صفك وفرعك"),
    BY_SUBJECT("حسب المادة", "تركيز كامل على مادة دراسية محددة"),
    BY_CHAPTER("حسب الفصل", "تصفية الأسئلة حسب الفصل أو الوحدة"),
    BY_TOPIC("حسب الموضوع", "تدريب دقيق على موضوع معين"),
    MINISTERIAL_YEAR("وزاري لسنة محددة", "مراجعة نمط الأسئلة الوزارية لسنة مختارة"),
    MINISTERIAL_ALL_YEARS("وزاري لجميع السنوات", "تجميع الأسئلة الوزارية الموثقة لكل السنوات"),
    BY_ROUND("حسب الدور", "الدور الأول، الثاني، الثالث، أو التمهيدي"),
    RANDOM("اختبار عشوائي", "توليف عشوائي من بنك الأسئلة دون تكرار"),
    CUSTOM("اختبار مخصص", "تخصيص كامل للـ 10 معايير والوقت والعدد"),
    MISTAKE_REVIEW("مراجعة الأخطاء", "إعادة التدريب على الأسئلة التي أخطأت بها سابقاً"),
    SAVED_QUESTIONS("الأسئلة المحفوظة", "اختبار من الأسئلة التي حفظتها في المفضلة"),
}

enum class GradingStatus(val labelAr: String) {
    AUTO_GRADED("تصحيح آلي معتمد"),
    RUBRIC_SELF_CHECKED("تقييم مبدئي وفق المعايير — يتطلب مراجعة بشرية للدرجة الرسمية"),
    PENDING_HUMAN_REVIEW("بانتظار مراجعة المدرس للدرجة الرسمية"),
}

data class QuizFilterCriteria(
    val stageCode: String? = null,
    val gradeCode: String? = null,
    val branchCode: String? = null,
    val subjectCode: String? = null,
    val curriculumVersion: String? = null,
    val chapterAr: String? = null,
    val topicAr: String? = null,
    val year: Int? = null,
    val roundAr: String? = null,
    val questionType: QuestionType? = null,
    val examMode: ExamMode = ExamMode.GENERAL,
    val questionCount: Int = 10,
    val timeLimitMinutes: Int = 0, // 0 means untimed
    val shuffleOrder: Boolean = true,
)

data class QuizOption(
    val label: String,
    val textAr: String,
    val isCorrect: Boolean,
)

data class QuizQuestion(
    val id: String,
    val gradeCode: String,
    val branchCode: String,
    val subjectCode: String,
    val subjectAr: String,
    val chapterAr: String,
    val year: Int?,
    val roundAr: String?,
    val questionType: QuestionType,
    val questionTextAr: String,
    val options: List<QuizOption>,
    val modelAnswerAr: String,
    val explanationAr: String,
    val sourceLabel: String,
    val isPracticeReviewModel: Boolean,
    val stageCode: String = stageCodeForGrade(gradeCode),
    val curriculumVersion: String = "2026 - 2027 (المنهج الحالي)",
    val topicAr: String = chapterAr,
    val gradingRubricSteps: List<String> = emptyList(),
    val maxMarks: Int = if (questionType.isAutoGradable) 2 else 4,
) {
    val isAutoGradable: Boolean get() = questionType.isAutoGradable
}

fun stageCodeForGrade(gradeCode: String): String = when {
    gradeCode.endsWith("_PRI") -> "PRIMARY"
    gradeCode.endsWith("_INT") -> "INTERMEDIATE"
    else -> "PREPARATORY"
}

data class AnsweredQuestionRecord(
    val question: QuizQuestion,
    val selectedOptionIndex: Int?,
    val isCorrect: Boolean,
    val writtenAnswerAr: String = "",
    val checkedRubricIndices: Set<Int> = emptySet(),
    val gradingStatus: GradingStatus = GradingStatus.AUTO_GRADED,
    val marksEarned: Int = if (isCorrect) question.maxMarks else 0,
    val maxMarks: Int = question.maxMarks,
)

data class QuizSummaryStats(
    val totalQuizzes: Int,
    val passRatePercent: Int,
    val averagePercent: Int,
    val bestPercent: Int,
    val reviewNeededCount: Int,
    val excellentCount: Int,
    val passedCount: Int,
)

data class SubjectMastery(
    val subjectCode: String,
    val subjectNameAr: String,
    val quizzesCount: Int,
    val averageScorePercent: Int,
    val weakTopicsAr: List<String>,
    val latestScorePercent: Int = averageScorePercent,
    val improvementDeltaPercent: Int = 0,
    val recommendedChaptersAr: List<String> = emptyList(),
)

data class RecurringMistakeItem(
    val questionId: String,
    val subjectCode: String,
    val subjectAr: String,
    val chapterAr: String,
    val topicAr: String,
    val wrongCount: Int,
    val questionPreviewAr: String,
)

data class SmartStudyPlanItem(
    val dayLabelAr: String,
    val subjectCode: String,
    val subjectAr: String,
    val focusChapterAr: String,
    val actionTitleAr: String,
    val rationaleAr: String,
    val durationMinutes: Int,
    val priorityLabelAr: String,
)

data class StudentAnalyticsReport(
    val overallAveragePercent: Int,
    val overallImprovementDelta: Int,
    val totalAutoGradedAttempts: Int,
    val pendingHumanReviewCount: Int,
    val subjectMasteries: List<SubjectMastery>,
    val recurringMistakes: List<RecurringMistakeItem>,
    val weakTopicsSummaryAr: List<String>,
    val studyPlan: List<SmartStudyPlanItem>,
)

enum class AiTutorMode(val labelAr: String, val hintAr: String) {
    EXPLAIN_QUESTION("شرح سؤال", "تفصيل فكرة السؤال والهدف المنهجي منه"),
    SIMPLIFY_ANSWER("تبسيط الإجابة", "إعادة صياغة الجواب بلغة واضحة ومباشرة"),
    STEP_BY_STEP_SOLUTION("خطوات الحل", "تقسيم المسألة أو السؤال إلى خطوات متسلسلة"),
    GENERATE_PRACTICE("توليد أسئلة", "إنشاء أسئلة تدريبية مقترحة من النص الموثق"),
    TEXTBOOK_QA("سؤال من الكتاب", "الإجابة بالاستناد إلى الكتاب المنهجي المحدد"),
}

data class TextbookStudyExcerpt(
    val textbookId: String,
    val gradeCode: String,
    val subjectCode: String,
    val titleAr: String,
    val editionYear: Int,
    val chaptersAr: List<String>,
    val verifiedExcerptAr: String,
    val sourceLabelAr: String,
)

data class AiTutorStructuredReply(
    val mode: AiTutorMode,
    val selectedBookTitle: String,
    val groundedTextbookQuote: String,
    val hasDirectTextbookMatch: Boolean,
    val aiExplanationAr: String,
    val stepByStepPoints: List<String>,
    val generatedPracticeQuestionAr: String?,
    val generatedPracticeAnswerAr: String?,
    val provenanceNoticeAr: String,
)

data class OtpChallengeState(
    val phoneCanonical: String,
    val maskedPhone: String,
    val purposeLabelAr: String,
    val devPreviewCode: String,
    val expiresAtMillis: Long,
    val attemptsRemaining: Int = 5,
    val isVerified: Boolean = false,
)

data class StudentLevelInfo(
    val level: Int,
    val titleAr: String,
    val currentXp: Int,
    val currentLevelFloorXp: Int,
    val nextLevelXp: Int,
    val progressFraction: Float,
)

data class AchievementBadge(
    val id: String,
    val titleAr: String,
    val descriptionAr: String,
    val categoryAr: String,
    val iconKey: String,
    val currentProgress: Int,
    val targetProgress: Int,
    val isUnlocked: Boolean,
)

data class DailyChallenge(
    val id: String,
    val titleAr: String,
    val descriptionAr: String,
    val currentProgress: Int,
    val targetProgress: Int,
    val xpReward: Int,
    val isCompleted: Boolean,
    val isClaimed: Boolean,
)

data class WeeklyGoal(
    val id: String,
    val titleAr: String,
    val descriptionAr: String,
    val currentProgress: Int,
    val targetProgress: Int,
    val unitLabelAr: String,
    val xpReward: Int,
    val isCompleted: Boolean,
    val isClaimed: Boolean,
)

data class EducationalReward(
    val id: String,
    val titleAr: String,
    val descriptionAr: String,
    val costPoints: Int,
    val isUnlocked: Boolean,
    val isClaimed: Boolean,
    val rewardContentAr: String,
)

data class StudentProgressSummary(
    val totalQuizzes: Int,
    val averageScorePercent: Int,
    val totalQuestionsAnswered: Int,
    val totalCorrect: Int,
    val totalWrong: Int,
    val totalStudyMinutes: Int,
    val completedLessonsCount: Int,
    val favoriteQuestionsCount: Int,
    val streakDays: Int,
    val bestStreakDays: Int,
    val levelInfo: StudentLevelInfo,
    val badges: List<AchievementBadge>,
    val dailyChallenges: List<DailyChallenge>,
    val weeklyGoals: List<WeeklyGoal>,
    val rewards: List<EducationalReward>,
)

enum class LeaderboardScope(val labelAr: String, val subtitleAr: String) {
    GRADE("الصف", "ترتيب طلبة صفك فقط"),
    BRANCH("الفرع", "ترتيب الفرع الدراسي المحدد"),
    SUBJECT("المادة", "ترتيب المادة الدراسية المختارة"),
    STAGE("المرحلة", "ترتيب المرحلة الدراسية"),
    GOVERNORATE("المحافظة", "ترتيب طلبة محافظتك"),
    IRAQ("العراق العام", "ترتيب عام إضافي بالنقاط الموزونة العادلة"),
}

enum class CompetitionCategory(val code: String, val labelAr: String) {
    DAILY("DAILY", "تحدي يومي"),
    WEEKLY("WEEKLY", "منافسة أسبوعية"),
    MONTHLY("MONTHLY", "بطولة شهرية"),
    INTER_GOVERNORATE("INTER_GOVERNORATE", "بين المحافظات"),
    INTER_GRADE("INTER_GRADE", "بين الصفوف"),
}

enum class DifficultyTier(val code: String, val labelAr: String, val multiplier: Double) {
    EASY("EASY", "أساسي", 1.0),
    MEDIUM("MEDIUM", "متوسط", 1.2),
    HARD("HARD", "متقدم", 1.4),
    MINISTERIAL("MINISTERIAL", "وزاري", 1.5),
}

data class CompetitionItem(
    val id: Int,
    val code: String,
    val titleAr: String,
    val descriptionAr: String,
    val category: CompetitionCategory,
    val periodLabelAr: String,
    val gradeScopeCode: String,
    val difficultyTier: DifficultyTier,
    val rewardPoints: Int,
    val participantsCount: Int,
    val joined: Boolean,
    val myPoints: Int,
    val myBestAccuracy: Int,
)

data class GovernorateStanding(
    val rank: Int,
    val governorateAr: String,
    val studentsCount: Int,
    val totalWeightedPoints: Int,
    val avgAccuracyPercent: Int,
)

data class GradeStanding(
    val rank: Int,
    val gradeCode: String,
    val gradeAr: String,
    val studentsCount: Int,
    val avgWeightedPoints: Int,
    val avgAccuracyPercent: Int,
)

data class QuizAntiCheatEvaluation(
    val idempotencyKey: String,
    val quizFingerprint: String,
    val difficultyTier: DifficultyTier,
    val rawPoints: Int,
    val weightedPoints: Int,
    val awardedPoints: Int,
    val heldPoints: Int,
    val verificationStatus: String,
    val anomalyFlags: List<String>,
    val noticeAr: String,
)

data class LeaderboardAuditEntry(
    val id: String,
    val titleAr: String,
    val subjectAr: String,
    val scorePercent: Int,
    val awardedPoints: Int,
    val verificationStatus: String,
    val durationSeconds: Int,
    val timestampMs: Long,
)

data class StudentAccount(
    val nameAr: String,
    val email: String,
    val governorateAr: String,
    val stageCode: String,
    val gradeCode: String,
    val branchCode: String,
    val academicYear: String,
    val isLoggedIn: Boolean,
    val hasCompletedOnboarding: Boolean,
    val isPlusSubscriber: Boolean,
    val plusPlanName: String,
    val totalPoints: Int,
    val iraqiRank: Int,
    val governorateRank: Int,
    val streakDays: Int,
    val darkMode: Boolean,
    val networkMode: NetworkMode,
    val phoneNumber: String = "",
    val avatarUri: String? = null,
    val bestStreakDays: Int = streakDays,
    val hideNameOnLeaderboard: Boolean = true,
    val isMinorPrivacyEnabled: Boolean = true,
    val syncServerUrl: String = "http://10.0.2.2:8080/",
    val authToken: String? = null,
    val lastSyncedAtLabel: String? = null,
    val displayAliasAr: String = "",
    val avatarPresetKey: String = "crest",
)

data class LeaderboardEntry(
    val rank: Int,
    val nameAr: String,
    val governorateAr: String,
    val gradeAr: String,
    val points: Int,
    val correctCount: Int,
    val wrongCount: Int,
    val quizzesCount: Int,
    val accuracyPercent: Int,
    val isCurrentUser: Boolean = false,
    val stageCode: String = "PREPARATORY",
    val gradeCode: String = "G06_PRE",
    val branchCode: String = "SCIENTIFIC",
    val branchAr: String = "العلمي",
    val subjectCode: String = "ALL",
    val subjectAr: String = "جميع المواد",
    val avatarKey: String = "crest",
    val avatarUri: String? = null,
    val weightedPoints: Int = points,
    val streakDays: Int = 1,
    val integrityStatus: String = "CLEAR",
)

data class SubscriptionPlan(
    val id: String,
    val titleAr: String,
    val durationAr: String,
    val priceIqd: String,
    val badgeAr: String?,
    val featuresAr: List<String>,
)

object IraqiCurriculumRules {
    val governorates: List<String> = listOf(
        "بغداد", "البصرة", "نينوى", "أربيل", "النجف الأشرف", "كربلاء المقدسة",
        "بابل", "ذي قار", "الأنبار", "ديالى", "كركوك", "صلاح الدين",
        "واسط", "القادسية", "ميسان", "المثنى", "السليمانية", "دهوك"
    )

    val academicYears: List<String> = listOf(
        "2026 - 2027 (المنهج الحالي)",
        "2025 - 2026",
        "2023 - 2024",
        "2018 - 2022 (نظام الأحيائي والتطبيقي)"
    )

    fun branchesForGrade(gradeCode: String, academicYearLabel: String = "2026 - 2027"): List<BranchInfo> {
        return when (gradeCode) {
            "G06_PRI", "G01_INT", "G02_INT", "G03_INT" -> listOf(
                BranchInfo(
                    code = "GENERAL",
                    nameAr = "عام (بدون تشعب)",
                    descriptionAr = "المنهج الموحد المعتمد من وزارة التربية العراقية لهذا الصف.",
                    applicableYearsLabel = "جميع السنوات"
                )
            )
            "G04_PRE", "G05_PRE" -> listOf(
                BranchInfo(
                    code = "SCIENTIFIC",
                    nameAr = "الفرع العلمي",
                    descriptionAr = "يشمل الرياضيات والفيزياء والكيمياء والأحياء والحاسوب.",
                    applicableYearsLabel = "2024 - 2027"
                ),
                BranchInfo(
                    code = "LITERARY",
                    nameAr = "الفرع الأدبي",
                    descriptionAr = "يشمل التاريخ والجغرافية والاجتماع والفلسفة والرياضيات الأدبية.",
                    applicableYearsLabel = "2024 - 2027"
                )
            )
            "G06_PRE" -> {
                val base = mutableListOf(
                    BranchInfo(
                        code = "SCIENTIFIC",
                        nameAr = "العلمي (النظام الموحد الحديث)",
                        descriptionAr = "الفرع العلمي المعتمد حالياً بعد إلغاء التشعب.",
                        applicableYearsLabel = "2024 - 2027"
                    ),
                    BranchInfo(
                        code = "LITERARY",
                        nameAr = "الفرع الأدبي",
                        descriptionAr = "التاريخ والجغرافية والاقتصاد والرياضيات الأدبية.",
                        applicableYearsLabel = "2016 - 2027"
                    )
                )
                if (academicYearLabel.contains("2018") || academicYearLabel.contains("أحيائي") || true) {
                    base.add(
                        BranchInfo(
                            code = "BIOLOGICAL",
                            nameAr = "الأحيائي (أرشيف الوزاري)",
                            descriptionAr = "لدراسة الأسئلة الوزارية للأعوام 2017–2023.",
                            applicableYearsLabel = "2017 - 2023"
                        )
                    )
                    base.add(
                        BranchInfo(
                            code = "APPLIED",
                            nameAr = "التطبيقي (أرشيف الوزاري)",
                            descriptionAr = "لدراسة الأسئلة الوزارية للأعوام 2017–2023.",
                            applicableYearsLabel = "2017 - 2023"
                        )
                    )
                }
                base
            }
            else -> listOf(
                BranchInfo(
                    code = "GENERAL",
                    nameAr = "عام",
                    descriptionAr = "المسار العام.",
                    applicableYearsLabel = "قيد الإضافة"
                )
            )
        }
    }

    fun requiresBranchSelection(gradeCode: String): Boolean {
        return gradeCode in setOf("G04_PRE", "G05_PRE", "G06_PRE")
    }
}
