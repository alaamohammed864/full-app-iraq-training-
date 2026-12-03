package com.example.data.repository

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.example.data.local.ActiveQuizSessionEntity
import com.example.data.local.ChatMessageEntity
import com.example.data.local.ClaimedRewardEntity
import com.example.data.local.CompletedLessonEntity
import com.example.data.local.FavoriteEntity
import com.example.data.local.IraqiEduDatabase
import com.example.data.local.NotificationEntity
import com.example.data.local.QuestionAttemptEntity
import com.example.data.local.QuizResultEntity
import com.example.data.local.StudentAuthRecordEntity
import com.example.data.local.UserPreferencesStore
import com.example.data.remote.AuthRequest
import com.example.data.remote.IraqiEduRemoteClient
import com.example.data.remote.JoinCompetitionRequest
import com.example.data.remote.LeaderboardPrefsRequest
import com.example.data.remote.OcrRequestPayload
import com.example.data.remote.QuizSyncRequest
import com.example.data.remote.QuizSyncResponse
import com.example.data.remote.RedeemCodeRequest
import com.example.domain.engine.IraqiExamEngine
import com.example.domain.engine.LeaderboardEngine
import com.example.domain.engine.ScopedLeaderboardResult
import com.example.domain.engine.StudentProgressEngine
import com.example.domain.model.AnsweredQuestionRecord
import com.example.domain.model.BranchInfo
import com.example.domain.model.CompetitionCategory
import com.example.domain.model.CompetitionItem
import com.example.domain.model.DifficultyTier
import com.example.domain.model.EducationalStage
import com.example.domain.model.ExamItem
import com.example.domain.model.ExamRoundInfo
import com.example.domain.model.GovernorateStanding
import com.example.domain.model.GradeInfo
import com.example.domain.model.GradeStanding
import com.example.domain.model.GradingStatus
import com.example.domain.model.IraqiCurriculumRules
import com.example.domain.model.LeaderboardEntry
import com.example.domain.model.LeaderboardScope
import com.example.domain.model.NetworkMode
import com.example.domain.model.QuestionType
import com.example.domain.model.QuizAntiCheatEvaluation
import com.example.domain.model.QuizFilterCriteria
import com.example.domain.model.QuizQuestion
import com.example.domain.model.QuizSummaryStats
import com.example.domain.model.SourceInfo
import com.example.domain.model.StudentAccount
import com.example.domain.model.StudentAnalyticsReport
import com.example.domain.model.StudentProgressSummary
import com.example.domain.model.SubjectInfo
import com.example.domain.model.SubjectMastery
import com.example.domain.model.SubscriptionPlan
import com.example.domain.model.TextbookItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

data class IraqiCatalogSnapshot(
    val stages: List<EducationalStage>,
    val grades: List<GradeInfo>,
    val branches: List<BranchInfo>,
    val subjects: List<SubjectInfo>,
    val rounds: List<ExamRoundInfo>,
    val sources: List<SourceInfo>,
    val textbooks: List<TextbookItem>,
    val exams: List<ExamItem>,
)

class IraqiEduRepository(private val context: Context) {
    private val db = IraqiEduDatabase.getInstance(context)
    val prefs = UserPreferencesStore(context)

    @Volatile
    private var cachedCatalog: IraqiCatalogSnapshot? = null

    val accountFlow: Flow<StudentAccount> = prefs.accountFlow
    val favoritesFlow: Flow<List<FavoriteEntity>> = db.favoriteDao().observeAll()
    val quizResultsFlow: Flow<List<QuizResultEntity>> = db.quizResultDao().observeAll()
    val notificationsFlow: Flow<List<NotificationEntity>> = db.notificationDao().observeAll()
    val allChatMessagesFlow: Flow<List<ChatMessageEntity>> = db.chatDao().observeAll()
    val activeQuizSessionFlow: Flow<ActiveQuizSessionEntity?> = db.activeQuizSessionDao().observeCurrentSession()
    val questionAttemptsFlow: Flow<List<QuestionAttemptEntity>> = db.questionAttemptDao().observeAll()
    val completedLessonsFlow: Flow<List<CompletedLessonEntity>> = db.completedLessonDao().observeAll()
    val claimedRewardsFlow: Flow<List<ClaimedRewardEntity>> = db.claimedRewardDao().observeAll()

    fun observeChatThread(threadId: String): Flow<List<ChatMessageEntity>> =
        db.chatDao().observeThread(threadId)

