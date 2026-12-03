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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.CardGiftcard
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.core.designsystem.RoundedSectionCard
import com.example.core.designsystem.TealCurvedHeader
import com.example.ui.MainUiState
import com.example.ui.MainViewModel
import com.example.ui.theme.GoldMedal
import com.example.ui.theme.SuccessEmerald
import com.example.ui.theme.SuccessSurface
import com.example.ui.theme.TealDark
import com.example.ui.theme.TealPrimary
import com.example.ui.theme.TealSoft
import com.example.ui.theme.WarningAmber
import com.example.ui.theme.WarningSurface

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AchievementsAndProgressScreen(
    uiState: MainUiState,
    viewModel: MainViewModel,
    onBack: () -> Unit,
    onOpenAnalytics: () -> Unit,
) {
    val summary = remember(
        uiState.account,
        uiState.quizResults,
        uiState.questionAttempts,
        uiState.completedLessons,
        uiState.favorites,
        uiState.claimedRewards,
    ) {
        viewModel.studentProgressSummary()
    }
    val level = summary.levelInfo

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        TealCurvedHeader(
            title = "الإنجازات والتقدم الدراسي",
            subtitle = "المستوى ${level.level} • ${level.titleAr}",
            onBackClick = onBack,
        )

        LazyColumn(
            modifier = Modifier.widthIn(max = 640.dp).fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // 1. Level & Study Streak Hero Banner
            item {
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    modifier = Modifier.fillMaxWidth().testTag("achievements_level_card"),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Brush.horizontalGradient(listOf(TealPrimary, TealDark)))
                            .padding(18.dp),
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Box(
                                        modifier = Modifier.size(48.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.2f)),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text("${level.level}", style = MaterialTheme.typography.headlineSmall, color = GoldMedal, fontWeight = FontWeight.Bold)
                                    }
                                    Column {
                                        Text("المستوى ${level.level}: ${level.titleAr}", style = MaterialTheme.typography.titleLarge, color = Color.White)
                                        Text("${level.currentXp} / ${level.nextLevelXp} نقطة خبرة (XP)", style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.85f))
                                    }
                                }
                                Surface(
                                    color = GoldMedal,
                                    shape = RoundedCornerShape(12.dp),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        Icon(Icons.Filled.LocalFireDepartment, contentDescription = null, tint = Color.Black, modifier = Modifier.size(16.dp))
                                        Text("${summary.streakDays} يوم", style = MaterialTheme.typography.labelLarge, color = Color.Black)
                                    }
                                }
                            }
                            LinearProgressIndicator(
                                progress = { level.progressFraction },
                                color = GoldMedal,
                                trackColor = Color.White.copy(alpha = 0.25f),
                                modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)),
                            )
                            Text(
                                "أطول سلسلة دراسة: ${summary.bestStreakDays} أيام • المجموع الكلي للنقاط: ${uiState.account.totalPoints}",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White.copy(alpha = 0.9f),
                            )
                        }
                    }
                }
            }

            // 2. Comprehensive 8-Metric Study Progress Summary
            item {
                RoundedSectionCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("سجل التقدم الدراسي الشامل", style = MaterialTheme.typography.titleMedium)
                        Button(
                            onClick = onOpenAnalytics,
                            colors = ButtonDefaults.buttonColors(containerColor = TealPrimary),
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        ) {
                            Text("مستوى المواد", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    FlowRow(
                        maxItemsInEachRow = 3,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        ProgressStatBox("الاختبارات", "${summary.totalQuizzes}", Modifier.weight(1f))
                        ProgressStatBox("معدل الدرجات", "${summary.averageScorePercent}%", Modifier.weight(1f))
                        ProgressStatBox("الوقت المستغرق", "${summary.totalStudyMinutes} د", Modifier.weight(1f))
                        ProgressStatBox("الإجابات الصحيحة", "${summary.totalCorrect}", Modifier.weight(1f))
                        ProgressStatBox("الأخطاء", "${summary.totalWrong}", Modifier.weight(1f))
                        ProgressStatBox("الدروس المكتملة", "${summary.completedLessonsCount}", Modifier.weight(1f))
                        ProgressStatBox("الأسئلة المفضلة", "${summary.favoriteQuestionsCount}", Modifier.weight(1f))
                        ProgressStatBox("إجمالي الأسئلة", "${summary.totalQuestionsAnswered}", Modifier.weight(1f))
                        ProgressStatBox("الشارات", "${summary.badges.count { it.isUnlocked }}/${summary.badges.size}", Modifier.weight(1f))
                    }
                }
            }

            // 3. Daily Challenges
            item {
                Text("التحديات اليومية", style = MaterialTheme.typography.titleLarge)
            }
            items(summary.dailyChallenges, key = { it.id }) { challenge ->
                RoundedSectionCard(
                    borderColor = if (challenge.isCompleted) SuccessEmerald else MaterialTheme.colorScheme.outlineVariant,
                    modifier = Modifier.testTag("daily_challenge_${challenge.id}"),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(challenge.titleAr, style = MaterialTheme.typography.titleSmall)
                            Text(challenge.descriptionAr, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Surface(color = TealSoft, shape = RoundedCornerShape(8.dp)) {
                            Text("+${challenge.xpReward} XP", style = MaterialTheme.typography.labelMedium, color = TealPrimary, modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp))
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    LinearProgressIndicator(
                        progress = { (challenge.currentProgress.toFloat() / challenge.targetProgress.coerceAtLeast(1)).coerceIn(0f, 1f) },
                        color = if (challenge.isCompleted) SuccessEmerald else TealPrimary,
                        trackColor = TealSoft,
                        modifier = Modifier.fillMaxWidth().height(7.dp).clip(RoundedCornerShape(4.dp)),
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("${challenge.currentProgress} / ${challenge.targetProgress}", style = MaterialTheme.typography.labelSmall)
                        when {
                            challenge.isClaimed -> Text("تم استلام المكافأة ✓", style = MaterialTheme.typography.labelSmall, color = SuccessEmerald, fontWeight = FontWeight.Bold)
                            challenge.isCompleted -> Button(
                                onClick = { viewModel.claimChallengeOrReward(challenge.id, "DAILY", challenge.xpReward) },
                                colors = ButtonDefaults.buttonColors(containerColor = SuccessEmerald),
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                            ) {
                                Text("استلام المكافأة", style = MaterialTheme.typography.labelSmall)
                            }
                            else -> Text("قيد الإنجاز", style = MaterialTheme.typography.labelSmall, color = WarningAmber)
                        }
                    }
                }
            }

            // 4. Weekly Goals
            item {
                Text("الأهداف الأسبوعية", style = MaterialTheme.typography.titleLarge)
            }
            items(summary.weeklyGoals, key = { it.id }) { goal ->
                RoundedSectionCard(borderColor = if (goal.isCompleted) TealPrimary else MaterialTheme.colorScheme.outlineVariant) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.weight(1f)) {
                            Icon(Icons.Filled.Flag, contentDescription = null, tint = TealPrimary, modifier = Modifier.size(18.dp))
                            Column {
                                Text(goal.titleAr, style = MaterialTheme.typography.titleSmall)
                                Text(goal.descriptionAr, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        Text("+${goal.xpReward} XP", style = MaterialTheme.typography.labelLarge, color = TealPrimary)
                    }
                    Spacer(Modifier.height(8.dp))
                    LinearProgressIndicator(
                        progress = { (goal.currentProgress.toFloat() / goal.targetProgress.coerceAtLeast(1)).coerceIn(0f, 1f) },
                        color = TealPrimary,
                        trackColor = TealSoft,
                        modifier = Modifier.fillMaxWidth().height(7.dp).clip(RoundedCornerShape(4.dp)),
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("${goal.currentProgress} / ${goal.targetProgress} ${goal.unitLabelAr}", style = MaterialTheme.typography.labelSmall)
                        when {
                            goal.isClaimed -> Text("مكتمل ومستلم ✓", style = MaterialTheme.typography.labelSmall, color = SuccessEmerald)
                            goal.isCompleted -> Button(
                                onClick = { viewModel.claimChallengeOrReward(goal.id, "WEEKLY", goal.xpReward) },
                                colors = ButtonDefaults.buttonColors(containerColor = TealPrimary),
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                            ) {
                                Text("استلام المكافأة", style = MaterialTheme.typography.labelSmall)
                            }
                            else -> Text("هدف أسبوعي مستمر", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }

            // 5. Achievement Badges
            item {
                Text("شارات الإنجاز", style = MaterialTheme.typography.titleLarge)
            }
            items(summary.badges.chunked(2)) { pair ->
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    pair.forEach { badge ->
                        RoundedSectionCard(
                            modifier = Modifier.weight(1f).testTag("badge_card_${badge.id}"),
                            containerColor = if (badge.isUnlocked) SuccessSurface.copy(alpha = 0.65f) else MaterialTheme.colorScheme.surface,
                            borderColor = if (badge.isUnlocked) SuccessEmerald else MaterialTheme.colorScheme.outlineVariant,
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(
                                    imageVector = if (badge.isUnlocked) Icons.Filled.Verified else Icons.Filled.Lock,
                                    contentDescription = null,
                                    tint = if (badge.isUnlocked) GoldMedal else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(22.dp),
                                )
                                Text(badge.titleAr, style = MaterialTheme.typography.titleSmall, maxLines = 1)
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(badge.descriptionAr, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(Modifier.height(6.dp))
                            Text(
                                if (badge.isUnlocked) "تم فتح الشارة ✓" else "${badge.currentProgress}/${badge.targetProgress}",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (badge.isUnlocked) SuccessEmerald else TealPrimary,
                            )
                        }
                    }
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
            }

            // 6. Educational Rewards
            item {
                Text("المكافآت التعليمية", style = MaterialTheme.typography.titleLarge)
            }
            items(summary.rewards, key = { it.id }) { reward ->
                RoundedSectionCard(
                    containerColor = if (reward.isClaimed) WarningSurface.copy(alpha = 0.65f) else MaterialTheme.colorScheme.surface,
                    borderColor = if (reward.isUnlocked) GoldMedal else MaterialTheme.colorScheme.outlineVariant,
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.weight(1f)) {
                            Icon(Icons.Filled.CardGiftcard, contentDescription = null, tint = GoldMedal)
                            Column {
                                Text(reward.titleAr, style = MaterialTheme.typography.titleSmall)
                                Text(reward.descriptionAr, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    if (reward.isClaimed) {
                        Surface(
                            color = TealSoft.copy(alpha = 0.6f),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                reward.rewardContentAr,
                                style = MaterialTheme.typography.bodySmall,
                                color = TealDark,
                                modifier = Modifier.padding(10.dp),
                            )
                        }
                    } else {
                        Button(
                            onClick = { viewModel.claimEducationalReward(reward) },
                            enabled = reward.isUnlocked,
                            colors = ButtonDefaults.buttonColors(containerColor = TealPrimary),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth().testTag("claim_reward_${reward.id}"),
                        ) {
                            Text(if (reward.isUnlocked) "فتح المكافأة الآن" else "مقفلة (${reward.costPoints} نقطة)")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ProgressStatBox(label: String, value: String, modifier: Modifier = Modifier) {
    Surface(
        color = TealSoft.copy(alpha = 0.55f),
        shape = RoundedCornerShape(12.dp),
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier.padding(vertical = 8.dp, horizontal = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(value, style = MaterialTheme.typography.titleMedium, color = TealPrimary, fontWeight = FontWeight.Bold)
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
    }
}
