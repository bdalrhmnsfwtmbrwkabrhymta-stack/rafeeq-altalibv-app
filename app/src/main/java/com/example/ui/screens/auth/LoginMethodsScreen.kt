package com.example.ui.screens.auth

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.MainViewModel
import com.example.ui.theme.AlexandriaFontFamily

/**
 * شاشة «طرق الدخول» — بتعرض الطرق المتاحة فعليًا في التطبيق بس.
 * كل طريقة هنا شغالة: Google · البريد/اسم المستخدم · حساب جديد.
 * مفيش طريقة معروضة من غير مسار حقيقي وراها.
 */
private val MethodsBgTop = Color(0xFFEAF2FF)
private val MethodsBgBottom = Color(0xFFF7FAFF)
private val MethodsTitle = Color(0xFF0F172A)
private val MethodsSubtitle = Color(0xFF64748B)
private val MethodsBorder = Color(0xFFE2ECF8)
private val MethodsBlue = Color(0xFF1A6FE3)

@Composable
fun LoginMethodsScreen(
    viewModel: MainViewModel,
    onNavigateBack: () -> Unit = {},
    onAuthenticated: () -> Unit = {}
) {
    val context = LocalContext.current
    val isAuthLoading by viewModel.isAuthLoading.collectAsState()
    val authErrorMessage by viewModel.authErrorMessage.collectAsState()
    val firebaseUser by viewModel.firebaseUser.collectAsState()

    // لو الطالب اختار طريقة محتاجة فورم، بنعرض شاشة الدخول/التسجيل الموجودة بنفس التصميم.
    var inlineMode by rememberSaveable { mutableStateOf<String?>(null) }

    LaunchedEffect(firebaseUser) {
        if (firebaseUser != null) onAuthenticated()
    }

    when (inlineMode) {
        "login" -> {
            GoogleAuthGateScreen(
                viewModel = viewModel,
                initialMode = AuthGateMode.LOGIN,
                showBackButton = true,
                onBack = { inlineMode = null },
                onAuthenticated = onAuthenticated
            )
            return
        }
        "register" -> {
            GoogleAuthGateScreen(
                viewModel = viewModel,
                initialMode = AuthGateMode.REGISTER,
                showBackButton = true,
                onBack = { inlineMode = null },
                onAuthenticated = onAuthenticated
            )
            return
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(MethodsBgTop, MethodsBgBottom)))
            .testTag("login_methods_screen")
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onNavigateBack, modifier = Modifier.size(40.dp)) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "رجوع", tint = MethodsTitle)
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            Surface(
                shape = RoundedCornerShape(28.dp),
                color = Color.White,
                border = BorderStroke(1.dp, MethodsBorder),
                shadowElevation = 6.dp,
                modifier = Modifier.size(84.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Default.Email,
                        contentDescription = null,
                        tint = MethodsBlue,
                        modifier = Modifier.size(38.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            Text(
                text = "متعلم",
                fontFamily = AlexandriaFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 26.sp,
                color = MethodsTitle
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "رفيق الطالب في المذاكرة والدفعات والأدوات",
                fontFamily = AlexandriaFontFamily,
                fontSize = 13.sp,
                color = MethodsSubtitle,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(26.dp))

            Text(
                text = "اختار طريقة الدخول",
                fontFamily = AlexandriaFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 16.sp,
                color = MethodsTitle,
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(modifier = Modifier.height(12.dp))

            MethodCard(
                title = "الدخول بحساب Google",
                subtitle = "أسرع طريقة — بياناتك الدراسية هتتجاب تلقائي",
                icon = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                primary = true,
                enabled = !isAuthLoading,
                testTag = "method_google",
                onClick = {
                    viewModel.signInWithGoogle(context) { success, message ->
                        if (!success && message.isNotBlank()) {
                            Toast.makeText(context, message, Toast.LENGTH_LONG).show()
                        }
                    }
                }
            )

            Spacer(modifier = Modifier.height(10.dp))

            MethodCard(
                title = "البريد الإلكتروني أو اسم المستخدم",
                subtitle = "لو عندك حساب بالفعل",
                icon = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                enabled = !isAuthLoading,
                testTag = "method_email_login",
                onClick = { inlineMode = "login" }
            )

            Spacer(modifier = Modifier.height(10.dp))

            MethodCard(
                title = "إنشاء حساب جديد",
                subtitle = "دقيقة واحدة، وبياناتك تتحفظ معاك",
                icon = Icons.Default.PersonAdd,
                enabled = !isAuthLoading,
                testTag = "method_register",
                onClick = { inlineMode = "register" }
            )

            if (isAuthLoading) {
                Spacer(modifier = Modifier.height(18.dp))
                CircularProgressIndicator(color = MethodsBlue, strokeWidth = 3.dp, modifier = Modifier.size(28.dp))
            }

            val error = authErrorMessage
            if (!error.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(14.dp))
                Text(
                    text = error,
                    fontFamily = AlexandriaFontFamily,
                    fontSize = 12.5.sp,
                    color = Color(0xFFB91C1C),
                    textAlign = TextAlign.Center
                )
            }

            Spacer(modifier = Modifier.height(26.dp))

            Text(
                text = "بالدخول أنت بتوافق على شروط الاستخدام وسياسة الخصوصية.",
                fontFamily = AlexandriaFontFamily,
                fontSize = 11.sp,
                color = MethodsSubtitle,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun MethodCard(
    title: String,
    subtitle: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    enabled: Boolean,
    testTag: String,
    primary: Boolean = false,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = if (primary) MethodsBlue else Color.White,
        border = if (primary) null else BorderStroke(1.dp, MethodsBorder),
        shadowElevation = if (primary) 4.dp else 0.dp,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, onClick = onClick)
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    fontFamily = AlexandriaFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.5.sp,
                    color = if (primary) Color.White else MethodsTitle
                )
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = subtitle,
                    fontFamily = AlexandriaFontFamily,
                    fontSize = 11.5.sp,
                    color = if (primary) Color.White.copy(alpha = 0.85f) else MethodsSubtitle
                )
            }
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (primary) Color.White else MethodsSubtitle,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}