    suspend fun loadCatalog(): IraqiCatalogSnapshot = withContext(Dispatchers.IO) {
        cachedCatalog?.let { return@withContext it }
        val jsonStr = context.assets.open("iraqi_edu_catalog.json").bufferedReader().use { it.readText() }
        val root = JSONObject(jsonStr)

        val stagesArr = root.getJSONArray("stages")
        val stages = buildList {
            for (i in 0 until stagesArr.length()) {
                val o = stagesArr.getJSONObject(i)
                val code = o.getString("code")
                add(
                    EducationalStage(
                        code = code,
                        nameAr = o.getString("name_ar"),
                        subtitleAr = when (code) {
                            "PRIMARY" -> "الصف السادس الابتدائي (متاح) • الأول–الخامس (قيد التجهيز)"
                            "INTERMEDIATE" -> "الأول، الثاني، والثالث المتوسط (وزاري)"
                            "PREPARATORY" -> "الرابع، الخامس، والسادس الإعدادي بفروعه (وزاري)"
                            else -> ""
                        },
                        sortOrder = o.getInt("sort_order"),
                        isActive = o.optInt("is_active", 1) == 1,
                    )
                )
            }
        }

        val gradesArr = root.getJSONArray("grades")
        val grades = buildList {
            for (i in 0 until gradesArr.length()) {
                val o = gradesArr.getJSONObject(i)
                add(
                    GradeInfo(
                        code = o.getString("code"),
                        nameAr = o.getString("name_ar"),
                        stageCode = o.getString("stage_code"),
                        sortOrder = o.getInt("sort_order"),
                        isMinisterial = o.optInt("is_ministerial", 0) == 1,
                        isActive = o.optInt("is_active", 1) == 1,
                    )
                )
            }
        }

        val branchesArr = root.getJSONArray("branches")
        val branches = buildList {
            for (i in 0 until branchesArr.length()) {
                val o = branchesArr.getJSONObject(i)
                val code = o.getString("code")
                add(
                    BranchInfo(
                        code = code,
                        nameAr = o.getString("name_ar"),
                        descriptionAr = "",
                        applicableYearsLabel = "",
                    )
                )
            }
        }

        val subjectsArr = root.getJSONArray("subjects")
        val subjects = buildList {
            for (i in 0 until subjectsArr.length()) {
                val o = subjectsArr.getJSONObject(i)
                add(
                    SubjectInfo(
                        code = o.getString("code"),
                        nameAr = o.getString("name_ar"),
                        nameEn = o.optString("name_en", ""),
                        iconKey = o.optString("icon_key", "menu_book"),
                    )
                )
            }
        }

        val roundsArr = root.getJSONArray("rounds")
        val rounds = buildList {
            for (i in 0 until roundsArr.length()) {
                val o = roundsArr.getJSONObject(i)
                add(
                    ExamRoundInfo(
                        code = o.getString("code"),
                        nameAr = o.getString("name_ar"),
                        sortOrder = o.getInt("sort_order"),
                    )
                )
            }
        }

        val sourcesArr = root.getJSONArray("sources")
        val sources = buildList {
            for (i in 0 until sourcesArr.length()) {
                val o = sourcesArr.getJSONObject(i)
                add(
                    SourceInfo(
                        code = o.getString("code"),
                        sourceName = o.getString("source_name"),
                        authorityName = o.getString("authority_name"),
                        sourceUrl = o.optString("source_url", ""),
                        classification = o.getString("classification"),
                    )
                )
            }
        }

        val tbArr = root.getJSONArray("textbooks")
        val textbooks = buildList {
            for (i in 0 until tbArr.length()) {
                val o = tbArr.getJSONObject(i)
                add(
                    TextbookItem(
                        id = o.getString("id"),
                        titleAr = o.getString("title_ar"),
                        editionYear = o.optInt("edition_year", 2026),
                        pageCount = if (o.isNull("page_count")) null else o.optInt("page_count"),
                        pdfUrl = o.optString("pdf_url", "").ifBlank { null },
                        fileSizeBytes = if (o.isNull("file_size_bytes")) null else o.optLong("file_size_bytes"),
                        verificationLevel = o.optString("verification_level", "SOURCE_ATTACHED"),
                        gradeCode = o.getString("grade_code"),
                        gradeAr = o.getString("grade_ar"),
                        branchCode = o.getString("branch_code"),
                        branchAr = o.getString("branch_ar"),
                        subjectCode = o.getString("subject_code"),
                        subjectAr = o.getString("subject_ar"),
                        sourceName = o.getString("source_name"),
                        sourceClassification = o.getString("source_classification"),
                        sourceUrl = o.optString("source_url", "").ifBlank { null },
                    )
                )
            }
        }

        val exArr = root.getJSONArray("exams")
        val exams = buildList {
            for (i in 0 until exArr.length()) {
                val o = exArr.getJSONObject(i)
                val imgArr = o.optJSONArray("image_urls")
                val imgs = buildList {
                    if (imgArr != null) {
                        for (j in 0 until imgArr.length()) add(imgArr.getString(j))
                    }
                }
                add(
                    ExamItem(
                        id = o.getString("id"),
                        titleAr = o.getString("title_ar"),
                        examYear = if (o.isNull("exam_year")) null else o.optInt("exam_year"),
                        examCategory = o.getString("exam_category"),
                        paperUrl = o.optString("paper_url", "").ifBlank { null },
                        officialSolutionUrl = o.optString("official_solution_url", "").ifBlank { null },
                        verificationLevel = o.optString("verification_level", "SOURCE_ATTACHED"),
                        isFreePreview = o.optInt("is_free_preview", 0) == 1,
                        gradeCode = o.getString("grade_code"),
                        branchCode = o.getString("branch_code"),
                        subjectCode = o.getString("subject_code"),
                        roundCode = o.optString("round_code", "").ifBlank { null },
                        roundAr = o.optString("round_ar", "").ifBlank { null },
                        sourceName = o.getString("source_name"),
                        sourceClassification = o.getString("source_classification"),
                        imageUrls = imgs,
                    )
                )
            }
        }

        IraqiCatalogSnapshot(
            stages = stages,
            grades = grades,
            branches = branches,
            subjects = subjects,
            rounds = rounds,
            sources = sources,
            textbooks = textbooks,
            exams = exams,
        ).also { cachedCatalog = it }
    }

    suspend fun ensureSeededLocalData() = withContext(Dispatchers.IO) {
        val notifDao = db.notificationDao()
        notifDao.insertAll(
            listOf(
                NotificationEntity(
                    id = "notif-1",
                    titleAr = "أرشيف الوزاريات 2016–2025 متاح",
                    bodyAr = "تم فهرسة أكثر من 2,500 ورقة امتحان وزاري ومدرسي لجميع الصفوف مع توثيق المصادر الرسمية.",
                    categoryAr = "تحديثات المنهج",
                    timestampLabelAr = "اليوم",
                    isRead = false,
                ),
                NotificationEntity(
                    id = "notif-2",
                    titleAr = "المساعد التعليمي الذكي ومحرك الاختبارات المطور",
                    bodyAr = "يمكنك الآن إنشاء اختبارات بـ 11 نمطاً، واستعادة أي اختبار متوقف، وسؤال المساعد الذكي بالاستناد للكتب الرسمية.",
                    categoryAr = "تحديث النظام",
                    timestampLabelAr = "منذ ساعة",
                    isRead = false,
                ),
                NotificationEntity(
                    id = "notif-3",
                    titleAr = "تنبيه حول التوثيق العلمي ومعايير التصحيح",
                    bodyAr = "الأسئلة المقالية والمسائل تتضمن معايير تصحيح نموذجية ومراجعة بشرية للدرجة الرسمية دون الاعتماد على الذكاء الاصطناعي وحده.",
                    categoryAr = "توثيق علمي",
                    timestampLabelAr = "أمس",
                    isRead = true,
                ),
            )
        )

        val chatDao = db.chatDao()
        if (chatDao.count() == 0) {
            chatDao.insert(
                ChatMessageEntity(
                    threadId = "curriculum_guide",
                    senderNameAr = "مرشد المناهج العراقي",
                    isFromStudent = false,
                    messageAr = "أهلاً بك في منصة التعليم العراقية! يمكنك سؤالي عن تقسيم الفصول، الكتب الرسمية، أو فتح المساعد التعليمي الذكي للشرح الموثق من الكتاب.",
                    timeLabelAr = "09:00 ص",
                )
            )
            chatDao.insert(
                ChatMessageEntity(
                    threadId = "support",
                    senderNameAr = "الدعم الفني والاشتراكات",
                    isFromStudent = false,
                    messageAr = "مرحباً! لأي استفسار حول تفعيل بطاقات PLUS أو التبليغ عن خطأ في مصدر كتاب أو ورقة وزارية، اكتب لنا هنا.",
                    timeLabelAr = "10:15 ص",
                )
            )
        }
    }

