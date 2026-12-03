package com.example.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Balance
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.designsystem.HeaderCircleAction
import com.example.core.designsystem.RoundedSectionCard
import com.example.core.designsystem.TealCurvedHeader
import com.example.domain.model.LeaderboardEntry
import com.example.domain.model.LeaderboardScope
import com.example.ui.MainUiState
import com.example.ui.MainViewModel
import com.example.ui.theme.BronzeMedal
import com.example.ui.theme.GoldMedal
import com.example.ui.theme.SilverMedal
import com.example.ui.theme.TealHeader
import com.example.ui.theme.TealPrimary
import com.example.ui.theme.TealSoft
import com.example.ui.theme.WarningAmber

@Composable
fun LeaderboardScreen(
    uiState: MainUiState,
    viewModel: MainViewModel,
    onOpenPrivacySettings: () -> Unit = {},
) {
    var activeSubTab by remember { mutableIntStateOf(0) } // 0 = الترتيب, 1 = المنافسات, 2 = النزاهة
    var showIdentityDialog by remember { mutableStateOf(false) }

    val scoped = remember(
        uiState.account,
        uiState.quizResults,
        uiState.leaderboardScope,
        uiState.leaderboardSubjectCode,
        uiState.remoteLeaderboardEntries,
    ) {
        viewModel.scopedLeaderboard()
    }
    val competitions = remember(
        uiState.account,
        uiState.quizResults,
        uiState.joinedCompetitionCodes,
        uiState.remoteCompetitions,
    ) {
        viewModel.competitionsList()
    }
    val interGovs = remember(uiState.account, uiState.remoteInterGovernorates) {
        viewModel.interGovernorateStandings()
    }
    val interGrades = remember(uiState.account, uiState.remoteInterGrades) {
        viewModel.interGradeStandings()
    }
    val studentSubjects = remember(uiState.catalogState, uiState.account.gradeCode, uiState.account.branchCode) {
        viewModel.subjectsForCurrentStudent()
    }

    if (showIdentityDialog) {
        LeaderboardIdentityDialog(
            initialAlias = uiState.account.displayAliasAr,
            initialAvatarKey = uiState.account.avatarPresetKey,
            initialHideRealName = uiState.account.hideNameOnLeaderboard,
            onDismiss = { showIdentityDialog = false },
            onSave = { alias, avatarKey, hideReal ->
                viewModel.updateLeaderboardIdentity(alias, avatarKey, hideReal)
                showIdentityDialog = false
            },
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        TealCurvedHeader(
            title = "ترتيب الطلاب",
            subtitle = scoped.cohortSummaryAr,
            trailingActions = {
                HeaderCircleAction(
                    icon = Icons.Filled.Refresh,
                    contentDescription = "تحديث الترتيب",
                    testTag = "leaderboard_refresh",
                    onClick = { viewModel.refreshLeaderboardAndCompetitions() },
                )
            },
        )

        // Sub-navigation pills: الترتيب | المنافسات | النزاهة
        Row(
            modifier = Modifier
                .widthIn(max = 640.dp)
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            listOf(
                Triple(0, "الترتيب", "leaderboard_tab_rankings"),
                Triple(1, "المنافسات", "leaderboard_tab_competitions"),
                Triple(2, "النزاهة والأمان", "leaderboard_tab_integrity"),
            ).forEach { (idx, label, tag) ->
                val selected = activeSubTab == idx
                FilterChip(
                    selected = selected,
                    onClick = { activeSubTab = idx },
                    label = { Text(label) },
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag(tag),
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = TealPrimary,
                        selectedLabelColor = Color.White,
                    ),
                )
            }
        }

        when (activeSubTab) {
            1 -> LeaderboardCompetitionsTab(
                account = uiState.account,
                competitions = competitions,
                interGovernorates = interGovs,
                interGrades = interGrades,
                onJoinCompetition = { viewModel.joinCompetition(it) },
            )
            2 -> LeaderboardIntegrityTab(quizResults = uiState.quizResults)
            else -> {
                val entries = scoped.entries
                val top3 = entries.take(3)
                val rest = entries.drop(3)
                val currentUserEntry = scoped.currentUserEntry

                LazyColumn(
                    modifier = Modifier
                        .widthIn(max = 640.dp)
                        .fillMaxSize()
                        .testTag("leaderboard_list"),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 104.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    // 6 Classifications Filter Strip
                    item {
                        LazyRow(
                            modifier = Modifier.testTag("leaderboard_scopes_row"),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            contentPadding = PaddingValues(vertical = 2.dp),
                        ) {
                            items(LeaderboardScope.entries) { scope ->
                                FilterChip(
                                    selected = uiState.leaderboardScope == scope,
                                    onClick = { viewModel.setLeaderboardScope(scope) },
                                    label = { Text(scope.labelAr) },
                                    modifier = Modifier
                                        .defaultMinSize(minHeight = 48.dp)
                                        .testTag("leaderboard_scope_${scope.name}"),
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = TealSoft,
                                        selectedLabelColor = TealPrimary,
                                    ),
                                )
                            }
                        }
                    }

                    // Subject sub-filter when scope == SUBJECT
                    if (uiState.leaderboardScope == LeaderboardScope.SUBJECT) {
                        item {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                item {
                                    FilterChip(
                                        selected = uiState.leaderboardSubjectCode == "ALL",
                                        onClick = { viewModel.setLeaderboardSubjectFilter("ALL") },
                                        label = { Text("كل المواد") },
                                        modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                                    )
                                }
                                items(studentSubjects, key = { it.code }) { subj ->
                                    FilterChip(
                                        selected = uiState.leaderboardSubjectCode == subj.code,
                                        onClick = { viewModel.setLeaderboardSubjectFilter(subj.code) },
                                        label = { Text(subj.nameAr) },
                                        modifier = Modifier
                                            .defaultMinSize(minHeight = 48.dp)
                                            .testTag("leaderboard_subject_${subj.code}"),
                                    )
                                }
                            }
                        }
                    }

                    // Current Student Pinned Rank & Avatar/Alias Customization Card
                    if (currentUserEntry != null) {
                        item {
                            RoundedSectionCard(
                                containerColor = TealSoft.copy(alpha = 0.52f),
                                borderColor = TealPrimary.copy(alpha = 0.45f),
                                modifier = Modifier.testTag("leaderboard_current_student_card"),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        modifier = Modifier.weight(1f),
                                    ) {
                                        StudentAvatarBadge(
                                            avatarKey = currentUserEntry.avatarKey,
                                            avatarUri = currentUserEntry.avatarUri,
                                            size = 48.dp,
                                            highlightColor = TealPrimary,
                                        )
                                        Column {
                                            Text(currentUserEntry.nameAr, style = MaterialTheme.typography.titleMedium, color = TealPrimary)
                                            Text(
                                                "ترتيبك #${currentUserEntry.rank} • ${currentUserEntry.weightedPoints} نقطة • دقة ${currentUserEntry.accuracyPercent}%",
                                                style = MaterialTheme.typography.bodySmall,
                                                fontWeight = FontWeight.SemiBold,
                                            )
                                        }
                                    }
                                    Surface(color = GoldMedal.copy(alpha = 0.22f), shape = RoundedCornerShape(10.dp)) {
                                        Text(
                                            "#${currentUserEntry.rank}",
                                            style = MaterialTheme.typography.titleLarge,
                                            color = WarningAmber,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                        )
                                    }
                                }
                                Spacer(Modifier.height(10.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Button(
                                        onClick = { showIdentityDialog = true },
                                        colors = ButtonDefaults.buttonColors(containerColor = TealPrimary),
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .defaultMinSize(minHeight = 48.dp)
                                            .testTag("leaderboard_edit_identity_button"),
                                    ) {
                                        Icon(Icons.Filled.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.size(6.dp))
                                        Text("اللقب والرمز")
                                    }
                                    OutlinedButton(
                                        onClick = onOpenPrivacySettings,
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier
                                            .defaultMinSize(minHeight = 48.dp)
                                            .testTag("leaderboard_privacy_settings_button"),
                                    ) {
                                        Icon(Icons.Filled.Security, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.size(4.dp))
                                        Text("الخصوصية")
                                    }
                                }
                            }
                        }
                    }

                    // Top 3 Podium
                    if (top3.isNotEmpty()) {
                        item {
                            RoundedSectionCard(modifier = Modifier.testTag("leaderboard_podium_card")) {
                                Image(
                                    painter = painterResource(id = R.drawable.img_trophy_banner_1796275507212),
                                    contentDescription = "كأس الترتيب",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(78.dp)
                                        .clip(RoundedCornerShape(16.dp)),
                                )
                                Spacer(Modifier.height(12.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceEvenly,
                                    verticalAlignment = Alignment.Bottom,
                                ) {
                                    val second = top3.getOrNull(1)
                                    val first = top3.getOrNull(0)
                                    val third = top3.getOrNull(2)
                                    if (second != null) PodiumColumn(second, SilverMedal, 72.dp, scoped.isCrossGradeWeighted, Modifier.weight(1f))
                                    if (first != null) PodiumColumn(first, GoldMedal, 98.dp, scoped.isCrossGradeWeighted, Modifier.weight(1f))
                                    if (third != null) PodiumColumn(third, BronzeMedal, 58.dp, scoped.isCrossGradeWeighted, Modifier.weight(1f))
                                }
                            }
                        }
                    }

                    // Cohort Fairness Rule Banner
                    item {
                        Surface(
                            color = TealHeader,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.fillMaxWidth().testTag("leaderboard_fairness_banner"),
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Icon(Icons.Filled.Balance, contentDescription = null, tint = GoldMedal)
                                Column {
                                    Text(
                                        text = if (scoped.isCrossGradeWeighted) {
                                            "ترتيب عام إضافي بالمعيار الموزون"
                                        } else {
                                            "فصل عادل للفئات الدراسية"
                                        },
                                        style = MaterialTheme.typography.labelLarge,
                                        color = GoldMedal,
                                    )
                                    Text(
                                        scoped.fairnessRuleAr,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = Color.White,
                                    )
                                }
                            }
                        }
                    }

                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("قائمة المتفوقين (${entries.size})", style = MaterialTheme.typography.titleMedium)
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                Icon(Icons.Filled.VerifiedUser, contentDescription = null, tint = TealPrimary, modifier = Modifier.size(16.dp))
                                Text("نتائج موثقة على الخادم", style = MaterialTheme.typography.labelSmall, color = TealPrimary)
                            }
                        }
                    }

                    items(rest, key = { "${it.rank}_${it.nameAr}_${it.isCurrentUser}" }) { entry ->
                        val pts = if (scoped.isCrossGradeWeighted) entry.weightedPoints else entry.points
                        RoundedSectionCard(
                            borderColor = if (entry.isCurrentUser) TealPrimary else MaterialTheme.colorScheme.outlineVariant,
                            containerColor = if (entry.isCurrentUser) TealSoft.copy(alpha = 0.55f) else MaterialTheme.colorScheme.surface,
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Text("#${entry.rank}", style = MaterialTheme.typography.titleMedium, color = TealPrimary)
                                    StudentAvatarBadge(
                                        avatarKey = entry.avatarKey,
                                        avatarUri = entry.avatarUri,
                                        size = 42.dp,
                                    )
                                    Column {
                                        Text(entry.nameAr, style = MaterialTheme.typography.titleSmall)
                                        Text(
                                            "${entry.governorateAr} • ${entry.gradeAr} (${entry.branchAr})",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(
                                        "$pts ن",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = TealPrimary,
                                        fontWeight = FontWeight.Bold,
                                    )
                                    Text(
                                        "دقة ${entry.accuracyPercent}% • ${entry.streakDays}ي",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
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
private fun PodiumColumn(
    entry: LeaderboardEntry,
    medalColor: Color,
    pedestalHeight: Dp,
    useWeighted: Boolean,
    modifier: Modifier = Modifier,
) {
    val pts = if (useWeighted) entry.weightedPoints else entry.points
    Column(
        modifier = modifier.padding(horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (entry.rank == 1) {
            Surface(color = GoldMedal, shape = RoundedCornerShape(10.dp)) {
                Text(
                    "المركز الأول",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.Black,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                )
            }
            Spacer(Modifier.height(6.dp))
        }
        StudentAvatarBadge(
            avatarKey = entry.avatarKey,
            avatarUri = entry.avatarUri,
            size = if (entry.rank == 1) 60.dp else 50.dp,
            highlightColor = medalColor,
        )
        Spacer(Modifier.height(6.dp))
        Text(entry.nameAr, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center, maxLines = 1)
        Text("$pts نقطة", style = MaterialTheme.typography.labelSmall, color = medalColor, fontWeight = FontWeight.Bold)
        Text("دقة ${entry.accuracyPercent}%", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(6.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(pedestalHeight)
                .clip(RoundedCornerShape(topStart = 14.dp, topEnd = 14.dp))
                .background(
                    Brush.verticalGradient(
                        colors = listOf(medalColor.copy(alpha = 0.28f), medalColor.copy(alpha = 0.08f))
                    )
                ),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = "${entry.rank}",
                style = MaterialTheme.typography.headlineSmall,
                color = medalColor,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}
