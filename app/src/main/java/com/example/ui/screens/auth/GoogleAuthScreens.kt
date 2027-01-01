package com.example.ui.screens.auth

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.MarkEmailRead
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.MailOutline
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Phone
import androidx.compose.material.icons.outlined.School
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import coil.compose.AsyncImage
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.domain.firebase.FirebaseUserProfile
import com.example.ui.MainViewModel
import com.example.ui.screens.onboarding.AstraEducationStage

enum class AuthGateMode {
    LOGIN,
    REGISTER
}

// Soft light blue-white atmospheric palette aligned with متعلم identity
private val AuthBgTop = Color(0xFFEAF2FF)
private val AuthBgMid = Color(0xFFF7FAFF)
private val AuthBgBottom = Color(0xFFE8F1FF)
private val AuthTitleColor = Color(0xFF0F172A)
private val AuthSubtitleColor = Color(0xFF64748B)
private val AuthCapsuleBorder = Color(0xFFE2ECF8)
private val AuthBlueStart = Color(0xFF1A6FE3)
private val AuthBlueMid = Color(0xFF2563EB)
private val AuthBlueEnd = Color(0xFF38BDF8)
private val AuthFacebookBlue = Color(0xFF1877F2)

@Composable
private fun AuthAtmosphericBackground(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(AuthBgTop, AuthBgMid, AuthBgBottom)
                    )
                )
        ) {
            // Subtle 3D floating circular spheres in corners
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height

                // Top-right soft 3D sphere
                val r1 = size.minDimension * 0.34f
                val c1 = Offset(w * 0.94f, h * 0.05f)
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.95f),
                            Color(0xFFCEE3FF).copy(alpha = 0.65f),
                            Color(0xFF93C5FD).copy(alpha = 0.25f)
                        ),
                        center = Offset(c1.x - r1 * 0.3f, c1.y - r1 * 0.28f),
                        radius = r1 * 1.15f
                    ),
                    radius = r1,
                    center = c1
                )

                // Top-left floating smaller 3D orb
                val r2 = size.minDimension * 0.22f
                val c2 = Offset(w * 0.04f, h * 0.14f)
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.92f),
                            Color(0xFFDBEAFE).copy(alpha = 0.7f),
                            Color(0xFF60A5FA).copy(alpha = 0.18f)
                        ),
                        center = Offset(c2.x - r2 * 0.26f, c2.y - r2 * 0.26f),
                        radius = r2 * 1.15f
                    ),
                    radius = r2,
                    center = c2
                )

                // Bottom-left soft 3D sphere
                val r3 = size.minDimension * 0.36f
                val c3 = Offset(w * 0.05f, h * 0.95f)
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.90f),
                            Color(0xFFDBEAFE).copy(alpha = 0.62f),
                            Color(0xFF60A5FA).copy(alpha = 0.22f)
                        ),
                        center = Offset(c3.x + r3 * 0.22f, c3.y - r3 * 0.32f),
                        radius = r3 * 1.15f
                    ),
                    radius = r3,
                    center = c3
                )

                // Bottom-right subtle accent orb
                val r4 = size.minDimension * 0.20f
                val c4 = Offset(w * 0.95f, h * 0.88f)
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.90f),
                            Color(0xFFE0F2FE).copy(alpha = 0.65f),
                            Color(0xFF38BDF8).copy(alpha = 0.16f)
                        ),
                        center = Offset(c4.x - r4 * 0.25f, c4.y - r4 * 0.25f),
                        radius = r4 * 1.15f
                    ),
                    radius = r4,
                    center = c4
                )
            }

            content()
        }
    }
}

@Composable
private fun MutaallimLogoSquare(modifier: Modifier = Modifier) {
    Surface(
        shape = RoundedCornerShape(28.dp),
        color = Color.White,
        border = BorderStroke(2.dp, Color.White),
        modifier = modifier
            .size(104.dp)
            .shadow(
                elevation = 18.dp,
                shape = RoundedCornerShape(28.dp),
                ambientColor = AuthBlueStart.copy(alpha = 0.18f),
                spotColor = AuthBlueStart.copy(alpha = 0.28f)
            )
            .testTag("auth_app_logo")
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(8.dp),
            contentAlignment = Alignment.Center
        ) {
            Image(
                painter = painterResource(id = R.drawable.ic_launcher_art),
                contentDescription = "شعار تطبيق متعلم",
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(20.dp))
            )
        }
    }
}

