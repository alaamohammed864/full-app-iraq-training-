package com.example.ui

import android.app.Application
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.ai.AiTutorService
import com.example.data.ai.AiTutorUiState
import com.example.data.local.ActiveQuizSessionEntity
import com.example.data.local.ChatMessageEntity
import com.example.data.local.ClaimedRewardEntity
import com.example.data.local.CompletedLessonEntity
import com.example.data.local.FavoriteEntity
import com.example.data.local.NotificationEntity
import com.example.data.local.QuestionAttemptEntity
import com.example.data.local.QuizResultEntity
import com.example.data.repository.IraqiCatalogSnapshot
import com.example.data.repository.IraqiEduRepository
import com.example.data.repository.TextbookStudyExcerpts
import com.example.data.repository.VerifiedCurriculumQuestions
import com.example.domain.engine.IraqiExamEngine
import com.example.domain.engine.LeaderboardEngine
import com.example.domain.engine.ScopedLeaderboardResult
import com.example.domain.engine.StudentProgressEngine
import com.example.domain.model.AiTutorMode
import com.example.domain.model.AnsweredQuestionRecord
import com.example.domain.model.AsyncUiState
import com.example.domain.model.CompetitionItem
import com.example.domain.model.DifficultyTier
import com.example.domain.model.EducationalReward
import com.example.domain.model.ExamItem
import com.example.domain.model.ExamMode
import com.example.domain.model.GovernorateStanding
import com.example.domain.model.GradeStanding
import com.example.domain.model.IraqiCurriculumRules
import com.example.domain.model.LeaderboardEntry
import com.example.domain.model.LeaderboardScope
import com.example.domain.model.NetworkMode
import com.example.domain.model.OtpChallengeState
import com.example.domain.model.QuestionType
import com.example.domain.model.QuizFilterCriteria
import com.example.domain.model.QuizQuestion
import com.example.domain.model.QuizSummaryStats
import com.example.domain.model.StudentAccount
import com.example.domain.model.StudentAnalyticsReport
import com.example.domain.model.StudentProgressSummary
import com.example.domain.model.SubjectInfo
import com.example.domain.model.SubjectMastery
import com.example.domain.model.SubscriptionPlan
import com.example.domain.model.TextbookItem
import com.example.domain.model.TextbookStudyExcerpt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

private const val TAG = "MainViewModel"

data class ActiveQuizState(
    val titleAr: String,
    val subjectCode: String,
    val subjectAr: String,
    val branchAr: String,
    val modeLabelAr: String,
    val questions: List<QuizQuestion>,
    val currentIndex: Int = 0,
    val selectedOptionIndex: Int? = null,
    val isCurrentRevealed: Boolean = false,
    val answers: List<AnsweredQuestionRecord> = emptyList(),
    val isUnavailablePaper: Boolean = false,
    val linkedExam: ExamItem? = null,
    val timeLimitSeconds: Int = 0,
    val remainingSeconds: Int = 0,
    val isTimeUp: Boolean = false,
    val startedAtMillis: Long = System.currentTimeMillis(),
) {
    val currentQuestion: QuizQuestion? get() = questions.getOrNull(currentIndex)
    val correctCount: Int get() = answers.count { it.isCorrect }
    val wrongCount: Int get() = answers.count { !it.isCorrect }
    val isFinished: Boolean get() = questions.isNotEmpty() && answers.size >= questions.size
}

data class LastQuizSummary(
    val titleAr: String,
    val subjectAr: String,
    val totalQuestions: Int,
    val correctCount: Int,
    val wrongCount: Int,
    val scorePercent: Int,
    val pointsEarned: Int,
    val records: List<AnsweredQuestionRecord>,
    val humanReviewPendingCount: Int = 0,
    val durationSeconds: Int = 0,
)

data class MainUiState(
    val catalogState: AsyncUiState<IraqiCatalogSnapshot> = AsyncUiState.Loading,
    val account: StudentAccount = StudentAccount(
        nameAr = "طالب المنصة",
        email = "student@iraqiedu.iq",
        governorateAr = "بغداد",
        stageCode = "PREPARATORY",
        gradeCode = "G06_PRE",
        branchCode = "SCIENTIFIC",
        academicYear = "2026 - 2027 (المنهج الحالي)",
        isLoggedIn = false,
        hasCompletedOnboarding = false,
        isPlusSubscriber = false,
        plusPlanName = "الخطة المجانية",
        totalPoints = 180,
        iraqiRank = 88,
        governorateRank = 29,
        streakDays = 1,
        darkMode = false,
        networkMode = NetworkMode.AUTO,
    ),
    val favorites: List<FavoriteEntity> = emptyList(),
    val quizResults: List<QuizResultEntity> = emptyList(),
    val notifications: List<NotificationEntity> = emptyList(),
    val chatMessages: List<ChatMessageEntity> = emptyList(),
    val questionAttempts: List<QuestionAttemptEntity> = emptyList(),
    val interruptedSession: ActiveQuizSessionEntity? = null,
    val completedLessons: List<CompletedLessonEntity> = emptyList(),
    val claimedRewards: List<ClaimedRewardEntity> = emptyList(),
    val otpChallenge: OtpChallengeState? = null,
    val activeQuiz: ActiveQuizState? = null,
    val lastQuizSummary: LastQuizSummary? = null,
    val bannerMessage: String? = null,
    val isOfflineBannerVisible: Boolean = false,
    val selectedSubjectFilter: String = "ALL",
    val aiTutorState: AiTutorUiState = AiTutorUiState.Idle,
    val aiTutorMode: AiTutorMode = AiTutorMode.EXPLAIN_QUESTION,
    val aiTutorSubjectCode: String = "ISLAMIC",
    val aiTutorPromptDraft: String = "",
    val leaderboardScope: LeaderboardScope = LeaderboardScope.GRADE,
    val leaderboardSubjectCode: String = "ALL",
    val joinedCompetitionCodes: Set<String> = emptySet(),
    val remoteLeaderboardEntries: List<LeaderboardEntry> = emptyList(),
    val remoteCompetitions: List<CompetitionItem> = emptyList(),
    val remoteInterGovernorates: List<GovernorateStanding> = emptyList(),
    val remoteInterGrades: List<GradeStanding> = emptyList(),
) {
    val catalogOrNull: IraqiCatalogSnapshot?
        get() = (catalogState as? AsyncUiState.Success)?.data

    val unreadNotificationCount: Int
        get() = notifications.count { !it.isRead }

    val savedQuestionsCount: Int
        get() = favorites.count { it.itemType == "QUESTION" }

    val wrongQuestionsCount: Int
        get() = questionAttempts.filter { !it.isCorrect }.map { it.questionId }.distinct().size
}

