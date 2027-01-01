package com.example

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import kotlinx.coroutines.launch
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.isSystemInDarkTheme
import com.example.ui.screens.home.ChallengesTab
import com.example.ui.screens.home.HomeTab
import com.example.ui.screens.home.HomeTabDestination
import com.example.ui.screens.home.RecentStudyScreen
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.preferences.UserSettings
import com.example.domain.prayer.PrayerForegroundService
import com.example.pdfstudio.PdfStudioHubScreen
import com.example.ui.MainViewModel
import com.example.ui.screens.*
import com.example.ui.theme.RafiqTheme

import androidx.fragment.app.FragmentActivity
import com.example.domain.security.EmulatorDetector
import com.example.ui.security.AppLockScreen

import com.example.ui.AuthAccountFlowState
import com.example.ui.screens.auth.AuthCheckingLoadingScreen
import com.example.ui.screens.auth.AuthGateMode
import com.example.ui.screens.auth.EmailVerificationPromptScreen
import com.example.ui.screens.auth.GoogleAuthGateScreen
import com.example.ui.screens.onboarding.RafeeqSetupFlowScreen
import com.example.ui.dialogs.UniversalNotificationPermissionDialog
import android.Manifest
import android.app.AlarmManager
import android.content.pm.PackageManager
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

enum class NavItem(val route: String, val titleArabic: String, val titleEnglish: String, val icon: ImageVector) {
    HOME("home", "الرئيسية", "Home", Icons.Default.GridView),
    QURAN("quran", "المصحف", "Quran", Icons.Default.MenuBook),
    SCHEDULE("schedule", "جدول", "Schedule", Icons.Default.CalendarMonth),
    POMODORO("pomodoro", "مؤقت", "Timer", Icons.Default.Timer),
    DOCUMENTS("documents", "PDF", "PDF", Icons.Default.PictureAsPdf),
    SETTINGS("settings", "الإعدادات", "Settings", Icons.Default.Settings)
}

class MainActivity : FragmentActivity() {
    companion object {
        const val EXTRA_OPEN_DIRECT_SCREEN = "EXTRA_OPEN_DIRECT_SCREEN"
        const val DIRECT_SCREEN_QIBLA = "QIBLA_SCREEN"
    }

    private var pendingIntent by mutableStateOf<Intent?>(null)
    private var pendingDirectRoute by mutableStateOf<String?>(null)
    private var pendingPushBatchId by mutableStateOf<String?>(null)
    private var pendingPushMessageId by mutableStateOf<String?>(null)

    private var hasRequestedStartupNotificationPermission = false
    private var hasStartedPrayerServiceThisSession = false
    private var activityStartupError by mutableStateOf<com.example.ui.components.StartupCrashReport?>(null)

    private val requestPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { isGranted: Boolean ->
        if (!isGranted) return@registerForActivityResult
        try {
            if (!hasStartedPrayerServiceThisSession && lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
                hasStartedPrayerServiceThisSession = true
                PrayerForegroundService.start(this@MainActivity)
            }
        } catch (t: Throwable) {
            android.util.Log.w("MainActivity", "PrayerForegroundService after permission skipped: ${t.message}")
        }
    }

    @OptIn(ExperimentalComposeUiApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        // شاشة الإقلاع ليها ثيم غامق (عشان ما يبانش فلاش أبيض)، وبعد ما بتخلص بنرجع ثيم التطبيق.
        try {
            setTheme(R.style.Theme_RafiqAlTalib)
            // نافذة النشاط تفضل بنفس لون حرف صورة الإقلاع لحد أول فريم من Compose،
            // فما يبانش أي فريم أبيض بين شاشة النظام والصورة.
            window?.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(0xFF0D0D14.toInt()))
        } catch (t: Throwable) {
            android.util.Log.w("MainActivity", "setTheme skipped: ${t.message}")
        }
        super.onCreate(savedInstanceState)
        try {
            com.example.domain.firebase.configureAppCheck(this, intent)
        } catch (t: Throwable) {
            android.util.Log.e("MainActivity", "configureAppCheck skipped safely", t)
        }
        try {
            pendingIntent = intent
            pendingDirectRoute = resolveDirectRouteFromIntent(intent)
            resolvePushBatchTargetFromIntent(intent)?.let { (bId, mId) ->
                pendingPushBatchId = bId
                pendingPushMessageId = mId
            }
            volumeControlStream = android.media.AudioManager.STREAM_MUSIC
        } catch (t: Throwable) {
            android.util.Log.e("MainActivity", "Intent parsing failed during startup", t)
            activityStartupError = com.example.ui.components.StartupCrashStore.buildReport("ActivityIntentInit", t)
        }
        try {
            enableEdgeToEdge()
        } catch (t: Throwable) {
            android.util.Log.w("MainActivity", "enableEdgeToEdge skipped: ${t.message}")
        }

