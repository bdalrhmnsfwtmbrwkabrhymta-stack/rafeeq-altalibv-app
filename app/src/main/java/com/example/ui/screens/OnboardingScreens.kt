package com.example.ui.screens

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.graphics.Shadow
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.Login
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Smartphone
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.material.icons.outlined.Code
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.preferences.UserSettings
import com.example.ui.MainViewModel
import com.example.ui.components.AutoSizeText
import com.example.ui.theme.AlexandriaFontFamily
import com.example.ui.theme.VibrantEmerald
import com.example.ui.theme.HeaderBrandAmiriFontFamily
import com.example.ui.theme.ReadexProFontFamily
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Modern Onboarding & Auth Flow matching the user's screenshots:
 * 
 * 1. OnboardingScreen: 4 Slides with illustrations, skip button, indicators, and "التالي / يلا نبدأ"
 * 2. StudentLoginScreen: Clean UI, top squircle book badge, "رفيق الطالب", "ادخل وذاكر", "أنشئ حساب جديد"
 * 3. StudentRegisterScreen: Full sign up form with Name, Phone, Password, Confirm Password, Referral Code
 * 4. SplashScreen: Elegant launch gradient
 */

data class OnboardingSlideData(
    val imageResId: Int,
    val title: String,
    val description: String,
    val accentColor: Color = Color(0xFF7C3AED)
)

@Composable
fun OnboardingScreen(
    onFinishOnboarding: () -> Unit
) {
    val slides = remember {
        listOf(
            OnboardingSlideData(
                imageResId = R.drawable.img_onboard_books_1790833711336,
                title = "ارفع محاضرتك",
                description = "صوت، فيديو، أو حتى صورة — وإحنا نحولها لنص تذاكر منه.",
                accentColor = Color(0xFF7C3AED)
            ),
            OnboardingSlideData(
                imageResId = R.drawable.img_onboard_ai_1790833727348,
                title = "الذكاء يشتغل معاك",
                description = "ملخصات، ملازم، بنوك أسئلة، فلاش كاردز، خرائط ذهنية، وشات يجاوبك من محاضرتك.",
                accentColor = Color(0xFF6366F1)
            ),
            OnboardingSlideData(
                imageResId = R.drawable.img_onboard_streak_1790833741799,
                title = "ذاكر كل يوم",
                description = "مؤقت مذاكرة، مراجعة متباعدة، سلسلة وإنجازات تحفزك — والتقدم بيتسجل ليك.",
                accentColor = Color(0xFF8B5CF6)
            ),
            OnboardingSlideData(
                imageResId = R.drawable.img_onboard_library_1790833757182,
                title = "مكتبتك معاك",
                description = "كل اللي بتعمله بيتحفظ منظم حسب المادة — تفتحه وتراجعه في أي وقت.",
                accentColor = Color(0xFF7C3AED)
            )
        )
    }

    var currentSlideIndex by remember { mutableIntStateOf(0) }
    val currentSlide = slides[currentSlideIndex]

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = Color(0xFFF8FAFC)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color(0xFFEDE9FE).copy(alpha = 0.45f),
                            Color(0xFFF8FAFC),
                            Color(0xFFF1F5F9)
                        )
                    )
                )
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp, vertical = 20.dp)
        ) {
            // Top Bar: "تخطي" Button on top start
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter),
                horizontalArrangement = Arrangement.Start,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(
                    onClick = onFinishOnboarding,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = "تخطي",
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF7C3AED)
                    )
                }
            }

            // Main Content: Animated Illustration + Title + Description
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.Center)
                    .padding(vertical = 40.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                AnimatedContent(
                    targetState = currentSlideIndex,
                    transitionSpec = {
                        (fadeIn(animationSpec = tween(300)) + scaleIn(initialScale = 0.92f))
                            .togetherWith(fadeOut(animationSpec = tween(200)) + scaleOut(targetScale = 1.05f))
                    },
                    label = "slide_image"
                ) { targetIndex ->
                    val slide = slides[targetIndex]
                    Surface(
                        shape = RoundedCornerShape(28.dp),
                        color = Color.Transparent,
                        modifier = Modifier
                            .size(280.dp)
                            .padding(12.dp)
                    ) {
                        Image(
                            painter = painterResource(id = slide.imageResId),
                            contentDescription = slide.title,
                            modifier = Modifier
                                .fillMaxSize()
                                .clip(RoundedCornerShape(24.dp)),
                            contentScale = ContentScale.Fit
                        )
                    }
                }

                Spacer(modifier = Modifier.height(32.dp))

                AnimatedContent(
                    targetState = currentSlideIndex,
                    transitionSpec = {
                        fadeIn(animationSpec = tween(300))
                            .togetherWith(fadeOut(animationSpec = tween(200)))
                    },
                    label = "slide_text"
                ) { targetIndex ->
                    val slide = slides[targetIndex]
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(horizontal = 16.dp)
                    ) {
                        Text(
                            text = slide.title,
                            fontSize = 28.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color(0xFF1E1B4B),
                            textAlign = TextAlign.Center
                        )

                        Spacer(modifier = Modifier.height(14.dp))

                        Text(
                            text = slide.description,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Medium,
                            color = Color(0xFF64748B),
                            textAlign = TextAlign.Center,
                            lineHeight = 24.sp
                        )
                    }
                }
            }

            // Bottom Section: Indicators + Primary Button
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Page Indicator Dots
                Row(
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(bottom = 24.dp)
                ) {
                    slides.forEachIndexed { index, _ ->
                        val isSelected = index == currentSlideIndex
                        Box(
                            modifier = Modifier
                                .padding(horizontal = 4.dp)
                                .height(8.dp)
                                .width(if (isSelected) 28.dp else 8.dp)
                                .clip(CircleShape)
                                .background(
                                    if (isSelected) Color(0xFF7C3AED)
                                    else Color(0xFFCBD5E1)
                                )
                        )
                    }
                }

                // Primary Next / Get Started Pill Button
                Button(
                    onClick = {
                        if (currentSlideIndex < slides.size - 1) {
                            currentSlideIndex++
                        } else {
                            onFinishOnboarding()
                        }
                    },
                    shape = RoundedCornerShape(24.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFF7C3AED)
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                        .shadow(elevation = 8.dp, shape = RoundedCornerShape(24.dp), spotColor = Color(0xFF7C3AED).copy(alpha = 0.5f))
                ) {
                    Text(
                        text = if (currentSlideIndex == slides.size - 1) "يلا نبدأ" else "التالي",
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                }
            }
        }
    }
}

