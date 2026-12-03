package com.example.core.designsystem

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Assessment
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.HourglassEmpty
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.filled.Quiz
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material.icons.outlined.Assessment
import androidx.compose.material.icons.outlined.EmojiEvents
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Quiz
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.domain.model.AsyncUiState
import com.example.domain.model.SubjectInfo
import com.example.ui.theme.ErrorBorder
import com.example.ui.theme.ErrorCoral
import com.example.ui.theme.ErrorSurface
import com.example.ui.theme.SuccessBorder
import com.example.ui.theme.SuccessEmerald
import com.example.ui.theme.SuccessSurface
import com.example.ui.theme.TealBorder
import com.example.ui.theme.TealDark
import com.example.ui.theme.TealHeader
import com.example.ui.theme.TealPrimary
import com.example.ui.theme.TealSoft
import com.example.ui.theme.WarningAmber
import com.example.ui.theme.WarningBorder
import com.example.ui.theme.WarningSurface

enum class BottomNavTab(
    val route: String,
    val labelAr: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String,
) {
    HOME("home", "الرئيسية", Icons.Filled.Home, Icons.Outlined.Home, "nav_home"),
    LEADERBOARD("leaderboard", "الترتيب", Icons.Filled.EmojiEvents, Icons.Outlined.EmojiEvents, "nav_leaderboard"),
    QUIZZES("quizzes", "الاختبارات", Icons.Filled.Quiz, Icons.Outlined.Quiz, "nav_quizzes"),
    RESULTS("results", "النتائج", Icons.Filled.Assessment, Icons.Outlined.Assessment, "nav_results"),
    BOOKS("textbooks/ALL", "الكتب", Icons.AutoMirrored.Filled.MenuBook, Icons.AutoMirrored.Outlined.MenuBook, "nav_books"),
}

@Composable
fun TealCurvedHeader(
    title: String,
    subtitle: String? = null,
    onBackClick: (() -> Unit)? = null,
    trailingActions: @Composable () -> Unit = {},
) {
    Surface(
        color = TealHeader,
        shape = RoundedCornerShape(bottomStart = 28.dp, bottomEnd = 28.dp),
        shadowElevation = 4.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.statusBars)
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f),
            ) {
                if (onBackClick != null) {
                    IconButton(
                        onClick = onBackClick,
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.16f))
                            .testTag("header_back_button"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "رجوع",
                            tint = Color.White,
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                }
                Column(modifier = Modifier.weight(1f, fill = false)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.headlineSmall,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (!subtitle.isNullOrBlank()) {
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.85f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                trailingActions()
            }
        }
    }
}

@Composable
fun HeaderCircleAction(
    icon: ImageVector,
    contentDescription: String,
    testTag: String,
    badgeCount: Int = 0,
    onClick: () -> Unit,
) {
    Box {
        IconButton(
            onClick = onClick,
            modifier = Modifier
                .size(44.dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.16f))
                .testTag(testTag),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = Color.White,
                modifier = Modifier.size(21.dp),
            )
        }
        if (badgeCount > 0) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .size(18.dp)
                    .clip(CircleShape)
                    .background(ErrorCoral),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = if (badgeCount > 9) "9+" else badgeCount.toString(),
                    color = Color.White,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}