    fun isDeviceOnline(): Boolean {
        return runCatching {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            val network = cm?.activeNetwork ?: return true
            val caps = cm.getNetworkCapabilities(network) ?: return true
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        }.getOrDefault(true)
    }

    fun resolveNetworkState(mode: NetworkMode): NetworkMode {
        return when (mode) {
            NetworkMode.OFFLINE -> NetworkMode.OFFLINE
            NetworkMode.CONNECTION_ERROR -> NetworkMode.CONNECTION_ERROR
            NetworkMode.AUTO -> if (isDeviceOnline()) NetworkMode.AUTO else NetworkMode.OFFLINE
        }
    }

    fun subjectsForStudent(
        catalog: IraqiCatalogSnapshot,
        gradeCode: String,
        branchCode: String,
    ): List<SubjectInfo> {
        val tbSubjects = catalog.textbooks.filter {
            it.gradeCode == gradeCode && (it.branchCode == branchCode || it.branchCode == "GENERAL" || branchCode == "GENERAL")
        }.map { it.subjectCode }.toSet()

        val examSubjects = catalog.exams.filter {
            it.gradeCode == gradeCode && (it.branchCode == branchCode || it.branchCode == "GENERAL" || branchCode == "GENERAL")
        }.map { it.subjectCode }.toSet()

        val activeCodes = (tbSubjects + examSubjects).ifEmpty {
            when (gradeCode) {
                "G06_PRI" -> setOf("ISLAMIC", "ARABIC", "ENGLISH", "MATHEMATICS", "SCIENCE", "SOCIAL")
                else -> setOf("ISLAMIC", "ARABIC", "ENGLISH", "MATHEMATICS", "PHYSICS", "CHEMISTRY", "BIOLOGY")
            }
        }
        val filtered = catalog.subjects.filter { it.code in activeCodes && it.code != "OTHER" }
        return filtered.ifEmpty { catalog.subjects.filter { it.code != "OTHER" } }
    }

    fun getPracticeQuestions(
        gradeCode: String,
        branchCode: String,
        subjectCode: String? = null,
        questionType: QuestionType? = null,
    ): List<QuizQuestion> = VerifiedCurriculumQuestions.questionsFor(
        gradeCode = gradeCode,
        branchCode = branchCode,
        subjectCode = subjectCode,
        questionType = questionType,
    )

    fun buildExamQuestions(
        criteria: QuizFilterCriteria,
        wrongQuestionIds: Set<String>,
        savedQuestionIds: Set<String>,
    ): List<QuizQuestion> = IraqiExamEngine.buildSessionQuestions(
        bank = VerifiedCurriculumQuestions.bank,
        criteria = criteria,
        wrongQuestionIds = wrongQuestionIds,
        savedQuestionIds = savedQuestionIds,
    )

    suspend fun saveActiveQuizSession(
        titleAr: String,
        subjectCode: String,
        subjectAr: String,
        branchAr: String,
        modeLabelAr: String,
        questions: List<QuizQuestion>,
        currentIndex: Int,
        answers: List<AnsweredQuestionRecord>,
        timeLimitSeconds: Int,
        remainingSeconds: Int,
    ) = withContext(Dispatchers.IO) {
        val answersJson = serializeAnswers(answers)
        db.activeQuizSessionDao().upsert(
            ActiveQuizSessionEntity(
                titleAr = titleAr,
                subjectCode = subjectCode,
                subjectAr = subjectAr,
                branchAr = branchAr,
                modeLabelAr = modeLabelAr,
                questionIdsCsv = questions.joinToString(",") { it.id },
                currentIndex = currentIndex,
                answersJson = answersJson,
                timeLimitSeconds = timeLimitSeconds,
                remainingSeconds = remainingSeconds,
            )
        )
    }

    suspend fun clearActiveQuizSession() = withContext(Dispatchers.IO) {
        db.activeQuizSessionDao().clear()
    }

    suspend fun loadActiveQuizSession(): ActiveQuizSessionEntity? = withContext(Dispatchers.IO) {
        db.activeQuizSessionDao().getCurrentSession()
    }

    fun restoreQuestionsAndAnswers(entity: ActiveQuizSessionEntity): Pair<List<QuizQuestion>, List<AnsweredQuestionRecord>> {
        val bankById = VerifiedCurriculumQuestions.bank.associateBy { it.id }
        val questions = entity.questionIdsCsv.split(",")
            .mapNotNull { id -> bankById[id.trim()] }
            .distinctBy { it.id }
        val answers = deserializeAnswers(entity.answersJson, bankById)
        return questions to answers
    }