        // Mount Compose UI immediately so first frame renders without blocking or crashing on background services
        setContent {
            val mainViewModel: MainViewModel = viewModel()
            val userSettings by mainViewModel.userSettings.collectAsState()

            LaunchedEffect(userSettings.appLanguage) {
                try {
                    com.example.domain.localization.AppLanguageManager.applyLocale(this@MainActivity, userSettings.appLanguage)
                } catch (t: Throwable) {
                    android.util.Log.w("MainActivity", "applyLocale skipped: ${t.message}")
                }
            }

            LaunchedEffect(pendingIntent) {
                pendingIntent?.let { intentToProcess ->
                    val directRoute = resolveDirectRouteFromIntent(intentToProcess)
                    if (!directRoute.isNullOrBlank()) {
                        pendingDirectRoute = directRoute
                    }
                    resolvePushBatchTargetFromIntent(intentToProcess)?.let { (bId, mId) ->
                        pendingPushBatchId = bId
                        pendingPushMessageId = mId
                    }
                    try {
                        handleIncomingPdfIntent(this@MainActivity, intentToProcess, mainViewModel)
                    } catch (t: Throwable) {
                        android.util.Log.w("MainActivity", "handleIncomingPdfIntent failed: ${t.message}")
                    }
                    pendingIntent = null
                }
            }

            LaunchedEffect(userSettings.isOnboardingCompleted) {
                if (userSettings.isOnboardingCompleted) {
                    try {
                        kotlinx.coroutines.delay(2500L)
                        mainViewModel.attemptSilentGoogleSignIn(this@MainActivity)
                    } catch (t: Throwable) {
                        android.util.Log.w("MainActivity", "attemptSilentGoogleSignIn skipped: ${t.message}")
                    }
                }
            }

            val isDarkTheme = userSettings.isDarkMode ?: isSystemInDarkTheme()
            val layoutDirection = if (com.example.domain.localization.AppLanguageManager.isRtlLanguage(userSettings.appLanguage)) LayoutDirection.Rtl else LayoutDirection.Ltr

            RafiqTheme(userSettings = userSettings, darkTheme = isDarkTheme) {
                CompositionLocalProvider(LocalLayoutDirection provides layoutDirection) {
                    // testTag بيوصل لشجرة uiautomator باسم resource-id، وده اللي
                    // بيخلّي الهارنس (tools/qa_batches.py) يدوس على الزرار
                    // نفسه بدل ما يخمّن مركز نص عنوانه.
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .semantics { testTagsAsResourceId = true }
                    ) {
                        val activeStartupError = activityStartupError
                        if (activeStartupError != null) {
                            com.example.ui.components.StartupErrorFallbackScreen(
                                report = activeStartupError,
                                onRetry = { activityStartupError = null },
                                onResetToHome = {
                                    pendingDirectRoute = "home"
                                    activityStartupError = null
                                }
                            )
                        } else {
                            MainAppContent(
                                mainViewModel = mainViewModel,
                                userSettings = userSettings,
                                directRouteRequest = pendingDirectRoute,
                                onDirectRouteConsumed = { pendingDirectRoute = null },
                                pushBatchId = pendingPushBatchId,
                                pushMessageId = pendingPushMessageId,
                                onPushBatchConsumed = {
                                    pendingPushBatchId = null
                                    pendingPushMessageId = null
                                }
                            )
                        }
                    }
                }
            }
        }

        // Run non-UI startup tasks safely after UI mount and once Lifecycle reaches STARTED/RESUMED
        lifecycleScope.launch {
            try {
                withContext(Dispatchers.Default) {
                    try {
                        com.example.data.notification.AzanNotificationHelper(applicationContext).createAllNotificationChannels()
                    } catch (t: Throwable) {
                        android.util.Log.e("MainActivity", "Failed creating notification channels", t)
                    }

                    try {
                        if (EmulatorDetector.isEmulator()) {
                            android.util.Log.w("MainActivitySecurity", "Running on emulator environment")
                        }
                    } catch (_: Throwable) {}

                    try {
                        com.example.data.preferences.UserPreferencesRepository(applicationContext)
                            .migrateLegacyPrayerDefaultsIfNeeded()
                    } catch (t: Throwable) {
                        android.util.Log.w("MainActivity", "migrateLegacyPrayerDefaultsIfNeeded skipped", t)
                    }

                    try {
                        com.example.domain.prayer.PrayerAlarmScheduler.rescheduleAllSuspending(applicationContext)
                    } catch (t: Throwable) {
                        android.util.Log.e("MainActivity", "PrayerAlarmScheduler.rescheduleAllSuspending failed", t)
                    }

                    try {
                        com.example.data.audio.AzkarRecitationEngine.warmUpAssetsAsync(applicationContext)
                    } catch (t: Throwable) {
                        android.util.Log.w("MainActivity", "AzkarRecitationEngine.warmUpAssetsAsync skipped", t)
                    }

                    com.example.domain.whatsapp.RetiredDailyReport.cancel(applicationContext)

                    try {
                        com.example.domain.notification.NotificationReliabilityManager.scheduleWatchdog(applicationContext)
                    } catch (t: Throwable) {
                        android.util.Log.e("MainActivity", "NotificationReliabilityManager.scheduleWatchdog failed", t)
                    }

                    try {
                        com.example.domain.pomodoro.PomodoroService.restorePersistedSessionIfNeeded(applicationContext)
                    } catch (t: Throwable) {
                        android.util.Log.w("MainActivity", "PomodoroService.restorePersistedSessionIfNeeded skipped: ${t.message}")
                    }
                }

                lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                    // Wait until SplashScreen transition settles so system permission dialogs or FGS startup
                    // never collide with the post-splash frame on Android 13–16.
                    kotlinx.coroutines.delay(2200L)

                    val needsNotificationPrompt = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                        ContextCompat.checkSelfPermission(
                            this@MainActivity,
                            Manifest.permission.POST_NOTIFICATIONS
                        ) != PackageManager.PERMISSION_GRANTED

                    if (needsNotificationPrompt) {
                        if (!hasRequestedStartupNotificationPermission) {
                            hasRequestedStartupNotificationPermission = true
                            try {
                                requestPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            } catch (t: Throwable) {
                                android.util.Log.w("MainActivity", "Notification permission request skipped: ${t.message}")
                            }
                        }
                    } else if (!hasStartedPrayerServiceThisSession) {
                        hasStartedPrayerServiceThisSession = true
                        try {
                            PrayerForegroundService.start(this@MainActivity)
                        } catch (t: Throwable) {
                            android.util.Log.w("MainActivity", "PrayerForegroundService.start deferred: ${t.message}")
                        }
                    }
                    // Stay suspended until Activity leaves RESUMED
                    kotlinx.coroutines.awaitCancellation()
                }
            } catch (t: Throwable) {
                if (t is kotlinx.coroutines.CancellationException) throw t
                android.util.Log.e("MainActivity", "Non-fatal startup background setup error", t)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.hasExtra("FIREBASE_APPCHECK_DEBUG_TOKEN")) {
            com.example.domain.firebase.configureAppCheck(this, intent)
        }
        pendingIntent = intent
        resolveDirectRouteFromIntent(intent)?.let { directRoute ->
            pendingDirectRoute = directRoute
        }
        resolvePushBatchTargetFromIntent(intent)?.let { (bId, mId) ->
            pendingPushBatchId = bId
            pendingPushMessageId = mId
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN) {
            when (event.keyCode) {
                KeyEvent.KEYCODE_VOLUME_DOWN,
                KeyEvent.KEYCODE_VOLUME_UP,
                KeyEvent.KEYCODE_POWER,
                KeyEvent.KEYCODE_VOLUME_MUTE -> {
                    if (com.example.domain.prayer.AdhanPlaybackService.isPlayingAdhan) {
                        com.example.domain.prayer.AdhanPlaybackService.stop(this)
                        com.example.data.audio.AppAudioManager.stopAllNonAdhanAudio(this)
                        android.widget.Toast.makeText(this, "تم كتم وصمت صوت الأذان 🔇", android.widget.Toast.LENGTH_SHORT).show()
                        return true
                    }
                    if (com.example.domain.prayer.AzkarAudioService.isPlayingAzkar) {
                        com.example.domain.prayer.AzkarAudioService.stop(this)
                        com.example.data.audio.AppAudioManager.stopAllNonAdhanAudio(this)
                        android.widget.Toast.makeText(this, "تم كتم وصمت صوت الأذكار 🔇", android.widget.Toast.LENGTH_SHORT).show()
                        return true
                    }
                }
            }
        }
        return super.dispatchKeyEvent(event)
    }
}

private fun handleIncomingPdfIntent(context: Context, intent: Intent?, viewModel: MainViewModel) {
    if (intent == null) return
    val action = intent.action
    var uri: Uri? = null

    if (Intent.ACTION_VIEW == action) {
        uri = intent.data
    } else if (Intent.ACTION_SEND == action) {
        uri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(Intent.EXTRA_STREAM)
        }
    } else if (Intent.ACTION_SEND_MULTIPLE == action) {
        val uriList = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM)
        }
        uri = uriList?.firstOrNull()
    }

    if (uri != null) {
        // الملف جاي من تطبيق تاني (content://): بناخد صلاحية قراءة دائمة لو
        // الـprovider بيسمح، عشان العارض يفضل قادر يقرا الملف بعد ما العملية تتقفل.
        if (uri.scheme == "content") {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
        }
        val fileName = getPdfFileName(context, uri) ?: "مستند_مستلم.pdf"
        viewModel.openPdfDocument(uri = uri.toString(), title = fileName)
    }
}

