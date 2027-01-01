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
