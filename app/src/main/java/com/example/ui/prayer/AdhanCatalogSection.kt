package com.example.ui.prayer

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.audio.AdhanCatalogEntry
import com.example.data.audio.AdhanCatalogRepository
import com.example.data.audio.AzanAudioPlayer
import com.example.ui.theme.ReadexProFontFamily
import kotlinx.coroutines.launch

/**
 * مكتبة أصوات الأذان من سيرفر المالك.
 *
 * كل حاجة معروضة هنا جايه من الكتالوج نفسه: الاسم، المكان، المدة، الجودة الحقيقية
 * (bitrate/sample rate)، والرخصة والمؤلف. مفيش أرقام مكتوبة بالإيد.
 * الصوت بيتنزّل مرة واحدة ويفضل على الجهاز، وبعدها بيشتغل بدون نت.
 */
@Composable
fun AdhanCatalogSection(
    azanAudioPlayer: AzanAudioPlayer,
    isEnglish: Boolean,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var entries by remember { mutableStateOf<List<AdhanCatalogEntry>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var errorText by remember { mutableStateOf<String?>(null) }
    var downloaded by remember { mutableStateOf<Set<String>>(emptySet()) }
    var downloadingId by remember { mutableStateOf<String?>(null) }
    var playingId by remember { mutableStateOf<String?>(null) }

    fun refreshDownloaded(list: List<AdhanCatalogEntry>) {
        downloaded = list.filter { AdhanCatalogRepository.isDownloaded(context, it) }.map { it.id }.toSet()
    }

    LaunchedEffect(Unit) {
        loading = true
        val result = AdhanCatalogRepository.load(context)
        loading = false
        result.onSuccess {
            entries = it
            refreshDownloaded(it)
        }.onFailure {
            errorText = it.message ?: "network"
        }
    }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("adhan_catalog_card"),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, Color(0xFFDBEAFE))
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                text = if (isEnglish) "Adhan voices from the library" else "مكتبة أصوات الأذان",
                fontWeight = FontWeight.Bold,
                fontSize = 13.5.sp,
                color = Color(0xFF0F3D99)
            )
            Text(
                text = if (isEnglish) {
                    "Each voice below is streamed from the app's library. Download the one you want to keep it offline."
                } else {
                    "أصوات من مكتبة متعلم. كل صوت معروض بمؤلفه ورخصته ورابط مصدره — اضغط «الترخيص والمصدر» تحت أي صوت. نزّل اللي يعجبك مرة واحدة ويفضل معاك بدون إنترنت."
                },
                fontFamily = ReadexProFontFamily,
                fontSize = 11.5.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            when {
                loading -> Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (isEnglish) "Loading voices…" else "جاري تحميل الأصوات…",
                        fontFamily = ReadexProFontFamily,
                        fontSize = 11.5.sp
                    )
                }

                errorText != null -> Column {
                    Text(
                        text = if (isEnglish) {
                            "Couldn't load the voice library. Your built-in adhan still works."
                        } else {
                            "مش قادر أحمّل مكتبة الأصوات. الأذان المدمج شغال عادي."
                        },
                        fontFamily = ReadexProFontFamily,
                        fontSize = 11.5.sp,
                        color = MaterialTheme.colorScheme.error
                    )
                    TextButton(
                        onClick = {
                            scope.launch {
                                loading = true
                                AdhanCatalogRepository.load(context, forceRefresh = true).onSuccess {
                                    entries = it
                                    refreshDownloaded(it)
                                    errorText = null
                                }.onFailure { errorText = it.message ?: "network" }
                                loading = false
                            }
                        }
                    ) { Text(if (isEnglish) "Retry" else "إعادة المحاولة") }
                }

                else -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    entries.forEach { entry ->
                        AdhanVoiceRow(
                            entry = entry,
                            isDownloaded = downloaded.contains(entry.id),
                            isDownloading = downloadingId == entry.id,
                            isPlaying = playingId == entry.id,
                            isEnglish = isEnglish,
                            onPlay = {
                                val file = AdhanCatalogRepository.localFile(context, entry)
                                if (file.exists()) {
                                    azanAudioPlayer.playLocalFile(file, useAlarmAttributes = true)
                                } else {
                                    azanAudioPlayer.playAudioUrlOrFile(
                                        "${AdhanCatalogRepository.BASE_URL}/${entry.fileName}"
                                    )
                                }
                                playingId = entry.id
                            },
                            onStop = {
                                azanAudioPlayer.stopAudio()
                                playingId = null
                            },
                            onDownload = {
                                scope.launch {
                                    downloadingId = entry.id
                                    AdhanCatalogRepository.download(context, entry)
                                        .onSuccess { refreshDownloaded(entries) }
                                    downloadingId = null
                                }
                            },
                            onDelete = {
                                AdhanCatalogRepository.deleteDownload(context, entry)
                                refreshDownloaded(entries)
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AdhanVoiceRow(
    entry: AdhanCatalogEntry,
    isDownloaded: Boolean,
    isDownloading: Boolean,
    isPlaying: Boolean,
    isEnglish: Boolean,
    onPlay: () -> Unit,
    onStop: () -> Unit,
    onDownload: () -> Unit,
    onDelete: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("adhan_voice_${entry.id}")
    ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = entry.title,
                        fontFamily = ReadexProFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp
                    )
                    Text(
                        text = "${entry.place} • ${entry.durationLabel} • ${entry.qualityLabel}",
                        fontFamily = ReadexProFontFamily,
                        fontSize = 10.5.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "${entry.license} • ${entry.author} • ${entry.sizeLabel}",
                        fontFamily = ReadexProFontFamily,
                        fontSize = 10.sp,
                        color = MaterialTheme.colorScheme.outline
                    )
                    // كريدت كامل قبل التنزيل: المؤلف والترخيص ورابط الترخيص والمصدر،
                    // وإن الملف اتغيّر (إعادة ترميز) — ده التزام تراخيص CC BY مش مجاملة.
                    var showCredit by remember { mutableStateOf(false) }
                    Text(
                        text = if (isEnglish) "License & source" else "الترخيص والمصدر",
                        fontFamily = ReadexProFontFamily,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .testTag("adhan_voice_credit_${entry.id}")
                            .clickable { showCredit = true }
                    )
                    if (showCredit) {
                        AlertDialog(
                            onDismissRequest = { showCredit = false },
                            title = { Text(entry.title, fontWeight = FontWeight.Bold) },
                            text = {
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(if (isEnglish) "Author: ${entry.author}" else "المؤلف: ${entry.author}")
                                    Text(if (isEnglish) "License: ${entry.license}" else "الترخيص: ${entry.license}")
                                    Text("${entry.licenseUrl}", fontSize = 10.sp)
                                    Text(if (isEnglish) "Source: ${entry.source}" else "المصدر: ${entry.source}", fontSize = 11.sp)
                                    Text("${entry.sourceUrl}", fontSize = 10.sp)
                                    val reencoded = entry.sourceCodec.isNotBlank() &&
                                        !entry.sourceCodec.equals("mp3", ignoreCase = true)
                                    Text(
                                        text = if (reencoded) {
                                            if (isEnglish) "Re-encoded to MP3 (${entry.bitrateKbps} kbps)"
                                            else "أُعيد ترميزه إلى MP3 (${entry.bitrateKbps} kbps) من ${entry.sourceCodec.uppercase()}"
                                        } else {
                                            if (isEnglish) "Original MP3, ${entry.bitrateKbps} kbps"
                                            else "ملف MP3 أصلي، ${entry.bitrateKbps} kbps"
                                        },
                                        fontSize = 10.sp
                                    )
                                }
                            },
                            confirmButton = {
                                TextButton(onClick = { showCredit = false }) {
                                    Text(if (isEnglish) "Close" else "إغلاق")
                                }
                            }
                        )
                    }
                }

                if (isDownloading) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                } else {
                    IconButton(
                        onClick = { if (isPlaying) onStop() else onPlay() },
                        modifier = Modifier.testTag("adhan_voice_play_${entry.id}")
                    ) {
                        Icon(
                            imageVector = if (isPlaying) Icons.Default.PlayArrow else Icons.Default.PlayArrow,
                            contentDescription = if (isEnglish) "Play voice" else "تشغيل الصوت",
                            tint = if (isPlaying) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(
                        onClick = { if (isDownloaded) onDelete() else onDownload() },
                        modifier = Modifier.testTag("adhan_voice_download_${entry.id}")
                    ) {
                        Icon(
                            imageVector = if (isDownloaded) Icons.Default.DeleteOutline else Icons.Default.CloudDownload,
                            contentDescription = if (isEnglish) {
                                if (isDownloaded) "Delete offline copy" else "Download for offline"
                            } else {
                                if (isDownloaded) "حذف النسخة المحفوظة" else "تنزيل للاستخدام أوف لاين"
                            },
                            tint = if (isDownloaded) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            if (isDownloaded) {
                Text(
                    text = if (isEnglish) "Saved on this device" else "محفوظ على الجهاز",
                    fontFamily = ReadexProFontFamily,
                    fontSize = 10.sp,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}