    suspend fun saveQuestionAttempts(records: List<AnsweredQuestionRecord>) = withContext(Dispatchers.IO) {
        if (records.isEmpty()) return@withContext
        val entities = records.map { rec ->
            QuestionAttemptEntity(
                questionId = rec.question.id,
                subjectCode = rec.question.subjectCode,
                subjectAr = rec.question.subjectAr,
                chapterAr = rec.question.chapterAr,
                topicAr = rec.question.topicAr,
                questionType = rec.question.questionType.name,
                isCorrect = rec.isCorrect,
                gradingStatus = rec.gradingStatus.name,
                studentWrittenAnswer = rec.writtenAnswerAr,
                marksEarned = rec.marksEarned,
                maxMarks = rec.maxMarks,
            )
        }
        db.questionAttemptDao().insertAll(entities)
    }

    suspend fun toggleFavorite(
        itemId: String,
        itemType: String,
        titleAr: String,
        subtitleAr: String,
        gradeCode: String,
        subjectCode: String,
        currentlyFavorite: Boolean,
    ) {
        if (currentlyFavorite) {
            db.favoriteDao().deleteById(itemId)
        } else {
            db.favoriteDao().insert(
                FavoriteEntity(
                    itemId = itemId,
                    itemType = itemType,
                    titleAr = titleAr,
                    subtitleAr = subtitleAr,
                    gradeCode = gradeCode,
                    subjectCode = subjectCode,
                )
            )
        }
    }

    suspend fun saveQuizResult(
        titleAr: String,
        gradeCode: String,
        branchCode: String,
        subjectCode: String,
        subjectAr: String,
        totalQuestions: Int,
        correctCount: Int,
        durationSeconds: Int = 0,
        evaluation: QuizAntiCheatEvaluation? = null,
    ) {
        val wrongCount = (totalQuestions - correctCount).coerceAtLeast(0)
        val pct = if (totalQuestions > 0) (correctCount * 100) / totalQuestions else 0
        val points = evaluation?.awardedPoints ?: (correctCount * 25 + if (pct >= 80) 30 else 0)
        db.quizResultDao().insert(
            QuizResultEntity(
                titleAr = titleAr,
                gradeCode = gradeCode,
                branchCode = branchCode,
                subjectCode = subjectCode,
                subjectAr = subjectAr,
                totalQuestions = totalQuestions,
                correctCount = correctCount,
                wrongCount = wrongCount,
                scorePercent = pct,
                pointsEarned = points,
                durationSeconds = durationSeconds,
                difficultyTier = evaluation?.difficultyTier?.code ?: "MEDIUM",
                quizFingerprint = evaluation?.quizFingerprint ?: "",
                idempotencyKey = evaluation?.idempotencyKey ?: "",
                antiCheatStatus = evaluation?.verificationStatus ?: "VERIFIED",
            )
        )
        if (points > 0) {
            prefs.addPoints(points)
        }
        prefs.recordStudyActivityToday()
    }

    suspend fun findStudentByPhone(phoneCanonical: String): StudentAuthRecordEntity? =
        withContext(Dispatchers.IO) { db.studentAuthDao().findByPhone(phoneCanonical) }

    suspend fun registerStudentWithPhone(
        fullNameAr: String,
        phoneCanonical: String,
        governorateAr: String,
        password: String,
    ) = withContext(Dispatchers.IO) {
        val salt = StudentProgressEngine.generateSaltHex()
        val hash = if (password.isNotBlank()) {
            StudentProgressEngine.hashPassword(password, salt)
        } else ""
        val record = StudentAuthRecordEntity(
            phoneCanonical = phoneCanonical,
            fullNameAr = fullNameAr.trim(),
            governorateAr = governorateAr,
            passwordHash = hash,
            passwordSalt = salt,
        )
        db.studentAuthDao().upsert(record)
        prefs.login(
            nameAr = fullNameAr.trim(),
            email = "",
            governorateAr = governorateAr,
            phoneCanonical = phoneCanonical,
            completedOnboarding = false,
        )
    }

    suspend fun loginStudentRecord(record: StudentAuthRecordEntity) = withContext(Dispatchers.IO) {
        prefs.login(
            nameAr = record.fullNameAr,
            email = "",
            governorateAr = record.governorateAr,
            phoneCanonical = record.phoneCanonical,
            avatarUri = record.avatarUri,
            completedOnboarding = true,
        )
        prefs.saveAcademicSelection(
            stageCode = record.stageCode,
            gradeCode = record.gradeCode,
            branchCode = record.branchCode,
            academicYear = record.academicYear,
            completedOnboarding = true,
        )
        prefs.updatePrivacySettings(
            hideNameOnLeaderboard = record.hideNameOnLeaderboard,
            minorPrivacyEnabled = true,
        )
    }

    suspend fun resetPasswordForPhone(phoneCanonical: String, newPassword: String) = withContext(Dispatchers.IO) {
        val salt = StudentProgressEngine.generateSaltHex()
        val hash = StudentProgressEngine.hashPassword(newPassword, salt)
        db.studentAuthDao().updatePassword(phoneCanonical, hash, salt)
    }

    suspend fun updateStudentProfileFields(
        phoneCanonical: String,
        fullNameAr: String,
        governorateAr: String,
        avatarUri: String?,
        clearAvatar: Boolean,
    ) = withContext(Dispatchers.IO) {
        val existing = db.studentAuthDao().findByPhone(phoneCanonical) ?: return@withContext
        db.studentAuthDao().upsert(
            existing.copy(
                fullNameAr = fullNameAr.trim(),
                governorateAr = governorateAr,
                avatarUri = if (clearAvatar) null else (avatarUri ?: existing.avatarUri),
                updatedAt = System.currentTimeMillis(),
            )
        )
    }

    suspend fun syncStudentAcademicSelection(
        phoneCanonical: String,
        stageCode: String,
        gradeCode: String,
        branchCode: String,
        academicYear: String,
    ) = withContext(Dispatchers.IO) {
        val existing = db.studentAuthDao().findByPhone(phoneCanonical) ?: return@withContext
        db.studentAuthDao().upsert(
            existing.copy(
                stageCode = stageCode,
                gradeCode = gradeCode,
                branchCode = branchCode,
                academicYear = academicYear,
                updatedAt = System.currentTimeMillis(),
            )
        )
    }

