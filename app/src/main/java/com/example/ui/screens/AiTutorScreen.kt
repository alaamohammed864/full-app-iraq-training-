package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.core.designsystem.RoundedSectionCard
import com.example.core.designsystem.TealCurvedHeader
import com.example.data.ai.AiTutorUiState
import com.example.data.repository.IraqiEduRepository
import com.example.data.repository.TextbookStudyExcerpts
import com.example.domain.model.AiTutorMode
import com.example.ui.MainUiState
import com.example.ui.MainViewModel
import com.example.ui.theme.ErrorBorder
import com.example.ui.theme.ErrorCoral
import com.example.ui.theme.ErrorSurface
import com.example.ui.theme.SuccessBorder
import com.example.ui.theme.SuccessEmerald
import com.example.ui.theme.SuccessSurface
import com.example.ui.theme.TealPrimary
import com.example.ui.theme.TealSoft
import com.example.ui.theme.WarningAmber
import com.example.ui.theme.WarningBorder
import com.example.ui.theme.WarningSurface

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AiTutorScreen(
    initialSubjectCode: String,
    uiState: MainUiState,
    viewModel: MainViewModel,
    onBack: () -> Unit,
) {
    val subjects = remember(uiState.catalogState, uiState.account) { viewModel.subjectsForCurrentStudent() }
    var selectedSubjectCode by remember(initialSubjectCode, uiState.aiTutorSubjectCode) {
        mutableStateOf(
            when {
                initialSubjectCode != "ALL" && initialSubjectCode.isNotBlank() -> initialSubjectCode
                uiState.aiTutorSubjectCode.isNotBlank() -> uiState.aiTutorSubjectCode
                else -> subjects.firstOrNull()?.code ?: "ISLAMIC"
            }
        )
    }
    var selectedMode by remember(uiState.aiTutorMode) { mutableStateOf(uiState.aiTutorMode) }
    var promptText by remember(uiState.aiTutorPromptDraft) { mutableStateOf(uiState.aiTutorPromptDraft) }
    var showGeneratedAnswer by remember { mutableStateOf(false) }

    val selectedExcerpt = remember(selectedSubjectCode, uiState.account.gradeCode, uiState.catalogState) {
        TextbookStudyExcerpts.forBookOrSubject(
            gradeCode = uiState.account.gradeCode,
            subjectCode = selectedSubjectCode,
            catalogBooks = uiState.catalogOrNull?.textbooks.orEmpty(),
        )
    }

    val quickPrompts = remember(selectedSubjectCode, selectedMode) {
        when (selectedMode) {
            AiTutorMode.GENERATE_PRACTICE -> listOf(
                "ولّد سؤالاً تدريبياً من ${selectedExcerpt.chaptersAr.firstOrNull() ?: "المنهج"}",
                "أنشئ تمريناً على أهم قاعدة في هذا الكتاب",
            )
            AiTutorMode.STEP_BY_STEP_SOLUTION -> listOf(
                "اشرح خطوات حل موضوع ${selectedExcerpt.chaptersAr.firstOrNull() ?: "الفصل الأول"}",
                "كيف أحل مسائل هذا الفصل خطوة بخطوة؟",
            )
            else -> listOf(
                "اشرح الفكرة الرئيسية في ${selectedExcerpt.chaptersAr.firstOrNull() ?: "هذا الدرس"}",
                "بسّط مفهوم القاعدة الواردة في المقتطف الموثق",
            )
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        TealCurvedHeader(
            title = "المساعد التعليمي الذكي",
            subtitle = "${IraqiEduRepository.gradeLabelForCode(uiState.account.gradeCode)} • مستند إلى الكتب المنهجية",
            onBackClick = onBack,
        )

        LazyColumn(
            modifier = Modifier.widthIn(max = 640.dp).fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Policy guard banner
            item {
                Surface(
                    color = WarningSurface,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, WarningBorder),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Icon(Icons.Filled.Info, contentDescription = null, tint = WarningAmber, modifier = Modifier.size(18.dp))
                        Text(
                            "يفصل المساعد تلقائياً بين النص الموثق من الكتاب المدرسي والشرح الإضافي بالذكاء الاصطناعي، ولا يصدر درجات وزارية رسمية.",
                            style = MaterialTheme.typography.bodySmall,
                            color = WarningAmber,
                        )
                    }
                }
            }

            // 1. Textbook Selection
            item {
                RoundedSectionCard {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.AutoMirrored.Filled.MenuBook, contentDescription = null, tint = TealPrimary)
                        Text("1. حدد الكتاب المنهجي المرجعي", style = MaterialTheme.typography.titleMedium)
                    }
                    Spacer(Modifier.height(8.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(subjects, key = { it.code }) { subj ->
                            FilterChip(
                                selected = selectedSubjectCode == subj.code,
                                onClick = { selectedSubjectCode = subj.code },
                                label = { Text(subj.nameAr) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = TealSoft,
                                    selectedLabelColor = TealPrimary,
                                ),
                                modifier = Modifier.testTag("ai_book_chip_${subj.code}"),
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Surface(
                        color = TealSoft.copy(alpha = 0.45f),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(selectedExcerpt.titleAr, style = MaterialTheme.typography.labelLarge, color = TealPrimary)
                            Text(selectedExcerpt.verifiedExcerptAr, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }

            // 2. Tutor Mode Selector (5 modes)
            item {
                RoundedSectionCard {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Filled.Psychology, contentDescription = null, tint = TealPrimary)
                        Text("2. اختر وظيفة المساعد", style = MaterialTheme.typography.titleMedium)
                    }
                    Spacer(Modifier.height(8.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        AiTutorMode.entries.forEach { mode ->
                            FilterChip(
                                selected = selectedMode == mode,
                                onClick = { selectedMode = mode },
                                label = { Text(mode.labelAr) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = TealSoft,
                                    selectedLabelColor = TealPrimary,
                                ),
                                modifier = Modifier.testTag("ai_mode_chip_${mode.name}"),
                            )
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(selectedMode.hintAr, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            // 3. Prompt Input & Quick Suggestions
            item {
                RoundedSectionCard {
                    OutlinedTextField(
                        value = promptText,
                        onValueChange = { promptText = it },
                        label = { Text("اكتب سؤالك أو نص المسألة من المنهج...") },
                        minLines = 3,
                        maxLines = 6,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth().testTag("ai_tutor_prompt_input"),
                    )
                    Spacer(Modifier.height(8.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(quickPrompts) { qp ->
                            OutlinedButton(
                                onClick = { promptText = qp },
                                shape = RoundedCornerShape(12.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                            ) {
                                Text(qp, style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Button(
                        onClick = {
                            showGeneratedAnswer = false
                            viewModel.askAiTutor(selectedMode, selectedSubjectCode, promptText)
                        },
                        enabled = uiState.aiTutorState !is AiTutorUiState.Loading && uiState.aiTutorState !is AiTutorUiState.Streaming,
                        colors = ButtonDefaults.buttonColors(containerColor = TealPrimary),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("ai_tutor_submit_button"),
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("إرسال إلى المساعد الذكي")
                    }
                }
            }

            // 4. Response States
            when (val aiState = uiState.aiTutorState) {
                AiTutorUiState.Idle -> Unit
                AiTutorUiState.Loading, is AiTutorUiState.Streaming -> {
                    item {
                        RoundedSectionCard(containerColor = TealSoft.copy(alpha = 0.5f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                CircularProgressIndicator(color = TealPrimary, modifier = Modifier.size(28.dp), strokeWidth = 3.dp)
                                Column {
                                    Text("جاري التحليل والاستناد إلى الكتاب المحدد...", style = MaterialTheme.typography.titleSmall)
                                    val hint = if (aiState is AiTutorUiState.Streaming) {
                                        "تم استقبال ${aiState.partialChars} حرف من الشرح المهيكل"
                                    } else {
                                        "التحقق من المقتطفات المنهجية الرسمية"
                                    }
                                    Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
                is AiTutorUiState.Error -> {
                    item {
                        RoundedSectionCard(
                            containerColor = ErrorSurface,
                            borderColor = ErrorBorder,
                            modifier = Modifier.testTag("ai_tutor_error_card"),
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(Icons.Filled.ErrorOutline, contentDescription = null, tint = ErrorCoral)
                                Text("تعذر إكمال طلب المساعد الذكي", style = MaterialTheme.typography.titleMedium, color = ErrorCoral)
                            }
                            Spacer(Modifier.height(6.dp))
                            Text(aiState.message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface)
                            Spacer(Modifier.height(10.dp))
                            OutlinedButton(
                                onClick = { viewModel.askAiTutor(selectedMode, selectedSubjectCode, promptText) },
                                shape = RoundedCornerShape(12.dp),
                            ) {
                                Text("إعادة المحاولة")
                            }
                        }
                    }
                }
                is AiTutorUiState.Success -> {
                    val reply = aiState.reply
                    // Card A: Official Textbook Grounded Section
                    item {
                        RoundedSectionCard(
                            containerColor = SuccessSurface,
                            borderColor = SuccessBorder,
                            modifier = Modifier.testTag("ai_grounded_textbook_card"),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Icon(Icons.Filled.Verified, contentDescription = null, tint = SuccessEmerald, modifier = Modifier.size(18.dp))
                                    Text("المستند من الكتاب المنهجي المحدد", style = MaterialTheme.typography.titleSmall, color = SuccessEmerald)
                                }
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(reply.selectedBookTitle, style = MaterialTheme.typography.labelMedium, color = TealPrimary)
                            Spacer(Modifier.height(6.dp))
                            Text(reply.groundedTextbookQuote, style = MaterialTheme.typography.bodyMedium)
                        }
                    }

                    // Card B: AI Supplementary Explanation
                    item {
                        RoundedSectionCard(
                            containerColor = TealSoft.copy(alpha = 0.5f),
                            modifier = Modifier.testTag("ai_explanation_card"),
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Icon(Icons.Filled.AutoAwesome, contentDescription = null, tint = TealPrimary, modifier = Modifier.size(18.dp))
                                Text("الشرح والتبسيط الإضافي بالذكاء الاصطناعي", style = MaterialTheme.typography.titleSmall, color = TealPrimary)
                            }
                            Spacer(Modifier.height(6.dp))
                            Text(reply.aiExplanationAr, style = MaterialTheme.typography.bodyMedium)

                            if (reply.stepByStepPoints.isNotEmpty()) {
                                Spacer(Modifier.height(10.dp))
                                Text("خطوات الفهم والحل:", style = MaterialTheme.typography.labelLarge, color = TealPrimary)
                                Spacer(Modifier.height(4.dp))
                                reply.stepByStepPoints.forEachIndexed { idx, step ->
                                    Row(
                                        modifier = Modifier.padding(vertical = 3.dp),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.Top,
                                    ) {
                                        Surface(color = TealPrimary, shape = RoundedCornerShape(6.dp)) {
                                            Text(
                                                "${idx + 1}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onPrimary,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                            )
                                        }
                                        Text(step, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                                    }
                                }
                            }

                            if (!reply.generatedPracticeQuestionAr.isNullOrBlank()) {
                                Spacer(Modifier.height(12.dp))
                                Surface(
                                    color = MaterialTheme.colorScheme.surface,
                                    shape = RoundedCornerShape(14.dp),
                                    border = BorderStroke(1.dp, WarningBorder),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            Icon(Icons.Filled.Lightbulb, contentDescription = null, tint = WarningAmber, modifier = Modifier.size(16.dp))
                                            Text("سؤال تدريبي مولّد بالذكاء الاصطناعي (غير وزاري)", style = MaterialTheme.typography.labelMedium, color = WarningAmber)
                                        }
                                        Text(reply.generatedPracticeQuestionAr, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                                        if (!reply.generatedPracticeAnswerAr.isNullOrBlank()) {
                                            OutlinedButton(
                                                onClick = { showGeneratedAnswer = !showGeneratedAnswer },
                                                shape = RoundedCornerShape(10.dp),
                                            ) {
                                                Text(if (showGeneratedAnswer) "إخفاء خطوات الإجابة" else "عرض فكرة الحل التدريبي")
                                            }
                                            if (showGeneratedAnswer) {
                                                Text(reply.generatedPracticeAnswerAr, style = MaterialTheme.typography.bodySmall)
                                            }
                                        }
                                    }
                                }
                            }

                            Spacer(Modifier.height(10.dp))
                            Text(
                                reply.provenanceNoticeAr,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
            item { Spacer(Modifier.height(24.dp)) }
        }
    }
}
