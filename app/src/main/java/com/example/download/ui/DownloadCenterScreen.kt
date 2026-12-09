package com.example.download.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.AlexandriaFontFamily
import com.example.ui.theme.Typography
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import com.example.download.data.DownloadEntity
import com.example.download.data.DownloadStatus
import com.example.download.data.LiveProgressSnapshot
import com.example.download.engine.StorageHelper
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DownloadCenterScreen(
    initialSharedUrl: String? = null,
    onConsumeSharedUrl: () -> Unit = {},
    onNavigateBack: () -> Unit,
    vm: DownloadViewModel = viewModel()
) {
    BackHandler { onNavigateBack() }

    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val snackbarHostState = remember { SnackbarHostState() }

    val downloads by vm.downloads.collectAsStateWithLifecycle()
    val liveStats by vm.liveStats.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val urlInput by vm.urlInput.collectAsStateWithLifecycle()
    val extractionState by vm.extractionState.collectAsStateWithLifecycle()
    val clipboardPrompt by vm.clipboardPromptUrl.collectAsStateWithLifecycle()
    val pendingVideoAndPlaylistUrl by vm.pendingVideoAndPlaylistUrl.collectAsStateWithLifecycle()
    val snackbarMessage by vm.snackbarMessage.collectAsStateWithLifecycle()

    var selectedTab by remember { mutableIntStateOf(0) }
    var showSettingsSheet by remember { mutableStateOf(false) }
    var cookieLoginUrl by remember { mutableStateOf<String?>(null) }
    var diagnosticTarget by remember { mutableStateOf<Pair<String, String>?>(null) }
    var detailsTarget by remember { mutableStateOf<DownloadEntity?>(null) }
    var activePlayerItem by remember { mutableStateOf<DownloadEntity?>(null) }
    var browserUrl by remember { mutableStateOf<String?>(null) }

    val notificationPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }

    val legacyStoragePermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }

    fun ensureRuntimePermissions() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED
            ) {
                notificationPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        if (Build.VERSION.SDK_INT in Build.VERSION_CODES.M..Build.VERSION_CODES.P) {
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE)
                != PackageManager.PERMISSION_GRANTED
            ) {
                legacyStoragePermLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
            }
        }
    }

    LaunchedEffect(initialSharedUrl) {
        if (!initialSharedUrl.isNullOrBlank()) {
            ensureRuntimePermissions()
            vm.startExtraction(initialSharedUrl)
            onConsumeSharedUrl()
        }
    }

    LaunchedEffect(Unit) {
        vm.inspectClipboardText(clipboard.getText()?.text)
    }

    LaunchedEffect(snackbarMessage) {
        snackbarMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            vm.consumeSnackbar()
        }
    }

    if (activePlayerItem != null) {
        val item = activePlayerItem!!
        val mediaUri = StorageHelper.resolveExistingDownloadUri(
            context = context,
            outputUri = item.outputUri,
            displayPath = item.outputDisplayPath,
            fileName = item.fileName
        )?.toString() ?: item.outputUri ?: Uri.fromFile(File(item.tempPartPath)).toString()
        InternalVideoPlayerScreen(
            title = item.title,
            mediaUriString = mediaUri,
            onBack = { activePlayerItem = null }
        )
        return
    }

    val activeBrowserUrl = browserUrl
    if (activeBrowserUrl != null) {
        InAppBrowserScreen(
            initialUrl = activeBrowserUrl,
            onNavigateBack = { browserUrl = null },
            onDownloadRequested = { detectedUrl ->
                browserUrl = null
                ensureRuntimePermissions()
                vm.startExtraction(detectedUrl)
            }
        )
        return
    }

    val activeItems = remember(downloads) {
        downloads.filter {
            it.status in setOf(
                DownloadStatus.QUEUED,
                DownloadStatus.EXTRACTING,
                DownloadStatus.DOWNLOADING,
                DownloadStatus.PAUSED,
                DownloadStatus.WAITING_NETWORK,
                DownloadStatus.MERGING
            )
        }
    }
    val completedItems = remember(downloads) {
        downloads.filter { it.status == DownloadStatus.COMPLETED }
    }
    val failedItems = remember(downloads) {
        downloads.filter { it.status == DownloadStatus.FAILED || it.status == DownloadStatus.CANCELED }
    }

    val aggregateSpeed = remember(liveStats) { liveStats.values.sumOf { it.speedBytesPerSec } }
    val runningCount = remember(activeItems) {
        activeItems.count { it.status == DownloadStatus.DOWNLOADING || it.status == DownloadStatus.MERGING || it.status == DownloadStatus.EXTRACTING }
    }

    val isDark = androidx.compose.foundation.isSystemInDarkTheme()
    val screenBg = if (isDark) Color(0xFF101014) else Color(0xFFF4F5F9)
    val cardSurface = if (isDark) Color(0xFF1C1C22) else Color(0xFFFFFFFF)
    val pillBg = if (isDark) Color(0xFF26262E) else Color(0xFFF0F1F6)
    val primaryBlue = Color(0xFF0C64EA)
    val textPrimaryColor = if (isDark) Color(0xFFF4F5F9) else Color(0xFF101828)
    val textSecondaryColor = if (isDark) Color(0xFF98A2B3) else Color(0xFF667085)

    MaterialTheme(
        colorScheme = MaterialTheme.colorScheme.copy(
            primary = primaryBlue,
            background = screenBg,
            surface = cardSurface,
            surfaceVariant = pillBg,
            onSurface = textPrimaryColor,
            onSurfaceVariant = textSecondaryColor
        ),
        typography = Typography,
        shapes = MaterialTheme.shapes
    ) {
    ProvideTextStyle(value = LocalTextStyle.current.copy(fontFamily = AlexandriaFontFamily)) {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        Scaffold(
            containerColor = screenBg,
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = {
                TopAppBar(
                    title = {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Default.CloudDownload, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Text("رسالة — التحميل الذكي السريع", fontWeight = FontWeight.Bold)
                        }
                    },
                    navigationIcon = {
                        IconButton(onClick = onNavigateBack, modifier = Modifier.testTag("smart_download_back_btn")) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "رجوع")
                        }
                    },
                    actions = {
                        IconButton(
                            onClick = { browserUrl = "https://www.google.com" },
                            modifier = Modifier.testTag("smart_download_browser_btn")
                        ) {
                            Icon(Icons.Default.Public, contentDescription = "المتصفح الداخلي")
                        }
                        IconButton(
                            onClick = { showSettingsSheet = true },
                            modifier = Modifier.testTag("smart_download_settings_btn")
                        ) {
                            Icon(Icons.Default.Settings, contentDescription = "إعدادات التحميل")
                        }
                    }
                )
            }
        ) { paddingValues ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues),
                contentAlignment = Alignment.TopCenter
            ) {
                Column(
                    modifier = Modifier
                        .widthIn(max = 680.dp)
                        .fillMaxSize()
                        .padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column {
                                Text(
                                    text = if (runningCount > 0) "جارٍ تنزيل $runningCount ملف حالياً" else "المحرك جاهز للتحميل السريع",
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                                Text(
                                    text = "نشط: ${activeItems.size} • مكتمل: ${completedItems.size} • فاشل: ${failedItems.size}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                                )
                            }
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.primary
                            ) {
                                Text(
                                    text = if (aggregateSpeed > 0L) StorageHelper.formatSpeed(aggregateSpeed) else "${settings.chunkCount} أجزاء",
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }

                    AnimatedVisibility(visible = clipboardPrompt != null) {
                        clipboardPrompt?.let { clipUrl ->
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.secondaryContainer,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.4f))
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(Icons.Default.Link, contentDescription = null, tint = MaterialTheme.colorScheme.onSecondaryContainer)
                                    Text(
                                        text = "تم رصد رابط في الحافظة — تحميل؟",
                                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold),
                                        modifier = Modifier.weight(1f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    TextButton(onClick = {
                                        ensureRuntimePermissions()
                                        vm.acceptClipboardUrl(clipUrl)
                                    }) { Text("تحميل") }
                                    IconButton(onClick = { vm.dismissClipboardPrompt() }) {
                                        Icon(Icons.Default.Close, contentDescription = "إغلاق", modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                        }
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = urlInput,
                            onValueChange = { vm.setUrlInput(it) },
                            textStyle = TextStyle(
                                fontFamily = AlexandriaFontFamily,
                                fontSize = 14.5.sp,
                                fontWeight = FontWeight.Medium
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("smart_download_url_input"),
                            singleLine = true,
                            shape = RoundedCornerShape(16.dp),
                            placeholder = { Text("ألصق رابط يوتيوب، تيك توك، بنترست، فيسبوك، إنستغرام أو رابط مباشر...", fontFamily = AlexandriaFontFamily) },
                            trailingIcon = {
                                IconButton(onClick = {
                                    val pasted = clipboard.getText()?.text
                                    if (!pasted.isNullOrBlank()) {
                                        vm.setUrlInput(pasted)
                                    }
                                }) {
                                    Icon(Icons.Default.ContentPaste, contentDescription = "لصق")
                                }
                            }
                        )
                        Button(
                            onClick = {
                                ensureRuntimePermissions()
                                vm.startExtraction()
                            },
                            enabled = extractionState !is UiExtractionState.Extracting,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("smart_download_extract_btn"),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            if (extractionState is UiExtractionState.Extracting) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                                Spacer(Modifier.width(10.dp))
                                Text("جارٍ التحليل الصامت واستخراج الجودات...")
                            } else {
                                Icon(Icons.Default.Download, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text("استخراج الجودات والتحميل السريع")
                            }
                        }
                    }

                    TabRow(selectedTabIndex = selectedTab) {
                        Tab(
                            selected = selectedTab == 0,
                            onClick = { selectedTab = 0 },
                            text = { Text("جارٍ (${activeItems.size})") }
                        )
                        Tab(
                            selected = selectedTab == 1,
                            onClick = { selectedTab = 1 },
                            text = { Text("مكتمل (${completedItems.size})") }
                        )
                        Tab(
                            selected = selectedTab == 2,
                            onClick = { selectedTab = 2 },
                            text = { Text("فاشل (${failedItems.size})") }
                        )
                    }

                    val displayedList = when (selectedTab) {
                        0 -> activeItems
                        1 -> completedItems
                        else -> failedItems
                    }

                    val hasActivePlaylistInQueue = remember(activeItems) {
                        activeItems.any { it.playlistTitle != null || it.platform == "قائمة تشغيل" }
                    }
                    if (selectedTab == 0 && hasActivePlaylistInQueue) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val plTitle = activeItems.firstOrNull { !it.playlistTitle.isNullOrBlank() }?.playlistTitle ?: "قائمة التشغيل"
                            Text(
                                text = plTitle,
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedButton(
                                onClick = { vm.cancelPlaylistDownloads(null) },
                                modifier = Modifier.testTag("cancel_entire_playlist_btn")
                            ) {
                                Icon(Icons.Default.Close, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("إلغاء القائمة كلها")
                            }
                        }
                    }

                    if (displayedList.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth(),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = when (selectedTab) {
                                    0 -> "لا توجد تنزيلات نشطة الآن. ألصق أي رابط للبدء فوراً."
                                    1 -> "لم يكتمل تنزيل أي ملف بعد."
                                    else -> "لا توجد مهام فاشلة."
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth(),
                            contentPadding = PaddingValues(bottom = 24.dp),
                            verticalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            items(displayedList, key = { it.id }) { item ->
                                DownloadItemCard(
                                    item = item,
                                    live = liveStats[item.id],
                                    onPause = { vm.pauseDownload(item.id) },
                                    onResume = { vm.resumeDownload(item.id) },
                                    onRetry = { vm.retryDownload(item.id) },
                                    onCancel = { vm.cancelDownload(item.id) },
                                    onDelete = { vm.deleteRecord(item.id) },
                                    onPlayInternal = { activePlayerItem = item },
                                    onOpenExternal = { openDownloadedExternally(context, item) },
                                    onShare = { shareDownloadedFile(context, item) },
                                    onShowDetails = { detailsTarget = item },
                                    onShowDiagnostic = {
                                        diagnosticTarget = item.title to (item.diagnosticLog ?: "لا توجد تفاصيل")
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (pendingVideoAndPlaylistUrl != null) {
        AlertDialog(
            onDismissRequest = { vm.dismissVideoAndPlaylistPrompt() },
            title = { Text("الرابط يحتوي على فيديو وقائمة تشغيل") },
            text = { Text("هل تريد تحميل هذا الفيديو فقط أم قائمة التشغيل كلها؟") },
            confirmButton = {
                Button(onClick = { vm.choosePlaylistFromPrompt() }) {
                    Text("القائمة كلها")
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { vm.chooseSingleVideoFromPrompt() }) {
                    Text("الفيديو بس")
                }
            }
        )
    }

    when (val state = extractionState) {
        is UiExtractionState.SingleVideoReady -> {
            QualitySelectionBottomSheet(
                video = state.video,
                defaultQualityId = state.defaultQualityId,
                onDismiss = { vm.dismissExtractionSheet() },
                onSelectQuality = { quality, selectedAudioLang ->
                    vm.confirmSingleDownload(state.video, quality, selectedAudioLang)
                }
            )
        }
        is UiExtractionState.PlaylistReady -> {
            PlaylistSelectionBottomSheet(
                playlist = state.playlist,
                onDismiss = { vm.dismissExtractionSheet() },
                onConfirmBatch = { entries, qId ->
                    vm.confirmPlaylistDownload(entries, qId, state.playlist.title)
                }
            )
        }
        is UiExtractionState.DrmBlocked -> {
            AlertDialog(
                onDismissRequest = { vm.dismissExtractionSheet() },
                title = { Text("محتوى محمي") },
                text = { Text(state.messageAr) },
                confirmButton = {
                    Button(onClick = { vm.dismissExtractionSheet() }) { Text("حسناً") }
                }
            )
        }
        is UiExtractionState.Error -> {
            AlertDialog(
                onDismissRequest = { vm.dismissExtractionSheet() },
                title = { Text("تنبيه استخلاص الرابط") },
                text = { Text(state.friendlyMessageAr) },
                confirmButton = {
                    Button(onClick = { vm.startExtraction(state.url) }) {
                        Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("إعادة المحاولة")
                    }
                },
                dismissButton = {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (state.suggestCookieLogin) {
                            TextButton(onClick = {
                                vm.dismissExtractionSheet()
                                val target = if (state.url.contains("instagram", true)) {
                                    "https://www.instagram.com/accounts/login/"
                                } else {
                                    "https://m.facebook.com/login"
                                }
                                cookieLoginUrl = target
                            }) { Text("تسجيل دخول") }
                        }
                        TextButton(onClick = {
                            val target = state.url
                            vm.dismissExtractionSheet()
                            browserUrl = target
                        }) { Text("فتح في المتصفح") }
                    }
                }
            )
        }
        else -> Unit
    }

    if (showSettingsSheet) {
        DownloadSettingsBottomSheet(
            settings = settings,
            hasSavedCookies = vm.hasSavedCookies(),
            onDismiss = { showSettingsSheet = false },
            onUpdateChunkCount = { vm.updateChunkCount(it) },
            onUpdateWifiOnly = { vm.updateWifiOnly(it) },
            onUpdateMaxConcurrent = { vm.updateMaxConcurrent(it) },
            onUpdateSpeedLimit = { vm.updateSpeedLimitKBps(it) },
            onCleanOrphanTemp = { vm.cleanOrphanTempFiles() },
            onOpenCookieLogin = { loginUrl ->
                showSettingsSheet = false
                cookieLoginUrl = loginUrl
            },
            onClearCookies = { vm.clearSavedCookies() }
        )
    }

    cookieLoginUrl?.let { loginUrl ->
        LocalCookieLoginDialog(
            loginUrl = loginUrl,
            cookiesFile = vm.getCookiesFile(),
            onDismiss = { cookieLoginUrl = null },
            onSaved = {
                cookieLoginUrl = null
                Toast.makeText(context, "تم حفظ الجلسة محلياً بأمان", Toast.LENGTH_SHORT).show()
            }
        )
    }

    diagnosticTarget?.let { (title, diag) ->
        DiagnosticLogDialog(
            title = title,
            diagnosticText = diag,
            onDismiss = { diagnosticTarget = null }
        )
    }

    detailsTarget?.let { target ->
        val item = downloads.firstOrNull { it.id == target.id } ?: target
        val live = liveStats[item.id]
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        val progressFraction = if (item.totalBytes > 0L) {
            (item.downloadedBytes.toFloat() / item.totalBytes.toFloat()).coerceIn(0f, 1f)
        } else if (item.status == DownloadStatus.COMPLETED) 1f else 0f
        val percent = (progressFraction * 100f).toInt()
        val speedStr = live?.speedBytesPerSec?.takeIf { it > 0L }?.let { StorageHelper.formatSpeed(it) } ?: "0 B/s"
        val etaStr = live?.etaSeconds?.takeIf { it > 0L }?.let { StorageHelper.formatEta(it) }
            ?: if (item.status == DownloadStatus.COMPLETED) "مكتمل" else "--"
        val sizeStr = if (item.totalBytes > 0L) {
            "${StorageHelper.formatBytes(item.downloadedBytes)} / ${StorageHelper.formatBytes(item.totalBytes)}"
        } else {
            StorageHelper.formatBytes(item.downloadedBytes)
        }
        val resolvedThumb = remember(item.thumbnailUrl, item.originalUrl, item.resolvedUrl) {
            item.thumbnailUrl?.takeIf { it.startsWith("http", true) }
                ?: listOf(item.originalUrl, item.resolvedUrl).firstNotNullOfOrNull { u ->
                    Regex("""(?:youtu\.be/|youtube\.com/(?:shorts/|watch\?.*v=))([A-Za-z0-9_-]{6,})""")
                        .find(u)?.groupValues?.getOrNull(1)
                        ?.let { "https://i.ytimg.com/vi/$it/hqdefault.jpg" }
                }
        }
        val savePathText = item.outputDisplayPath.ifBlank { "Download/رسالة" }.let { p ->
            if (p.contains("Download/")) p else "Download/رسالة"
        }

        ModalBottomSheet(
            onDismissRequest = { detailsTarget = null },
            sheetState = sheetState,
            containerColor = cardSurface,
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // 1) Bold title at top
                Text(
                    text = item.title,
                    fontFamily = AlexandriaFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp,
                    color = textPrimaryColor,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                // 2) Rounded video thumbnail image below title
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(176.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .background(pillBg),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.CloudDownload,
                        contentDescription = null,
                        tint = primaryBlue,
                        modifier = Modifier.size(44.dp)
                    )
                    if (!resolvedThumb.isNullOrBlank()) {
                        AsyncImage(
                            model = resolvedThumb,
                            contentDescription = item.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }

                // 3) Percentage & Speed on right/left + thick #0C64EA progress bar
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "$percent%",
                            fontFamily = AlexandriaFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp,
                            color = primaryBlue
                        )
                        Text(
                            text = speedStr,
                            fontFamily = AlexandriaFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.5.sp,
                            color = textSecondaryColor
                        )
                    }
                    LinearProgressIndicator(
                        progress = { progressFraction },
                        color = primaryBlue,
                        trackColor = pillBg,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(10.dp)
                            .clip(RoundedCornerShape(8.dp))
                    )
                }

                // 4) Row with Speed + Remaining + Size
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    listOf(
                        "السرعة" to speedStr,
                        "المتبقي" to etaStr,
                        "الحجم" to sizeStr
                    ).forEach { (label, value) ->
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = pillBg,
                            modifier = Modifier.weight(1f)
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = label,
                                    fontFamily = AlexandriaFontFamily,
                                    fontSize = 11.5.sp,
                                    color = textSecondaryColor
                                )
                                Text(
                                    text = value,
                                    fontFamily = AlexandriaFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.5.sp,
                                    color = textPrimaryColor,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                // 5) Save location "Download/رسالة" inside a light gray pill
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = pillBg,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "مكان الحفظ",
                            fontFamily = AlexandriaFontFamily,
                            fontSize = 13.sp,
                            color = textSecondaryColor
                        )
                        Text(
                            text = savePathText,
                            fontFamily = AlexandriaFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                            color = textPrimaryColor
                        )
                    }
                }

                // 6) Pause/Resume and Cancel circular buttons
                val isRunning = item.status in setOf(
                    DownloadStatus.DOWNLOADING,
                    DownloadStatus.EXTRACTING,
                    DownloadStatus.QUEUED,
                    DownloadStatus.MERGING
                )
                val isPaused = item.status in setOf(
                    DownloadStatus.PAUSED,
                    DownloadStatus.WAITING_NETWORK
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(24.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (isRunning || isPaused) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Surface(
                                onClick = {
                                    if (isRunning) vm.pauseDownload(item.id) else vm.resumeDownload(item.id)
                                },
                                shape = CircleShape,
                                color = primaryBlue,
                                modifier = Modifier.size(56.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = if (isRunning) Icons.Default.Pause else Icons.Default.PlayArrow,
                                        contentDescription = if (isRunning) "إيقاف مؤقت" else "استئناف",
                                        tint = Color.White,
                                        modifier = Modifier.size(26.dp)
                                    )
                                }
                            }
                            Text(
                                text = if (isRunning) "إيقاف مؤقت" else "استئناف",
                                fontFamily = AlexandriaFontFamily,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = textSecondaryColor
                            )
                        }
                    }

                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Surface(
                            onClick = {
                                if (isRunning || isPaused) vm.cancelDownload(item.id) else vm.deleteRecord(item.id)
                                detailsTarget = null
                            },
                            shape = CircleShape,
                            color = pillBg,
                            modifier = Modifier.size(56.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = "إلغاء",
                                    tint = Color(0xFFDC2626),
                                    modifier = Modifier.size(24.dp)
                                )
                            }
                        }
                        Text(
                            text = if (isRunning || isPaused) "إلغاء" else "حذف",
                            fontFamily = AlexandriaFontFamily,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = textSecondaryColor
                        )
                    }
                }
            }
        }
    }
    }
    }
}

