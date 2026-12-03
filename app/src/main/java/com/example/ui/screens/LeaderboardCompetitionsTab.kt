package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.RocketLaunch
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.WorkspacePremium
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.core.designsystem.RoundedSectionCard
import com.example.data.local.QuizResultEntity
import com.example.domain.model.CompetitionCategory
import com.example.domain.model.CompetitionItem
import com.example.domain.model.GovernorateStanding
import com.example.domain.model.GradeStanding
import com.example.domain.model.StudentAccount
import com.example.ui.theme.ErrorBorder
import com.example.ui.theme.ErrorCoral
import com.example.ui.theme.ErrorSurface
import com.example.ui.theme.GoldMedal
import com.example.ui.theme.SuccessEmerald
import com.example.ui.theme.SuccessSurface
import com.example.ui.theme.TealPrimary
import com.example.ui.theme.TealSoft
import com.example.ui.theme.WarningAmber
import com.example.ui.theme.WarningSurface

data class AvatarPresetOption(
    val key: String,
    val labelAr: String,
    val icon: ImageVector,
    val tint: Color,
)

val leaderboardAvatarPresets = listOf(
    AvatarPresetOption("crest", "شعار التفوق", Icons.Filled.Shield, TealPrimary),
    AvatarPresetOption("falcon", "صقر الرافدين", Icons.Filled.AutoAwesome, GoldMedal),
    AvatarPresetOption("star", "نجم الوزارة", Icons.Filled.Star, SuccessEmerald),
    AvatarPresetOption("trophy", "كأس البطولة", Icons.Filled.EmojiEvents, GoldMedal),
    AvatarPresetOption("owl", "بومة المعرفة", Icons.Filled.School, TealPrimary),
    AvatarPresetOption("book", "كتاب المنهاج", Icons.AutoMirrored.Filled.MenuBook, SuccessEmerald),
    AvatarPresetOption("rocket", "انطلاقة القمة", Icons.Filled.RocketLaunch, TealPrimary),
)

@Composable
fun StudentAvatarBadge(
    avatarKey: String,
    avatarUri: String? = null,
    size: Dp = 44.dp,
    highlightColor: Color? = null,
) {
    val preset = leaderboardAvatarPresets.firstOrNull { it.key == avatarKey } ?: leaderboardAvatarPresets.first()
    val ringColor = highlightColor ?: preset.tint
    Surface(
        shape = CircleShape,
        color = ringColor.copy(alpha = 0.16f),
        border = BorderStroke(1.5.dp, ringColor.copy(alpha = 0.65f)),
        modifier = Modifier.size(size),
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
            if (!avatarUri.isNullOrBlank()) {
                AsyncImage(
                    model = avatarUri,
                    contentDescription = preset.labelAr,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize().clip(CircleShape),
                )
            } else {
                Icon(
                    imageVector = preset.icon,
                    contentDescription = preset.labelAr,
                    tint = ringColor,
                    modifier = Modifier.size(size * 0.54f),
                )
            }
        }
    }
}

