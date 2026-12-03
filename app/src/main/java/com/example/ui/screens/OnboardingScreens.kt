package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.School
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
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.designsystem.RoundedSectionCard
import com.example.core.designsystem.TealCurvedHeader
import com.example.domain.model.IraqiCurriculumRules
import com.example.ui.MainUiState
import com.example.ui.MainViewModel
import com.example.ui.theme.ErrorBorder
import com.example.ui.theme.ErrorCoral
import com.example.ui.theme.ErrorSurface
import com.example.ui.theme.TealDark
import com.example.ui.theme.TealPrimary
import com.example.ui.theme.TealSoft
import com.example.ui.theme.WarningAmber
import com.example.ui.theme.WarningSurface
import kotlinx.coroutines.delay

@Composable
fun SplashScreen(
    uiState: MainUiState,
    onContinueToLogin: () -> Unit,
    onContinueToHome: () -> Unit,
) {
    LaunchedEffect(uiState.account.isLoggedIn, uiState.account.hasCompletedOnboarding) {
        delay(1100)
        if (uiState.account.isLoggedIn && uiState.account.hasCompletedOnboarding) {
            onContinueToHome()
        } else {
            onContinueToLogin()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(TealPrimary, TealDark)
                )
            )
            .windowInsetsPadding(WindowInsets.statusBars)
            .padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier.widthIn(max = 460.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Surface(
                shape = RoundedCornerShape(30.dp),
                color = Color.White.copy(alpha = 0.14f),
                border = BorderStroke(1.5.dp, Color.White.copy(alpha = 0.28f)),
                modifier = Modifier.size(116.dp),
            ) {
                Image(
                    painter = painterResource(id = R.drawable.ic_app_crest_official),
                    contentDescription = "شعار منصة التعليم العراقية",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(30.dp)),
                )
            }
            Spacer(Modifier.height(24.dp))
            Text(
                text = "منصة التعليم العراقية",
                style = MaterialTheme.typography.displaySmall,
                color = Color.White,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = "IRAQI EDUCATION PLATFORM",
                style = MaterialTheme.typography.labelLarge,
                color = Color.White.copy(alpha = 0.85f),
            )
            Spacer(Modifier.height(14.dp))
            Text(
                text = "المناهج الرسمية • الوزاريات 2016–2025 • الاختبارات التفاعلية",
                style = MaterialTheme.typography.bodyMedium,
                color = Color.White.copy(alpha = 0.9f),
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(32.dp))
            CircularProgressIndicator(
                color = Color.White,
                modifier = Modifier.size(30.dp),
                strokeWidth = 3.dp,
            )
            Spacer(Modifier.height(18.dp))
            TextButton(
                onClick = {
                    if (uiState.account.isLoggedIn && uiState.account.hasCompletedOnboarding) {
                        onContinueToHome()
                    } else {
                        onContinueToLogin()
                    }
                },
                modifier = Modifier.testTag("splash_continue_button"),
            ) {
                Text("دخول فوري", color = Color.White)
            }
        }
    }
}