@Composable
private fun DownloadItemCard(
    item: DownloadEntity,
    live: LiveProgressSnapshot?,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onRetry: () -> Unit,
    onCancel: () -> Unit,
    onDelete: () -> Unit,
    onPlayInternal: () -> Unit,
    onOpenExternal: () -> Unit,
    onShare: () -> Unit,
    onShowDetails: () -> Unit,
    onShowDiagnostic: () -> Unit
) {
    val statusLabel = when (item.status) {
        DownloadStatus.QUEUED -> "في الطابور"
        DownloadStatus.EXTRACTING -> "جارٍ التحليل"
        DownloadStatus.DOWNLOADING -> "جاري التحميل..."
        DownloadStatus.PAUSED -> "موقوف مؤقتاً"
        DownloadStatus.WAITING_NETWORK -> "بانتظار الإنترنت"
        DownloadStatus.MERGING -> "جارٍ الدمج"
        DownloadStatus.COMPLETED -> "مكتمل"
        DownloadStatus.FAILED -> "تعذر التحميل"
        DownloadStatus.CANCELED -> "ملغى"
    }

    val resolvedThumb = remember(item.thumbnailUrl, item.originalUrl, item.resolvedUrl) {
        item.thumbnailUrl?.takeIf { it.startsWith("http", true) }
            ?: listOf(item.originalUrl, item.resolvedUrl).firstNotNullOfOrNull { u ->
                Regex("""(?:youtu\.be/|youtube\.com/(?:shorts/|watch\?.*v=))([A-Za-z0-9_-]{6,})""")
                    .find(u)?.groupValues?.getOrNull(1)
                    ?.let { "https://i.ytimg.com/vi/$it/hqdefault.jpg" }
            }
    }
    val primaryBlue = Color(0xFF0C64EA)
    val progressFraction = if (item.totalBytes > 0L) {
        (item.downloadedBytes.toFloat() / item.totalBytes.toFloat()).coerceIn(0f, 1f)
    } else 0f
    val percent = (progressFraction * 100f).toInt()

    val (pillLabel, pillBgColor, pillTextColor) = when (item.status) {
        DownloadStatus.COMPLETED -> Triple("مكتمل", Color(0xFFE7F8EF), Color(0xFF067647))
        DownloadStatus.FAILED, DownloadStatus.CANCELED -> Triple("فاشل", Color(0xFFFEE4E2), Color(0xFFB42318))
        DownloadStatus.PAUSED, DownloadStatus.WAITING_NETWORK -> Triple("موقوف", Color(0xFFFEF0C7), Color(0xFFB54708))
        else -> Triple("نشط", Color(0xFFE8F1FD), primaryBlue)
    }

    Card(
        onClick = onShowDetails,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.5.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(0.7.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (!resolvedThumb.isNullOrBlank()) {
                    AsyncImage(
                        model = resolvedThumb,
                        contentDescription = item.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(width = 72.dp, height = 52.dp)
                            .clip(RoundedCornerShape(12.dp))
                    )
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = item.title,
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = pillBgColor
                        ) {
                            Text(
                                text = pillLabel,
                                fontFamily = AlexandriaFontFamily,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = pillTextColor,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                            )
                        }
                    }
                    Text(
                        text = buildString {
                            append("${item.platform} • ${item.qualityId} • $statusLabel")
                            if (!item.audioLanguage.isNullOrBlank()) append(" • الصوت: ${item.audioLanguage}")
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (item.status == DownloadStatus.DOWNLOADING || item.status == DownloadStatus.PAUSED ||
                item.status == DownloadStatus.WAITING_NETWORK || item.status == DownloadStatus.MERGING ||
                item.status == DownloadStatus.EXTRACTING
            ) {
                if (item.totalBytes > 0L) {
                    LinearProgressIndicator(
                        progress = { progressFraction },
                        color = primaryBlue,
                        trackColor = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(7.dp)
                            .clip(RoundedCornerShape(4.dp))
                    )
                } else {
                    LinearProgressIndicator(
                        color = primaryBlue,
                        trackColor = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(7.dp)
                            .clip(RoundedCornerShape(4.dp))
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    val speedStr = live?.speedBytesPerSec?.takeIf { it > 0L }?.let { StorageHelper.formatSpeed(it) } ?: "--"
                    val etaStr = live?.etaSeconds?.takeIf { it > 0L }?.let { "متبقي ${StorageHelper.formatEta(it)}" } ?: ""
                    val threadsCount = live?.activeThreads?.takeIf { it > 0 } ?: item.activeThreads
                    val sizeSummary = if (item.totalBytes > 0L) {
                        "$percent% • ${StorageHelper.formatBytes(item.downloadedBytes)} / ${StorageHelper.formatBytes(item.totalBytes)}"
                    } else {
                        StorageHelper.formatBytes(item.downloadedBytes)
                    }
                    Text(sizeSummary, style = MaterialTheme.typography.labelSmall)
                    Text(
                        text = buildString {
                            append(speedStr)
                            if (threadsCount > 0) append(" • $threadsCount خيوط")
                            if (etaStr.isNotBlank()) append(" • $etaStr")
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (item.status == DownloadStatus.COMPLETED) {
                Text(
                    text = "تم الحفظ في: ${item.outputDisplayPath} (${StorageHelper.formatBytes(item.totalBytes)})",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (item.status == DownloadStatus.FAILED && !item.errorFriendlyMessage.isNullOrBlank()) {
                Text(
                    text = item.errorFriendlyMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                when (item.status) {
                    DownloadStatus.DOWNLOADING, DownloadStatus.EXTRACTING, DownloadStatus.QUEUED, DownloadStatus.MERGING -> {
                        OutlinedButton(onClick = onPause, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Default.Pause, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("إيقاف مؤقت")
                        }
                        IconButton(onClick = onCancel) {
                            Icon(Icons.Default.Close, contentDescription = "إلغاء")
                        }
                    }
                    DownloadStatus.PAUSED, DownloadStatus.WAITING_NETWORK -> {
                        Button(onClick = onResume, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("استئناف")
                        }
                        IconButton(onClick = onCancel) {
                            Icon(Icons.Default.DeleteOutline, contentDescription = "حذف")
                        }
                    }
                    DownloadStatus.COMPLETED -> {
                        Button(onClick = onPlayInternal, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("تشغيل")
                        }
                        IconButton(onClick = onOpenExternal) {
                            Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = "فتح")
                        }
                        IconButton(onClick = onShare) {
                            Icon(Icons.Default.Share, contentDescription = "مشاركة")
                        }
                        IconButton(onClick = onDelete) {
                            Icon(Icons.Default.DeleteOutline, contentDescription = "حذف من السجل")
                        }
                    }
                    DownloadStatus.FAILED, DownloadStatus.CANCELED -> {
                        Button(onClick = onRetry, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("إعادة المحاولة")
                        }
                        if (!item.diagnosticLog.isNullOrBlank()) {
                            IconButton(onClick = onShowDiagnostic) {
                                Icon(Icons.Default.BugReport, contentDescription = "سجل التشخيص")
                            }
                        }
                        IconButton(onClick = onDelete) {
                            Icon(Icons.Default.DeleteOutline, contentDescription = "حذف")
                        }
                    }
                }
            }
        }
    }
}

private fun openDownloadedExternally(context: android.content.Context, item: DownloadEntity) {
    val resolvedUri = StorageHelper.resolveExistingDownloadUri(
        context = context,
        outputUri = item.outputUri,
        displayPath = item.outputDisplayPath,
        fileName = item.fileName
    ) ?: return
    runCatching {
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(resolvedUri, item.mimeType)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "فتح بواسطة"))
    }.onFailure {
        Toast.makeText(context, "تعذر فتح الملف بتطبيق خارجي", Toast.LENGTH_SHORT).show()
    }
}

private fun shareDownloadedFile(context: android.content.Context, item: DownloadEntity) {
    val resolvedUri = StorageHelper.resolveExistingDownloadUri(
        context = context,
        outputUri = item.outputUri,
        displayPath = item.outputDisplayPath,
        fileName = item.fileName
    ) ?: return
    runCatching {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = item.mimeType
            putExtra(Intent.EXTRA_STREAM, resolvedUri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "مشاركة الملف"))
    }.onFailure {
        Toast.makeText(context, "تعذر مشاركة الملف", Toast.LENGTH_SHORT).show()
    }
}
