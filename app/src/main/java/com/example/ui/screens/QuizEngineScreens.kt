package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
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
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.AllInclusive
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.automirrored.filled.FactCheck
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Quiz
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.core.designsystem.ContentUnavailableCard
import com.example.core.designsystem.EmptyStateView
import com.example.core.designsystem.HeaderCircleAction
import com.example.core.designsystem.RoundedSectionCard
import com.example.core.designsystem.TealCurvedHeader
import com.example.data.repository.IraqiEduRepository
import com.example.domain.model.AiTutorMode
import com.example.domain.model.ExamMode
import com.example.domain.model.IraqiCurriculumRules
import com.example.domain.model.QuestionType
import com.example.domain.model.QuizFilterCriteria
import com.example.ui.MainUiState
import com.example.ui.MainViewModel
import com.example.ui.theme.ErrorBorder
import com.example.ui.theme.ErrorCoral
import com.example.ui.theme.ErrorSurface
import com.example.ui.theme.GoldMedal
import com.example.ui.theme.SuccessBorder
import com.example.ui.theme.SuccessEmerald
import com.example.ui.theme.SuccessSurface
import com.example.ui.theme.TealHeader
import com.example.ui.theme.TealPrimary
import com.example.ui.theme.TealSoft
import com.example.ui.theme.WarningAmber
import com.example.ui.theme.WarningBorder
import com.example.ui.theme.WarningSurface

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun QuizzesScreen(
    uiState: MainUiState,
    viewModel: MainViewModel,
    onStartQuiz: () -> Unit,
    onOpenResults: () -> Unit,
) {
    val stats = remember(uiState.quizResults) { viewModel.quizStats() }
    val subjects = remember(uiState.catalogState, uiState.account) { viewModel.subjectsForCurrentStudent() }
    var selectedQuestionCount by remember { mutableIntStateOf(10) }
    var selectedTimeLimitMinutes by remember { mutableIntStateOf(0) }
    var selectedQuestionType by remember { mutableStateOf<QuestionType?>(null) }
    var selectedExamMode by remember { mutableStateOf(ExamMode.GENERAL) }
    var showCustomBuilder by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        TealCurvedHeader(
            title = "الاختبارات الذكية",
            subtitle = "11 نمط اختبار • 10 فلاتر منهجية • حفظ تلقائي",
            trailingActions = {
                HeaderCircleAction(
                    icon = Icons.Filled.Tune,
                    contentDescription = "منشئ الاختبار المخصص",
                    testTag = "quizzes_custom_builder_btn",
                    onClick = { showCustomBuilder = true },
                )
            },
        )

        LazyColumn(
            modifier = Modifier.widthIn(max = 640.dp).fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 104.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Interrupted Session Recovery Card
            uiState.interruptedSession?.let { pending ->
                item {
                    RoundedSectionCard(
                        containerColor = WarningSurface,
                        borderColor = WarningBorder,
                        modifier = Modifier.testTag("resume_interrupted_quiz_card"),
                    ) {
                        Text("لديك اختبار غير مكتمل محفوظ تلقائياً", style = MaterialTheme.typography.titleMedium, color = WarningAmber)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "${pending.titleAr} • السؤال ${pending.currentIndex + 1}",
                            style = MaterialTheme.typography.bodySmall,
                        )
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = { viewModel.resumeInterruptedQuiz(onStartQuiz) },
                                colors = ButtonDefaults.buttonColors(containerColor = TealPrimary),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.weight(1f).testTag("resume_quiz_button"),
                            ) {
                                Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("استئناف الاختبار")
                            }
                            OutlinedButton(
                                onClick = { viewModel.discardInterruptedQuiz() },
                                shape = RoundedCornerShape(12.dp),
                            ) {
                                Text("إلغاء")
                            }
                        }
                    }
                }
            }

            // Analytics Hero Card
            item {
                RoundedSectionCard(modifier = Modifier.testTag("quizzes_summary_card")) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier.size(92.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            val sweep = (stats.passRatePercent.coerceIn(0, 100) / 100f) * 360f
                            Canvas(modifier = Modifier.fillMaxSize()) {
                                drawArc(
                                    color = Color(0xFFE4ECEC),
                                    startAngle = -90f,
                                    sweepAngle = 360f,
                                    useCenter = false,
                                    style = Stroke(width = 20f, cap = StrokeCap.Round),
                                )
                                drawArc(
                                    color = SuccessEmerald,
                                    startAngle = -90f,
                                    sweepAngle = sweep.coerceAtLeast(12f),
                                    useCenter = false,
                                    style = Stroke(width = 20f, cap = StrokeCap.Round),
                                )
                            }
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text("${stats.passRatePercent}%", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                                Text("نسبة النجاح", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }

                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                QuizMetricTile("اختبار", "${stats.totalQuizzes}", TealSoft, TealPrimary, Modifier.weight(1f))
                                QuizMetricTile("متوسطك", "${stats.averagePercent}%", SuccessSurface, SuccessEmerald, Modifier.weight(1f))
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                QuizMetricTile("أفضل نتيجة", "${stats.bestPercent}%", WarningSurface, WarningAmber, Modifier.weight(1f))
                                QuizMetricTile("أخطاء للمراجعة", "${uiState.wrongQuestionsCount}", ErrorSurface, ErrorCoral, Modifier.weight(1f))
                            }
                        }
                    }

                    Spacer(Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Surface(
                            color = TealSoft,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .clickable {
                                    selectedTimeLimitMinutes = when (selectedTimeLimitMinutes) {
                                        0 -> 5
                                        5 -> 15
                                        15 -> 30
                                        else -> 0
                                    }
                                },
                        ) {
                            Text(
                                if (selectedTimeLimitMinutes == 0) "بدون مؤقت" else "$selectedTimeLimitMinutes دقيقة",
                                style = MaterialTheme.typography.labelMedium,
                                color = TealPrimary,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(vertical = 8.dp),
                            )
                        }
                        Surface(
                            color = TealSoft,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .clickable {
                                    selectedQuestionCount = when (selectedQuestionCount) {
                                        5 -> 10
                                        10 -> 15
                                        else -> 5
                                    }
                                },
                        ) {
                            Text(
                                "$selectedQuestionCount سؤال",
                                style = MaterialTheme.typography.labelMedium,
                                color = TealPrimary,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(vertical = 8.dp),
                            )
                        }
                        Surface(
                            color = TealSoft,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f).clickable { showCustomBuilder = true },
                        ) {
                            Text(
                                selectedQuestionType?.labelAr ?: "كل الأنواع (12)",
                                style = MaterialTheme.typography.labelMedium,
                                color = TealPrimary,
                                textAlign = TextAlign.Center,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(vertical = 8.dp, horizontal = 4.dp),
                            )
                        }
                    }
                }
            }

            // All 11 Exam Modes Selector
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("أنماط الاختبار (11 نمطاً)", style = MaterialTheme.typography.titleLarge)
                    TextButton(onClick = { showCustomBuilder = true }) {
                        Text("تخصيص متقدم", color = TealPrimary)
                    }
                }
                Spacer(Modifier.height(6.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(ExamMode.entries, key = { it.name }) { mode ->
                        val isSelected = selectedExamMode == mode
                        val extraBadge = when (mode) {
                            ExamMode.MISTAKE_REVIEW -> " (${uiState.wrongQuestionsCount})"
                            ExamMode.SAVED_QUESTIONS -> " (${uiState.savedQuestionsCount})"
                            else -> ""
                        }
                        RoundedSectionCard(
                            containerColor = if (isSelected) TealSoft else MaterialTheme.colorScheme.surface,
                            borderColor = if (isSelected) TealPrimary else MaterialTheme.colorScheme.outlineVariant,
                            onClick = {
                                selectedExamMode = mode
                                if (mode in setOf(ExamMode.CUSTOM, ExamMode.BY_CHAPTER, ExamMode.BY_TOPIC, ExamMode.MINISTERIAL_YEAR, ExamMode.BY_ROUND)) {
                                    showCustomBuilder = true
                                } else {
                                    viewModel.startFilteredQuiz(
                                        QuizFilterCriteria(
                                            examMode = mode,
                                            questionType = selectedQuestionType,
                                            questionCount = selectedQuestionCount,
                                            timeLimitMinutes = selectedTimeLimitMinutes,
                                            shuffleOrder = true,
                                        )
                                    )
                                    onStartQuiz()
                                }
                            },
                            modifier = Modifier.width(178.dp).testTag("exam_mode_card_${mode.name}"),
                        ) {
                            Text("${mode.labelAr}$extraBadge", style = MaterialTheme.typography.titleSmall, color = TealPrimary, maxLines = 1)
                            Spacer(Modifier.height(4.dp))
                            Text(mode.descriptionAr, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
                        }
                    }
                }
            }

            // General Quiz CTA
            item {
                Button(
                    onClick = {
                        viewModel.startFilteredQuiz(
                            QuizFilterCriteria(
                                examMode = selectedExamMode,
                                subjectCode = "ALL",
                                questionType = selectedQuestionType,
                                questionCount = selectedQuestionCount,
                                timeLimitMinutes = selectedTimeLimitMinutes,
                                shuffleOrder = true,
                            )
                        )
                        onStartQuiz()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = TealPrimary),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth().height(50.dp).testTag("start_general_quiz_button"),
                ) {
                    Icon(Icons.Filled.Quiz, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("بدء (${selectedExamMode.labelAr}) الآن", style = MaterialTheme.typography.titleMedium)
                }
            }

            // Subject grid
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("اختبار سريع حسب المادة", style = MaterialTheme.typography.titleLarge)
                    Surface(color = TealSoft, shape = RoundedCornerShape(10.dp)) {
                        Text(
                            "${subjects.size} مواد",
                            style = MaterialTheme.typography.labelMedium,
                            color = TealPrimary,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        )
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
                            onClick = {
                                viewModel.startFilteredQuiz(
                                    QuizFilterCriteria(
                                        examMode = ExamMode.BY_SUBJECT,
                                        subjectCode = subj.code,
                                        questionType = selectedQuestionType,
                                        questionCount = selectedQuestionCount,
                                        timeLimitMinutes = selectedTimeLimitMinutes,
                                        shuffleOrder = true,
                                    )
                                )
                                onStartQuiz()
                            },
                            modifier = Modifier.weight(1f).testTag("quiz_subject_tile_${subj.code}"),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column {
                                    Text(subj.nameAr, style = MaterialTheme.typography.titleMedium, maxLines = 1)
                                    Text("اختبار المادة", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, tint = TealPrimary, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
            }

            // History Link
            item {
                RoundedSectionCard(
                    onClick = onOpenResults,
                    modifier = Modifier.testTag("quizzes_history_button"),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Icon(Icons.Filled.History, contentDescription = null, tint = TealPrimary)
                            Text("سجل نتائجي السابقة ومراجعة الأخطاء", style = MaterialTheme.typography.titleMedium)
                        }
                        Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, tint = TealPrimary)
                    }
                }
            }
        }
    }

    if (showCustomBuilder) {
        CustomExamBuilderDialog(
            uiState = uiState,
            viewModel = viewModel,
            initialMode = selectedExamMode,
            initialCount = selectedQuestionCount,
            initialMinutes = selectedTimeLimitMinutes,
            initialType = selectedQuestionType,
            onDismiss = { showCustomBuilder = false },
            onLaunch = { criteria ->
                showCustomBuilder = false
                selectedExamMode = criteria.examMode
                selectedQuestionCount = criteria.questionCount
                selectedTimeLimitMinutes = criteria.timeLimitMinutes
                selectedQuestionType = criteria.questionType
                viewModel.startFilteredQuiz(criteria)
                onStartQuiz()
            },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CustomExamBuilderDialog(
    uiState: MainUiState,
    viewModel: MainViewModel,
    initialMode: ExamMode,
    initialCount: Int,
    initialMinutes: Int,
    initialType: QuestionType?,
    onDismiss: () -> Unit,
    onLaunch: (QuizFilterCriteria) -> Unit,
) {
    val subjects = remember(uiState.catalogState, uiState.account) { viewModel.subjectsForCurrentStudent() }
    val grades = uiState.catalogOrNull?.grades.orEmpty().filter { it.isActive }
    val rounds = listOf("الكل", "الدور الأول", "الدور الثاني", "التمهيدي", "مراجعة المنهج الرسمي")
    val years = listOf<Int?>(null, 2025, 2024, 2023, 2022, 2021)

    var mode by remember { mutableStateOf(initialMode) }
    var stageCode by remember { mutableStateOf<String?>(uiState.account.stageCode) }
    var gradeCode by remember { mutableStateOf<String?>(uiState.account.gradeCode) }
    var branchCode by remember { mutableStateOf<String?>(uiState.account.branchCode) }
    var subjectCode by remember { mutableStateOf("ALL") }
    var curriculumVersion by remember { mutableStateOf("الكل") }
    var chapterAr by remember { mutableStateOf("الكل") }
    var topicAr by remember { mutableStateOf("الكل") }
    var selectedYear by remember { mutableStateOf<Int?>(null) }
    var roundAr by remember { mutableStateOf("الكل") }
    var questionType by remember { mutableStateOf(initialType) }
    var count by remember { mutableIntStateOf(initialCount) }
    var timeMinutes by remember { mutableIntStateOf(initialMinutes) }
    var shuffleOrder by remember { mutableStateOf(true) }

    val chapters = remember(subjectCode) {
        listOf("الكل") + viewModel.availableChaptersForSubject(subjectCode)
    }
    val topics = remember(subjectCode, chapterAr) {
        listOf("الكل") + viewModel.availableTopicsForSubject(subjectCode, chapterAr)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("بناء الاختبار المخصص (10 معايير)", style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text("1. نمط الاختبار", style = MaterialTheme.typography.labelLarge, color = TealPrimary)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    ExamMode.entries.forEach { m ->
                        FilterChip(selected = mode == m, onClick = { mode = m }, label = { Text(m.labelAr) })
                    }
                }

                Text("2. المرحلة والصف والفرع", style = MaterialTheme.typography.labelLarge, color = TealPrimary)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(selected = gradeCode == null, onClick = { gradeCode = null; stageCode = null }, label = { Text("كل الصفوف") })
                    grades.forEach { g ->
                        FilterChip(
                            selected = gradeCode == g.code,
                            onClick = { gradeCode = g.code; stageCode = g.stageCode },
                            label = { Text(g.nameAr) },
                        )
                    }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    val branches = IraqiCurriculumRules.branchesForGrade(gradeCode ?: uiState.account.gradeCode)
                    FilterChip(selected = branchCode == null, onClick = { branchCode = null }, label = { Text("كل الفروع") })
                    branches.forEach { b ->
                        FilterChip(selected = branchCode == b.code, onClick = { branchCode = b.code }, label = { Text(b.nameAr) })
                    }
                }

                Text("3. المادة والمنهج", style = MaterialTheme.typography.labelLarge, color = TealPrimary)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(selected = subjectCode == "ALL", onClick = { subjectCode = "ALL"; chapterAr = "الكل"; topicAr = "الكل" }, label = { Text("الكل") })
                    subjects.forEach { s ->
                        FilterChip(selected = subjectCode == s.code, onClick = { subjectCode = s.code; chapterAr = "الكل"; topicAr = "الكل" }, label = { Text(s.nameAr) })
                    }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    (listOf("الكل") + IraqiCurriculumRules.academicYears.take(2)).forEach { cur ->
                        FilterChip(selected = curriculumVersion == cur, onClick = { curriculumVersion = cur }, label = { Text(cur) })
                    }
                }

                Text("4. الفصل والموضوع", style = MaterialTheme.typography.labelLarge, color = TealPrimary)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    chapters.take(6).forEach { ch ->
                        FilterChip(selected = chapterAr == ch, onClick = { chapterAr = ch; topicAr = "الكل" }, label = { Text(ch) })
                    }
                }
                if (topics.size > 1) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        topics.take(6).forEach { tp ->
                            FilterChip(selected = topicAr == tp, onClick = { topicAr = tp }, label = { Text(tp) })
                        }
                    }
                }

                Text("5. السنة والدور", style = MaterialTheme.typography.labelLarge, color = TealPrimary)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    years.forEach { y ->
                        FilterChip(selected = selectedYear == y, onClick = { selectedYear = y }, label = { Text(y?.toString() ?: "كل السنوات") })
                    }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    rounds.forEach { r ->
                        FilterChip(selected = roundAr == r, onClick = { roundAr = r }, label = { Text(r) })
                    }
                }

                Text("6. نوع السؤال (12 نوعاً)", style = MaterialTheme.typography.labelLarge, color = TealPrimary)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(selected = questionType == null, onClick = { questionType = null }, label = { Text("جميع الأنواع") })
                    QuestionType.entries.forEach { qt ->
                        FilterChip(selected = questionType == qt, onClick = { questionType = qt }, label = { Text(qt.labelAr) })
                    }
                }

                Text("7. العدد والمؤقت والترتيب", style = MaterialTheme.typography.labelLarge, color = TealPrimary)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(5, 10, 15, 20).forEach { c ->
                        FilterChip(selected = count == c, onClick = { count = c }, label = { Text("$c سؤال") })
                    }
                    listOf(0, 5, 15, 30).forEach { m ->
                        FilterChip(selected = timeMinutes == m, onClick = { timeMinutes = m }, label = { Text(if (m == 0) "بدون مؤقت" else "$m دقيقة") })
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(Icons.Filled.Shuffle, contentDescription = null, tint = TealPrimary, modifier = Modifier.size(18.dp))
                        Text("ترتيب عشوائي دون تكرار", style = MaterialTheme.typography.bodyMedium)
                    }
                    Switch(checked = shuffleOrder, onCheckedChange = { shuffleOrder = it })
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onLaunch(
                        QuizFilterCriteria(
                            stageCode = stageCode,
                            gradeCode = gradeCode,
                            branchCode = branchCode,
                            subjectCode = subjectCode,
                            curriculumVersion = curriculumVersion.takeIf { it != "الكل" },
                            chapterAr = chapterAr.takeIf { it != "الكل" },
                            topicAr = topicAr.takeIf { it != "الكل" },
                            year = selectedYear,
                            roundAr = roundAr.takeIf { it != "الكل" },
                            questionType = questionType,
                            examMode = mode,
                            questionCount = count,
                            timeLimitMinutes = timeMinutes,
                            shuffleOrder = shuffleOrder,
                        )
                    )
                },
                colors = ButtonDefaults.buttonColors(containerColor = TealPrimary),
                modifier = Modifier.testTag("launch_custom_exam_button"),
            ) {
                Text("بدء الاختبار المخصص")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("إلغاء") }
        },
    )
}