@Composable
fun AuthCheckingLoadingScreen() {
    AuthAtmosphericBackground {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding(),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(18.dp),
                modifier = Modifier.padding(24.dp)
            ) {
                MutaallimLogoSquare()
                CircularProgressIndicator(
                    color = AuthBlueStart,
                    strokeWidth = 3.dp,
                    modifier = Modifier.size(32.dp)
                )
                Text(
                    text = "جاري التحقق من حسابك...",
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                    color = AuthSubtitleColor,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

@Composable
fun GoogleAuthGateScreen(
    viewModel: MainViewModel,
    initialMode: AuthGateMode = AuthGateMode.LOGIN,
    showBackButton: Boolean = false,
    onBack: () -> Unit = {},
    onAuthenticated: () -> Unit = {},
    onOpenLoginMethods: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val isAuthLoading by viewModel.isAuthLoading.collectAsState()
    val authErrorMessage by viewModel.authErrorMessage.collectAsState()
    val firebaseUser by viewModel.firebaseUser.collectAsState()

    var activeMode by rememberSaveable { mutableStateOf(initialMode) }

    // Login states
    var loginIdentifier by rememberSaveable { mutableStateOf(viewModel.getRememberedIdentifier()) }
    var loginPassword by rememberSaveable { mutableStateOf("") }
    var showLoginPassword by rememberSaveable { mutableStateOf(false) }
    var rememberMe by rememberSaveable { mutableStateOf(viewModel.getRememberMeInitialState()) }
    var showForgotPasswordDialog by rememberSaveable { mutableStateOf(false) }

    // Registration states
    var regName by rememberSaveable { mutableStateOf("") }
    var regEmail by rememberSaveable { mutableStateOf("") }
    var regPhone by rememberSaveable { mutableStateOf("") }
    var regPassword by rememberSaveable { mutableStateOf("") }
    var regConfirmPassword by rememberSaveable { mutableStateOf("") }
    var showRegPassword by rememberSaveable { mutableStateOf(false) }
    var showRegConfirmPassword by rememberSaveable { mutableStateOf(false) }
    var selectedStage by remember { mutableStateOf(AstraEducationStage.HIGH_SCHOOL) }
    var selectedGrade by rememberSaveable { mutableStateOf(AstraEducationStage.HIGH_SCHOOL.defaultGrades.last()) }
    var stageMenuExpanded by remember { mutableStateOf(false) }
    var gradeMenuExpanded by remember { mutableStateOf(false) }

    if (showBackButton) {
        BackHandler(onBack = onBack)
    }

    LaunchedEffect(Unit) {
        if (!showBackButton && firebaseUser == null && viewModel.getRememberMeInitialState()) {
            runCatching {
                viewModel.attemptSilentGoogleSignIn(context)
            }
        }
    }

    if (showForgotPasswordDialog) {
        ForgotPasswordDialog(
            initialEmail = loginIdentifier.takeIf { it.contains("@") }.orEmpty(),
            isLoading = isAuthLoading,
            onDismiss = { showForgotPasswordDialog = false },
            onSendReset = { emailInput ->
                viewModel.sendPasswordResetEmail(emailInput) { success, msg ->
                    Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                    if (success) {
                        showForgotPasswordDialog = false
                    }
                }
            }
        )
    }

    val typography = MaterialTheme.typography

    AuthAtmosphericBackground {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding(),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 480.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp, vertical = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                if (showBackButton) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Start
                    ) {
                        IconButton(
                            onClick = onBack,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("btn_auth_gate_back")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "العودة",
                                tint = AuthTitleColor
                            )
                        }
                    }
                } else {
                    Spacer(modifier = Modifier.height(18.dp))
                }

                // Large rounded white square containing متعلم logo
                MutaallimLogoSquare()

                Spacer(modifier = Modifier.height(22.dp))

                AnimatedContent(
                    targetState = activeMode,
                    transitionSpec = { fadeIn() togetherWith fadeOut() },
                    label = "auth_mode_transition"
                ) { mode ->
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        if (mode == AuthGateMode.LOGIN) {
                            Text(
                                text = "أهلًا بعودتك",
                                style = typography.headlineMedium.copy(
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 28.sp
                                ),
                                color = AuthTitleColor,
                                textAlign = TextAlign.Center
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "سجّل الدخول للمتابعة",
                                style = typography.bodyMedium.copy(fontSize = 15.sp),
                                color = AuthSubtitleColor,
                                textAlign = TextAlign.Center
                            )

                            Spacer(modifier = Modifier.height(28.dp))

                            // Capsule Field 1: Username or Email
                            AuthCapsuleTextField(
                                value = loginIdentifier,
                                onValueChange = {
                                    viewModel.clearAuthError()
                                    loginIdentifier = it
                                },
                                placeholder = "اسم المستخدم أو البريد",
                                leadingIcon = Icons.Outlined.Person,
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = KeyboardType.Email,
                                    imeAction = ImeAction.Next
                                ),
                                testTagName = "input_login_identifier"
                            )

                            Spacer(modifier = Modifier.height(14.dp))

                            // Capsule Field 2: Password with visibility toggle
                            AuthCapsuleTextField(
                                value = loginPassword,
                                onValueChange = {
                                    viewModel.clearAuthError()
                                    loginPassword = it
                                },
                                placeholder = "كلمة المرور",
                                leadingIcon = Icons.Outlined.Lock,
                                isPassword = true,
                                passwordVisible = showLoginPassword,
                                onTogglePasswordVisibility = { showLoginPassword = !showLoginPassword },
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = KeyboardType.Password,
                                    imeAction = ImeAction.Done
                                ),
                                keyboardActions = KeyboardActions(
                                    onDone = {
                                        if (!isAuthLoading) {
                                            viewModel.signInWithEmailOrUsername(
                                                identifier = loginIdentifier,
                                                password = loginPassword,
                                                rememberMe = rememberMe
                                            ) { success, message ->
                                                Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
                                                if (success && showBackButton) onAuthenticated()
                                            }
                                        }
                                    }
                                ),
                                testTagName = "input_login_password"
                            )

                            Spacer(modifier = Modifier.height(8.dp))

                            // Remember Me (Right in RTL) & Forgot Password (Left in RTL)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable { rememberMe = !rememberMe }
                                        .heightIn(min = 48.dp)
                                        .padding(end = 6.dp)
                                        .testTag("checkbox_remember_me")
                                ) {
                                    Checkbox(
                                        checked = rememberMe,
                                        onCheckedChange = { rememberMe = it },
                                        colors = CheckboxDefaults.colors(
                                            checkedColor = AuthBlueStart,
                                            uncheckedColor = AuthSubtitleColor.copy(alpha = 0.65f),
                                            checkmarkColor = Color.White
                                        )
                                    )
                                    Text(
                                        text = "تذكرني",
                                        style = typography.bodySmall.copy(
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 13.sp
                                        ),
                                        color = AuthTitleColor
                                    )
                                }

                                TextButton(
                                    onClick = {
                                        viewModel.clearAuthError()
                                        showForgotPasswordDialog = true
                                    },
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("btn_forgot_password")
                                ) {
                                    Text(
                                        text = "نسيت كلمة المرور؟",
                                        style = typography.bodySmall.copy(
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 13.sp
                                        ),
                                        color = AuthBlueStart
                                    )
                                }
                            }

                            AuthErrorBanner(errorMessage = authErrorMessage)

                            Spacer(modifier = Modifier.height(14.dp))

                            // Blue Gradient Primary Login Button with Arrow in Circle
                            AuthGradientActionButton(
                                label = "تسجيل الدخول",
                                isLoading = isAuthLoading,
                                loadingLabel = "جاري تسجيل الدخول...",
                                testTagName = "btn_email_login",
                                onClick = {
                                    viewModel.signInWithEmailOrUsername(
                                        identifier = loginIdentifier,
                                        password = loginPassword,
                                        rememberMe = rememberMe
                                    ) { success, message ->
                                        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
                                        if (success && showBackButton) onAuthenticated()
                                    }
                                }
                            )
                        } else {
                            // Registration Mode (exact same visual style)
                            Text(
                                text = "إنشاء حساب جديد",
                                style = typography.headlineMedium.copy(
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 26.sp
                                ),
                                color = AuthTitleColor,
                                textAlign = TextAlign.Center
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "ابدأ رحلتك التعليمية مع متعلم",
                                style = typography.bodyMedium.copy(fontSize = 14.sp),
                                color = AuthSubtitleColor,
                                textAlign = TextAlign.Center
                            )

                            Spacer(modifier = Modifier.height(22.dp))

                            // 1. Name
                            AuthCapsuleTextField(
                                value = regName,
                                onValueChange = {
                                    viewModel.clearAuthError()
                                    regName = it
                                },
                                placeholder = "الاسم",
                                leadingIcon = Icons.Outlined.Person,
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = KeyboardType.Text,
                                    imeAction = ImeAction.Next
                                ),
                                testTagName = "input_register_name"
                            )

                            Spacer(modifier = Modifier.height(12.dp))

                            // 2. Email
                            AuthCapsuleTextField(
                                value = regEmail,
                                onValueChange = {
                                    viewModel.clearAuthError()
                                    regEmail = it
                                },
                                placeholder = "البريد الإلكتروني",
                                leadingIcon = Icons.Outlined.MailOutline,
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = KeyboardType.Email,
                                    imeAction = ImeAction.Next
                                ),
                                testTagName = "input_register_email"
                            )

                            Spacer(modifier = Modifier.height(12.dp))

                            // 3. Phone Number (Mandatory, + optional, 10-15 digits)
                            AuthCapsuleTextField(
                                value = regPhone,
                                onValueChange = {
                                    viewModel.clearAuthError()
                                    regPhone = it
                                },
                                placeholder = "رقم الموبايل",
                                leadingIcon = Icons.Outlined.Phone,
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = KeyboardType.Phone,
                                    imeAction = ImeAction.Next
                                ),
                                testTagName = "input_register_phone"
                            )

                            Spacer(modifier = Modifier.height(12.dp))

                            // 3. Password
                            AuthCapsuleTextField(
                                value = regPassword,
                                onValueChange = {
                                    viewModel.clearAuthError()
                                    regPassword = it
                                },
                                placeholder = "كلمة المرور",
                                leadingIcon = Icons.Outlined.Lock,
                                isPassword = true,
                                passwordVisible = showRegPassword,
                                onTogglePasswordVisibility = { showRegPassword = !showRegPassword },
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = KeyboardType.Password,
                                    imeAction = ImeAction.Next
                                ),
                                testTagName = "input_register_password"
                            )

                            Spacer(modifier = Modifier.height(12.dp))

                            // 4. Confirm Password
                            AuthCapsuleTextField(
                                value = regConfirmPassword,
                                onValueChange = {
                                    viewModel.clearAuthError()
                                    regConfirmPassword = it
                                },
                                placeholder = "تأكيد كلمة المرور",
                                leadingIcon = Icons.Outlined.Lock,
                                isPassword = true,
                                passwordVisible = showRegConfirmPassword,
                                onTogglePasswordVisibility = { showRegConfirmPassword = !showRegConfirmPassword },
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = KeyboardType.Password,
                                    imeAction = ImeAction.Done
                                ),
                                testTagName = "input_register_confirm_password"
                            )

                            Spacer(modifier = Modifier.height(12.dp))

                            // 5. Educational Stage Capsule Selector
                            Box(modifier = Modifier.fillMaxWidth()) {
                                Surface(
                                    shape = RoundedCornerShape(50),
                                    color = Color.White,
                                    border = BorderStroke(1.dp, AuthCapsuleBorder),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 56.dp)
                                        .shadow(
                                            elevation = 8.dp,
                                            shape = RoundedCornerShape(50),
                                            ambientColor = AuthBlueStart.copy(alpha = 0.08f),
                                            spotColor = AuthBlueStart.copy(alpha = 0.14f)
                                        )
                                        .clip(RoundedCornerShape(50))
                                        .clickable { stageMenuExpanded = true }
                                        .testTag("selector_register_stage")
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 18.dp, vertical = 15.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.School,
                                            contentDescription = "المرحلة الدراسية",
                                            tint = AuthBlueStart,
                                            modifier = Modifier.size(21.dp)
                                        )
                                        Spacer(modifier = Modifier.width(12.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = "المرحلة الدراسية",
                                                style = typography.labelSmall.copy(fontSize = 11.sp),
                                                color = AuthSubtitleColor
                                            )
                                            Text(
                                                text = selectedStage.titleAr,
                                                style = typography.bodyMedium.copy(
                                                    fontWeight = FontWeight.SemiBold,
                                                    fontSize = 14.sp
                                                ),
                                                color = AuthTitleColor
                                            )
                                        }
                                        Icon(
                                            imageVector = Icons.Default.KeyboardArrowDown,
                                            contentDescription = "اختيار المرحلة",
                                            tint = AuthSubtitleColor,
                                            modifier = Modifier.size(22.dp)
                                        )
                                    }
                                }

                                DropdownMenu(
                                    expanded = stageMenuExpanded,
                                    onDismissRequest = { stageMenuExpanded = false },
                                    modifier = Modifier.background(Color.White)
                                ) {
                                    AstraEducationStage.entries.forEach { stage ->
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    text = stage.titleAr,
                                                    style = typography.bodyMedium.copy(
                                                        fontWeight = if (stage == selectedStage) FontWeight.Bold else FontWeight.Medium
                                                    ),
                                                    color = if (stage == selectedStage) AuthBlueStart else AuthTitleColor
                                                )
                                            },
                                            onClick = {
                                                selectedStage = stage
                                                selectedGrade = stage.defaultGrades.last()
                                                stageMenuExpanded = false
                                            }
                                        )
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(12.dp))

                            // 6. Grade / Academic Year Capsule Selector
                            Box(modifier = Modifier.fillMaxWidth()) {
                                Surface(
                                    shape = RoundedCornerShape(50),
                                    color = Color.White,
                                    border = BorderStroke(1.dp, AuthCapsuleBorder),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 56.dp)
                                        .shadow(
                                            elevation = 8.dp,
                                            shape = RoundedCornerShape(50),
                                            ambientColor = AuthBlueStart.copy(alpha = 0.08f),
                                            spotColor = AuthBlueStart.copy(alpha = 0.14f)
                                        )
                                        .clip(RoundedCornerShape(50))
                                        .clickable { gradeMenuExpanded = true }
                                        .testTag("selector_register_grade")
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 18.dp, vertical = 15.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.School,
                                            contentDescription = "الصف الدراسي",
                                            tint = AuthBlueStart,
                                            modifier = Modifier.size(21.dp)
                                        )
                                        Spacer(modifier = Modifier.width(12.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = "الصف الدراسي",
                                                style = typography.labelSmall.copy(fontSize = 11.sp),
                                                color = AuthSubtitleColor
                                            )
                                            Text(
                                                text = selectedGrade,
                                                style = typography.bodyMedium.copy(
                                                    fontWeight = FontWeight.SemiBold,
                                                    fontSize = 14.sp
                                                ),
                                                color = AuthTitleColor
                                            )
                                        }
                                        Icon(
                                            imageVector = Icons.Default.KeyboardArrowDown,
                                            contentDescription = "اختيار الصف",
                                            tint = AuthSubtitleColor,
                                            modifier = Modifier.size(22.dp)
                                        )
                                    }
                                }

                                DropdownMenu(
                                    expanded = gradeMenuExpanded,
                                    onDismissRequest = { gradeMenuExpanded = false },
                                    modifier = Modifier.background(Color.White)
                                ) {
                                    selectedStage.defaultGrades.forEach { grade ->
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    text = grade,
                                                    style = typography.bodyMedium.copy(
                                                        fontWeight = if (grade == selectedGrade) FontWeight.Bold else FontWeight.Medium
                                                    ),
                                                    color = if (grade == selectedGrade) AuthBlueStart else AuthTitleColor
                                                )
                                            },
                                            onClick = {
                                                selectedGrade = grade
                                                gradeMenuExpanded = false
                                            }
                                        )
                                    }
                                }
                            }

                            AuthErrorBanner(errorMessage = authErrorMessage)

                            Spacer(modifier = Modifier.height(18.dp))

                            // Blue Gradient Primary Register Button with Arrow in Circle
                            AuthGradientActionButton(
                                label = "إنشاء الحساب",
                                isLoading = isAuthLoading,
                                loadingLabel = "جاري إنشاء الحساب...",
                                testTagName = "btn_email_register",
                                onClick = {
                                    viewModel.registerWithEmailAndPassword(
                                        displayName = regName,
                                        email = regEmail,
                                        phoneNumber = regPhone,
                                        password = regPassword,
                                        confirmPassword = regConfirmPassword,
                                        educationalStageId = selectedStage.id,
                                        gradeYear = selectedGrade
                                    ) { success, message ->
                                        Toast.makeText(context, message, Toast.LENGTH_LONG).show()
                                        if (success && showBackButton) onAuthenticated()
                                    }
                                }
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(24.dp))

                // Two-line divider with "أو تابع باستخدام"
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    HorizontalDivider(
                        modifier = Modifier.weight(1f),
                        thickness = 1.dp,
                        color = Color(0xFFCBD5E1).copy(alpha = 0.75f)
                    )
                    Text(
                        text = "أو تابع باستخدام",
                        style = typography.bodySmall.copy(
                            fontWeight = FontWeight.Medium,
                            fontSize = 13.sp
                        ),
                        color = AuthSubtitleColor
                    )
                    HorizontalDivider(
                        modifier = Modifier.weight(1f),
                        thickness = 1.dp,
                        color = Color(0xFFCBD5E1).copy(alpha = 0.75f)
                    )
                }

                Spacer(modifier = Modifier.height(18.dp))

                // Circular white social buttons: Google (active) & Facebook (ready slot, inactive). No Discord.
                Row(
                    horizontalArrangement = Arrangement.spacedBy(20.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SocialCircleButton(
                        enabled = !isAuthLoading,
                        onClick = {
                            viewModel.signInWithGoogle(context) { success, message ->
                                Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
                                if (success && showBackButton) onAuthenticated()
                            }
                        },
                        testTagName = "btn_auth_gmail_login"
                    ) {
                        GoogleColorGlyph(modifier = Modifier.size(24.dp))
                    }

                }

                Spacer(modifier = Modifier.height(18.dp))

                // Switch between Login and Registration
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Text(
                        text = if (activeMode == AuthGateMode.LOGIN) "ليس لديك حساب؟" else "لديك حساب بالفعل؟",
                        style = typography.bodySmall.copy(fontSize = 13.sp),
                        color = AuthSubtitleColor
                    )
                    TextButton(
                        onClick = {
                            viewModel.clearAuthError()
                            activeMode = if (activeMode == AuthGateMode.LOGIN) {
                                AuthGateMode.REGISTER
                            } else {
                                AuthGateMode.LOGIN
                            }
                        },
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("btn_toggle_auth_mode")
                    ) {
                        Text(
                            text = if (activeMode == AuthGateMode.LOGIN) "إنشاء حساب جديد" else "تسجيل الدخول",
                            style = typography.bodySmall.copy(
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp
                            ),
                            color = AuthBlueStart
                        )
                    }
                }

                if (onOpenLoginMethods != null) {
                    TextButton(
                        onClick = onOpenLoginMethods,
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp),
                        modifier = Modifier
                            .heightIn(min = 44.dp)
                            .testTag("btn_open_login_methods")
                    ) {
                        Text(
                            text = "طرق دخول تانية",
                            style = typography.bodySmall.copy(fontWeight = FontWeight.Medium, fontSize = 12.5.sp),
                            color = AuthSubtitleColor
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Mutaallim custom tagline at bottom
                Text(
                    text = "تعلّم أذكى كل يوم",
                    style = typography.labelMedium.copy(
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 0.3.sp
                    ),
                    color = AuthSubtitleColor.copy(alpha = 0.8f),
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(bottom = if (com.example.BuildConfig.DEBUG) 4.dp else 12.dp)
                )

                // Debug-only guest skip button (impossible to render or run in release builds)
                if ((com.example.BuildConfig.DEBUG || com.example.BuildConfig.SCREENSHOT_MODE) && !com.example.BuildConfig.STORE_BUILD) {
                    TextButton(
                        onClick = {
                            viewModel.enterDebugGuestMode()
                            if (showBackButton || (com.example.BuildConfig.SCREENSHOT_MODE && !com.example.BuildConfig.STORE_BUILD)) onAuthenticated()
                        },
                        enabled = !isAuthLoading,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .padding(bottom = 8.dp)
                            .testTag("btn_debug_guest_skip")
                    ) {
                        Text(
                            text = "تخطي للتجربة",
                            style = typography.labelSmall.copy(
                                fontWeight = FontWeight.Medium,
                                fontSize = 12.sp
                            ),
                            color = AuthSubtitleColor.copy(alpha = 0.85f)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AuthCapsuleTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    leadingIcon: ImageVector,
    isPassword: Boolean = false,
    passwordVisible: Boolean = false,
    onTogglePasswordVisibility: (() -> Unit)? = null,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    testTagName: String
) {
    Surface(
        shape = RoundedCornerShape(50),
        color = Color.White,
        border = BorderStroke(1.dp, AuthCapsuleBorder),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .shadow(
                elevation = 8.dp,
                shape = RoundedCornerShape(50),
                ambientColor = AuthBlueStart.copy(alpha = 0.08f),
                spotColor = AuthBlueStart.copy(alpha = 0.14f)
            )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 18.dp, end = if (isPassword) 6.dp else 18.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = leadingIcon,
                contentDescription = placeholder,
                tint = AuthBlueStart.copy(alpha = 0.85f),
                modifier = Modifier.size(21.dp)
            )
            Spacer(modifier = Modifier.width(12.dp))
            Box(
                modifier = Modifier
                    .weight(1f)
                    .padding(vertical = 16.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                if (value.isEmpty()) {
                    Text(
                        text = placeholder,
                        style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp),
                        color = AuthSubtitleColor.copy(alpha = 0.75f),
                        // العنصر ده بصري بس — الاسم الحقيقي على خانة الكتابة نفسها،
                        // وإلا قارئ الشاشة والأتمتة بيشوفوا نص ميت بدل خانة.
                        modifier = Modifier.clearAndSetSemantics { }
                    )
                }
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(
                        color = AuthTitleColor,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium
                    ),
                    cursorBrush = SolidColor(AuthBlueStart),
                    visualTransformation = if (isPassword && !passwordVisible) {
                        PasswordVisualTransformation()
                    } else {
                        VisualTransformation.None
                    },
                    keyboardOptions = keyboardOptions,
                    keyboardActions = keyboardActions,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag(testTagName)
                        // F-026: من غير الاسم ده الخانة بتطلع عقدة من غير اسم في
                        // شجرة الـaccessibility (uiautomator كان بيشوف النص الميت بس).
                        .semantics { contentDescription = placeholder }
                )
            }
            if (isPassword && onTogglePasswordVisibility != null) {
                IconButton(
                    onClick = onTogglePasswordVisibility,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("${testTagName}_toggle")
                ) {
                    Icon(
                        imageVector = if (passwordVisible) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                        contentDescription = if (passwordVisible) "إخفاء كلمة المرور" else "إظهار كلمة المرور",
                        tint = AuthSubtitleColor,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun AuthGradientActionButton(
    label: String,
    isLoading: Boolean,
    loadingLabel: String,
    testTagName: String,
    onClick: () -> Unit
) {
    val gradientBrush = Brush.horizontalGradient(
        colors = listOf(AuthBlueStart, AuthBlueMid, AuthBlueEnd)
    )
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(56.dp)
            .shadow(
                elevation = 14.dp,
                shape = RoundedCornerShape(28.dp),
                ambientColor = AuthBlueStart.copy(alpha = 0.30f),
                spotColor = AuthBlueStart.copy(alpha = 0.42f)
            )
            .clip(RoundedCornerShape(28.dp))
            .background(
                brush = gradientBrush,
                alpha = if (isLoading) 0.78f else 1f
            )
            .clickable(enabled = !isLoading, onClick = onClick)
            .testTag(testTagName),
        contentAlignment = Alignment.Center
    ) {
        if (isLoading) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                CircularProgressIndicator(
                    color = Color.White,
                    strokeWidth = 2.5.dp,
                    modifier = Modifier.size(22.dp)
                )
                Text(
                    text = loadingLabel,
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                )
            }
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                // رن ٣٤: الدايرة اللي جوه الزرار كانت سهم رجوع (ArrowForward
                // بيتقلب في RTL)، فبانت كزرار رجوع مدفون جوه زرار الدخول.
                // اتشالت — الزرار بقى نصه في النص.
                Text(
                    text = label,
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        fontSize = 16.sp
                    )
                )
            }
        }
    }
}

@Composable
private fun AuthErrorBanner(errorMessage: String?) {
    AnimatedVisibility(visible = !errorMessage.isNullOrBlank()) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.errorContainer,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 12.dp)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.ErrorOutline,
                    contentDescription = "خطأ",
                    tint = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = errorMessage.orEmpty(),
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontWeight = FontWeight.Medium,
                        lineHeight = 19.sp
                    ),
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun SocialCircleButton(
    enabled: Boolean,
    onClick: () -> Unit,
    testTagName: String,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    Surface(
        shape = CircleShape,
        color = Color.White,
        border = BorderStroke(1.dp, AuthCapsuleBorder),
        modifier = modifier
            .size(56.dp)
            .shadow(
                elevation = 10.dp,
                shape = CircleShape,
                ambientColor = AuthBlueStart.copy(alpha = 0.10f),
                spotColor = AuthBlueStart.copy(alpha = 0.18f)
            )
            .clip(CircleShape)
            .then(
                if (enabled) {
                    Modifier.clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onClick
                    )
                } else {
                    Modifier
                }
            )
            .testTag(testTagName)
    ) {
        Box(contentAlignment = Alignment.Center) {
            content()
        }
    }
}