    suspend fun syncStudentPrivacy(
        phoneCanonical: String,
        hideNameOnLeaderboard: Boolean,
    ) = withContext(Dispatchers.IO) {
        val existing = db.studentAuthDao().findByPhone(phoneCanonical) ?: return@withContext
        db.studentAuthDao().upsert(
            existing.copy(
                hideNameOnLeaderboard = hideNameOnLeaderboard,
                updatedAt = System.currentTimeMillis(),
            )
        )
    }

    suspend fun toggleLessonCompleted(
        lessonId: String,
        subjectCode: String,
        subjectAr: String,
        titleAr: String,
        gradeCode: String,
        currentlyCompleted: Boolean,
    ) = withContext(Dispatchers.IO) {
        if (currentlyCompleted) {
            db.completedLessonDao().deleteById(lessonId)
        } else {
            db.completedLessonDao().insert(
                CompletedLessonEntity(
                    lessonId = lessonId,
                    subjectCode = subjectCode,
                    subjectAr = subjectAr,
                    titleAr = titleAr,
                    gradeCode = gradeCode,
                )
            )
            prefs.addPoints(20)
            prefs.recordStudyActivityToday()
        }
    }

    suspend fun claimChallengeOrReward(claimId: String, kind: String, xpAwarded: Int) = withContext(Dispatchers.IO) {
        db.claimedRewardDao().insert(
            ClaimedRewardEntity(
                claimId = claimId,
                kind = kind,
                xpAwarded = xpAwarded,
            )
        )
        if (xpAwarded > 0) {
            prefs.addPoints(xpAwarded)
        }
    }

    suspend fun resetStudentProgressOnly() = withContext(Dispatchers.IO) {
        db.quizResultDao().clearAll()
        db.questionAttemptDao().clearAll()
        db.activeQuizSessionDao().clear()
        db.completedLessonDao().clearAll()
        db.claimedRewardDao().clearAll()
        prefs.resetProgressOnly()
    }

    suspend fun deleteAccountAndAllData(phoneCanonical: String) = withContext(Dispatchers.IO) {
        db.favoriteDao().clearAll()
        db.quizResultDao().clearAll()
        db.questionAttemptDao().clearAll()
        db.activeQuizSessionDao().clear()
        db.completedLessonDao().clearAll()
        db.claimedRewardDao().clearAll()
        db.chatDao().clearAll()
        if (phoneCanonical.isNotBlank()) {
            db.studentAuthDao().deleteByPhone(phoneCanonical)
        } else {
            db.studentAuthDao().clearAll()
        }
        prefs.deleteAllData()
    }

    suspend fun markNotificationRead(id: String) = db.notificationDao().markRead(id)
    suspend fun markAllNotificationsRead() = db.notificationDao().markAllRead()

    suspend fun sendChatMessage(threadId: String, studentName: String, message: String) {
        val trimmed = message.trim()
        if (trimmed.isEmpty()) return
        db.chatDao().insert(
            ChatMessageEntity(
                threadId = threadId,
                senderNameAr = studentName,
                isFromStudent = true,
                messageAr = trimmed,
                timeLabelAr = "الآن",
            )
        )
        val autoReply = when {
            threadId == "support" -> "تم استلام رسالتك بنجاح (#SUP). يمكنك تفعيل كود PLUS التجريبي (IRAQ-PLUS-2026) في صفحة الاشتراكات أو إرسال رابط الكتاب للمراجعة."
            trimmed.contains("وزاري") || trimmed.contains("اسئلة") -> "الأسئلة الوزارية للأعوام 2016–2025 متاحة في صفحة (الأسئلة الوزارية) مرتبة حسب المادة والسنة والدور."
            trimmed.contains("كتاب") || trimmed.contains("منهج") -> "جميع الكتب المدرسية الرسمية الـ 107 مرفوعة في تبويب (الكتب) مع رقم الطبعة وعدد الصفحات."
            else -> "تم تسجيل استفسارك لدى مرشد المناهج. للحصول على شرح تفصيلي موثق من كتابك، استخدم المساعد التعليمي الذكي."
        }
        db.chatDao().insert(
            ChatMessageEntity(
                threadId = threadId,
                senderNameAr = if (threadId == "support") "الدعم الفني والاشتراكات" else "مرشد المناهج العراقي",
                isFromStudent = false,
                messageAr = autoReply,
                timeLabelAr = "الآن",
            )
        )
    }

    fun computeStats(results: List<QuizResultEntity>): QuizSummaryStats {
        if (results.isEmpty()) {
            return QuizSummaryStats(
                totalQuizzes = 0,
                passRatePercent = 0,
                averagePercent = 0,
                bestPercent = 0,
                reviewNeededCount = 0,
                excellentCount = 0,
                passedCount = 0,
            )
        }
        val total = results.size
        val avg = results.map { it.scorePercent }.average().toInt()
        val best = results.maxOf { it.scorePercent }
        val excellent = results.count { it.scorePercent >= 85 }
        val passed = results.count { it.scorePercent in 50..84 }
        val review = results.count { it.scorePercent < 50 }
        val passRate = ((excellent + passed) * 100) / total
        return QuizSummaryStats(
            totalQuizzes = total,
            passRatePercent = passRate,
            averagePercent = avg,
            bestPercent = best,
            reviewNeededCount = review,
            excellentCount = excellent,
            passedCount = passed,
        )
    }

    fun analyzePerformance(
        results: List<QuizResultEntity>,
        attempts: List<QuestionAttemptEntity>,
        subjects: List<SubjectInfo>,
    ): StudentAnalyticsReport = IraqiExamEngine.analyzeStudentPerformance(
        results = results,
        attempts = attempts,
        subjects = subjects,
        questionBank = VerifiedCurriculumQuestions.bank,
    )

    fun computeMastery(
        results: List<QuizResultEntity>,
        subjects: List<SubjectInfo>,
    ): List<SubjectMastery> = analyzePerformance(results, emptyList(), subjects).subjectMasteries

    fun evaluateProgressSummary(
        account: StudentAccount,
        results: List<QuizResultEntity>,
        attempts: List<QuestionAttemptEntity>,
        completedLessons: List<CompletedLessonEntity>,
        favorites: List<FavoriteEntity>,
        claimedRecords: List<ClaimedRewardEntity>,
    ): StudentProgressSummary = StudentProgressEngine.evaluateProgressAndAchievements(
        account = account,
        results = results,
        attempts = attempts,
        completedLessons = completedLessons,
        favorites = favorites,
        claimedRecords = claimedRecords,
    )