@Composable
fun FloatingPillBottomBar(
    currentRoute: String,
    onSelectTab: (BottomNavTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 18.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            color = TealHeader,
            shape = RoundedCornerShape(34.dp),
            shadowElevation = 10.dp,
            modifier = Modifier.widthIn(max = 520.dp).fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 7.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BottomNavTab.entries.forEach { tab ->
                    val selected = currentRoute.startsWith(tab.route.substringBefore("/"))
                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(24.dp))
                            .background(if (selected) Color.White else Color.Transparent)
                            .clickable { onSelectTab(tab) }
                            .padding(horizontal = if (selected) 12.dp else 10.dp, vertical = 8.dp)
                            .testTag(tab.testTag),
                        contentAlignment = Alignment.Center,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(
                                imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                contentDescription = tab.labelAr,
                                tint = if (selected) TealHeader else Color.White.copy(alpha = 0.85f),
                                modifier = Modifier.size(21.dp),
                            )
                            if (selected) {
                                Text(
                                    text = tab.labelAr,
                                    color = TealHeader,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun RoundedSectionCard(
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.surface,
    borderColor: Color = MaterialTheme.colorScheme.outlineVariant,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Card(
        modifier = modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = containerColor),
        border = BorderStroke(1.dp, borderColor),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            content = content,
        )
    }
}

@Composable
fun SubjectCoverBannerCard(
    subject: SubjectInfo,
    badgeCountText: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isHumanities = subject.code in setOf("ISLAMIC", "ARABIC", "HISTORY", "GEOGRAPHY", "SOCIAL", "ECONOMICS", "KURDISH")
    val bgRes = if (isHumanities) {
        R.drawable.img_subject_humanities_1796275507299
    } else {
        R.drawable.img_subject_science_1796275507212
    }
    val tintOverlay = when (subject.code) {
        "ISLAMIC" -> Color(0xCC11362D)
        "ARABIC" -> Color(0xCC3B2613)
        "ENGLISH" -> Color(0xCC162B47)
        "MATHEMATICS" -> Color(0xCC3D280C)
        "PHYSICS" -> Color(0xCC14293D)
        "CHEMISTRY" -> Color(0xCC0E383C)
        "BIOLOGY" -> Color(0xCC123A24)
        else -> Color(0xCC133238)
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(132.dp)
            .clip(RoundedCornerShape(22.dp))
            .clickable(onClick = onClick)
            .testTag("subject_card_${subject.code}"),
    ) {
        Image(
            painter = painterResource(id = bgRes),
            contentDescription = subject.nameAr,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(tintOverlay.copy(alpha = 0.65f), tintOverlay.copy(alpha = 0.92f))
                    )
                ),
        )
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = subject.nameAr,
                style = MaterialTheme.typography.headlineMedium,
                color = Color.White,
                textAlign = TextAlign.Center,
            )
            if (subject.nameEn.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = subject.nameEn.uppercase().toCharArray().joinToString(" "),
                    style = MaterialTheme.typography.labelMedium,
                    color = Color.White.copy(alpha = 0.85f),
                    maxLines = 1,
                )
            }
        }
        Surface(
            color = Color.Black.copy(alpha = 0.55f),
            shape = RoundedCornerShape(10.dp),
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.25f)),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(12.dp),
        ) {
            Text(
                text = badgeCountText,
                style = MaterialTheme.typography.labelSmall,
                color = Color.White,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            )
        }
    }
}