@Composable
private fun GoogleColorGlyph(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val strokeWidth = size.minDimension * 0.20f
        val inset = strokeWidth / 2f
        val arcSize = Size(size.width - strokeWidth, size.height - strokeWidth)
        val topLeft = Offset(inset, inset)

        // Red top arc
        drawArc(
            color = Color(0xFFEA4335),
            startAngle = -140f,
            sweepAngle = 95f,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = Stroke(width = strokeWidth, cap = StrokeCap.Butt)
        )
        // Yellow left arc
        drawArc(
            color = Color(0xFFFBBC05),
            startAngle = 140f,
            sweepAngle = 80f,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = Stroke(width = strokeWidth, cap = StrokeCap.Butt)
        )
        // Green bottom arc
        drawArc(
            color = Color(0xFF34A853),
            startAngle = 45f,
            sweepAngle = 98f,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = Stroke(width = strokeWidth, cap = StrokeCap.Butt)
        )
        // Blue right arc
        drawArc(
            color = Color(0xFF4285F4),
            startAngle = -10f,
            sweepAngle = 60f,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = Stroke(width = strokeWidth, cap = StrokeCap.Butt)
        )
        // Blue horizontal bar
        drawLine(
            color = Color(0xFF4285F4),
            start = Offset(size.width * 0.52f, size.height * 0.50f),
            end = Offset(size.width - inset, size.height * 0.50f),
            strokeWidth = strokeWidth,
            cap = StrokeCap.Butt
        )
    }
}

