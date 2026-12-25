package com.example.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/**
 * مفيش إعلانات في التطبيق: مكتبة AdMob اتشالت من الاعتماديات خالص.
 * الودجة فضلت بنفس التوقيع عشان أي شاشة لسه بتناديها تفضل بتترجم من غير ما نلمس كل الشاشات.
 */
@Composable
fun AdBannerWidget(
    modifier: Modifier = Modifier,
    isAdsEnabled: Boolean = false,
    showPlaceholderInDev: Boolean = false
) {
    // لا شيء: لا إعلانات ولا تتبّع إعلاني.
}