private fun getPdfFileName(context: Context, uri: Uri): String? {
    if (uri.scheme == "content") {
        try {
            context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                    if (nameIdx >= 0) {
                        return cursor.getString(nameIdx)
                    }
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }
    return uri.lastPathSegment?.substringAfterLast('/')
}

/** أقصى عدد مرات بنعرض فيه طلب الأذونات قبل ما نسيبه لشاشة الإعدادات. */
private const val MAX_PERMISSION_ASKS = 3

@Composable
fun PermissionOptimizationDialog() {
    val context = LocalContext.current
    val prefs = remember(context) {
        context.getSharedPreferences("permission_optimization_dialog_prefs", Context.MODE_PRIVATE)
    }
    var hasSeenOrSkipped by rememberSaveable {
        mutableStateOf(prefs.getBoolean("smart_notification_dialog_seen_or_skipped", false))
    }
    // كام مرة عرضنا الطلب من غير ما المستخدم يرد. بنعدّ عند العرض بس،
    // ومبنقفلش الطلب قبل ما يرد (كان بيتحرق وهو بيتعرض).
    var asksShown by rememberSaveable {
        mutableStateOf(prefs.getInt("permission_dialog_asks_shown", 0))
    }
    var showUniversalNotificationDialog by rememberSaveable { mutableStateOf(false) }

    fun markSeenOrSkipped() {
        hasSeenOrSkipped = true
        showUniversalNotificationDialog = false
        prefs.edit().putBoolean("smart_notification_dialog_seen_or_skipped", true).apply()
    }

    LaunchedEffect(hasSeenOrSkipped) {
        if (hasSeenOrSkipped) return@LaunchedEffect
        try {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) {
                markSeenOrSkipped()
                return@LaunchedEffect
            }
            val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
            val isIgnoringBattery = pm?.isIgnoringBatteryOptimizations(context.packageName) ?: true
            val isNotificationsGranted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
            } else true
            val isExactAlarmsGranted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                (context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager)?.canScheduleExactAlarms() ?: true
            } else true
            // الطلب بيتعرض لحد ٣ مرات أو لحد ما المستخدم يرد — والرد هو اللي بيقفل الطلب،
            // مش مجرد إنه ظهر على الشاشة. بعد ٣ مرات بنسكت ونسيبه لشاشة الإعدادات.
            val needsAttention = !isIgnoringBattery || !isNotificationsGranted || !isExactAlarmsGranted
            if (!needsAttention) {
                markSeenOrSkipped()
            } else if (asksShown < MAX_PERMISSION_ASKS) {
                prefs.edit().putInt("permission_dialog_asks_shown", asksShown + 1).apply()
                asksShown += 1
                showUniversalNotificationDialog = true
            } else {
                markSeenOrSkipped()
            }
        } catch (t: Throwable) {
            android.util.Log.w("PermissionOptDialog", "Permission check skipped safely: ${t.message}")
        }
    }

    if (showUniversalNotificationDialog) {
        UniversalNotificationPermissionDialog(
            onDismiss = { markSeenOrSkipped() },
            onPermissionGranted = { markSeenOrSkipped() }
        )
    }
}

private fun resolvePushBatchTargetFromIntent(intent: Intent?): Pair<String, String?>? {
    if (intent == null) return null
    val batchId = intent.getStringExtra(com.example.notifications.MutaalimPush.EXTRA_PUSH_BATCH_ID)
        ?.takeIf { it.isNotBlank() }
        ?: intent.getStringExtra("batchId")?.takeIf { it.isNotBlank() }
        ?: intent.getStringExtra("cohortId")?.takeIf { it.isNotBlank() }
        ?: return null
    val messageId = intent.getStringExtra(com.example.notifications.MutaalimPush.EXTRA_PUSH_MESSAGE_ID)
        ?.takeIf { it.isNotBlank() }
        ?: intent.getStringExtra("messageId")?.takeIf { it.isNotBlank() }
    return batchId to messageId
}

private fun resolveDirectRouteFromIntent(intent: Intent?): String? {
    if (intent == null) return null
    val directFlag = intent.getStringExtra(MainActivity.EXTRA_OPEN_DIRECT_SCREEN)
    if (directFlag == MainActivity.DIRECT_SCREEN_QIBLA) return "qibla"
    val explicit = intent.getStringExtra("NAVIGATE_TO")?.takeIf { it.isNotBlank() }
    if (explicit != null) return explicit
    if (resolvePushBatchTargetFromIntent(intent) != null) return "dofaati"
    return null
}

