package com.example.ui.screens.admin

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.domain.admin.AdminAuthManager
import com.example.domain.admin.AdminServerAuth
import com.example.domain.admin.AdminSession
import kotlinx.coroutines.launch

private val AdminBgDarkTop = Color(0xFF090F1F)
private val AdminBgDarkMid = Color(0xFF101935)
private val AdminBgDarkBottom = Color(0xFF151738)
private val AdminSurfaceCard = Color(0xFF16203B)
private val AdminAccentIndigo = Color(0xFF5B6CFF)
private val AdminAccentPurple = Color(0xFF8B5CF6)
private val AdminBorderSubtle = Color(0xFF2B3A63)
private val AdminTextPrimary = Color(0xFFF3F6FF)
private val AdminTextMuted = Color(0xFF9EB0D6)
private val AdminErrorBg = Color(0xFF3A1624)
private val AdminErrorBorder = Color(0xFFEF4444)
private val AdminErrorText = Color(0xFFFCA5A5)

/**
 * Isolated root host for the Admin Portal.
 * Switches between [AdminSignInScreen] and [AdminDashboardScreen] strictly based on
 * verified `admins/{uid}` presence in Firestore.
 */
@Composable
fun AdminPortalHostScreen(
    onExitPortal: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val authManager = remember(context.applicationContext) {
        AdminAuthManager(context.applicationContext)
    }

    var isCheckingSession by remember { mutableStateOf(true) }
    var verifiedSession by remember { mutableStateOf<AdminSession?>(null) }

    LaunchedEffect(authManager) {
        isCheckingSession = true
        verifiedSession = runCatching { authManager.checkExistingVerifiedAdminSession() }.getOrNull()
        isCheckingSession = false
    }

    when {
        isCheckingSession -> {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(AdminBgDarkTop, AdminBgDarkMid, AdminBgDarkBottom)
                            )
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        CircularProgressIndicator(color = AdminAccentIndigo)
                        Text(
                            text = "جاري التحقق من الجلسة...",
                            style = MaterialTheme.typography.bodyMedium,
                            color = AdminTextMuted
                        )
                    }
                }
            }
        }

        verifiedSession == null -> {
            AdminSignInScreen(
                authManager = authManager,
                onAdminVerified = { session -> verifiedSession = session },
                onBack = onExitPortal
            )
        }

        else -> {
            val activeSession = verifiedSession!!
            AdminDashboardScreen(
                session = activeSession,
                onSignOut = {
                    scope.launch {
                        authManager.signOutAdmin()
                        verifiedSession = null
                        onExitPortal()
                    }
                },
                onSessionRevoked = {
                    scope.launch {
                        authManager.signOutAdmin()
                        verifiedSession = null
                    }
                }
            )
        }
    }
}

/**
 * Dedicated Admin Sign-In screen with a completely distinct dark executive security design,
 * separate from the normal user's light-blue login screen.
 * Requires Email + Password via Firebase Auth + strict Firestore `admins/{uid}` check.
 */
