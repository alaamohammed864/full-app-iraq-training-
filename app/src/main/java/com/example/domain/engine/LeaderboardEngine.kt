package com.example.domain.engine

import com.example.data.local.QuizResultEntity
import com.example.domain.model.CompetitionCategory
import com.example.domain.model.CompetitionItem
import com.example.domain.model.DifficultyTier
import com.example.domain.model.GovernorateStanding
import com.example.domain.model.GradeStanding
import com.example.domain.model.LeaderboardEntry
import com.example.domain.model.LeaderboardScope
import com.example.domain.model.QuizAntiCheatEvaluation
import com.example.domain.model.StudentAccount
import com.example.domain.model.stageCodeForGrade
import java.security.MessageDigest
import java.util.UUID
import kotlin.math.roundToInt

data class FairScoreBreakdown(
    val rawPoints: Int,
    val weightedPoints: Int,
    val accuracyPercent: Int,
)

data class ScopedLeaderboardResult(
    val scope: LeaderboardScope,
    val entries: List<LeaderboardEntry>,
    val currentUserEntry: LeaderboardEntry?,
    val isCrossGradeWeighted: Boolean,
    val cohortSummaryAr: String,
    val fairnessRuleAr: String,
)

object LeaderboardEngine {

    const val FAIRNESS_RULE_AR =
        "لا يُقارن طلبة الصفوف أو المناهج المختلفة مباشرة؛ تُفصل الفئات في الترتيب التخصصي وتُعتمد النقاط الموزونة في الترتيب العام فقط، ولا تُمنح نقاط للتكرار غير العادل."

    private val gradeFairnessWeights = mapOf(
        "G01_PRI" to 1.05,
        "G02_PRI" to 1.05,
        "G03_PRI" to 1.05,
        "G04_PRI" to 1.05,
        "G05_PRI" to 1.05,
        "G06_PRI" to 1.08,
        "G01_INT" to 1.04,
        "G02_INT" to 1.04,
        "G03_INT" to 1.06,
        "G04_PRE" to 1.02,
        "G05_PRE" to 1.02,
        "G06_PRE" to 1.00,
    )

    fun gradeFairnessWeight(gradeCode: String): Double =
        gradeFairnessWeights[gradeCode] ?: 1.0

    fun computeFairQuizScore(
        correctCount: Int,
        totalQuestions: Int,
        skippedCount: Int = 0,
        difficultyTier: DifficultyTier = DifficultyTier.MEDIUM,
        streakDays: Int = 1,
        gradeCode: String = "G06_PRE",
    ): FairScoreBreakdown {
        val safeTotal = totalQuestions.coerceAtLeast(1)
        val safeCorrect = correctCount.coerceIn(0, safeTotal)
        val accuracy = (safeCorrect * 100) / safeTotal

        val basePoints = safeCorrect * 20
        val accuracyBonus = when {
            safeTotal >= 3 && accuracy >= 90 -> 35
            safeTotal >= 3 && accuracy >= 80 -> 25
            safeTotal >= 3 && accuracy >= 70 -> 15
            safeTotal >= 3 && accuracy >= 60 -> 8
            else -> 0
        }
        val completionBonus = if (safeTotal >= 5 && skippedCount == 0) 10 else 0
        val consistencyBonus = streakDays.coerceIn(0, 14) * 3

        val rawPoints = (((basePoints + accuracyBonus) * difficultyTier.multiplier).roundToInt()) +
            completionBonus + consistencyBonus
        val weightedPoints = (rawPoints * gradeFairnessWeight(gradeCode)).roundToInt()

        return FairScoreBreakdown(
            rawPoints = rawPoints,
            weightedPoints = weightedPoints,
            accuracyPercent = accuracy,
        )
    }

    fun buildQuizFingerprint(
        gradeCode: String,
        branchCode: String,
        subjectCode: String,
        questionIds: List<String>,
    ): String {
        val normalized = "${gradeCode.uppercase()}|${branchCode.uppercase()}|${subjectCode.uppercase()}|${questionIds.sorted().joinToString("_")}"
        val digest = MessageDigest.getInstance("SHA-256").digest(normalized.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }.take(24)
    }

