package com.example

import com.example.data.local.QuizResultEntity
import com.example.domain.engine.LeaderboardEngine
import com.example.domain.model.CompetitionCategory
import com.example.domain.model.DifficultyTier
import com.example.domain.model.LeaderboardScope
import com.example.domain.model.NetworkMode
import com.example.domain.model.StudentAccount
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LeaderboardAndAntiCheatUnitTest {

    private fun sampleAccount(
        gradeCode: String = "G06_PRE",
        stageCode: String = "PREPARATORY",
        branchCode: String = "SCIENTIFIC",
        governorateAr: String = "بغداد",
        totalPoints: Int = 920,
        displayAliasAr: String = "",
        hideRealName: Boolean = true,
    ) = StudentAccount(
        nameAr = "حيدر علي حسين",
        email = "haider@example.iq",
        governorateAr = governorateAr,
        stageCode = stageCode,
        gradeCode = gradeCode,
        branchCode = branchCode,
        academicYear = "2026 - 2027 (المنهج الحالي)",
        isLoggedIn = true,
        hasCompletedOnboarding = true,
        isPlusSubscriber = false,
        plusPlanName = "المجاني",
        totalPoints = totalPoints,
        iraqiRank = 10,
        governorateRank = 4,
        streakDays = 6,
        darkMode = false,
        networkMode = NetworkMode.AUTO,
        phoneNumber = "07701234567",
        hideNameOnLeaderboard = hideRealName,
        displayAliasAr = displayAliasAr,
        avatarPresetKey = "falcon",
    )

    @Test
    fun `fair quiz scoring rewards difficulty accuracy completion and streak consistency`() {
        val easy = LeaderboardEngine.computeFairQuizScore(
            correctCount = 5,
            totalQuestions = 5,
            skippedCount = 0,
            difficultyTier = DifficultyTier.EASY,
            streakDays = 1,
            gradeCode = "G06_PRE",
        )
        val ministerial = LeaderboardEngine.computeFairQuizScore(
            correctCount = 5,
            totalQuestions = 5,
            skippedCount = 0,
            difficultyTier = DifficultyTier.MINISTERIAL,
            streakDays = 10,
            gradeCode = "G06_PRE",
        )
        assertEquals(100, easy.accuracyPercent)
        assertEquals(100, ministerial.accuracyPercent)
        assertTrue(ministerial.rawPoints > easy.rawPoints)

        // Primary grade gets explicit cross-grade fairness boost on weightedPoints
        val primaryWeighted = LeaderboardEngine.computeFairQuizScore(
            correctCount = 5,
            totalQuestions = 5,
            skippedCount = 0,
            difficultyTier = DifficultyTier.MEDIUM,
            streakDays = 5,
            gradeCode = "G06_PRI",
        )
        assertTrue(primaryWeighted.weightedPoints > primaryWeighted.rawPoints)
    }

    @Test
    fun `anti cheat blocks duplicate idempotency key and impossible speed`() {
        val qIds = listOf("Q1", "Q2", "Q3", "Q4", "Q5")
        val fp = LeaderboardEngine.buildQuizFingerprint("G06_PRE", "SCIENTIFIC", "PHYSICS", qIds)

        // 1. Impossible speed (< 2s per question) -> FLAGGED with 0 awarded points
        val speedFlagged = LeaderboardEngine.evaluateQuizAttempt(
            gradeCode = "G06_PRE",
            branchCode = "SCIENTIFIC",
            subjectCode = "PHYSICS",
            questionIds = qIds,
            correctCount = 5,
            totalQuestions = 5,
            skippedCount = 0,
            durationSeconds = 4,
            difficultyTier = DifficultyTier.MINISTERIAL,
            streakDays = 5,
            priorResults = emptyList(),
            nowMillis = 1_000_000L,
            idempotencyKey = "idem-speed-1",
        )
        assertEquals("FLAGGED", speedFlagged.verificationStatus)
        assertEquals(0, speedFlagged.awardedPoints)
        assertTrue(speedFlagged.heldPoints > 0)
        assertTrue("IMPOSSIBLE_SPEED" in speedFlagged.anomalyFlags)

        // 2. Duplicate replay with same idempotencyKey -> DUPLICATE_BLOCKED
        val existing = QuizResultEntity(
            id = 1L,
            titleAr = "فيزياء",
            gradeCode = "G06_PRE",
            branchCode = "SCIENTIFIC",
            subjectCode = "PHYSICS",
            subjectAr = "الفيزياء",
            totalQuestions = 5,
            correctCount = 4,
            wrongCount = 1,
            scorePercent = 80,
            pointsEarned = 135,
            completedAt = 900_000L,
            durationSeconds = 60,
            difficultyTier = "MEDIUM",
            quizFingerprint = fp,
            idempotencyKey = "idem-replay-1",
            antiCheatStatus = "VERIFIED",
        )
        val replay = LeaderboardEngine.evaluateQuizAttempt(
            gradeCode = "G06_PRE",
            branchCode = "SCIENTIFIC",
            subjectCode = "PHYSICS",
            questionIds = qIds,
            correctCount = 5,
            totalQuestions = 5,
            skippedCount = 0,
            durationSeconds = 90,
            difficultyTier = DifficultyTier.MEDIUM,
            streakDays = 5,
            priorResults = listOf(existing),
            nowMillis = 1_000_000L,
            idempotencyKey = "idem-replay-1",
        )
        assertEquals("DUPLICATE_BLOCKED", replay.verificationStatus)
        assertEquals(0, replay.awardedPoints)
        assertTrue("DUPLICATE_SUBMISSION_REPLAY" in replay.anomalyFlags)
    }

    @Test
    fun `anti cheat prevents unfair repeat farming while rewarding genuine first improvement`() {
        val now = 20_000_000L
        val qIds = listOf("Q10", "Q11", "Q12", "Q13", "Q14")
        val fp = LeaderboardEngine.buildQuizFingerprint("G06_PRE", "SCIENTIFIC", "CHEMISTRY", qIds)

        val firstAttempt = QuizResultEntity(
            id = 1L,
            titleAr = "كيمياء",
            gradeCode = "G06_PRE",
            branchCode = "SCIENTIFIC",
            subjectCode = "CHEMISTRY",
            subjectAr = "الكيمياء",
            totalQuestions = 5,
            correctCount = 3,
            wrongCount = 2,
            scorePercent = 60,
            pointsEarned = 110,
            completedAt = now - 60_000L,
            durationSeconds = 70,
            difficultyTier = "MEDIUM",
            quizFingerprint = fp,
            idempotencyKey = "k-1",
            antiCheatStatus = "VERIFIED",
        )

        // Same quiz repeated without improvement -> REPEAT_CAPPED (0 pts)
        val repeatNoGain = LeaderboardEngine.evaluateQuizAttempt(
            gradeCode = "G06_PRE",
            branchCode = "SCIENTIFIC",
            subjectCode = "CHEMISTRY",
            questionIds = qIds,
            correctCount = 3,
            totalQuestions = 5,
            skippedCount = 0,
            durationSeconds = 80,
            difficultyTier = DifficultyTier.MEDIUM,
            streakDays = 4,
            priorResults = listOf(firstAttempt),
            nowMillis = now,
            idempotencyKey = "k-2",
        )
        assertEquals("REPEAT_CAPPED", repeatNoGain.verificationStatus)
        assertEquals(0, repeatNoGain.awardedPoints)
        assertTrue("NO_IMPROVEMENT_REPEAT" in repeatNoGain.anomalyFlags)

        // First repeat WITH real accuracy improvement -> partial VERIFIED credit
        val repeatImproved = LeaderboardEngine.evaluateQuizAttempt(
            gradeCode = "G06_PRE",
            branchCode = "SCIENTIFIC",
            subjectCode = "CHEMISTRY",
            questionIds = qIds,
            correctCount = 5,
            totalQuestions = 5,
            skippedCount = 0,
            durationSeconds = 95,
            difficultyTier = DifficultyTier.MEDIUM,
            streakDays = 4,
            priorResults = listOf(firstAttempt),
            nowMillis = now,
            idempotencyKey = "k-3",
        )
        assertEquals("VERIFIED", repeatImproved.verificationStatus)
        assertTrue(repeatImproved.awardedPoints > 0)

        // >= 2 prior repeats within 24h -> strict UNFAIR_REPEAT_FARMING cap (0 pts)
        val farmingBlocked = LeaderboardEngine.evaluateQuizAttempt(
            gradeCode = "G06_PRE",
            branchCode = "SCIENTIFIC",
            subjectCode = "CHEMISTRY",
            questionIds = qIds,
            correctCount = 5,
            totalQuestions = 5,
            skippedCount = 0,
            durationSeconds = 95,
            difficultyTier = DifficultyTier.MEDIUM,
            streakDays = 4,
            priorResults = listOf(firstAttempt, firstAttempt.copy(id = 2L, idempotencyKey = "k-3", scorePercent = 100)),
            nowMillis = now + 5_000L,
            idempotencyKey = "k-4",
        )
        assertEquals("REPEAT_CAPPED", farmingBlocked.verificationStatus)
        assertEquals(0, farmingBlocked.awardedPoints)
        assertTrue("UNFAIR_REPEAT_FARMING" in farmingBlocked.anomalyFlags)
    }

    @Test
    fun `scoped leaderboards separate grades and branches strictly while general Iraq applies weighted standard`() {
        val acc = sampleAccount(
            gradeCode = "G06_PRE",
            stageCode = "PREPARATORY",
            branchCode = "SCIENTIFIC",
            governorateAr = "بغداد",
            totalPoints = 1200,
        )

        val gradeBoard = LeaderboardEngine.buildScopedLeaderboard(LeaderboardScope.GRADE, acc, emptyList())
        assertFalse(gradeBoard.isCrossGradeWeighted)
        assertTrue(gradeBoard.entries.all { it.gradeCode == "G06_PRE" })
        assertNotNull(gradeBoard.currentUserEntry)

        val branchBoard = LeaderboardEngine.buildScopedLeaderboard(LeaderboardScope.BRANCH, acc, emptyList())
        assertTrue(branchBoard.entries.all { it.gradeCode == "G06_PRE" && it.branchCode == "SCIENTIFIC" })

        val stageBoard = LeaderboardEngine.buildScopedLeaderboard(LeaderboardScope.STAGE, acc, emptyList())
        assertTrue(stageBoard.entries.all { it.stageCode == "PREPARATORY" })

        val govBoard = LeaderboardEngine.buildScopedLeaderboard(LeaderboardScope.GOVERNORATE, acc, emptyList())
        assertTrue(govBoard.entries.all { it.governorateAr == "بغداد" })

        val subjectBoard = LeaderboardEngine.buildScopedLeaderboard(
            scope = LeaderboardScope.SUBJECT,
            account = acc,
            results = emptyList(),
            subjectCodeFilter = "PHYSICS",
        )
        assertTrue(subjectBoard.entries.filterNot { it.isCurrentUser }.all { it.subjectCode == "PHYSICS" && it.gradeCode == "G06_PRE" })

        val iraqBoard = LeaderboardEngine.buildScopedLeaderboard(LeaderboardScope.IRAQ, acc, emptyList())
        assertTrue(iraqBoard.isCrossGradeWeighted)
        // Multiple stages/grades appear only on general Iraq board with explicit weighted fairness
        assertTrue(iraqBoard.entries.map { it.gradeCode }.toSet().size > 1)
    }

    @Test
    fun `public alias masks phone numbers and emails while preserving safe custom nicknames`() {
        val safeCustom = LeaderboardEngine.sanitizePublicAlias(
            fullNameAr = "أحمد كريم",
            displayAliasAr = "نجم بغداد",
            hideRealName = true,
            seed = "seed1",
        )
        assertEquals("نجم بغداد (أنت)", safeCustom)

        val phoneAttempt = LeaderboardEngine.sanitizePublicAlias(
            fullNameAr = "أحمد كريم",
            displayAliasAr = "07701234567",
            hideRealName = true,
            seed = "seed2",
        )
        assertFalse(phoneAttempt.contains("07701234567"))
        assertNotEquals("07701234567 (أنت)", phoneAttempt)

        val emailAttempt = LeaderboardEngine.sanitizePublicAlias(
            fullNameAr = "أحمد كريم",
            displayAliasAr = "student@mail.com",
            hideRealName = true,
            seed = "seed3",
        )
        assertFalse(emailAttempt.contains("@"))
    }

    @Test
    fun `competitions inter-governorate and inter-grade standings cover all 5 modes`() {
        val acc = sampleAccount()
        val comps = LeaderboardEngine.buildCompetitions(acc, emptyList(), setOf("COMP_WEEKLY_MARATHON"))
        val categories = comps.map { it.category }.toSet()
        assertEquals(
            setOf(
                CompetitionCategory.DAILY,
                CompetitionCategory.WEEKLY,
                CompetitionCategory.MONTHLY,
                CompetitionCategory.INTER_GOVERNORATE,
                CompetitionCategory.INTER_GRADE,
            ),
            categories,
        )
        assertTrue(comps.first { it.code == "COMP_WEEKLY_MARATHON" }.joined)

        val govStandings = LeaderboardEngine.buildInterGovernorateStandings(acc)
        assertTrue(govStandings.isNotEmpty())
        assertEquals(1, govStandings.first().rank)

        val gradeStandings = LeaderboardEngine.buildInterGradeStandings(acc) { it }
        assertTrue(gradeStandings.isNotEmpty())
        assertEquals(1, gradeStandings.first().rank)
    }
}