@Composable
private fun FacebookBlueGlyph(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .clip(CircleShape)
            .background(AuthFacebookBlue),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = "f",
            color = Color.White,
            fontSize = 18.sp,
            fontWeight = FontWeight.ExtraBold
        )
    }
}

@Composable
private fun ForgotPasswordDialog(
    initialEmail: String,
    isLoading: Boolean,
    onDismiss: () -> Unit,
    onSendReset: (String) -> Unit
) {
    var resetEmail by rememberSaveable { mutableStateOf(initialEmail) }

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        AlertDialog(
            onDismissRequest = onDismiss,
            containerColor = Color.White,
            shape = RoundedCornerShape(24.dp),
            title = {
                Text(
                    text = "إعادة تعيين كلمة المرور",
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = AuthTitleColor
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = "أدخل بريدك الإلكتروني وسنرسل لك رابطًا فوريًا من الخدمة السحابية لإعادة تعيين كلمة المرور.",
                        style = MaterialTheme.typography.bodySmall.copy(lineHeight = 20.sp),
                        color = AuthSubtitleColor
                    )
                    AuthCapsuleTextField(
                        value = resetEmail,
                        onValueChange = { resetEmail = it },
                        placeholder = "البريد الإلكتروني",
                        leadingIcon = Icons.Outlined.MailOutline,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Email,
                            imeAction = ImeAction.Done
                        ),
                        testTagName = "input_reset_password_email"
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = { onSendReset(resetEmail) },
                    enabled = !isLoading && resetEmail.isNotBlank(),
                    shape = RoundedCornerShape(50),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = AuthBlueStart,
                        contentColor = Color.White
                    ),
                    modifier = Modifier.testTag("btn_confirm_password_reset")
                ) {
                    Text(
                        text = if (isLoading) "جاري الإرسال..." else "إرسال الرابط",
                        fontWeight = FontWeight.Bold
                    )
                }
            },
            dismissButton = {
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("btn_cancel_password_reset")
                ) {
                    Text("إلغاء", color = AuthSubtitleColor)
                }
            }
        )
    }
}