    fun evaluateQuizAttempt(
        gradeCode: String,
        branchCode: String,
        subjectCode: String,
        questionIds: List<String>,
        correctCount: Int,
        totalQuestions: Int,
        skippedCount: Int,
        durationSeconds: Int,
        difficultyTier: DifficultyTier,
        streakDays: Int,
        priorResults: List<QuizResultEntity>,
        nowMillis: Long = System.currentTimeMillis(),
        idempotencyKey: String = UUID.randomUUID().toString(),
    ): QuizAntiCheatEvaluation {
        val fingerprint = buildQuizFingerprint(gradeCode, branchCode, subjectCode, questionIds)
        val breakdown = computeFairQuizScore(
            correctCount = correctCount,
            totalQuestions = totalQuestions,
            skippedCount = skippedCount,
            difficultyTier = difficultyTier,
            streakDays = streakDays,
            gradeCode = gradeCode,
        )

        val flags = mutableListOf<String>()
        val dayCutoff = nowMillis - 86_400_000L
        val burstCutoff = nowMillis - 600_000L

        val recentSameQuiz = priorResults.filter {
            it.quizFingerprint == fingerprint &&
                it.completedAt >= dayCutoff &&
                it.antiCheatStatus != "DUPLICATE_BLOCKED"
        }
        val recentBurstCount = priorResults.count { it.completedAt >= burstCutoff }

        if (totalQuestions >= 3 && durationSeconds in 0 until (totalQuestions * 2)) {
            flags += "IMPOSSIBLE_SPEED"
        }
        if (recentBurstCount >= 5) {
            flags += "RAPID_SUBMISSION_BURST"
        }

        val duplicateIdem = priorResults.any { it.idempotencyKey.isNotBlank() && it.idempotencyKey == idempotencyKey }
        if (duplicateIdem) {
            return QuizAntiCheatEvaluation(
                idempotencyKey = idempotencyKey,
                quizFingerprint = fingerprint,
                difficultyTier = difficultyTier,
                rawPoints = breakdown.rawPoints,
                weightedPoints = breakdown.weightedPoints,
                awardedPoints = 0,
                heldPoints = 0,
                verificationStatus = "DUPLICATE_BLOCKED",
                anomalyFlags = listOf("DUPLICATE_SUBMISSION_REPLAY"),
                noticeAr = "تم منع تكرار احتساب نفس المحاولة تلقائياً لحماية عدالة الترتيب.",
            )
        }

        if (flags.isNotEmpty()) {
            return QuizAntiCheatEvaluation(
                idempotencyKey = idempotencyKey,
                quizFingerprint = fingerprint,
                difficultyTier = difficultyTier,
                rawPoints = breakdown.rawPoints,
                weightedPoints = breakdown.weightedPoints,
                awardedPoints = 0,
                heldPoints = breakdown.weightedPoints,
                verificationStatus = "FLAGGED",
                anomalyFlags = flags,
                noticeAr = "تم تسجيل نتيجتك مع تعليق النقاط مؤقتاً للمراجعة بسبب سرعة أو وتيرة غير معتادة.",
            )
        }

        if (recentSameQuiz.size >= 2) {
            return QuizAntiCheatEvaluation(
                idempotencyKey = idempotencyKey,
                quizFingerprint = fingerprint,
                difficultyTier = difficultyTier,
                rawPoints = breakdown.rawPoints,
                weightedPoints = breakdown.weightedPoints,
                awardedPoints = 0,
                heldPoints = 0,
                verificationStatus = "REPEAT_CAPPED",
                anomalyFlags = listOf("UNFAIR_REPEAT_FARMING"),
                noticeAr = "تم حفظ المراجعة بنجاح دون نقاط إضافية لتكرار نفس الاختبار بصورة متتالية.",
            )
        }

        if (recentSameQuiz.size == 1) {
            val prevBest = recentSameQuiz.maxOf { it.scorePercent }
            if (breakdown.accuracyPercent <= prevBest) {
                return QuizAntiCheatEvaluation(
                    idempotencyKey = idempotencyKey,
                    quizFingerprint = fingerprint,
                    difficultyTier = difficultyTier,
                    rawPoints = breakdown.rawPoints,
                    weightedPoints = breakdown.weightedPoints,
                    awardedPoints = 0,
                    heldPoints = 0,
                    verificationStatus = "REPEAT_CAPPED",
                    anomalyFlags = listOf("NO_IMPROVEMENT_REPEAT"),
                    noticeAr = "إعادة نفس الاختبار دون تحسن في الدقة لا تمنح نقاط ترتيب إضافية.",
                )
            }
            val improvementPts = (breakdown.weightedPoints / 2).coerceAtLeast(5)
            return QuizAntiCheatEvaluation(
                idempotencyKey = idempotencyKey,
                quizFingerprint = fingerprint,
                difficultyTier = difficultyTier,
                rawPoints = breakdown.rawPoints,
                weightedPoints = improvementPts,
                awardedPoints = improvementPts,
                heldPoints = 0,
                verificationStatus = "VERIFIED",
                anomalyFlags = emptyList(),
                noticeAr = "تحسن أداؤك عن المحاولة السابقة (+$improvementPts نقطة تحسن).",
            )
        }

        return QuizAntiCheatEvaluation(
            idempotencyKey = idempotencyKey,
            quizFingerprint = fingerprint,
            difficultyTier = difficultyTier,
            rawPoints = breakdown.rawPoints,
            weightedPoints = breakdown.weightedPoints,
            awardedPoints = breakdown.weightedPoints,
            heldPoints = 0,
            verificationStatus = "VERIFIED",
            anomalyFlags = emptyList(),
            noticeAr = "تم توثيق نتيجتك باحتساب النقاط العادل (+${breakdown.weightedPoints} نقطة).",
        )
    }

