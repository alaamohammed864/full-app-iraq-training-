package com.example.domain.engine

import com.example.data.local.ClaimedRewardEntity
import com.example.data.local.CompletedLessonEntity
import com.example.data.local.FavoriteEntity
import com.example.data.local.QuestionAttemptEntity
import com.example.data.local.QuizResultEntity
import com.example.domain.model.AchievementBadge
import com.example.domain.model.DailyChallenge
import com.example.domain.model.EducationalReward
import com.example.domain.model.StudentAccount
import com.example.domain.model.StudentLevelInfo
import com.example.domain.model.StudentProgressSummary
import com.example.domain.model.WeeklyGoal
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec
import kotlin.math.abs

object StudentProgressEngine {

    private const val PBKDF2_ITERATIONS = 100_000
    private const val PBKDF2_KEY_BITS = 256
    private const val ONE_DAY_MS = 86_400_000L

    private val levelTitles = listOf(
        "تلميذ مجتهد",
        "قارئ مثابر",
        "باحث نشط",
        "متفوق",
        "منافس المحافظة",
        "نجم الوزاري",
        "خبير المنهج",
        "رائد التفوق",
        "قدوة الطلبة",
        "نخبة العراق",
    )

    private val levelThresholds = listOf(0, 150, 350, 600, 950, 1350, 1850, 2450, 3150, 4000)

    /**
     * Validates and canonicalizes Iraqi mobile numbers (`07XXXXXXXXX`, `+9647XXXXXXXXX`, `9647XXXXXXXXX`)
     * into `+9647XXXXXXXXX`. Returns null if invalid.
     */
    fun normalizeAndValidateIraqiPhone(raw: String): String? {
        val digitsOnly = raw.trim()
            .replace(" ", "")
            .replace("-", "")
            .replace("(", "")
            .replace(")", "")
            .map { ch ->
                when (ch) {
                    '٠', '۰' -> '0'
                    '١', '۱' -> '1'
                    '٢', '۲' -> '2'
                    '٣', '۳' -> '3'
                    '٤', '۴' -> '4'
                    '٥', '۵' -> '5'
                    '٦', '۶' -> '6'
                    '٧', '۷' -> '7'
                    '٨', '۸' -> '8'
                    '٩', '۹' -> '9'
                    else -> ch
                }
            }.joinToString("")

        val core = when {
            digitsOnly.startsWith("+964") -> digitsOnly.removePrefix("+964")
            digitsOnly.startsWith("00964") -> digitsOnly.removePrefix("00964")
            digitsOnly.startsWith("964") -> digitsOnly.removePrefix("964")
            digitsOnly.startsWith("07") -> digitsOnly.removePrefix("0")
            else -> digitsOnly
        }

        if (core.length != 10 || !core.startsWith("7") || !core.all { it.isDigit() }) {
            return null
        }
        return "+964$core"
    }

    /**
     * Masks personal phone numbers everywhere in UI (e.g. +964 770 ••• ••89).
     */
    fun maskPhone(canonicalPhone: String): String {
        if (canonicalPhone.isBlank()) return "غير مضاف"
        val clean = normalizeAndValidateIraqiPhone(canonicalPhone) ?: canonicalPhone
        return if (clean.length >= 13) {
            val prefix = clean.substring(0, 7) // +9647XX
            val suffix = clean.takeLast(2)
            "$prefix ••• ••$suffix"
        } else {
            "••••${clean.takeLast(2)}"
        }
    }

    fun generateSaltHex(): String {
        val bytes = ByteArray(16)
        SecureRandom().nextBytes(bytes)
        return bytes.joinToString("") { "%02x".format(it) }
    }

    fun generateOtpCode(): String {
        val num = SecureRandom().nextInt(900_000) + 100_000
        return num.toString()
    }

    fun hashPassword(password: String, saltHex: String): String {
        val spec = PBEKeySpec(
            password.toCharArray(),
            saltHex.toByteArray(Charsets.UTF_8),
            PBKDF2_ITERATIONS,
            PBKDF2_KEY_BITS,
        )
        val skf = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val derived = skf.generateSecret(spec).encoded
        return derived.joinToString("") { "%02x".format(it) }
    }

    fun verifyPassword(password: String, saltHex: String, expectedHashHex: String): Boolean {
        if (password.isEmpty() || saltHex.isEmpty() || expectedHashHex.isEmpty()) return false
        val actual = hashPassword(password, saltHex)
        return MessageDigest.isEqual(
            actual.toByteArray(Charsets.UTF_8),
            expectedHashHex.toByteArray(Charsets.UTF_8),
        )
    }