/**
 * Free Firebase Verification Email screen shown once after Email/Password sign-up.
 * Users can verify right away via Firebase's free link, resend it, or enter the app directly.
 */
@Composable
fun EmailVerificationPromptScreen(
    viewModel: MainViewModel,
    profile: FirebaseUserProfile,
    verificationEmailSent: Boolean
) {
    val context = LocalContext.current
    val isAuthLoading by viewModel.isAuthLoading.collectAsState()
    val typography = MaterialTheme.typography

    AuthAtmosphericBackground {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding(),
            contentAlignment = Alignment.Center
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 460.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp, vertical = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                MutaallimLogoSquare()

                Spacer(modifier = Modifier.height(22.dp))

                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = Color.White,
                    border = BorderStroke(1.dp, AuthCapsuleBorder),
                    modifier = Modifier
                        .fillMaxWidth()
                        .shadow(
                            elevation = 14.dp,
                            shape = RoundedCornerShape(24.dp),
                            ambientColor = AuthBlueStart.copy(alpha = 0.08f),
                            spotColor = AuthBlueStart.copy(alpha = 0.16f)
                        )
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(22.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = AuthBlueStart.copy(alpha = 0.12f),
                            modifier = Modifier.size(64.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Default.MarkEmailRead,
                                    contentDescription = "تأكيد البريد الإلكتروني",
                                    tint = AuthBlueStart,
                                    modifier = Modifier.size(32.dp)
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(14.dp))

                        Text(
                            text = "تم إنشاء حسابك بنجاح",
                            style = typography.titleLarge.copy(fontWeight = FontWeight.ExtraBold),
                            color = AuthTitleColor,
                            textAlign = TextAlign.Center
                        )

                        Spacer(modifier = Modifier.height(8.dp))

                        Text(
                            text = if (verificationEmailSent) {
                                "أرسلنا رابط تحقق مجاني من الخدمة السحابية إلى بريدك الإلكتروني:"
                            } else {
                                "تم حفظ حسابك في الخدمة السحابية بنجاح. يمكنك إرسال رابط التحقق إلى بريدك:"
                            },
                            style = typography.bodySmall.copy(lineHeight = 20.sp),
                            color = AuthSubtitleColor,
                            textAlign = TextAlign.Center
                        )

                        Spacer(modifier = Modifier.height(6.dp))

                        Text(
                            text = profile.email.orEmpty(),
                            style = typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                            color = AuthBlueStart,
                            textAlign = TextAlign.Center
                        )

                        Spacer(modifier = Modifier.height(20.dp))

                        AuthGradientActionButton(
                            label = "المتابعة إلى متعلم",
                            isLoading = isAuthLoading,
                            loadingLabel = "جاري التحقق...",
                            testTagName = "btn_continue_after_verify_prompt",
                            onClick = { viewModel.continueAfterEmailVerificationPrompt() }
                        )

                        Spacer(modifier = Modifier.height(12.dp))

                        OutlinedButton(
                            onClick = {
                                viewModel.checkEmailVerificationStatus { _, msg ->
                                    Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                                }
                            },
                            enabled = !isAuthLoading,
                            shape = RoundedCornerShape(50),
                            border = BorderStroke(1.dp, AuthBlueStart.copy(alpha = 0.4f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("btn_check_email_verified")
                        ) {
                            Icon(
                                imageVector = Icons.Default.CheckCircle,
                                contentDescription = null,
                                tint = AuthBlueStart,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "لقد فعّلت الرابط — تحقق الآن",
                                style = typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                color = AuthBlueStart
                            )
                        }

                        Spacer(modifier = Modifier.height(6.dp))

                        TextButton(
                            onClick = {
                                viewModel.resendFirebaseVerificationEmail { _, msg ->
                                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                }
                            },
                            enabled = !isAuthLoading,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("btn_resend_verification_email")
                        ) {
                            Text(
                                text = "إعادة إرسال رابط التحقق",
                                style = typography.bodySmall.copy(fontWeight = FontWeight.Bold),
                                color = AuthSubtitleColor
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                Text(
                    text = "تعلّم أذكى كل يوم",
                    style = typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = AuthSubtitleColor.copy(alpha = 0.8f),
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

/**
 * One-time Google Sign-In profile completion screen in the exact same soft blue-white capsule style.
 * Pre-fills Name, Email, and Photo from Google; user confirms and adds Phone Number, Stage, and Grade.
 */
@Composable
fun GoogleProfileCompletionScreen(
    viewModel: MainViewModel,
    profile: FirebaseUserProfile
) {
    val context = LocalContext.current
    val isAuthLoading by viewModel.isAuthLoading.collectAsState()
    val authErrorMessage by viewModel.authErrorMessage.collectAsState()
    val typography = MaterialTheme.typography

    var fullName by rememberSaveable(profile.uid) {
        mutableStateOf(profile.displayName?.takeIf { it.isNotBlank() && it != "طالب متعلم" }.orEmpty())
    }
    var phoneNumber by rememberSaveable(profile.uid) { mutableStateOf("") }
    var selectedStage by remember(profile.uid) { mutableStateOf(AstraEducationStage.HIGH_SCHOOL) }
    var selectedGrade by rememberSaveable(profile.uid) { mutableStateOf(AstraEducationStage.HIGH_SCHOOL.defaultGrades.last()) }
    var stageMenuExpanded by remember { mutableStateOf(false) }
    var gradeMenuExpanded by remember { mutableStateOf(false) }

    AuthAtmosphericBackground {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding(),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 480.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp, vertical = 18.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Spacer(modifier = Modifier.height(10.dp))

                // Google Avatar (or Mutaallim Logo fallback) inside the signature rounded white container
                if (!profile.photoUrl.isNullOrBlank()) {
                    Surface(
                        shape = CircleShape,
                        color = Color.White,
                        border = BorderStroke(3.dp, Color.White),
                        modifier = Modifier
                            .size(100.dp)
                            .shadow(
                                elevation = 16.dp,
                                shape = CircleShape,
                                ambientColor = AuthBlueStart.copy(alpha = 0.20f),
                                spotColor = AuthBlueStart.copy(alpha = 0.30f)
                            )
                            .testTag("google_profile_avatar")
                    ) {
                        AsyncImage(
                            model = profile.photoUrl,
                            contentDescription = "صورة حساب Google",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxSize()
                                .clip(CircleShape)
                        )
                    }
                } else {
                    MutaallimLogoSquare()
                }

                Spacer(modifier = Modifier.height(18.dp))

                Text(
                    text = "استكمال بيانات الحساب",
                    style = typography.headlineMedium.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 25.sp
                    ),
                    color = AuthTitleColor,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "تم سحب بياناتك من Google، أضف رقم الموبايل وبياناتك الدراسية مرة واحدة فقط",
                    style = typography.bodySmall.copy(fontSize = 13.sp, lineHeight = 20.sp),
                    color = AuthSubtitleColor,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(22.dp))

                // 1. Pre-filled Name (editable/confirmable)
                AuthCapsuleTextField(
                    value = fullName,
                    onValueChange = {
                        viewModel.clearAuthError()
                        fullName = it
                    },
                    placeholder = "الاسم",
                    leadingIcon = Icons.Outlined.Person,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Text,
                        imeAction = ImeAction.Next
                    ),
                    testTagName = "input_google_complete_name"
                )

                Spacer(modifier = Modifier.height(12.dp))

                // 2. Pre-filled Google Email (read-only confirmation capsule)
                Surface(
                    shape = RoundedCornerShape(50),
                    color = Color.White.copy(alpha = 0.85f),
                    border = BorderStroke(1.dp, AuthCapsuleBorder),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                        .testTag("display_google_complete_email")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 15.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.MailOutline,
                            contentDescription = "البريد الإلكتروني",
                            tint = AuthBlueStart.copy(alpha = 0.85f),
                            modifier = Modifier.size(21.dp)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "البريد الإلكتروني",
                                style = typography.labelSmall.copy(fontSize = 11.sp),
                                color = AuthSubtitleColor
                            )
                            Text(
                                text = profile.email.orEmpty(),
                                style = typography.bodyMedium.copy(
                                    fontWeight = FontWeight.Medium,
                                    fontSize = 14.sp
                                ),
                                color = AuthTitleColor
                            )
                        }
                        Icon(
                            imageVector = Icons.Default.CheckCircle,
                            contentDescription = "موثق عبر Google",
                            tint = Color(0xFF10B981),
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // 3. Mobile phone — OPTIONAL. مفيش أي وظيفة في التطبيق بتتحقق من
                // الرقم ولا بتحتاجه، وكان بيحبس أي مستخدم جوجل جديد على الشاشة دي.
                AuthCapsuleTextField(
                    value = phoneNumber,
                    onValueChange = {
                        viewModel.clearAuthError()
                        phoneNumber = it
                    },
                    placeholder = "رقم الموبايل (اختياري)",
                    leadingIcon = Icons.Outlined.Phone,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Phone,
                        imeAction = ImeAction.Done
                    ),
                    testTagName = "input_google_complete_phone"
                )

                Spacer(modifier = Modifier.height(12.dp))

                // 4. Educational Stage Selector
                Box(modifier = Modifier.fillMaxWidth()) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = Color.White,
                        border = BorderStroke(1.dp, AuthCapsuleBorder),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp)
                            .shadow(
                                elevation = 8.dp,
                                shape = RoundedCornerShape(50),
                                ambientColor = AuthBlueStart.copy(alpha = 0.08f),
                                spotColor = AuthBlueStart.copy(alpha = 0.14f)
                            )
                            .clip(RoundedCornerShape(50))
                            .clickable { stageMenuExpanded = true }
                            .testTag("selector_google_complete_stage")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 18.dp, vertical = 15.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.School,
                                contentDescription = "المرحلة الدراسية",
                                tint = AuthBlueStart,
                                modifier = Modifier.size(21.dp)
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "المرحلة الدراسية",
                                    style = typography.labelSmall.copy(fontSize = 11.sp),
                                    color = AuthSubtitleColor
                                )
                                Text(
                                    text = selectedStage.titleAr,
                                    style = typography.bodyMedium.copy(
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 14.sp
                                    ),
                                    color = AuthTitleColor
                                )
                            }
                            Icon(
                                imageVector = Icons.Default.KeyboardArrowDown,
                                contentDescription = "اختيار المرحلة",
                                tint = AuthSubtitleColor,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }

                    DropdownMenu(
                        expanded = stageMenuExpanded,
                        onDismissRequest = { stageMenuExpanded = false },
                        modifier = Modifier.background(Color.White)
                    ) {
                        AstraEducationStage.entries.forEach { stage ->
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = stage.titleAr,
                                        style = typography.bodyMedium.copy(
                                            fontWeight = if (stage == selectedStage) FontWeight.Bold else FontWeight.Medium
                                        ),
                                        color = if (stage == selectedStage) AuthBlueStart else AuthTitleColor
                                    )
                                },
                                onClick = {
                                    selectedStage = stage
                                    selectedGrade = stage.defaultGrades.last()
                                    stageMenuExpanded = false
                                }
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // 5. Grade / Academic Year Selector
                Box(modifier = Modifier.fillMaxWidth()) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = Color.White,
                        border = BorderStroke(1.dp, AuthCapsuleBorder),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp)
                            .shadow(
                                elevation = 8.dp,
                                shape = RoundedCornerShape(50),
                                ambientColor = AuthBlueStart.copy(alpha = 0.08f),
                                spotColor = AuthBlueStart.copy(alpha = 0.14f)
                            )
                            .clip(RoundedCornerShape(50))
                            .clickable { gradeMenuExpanded = true }
                            .testTag("selector_google_complete_grade")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 18.dp, vertical = 15.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.School,
                                contentDescription = "الصف الدراسي",
                                tint = AuthBlueStart,
                                modifier = Modifier.size(21.dp)
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "الصف الدراسي",
                                    style = typography.labelSmall.copy(fontSize = 11.sp),
                                    color = AuthSubtitleColor
                                )
                                Text(
                                    text = selectedGrade,
                                    style = typography.bodyMedium.copy(
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 14.sp
                                    ),
                                    color = AuthTitleColor
                                )
                            }
                            Icon(
                                imageVector = Icons.Default.KeyboardArrowDown,
                                contentDescription = "اختيار الصف",
                                tint = AuthSubtitleColor,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }

                    DropdownMenu(
                        expanded = gradeMenuExpanded,
                        onDismissRequest = { gradeMenuExpanded = false },
                        modifier = Modifier.background(Color.White)
                    ) {
                        selectedStage.defaultGrades.forEach { grade ->
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = grade,
                                        style = typography.bodyMedium.copy(
                                            fontWeight = if (grade == selectedGrade) FontWeight.Bold else FontWeight.Medium
                                        ),
                                        color = if (grade == selectedGrade) AuthBlueStart else AuthTitleColor
                                    )
                                },
                                onClick = {
                                    selectedGrade = grade
                                    gradeMenuExpanded = false
                                }
                            )
                        }
                    }
                }

                AuthErrorBanner(errorMessage = authErrorMessage)

                Spacer(modifier = Modifier.height(20.dp))

                AuthGradientActionButton(
                    label = "تأكيد والمتابعة",
                    isLoading = isAuthLoading,
                    loadingLabel = "جاري حفظ البيانات...",
                    testTagName = "btn_google_complete_submit",
                    onClick = {
                        viewModel.completeGoogleSignInProfile(
                            displayName = fullName,
                            phoneNumber = phoneNumber,
                            educationalStageId = selectedStage.id,
                            gradeYear = selectedGrade
                        ) { _, msg ->
                            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                        }
                    }
                )

                Spacer(modifier = Modifier.height(12.dp))

                TextButton(
                    onClick = { viewModel.signOutFirebase(context) },
                    enabled = !isAuthLoading,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("btn_google_complete_switch_account")
                ) {
                    Text(
                        text = "تسجيل الدخول بحساب آخر",
                        style = typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                        color = AuthSubtitleColor
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))

                Text(
                    text = "تعلّم أذكى كل يوم",
                    style = typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = AuthSubtitleColor.copy(alpha = 0.8f),
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(bottom = 12.dp)
                )
            }
        }
    }
}