    fun sanitizePublicAlias(
        fullNameAr: String,
        displayAliasAr: String,
        hideRealName: Boolean,
        seed: String,
    ): String {
        val chosen = displayAliasAr.trim()
        val chosenSafe = chosen.isNotBlank() &&
            !chosen.contains("@") &&
            chosen.count { it.isDigit() } < 4 &&
            StudentProgressEngine.normalizeAndValidateIraqiPhone(chosen) == null
        if (chosenSafe) {
            return "${chosen.take(40)} (أنت)"
        }
        return StudentProgressEngine.publicLeaderboardDisplayName(
            fullNameAr = fullNameAr,
            hidePersonalName = hideRealName,
            seedForAlias = seed,
        )
    }

    private data class PeerSeed(
        val nameAr: String,
        val governorateAr: String,
        val stageCode: String,
        val gradeCode: String,
        val gradeAr: String,
        val branchCode: String,
        val branchAr: String,
        val subjectCode: String,
        val subjectAr: String,
        val avatarKey: String,
        val basePoints: Int,
        val accuracyPercent: Int,
        val quizzesCount: Int,
        val streakDays: Int,
    )

    private val cohortPeerCatalog = listOf(
        PeerSeed("صقر بغداد العلمي", "بغداد", "PREPARATORY", "G06_PRE", "السادس الإعدادي", "SCIENTIFIC", "العلمي", "PHYSICS", "الفيزياء", "falcon", 1587, 97, 46, 12),
        PeerSeed("نجمة النجف", "النجف الأشرف", "PREPARATORY", "G06_PRE", "السادس الإعدادي", "SCIENTIFIC", "العلمي", "CHEMISTRY", "الكيمياء", "star", 1543, 95, 44, 11),
        PeerSeed("فارس البصرة", "البصرة", "PREPARATORY", "G06_PRE", "السادس الإعدادي", "SCIENTIFIC", "العلمي", "MATHEMATICS", "الرياضيات", "trophy", 1518, 94, 42, 9),
        PeerSeed("نسر كربلاء", "كربلاء المقدسة", "PREPARATORY", "G06_PRE", "السادس الإعدادي", "LITERARY", "الأدبي", "HISTORY", "التاريخ", "crest", 1476, 93, 40, 10),
        PeerSeed("متفوق ذي قار", "ذي قار", "PREPARATORY", "G06_PRE", "السادس الإعدادي", "LITERARY", "الأدبي", "ARABIC", "اللغة العربية", "owl", 1431, 91, 38, 8),
        PeerSeed("نخبة بابل", "بابل", "PREPARATORY", "G05_PRE", "الخامس الإعدادي", "SCIENTIFIC", "العلمي", "BIOLOGY", "الأحياء", "book", 1397, 92, 37, 8),
        PeerSeed("قمة نينوى", "نينوى", "PREPARATORY", "G04_PRE", "الرابع الإعدادي", "SCIENTIFIC", "العلمي", "ENGLISH", "اللغة الإنكليزية", "rocket", 1364, 90, 35, 7),
        PeerSeed("رائد أربيل", "أربيل", "INTERMEDIATE", "G03_INT", "الثالث المتوسط", "GENERAL", "عام", "MATHEMATICS", "الرياضيات", "crest", 1320, 95, 34, 9),
        PeerSeed("بطل الأنبار", "الأنبار", "INTERMEDIATE", "G03_INT", "الثالث المتوسط", "GENERAL", "عام", "PHYSICS", "الفيزياء", "falcon", 1285, 92, 31, 6),
        PeerSeed("طموحة ديالى", "ديالى", "INTERMEDIATE", "G02_INT", "الثاني المتوسط", "GENERAL", "عام", "SCIENCE", "العلوم", "star", 1240, 91, 29, 7),
        PeerSeed("زهرة كركوك", "كركوك", "PRIMARY", "G06_PRI", "السادس الابتدائي", "GENERAL", "عام", "MATHEMATICS", "الرياضيات", "owl", 1190, 94, 28, 6),
        PeerSeed("مثابر واسط", "واسط", "PRIMARY", "G06_PRI", "السادس الابتدائي", "GENERAL", "عام", "ARABIC", "اللغة العربية", "book", 1125, 90, 26, 5),
    )

