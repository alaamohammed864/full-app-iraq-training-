package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Quiz
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.TrendingUp
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material.icons.filled.WorkspacePremium
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.designsystem.AsyncStateContainer
import com.example.core.designsystem.EmptyStateView
import com.example.core.designsystem.HeaderCircleAction
import com.example.core.designsystem.OfflineStateBanner
import com.example.core.designsystem.RoundedSectionCard
import com.example.core.designsystem.SubjectCoverBannerCard
import com.example.core.designsystem.TealCurvedHeader
import com.example.data.repository.IraqiEduRepository
import com.example.data.repository.TextbookStudyExcerpts
import com.example.domain.model.TextbookItem
import com.example.ui.MainUiState
import com.example.ui.MainViewModel
import com.example.ui.theme.GoldMedal
import com.example.ui.theme.SuccessEmerald
import com.example.ui.theme.SuccessSurface
import com.example.ui.theme.TealDark
import com.example.ui.theme.TealPrimary
import com.example.ui.theme.TealSoft

@Composable
fun HomeScreen(
    uiState: MainUiState,
    viewModel: MainViewModel,
    onOpenNotifications: () -> Unit,
    onOpenProfile: () -> Unit,
    onOpenSubjects: () -> Unit,
    onOpenTextbooks: () -> Unit,
    onOpenMinisterial: (String) -> Unit,
    onOpenQuizzes: () -> Unit,
    onOpenAnalytics: () -> Unit,
    onOpenLeaderboard: () -> Unit,
    onOpenFavorites: () -> Unit,
    onOpenSubscriptions: () -> Unit,
    onOpenChats: () -> Unit,
    onStartSubjectQuiz: (String) -> Unit,
    onOpenAiTutor: (String) -> Unit,
    onResumeInterruptedQuiz: () -> Unit,
    onOpenAchievements: () -> Unit = {},
) {
    val stats = remember(uiState.quizResults) { viewModel.quizStats() }
    val subjects = remember(uiState.catalogState, uiState.account) { viewModel.subjectsForCurrentStudent() }
    val textbooksCount = remember(uiState.catalogState, uiState.account) {
        viewModel.textbooksForCurrentStudent().size
    }
    val gradeLabel = IraqiEduRepository.gradeLabelForCode(uiState.account.gradeCode)
    val branchLabel = IraqiEduRepository.branchLabelForCode(uiState.account.branchCode)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        TealCurvedHeader(
            title = "منصة التعليم العراقية",
            subtitle = "$gradeLabel • $branchLabel",
            trailingActions = {
                HeaderCircleAction(
                    icon = Icons.Filled.Refresh,
                    contentDescription = "تحديث البيانات",
                    testTag = "home_refresh_button",
                    onClick = { viewModel.loadCatalog() },
                )
                HeaderCircleAction(
                    icon = Icons.Filled.Notifications,
                    contentDescription = "الإشعارات",
                    testTag = "home_notifications_button",
                    badgeCount = uiState.unreadNotificationCount,
                    onClick = onOpenNotifications,
                )
                HeaderCircleAction(
                    icon = Icons.Filled.Person,
                    contentDescription = "الملف الشخصي",
                    testTag = "home_profile_button",
                    onClick = onOpenProfile,
                )
            },
        )

        if (uiState.isOfflineBannerVisible) {
            OfflineStateBanner(onReconnect = { viewModel.loadCatalog() })
        }

        AsyncStateContainer(
            state = uiState.catalogState,
            onRetry = { viewModel.loadCatalog() },
            onSwitchOffline = { viewModel.setNetworkMode(com.example.domain.model.NetworkMode.OFFLINE) },
        ) {
            LazyColumn(
                modifier = Modifier.widthIn(max = 640.dp).fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 104.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                // Hero Card inspired by Reference Screenshot 1
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(176.dp)
                            .clip(RoundedCornerShape(24.dp))
                            .clickable(onClick = onOpenSubjects),
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.img_hero_banner_1796275506044),
                            contentDescription = "لوحة المنصة التعليمية",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.verticalGradient(
                                        colors = listOf(Color(0x55084C52), Color(0xD906373C))
                                    )
                                ),
                        )
                        Column(
                            modifier = Modifier.fillMaxSize().padding(18.dp),
                            verticalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Surface(
                                    color = Color.White.copy(alpha = 0.18f),
                                    shape = RoundedCornerShape(12.dp),
                                ) {
                                    Text(
                                        text = "أهلاً ${uiState.account.nameAr}",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = Color.White,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                    )
                                }
                                Surface(
                                    color = if (uiState.account.isPlusSubscriber) GoldMedal else Color.White.copy(alpha = 0.2f),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.clickable(onClick = onOpenSubscriptions),
                                ) {
                                    Text(
                                        text = if (uiState.account.isPlusSubscriber) "عضو PLUS" else "ترقية إلى PLUS",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (uiState.account.isPlusSubscriber) Color.Black else Color.White,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                    )
                                }
                            }
                            Column {
                                Text(
                                    text = "استعد للوزاري بثقة وبمصادر موثقة",
                                    style = MaterialTheme.typography.headlineSmall,
                                    color = Color.White,
                                )
                                Text(
                                    text = "$textbooksCount كتاب منهجي لصفك • أرشيف 2016–2025",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color.White.copy(alpha = 0.88f),
                                )
                            }
                        }
                    }
                }

                // Resume Interrupted Quiz Banner if present
                uiState.interruptedSession?.let { pending ->
                    item {
                        RoundedSectionCard(
                            containerColor = com.example.ui.theme.WarningSurface,
                            borderColor = com.example.ui.theme.WarningBorder,
                            onClick = onResumeInterruptedQuiz,
                            modifier = Modifier.testTag("home_resume_quiz_card"),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("استعادة اختبار منقطع", style = MaterialTheme.typography.titleMedium, color = com.example.ui.theme.WarningAmber)
                                    Text("${pending.titleAr} • سؤال ${pending.currentIndex + 1}", style = MaterialTheme.typography.bodySmall)
                                }
                                Button(
                                    onClick = onResumeInterruptedQuiz,
                                    colors = ButtonDefaults.buttonColors(containerColor = TealPrimary),
                                    shape = RoundedCornerShape(12.dp),
                                ) {
                                    Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("استئناف")
                                }
                            }
                        }
                    }
                }

                // Required Student Metrics Strip: مستوى الإنجاز، الاختبارات المنجزة، نسبة النجاح، ترتيب الطالب
                item {
                    RoundedSectionCard {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("ملخص إنجازك الدراسي", style = MaterialTheme.typography.titleMedium)
                            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                TextButton(onClick = onOpenAchievements, modifier = Modifier.testTag("home_achievements_link")) {
                                    Text("الإنجازات (${uiState.account.streakDays} يوم)", color = TealPrimary)
                                }
                                TextButton(onClick = onOpenAnalytics, modifier = Modifier.testTag("home_analytics_link")) {
                                    Text("تحليل المستوى", color = TealPrimary)
                                }
                            }
                        }
                        val achievementPct = ((stats.averagePercent * 0.7f) + (stats.totalQuizzes.coerceAtMost(10) * 3f)).toInt().coerceIn(8, 100)
                        LinearProgressIndicator(
                            progress = { achievementPct / 100f },
                            color = TealPrimary,
                            trackColor = TealSoft,
                            modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)),
                        )
                        Spacer(Modifier.height(12.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            HomeStatMiniTile("نسبة النجاح", "${stats.passRatePercent}%", Modifier.weight(1f))
                            HomeStatMiniTile("الاختبارات", "${stats.totalQuizzes}", Modifier.weight(1f))
                            HomeStatMiniTile("الإنجاز", "$achievementPct%", Modifier.weight(1f))
                            HomeStatMiniTile(
                                "ترتيبك",
                                "#${uiState.account.iraqiRank}",
                                Modifier.weight(1f).clickable(onClick = onOpenLeaderboard),
                            )
                        }
                    }
                }

                // Quick Navigation Row to all key sections (Zero dead buttons!)
                item {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        item {
                            QuickActionChipCard("المساعد الذكي", Icons.Filled.AutoAwesome, "quick_ai_tutor") {
                                onOpenAiTutor("ALL")
                            }
                        }
                        item {
                            QuickActionChipCard("الإنجازات", Icons.Filled.EmojiEvents, "quick_achievements", onOpenAchievements)
                        }
                        item {
                            QuickActionChipCard("المواد", Icons.Filled.AutoStories, "quick_subjects", onOpenSubjects)
                        }
                        item {
                            QuickActionChipCard("الوزاريات", Icons.Filled.Verified, "quick_ministerial") {
                                onOpenMinisterial("ALL")
                            }
                        }
                        item {
                            QuickActionChipCard("الكتب ($textbooksCount)", Icons.AutoMirrored.Filled.MenuBook, "quick_books", onOpenTextbooks)
                        }
                        item {
                            QuickActionChipCard("المفضلة (${uiState.favorites.size})", Icons.Filled.Bookmark, "quick_favorites", onOpenFavorites)
                        }
                        item {
                            QuickActionChipCard("المحادثات", Icons.AutoMirrored.Filled.Chat, "quick_chats", onOpenChats)
                        }
                        item {
                            QuickActionChipCard("PLUS", Icons.Filled.WorkspacePremium, "quick_plus", onOpenSubscriptions)
                        }
                    }
                }

                // Subjects Carousel / Grid
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("مواد $gradeLabel", style = MaterialTheme.typography.titleLarge)
                        TextButton(onClick = onOpenSubjects, modifier = Modifier.testTag("home_all_subjects_button")) {
                            Text("عرض الكل", color = TealPrimary)
                        }
                    }
                }

                items(subjects.chunked(2)) { pair ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        pair.forEach { subj ->
                            RoundedSectionCard(
                                modifier = Modifier.weight(1f).testTag("home_subject_${subj.code}"),
                                onClick = { onOpenMinisterial(subj.code) },
                            ) {
                                Text(subj.nameAr, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    "وزاريات • اختبارات",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                    }
                }

                // Suggested Quizzes
                item {
                    Text("اختبارات مقترحة لمستواك", style = MaterialTheme.typography.titleLarge)
                    Spacer(Modifier.height(8.dp))
                    val firstSubj = subjects.firstOrNull()
                    RoundedSectionCard(
                        containerColor = TealSoft.copy(alpha = 0.6f),
                        onClick = { onStartSubjectQuiz(firstSubj?.code ?: "ALL") },
                        modifier = Modifier.testTag("home_suggested_quiz_card"),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "اختبار مراجعة شامل — ${firstSubj?.nameAr ?: "المنهج"}",
                                    style = MaterialTheme.typography.titleMedium,
                                )
                                Text(
                                    text = "أسئلة تفاعلية موثقة من كتب وزارة التربية العراقية",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Button(
                                onClick = { onStartSubjectQuiz(firstSubj?.code ?: "ALL") },
                                colors = ButtonDefaults.buttonColors(containerColor = TealPrimary),
                                shape = RoundedCornerShape(12.dp),
                            ) {
                                Text("ابدأ")
                            }
                        }
                    }
                }

                // Latest Activity
                item {
                    Text("آخر نشاط", style = MaterialTheme.typography.titleLarge)
                    Spacer(Modifier.height(8.dp))
                    val latest = uiState.quizResults.firstOrNull()
                    if (latest == null) {
                        RoundedSectionCard(onClick = onOpenQuizzes) {
                            Text("لم تبدأ أي اختبار بعد", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "ابدأ اختبارك الأول الآن لتسجيل نتيجتك ومقارنة أدائك مع طلبة العراق.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    } else {
                        RoundedSectionCard(onClick = onOpenAnalytics) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(latest.titleAr, style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        "${latest.correctCount} إجابات صحيحة من ${latest.totalQuestions}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Surface(color = SuccessSurface, shape = RoundedCornerShape(12.dp)) {
                                    Text(
                                        "${latest.scorePercent}%",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = SuccessEmerald,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeStatMiniTile(label: String, value: String, modifier: Modifier = Modifier) {
    Surface(
        color = TealSoft.copy(alpha = 0.55f),
        shape = RoundedCornerShape(14.dp),
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier.padding(vertical = 10.dp, horizontal = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(value, style = MaterialTheme.typography.titleMedium, color = TealPrimary, fontWeight = FontWeight.Bold)
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
    }
}

@Composable
private fun QuickActionChipCard(
    title: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    tag: String,
    onClick: () -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.clickable(onClick = onClick).testTag(tag),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(icon, contentDescription = null, tint = TealPrimary, modifier = Modifier.size(18.dp))
            Text(title, style = MaterialTheme.typography.labelLarge)
        }
    }
}

@Composable
fun SubjectsScreen(
    uiState: MainUiState,
    viewModel: MainViewModel,
    onBack: () -> Unit,
    onOpenMinisterialForSubject: (String) -> Unit,
    onOpenTextbooksForSubject: (String) -> Unit,
) {
    val subjects = remember(uiState.catalogState, uiState.account) { viewModel.subjectsForCurrentStudent() }
    val allExams = uiState.catalogOrNull?.exams.orEmpty()
    val allBooks = uiState.catalogOrNull?.textbooks.orEmpty()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        TealCurvedHeader(
            title = "المواد الدراسية",
            subtitle = "${IraqiEduRepository.gradeLabelForCode(uiState.account.gradeCode)} • ${subjects.size} مادة",
            onBackClick = onBack,
            trailingActions = {
                HeaderCircleAction(
                    icon = Icons.Filled.Refresh,
                    contentDescription = "تحديث",
                    testTag = "subjects_refresh",
                    onClick = { viewModel.loadCatalog() },
                )
            },
        )

        AsyncStateContainer(
            state = uiState.catalogState,
            onRetry = { viewModel.loadCatalog() },
        ) {
            if (subjects.isEmpty()) {
                EmptyStateView()
            } else {
                LazyColumn(
                    modifier = Modifier.widthIn(max = 620.dp).fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 100.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    items(subjects, key = { it.code }) { subject ->
                        val examCount = allExams.count {
                            it.gradeCode == uiState.account.gradeCode && it.subjectCode == subject.code
                        }
                        val bookCount = allBooks.count {
                            it.gradeCode == uiState.account.gradeCode && it.subjectCode == subject.code
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            SubjectCoverBannerCard(
                                subject = subject,
                                badgeCountText = "$examCount ملف وزاري • $bookCount كتاب",
                                onClick = { onOpenMinisterialForSubject(subject.code) },
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                OutlinedButton(
                                    onClick = { onOpenTextbooksForSubject(subject.code) },
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Text("الكتاب المنهجي")
                                }
                                Button(
                                    onClick = { onOpenMinisterialForSubject(subject.code) },
                                    colors = ButtonDefaults.buttonColors(containerColor = TealPrimary),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Text("الأسئلة الوزارية")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TextbooksScreen(
    initialSubjectFilter: String,
    uiState: MainUiState,
    viewModel: MainViewModel,
    onBack: (() -> Unit)? = null,
    onAskAiAboutBook: (subjectCode: String, bookTitle: String) -> Unit = { _, _ -> },
) {
    var searchQuery by remember { mutableStateOf("") }
    var selectedSubject by remember(initialSubjectFilter) { mutableStateOf(initialSubjectFilter) }
    var selectedBookForDialog by remember { mutableStateOf<TextbookItem?>(null) }
    val subjects = remember(uiState.catalogState, uiState.account) { viewModel.subjectsForCurrentStudent() }
    val textbooks = remember(uiState.catalogState, uiState.account, selectedSubject, searchQuery) {
        viewModel.textbooksForCurrentStudent(selectedSubject).filter { tb ->
            searchQuery.isBlank() || tb.titleAr.contains(searchQuery, ignoreCase = true) || tb.subjectAr.contains(searchQuery, ignoreCase = true)
        }
    }
    val context = LocalContext.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        TealCurvedHeader(
            title = "الكتب والمناهج الرسمية",
            subtitle = "${IraqiEduRepository.gradeLabelForCode(uiState.account.gradeCode)} • ${textbooks.size} كتاب موثق",
            onBackClick = onBack,
            trailingActions = {
                HeaderCircleAction(
                    icon = Icons.Filled.Refresh,
                    contentDescription = "تحديث المكتبة",
                    testTag = "textbooks_refresh",
                    onClick = { viewModel.loadCatalog() },
                )
            },
        )

        if (uiState.isOfflineBannerVisible) {
            OfflineStateBanner(onReconnect = { viewModel.loadCatalog() })
        }

        AsyncStateContainer(
            state = uiState.catalogState,
            onRetry = { viewModel.loadCatalog() },
        ) {
            Column(
                modifier = Modifier.widthIn(max = 640.dp).fillMaxSize(),
            ) {
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = { Text("ابحث عن كتاب مدرسي أو مادة...") },
                        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth().testTag("textbooks_search_input"),
                    )
                    Spacer(Modifier.height(8.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        item {
                            FilterChip(
                                selected = selectedSubject == "ALL",
                                onClick = { selectedSubject = "ALL" },
                                label = { Text("كل المواد") },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = TealSoft,
                                    selectedLabelColor = TealPrimary,
                                ),
                            )
                        }
                        items(subjects, key = { it.code }) { subj ->
                            FilterChip(
                                selected = selectedSubject == subj.code,
                                onClick = { selectedSubject = subj.code },
                                label = { Text(subj.nameAr) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = TealSoft,
                                    selectedLabelColor = TealPrimary,
                                ),
                            )
                        }
                    }
                }

                if (textbooks.isEmpty()) {
                    EmptyStateView(
                        title = "لا توجد كتب مطابقة للبحث",
                        description = "لم يُعثر على كتاب بهذه الكلمات في الصف المحدد.",
                        actionLabel = "إعادة ضبط التصفية",
                        onAction = {
                            searchQuery = ""
                            selectedSubject = "ALL"
                        },
                    )
                } else {
                    LazyColumn(
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 104.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        items(textbooks, key = { it.id }) { book ->
                            val isFav = uiState.favorites.any { it.itemId == book.id }
                            val isLessonDone = uiState.completedLessons.any { it.lessonId == "lesson_${book.id}" }
                            RoundedSectionCard(
                                onClick = { selectedBookForDialog = book },
                                modifier = Modifier.testTag("textbook_card_${book.id}"),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.Top,
                                ) {
                                    Row(modifier = Modifier.weight(1f)) {
                                        Box(
                                            modifier = Modifier
                                                .size(50.dp)
                                                .clip(RoundedCornerShape(14.dp))
                                                .background(if (isLessonDone) SuccessSurface else TealSoft),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Icon(
                                                imageVector = if (isLessonDone) Icons.Filled.CheckCircle else Icons.AutoMirrored.Filled.MenuBook,
                                                contentDescription = null,
                                                tint = if (isLessonDone) SuccessEmerald else TealPrimary,
                                            )
                                        }
                                        Spacer(Modifier.width(12.dp))
                                        Column {
                                            Text(book.titleAr, style = MaterialTheme.typography.titleMedium)
                                            Spacer(Modifier.height(4.dp))
                                            FlowRow(
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                verticalArrangement = Arrangement.spacedBy(4.dp),
                                            ) {
                                                Surface(color = SuccessSurface, shape = RoundedCornerShape(8.dp)) {
                                                    Text(
                                                        text = book.sourceClassification,
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = SuccessEmerald,
                                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                                    )
                                                }
                                                Surface(color = TealSoft, shape = RoundedCornerShape(8.dp)) {
                                                    Text(
                                                        text = "طبعة ${book.editionYear}" + (book.pageCount?.let { " • $it صفحة" } ?: ""),
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = TealPrimary,
                                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                                    )
                                                }
                                                if (isLessonDone) {
                                                    Surface(color = SuccessSurface, shape = RoundedCornerShape(8.dp)) {
                                                        Text(
                                                            text = "مكتمل ✓",
                                                            style = MaterialTheme.typography.labelSmall,
                                                            color = SuccessEmerald,
                                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                    IconButton(
                                        onClick = {
                                            viewModel.toggleFavorite(
                                                itemId = book.id,
                                                itemType = "TEXTBOOK",
                                                titleAr = book.titleAr,
                                                subtitleAr = "${book.gradeAr} • ${book.subjectAr}",
                                                subjectCode = book.subjectCode,
                                            )
                                        },
                                        modifier = Modifier.testTag("fav_book_${book.id}"),
                                    ) {
                                        Icon(
                                            imageVector = if (isFav) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder,
                                            contentDescription = "حفظ في المفضلة",
                                            tint = if (isFav) GoldMedal else TealPrimary,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    selectedBookForDialog?.let { book ->
        val isLessonDone = uiState.completedLessons.any { it.lessonId == "lesson_${book.id}" }
        val excerpt = remember(book.id, book.gradeCode, book.subjectCode) {
            TextbookStudyExcerpts.forBookOrSubject(
                gradeCode = book.gradeCode,
                subjectCode = book.subjectCode,
                catalogBooks = uiState.catalogOrNull?.textbooks.orEmpty(),
            )
        }
        AlertDialog(
            onDismissRequest = { selectedBookForDialog = null },
            title = { Text(book.titleAr, style = MaterialTheme.typography.titleLarge) },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text("الصف: ${book.gradeAr} (${book.branchAr})")
                    Text("المادة: ${book.subjectAr}")
                    Text("سنة الطبعة: ${book.editionYear}")
                    Text("حالة التحقق: ${book.verificationLevel}")
                    Text("المصدر: ${book.sourceName}")
                    val sizeMb = book.fileSizeBytes?.let { String.format("%.1f MB", it / (1024f * 1024f)) }
                    if (sizeMb != null) Text("حجم الملف PDF: $sizeMb")
                    Surface(
                        color = TealSoft.copy(alpha = 0.55f),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                "معاينة المحتوى الموثق (${excerpt.sourceLabelAr})",
                                style = MaterialTheme.typography.labelMedium,
                                color = TealPrimary,
                                fontWeight = FontWeight.Bold,
                            )
                            if (excerpt.chaptersAr.isNotEmpty()) {
                                Text(
                                    excerpt.chaptersAr.take(3).joinToString(" • "),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Text(
                                excerpt.verifiedExcerptAr,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    OutlinedButton(
                        onClick = {
                            viewModel.toggleLessonCompleted(
                                lessonId = "lesson_${book.id}",
                                subjectCode = book.subjectCode,
                                subjectAr = book.subjectAr,
                                titleAr = book.titleAr,
                            )
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth().testTag("book_toggle_completed_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.CheckCircle,
                            contentDescription = null,
                            tint = if (isLessonDone) SuccessEmerald else TealPrimary,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(if (isLessonDone) "مكتمل في سجل التقدم ✓" else "تحديد الكتاب/الدرس كمكتمل")
                    }
                    OutlinedButton(
                        onClick = {
                            selectedBookForDialog = null
                            onAskAiAboutBook(book.subjectCode, book.titleAr)
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth().testTag("book_ask_ai_button"),
                    ) {
                        Icon(Icons.Filled.AutoAwesome, contentDescription = null, tint = TealPrimary, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("اسأل المساعد الذكي عن هذا الكتاب")
                    }
                }
            },
            confirmButton = {
                if (!book.pdfUrl.isNullOrBlank()) {
                    Button(
                        onClick = {
                            runCatching {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(book.pdfUrl)))
                            }
                            selectedBookForDialog = null
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = TealPrimary),
                    ) {
                        Icon(Icons.Filled.OpenInBrowser, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("فتح ملف PDF الرسمي")
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { selectedBookForDialog = null }) {
                    Text("إغلاق")
                }
            },
        )
    }
}