    /**
     * Protects student and minor privacy on public leaderboards:
     * Never returns phone numbers or email addresses, and masks full real names
     * when privacy protection is enabled.
     */
    fun publicLeaderboardDisplayName(
        fullNameAr: String,
        hidePersonalName: Boolean,
        seedForAlias: String,
    ): String {
        val cleaned = fullNameAr.trim()
        val containsDigitsOrPhone = cleaned.count { it.isDigit() } >= 4 ||
            normalizeAndValidateIraqiPhone(cleaned) != null
        val containsEmail = cleaned.contains("@")
        if (!hidePersonalName && cleaned.isNotBlank() && !containsEmail && !containsDigitsOrPhone) {
            return "$cleaned (أنت)"
        }
        val firstWord = cleaned.split(" ").firstOrNull()?.takeIf { token ->
            token.isNotBlank() &&
                !token.contains("@") &&
                token.count { it.isDigit() } < 4 &&
                normalizeAndValidateIraqiPhone(token) == null
        } ?: "متسابق"
        val hashTag = (abs(seedForAlias.hashCode()) % 8999) + 1000
        return if (hidePersonalName) {
            "طالب متفوق #$hashTag (أنت)"
        } else {
            "$firstWord #$hashTag (أنت)"
        }
    }

    fun computeLevel(totalPoints: Int): StudentLevelInfo {
        val xp = totalPoints.coerceAtLeast(0)
        var lvlIndex = 0
        for (i in levelThresholds.indices) {
            if (xp >= levelThresholds[i]) {
                lvlIndex = i
            }
        }
        val levelNumber = lvlIndex + 1
        val floorXp = levelThresholds[lvlIndex]
        val nextXp = levelThresholds.getOrElse(lvlIndex + 1) { floorXp + 1000 }
        val span = (nextXp - floorXp).coerceAtLeast(1)
        val frac = ((xp - floorXp).toFloat() / span.toFloat()).coerceIn(0f, 1f)
        val title = levelTitles.getOrElse(lvlIndex) { levelTitles.last() }
        return StudentLevelInfo(
            level = levelNumber,
            titleAr = title,
            currentXp = xp,
            currentLevelFloorXp = floorXp,
            nextLevelXp = nextXp,
            progressFraction = frac,
        )
    }

