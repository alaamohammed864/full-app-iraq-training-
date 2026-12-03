package com.example.ui.screens

import android.content.Intent
import android.net.Uri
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
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.HourglassTop
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.Quiz
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Verified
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
import androidx.compose.material3.Surface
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.core.designsystem.AsyncStateContainer
import com.example.core.designsystem.ContentUnavailableCard
import com.example.core.designsystem.EmptyStateView
import com.example.core.designsystem.HeaderCircleAction
import com.example.core.designsystem.RoundedSectionCard
import com.example.core.designsystem.TealCurvedHeader
import com.example.data.repository.IraqiEduRepository
import com.example.domain.model.ExamItem
import com.example.domain.model.ExamMode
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
fun MinisterialQuestionsScreen(
    initialSubjectCode: String,
    uiState: MainUiState,
    viewModel: MainViewModel,
    onBack: () -> Unit,
    onStartQuiz: () -> Unit,
) {
    val subjects = remember(uiState.catalogState, uiState.account) { viewModel.subjectsForCurrentStudent() }
    var selectedSubjectCode by remember(initialSubjectCode, subjects) {
        mutableStateOf(
            if (initialSubjectCode != "ALL") initialSubjectCode else subjects.firstOrNull()?.code ?: "ISLAMIC"
        )
    }
    var selectedYearFilter by remember { mutableStateOf<Int?>(null) }
    var selectedExamForDialog by remember { mutableStateOf<ExamItem?>(null) }

    val subjectExams = remember(uiState.catalogState, uiState.account, selectedSubjectCode) {
        viewModel.examsForSubject(selectedSubjectCode)
    }
    val years = remember(subjectExams) {
        val explicitYears = subjectExams.mapNotNull { it.examYear }.distinct().sortedDescending()
        if (explicitYears.isNotEmpty()) explicitYears else (2025 downTo 2016).toList()
    }
    val visibleYears = remember(years, selectedYearFilter) {
        selectedYearFilter?.let { yr -> years.filter { it == yr } } ?: years
    }
    val selectedSubjectName = subjects.firstOrNull { it.code == selectedSubjectCode }?.nameAr ?: "المادة"
    val context = LocalContext.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        TealCurvedHeader(
            title = selectedSubjectName,
            subtitle = "${IraqiEduRepository.gradeLabelForCode(uiState.account.gradeCode)} • ${years.size} سنة • ${subjectExams.size} ملف",
            onBackClick = onBack,
            trailingActions = {
                HeaderCircleAction(
                    icon = Icons.Filled.DeleteOutline,
                    contentDescription = "إلغاء التصفية",
                    testTag = "ministerial_clear_filter",
                    onClick = { selectedYearFilter = null },
                )
            },
        )

        AsyncStateContainer(
            state = uiState.catalogState,
            onRetry = { viewModel.loadCatalog() },
        ) {
            Column(modifier = Modifier.widthIn(max = 640.dp).fillMaxSize()) {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(subjects, key = { it.code }) { subj ->
                        FilterChip(
                            selected = selectedSubjectCode == subj.code,
                            onClick = { selectedSubjectCode = subj.code; selectedYearFilter = null },
                            label = { Text(subj.nameAr) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = TealSoft,
                                selectedLabelColor = TealPrimary,
                            ),
                            modifier = Modifier.testTag("ministerial_subj_chip_${subj.code}"),
                        )
                    }
                }

                if (subjectExams.isEmpty() && years.isEmpty()) {
                    EmptyStateView(
                        title = "لا توجد أوراق وزارية مفهرسة لهذه المادة",
                        description = "يمكنك اختيار مادة أخرى أو إجراء اختبار المنهج التفاعلي.",
                    )
                } else {
                    LazyColumn(
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 36.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        items(visibleYears, key = { it }) { year ->
                            val examsInYear = subjectExams.filter { it.examYear == year }
                            RoundedSectionCard(modifier = Modifier.testTag("ministerial_year_card_$year")) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = year.toString(),
                                        style = MaterialTheme.typography.headlineSmall,
                                        fontWeight = FontWeight.Bold,
                                    )
                                    Button(
                                        onClick = {
                                            viewModel.startFilteredQuiz(
                                                QuizFilterCriteria(
                                                    subjectCode = selectedSubjectCode,
                                                    year = year,
                                                    examMode = ExamMode.MINISTERIAL_YEAR,
                                                    questionCount = 10,
                                                    shuffleOrder = true,
                                                ),
                                                overrideTitleAr = "مراجعة $selectedSubjectName $year",
                                            )
                                            onStartQuiz()
                                        },
                                        colors = ButtonDefaults.buttonColors(containerColor = TealHeader),
                                        shape = RoundedCornerShape(22.dp),
                                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                                        modifier = Modifier.testTag("test_year_button_$year"),
                                    ) {
                                        Icon(Icons.Filled.Quiz, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("اختبر نفسك بهذه السنة", style = MaterialTheme.typography.labelMedium)
                                    }
                                }

                                Spacer(Modifier.height(10.dp))
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceVariant,
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Column(modifier = Modifier.padding(12.dp)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                Icon(Icons.Filled.HourglassTop, contentDescription = null, tint = TealPrimary, modifier = Modifier.size(16.dp))
                                                Text(
                                                    text = if (examsInYear.isNotEmpty()) "متاح ${examsInYear.size} ملف/دور موثق" else "بانتظار الأرشفة لهذه السنة",
                                                    style = MaterialTheme.typography.labelLarge,
                                                )
                                            }
                                            Text("0%", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                        Spacer(Modifier.height(4.dp))
                                        Text(
                                            "اضغط على الدور لعرض ورقة الامتحان الأصلية أو ابدأ اختبار المراجعة",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }

                                Spacer(Modifier.height(10.dp))
                                val roundsList = if (examsInYear.isNotEmpty()) {
                                    examsInYear.take(4)
                                } else {
                                    emptyList()
                                }
                                if (roundsList.isNotEmpty()) {
                                    FlowRow(
                                        maxItemsInEachRow = 2,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        roundsList.forEachIndexed { idx, ex ->
                                            val roundTitle = ex.roundAr ?: ex.titleAr.take(22)
                                            Surface(
                                                color = MaterialTheme.colorScheme.surface,
                                                shape = RoundedCornerShape(14.dp),
                                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .clickable { selectedExamForDialog = ex }
                                                    .testTag("exam_round_btn_${ex.id}"),
                                            ) {
                                                Row(
                                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                ) {
                                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                        Surface(
                                                            color = TealSoft,
                                                            shape = RoundedCornerShape(8.dp),
                                                        ) {
                                                            Text(
                                                                "${idx + 1}",
                                                                style = MaterialTheme.typography.labelMedium,
                                                                color = TealPrimary,
                                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                                            )
                                                        }
                                                        Text(
                                                            roundTitle,
                                                            style = MaterialTheme.typography.labelLarge,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis,
                                                        )
                                                    }
                                                    Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, modifier = Modifier.size(16.dp), tint = TealPrimary)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    selectedExamForDialog?.let { exam ->
        val isFav = uiState.favorites.any { it.itemId == exam.id }
        AlertDialog(
            onDismissRequest = { selectedExamForDialog = null },
            title = { Text(exam.titleAr, style = MaterialTheme.typography.titleLarge) },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text("المصدر: ${exam.sourceName} (${exam.sourceClassification})", style = MaterialTheme.typography.bodySmall)
                    Text("حالة التوثيق: ${exam.verificationLevel}", style = MaterialTheme.typography.bodySmall)
                    if (exam.imageUrls.isNotEmpty()) {
                        AsyncImage(
                            model = exam.imageUrls.first(),
                            contentDescription = exam.titleAr,
                            contentScale = ContentScale.FillWidth,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(220.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(TealSoft),
                        )
                    } else {
                        ContentUnavailableCard(
                            title = "معاينة الصورة على المصدر الرسمي",
                            reason = "الأسئلة النصية التفاعلية لهذه الورقة قيد المعالجة (OCR) التزاماً بعدم اختلاق أجوبة غير موثقة.",
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = {
                                viewModel.toggleFavorite(
                                    itemId = exam.id,
                                    itemType = "EXAM",
                                    titleAr = exam.titleAr,
                                    subtitleAr = "${exam.examYear ?: ""} • ${exam.roundAr ?: ""}",
                                    subjectCode = exam.subjectCode,
                                )
                            },
                        ) {
                            Icon(if (isFav) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder, contentDescription = null)
                            Spacer(Modifier.width(4.dp))
                            Text(if (isFav) "محفوظة" else "حفظ")
                        }
                        if (!exam.paperUrl.isNullOrBlank()) {
                            OutlinedButton(
                                onClick = {
                                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(exam.paperUrl))) }
                                },
                            ) {
                                Icon(Icons.Filled.OpenInBrowser, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("المصدر")
                            }
                        }
                        OutlinedButton(
                            onClick = { viewModel.requestExamOcr(exam) },
                            modifier = Modifier.testTag("request_exam_ocr_button"),
                        ) {
                            Text("استخلاص OCR")
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.openExamPaperQuiz(exam)
                        selectedExamForDialog = null
                        onStartQuiz()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = TealPrimary),
                ) {
                    Text("فتح وضع الاختبار / التحقق")
                }
            },
            dismissButton = {
                TextButton(onClick = { selectedExamForDialog = null }) { Text("إغلاق") }
            },
        )
    }
}