@Composable
fun LeaderboardCompetitionsTab(
    account: StudentAccount,
    competitions: List<CompetitionItem>,
    interGovernorates: List<GovernorateStanding>,
    interGrades: List<GradeStanding>,
    onJoinCompetition: (CompetitionItem) -> Unit,
) {
    var selectedCategory by remember { mutableStateOf<CompetitionCategory?>(null) }
    val filteredComps = remember(competitions, selectedCategory) {
        if (selectedCategory == null) competitions else competitions.filter { it.category == selectedCategory }
    }

    LazyColumn(
        modifier = Modifier
            .widthIn(max = 640.dp)
            .fillMaxSize()
            .testTag("leaderboard_competitions_list"),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            @OptIn(ExperimentalLayoutApi::class)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                FilterChip(
                    selected = selectedCategory == null,
                    onClick = { selectedCategory = null },
                    label = { Text("الكل") },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = TealSoft,
                        selectedLabelColor = TealPrimary,
                    ),
                )
                CompetitionCategory.entries.forEach { cat ->
                    FilterChip(
                        selected = selectedCategory == cat,
                        onClick = { selectedCategory = cat },
                        label = { Text(cat.labelAr) },
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("competition_category_${cat.code}"),
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = TealSoft,
                            selectedLabelColor = TealPrimary,
                        ),
                    )
                }
            }
        }

        items(filteredComps, key = { it.code }) { comp ->
            RoundedSectionCard(
                borderColor = if (comp.joined) TealPrimary.copy(alpha = 0.55f) else MaterialTheme.colorScheme.outlineVariant,
                modifier = Modifier.testTag("competition_card_${comp.code}"),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Surface(color = TealSoft, shape = RoundedCornerShape(8.dp)) {
                        Text(
                            "${comp.category.labelAr} • ${comp.periodLabelAr}",
                            style = MaterialTheme.typography.labelSmall,
                            color = TealPrimary,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        )
                    }
                    Surface(color = GoldMedal.copy(alpha = 0.18f), shape = RoundedCornerShape(8.dp)) {
                        Text(
                            "+${comp.rewardPoints} نقطة",
                            style = MaterialTheme.typography.labelSmall,
                            color = WarningAmber,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text(comp.titleAr, style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(4.dp))
                Text(
                    comp.descriptionAr,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "المشاركون: ${comp.participantsCount} • صعوبة: ${comp.difficultyTier.labelAr}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Button(
                        onClick = { onJoinCompetition(comp) },
                        enabled = !comp.joined,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (comp.joined) SuccessEmerald else TealPrimary,
                        ),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("competition_join_${comp.code}"),
                    ) {
                        Text(if (comp.joined) "مشارك ✓" else "شارك الآن")
                    }
                }
            }
        }

        if (selectedCategory == null || selectedCategory == CompetitionCategory.INTER_GOVERNORATE) {
            item {
                RoundedSectionCard(modifier = Modifier.testTag("inter_governorate_standings_card")) {
                    Text("ترتيب دوري المحافظات العراقية", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(8.dp))
                    interGovernorates.take(8).forEach { gov ->
                        val isMine = gov.governorateAr == account.governorateAr
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp)
                                .background(
                                    if (isMine) TealSoft.copy(alpha = 0.6f) else Color.Transparent,
                                    RoundedCornerShape(8.dp),
                                )
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                "#${gov.rank}  ${gov.governorateAr}" + if (isMine) " (محافظتك)" else "",
                                style = MaterialTheme.typography.labelLarge,
                                color = if (isMine) TealPrimary else MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                "${gov.totalWeightedPoints} ن • دقة ${gov.avgAccuracyPercent}%",
                                style = MaterialTheme.typography.labelMedium,
                                color = TealPrimary,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }
            }
        }

        if (selectedCategory == null || selectedCategory == CompetitionCategory.INTER_GRADE) {
            item {
                RoundedSectionCard(modifier = Modifier.testTag("inter_grade_standings_card")) {
                    Text("ترتيب تحدي الصفوف (الموزون العادل)", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "يعتمد متوسط النقاط الموزونة والدقة حتى لا يطغى حجم صف على صف آخر.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(8.dp))
                    interGrades.forEach { gr ->
                        val isMine = gr.gradeCode == account.gradeCode
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp)
                                .background(
                                    if (isMine) TealSoft.copy(alpha = 0.6f) else Color.Transparent,
                                    RoundedCornerShape(8.dp),
                                )
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                "#${gr.rank}  ${gr.gradeAr}" + if (isMine) " (صفك)" else "",
                                style = MaterialTheme.typography.labelLarge,
                                color = if (isMine) TealPrimary else MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                "متوسط ${gr.avgWeightedPoints} ن • دقة ${gr.avgAccuracyPercent}%",
                                style = MaterialTheme.typography.labelMedium,
                                color = TealPrimary,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun LeaderboardIntegrityTab(
    quizResults: List<QuizResultEntity>,
) {
    LazyColumn(
        modifier = Modifier.widthIn(max = 640.dp).fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            RoundedSectionCard(
                containerColor = TealSoft.copy(alpha = 0.45f),
                borderColor = TealPrimary.copy(alpha = 0.4f),
                modifier = Modifier.testTag("leaderboard_anticheat_policy_card"),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(Icons.Filled.VerifiedUser, contentDescription = null, tint = TealPrimary)
                    Text("نظام منع الغش والتحقق على الخادم", style = MaterialTheme.typography.titleMedium, color = TealPrimary)
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    "• التحقق من صحة الإجابات واحتساب النقاط على الخادم وفق الدقة والصعوبة والاستمرارية.\n" +
                        "• منع تكرار احتساب نفس المحاولة بمفتاح عدم التكرار ومنع تحصيل نقاط زائفة بإعادة نفس الاختبار.\n" +
                        "• رصد السرعة غير المنطقية أو التلاعب بالنقاط وتعليق الحالات المشبوهة للمراجعة الإدارية.",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }

        item {
            Text("سجل التحقق من محاولات الاختبار (${quizResults.size})", style = MaterialTheme.typography.titleMedium)
        }

        if (quizResults.isEmpty()) {
            item {
                RoundedSectionCard {
                    Text(
                        "لم تكمل اختبارات بعد. عند إتمام أي اختبار يُسجَّل هنا مع حالة التحقق والنقاط الموثقة.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        } else {
            items(quizResults.take(25), key = { "${it.id}_${it.completedAt}" }) { r ->
                val isFlagged = r.antiCheatStatus == "FLAGGED" || r.antiCheatStatus == "REJECTED"
                val isRepeatCapped = r.antiCheatStatus == "REPEAT_CAPPED" || r.antiCheatStatus == "DUPLICATE_BLOCKED"
                val pillBg = when {
                    isFlagged -> ErrorSurface
                    isRepeatCapped -> WarningSurface
                    else -> SuccessSurface
                }
                val pillFg = when {
                    isFlagged -> ErrorCoral
                    isRepeatCapped -> WarningAmber
                    else -> SuccessEmerald
                }
                val statusLabel = when (r.antiCheatStatus) {
                    "FLAGGED" -> "معلق للمراجعة"
                    "REJECTED" -> "مستبعد"
                    "REPEAT_CAPPED" -> "تكرار بلا نقاط"
                    "DUPLICATE_BLOCKED" -> "مكرر محجوب"
                    else -> "موثق ✓"
                }
                RoundedSectionCard(borderColor = if (isFlagged) ErrorBorder else MaterialTheme.colorScheme.outlineVariant) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(r.titleAr, style = MaterialTheme.typography.titleSmall)
                            Text(
                                "${r.subjectAr} • دقة ${r.scorePercent}% • مدة ${r.durationSeconds}ث",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Surface(color = pillBg, shape = RoundedCornerShape(8.dp)) {
                                Text(
                                    statusLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = pillFg,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                )
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(
                                "+${r.pointsEarned} نقطة",
                                style = MaterialTheme.typography.labelLarge,
                                color = TealPrimary,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun LeaderboardIdentityDialog(
    initialAlias: String,
    initialAvatarKey: String,
    initialHideRealName: Boolean,
    onDismiss: () -> Unit,
    onSave: (aliasAr: String, avatarKey: String, hideRealName: Boolean) -> Unit,
) {
    var aliasText by remember { mutableStateOf(initialAlias) }
    var selectedAvatar by remember { mutableStateOf(initialAvatarKey) }
    var hideRealName by remember { mutableStateOf(initialHideRealName) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("هوية العرض في الترتيب العام") },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.verticalScroll(rememberScrollState()),
            ) {
                OutlinedTextField(
                    value = aliasText,
                    onValueChange = { aliasText = it },
                    label = { Text("الاسم المستعار أو اسم العرض المختار") },
                    placeholder = { Text("مثال: صقر بغداد العلمي") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("leaderboard_alias_input"),
                )
                Text("اختر الصورة الرمزية:", style = MaterialTheme.typography.labelLarge)
                @OptIn(ExperimentalLayoutApi::class)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    leaderboardAvatarPresets.forEach { preset ->
                        val isSelected = selectedAvatar == preset.key
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (isSelected) TealSoft else MaterialTheme.colorScheme.surfaceVariant,
                            border = BorderStroke(1.5.dp, if (isSelected) TealPrimary else Color.Transparent),
                            modifier = Modifier
                                .defaultMinSize(minHeight = 48.dp)
                                .clickable { selectedAvatar = preset.key }
                                .testTag("leaderboard_avatar_preset_${preset.key}"),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(preset.icon, contentDescription = preset.labelAr, tint = preset.tint, modifier = Modifier.size(18.dp))
                                Text(preset.labelAr, style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("إخفاء الاسم الحقيقي عند غياب اللقب", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                    Switch(checked = hideRealName, onCheckedChange = { hideRealName = it })
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(aliasText, selectedAvatar, hideRealName) },
                modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("leaderboard_identity_save_button"),
            ) {
                Text("حفظ")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("إلغاء") }
        },
    )
}
