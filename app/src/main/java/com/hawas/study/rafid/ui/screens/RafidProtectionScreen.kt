package com.hawas.study.rafid.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.GppBad
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Phishing
import androidx.compose.material.icons.filled.SystemUpdateAlt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.download.core.resolver.AndroidYtDlpGateway
import androidx.compose.ui.text.TextStyle
import com.example.ui.theme.AlexandriaFontFamily
import com.hawas.study.rafid.models.RafidConfigState
import com.hawas.study.rafid.models.RafidExcludedDomainEntity
import com.hawas.study.rafid.ui.components.StackedHeroCardContainer
import com.hawas.study.rafid.ui.theme.LocalRafidIsEnglish
import com.hawas.study.rafid.ui.theme.LocalRafidPalette
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun RafidProtectionScreen(
    config: RafidConfigState,
    excludedDomains: List<RafidExcludedDomainEntity>,
    onBack: () -> Unit,
    onSetBlockAdsAndTrackers: (Boolean) -> Unit,
    onSetBlockMalwareSites: (Boolean) -> Unit,
    onRefreshRulesNow: () -> Unit,
    onAddExcludedDomain: (String) -> Unit,
    onRemoveExcludedDomain: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val palette = LocalRafidPalette.current
    val isEnglish = LocalRafidIsEnglish.current
    var showExcludedDialog by remember { mutableStateOf(false) }
    var engineStatus by remember { mutableStateOf(AndroidYtDlpGateway.getUpdateStatusSnapshot(context)) }
    var isCheckingUpdate by remember { mutableStateOf(false) }

    fun triggerEngineCheck(forceManual: Boolean) {
        if (isCheckingUpdate) return
        scope.launch {
            isCheckingUpdate = true
            runCatching {
                AndroidYtDlpGateway(context).forceUpdateYtDlpNow(throttleIfRecent = !forceManual)
            }
            engineStatus = AndroidYtDlpGateway.getUpdateStatusSnapshot(context)
            if (forceManual) {
                onRefreshRulesNow()
            }
            isCheckingUpdate = false
        }
    }

    LaunchedEffect(config.lastRulesUpdateMillis) {
        engineStatus = AndroidYtDlpGateway.getUpdateStatusSnapshot(context)
    }

    val formattedLastUpdate = remember(engineStatus.lastSuccessCheckMs, config.lastRulesUpdateMillis) {
        val ts = if (engineStatus.lastSuccessCheckMs > 0L) engineStatus.lastSuccessCheckMs else config.lastRulesUpdateMillis
        if (ts <= 0L) {
            ""
        } else {
            val fmt = SimpleDateFormat("yyyy/MM/dd HH:mm", Locale.US)
            fmt.format(Date(ts))
        }
    }

    val isShieldActive = config.blockAdsAndTrackers || config.blockMalwareSites

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.background)
            .testTag("rafid_protection_screen")
    ) {
        // Solid #0C64EA Header
        Surface(
            color = palette.heroBlue,
            shadowElevation = 4.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 10.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("protection_btn_back")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = if (isEnglish) "Back" else "رجوع",
                        tint = Color.White
                    )
                }
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = if (isEnglish) "Smart Protection" else "الحماية الذكية",
                    fontFamily = AlexandriaFontFamily,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 18.dp,
                end = 18.dp,
                top = 18.dp,
                bottom = 100.dp
            ),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            // 1. Stacked Hero Protection Card
            item {
                StackedHeroCardContainer(modifier = Modifier.testTag("protection_hero_card")) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = if (isEnglish) "Blocked Today" else "حُجب اليوم",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White.copy(alpha = 0.88f)
                            )

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(if (isShieldActive) Color(0xFF4ADE80) else Color(0xFFFBBF24))
                                )
                                Text(
                                    text = when {
                                        isShieldActive && isEnglish -> "Active"
                                        isShieldActive -> "تعمل"
                                        isEnglish -> "Paused"
                                        else -> "متوقفة"
                                    },
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White
                                )
                            }
                        }

                        Text(
                            text = if (isEnglish) {
                                "${config.totalBlockedRequests} Requests"
                            } else {
                                "${config.totalBlockedRequests} طلب"
                            },
                            fontFamily = AlexandriaFontFamily,
                            fontSize = 32.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color.White,
                            modifier = Modifier.testTag("protection_total_blocked")
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            ProtectionStatSubBox(
                                count = config.blockedAdsCount,
                                label = if (isEnglish) "Ads" else "إعلانات",
                                modifier = Modifier.weight(1f)
                            )
                            ProtectionStatSubBox(
                                count = config.blockedTrackersCount,
                                label = if (isEnglish) "Trackers" else "متتبعات",
                                modifier = Modifier.weight(1f)
                            )
                            ProtectionStatSubBox(
                                count = config.blockedMalwareCount,
                                label = if (isEnglish) "Malware" else "مواقع ضارة",
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }

            // 2. "What's Blocked" Grouped Card
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = if (isEnglish) "What is Blocked" else "ما يُحجب",
                        fontFamily = AlexandriaFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.5.sp,
                        color = palette.textPrimary
                    )

                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = palette.surface,
                        border = BorderStroke(0.7.dp, palette.borderSubtle),
                        shadowElevation = 1.5.dp,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            // Row 1: Ads & Trackers
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onSetBlockAdsAndTrackers(!config.blockAdsAndTrackers) }
                                    .padding(horizontal = 16.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = palette.surfaceVariant,
                                        modifier = Modifier.size(38.dp)
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                imageVector = Icons.Filled.Block,
                                                contentDescription = null,
                                                tint = palette.heroBlue,
                                                modifier = Modifier.size(19.dp)
                                            )
                                        }
                                    }
                                    Text(
                                        text = if (isEnglish) "Ads and Trackers" else "الإعلانات والمتتبعات",
                                        fontFamily = AlexandriaFontFamily,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 14.5.sp,
                                        color = palette.textPrimary
                                    )
                                }
                                Switch(
                                    checked = config.blockAdsAndTrackers,
                                    onCheckedChange = onSetBlockAdsAndTrackers,
                                    colors = SwitchDefaults.colors(
                                        checkedThumbColor = Color.White,
                                        checkedTrackColor = palette.heroBlue
                                    ),
                                    modifier = Modifier.testTag("protection_switch_ads")
                                )
                            }

                            HorizontalDivider(
                                thickness = 0.7.dp,
                                color = palette.borderSubtle,
                                modifier = Modifier.padding(horizontal = 16.dp)
                            )

                            // Row 2: Malware Sites
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onSetBlockMalwareSites(!config.blockMalwareSites) }
                                    .padding(horizontal = 16.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = palette.surfaceVariant,
                                        modifier = Modifier.size(38.dp)
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                imageVector = Icons.Filled.GppBad,
                                                contentDescription = null,
                                                tint = palette.heroBlue,
                                                modifier = Modifier.size(19.dp)
                                            )
                                        }
                                    }
                                    Text(
                                        text = if (isEnglish) "Malware Sites" else "المواقع الضارة",
                                        fontFamily = AlexandriaFontFamily,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 14.5.sp,
                                        color = palette.textPrimary
                                    )
                                }
                                Switch(
                                    checked = config.blockMalwareSites,
                                    onCheckedChange = onSetBlockMalwareSites,
                                    colors = SwitchDefaults.colors(
                                        checkedThumbColor = Color.White,
                                        checkedTrackColor = palette.heroBlue
                                    ),
                                    modifier = Modifier.testTag("protection_switch_malware")
                                )
                            }

                            HorizontalDivider(
                                thickness = 0.7.dp,
                                color = palette.borderSubtle,
                                modifier = Modifier.padding(horizontal = 16.dp)
                            )

                            // Row 3: Phishing Sites (Enabled pill badge)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = palette.surfaceVariant,
                                        modifier = Modifier.size(38.dp)
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                imageVector = Icons.Filled.Phishing,
                                                contentDescription = null,
                                                tint = palette.heroBlue,
                                                modifier = Modifier.size(19.dp)
                                            )
                                        }
                                    }
                                    Text(
                                        text = if (isEnglish) "Phishing Sites" else "مواقع الاحتيال",
                                        fontFamily = AlexandriaFontFamily,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 14.5.sp,
                                        color = palette.textPrimary
                                    )
                                }
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = palette.emeraldBg
                                ) {
                                    Text(
                                        text = if (isEnglish) "Enabled" else "مفعّلة",
                                        fontFamily = AlexandriaFontFamily,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = palette.emeraldText,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 3. "Protection Lists" Grouped Card matching Reference (ج)
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = if (isEnglish) "Protection Lists" else "قوائم الحماية",
                        fontFamily = AlexandriaFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.5.sp,
                        color = palette.textPrimary
                    )

                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = palette.surface,
                        border = BorderStroke(0.7.dp, palette.borderSubtle),
                        shadowElevation = 1.5.dp,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            // Row 1: yt-dlp Version Row
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = palette.surfaceVariant,
                                        modifier = Modifier.size(38.dp)
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                imageVector = Icons.Filled.Code,
                                                contentDescription = null,
                                                tint = palette.heroBlue,
                                                modifier = Modifier.size(19.dp)
                                            )
                                        }
                                    }
                                    Text(
                                        text = if (isEnglish) "yt-dlp Version" else "إصدار yt-dlp",
                                        fontFamily = AlexandriaFontFamily,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 14.sp,
                                        color = palette.textPrimary
                                    )
                                }
                                Text(
                                    text = engineStatus.effectiveDisplayVersion.ifBlank {
                                        if (isEnglish) "Not checked yet" else "لم يُفحص بعد"
                                    },
                                    fontFamily = AlexandriaFontFamily,
                                    fontWeight = FontWeight.Medium,
                                    fontSize = 13.5.sp,
                                    color = palette.textSecondary
                                )
                            }

                            HorizontalDivider(
                                thickness = 0.7.dp,
                                color = palette.borderSubtle,
                                modifier = Modifier.padding(horizontal = 16.dp)
                            )

                            // Row 2: Last Updated
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable(enabled = !isCheckingUpdate) { triggerEngineCheck(forceManual = true) }
                                    .padding(horizontal = 16.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = palette.surfaceVariant,
                                        modifier = Modifier.size(38.dp)
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                imageVector = Icons.Filled.SystemUpdateAlt,
                                                contentDescription = null,
                                                tint = palette.heroBlue,
                                                modifier = Modifier.size(19.dp)
                                            )
                                        }
                                    }
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        Text(
                                            text = if (isEnglish) "Last Updated" else "آخر تحديث",
                                            fontFamily = AlexandriaFontFamily,
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 14.5.sp,
                                            color = palette.textPrimary
                                        )
                                        when {
                                            isCheckingUpdate -> {
                                                Text(
                                                    text = if (isEnglish) "Checking for updates..." else "جاري فحص التحديث...",
                                                    fontFamily = AlexandriaFontFamily,
                                                    fontSize = 12.sp,
                                                    color = palette.heroBlue
                                                )
                                            }
                                            engineStatus.hasPreviousSuccessfulCheck -> {
                                                Text(
                                                    text = if (isEnglish) {
                                                        "Version ${engineStatus.lastKnownVersion} • $formattedLastUpdate"
                                                    } else {
                                                        "الإصدار ${engineStatus.lastKnownVersion} • آخر فحص ناجح: $formattedLastUpdate"
                                                    },
                                                    fontFamily = AlexandriaFontFamily,
                                                    fontSize = 12.sp,
                                                    color = palette.textSecondary
                                                )
                                                if (engineStatus.lastCheckFailed) {
                                                    Text(
                                                        text = if (isEnglish) {
                                                            "Last attempt failed — tap to retry"
                                                        } else {
                                                            "آخر محاولة فشلت — اضغط للمحاولة تاني"
                                                        },
                                                        fontFamily = AlexandriaFontFamily,
                                                        fontSize = 11.sp,
                                                        color = Color(0xFFD32F2F)
                                                    )
                                                    if (engineStatus.lastFailureDetail.isNotBlank()) {
                                                        Text(
                                                            text = engineStatus.lastFailureDetail,
                                                            fontFamily = AlexandriaFontFamily,
                                                            fontSize = 9.5.sp,
                                                            color = palette.textSecondary,
                                                            maxLines = 3
                                                        )
                                                    }
                                                }
                                            }
                                            else -> {
                                                Text(
                                                    text = if (isEnglish) {
                                                        "Update check currently unavailable"
                                                    } else {
                                                        "الفحص غير متاح حاليًا"
                                                    },
                                                    fontFamily = AlexandriaFontFamily,
                                                    fontSize = 12.sp,
                                                    color = palette.textSecondary
                                                )
                                            }
                                        }
                                    }
                                }

                                Surface(
                                    onClick = { triggerEngineCheck(forceManual = true) },
                                    shape = RoundedCornerShape(14.dp),
                                    color = palette.surfaceVariant,
                                    modifier = Modifier.testTag("protection_btn_update_rules")
                                ) {
                                    Text(
                                        text = if (!engineStatus.hasPreviousSuccessfulCheck) {
                                            if (isEnglish) "Retry" else "إعادة محاولة"
                                        } else {
                                            if (isEnglish) "Update Now" else "حدّث الآن"
                                        },
                                        fontFamily = AlexandriaFontFamily,
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = palette.heroBlue,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                                    )
                                }
                            }

                            HorizontalDivider(
                                thickness = 0.7.dp,
                                color = palette.borderSubtle,
                                modifier = Modifier.padding(horizontal = 16.dp)
                            )

                            // Row 3: Excluded Sites
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { showExcludedDialog = true }
                                    .padding(horizontal = 16.dp, vertical = 14.dp)
                                    .testTag("protection_row_excluded"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = palette.surfaceVariant,
                                        modifier = Modifier.size(38.dp)
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                imageVector = Icons.Filled.Language,
                                                contentDescription = null,
                                                tint = palette.heroBlue,
                                                modifier = Modifier.size(19.dp)
                                            )
                                        }
                                    }
                                    Text(
                                        text = if (isEnglish) "Excluded Sites" else "المواقع المستثناة",
                                        fontFamily = AlexandriaFontFamily,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 14.5.sp,
                                        color = palette.textPrimary
                                    )
                                }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = excludedDomains.size.toString(),
                                        fontFamily = AlexandriaFontFamily,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = palette.textSecondary
                                    )
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                        contentDescription = null,
                                        tint = palette.textSecondary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 4. Voice Language Selection Card (Firebase AI Logic — gemini-3.8-flash-lite-tts)
            item {
                val audioEngine = remember(context) {
                    com.example.domain.ai.FahimAudioEngine.getShared(context)
                }
                val selectedVoiceLang by audioEngine.selectedLanguage.collectAsState()
                val previewingVoiceLang by audioEngine.previewingLanguage.collectAsState()
                val voiceWarning by audioEngine.lastVoiceWarningMessage.collectAsState()
                val prefsRepo = remember(context) {
                    com.example.data.preferences.UserPreferencesRepository(context)
                }

                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "لغة الصوت",
                        fontFamily = AlexandriaFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.5.sp,
                        color = palette.textPrimary
                    )

                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = palette.surface,
                        border = BorderStroke(0.7.dp, palette.borderSubtle),
                        shadowElevation = 1.5.dp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("rafid_voice_language_card")
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 8.dp)
                        ) {
                            com.example.domain.ai.AppVoiceLanguage.entries.forEachIndexed { idx, lang ->
                                val isSelected = selectedVoiceLang == lang
                                val isPreviewing = previewingVoiceLang == lang

                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            audioEngine.setVoiceLanguage(lang)
                                            scope.launch {
                                                prefsRepo.updateVoiceLanguage(lang.code)
                                            }
                                        }
                                        .padding(horizontal = 16.dp, vertical = 12.dp)
                                        .testTag("rafid_voice_lang_row_${lang.code}"),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Surface(
                                            shape = CircleShape,
                                            color = if (isSelected) palette.heroBlue else palette.surfaceVariant,
                                            modifier = Modifier.size(22.dp)
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                if (isSelected) {
                                                    Surface(
                                                        shape = CircleShape,
                                                        color = Color.White,
                                                        modifier = Modifier.size(8.dp)
                                                    ) {}
                                                }
                                            }
                                        }
                                        Column {
                                            Text(
                                                text = if (lang == com.example.domain.ai.AppVoiceLanguage.ARABIC_EG) {
                                                    "${lang.labelAr} (افتراضي)"
                                                } else {
                                                    lang.labelAr
                                                },
                                                fontFamily = AlexandriaFontFamily,
                                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
                                                fontSize = 14.sp,
                                                color = if (isSelected) palette.heroBlue else palette.textPrimary
                                            )
                                            Text(
                                                text = lang.sampleText,
                                                fontFamily = AlexandriaFontFamily,
                                                fontSize = 11.5.sp,
                                                maxLines = 1,
                                                color = palette.textSecondary
                                            )
                                        }
                                    }

                                    Spacer(modifier = Modifier.width(8.dp))

                                    Surface(
                                        onClick = { audioEngine.previewVoiceSample(lang) },
                                        shape = RoundedCornerShape(14.dp),
                                        color = if (isPreviewing) palette.heroBlue else palette.surfaceVariant,
                                        modifier = Modifier.testTag("rafid_voice_sample_btn_${lang.code}")
                                    ) {
                                        Text(
                                            text = "اسمع نموذج",
                                            fontFamily = AlexandriaFontFamily,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = if (isPreviewing) Color.White else palette.heroBlue,
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                                        )
                                    }
                                }

                                if (idx < com.example.domain.ai.AppVoiceLanguage.entries.lastIndex) {
                                    HorizontalDivider(
                                        thickness = 0.7.dp,
                                        color = palette.borderSubtle,
                                        modifier = Modifier.padding(horizontal = 16.dp)
                                    )
                                }
                            }

                            if (!voiceWarning.isNullOrBlank()) {
                                Text(
                                    text = voiceWarning.orEmpty(),
                                    fontFamily = AlexandriaFontFamily,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color(0xFFD32F2F),
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showExcludedDialog) {
        var newDomain by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showExcludedDialog = false },
            containerColor = palette.surface,
            title = {
                Text(
                    text = if (isEnglish) "Excluded Sites" else "المواقع المستثناة",
                    fontFamily = AlexandriaFontFamily,
                    fontWeight = FontWeight.Bold,
                    color = palette.textPrimary
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = newDomain,
                        onValueChange = { newDomain = it },
                        textStyle = TextStyle(fontFamily = AlexandriaFontFamily, fontSize = 14.sp),
                        placeholder = { Text("example.com", fontFamily = AlexandriaFontFamily) },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("excluded_domain_input")
                    )
                    Button(
                        onClick = {
                            if (newDomain.isNotBlank()) {
                                onAddExcludedDomain(newDomain)
                                newDomain = ""
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = palette.heroBlue),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("btn_add_excluded_domain")
                    ) {
                        Text(if (isEnglish) "Add Domain" else "إضافة نطاق مستثنى", fontFamily = AlexandriaFontFamily)
                    }

                    if (excludedDomains.isEmpty()) {
                        Text(
                            text = if (isEnglish) "No excluded sites added yet." else "لا توجد مواقع مستثناة حاليًا.",
                            fontFamily = AlexandriaFontFamily,
                            fontSize = 12.5.sp,
                            color = palette.textSecondary
                        )
                    } else {
                        excludedDomains.forEach { entity ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = entity.domain,
                                    fontFamily = AlexandriaFontFamily,
                                    fontSize = 13.5.sp,
                                    color = palette.textPrimary,
                                    fontWeight = FontWeight.Medium
                                )
                                IconButton(
                                    onClick = { onRemoveExcludedDomain(entity.domain) },
                                    modifier = Modifier.size(36.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.DeleteOutline,
                                        contentDescription = "Remove",
                                        tint = palette.dangerTint,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showExcludedDialog = false }) {
                    Text(if (isEnglish) "Done" else "تم", fontFamily = AlexandriaFontFamily)
                }
            }
        )
    }
}

@Composable
private fun ProtectionStatSubBox(
    count: Int,
    label: String,
    modifier: Modifier = Modifier
) {
    val palette = LocalRafidPalette.current
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = palette.heroBlueDarkPill.copy(alpha = 0.58f),
        modifier = modifier.height(74.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 8.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = count.toString(),
                fontSize = 19.sp,
                fontWeight = FontWeight.ExtraBold,
                color = Color.White
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = label,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Medium,
                color = Color.White.copy(alpha = 0.86f)
            )
        }
    }
}