    fun buildLeaderboard(account: StudentAccount, results: List<QuizResultEntity>): List<LeaderboardEntry> =
        buildScopedLeaderboard(
            scope = LeaderboardScope.GRADE,
            account = account,
            results = results,
        ).entries

    fun buildScopedLeaderboard(
        scope: LeaderboardScope,
        account: StudentAccount,
        results: List<QuizResultEntity>,
        subjectCodeFilter: String = "ALL",
        remoteEntries: List<LeaderboardEntry> = emptyList(),
    ): ScopedLeaderboardResult {
        val subjectsMap = cachedCatalog?.subjects?.associate { it.code to it.nameAr }.orEmpty()
        return LeaderboardEngine.buildScopedLeaderboard(
            scope = scope,
            account = account,
            results = results,
            subjectCodeFilter = subjectCodeFilter,
            subjectLabelResolver = { code -> subjectsMap[code] ?: code },
            gradeLabelResolver = { code -> gradeLabelForCode(code) },
            branchLabelResolver = { code -> branchLabelForCode(code) },
            remoteEntries = remoteEntries,
        )
    }

    suspend fun fetchRemoteScopedLeaderboard(
        account: StudentAccount,
        scope: LeaderboardScope,
        subjectCode: String = "ALL",
    ): Result<List<LeaderboardEntry>> = withContext(Dispatchers.IO) {
        if (resolveNetworkState(account.networkMode) != NetworkMode.AUTO) {
            return@withContext Result.failure(IllegalStateException("offline"))
        }
        runCatching {
            val api = IraqiEduRemoteClient.createService(account.syncServerUrl)
            val resp = api.getLeaderboard(
                scope = scope.name,
                governorate = if (scope == LeaderboardScope.GOVERNORATE) account.governorateAr else null,
                stage = if (scope == LeaderboardScope.STAGE) account.stageCode else null,
                grade = if (scope in setOf(LeaderboardScope.GRADE, LeaderboardScope.BRANCH, LeaderboardScope.SUBJECT)) account.gradeCode else null,
                branch = if (scope == LeaderboardScope.BRANCH) account.branchCode else null,
                subject = if (scope == LeaderboardScope.SUBJECT && subjectCode != "ALL") subjectCode else null,
            )
            resp.items.map { dto ->
                LeaderboardEntry(
                    rank = dto.rankPosition,
                    nameAr = dto.displayNameAr,
                    governorateAr = dto.governorateAr,
                    gradeAr = dto.gradeAr.ifBlank { gradeLabelForCode(dto.gradeCode) },
                    points = dto.totalPoints,
                    correctCount = dto.quizzesCompleted * 4,
                    wrongCount = 0,
                    quizzesCount = dto.quizzesCompleted,
                    accuracyPercent = dto.accuracyPercent.toInt(),
                    isCurrentUser = false,
                    stageCode = dto.stageCode,
                    gradeCode = dto.gradeCode,
                    branchCode = dto.branchCode,
                    branchAr = dto.branchAr.ifBlank { branchLabelForCode(dto.branchCode) },
                    subjectCode = dto.subjectCode,
                    avatarKey = dto.avatarKey,
                    weightedPoints = dto.totalPoints,
                    streakDays = dto.streakDays,
                    integrityStatus = dto.suspicionStatus,
                )
            }
        }
    }

    suspend fun fetchRemoteCompetitionsHub(
        account: StudentAccount,
    ): Result<Triple<List<CompetitionItem>, List<GovernorateStanding>, List<GradeStanding>>> = withContext(Dispatchers.IO) {
        if (resolveNetworkState(account.networkMode) != NetworkMode.AUTO) {
            return@withContext Result.failure(IllegalStateException("offline"))
        }
        runCatching {
            val api = IraqiEduRemoteClient.createService(account.syncServerUrl)
            val token = account.authToken?.let { "Bearer $it" }
            val hub = api.getCompetitions(token)
            val comps = hub.competitions.map { dto ->
                CompetitionItem(
                    id = dto.id,
                    code = dto.code,
                    titleAr = dto.titleAr,
                    descriptionAr = dto.descriptionAr,
                    category = CompetitionCategory.entries.firstOrNull { it.code == dto.competitionType } ?: CompetitionCategory.DAILY,
                    periodLabelAr = dto.periodLabelAr,
                    gradeScopeCode = dto.gradeScopeCode,
                    difficultyTier = DifficultyTier.entries.firstOrNull { it.code == dto.difficultyTier } ?: DifficultyTier.MEDIUM,
                    rewardPoints = dto.rewardPoints,
                    participantsCount = dto.participantsCount,
                    joined = dto.joined,
                    myPoints = dto.myPoints,
                    myBestAccuracy = dto.myBestAccuracy.toInt(),
                )
            }
            val govs = hub.interGovernorates.map {
                GovernorateStanding(it.rankPosition, it.governorateAr, it.studentsCount, it.totalPoints, it.avgAccuracyPercent.toInt())
            }
            val grades = hub.interGrades.map {
                GradeStanding(it.rankPosition, it.gradeCode, it.gradeAr.ifBlank { gradeLabelForCode(it.gradeCode) }, it.studentsCount, it.avgWeightedPoints.toInt(), it.avgAccuracyPercent.toInt())
            }
            Triple(comps, govs, grades)
        }
    }

    suspend fun joinCompetitionRemote(account: StudentAccount, competitionCode: String): Result<String> = withContext(Dispatchers.IO) {
        if (resolveNetworkState(account.networkMode) != NetworkMode.AUTO) {
            return@withContext Result.failure(IllegalStateException("offline"))
        }
        runCatching {
            val api = IraqiEduRemoteClient.createService(account.syncServerUrl)
            val token = ensureRemoteAuthToken(api, account) ?: error("no-token")
            val res = api.joinCompetition("Bearer $token", JoinCompetitionRequest(competitionCode = competitionCode))
            res.titleAr
        }
    }

