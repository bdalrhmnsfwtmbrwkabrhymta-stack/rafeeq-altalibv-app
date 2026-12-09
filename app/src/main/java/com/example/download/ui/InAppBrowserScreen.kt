package com.example.download.ui

import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.DownloadListener
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.ui.theme.AlexandriaFontFamily
import com.example.ui.theme.BackgroundLight
import com.example.ui.theme.EmeraldContainer
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.RafiqDarkBackground
import com.example.ui.theme.RafiqDarkSurface
import com.example.ui.theme.SurfaceBorder
import com.example.ui.theme.SurfaceWhite
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import androidx.compose.foundation.isSystemInDarkTheme

/**
 * متصفح داخلي حقيقي داخل التطبيق:
 * - شريط أدوات كامل: إغلاق، حقل عنوان قابل للكتابة، تحديث/إيقاف، رجوع وتقدّم.
 * - الصفحة تملأ الشاشة بالكامل تحت الشريط.
 * - أي تحميل يبدأ من الصفحة يُمرَّر إلى محرّك التحميل الحالي في التطبيق
 *   ([onDownloadRequested]) بدلاً من متصفح النظام، فلا يتغيّر سلوك تنزيل الفيديو.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun InAppBrowserScreen(
    initialUrl: String,
    onNavigateBack: () -> Unit,
    onDownloadRequested: (String) -> Unit
) {
    val context = LocalContext.current
    val keyboard = LocalSoftwareKeyboardController.current
    val isDark = isSystemInDarkTheme()
    val screenBg = if (isDark) RafiqDarkBackground else BackgroundLight
    val barBg = if (isDark) RafiqDarkSurface else SurfaceWhite
    val fieldBg = if (isDark) RafiqDarkSurface else EmeraldContainer.copy(alpha = 0.35f)
    val lineColor = if (isDark) RafiqDarkSurface else SurfaceBorder
    val titleColor = if (isDark) SurfaceWhite else TextPrimary
    val mutedColor = if (isDark) TextMuted else TextMuted

    var webView by remember { mutableStateOf<WebView?>(null) }
    var addressText by remember { mutableStateOf(initialUrl) }
    var currentUrl by remember { mutableStateOf(initialUrl) }
    var isLoading by remember { mutableStateOf(true) }
    var canGoBack by remember { mutableStateOf(false) }
    var canGoForward by remember { mutableStateOf(false) }
    var pageTitle by remember { mutableStateOf("") }

    fun loadAddress(raw: String) {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return
        val normalized = when {
            trimmed.startsWith("http://") || trimmed.startsWith("https://") -> trimmed
            trimmed.contains(' ') -> "https://www.google.com/search?q=" + Uri.encode(trimmed)
            trimmed.contains('.') -> "https://$trimmed"
            else -> "https://www.google.com/search?q=" + Uri.encode(trimmed)
        }
        keyboard?.hide()
        webView?.loadUrl(normalized)
    }

    BackHandler {
        if (webView?.canGoBack() == true) {
            webView?.goBack()
        } else {
            onNavigateBack()
        }
    }

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        Scaffold(
            containerColor = screenBg,
            contentWindowInsets = WindowInsets.safeDrawing
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                // ==== شريط العنوان ====
                Surface(
                    color = barBg,
                    tonalElevation = 0.dp,
                    shadowElevation = 2.dp
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 4.dp, end = 8.dp, top = 6.dp, bottom = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(
                                onClick = onNavigateBack,
                                modifier = Modifier.testTag("inapp_browser_close")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = "إغلاق المتصفح",
                                    tint = mutedColor
                                )
                            }

                            Surface(
                                shape = RoundedCornerShape(22.dp),
                                color = fieldBg,
                                border = BorderStroke(1.dp, lineColor),
                                modifier = Modifier.weight(1f)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Lock,
                                        contentDescription = null,
                                        tint = mutedColor,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    BasicAddressField(
                                        value = addressText,
                                        onValueChange = { addressText = it },
                                        onGo = { loadAddress(addressText) },
                                        textColor = titleColor
                                    )
                                }
                            }

                            IconButton(
                                onClick = {
                                    if (isLoading) {
                                        webView?.stopLoading()
                                    } else {
                                        webView?.reload()
                                    }
                                },
                                modifier = Modifier.testTag("inapp_browser_reload")
                            ) {
                                Icon(
                                    imageVector = if (isLoading) Icons.Default.Close else Icons.Default.Refresh,
                                    contentDescription = if (isLoading) "إيقاف" else "تحديث",
                                    tint = EmeraldPrimary
                                )
                            }
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 6.dp, vertical = 0.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(
                                onClick = { webView?.goBack() },
                                enabled = canGoBack,
                                modifier = Modifier.testTag("inapp_browser_back")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                    contentDescription = "رجوع",
                                    tint = if (canGoBack) EmeraldPrimary
                                    else mutedColor.copy(alpha = 0.35f)
                                )
                            }
                            IconButton(
                                onClick = { webView?.goForward() },
                                enabled = canGoForward,
                                modifier = Modifier.testTag("inapp_browser_forward")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                                    contentDescription = "تقدّم",
                                    tint = if (canGoForward) EmeraldPrimary
                                    else mutedColor.copy(alpha = 0.35f)
                                )
                            }
                            IconButton(
                                onClick = { webView?.loadUrl("https://www.google.com") },
                                modifier = Modifier.testTag("inapp_browser_home")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Home,
                                    contentDescription = "الصفحة الرئيسية",
                                    tint = mutedColor
                                )
                            }

                            Text(
                                text = pageTitle.ifBlank { currentUrl },
                                fontFamily = AlexandriaFontFamily,
                                fontSize = 11.5.sp,
                                color = mutedColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(horizontal = 6.dp)
                            )

                            TextButton(
                                onClick = {
                                    runCatching {
                                        context.startActivity(
                                            Intent(Intent.ACTION_VIEW, Uri.parse(currentUrl))
                                        )
                                    }
                                }
                            ) {
                                Text(
                                    text = "خارجياً",
                                    fontFamily = AlexandriaFontFamily,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = EmeraldPrimary
                                )
                            }
                        }

                        if (isLoading) {
                            LinearProgressIndicator(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(2.dp),
                                color = EmeraldPrimary,
                                trackColor = lineColor
                            )
                        } else {
                            HorizontalDivider(color = lineColor)
                        }
                    }
                }

                // ==== الصفحة ====
                AndroidView(
                    modifier = Modifier
                        .fillMaxSize()
                        .weight(1f),
                    factory = { ctx ->
                        FrameLayout(ctx).apply {
                            layoutParams = ViewGroup.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT
                            )
                            val view = WebView(ctx).apply {
                                layoutParams = FrameLayout.LayoutParams(
                                    FrameLayout.LayoutParams.MATCH_PARENT,
                                    FrameLayout.LayoutParams.MATCH_PARENT
                                )
                                settings.apply {
                                    javaScriptEnabled = true
                                    domStorageEnabled = true
                                    databaseEnabled = true
                                    loadsImagesAutomatically = true
                                    useWideViewPort = true
                                    loadWithOverviewMode = true
                                    builtInZoomControls = true
                                    displayZoomControls = false
                                    setSupportZoom(true)
                                    mediaPlaybackRequiresUserGesture = true
                                    mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                                    cacheMode = WebSettings.LOAD_DEFAULT
                                }
                                CookieManager.getInstance().setAcceptCookie(true)
                                CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)

                                webViewClient = object : WebViewClient() {
                                    override fun onPageStarted(
                                        view: WebView?,
                                        url: String?,
                                        favicon: Bitmap?
                                    ) {
                                        isLoading = true
                                        url?.let {
                                            currentUrl = it
                                            addressText = it
                                        }
                                    }

                                    override fun onPageFinished(view: WebView?, url: String?) {
                                        isLoading = false
                                        canGoBack = view?.canGoBack() == true
                                        canGoForward = view?.canGoForward() == true
                                        pageTitle = view?.title.orEmpty()
                                        url?.let {
                                            currentUrl = it
                                            addressText = it
                                        }
                                    }

                                    override fun doUpdateVisitedHistory(
                                        view: WebView?,
                                        url: String?,
                                        isReload: Boolean
                                    ) {
                                        canGoBack = view?.canGoBack() == true
                                        canGoForward = view?.canGoForward() == true
                                        url?.let { currentUrl = it }
                                    }

                                    override fun shouldOverrideUrlLoading(
                                        view: WebView?,
                                        request: WebResourceRequest?
                                    ): Boolean {
                                        val url = request?.url?.toString() ?: return false
                                        return when {
                                            url.startsWith("http://") || url.startsWith("https://") -> false
                                            url.startsWith("intent:") -> {
                                                runCatching {
                                                    context.startActivity(
                                                        Intent.parseUri(url, Intent.URI_INTENT_SCHEME)
                                                    )
                                                }
                                                true
                                            }
                                            else -> {
                                                runCatching {
                                                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                                                }
                                                true
                                            }
                                        }
                                    }
                                }

                                webChromeClient = object : WebChromeClient() {
                                    override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                        if (newProgress >= 100) isLoading = false
                                    }

                                    override fun onReceivedTitle(view: WebView?, title: String?) {
                                        pageTitle = title.orEmpty()
                                    }
                                }

                                setDownloadListener(
                                    DownloadListener { url, _, _, _, _ ->
                                        if (url.isNotBlank()) {
                                            Toast.makeText(
                                                context,
                                                "جارٍ تحضير التحميل داخل التطبيق…",
                                                Toast.LENGTH_SHORT
                                            ).show()
                                            onDownloadRequested(url)
                                        }
                                    }
                                )
                            }
                            addView(view)
                            webView = view
                            view.loadUrl(initialUrl)
                        }
                    },
                    update = { container ->
                        val view = (container.getChildAt(0) as? WebView)
                        if (view != null && view.url.isNullOrBlank()) {
                            view.loadUrl(initialUrl)
                        }
                    }
                )
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            runCatching {
                webView?.apply {
                    stopLoading()
                    loadUrl("about:blank")
                    destroy()
                }
            }
            webView = null
        }
    }
}

@Composable
private fun BasicAddressField(
    value: String,
    onValueChange: (String) -> Unit,
    onGo: () -> Unit,
    textColor: Color
) {
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        singleLine = true,
        textStyle = TextStyle(
            fontFamily = AlexandriaFontFamily,
            fontSize = 13.5.sp,
            color = textColor
        ),
        keyboardOptions = KeyboardOptions(
            keyboardType = KeyboardType.Uri,
            imeAction = ImeAction.Go
        ),
        keyboardActions = KeyboardActions(onGo = { onGo() }),
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp)
            .testTag("inapp_browser_address_field")
    )
}
