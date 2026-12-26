package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.MotionPhotosOff
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.FormatSize
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.MainViewModel
import com.example.ui.theme.APP_FONT_SCALE_MAX
import com.example.ui.theme.APP_FONT_SCALE_MIN
import com.example.ui.theme.AppFontChoice
import com.example.ui.theme.fontFamilyFor

/**
 * شاشة «الشكل والخط» — تطابق ترتيب وستايل المرجع:
 * شكل التطبيق (فاتح/غامق) ← خط التطبيق ← حجم الخط ← حركة أقل.
 * كل تغيير بيتطبق فورًا على التطبيق وعلى المعاينة اللي جوه الشاشة.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppLookFontScreen(
    viewModel: MainViewModel,
    onBackClick: () -> Unit = {}
) {
    val userSettings by viewModel.userSettings.collectAsState()
    val isEnglish = userSettings.appLanguage == "en"
    val isDark = userSettings.isDarkMode == true
    val selectedFont = AppFontChoice.fromId(userSettings.appFontChoice)

    var sliderValue by remember(userSettings.appFontScale) {
        mutableFloatStateOf(userSettings.appFontScale.coerceIn(APP_FONT_SCALE_MIN, APP_FONT_SCALE_MAX))
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        TopAppBar(
            title = {
                Text(
                    text = if (isEnglish) "Look & font" else "الشكل والخط",
                    fontWeight = FontWeight.Bold,
                    fontSize = 20.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            navigationIcon = {
                IconButton(onClick = onBackClick) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = if (isEnglish) "Back" else "رجوع"
                    )
                }
            },
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = MaterialTheme.colorScheme.background,
                titleContentColor = MaterialTheme.colorScheme.onBackground,
                navigationIconContentColor = MaterialTheme.colorScheme.onBackground
            )
        )

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // ===== ١) شكل التطبيق =====
            item {
                LookSectionCard(
                    icon = Icons.Default.Palette,
                    title = if (isEnglish) "App theme" else "شكل التطبيق",
                    subtitle = if (isEnglish) "Pick the background that rests your eyes" else "اختار الخلفية اللي تريح عينك"
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        ThemeTile(
                            modifier = Modifier.weight(1f),
                            label = if (isEnglish) "Dark" else "غامق",
                            hint = if (isEnglish) "Calm navy, no glare" else "كحلي هادي من غير دوشة…",
                            dark = true,
                            selected = isDark,
                            onClick = { viewModel.setDarkMode(true) }
                        )
                        ThemeTile(
                            modifier = Modifier.weight(1f),
                            label = if (isEnglish) "Light" else "فاتح",
                            hint = if (isEnglish) "For studying in daylight" else "للمذاكرة في النور",
                            dark = false,
                            selected = !isDark,
                            onClick = { viewModel.setDarkMode(false) }
                        )
                    }
                }
            }

            // ===== ٢) خط التطبيق =====
            item {
                LookSectionCard(
                    icon = Icons.Default.TextFields,
                    title = if (isEnglish) "App font" else "خط التطبيق",
                    subtitle = if (isEnglish) "Pick the font you like reading in" else "اختار الخط اللي تحب تقرا بيه"
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        AppFontChoice.entries.forEach { choice ->
                            FontChoiceRow(
                                choice = choice,
                                selected = choice == selectedFont,
                                onClick = { viewModel.setAppFontChoice(choice.id) }
                            )
                        }
                    }
                }
            }

            // ===== ٣) حجم الخط =====
            item {
                LookSectionCard(
                    icon = Icons.Default.FormatSize,
                    title = if (isEnglish) "Font size" else "حجم الخط",
                    subtitle = if (isEnglish) "Bigger or smaller text" else "كبر أو صغر النصوص"
                ) {
                    Column {
                        Slider(
                            value = sliderValue,
                            onValueChange = { sliderValue = it },
                            onValueChangeFinished = { viewModel.setAppFontScale(sliderValue) },
                            valueRange = APP_FONT_SCALE_MIN..APP_FONT_SCALE_MAX,
                            colors = SliderDefaults.colors(
                                thumbColor = MaterialTheme.colorScheme.primary,
                                activeTrackColor = MaterialTheme.colorScheme.primary,
                                inactiveTrackColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)
                            )
                        )
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
                        ) {
                            Text(
                                text = if (isEnglish) {
                                    "Sample: smart studying saves your time 🌙"
                                } else {
                                    "نموذج: المذاكرة الذكية بتوفر وقتك 🌙"
                                },
                                fontFamily = fontFamilyFor(selectedFont),
                                fontSize = (15f * sliderValue).sp,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 16.dp)
                            )
                        }
                    }
                }
            }

            // ===== ٤) حركة أقل =====
            item {
                LookSectionCard(
                    icon = Icons.Default.MotionPhotosOff,
                    title = if (isEnglish) "Less motion" else "حركة أقل",
                    subtitle = if (isEnglish) {
                        "No animations or celebrations — faster and saves battery"
                    } else {
                        "من غير أنيميشنز واحتفالات — أسرع ويوفر بطارية"
                    }
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Switch(
                            checked = userSettings.reduceMotion,
                            onCheckedChange = { viewModel.setReduceMotion(it) },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                                checkedTrackColor = MaterialTheme.colorScheme.primary
                            )
                        )
                        Text(
                            text = when {
                                userSettings.reduceMotion && isEnglish -> "On"
                                userSettings.reduceMotion -> "شغال"
                                isEnglish -> "Off"
                                else -> "مقفول"
                            },
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(18.dp)) }
        }
    }
}

@Composable
private fun LookSectionCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    content: @Composable () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .background(
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                            RoundedCornerShape(12.dp)
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        fontWeight = FontWeight.Bold,
                        fontSize = 17.sp,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = subtitle,
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Spacer(modifier = Modifier.height(14.dp))
            content()
        }
    }
}

@Composable
private fun ThemeTile(
    modifier: Modifier = Modifier,
    label: String,
    hint: String,
    dark: Boolean,
    selected: Boolean,
    onClick: () -> Unit
) {
    val accent = MaterialTheme.colorScheme.primary
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(86.dp)
                .background(
                    color = if (selected) accent.copy(alpha = 0.08f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                    shape = RoundedCornerShape(16.dp)
                )
                .border(
                    width = if (selected) 2.dp else 1.dp,
                    color = if (selected) accent else MaterialTheme.colorScheme.outlineVariant,
                    shape = RoundedCornerShape(16.dp)
                )
                .clickable(onClick = onClick),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.62f)
                    .height(52.dp)
                    .background(
                        color = if (dark) Color(0xFF101A2E) else Color(0xFFF2F6FC),
                        shape = RoundedCornerShape(12.dp)
                    )
                    .border(
                        1.dp,
                        if (dark) Color(0xFF24314D) else Color(0xFFDCE6F5),
                        RoundedCornerShape(12.dp)
                    ),
                contentAlignment = Alignment.Center
            ) {
                if (selected) {
                    Icon(
                        imageVector = Icons.Default.Check,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(22.dp)
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .width(38.dp)
                            .height(12.dp)
                            .background(
                                color = if (dark) Color(0xFF3B82F6) else Color(0xFF9CC0F5),
                                shape = CircleShape
                            )
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (selected) {
                Icon(
                    imageVector = if (dark) Icons.Default.DarkMode else Icons.Default.LightMode,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(14.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
            }
            Text(
                text = label,
                fontWeight = FontWeight.SemiBold,
                fontSize = 14.sp,
                color = if (selected) accent else MaterialTheme.colorScheme.onSurface
            )
        }
        Text(
            text = hint,
            fontSize = 10.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun FontChoiceRow(
    choice: AppFontChoice,
    selected: Boolean,
    onClick: () -> Unit
) {
    val accent = MaterialTheme.colorScheme.primary
    val family = fontFamilyFor(choice)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                color = if (selected) accent.copy(alpha = 0.10f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                shape = RoundedCornerShape(16.dp)
            )
            .border(
                width = if (selected) 2.dp else 1.dp,
                color = if (selected) accent else Color.Transparent,
                shape = RoundedCornerShape(16.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = choice.labelAr,
                fontFamily = family,
                fontWeight = FontWeight.Bold,
                fontSize = 18.sp,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = "ذاكر صح — ٠ أجزاء النهارده",
                fontFamily = family,
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        // علامة الاختيار في آخر الصف (يسار في RTL) زي المرجع
        if (selected) {
            Spacer(modifier = Modifier.width(10.dp))
            Box(
                modifier = Modifier
                    .size(22.dp)
                    .background(accent, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Check,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(14.dp)
                )
            }
        }
    }
}
