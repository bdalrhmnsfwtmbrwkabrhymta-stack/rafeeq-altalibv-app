package com.hawas.study.rafid.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FormatListBulleted
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.layout.ContentScale
import coil.compose.AsyncImage
import com.example.ui.theme.AlexandriaFontFamily
import com.hawas.study.rafid.engine.AdAndTrackerShield
import com.hawas.study.rafid.models.RafidDownloadEntity
import com.hawas.study.rafid.models.RafidDownloadStatus
import com.hawas.study.rafid.models.resumesFromWhereItStopped
import com.hawas.study.rafid.models.RafidFormatUtils
import com.hawas.study.rafid.models.RafidLanguageMode
import com.hawas.study.rafid.models.RafidScreenTab
import com.hawas.study.rafid.ui.theme.LocalRafidIsEnglish
import com.hawas.study.rafid.ui.theme.LocalRafidPalette
import com.hawas.study.rafid.ui.theme.rafidStr

@Composable
fun RafidLogoEmblem(
    size: Dp = 44.dp,
    modifier: Modifier = Modifier
) {
    val palette = LocalRafidPalette.current
    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(14.dp))
            .background(
                Brush.linearGradient(
                    colors = listOf(Color(0xFF1E88E5), palette.heroBlue)
                )
            ),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(size * 0.62f)) {
            val w = this.size.width
            val h = this.size.height
            // Stream / Wing emblem representing "رَافِد" (flowing tributary & swift stream)
            val wing1 = Path().apply {
                moveTo(w * 0.14f, h * 0.24f)
                quadraticTo(w * 0.54f, h * 0.14f, w * 0.88f, h * 0.56f)
                quadraticTo(w * 0.56f, h * 0.52f, w * 0.26f, h * 0.42f)
                close()
            }
            val wing2 = Path().apply {
                moveTo(w * 0.18f, h * 0.52f)
                quadraticTo(w * 0.52f, h * 0.46f, w * 0.82f, h * 0.78f)
                quadraticTo(w * 0.48f, h * 0.78f, w * 0.22f, h * 0.68f)
                close()
            }
            val droplet = Path().apply {
                moveTo(w * 0.24f, h * 0.84f)
                quadraticTo(w * 0.48f, h * 0.76f, w * 0.72f, h * 0.90f)
                quadraticTo(w * 0.46f, h * 0.94f, w * 0.24f, h * 0.84f)
                close()
            }
            drawPath(wing1, color = Color.White)
            drawPath(wing2, color = Color.White.copy(alpha = 0.88f))
            drawPath(droplet, color = Color.White.copy(alpha = 0.72f))
        }
    }
}

@Composable
fun StackedHeroCardContainer(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    val palette = LocalRafidPalette.current
    Box(
        modifier = modifier.fillMaxWidth(),
        contentAlignment = Alignment.TopCenter
    ) {
        // Backmost receding layer
        Box(
            modifier = Modifier
                .fillMaxWidth(0.84f)
                .height(34.dp)
                .clip(RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp))
                .background(palette.heroBackLayer1)
        )
        // Middle receding layer
        Box(
            modifier = Modifier
                .padding(top = 7.dp)
                .fillMaxWidth(0.92f)
                .height(34.dp)
                .clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
                .background(palette.heroBackLayer2)
        )
        // Front primary stacked card (#1565C0, 28.dp radius)
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = palette.heroBlue,
            shadowElevation = 10.dp,
            modifier = Modifier
                .padding(top = 14.dp)
                .fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 20.dp),
                content = content
            )
        }
    }
}

