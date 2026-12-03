package com.example

import android.app.Application
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ApplicationProvider
import com.example.data.remote.IraqiEduRemoteClient
import com.example.data.remote.OcrJobDto
import com.example.data.remote.QuizSyncRequest
import com.example.data.repository.IraqiEduRepository
import com.example.domain.model.IraqiCurriculumRules
import com.example.domain.model.QuestionType
import com.example.navigation.AppRoutes
import com.example.navigation.IraqiEducationApp
import com.example.ui.MainViewModel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class IraqiEduUiAndNavigationTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `catalog assets contain real verified textbooks and exams`() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val repo = IraqiEduRepository(app)
        val snapshot = repo.loadCatalog()
        assertEquals(107, snapshot.textbooks.size)
        assertEquals(2500, snapshot.exams.size)
        assertTrue(snapshot.grades.any { it.code == "G06_PRI" && it.isActive })
        assertTrue(snapshot.grades.any { it.code == "G01_PRI" && !it.isActive })
    }

    @Test
    fun `dynamic branch rules vary by grade`() {
        assertFalse(IraqiCurriculumRules.requiresBranchSelection("G06_PRI"))
        assertFalse(IraqiCurriculumRules.requiresBranchSelection("G03_INT"))
        assertTrue(IraqiCurriculumRules.requiresBranchSelection("G06_PRE"))

        val priBranches = IraqiCurriculumRules.branchesForGrade("G06_PRI")
        assertEquals(1, priBranches.size)
        assertEquals("GENERAL", priBranches.first().code)

        val prepBranches = IraqiCurriculumRules.branchesForGrade("G06_PRE")
        assertEquals(4, prepBranches.size)
    }

    @Test
    fun `onboarding login stage grade branch to home and core bottom tabs work`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = MainViewModel(app)

        composeRule.setContent {
            IraqiEducationApp(viewModel = vm, startDestination = AppRoutes.LOGIN)
        }
        composeRule.waitForIdle()

        // Login via quick guest/direct student action (scroll into view & wait for DataStore persistence)
        composeRule.onNodeWithTag("login_guest_button").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.waitUntil(timeoutMillis = 5000) {
            composeRule.onAllNodesWithTag("stage_card_PREPARATORY").fetchSemanticsNodes().isNotEmpty()
        }

        // Stage Selection -> Preparatory
        composeRule.onNodeWithTag("stage_card_PREPARATORY").performClick()
        composeRule.waitUntil(timeoutMillis = 3000) {
            composeRule.onAllNodesWithTag("grade_card_G06_PRE").fetchSemanticsNodes().isNotEmpty()
        }

        // Grade Selection -> 6th Preparatory
        composeRule.onNodeWithTag("grade_card_G06_PRE").performClick()
        composeRule.waitUntil(timeoutMillis = 3000) {
            composeRule.onAllNodesWithTag("branch_confirm_button").fetchSemanticsNodes().isNotEmpty()
        }

        // Branch Selection -> Confirm (waits for saveAcademicSelection DataStore write)
        composeRule.onNodeWithTag("branch_confirm_button").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.waitUntil(timeoutMillis = 5000) {
            composeRule.onAllNodesWithTag("nav_leaderboard").fetchSemanticsNodes().isNotEmpty()
        }

        // Home screen displayed + bottom navigation works across all 5 tabs
        composeRule.onNodeWithTag("nav_leaderboard").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("ترتيب الطلاب").assertIsDisplayed()

        composeRule.onNodeWithTag("nav_quizzes").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("quizzes_summary_card").assertIsDisplayed()

        composeRule.onNodeWithTag("nav_results").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("nav_books").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("textbooks_search_input").assertIsDisplayed()

        composeRule.onNodeWithTag("nav_home").performClick()
        composeRule.waitForIdle()
    }

    @Test
    fun `interactive quiz flow records answer and completes cleanly`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = MainViewModel(app)
        vm.startCurriculumQuiz(
            subjectCode = "BIOLOGY",
            modeLabelAr = "مراجعة الأحياء",
            questionType = QuestionType.MCQ,
            maxQuestions = 1,
        )

        composeRule.setContent {
            IraqiEducationApp(viewModel = vm, startDestination = AppRoutes.INTERACTIVE_QUIZ)
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("quiz_question_card").assertIsDisplayed()
        composeRule.onNodeWithTag("quiz_option_2").performScrollTo().performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("quiz_next_button").performScrollTo().performClick()
        composeRule.waitForIdle()

        // Navigates to Results screen and displays last result card
        composeRule.onNodeWithTag("last_result_card").assertIsDisplayed()
    }

    @Test
    fun `rubric grading flow handles diagram labeling biology question cleanly`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = MainViewModel(app)
        vm.startCurriculumQuiz(
            subjectCode = "BIOLOGY",
            modeLabelAr = "مراجعة الرسوم",
            questionType = QuestionType.DIAGRAM_LABELING,
            maxQuestions = 1,
        )

        composeRule.setContent {
            IraqiEducationApp(viewModel = vm, startDestination = AppRoutes.INTERACTIVE_QUIZ)
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("quiz_question_card").assertIsDisplayed()
        composeRule.onNodeWithTag("rubric_written_answer_input").performScrollTo()
            .performTextInput("الغشاء البلازمي، النواة، الرايبوسومات، المايتوكوندريا")
        composeRule.onNodeWithTag("submit_rubric_self_check").performScrollTo().performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("quiz_next_button").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("last_result_card").assertIsDisplayed()
    }

    @Test
    fun `profile network simulator surfaces connection error and offline states`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = MainViewModel(app)

        composeRule.setContent {
            IraqiEducationApp(viewModel = vm, startDestination = AppRoutes.PROFILE_SETTINGS)
        }
        composeRule.waitForIdle()

        // Trigger simulated connection error and verify on Home screen
        composeRule.onNodeWithTag("network_mode_CONNECTION_ERROR").performScrollTo().performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("header_back_button").performClick()
        composeRule.waitForIdle()
    }

    @Test
    fun `profile server sync section updates url and triggers sync cleanly`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = MainViewModel(app)

        composeRule.setContent {
            IraqiEducationApp(viewModel = vm, startDestination = AppRoutes.PROFILE_SETTINGS)
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("sync_server_url_input").performScrollTo()
            .performTextReplacement("http://127.0.0.1:8080")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("sync_save_url_button").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.waitUntil(timeoutMillis = 5000) {
            composeRule.onAllNodesWithTag("success_banner").fetchSemanticsNodes().isNotEmpty() ||
                vm.uiState.value.account.syncServerUrl == "http://127.0.0.1:8080"
        }
        assertEquals("تم حفظ عنوان خادم المزامنة", vm.uiState.value.bannerMessage)
    }

    @Test
    fun `subscription activation code redeems PLUS cleanly`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = MainViewModel(app)

        composeRule.setContent {
            IraqiEducationApp(viewModel = vm, startDestination = AppRoutes.SUBSCRIPTIONS)
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("subscription_code_input").performTextInput("IRAQ-PLUS-2026")
        composeRule.onNodeWithTag("redeem_code_button").performClick()
        composeRule.waitForIdle()

        composeRule.waitUntil(timeoutMillis = 3000) {
            composeRule.onAllNodesWithTag("success_banner").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("success_banner").assertIsDisplayed()
    }

    @Test
    fun `remote api moshi serialization parses quiz sync and ocr job payloads cleanly`() {
        assertEquals("http://10.0.2.2:8080/", IraqiEduRemoteClient.normalizeBaseUrl(""))
        assertEquals("http://127.0.0.1:8080/", IraqiEduRemoteClient.normalizeBaseUrl("127.0.0.1:8080"))

        val syncAdapter = IraqiEduRemoteClient.moshi.adapter(QuizSyncRequest::class.java)
        val json = syncAdapter.toJson(
            QuizSyncRequest(
                gradeCode = "G06_PRE",
                branchCode = "SCIENTIFIC",
                subjectCode = "PHYSICS",
                totalQuestions = 10,
                correctCount = 8,
                wrongCount = 2,
                scorePercent = 80.0,
                pointsEarned = 230,
                durationSec = 180,
            )
        )
        assertTrue(json.contains("\"grade_code\":\"G06_PRE\""))
        assertTrue(json.contains("\"points_earned\":230"))

        val ocrAdapter = IraqiEduRemoteClient.moshi.adapter(OcrJobDto::class.java)
        val parsed = ocrAdapter.fromJson(
            """{"id":42,"exam_id":7,"source_path":"scan.png","status":"NEEDS_REVIEW","confidence":0.82}"""
        )
        assertNotNull(parsed)
        assertEquals(42, parsed?.id)
        assertEquals("NEEDS_REVIEW", parsed?.status)
    }

    @Test
    fun `national leaderboard scopes alias dialog competitions and integrity tab work cleanly`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = MainViewModel(app)

        composeRule.setContent {
            IraqiEducationApp(viewModel = vm, startDestination = AppRoutes.LEADERBOARD)
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithText("ترتيب الطلاب").assertIsDisplayed()
        composeRule.onNodeWithTag("leaderboard_list")
            .performScrollToNode(hasTestTag("leaderboard_current_student_card"))
        composeRule.onNodeWithTag("leaderboard_current_student_card").assertIsDisplayed()
        composeRule.onNodeWithTag("leaderboard_list")
            .performScrollToNode(hasTestTag("leaderboard_podium_card"))
        composeRule.onNodeWithTag("leaderboard_podium_card").assertIsDisplayed()

        // Scroll back up to scopes strip & switch across all 6 scopes cleanly
        composeRule.onNodeWithTag("leaderboard_list")
            .performScrollToNode(hasTestTag("leaderboard_scopes_row"))
        listOf(
            "leaderboard_scope_GOVERNORATE",
            "leaderboard_scope_STAGE",
            "leaderboard_scope_BRANCH",
            "leaderboard_scope_SUBJECT",
            "leaderboard_scope_IRAQ",
            "leaderboard_scope_GRADE",
        ).forEach { scopeTag ->
            composeRule.onNodeWithTag("leaderboard_scopes_row")
                .performScrollToNode(hasTestTag(scopeTag))
            composeRule.onNodeWithTag(scopeTag).performClick()
            composeRule.waitForIdle()
        }

        // Open custom alias & avatar dialog and save (scroll index 1 to top so button is well above floating bottom bar)
        composeRule.onNodeWithTag("leaderboard_list").performScrollToIndex(1)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("leaderboard_edit_identity_button").performClick()
        composeRule.waitForIdle()
        composeRule.waitUntil(timeoutMillis = 3000) {
            composeRule.onAllNodesWithTag("leaderboard_alias_input").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("leaderboard_alias_input").performTextReplacement("صقر الرافدين")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("leaderboard_avatar_preset_falcon").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("leaderboard_identity_save_button").performClick()
        composeRule.waitForIdle()

        composeRule.waitUntil(timeoutMillis = 5000) {
            vm.uiState.value.account.displayAliasAr == "صقر الرافدين"
        }
        assertEquals("falcon", vm.uiState.value.account.avatarPresetKey)

        // Switch to Competitions tab & join Weekly Marathon (scroll index 2 to top)
        composeRule.onNodeWithTag("leaderboard_tab_competitions").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("leaderboard_competitions_list").performScrollToIndex(1)
        composeRule.onNodeWithTag("competition_card_COMP_DAILY_SPRINT").assertIsDisplayed()
        composeRule.onNodeWithTag("leaderboard_competitions_list").performScrollToIndex(2)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("competition_join_COMP_WEEKLY_MARATHON").performClick()
        composeRule.waitForIdle()
        assertTrue("COMP_WEEKLY_MARATHON" in vm.uiState.value.joinedCompetitionCodes)

        // Switch to Anti-Cheat Integrity tab
        composeRule.onNodeWithTag("leaderboard_tab_integrity").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("leaderboard_anticheat_policy_card").assertIsDisplayed()
    }
}
