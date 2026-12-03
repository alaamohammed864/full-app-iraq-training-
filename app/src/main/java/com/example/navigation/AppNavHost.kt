package com.example.navigation

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.core.designsystem.BottomNavTab
import com.example.core.designsystem.FloatingPillBottomBar
import com.example.core.designsystem.SuccessBanner
import com.example.domain.model.AiTutorMode
import com.example.domain.model.ExamMode
import com.example.domain.model.QuizFilterCriteria
import com.example.ui.MainViewModel
import com.example.ui.screens.AchievementsAndProgressScreen
import com.example.ui.screens.AiTutorScreen
import com.example.ui.screens.AnalyticsScreen
import com.example.ui.screens.BranchSelectionScreen
import com.example.ui.screens.ChatsScreen
import com.example.ui.screens.FavoritesScreen
import com.example.ui.screens.GradeSelectionScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.InteractiveQuizScreen
import com.example.ui.screens.LeaderboardScreen
import com.example.ui.screens.LoginScreen
import com.example.ui.screens.MinisterialQuestionsScreen
import com.example.ui.screens.NotificationsScreen
import com.example.ui.screens.ProfileSettingsScreen
import com.example.ui.screens.QuizzesScreen
import com.example.ui.screens.RegisterScreen
import com.example.ui.screens.ResultsScreen
import com.example.ui.screens.SplashScreen
import com.example.ui.screens.StageSelectionScreen
import com.example.ui.screens.SubjectsScreen
import com.example.ui.screens.SubscriptionsScreen
import com.example.ui.screens.TextbooksScreen
import com.example.ui.theme.IraqiEducationTheme
import kotlinx.coroutines.delay

object AppRoutes {
    const val SPLASH = "splash"
    const val LOGIN = "login"
    const val REGISTER = "register"
    const val STAGE_SELECTION = "stage_selection"
    const val GRADE_SELECTION = "grade_selection/{stageCode}"
    const val BRANCH_SELECTION = "branch_selection/{stageCode}/{gradeCode}"
    const val HOME = "home"
    const val SUBJECTS = "subjects"
    const val TEXTBOOKS = "textbooks/{subjectCode}"
    const val MINISTERIAL = "ministerial/{subjectCode}"
    const val QUIZZES = "quizzes"
    const val INTERACTIVE_QUIZ = "interactive_quiz"
    const val RESULTS = "results"
    const val ANALYTICS = "analytics"
    const val LEADERBOARD = "leaderboard"
    const val FAVORITES = "favorites"
    const val SUBSCRIPTIONS = "subscriptions"
    const val NOTIFICATIONS = "notifications"
    const val CHATS = "chats"
    const val PROFILE_SETTINGS = "profile_settings"
    const val ACHIEVEMENTS = "achievements"
    const val AI_TUTOR = "ai_tutor/{subjectCode}"

    fun gradeSelection(stageCode: String) = "grade_selection/$stageCode"
    fun branchSelection(stageCode: String, gradeCode: String) = "branch_selection/$stageCode/$gradeCode"
    fun textbooks(subjectCode: String = "ALL") = "textbooks/$subjectCode"
    fun ministerial(subjectCode: String = "ALL") = "ministerial/$subjectCode"
    fun aiTutor(subjectCode: String = "ALL") = "ai_tutor/$subjectCode"
}

