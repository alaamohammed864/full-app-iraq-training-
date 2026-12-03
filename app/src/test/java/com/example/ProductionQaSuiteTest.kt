package com.example

import android.app.Application
import android.content.pm.PackageManager
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.IraqiEduDatabase
import com.example.data.local.QuizResultEntity
import com.example.data.repository.IraqiCatalogSnapshot
import com.example.data.repository.IraqiEduRepository
import com.example.domain.engine.LeaderboardEngine
import com.example.domain.engine.StudentProgressEngine
import com.example.domain.model.DifficultyTier
import com.example.domain.model.NetworkMode
import com.example.domain.model.QuestionType
import com.example.navigation.AppRoutes
import com.example.navigation.IraqiEducationApp
import com.example.ui.MainViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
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
import org.robolectric.shadows.ShadowLooper
import java.util.concurrent.TimeUnit
import kotlin.system.measureTimeMillis

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ProductionQaSuiteTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun waitUntilMainLooper(
        timeoutMillis: Long = 10000L,
        debugMessage: () -> String = { "" },
        condition: () -> Boolean,
    ) {
        val deadline = System.currentTimeMillis() + timeoutMillis
        while (System.currentTimeMillis() < deadline) {
            ShadowLooper.idleMainLooper(50, TimeUnit.MILLISECONDS)
            if (condition()) return
            Thread.sleep(15)
        }
        ShadowLooper.idleMainLooper(50, TimeUnit.MILLISECONDS)
        assertTrue("Condition timed out after ${timeoutMillis}ms: ${debugMessage()}", condition())
    }

    @Test
    fun `qa performance catalog load latency and memory footprint stay within mobile budget`() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val repo = IraqiEduRepository(app)

        System.gc()
        val rt = Runtime.getRuntime()
        val memBefore = rt.totalMemory() - rt.freeMemory()

        lateinit var snapshot: IraqiCatalogSnapshot
        val loadMs = measureTimeMillis {
            snapshot = repo.loadCatalog()
        }

        val memAfter = rt.totalMemory() - rt.freeMemory()
        val deltaMb = ((memAfter - memBefore).coerceAtLeast(0L)) / (1024.0 * 1024.0)

        assertEquals(107, snapshot.textbooks.size)
        assertEquals(2500, snapshot.exams.size)
        assertTrue("Catalog cold parse took ${loadMs}ms", loadMs < 5000L)
        assertTrue("Catalog memory delta took ${deltaMb}MB", deltaMb < 64.0)

        assertTrue(snapshot.textbooks.all { it.pdfUrl.isNullOrBlank() || it.pdfUrl.startsWith("http") })
        assertTrue(snapshot.exams.all { it.paperUrl.isNullOrBlank() || it.paperUrl.startsWith("http") })
    }

    @Test
    fun `qa registration login otp favorites notifications chats and session recovery work end-to-end`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val db = IraqiEduDatabase.getInstance(app)
        val repo = IraqiEduRepository(app)

        runBlocking(Dispatchers.IO) {
            // 1. Phone registration + OTP generation + PBKDF2 password verification
            val canonicalPhone = StudentProgressEngine.normalizeAndValidateIraqiPhone("07718889900")!!
            val otpCode = StudentProgressEngine.generateOtpCode()
            assertEquals(6, otpCode.length)
            assertTrue(otpCode.all { it.isDigit() })

            repo.registerStudentWithPhone(
                fullNameAr = "زينب محمد جاسم",
                phoneCanonical = canonicalPhone,
                governorateAr = "بغداد",
                password = "StudentPass@2026",
            )
            val record = repo.findStudentByPhone(canonicalPhone)
            assertNotNull(record)
            assertFalse(StudentProgressEngine.verifyPassword("WrongPassword", record!!.passwordSalt, record.passwordHash))
            assertTrue(StudentProgressEngine.verifyPassword("StudentPass@2026", record.passwordSalt, record.passwordHash))

            // 2. Favorites CRUD & toggle removal
            repo.toggleFavorite(
                itemId = "BOOK_QA_1",
                itemType = "TEXTBOOK",
                titleAr = "الفيزياء للسادس العلمي",
                subtitleAr = "العلمي",
                gradeCode = "G06_PRE",
                subjectCode = "PHYSICS",
                currentlyFavorite = false,
            )
            assertTrue(db.favoriteDao().observeAll().first().any { it.itemId == "BOOK_QA_1" })
            repo.toggleFavorite(
                itemId = "BOOK_QA_1",
                itemType = "TEXTBOOK",
                titleAr = "الفيزياء للسادس العلمي",
                subtitleAr = "العلمي",
                gradeCode = "G06_PRE",
                subjectCode = "PHYSICS",
                currentlyFavorite = true,
            )
            assertFalse(db.favoriteDao().observeAll().first().any { it.itemId == "BOOK_QA_1" })

            // 3. Notifications mark-read & Chats persistence
            repo.ensureSeededLocalData()
            val notifs = db.notificationDao().observeAll().first()
            assertTrue(notifs.isNotEmpty())
            repo.markNotificationRead(notifs.first().id)
            assertTrue(db.notificationDao().observeAll().first().first { it.id == notifs.first().id }.isRead)

            repo.sendChatMessage(
                threadId = "curriculum_guide",
                studentName = "زينب محمد",
                message = "سؤال حول حل مسائل الفصل الأول في الفيزياء",
            )
            assertTrue(db.chatDao().observeAll().first().any { it.messageAr.contains("الفصل الأول") && it.isFromStudent })
        }

        // 4. Quiz Session recovery after simulated process death (new ViewModel instance)
        val vm1 = MainViewModel(app)
        waitUntilMainLooper(
            timeoutMillis = 15000L,
            debugMessage = { "vm1.catalogState=${vm1.uiState.value.catalogState}" },
        ) {
            vm1.uiState.value.catalogState is com.example.domain.model.AsyncUiState.Success
        }
        vm1.startCurriculumQuiz("ISLAMIC", "اختبار التربية الإسلامية", QuestionType.MCQ, maxQuestions = 2)
        waitUntilMainLooper(
            timeoutMillis = 15000L,
            debugMessage = { "vm1.activeQuiz=${vm1.uiState.value.activeQuiz}, catalog=${vm1.uiState.value.catalogState}" },
        ) {
            vm1.uiState.value.activeQuiz != null
        }
        assertNotNull(vm1.uiState.value.activeQuiz)
        vm1.selectQuizOption(1)
        waitUntilMainLooper(15000L) {
            runBlocking(Dispatchers.IO) { db.activeQuizSessionDao().getCurrentSession() != null }
        }
        val activeSession = runBlocking(Dispatchers.IO) { db.activeQuizSessionDao().getCurrentSession() }
        assertNotNull("Active session must persist in Room", activeSession)

        val vm2 = MainViewModel(app)
        var callbackFired = false
        waitUntilMainLooper(
            timeoutMillis = 15000L,
            debugMessage = {
                "vm2.catalog=${vm2.uiState.value.catalogState}, vm2.interrupted=${vm2.uiState.value.interruptedSession}, dbSession=${runBlocking(Dispatchers.IO) { db.activeQuizSessionDao().getCurrentSession() }}"
            },
        ) {
            vm2.uiState.value.interruptedSession != null
        }
        vm2.resumeInterruptedQuiz { callbackFired = true }
        waitUntilMainLooper(15000L) {
            callbackFired && vm2.uiState.value.activeQuiz != null
        }
        assertTrue("Resumed interrupted quiz callback should succeed", callbackFired)
        assertNotNull("Restored quiz after restart must not be null", vm2.uiState.value.activeQuiz)
        assertEquals(vm1.uiState.value.activeQuiz!!.questions.size, vm2.uiState.value.activeQuiz!!.questions.size)

        // 5. Quiz anti-cheat evaluation + Room persistence + Offline Mode resilience
        runBlocking(Dispatchers.IO) {
            val eval = LeaderboardEngine.evaluateQuizAttempt(
                gradeCode = "G06_PRE",
                branchCode = "SCIENTIFIC",
                subjectCode = "PHYSICS",
                questionIds = listOf("Q1", "Q2", "Q3", "Q4", "Q5"),
                correctCount = 4,
                totalQuestions = 5,
                skippedCount = 0,
                durationSeconds = 95,
                difficultyTier = DifficultyTier.MEDIUM,
                streakDays = 3,
                priorResults = emptyList(),
            )
            assertEquals("VERIFIED", eval.verificationStatus)
            repo.saveQuizResult(
                titleAr = "اختبار ضمان الجودة",
                gradeCode = "G06_PRE",
                branchCode = "SCIENTIFIC",
                subjectCode = "PHYSICS",
                subjectAr = "الفيزياء",
                totalQuestions = 5,
                correctCount = 4,
                durationSeconds = 95,
                evaluation = eval,
            )
            val savedResults: List<QuizResultEntity> = db.quizResultDao().observeAll().first()
            assertTrue(savedResults.any { it.titleAr == "اختبار ضمان الجودة" })
        }

        vm2.setNetworkMode(NetworkMode.OFFLINE)
        waitUntilMainLooper(3000L) {
            vm2.uiState.value.account.networkMode == NetworkMode.OFFLINE
        }
        assertEquals(NetworkMode.OFFLINE, vm2.uiState.value.account.networkMode)
        vm2.setNetworkMode(NetworkMode.AUTO)
        waitUntilMainLooper(3000L) {
            vm2.uiState.value.account.networkMode == NetworkMode.AUTO
        }
        assertEquals(NetworkMode.AUTO, vm2.uiState.value.account.networkMode)
    }

    @Test
    fun `qa security google play compliance permissions metadata and privacy policy dialog`() {
        val app = ApplicationProvider.getApplicationContext<Application>()

        // 1. Play Policy: Title <= 30 chars, no emojis, no buzzwords
        val appName = app.getString(R.string.app_name)
        assertTrue("App title exceeds 30 chars: $appName", appName.length <= 30)
        assertFalse(appName.contains("مجاني", ignoreCase = true))
        assertFalse(appName.contains("Free", ignoreCase = true))

        // 2. Play Policy: Minimal least-privilege permissions only
        val pkgInfo = app.packageManager.getPackageInfo(app.packageName, PackageManager.GET_PERMISSIONS)
        val perms = pkgInfo.requestedPermissions?.toSet() ?: emptySet()
        val prohibitedPerms = setOf(
            "android.permission.READ_EXTERNAL_STORAGE",
            "android.permission.WRITE_EXTERNAL_STORAGE",
            "android.permission.READ_MEDIA_IMAGES",
            "android.permission.READ_MEDIA_VIDEO",
            "android.permission.ACCESS_FINE_LOCATION",
            "android.permission.ACCESS_BACKGROUND_LOCATION",
            "android.permission.SYSTEM_ALERT_WINDOW",
            "android.permission.REQUEST_INSTALL_PACKAGES",
        )
        assertTrue("Prohibited permissions found: ${perms.intersect(prohibitedPerms)}", perms.intersect(prohibitedPerms).isEmpty())
        assertTrue("android.permission.INTERNET" in perms)

        // 3. In-app Privacy Policy modal opens and closes cleanly from ProfileSettingsScreen
        val vm = MainViewModel(app)
        composeRule.setContent {
            IraqiEducationApp(viewModel = vm, startDestination = AppRoutes.PROFILE_SETTINGS)
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("open_privacy_policy_button").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.waitUntil(timeoutMillis = 3000) {
            composeRule.onAllNodesWithTag("privacy_policy_close_button").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("privacy_policy_close_button").assertIsDisplayed().performClick()
        composeRule.waitForIdle()

        // 4. About Developer & Copyright modal opens cleanly from ProfileSettingsScreen
        composeRule.onNodeWithTag("open_about_developer_button").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.waitUntil(timeoutMillis = 3000) {
            composeRule.onAllNodesWithTag("about_developer_close_button").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("about_developer_close_button").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
    }
}