private data class PersistenceBundle(
    val account: StudentAccount,
    val favorites: List<FavoriteEntity>,
    val results: List<QuizResultEntity>,
    val notifications: List<NotificationEntity>,
    val chats: List<ChatMessageEntity>,
    val attempts: List<QuestionAttemptEntity>,
    val interruptedSession: ActiveQuizSessionEntity?,
    val completedLessons: List<CompletedLessonEntity>,
    val claimedRewards: List<ClaimedRewardEntity>,
)

private data class AiTutorSessionDraft(
    val state: AiTutorUiState = AiTutorUiState.Idle,
    val mode: AiTutorMode = AiTutorMode.EXPLAIN_QUESTION,
    val subjectCode: String = "ISLAMIC",
    val promptDraft: String = "",
)

private data class LeaderboardSessionState(
    val scope: LeaderboardScope = LeaderboardScope.GRADE,
    val subjectCode: String = "ALL",
    val joinedCodes: Set<String> = emptySet(),
    val remoteEntries: List<LeaderboardEntry> = emptyList(),
    val remoteCompetitions: List<CompetitionItem> = emptyList(),
    val remoteInterGov: List<GovernorateStanding> = emptyList(),
    val remoteInterGrades: List<GradeStanding> = emptyList(),
)

class MainViewModel(application: Application) : AndroidViewModel(application) {
    val repository = IraqiEduRepository(application.applicationContext)
    private val aiTutorService = AiTutorService()

    private val catalogStateFlow = MutableStateFlow<AsyncUiState<IraqiCatalogSnapshot>>(AsyncUiState.Loading)
    private val activeQuizFlow = MutableStateFlow<ActiveQuizState?>(null)
    private val lastQuizSummaryFlow = MutableStateFlow<LastQuizSummary?>(null)
    private val bannerFlow = MutableStateFlow<String?>(null)
    private val selectedSubjectFilterFlow = MutableStateFlow("ALL")
    private val aiDraftFlow = MutableStateFlow(AiTutorSessionDraft())
    private val otpChallengeFlow = MutableStateFlow<OtpChallengeState?>(null)
    private val leaderboardSessionFlow = MutableStateFlow(LeaderboardSessionState())

    private var quizTimerJob: Job? = null
    private var leaderboardRefreshJob: Job? = null

    private val localHistoryBundleFlow = combine(
        repository.accountFlow,
        repository.favoritesFlow,
        repository.quizResultsFlow,
        repository.notificationsFlow,
        repository.allChatMessagesFlow,
    ) { account, favs, results, notifs, chats ->
        PersistenceBundle(account, favs, results, notifs, chats, emptyList(), null, emptyList(), emptyList())
    }

    private val progressEntitiesFlow = combine(
        repository.questionAttemptsFlow,
        repository.activeQuizSessionFlow,
        repository.completedLessonsFlow,
        repository.claimedRewardsFlow,
    ) { attempts, activeSession, lessons, claims ->
        listOf(attempts, activeSession, lessons, claims)
    }

    @Suppress("UNCHECKED_CAST")
    private val persistenceBundleFlow = combine(
        localHistoryBundleFlow,
        progressEntitiesFlow,
    ) { base, extra ->
        base.copy(
            attempts = extra[0] as List<QuestionAttemptEntity>,
            interruptedSession = extra[1] as ActiveQuizSessionEntity?,
            completedLessons = extra[2] as List<CompletedLessonEntity>,
            claimedRewards = extra[3] as List<ClaimedRewardEntity>,
        )
    }

    private val transientBundleFlow = combine(
        activeQuizFlow,
        lastQuizSummaryFlow,
        bannerFlow,
        selectedSubjectFilterFlow,
        aiDraftFlow,
        otpChallengeFlow,
        leaderboardSessionFlow,
    ) { arr ->
        arr
    }