    suspend fun syncLeaderboardPreferencesRemote(
        account: StudentAccount,
        displayAliasAr: String,
        avatarPresetKey: String,
        hideRealName: Boolean,
    ): Result<Unit> = withContext(Dispatchers.IO) {
        if (resolveNetworkState(account.networkMode) != NetworkMode.AUTO) {
            return@withContext Result.failure(IllegalStateException("offline"))
        }
        runCatching {
            val api = IraqiEduRemoteClient.createService(account.syncServerUrl)
            val token = ensureRemoteAuthToken(api, account) ?: error("no-token")
            api.updateLeaderboardPreferences(
                bearerToken = "Bearer $token",
                request = LeaderboardPrefsRequest(
                    displayAliasAr = displayAliasAr,
                    showRealName = !hideRealName,
                    avatarKey = avatarPresetKey,
                ),
            )
            Unit
        }
    }

    fun subscriptionPlans(): List<SubscriptionPlan> = listOf(
        SubscriptionPlan(
            id = "plus_monthly",
            titleAr = "اشتراك PLUS الشهري",
            durationAr = "30 يوماً",
            priceIqd = "5,000 د.ع",
            badgeAr = null,
            featuresAr = listOf(
                "الوصول الكامل لأرشيف الوزاريات 2016–2025",
                "حفظ غير محدود للكتب والأسئلة للمراجعة بدون إنترنت",
                "تحليل تفصيلي لنقاط القوة والضعف حسب الفصول",
            ),
        ),
        SubscriptionPlan(
            id = "plus_annual",
            titleAr = "اشتراك PLUS السنوي الذهبي",
            durationAr = "عام دراسي كامل",
            priceIqd = "25,000 د.ع",
            badgeAr = "الأكثر توفيراً",
            featuresAr = listOf(
                "كافة ميزات PLUS لجميع الصفوف والفروع طوال السنة",
                "اختبارات مخصصة غير محدودة وتصنيف متقدم على العراق",
                "أولوية في استلام تحديثات المنهج الجديد والأجوبة الموثقة",
            ),
        ),
    )

    fun redeemActivationCode(rawCode: String): Pair<Boolean, String> {
        val code = rawCode.trim().uppercase()
        return when (code) {
            "IRAQ-PLUS-2026", "BAGHDAD-PRO", "EDU-PLUS-100" ->
                true to "تم تفعيل اشتراك PLUS السنوي بنجاح!"
            "" -> false to "الرجاء إدخال رمز التفعيل أولاً."
            else -> false to "رمز التفعيل غير صالح. الرموز المعتمدة للاختبار: IRAQ-PLUS-2026"
        }
    }

    suspend fun syncWithRemoteBackend(account: StudentAccount): Result<String> = withContext(Dispatchers.IO) {
        if (resolveNetworkState(account.networkMode) != NetworkMode.AUTO) {
            return@withContext Result.failure(IllegalStateException("الاتصال مقطوع أو معطل حالياً — العمل مستمر محلياً"))
        }
        runCatching {
            val api = IraqiEduRemoteClient.createService(account.syncServerUrl)
            val health = api.health()
            val token = ensureRemoteAuthToken(api, account)
            var syncedNotifs = 0
            if (!token.isNullOrBlank()) {
                val notifs = api.getStudentNotifications("Bearer $token").items
                if (notifs.isNotEmpty()) {
                    db.notificationDao().insertAll(
                        notifs.map { dto ->
                            NotificationEntity(
                                id = "remote_${dto.id}",
                                titleAr = dto.titleAr,
                                bodyAr = dto.bodyAr,
                                categoryAr = dto.category,
                                timestampLabelAr = dto.createdAt.take(10).ifBlank { "اليوم" },
                                isRead = dto.isRead == 1,
                            )
                        }
                    )
                    syncedNotifs = notifs.size
                }
            }
            val publishedCount = runCatching {
                api.getPublishedQuestions(gradeCode = account.gradeCode, limit = 20).count
            }.getOrDefault(0)
            val label = java.text.SimpleDateFormat("HH:mm", java.util.Locale.US).format(java.util.Date())
            prefs.setLastSyncedAt(label)
            val booksTotal = health.counts["Textbooks"] ?: 107
            val examsTotal = health.counts["Exams"] ?: 2500
            "تمت المزامنة مع الخادم بنجاح ($booksTotal كتاب، $examsTotal امتحان، $publishedCount سؤال منشور، $syncedNotifs إشعار)"
        }
    }

    private suspend fun ensureRemoteAuthToken(
        api: com.example.data.remote.IraqiEduApiService,
        account: StudentAccount,
    ): String? {
        if (!account.authToken.isNullOrBlank()) return account.authToken
        val email = account.email.ifBlank { null }
        val phone = account.phoneNumber.ifBlank { null }
        if (email == null && phone == null) return null
        val regAttempt = runCatching {
            api.register(
                AuthRequest(
                    email = email,
                    phone = phone,
                    password = "IraqiStudent#${account.gradeCode}",
                    fullNameAr = account.nameAr,
                    governorateAr = account.governorateAr,
                    gradeCode = account.gradeCode,
                    branchCode = account.branchCode,
                )
            )
        }.getOrNull()
        val token = regAttempt?.token ?: runCatching {
            api.login(
                AuthRequest(
                    email = email,
                    phone = phone,
                    password = "IraqiStudent#${account.gradeCode}",
                )
            )
        }.getOrNull()?.token
        if (!token.isNullOrBlank()) {
            prefs.setAuthToken(token)
        }
        return token
    }