/**
 * Student Login Screen matching Screenshot 1 exactly
 */
@Composable
fun StudentLoginScreen(
    viewModel: MainViewModel,
    userSettings: UserSettings,
    onNavigateToRegister: () -> Unit,
    onLoginSuccess: () -> Unit
) {
    val context = LocalContext.current
    var phoneNumber by remember { mutableStateOf(userSettings.whatsappNumber.ifBlank { userSettings.savedLoginPhone }) }
    var password by remember { mutableStateOf(userSettings.studentPassword.ifBlank { userSettings.savedLoginPin }) }
    var isPasswordVisible by remember { mutableStateOf(false) }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = Color(0xFFF8FAFC)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color(0xFFEDE9FE).copy(alpha = 0.5f),
                            Color(0xFFF8FAFC),
                            Color(0xFFF1F5F9)
                        )
                    )
                )
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp, vertical = 24.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Spacer(modifier = Modifier.height(20.dp))

                // Top Squircle Badge with Book Icon
                Surface(
                    shape = RoundedCornerShape(26.dp),
                    color = Color.Transparent,
                    modifier = Modifier
                        .size(96.dp)
                        .shadow(elevation = 12.dp, shape = RoundedCornerShape(26.dp), spotColor = Color(0xFF7C3AED).copy(alpha = 0.4f))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.linearGradient(
                                    colors = listOf(Color(0xFF8B5CF6), Color(0xFF6D28D9))
                                )
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.MenuBook,
                            contentDescription = "شعار مُتعلِّم",
                            tint = Color.White,
                            modifier = Modifier.size(44.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(20.dp))

                // App Brand Name: "مُتعلِّم"
                Text(
                    text = "مُتعلِّم",
                    fontSize = 32.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFF1A6FE3),
                    letterSpacing = (-0.5).sp
                )

                Spacer(modifier = Modifier.height(6.dp))

                Text(
                    text = "طريقك نحو مستقبل أفضل",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    color = Color(0xFF64748B)
                )

                Spacer(modifier = Modifier.height(36.dp))

                // Input Field 1: Phone Number (رقم الهاتف)
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = Color.White,
                    border = BorderStroke(1.dp, Color(0xFFE2E8F0)),
                    shadowElevation = 2.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    OutlinedTextField(
                        value = phoneNumber,
                        onValueChange = { phoneNumber = it },
                        placeholder = {
                            Text(
                                text = "رقم الهاتف",
                                color = Color(0xFF94A3B8),
                                fontSize = 15.sp
                            )
                        },
                        trailingIcon = {
                            Icon(
                                imageVector = Icons.Outlined.Smartphone,
                                contentDescription = null,
                                tint = Color(0xFF64748B)
                            )
                        },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = Color.Transparent,
                            unfocusedBorderColor = Color.Transparent,
                            focusedContainerColor = Color.White,
                            unfocusedContainerColor = Color.White
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp)
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))

                // Input Field 2: Password (كلمة السر)
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = Color.White,
                    border = BorderStroke(1.dp, Color(0xFFE2E8F0)),
                    shadowElevation = 2.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        placeholder = {
                            Text(
                                text = "كلمة السر",
                                color = Color(0xFF94A3B8),
                                fontSize = 15.sp
                            )
                        },
                        trailingIcon = {
                            Icon(
                                imageVector = Icons.Outlined.Lock,
                                contentDescription = null,
                                tint = Color(0xFF64748B)
                            )
                        },
                        leadingIcon = {
                            IconButton(onClick = { isPasswordVisible = !isPasswordVisible }) {
                                Icon(
                                    imageVector = if (isPasswordVisible) Icons.Outlined.Visibility else Icons.Outlined.VisibilityOff,
                                    contentDescription = if (isPasswordVisible) "إخفاء كلمة المرور" else "إظهار كلمة المرور",
                                    tint = Color(0xFF94A3B8)
                                )
                            }
                        },
                        visualTransformation = if (isPasswordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = Color.Transparent,
                            unfocusedBorderColor = Color.Transparent,
                            focusedContainerColor = Color.White,
                            unfocusedContainerColor = Color.White
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp)
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Forgot Password link
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Start
                ) {
                    TextButton(
                        onClick = {
                            Toast.makeText(context, "يمكنك تسجيل الدخول مباشرة برقم هاتفك أو إنشاء حساب جديد", Toast.LENGTH_SHORT).show()
                        },
                        contentPadding = PaddingValues(0.dp)
                    ) {
                        Text(
                            text = "نسيت كلمة السر؟",
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF475569)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(20.dp))

                // Primary Button: "ادخل وذاكر"
                Button(
                    onClick = {
                        val trimmedPhone = phoneNumber.trim()
                        if (trimmedPhone.isBlank()) {
                            Toast.makeText(context, "يرجى كتابة رقم الهاتف", Toast.LENGTH_SHORT).show()
                            return@Button
                        }
                        if (password.isBlank()) {
                            Toast.makeText(context, "يرجى كتابة الرقم السري", Toast.LENGTH_SHORT).show()
                            return@Button
                        }

                        viewModel.loginStudentAccount(
                            phone = trimmedPhone,
                            passwordPin = password,
                            onResult = { isSuccess, message ->
                                if (isSuccess) {
                                    Toast.makeText(context, message, Toast.LENGTH_LONG).show()
                                    onLoginSuccess()
                                } else {
                                    Toast.makeText(context, message, Toast.LENGTH_LONG).show()
                                }
                            }
                        )
                    },
                    shape = RoundedCornerShape(24.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF7C3AED)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                        .shadow(elevation = 8.dp, shape = RoundedCornerShape(24.dp), spotColor = Color(0xFF7C3AED).copy(alpha = 0.5f))
                ) {
                    Text(
                        text = "ادخل وذاكر",
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                }

                Spacer(modifier = Modifier.height(28.dp))

                // Separator: "أول مرة هنا؟"
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    HorizontalDivider(modifier = Modifier.weight(1f), color = Color(0xFFCBD5E1))
                    Text(
                        text = "أول مرة هنا؟",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = Color(0xFF64748B),
                        modifier = Modifier.padding(horizontal = 14.dp)
                    )
                    HorizontalDivider(modifier = Modifier.weight(1f), color = Color(0xFFCBD5E1))
                }

                Spacer(modifier = Modifier.height(24.dp))

                // Secondary Button: "أنشئ حساب جديد 👤+"
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = Color(0xFFF1F5F9).copy(alpha = 0.8f),
                    border = BorderStroke(1.dp, Color(0xFFE2E8F0)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .clickable { onNavigateToRegister() }
                ) {
                    Row(
                        modifier = Modifier.fillMaxSize(),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "أنشئ حساب جديد",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF1E1B4B)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Icon(
                            imageVector = Icons.Default.PersonAdd,
                            contentDescription = null,
                            tint = Color(0xFF7C3AED),
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(24.dp))
            }
        }
    }
}