    fun evaluateProgressAndAchievements(
        account: StudentAccount,
        results: List<QuizResultEntity>,
        attempts: List<QuestionAttemptEntity>,
        completedLessons: List<CompletedLessonEntity>,
        favorites: List<FavoriteEntity>,
        claimedRecords: List<ClaimedRewardEntity>,
        nowMillis: Long = System.currentTimeMillis(),
    ): StudentProgressSummary {
        val totalQuizzes = results.size
        val avgScore = if (results.isEmpty()) 0 else results.map { it.scorePercent }.average().toInt()
        val bestScore = if (results.isEmpty()) 0 else results.maxOf { it.scorePercent }
        val totalCorrect = results.sumOf { it.correctCount }
        val totalWrong = results.sumOf { it.wrongCount }
        val totalQuestions = (totalCorrect + totalWrong).coerceAtLeast(attempts.size)
        val totalDurationSec = results.sumOf { it.durationSeconds.coerceAtLeast(if (it.totalQuestions > 0) it.totalQuestions * 35 else 0) }
        val totalStudyMinutes = (totalDurationSec / 60).coerceAtLeast(0)
        val favoriteQuestionsCount = favorites.count { it.itemType == "QUESTION" }
        val completedLessonsCount = completedLessons.size

        val todayEpochDay = nowMillis / ONE_DAY_MS
        val sevenDaysAgoMillis = nowMillis - (7L * ONE_DAY_MS)

        val todayQuizzes = results.count { (it.completedAt / ONE_DAY_MS) == todayEpochDay }
        val todayCorrect = attempts.count { it.isCorrect && (it.attemptedAt / ONE_DAY_MS) == todayEpochDay }
        val todayLessons = completedLessons.count { (it.completedAt / ONE_DAY_MS) == todayEpochDay }

        val weekQuizzes = results.count { it.completedAt >= sevenDaysAgoMillis }
        val weekStudyMinutes = results
            .filter { it.completedAt >= sevenDaysAgoMillis }
            .sumOf { it.durationSeconds.coerceAtLeast(it.totalQuestions * 35) } / 60
        val weekLessons = completedLessons.count { it.completedAt >= sevenDaysAgoMillis }

        val claimedMap = claimedRecords.associateBy { it.claimId }
        val todayClaimKeySuffix = "_$todayEpochDay"
        val weekNumber = todayEpochDay / 7
        val weekClaimKeySuffix = "_w$weekNumber"

        val badges = listOf(
            AchievementBadge(
                id = "badge_first_quiz",
                titleAr = "بداية الطريق",
                descriptionAr = "إكمال أول اختبار تفاعلي بنجاح",
                categoryAr = "الاختبارات",
                iconKey = "quiz",
                currentProgress = totalQuizzes.coerceAtMost(1),
                targetProgress = 1,
                isUnlocked = totalQuizzes >= 1,
            ),
            AchievementBadge(
                id = "badge_five_quizzes",
                titleAr = "مثابر الوزاريات",
                descriptionAr = "إنجاز 5 اختبارات في المنهج العراقي",
                categoryAr = "الالتزام",
                iconKey = "verified",
                currentProgress = totalQuizzes.coerceAtMost(5),
                targetProgress = 5,
                isUnlocked = totalQuizzes >= 5,
            ),
            AchievementBadge(
                id = "badge_high_accuracy",
                titleAr = "دقة متفوق 85%+",
                descriptionAr = "تحقيق نتيجة 85% أو أكثر في أحد الاختبارات",
                categoryAr = "التميز العلمي",
                iconKey = "star",
                currentProgress = bestScore.coerceAtMost(85),
                targetProgress = 85,
                isUnlocked = bestScore >= 85,
            ),
            AchievementBadge(
                id = "badge_lessons_reader",
                titleAr = "قارئ الكتب المنهجية",
                descriptionAr = "إكمال 3 دروس أو فصول من المنهج",
                categoryAr = "الدروس",
                iconKey = "book",
                currentProgress = completedLessonsCount.coerceAtMost(3),
                targetProgress = 3,
                isUnlocked = completedLessonsCount >= 3,
            ),
            AchievementBadge(
                id = "badge_streak_7",
                titleAr = "بطل السلسلة الأسبوعية",
                descriptionAr = "الاستمرار في الدراسة 7 أيام متتالية",
                categoryAr = "السلسلة",
                iconKey = "streak",
                currentProgress = account.bestStreakDays.coerceAtMost(7),
                targetProgress = 7,
                isUnlocked = account.bestStreakDays >= 7,
            ),
            AchievementBadge(
                id = "badge_fav_collector",
                titleAr = "بنك الأسئلة الخاص",
                descriptionAr = "حفظ 3 أسئلة أو مراجع مهمة للمراجعة",
                categoryAr = "التنظيم",
                iconKey = "bookmark",
                currentProgress = favorites.size.coerceAtMost(3),
                targetProgress = 3,
                isUnlocked = favorites.size >= 3,
            ),
        )

        val dailyChallenges = listOf(
            DailyChallenge(
                id = "daily_quiz$todayClaimKeySuffix",
                titleAr = "اختبار اليوم السريع",
                descriptionAr = "أكمل اختباراً واحداً اليوم",
                currentProgress = todayQuizzes.coerceAtMost(1),
                targetProgress = 1,
                xpReward = 40,
                isCompleted = todayQuizzes >= 1,
                isClaimed = claimedMap.containsKey("daily_quiz$todayClaimKeySuffix"),
            ),
            DailyChallenge(
                id = "daily_correct_5$todayClaimKeySuffix",
                titleAr = "خمس إجابات صحيحة",
                descriptionAr = "أجب بشكل صحيح عن 5 أسئلة خلال اليوم",
                currentProgress = todayCorrect.coerceAtMost(5),
                targetProgress = 5,
                xpReward = 55,
                isCompleted = todayCorrect >= 5,
                isClaimed = claimedMap.containsKey("daily_correct_5$todayClaimKeySuffix"),
            ),
            DailyChallenge(
                id = "daily_lesson$todayClaimKeySuffix",
                titleAr = "إنجاز درس يومي",
                descriptionAr = "حدّد درساً أو فصلاً دراسياً كمكتمل اليوم",
                currentProgress = todayLessons.coerceAtMost(1),
                targetProgress = 1,
                xpReward = 35,
                isCompleted = todayLessons >= 1,
                isClaimed = claimedMap.containsKey("daily_lesson$todayClaimKeySuffix"),
            ),
        )

        val weeklyGoals = listOf(
            WeeklyGoal(
                id = "weekly_quizzes_3$weekClaimKeySuffix",
                titleAr = "هدف الاختبارات الأسبوعي",
                descriptionAr = "أتمّ 3 اختبارات خلال هذا الأسبوع",
                currentProgress = weekQuizzes.coerceAtMost(3),
                targetProgress = 3,
                unitLabelAr = "اختبار",
                xpReward = 120,
                isCompleted = weekQuizzes >= 3,
                isClaimed = claimedMap.containsKey("weekly_quizzes_3$weekClaimKeySuffix"),
            ),
            WeeklyGoal(
                id = "weekly_time_15$weekClaimKeySuffix",
                titleAr = "وقت التركيز الأسبوعي",
                descriptionAr = "تجاوز 15 دقيقة دراسة واختبار هذا الأسبوع",
                currentProgress = weekStudyMinutes.coerceAtMost(15),
                targetProgress = 15,
                unitLabelAr = "دقيقة",
                xpReward = 100,
                isCompleted = weekStudyMinutes >= 15,
                isClaimed = claimedMap.containsKey("weekly_time_15$weekClaimKeySuffix"),
            ),
            WeeklyGoal(
                id = "weekly_lessons_2$weekClaimKeySuffix",
                titleAr = "إكمال الفصول الأسبوعي",
                descriptionAr = "أكمل فصلين أو درسين من الكتب الرسمية",
                currentProgress = weekLessons.coerceAtMost(2),
                targetProgress = 2,
                unitLabelAr = "درس",
                xpReward = 90,
                isCompleted = weekLessons >= 2,
                isClaimed = claimedMap.containsKey("weekly_lessons_2$weekClaimKeySuffix"),
            ),
        )

        val rewards = listOf(
            EducationalReward(
                id = "reward_study_checklist",
                titleAr = "دليل المراجعة الوزارية الذهبي",
                descriptionAr = "جدول تقسيم الفصول الوزارية قبل الامتحان — متاح عند 200 نقطة",
                costPoints = 200,
                isUnlocked = account.totalPoints >= 200 || claimedMap.containsKey("reward_study_checklist"),
                isClaimed = claimedMap.containsKey("reward_study_checklist"),
                rewardContentAr = "خطة المراجعة الموثقة: ابدأ بفصول الثوابت الوزارية (60% من الدرجة)، خصص 25 دقيقة لاختبار الفصل يومياً، ثم أعد اختبار الأخطاء في نهاية الأسبوع.",
            ),
            EducationalReward(
                id = "reward_crown_title",
                titleAr = "لقب الطالب المثابر الذهبي",
                descriptionAr = "شهادة تقدير رقمية تحفّز تقدمك داخل المنصة — متاح عند 400 نقطة",
                costPoints = 400,
                isUnlocked = account.totalPoints >= 400 || claimedMap.containsKey("reward_crown_title"),
                isClaimed = claimedMap.containsKey("reward_crown_title"),
                rewardContentAr = "تهانينا! لقد أثبت التزاماً رائعاً بحل اختبارات المنهج العراقي ومراجعة أخطائك بدقة.",
            ),
            EducationalReward(
                id = "reward_streak_master",
                titleAr = "بطاقة تحفيز سلسلة الـ 14 يوماً",
                descriptionAr = "مكافأة استمرارية للدراسة المتواصلة — متاح عند 650 نقطة",
                costPoints = 650,
                isUnlocked = account.totalPoints >= 650 || claimedMap.containsKey("reward_streak_master"),
                isClaimed = claimedMap.containsKey("reward_streak_master"),
                rewardContentAr = "نصيحة الأوائل: حلّ 10 أسئلة وزارية يومياً أفضل من 100 سؤال متقطع في يوم واحد.",
            ),
        )

        return StudentProgressSummary(
            totalQuizzes = totalQuizzes,
            averageScorePercent = avgScore,
            totalQuestionsAnswered = totalQuestions,
            totalCorrect = totalCorrect,
            totalWrong = totalWrong,
            totalStudyMinutes = totalStudyMinutes,
            completedLessonsCount = completedLessonsCount,
            favoriteQuestionsCount = favoriteQuestionsCount,
            streakDays = account.streakDays,
            bestStreakDays = account.bestStreakDays,
            levelInfo = computeLevel(account.totalPoints),
            badges = badges,
            dailyChallenges = dailyChallenges,
            weeklyGoals = weeklyGoals,
            rewards = rewards,
        )
    }
}
