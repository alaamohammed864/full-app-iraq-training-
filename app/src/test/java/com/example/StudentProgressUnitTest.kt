package com.example

import com.example.data.local.ClaimedRewardEntity
import com.example.data.local.CompletedLessonEntity
import com.example.data.local.FavoriteEntity
import com.example.data.local.QuestionAttemptEntity
import com.example.data.local.QuizResultEntity
import com.example.domain.engine.StudentProgressEngine
import com.example.domain.model.NetworkMode
import com.example.domain.model.StudentAccount
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StudentProgressUnitTest {

    private fun sampleAccount(
        nameAr: String = "علي حسن",
        phoneNumber: String = "+9647701234567",
        totalPoints: Int = 420,
        streakDays: Int = 5,
        bestStreakDays: Int = 7,
        hideNameOnLeaderboard: Boolean = true,
    ) = StudentAccount(
        nameAr = nameAr,
        email = "",
        governorateAr = "بغداد",
        stageCode = "PREPARATORY",
        gradeCode = "G06_PRE",
        branchCode = "SCIENTIFIC",
        academicYear = "2026 - 2027 (المنهج الحالي)",
        isLoggedIn = true,
        hasCompletedOnboarding = true,
        isPlusSubscriber = false,
        plusPlanName = "الخطة المجانية",
        totalPoints = totalPoints,
        iraqiRank = 18,
        governorateRank = 6,
        streakDays = streakDays,
        darkMode = false,
        networkMode = NetworkMode.AUTO,
        phoneNumber = phoneNumber,
        avatarUri = "preset:crest",
        bestStreakDays = bestStreakDays,
        hideNameOnLeaderboard = hideNameOnLeaderboard,
        isMinorPrivacyEnabled = true,
    )

    @Test
    fun `iraqi phone validation accepts standard and arabic numerals and rejects invalid numbers`() {
        assertEquals("+9647701234567", StudentProgressEngine.normalizeAndValidateIraqiPhone("07701234567"))
        assertEquals("+9647809876543", StudentProgressEngine.normalizeAndValidateIraqiPhone("+964 780-987-6543"))
        assertEquals("+9647901122334", StudentProgressEngine.normalizeAndValidateIraqiPhone("009647901122334"))
        assertEquals("+9647501234567", StudentProgressEngine.normalizeAndValidateIraqiPhone("٠٧٥٠١٢٣٤٥٦٧"))

        assertNull(StudentProgressEngine.normalizeAndValidateIraqiPhone("06123456789"))
        assertNull(StudentProgressEngine.normalizeAndValidateIraqiPhone("07701234"))
        assertNull(StudentProgressEngine.normalizeAndValidateIraqiPhone("not-a-phone"))

        val masked = StudentProgressEngine.maskPhone("+9647701234567")
        assertFalse(masked.contains("12345"))
        assertTrue(masked.endsWith("67"))
    }

    @Test
    fun `password hashing uses unique salt and verifies accurately`() {
        val salt1 = StudentProgressEngine.generateSaltHex()
        val salt2 = StudentProgressEngine.generateSaltHex()
        assertNotEquals(salt1, salt2)

        val hash1 = StudentProgressEngine.hashPassword("IraqEdu@2026", salt1)
        val hash2 = StudentProgressEngine.hashPassword("IraqEdu@2026", salt2)
        assertNotEquals(hash1, hash2)

        assertTrue(StudentProgressEngine.verifyPassword("IraqEdu@2026", salt1, hash1))
        assertFalse(StudentProgressEngine.verifyPassword("WrongPass", salt1, hash1))
        assertFalse(StudentProgressEngine.verifyPassword("", salt1, hash1))
    }

    @Test
    fun `public leaderboard display protects minor identity and never leaks phone or email`() {
        val maskedAlias = StudentProgressEngine.publicLeaderboardDisplayName(
            fullNameAr = "زينة أحمد",
            hidePersonalName = true,
            seedForAlias = "+9647701234567",
        )
        assertFalse(maskedAlias.contains("زينة"))
        assertFalse(maskedAlias.contains("7701234567"))
        assertTrue(maskedAlias.contains("طالب متفوق #"))

        val phoneAsName = StudentProgressEngine.publicLeaderboardDisplayName(
            fullNameAr = "07701234567",
            hidePersonalName = false,
            seedForAlias = "07701234567",
        )
        assertFalse(phoneAsName.contains("07701234567"))

        val emailAsName = StudentProgressEngine.publicLeaderboardDisplayName(
            fullNameAr = "student@iraqiedu.iq",
            hidePersonalName = false,
            seedForAlias = "student@iraqiedu.iq",
        )
        assertFalse(emailAsName.contains("@"))
    }

    @Test
    fun `progress summary computes level streak badges daily challenges weekly goals and rewards`() {
        val now = 1_780_000_000_000L
        val todayDay = now / 86_400_000L
        val weekNum = todayDay / 7

        val account = sampleAccount(totalPoints = 420, streakDays = 5, bestStreakDays = 7)
        val results = listOf(
            QuizResultEntity(
                id = 1,
                titleAr = "اختبار فيزياء السادس",
                gradeCode = "G06_PRE",
                branchCode = "SCIENTIFIC",
                subjectCode = "PHYSICS",
                subjectAr = "الفيزياء",
                totalQuestions = 10,
                correctCount = 9,
                wrongCount = 1,
                scorePercent = 90,
                pointsEarned = 255,
                completedAt = now - 60_000L,
                durationSeconds = 600,
            ),
            QuizResultEntity(
                id = 2,
                titleAr = "اختبار كيمياء",
                gradeCode = "G06_PRE",
                branchCode = "SCIENTIFIC",
                subjectCode = "CHEMISTRY",
                subjectAr = "الكيمياء",
                totalQuestions = 10,
                correctCount = 8,
                wrongCount = 2,
                scorePercent = 80,
                pointsEarned = 230,
                completedAt = now - 3_600_000L,
                durationSeconds = 420,
            ),
            QuizResultEntity(
                id = 3,
                titleAr = "اختبار أحياء",
                gradeCode = "G06_PRE",
                branchCode = "SCIENTIFIC",
                subjectCode = "BIOLOGY",
                subjectAr = "الأحياء",
                totalQuestions = 10,
                correctCount = 7,
                wrongCount = 3,
                scorePercent = 70,
                pointsEarned = 175,
                completedAt = now - 86_400_000L,
                durationSeconds = 300,
            ),
        )
        val attempts = (1..5).map { idx ->
            QuestionAttemptEntity(
                questionId = "q_$idx",
                subjectCode = "PHYSICS",
                subjectAr = "الفيزياء",
                chapterAr = "المتسعات",
                topicAr = "السعة الكهربائية",
                questionType = "MCQ",
                isCorrect = true,
                gradingStatus = "AUTO_GRADED",
                studentWrittenAnswer = "",
                marksEarned = 2,
                maxMarks = 2,
                attemptedAt = now - 30_000L,
            )
        }
        val lessons = listOf(
            CompletedLessonEntity("l1", "PHYSICS", "الفيزياء", "الفصل الأول: المتسعات", "G06_PRE", now - 10_000L),
            CompletedLessonEntity("l2", "CHEMISTRY", "الكيمياء", "الفصل الأول: الثرموداينمك", "G06_PRE", now - 20_000L),
            CompletedLessonEntity("l3", "BIOLOGY", "الأحياء", "الفصل الأول: الخلية", "G06_PRE", now - 30_000L),
        )
        val favorites = listOf(
            FavoriteEntity("q1", "QUESTION", "سؤال وزاري 1", "فيزياء", "G06_PRE", "PHYSICS", now),
            FavoriteEntity("q2", "QUESTION", "سؤال وزاري 2", "كيمياء", "G06_PRE", "CHEMISTRY", now),
            FavoriteEntity("tb1", "TEXTBOOK", "كتاب الفيزياء", "السادس العلمي", "G06_PRE", "PHYSICS", now),
        )
        val claimed = listOf(
            ClaimedRewardEntity("daily_quiz_$todayDay", "DAILY", 40, now),
            ClaimedRewardEntity("reward_study_checklist", "REWARD", 0, now),
        )

        val summary = StudentProgressEngine.evaluateProgressAndAchievements(
            account = account,
            results = results,
            attempts = attempts,
            completedLessons = lessons,
            favorites = favorites,
            claimedRecords = claimed,
            nowMillis = now,
        )

        assertEquals(3, summary.levelInfo.level) // 420 XP -> level 3 (350..600)
        assertEquals(3, summary.totalQuizzes)
        assertEquals(80, summary.averageScorePercent)
        assertEquals(24, summary.totalCorrect)
        assertEquals(6, summary.totalWrong)
        assertEquals(22, summary.totalStudyMinutes) // (600 + 420 + 300) / 60 = 22
        assertEquals(3, summary.completedLessonsCount)
        assertEquals(2, summary.favoriteQuestionsCount)
        assertEquals(5, summary.streakDays)
        assertEquals(7, summary.bestStreakDays)

        assertTrue(summary.badges.first { it.id == "badge_first_quiz" }.isUnlocked)
        assertTrue(summary.badges.first { it.id == "badge_high_accuracy" }.isUnlocked)
        assertTrue(summary.badges.first { it.id == "badge_lessons_reader" }.isUnlocked)
        assertTrue(summary.badges.first { it.id == "badge_streak_7" }.isUnlocked)
        assertFalse(summary.badges.first { it.id == "badge_five_quizzes" }.isUnlocked)

        val dailyQuiz = summary.dailyChallenges.first { it.id == "daily_quiz_$todayDay" }
        assertTrue(dailyQuiz.isCompleted)
        assertTrue(dailyQuiz.isClaimed)

        val weeklyQuizzes = summary.weeklyGoals.first { it.id == "weekly_quizzes_3_w$weekNum" }
        assertTrue(weeklyQuizzes.isCompleted)
        assertFalse(weeklyQuizzes.isClaimed)

        val rewardChecklist = summary.rewards.first { it.id == "reward_study_checklist" }
        assertTrue(rewardChecklist.isUnlocked)
        assertTrue(rewardChecklist.isClaimed)

        val rewardMaster = summary.rewards.first { it.id == "reward_streak_master" }
        assertFalse(rewardMaster.isUnlocked)
    }
}