private enum class LoginAuthTab(val labelAr: String) {
    OTP("رمز التحقق OTP"),
    PASSWORD("كلمة المرور"),
    RECOVERY("استعادة الحساب"),
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LoginScreen(
    uiState: MainUiState,
    viewModel: MainViewModel,
    onLoginSuccess: () -> Unit,
    onNeedsOnboarding: () -> Unit,
    onNavigateToRegister: () -> Unit,
) {
    var activeTab by remember { mutableStateOf(LoginAuthTab.OTP) }
    var identifier by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var otpCode by remember { mutableStateOf("") }
    var newRecoveryPassword by remember { mutableStateOf("") }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        TealCurvedHeader(
            title = "تسجيل الدخول",
            subtitle = "الدخول بالهاتف، رمز OTP، أو استعادة الحساب",
        )
        Column(
            modifier = Modifier
                .widthIn(max = 560.dp)
                .fillMaxWidth()
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Image(
                painter = painterResource(id = R.drawable.img_hero_banner_1796275506044),
                contentDescription = "بنر منصة التعليم العراقية",
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(145.dp)
                    .clip(RoundedCornerShape(22.dp)),
            )

            RoundedSectionCard {
                Text("طريقة الدخول", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    LoginAuthTab.entries.forEach { tab ->
                        FilterChip(
                            selected = activeTab == tab,
                            onClick = {
                                activeTab = tab
                                errorMsg = null
                                viewModel.clearOtpChallenge()
                            },
                            label = { Text(tab.labelAr) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = TealSoft,
                                selectedLabelColor = TealPrimary,
                            ),
                            modifier = Modifier.testTag("login_tab_${tab.name}"),
                        )
                    }
                }

                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = identifier,
                    onValueChange = { identifier = it; errorMsg = null },
                    label = {
                        Text(
                            if (activeTab == LoginAuthTab.PASSWORD) {
                                "رقم الهاتف العراقي (07XXXXXXXXX) أو البريد"
                            } else {
                                "رقم الهاتف العراقي (مثال: 07701234567)"
                            }
                        )
                    },
                    leadingIcon = { Icon(Icons.Filled.Email, contentDescription = null) },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().testTag("login_email_input"),
                )

                when (activeTab) {
                    LoginAuthTab.OTP -> {
                        Spacer(Modifier.height(10.dp))
                        val challenge = uiState.otpChallenge
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            OutlinedButton(
                                onClick = {
                                    errorMsg = null
                                    viewModel.requestOtp(
                                        rawPhone = identifier,
                                        purposeLabelAr = "تسجيل الدخول",
                                        requireExistingAccount = false,
                                        onError = { errorMsg = it },
                                    )
                                },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.weight(1f).testTag("login_send_otp_button"),
                            ) {
                                Text(if (challenge == null) "إرسال رمز OTP" else "إعادة إرسال الرمز")
                            }
                        }
                        if (challenge != null) {
                            Spacer(Modifier.height(8.dp))
                            Surface(
                                color = TealSoft,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth().testTag("otp_preview_banner"),
                            ) {
                                Text(
                                    text = "تم إرسال الرمز إلى ${challenge.maskedPhone} • رمز التحقق التجريبي: ${challenge.devPreviewCode}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TealPrimary,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(10.dp),
                                )
                            }
                            Spacer(Modifier.height(8.dp))
                            OutlinedTextField(
                                value = otpCode,
                                onValueChange = { otpCode = it; errorMsg = null },
                                label = { Text("أدخل رمز التحقق المكوّن من 6 أرقام") },
                                singleLine = true,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.fillMaxWidth().testTag("login_otp_input"),
                            )
                        }
                    }
                    LoginAuthTab.PASSWORD -> {
                        Spacer(Modifier.height(10.dp))
                        OutlinedTextField(
                            value = password,
                            onValueChange = { password = it; errorMsg = null },
                            label = { Text("كلمة المرور") },
                            leadingIcon = { Icon(Icons.Filled.Lock, contentDescription = null) },
                            visualTransformation = PasswordVisualTransformation(),
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth().testTag("login_password_input"),
                        )
                    }
                    LoginAuthTab.RECOVERY -> {
                        Spacer(Modifier.height(10.dp))
                        val challenge = uiState.otpChallenge
                        OutlinedButton(
                            onClick = {
                                errorMsg = null
                                viewModel.requestOtp(
                                    rawPhone = identifier,
                                    purposeLabelAr = "استعادة الحساب",
                                    requireExistingAccount = true,
                                    onError = { errorMsg = it },
                                )
                            },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth().testTag("recovery_send_otp_button"),
                        ) {
                            Text("إرسال رمز استعادة الحساب")
                        }
                        if (challenge != null) {
                            Spacer(Modifier.height(8.dp))
                            Surface(
                                color = TealSoft,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(
                                    text = "رمز استعادة الحساب لـ ${challenge.maskedPhone}: ${challenge.devPreviewCode}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TealPrimary,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(10.dp),
                                )
                            }
                            Spacer(Modifier.height(8.dp))
                            OutlinedTextField(
                                value = otpCode,
                                onValueChange = { otpCode = it; errorMsg = null },
                                label = { Text("رمز التحقق OTP") },
                                singleLine = true,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.fillMaxWidth().testTag("recovery_otp_input"),
                            )
                            Spacer(Modifier.height(8.dp))
                            OutlinedTextField(
                                value = newRecoveryPassword,
                                onValueChange = { newRecoveryPassword = it; errorMsg = null },
                                label = { Text("كلمة المرور الجديدة (6 أحرف على الأقل)") },
                                leadingIcon = { Icon(Icons.Filled.Lock, contentDescription = null) },
                                visualTransformation = PasswordVisualTransformation(),
                                singleLine = true,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.fillMaxWidth().testTag("recovery_new_password_input"),
                            )
                        }
                    }
                }

                if (errorMsg != null) {
                    Spacer(Modifier.height(10.dp))
                    Surface(
                        color = ErrorSurface,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, ErrorBorder),
                        modifier = Modifier.fillMaxWidth().testTag("login_error_banner"),
                    ) {
                        Text(
                            text = errorMsg.orEmpty(),
                            color = ErrorCoral,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(10.dp),
                        )
                    }
                }