    suspend fun syncQuizResultRemote(
        account: StudentAccount,
        subjectCode: String,
        totalQuestions: Int,
        correctCount: Int,
        wrongCount: Int,
        scorePercent: Int,
        pointsEarned: Int,
        durationSeconds: Int,
        difficultyTier: String = "MEDIUM",
        quizFingerprint: String? = null,
        attemptIdempotencyKey: String? = null,
    ): QuizSyncResponse? = withContext(Dispatchers.IO) {
        if (resolveNetworkState(account.networkMode) != NetworkMode.AUTO) return@withContext null
        runCatching {
            val api = IraqiEduRemoteClient.createService(account.syncServerUrl)
            val token = ensureRemoteAuthToken(api, account) ?: return@withContext null
            api.syncQuizResult(
                bearerToken = "Bearer $token",
                request = QuizSyncRequest(
                    mode = "CUSTOM",
                    gradeCode = account.gradeCode,
                    branchCode = account.branchCode,
                    subjectCode = subjectCode,
                    difficultyTier = difficultyTier,
                    quizFingerprint = quizFingerprint,
                    attemptIdempotencyKey = attemptIdempotencyKey,
                    totalQuestions = totalQuestions,
                    correctCount = correctCount,
                    wrongCount = wrongCount,
                    scorePercent = scorePercent.toDouble(),
                    pointsEarned = pointsEarned,
                    durationSec = durationSeconds,
                ),
            )
        }.getOrNull()
    }

    suspend fun redeemRemoteOrLocalCode(account: StudentAccount, rawCode: String): Pair<Boolean, String> {
        val code = rawCode.trim().uppercase()
        if (code.isBlank()) return false to "الرجاء إدخال رمز التفعيل أولاً."
        if (resolveNetworkState(account.networkMode) == NetworkMode.AUTO) {
            val remoteResult = withContext(Dispatchers.IO) {
                runCatching {
                    val api = IraqiEduRemoteClient.createService(account.syncServerUrl)
                    val token = ensureRemoteAuthToken(api, account)
                    if (!token.isNullOrBlank()) {
                        api.redeemSubscriptionCode("Bearer $token", RedeemCodeRequest(code))
                    } else {
                        null
                    }
                }.getOrNull()
            }
            if (remoteResult?.activated == true) {
                return true to "تم تفعيل اشتراك PLUS (${remoteResult.planCode ?: "السنوي"}) عبر الخادم بنجاح!"
            }
        }
        return redeemActivationCode(code)
    }

    suspend fun requestExamOcrRemote(account: StudentAccount, exam: ExamItem): Result<String> = withContext(Dispatchers.IO) {
        if (resolveNetworkState(account.networkMode) != NetworkMode.AUTO) {
            return@withContext Result.failure(IllegalStateException("يتطلب إرسال طلب OCR اتصالاً نشطاً بالخادم."))
        }
        runCatching {
            val api = IraqiEduRemoteClient.createService(account.syncServerUrl)
            val token = ensureRemoteAuthToken(api, account)
                ?: error("تعذر توثيق جلسة الطالب لدى الخادم")
            val resp = api.requestExamOcr(
                bearerToken = "Bearer $token",
                payload = OcrRequestPayload(
                    examId = exam.id.toIntOrNull(),
                    sourcePath = exam.imageUrls.firstOrNull() ?: exam.paperUrl ?: "exam_${exam.id}.png",
                ),
            )
            "تم إرسال الورقة إلى قائمة انتظار OCR برقم (#${resp.job.id}) — حالتها: ${resp.job.status}"
        }
    }

    companion object {
        fun gradeLabelForCode(code: String): String = when (code) {
            "G06_PRI" -> "السادس الابتدائي"
            "G01_INT" -> "الأول المتوسط"
            "G02_INT" -> "الثاني المتوسط"
            "G03_INT" -> "الثالث المتوسط"
            "G04_PRE" -> "الرابع الإعدادي"
            "G05_PRE" -> "الخامس الإعدادي"
            "G06_PRE" -> "السادس الإعدادي"
            else -> "السادس الإعدادي"
        }

        fun branchLabelForCode(code: String): String = when (code) {
            "GENERAL" -> "عام"
            "SCIENTIFIC" -> "العلمي"
            "LITERARY" -> "الأدبي"
            "BIOLOGICAL" -> "الأحيائي"
            "APPLIED" -> "التطبيقي"
            else -> code
        }

        fun serializeAnswers(answers: List<AnsweredQuestionRecord>): String {
            val arr = JSONArray()
            answers.forEach { rec ->
                val o = JSONObject()
                o.put("questionId", rec.question.id)
                if (rec.selectedOptionIndex != null) o.put("selectedOptionIndex", rec.selectedOptionIndex)
                o.put("isCorrect", rec.isCorrect)
                o.put("writtenAnswerAr", rec.writtenAnswerAr)
                o.put("gradingStatus", rec.gradingStatus.name)
                o.put("marksEarned", rec.marksEarned)
                o.put("maxMarks", rec.maxMarks)
                val rubArr = JSONArray()
                rec.checkedRubricIndices.forEach { rubArr.put(it) }
                o.put("checkedRubrics", rubArr)
                arr.put(o)
            }
            return arr.toString()
        }

        fun deserializeAnswers(json: String, bankById: Map<String, QuizQuestion>): List<AnsweredQuestionRecord> {
            if (json.isBlank()) return emptyList()
            val arr = runCatching { JSONArray(json) }.getOrNull() ?: return emptyList()
            return buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val q = bankById[o.optString("questionId")] ?: continue
                    val selIdx = if (o.has("selectedOptionIndex")) o.optInt("selectedOptionIndex") else null
                    val rubricsArr = o.optJSONArray("checkedRubrics")
                    val checkedSet = buildSet {
                        if (rubricsArr != null) {
                            for (j in 0 until rubricsArr.length()) add(rubricsArr.optInt(j))
                        }
                    }
                    val status = runCatching {
                        GradingStatus.valueOf(o.optString("gradingStatus", GradingStatus.AUTO_GRADED.name))
                    }.getOrDefault(GradingStatus.AUTO_GRADED)

                    add(
                        AnsweredQuestionRecord(
                            question = q,
                            selectedOptionIndex = selIdx,
                            isCorrect = o.optBoolean("isCorrect", false),
                            writtenAnswerAr = o.optString("writtenAnswerAr", ""),
                            checkedRubricIndices = checkedSet,
                            gradingStatus = status,
                            marksEarned = o.optInt("marksEarned", 0),
                            maxMarks = o.optInt("maxMarks", q.maxMarks),
                        )
                    )
                }
            }
        }
    }
}