@Composable
fun AdminSignInScreen(
    authManager: AdminAuthManager,
    onAdminVerified: (AdminSession) -> Unit,
    onBack: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val typography = MaterialTheme.typography

    val context = LocalContext.current
    val serverAuth = remember { AdminServerAuth(context) }

    var phone by rememberSaveable { mutableStateOf("") }
    var email by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    var confirmPassword by rememberSaveable { mutableStateOf("") }
    var setupCode by rememberSaveable { mutableStateOf("") }
    var setupRequired by rememberSaveable { mutableStateOf(false) }
    var useEmailLogin by rememberSaveable { mutableStateOf(false) }
    var showPassword by remember { mutableStateOf(false) }
    var isSubmitting by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var statusMessage by remember { mutableStateOf<String?>(null) }

    BackHandler(onBack = onBack)

    // رسالة واحدة واضحة لكل احتمال: بيانات غلط، سيرفر مش متاح، محتاج إعداد، أو تم.
    fun messageFor(t: Throwable): String {
        val raw = t.localizedMessage?.takeIf { it.isNotBlank() }
        return when (t) {
            is java.net.UnknownHostException,
            is java.net.ConnectException,
            is java.net.SocketTimeoutException,
            is javax.net.ssl.SSLException,
            is java.io.IOException ->
                "مش قادر أوصل بالسيرفر (${serverAuth.baseUrl}). اتأكد إن اللابتوب شغال وإن الجهاز على نفس الشبكة."
            else -> raw ?: "حصلت مشكلة غير متوقعة. جرّب تاني."
        }
    }

    fun submitServerLogin() {
        if (isSubmitting) return
        scope.launch {
            isSubmitting = true
            errorMessage = null
            statusMessage = null
            try {
                serverAuth.login(phone = phone, password = password).onSuccess { outcome ->
                    if (outcome.setupRequired) {
                        // السيرفر لسه مفيش فيه باسورد: خانة كود الإعداد + التأكيد بتظهر تحت
                        setupRequired = true
                        errorMessage = "أول مرة على السيرفر: اكتب كود الإعداد، وأكد الرقم السري، وبعدها اضغط الزرار."
                    } else {
                        val session = outcome.session
                        if (session != null) {
                            password = ""
                            confirmPassword = ""
                            setupCode = ""
                            statusMessage = "تم — جاري فتح لوحة الإدارة."
                            onAdminVerified(session)
                        } else {
                            errorMessage = "السيرفر مرجّعش جلسة. جرّب تاني."
                        }
                    }
                }.onFailure { err -> errorMessage = messageFor(err) }
            } catch (t: Throwable) {
                errorMessage = messageFor(t)
            } finally {
                isSubmitting = false
            }
        }
    }

    fun submitSetup() {
        if (isSubmitting) return
        if (password != confirmPassword) {
            errorMessage = "الرقم السري والتأكيد مش زي بعض."
            return
        }
        val firebaseUid = runCatching {
            com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.uid
        }.getOrNull().orEmpty()
        scope.launch {
            isSubmitting = true
            errorMessage = null
            statusMessage = null
            try {
                serverAuth.setSecret(
                    phone = phone,
                    password = password,
                    uid = firebaseUid,
                    setupCode = setupCode
                ).onSuccess { session ->
                    password = ""
                    confirmPassword = ""
                    setupCode = ""
                    statusMessage = "تم — جاري فتح لوحة الإدارة."
                    onAdminVerified(session)
                }.onFailure { err -> errorMessage = messageFor(err) }
            } catch (t: Throwable) {
                errorMessage = messageFor(t)
            } finally {
                isSubmitting = false
            }
        }
    }

    fun submitLogin() {
        if (useEmailLogin) {
            if (isSubmitting) return
            scope.launch {
                isSubmitting = true
                errorMessage = null
                statusMessage = null
                try {
                    authManager.signInAdmin(email = email, password = password).onSuccess { session ->
                        password = ""
                        statusMessage = "تم — جاري فتح لوحة الإدارة."
                        onAdminVerified(session)
                    }.onFailure { err -> errorMessage = messageFor(err) }
                } catch (t: Throwable) {
                    errorMessage = messageFor(t)
                } finally {
                    isSubmitting = false
                }
            }
        } else if (setupRequired) {
            submitSetup()
        } else {
            submitServerLogin()
        }
    }

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(AdminBgDarkTop, AdminBgDarkMid, AdminBgDarkBottom)
                    )
                )
        ) {
            // Subtle dark ambient geometric accents (distinct from normal light login)
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .offset(x = 70.dp, y = (-50).dp)
                    .size(220.dp)
                    .clip(CircleShape)
                    .background(
                        Brush.radialGradient(
                            listOf(AdminAccentIndigo.copy(alpha = 0.24f), Color.Transparent)
                        )
                    )
            )
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .offset(x = (-60).dp, y = 60.dp)
                    .size(240.dp)
                    .clip(CircleShape)
                    .background(
                        Brush.radialGradient(
                            listOf(AdminAccentPurple.copy(alpha = 0.22f), Color.Transparent)
                        )
                    )
            )

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .imePadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 22.dp, vertical = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Top Back Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Start
                ) {
                    Surface(
                        shape = CircleShape,
                        color = AdminSurfaceCard,
                        border = BorderStroke(1.dp, AdminBorderSubtle),
                        modifier = Modifier.size(48.dp)
                    ) {
                        IconButton(
                            onClick = onBack,
                            modifier = Modifier.testTag("btn_admin_signin_back")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "رجوع",
                                tint = AdminTextPrimary
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(28.dp))

                // Executive Security Emblem
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = AdminSurfaceCard,
                    border = BorderStroke(1.5.dp, AdminAccentIndigo.copy(alpha = 0.55f)),
                    shadowElevation = 12.dp,
                    modifier = Modifier.size(84.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.linearGradient(
                                    listOf(
                                        AdminAccentIndigo.copy(alpha = 0.28f),
                                        AdminAccentPurple.copy(alpha = 0.24f)
                                    )
                                )
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Shield,
                            contentDescription = "بوابة الإدارة",
                            tint = AdminTextPrimary,
                            modifier = Modifier.size(40.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(20.dp))

                Text(
                    text = "بوابة الإدارة المحمية",
                    style = typography.headlineSmall.copy(fontWeight = FontWeight.ExtraBold),
                    color = AdminTextPrimary,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(6.dp))

                Text(
                    text = "الدخول مقتصر على الحسابات المعتمدة في سجل الإدارة",
                    style = typography.bodySmall,
                    color = AdminTextMuted,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(28.dp))

                // Sign-In Form Card
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = AdminSurfaceCard,
                    border = BorderStroke(1.dp, AdminBorderSubtle),
                    shadowElevation = 10.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 460.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        // Honest Error Banner
                        AnimatedVisibility(visible = !errorMessage.isNullOrBlank()) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = AdminErrorBg,
                                border = BorderStroke(1.dp, AdminErrorBorder.copy(alpha = 0.65f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("admin_signin_error_banner")
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.ErrorOutline,
                                        contentDescription = "تنبيه خطأ",
                                        tint = AdminErrorBorder,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Text(
                                        text = errorMessage.orEmpty(),
                                        style = typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                                        color = AdminErrorText
                                    )
                                }
                            }
                        }

                        // Phone Input — مقنّع زي الباسورد
                        if (!useEmailLogin) {
                            OutlinedTextField(
                                value = phone,
                                onValueChange = {
                                    phone = it
                                    errorMessage = null
                                },
                                label = { Text("رقم الموبايل", color = AdminTextMuted) },
                                placeholder = { Text("01xxxxxxxxx", color = AdminTextMuted.copy(alpha = 0.5f)) },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Default.Phone,
                                        contentDescription = null,
                                        tint = AdminAccentIndigo
                                    )
                                },
                                visualTransformation = PasswordVisualTransformation(),
                                singleLine = true,
                                enabled = !isSubmitting,
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = KeyboardType.Phone,
                                    imeAction = ImeAction.Next
                                ),
                                shape = RoundedCornerShape(16.dp),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedTextColor = AdminTextPrimary,
                                    unfocusedTextColor = AdminTextPrimary,
                                    focusedBorderColor = AdminAccentIndigo,
                                    unfocusedBorderColor = AdminBorderSubtle,
                                    focusedContainerColor = AdminBgDarkTop.copy(alpha = 0.55f),
                                    unfocusedContainerColor = AdminBgDarkTop.copy(alpha = 0.4f),
                                    cursorColor = AdminAccentIndigo
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("input_admin_phone")
                            )
                        } else {
                        OutlinedTextField(
                            value = email,
                            onValueChange = {
                                email = it
                                errorMessage = null
                            },
                            label = { Text("البريد الإلكتروني الإداري", color = AdminTextMuted) },
                            placeholder = { Text("admin@domain.com", color = AdminTextMuted.copy(alpha = 0.5f)) },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Default.Email,
                                    contentDescription = null,
                                    tint = AdminAccentIndigo
                                )
                            },
                            singleLine = true,
                            enabled = !isSubmitting,
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Email,
                                imeAction = ImeAction.Next
                            ),
                            shape = RoundedCornerShape(16.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedTextColor = AdminTextPrimary,
                                unfocusedTextColor = AdminTextPrimary,
                                focusedBorderColor = AdminAccentIndigo,
                                unfocusedBorderColor = AdminBorderSubtle,
                                focusedContainerColor = AdminBgDarkTop.copy(alpha = 0.55f),
                                unfocusedContainerColor = AdminBgDarkTop.copy(alpha = 0.4f),
                                cursorColor = AdminAccentIndigo
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("input_admin_email")
                        )

                        }

                        // Password Input
                        OutlinedTextField(
                            value = password,
                            onValueChange = {
                                password = it
                                errorMessage = null
                            },
                            label = { Text("كلمة المرور", color = AdminTextMuted) },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Default.Lock,
                                    contentDescription = null,
                                    tint = AdminAccentIndigo
                                )
                            },
                            trailingIcon = {
                                IconButton(
                                    onClick = { showPassword = !showPassword },
                                    modifier = Modifier.testTag("btn_admin_toggle_password")
                                ) {
                                    Icon(
                                        imageVector = if (showPassword) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                        contentDescription = if (showPassword) "إخفاء كلمة المرور" else "إظهار كلمة المرور",
                                        tint = AdminTextMuted
                                    )
                                }
                            },
                            visualTransformation = if (showPassword) {
                                VisualTransformation.None
                            } else {
                                PasswordVisualTransformation()
                            },
                            singleLine = true,
                            enabled = !isSubmitting,
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Password,
                                imeAction = ImeAction.Done
                            ),
                            keyboardActions = KeyboardActions(onDone = { submitLogin() }),
                            shape = RoundedCornerShape(16.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedTextColor = AdminTextPrimary,
                                unfocusedTextColor = AdminTextPrimary,
                                focusedBorderColor = AdminAccentIndigo,
                                unfocusedBorderColor = AdminBorderSubtle,
                                focusedContainerColor = AdminBgDarkTop.copy(alpha = 0.55f),
                                unfocusedContainerColor = AdminBgDarkTop.copy(alpha = 0.4f),
                                cursorColor = AdminAccentIndigo
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("input_admin_password")
                        )

                        if (setupRequired) {
                            Spacer(modifier = Modifier.height(10.dp))
                            OutlinedTextField(
                                value = confirmPassword,
                                onValueChange = {
                                    confirmPassword = it
                                    errorMessage = null
                                },
                                label = { Text("تأكيد الرقم السري", color = AdminTextMuted) },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Default.Lock,
                                        contentDescription = null,
                                        tint = AdminAccentIndigo
                                    )
                                },
                                visualTransformation = PasswordVisualTransformation(),
                                singleLine = true,
                                enabled = !isSubmitting,
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = KeyboardType.Password,
                                    imeAction = ImeAction.Next
                                ),
                                shape = RoundedCornerShape(16.dp),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedTextColor = AdminTextPrimary,
                                    unfocusedTextColor = AdminTextPrimary,
                                    focusedBorderColor = AdminAccentIndigo,
                                    unfocusedBorderColor = AdminBorderSubtle,
                                    focusedContainerColor = AdminBgDarkTop.copy(alpha = 0.55f),
                                    unfocusedContainerColor = AdminBgDarkTop.copy(alpha = 0.4f),
                                    cursorColor = AdminAccentIndigo
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("input_admin_confirm_password")
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            OutlinedTextField(
                                value = setupCode,
                                onValueChange = {
                                    setupCode = it
                                    errorMessage = null
                                },
                                label = { Text("كود الإعداد (مرة واحدة)", color = AdminTextMuted) },
                                singleLine = true,
                                enabled = !isSubmitting,
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = KeyboardType.Ascii,
                                    imeAction = ImeAction.Done
                                ),
                                keyboardActions = KeyboardActions(onDone = { submitLogin() }),
                                shape = RoundedCornerShape(16.dp),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedTextColor = AdminTextPrimary,
                                    unfocusedTextColor = AdminTextPrimary,
                                    focusedBorderColor = AdminAccentIndigo,
                                    unfocusedBorderColor = AdminBorderSubtle,
                                    focusedContainerColor = AdminBgDarkTop.copy(alpha = 0.55f),
                                    unfocusedContainerColor = AdminBgDarkTop.copy(alpha = 0.4f),
                                    cursorColor = AdminAccentIndigo
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("input_admin_setup_code")
                            )
                        }

                        Spacer(modifier = Modifier.height(4.dp))

                        // Submit Button
                        Button(
                            onClick = { submitLogin() },
                            enabled = !isSubmitting,
                            shape = RoundedCornerShape(16.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = AdminAccentIndigo,
                                contentColor = Color.White,
                                disabledContainerColor = AdminBorderSubtle,
                                disabledContentColor = AdminTextMuted
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 54.dp)
                                .testTag("btn_admin_sign_in")
                        ) {
                            if (isSubmitting) {
                                CircularProgressIndicator(
                                    color = Color.White,
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = "جاري التحقق من الصلاحية...",
                                    style = typography.labelLarge.copy(fontWeight = FontWeight.Bold)
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Default.VerifiedUser,
                                    contentDescription = null,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = if (setupRequired) "إعداد الرقم السري والدخول" else "التحقق والدخول للوحة الإدارة",
                                    style = typography.labelLarge.copy(fontWeight = FontWeight.Bold, fontSize = 15.sp)
                                )
                            }
                        }
                        // رسالة الحالة تحت الزرار — تفضل ظاهرة والشاشة مفتوحة
                        if (!statusMessage.isNullOrBlank()) {
                            Text(
                                text = statusMessage.orEmpty(),
                                style = typography.bodySmall.copy(fontWeight = FontWeight.Bold),
                                color = Color(0xFF34D399),
                                textAlign = TextAlign.Center,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("admin_signin_status")
                            )
                        }
                        if (!setupRequired) {
                            TextButton(
                                onClick = {
                                    useEmailLogin = !useEmailLogin
                                    errorMessage = null
                                    password = ""
                                },
                                modifier = Modifier
                                    .align(Alignment.CenterHorizontally)
                                    .testTag("btn_admin_toggle_method")
                            ) {
                                Text(
                                    text = if (useEmailLogin) "الدخول برقم الموبايل" else "الدخول بالبريد الإلكتروني",
                                    style = typography.labelMedium,
                                    color = AdminTextMuted
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(18.dp))

                Text(
                    text = "يتم التحقق من الصلاحية على السيرفر، ويُرفض أي حساب غير مصرح له فورًا.",
                    style = typography.labelSmall,
                    color = AdminTextMuted.copy(alpha = 0.8f),
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 16.dp)
                )

                Spacer(modifier = Modifier.height(6.dp))

                Text(
                    text = "السيرفر: ${serverAuth.baseUrl}",
                    style = typography.labelSmall,
                    color = AdminTextMuted.copy(alpha = 0.55f),
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .padding(horizontal = 16.dp)
                        .testTag("txt_admin_server_url")
                )
            }
        }
    }
}
