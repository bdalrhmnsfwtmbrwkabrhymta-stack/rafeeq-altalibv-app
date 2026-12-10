package com.hawas.study.rafid.ui.screens

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.text.TextStyle
import com.example.ui.theme.AlexandriaFontFamily
import com.hawas.study.rafid.data.BlockCategory
import com.hawas.study.rafid.engine.AdAndTrackerShield
import com.hawas.study.rafid.engine.SniffedMediaCandidate
import com.hawas.study.rafid.engine.RafidMediaStoreSaver
import com.hawas.study.rafid.models.RafidMediaCategory
import com.hawas.study.rafid.models.RafidBookmarkEntity
import com.hawas.study.rafid.models.RafidConfigState
import com.hawas.study.rafid.ui.theme.LocalRafidIsEnglish
import com.hawas.study.rafid.ui.theme.LocalRafidPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.net.InetAddress
import java.net.URI
import java.net.URLEncoder

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun RafidBrowserScreen(
    bookmarks: List<RafidBookmarkEntity>,
    config: RafidConfigState,
    excludedDomains: Set<String>,
    isIncognito: Boolean,
    activePageUrl: String?,
    sniffedMedia: List<SniffedMediaCandidate>,
    onToggleIncognito: () -> Unit,
    onPageChanged: (url: String?, title: String?) -> Unit,
    onMediaSniffed: (SniffedMediaCandidate) -> Unit,
    onRequestExtractCurrentOrSniffed: (url: String, cookies: String?) -> Unit,
    onRecordBlocked: (BlockCategory) -> Unit,
    onAddCustomBookmark: (title: String, url: String) -> Unit,
    onDeleteCustomBookmark: (String) -> Unit
) {
    val palette = LocalRafidPalette.current
    val isEnglish = LocalRafidIsEnglish.current
    val context = LocalContext.current

    var urlBarText by remember(activePageUrl) { mutableStateOf(activePageUrl ?: "") }
    var loadProgress by remember { mutableIntStateOf(0) }
    var showAddBookmarkDialog by remember { mutableStateOf(false) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }

    // Track the root site the user intentionally opened so cross-site popups/redirects are blocked
    var userOpenedSiteUrl by remember { mutableStateOf(activePageUrl) }
    var lastDispatchedYoutubeWatchUrl by remember { mutableStateOf<String?>(null) }

    // 20-second page load timeout state
    var isPageLoading by remember(activePageUrl) { mutableStateOf(activePageUrl != null) }
    var pageLoadTimedOut by remember(activePageUrl) { mutableStateOf(false) }
    var retryLoadToken by remember { mutableIntStateOf(0) }
    var currentLoadingUrl by remember(activePageUrl) { mutableStateOf(activePageUrl.orEmpty()) }

    val currentConfig by rememberUpdatedState(config)
    val currentExcludedDomains by rememberUpdatedState(excludedDomains)
    val currentOnRequestExtract by rememberUpdatedState(onRequestExtractCurrentOrSniffed)
    val currentOnPageChanged by rememberUpdatedState(onPageChanged)
    val currentOnRecordBlocked by rememberUpdatedState(onRecordBlocked)
    val currentOnMediaSniffed by rememberUpdatedState(onMediaSniffed)

    fun routeYouTubeWatchToDownloader(watchUrl: String) {
        if (lastDispatchedYoutubeWatchUrl == watchUrl) return
        lastDispatchedYoutubeWatchUrl = watchUrl
        val cookies = runCatching { CookieManager.getInstance().getCookie(watchUrl) }.getOrNull()
        currentOnRequestExtract(watchUrl, cookies)
    }

    // If activePageUrl itself is a YouTube watch link, route straight to downloader instead of opening in browser
    LaunchedEffect(activePageUrl) {
        val target = activePageUrl?.trim().orEmpty()
        if (AdAndTrackerShield.isYouTubeWatchUrl(target)) {
            currentOnPageChanged(null, null)
            routeYouTubeWatchToDownloader(target)
        } else if (target.isNotBlank() && userOpenedSiteUrl.isNullOrBlank()) {
            userOpenedSiteUrl = target
        } else if (target.isBlank()) {
            userOpenedSiteUrl = null
            lastDispatchedYoutubeWatchUrl = null
        }
    }

    // Offload DNS warm-up to background IO thread so opening a URL does not stall the main thread
    LaunchedEffect(activePageUrl, retryLoadToken) {
        val target = activePageUrl?.trim().orEmpty()
        if (target.startsWith("http", ignoreCase = true) && !AdAndTrackerShield.isYouTubeWatchUrl(target)) {
            withContext(Dispatchers.IO) {
                runCatching {
                    val host = URI(target).host
                    if (!host.isNullOrBlank()) {
                        InetAddress.getByName(host)
                    }
                }
            }
        }
    }

    // 20-second page load timeout monitor
    LaunchedEffect(activePageUrl, currentLoadingUrl, retryLoadToken, isPageLoading) {
        if (activePageUrl != null && isPageLoading && !pageLoadTimedOut) {
            delay(20_000L)
            if (isPageLoading && loadProgress < 85) {
                pageLoadTimedOut = true
                runCatching { webViewRef?.stopLoading() }
            }
        }
    }

    BackHandler(enabled = activePageUrl != null) {
        val wv = webViewRef
        if (wv != null && wv.canGoBack()) {
            wv.goBack()
        } else {
            onPageChanged(null, null)
        }
    }

    val containerTint = if (isIncognito && !palette.isDark) {
        Color(0xFFEAF2FC)
    } else {
        palette.background
    }

    fun navigateToInput(input: String) {
        val trimmed = input.trim()
        if (trimmed.isBlank()) return
        val target = when {
            trimmed.startsWith("http://") || trimmed.startsWith("https://") -> trimmed
            trimmed.contains(".") && !trimmed.contains(" ") -> "https://$trimmed"
            else -> "https://www.google.com/search?q=${URLEncoder.encode(trimmed, "UTF-8")}"
        }
        // Requirement 3: YouTube watch / youtu.be links go directly to the download screen
        if (AdAndTrackerShield.isYouTubeWatchUrl(target)) {
            lastDispatchedYoutubeWatchUrl = null
            routeYouTubeWatchToDownloader(target)
            return
        }
        userOpenedSiteUrl = target
        lastDispatchedYoutubeWatchUrl = null
        pageLoadTimedOut = false
        isPageLoading = true
        loadProgress = 5
        urlBarText = target
        onPageChanged(target, target)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(containerTint)
            .statusBarsPadding()
            .testTag("rafid_browser_screen")
    ) {
        // Header matching reference screenshot e4461737
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (activePageUrl != null) {
                        IconButton(
                            onClick = { onPageChanged(null, null) },
                            modifier = Modifier.size(44.dp)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = if (isEnglish) "Back to home grid" else "رجوع للمنصات",
                                tint = palette.textPrimary
                            )
                        }
                    }
                    Text(
                        text = if (isEnglish) "Smart Browser" else "المتصفح الذكي",
                        fontFamily = AlexandriaFontFamily,
                        fontSize = 23.sp,
                        fontWeight = FontWeight.Bold,
                        color = palette.textPrimary
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (activePageUrl != null) {
                        Surface(
                            onClick = {
                                pageLoadTimedOut = false
                                isPageLoading = true
                                loadProgress = 5
                                retryLoadToken++
                                webViewRef?.reload()
                            },
                            shape = CircleShape,
                            color = palette.surfaceVariant,
                            modifier = Modifier.size(46.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Filled.Refresh,
                                    contentDescription = if (isEnglish) "Reload" else "تحديث",
                                    tint = palette.textPrimary
                                )
                            }
                        }
                    }

                    Surface(
                        onClick = onToggleIncognito,
                        shape = CircleShape,
                        color = if (isIncognito) palette.heroBlue else palette.surfaceVariant,
                        modifier = Modifier
                            .size(46.dp)
                            .testTag("browser_btn_incognito")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Filled.VisibilityOff,
                                contentDescription = if (isEnglish) "Incognito Mode" else "التصفح الخفي",
                                tint = if (isIncognito) Color.White else palette.textPrimary,
                                modifier = Modifier.size(21.dp)
                            )
                        }
                    }
                }
            }

            // Address / Search Pill Bar (White background with rounded corners & light shadow)
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = palette.surface,
                shadowElevation = 1.dp,
                border = BorderStroke(1.dp, palette.borderSubtle),
                modifier = Modifier.fillMaxWidth()
            ) {
                OutlinedTextField(
                    value = urlBarText,
                    onValueChange = { urlBarText = it },
                    textStyle = TextStyle(
                        fontFamily = AlexandriaFontFamily,
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.Medium
                    ),
                    placeholder = {
                        Text(
                            text = if (isEnglish) "Type a URL or search" else "اكتب عنوانًا أو ابحث",
                            fontFamily = AlexandriaFontFamily,
                            color = palette.textSecondary,
                            fontSize = 14.sp
                        )
                    },
                    trailingIcon = {
                        if (urlBarText.isNotBlank()) {
                            IconButton(onClick = {
                                urlBarText = ""
                                onPageChanged(null, null)
                            }) {
                                Icon(Icons.Filled.Close, contentDescription = "Clear", tint = palette.textSecondary)
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(24.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = palette.heroBlue,
                        unfocusedBorderColor = Color.Transparent,
                        focusedContainerColor = palette.surface,
                        unfocusedContainerColor = palette.surface,
                        focusedTextColor = palette.textPrimary,
                        unfocusedTextColor = palette.textPrimary
                    ),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                    keyboardActions = KeyboardActions(onGo = { navigateToInput(urlBarText) }),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("browser_url_input")
                )
            }
        }

        if (activePageUrl == null) {
            val userBookmarks = remember(bookmarks) {
                bookmarks.filter { !it.isDefault }
            }
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 4.dp, bottom = 100.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (isEnglish) "Visited & Saved Sites" else "المواقع والاختصارات",
                            fontFamily = AlexandriaFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.5.sp,
                            color = palette.textPrimary
                        )
                        TextButton(
                            onClick = { showAddBookmarkDialog = true },
                            modifier = Modifier.testTag("browser_btn_add_site")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Add,
                                contentDescription = null,
                                tint = palette.heroBlue,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = if (isEnglish) "Add Site" else "إضافة موقع",
                                fontFamily = AlexandriaFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                color = palette.heroBlue
                            )
                        }
                    }
                }

                item {
                    if (userBookmarks.isEmpty()) {
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = palette.surface,
                            border = BorderStroke(0.7.dp, palette.borderSubtle),
                            shadowElevation = 1.dp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("browser_empty_shortcuts_state")
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 24.dp, vertical = 28.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Surface(
                                    shape = CircleShape,
                                    color = palette.surfaceVariant,
                                    modifier = Modifier.size(56.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Filled.Public,
                                            contentDescription = null,
                                            tint = palette.heroBlue,
                                            modifier = Modifier.size(26.dp)
                                        )
                                    }
                                }
                                Text(
                                    text = if (isEnglish) "No shortcuts yet" else "لا توجد اختصارات بعد",
                                    fontFamily = AlexandriaFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 15.sp,
                                    color = palette.textPrimary,
                                    textAlign = TextAlign.Center
                                )
                                Text(
                                    text = if (isEnglish) {
                                        "Sites you visit or add yourself will appear here."
                                    } else {
                                        "المواقع التي تزورها أو تضيفها بنفسك ستظهر في هذه الشبكة."
                                    },
                                    fontFamily = AlexandriaFontFamily,
                                    fontSize = 13.sp,
                                    color = palette.textSecondary,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    } else {
                        val gridEntries = userBookmarks + RafidBookmarkEntity(
                            id = "__add_custom__",
                            titleAr = "إضافة",
                            titleEn = "Add",
                            url = "",
                            platformKey = "ADD",
                            sortOrder = 999,
                            isDefault = false
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            gridEntries.chunked(4).forEach { rowItems ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    rowItems.forEach { bm ->
                                        PlatformGridTile(
                                            bookmark = bm,
                                            isEnglish = isEnglish,
                                            onClick = {
                                                if (bm.platformKey == "ADD") {
                                                    showAddBookmarkDialog = true
                                                } else {
                                                    navigateToInput(bm.url)
                                                }
                                            },
                                            onLongDelete = if (bm.platformKey != "ADD") {
                                                { onDeleteCustomBookmark(bm.id) }
                                            } else null,
                                            modifier = Modifier
                                                .weight(1f)
                                                .testTag("browser_tile_${bm.id}")
                                        )
                                    }
                                    repeat(4 - rowItems.size) {
                                        Spacer(modifier = Modifier.weight(1f))
                                    }
                                }
                            }
                        }
                    }
                }

                // Mint-Green Privacy Shield Banner matching screenshot e4461737
                item {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = palette.emeraldBg,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Shield,
                                contentDescription = null,
                                tint = palette.emeraldText,
                                modifier = Modifier.size(24.dp)
                            )
                            Text(
                                text = if (isEnglish) {
                                    "Browse normally — when you reach a video, the download button lights up. No ads, no tracking, and your login stays strictly on your device."
                                } else {
                                    "تصفّح كالمعتاد، وحين تجد فيديو يظهر زر التحميل. لا إعلانات، ولا تتبع، وتسجيل دخولك يبقى على جهازك"
                                },
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                                lineHeight = 20.sp,
                                color = palette.emeraldText
                            )
                        }
                    }
                }
            }
        } else {
            // Active WebView with Ad/Tracker blocking, Cookie capture & Live Media Sniffer
            if (loadProgress in 1..99 && !pageLoadTimedOut) {
                LinearProgressIndicator(
                    progress = { loadProgress / 100f },
                    color = palette.heroBlue,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                )
            }

            Box(modifier = Modifier.fillMaxSize()) {
                var domMediaDetected by remember(activePageUrl) { mutableStateOf(false) }
                var liveWebViewUrl by remember(activePageUrl) { mutableStateOf(activePageUrl.orEmpty()) }

                val effectivePageUrl = liveWebViewUrl.ifBlank { activePageUrl.orEmpty() }
                val isKnownVideoOrPostPage = remember(effectivePageUrl) {
                    isDirectExtractableSocialOrVideoPage(effectivePageUrl)
                }

                fun injectSameWindowAndPopupGuardJs(wv: WebView?) {
                    wv?.evaluateJavascript(
                        """
                        (function() {
                            try {
                                document.querySelectorAll('a[target="_blank"]').forEach(function(a) {
                                    a.setAttribute('target', '_self');
                                });
                                if (!window.__rafidSameWindowPatched) {
                                    window.__rafidSameWindowPatched = true;
                                    window.open = function(url) {
                                        if (url && typeof url === 'string') {
                                            window.location.assign(url);
                                        }
                                        return window;
                                    };
                                    document.addEventListener('click', function(e) {
                                        var el = e.target;
                                        while (el && el.tagName !== 'A') { el = el.parentElement; }
                                        if (el && el.getAttribute('target') === '_blank') {
                                            el.setAttribute('target', '_self');
                                        }
                                    }, true);
                                }
                            } catch (err) {}
                        })();
                        """.trimIndent(),
                        null
                    )
                }

                fun inspectDomForVideoElements(wv: WebView?) {
                    injectSameWindowAndPopupGuardJs(wv)
                    wv?.evaluateJavascript(
                        "(function(){ try { var v = document.querySelectorAll('video, audio, iframe[src*=\"youtube.com\"], iframe[src*=\"player.vimeo.com\"]'); return v ? v.length : 0; } catch(e){ return 0; } })();"
                    ) { result ->
                        val count = result?.trim()?.trim('"')?.toIntOrNull() ?: 0
                        domMediaDetected = count > 0
                    }
                }

                AndroidView(
                    factory = { ctx ->
                        WebView(ctx).apply {
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            settings.databaseEnabled = true
                            settings.mediaPlaybackRequiresUserGesture = false
                            settings.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                            settings.cacheMode = if (isIncognito) WebSettings.LOAD_NO_CACHE else WebSettings.LOAD_DEFAULT
                            settings.setSupportMultipleWindows(false)
                            settings.javaScriptCanOpenWindowsAutomatically = false

                            // أي ملف بيتداس عليه في المتصفح (PDF أو صورة أو أي ملف) بيتنزّل
                            // ويتحفظ في مجلد رسالة، بدل ما الضغطة تروح على الأرض.
                            setDownloadListener { url, userAgent, contentDisposition, mimetype, _ ->
                                if (url.isNullOrBlank()) return@setDownloadListener
                                // صفحات الفيديو بتاعة يوتيوب/تيك توك/إنستجرام مش ملفات:
                                // لو دخلت على مدير التحميل هتتحفظ صفحة HTML اسمها watch.
                                val isMediaPage = AdAndTrackerShield.isYouTubeWatchUrl(url) ||
                                    url.contains("tiktok.com", ignoreCase = true) ||
                                    url.contains("instagram.com", ignoreCase = true) ||
                                    url.contains("facebook.com", ignoreCase = true)
                                if (isMediaPage) {
                                    routeYouTubeWatchToDownloader(url)
                                    return@setDownloadListener
                                }
                                run {
                                    val appCtx = ctx.applicationContext
                                    android.widget.Toast.makeText(
                                        appCtx,
                                        "جارٍ تنزيل الملف إلى مجلد رسالة…",
                                        android.widget.Toast.LENGTH_SHORT
                                    ).show()
                                    Thread {
                                        var tmp: java.io.File? = null
                                        try {
                                            val conn = java.net.URL(url).openConnection() as java.net.HttpURLConnection
                                            conn.connectTimeout = 20000
                                            conn.readTimeout = 45000
                                            conn.instanceFollowRedirects = true
                                            if (!userAgent.isNullOrBlank()) {
                                                conn.setRequestProperty("User-Agent", userAgent)
                                            }
                                            conn.connect()
                                            val guessed = android.webkit.URLUtil.guessFileName(
                                                url, contentDisposition, mimetype
                                            )
                                            val ext = guessed.substringAfterLast('.', "bin")
                                            val base = guessed.substringBeforeLast('.', guessed)
                                            val mime = if (mimetype.isNullOrBlank()) {
                                                "application/octet-stream"
                                            } else {
                                                mimetype
                                            }
                                            tmp = java.io.File.createTempFile("rafid_dl_", "." + ext, appCtx.cacheDir)
                                            conn.inputStream.use { input ->
                                                tmp.outputStream().use { out -> input.copyTo(out) }
                                            }
                                            val category = when {
                                                mime.startsWith("image/") -> RafidMediaCategory.IMAGE
                                                mime.startsWith("audio/") -> RafidMediaCategory.AUDIO
                                                mime.startsWith("video/") -> RafidMediaCategory.VIDEO
                                                else -> RafidMediaCategory.DOCUMENT
                                            }
                                            val saved = RafidMediaStoreSaver.saveFileToRafidDownloads(
                                                context = appCtx,
                                                sourceFile = tmp,
                                                title = base,
                                                extension = ext,
                                                mimeType = mime,
                                                category = category,
                                                saveToStudyFolder = false
                                            )
                                            android.os.Handler(android.os.Looper.getMainLooper()).post {
                                                android.widget.Toast.makeText(
                                                    appCtx,
                                                    "تم الحفظ في " + saved.displayPath,
                                                    android.widget.Toast.LENGTH_LONG
                                                ).show()
                                            }
                                        } catch (t: Throwable) {
                                            android.util.Log.e("RafidBrowser", "browser download failed", t)
                                            android.os.Handler(android.os.Looper.getMainLooper()).post {
                                                android.widget.Toast.makeText(
                                                    appCtx,
                                                    "تعذّر تنزيل الملف",
                                                    android.widget.Toast.LENGTH_LONG
                                                ).show()
                                            }
                                        } finally {
                                            try {
                                                tmp?.delete()
                                            } catch (_: Throwable) {
                                            }
                                        }
                                    }.start()
                                }
                            }

                            webChromeClient = object : WebChromeClient() {
                                override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                    loadProgress = newProgress
                                    if (newProgress >= 85) {
                                        isPageLoading = false
                                        pageLoadTimedOut = false
                                    }
                                    if (newProgress >= 65) {
                                        inspectDomForVideoElements(view)
                                    }
                                }

                                override fun onReceivedTitle(view: WebView?, title: String?) {
                                    val latestUrl = view?.url
                                    if (!latestUrl.isNullOrBlank()) {
                                        if (AdAndTrackerShield.isYouTubeWatchUrl(latestUrl)) {
                                            view.stopLoading()
                                            if (view.canGoBack()) view.goBack() else currentOnPageChanged(null, null)
                                            routeYouTubeWatchToDownloader(latestUrl)
                                            return
                                        }
                                        liveWebViewUrl = latestUrl
                                        urlBarText = latestUrl
                                    }
                                    currentOnPageChanged(latestUrl, title)
                                    inspectDomForVideoElements(view)
                                }
                            }

                            webViewClient = object : WebViewClient() {
                                override fun shouldOverrideUrlLoading(
                                    view: WebView?,
                                    request: WebResourceRequest?
                                ): Boolean {
                                    val reqUrl = request?.url?.toString() ?: return false
                                    if (!reqUrl.startsWith("http://", ignoreCase = true) &&
                                        !reqUrl.startsWith("https://", ignoreCase = true)
                                    ) {
                                        return true
                                    }

                                    // Requirement 3: Route YouTube watch / youtu.be links directly to the downloader
                                    if (AdAndTrackerShield.isYouTubeWatchUrl(reqUrl)) {
                                        view?.post {
                                            routeYouTubeWatchToDownloader(reqUrl)
                                        }
                                        return true
                                    }

                                    // Requirement 2: Block ad domains and cross-site popups/redirects
                                    val originSite = userOpenedSiteUrl ?: activePageUrl
                                    if (!AdAndTrackerShield.isAllowedSameSiteNavigation(reqUrl, originSite)) {
                                        currentOnRecordBlocked(BlockCategory.AD)
                                        return true
                                    }

                                    // If user clicked a search result from Google/Bing/DuckDuckGo, adopt the new destination host
                                    val originHost = originSite?.let(AdAndTrackerShield::normalizeDomain).orEmpty()
                                    if (originHost.contains("google.") || originHost.contains("bing.com") || originHost.contains("duckduckgo.com")) {
                                        userOpenedSiteUrl = reqUrl
                                    }

                                    // Requirement 1: Load allowed links (including former target=_blank) in the same WebView
                                    return false
                                }

                                override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                                    if (!url.isNullOrBlank()) {
                                        if (AdAndTrackerShield.isYouTubeWatchUrl(url)) {
                                            view?.stopLoading()
                                            if (view?.canGoBack() == true) {
                                                view.goBack()
                                            } else {
                                                currentOnPageChanged(null, null)
                                            }
                                            routeYouTubeWatchToDownloader(url)
                                            return
                                        }
                                        currentLoadingUrl = url
                                        isPageLoading = true
                                        pageLoadTimedOut = false
                                        liveWebViewUrl = url
                                        urlBarText = url
                                    }
                                    injectSameWindowAndPopupGuardJs(view)
                                    currentOnPageChanged(url, view?.title)
                                }

                                override fun doUpdateVisitedHistory(view: WebView?, url: String?, isReload: Boolean) {
                                    super.doUpdateVisitedHistory(view, url, isReload)
                                    if (!url.isNullOrBlank()) {
                                        if (AdAndTrackerShield.isYouTubeWatchUrl(url)) {
                                            view?.evaluateJavascript(
                                                "try{document.querySelectorAll('video,audio').forEach(function(m){m.pause();m.src='';});}catch(e){}",
                                                null
                                            )
                                            if (view?.canGoBack() == true) {
                                                view.goBack()
                                            } else {
                                                currentOnPageChanged(null, null)
                                            }
                                            routeYouTubeWatchToDownloader(url)
                                            return
                                        }
                                        liveWebViewUrl = url
                                        urlBarText = url
                                        currentOnPageChanged(url, view?.title)
                                        inspectDomForVideoElements(view)
                                    }
                                }

                                override fun onPageFinished(view: WebView?, url: String?) {
                                    super.onPageFinished(view, url)
                                    isPageLoading = false
                                    if (!url.isNullOrBlank()) {
                                        liveWebViewUrl = url
                                        urlBarText = url
                                        currentOnPageChanged(url, view?.title)
                                    }
                                    inspectDomForVideoElements(view)
                                }

                                override fun onReceivedError(
                                    view: WebView?,
                                    request: WebResourceRequest?,
                                    error: WebResourceError?
                                ) {
                                    super.onReceivedError(view, request, error)
                                    if (request?.isForMainFrame == true) {
                                        val errCode = error?.errorCode ?: 0
                                        if (errCode == ERROR_TIMEOUT || errCode == ERROR_CONNECT || errCode == ERROR_HOST_LOOKUP) {
                                            isPageLoading = false
                                            pageLoadTimedOut = true
                                        }
                                    }
                                }

                                override fun shouldInterceptRequest(
                                    view: WebView?,
                                    request: WebResourceRequest?
                                ): WebResourceResponse? {
                                    val reqUrl = request?.url?.toString() ?: return null
                                    val blockCat = AdAndTrackerShield.classifyBlockedRequest(
                                        requestUrl = reqUrl,
                                        pageHost = activePageUrl,
                                        config = currentConfig,
                                        excludedDomains = currentExcludedDomains
                                    )
                                    if (blockCat != null) {
                                        currentOnRecordBlocked(blockCat)
                                        return WebResourceResponse(
                                            "text/plain",
                                            "utf-8",
                                            ByteArrayInputStream(ByteArray(0))
                                        )
                                    }

                                    if (AdAndTrackerShield.isSniffableMediaUrl(reqUrl)) {
                                        val cookies = runCatching {
                                            CookieManager.getInstance().getCookie(reqUrl)
                                                ?: CookieManager.getInstance().getCookie(activePageUrl)
                                        }.getOrNull()
                                        AdAndTrackerShield.inferMediaCandidate(
                                            url = reqUrl,
                                            pageTitle = null,
                                            cookiesHeader = cookies
                                        )?.let { candidate ->
                                            currentOnMediaSniffed(candidate)
                                        }
                                    }
                                    return super.shouldInterceptRequest(view, request)
                                }
                            }

                            webViewRef = this
                            // Defer initial loadUrl past the initial layout frame to prevent UI freeze on opening
                            val initialTarget = activePageUrl
                            if (!initialTarget.isNullOrBlank() && !AdAndTrackerShield.isYouTubeWatchUrl(initialTarget)) {
                                post {
                                    loadUrl(initialTarget)
                                }
                            }
                        }
                    },
                    update = { wv ->
                        val currentWvUrl = wv.url
                        if (currentWvUrl != activePageUrl &&
                            activePageUrl.startsWith("http") &&
                            activePageUrl != liveWebViewUrl &&
                            !AdAndTrackerShield.isYouTubeWatchUrl(activePageUrl)
                        ) {
                            wv.post {
                                wv.loadUrl(activePageUrl)
                            }
                        }
                    },
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(bottom = 86.dp)
                )

                // Requirement 4: If page takes more than 20 seconds to load, show error screen with "إعادة المحاولة" button
                if (pageLoadTimedOut) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(bottom = 86.dp)
                            .background(palette.background)
                            .testTag("browser_timeout_error_screen"),
                        contentAlignment = Alignment.Center
                    ) {
                        Surface(
                            shape = RoundedCornerShape(24.dp),
                            color = palette.surface,
                            border = BorderStroke(1.dp, palette.borderSubtle),
                            shadowElevation = 2.dp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 24.dp)
                        ) {
                            Column(
                                modifier = Modifier.padding(24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                Surface(
                                    shape = CircleShape,
                                    color = palette.surfaceVariant,
                                    modifier = Modifier.size(56.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Filled.ErrorOutline,
                                            contentDescription = null,
                                            tint = palette.heroBlue,
                                            modifier = Modifier.size(28.dp)
                                        )
                                    }
                                }
                                Text(
                                    text = if (isEnglish) "Page took too long to load" else "استغرق تحميل الصفحة وقتًا طويلًا",
                                    fontFamily = AlexandriaFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 17.sp,
                                    color = palette.textPrimary,
                                    textAlign = TextAlign.Center
                                )
                                Text(
                                    text = if (isEnglish) {
                                        "The page did not respond within 20 seconds. Please check your connection and try again."
                                    } else {
                                        "لم تكتمل استجابة الصفحة خلال 20 ثانية. تأكد من اتصالك بالإنترنت أو أعد المحاولة."
                                    },
                                    fontFamily = AlexandriaFontFamily,
                                    fontSize = 13.5.sp,
                                    color = palette.textSecondary,
                                    textAlign = TextAlign.Center
                                )
                                Button(
                                    onClick = {
                                        pageLoadTimedOut = false
                                        isPageLoading = true
                                        loadProgress = 5
                                        retryLoadToken++
                                        val reloadTarget = liveWebViewUrl.ifBlank { activePageUrl.orEmpty() }
                                        webViewRef?.post {
                                            if (reloadTarget.isNotBlank()) {
                                                webViewRef?.loadUrl(reloadTarget)
                                            } else {
                                                webViewRef?.reload()
                                            }
                                        }
                                    },
                                    shape = RoundedCornerShape(16.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = palette.heroBlue),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp)
                                        .testTag("browser_timeout_retry_btn")
                                ) {
                                    Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = if (isEnglish) "Retry" else "إعادة المحاولة",
                                        fontFamily = AlexandriaFontFamily,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 14.5.sp
                                    )
                                }
                            }
                        }
                    }
                }

                DisposableEffect(Unit) {
                    onDispose {
                        runCatching {
                            if (isIncognito) {
                                webViewRef?.clearHistory()
                                webViewRef?.clearCache(true)
                            }
                            webViewRef?.destroy()
                        }
                    }
                }

                // Snaptube-style Floating Download Button whenever a video/post page, DOM video, or sniffed media stream is detected
                val showFloatingDownloadButton = isKnownVideoOrPostPage || domMediaDetected || sniffedMedia.isNotEmpty()
                if (showFloatingDownloadButton) {
                    Surface(
                        onClick = {
                            val targetPair = resolveBestBrowserExtractionTarget(
                                pageUrl = effectivePageUrl,
                                sniffedMedia = sniffedMedia
                            )
                            if (targetPair != null) {
                                onRequestExtractCurrentOrSniffed(targetPair.first, targetPair.second)
                            }
                        },
                        shape = RoundedCornerShape(28.dp),
                        color = if (isKnownVideoOrPostPage) Color(0xFFE53935) else palette.emeraldTint,
                        shadowElevation = 10.dp,
                        border = BorderStroke(1.5.dp, Color.White.copy(alpha = 0.85f)),
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 104.dp, start = 18.dp, end = 18.dp)
                            .testTag("browser_sniffed_download_pill")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = Color.White.copy(alpha = 0.22f),
                                modifier = Modifier.size(30.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        Icons.Filled.Download,
                                        contentDescription = null,
                                        tint = Color.White,
                                        modifier = Modifier.size(19.dp)
                                    )
                                }
                            }
                            Column {
                                Text(
                                    text = if (isEnglish) {
                                        if (isKnownVideoOrPostPage) "Download Video / Audio • All Qualities"
                                        else "Media Ready (${maxOf(1, sniffedMedia.size)}) — Download Now"
                                    } else {
                                        if (isKnownVideoOrPostPage) "تحميل الفيديو أو الصوت • جميع الجودات والمدبلج"
                                        else "تم التقاط وسائط (${maxOf(1, sniffedMedia.size)}) — تحميل واختيار الجودة"
                                    },
                                    color = Color.White,
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 13.5.sp
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddBookmarkDialog) {
        var newTitle by remember { mutableStateOf("") }
        var newUrl by remember { mutableStateOf("https://") }
        AlertDialog(
            onDismissRequest = { showAddBookmarkDialog = false },
            containerColor = palette.surface,
            title = {
                Text(
                    text = if (isEnglish) "Add Study Platform" else "إضافة موقع أو منصة دراسة",
                    fontFamily = AlexandriaFontFamily,
                    fontWeight = FontWeight.Bold,
                    color = palette.textPrimary
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = newTitle,
                        onValueChange = { newTitle = it },
                        textStyle = TextStyle(fontFamily = AlexandriaFontFamily, fontSize = 14.sp),
                        label = { Text(if (isEnglish) "Platform Name" else "اسم المنصة", fontFamily = AlexandriaFontFamily) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = newUrl,
                        onValueChange = { newUrl = it },
                        textStyle = TextStyle(fontFamily = AlexandriaFontFamily, fontSize = 14.sp),
                        label = { Text(if (isEnglish) "Website URL" else "الرابط", fontFamily = AlexandriaFontFamily) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onAddCustomBookmark(newTitle, newUrl)
                        showAddBookmarkDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = palette.heroBlue)
                ) {
                    Text(if (isEnglish) "Add" else "إضافة", fontFamily = AlexandriaFontFamily)
                }
            },
            dismissButton = {
                TextButton(onClick = { showAddBookmarkDialog = false }) {
                    Text(if (isEnglish) "Cancel" else "إلغاء", fontFamily = AlexandriaFontFamily)
                }
            }
        )
    }
}

@Composable
private fun PlatformGridTile(
    bookmark: RafidBookmarkEntity,
    isEnglish: Boolean,
    onClick: () -> Unit,
    onLongDelete: (() -> Unit)?,
    modifier: Modifier = Modifier
) {
    val palette = LocalRafidPalette.current
    val label = if (isEnglish) bookmark.titleEn else bookmark.titleAr
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Surface(
            onClick = onClick,
            shape = CircleShape,
            color = palette.surface,
            shadowElevation = 1.dp,
            border = BorderStroke(1.dp, palette.borderSubtle),
            modifier = Modifier.size(64.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                PlatformEmblemBadge(
                    platformKey = bookmark.platformKey,
                    title = label
                )
            }
        }
        Text(
            text = label,
            fontFamily = AlexandriaFontFamily,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = palette.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun PlatformEmblemBadge(
    platformKey: String,
    title: String
) {
    val palette = LocalRafidPalette.current
    if (platformKey.uppercase() == "ADD") {
        Surface(
            shape = CircleShape,
            color = palette.surfaceVariant,
            modifier = Modifier.size(38.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Filled.Add,
                    contentDescription = null,
                    tint = palette.textPrimary,
                    modifier = Modifier.size(22.dp)
                )
            }
        }
    } else {
        val initial = title.trim().firstOrNull()?.uppercaseChar()?.toString()
        Surface(
            shape = CircleShape,
            color = palette.surfaceVariant,
            modifier = Modifier.size(38.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                if (!initial.isNullOrBlank()) {
                    Text(
                        text = initial,
                        fontFamily = AlexandriaFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp,
                        color = palette.heroBlue
                    )
                } else {
                    Icon(
                        imageVector = Icons.Filled.Public,
                        contentDescription = null,
                        tint = palette.heroBlue,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}

internal fun isDirectExtractableSocialOrVideoPage(rawUrl: String?): Boolean {
    if (rawUrl.isNullOrBlank() || !rawUrl.startsWith("http", ignoreCase = true)) return false
    val lower = rawUrl.lowercase()
    return when {
        (lower.contains("youtube.com/") || lower.contains("youtu.be/")) &&
            (lower.contains("/watch") || lower.contains("v=") || lower.contains("/shorts/") ||
                lower.contains("/playlist") || lower.contains("list=") || lower.contains("youtu.be/")) -> true
        lower.contains("tiktok.com/") && (lower.contains("/video/") || lower.contains("vm.tiktok.com") || lower.contains("vt.tiktok.com") || lower.contains("/@")) -> true
        (lower.contains("facebook.com/") || lower.contains("fb.watch/") || lower.contains("fb.com/")) &&
            (lower.contains("/watch") || lower.contains("/reel") || lower.contains("/videos") || lower.contains("/share") || lower.contains("fb.watch")) -> true
        lower.contains("instagram.com/") &&
            (lower.contains("/reel/") || lower.contains("/reels/") || lower.contains("/p/") || lower.contains("/tv/")) -> true
        (lower.contains("pinterest.") || lower.contains("pin.it/")) &&
            (lower.contains("/pin/") || lower.contains("pin.it/")) -> true
        (lower.contains("x.com/") || lower.contains("twitter.com/")) && lower.contains("/status/") -> true
        else -> false
    }
}

internal fun resolveBestBrowserExtractionTarget(
    pageUrl: String?,
    sniffedMedia: List<SniffedMediaCandidate>
): Pair<String, String?>? {
    val cleanPage = pageUrl?.trim().orEmpty()
    val pageCookies = if (cleanPage.startsWith("http", ignoreCase = true)) {
        runCatching { CookieManager.getInstance().getCookie(cleanPage) }.getOrNull()
    } else null

    // For YouTube, TikTok, Facebook, Instagram, Pinterest, X/Twitter, always extract the page/watch URL
    // rather than a raw googlevideo/CDN range slice so all resolutions and dubbed tracks are presented.
    if (isDirectExtractableSocialOrVideoPage(cleanPage) ||
        cleanPage.contains("youtube.com", ignoreCase = true) ||
        cleanPage.contains("youtu.be", ignoreCase = true)
    ) {
        return cleanPage to (pageCookies ?: sniffedMedia.firstOrNull()?.cookiesHeader)
    }

    val nonGoogleVideoSniffed = sniffedMedia.firstOrNull {
        !it.url.contains("googlevideo.com", ignoreCase = true)
    }
    if (nonGoogleVideoSniffed != null) {
        return nonGoogleVideoSniffed.url to (nonGoogleVideoSniffed.cookiesHeader ?: pageCookies)
    }

    if (cleanPage.startsWith("http", ignoreCase = true)) {
        return cleanPage to pageCookies
    }
    return sniffedMedia.firstOrNull()?.let { it.url to it.cookiesHeader }
}