    @Suppress("UNCHECKED_CAST")
    val uiState: StateFlow<MainUiState> = combine(
        catalogStateFlow,
        persistenceBundleFlow,
        transientBundleFlow,
    ) { catState, bundle, transient ->
        val activeQuiz = transient[0] as ActiveQuizState?
        val lastSummary = transient[1] as LastQuizSummary?
        val banner = transient[2] as String?
        val subjFilter = transient[3] as String
        val aiDraft = transient[4] as AiTutorSessionDraft
        val otpChallenge = transient[5] as OtpChallengeState?
        val lbSession = transient[6] as LeaderboardSessionState
        val resolvedNet = repository.resolveNetworkState(bundle.account.networkMode)

        MainUiState(
            catalogState = catState,
            account = bundle.account,
            favorites = bundle.favorites,
            quizResults = bundle.results,
            notifications = bundle.notifications,
            chatMessages = bundle.chats,
            questionAttempts = bundle.attempts,
            interruptedSession = bundle.interruptedSession,
            completedLessons = bundle.completedLessons,
            claimedRewards = bundle.claimedRewards,
            otpChallenge = otpChallenge,
            activeQuiz = activeQuiz,
            lastQuizSummary = lastSummary,
            bannerMessage = banner,
            isOfflineBannerVisible = resolvedNet == NetworkMode.OFFLINE,
            selectedSubjectFilter = subjFilter,
            aiTutorState = aiDraft.state,
            aiTutorMode = aiDraft.mode,
            aiTutorSubjectCode = aiDraft.subjectCode,
            aiTutorPromptDraft = aiDraft.promptDraft,
            leaderboardScope = lbSession.scope,
            leaderboardSubjectCode = lbSession.subjectCode,
            joinedCompetitionCodes = lbSession.joinedCodes,
            remoteLeaderboardEntries = lbSession.remoteEntries,
            remoteCompetitions = lbSession.remoteCompetitions,
            remoteInterGovernorates = lbSession.remoteInterGov,
            remoteInterGrades = lbSession.remoteInterGrades,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = MainUiState(),
    )

    init {
        viewModelScope.launch {
            repository.ensureSeededLocalData()
        }
        loadCatalog()
    }

    fun loadCatalog(forceErrorCheck: Boolean = false) {
        viewModelScope.launch {
            catalogStateFlow.value = AsyncUiState.Loading
            delay(180)
            val mode = uiState.value.account.networkMode
            if (mode == NetworkMode.CONNECTION_ERROR && forceErrorCheck) {
                catalogStateFlow.value = AsyncUiState.Error(
                    "تعذر الاتصال بالخادم (رمز الشبكة). يمكنك التبديل إلى الوضع التلقائي أو التصفح من الذاكرة المحلية."
                )
                return@launch
            }
            if (mode == NetworkMode.CONNECTION_ERROR) {
                catalogStateFlow.value = AsyncUiState.Error(
                    "فشل الاتصال بخادم المزامنة السحابي. اضغط إعادة المحاولة أو عطّل محاكاة الخطأ من الإعدادات."
                )
                return@launch
            }
            runCatching { repository.loadCatalog() }
                .onSuccess { snapshot ->
                    val notice = if (repository.resolveNetworkState(mode) == NetworkMode.OFFLINE) {
                        "وضع عدم الاتصال: يتم عرض الفهرس المحفوظ محلياً (107 كتاب • 2,500 امتحان)."
                    } else null
                    catalogStateFlow.value = AsyncUiState.Success(snapshot, notice)
                }
                .onFailure { err ->
                    catalogStateFlow.value = AsyncUiState.Error(err.localizedMessage ?: "خطأ في تحميل البيانات")
                }
        }
    }

    fun requestOtp(
        rawPhone: String,
        purposeLabelAr: String,
        requireExistingAccount: Boolean = false,
        onError: (String) -> Unit,
    ) {
        val canonical = StudentProgressEngine.normalizeAndValidateIraqiPhone(rawPhone)
        if (canonical == null) {
            onError("يرجى إدخال رقم هاتف عراقي صحيح (مثال: 07701234567 أو +9647701234567).")
            return
        }
        viewModelScope.launch {
            if (requireExistingAccount) {
                val existing = repository.findStudentByPhone(canonical)
                if (existing == null) {
                    onError("لم يتم العثور على حساب مسجل بهذا الرقم. يمكنك إنشاء حساب جديد أولاً.")
                    return@launch
                }
            }
            val code = StudentProgressEngine.generateOtpCode()
            otpChallengeFlow.value = OtpChallengeState(
                phoneCanonical = canonical,
                maskedPhone = StudentProgressEngine.maskPhone(canonical),
                purposeLabelAr = purposeLabelAr,
                devPreviewCode = code,
                expiresAtMillis = System.currentTimeMillis() + 5 * 60_000L,
                attemptsRemaining = 5,
                isVerified = false,
            )
            bannerFlow.value = "تم إرسال رمز التحقق OTP إلى ${StudentProgressEngine.maskPhone(canonical)}"
        }
    }

    fun clearOtpChallenge() {
        otpChallengeFlow.value = null
    }

    fun verifyOtpChallenge(
        enteredCode: String,
        onVerified: (OtpChallengeState) -> Unit,
        onError: (String) -> Unit,
    ) {
        val current = otpChallengeFlow.value
        if (current == null) {
            onError("اطلب رمز تحقق OTP أولاً.")
            return
        }
        if (System.currentTimeMillis() > current.expiresAtMillis) {
            otpChallengeFlow.value = null
            onError("انتهت صلاحية رمز التحقق. يرجى طلب رمز جديد.")
            return
        }
        if (current.attemptsRemaining <= 0) {
            otpChallengeFlow.value = null
            onError("تم استنفاد محاولات التحقق. يرجى طلب رمز جديد.")
            return
        }
        val cleanCode = enteredCode.trim()
        if (cleanCode != current.devPreviewCode) {
            otpChallengeFlow.value = current.copy(attemptsRemaining = current.attemptsRemaining - 1)
            onError("رمز التحقق غير صحيح (المتبقي ${current.attemptsRemaining - 1} محاولة).")
            return
        }
        val verified = current.copy(isVerified = true)
        otpChallengeFlow.value = verified
        onVerified(verified)
    }

    fun loginWithOtp(
        rawPhone: String,
        enteredCode: String,
        onExistingStudentSuccess: () -> Unit,
        onNeedsRegistration: (String) -> Unit,
        onError: (String) -> Unit,
    ) {
        val canonical = StudentProgressEngine.normalizeAndValidateIraqiPhone(rawPhone)
        if (canonical == null) {
            onError("رقم الهاتف العراقي غير صالح.")
            return
        }
        verifyOtpChallenge(
            enteredCode = enteredCode,
            onVerified = { challenge ->
                viewModelScope.launch {
                    val existing = repository.findStudentByPhone(challenge.phoneCanonical)
                    otpChallengeFlow.value = null
                    if (existing != null) {
                        repository.loginStudentRecord(existing)
                        bannerFlow.value = "مرحباً بعودتك ${existing.fullNameAr}"
                        onExistingStudentSuccess()
                    } else {
                        repository.prefs.login(
                            nameAr = "طالب المنصة",
                            email = "",
                            governorateAr = "بغداد",
                            phoneCanonical = challenge.phoneCanonical,
                            completedOnboarding = false,
                        )
                        bannerFlow.value = "تم التحقق من رقمك؛ أكمل اختيار المرحلة والصف"
                        onNeedsRegistration(challenge.phoneCanonical)
                    }
                }
            },
            onError = onError,
        )
    }

    fun recoverAccountWithOtp(
        enteredCode: String,
        newPassword: String,
        onSuccess: () -> Unit,
        onError: (String) -> Unit,
    ) {
        if (newPassword.length < 6) {
            onError("كلمة المرور الجديدة يجب أن لا تقل عن 6 أحرف أو أرقام.")
            return
        }
        verifyOtpChallenge(
            enteredCode = enteredCode,
            onVerified = { challenge ->
                viewModelScope.launch {
                    val record = repository.findStudentByPhone(challenge.phoneCanonical)
                    if (record == null) {
                        onError("الحساب غير موجود.")
                        return@launch
                    }
                    repository.resetPasswordForPhone(challenge.phoneCanonical, newPassword)
                    repository.loginStudentRecord(record)
                    otpChallengeFlow.value = null
                    bannerFlow.value = "تمت استعادة الحساب وتحديث كلمة المرور بنجاح"
                    onSuccess()
                }
            },
            onError = onError,
        )
    }

    fun login(
        identifier: String,
        password: String,
        onSuccess: () -> Unit,
        onError: (String) -> Unit,
    ) {
        val trimmed = identifier.trim()
        val phoneCanonical = StudentProgressEngine.normalizeAndValidateIraqiPhone(trimmed)
        if (phoneCanonical != null) {
            if (password.length < 4) {
                onError("يرجى إدخال كلمة المرور (أو اختر الدخول برمز OTP).")
                return
            }
            viewModelScope.launch {
                val record = repository.findStudentByPhone(phoneCanonical)
                if (record == null) {
                    onError("لم يُعثر على حساب بهذا الرقم. سجّل حساباً جديداً أو ادخل برمز OTP.")
                    return@launch
                }
                if (record.passwordHash.isBlank()) {
                    onError("هذا الحساب يعتمد على الدخول السريع برمز OTP، أو يمكنك تعيين كلمة مرور من استعادة الحساب.")
                    return@launch
                }
                if (!StudentProgressEngine.verifyPassword(password, record.passwordSalt, record.passwordHash)) {
                    onError("كلمة المرور غير صحيحة. يمكنك استخدام استعادة الحساب.")
                    return@launch
                }
                repository.loginStudentRecord(record)
                bannerFlow.value = "تم تسجيل الدخول بنجاح"
                onSuccess()
            }
            return
        }

        // Fallback compatibility for direct/email login
        if (!trimmed.contains("@") || password.length < 4) {
            onError("يرجى إدخال رقم هاتف عراقي صحيح (أو بريد إلكتروني) وكلمة مرور صالحة.")
            return
        }
        viewModelScope.launch {
            val defaultName = trimmed.substringBefore("@").ifBlank { "طالب المنصة" }
            repository.prefs.login(nameAr = defaultName, email = trimmed, governorateAr = "بغداد")
            bannerFlow.value = "تم تسجيل الدخول بنجاح"
            onSuccess()
        }
    }

    fun register(
        nameAr: String,
        phoneRaw: String,
        otpCode: String,
        governorateAr: String,
        password: String,
        requireOtpVerified: Boolean = true,
        onSuccess: () -> Unit,
        onError: (String) -> Unit,
    ) {
        if (nameAr.trim().length < 2) {
            onError("يرجى إدخال اسم الطالب بالعربية.")
            return
        }
        val phoneCanonical = StudentProgressEngine.normalizeAndValidateIraqiPhone(phoneRaw)
        if (phoneCanonical == null) {
            onError("يرجى إدخال رقم هاتف عراقي صحيح (مثال: 07701234567).")
            return
        }
        if (password.isNotBlank() && password.length < 6) {
            onError("كلمة المرور يجب أن لا تقل عن 6 أحرف، أو اتركها فارغة للاكتفاء برمز OTP.")
            return
        }
        if (requireOtpVerified) {
            val challenge = otpChallengeFlow.value
            if (challenge == null || challenge.phoneCanonical != phoneCanonical) {
                onError("يرجى طلب رمز التحقق OTP للرقم المدخل أولاً.")
                return
            }
            if (!challenge.isVerified) {
                verifyOtpChallenge(
                    enteredCode = otpCode,
                    onVerified = {
                        completePhoneRegistration(nameAr, phoneCanonical, governorateAr, password, onSuccess)
                    },
                    onError = onError,
                )
                return
            }
        }
        completePhoneRegistration(nameAr, phoneCanonical, governorateAr, password, onSuccess)
    }

    private fun completePhoneRegistration(
        nameAr: String,
        phoneCanonical: String,
        governorateAr: String,
        password: String,
        onSuccess: () -> Unit,
    ) {
        viewModelScope.launch {
            repository.registerStudentWithPhone(
                fullNameAr = nameAr.trim(),
                phoneCanonical = phoneCanonical,
                governorateAr = governorateAr,
                password = password,
            )
            otpChallengeFlow.value = null
            bannerFlow.value = "تم التحقق وإنشاء الحساب بنجاح! اختر مرحلتك الدراسية"
            onSuccess()
        }
    }

    fun saveAcademicSelection(
        stageCode: String,
        gradeCode: String,
        branchCode: String,
        academicYear: String,
    ) {
        viewModelScope.launch {
            repository.prefs.saveAcademicSelection(
                stageCode = stageCode,
                gradeCode = gradeCode,
                branchCode = branchCode,
                academicYear = academicYear,
                completedOnboarding = true,
            )
            val phone = uiState.value.account.phoneNumber
            if (phone.isNotBlank()) {
                repository.syncStudentAcademicSelection(phone, stageCode, gradeCode, branchCode, academicYear)
            }
            bannerFlow.value = "تم حفظ الصف والفرع الدراسي بنجاح"
        }
    }

    fun subjectsForCurrentStudent(): List<SubjectInfo> {
        val snapshot = uiState.value.catalogOrNull ?: return emptyList()
        val acc = uiState.value.account
        return repository.subjectsForStudent(snapshot, acc.gradeCode, acc.branchCode)
    }

    fun textbooksForCurrentStudent(subjectFilter: String? = null): List<TextbookItem> {
        val snapshot = uiState.value.catalogOrNull ?: return emptyList()
        val acc = uiState.value.account
        return snapshot.textbooks.filter { tb ->
            val gradeMatch = tb.gradeCode == acc.gradeCode
            val branchMatch = tb.branchCode == acc.branchCode || tb.branchCode == "GENERAL" || acc.branchCode == "GENERAL"
            val subjMatch = subjectFilter.isNullOrBlank() || subjectFilter == "ALL" || tb.subjectCode == subjectFilter
            gradeMatch && branchMatch && subjMatch
        }
    }

    fun examsForSubject(subjectCode: String): List<ExamItem> {
        val snapshot = uiState.value.catalogOrNull ?: return emptyList()
        val acc = uiState.value.account
        return snapshot.exams.filter { ex ->
            val gradeMatch = ex.gradeCode == acc.gradeCode
            val subjMatch = subjectCode == "ALL" || ex.subjectCode == subjectCode
            val branchMatch = ex.branchCode == acc.branchCode || ex.branchCode == "GENERAL" || acc.branchCode == "GENERAL" ||
                (acc.branchCode == "SCIENTIFIC" && ex.branchCode in setOf("BIOLOGICAL", "APPLIED", "SCIENTIFIC"))
            gradeMatch && subjMatch && branchMatch
        }
    }

    fun availableChaptersForSubject(subjectCode: String?): List<String> {
        return VerifiedCurriculumQuestions.bank
            .filter { subjectCode.isNullOrBlank() || subjectCode == "ALL" || it.subjectCode == subjectCode }
            .map { it.chapterAr }
            .distinct()
    }

    fun availableTopicsForSubject(subjectCode: String?, chapterAr: String?): List<String> {
        return VerifiedCurriculumQuestions.bank
            .filter {
                (subjectCode.isNullOrBlank() || subjectCode == "ALL" || it.subjectCode == subjectCode) &&
                    (chapterAr.isNullOrBlank() || chapterAr == "الكل" || it.chapterAr == chapterAr)
            }
            .map { it.topicAr }
            .distinct()
    }

    fun startCurriculumQuiz(
        subjectCode: String?,
        modeLabelAr: String = "اختبار مراجعة المنهج",
        questionType: QuestionType? = null,
        maxQuestions: Int = 10,
        timeLimitMinutes: Int = 0,
    ) {
        val acc = uiState.value.account
        startFilteredQuiz(
            QuizFilterCriteria(
                stageCode = acc.stageCode,
                gradeCode = acc.gradeCode,
                branchCode = acc.branchCode,
                subjectCode = subjectCode,
                questionType = questionType,
                examMode = if (subjectCode.isNullOrBlank() || subjectCode == "ALL") ExamMode.GENERAL else ExamMode.BY_SUBJECT,
                questionCount = maxQuestions,
                timeLimitMinutes = timeLimitMinutes,
                shuffleOrder = true,
            ),
            overrideTitleAr = modeLabelAr,
        )
    }

    fun startFilteredQuiz(
        criteria: QuizFilterCriteria,
        overrideTitleAr: String? = null,
    ) {
        val acc = uiState.value.account
        val effectiveCriteria = criteria.copy(
            stageCode = criteria.stageCode ?: acc.stageCode,
            gradeCode = criteria.gradeCode ?: acc.gradeCode,
            branchCode = criteria.branchCode ?: acc.branchCode,
        )
        val wrongIds = uiState.value.questionAttempts.filter { !it.isCorrect }.map { it.questionId }.toSet()
        val savedIds = uiState.value.favorites.filter { it.itemType == "QUESTION" }.map { it.itemId }.toSet()

        val questions = repository.buildExamQuestions(
            criteria = effectiveCriteria,
            wrongQuestionIds = wrongIds,
            savedQuestionIds = savedIds,
        )

        val subjectCode = effectiveCriteria.subjectCode ?: "ALL"
        val subjectAr = if (subjectCode == "ALL") {
            "جميع المواد"
        } else {
            uiState.value.catalogOrNull?.subjects?.firstOrNull { it.code == subjectCode }?.nameAr ?: subjectCode
        }

        val modeTitle = overrideTitleAr ?: effectiveCriteria.examMode.labelAr
        val totalSeconds = effectiveCriteria.timeLimitMinutes * 60

        val state = ActiveQuizState(
            titleAr = "$modeTitle — $subjectAr",
            subjectCode = subjectCode,
            subjectAr = subjectAr,
            branchAr = IraqiEduRepository.branchLabelForCode(effectiveCriteria.branchCode ?: acc.branchCode),
            modeLabelAr = effectiveCriteria.examMode.labelAr,
            questions = questions,
            isUnavailablePaper = questions.isEmpty(),
            timeLimitSeconds = totalSeconds,
            remainingSeconds = totalSeconds,
        )
        activeQuizFlow.value = state
        startQuizTimerIfNeeded()
        if (questions.isNotEmpty()) {
            persistActiveSessionSnapshot(state)
        }
    }

    fun resumeInterruptedQuiz(onReady: () -> Unit) {
        viewModelScope.launch {
            val saved = repository.loadActiveQuizSession() ?: return@launch
            val (questions, answers) = repository.restoreQuestionsAndAnswers(saved)
            if (questions.isEmpty()) {
                repository.clearActiveQuizSession()
                return@launch
            }
            val safeIndex = saved.currentIndex.coerceIn(0, (questions.size - 1).coerceAtLeast(0))
            val resumed = ActiveQuizState(
                titleAr = saved.titleAr,
                subjectCode = saved.subjectCode,
                subjectAr = saved.subjectAr,
                branchAr = saved.branchAr,
                modeLabelAr = saved.modeLabelAr,
                questions = questions,
                currentIndex = safeIndex,
                answers = answers,
                timeLimitSeconds = saved.timeLimitSeconds,
                remainingSeconds = saved.remainingSeconds,
                isTimeUp = saved.timeLimitSeconds > 0 && saved.remainingSeconds <= 0,
            )
            activeQuizFlow.value = resumed
            startQuizTimerIfNeeded()
            bannerFlow.value = "تم استعادة جلستك السابقة من آخر نقطة توقف"
            onReady()
        }
    }

    fun discardInterruptedQuiz() {
        viewModelScope.launch {
            repository.clearActiveQuizSession()
        }
    }

    private fun startQuizTimerIfNeeded() {
        quizTimerJob?.cancel()
        val current = activeQuizFlow.value ?: return
        if (current.timeLimitSeconds <= 0 || current.questions.isEmpty()) return

        quizTimerJob = viewModelScope.launch {
            var tickCounter = 0
            while (true) {
                delay(1000)
                val state = activeQuizFlow.value ?: break
                if (state.timeLimitSeconds <= 0 || state.isTimeUp) break
                val nextRemaining = (state.remainingSeconds - 1).coerceAtLeast(0)
                val updated = state.copy(
                    remainingSeconds = nextRemaining,
                    isTimeUp = nextRemaining == 0,
                )
                activeQuizFlow.value = updated
                tickCounter++
                if (tickCounter % 5 == 0 || nextRemaining == 0) {
                    persistActiveSessionSnapshot(updated)
                }
                if (nextRemaining == 0) {
                    bannerFlow.value = "انتهى الوقت المحدد للاختبار"
                    break
                }
            }
        }
    }

    private fun persistActiveSessionSnapshot(state: ActiveQuizState) {
        if (state.questions.isEmpty() || state.isUnavailablePaper) return
        viewModelScope.launch {
            repository.saveActiveQuizSession(
                titleAr = state.titleAr,
                subjectCode = state.subjectCode,
                subjectAr = state.subjectAr,
                branchAr = state.branchAr,
                modeLabelAr = state.modeLabelAr,
                questions = state.questions,
                currentIndex = state.currentIndex,
                answers = state.answers,
                timeLimitSeconds = state.timeLimitSeconds,
                remainingSeconds = state.remainingSeconds,
            )
        }
    }

    fun openExamPaperQuiz(exam: ExamItem) {
        quizTimerJob?.cancel()
        val acc = uiState.value.account
        val subjectAr = uiState.value.catalogOrNull?.subjects?.firstOrNull { it.code == exam.subjectCode }?.nameAr ?: exam.subjectCode
        activeQuizFlow.value = ActiveQuizState(
            titleAr = exam.titleAr,
            subjectCode = exam.subjectCode,
            subjectAr = subjectAr,
            branchAr = IraqiEduRepository.branchLabelForCode(acc.branchCode),
            modeLabelAr = "ورقة وزارية أصلية",
            questions = emptyList(),
            isUnavailablePaper = true,
            linkedExam = exam,
        )
    }

    fun selectQuizOption(optionIndex: Int) {
        val current = activeQuizFlow.value ?: return
        val q = current.currentQuestion ?: return
        if (current.isCurrentRevealed) return
        val record = IraqiExamEngine.gradeAnswer(
            question = q,
            selectedOptionIndex = optionIndex,
        )
        val updated = current.copy(
            selectedOptionIndex = optionIndex,
            isCurrentRevealed = true,
            answers = current.answers.filterNot { it.question.id == q.id } + record,
        )
        activeQuizFlow.value = updated
        persistActiveSessionSnapshot(updated)
    }

    fun submitRubricAnswer(
        writtenAnswerAr: String,
        checkedRubricIndices: Set<Int>,
        requestHumanReview: Boolean,
    ) {
        val current = activeQuizFlow.value ?: return
        val q = current.currentQuestion ?: return
        if (current.isCurrentRevealed) return
        val record = IraqiExamEngine.gradeAnswer(
            question = q,
            selectedOptionIndex = null,
            writtenAnswerAr = writtenAnswerAr.trim(),
            checkedRubricIndices = checkedRubricIndices,
            requestHumanReview = requestHumanReview,
        )
        val updated = current.copy(
            selectedOptionIndex = null,
            isCurrentRevealed = true,
            answers = current.answers.filterNot { it.question.id == q.id } + record,
        )
        activeQuizFlow.value = updated
        persistActiveSessionSnapshot(updated)
    }

    fun advanceOrFinishQuiz(onCompleted: () -> Unit) {
        val current = activeQuizFlow.value ?: return
        if (current.currentIndex + 1 < current.questions.size && !current.isTimeUp) {
            val nextState = current.copy(
                currentIndex = current.currentIndex + 1,
                selectedOptionIndex = null,
                isCurrentRevealed = false,
            )
            activeQuizFlow.value = nextState
            persistActiveSessionSnapshot(nextState)
        } else {
            quizTimerJob?.cancel()
            val total = current.questions.size
            val correct = current.correctCount
            val wrong = (total - correct).coerceAtLeast(0)
            val pct = if (total > 0) (correct * 100) / total else 0
            val pendingReview = current.answers.count {
                it.gradingStatus != com.example.domain.model.GradingStatus.AUTO_GRADED
            }
            val elapsedSec = if (current.timeLimitSeconds > 0) {
                (current.timeLimitSeconds - current.remainingSeconds).coerceAtLeast(15)
            } else {
                ((System.currentTimeMillis() - current.startedAtMillis) / 1000L).toInt().coerceIn(5, 7200)
            }
            val acc = uiState.value.account
            val difficultyTier = when {
                current.modeLabelAr.contains("وزار") -> DifficultyTier.MINISTERIAL
                total >= 10 -> DifficultyTier.HARD
                else -> DifficultyTier.MEDIUM
            }
            val evaluation = LeaderboardEngine.evaluateQuizAttempt(
                gradeCode = acc.gradeCode,
                branchCode = acc.branchCode,
                subjectCode = current.subjectCode,
                questionIds = current.questions.map { it.id },
                correctCount = correct,
                totalQuestions = total,
                skippedCount = 0,
                durationSeconds = elapsedSec,
                difficultyTier = difficultyTier,
                streakDays = acc.streakDays,
                priorResults = uiState.value.quizResults,
            )
            val points = evaluation.awardedPoints

            viewModelScope.launch {
                repository.saveQuizResult(
                    titleAr = current.titleAr,
                    gradeCode = acc.gradeCode,
                    branchCode = acc.branchCode,
                    subjectCode = current.subjectCode,
                    subjectAr = current.subjectAr,
                    totalQuestions = total,
                    correctCount = correct,
                    durationSeconds = elapsedSec,
                    evaluation = evaluation,
                )
                repository.saveQuestionAttempts(current.answers)
                repository.clearActiveQuizSession()
                val remoteResp = repository.syncQuizResultRemote(
                    account = acc,
                    subjectCode = current.subjectCode,
                    totalQuestions = total,
                    correctCount = correct,
                    wrongCount = wrong,
                    scorePercent = pct,
                    pointsEarned = points,
                    durationSeconds = elapsedSec,
                    difficultyTier = evaluation.difficultyTier.code,
                    quizFingerprint = evaluation.quizFingerprint,
                    attemptIdempotencyKey = evaluation.idempotencyKey,
                )
                if (remoteResp != null && remoteResp.noticeAr.isNotBlank()) {
                    bannerFlow.value = remoteResp.noticeAr
                }
            }

            lastQuizSummaryFlow.value = LastQuizSummary(
                titleAr = current.titleAr,
                subjectAr = current.subjectAr,
                totalQuestions = total,
                correctCount = correct,
                wrongCount = wrong,
                scorePercent = pct,
                pointsEarned = points,
                records = current.answers,
                humanReviewPendingCount = pendingReview,
                durationSeconds = elapsedSec,
            )
            activeQuizFlow.value = null
            bannerFlow.value = evaluation.noticeAr
            onCompleted()
        }
    }

    fun toggleQuestionBookmark(question: QuizQuestion) {
        toggleFavorite(
            itemId = question.id,
            itemType = "QUESTION",
            titleAr = question.questionTextAr.take(80),
            subtitleAr = "${question.subjectAr} • ${question.chapterAr}",
            subjectCode = question.subjectCode,
        )
    }

    fun toggleFavorite(
        itemId: String,
        itemType: String,
        titleAr: String,
        subtitleAr: String,
        subjectCode: String,
    ) {
        val isFav = uiState.value.favorites.any { it.itemId == itemId }
        val gradeCode = uiState.value.account.gradeCode
        viewModelScope.launch {
            repository.toggleFavorite(
                itemId = itemId,
                itemType = itemType,
                titleAr = titleAr,
                subtitleAr = subtitleAr,
                gradeCode = gradeCode,
                subjectCode = subjectCode,
                currentlyFavorite = isFav,
            )
            bannerFlow.value = if (isFav) "تمت الإزالة من المفضلة" else "تم الحفظ في المفضلة"
        }
    }

    // Grounded Firebase AI Logic Tutor Actions
    fun textbookExcerptsForCurrentStudent(): List<TextbookStudyExcerpt> {
        val acc = uiState.value.account
        val books = uiState.value.catalogOrNull?.textbooks.orEmpty()
        return TextbookStudyExcerpts.listForStudent(acc.gradeCode, books)
    }

    fun prepareAiTutor(
        subjectCode: String,
        mode: AiTutorMode = AiTutorMode.EXPLAIN_QUESTION,
        promptDraft: String = "",
    ) {
        aiDraftFlow.value = AiTutorSessionDraft(
            state = AiTutorUiState.Idle,
            mode = mode,
            subjectCode = subjectCode,
            promptDraft = promptDraft,
        )
    }

    fun askAiTutor(
        mode: AiTutorMode,
        subjectCode: String,
        studentPrompt: String,
    ) {
        val cleanPrompt = studentPrompt.trim()
        if (cleanPrompt.isBlank()) {
            aiDraftFlow.value = aiDraftFlow.value.copy(
                state = AiTutorUiState.Error("يرجى كتابة السؤال أو النص المنهجي قبل الإرسال.")
            )
            return
        }
        val acc = uiState.value.account
        if (repository.resolveNetworkState(acc.networkMode) != NetworkMode.AUTO) {
            aiDraftFlow.value = aiDraftFlow.value.copy(
                state = AiTutorUiState.Error("المساعد التعليمي الذكي يتطلب اتصالاً بالإنترنت (الوضع الحالي غير متصل).")
            )
            return
        }

        val books = uiState.value.catalogOrNull?.textbooks.orEmpty()
        val selectedExcerpt = TextbookStudyExcerpts.forBookOrSubject(acc.gradeCode, subjectCode, books)

        viewModelScope.launch {
            aiDraftFlow.value = AiTutorSessionDraft(
                state = AiTutorUiState.Loading,
                mode = mode,
                subjectCode = subjectCode,
                promptDraft = cleanPrompt,
            )
            try {
                val result = aiTutorService.askTutor(
                    mode = mode,
                    gradeLabelAr = IraqiEduRepository.gradeLabelForCode(acc.gradeCode),
                    branchLabelAr = IraqiEduRepository.branchLabelForCode(acc.branchCode),
                    selectedBook = selectedExcerpt,
                    studentPromptAr = cleanPrompt,
                    onStreamingChars = { charCount ->
                        aiDraftFlow.value = aiDraftFlow.value.copy(
                            state = AiTutorUiState.Streaming(charCount)
                        )
                    },
                )
                result.onSuccess { reply ->
                    aiDraftFlow.value = aiDraftFlow.value.copy(state = AiTutorUiState.Success(reply))
                }.onFailure { err ->
                    Log.e(TAG, "askAiTutor error", err)
                    aiDraftFlow.value = aiDraftFlow.value.copy(
                        state = AiTutorUiState.Error(
                            err.localizedMessage ?: "تعذر الحصول على رد من المساعد الذكي."
                        )
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Unexpected error in askAiTutor", e)
                aiDraftFlow.value = aiDraftFlow.value.copy(
                    state = AiTutorUiState.Error(e.localizedMessage ?: "خطأ غير متوقع في المساعد الذكي.")
                )
            }
        }
    }

    fun markNotificationRead(id: String) {
        viewModelScope.launch { repository.markNotificationRead(id) }
    }

    fun markAllNotificationsRead() {
        viewModelScope.launch {
            repository.markAllNotificationsRead()
            bannerFlow.value = "تم تحديد جميع الإشعارات كمقروءة"
        }
    }

    fun sendChatMessage(threadId: String, text: String) {
        viewModelScope.launch {
            repository.sendChatMessage(threadId, uiState.value.account.nameAr, text)
        }
    }

    fun redeemActivationCode(code: String) {
        val acc = uiState.value.account
        viewModelScope.launch {
            val (ok, msg) = repository.redeemRemoteOrLocalCode(acc, code)
            if (ok) {
                repository.prefs.activatePlus("PLUS السنوي الذهبي")
            }
            bannerFlow.value = msg
        }
    }

    fun activatePlan(plan: SubscriptionPlan) {
        viewModelScope.launch {
            repository.prefs.activatePlus(plan.titleAr)
            bannerFlow.value = "تم تفعيل ${plan.titleAr} بنجاح!"
        }
    }

    fun updateProfile(
        nameAr: String,
        governorateAr: String,
        avatarUri: String? = null,
        clearAvatar: Boolean = false,
    ) {
        if (nameAr.trim().length < 2) {
            bannerFlow.value = "الاسم قصير جداً"
            return
        }
        viewModelScope.launch {
            repository.prefs.updateProfile(
                nameAr = nameAr.trim(),
                governorateAr = governorateAr,
                avatarUri = avatarUri,
                clearAvatar = clearAvatar,
            )
            val phone = uiState.value.account.phoneNumber
            if (phone.isNotBlank()) {
                repository.updateStudentProfileFields(
                    phoneCanonical = phone,
                    fullNameAr = nameAr.trim(),
                    governorateAr = governorateAr,
                    avatarUri = avatarUri,
                    clearAvatar = clearAvatar,
                )
            }
            bannerFlow.value = "تم تحديث الملف الشخصي بنجاح"
        }
    }

    fun updatePrivacySettings(hideNameOnLeaderboard: Boolean, minorPrivacyEnabled: Boolean) {
        viewModelScope.launch {
            repository.prefs.updatePrivacySettings(hideNameOnLeaderboard, minorPrivacyEnabled)
            val phone = uiState.value.account.phoneNumber
            if (phone.isNotBlank()) {
                repository.syncStudentPrivacy(phone, hideNameOnLeaderboard)
            }
            bannerFlow.value = if (hideNameOnLeaderboard) {
                "تم تفعيل إخفاء الاسم الحقيقي في الترتيب العام لحماية خصوصيتك"
            } else {
                "تم تحديث إعدادات الظهور في الترتيب العام"
            }
        }
    }

    fun toggleLessonCompleted(
        lessonId: String,
        subjectCode: String,
        subjectAr: String,
        titleAr: String,
    ) {
        val isAlreadyDone = uiState.value.completedLessons.any { it.lessonId == lessonId }
        val gradeCode = uiState.value.account.gradeCode
        viewModelScope.launch {
            repository.toggleLessonCompleted(
                lessonId = lessonId,
                subjectCode = subjectCode,
                subjectAr = subjectAr,
                titleAr = titleAr,
                gradeCode = gradeCode,
                currentlyCompleted = isAlreadyDone,
            )
            bannerFlow.value = if (isAlreadyDone) {
                "تم إلغاء تحديد الدرس كمكتمل"
            } else {
                "أحسنت! تم حفظ الدرس كمكتمل (+20 نقطة)"
            }
        }
    }

    fun claimChallengeOrReward(claimId: String, kind: String, xpAwarded: Int) {
        if (uiState.value.claimedRewards.any { it.claimId == claimId }) return
        viewModelScope.launch {
            repository.claimChallengeOrReward(claimId, kind, xpAwarded)
            bannerFlow.value = if (xpAwarded > 0) {
                "تم استلام المكافأة بنجاح (+$xpAwarded XP)"
            } else {
                "تم فتح المكافأة التعليمية بنجاح!"
            }
        }
    }

    fun claimEducationalReward(reward: EducationalReward) {
        if (!reward.isUnlocked || reward.isClaimed) {
            bannerFlow.value = "تحتاج إلى ${reward.costPoints} نقطة لفتح هذه المكافأة"
            return
        }
        claimChallengeOrReward(reward.id, "REWARD", 0)
    }

    fun resetStudentProgressOnly() {
        viewModelScope.launch {
            repository.resetStudentProgressOnly()
            lastQuizSummaryFlow.value = null
            activeQuizFlow.value = null
            bannerFlow.value = "تم حذف سجل التقدم الدراسي والاختبارات فقط مع بقاء حسابك"
        }
    }

    fun deleteAccountAndAllData(onDeleted: () -> Unit) {
        val phone = uiState.value.account.phoneNumber
        viewModelScope.launch {
            quizTimerJob?.cancel()
            activeQuizFlow.value = null
            lastQuizSummaryFlow.value = null
            otpChallengeFlow.value = null
            repository.deleteAccountAndAllData(phone)
            bannerFlow.value = "تم حذف الحساب وجميع بياناته نهائياً وفق سياسة الخصوصية"
            onDeleted()
        }
    }

    fun setDarkMode(enabled: Boolean) {
        viewModelScope.launch { repository.prefs.setDarkMode(enabled) }
    }

    fun setNetworkMode(mode: NetworkMode) {
        viewModelScope.launch {
            repository.prefs.setNetworkMode(mode)
            loadCatalog()
        }
    }

    fun setSyncServerUrl(url: String) {
        viewModelScope.launch {
            repository.prefs.setSyncServerUrl(url)
            bannerFlow.value = "تم حفظ عنوان خادم المزامنة"
        }
    }

    fun syncWithBackendNow() {
        val acc = uiState.value.account
        viewModelScope.launch {
            repository.syncWithRemoteBackend(acc)
                .onSuccess { msg -> bannerFlow.value = msg }
                .onFailure { err ->
                    bannerFlow.value = err.localizedMessage ?: "تعذر الاتصال بالخادم — تستمر البيانات المحلية بالعمل"
                }
        }
    }

    fun requestExamOcr(exam: ExamItem) {
        val acc = uiState.value.account
        viewModelScope.launch {
            repository.requestExamOcrRemote(acc, exam)
                .onSuccess { msg -> bannerFlow.value = msg }
                .onFailure {
                    bannerFlow.value = "تم تسجيل طلب الاستخلاص محلياً — سيعالج عند توفر الاتصال بالخادم"
                }
        }
    }

    fun setSubjectFilter(code: String) {
        selectedSubjectFilterFlow.value = code
    }

    fun clearBanner() {
        bannerFlow.value = null
    }

    fun logout(onDone: () -> Unit) {
        viewModelScope.launch {
            repository.prefs.logout()
            onDone()
        }
    }

    fun quizStats(): QuizSummaryStats = repository.computeStats(uiState.value.quizResults)
    fun subjectMasteries(): List<SubjectMastery> =
        studentAnalyticsReport().subjectMasteries

    fun studentAnalyticsReport(): StudentAnalyticsReport =
        repository.analyzePerformance(
            results = uiState.value.quizResults,
            attempts = uiState.value.questionAttempts,
            subjects = subjectsForCurrentStudent(),
        )

    fun studentProgressSummary(): StudentProgressSummary =
        repository.evaluateProgressSummary(
            account = uiState.value.account,
            results = uiState.value.quizResults,
            attempts = uiState.value.questionAttempts,
            completedLessons = uiState.value.completedLessons,
            favorites = uiState.value.favorites,
            claimedRecords = uiState.value.claimedRewards,
        )

    fun setLeaderboardScope(scope: LeaderboardScope) {
        leaderboardSessionFlow.value = leaderboardSessionFlow.value.copy(scope = scope)
        refreshLeaderboardAndCompetitions()
    }

    fun setLeaderboardSubjectFilter(subjectCode: String) {
        leaderboardSessionFlow.value = leaderboardSessionFlow.value.copy(subjectCode = subjectCode)
        refreshLeaderboardAndCompetitions()
    }

    fun refreshLeaderboardAndCompetitions() {
        val acc = uiState.value.account
        val session = leaderboardSessionFlow.value
        leaderboardRefreshJob?.cancel()
        leaderboardRefreshJob = viewModelScope.launch {
            repository.fetchRemoteScopedLeaderboard(acc, session.scope, session.subjectCode)
                .onSuccess { entries ->
                    leaderboardSessionFlow.value = leaderboardSessionFlow.value.copy(remoteEntries = entries)
                }
            repository.fetchRemoteCompetitionsHub(acc)
                .onSuccess { (comps, govs, grades) ->
                    leaderboardSessionFlow.value = leaderboardSessionFlow.value.copy(
                        remoteCompetitions = comps,
                        remoteInterGov = govs,
                        remoteInterGrades = grades,
                    )
                }
        }
    }

    fun joinCompetition(competition: CompetitionItem) {
        val updated = leaderboardSessionFlow.value.joinedCodes + competition.code
        leaderboardSessionFlow.value = leaderboardSessionFlow.value.copy(joinedCodes = updated)
        val acc = uiState.value.account
        viewModelScope.launch {
            repository.joinCompetitionRemote(acc, competition.code)
                .onSuccess { refreshLeaderboardAndCompetitions() }
        }
        bannerFlow.value = "تم الانضمام إلى ${competition.titleAr}"
    }

    fun updateLeaderboardIdentity(
        displayAliasAr: String,
        avatarPresetKey: String,
        hideNameOnLeaderboard: Boolean,
    ) {
        val acc = uiState.value.account
        viewModelScope.launch {
            repository.prefs.updateLeaderboardIdentity(
                displayAliasAr = displayAliasAr,
                avatarPresetKey = avatarPresetKey,
                hideNameOnLeaderboard = hideNameOnLeaderboard,
            )
            val phone = acc.phoneNumber
            if (phone.isNotBlank()) {
                repository.syncStudentPrivacy(phone, hideNameOnLeaderboard)
            }
            repository.syncLeaderboardPreferencesRemote(
                account = acc,
                displayAliasAr = displayAliasAr,
                avatarPresetKey = avatarPresetKey,
                hideRealName = hideNameOnLeaderboard,
            )
            bannerFlow.value = "تم تحديث اسم العرض والصورة الرمزية بنجاح"
        }
    }

    fun leaderboard(): List<LeaderboardEntry> =
        repository.buildLeaderboard(uiState.value.account, uiState.value.quizResults)

    fun scopedLeaderboard(): ScopedLeaderboardResult {
        val s = uiState.value
        return repository.buildScopedLeaderboard(
            scope = s.leaderboardScope,
            account = s.account,
            results = s.quizResults,
            subjectCodeFilter = s.leaderboardSubjectCode,
            remoteEntries = s.remoteLeaderboardEntries,
        )
    }

    fun competitionsList(): List<CompetitionItem> {
        val s = uiState.value
        return if (s.remoteCompetitions.isNotEmpty()) {
            s.remoteCompetitions
        } else {
            LeaderboardEngine.buildCompetitions(s.account, s.quizResults, s.joinedCompetitionCodes)
        }
    }

    fun interGovernorateStandings(): List<GovernorateStanding> {
        val s = uiState.value
        return s.remoteInterGovernorates.ifEmpty {
            LeaderboardEngine.buildInterGovernorateStandings(s.account)
        }
    }

    fun interGradeStandings(): List<GradeStanding> {
        val s = uiState.value
        return s.remoteInterGrades.ifEmpty {
            LeaderboardEngine.buildInterGradeStandings(s.account) { code ->
                IraqiEduRepository.gradeLabelForCode(code)
            }
        }
    }

    fun subscriptionPlans(): List<SubscriptionPlan> = repository.subscriptionPlans()
    fun availableBranchesFor(gradeCode: String, year: String) =
        IraqiCurriculumRules.branchesForGrade(gradeCode, year)
}
