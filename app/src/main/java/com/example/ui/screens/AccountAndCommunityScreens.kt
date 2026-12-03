package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.filled.WorkspacePremium
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.core.designsystem.EmptyStateView
import com.example.core.designsystem.HeaderCircleAction
import com.example.core.designsystem.RoundedSectionCard
import com.example.core.designsystem.TealCurvedHeader
import com.example.data.repository.IraqiEduRepository
import com.example.domain.engine.StudentProgressEngine
import com.example.domain.model.IraqiCurriculumRules
import com.example.domain.model.NetworkMode
import com.example.ui.MainUiState
import com.example.ui.MainViewModel
import com.example.ui.theme.ErrorBorder
import com.example.ui.theme.ErrorCoral
import com.example.ui.theme.ErrorSurface
import com.example.ui.theme.GoldMedal
import com.example.ui.theme.SuccessEmerald
import com.example.ui.theme.SuccessSurface
import com.example.ui.theme.TealPrimary
import com.example.ui.theme.TealSoft

@Composable
fun FavoritesScreen(
    uiState: MainUiState,
    viewModel: MainViewModel,
    onBack: () -> Unit,
    onOpenBooks: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        TealCurvedHeader(
            title = "المفضلة والمحفوظات",
            subtitle = "${uiState.favorites.size} عنصر محفوظ",
            onBackClick = onBack,
        )

        if (uiState.favorites.isEmpty()) {
            EmptyStateView(
                title = "قائمة المفضلة فارغة",
                description = "احفظ الكتب المنهجية أو الأوراق الوزارية بالضغط على علامة الحفظ للوصول السريع لاحقاً.",
                actionLabel = "تصفح مكتبة الكتب",
                onAction = onOpenBooks,
            )
        } else {
            LazyColumn(
                modifier = Modifier.widthIn(max = 640.dp).fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(uiState.favorites, key = { it.itemId }) { fav ->
                    RoundedSectionCard(modifier = Modifier.testTag("favorite_item_${fav.itemId}")) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f),
                            ) {
                                Icon(Icons.Filled.Bookmark, contentDescription = null, tint = GoldMedal)
                                Spacer(Modifier.width(10.dp))
                                Column {
                                    Text(fav.titleAr, style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        "${fav.itemType} • ${fav.subtitleAr}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            IconButton(
                                onClick = {
                                    viewModel.toggleFavorite(
                                        itemId = fav.itemId,
                                        itemType = fav.itemType,
                                        titleAr = fav.titleAr,
                                        subtitleAr = fav.subtitleAr,
                                        subjectCode = fav.subjectCode,
                                    )
                                },
                                modifier = Modifier.testTag("remove_fav_${fav.itemId}"),
                            ) {
                                Icon(Icons.Filled.Delete, contentDescription = "إزالة", tint = ErrorCoral)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SubscriptionsScreen(
    uiState: MainUiState,
    viewModel: MainViewModel,
    onBack: () -> Unit,
) {
    val plans = remember { viewModel.subscriptionPlans() }
    var codeInput by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        TealCurvedHeader(
            title = "اشتراكات PLUS",
            subtitle = if (uiState.account.isPlusSubscriber) "مفعل: ${uiState.account.plusPlanName}" else "خطط التفوق الدراسي",
            onBackClick = onBack,
        )

        LazyColumn(
            modifier = Modifier.widthIn(max = 620.dp).fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                RoundedSectionCard(
                    containerColor = if (uiState.account.isPlusSubscriber) SuccessSurface else TealSoft.copy(alpha = 0.6f),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Icon(
                            Icons.Filled.WorkspacePremium,
                            contentDescription = null,
                            tint = if (uiState.account.isPlusSubscriber) SuccessEmerald else GoldMedal,
                            modifier = Modifier.size(28.dp),
                        )
                        Column {
                            Text(
                                text = if (uiState.account.isPlusSubscriber) "حسابك مفعّل على ${uiState.account.plusPlanName}" else "حالتك الحالية: الخطة المجانية",
                                style = MaterialTheme.typography.titleMedium,
                            )
                            Text(
                                text = "يمكنك استخدام رمز التفعيل المعتمد: IRAQ-PLUS-2026",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            item {
                RoundedSectionCard {
                    Text("تفعيل ببطاقة أو رمز مسبق الدفع", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = codeInput,
                        onValueChange = { codeInput = it },
                        label = { Text("أدخل رمز التفعيل (مثال: IRAQ-PLUS-2026)") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth().testTag("subscription_code_input"),
                    )
                    Spacer(Modifier.height(10.dp))
                    Button(
                        onClick = { viewModel.redeemActivationCode(codeInput) },
                        colors = ButtonDefaults.buttonColors(containerColor = TealPrimary),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth().testTag("redeem_code_button"),
                    ) {
                        Text("تفعيل الرمز الآن")
                    }
                }
            }

            items(plans, key = { it.id }) { plan ->
                RoundedSectionCard(
                    borderColor = if (plan.badgeAr != null) GoldMedal else MaterialTheme.colorScheme.outlineVariant,
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column {
                            Text(plan.titleAr, style = MaterialTheme.typography.titleLarge)
                            Text(plan.durationAr, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(plan.priceIqd, style = MaterialTheme.typography.titleLarge, color = TealPrimary, fontWeight = FontWeight.Bold)
                            if (plan.badgeAr != null) {
                                Surface(color = GoldMedal, shape = RoundedCornerShape(8.dp)) {
                                    Text(plan.badgeAr, style = MaterialTheme.typography.labelSmall, color = Color.Black, modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp))
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    plan.featuresAr.forEach { feat ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(vertical = 3.dp),
                        ) {
                            Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = SuccessEmerald, modifier = Modifier.size(16.dp))
                            Text(feat, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Button(
                        onClick = { viewModel.activatePlan(plan) },
                        colors = ButtonDefaults.buttonColors(containerColor = TealPrimary),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth().testTag("activate_plan_${plan.id}"),
                    ) {
                        Text("اختيار ${plan.titleAr}")
                    }
                }
            }
        }
    }
}

@Composable
fun NotificationsScreen(
    uiState: MainUiState,
    viewModel: MainViewModel,
    onBack: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        TealCurvedHeader(
            title = "الإشعارات والتنبيهات",
            subtitle = "${uiState.unreadNotificationCount} إشعارات غير مقروءة",
            onBackClick = onBack,
            trailingActions = {
                HeaderCircleAction(
                    icon = Icons.Filled.DoneAll,
                    contentDescription = "تحديد الكل كمقروء",
                    testTag = "notifications_mark_all",
                    onClick = { viewModel.markAllNotificationsRead() },
                )
            },
        )

        if (uiState.notifications.isEmpty()) {
            EmptyStateView(
                title = "لا توجد إشعارات حالياً",
                description = "ستصلك هنا تنبيهات تحديثات المناهج والوزاريات ونتائج المنافسة.",
            )
        } else {
            LazyColumn(
                modifier = Modifier.widthIn(max = 640.dp).fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(uiState.notifications, key = { it.id }) { notif ->
                    RoundedSectionCard(
                        containerColor = if (notif.isRead) MaterialTheme.colorScheme.surface else TealSoft.copy(alpha = 0.45f),
                        borderColor = if (notif.isRead) MaterialTheme.colorScheme.outlineVariant else TealPrimary.copy(alpha = 0.5f),
                        onClick = { viewModel.markNotificationRead(notif.id) },
                        modifier = Modifier.testTag("notification_card_${notif.id}"),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Surface(color = TealSoft, shape = RoundedCornerShape(8.dp)) {
                                Text(notif.categoryAr, style = MaterialTheme.typography.labelSmall, color = TealPrimary, modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp))
                            }
                            Text(notif.timestampLabelAr, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(notif.titleAr, style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(2.dp))
                        Text(notif.bodyAr, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
fun ChatsScreen(
    uiState: MainUiState,
    viewModel: MainViewModel,
    onBack: () -> Unit,
    onOpenAiTutor: () -> Unit = {},
) {
    var activeThread by remember { mutableStateOf("curriculum_guide") }
    var draft by remember { mutableStateOf("") }
    val messages = remember(uiState.chatMessages, activeThread) {
        uiState.chatMessages.filter { it.threadId == activeThread }.sortedBy { it.id }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        TealCurvedHeader(
            title = "المحادثات والإرشاد",
            subtitle = "التواصل التعليمي والدعم الفني",
            onBackClick = onBack,
        )

        Column(
            modifier = Modifier
                .widthIn(max = 640.dp)
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 10.dp),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = activeThread == "curriculum_guide",
                    onClick = { activeThread = "curriculum_guide" },
                    label = { Text("مرشد المناهج العراقي") },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = TealSoft,
                        selectedLabelColor = TealPrimary,
                    ),
                )
                FilterChip(
                    selected = activeThread == "support",
                    onClick = { activeThread = "support" },
                    label = { Text("الدعم والاشتراكات") },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = TealSoft,
                        selectedLabelColor = TealPrimary,
                    ),
                )
            }
            OutlinedButton(
                onClick = onOpenAiTutor,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp).testTag("chats_open_ai_tutor_btn"),
            ) {
                Icon(Icons.Filled.AutoAwesome, contentDescription = null, tint = TealPrimary, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("فتح المساعد التعليمي الذكي الموثق بالكتاب")
            }

            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth().padding(vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(messages, key = { it.id }) { msg ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = if (msg.isFromStudent) Arrangement.Start else Arrangement.End,
                    ) {
                        Surface(
                            color = if (msg.isFromStudent) TealPrimary else MaterialTheme.colorScheme.surface,
                            shape = RoundedCornerShape(18.dp),
                            border = if (msg.isFromStudent) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.widthIn(max = 320.dp),
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text(
                                    msg.senderNameAr,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (msg.isFromStudent) Color.White.copy(alpha = 0.85f) else TealPrimary,
                                )
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    msg.messageAr,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = if (msg.isFromStudent) Color.White else MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    placeholder = { Text("اكتب استفسارك هنا...") },
                    singleLine = true,
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.weight(1f).testTag("chat_message_input"),
                )
                Button(
                    onClick = {
                        viewModel.sendChatMessage(activeThread, draft)
                        draft = ""
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = TealPrimary),
                    shape = CircleShape,
                    modifier = Modifier.size(50.dp).testTag("chat_send_button"),
                    contentPadding = PaddingValues(0.dp),
                ) {
                    Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "إرسال")
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProfileSettingsScreen(
    uiState: MainUiState,
    viewModel: MainViewModel,
    onBack: () -> Unit,
    onChangeStageGrade: () -> Unit,
    onOpenFavorites: () -> Unit,
    onOpenSubscriptions: () -> Unit,
    onOpenNotifications: () -> Unit,
    onOpenChats: () -> Unit,
    onOpenAchievements: () -> Unit = {},
    onLoggedOut: () -> Unit,
) {
    var nameEdit by remember(uiState.account.nameAr) { mutableStateOf(uiState.account.nameAr) }
    var govEdit by remember(uiState.account.governorateAr) { mutableStateOf(uiState.account.governorateAr) }
    var showDeleteDataDialog by remember { mutableStateOf(false) }
    var showResetProgressDialog by remember { mutableStateOf(false) }
    var showPrivacyPolicyDialog by remember { mutableStateOf(false) }
    var showAboutDeveloperDialog by remember { mutableStateOf(false) }
    var deleteConfirmChecked by remember { mutableStateOf(false) }
    val uriHandler = LocalUriHandler.current

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
        onResult = { uri: Uri? ->
            uri?.let {
                viewModel.updateProfile(nameEdit, govEdit, avatarUri = it.toString())
            }
        },
    )

    val stageLabel = when (uiState.account.stageCode) {
        "PRIMARY" -> "المرحلة الابتدائية"
        "INTERMEDIATE" -> "المرحلة المتوسطة"
        else -> "المرحلة الإعدادية"
    }
    val gradeLabel = IraqiEduRepository.gradeLabelForCode(uiState.account.gradeCode)
    val branchLabel = IraqiEduRepository.branchLabelForCode(uiState.account.branchCode)
    val maskedPhone = remember(uiState.account.phoneNumber) {
        StudentProgressEngine.maskPhone(uiState.account.phoneNumber)
    }
    val progressSummary = remember(
        uiState.account,
        uiState.quizResults,
        uiState.questionAttempts,
        uiState.completedLessons,
        uiState.favorites,
        uiState.claimedRewards,
    ) {
        viewModel.studentProgressSummary()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        TealCurvedHeader(
            title = "الملف الشخصي والإعدادات",
            subtitle = if (uiState.account.phoneNumber.isNotBlank()) maskedPhone else uiState.account.email,
            onBackClick = onBack,
        )

        Column(
            modifier = Modifier
                .widthIn(max = 620.dp)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // 1. Minimal Student Profile (7 required fields only)
            RoundedSectionCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    StudentAvatarBox(avatarUri = uiState.account.avatarUri, modifier = Modifier.size(64.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(uiState.account.nameAr, style = MaterialTheme.typography.titleLarge)
                        Text(
                            "$stageLabel • $gradeLabel • $branchLabel",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            "${uiState.account.governorateAr} • ${uiState.account.academicYear}",
                            style = MaterialTheme.typography.labelSmall,
                            color = TealPrimary,
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    OutlinedButton(
                        onClick = {
                            photoPickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        modifier = Modifier.testTag("profile_pick_photo_button"),
                    ) {
                        Icon(Icons.Filled.PhotoCamera, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("اختيار صورة", style = MaterialTheme.typography.labelSmall)
                    }
                    FilterChip(
                        selected = uiState.account.avatarUri == "preset:crest",
                        onClick = { viewModel.updateProfile(nameEdit, govEdit, avatarUri = "preset:crest") },
                        label = { Text("شعار المنصة") },
                    )
                    FilterChip(
                        selected = uiState.account.avatarUri == "preset:star",
                        onClick = { viewModel.updateProfile(nameEdit, govEdit, avatarUri = "preset:star") },
                        label = { Text("نجمة التميز") },
                    )
                    FilterChip(
                        selected = uiState.account.avatarUri == "preset:book",
                        onClick = { viewModel.updateProfile(nameEdit, govEdit, avatarUri = "preset:book") },
                        label = { Text("كتاب") },
                    )
                }

                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = nameEdit,
                    onValueChange = { nameEdit = it },
                    label = { Text("اسم الطالب") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().testTag("profile_name_input"),
                )
                Spacer(Modifier.height(8.dp))
                Text("المحافظة:", style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.height(4.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    IraqiCurriculumRules.governorates.forEach { gov ->
                        FilterChip(
                            selected = govEdit == gov,
                            onClick = { govEdit = gov },
                            label = { Text(gov) },
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { viewModel.updateProfile(nameEdit, govEdit) },
                        colors = ButtonDefaults.buttonColors(containerColor = TealPrimary),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f).testTag("profile_save_button"),
                    ) {
                        Text("حفظ التعديلات")
                    }
                    OutlinedButton(
                        onClick = onChangeStageGrade,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f).testTag("profile_change_grade_button"),
                    ) {
                        Icon(Icons.Filled.School, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("الصف والفرع")
                    }
                }
            }

            // 2. Achievements, Level & Study Progress Quick Summary Card
            RoundedSectionCard(
                containerColor = TealSoft.copy(alpha = 0.5f),
                onClick = onOpenAchievements,
                modifier = Modifier.testTag("profile_achievements_card"),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Filled.EmojiEvents, contentDescription = null, tint = GoldMedal)
                        Column {
                            Text(
                                "المستوى ${progressSummary.levelInfo.level}: ${progressSummary.levelInfo.titleAr}",
                                style = MaterialTheme.typography.titleMedium,
                            )
                            Text(
                                "سلسلة ${progressSummary.streakDays} أيام • ${progressSummary.badges.count { it.isUnlocked }}/${progressSummary.badges.size} شارات • ${progressSummary.completedLessonsCount} درس مكتمل",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    Text("التفاصيل", style = MaterialTheme.typography.labelLarge, color = TealPrimary)
                }
            }

            // 3. Quick Links to Account Sections
            RoundedSectionCard {
                Text("أقسام حسابك", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                FlowRow(
                    maxItemsInEachRow = 2,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    OutlinedButton(onClick = onOpenAchievements, modifier = Modifier.weight(1f).testTag("profile_achievements_btn")) {
                        Icon(Icons.Filled.EmojiEvents, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("الإنجازات والشارات")
                    }
                    OutlinedButton(onClick = onOpenFavorites, modifier = Modifier.weight(1f).testTag("profile_favorites_btn")) {
                        Icon(Icons.Filled.Bookmark, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("المفضلة")
                    }
                    OutlinedButton(onClick = onOpenSubscriptions, modifier = Modifier.weight(1f).testTag("profile_plus_btn")) {
                        Icon(Icons.Filled.WorkspacePremium, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("PLUS")
                    }
                    OutlinedButton(onClick = onOpenNotifications, modifier = Modifier.weight(1f).testTag("profile_notif_btn")) {
                        Icon(Icons.Filled.Notifications, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("الإشعارات")
                    }
                    OutlinedButton(onClick = onOpenChats, modifier = Modifier.weight(1f).testTag("profile_chats_btn")) {
                        Icon(Icons.AutoMirrored.Filled.Chat, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("المحادثات")
                    }
                }
            }

            // 4. Student & Minor Privacy Controls + Data Deletion (PROMPT 05)
            RoundedSectionCard(borderColor = TealPrimary.copy(alpha = 0.35f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Filled.Security, contentDescription = null, tint = TealPrimary)
                    Text("الخصوصية وحماية بيانات الطلبة القاصرين", style = MaterialTheme.typography.titleMedium)
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    "لا تظهر أرقام الهواتف أو البريد أو البيانات الخاصة في الترتيب العام مطلقاً، ولا نجمع أي معلومات شخصية غير ضرورية.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("إخفاء الاسم الحقيقي في الترتيب العام", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "يعرض لقباً مجهولاً (طالب متفوق #...) لحماية القاصرين",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = uiState.account.hideNameOnLeaderboard,
                        onCheckedChange = { enabled ->
                            viewModel.updatePrivacySettings(
                                hideNameOnLeaderboard = enabled,
                                minorPrivacyEnabled = uiState.account.isMinorPrivacyEnabled,
                            )
                        },
                        modifier = Modifier.testTag("privacy_hide_name_switch"),
                    )
                }
                Spacer(Modifier.height(10.dp))
                Surface(
                    color = TealSoft.copy(alpha = 0.45f),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("ملخص بياناتك المحفوظة حالياً:", style = MaterialTheme.typography.labelLarge, color = TealPrimary)
                        Text(
                            "الاختبارات: ${progressSummary.totalQuizzes} • الدروس المكتملة: ${progressSummary.completedLessonsCount} • المفضلة: ${uiState.favorites.size}",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { showResetProgressDialog = true },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f).testTag("reset_progress_button"),
                    ) {
                        Text("تصفير التقدم فقط", style = MaterialTheme.typography.labelMedium)
                    }
                    Button(
                        onClick = {
                            deleteConfirmChecked = false
                            showDeleteDataDialog = true
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = ErrorCoral),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f).testTag("delete_account_button"),
                    ) {
                        Text("حذف الحساب والبيانات", style = MaterialTheme.typography.labelMedium)
                    }
                }
                Spacer(Modifier.height(8.dp))
                OutlinedButton(
                    onClick = { showPrivacyPolicyDialog = true },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("open_privacy_policy_button"),
                ) {
                    Icon(Icons.Filled.Security, contentDescription = null, modifier = Modifier.size(16.dp), tint = TealPrimary)
                    Spacer(Modifier.width(6.dp))
                    Text("عرض سياسة الخصوصية وحماية الطلبة", color = TealPrimary)
                }
                Spacer(Modifier.height(8.dp))
                OutlinedButton(
                    onClick = { showAboutDeveloperDialog = true },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("open_about_developer_button"),
                ) {
                    Icon(Icons.Filled.Info, contentDescription = null, modifier = Modifier.size(16.dp), tint = TealPrimary)
                    Spacer(Modifier.width(6.dp))
                    Text("عن المطوّر وحقوق الملكية", color = TealPrimary)
                }
            }

            // 5. Theme & Network/Error UX State Controls
            RoundedSectionCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Filled.DarkMode, contentDescription = null, tint = TealPrimary)
                        Text("الوضع الداكن", style = MaterialTheme.typography.titleMedium)
                    }
                    Switch(
                        checked = uiState.account.darkMode,
                        onCheckedChange = { viewModel.setDarkMode(it) },
                        modifier = Modifier.testTag("dark_mode_switch"),
                    )
                }

                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Filled.Wifi, contentDescription = null, tint = TealPrimary)
                    Text("حالة الاتصال بالشبكة", style = MaterialTheme.typography.titleSmall)
                }
                Spacer(Modifier.height(8.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    NetworkMode.entries.forEach { mode ->
                        FilterChip(
                            selected = uiState.account.networkMode == mode,
                            onClick = { viewModel.setNetworkMode(mode) },
                            label = { Text(mode.labelAr) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = TealSoft,
                                selectedLabelColor = TealPrimary,
                            ),
                            modifier = Modifier.testTag("network_mode_${mode.name}"),
                        )
                    }
                }

                Spacer(Modifier.height(14.dp))
                var syncUrlEdit by remember(uiState.account.syncServerUrl) {
                    mutableStateOf(uiState.account.syncServerUrl)
                }
                Text("مزامنة خادم المناهج و OCR", style = MaterialTheme.typography.titleSmall)
                uiState.account.lastSyncedAtLabel?.let { syncedAt ->
                    Text(
                        "آخر مزامنة ناجحة: $syncedAt",
                        style = MaterialTheme.typography.labelSmall,
                        color = TealPrimary,
                    )
                }
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(
                    value = syncUrlEdit,
                    onValueChange = { syncUrlEdit = it },
                    label = { Text("رابط الخادم (REST API)") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().testTag("sync_server_url_input"),
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { viewModel.setSyncServerUrl(syncUrlEdit) },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f).height(48.dp).testTag("sync_save_url_button"),
                    ) {
                        Text("حفظ الرابط")
                    }
                    Button(
                        onClick = {
                            viewModel.setSyncServerUrl(syncUrlEdit)
                            viewModel.syncWithBackendNow()
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = TealPrimary),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f).height(48.dp).testTag("sync_now_button"),
                    ) {
                        Text("مزامنة الآن")
                    }
                }
            }

            OutlinedButton(
                onClick = { viewModel.logout(onLoggedOut) },
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, ErrorCoral),
                modifier = Modifier.fillMaxWidth().height(48.dp).testTag("profile_logout_button"),
            ) {
                Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null, tint = ErrorCoral)
                Spacer(Modifier.width(8.dp))
                Text("تسجيل الخروج", color = ErrorCoral)
            }
            Spacer(Modifier.height(20.dp))
        }
    }

    if (showResetProgressDialog) {
        AlertDialog(
            onDismissRequest = { showResetProgressDialog = false },
            title = { Text("تصفير التقدم الدراسي") },
            text = {
                Text("سيتم حذف سجل الاختبارات والدرجات والأخطاء والدروس المكتملة فقط، مع الاحتفاظ بحسابك الشخصي.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.resetStudentProgressOnly()
                        showResetProgressDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ErrorCoral),
                ) {
                    Text("تأكيد التصفير")
                }
            },
            dismissButton = {
                TextButton(onClick = { showResetProgressDialog = false }) { Text("إلغاء") }
            },
        )
    }

    if (showDeleteDataDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteDataDialog = false },
            title = { Text("طلب حذف الحساب والبيانات نهائياً") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "وفق سياسة الخصوصية وحماية الطلبة، سيؤدي هذا الإجراء إلى الحذف النهائي والفوري لرقم الهاتف وبيانات الحساب والدرجات والإجابات والدروس المكتملة والمفضلة من الجهاز.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            checked = deleteConfirmChecked,
                            onCheckedChange = { deleteConfirmChecked = it },
                            modifier = Modifier.testTag("confirm_delete_checkbox"),
                        )
                        Text("أفهم أن الحذف نهائي ولا يمكن التراجع عنه", style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteDataDialog = false
                        viewModel.deleteAccountAndAllData(onDeleted = onLoggedOut)
                    },
                    enabled = deleteConfirmChecked,
                    colors = ButtonDefaults.buttonColors(containerColor = ErrorCoral),
                    modifier = Modifier.testTag("confirm_delete_account_button"),
                ) {
                    Text("حذف نهائي الآن")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteDataDialog = false }) { Text("إلغاء") }
            },
        )
    }

    if (showPrivacyPolicyDialog) {
        AlertDialog(
            onDismissRequest = { showPrivacyPolicyDialog = false },
            title = { Text("سياسة الخصوصية وحماية الطلبة") },
            text = {
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                ) {
                    Text(
                        "• الحد الأدنى من البيانات: يقتصر الحفظ على الاسم المختار، المحافظة، المرحلة والصف والفرع، وسجل الاختبارات التعليمية.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Text(
                        "• حماية القاصرين: لا تُعرض أرقام الهواتف أو البريد في الترتيب العام مطلقاً، ويُعتمد لقب مستعار آمن افتراضياً.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Text(
                        "• أذونات النظام: لا يطلب التطبيق أذونات وصول للتخزين؛ اختيار الصورة يتم عبر أداة النظام الآمنة Android Photo Picker فقط.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Text(
                        "• الحذف الفوري: يحق للطالب تصفير تقدمه أو حذف حسابه وجميع بياناته نهائياً في أي وقت من الإعدادات.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = { showPrivacyPolicyDialog = false },
                    modifier = Modifier.testTag("privacy_policy_close_button"),
                ) {
                    Text("فهمت")
                }
            },
        )
    }

    if (showAboutDeveloperDialog) {
        val developerLinks = listOf(
            "GitHub" to "https://github.com/alaamohammed864",
            "LinkedIn" to "https://www.linkedin.com/in/alaa-mohammed-saleh-72a52833a",
            "Telegram" to "https://t.me/a19952alaa",
            "YouTube" to "https://www.youtube.com/@alaa-bc8dc",
            "Facebook" to "https://www.facebook.com/alaa199516",
            "Instagram" to "https://www.instagram.com/alaamohammmadsalih/",
            "TikTok" to "https://www.tiktok.com/@alaa.mohammed026",
            "X (Twitter)" to "https://x.com/ArtherAlfred",
            "Snapchat" to "https://www.snapchat.com/add/alaamohammedsil",
            "GrabCAD" to "https://grabcad.com/alaa.mohaamed-1",
            "علاء للمعلوماتية" to "https://ala5684.blogspot.com/",
            "Hot Games" to "https://hotgames35273456.wordpress.com/",
            "Centrifugal Pump Academy" to "https://centrifugal-pump-academy.vercel.app/",
            "Pump Academy GitHub" to "https://github.com/alaamohammed864/Centrifugal-Pump-Academy",
        )
        AlertDialog(
            onDismissRequest = { showAboutDeveloperDialog = false },
            title = { Text("عن المطوّر — علاء محمد صالح") },
            text = {
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                ) {
                    Text(
                        "علاء محمد صالح — مهندس مواد ومطوّر تطبيقات ومنصات رقمية من العراق – البصرة.",
                        style = MaterialTheme.typography.titleSmall,
                        color = TealPrimary,
                    )
                    Text(
                        "مهتم بتطوير التطبيقات التعليمية والهندسية، والبرمجة، والذكاء الاصطناعي، والمحاكاة ثلاثية الأبعاد، وبناء الحلول الرقمية التفاعلية لخدمة التعليم والهندسة وتسهيل الوصول إلى المعلومات.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Text(
                        "الحسابات والمشاريع الرسمية:",
                        style = MaterialTheme.typography.labelLarge,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        developerLinks.forEach { (label, url) ->
                            OutlinedButton(
                                onClick = { runCatching { uriHandler.openUri(url) } },
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                            ) {
                                Icon(Icons.Filled.Public, contentDescription = null, modifier = Modifier.size(14.dp), tint = TealPrimary)
                                Spacer(Modifier.width(4.dp))
                                Text(label, style = MaterialTheme.typography.labelSmall, color = TealPrimary)
                            }
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "© 2026 علاء محمد صالح – جميع الحقوق محفوظة. هذه المنصة ومحتوياتها البرمجية من أعمال المطوّر، ولا يجوز إعادة نشرها أو استغلالها تجارياً دون إذن.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = { showAboutDeveloperDialog = false },
                    modifier = Modifier.testTag("about_developer_close_button"),
                ) {
                    Text("إغلاق")
                }
            },
        )
    }
}

@Composable
fun StudentAvatarBox(avatarUri: String?, modifier: Modifier = Modifier) {
    Surface(
        shape = CircleShape,
        color = TealSoft,
        border = BorderStroke(1.5.dp, TealPrimary.copy(alpha = 0.45f)),
        modifier = modifier,
    ) {
        when {
            avatarUri == "preset:crest" -> {
                Image(
                    painter = painterResource(id = R.drawable.ic_app_crest_official),
                    contentDescription = "صورة الطالب الشخصية",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize().clip(CircleShape),
                )
            }
            avatarUri == "preset:star" -> {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                    Icon(Icons.Filled.Star, contentDescription = "صورة الطالب الشخصية", tint = GoldMedal, modifier = Modifier.size(32.dp))
                }
            }
            avatarUri == "preset:book" -> {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                    Icon(Icons.AutoMirrored.Filled.MenuBook, contentDescription = "صورة الطالب الشخصية", tint = TealPrimary, modifier = Modifier.size(30.dp))
                }
            }
            !avatarUri.isNullOrBlank() -> {
                AsyncImage(
                    model = avatarUri,
                    contentDescription = "صورة الطالب الشخصية",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize().clip(CircleShape),
                )
            }
            else -> {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                    Icon(Icons.Filled.Person, contentDescription = "صورة الطالب الشخصية", tint = TealPrimary, modifier = Modifier.size(30.dp))
                }
            }
        }
    }
}