@Composable
fun MainAppContent(
    mainViewModel: MainViewModel,
    userSettings: UserSettings,
    directRouteRequest: String? = null,
    onDirectRouteConsumed: () -> Unit = {},
    pushBatchId: String? = null,
    pushMessageId: String? = null,
    onPushBatchConsumed: () -> Unit = {}
) {
    var showSplash by rememberSaveable { mutableStateOf(directRouteRequest == null && pushBatchId == null) }
    var showLoginGateway by rememberSaveable { mutableStateOf(false) }
    var currentRoute by rememberSaveable { mutableStateOf(directRouteRequest ?: if (pushBatchId != null) "dofaati" else "home") }
    var subRouteOrigin by rememberSaveable { mutableStateOf("home") }
    var calculatorOriginRoute by rememberSaveable { mutableStateOf("home") }
    var isMushafFullScreen by rememberSaveable { mutableStateOf(false) }
    // خطاف للاختبار الآلي بس (debug): تمرير رسالة فهيم جاهزة عبر الـintent
    val appContext = androidx.compose.ui.platform.LocalContext.current
    // جولة أول تشغيل: بتظهر مرة واحدة بعد ما الإعداد يخلص، وبتتخطى بضغطة.
    var showTour by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(userSettings.isOnboardingCompleted) {
        if (userSettings.isOnboardingCompleted) {
            val seen = appContext.getSharedPreferences("mutaalim_flags", android.content.Context.MODE_PRIVATE)
                .getBoolean("app_tour_seen", false)
            showTour = !seen
        }
    }
    // عدّاد استخدام حقيقي بيغذّي ويدجت «أدواتي اليومية».
    LaunchedEffect(currentRoute) {
        // سطر تشخيصي للاختبار الآلي بس (debug): بيقول الهارنس هو فين بعد ما يدوس «رجوع».
        if (com.example.BuildConfig.DEBUG) {
            android.util.Log.d("NAV", "route=$currentRoute")
        }
        com.example.widget.WidgetData.routeToToolId(currentRoute)?.let { toolId ->
            com.example.widget.WidgetData.recordToolUsage(appContext, toolId)
        }
    }

    LaunchedEffect(Unit) {
        if (com.example.BuildConfig.DEBUG) {
            val intent = (appContext as? android.app.Activity)?.intent
            val encoded = intent?.getStringExtra("FAHIM_PROMPT_B64")
            val prompt = if (!encoded.isNullOrBlank()) {
                runCatching {
                    String(android.util.Base64.decode(encoded, android.util.Base64.URL_SAFE or android.util.Base64.NO_WRAP), Charsets.UTF_8)
                }.getOrNull()
            } else {
                intent?.getStringExtra("FAHIM_PROMPT")
            }
            if (!prompt.isNullOrBlank()) {
                android.util.Log.i("GamesQuestions", "fahim prompt injected: $prompt")
                mainViewModel.sendFahimMessage(prompt)
            }
        }
    }

    // طلب فهيم بيفتح مسار الوحدة على طول من غير مركز الألعاب
    val fahimGameLaunch by mainViewModel.pendingFahimGameLaunch.collectAsState()
    LaunchedEffect(fahimGameLaunch) {
        if (fahimGameLaunch != null) {
            currentRoute = "educational_games_hub"
        }
    }
    var isDofaatiFullScreen by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(directRouteRequest) {
        if (!directRouteRequest.isNullOrBlank()) {
            showSplash = false
            currentRoute = directRouteRequest
            onDirectRouteConsumed()
        }
    }

    LaunchedEffect(pushBatchId, pushMessageId) {
        if (!pushBatchId.isNullOrBlank()) {
            showSplash = false
            currentRoute = "dofaati"
        }
    }

    LaunchedEffect(currentRoute) {
        if (currentRoute != "quran" && currentRoute != "quran_audio") {
            isMushafFullScreen = false
        }
        if (currentRoute != "dofaati") {
            isDofaatiFullScreen = false
        }
    }

    val incomingPdfUri by mainViewModel.currentOpenPdfUri.collectAsState()
    val incomingPdfTitle by mainViewModel.currentOpenPdfTitle.collectAsState()
    val autoSessionStatus by mainViewModel.autoSessionRestoreStatus.collectAsState()

    LaunchedEffect(autoSessionStatus) {
        if (autoSessionStatus != null) {
            kotlinx.coroutines.delay(4500)
            mainViewModel.clearAutoSessionRestoreStatus()
        }
    }

    LaunchedEffect(incomingPdfUri) {
        if (!incomingPdfUri.isNullOrBlank()) {
            showSplash = false
            currentRoute = "pdf_studio"
        }
    }

    // بناء الدخان (CI): بيدخل وضع الضيف ويكمّل الإعداد من غير حساب حقيقي،
    // عشان نسخة الـrelease تتجرّب زي المستخدم بالظبط من غير ما نحتاج بيانات دخول.
    LaunchedEffect(Unit) {
        if (com.example.BuildConfig.SCREENSHOT_MODE && !com.example.BuildConfig.STORE_BUILD) {
            runCatching {
                if (mainViewModel.authAccountFlowState.value !is AuthAccountFlowState.DebugGuestMode) {
                    mainViewModel.enterDebugGuestMode()
                }
                if (!userSettings.isOnboardingCompleted) mainViewModel.completeOnboarding()
            }.onFailure { t ->
                android.util.Log.w("MainAppContent", "ci smoke guest bootstrap failed: ${t.message}")
            }
        }
    }

    val isEnglish = userSettings.appLanguage == "en"
    val isAppUnlocked by mainViewModel.isAppUnlocked.collectAsState()
    val firebaseUser by mainViewModel.firebaseUser.collectAsState()
    val authFlowState by mainViewModel.authAccountFlowState.collectAsState()
    val isSecurityLocked = (userSettings.isBiometricEnabled || (userSettings.isPinLockEnabled && userSettings.pinCode.isNotBlank())) && !isAppUnlocked

    // تسجيل توكن التنبيهات بعد الدخول (FCM)
    LaunchedEffect(firebaseUser?.uid) {
        if (firebaseUser != null) {
            runCatching { com.example.notifications.MutaalimPush.registerCurrentDevice(appContext) }
        }
    }

    val isProfileCompleted = userSettings.isOnboardingCompleted
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val coroutineScope = rememberCoroutineScope()

    val rootContext = LocalContext.current
    val recentStudyProfile = firebaseUser?.uid ?: "guest"
    LaunchedEffect(currentRoute, recentStudyProfile) {
        RecentStudyScreen.record(rootContext, recentStudyProfile, currentRoute)
    }

    var navigationErrorReport by remember { mutableStateOf<com.example.ui.components.StartupCrashReport?>(null) }
    var previousCrashReport by remember {
        mutableStateOf(
            runCatching { com.example.ui.components.StartupCrashStore.getLastCrash(rootContext) }.getOrNull()
        )
    }

    if (previousCrashReport != null) {
        com.example.ui.components.PreviousCrashReportDialog(
            report = previousCrashReport!!,
            onDismiss = {
                com.example.ui.components.StartupCrashStore.clearLastCrash(rootContext)
                previousCrashReport = null
            }
        )
    }

    val safeSetRoute: (String) -> Unit = { target ->
        try {
            currentRoute = target.ifBlank { "home" }
        } catch (t: Throwable) {
            android.util.Log.e("MainAppContent", "Navigation transition error to $target", t)
            navigationErrorReport = com.example.ui.components.StartupCrashStore.buildReport("Navigation($target)", t)
        }
    }

    LaunchedEffect(showSplash, firebaseUser?.uid, authFlowState, userSettings.isOnboardingCompleted) {
        val debugGuest = ((com.example.BuildConfig.DEBUG || com.example.BuildConfig.SCREENSHOT_MODE) && !com.example.BuildConfig.STORE_BUILD) &&
            authFlowState is AuthAccountFlowState.DebugGuestMode
        val decision = when {
            showSplash -> "Splash"
            !debugGuest && (firebaseUser == null || authFlowState is AuthAccountFlowState.Unauthenticated) -> "GoogleAuthGate"
            !debugGuest && authFlowState is AuthAccountFlowState.Checking -> "AuthChecking"
            !debugGuest && authFlowState is AuthAccountFlowState.CompleteGoogleProfile -> "CompleteGoogleProfile"
            !debugGuest && authFlowState is AuthAccountFlowState.EmailVerificationPrompt -> "EmailVerificationPrompt"
            !debugGuest && !userSettings.isOnboardingCompleted -> "Onboarding"
            else -> "MainApp"
        }
        android.util.Log.d(
            "AuthGate",
            "gate decision=$decision uid=${firebaseUser?.uid} flowState=${authFlowState::class.simpleName} onboarding=${userSettings.isOnboardingCompleted}"
        )
    }

    if (navigationErrorReport != null) {
        com.example.ui.components.StartupErrorFallbackScreen(
            report = navigationErrorReport!!,
            onRetry = { navigationErrorReport = null },
            onResetToHome = {
                currentRoute = "home"
                showSplash = false
                navigationErrorReport = null
            }
        )
    } else if (showSplash) {
        SplashScreen(
            onSplashFinished = {
                try {
                    showSplash = false
                } catch (t: Throwable) {
                    android.util.Log.e("MainAppContent", "Splash transition error", t)
                    navigationErrorReport = com.example.ui.components.StartupCrashStore.buildReport("SplashTransition", t)
                }
            }
        )
    } else if (userSettings.isAppLockedByAdmin) {
        AdminLockdownScreen(
            lockMessage = userSettings.adminLockMessage,
            onAdminUnlock = { enteredPin ->
                if (mainViewModel.verifyAdminPin(enteredPin)) {
                    mainViewModel.setAppLockedByAdmin(false)
                    true
                } else {
                    false
                }
            }
        )
    } else if (isSecurityLocked) {
        AppLockScreen(
            viewModel = mainViewModel,
            userSettings = userSettings,
            onUnlocked = {
                mainViewModel.unlockApp()
            }
        )
    } else if (currentRoute == "admin_portal") {
        com.example.ui.screens.admin.AdminPortalHostScreen(
            onExitPortal = { currentRoute = "home" }
        )
    } else if (currentRoute == "challenge_rooms") {
        com.example.ui.screens.rooms.ChallengeRoomsHost(
            myUid = firebaseUser?.uid.orEmpty(),
            userName = userSettings.userName,
            onExit = { currentRoute = "home" }
        )
    } else if (currentRoute == "challenge_rooms_debug" &&
        ((com.example.BuildConfig.DEBUG || com.example.BuildConfig.SCREENSHOT_MODE) && !com.example.BuildConfig.STORE_BUILD)
    ) {
        // مسار تشخيصي: القعدة بحالة محلية من غير سيرفر. بيتفعّل في build نوعه
        // debug، أو في بناء اللقطات اللي بيتبني بـ`-Pscreenshots=true` (job
        // اللقطات بس). بناء المتجر/الـAPK/الـqa مابيبعتوش الفلاج.
        com.example.ui.screens.rooms.ChallengeRoomsHost(
            myUid = firebaseUser?.uid.orEmpty(),
            userName = userSettings.userName,
            onExit = { currentRoute = "home" },
            startInDebugRoom = true
        )
    } else if (currentRoute == "video_player_debug" &&
        ((com.example.BuildConfig.DEBUG || com.example.BuildConfig.SCREENSHOT_MODE) && !com.example.BuildConfig.STORE_BUILD)
    ) {
        // مسار تشخيصي لمشغل الفيديو الموحّد: بيفتح اللي في VIDEO_SOURCE. بيتفعّل
        // في build نوعه debug أو في بناء اللقطات بس — زي مسار القعدة المحلية.
        val debugActivity = androidx.compose.ui.platform.LocalContext.current as? android.app.Activity
        val rawSource = debugActivity?.intent?.getStringExtra("VIDEO_SOURCE").orEmpty()
        // "sample" = فيديو صغير مدمج في الـassets: اللقطة بتشتغل من غير نت.
        val debugSource = if (rawSource == "sample") "asset:///video_sample.mp4" else rawSource
        com.example.ui.components.StudyVideoPlayerOverlay(
            source = debugSource,
            title = "فيديو تجريبي",
            onClose = { currentRoute = "home" }
        )
    } else if (currentRoute == "study_runner_debug" &&
        ((com.example.BuildConfig.DEBUG || com.example.BuildConfig.SCREENSHOT_MODE) && !com.example.BuildConfig.STORE_BUILD)
    ) {
        // مسار تشخيصي للعبة «ركض المتفوقين»: مرحلة ١ بأسئلة البنك الأوفلاين
        // اللي جوه التطبيق، من غير تسجيل دخول ولا سيرفر — عشان اللقطة والمقارنة.
        com.app.games.GamesHubNavigation(
            onNavigateBackToApp = { currentRoute = "home" },
            debugAutoStart = true
        )
    } else if (!(((com.example.BuildConfig.DEBUG || com.example.BuildConfig.SCREENSHOT_MODE) && !com.example.BuildConfig.STORE_BUILD) && authFlowState is AuthAccountFlowState.DebugGuestMode) &&
        (firebaseUser == null || authFlowState is AuthAccountFlowState.Unauthenticated)
    ) {
        GoogleAuthGateScreen(
            viewModel = mainViewModel,
            onOpenLoginMethods = { currentRoute = "login_methods" }
        )
    } else if (!(((com.example.BuildConfig.DEBUG || com.example.BuildConfig.SCREENSHOT_MODE) && !com.example.BuildConfig.STORE_BUILD) && authFlowState is AuthAccountFlowState.DebugGuestMode) &&
        authFlowState is AuthAccountFlowState.Checking
    ) {
        AuthCheckingLoadingScreen()
    } else if (!(((com.example.BuildConfig.DEBUG || com.example.BuildConfig.SCREENSHOT_MODE) && !com.example.BuildConfig.STORE_BUILD) && authFlowState is AuthAccountFlowState.DebugGuestMode) &&
        authFlowState is AuthAccountFlowState.CompleteGoogleProfile
    ) {
        val completionState = authFlowState as AuthAccountFlowState.CompleteGoogleProfile
        com.example.ui.screens.auth.GoogleProfileCompletionScreen(
            viewModel = mainViewModel,
            profile = completionState.profile
        )
    } else if (!(((com.example.BuildConfig.DEBUG || com.example.BuildConfig.SCREENSHOT_MODE) && !com.example.BuildConfig.STORE_BUILD) && authFlowState is AuthAccountFlowState.DebugGuestMode) &&
        authFlowState is AuthAccountFlowState.EmailVerificationPrompt
    ) {
        val promptState = authFlowState as AuthAccountFlowState.EmailVerificationPrompt
        EmailVerificationPromptScreen(
            viewModel = mainViewModel,
            profile = promptState.profile,
            verificationEmailSent = promptState.verificationEmailSent
        )
    } else if (!(((com.example.BuildConfig.DEBUG || com.example.BuildConfig.SCREENSHOT_MODE) && !com.example.BuildConfig.STORE_BUILD) && authFlowState is AuthAccountFlowState.DebugGuestMode) &&
        !userSettings.isOnboardingCompleted
    ) {
        key(firebaseUser?.uid ?: "onboarding") {
            RafeeqSetupFlowScreen(
                viewModel = mainViewModel,
                userSettings = userSettings,
                onFinishSetup = {
                    try {
                        mainViewModel.completeOnboarding()
                    } catch (t: Throwable) {
                        android.util.Log.e("MainAppContent", "Onboarding completion error", t)
                        navigationErrorReport = com.example.ui.components.StartupCrashStore.buildReport("OnboardingFinish", t)
                    }
                }
            )
        }
    } else {
        val isDebugGuest = ((com.example.BuildConfig.DEBUG || com.example.BuildConfig.SCREENSHOT_MODE) && !com.example.BuildConfig.STORE_BUILD) && authFlowState is AuthAccountFlowState.DebugGuestMode
        key(if (isDebugGuest) "debug_guest" else (firebaseUser?.uid ?: "authenticated")) {
        val localCtx = LocalContext.current
        // وضع المشي الآلي: بيتفعّل بـ adb am start --ez walk_mode true.
        // الغرض إن شيت تحديد الموقع وشيت الأذونات ميقفوش قدام أداة المشي،
        // ومفيش أي أثر ليه على المستخدم العادي لأنه مش بيتبعت في التشغيل العادي.
        val walkMode = remember {
            runCatching {
                (localCtx as? android.app.Activity)?.intent?.getBooleanExtra("walk_mode", false) ?: false
            }.getOrDefault(false)
        }
        val shouldShowLocationSheetFromStore by remember(localCtx, walkMode) {
            if (walkMode || runCatching { com.example.ui.dialogs.hasSavedCityLocation(localCtx) }.getOrDefault(false)) {
                kotlinx.coroutines.flow.flowOf(false)
            } else {
                com.example.ui.dialogs.observeShouldShowLocationSheet(localCtx)
            }
        }.collectAsState(initial = null)
        var locationSheetClosedInSession by remember { mutableStateOf(false) }
        val showFirstLaunchLocationSheet =
            !walkMode && !locationSheetClosedInSession && (shouldShowLocationSheetFromStore == true)
        LaunchedEffect(shouldShowLocationSheetFromStore, locationSheetClosedInSession) {
            if (shouldShowLocationSheetFromStore == false || locationSheetClosedInSession) {
                runCatching {
                    com.example.domain.prayer.LocationPrayerManager.syncSavedLocationSilently(
                        localCtx,
                        com.example.data.preferences.UserPreferencesRepository(localCtx)
                    )
                }.onFailure { t ->
                    android.util.Log.w("MainAppContent", "syncSavedLocationSilently skipped safely: ${t.message}")
                }
            }
        }
        if (showFirstLaunchLocationSheet) {
            com.example.ui.dialogs.FirstLaunchLocationSheet(
                currentCalculationMethod = userSettings.calculationMethod,
                onLocationConfigured = {
                    locationSheetClosedInSession = true
                },
                onDismiss = {
                    locationSheetClosedInSession = true
                }
            )
        } else if (!walkMode && (shouldShowLocationSheetFromStore == false || locationSheetClosedInSession)) {
            PermissionOptimizationDialog()
        }
        // Safe hardware/gesture back handler: return to home before exiting
        BackHandler(enabled = currentRoute != "home") {
            safeSetRoute("home")
        }

        CompositionLocalProvider(LocalLayoutDirection provides (if (isEnglish) LayoutDirection.Ltr else LayoutDirection.Rtl)) {
            ModalNavigationDrawer(
                drawerState = drawerState,
                drawerContent = {
                    com.example.ui.components.AppDrawerContent(
                        userSettings = userSettings,
                        currentRoute = currentRoute,
                        onNavigate = { route -> safeSetRoute(route) },
                        onCloseDrawer = {
                            coroutineScope.launch { drawerState.close() }
                        },
                        onSignOut = {
                            coroutineScope.launch {
                                runCatching { drawerState.close() }
                                mainViewModel.signOutFirebaseSuspend(rootContext)
                                safeSetRoute("login")
                            }
                        }
                    )
                }
            ) {
                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxSize()
                        // الـroute الحالي كـresource-id: الهارنس يقراه من uiautomator
                        // على أي بناء — بما فيهم نسخة التسليم نفسها (مش debug).
                        .testTag("nav_route_$currentRoute")
                ) {
                    val isLandscape = maxWidth > maxHeight && maxWidth >= 480.dp
                    val isStudyToolsRoute = currentRoute == "study_tools" || currentRoute.startsWith("study_") && currentRoute != "study_schedule_ai"
                    val isFullScreenPdfRoute = currentRoute == "pdf_studio" || currentRoute == "documents" || currentRoute == "calculator" || currentRoute == "educational_games_hub" || currentRoute == "shantaty" || currentRoute == "book_trainer" || isStudyToolsRoute || (isMushafFullScreen && (currentRoute == "quran" || currentRoute == "quran_audio")) || (isDofaatiFullScreen && currentRoute == "dofaati")
                    val isImeOpen = WindowInsets.ime.getBottom(androidx.compose.ui.platform.LocalDensity.current) > 0
                    // جوه قسم «مهام» مفيش شريط تنقل سفلي زي مرجع المستخدم — الرجوع من سهم الهيدر
                    val isMahamiSection = currentRoute == "tasks"
                    val showMainNav = currentRoute in com.example.ui.navigation.AppRouteRegistry.mainNavRoutes && !isFullScreenPdfRoute && !isMahamiSection
                    val showBottomBar = showMainNav && !isLandscape && !((currentRoute == "afkar_mutallim" || currentRoute == "exam_simulator" || currentRoute == "exam") && isImeOpen)
                    Scaffold(
                        containerColor = MaterialTheme.colorScheme.background,
                        contentWindowInsets = if (isFullScreenPdfRoute) WindowInsets(0) else if (isLandscape) WindowInsets.safeDrawing else ScaffoldDefaults.contentWindowInsets,
                        bottomBar = {
                            if (showBottomBar) {
                                com.example.ui.components.RafiqBottomBar(
                                    currentRoute = currentRoute,
                                    onTabSelected = { tab ->
                                        safeSetRoute(com.example.ui.navigation.AppRouteRegistry.targetRouteForTab(tab))
                                    }
                                )
                            }
                        }
                    ) { paddingValues ->
                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .then(
                                    if (isFullScreenPdfRoute) {
                                        Modifier
                                    } else {
                                        Modifier
                                            .padding(paddingValues)
                                            .consumeWindowInsets(paddingValues)
                                    }
                                )
                        ) {
                            if (showMainNav && isLandscape) {
                                com.example.ui.components.RafiqNavigationRail(
                                    currentRoute = currentRoute,
                                    onTabSelected = { tab ->
                                        safeSetRoute(com.example.ui.navigation.AppRouteRegistry.targetRouteForTab(tab))
                                    }
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                            ) {
                                AnimatedContent(
                            targetState = currentRoute,
                            transitionSpec = {
                                // «حركة أقل»: انتقال الشاشات بيبقى فوري بدل الأنيميشن.
                                val transitionMillis = if (userSettings.reduceMotion) 0 else 340
                                (slideInHorizontally(
                                    initialOffsetX = { -it / 3 },
                                    animationSpec = androidx.compose.animation.core.tween(transitionMillis, easing = androidx.compose.animation.core.FastOutSlowInEasing)
                                ) + fadeIn(animationSpec = androidx.compose.animation.core.tween(transitionMillis)) + scaleIn(initialScale = 0.96f, animationSpec = androidx.compose.animation.core.tween(transitionMillis))) togetherWith
                                (slideOutHorizontally(
                                    targetOffsetX = { it / 3 },
                                    animationSpec = androidx.compose.animation.core.tween(transitionMillis, easing = androidx.compose.animation.core.FastOutSlowInEasing)
                                ) + fadeOut(animationSpec = androidx.compose.animation.core.tween(transitionMillis)) + scaleOut(targetScale = 0.96f, animationSpec = androidx.compose.animation.core.tween(transitionMillis)))
                            },
                            label = "screenTransition"
                        ) { targetRoute ->
                            when (com.example.ui.navigation.AppRouteRegistry.resolveDestination(targetRoute)) {
                                com.example.ui.navigation.AppDestination.HOME -> if (showTour) {
                                    com.example.ui.screens.onboarding.AppTourScreen(
                                        onFinish = {
                                            appContext.getSharedPreferences("mutaalim_flags", android.content.Context.MODE_PRIVATE)
                                                .edit().putBoolean("app_tour_seen", true).apply()
                                            showTour = false
                                        }
                                    )
                                } else {
                                    HomeScreen(
                                        viewModel = mainViewModel,
                                        onNavigate = { next ->
                                            if (next == "calculator") calculatorOriginRoute = "home"
                                            currentRoute = next
                                        },
                                        onOpenDrawer = { coroutineScope.launch { drawerState.open() } }
                                    )
                                }
                                com.example.ui.navigation.AppDestination.LIBRARY -> LibraryScreen(
                                    viewModel = mainViewModel,
                                    onNavigate = { currentRoute = it },
                                    onOpenDrawer = { coroutineScope.launch { drawerState.open() } }
                                )
                                com.example.ui.navigation.AppDestination.LECTURES_SECTION -> com.hawas.study.dofaati.ui.screens.LecturesSectionScreen(
                                    onBack = { currentRoute = "home" }
                                )
                                com.example.ui.navigation.AppDestination.SHANTATY -> com.example.shantaty.ShantatyScreen(
                                    onNavigateBack = { currentRoute = "home" },
                                    onNavigateToRoute = { currentRoute = it }
                                )
                                com.example.ui.navigation.AppDestination.BOOK_TRAINER -> com.example.booktrainer.BookTrainerScreen(
                                    onNavigateBack = { currentRoute = "home" },
                                    onNavigateToShantaty = { currentRoute = "shantaty" }
                                )
                                com.example.ui.navigation.AppDestination.GAMES -> GamesScreen(
                                    viewModel = mainViewModel,
                                    onNavigate = { currentRoute = it },
                                    onOpenDrawer = { coroutineScope.launch { drawerState.open() } }
                                )
                                com.example.ui.navigation.AppDestination.EDUCATIONAL_GAMES_HUB -> com.app.games.GamesHubNavigation(
                                    onNavigateBackToApp = { currentRoute = "home" },
                                    // كارت كل لعبة في «كل الألعاب» بيفتح لعبته من هنا.
                                    onOpenChess = { currentRoute = "chess" },
                                    onOpenBrainGames = { currentRoute = "brain_games" },
                                    onOpenClassicGames = { currentRoute = "games" },
                                    autoLaunch = fahimGameLaunch,
                                    onAutoLaunchConsumed = { mainViewModel.consumeFahimGameLaunch() }
                                )
                                com.example.ui.navigation.AppDestination.PLANS ->
                                    HomeTabDestination(HomeTab.PLANS, userSettings.isDarkMode ?: isSystemInDarkTheme(), safeSetRoute) {
                                        PlansScreen(
                                            viewModel = mainViewModel,
                                            onNavigate = safeSetRoute,
                                            onOpenDrawer = { coroutineScope.launch { drawerState.open() } }
                                        )
                                    }
                                com.example.ui.navigation.AppDestination.TOOLS ->
                                    HomeTabDestination(HomeTab.TOOLS, userSettings.isDarkMode ?: isSystemInDarkTheme(), safeSetRoute) {
                                        ToolsScreen(
                                            viewModel = mainViewModel,
                                            onNavigate = { next ->
                                                if (next == "calculator") calculatorOriginRoute = "tools"
                                                safeSetRoute(next)
                                            },
                                            onOpenDrawer = { coroutineScope.launch { drawerState.open() } }
                                        )
                                    }
                                com.example.ui.navigation.AppDestination.ACCOUNT -> AccountScreen(
                                    viewModel = mainViewModel,
                                    onNavigate = { currentRoute = it },
                                    onOpenDrawer = { coroutineScope.launch { drawerState.open() } }
                                )
                                com.example.ui.navigation.AppDestination.TELEGRAM_LINK -> TelegramLinkScreen(
                                    viewModel = mainViewModel,
                                    onNavigateBack = { currentRoute = "account" }
                                )
                                com.example.ui.navigation.AppDestination.IRAB -> IrabGrammarScreen(viewModel = mainViewModel, onNavigateBack = { currentRoute = "tools" })
                                com.example.ui.navigation.AppDestination.CALCULATOR -> com.example.calculator.ScientificCalculatorScreen(
                                    onNavigateBack = { currentRoute = calculatorOriginRoute }
                                )
                                com.example.ui.navigation.AppDestination.TASKS -> com.example.mahami.MahamiSection(
                                    viewModel = mainViewModel,
                                    onNavigateBack = { currentRoute = "home" },
                                    onNavigateToRoute = { currentRoute = it }
                                )
                                com.example.ui.navigation.AppDestination.QUESTS -> QuestsScreen(
                                    viewModel = mainViewModel, onNavigateBack = { currentRoute = "games" }
                                )
                                com.example.ui.navigation.AppDestination.HOME_CHALLENGES ->
                                    HomeTabDestination(HomeTab.CHALLENGES, userSettings.isDarkMode ?: isSystemInDarkTheme(), safeSetRoute) {
                                        ChallengesTab(mainViewModel, safeSetRoute)
                                    }
                                com.example.ui.navigation.AppDestination.SCHEDULE -> ScheduleScreen(viewModel = mainViewModel, onNavigateToAiSchedule = { currentRoute = "study_schedule_ai" })
                                com.example.ui.navigation.AppDestination.STUDY_SCHEDULE_AI -> StudyScheduleGeneratorScreen(viewModel = mainViewModel, onNavigateBack = { currentRoute = "plans" })
                                com.example.ui.navigation.AppDestination.POMODORO -> PomodoroScreen(viewModel = mainViewModel)
                                com.example.ui.navigation.AppDestination.CHEMISTRY -> ChemistryScreen(viewModel = mainViewModel)
                                com.example.ui.navigation.AppDestination.ENGLISH_LEARNING -> com.example.ui.screens.EnglishLearningDashboardScreen(viewModel = mainViewModel, onNavigateBack = { currentRoute = "tools" })
                                com.example.ui.navigation.AppDestination.COMPUTER_LEARNING -> com.example.ui.screens.ComputerLearningScreen(onNavigateBack = { currentRoute = "tools" })
                                com.example.ui.navigation.AppDestination.COURSES -> com.example.ui.screens.courses.CoursesHubScreen(onNavigateBack = { currentRoute = "home" }, onOpenCourse = { currentRoute = it })
                                com.example.ui.navigation.AppDestination.FLASHCARDS -> FlashcardsScreen(viewModel = mainViewModel, onNavigateBack = { currentRoute = "library" })
                                com.example.ui.navigation.AppDestination.NOTES -> NotesScreen(
                                    viewModel = mainViewModel,
                                    onNavigateToOcr = { currentRoute = "image_ocr_summary" }
                                )
                                com.example.ui.navigation.AppDestination.WHITEBOARD -> WhiteboardScreen(
                                    viewModel = mainViewModel,
                                    onNavigateBack = { currentRoute = "home" },
                                    onOpenAiWhiteboard = { currentRoute = "fahim_whiteboard" }
                                )
                                com.example.ui.navigation.AppDestination.PDF_STUDIO -> PdfStudioHubScreen(
                                    viewModel = mainViewModel,
                                    initialPdfUri = incomingPdfUri,
                                    initialPdfTitle = incomingPdfTitle,
                                    onNavigateBack = {
                                        mainViewModel.clearOpenPdfDocument()
                                        currentRoute = "library"
                                    },
                                    onClearIncomingPdf = {
                                        mainViewModel.clearOpenPdfDocument()
                                    }
                                )
                                com.example.ui.navigation.AppDestination.GRADE_SELECTION -> GradeSelectionScreen(viewModel = mainViewModel, onStageSelected = { currentRoute = "home" })
                                com.example.ui.navigation.AppDestination.PRAYER -> PrayerScreen(
                                    viewModel = mainViewModel,
                                    initialSection = com.example.ui.screens.islamic.IslamicSubSection.HUB,
                                    onNavigate = { next ->
                                        subRouteOrigin = "prayer"
                                        currentRoute = next
                                    },
                                    onNavigateBack = { currentRoute = "home" }
                                )
                                com.example.ui.navigation.AppDestination.QIBLA -> PrayerScreen(
                                    viewModel = mainViewModel,
                                    initialSection = com.example.ui.screens.islamic.IslamicSubSection.QIBLA,
                                    onNavigate = { next ->
                                        subRouteOrigin = "qibla"
                                        currentRoute = next
                                    },
                                    onNavigateBack = { currentRoute = "home" }
                                )
                                com.example.ui.navigation.AppDestination.AFKAR_MUTALLIM -> com.example.ui.screens.publicchat.AfkarMutallimScreen(
                                    viewModel = mainViewModel,
                                    onNavigateBack = { currentRoute = "home" }
                                )
                                com.example.ui.navigation.AppDestination.DOFAATI -> com.hawas.study.dofaati.ui.screens.DofaatiNavigation(
                                    onNavigateBackToApp = {
                                        isDofaatiFullScreen = false
                                        currentRoute = "home"
                                    },
                                    onFullScreenChanged = { isDofaatiFullScreen = it },
                                    initialPushBatchId = pushBatchId,
                                    initialPushMessageId = pushMessageId,
                                    onPushBatchConsumed = onPushBatchConsumed
                                )
                                com.example.ui.navigation.AppDestination.STUDY_TOOLS -> com.example.studytools.StudyToolsHubScreen(
                                    viewModel = mainViewModel,
                                    initialToolKey = null,
                                    onNavigateBack = { currentRoute = "home" }
                                )
                                com.example.ui.navigation.AppDestination.STUDY_TIMER -> com.example.studytools.StudyToolsHubScreen(
                                    viewModel = mainViewModel,
                                    initialToolKey = "timer",
                                    onNavigateBack = { currentRoute = "home" }
                                )
                                com.example.ui.navigation.AppDestination.STUDY_INHERITANCE -> com.example.studytools.StudyToolsHubScreen(
                                    viewModel = mainViewModel,
                                    initialToolKey = "inheritance",
                                    onNavigateBack = { currentRoute = "home" }
                                )
                                com.example.ui.navigation.AppDestination.STUDY_IRAB -> com.example.studytools.StudyToolsHubScreen(
                                    viewModel = mainViewModel,
                                    initialToolKey = "irab",
                                    onNavigateBack = { currentRoute = "home" }
                                )
                                com.example.ui.navigation.AppDestination.STUDY_DICTIONARY -> com.example.studytools.StudyToolsHubScreen(
                                    viewModel = mainViewModel,
                                    initialToolKey = "dictionary",
                                    onNavigateBack = { currentRoute = "home" }
                                )
                                com.example.ui.navigation.AppDestination.STUDY_SCANNER -> com.example.studytools.StudyToolsHubScreen(
                                    viewModel = mainViewModel,
                                    initialToolKey = "scanner",
                                    onNavigateBack = { currentRoute = "home" }
                                )
                                com.example.ui.navigation.AppDestination.STUDY_FILES -> com.example.studytools.StudyToolsHubScreen(
                                    viewModel = mainViewModel,
                                    initialToolKey = "files",
                                    onNavigateBack = { currentRoute = "home" }
                                )
                                com.example.ui.navigation.AppDestination.STUDY_TRANSLATOR -> com.example.studytools.StudyToolsHubScreen(
                                    viewModel = mainViewModel,
                                    initialToolKey = "translator",
                                    onNavigateBack = { currentRoute = "home" }
                                )
                                com.example.ui.navigation.AppDestination.STUDY_GPA -> com.example.studytools.StudyToolsHubScreen(
                                    viewModel = mainViewModel,
                                    initialToolKey = "gpa",
                                    onNavigateBack = { currentRoute = "home" }
                                )
                                com.example.ui.navigation.AppDestination.ZAKAT -> ZakatCalculatorScreen(viewModel = mainViewModel, onNavigateBack = { currentRoute = "home" })
                                com.example.ui.navigation.AppDestination.GOD_NAMES -> GodNamesScreen(viewModel = mainViewModel, onNavigateBack = { currentRoute = "home" })
                                com.example.ui.navigation.AppDestination.AZKAR -> PrayerScreen(
                                    viewModel = mainViewModel,
                                    initialSection = com.example.ui.screens.islamic.IslamicSubSection.AZKAR,
                                    onNavigate = { next ->
                                        subRouteOrigin = "azkar"
                                        currentRoute = next
                                    },
                                    onNavigateBack = { currentRoute = "home" }
                                )
                                com.example.ui.navigation.AppDestination.QURAN -> QuranScreen(
                                    viewModel = mainViewModel,
                                    initialTab = QuranTab.SURAHS,
                                    onFullScreenViewerChanged = { isMushafFullScreen = it },
                                    onNavigateBack = {
                                        isMushafFullScreen = false
                                        currentRoute = if (subRouteOrigin == "prayer") {
                                            subRouteOrigin = "home"
                                            "prayer"
                                        } else {
                                            "home"
                                        }
                                    }
                                )
                                com.example.ui.navigation.AppDestination.QURAN_AUDIO -> QuranScreen(
                                    viewModel = mainViewModel,
                                    initialTab = QuranTab.AUDIO,
                                    onFullScreenViewerChanged = { isMushafFullScreen = it },
                                    onNavigateBack = {
                                        isMushafFullScreen = false
                                        currentRoute = "home"
                                    }
                                )
                                com.example.ui.navigation.AppDestination.AI -> AiScreen(viewModel = mainViewModel, onNavigate = { currentRoute = it })
                                com.example.ui.navigation.AppDestination.FAHIM_WHITEBOARD -> com.example.ui.screens.ai.FahimSmartWhiteboardScreen(
                                    viewModel = mainViewModel,
                                    onNavigateBack = { currentRoute = "ai" },
                                    onSwitchToChat = { currentRoute = "ai" }
                                )
                                com.example.ui.navigation.AppDestination.COPY -> BestCopyScreen(viewModel = mainViewModel)
                                com.example.ui.navigation.AppDestination.DICTIONARY -> DictionaryScreen(
                                    viewModel = mainViewModel,
                                    onNavigateBack = { currentRoute = "home" }
                                )
                                com.example.ui.navigation.AppDestination.NUMBERS -> NumbersScreen(viewModel = mainViewModel)
                                com.example.ui.navigation.AppDestination.DOCUMENTS -> PdfStudioHubScreen(
                                    viewModel = mainViewModel,
                                    initialPdfUri = incomingPdfUri,
                                    initialPdfTitle = incomingPdfTitle,
                                    onNavigateBack = {
                                        mainViewModel.clearOpenPdfDocument()
                                        currentRoute = "home"
                                    },
                                    onClearIncomingPdf = {
                                        mainViewModel.clearOpenPdfDocument()
                                    }
                                )
                                com.example.ui.navigation.AppDestination.BRAIN_GAMES -> BrainGamesScreen(
                                    onNavigateBack = { currentRoute = "games" },
                                    onNavigateToChess = { currentRoute = "chess" }
                                )
                                com.example.ui.navigation.AppDestination.CHESS -> com.example.ui.screens.chess.ChessScreen(onNavigateBack = { currentRoute = "games" })
                                com.example.ui.navigation.AppDestination.HABITS -> HabitsScreen(viewModel = mainViewModel, onNavigateBack = { currentRoute = "plans" })
                                com.example.ui.navigation.AppDestination.MEMORY_BOOK -> MemoryBookScreen(viewModel = mainViewModel, onNavigate = { currentRoute = it })
                                com.example.ui.navigation.AppDestination.IDEA_VAULT -> IdeaVaultScreen(
                                    viewModel = mainViewModel,
                                    onNavigateBack = { currentRoute = "tools" },
                                    onNavigateToTasks = { currentRoute = "tasks" }
                                )
                                com.example.ui.navigation.AppDestination.IMAGE_OCR_SUMMARY -> OcrSummarizerScreen(
                                    viewModel = mainViewModel,
                                    onNavigateBack = { currentRoute = "tools" },
                                    onNavigateToFlashcards = { currentRoute = "flashcards" },
                                    onNavigateToDocuments = { currentRoute = "documents" },
                                    onNavigateToNotes = { currentRoute = "notes" }
                                )
                                com.example.ui.navigation.AppDestination.FEEDBACK -> com.example.ui.screens.feedback.FeedbackScreen(
                                    userSettings = userSettings,
                                    onNavigateBack = { currentRoute = "account" }
                                )
                                com.example.ui.navigation.AppDestination.SUBSCRIPTION -> com.example.ui.screens.subscription.SubscriptionScreen(
                                    onNavigateBack = { currentRoute = "account" }
                                )
                                com.example.ui.navigation.AppDestination.PRIVACY -> com.example.ui.screens.privacy.PrivacyPolicyScreen(
                                    onNavigateBack = { currentRoute = "account" }
                                )
                                com.example.ui.navigation.AppDestination.OPEN_SOURCE -> com.example.ui.screens.OpenSourceScreen(
                                    onBack = { currentRoute = "settings" }
                                )
                                com.example.ui.navigation.AppDestination.NOTIFICATION_RELIABILITY_CHECK -> NotificationReliabilityCheckScreen(
                                    onNavigateBack = {
                                        currentRoute = if (subRouteOrigin == "prayer") {
                                            subRouteOrigin = "home"
                                            "prayer"
                                        } else {
                                            "account"
                                        }
                                    }
                                )
                                com.example.ui.navigation.AppDestination.SETTINGS -> SettingsScreen(
                                    viewModel = mainViewModel,
                                    onNavigate = { currentRoute = it },
                                    onNavigateBack = { currentRoute = "account" }
                                )
                                com.example.ui.navigation.AppDestination.APP_THEME -> AppThemeScreen(viewModel = mainViewModel, onBackClick = { currentRoute = "account" })
                                com.example.ui.navigation.AppDestination.APP_LOOK_FONT -> AppLookFontScreen(
                                    viewModel = mainViewModel,
                                    onBackClick = { currentRoute = "settings" }
                                )
                                com.example.ui.navigation.AppDestination.APP_SOUND -> AppSoundScreen(
                                    viewModel = mainViewModel,
                                    onBackClick = { currentRoute = "settings" }
                                )
                                com.example.ui.navigation.AppDestination.APP_WIDGETS -> AppWidgetsScreen(
                                    viewModel = mainViewModel,
                                    onBackClick = { currentRoute = "settings" },
                                    onOpenTools = { currentRoute = "tools" },
                                    onOpenTasks = { currentRoute = "tasks" }
                                )
                                com.example.ui.navigation.AppDestination.ONBOARDING -> RafeeqSetupFlowScreen(viewModel = mainViewModel, userSettings = userSettings, onFinishSetup = { currentRoute = "home" })
                                com.example.ui.navigation.AppDestination.EXAM_SIMULATOR -> com.example.ui.screens.exam.ExamSimulatorScreen(
                                    viewModel = mainViewModel,
                                    onNavigateBack = { currentRoute = "home" }
                                )
                                com.example.ui.navigation.AppDestination.LOGIN_METHODS -> com.example.ui.screens.auth.LoginMethodsScreen(
                                    viewModel = mainViewModel,
                                    onNavigateBack = { currentRoute = "home" },
                                    onAuthenticated = { currentRoute = "home" }
                                )
                                com.example.ui.navigation.AppDestination.LOGIN -> GoogleAuthGateScreen(
                                    viewModel = mainViewModel,
                                    initialMode = AuthGateMode.LOGIN,
                                    showBackButton = true,
                                    onBack = { currentRoute = "home" },
                                    onAuthenticated = { currentRoute = "home" }
                                )
                                com.example.ui.navigation.AppDestination.REGISTER -> GoogleAuthGateScreen(
                                    viewModel = mainViewModel,
                                    initialMode = AuthGateMode.REGISTER,
                                    showBackButton = true,
                                    onBack = { currentRoute = "home" },
                                    onAuthenticated = { currentRoute = "home" }
                                )
                            }
                        }

                // Cloud Session Auto-Restoration Banner
                androidx.compose.animation.AnimatedVisibility(
                    visible = autoSessionStatus != null,
                    enter = slideInVertically(initialOffsetY = { -it }) + fadeIn(),
                    exit = slideOutVertically(targetOffsetY = { -it }) + fadeOut(),
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(16.dp)
                        .zIndex(99f)
                ) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                        shadowElevation = 8.dp,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.3f))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Default.CloudDone,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = autoSessionStatus ?: "",
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                    }
                }
            }
        }
                }
                }
            }
        }
        }
    }
}