    fun buildScopedLeaderboard(
        scope: LeaderboardScope,
        account: StudentAccount,
        results: List<QuizResultEntity>,
        subjectCodeFilter: String = "ALL",
        subjectLabelResolver: (String) -> String = { it },
        gradeLabelResolver: (String) -> String = { it },
        branchLabelResolver: (String) -> String = { it },
        remoteEntries: List<LeaderboardEntry> = emptyList(),
    ): ScopedLeaderboardResult {
        val verifiedResults = results.filter { it.antiCheatStatus !in setOf("FLAGGED", "REJECTED", "DUPLICATE_BLOCKED") }
        val scopedResults = if (scope == LeaderboardScope.SUBJECT && subjectCodeFilter != "ALL") {
            verifiedResults.filter { it.subjectCode == subjectCodeFilter }
        } else {
            verifiedResults
        }

        val userCorrect = scopedResults.sumOf { it.correctCount }
        val userWrong = scopedResults.sumOf { it.wrongCount }
        val userTotal = (userCorrect + userWrong).coerceAtLeast(1)
        val userAccuracy = if (scopedResults.isEmpty()) 0 else (userCorrect * 100) / userTotal
        val rawUserPoints = if (scope == LeaderboardScope.SUBJECT && subjectCodeFilter != "ALL") {
            scopedResults.sumOf { it.pointsEarned }
        } else {
            account.totalPoints
        }
        val userWeightedPoints = if (scope == LeaderboardScope.IRAQ) {
            (rawUserPoints * gradeFairnessWeight(account.gradeCode)).roundToInt()
        } else {
            rawUserPoints
        }

        val safePublicName = sanitizePublicAlias(
            fullNameAr = account.nameAr,
            displayAliasAr = account.displayAliasAr,
            hideRealName = account.hideNameOnLeaderboard,
            seed = "${account.phoneNumber}:${account.email}:${account.governorateAr}",
        )

        val currentEntry = LeaderboardEntry(
            rank = 0,
            nameAr = safePublicName,
            governorateAr = account.governorateAr,
            gradeAr = gradeLabelResolver(account.gradeCode),
            points = rawUserPoints,
            correctCount = userCorrect,
            wrongCount = userWrong,
            quizzesCount = scopedResults.size,
            accuracyPercent = userAccuracy,
            isCurrentUser = true,
            stageCode = account.stageCode,
            gradeCode = account.gradeCode,
            branchCode = account.branchCode,
            branchAr = branchLabelResolver(account.branchCode),
            subjectCode = subjectCodeFilter,
            subjectAr = if (subjectCodeFilter == "ALL") "جميع المواد" else subjectLabelResolver(subjectCodeFilter),
            avatarKey = account.avatarPresetKey,
            avatarUri = account.avatarUri,
            weightedPoints = userWeightedPoints,
            streakDays = account.streakDays,
            integrityStatus = if (results.any { it.antiCheatStatus == "FLAGGED" }) "FLAGGED" else "CLEAR",
        )

        // Strict cohort filtering: never mix incompatible grades on specialized scopes!
        val peersSource = if (remoteEntries.isNotEmpty()) {
            remoteEntries.filterNot { it.isCurrentUser }
        } else {
            cohortPeerCatalog.map { seed ->
                val weighted = (seed.basePoints * gradeFairnessWeight(seed.gradeCode)).roundToInt()
                LeaderboardEntry(
                    rank = 0,
                    nameAr = seed.nameAr,
                    governorateAr = seed.governorateAr,
                    gradeAr = seed.gradeAr,
                    points = seed.basePoints,
                    correctCount = (seed.quizzesCount * 3),
                    wrongCount = seed.quizzesCount / 5,
                    quizzesCount = seed.quizzesCount,
                    accuracyPercent = seed.accuracyPercent,
                    isCurrentUser = false,
                    stageCode = seed.stageCode,
                    gradeCode = seed.gradeCode,
                    branchCode = seed.branchCode,
                    branchAr = seed.branchAr,
                    subjectCode = seed.subjectCode,
                    subjectAr = seed.subjectAr,
                    avatarKey = seed.avatarKey,
                    weightedPoints = if (scope == LeaderboardScope.IRAQ) weighted else seed.basePoints,
                    streakDays = seed.streakDays,
                    integrityStatus = "CLEAR",
                )
            }
        }

        val cohortPeers = peersSource.filter { peer ->
            when (scope) {
                LeaderboardScope.GRADE -> peer.gradeCode == account.gradeCode
                LeaderboardScope.BRANCH -> peer.gradeCode == account.gradeCode &&
                    (peer.branchCode == account.branchCode || account.branchCode == "GENERAL")
                LeaderboardScope.SUBJECT -> peer.gradeCode == account.gradeCode &&
                    (subjectCodeFilter == "ALL" || peer.subjectCode == subjectCodeFilter || peer.subjectCode == "ALL")
                LeaderboardScope.STAGE -> peer.stageCode == account.stageCode
                LeaderboardScope.GOVERNORATE -> peer.governorateAr == account.governorateAr
                LeaderboardScope.IRAQ -> true
            }
        }

        val combined = (cohortPeers + currentEntry)
            .sortedWith(
                compareByDescending<LeaderboardEntry> { if (scope == LeaderboardScope.IRAQ) it.weightedPoints else it.points }
                    .thenByDescending { it.accuracyPercent }
                    .thenByDescending { it.streakDays }
            )
            .mapIndexed { idx, item -> item.copy(rank = idx + 1) }

        val meRanked = combined.firstOrNull { it.isCurrentUser }

        val cohortSummaryAr = when (scope) {
            LeaderboardScope.GRADE -> "ترتيب مستقل لطلبة ${gradeLabelResolver(account.gradeCode)} فقط"
            LeaderboardScope.BRANCH -> "ترتيب مستقل للفرع ${branchLabelResolver(account.branchCode)} — ${gradeLabelResolver(account.gradeCode)}"
            LeaderboardScope.SUBJECT -> "ترتيب مادة ${if (subjectCodeFilter == "ALL") "المنهج" else subjectLabelResolver(subjectCodeFilter)} (${gradeLabelResolver(account.gradeCode)})"
            LeaderboardScope.STAGE -> "ترتيب المرحلة (${if (account.stageCode == "PRIMARY") "الابتدائية" else if (account.stageCode == "INTERMEDIATE") "المتوسطة" else "الإعدادية"})"
            LeaderboardScope.GOVERNORATE -> "ترتيب محافظة ${account.governorateAr} (مع إظهار الفئة الدراسية)"
            LeaderboardScope.IRAQ -> "الترتيب العام للعراق بالنقاط الموزونة العادلة حسب المرحلة والمنهج"
        }

        return ScopedLeaderboardResult(
            scope = scope,
            entries = combined,
            currentUserEntry = meRanked,
            isCrossGradeWeighted = scope == LeaderboardScope.IRAQ,
            cohortSummaryAr = cohortSummaryAr,
            fairnessRuleAr = FAIRNESS_RULE_AR,
        )
    }