/**
 * Student Registration Screen matching Screenshot 2 exactly
 */
@Composable
fun StudentRegisterScreen(
    viewModel: MainViewModel,
    userSettings: UserSettings,
    onNavigateToLogin: () -> Unit,
    onRegisterSuccess: () -> Unit
) {
    val context = LocalContext.current
    var name by remember { mutableStateOf(if (userSettings.userName != "الطالب المجتهد" && userSettings.userName != "طالب زائر") userSettings.userName else "") }
    var phone by remember { mutableStateOf(userSettings.whatsappNumber) }
    var password by remember { mutableStateOf(userSettings.studentPassword) }
    var confirmPassword by remember { mutableStateOf(userSettings.studentPassword) }
    var referralCode by remember { mutableStateOf("") }

    var isPasswordVisible by remember { mutableStateOf(false) }
    var isConfirmPasswordVisible by remember { mutableStateOf(false) }

    BackHandler {
        onNavigateToLogin()
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = Color(0xFFF8FAFC)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color(0xFFEDE9FE).copy(alpha = 0.5f),
                            Color(0xFFF8FAFC),
                            Color(0xFFF1F5F9)
                        )
                    )
                )
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp, vertical = 16.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Top Header Row with Back Button
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onNavigateToLogin) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                            contentDescription = "رجوع",
                            tint = Color(0xFF1E1B4B),
                            modifier = Modifier.size(26.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Brand Title: "مُتعلِّم"
                Text(
                    text = "مُتعلِّم",
                    fontSize = 32.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFF1A6FE3),
                    letterSpacing = (-0.5).sp
                )

                Spacer(modifier = Modifier.height(6.dp))

                Text(
                    text = "اعمل حسابك في ثواني — ومجاناً",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    color = Color(0xFF64748B)
                )

                Spacer(modifier = Modifier.height(28.dp))

                // Field 1: Name (الاسم)
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = Color.White,
                    border = BorderStroke(1.dp, Color(0xFFE2E8F0)),
                    shadowElevation = 2.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        placeholder = {
                            Text("الاسم", color = Color(0xFF94A3B8), fontSize = 15.sp)
                        },
                        trailingIcon = {
                            Icon(Icons.Default.Person, contentDescription = null, tint = Color(0xFF64748B))
                        },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = Color.Transparent,
                            unfocusedBorderColor = Color.Transparent,
                            focusedContainerColor = Color.White,
                            unfocusedContainerColor = Color.White
                        ),
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp)
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Field 2: Phone Number (رقم الهاتف)
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = Color.White,
                    border = BorderStroke(1.dp, Color(0xFFE2E8F0)),
                    shadowElevation = 2.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    OutlinedTextField(
                        value = phone,
                        onValueChange = { phone = it },
                        placeholder = {
                            Text("رقم الهاتف", color = Color(0xFF94A3B8), fontSize = 15.sp)
                        },
                        trailingIcon = {
                            Icon(Icons.Outlined.Smartphone, contentDescription = null, tint = Color(0xFF64748B))
                        },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = Color.Transparent,
                            unfocusedBorderColor = Color.Transparent,
                            focusedContainerColor = Color.White,
                            unfocusedContainerColor = Color.White
                        ),
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp)
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Field 3: Password (كلمة السر)
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = Color.White,
                    border = BorderStroke(1.dp, Color(0xFFE2E8F0)),
                    shadowElevation = 2.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        placeholder = {
                            Text("كلمة السر", color = Color(0xFF94A3B8), fontSize = 15.sp)
                        },
                        trailingIcon = {
                            Icon(Icons.Outlined.Lock, contentDescription = null, tint = Color(0xFF64748B))
                        },
                        leadingIcon = {
                            IconButton(onClick = { isPasswordVisible = !isPasswordVisible }) {
                                Icon(
                                    imageVector = if (isPasswordVisible) Icons.Outlined.Visibility else Icons.Outlined.VisibilityOff,
                                    contentDescription = null,
                                    tint = Color(0xFF94A3B8)
                                )
                            }
                        },
                        visualTransformation = if (isPasswordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = Color.Transparent,
                            unfocusedBorderColor = Color.Transparent,
                            focusedContainerColor = Color.White,
                            unfocusedContainerColor = Color.White
                        ),
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp)
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Field 4: Confirm Password (تأكيد كلمة السر)
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = Color.White,
                    border = BorderStroke(1.dp, Color(0xFFE2E8F0)),
                    shadowElevation = 2.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    OutlinedTextField(
                        value = confirmPassword,
                        onValueChange = { confirmPassword = it },
                        placeholder = {
                            Text("تأكيد كلمة السر", color = Color(0xFF94A3B8), fontSize = 15.sp)
                        },
                        trailingIcon = {
                            Icon(Icons.Default.LockPerson, contentDescription = null, tint = Color(0xFF64748B))
                        },
                        leadingIcon = {
                            IconButton(onClick = { isConfirmPasswordVisible = !isConfirmPasswordVisible }) {
                                Icon(
                                    imageVector = if (isConfirmPasswordVisible) Icons.Outlined.Visibility else Icons.Outlined.VisibilityOff,
                                    contentDescription = null,
                                    tint = Color(0xFF94A3B8)
                                )
                            }
                        },
                        visualTransformation = if (isConfirmPasswordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = Color.Transparent,
                            unfocusedBorderColor = Color.Transparent,
                            focusedContainerColor = Color.White,
                            unfocusedContainerColor = Color.White
                        ),
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp)
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Field 5: Referral Code (كود دعوة اختياري)
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = Color.White,
                    border = BorderStroke(1.dp, Color(0xFFE2E8F0)),
                    shadowElevation = 2.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    OutlinedTextField(
                        value = referralCode,
                        onValueChange = { referralCode = it },
                        placeholder = {
                            Text("كود دعوة (اختياري)", color = Color(0xFF94A3B8), fontSize = 15.sp)
                        },
                        trailingIcon = {
                            Icon(Icons.Default.CardGiftcard, contentDescription = null, tint = Color(0xFF64748B))
                        },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = Color.Transparent,
                            unfocusedBorderColor = Color.Transparent,
                            focusedContainerColor = Color.White,
                            unfocusedContainerColor = Color.White
                        ),
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp)
                    )
                }

                Spacer(modifier = Modifier.height(24.dp))

                // Primary Button: "أنشئ حسابي"
                Button(
                    onClick = {
                        val trimmedName = name.trim().ifBlank { "مستخدم" }
                        val trimmedPhone = phone.trim()
                        if (trimmedPhone.isBlank() || trimmedPhone.length < 10) {
                            Toast.makeText(context, "يرجى كتابة رقم الهاتف بشكل صحيح", Toast.LENGTH_SHORT).show()
                            return@Button
                        }
                        if (password.isBlank() || password.length < 4) {
                            Toast.makeText(context, "يرجى كتابة الرقم السري (4 أرقام أو أكثر)", Toast.LENGTH_SHORT).show()
                            return@Button
                        }
                        if (password != confirmPassword) {
                            Toast.makeText(context, "كلمتا السر غير متطابقتين، يرجى التأكد", Toast.LENGTH_SHORT).show()
                            return@Button
                        }

                        viewModel.registerStudentAccount(
                            name = trimmedName,
                            phone = trimmedPhone,
                            passwordPin = password,
                            stage = userSettings.educationalStage,
                            branch = userSettings.highSchoolBranch,
                            age = userSettings.studentAge,
                            gradeYear = userSettings.studentGradeYear,
                            gmail = userSettings.userGmail,
                            onResult = { isSuccess, message ->
                                if (isSuccess) {
                                    Toast.makeText(context, message, Toast.LENGTH_LONG).show()
                                    viewModel.completeOnboarding()
                                    onRegisterSuccess()
                                } else {
                                    Toast.makeText(context, message, Toast.LENGTH_LONG).show()
                                }
                            }
                        )
                    },
                    shape = RoundedCornerShape(24.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF7C3AED)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                        .shadow(elevation = 8.dp, shape = RoundedCornerShape(24.dp), spotColor = Color(0xFF7C3AED).copy(alpha = 0.5f))
                ) {
                    Text(
                        text = "أنشئ حسابي",
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                }

                Spacer(modifier = Modifier.height(24.dp))

                // Separator: "عندك حساب؟"
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    HorizontalDivider(modifier = Modifier.weight(1f), color = Color(0xFFCBD5E1))
                    Text(
                        text = "عندك حساب؟",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = Color(0xFF64748B),
                        modifier = Modifier.padding(horizontal = 14.dp)
                    )
                    HorizontalDivider(modifier = Modifier.weight(1f), color = Color(0xFFCBD5E1))
                }

                Spacer(modifier = Modifier.height(20.dp))

                // Secondary Button: "سجل دخولك"
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = Color(0xFFF1F5F9).copy(alpha = 0.8f),
                    border = BorderStroke(1.dp, Color(0xFFE2E8F0)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .clickable { onNavigateToLogin() }
                ) {
                    Row(
                        modifier = Modifier.fillMaxSize(),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "سجل دخولك",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF1E1B4B)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Login,
                            contentDescription = null,
                            tint = Color(0xFF7C3AED),
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(24.dp))
            }
        }
    }
}

