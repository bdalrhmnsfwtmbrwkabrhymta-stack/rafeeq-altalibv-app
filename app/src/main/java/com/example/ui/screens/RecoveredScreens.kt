package com.example.ui.screens

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.scale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.theme.AlexandriaFontFamily
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import android.widget.Toast
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign

// استرجاع جراحي (2027-01-01): BATCH-50 حذف OnboardingScreens.kt على إنه
// كود ميت، لكن SplashScreen مستخدَم في MainActivity. رجّعناه لوحده هنا.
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

    // صورة الإقلاع الجاهزة بتتقص من النص (center-crop) فما بتتمطش على أي نسبة شاشة،
    // ولون الخلفية نفس لون حرف الصورة عشان ما يبانش أي فلاش أبيض قبلها.
    val fadeIn = remember { Animatable(0f) }
    val zoom = remember { Animatable(1f) }

    LaunchedEffect(Unit) {
        launch { fadeIn.animateTo(1f, tween(durationMillis = 240, easing = LinearEasing)) }
        launch { zoom.animateTo(1.035f, tween(durationMillis = 1500, easing = LinearEasing)) }
        delay(1150)
        fadeIn.animateTo(0f, tween(durationMillis = 240, easing = LinearEasing))
        finishOnce()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0D0D14))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = finishOnce
            )
            .testTag("splash_screen_root")
    ) {
        // سبلاش لون واحد + الأيقونة + اسم التطبيق كنص حي. مفيش صورة فيها نص محروق.
        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Image(
                painter = painterResource(id = R.drawable.ic_launcher_art),
                contentDescription = null,
                modifier = Modifier
                    .size(132.dp)
                    .graphicsLayer {
                        scaleX = zoom.value
                        scaleY = zoom.value
                        alpha = fadeIn.value
                    }
            )
            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = "متعلم",
                color = Color.White,
                fontSize = 26.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = AlexandriaFontFamily,
                modifier = Modifier.graphicsLayer { alpha = fadeIn.value }
            )
        }
    }
}

// استرجاع جراحي (2027-01-01): AdminLockdownScreen كانت في AdminConsoleScreen.kt
// واتحذفت معاه في e7a86535 وهي مستخدَمة في MainActivity.
/**
 * Full-screen lockdown view shown to all users when Admin locks the app.
 */
@Composable
fun AdminLockdownScreen(
    lockMessage: String,
    onAdminUnlock: (enteredPin: String) -> Boolean
) {
    var showUnlockDialog by remember { mutableStateOf(false) }
    var enteredPin by remember { mutableStateOf("") }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    val context = LocalContext.current

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box(
                modifier = Modifier
                    .size(90.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.errorContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Default.Lock,
                    contentDescription = null,
                    modifier = Modifier.size(50.dp),
                    tint = MaterialTheme.colorScheme.onErrorContainer
                )
            }

            Spacer(modifier = Modifier.height(24.dp))

            Text(
                "التطبيق مغلق حاليًا ⚠️",
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.error
            )

            Spacer(modifier = Modifier.height(12.dp))

            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)
                ),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = lockMessage.ifBlank { "⚠️ التطبيق مغلق حاليًا من قِبل إدارة التطبيق لأعمال الصيانة والتحديثات الدورية." },
                    fontSize = 14.sp,
                    textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    lineHeight = 22.sp,
                    modifier = Modifier.padding(18.dp)
                )
            }

            Spacer(modifier = Modifier.height(24.dp))

            Button(
                onClick = { showUnlockDialog = true },
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth(0.85f)
                    .heightIn(min = 48.dp)
                    .testTag("admin_unlock_prompt_button")
            ) {
                Icon(Icons.Default.Key, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text("دخول المدير لفك القفل 🔑", fontWeight = FontWeight.Bold)
            }
        }
    }

    if (showUnlockDialog) {
        AlertDialog(
            onDismissRequest = { showUnlockDialog = false },
            title = { Text("فك قفل المدير", fontWeight = FontWeight.Bold) },
            text = {
                Column {
                    Text("أدخل الرمز السري الإداري لإلغاء وضع القفل فورًا:")
                    Spacer(modifier = Modifier.height(12.dp))
                    OutlinedTextField(
                        value = enteredPin,
                        onValueChange = {
                            enteredPin = it
                            errorMsg = null
                        },
                        label = { Text("رمز المدير") },
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        isError = errorMsg != null,
                        supportingText = { errorMsg?.let { Text(it, color = MaterialTheme.colorScheme.error) } },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val success = onAdminUnlock(enteredPin)
                        if (success) {
                            showUnlockDialog = false
                            Toast.makeText(context, "تم إلغاء قفل التطبيق بنجاح 🔓", Toast.LENGTH_SHORT).show()
                        } else {
                            errorMsg = "الرمز غير صحيح!"
                        }
                    }
                ) {
                    Text("فك القفل")
                }
            },
            dismissButton = {
                TextButton(onClick = { showUnlockDialog = false }) {
                    Text("إلغاء")
                }
            }
        )
    }
}