    fun buildCompetitions(
        account: StudentAccount,
        results: List<QuizResultEntity>,
        joinedCodes: Set<String>,
    ): List<CompetitionItem> {
        val verified = results.filter { it.antiCheatStatus !in setOf("FLAGGED", "REJECTED", "DUPLICATE_BLOCKED") }
        val bestAcc = verified.maxOfOrNull { it.scorePercent } ?: 0
        val totalPts = verified.sumOf { it.pointsEarned }
        return listOf(
            CompetitionItem(
                id = 1,
                code = "COMP_DAILY_SPRINT",
                titleAr = "تحدي الدقة اليومي السريع",
                descriptionAr = "أكمل اختباراً موثقاً بدقة عالية دون تكرار غير عادل لكسب مكافأة التحدي اليومي.",
                category = CompetitionCategory.DAILY,
                periodLabelAr = "اليوم",
                gradeScopeCode = account.gradeCode,
                difficultyTier = DifficultyTier.MEDIUM,
                rewardPoints = 60,
                participantsCount = 1240 + verified.size,
                joined = "COMP_DAILY_SPRINT" in joinedCodes || verified.isNotEmpty(),
                myPoints = verified.take(1).sumOf { it.pointsEarned },
                myBestAccuracy = bestAcc,
            ),
            CompetitionItem(
                id = 2,
                code = "COMP_WEEKLY_MARATHON",
                titleAr = "سباق التفوق الأسبوعي للمنهج",
                descriptionAr = "منافسة أسبوعية خاصة بصفك (${account.gradeCode}) بإتمام 3 اختبارات بدقة 75% فأكثر.",
                category = CompetitionCategory.WEEKLY,
                periodLabelAr = "هذا الأسبوع",
                gradeScopeCode = account.gradeCode,
                difficultyTier = DifficultyTier.HARD,
                rewardPoints = 150,
                participantsCount = 860 + verified.size,
                joined = "COMP_WEEKLY_MARATHON" in joinedCodes,
                myPoints = totalPts,
                myBestAccuracy = bestAcc,
            ),
            CompetitionItem(
                id = 3,
                code = "COMP_MONTHLY_MINISTERIAL",
                titleAr = "البطولة الشهرية للأسئلة الوزارية",
                descriptionAr = "اختبارات وزارية موزونة لقياس الجاهزية الكاملة للامتحانات النهائية.",
                category = CompetitionCategory.MONTHLY,
                periodLabelAr = "الشهر الحالي",
                gradeScopeCode = account.gradeCode,
                difficultyTier = DifficultyTier.MINISTERIAL,
                rewardPoints = 300,
                participantsCount = 610 + verified.size,
                joined = "COMP_MONTHLY_MINISTERIAL" in joinedCodes,
                myPoints = verified.filter { it.difficultyTier == "MINISTERIAL" }.sumOf { it.pointsEarned },
                myBestAccuracy = bestAcc,
            ),
            CompetitionItem(
                id = 4,
                code = "COMP_INTER_GOV",
                titleAr = "دوري المحافظات العراقية الـ 18",
                descriptionAr = "منافسة جماعية بين المحافظات تُحسب بمتوسط الدقة ومجموع النقاط الموزونة.",
                category = CompetitionCategory.INTER_GOVERNORATE,
                periodLabelAr = "موسم 2025-2026",
                gradeScopeCode = "ALL",
                difficultyTier = DifficultyTier.MEDIUM,
                rewardPoints = 200,
                participantsCount = 3420 + verified.size,
                joined = true,
                myPoints = totalPts,
                myBestAccuracy = bestAcc,
            ),
            CompetitionItem(
                id = 5,
                code = "COMP_INTER_GRADE",
                titleAr = "تحدي التفوق بين الصفوف (بالمعيار الموزون)",
                descriptionAr = "مقارنة عادلة بين الصفوف العراقية تعتمد على متوسط النقاط الموزونة والدقة.",
                category = CompetitionCategory.INTER_GRADE,
                periodLabelAr = "موسم 2025-2026",
                gradeScopeCode = "ALL",
                difficultyTier = DifficultyTier.MEDIUM,
                rewardPoints = 200,
                participantsCount = 2980 + verified.size,
                joined = true,
                myPoints = totalPts,
                myBestAccuracy = bestAcc,
            ),
        )
    }