/**
 * Gateway Container that handles switching between Onboarding -> Login -> Sign Up
 */
@Composable
fun StudentGatewayScreen(
    viewModel: MainViewModel,
    userSettings: UserSettings,
    onLoginSuccess: () -> Unit
) {
    var currentAuthStep by remember {
        mutableStateOf(
            if (!userSettings.isOnboardingCompleted) "ONBOARDING"
            else "LOGIN"
        )
    }

    when (currentAuthStep) {
        "ONBOARDING" -> {
            OnboardingScreen(
                onFinishOnboarding = {
                    currentAuthStep = "LOGIN"
                }
            )
        }
        "LOGIN" -> {
            StudentLoginScreen(
                viewModel = viewModel,
                userSettings = userSettings,
                onNavigateToRegister = {
                    currentAuthStep = "REGISTER"
                },
                onLoginSuccess = onLoginSuccess
            )
        }
        "REGISTER" -> {
            StudentRegisterScreen(
                viewModel = viewModel,
                userSettings = userSettings,
                onNavigateToLogin = {
                    currentAuthStep = "LOGIN"
                },
                onRegisterSuccess = onLoginSuccess
            )
        }
    }
}


@Composable
fun SplashScreen(onSplashFinished: () -> Unit) {
    var hasFinished by remember { mutableStateOf(false) }

    val finishOnce = remember(onSplashFinished) {
        {
            if (!hasFinished) {
                hasFinished = true
                onSplashFinished()
            }
        }
    }

    LaunchedEffect(Unit) {
        delay(2600)
        finishOnce()
    }

    // One clock drives the embers and the travelling spark, so everything moves in step.
    val clock = rememberInfiniteTransition(label = "splashClock")
    val progress by clock.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2400, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "splashClockProgress"
    )
    val shimmer by clock.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2300, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "splashWordmarkShimmer"
    )
    val markFloat by clock.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "splashMarkFloat"
    )

    // Staged entrance: mark, then the wordmark, then the credit line.
    val markAnim = remember { Animatable(0f) }
    val wordAnim = remember { Animatable(0f) }
    val creditAnim = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        launch { markAnim.animateTo(1f, tween(durationMillis = 720, easing = FastOutSlowInEasing)) }
        launch {
            delay(200)
            wordAnim.animateTo(1f, tween(durationMillis = 780, easing = FastOutSlowInEasing))
        }
        launch {
            delay(560)
            creditAnim.animateTo(1f, tween(durationMillis = 820, easing = FastOutSlowInEasing))
        }
    }

    // Embers with real motion: each one is launched upward with a velocity, pulled back by
    // gravity, drifts sideways and fades out before it can reach the wordmark.
    val embers = remember {
        val rnd = java.util.Random(20260404L)
        List(70) {
            SplashSpark(
                x0 = (rnd.nextFloat() - 0.5f) * 0.58f,
                vx = (rnd.nextFloat() - 0.5f) * 46f,
                vy = 150f + rnd.nextFloat() * 90f,
                gravity = 300f + rnd.nextFloat() * 80f,
                life = 1.5f + rnd.nextFloat() * 0.9f,
                phase = rnd.nextFloat(),
                radius = 0.9f + rnd.nextFloat() * 1.6f,
                warm = rnd.nextFloat()
            )
        }
    }

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color(0xFF07080C),
                            Color(0xFF101218),
                            Color(0xFF0A0B10)
                        )
                    )
                )
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = finishOnce
                )
                .testTag("splash_screen_root")
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val centerX = size.width * 0.5f
                val emberY = size.height * 0.70f
                val markCenterY = size.height * 0.40f
                val seconds = progress * 2.4f

                // Quiet emerald halo behind the logo mark
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color(0x4422C08A),
                            Color(0x1A105B43),
                            Color(0x00000000)
                        ),
                        center = Offset(centerX, markCenterY),
                        radius = size.minDimension * 0.42f
                    ),
                    radius = size.minDimension * 0.42f,
                    center = Offset(centerX, markCenterY)
                )

                // Warm ambient glow the embers lift out of
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color(0x33FF3B30),
                            Color(0x1FF97316),
                            Color(0x00000000)
                        ),
                        center = Offset(centerX, emberY),
                        radius = size.minDimension * 0.60f
                    ),
                    radius = size.minDimension * 0.60f,
                    center = Offset(centerX, emberY)
                )

                embers.forEach { ember ->
                    val age = (seconds + ember.phase * ember.life) % ember.life
                    val t = age / ember.life
                    val dx = ember.x0 * size.width + ember.vx.dp.toPx() * age
                    val rise = ember.vy.dp.toPx() * age - 0.5f * ember.gravity.dp.toPx() * age * age
                    val x = centerX + dx
                    val y = emberY - rise
                    if (y > size.height || y < 0f) return@forEach
                    val fade = when {
                        t < 0.10f -> t / 0.10f
                        t > 0.70f -> ((1f - t) / 0.30f).coerceIn(0f, 1f)
                        else -> 1f
                    }
                    if (fade <= 0.01f) return@forEach
                    val core = if (ember.warm > 0.62f) Color(0xFFFFC46B) else Color(0xFFFF4A3D)
                    val radius = ember.radius.dp.toPx() * (0.55f + 0.45f * (1f - t))
                    drawCircle(
                        color = core.copy(alpha = 0.24f * fade),
                        radius = radius * 3.4f,
                        center = Offset(x, y)
                    )
                    drawCircle(
                        color = core.copy(alpha = 0.92f * fade),
                        radius = radius,
                        center = Offset(x, y)
                    )
                }

                // The one travelling spark: a single ember on an arc, with a fading trail.
                val travel = ((seconds - 0.25f) / 1.55f).coerceIn(0f, 1f)
                val travelFade = when {
                    travel <= 0f || travel >= 1f -> 0f
                    travel < 0.12f -> travel / 0.12f
                    travel > 0.86f -> ((1f - travel) / 0.14f).coerceIn(0f, 1f)
                    else -> 1f
                }
                if (travelFade > 0.01f) {
                    val arc = 42.dp.toPx()
                    fun sparkPoint(u: Float): Offset {
                        val sx = size.width * (0.04f + 0.92f * u)
                        val sy = size.height * (0.255f - 0.11f * u) -
                            arc * kotlin.math.sin(kotlin.math.PI.toFloat() * u)
                        return Offset(sx, sy)
                    }
                    val head = sparkPoint(travel)
                    for (i in 1..40) {
                        val u = travel - i * 0.007f
                        if (u < 0f) continue
                        val p = sparkPoint(u)
                        val trailFade = (1f - i / 41f) * travelFade
                        drawCircle(
                            color = Color(0xFFFFC46B).copy(alpha = 0.30f * trailFade),
                            radius = 2.2.dp.toPx() * (1f - i / 44f),
                            center = p
                        )
                    }
                    drawCircle(
                        color = Color(0xFFFF8A4C).copy(alpha = 0.35f * travelFade),
                        radius = 11.dp.toPx(),
                        center = head
                    )
                    drawCircle(
                        color = Color(0xFFFFD9A0).copy(alpha = 0.95f * travelFade),
                        radius = 3.4.dp.toPx(),
                        center = head
                    )
                }

                // Ember line the sparks lift from
                val spreadX = size.width * 0.30f
                drawLine(
                    brush = Brush.horizontalGradient(
                        colors = listOf(
                            Color(0x00000000),
                            Color(0x55FF4A3D),
                            Color(0x99FFB86B),
                            Color(0x55FF4A3D),
                            Color(0x00000000)
                        ),
                        startX = centerX - spreadX,
                        endX = centerX + spreadX
                    ),
                    start = Offset(centerX - spreadX, emberY),
                    end = Offset(centerX + spreadX, emberY),
                    strokeWidth = 1.2.dp.toPx()
                )
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .align(Alignment.Center)
                    .offset(y = (-58).dp)
                    .fillMaxWidth()
                    .testTag("splash_brand_block")
            ) {
                // App mark: the real launcher artwork, floated on a soft glow
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.offset(y = ((markFloat * 8f) - 4f).dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(184.dp)
                            .background(
                                Brush.radialGradient(
                                    colors = listOf(Color(0x55FFFFFF), Color(0x14FFFFFF), Color(0x00000000))
                                ),
                                CircleShape
                            )
                    )
                    Box(
                        modifier = Modifier
                            .size(104.dp)
                            .scale(0.84f + 0.16f * markAnim.value)
                            .alpha(markAnim.value)
                            .shadow(22.dp, RoundedCornerShape(28.dp))
                            .clip(RoundedCornerShape(28.dp))
                            .border(1.dp, Color(0x33FFFFFF), RoundedCornerShape(28.dp))
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.ic_launcher_art),
                            contentDescription = "شعار متعلم",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }

                Spacer(modifier = Modifier.height(26.dp))

                // The app's own lettering from the icon, flanked by the green angle brackets
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                        modifier = Modifier
                            .offset(y = ((1f - wordAnim.value) * 20f).dp)
                            .alpha(wordAnim.value)
                            .testTag("splash_wordmark")
                    ) {
                        Text(
                            text = "<",
                            color = VibrantEmerald,
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Bold,
                            style = TextStyle(
                                shadow = Shadow(color = Color(0x8834D399), blurRadius = 18f)
                            )
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "متعلم",
                            style = TextStyle(
                                brush = Brush.linearGradient(
                                    colors = listOf(
                                        Color(0xFFF8FAFC),
                                        Color(0xFFCDEEDF),
                                        Color(0xFFFFFFFF),
                                        Color(0xFFB9F5DC),
                                        Color(0xFFF8FAFC)
                                    ),
                                    start = Offset(-190f + 380f * shimmer, 0f),
                                    end = Offset(190f + 380f * shimmer, 0f)
                                ),
                                fontSize = 46.sp,
                                lineHeight = 58.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = AlexandriaFontFamily,
                                letterSpacing = 1.sp,
                                textAlign = TextAlign.Center,
                                shadow = Shadow(color = Color(0x990B3B2C), blurRadius = 28f)
                            )
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = ">",
                            color = VibrantEmerald,
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Bold,
                            style = TextStyle(
                                shadow = Shadow(color = Color(0x8834D399), blurRadius = 18f)
                            )
                        )
                    }
                }

            }

            Text(
                text = "من تطوير عبد الرحمن صفوت",
                color = Color(0xFFFF3B30),
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                letterSpacing = 0.3.sp,
                textAlign = TextAlign.Center,
                style = TextStyle(
                    shadow = Shadow(
                        color = Color(0x99FF3B30),
                        blurRadius = 22f
                    )
                ),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .safeDrawingPadding()
                    .padding(bottom = 46.dp)
                    .alpha(creditAnim.value)
                    .testTag("splash_credit_line")
            )
        }
    }
}


private data class SplashSpark(
    val x0: Float,
    val vx: Float,
    val vy: Float,
    val gravity: Float,
    val life: Float,
    val phase: Float,
    val radius: Float,
    val warm: Float
)