@Composable
fun SuccessBanner(
    message: String?,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    AnimatedVisibility(
        visible = !message.isNullOrBlank(),
        enter = fadeIn(),
        exit = fadeOut(),
        modifier = modifier,
    ) {
        Surface(
            color = SuccessSurface,
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, SuccessBorder),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp)
                .clickable { onDismiss() }
                .testTag("success_banner"),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = SuccessEmerald)
                Text(
                    text = message.orEmpty(),
                    style = MaterialTheme.typography.labelLarge,
                    color = SuccessEmerald,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
fun OfflineStateBanner(
    hint: String = "انقطع الاتصال بالإنترنت • تعمل المنصة الآن من الفهرس المحلي المحفوظ.",
    onReconnect: () -> Unit,
) {
    Surface(
        color = WarningSurface,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, WarningBorder),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .testTag("offline_banner"),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(Icons.Filled.WifiOff, contentDescription = null, tint = WarningAmber)
            Text(
                text = hint,
                style = MaterialTheme.typography.bodySmall,
                color = WarningAmber,
                modifier = Modifier.weight(1f),
            )
            OutlinedButton(
                onClick = onReconnect,
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, WarningAmber),
            ) {
                Text("تحديث", color = WarningAmber, style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

@Composable
fun LoadingStateView(message: String = "جارٍ تحميل البيانات التعليمية الموثقة...") {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(32.dp)
            .testTag("state_loading_view"),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            CircularProgressIndicator(color = TealPrimary)
            Spacer(Modifier.height(14.dp))
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
fun EmptyStateView(
    title: String = "لا توجد عناصر حالياً",
    description: String = "جرّب تعديل خيارات التصفية أو إضافة عناصر جديدة.",
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    RoundedSectionCard(
        modifier = Modifier.padding(16.dp).testTag("state_empty_view"),
        borderColor = TealBorder,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(vertical = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                modifier = Modifier
                    .size(58.dp)
                    .clip(CircleShape)
                    .background(TealSoft),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Filled.HourglassEmpty, contentDescription = null, tint = TealPrimary, modifier = Modifier.size(30.dp))
            }
            Spacer(Modifier.height(12.dp))
            Text(title, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
            Spacer(Modifier.height(6.dp))
            Text(
                description,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            if (actionLabel != null && onAction != null) {
                Spacer(Modifier.height(14.dp))
                Button(
                    onClick = onAction,
                    colors = ButtonDefaults.buttonColors(containerColor = TealPrimary),
                    shape = RoundedCornerShape(14.dp),
                ) {
                    Text(actionLabel)
                }
            }
        }
    }
}

@Composable
fun ErrorRetryView(
    message: String,
    onRetry: () -> Unit,
    onUseOfflineCache: (() -> Unit)? = null,
) {
    RoundedSectionCard(
        modifier = Modifier.padding(16.dp).testTag("state_error_view"),
        containerColor = ErrorSurface,
        borderColor = ErrorBorder,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(Icons.Filled.ErrorOutline, contentDescription = null, tint = ErrorCoral, modifier = Modifier.size(40.dp))
            Spacer(Modifier.height(10.dp))
            Text("تعذر إتمام الاتصال", style = MaterialTheme.typography.titleMedium, color = ErrorCoral)
            Spacer(Modifier.height(6.dp))
            Text(message, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = onRetry,
                    colors = ButtonDefaults.buttonColors(containerColor = ErrorCoral),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.testTag("error_retry_button"),
                ) {
                    Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("إعادة المحاولة")
                }
                if (onUseOfflineCache != null) {
                    OutlinedButton(onClick = onUseOfflineCache, shape = RoundedCornerShape(12.dp)) {
                        Text("التصفح محلياً")
                    }
                }
            }
        }
    }
}

@Composable
fun ContentUnavailableCard(
    title: String = "المحتوى التفاعلي قيد التجهيز",
    reason: String,
    primaryActionLabel: String? = null,
    onPrimaryAction: (() -> Unit)? = null,
) {
    RoundedSectionCard(
        modifier = Modifier.testTag("state_unavailable_view"),
        containerColor = WarningSurface,
        borderColor = WarningBorder,
    ) {
        Row(
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(CircleShape)
                    .background(WarningAmber.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Filled.CloudOff, contentDescription = null, tint = WarningAmber)
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium, color = WarningAmber)
                Spacer(Modifier.height(4.dp))
                Text(reason, style = MaterialTheme.typography.bodyMedium)
                if (primaryActionLabel != null && onPrimaryAction != null) {
                    Spacer(Modifier.height(10.dp))
                    Button(
                        onClick = onPrimaryAction,
                        colors = ButtonDefaults.buttonColors(containerColor = TealPrimary),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Text(primaryActionLabel)
                    }
                }
            }
        }
    }
}

@Composable
fun <T> AsyncStateContainer(
    state: AsyncUiState<T>,
    onRetry: () -> Unit,
    onSwitchOffline: (() -> Unit)? = null,
    content: @Composable (T) -> Unit,
) {
    when (state) {
        is AsyncUiState.Loading -> LoadingStateView()
        is AsyncUiState.Empty -> EmptyStateView(title = state.title, description = state.message)
        is AsyncUiState.Offline -> OfflineStateBanner(hint = state.cachedHint, onReconnect = onRetry)
        is AsyncUiState.Error -> ErrorRetryView(
            message = state.message,
            onRetry = onRetry,
            onUseOfflineCache = onSwitchOffline,
        )
        is AsyncUiState.ContentUnavailable -> ContentUnavailableCard(title = state.title, reason = state.reason)
        is AsyncUiState.Success -> content(state.data)
    }
}