    fun buildInterGovernorateStandings(account: StudentAccount): List<GovernorateStanding> {
        val grouped = cohortPeerCatalog.groupBy { it.governorateAr }.map { (gov, peers) ->
            val myBonus = if (gov == account.governorateAr) account.totalPoints else 0
            val count = peers.size + if (gov == account.governorateAr) 1 else 0
            GovernorateStanding(
                rank = 0,
                governorateAr = gov,
                studentsCount = count * 12,
                totalWeightedPoints = peers.sumOf { it.basePoints } + myBonus,
                avgAccuracyPercent = peers.map { it.accuracyPercent }.average().roundToInt(),
            )
        }.sortedWith(
            compareByDescending<GovernorateStanding> { it.totalWeightedPoints }
                .thenByDescending { it.avgAccuracyPercent }
        )
        return grouped.mapIndexed { idx, g -> g.copy(rank = idx + 1) }
    }

    fun buildInterGradeStandings(
        account: StudentAccount,
        gradeLabelResolver: (String) -> String,
    ): List<GradeStanding> {
        val grouped = cohortPeerCatalog.groupBy { it.gradeCode }.map { (gCode, peers) ->
            val weightedList = peers.map { (it.basePoints * gradeFairnessWeight(gCode)).roundToInt() } +
                if (gCode == account.gradeCode) listOf((account.totalPoints * gradeFairnessWeight(gCode)).roundToInt()) else emptyList()
            GradeStanding(
                rank = 0,
                gradeCode = gCode,
                gradeAr = gradeLabelResolver(gCode),
                studentsCount = weightedList.size * 15,
                avgWeightedPoints = weightedList.average().roundToInt(),
                avgAccuracyPercent = peers.map { it.accuracyPercent }.average().roundToInt(),
            )
        }.sortedWith(
            compareByDescending<GradeStanding> { it.avgWeightedPoints }
                .thenByDescending { it.avgAccuracyPercent }
        )
        return grouped.mapIndexed { idx, g -> g.copy(rank = idx + 1) }
    }
}