                Spacer(Modifier.height(16.dp))
                Button(
                    onClick = {
                        when (activeTab) {
                            LoginAuthTab.OTP -> {
                                viewModel.loginWithOtp(
                                    rawPhone = identifier,
                                    enteredCode = otpCode,
                                    onExistingStudentSuccess = onLoginSuccess,
                                    onNeedsRegistration = { onNeedsOnboarding() },
                                    onError = { errorMsg = it },
                                )
                            }
                            LoginAuthTab.PASSWORD -> {
                                viewModel.login(
                                    identifier = identifier,
                                    password = password,
                                    onSuccess = onLoginSuccess,
                                    onError = { errorMsg = it },
                                )
                            }
                            LoginAuthTab.RECOVERY -> {
                                viewModel.recoverAccountWithOtp(
                                    enteredCode = otpCode,
                                    newPassword = newRecoveryPassword,
                                    onSuccess = onLoginSuccess,
                                    onError = { errorMsg = it },
                                )
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = TealPrimary),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth().height(50.dp).testTag("login_submit_button"),
                ) {
                    Text(
                        text = when (activeTab) {
                            LoginAuthTab.OTP -> "تحقق وسجّل الدخول"
                            LoginAuthTab.PASSWORD -> "تسجيل الدخول"
                            LoginAuthTab.RECOVERY -> "تعيين كلمة المرور واستعادة الحساب"
                        },
                        style = MaterialTheme.typography.titleMedium,
                    )
                }

                Spacer(Modifier.height(10.dp))
                OutlinedButton(
                    onClick = {
                        viewModel.login(
                            identifier = "student@iraqiedu.iq",
                            password = "pass1234",
                            onSuccess = onLoginSuccess,
                            onError = { errorMsg = it },
                        )
                    },
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("login_guest_button"),
                ) {
                    Text("متابعة كطالب مباشر", color = TealPrimary)
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("ليس لديك حساب؟", style = MaterialTheme.typography.bodyMedium)
                TextButton(
                    onClick = onNavigateToRegister,
                    modifier = Modifier.testTag("go_to_register_button"),
                ) {
                    Text("إنشاء حساب برقم الهاتف", color = TealPrimary, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RegisterScreen(
    uiState: MainUiState,
    viewModel: MainViewModel,
    onBack: () -> Unit,
    onRegisterSuccess: () -> Unit,
) {
    var name by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var otpCode by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var selectedGov by remember { mutableStateOf("بغداد") }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    val challenge = uiState.otpChallenge

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        TealCurvedHeader(
            title = "إنشاء حساب طالب",
            subtitle = "بيانات أساسية فقط لحماية خصوصيتك",
            onBackClick = onBack,
        )
        Column(
            modifier = Modifier
                .widthIn(max = 560.dp)
                .fillMaxWidth()
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            RoundedSectionCard {
                Text(
                    "نطلب فقط الاسم والمحافظة ورقم الهاتف للتوثيق واستعادة الحساب، ولا نطلب أي بيانات شخصية غير ضرورية.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TealPrimary,
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it; errorMsg = null },
                    label = { Text("اسم الطالب بالعربية (أو اللقب)") },
                    leadingIcon = { Icon(Icons.Filled.Person, contentDescription = null) },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().testTag("register_name_input"),
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = phone,
                    onValueChange = { phone = it; errorMsg = null },
                    label = { Text("رقم الهاتف العراقي (07XXXXXXXXX)") },
                    leadingIcon = { Icon(Icons.Filled.Email, contentDescription = null) },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().testTag("register_phone_input"),
                )
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(
                        onClick = {
                            errorMsg = null
                            viewModel.requestOtp(
                                rawPhone = phone,
                                purposeLabelAr = "تفعيل الحساب",
                                requireExistingAccount = false,
                                onError = { errorMsg = it },
                            )
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f).testTag("register_send_otp_button"),
                    ) {
                        Text(if (challenge == null) "إرسال رمز التحقق OTP" else "إعادة إرسال OTP")
                    }
                }

                if (challenge != null) {
                    Spacer(Modifier.height(8.dp))
                    Surface(
                        color = TealSoft,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth().testTag("register_otp_preview"),
                    ) {
                        Text(
                            text = "تم الإرسال إلى ${challenge.maskedPhone} • الرمز التجريبي: ${challenge.devPreviewCode}",
                            style = MaterialTheme.typography.bodySmall,
                            color = TealPrimary,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(10.dp),
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = otpCode,
                        onValueChange = { otpCode = it; errorMsg = null },
                        label = { Text("أدخل رمز التحقق OTP (6 أرقام)") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth().testTag("register_otp_input"),
                    )
                }

                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it; errorMsg = null },
                    label = { Text("كلمة المرور (اختيارية — 6 أحرف فأكثر)") },
                    leadingIcon = { Icon(Icons.Filled.Lock, contentDescription = null) },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().testTag("register_password_input"),
                )
                Spacer(Modifier.height(14.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.LocationOn, contentDescription = null, tint = TealPrimary, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("المحافظة:", style = MaterialTheme.typography.titleSmall)
                }
                Spacer(Modifier.height(8.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    IraqiCurriculumRules.governorates.forEach { gov ->
                        FilterChip(
                            selected = selectedGov == gov,
                            onClick = { selectedGov = gov },
                            label = { Text(gov) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = TealSoft,
                                selectedLabelColor = TealPrimary,
                            ),
                        )
                    }
                }
                if (errorMsg != null) {
                    Spacer(Modifier.height(10.dp))
                    Text(errorMsg.orEmpty(), color = ErrorCoral, style = MaterialTheme.typography.bodySmall)
                }
                Spacer(Modifier.height(16.dp))
                Button(
                    onClick = {
                        viewModel.register(
                            nameAr = name,
                            phoneRaw = phone,
                            otpCode = otpCode,
                            governorateAr = selectedGov,
                            password = password,
                            requireOtpVerified = true,
                            onSuccess = onRegisterSuccess,
                            onError = { errorMsg = it },
                        )
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = TealPrimary),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth().height(50.dp).testTag("register_submit_button"),
                ) {
                    Text("تأكيد الحساب واختيار المرحلة", style = MaterialTheme.typography.titleMedium)
                }
            }
        }
    }
}

@Composable
fun StageSelectionScreen(
    uiState: MainUiState,
    onSelectStage: (String) -> Unit,
    onBack: (() -> Unit)? = null,
) {
    val stages = uiState.catalogOrNull?.stages ?: listOf(
        com.example.domain.model.EducationalStage("PRIMARY", "المرحلة الابتدائية", "السادس الابتدائي متاح • الأول–الخامس قريباً", 1, true),
        com.example.domain.model.EducationalStage("INTERMEDIATE", "المرحلة المتوسطة", "الأول، الثاني، الثالث المتوسط", 2, true),
        com.example.domain.model.EducationalStage("PREPARATORY", "المرحلة الإعدادية", "الرابع، الخامس، السادس الإعدادي بفروعه", 3, true),
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        TealCurvedHeader(
            title = "اختر المرحلة الدراسية",
            subtitle = "تخصيص المناهج والأسئلة الوزارية",
            onBackClick = onBack,
        )
        Column(
            modifier = Modifier
                .widthIn(max = 580.dp)
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            stages.forEach { stage ->
                RoundedSectionCard(
                    onClick = { onSelectStage(stage.code) },
                    borderColor = if (uiState.account.stageCode == stage.code) TealPrimary else MaterialTheme.colorScheme.outlineVariant,
                    modifier = Modifier.testTag("stage_card_${stage.code}"),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(TealSoft),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(Icons.Filled.School, contentDescription = null, tint = TealPrimary)
                            }
                            Spacer(Modifier.width(12.dp))
                            Column {
                                Text(stage.nameAr, style = MaterialTheme.typography.titleLarge)
                                Text(
                                    stage.subtitleAr,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, tint = TealPrimary)
                    }
                }
            }
        }
    }
}

@Composable
fun GradeSelectionScreen(
    stageCode: String,
    uiState: MainUiState,
    viewModel: MainViewModel,
    onBack: () -> Unit,
    onSelectBranchNeeded: (String) -> Unit,
    onCompletedToHome: () -> Unit,
) {
    val allGrades = uiState.catalogOrNull?.grades.orEmpty()
    val filteredGrades = allGrades.filter { it.stageCode == stageCode }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        TealCurvedHeader(
            title = "اختر الصف الدراسي",
            subtitle = "الصفوف المتاحة والمستقبلية حسب وزارة التربية",
            onBackClick = onBack,
        )
        Column(
            modifier = Modifier
                .widthIn(max = 580.dp)
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            filteredGrades.forEach { grade ->
                val active = grade.isActive
                RoundedSectionCard(
                    containerColor = if (active) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.surfaceVariant,
                    borderColor = if (active) TealPrimary.copy(alpha = 0.45f) else MaterialTheme.colorScheme.outlineVariant,
                    onClick = if (active) {
                        {
                            if (IraqiCurriculumRules.requiresBranchSelection(grade.code)) {
                                onSelectBranchNeeded(grade.code)
                            } else {
                                viewModel.saveAcademicSelection(
                                    stageCode = stageCode,
                                    gradeCode = grade.code,
                                    branchCode = "GENERAL",
                                    academicYear = uiState.account.academicYear,
                                )
                                onCompletedToHome()
                            }
                        }
                    } else null,
                    modifier = Modifier.testTag("grade_card_${grade.code}"),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(grade.nameAr, style = MaterialTheme.typography.titleLarge)
                                if (grade.isMinisterial && active) {
                                    Surface(color = TealSoft, shape = RoundedCornerShape(8.dp)) {
                                        Text(
                                            "صف وزاري",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = TealPrimary,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                        )
                                    }
                                }
                                if (!active) {
                                    Surface(color = WarningSurface, shape = RoundedCornerShape(8.dp)) {
                                        Text(
                                            "قريباً مستقبلاً",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = WarningAmber,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                        )
                                    }
                                }
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = if (active) {
                                    if (IraqiCurriculumRules.requiresBranchSelection(grade.code)) {
                                        "يدعم الفروع التخصصية المعتمدة — اضغط لاختيار الفرع"
                                    } else {
                                        "منهج موحد متكامل (كتب + اختبارات + أسئلة)"
                                    }
                                } else {
                                    "البنية البرمجية جاهزة لإضافة صفوف الأول–الخامس الابتدائي في التحديث القادم."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (active) {
                            Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, tint = TealPrimary)
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BranchSelectionScreen(
    stageCode: String,
    gradeCode: String,
    viewModel: MainViewModel,
    onBack: () -> Unit,
    onCompletedToHome: () -> Unit,
) {
    var selectedYear by remember { mutableStateOf(IraqiCurriculumRules.academicYears.first()) }
    val branches = remember(gradeCode, selectedYear) {
        viewModel.availableBranchesFor(gradeCode, selectedYear)
    }
    var selectedBranchCode by remember(branches) { mutableStateOf(branches.first().code) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        TealCurvedHeader(
            title = "اختر الفرع والسنة المنهجية",
            subtitle = com.example.data.repository.IraqiEduRepository.gradeLabelForCode(gradeCode),
            onBackClick = onBack,
        )
        Column(
            modifier = Modifier
                .widthIn(max = 580.dp)
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            RoundedSectionCard {
                Text("السنة المنهجية / الأرشيف", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    IraqiCurriculumRules.academicYears.forEach { yr ->
                        FilterChip(
                            selected = selectedYear == yr,
                            onClick = { selectedYear = yr },
                            label = { Text(yr) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = TealSoft,
                                selectedLabelColor = TealPrimary,
                            ),
                        )
                    }
                }
            }

            branches.forEach { branch ->
                val isSelected = selectedBranchCode == branch.code
                RoundedSectionCard(
                    onClick = { selectedBranchCode = branch.code },
                    borderColor = if (isSelected) TealPrimary else MaterialTheme.colorScheme.outlineVariant,
                    containerColor = if (isSelected) TealSoft.copy(alpha = 0.55f) else MaterialTheme.colorScheme.surface,
                    modifier = Modifier.testTag("branch_card_${branch.code}"),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(branch.nameAr, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                Surface(color = Color.White, shape = RoundedCornerShape(8.dp)) {
                                    Text(
                                        branch.applicableYearsLabel,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = TealPrimary,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                    )
                                }
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(
                                branch.descriptionAr,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (isSelected) {
                            Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = TealPrimary)
                        }
                    }
                }
            }

            Button(
                onClick = {
                    viewModel.saveAcademicSelection(
                        stageCode = stageCode,
                        gradeCode = gradeCode,
                        branchCode = selectedBranchCode,
                        academicYear = selectedYear,
                    )
                    onCompletedToHome()
                },
                colors = ButtonDefaults.buttonColors(containerColor = TealPrimary),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth().height(52.dp).testTag("branch_confirm_button"),
            ) {
                Icon(Icons.Filled.Verified, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("اعتماد والدخول إلى المنصة", style = MaterialTheme.typography.titleMedium)
            }
        }
    }
}