@Composable
private fun QuizMetricTile(
    label: String,
    value: String,
    bg: Color,
    fg: Color,
    modifier: Modifier = Modifier,
) {
    Surface(
        color = bg,
        shape = RoundedCornerShape(14.dp),
        modifier = modifier,
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            Text(value, style = MaterialTheme.typography.titleMedium, color = fg, fontWeight = FontWeight.Bold)
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun InteractiveQuizScreen(
    uiState: MainUiState,
    viewModel: MainViewModel,
    onClose: () -> Unit,
    onQuizCompleted: () -> Unit,
    onOpenAiTutorForQuestion: (subjectCode: String, questionText: String) -> Unit,
) {
    val quiz = uiState.activeQuiz
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (quiz == null) {
            TealCurvedHeader(title = "الاختبار التفاعلي", onBackClick = onClose)
            EmptyStateView(
                title = "لا يوجد اختبار نشط حالياً",
                actionLabel = "العودة للاختبارات",
                onAction = onClose,
            )
            return
        }

        // Top Bar
        Row(
            modifier = Modifier
                .widthIn(max = 640.dp)
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(
                onClick = onClose,
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(TealHeader)
                    .testTag("quiz_close_button"),
            ) {
                Icon(Icons.Filled.Close, contentDescription = "إغلاق وحفظ الجلسة", tint = Color.White)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Surface(color = TealHeader, shape = RoundedCornerShape(20.dp)) {
                    Text(
                        text = quiz.modeLabelAr,
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                    )
                }
                if (quiz.timeLimitSeconds > 0) {
                    val mins = quiz.remainingSeconds / 60
                    val secs = quiz.remainingSeconds % 60
                    Surface(
                        color = if (quiz.remainingSeconds <= 30) ErrorCoral else TealHeader,
                        shape = RoundedCornerShape(20.dp),
                        modifier = Modifier.testTag("quiz_timer_badge"),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(Icons.Filled.Schedule, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                            Text(String.format("%02d:%02d", mins, secs), style = MaterialTheme.typography.labelMedium, color = Color.White)
                        }
                    }
                } else {
                    Surface(color = TealHeader, shape = CircleShape, modifier = Modifier.size(38.dp)) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Filled.AllInclusive, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }

        if (quiz.isUnavailablePaper || quiz.currentQuestion == null) {
            Column(
                modifier = Modifier
                    .widthIn(max = 640.dp)
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                val emptyReason = if (quiz.linkedExam != null) {
                    "التزاماً بقواعد المنصة بعدم اختلاق أجوبة وزارية غير موثقة، نعرض ورقة الامتحان الأصلية كما وردت في المصدر، ويمكنك التدرب على أسئلة المنهج الموثقة لنفس المادة."
                } else {
                    "لا توجد أسئلة مطابقة للتصفية الحالية (مثلاً: لم تسجل أخطاء أو أسئلة محفوظة بعد). يمكنك بدء تدريب المنهج التفاعلي."
                }
                ContentUnavailableCard(
                    title = if (quiz.linkedExam != null) "ورقة الامتحان مصورة — النص التفاعلي قيد التجهيز (OCR)" else "لا توجد أسئلة مطابقة لهذا الفلتر",
                    reason = emptyReason,
                    primaryActionLabel = "ابدأ تدريب المنهج التفاعلي لمادة ${quiz.subjectAr}",
                    onPrimaryAction = {
                        viewModel.startCurriculumQuiz(subjectCode = quiz.subjectCode, modeLabelAr = "مراجعة ${quiz.subjectAr}")
                    },
                )
                quiz.linkedExam?.imageUrls?.forEachIndexed { idx, imgUrl ->
                    RoundedSectionCard {
                        Text("الصفحة ${idx + 1} من الورقة الأصلية", style = MaterialTheme.typography.labelLarge)
                        Spacer(Modifier.height(8.dp))
                        AsyncImage(
                            model = imgUrl,
                            contentDescription = "ورقة الامتحان",
                            contentScale = ContentScale.FillWidth,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(260.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(TealSoft),
                        )
                    }
                }
            }
            return
        }

        val question = quiz.currentQuestion!!
        val isSavedQuestion = uiState.favorites.any { it.itemId == question.id }
        val progressPct = (((quiz.currentIndex + 1).toFloat() / quiz.questions.size) * 100).toInt()
        var writtenAnswer by remember(question.id) { mutableStateOf("") }
        var checkedRubrics by remember(question.id) { mutableStateOf(emptySet<Int>()) }

        Column(
            modifier = Modifier
                .widthIn(max = 640.dp)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text("سؤال ${quiz.currentIndex + 1} من ${quiz.questions.size}", style = MaterialTheme.typography.labelLarge)
                Text("$progressPct%", style = MaterialTheme.typography.labelLarge, color = TealPrimary)
            }
            LinearProgressIndicator(
                progress = { (quiz.currentIndex + 1).toFloat() / quiz.questions.size },
                color = TealPrimary,
                trackColor = TealSoft,
                modifier = Modifier.fillMaxWidth().height(7.dp).clip(RoundedCornerShape(4.dp)),
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("${quiz.correctCount} ✓", color = SuccessEmerald, fontWeight = FontWeight.Bold)
                    Text("${quiz.wrongCount} ✗", color = ErrorCoral, fontWeight = FontWeight.Bold)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = { viewModel.toggleQuestionBookmark(question) },
                        modifier = Modifier.size(34.dp).testTag("bookmark_question_button"),
                    ) {
                        Icon(
                            imageVector = if (isSavedQuestion) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder,
                            contentDescription = "حفظ السؤال",
                            tint = if (isSavedQuestion) GoldMedal else TealPrimary,
                        )
                    }
                    Surface(color = TealSoft, shape = RoundedCornerShape(10.dp)) {
                        Text(question.questionType.labelAr, style = MaterialTheme.typography.labelSmall, color = TealPrimary, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
                    }
                }
            }

            Surface(
                color = WarningSurface,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, WarningBorder),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = question.sourceLabel,
                    style = MaterialTheme.typography.bodySmall,
                    color = WarningAmber,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                )
            }

            // Question Card
            Surface(
                color = TealHeader,
                shape = RoundedCornerShape(24.dp),
                shadowElevation = 3.dp,
                modifier = Modifier.fillMaxWidth().testTag("quiz_question_card"),
            ) {
                Column(modifier = Modifier.padding(18.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Surface(color = Color.White.copy(alpha = 0.2f), shape = RoundedCornerShape(10.dp)) {
                            Text(
                                "س ${quiz.currentIndex + 1} (${question.maxMarks} درجة)",
                                color = Color.White,
                                style = MaterialTheme.typography.labelLarge,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            )
                        }
                        Surface(color = Color.White.copy(alpha = 0.16f), shape = RoundedCornerShape(10.dp)) {
                            Text(
                                "${question.chapterAr} ${question.year ?: ""}".trim(),
                                color = Color.White,
                                style = MaterialTheme.typography.labelSmall,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            )
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                    Text(
                        text = question.questionTextAr,
                        style = MaterialTheme.typography.titleLarge,
                        color = Color.White,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = { onOpenAiTutorForQuestion(question.subjectCode, question.questionTextAr) },
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.55f)),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.align(Alignment.CenterHorizontally).testTag("quiz_ask_ai_button"),
                    ) {
                        Icon(Icons.Filled.AutoAwesome, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("اشرح بالمساعد الذكي من الكتاب", color = Color.White, style = MaterialTheme.typography.labelMedium)
                    }
                }
            }

            if (question.isAutoGradable) {
                // Auto-graded MCQ / True-False options
                FlowRow(
                    maxItemsInEachRow = 2,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    question.options.forEachIndexed { idx, option ->
                        val isPicked = quiz.selectedOptionIndex == idx
                        val revealed = quiz.isCurrentRevealed
                        val bgColor = when {
                            revealed && option.isCorrect -> SuccessSurface
                            revealed && isPicked && !option.isCorrect -> ErrorSurface
                            else -> MaterialTheme.colorScheme.surface
                        }
                        val borderColor = when {
                            revealed && option.isCorrect -> SuccessBorder
                            revealed && isPicked && !option.isCorrect -> ErrorBorder
                            else -> MaterialTheme.colorScheme.outlineVariant
                        }
                        val textColor = when {
                            revealed && option.isCorrect -> SuccessEmerald
                            revealed && isPicked && !option.isCorrect -> ErrorCoral
                            else -> MaterialTheme.colorScheme.onSurface
                        }

                        Surface(
                            color = bgColor,
                            shape = RoundedCornerShape(18.dp),
                            border = BorderStroke(1.5.dp, borderColor),
                            modifier = Modifier
                                .weight(1f)
                                .clickable(enabled = !revealed && !quiz.isTimeUp) { viewModel.selectQuizOption(idx) }
                                .testTag("quiz_option_$idx"),
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Surface(
                                        color = if (revealed && option.isCorrect) SuccessEmerald.copy(alpha = 0.15f) else TealSoft,
                                        shape = CircleShape,
                                        modifier = Modifier.size(28.dp),
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Text(option.label, style = MaterialTheme.typography.labelLarge, color = textColor)
                                        }
                                    }
                                    if (revealed && option.isCorrect) {
                                        Icon(Icons.Filled.CheckCircle, contentDescription = "صحيح", tint = SuccessEmerald, modifier = Modifier.size(20.dp))
                                    } else if (revealed && isPicked && !option.isCorrect) {
                                        Icon(Icons.Filled.Close, contentDescription = "خطأ", tint = ErrorCoral, modifier = Modifier.size(20.dp))
                                    }
                                }
                                Text(text = option.textAr, style = MaterialTheme.typography.bodyMedium, color = textColor)
                            }
                        }
                    }
                }
            } else {
                // Rubric & Human Review Workspace (Essays, Problems, Reasoning, Diagrams, Tables, Multi-part)
                RoundedSectionCard(borderColor = TealPrimary.copy(alpha = 0.45f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(Icons.AutoMirrored.Filled.FactCheck, contentDescription = null, tint = TealPrimary, modifier = Modifier.size(18.dp))
                        Text("تصحيح وفق المعايير ومراجعة بشرية", style = MaterialTheme.typography.titleSmall, color = TealPrimary)
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "هذا السؤال (${question.questionType.labelAr}) لا يُصحح بالذكاء الاصطناعي وحده كدرجة رسمية؛ اكتب حلك ثم قارنه بمعايير التصحيح أدناه.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = writtenAnswer,
                        onValueChange = { writtenAnswer = it },
                        enabled = !quiz.isCurrentRevealed && !quiz.isTimeUp,
                        label = { Text("اكتب إجابتك أو خطوات الحل هنا...") },
                        minLines = 3,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth().testTag("rubric_written_answer_input"),
                    )
                    if (question.gradingRubricSteps.isNotEmpty()) {
                        Spacer(Modifier.height(10.dp))
                        Text("معايير توزيع الدرجة النموذجية:", style = MaterialTheme.typography.labelLarge)
                        question.gradingRubricSteps.forEachIndexed { rIdx, stepLabel ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth().clickable(enabled = !quiz.isCurrentRevealed) {
                                    checkedRubrics = if (rIdx in checkedRubrics) checkedRubrics - rIdx else checkedRubrics + rIdx
                                },
                            ) {
                                Checkbox(
                                    checked = rIdx in checkedRubrics,
                                    onCheckedChange = { checked ->
                                        if (!quiz.isCurrentRevealed) {
                                            checkedRubrics = if (checked) checkedRubrics + rIdx else checkedRubrics - rIdx
                                        }
                                    },
                                    colors = CheckboxDefaults.colors(checkedColor = TealPrimary),
                                )
                                Text(stepLabel, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                    if (!quiz.isCurrentRevealed && !quiz.isTimeUp) {
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = { viewModel.submitRubricAnswer(writtenAnswer, checkedRubrics, requestHumanReview = false) },
                                colors = ButtonDefaults.buttonColors(containerColor = TealPrimary),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.weight(1f).testTag("submit_rubric_self_check"),
                            ) {
                                Text("مطابقة مع المعايير", style = MaterialTheme.typography.labelMedium)
                            }
                            OutlinedButton(
                                onClick = { viewModel.submitRubricAnswer(writtenAnswer, checkedRubrics, requestHumanReview = true) },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.weight(1f).testTag("submit_human_review"),
                            ) {
                                Text("تثبيت لمراجعة المدرس", style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                }
            }

            if (quiz.isCurrentRevealed || quiz.isTimeUp) {
                RoundedSectionCard(containerColor = TealSoft.copy(alpha = 0.55f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(Icons.Filled.Verified, contentDescription = null, tint = TealPrimary, modifier = Modifier.size(18.dp))
                        Text("الإجابة النموذجية والشرح", style = MaterialTheme.typography.titleSmall, color = TealPrimary)
                    }
                    Spacer(Modifier.height(4.dp))
                    Text("النموذج المعتمد: ${question.modelAnswerAr}", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(4.dp))
                    Text(question.explanationAr, style = MaterialTheme.typography.bodySmall)
                }

                Button(
                    onClick = { viewModel.advanceOrFinishQuiz(onQuizCompleted) },
                    colors = ButtonDefaults.buttonColors(containerColor = TealHeader),
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.fillMaxWidth().height(52.dp).testTag("quiz_next_button"),
                ) {
                    Text(
                        text = if (quiz.currentIndex + 1 < quiz.questions.size && !quiz.isTimeUp) "السؤال التالي ←" else "إنهاء وعرض النتيجة",
                        style = MaterialTheme.typography.titleMedium,
                    )
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}