@Composable
fun RafidFloatingBottomBar(
    currentTab: RafidScreenTab,
    sniffedCount: Int,
    onSelectTab: (RafidScreenTab) -> Unit,
    onCenterFabClick: () -> Unit,
    onSearchClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalRafidPalette.current
    val hasSniffedMedia = sniffedCount > 0 && currentTab == RafidScreenTab.BROWSER
    val fabBgColor by animateColorAsState(
        targetValue = if (hasSniffedMedia) palette.emeraldTint else palette.heroBlue,
        label = "fabColor"
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp, vertical = 10.dp),
        contentAlignment = Alignment.BottomCenter
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 520.dp),
            contentAlignment = Alignment.TopCenter
        ) {
            // Pill bar
            Surface(
                shape = RoundedCornerShape(32.dp),
                color = palette.surface,
                shadowElevation = 14.dp,
                border = BorderStroke(1.dp, palette.borderSubtle),
                modifier = Modifier
                    .padding(top = 20.dp)
                    .fillMaxWidth()
                    .height(62.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceAround
                ) {
                    IconButton(
                        onClick = { onSelectTab(RafidScreenTab.HOME) },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("rafid_nav_home")
                    ) {
                        Icon(
                            imageVector = if (currentTab == RafidScreenTab.HOME) Icons.Filled.Home else Icons.Outlined.Home,
                            contentDescription = rafidStr("الرئيسية", "Home"),
                            tint = if (currentTab == RafidScreenTab.HOME) palette.heroBlue else palette.textSecondary,
                            modifier = Modifier.size(24.dp)
                        )
                    }

                    IconButton(
                        onClick = { onSelectTab(RafidScreenTab.BROWSER) },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("rafid_nav_browser")
                    ) {
                        Icon(
                            imageVector = if (currentTab == RafidScreenTab.BROWSER) Icons.Filled.Public else Icons.Outlined.Public,
                            contentDescription = rafidStr("المتصفح الذكي", "Smart Browser"),
                            tint = if (currentTab == RafidScreenTab.BROWSER) palette.heroBlue else palette.textSecondary,
                            modifier = Modifier.size(24.dp)
                        )
                    }

                    // Spacer reserved for overlapping center FAB
                    Spacer(modifier = Modifier.width(64.dp))

                    IconButton(
                        onClick = onSearchClick,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("rafid_nav_search")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Search,
                            contentDescription = rafidStr("بحث", "Search"),
                            tint = palette.textSecondary,
                            modifier = Modifier.size(24.dp)
                        )
                    }

                    IconButton(
                        onClick = { onSelectTab(RafidScreenTab.QUEUES) },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("rafid_nav_queues")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.FormatListBulleted,
                            contentDescription = rafidStr("الطوابير", "Queues"),
                            tint = if (currentTab == RafidScreenTab.QUEUES || currentTab == RafidScreenTab.PROTECTION) {
                                palette.heroBlue
                            } else {
                                palette.textSecondary
                            },
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }
            }

            // Center Elevated Floating Action Button
            Box(contentAlignment = Alignment.TopEnd) {
                Surface(
                    onClick = onCenterFabClick,
                    shape = CircleShape,
                    color = fabBgColor,
                    shadowElevation = 12.dp,
                    modifier = Modifier
                        .size(58.dp)
                        .border(3.dp, palette.background, CircleShape)
                        .testTag("rafid_center_fab")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (hasSniffedMedia) Icons.Filled.Download else Icons.Filled.Add,
                            contentDescription = rafidStr("تحميل جديد", "New Download"),
                            tint = Color.White,
                            modifier = Modifier.size(28.dp)
                        )
                    }
                }
                if (hasSniffedMedia) {
                    Surface(
                        shape = CircleShape,
                        color = palette.warningTint,
                        modifier = Modifier
                            .offset(x = 4.dp, y = (-2).dp)
                            .size(22.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = sniffedCount.toString(),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.Black
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RafidLanguageSheet(
    currentMode: RafidLanguageMode,
    onSelectMode: (RafidLanguageMode) -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalRafidPalette.current
    val isEnglish = LocalRafidIsEnglish.current

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = palette.surface,
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(top = 12.dp, bottom = 8.dp)
                    .width(42.dp)
                    .height(4.dp)
                    .clip(CircleShape)
                    .background(palette.borderSubtle)
            )
        }
    ) {
        ProvideTextStyle(value = LocalTextStyle.current.copy(fontFamily = AlexandriaFontFamily)) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = if (isEnglish) "Language" else "اللغة",
                fontFamily = AlexandriaFontFamily,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                color = palette.textPrimary
            )
            Spacer(modifier = Modifier.height(4.dp))

            RafidLanguageMode.entries.forEach { mode ->
                val selected = mode == currentMode
                Surface(
                    onClick = {
                        onSelectMode(mode)
                        onDismiss()
                    },
                    shape = RoundedCornerShape(18.dp),
                    color = palette.surface,
                    border = BorderStroke(
                        width = if (selected) 1.8.dp else 1.dp,
                        color = if (selected) palette.heroBlue else palette.borderSubtle
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("lang_option_${mode.code}")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = if (isEnglish) mode.labelEn else mode.labelAr,
                            fontFamily = AlexandriaFontFamily,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.textPrimary
                        )
                        RadioButton(
                            selected = selected,
                            onClick = null,
                            colors = RadioButtonDefaults.colors(selectedColor = palette.heroBlue)
                        )
                    }
                }
            }
        }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NewDownloadLinkSheet(
    initialUrl: String,
    onPasteFromClipboard: () -> String?,
    onAnalyzeUrl: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalRafidPalette.current
    val isEnglish = LocalRafidIsEnglish.current
    var urlInput by remember(initialUrl) { mutableStateOf(initialUrl) }
    val validUrl = AdAndTrackerShield.extractFirstUrl(urlInput)
    val detectedPlatform = validUrl?.let { AdAndTrackerShield.detectPlatform(it) }
    val detectedDomain = validUrl?.let { AdAndTrackerShield.normalizeDomain(it) } ?: ""

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = palette.surface,
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(top = 12.dp, bottom = 8.dp)
                    .width(42.dp)
                    .height(4.dp)
                    .clip(CircleShape)
                    .background(palette.borderSubtle)
            )
        }
    ) {
        ProvideTextStyle(value = LocalTextStyle.current.copy(fontFamily = AlexandriaFontFamily)) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(
                text = if (isEnglish) "New Download" else "تحميل جديد",
                fontFamily = AlexandriaFontFamily,
                fontSize = 23.sp,
                fontWeight = FontWeight.Bold,
                color = palette.textPrimary
            )

            OutlinedTextField(
                value = urlInput,
                onValueChange = { next ->
                    val wasPasted = (next.length - urlInput.length) >= 10
                    urlInput = next
                    if (wasPasted) {
                        AdAndTrackerShield.extractFirstUrl(next)?.let { pastedValid ->
                            onAnalyzeUrl(pastedValid)
                        }
                    }
                },
                textStyle = TextStyle(
                    fontFamily = AlexandriaFontFamily,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Medium,
                    lineHeight = 22.sp
                ),
                placeholder = {
                    Text(
                        text = if (isEnglish) "Paste video or lecture link here..." else "الصق رابط الفيديو أو المحاضرة هنا...",
                        fontSize = 15.sp,
                        color = palette.textSecondary
                    )
                },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Filled.Link,
                        contentDescription = null,
                        tint = palette.textSecondary,
                        modifier = Modifier.size(22.dp)
                    )
                },
                trailingIcon = {
                    TextButton(
                        onClick = {
                            onPasteFromClipboard()?.let { pasted ->
                                urlInput = pasted
                                AdAndTrackerShield.extractFirstUrl(pasted)?.let { pastedValid ->
                                    onAnalyzeUrl(pastedValid)
                                }
                            }
                        },
                        modifier = Modifier.testTag("btn_paste_link")
                    ) {
                        Text(
                            text = if (isEnglish) "Paste" else "لصق",
                            color = palette.heroBlue,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(18.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = palette.heroBlue,
                    unfocusedBorderColor = palette.borderSubtle,
                    focusedContainerColor = palette.surfaceVariant,
                    unfocusedContainerColor = palette.surfaceVariant,
                    focusedTextColor = palette.textPrimary,
                    unfocusedTextColor = palette.textPrimary
                ),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(
                    onGo = {
                        if (validUrl != null) onAnalyzeUrl(validUrl)
                    }
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("new_download_url_field")
            )

            if (validUrl != null && detectedPlatform != null) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = palette.surface,
                    border = BorderStroke(1.dp, palette.borderSubtle),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = palette.heroBlue.copy(alpha = 0.12f),
                            modifier = Modifier.size(48.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Filled.Videocam,
                                    contentDescription = null,
                                    tint = palette.heroBlue,
                                    modifier = Modifier.size(24.dp)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (isEnglish) "Media Link (${detectedPlatform.labelEn})" else "رابط وسائط (${detectedPlatform.labelAr})",
                                fontSize = 16.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = palette.textPrimary
                            )
                            Text(
                                text = if (isEnglish) {
                                    "From $detectedDomain • Ready for quality selection"
                                } else {
                                    "من $detectedDomain • جاهز لاختيار الجودة"
                                },
                                fontSize = 13.5.sp,
                                color = palette.textSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                Button(
                    onClick = { onAnalyzeUrl(validUrl) },
                    shape = RoundedCornerShape(28.dp),
                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = palette.heroBlue),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 54.dp)
                        .testTag("btn_choose_quality")
                ) {
                    Text(
                        text = if (isEnglish) "Choose Quality" else "اختر الجودة",
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        textAlign = TextAlign.Center
                    )
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = onDismiss,
                        shape = RoundedCornerShape(24.dp),
                        border = BorderStroke(1.dp, palette.borderSubtle),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                        modifier = Modifier
                            .weight(0.4f)
                            .heightIn(min = 50.dp)
                    ) {
                        Text(
                            text = if (isEnglish) "Later" else "لاحقًا",
                            color = palette.textPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            textAlign = TextAlign.Center
                        )
                    }
                    Button(
                        onClick = { if (validUrl != null) onAnalyzeUrl(validUrl) },
                        enabled = validUrl != null,
                        shape = RoundedCornerShape(24.dp),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = palette.heroBlue,
                            disabledContainerColor = palette.borderSubtle
                        ),
                        modifier = Modifier
                            .weight(0.6f)
                            .heightIn(min = 50.dp)
                    ) {
                        Text(
                            text = if (isEnglish) "Add to Main Queue" else "أضف إلى الطابور الرئيسي",
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DownloadItemInfoDialog(
    item: RafidDownloadEntity,
    onDismiss: () -> Unit,
    onPause: (String) -> Unit = {},
    onResume: (String) -> Unit = {},
    onCancelOrDelete: (String) -> Unit = {}
) {
    val palette = LocalRafidPalette.current
    val isEnglish = LocalRafidIsEnglish.current

    val progressFraction = remember(item.downloadedBytes, item.totalBytes, item.status) {
        when {
            item.status == RafidDownloadStatus.COMPLETED.name -> 1f
            item.totalBytes > 0L -> (item.downloadedBytes.toFloat() / item.totalBytes.toFloat()).coerceIn(0f, 1f)
            else -> 0f
        }
    }
    val pct = (progressFraction * 100f).toInt().coerceIn(0, 100)
    val speedFormatted = remember(item.speedBytesPerSec, isEnglish) {
        if (item.speedBytesPerSec > 0L) {
            RafidFormatUtils.formatSpeed(item.speedBytesPerSec, isEnglish)
        } else {
            if (isEnglish) "0 KB/s" else "0 ك.ب/ث"
        }
    }
    val etaFormatted = remember(item.etaSeconds, item.status, isEnglish) {
        if (item.status == RafidDownloadStatus.COMPLETED.name) {
            if (isEnglish) "Completed" else "مكتمل"
        } else {
            RafidFormatUtils.formatEta(item.etaSeconds, isEnglish)
        }
    }
    val sizeFormatted = remember(item.downloadedBytes, item.totalBytes, isEnglish) {
        if (item.totalBytes > 0L) {
            "${RafidFormatUtils.formatFileSize(item.downloadedBytes, isEnglish)} / ${RafidFormatUtils.formatFileSize(item.totalBytes, isEnglish)}"
        } else {
            RafidFormatUtils.formatFileSize(item.downloadedBytes, isEnglish)
        }
    }
    val resolvedThumbnail = remember(item.thumbnailUrl, item.originalUrl, item.resolvedUrl) {
        item.thumbnailUrl?.takeIf { it.startsWith("http", ignoreCase = true) }
            ?: run {
                val raw = item.originalUrl.ifBlank { item.resolvedUrl }
                Regex("""(?:youtu\.be/|youtube\.com/(?:shorts/|watch\?.*v=))([A-Za-z0-9_-]{6,})""")
                    .find(raw)?.groupValues?.getOrNull(1)
                    ?.let { "https://i.ytimg.com/vi/$it/hqdefault.jpg" }
            }
    }
    val savePathDisplay = remember(item.displayPath) {
        item.displayPath.takeIf { it.isNotBlank() } ?: "Download/رسالة"
    }
    val isDownloadingOrMuxing = item.status == RafidDownloadStatus.DOWNLOADING.name ||
        item.status == RafidDownloadStatus.MUXING.name
    val isFinished = item.status == RafidDownloadStatus.COMPLETED.name

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = palette.surface,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(top = 12.dp, bottom = 8.dp)
                    .width(42.dp)
                    .height(4.dp)
                    .clip(CircleShape)
                    .background(palette.borderSubtle)
            )
        }
    ) {
        ProvideTextStyle(value = LocalTextStyle.current.copy(fontFamily = AlexandriaFontFamily)) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp)
                    .testTag("download_details_sheet"),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // 1) Title at the top in bold font
                Text(
                    text = item.title,
                    fontFamily = AlexandriaFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp,
                    lineHeight = 25.sp,
                    color = palette.textPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth()
                )

                // 2) Video thumbnail image below the title with rounded corners (20dp)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(168.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .background(palette.surfaceVariant),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.Videocam,
                        contentDescription = null,
                        tint = palette.heroBlue,
                        modifier = Modifier.size(42.dp)
                    )
                    if (!resolvedThumbnail.isNullOrBlank()) {
                        AsyncImage(
                            model = resolvedThumbnail,
                            contentDescription = item.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.matchParentSize()
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = Color.Black.copy(alpha = 0.68f),
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(10.dp)
                    ) {
                        val badgeLabel = buildString {
                            append(item.qualityLabel)
                            if (!item.audioLanguage.isNullOrBlank()) {
                                append(" • ")
                                append(item.audioLanguage)
                            }
                        }
                        Text(
                            text = badgeLabel,
                            fontFamily = AlexandriaFontFamily,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }

                // 3) Percentage & Speed on Right/Left + Thick Blue (#0C64EA) Progress Bar
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "$pct%",
                            fontFamily = AlexandriaFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 17.sp,
                            color = palette.heroBlue
                        )
                        Text(
                            text = speedFormatted,
                            fontFamily = AlexandriaFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.sp,
                            color = palette.textSecondary
                        )
                    }

                    LinearProgressIndicator(
                        progress = { progressFraction },
                        color = palette.heroBlue,
                        trackColor = palette.surfaceVariant,
                        strokeCap = StrokeCap.Round,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(10.dp)
                            .clip(RoundedCornerShape(6.dp))
                    )
                }

                // 4) Row with Speed + Remaining + Size
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    DetailMetricChip(
                        label = if (isEnglish) "Speed" else "السرعة",
                        value = speedFormatted,
                        modifier = Modifier.weight(1f)
                    )
                    DetailMetricChip(
                        label = if (isEnglish) "Remaining" else "المتبقي",
                        value = etaFormatted,
                        modifier = Modifier.weight(1f)
                    )
                    DetailMetricChip(
                        label = if (isEnglish) "Size" else "الحجم",
                        value = sizeFormatted,
                        modifier = Modifier.weight(1.25f)
                    )
                }

                // 5) Save location line "Download/رسالة" inside a light gray pill (#F0F1F6)
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = palette.surfaceVariant,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Folder,
                            contentDescription = null,
                            tint = palette.heroBlue,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = if (isEnglish) "Save location:" else "مكان الحفظ:",
                            fontFamily = AlexandriaFontFamily,
                            fontSize = 13.sp,
                            color = palette.textSecondary,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = savePathDisplay,
                            fontFamily = AlexandriaFontFamily,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = palette.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                if (!item.errorMessage.isNullOrBlank()) {
                    Text(
                        text = item.errorMessage,
                        fontFamily = AlexandriaFontFamily,
                        fontSize = 12.5.sp,
                        color = palette.dangerTint,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                // 6) Pause/Resume and Cancel as Circular Buttons
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(24.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (!isFinished) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Surface(
                                onClick = {
                                    if (isDownloadingOrMuxing) onPause(item.id) else onResume(item.id)
                                },
                                shape = CircleShape,
                                color = palette.heroBlue,
                                shadowElevation = 2.dp,
                                modifier = Modifier
                                    .size(56.dp)
                                    .testTag("details_btn_pause_resume")
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = if (isDownloadingOrMuxing) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                        contentDescription = when {
                                            isDownloadingOrMuxing -> "إيقاف مؤقت"
                                            !item.resumesFromWhereItStopped && item.downloadedBytes > 0L ->
                                                if (isEnglish) "Start over from the beginning" else "البدء من الأول"
                                            else -> if (isEnglish) "Resume" else "استئناف"
                                        },
                                        tint = Color.White,
                                        modifier = Modifier.size(26.dp)
                                    )
                                }
                            }
                            Text(
                                text = when {
                                    isDownloadingOrMuxing -> if (isEnglish) "Pause" else "إيقاف"
                                    !item.resumesFromWhereItStopped && item.downloadedBytes > 0L ->
                                        if (isEnglish) "Start over" else "من الأول"
                                    else -> if (isEnglish) "Resume" else "استئناف"
                                },
                                fontFamily = AlexandriaFontFamily,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = palette.textPrimary
                            )
                            if (!isDownloadingOrMuxing && !item.resumesFromWhereItStopped && item.downloadedBytes > 0L) {
                                Text(
                                    text = if (isEnglish) {
                                        "This kind of download cannot continue from where it stopped, so it starts again from the beginning."
                                    } else {
                                        "النوع ده من التحميل مش بيقبل الاستكمال، فهيبدأ من الأول."
                                    },
                                    fontFamily = AlexandriaFontFamily,
                                    fontSize = 10.5.sp,
                                    color = palette.textSecondary,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.width(120.dp)
                                )
                            }
                        }
                    }

                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Surface(
                            onClick = {
                                onCancelOrDelete(item.id)
                                onDismiss()
                            },
                            shape = CircleShape,
                            color = palette.surfaceVariant,
                            modifier = Modifier
                                .size(56.dp)
                                .testTag("details_btn_cancel")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Filled.Close,
                                    contentDescription = if (isEnglish) "Cancel" else "إلغاء",
                                    tint = palette.dangerTint,
                                    modifier = Modifier.size(24.dp)
                                )
                            }
                        }
                        Text(
                            text = if (isEnglish) "Cancel" else "إلغاء",
                            fontFamily = AlexandriaFontFamily,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.textSecondary
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DetailMetricChip(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    val palette = LocalRafidPalette.current
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = palette.surfaceVariant,
        modifier = modifier
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = label,
                fontFamily = AlexandriaFontFamily,
                fontSize = 11.5.sp,
                color = palette.textSecondary,
                fontWeight = FontWeight.Medium
            )
            Text(
                text = value,
                fontFamily = AlexandriaFontFamily,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = palette.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RafidThemeSheet(
    isDark: Boolean,
    onSelectDark: (Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalRafidPalette.current
    val isEnglish = LocalRafidIsEnglish.current

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = palette.surface,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(top = 12.dp, bottom = 8.dp)
                    .width(42.dp)
                    .height(4.dp)
                    .clip(CircleShape)
                    .background(palette.borderSubtle)
            )
        }
    ) {
        ProvideTextStyle(value = LocalTextStyle.current.copy(fontFamily = AlexandriaFontFamily)) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = if (isEnglish) "Appearance & Theme" else "المظهر والثيم",
                    fontFamily = AlexandriaFontFamily,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Bold,
                    color = palette.textPrimary
                )
                Spacer(modifier = Modifier.height(4.dp))

                val options = listOf(
                    Triple(false, if (isEnglish) "Light Mode" else "الوضع الفاتح", Icons.Filled.LightMode),
                    Triple(true, if (isEnglish) "Dark Mode" else "الوضع الليلي", Icons.Filled.DarkMode)
                )

                options.forEach { (darkOption, label, icon) ->
                    val selected = isDark == darkOption
                    Surface(
                        onClick = {
                            onSelectDark(darkOption)
                            onDismiss()
                        },
                        shape = RoundedCornerShape(18.dp),
                        color = if (selected) palette.heroBlue.copy(alpha = 0.08f) else palette.surface,
                        border = BorderStroke(
                            width = if (selected) 1.6.dp else 1.dp,
                            color = if (selected) palette.heroBlue else palette.borderSubtle
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("theme_option_${if (darkOption) "dark" else "light"}")
                    ) {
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
                                            imageVector = icon,
                                            contentDescription = null,
                                            tint = if (selected) palette.heroBlue else palette.textPrimary,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                                Text(
                                    text = label,
                                    fontFamily = AlexandriaFontFamily,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = palette.textPrimary
                                )
                            }
                            RadioButton(
                                selected = selected,
                                onClick = null,
                                colors = RadioButtonDefaults.colors(selectedColor = palette.heroBlue)
                            )
                        }
                    }
                }
            }
        }
    }
}