@Composable
fun IraqiEducationApp(
    viewModel: MainViewModel,
    startDestination: String = AppRoutes.SPLASH,
    navController: NavHostController = rememberNavController(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: startDestination

    val showBottomBar = currentRoute in setOf(
        AppRoutes.HOME,
        AppRoutes.LEADERBOARD,
        AppRoutes.QUIZZES,
        AppRoutes.RESULTS,
        AppRoutes.TEXTBOOKS,
    )

    LaunchedEffect(uiState.bannerMessage) {
        if (!uiState.bannerMessage.isNullOrBlank()) {
            delay(2800)
            viewModel.clearBanner()
        }
    }

    IraqiEducationTheme(darkTheme = uiState.account.darkMode) {
        val navHostModifier = when {
            currentRoute == AppRoutes.SPLASH -> Modifier.fillMaxSize()
            showBottomBar -> Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).imePadding()
            else -> Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).navigationBarsPadding().imePadding()
        }
        Box(modifier = Modifier.fillMaxSize()) {
            NavHost(
                navController = navController,
                startDestination = startDestination,
                modifier = navHostModifier,
            ) {
                composable(AppRoutes.SPLASH) {
                    SplashScreen(
                        uiState = uiState,
                        onContinueToLogin = {
                            navController.navigate(AppRoutes.LOGIN) {
                                popUpTo(AppRoutes.SPLASH) { inclusive = true }
                            }
                        },
                        onContinueToHome = {
                            navController.navigate(AppRoutes.HOME) {
                                popUpTo(AppRoutes.SPLASH) { inclusive = true }
                            }
                        },
                    )
                }

                composable(AppRoutes.LOGIN) {
                    LoginScreen(
                        uiState = uiState,
                        viewModel = viewModel,
                        onLoginSuccess = {
                            val target = if (uiState.account.hasCompletedOnboarding) {
                                AppRoutes.HOME
                            } else {
                                AppRoutes.STAGE_SELECTION
                            }
                            navController.navigate(target) {
                                popUpTo(AppRoutes.LOGIN) { inclusive = true }
                            }
                        },
                        onNeedsOnboarding = {
                            navController.navigate(AppRoutes.STAGE_SELECTION) {
                                popUpTo(AppRoutes.LOGIN) { inclusive = true }
                            }
                        },
                        onNavigateToRegister = {
                            navController.navigate(AppRoutes.REGISTER)
                        },
                    )
                }

                composable(AppRoutes.REGISTER) {
                    RegisterScreen(
                        uiState = uiState,
                        viewModel = viewModel,
                        onBack = { navController.popBackStack() },
                        onRegisterSuccess = {
                            navController.navigate(AppRoutes.STAGE_SELECTION) {
                                popUpTo(AppRoutes.LOGIN) { inclusive = true }
                            }
                        },
                    )
                }

                composable(AppRoutes.STAGE_SELECTION) {
                    StageSelectionScreen(
                        uiState = uiState,
                        onSelectStage = { stageCode ->
                            navController.navigate(AppRoutes.gradeSelection(stageCode))
                        },
                        onBack = if (navController.previousBackStackEntry != null) {
                            { navController.popBackStack() }
                        } else null,
                    )
                }

                composable(
                    route = AppRoutes.GRADE_SELECTION,
                    arguments = listOf(navArgument("stageCode") { type = NavType.StringType }),
                ) { entry ->
                    val stageCode = entry.arguments?.getString("stageCode") ?: "PREPARATORY"
                    GradeSelectionScreen(
                        stageCode = stageCode,
                        uiState = uiState,
                        viewModel = viewModel,
                        onBack = { navController.popBackStack() },
                        onSelectBranchNeeded = { gradeCode ->
                            navController.navigate(AppRoutes.branchSelection(stageCode, gradeCode))
                        },
                        onCompletedToHome = {
                            navController.navigate(AppRoutes.HOME) {
                                popUpTo(0) { inclusive = true }
                            }
                        },
                    )
                }

                composable(
                    route = AppRoutes.BRANCH_SELECTION,
                    arguments = listOf(
                        navArgument("stageCode") { type = NavType.StringType },
                        navArgument("gradeCode") { type = NavType.StringType },
                    ),
                ) { entry ->
                    val stageCode = entry.arguments?.getString("stageCode") ?: "PREPARATORY"
                    val gradeCode = entry.arguments?.getString("gradeCode") ?: "G06_PRE"
                    BranchSelectionScreen(
                        stageCode = stageCode,
                        gradeCode = gradeCode,
                        viewModel = viewModel,
                        onBack = { navController.popBackStack() },
                        onCompletedToHome = {
                            navController.navigate(AppRoutes.HOME) {
                                popUpTo(0) { inclusive = true }
                            }
                        },
                    )
                }

                composable(AppRoutes.HOME) {
                    HomeScreen(
                        uiState = uiState,
                        viewModel = viewModel,
                        onOpenNotifications = { navController.navigate(AppRoutes.NOTIFICATIONS) },
                        onOpenProfile = { navController.navigate(AppRoutes.PROFILE_SETTINGS) },
                        onOpenSubjects = { navController.navigate(AppRoutes.SUBJECTS) },
                        onOpenTextbooks = { navController.navigate(AppRoutes.textbooks("ALL")) },
                        onOpenMinisterial = { subj -> navController.navigate(AppRoutes.ministerial(subj)) },
                        onOpenQuizzes = { navController.navigate(AppRoutes.QUIZZES) },
                        onOpenAnalytics = { navController.navigate(AppRoutes.ANALYTICS) },
                        onOpenLeaderboard = { navController.navigate(AppRoutes.LEADERBOARD) },
                        onOpenFavorites = { navController.navigate(AppRoutes.FAVORITES) },
                        onOpenSubscriptions = { navController.navigate(AppRoutes.SUBSCRIPTIONS) },
                        onOpenChats = { navController.navigate(AppRoutes.CHATS) },
                        onStartSubjectQuiz = { subj ->
                            viewModel.startCurriculumQuiz(subjectCode = subj)
                            navController.navigate(AppRoutes.INTERACTIVE_QUIZ)
                        },
                        onOpenAiTutor = { subj ->
                            viewModel.prepareAiTutor(subj, AiTutorMode.TEXTBOOK_QA, "")
                            navController.navigate(AppRoutes.aiTutor(subj))
                        },
                        onResumeInterruptedQuiz = {
                            viewModel.resumeInterruptedQuiz {
                                navController.navigate(AppRoutes.INTERACTIVE_QUIZ)
                            }
                        },
                        onOpenAchievements = { navController.navigate(AppRoutes.ACHIEVEMENTS) },
                    )
                }

                composable(AppRoutes.SUBJECTS) {
                    SubjectsScreen(
                        uiState = uiState,
                        viewModel = viewModel,
                        onBack = { navController.popBackStack() },
                        onOpenMinisterialForSubject = { subj ->
                            navController.navigate(AppRoutes.ministerial(subj))
                        },
                        onOpenTextbooksForSubject = { subj ->
                            navController.navigate(AppRoutes.textbooks(subj))
                        },
                    )
                }

                composable(
                    route = AppRoutes.TEXTBOOKS,
                    arguments = listOf(navArgument("subjectCode") { type = NavType.StringType }),
                ) { entry ->
                    val subjCode = entry.arguments?.getString("subjectCode") ?: "ALL"
                    TextbooksScreen(
                        initialSubjectFilter = subjCode,
                        uiState = uiState,
                        viewModel = viewModel,
                        onBack = null,
                        onAskAiAboutBook = { bookSubj, bookTitle ->
                            viewModel.prepareAiTutor(
                                subjectCode = bookSubj,
                                mode = AiTutorMode.TEXTBOOK_QA,
                                promptDraft = "اشرح لي أبرز مفاهيم $bookTitle استناداً إلى المنهج المعتمد.",
                            )
                            navController.navigate(AppRoutes.aiTutor(bookSubj))
                        },
                    )
                }

                composable(
                    route = AppRoutes.MINISTERIAL,
                    arguments = listOf(navArgument("subjectCode") { type = NavType.StringType }),
                ) { entry ->
                    val subjCode = entry.arguments?.getString("subjectCode") ?: "ALL"
                    MinisterialQuestionsScreen(
                        initialSubjectCode = subjCode,
                        uiState = uiState,
                        viewModel = viewModel,
                        onBack = { navController.popBackStack() },
                        onStartQuiz = { navController.navigate(AppRoutes.INTERACTIVE_QUIZ) },
                    )
                }

                composable(AppRoutes.QUIZZES) {
                    QuizzesScreen(
                        uiState = uiState,
                        viewModel = viewModel,
                        onStartQuiz = { navController.navigate(AppRoutes.INTERACTIVE_QUIZ) },
                        onOpenResults = { navController.navigate(AppRoutes.RESULTS) },
                    )
                }

                composable(AppRoutes.INTERACTIVE_QUIZ) {
                    InteractiveQuizScreen(
                        uiState = uiState,
                        viewModel = viewModel,
                        onClose = { navController.popBackStack() },
                        onQuizCompleted = {
                            navController.navigate(AppRoutes.RESULTS) {
                                popUpTo(AppRoutes.INTERACTIVE_QUIZ) { inclusive = true }
                            }
                        },
                        onOpenAiTutorForQuestion = { subj, questionText ->
                            viewModel.prepareAiTutor(
                                subjectCode = subj,
                                mode = AiTutorMode.STEP_BY_STEP_SOLUTION,
                                promptDraft = questionText,
                            )
                            navController.navigate(AppRoutes.aiTutor(subj))
                        },
                    )
                }

                composable(AppRoutes.RESULTS) {
                    ResultsScreen(
                        uiState = uiState,
                        onOpenAnalytics = { navController.navigate(AppRoutes.ANALYTICS) },
                        onStartNewQuiz = { navController.navigate(AppRoutes.QUIZZES) },
                        onStartMistakeReview = {
                            viewModel.startFilteredQuiz(QuizFilterCriteria(examMode = ExamMode.MISTAKE_REVIEW))
                            navController.navigate(AppRoutes.INTERACTIVE_QUIZ)
                        },
                        onExplainQuestionWithAi = { subj, qText ->
                            viewModel.prepareAiTutor(
                                subjectCode = subj,
                                mode = AiTutorMode.EXPLAIN_QUESTION,
                                promptDraft = qText,
                            )
                            navController.navigate(AppRoutes.aiTutor(subj))
                        },
                    )
                }

                composable(AppRoutes.ANALYTICS) {
                    AnalyticsScreen(
                        uiState = uiState,
                        viewModel = viewModel,
                        onBack = { navController.popBackStack() },
                        onStartWeakSubjectQuiz = { subj ->
                            viewModel.startCurriculumQuiz(subjectCode = subj, modeLabelAr = "تقوية المادة")
                            navController.navigate(AppRoutes.INTERACTIVE_QUIZ)
                        },
                        onStartMistakeReview = {
                            viewModel.startFilteredQuiz(QuizFilterCriteria(examMode = ExamMode.MISTAKE_REVIEW))
                            navController.navigate(AppRoutes.INTERACTIVE_QUIZ)
                        },
                    )
                }

                composable(AppRoutes.LEADERBOARD) {
                    LeaderboardScreen(
                        uiState = uiState,
                        viewModel = viewModel,
                        onOpenPrivacySettings = { navController.navigate(AppRoutes.PROFILE_SETTINGS) },
                    )
                }

                composable(AppRoutes.FAVORITES) {
                    FavoritesScreen(
                        uiState = uiState,
                        viewModel = viewModel,
                        onBack = { navController.popBackStack() },
                        onOpenBooks = { navController.navigate(AppRoutes.textbooks("ALL")) },
                    )
                }

                composable(AppRoutes.SUBSCRIPTIONS) {
                    SubscriptionsScreen(
                        uiState = uiState,
                        viewModel = viewModel,
                        onBack = { navController.popBackStack() },
                    )
                }

                composable(AppRoutes.NOTIFICATIONS) {
                    NotificationsScreen(
                        uiState = uiState,
                        viewModel = viewModel,
                        onBack = { navController.popBackStack() },
                    )
                }

                composable(AppRoutes.CHATS) {
                    ChatsScreen(
                        uiState = uiState,
                        viewModel = viewModel,
                        onBack = { navController.popBackStack() },
                        onOpenAiTutor = {
                            viewModel.prepareAiTutor("ALL", AiTutorMode.EXPLAIN_QUESTION, "")
                            navController.navigate(AppRoutes.aiTutor("ALL"))
                        },
                    )
                }

                composable(
                    route = AppRoutes.AI_TUTOR,
                    arguments = listOf(navArgument("subjectCode") { type = NavType.StringType }),
                ) { entry ->
                    val subjCode = entry.arguments?.getString("subjectCode") ?: "ALL"
                    AiTutorScreen(
                        initialSubjectCode = subjCode,
                        uiState = uiState,
                        viewModel = viewModel,
                        onBack = { navController.popBackStack() },
                    )
                }

                composable(AppRoutes.PROFILE_SETTINGS) {
                    ProfileSettingsScreen(
                        uiState = uiState,
                        viewModel = viewModel,
                        onBack = { navController.popBackStack() },
                        onChangeStageGrade = { navController.navigate(AppRoutes.STAGE_SELECTION) },
                        onOpenFavorites = { navController.navigate(AppRoutes.FAVORITES) },
                        onOpenSubscriptions = { navController.navigate(AppRoutes.SUBSCRIPTIONS) },
                        onOpenNotifications = { navController.navigate(AppRoutes.NOTIFICATIONS) },
                        onOpenChats = { navController.navigate(AppRoutes.CHATS) },
                        onOpenAchievements = { navController.navigate(AppRoutes.ACHIEVEMENTS) },
                        onLoggedOut = {
                            navController.navigate(AppRoutes.LOGIN) {
                                popUpTo(0) { inclusive = true }
                            }
                        },
                    )
                }

                composable(AppRoutes.ACHIEVEMENTS) {
                    AchievementsAndProgressScreen(
                        uiState = uiState,
                        viewModel = viewModel,
                        onBack = { navController.popBackStack() },
                        onOpenAnalytics = { navController.navigate(AppRoutes.ANALYTICS) },
                    )
                }
            }

            Column(modifier = Modifier.align(Alignment.TopCenter).fillMaxWidth()) {
                SuccessBanner(
                    message = uiState.bannerMessage,
                    onDismiss = { viewModel.clearBanner() },
                )
            }

            if (showBottomBar) {
                FloatingPillBottomBar(
                    currentRoute = currentRoute,
                    onSelectTab = { tab ->
                        val target = when (tab) {
                            BottomNavTab.BOOKS -> AppRoutes.textbooks("ALL")
                            else -> tab.route
                        }
                        navController.navigate(target) {
                            popUpTo(AppRoutes.HOME) { saveState = true }
                            launchSingleTop = true
                            restoreState = true
                        }
                    },
                    modifier = Modifier.align(Alignment.BottomCenter),
                )
            }
        }
    }
}
