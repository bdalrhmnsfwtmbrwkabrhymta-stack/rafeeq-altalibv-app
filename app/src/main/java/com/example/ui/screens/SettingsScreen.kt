package com.example.ui.screens

import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.example.R
import com.example.data.preferences.UserSettings
import com.example.domain.notification.NotificationReliabilityManager
import com.example.ui.MainViewModel
import com.example.ui.dialogs.RestrictedOverlayGuideDialog
import com.example.ui.dialogs.UniversalNotificationPermissionDialog
import java.text.SimpleDateFormat
import java.util.*
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.material3.TextButton
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Switch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    viewModel: MainViewModel,
    onNavigate: (String) -> Unit,
    onNavigateBack: () -> Unit = { onNavigate("account") }
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val userSettings by viewModel.userSettings.collectAsState()
    val isEnglish = userSettings.appLanguage == "en"


    // Reliability Status State
    var notificationPermissionGranted by remember { mutableStateOf(false) }
    var exactAlarmGranted by remember { mutableStateOf(false) }
    var fullScreenIntentGranted by remember { mutableStateOf(true) }
    var overlayGranted by remember { mutableStateOf(false) }
    var batteryOptimizationIgnored by remember { mutableStateOf(false) }
    var dndGranted by remember { mutableStateOf(false) }
    var lastScheduledTime by remember { mutableStateOf(NotificationReliabilityManager.getLastScheduledAlarmTime(context)) }
    var lastReceivedTime by remember { mutableStateOf(NotificationReliabilityManager.getLastNotificationReceivedTime(context)) }
    var showUniversalDialog by remember { mutableStateOf(false) }
    var showPermissionsSheet by remember { mutableStateOf(false) }
    var showLanguageDialog by remember { mutableStateOf(false) }
    var showAboutDialog by remember { mutableStateOf(false) }
    var showDeleteAccount by remember { mutableStateOf(false) }
    var studyReminderEnabled by remember {
        mutableStateOf(com.example.domain.schedule.DailyStudyReminder.isEnabled(context))
    }
    var studyReminderHour by remember {
        mutableIntStateOf(com.example.domain.schedule.DailyStudyReminder.hour(context))
    }
    var studyReminderMinute by remember {
        mutableIntStateOf(com.example.domain.schedule.DailyStudyReminder.minute(context))
    }
    var showStudyReminderDialog by remember { mutableStateOf(false) }
    var versionTapCount by remember { mutableIntStateOf(0) }
    var lastVersionTapMs by remember { mutableLongStateOf(0L) }
    val grantedCount = listOf(
        notificationPermissionGranted, exactAlarmGranted, overlayGranted,
        batteryOptimizationIgnored, dndGranted
    ).count { it }

    fun refreshDiagnostics() {
        notificationPermissionGranted = NotificationReliabilityManager.isNotificationPermissionGranted(context)
        exactAlarmGranted = NotificationReliabilityManager.canScheduleExactAlarms(context)
        fullScreenIntentGranted = NotificationReliabilityManager.canUseFullScreenIntent(context)
        overlayGranted = NotificationReliabilityManager.canDrawOverlays(context)
        batteryOptimizationIgnored = NotificationReliabilityManager.isIgnoringBatteryOptimizations(context)
        dndGranted = NotificationReliabilityManager.isNotificationPolicyAccessGranted(context)
        lastScheduledTime = NotificationReliabilityManager.getLastScheduledAlarmTime(context)
        lastReceivedTime = NotificationReliabilityManager.getLastNotificationReceivedTime(context)
    }

    LaunchedEffect(Unit) {
        refreshDiagnostics()
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                refreshDiagnostics()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) {
        refreshDiagnostics()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = if (isEnglish) "Settings" else "الإعدادات",
                        fontWeight = FontWeight.Bold
                    )
                },
                navigationIcon = {
                    IconButton(
                        onClick = onNavigateBack,
                        modifier = Modifier.testTag("settings_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = if (isEnglish) "Back" else "رجوع"
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                )
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // ست مجموعات بالترتيب المعتمد (الموك أب): الحساب · المظهر والشكل ·
            // الصوت والنطق · الإشعارات والأذان · الخصوصية والأمان · عن التطبيق.
            // كل بند بيوصل لحاجة موجودة فعلًا: شاشة، أو تبديل، أو شيت جوه الشاشة.
            item {
                SettingsGroup(if (isEnglish) "Account" else "الحساب") {
                    SettingsIconRow(R.drawable.ic_settings_anchor, "الملف الشخصي",
                        "الاسم · الموبايل · البريد", onClick = { onNavigate("account") })
                    SettingsIconRow(R.drawable.ic_settings_pencil, "بيانات الطالب والمرحلة",
                        "الاسم · العمر · السنة الدراسية", onClick = { onNavigate("onboarding") })
                    SettingsIconRow(R.drawable.ic_settings_door, "إدارة وتسجيل الحساب",
                        "تسجيل الدخول والخروج", onClick = { onNavigate("login") })
                }
            }

            item {
                SettingsGroup(if (isEnglish) "Look & feel" else "المظهر والشكل") {
                    SettingsIconRow(R.drawable.ic_settings_moon, "الوضع",
                        if (userSettings.isDarkMode == true) "داكن" else "فاتح · تلقائي",
                        onClick = { onNavigate("app_look") })
                    // كان بيعرض معرّف الخط اللاتيني («ALEXANDRIA») بدل اسمه العربي.
                    SettingsIconRow(R.drawable.ic_settings_text, "خط التطبيق وحجمه",
                        com.example.ui.theme.AppFontChoice.fromId(userSettings.appFontChoice).labelAr +
                            " · " + com.example.ui.screens.formatArabicDigits((userSettings.appFontScale * 100).toInt()) + "٪",
                        onClick = { onNavigate("app_look") })
                    SettingsToggleIconRow(R.drawable.ic_settings_motion, "حركة أقل",
                        "تقليل الأنيميشن والانتقالات",
                        checked = userSettings.reduceMotion,
                        onCheckedChange = { viewModel.setReduceMotion(it) })
                    SettingsIconRow(R.drawable.ic_settings_palette, "ألوان التطبيق",
                        "ألوان الواجهة", onClick = { onNavigate("app_theme") })
                    // F-011: شاشة الويدجتس كانت مبنية وملوش أي طريق ليها (مفتاح app_widgets
                    // مش مستخدم في أي مكان)، والكارت اللي كان المفروض يفتحها ملوش مستدعي.
                    SettingsIconRow(R.drawable.ic_widget_cards, "ويدجتس الشاشة الرئيسية",
                        "ودجتس التطبيق على شاشة الهاتف", onClick = { onNavigate("app_widgets") })
                    // سطر صريح: الترجمة الكاملة لسه شغل، والأسطح الأساسية بس هي المترجمة.
                    // المستخدم لازم يعرف قبل ما يختار، مش يختار ويلاقي التطبيق عربي.
                    SettingsIconRow(R.drawable.ic_settings_globe, "لغة التطبيق",
                        if (isEnglish) "English · some sections are still Arabic only"
                        else "العربية · بعض الأقسام لسه بالعربي بس",
                        onClick = { showLanguageDialog = true })
                }
            }

            item {
                SettingsGroup(if (isEnglish) "Sound & speech" else "الصوت والنطق") {
                    SettingsIconRow(R.drawable.ic_settings_speaker, "صوت الشرح",
                        if (userSettings.explanationVoiceName == "server") "صوت السيرفر" else userSettings.explanationVoiceName,
                        onClick = { onNavigate("app_sound") })
                    SettingsIconRow(R.drawable.ic_settings_speed, "سرعة القراءة",
                        "%.1f×".format(userSettings.readingSpeed),
                        onClick = { onNavigate("app_sound") })
                    SettingsIconRow(R.drawable.ic_settings_bubble, "لغة نطق فهيم",
                        userSettings.fahimDialect, onClick = { onNavigate("app_sound") })
                    SettingsToggleIconRow(R.drawable.ic_settings_bell, "نغمة إنجاز المهمة",
                        if (userSettings.completionToneEnabled) "شغالة" else "مقفلة",
                        checked = userSettings.completionToneEnabled,
                        onCheckedChange = { viewModel.setCompletionToneEnabled(it) })
                    SettingsToggleIconRow(R.drawable.ic_settings_megaphone, "صوت التشجيع",
                        if (userSettings.encouragementVoiceEnabled) "شغال" else "مقفول",
                        checked = userSettings.encouragementVoiceEnabled,
                        onCheckedChange = { viewModel.setEncouragementVoiceEnabled(it) })
                    SettingsToggleIconRow(R.drawable.ic_settings_music, "المؤثرات الصوتية",
                        "أصوات الأزرار والمهام",
                        checked = userSettings.isSoundEffectsEnabled,
                        onCheckedChange = { viewModel.setSoundEffectsEnabled(it) })
                }
            }

            item {
                SettingsGroup(if (isEnglish) "Notifications & adhan" else "الإشعارات والأذان") {
                    SettingsIconRow(R.drawable.ic_settings_clock, "مواقيت الصلاة والموقع",
                        userSettings.cityLocation, onClick = { onNavigate("prayer") })
                    SettingsIconRow(R.drawable.ic_settings_beads, "خيارات الأذكار والتنبيهات",
                        "تذكير الأذكار اليومية", onClick = { onNavigate("azkar") })
                    SettingsIconRow(
                        R.drawable.ic_settings_clock,
                        "تذكير المذاكرة اليومي",
                        if (studyReminderEnabled)
                            "مفعّل · " + arabicClock(studyReminderHour, studyReminderMinute)
                        else "متوقف",
                        onClick = { showStudyReminderDialog = true }
                    )
                    SettingsIconRow(R.drawable.ic_settings_shieldcheck, "موثوقية التنبيهات",
                        "فحص دقة مواعيد المنبه", onClick = { onNavigate("notification_reliability_check") })
                    SettingsIconRow(R.drawable.ic_settings_shieldlock, "صلاحيات النظام",
                        "$grantedCount من ٥ أذونات مفعّلة", onClick = { showPermissionsSheet = true })
                }
            }

            item {
                SettingsGroup(if (isEnglish) "Privacy & security" else "الخصوصية والأمان") {
                    SettingsIconRow(R.drawable.ic_settings_plane, "ربط تليجرام",
                        if (userSettings.isTelegramLinked) "مربوط" else "استلام الواجبات والتذكيرات",
                        onClick = { onNavigate("telegram_link") })
                    SettingsIconRow(R.drawable.ic_settings_trash, "حذف الحساب",
                        "حذف البيانات نهائيًا", onClick = { showDeleteAccount = true })
                }
            }

            item {
                SettingsGroup(if (isEnglish) "About" else "عن التطبيق") {
                    SettingsIconRow(R.drawable.ic_settings_info, "عن متعلم والمطور",
                        "تطوير: عبد الرحمن صفوت عطا", onClick = { showAboutDialog = true })
                    // F-018: السطر كان بيقول للمستخدم «اضغط ٧ مرات للأدوات» — دعوة صريحة
                    // لبوابة الأدمن في واجهة عادية، وأثر تطوير ظاهر.
                    // F-019: والرقم كان مكتوب بالإيد «٣.٩» بينما التطبيق ٣.٩.٧/٣.٩.٩.
                    SettingsIconRow(R.drawable.ic_settings_tag, "الإصدار",
                        com.example.BuildConfig.VERSION_NAME,
                        onClick = {
                            val now = System.currentTimeMillis()
                            if (now - lastVersionTapMs > 3000L) versionTapCount = 1 else versionTapCount += 1
                            lastVersionTapMs = now
                            if (versionTapCount >= 7) {
                                versionTapCount = 0
                                onNavigate("admin_portal")
                            }
                        })
                }
            }

            item {
                Box(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 18.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("</>", fontSize = 11.sp, fontWeight = FontWeight.Bold,
                                color = com.example.ui.theme.VibrantEmerald)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (isEnglish) "Developed by Abd El-Rahman Safwat"
                                       else "تم التطوير بواسطة عبد الرحمن صفوت",
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                            )
                        }
                    }
                }
            }
        }

        if (showPermissionsSheet) {
            AlertDialog(
                onDismissRequest = { showPermissionsSheet = false },
                title = { Text("صلاحيات النظام", fontWeight = FontWeight.Bold) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        PermissionStatusRow("إشعارات التطبيق", notificationPermissionGranted) {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                permissionLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                            } else {
                                NotificationReliabilityManager.openNotificationSettings(context)
                            }
                        }
                        PermissionStatusRow("المنبه الدقيق", exactAlarmGranted) {
                            NotificationReliabilityManager.openExactAlarmSettings(context)
                        }
                        PermissionStatusRow("الظهور فوق التطبيقات", overlayGranted) {
                            NotificationReliabilityManager.openOverlaySettings(context)
                        }
                        PermissionStatusRow("تجاهل تحسين البطارية", batteryOptimizationIgnored) {
                            NotificationReliabilityManager.openBatteryOptimizationSettings(context)
                        }
                        PermissionStatusRow("عدم الإزعاج (DND)", dndGranted) {
                            NotificationReliabilityManager.openNotificationPolicySettings(context)
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { showPermissionsSheet = false; refreshDiagnostics() }) {
                        Text("تم", fontWeight = FontWeight.Bold)
                    }
                }
            )
        }

        if (showLanguageDialog) {
            AlertDialog(
                onDismissRequest = { showLanguageDialog = false },
                title = { Text("لغة التطبيق", fontWeight = FontWeight.Bold) },
                text = {
                    Column {
                        listOf("ar" to "العربية 🇪🇬", "en" to "English 🇬🇧").forEach { (code, label) ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        viewModel.setAppLanguage(code)
                                        showLanguageDialog = false
                                    }
                                    .padding(vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                RadioButton(selected = userSettings.appLanguage == code, onClick = null)
                                Spacer(Modifier.width(8.dp))
                                Text(label)
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { showLanguageDialog = false }) { Text("إغلاق") }
                }
            )
        }

        if (showAboutDialog) {
            AlertDialog(
                onDismissRequest = { showAboutDialog = false },
                title = { Text("عن متعلم والمطور", fontWeight = FontWeight.Bold) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("تطوير: عبد الرحمن صفوت عطا", fontWeight = FontWeight.SemiBold)
                        Text(
                            "متعلم — رفيق الطالب: مذاكرة، دفعات، أدوات دراسية، وأذان.",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                confirmButton = {
                    TextButton(onClick = { showAboutDialog = false }) { Text("تمام") }
                }
            )
        }

        if (showStudyReminderDialog) {
            val timePicker = remember {
                android.app.TimePickerDialog(
                    context,
                    { _, h, m ->
                        studyReminderHour = h
                        studyReminderMinute = m
                        com.example.domain.schedule.DailyStudyReminder.setTime(context, h, m)
                    },
                    studyReminderHour,
                    studyReminderMinute,
                    false
                )
            }
            AlertDialog(
                onDismissRequest = { showStudyReminderDialog = false },
                title = { Text("تذكير المذاكرة اليومي") },
                text = {
                    Column {
                        Text(
                            "إشعار كل يوم في الوقت اللي تختاره، من غير إنترنت.",
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(12.dp))
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("مفعّل", fontWeight = FontWeight.SemiBold)
                            Switch(
                                checked = studyReminderEnabled,
                                onCheckedChange = { on ->
                                    studyReminderEnabled = on
                                    com.example.domain.schedule.DailyStudyReminder
                                        .setEnabled(context, on)
                                }
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("الوقت", fontWeight = FontWeight.SemiBold)
                            TextButton(onClick = { timePicker.show() }) {
                                Text(arabicClock(studyReminderHour, studyReminderMinute))
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { showStudyReminderDialog = false }) { Text("تم") }
                }
            )
        }

        if (showDeleteAccount) {
            DeleteAccountDialog(
                uid = com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.uid.orEmpty(),
                onDismiss = { showDeleteAccount = false },
                onSignedOut = { showDeleteAccount = false; onNavigate("login") }
            )
        }

        if (showUniversalDialog) {
            UniversalNotificationPermissionDialog(
                onDismiss = {
                    showUniversalDialog = false
                    refreshDiagnostics()
                },
                onPermissionGranted = {
                    showUniversalDialog = false
                    refreshDiagnostics()
                }
            )
        }
    }
}

/**
 * 1. User Profile & Account Section
 */
@Composable
fun UserProfileTabSection(
    viewModel: MainViewModel,
    userSettings: UserSettings,
    isEnglish: Boolean,
    onNavigateToLogin: () -> Unit,
    onNavigateToOnboarding: () -> Unit
) {
    val context = LocalContext.current
    var isEditing by remember { mutableStateOf(false) }

    var name by remember { mutableStateOf(userSettings.userName) }
    var whatsapp by remember { mutableStateOf(userSettings.whatsappNumber) }
    var goal by remember { mutableStateOf(userSettings.dailyGoal) }

    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // User Header Hero Badge
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(52.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                Icons.Default.Person,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(28.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(
                            text = userSettings.userName.ifBlank { "مستخدم" },
                            fontWeight = FontWeight.Bold,
                            fontSize = 17.sp,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "${userSettings.studentGradeYear} • ${userSettings.studentAge} سنة",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }

                IconButton(onClick = { isEditing = !isEditing }) {
                    Icon(
                        imageVector = if (isEditing) Icons.Default.Close else Icons.Default.Edit,
                        contentDescription = "تعديل البيانات",
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f))

            if (!isEditing) {
                // View Mode: Clean organized rows
                ProfileInfoRow(
                    icon = Icons.Default.Phone,
                    title = "رقم الموبايل",
                    value = userSettings.phoneNumber.ifBlank { userSettings.whatsappNumber }.ifBlank { "غير مسجل" }
                )
                ProfileInfoRow(icon = Icons.Default.Flag, title = "الهدف اليومي", value = userSettings.dailyGoal.ifBlank { "غير محدد" })

                Button(
                    onClick = { isEditing = true },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
                ) {
                    Icon(Icons.Default.Edit, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("تعديل بيانات الحساب", color = MaterialTheme.colorScheme.onPrimaryContainer, fontWeight = FontWeight.Bold)
                }
            } else {
                // Edit Mode: Fields
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("اسم الطالب") },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    singleLine = true
                )

                OutlinedTextField(
                    value = whatsapp,
                    onValueChange = { whatsapp = it },
                    label = { Text("رقم الهاتف / الواتساب") },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    singleLine = true
                )

                OutlinedTextField(
                    value = goal,
                    onValueChange = { goal = it },
                    label = { Text("الهدف اليومي") },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    singleLine = true
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = { isEditing = false },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text("إلغاء")
                    }

                    Button(
                        onClick = {
                            viewModel.updateProfile(name = name, whatsapp = whatsapp, goal = goal)
                            isEditing = false
                            Toast.makeText(context, "تم حفظ بيانات الملف الشخصي بنجاح ✅", Toast.LENGTH_SHORT).show()
                        },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text("حفظ التغييرات", fontWeight = FontWeight.Bold)
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f))

            // Account Actions
            Text(
                text = "إدارة وتسجيل الحساب",
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            // Switch / Register Account Card
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.2f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onNavigateToLogin() }
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.AccountCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(24.dp))
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text("تسجيل الدخول / إنشاء حساب جديد", fontWeight = FontWeight.Bold, fontSize = 13.5.sp)
                            Text("التبديل بين الحسابات أو إنشاء حساب جديد", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                }
            }

            // Onboarding Tour Card
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onNavigateToOnboarding() }
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = Color(0xFF8B5CF6), modifier = Modifier.size(22.dp))
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text("جولة التعريف ومميزات التطبيق 🚀", fontWeight = FontWeight.Bold, fontSize = 13.5.sp)
                            Text("استعراض شرائح الترحيب الـ 4 المنظمة", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(16.dp))
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Re-run Account Setup & Onboarding
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.3f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        viewModel.restartOnboardingSetup()
                        onNavigateToOnboarding()
                    }
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Person, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text("تعديل بيانات الحساب والتهيئة (Onboarding) 🎓", fontWeight = FontWeight.Bold, fontSize = 13.5.sp, color = MaterialTheme.colorScheme.primary)
                            Text("إعادة كتابة الاسم، العمر، السنة، وضبط الموقع والإشعارات", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                }
            }
        }
    }
}

@Composable
private fun ProfileInfoRow(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text(title, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(value, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
    }
}

/**
 * 2. Theme & Colors Section
 */
@Composable
fun ThemeAndColorsTabSection(
    viewModel: MainViewModel,
    userSettings: UserSettings,
    isEnglish: Boolean,
    onNavigateToTheme: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(
                text = "مظهر وألوان التطبيق 🎨",
                fontWeight = FontWeight.Bold,
                style = MaterialTheme.typography.titleMedium
            )

            // Dark Mode Filter Chips
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = userSettings.isDarkMode == false,
                    onClick = { viewModel.setDarkMode(false) },
                    label = { Text("فاتح ☀️", fontSize = 12.sp, fontWeight = FontWeight.Bold) },
                    modifier = Modifier.weight(1f)
                )
                FilterChip(
                    selected = userSettings.isDarkMode == true,
                    onClick = { viewModel.setDarkMode(true) },
                    label = { Text("داكن 🌙", fontSize = 12.sp, fontWeight = FontWeight.Bold) },
                    modifier = Modifier.weight(1f)
                )
                FilterChip(
                    selected = userSettings.isDarkMode == null,
                    onClick = { viewModel.setDarkMode(null) },
                    label = { Text("تلقائي ⚙️", fontSize = 12.sp, fontWeight = FontWeight.Bold) },
                    modifier = Modifier.weight(1f)
                )
            }

            HorizontalDivider()

            // Quick Theme Presets
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "الألوان الأساسية للثيم:",
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp
                )

                TextButton(onClick = onNavigateToTheme) {
                    Text("تخصيص كامل 🎨", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }

            val quickThemes = listOf(
                Triple("ROYAL_BLUE", "أزرق ملكي 🔵", Color(0xFF2563EB)),
                Triple("VIBRANT_PURPLE", "بنفسجي حيوي 🟣", Color(0xFF6C5CE7)),
                Triple("EMERALD", "أخضر زمردي 🟢", Color(0xFF10B981)),
                Triple("AMBER", "كهرماني 🟡", Color(0xFFF59E0B)),
                Triple("CORAL", "مرجاني 🔴", Color(0xFFFF6B6B)),
                Triple("SPACE", "فضاء 🌌", Color(0xFF38BDF8))
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                quickThemes.take(3).forEach { (presetId, title, color) ->
                    val isSelected = userSettings.appThemePreset.equals(presetId, ignoreCase = true)
                    OutlinedButton(
                        onClick = { viewModel.setAppThemePreset(presetId) },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(8.dp),
                        colors = if (isSelected) ButtonDefaults.outlinedButtonColors(containerColor = color.copy(alpha = 0.15f)) else ButtonDefaults.outlinedButtonColors(),
                        border = BorderStroke(if (isSelected) 2.dp else 1.dp, if (isSelected) color else MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp)
                    ) {
                        Text(title, fontSize = 11.sp, fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal, maxLines = 1)
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                quickThemes.drop(3).forEach { (presetId, title, color) ->
                    val isSelected = userSettings.appThemePreset.equals(presetId, ignoreCase = true)
                    OutlinedButton(
                        onClick = { viewModel.setAppThemePreset(presetId) },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(8.dp),
                        colors = if (isSelected) ButtonDefaults.outlinedButtonColors(containerColor = color.copy(alpha = 0.15f)) else ButtonDefaults.outlinedButtonColors(),
                        border = BorderStroke(if (isSelected) 2.dp else 1.dp, if (isSelected) color else MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp)
                    ) {
                        Text(title, fontSize = 11.sp, fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal, maxLines = 1)
                    }
                }
            }

            HorizontalDivider()

            // Sound effects
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(text = "المؤثرات الصوتية للأزرار والمهام 🎵", fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp)
                    Text(text = "أصوات التحفيز عند إنجاز المهام وترقية المستوى", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(
                    checked = userSettings.isSoundEffectsEnabled,
                    onCheckedChange = { viewModel.updateSoundEffects(it) }
                )
            }

            HorizontalDivider()

            // Language
            Text(text = "لغة التطبيق", fontWeight = FontWeight.Bold, fontSize = 13.5.sp)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = { viewModel.updateProfile(language = "ar") },
                    modifier = Modifier.weight(1f),
                    colors = if (userSettings.appLanguage == "ar") ButtonDefaults.outlinedButtonColors(containerColor = MaterialTheme.colorScheme.primaryContainer) else ButtonDefaults.outlinedButtonColors()
                ) {
                    Text("العربية 🇪🇬")
                }
                OutlinedButton(
                    onClick = { viewModel.updateProfile(language = "en") },
                    modifier = Modifier.weight(1f),
                    colors = if (userSettings.appLanguage == "en") ButtonDefaults.outlinedButtonColors(containerColor = MaterialTheme.colorScheme.primaryContainer) else ButtonDefaults.outlinedButtonColors()
                ) {
                    Text("English 🇬🇧")
                }
            }
        }
    }
}

@Composable
fun VoiceLanguageSettingsCard(
    viewModel: MainViewModel,
    userSettings: UserSettings
) {
    val context = LocalContext.current
    val previewingLang by viewModel.fahimVoiceEngine.previewingLanguage.collectAsState()
    val voiceWarning by viewModel.fahimVoiceEngine.lastVoiceWarningMessage.collectAsState()
    val currentVoiceLang = remember(userSettings.voiceLanguage) {
        com.example.domain.ai.AppVoiceLanguage.fromCodeOrName(userSettings.voiceLanguage)
    }

    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("settings_voice_language_card")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.RecordVoiceOver,
                    contentDescription = "لغة الصوت",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp)
                )
                Column {
                    Text(
                        text = "لغة الصوت (محرك الذكاء الاصطناعي)",
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "اختر لغة النطق أو اضغط «اسمع نموذج» لتجربة الصوت قبل اختياره",
                        fontSize = 11.5.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            com.example.domain.ai.AppVoiceLanguage.entries.forEach { lang ->
                val isSelected = currentVoiceLang == lang
                val isPreviewing = previewingLang == lang
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (isSelected) {
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f)
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
                    },
                    border = BorderStroke(
                        width = if (isSelected) 1.5.dp else 1.dp,
                        color = if (isSelected) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
                        }
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            viewModel.updateVoiceLanguage(lang)
                            Toast.makeText(
                                context,
                                "تم حفظ لغة الصوت: ${lang.labelAr}",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                        .testTag("voice_lang_option_${lang.code}")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            RadioButton(
                                selected = isSelected,
                                onClick = {
                                    viewModel.updateVoiceLanguage(lang)
                                    Toast.makeText(
                                        context,
                                        "تم حفظ لغة الصوت: ${lang.labelAr}",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
                            )
                            Column {
                                Text(
                                    text = if (lang == com.example.domain.ai.AppVoiceLanguage.ARABIC_EG) {
                                        "${lang.labelAr} (افتراضي)"
                                    } else {
                                        lang.labelAr
                                    },
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
                                    fontSize = 13.5.sp,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = lang.sampleText,
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        Spacer(modifier = Modifier.width(8.dp))

                        OutlinedButton(
                            onClick = { viewModel.previewVoiceLanguageSample(lang) },
                            shape = RoundedCornerShape(8.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                            modifier = Modifier.testTag("voice_lang_sample_btn_${lang.code}")
                        ) {
                            Icon(
                                imageVector = if (isPreviewing) Icons.Default.GraphicEq else Icons.Default.VolumeUp,
                                contentDescription = "اسمع نموذج ${lang.labelAr}",
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "اسمع نموذج",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }

            if (!voiceWarning.isNullOrBlank()) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = Color(0xFFFEF2F2),
                    border = BorderStroke(1.dp, Color(0xFFFECACA)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = voiceWarning.orEmpty(),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color(0xFFB91C1C),
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }
        }
    }
}

/**
 * 3. Notifications & Reliability Protection Section (Deduplicated & Clean)
 */
@Composable
fun NotificationProtectionTabSection(
    context: android.content.Context,
    isEnglish: Boolean,
    exactAlarmGranted: Boolean,
    fullScreenIntentGranted: Boolean = true,
    overlayGranted: Boolean,
    notificationPermissionGranted: Boolean,
    batteryOptimizationIgnored: Boolean,
    dndGranted: Boolean,
    lastScheduledTime: Long,
    lastReceivedTime: Long,
    onOpenUniversalDialog: () -> Unit,
    onRefresh: () -> Unit,
    onRequestNotification: () -> Unit,
    onNavigate: (String) -> Unit = {}
) {
    var showRestrictedOverlayGuide by remember { mutableStateOf(false) }

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        // Hero Action Card: Smart Alarm & Protection Dialog
        Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Shield, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(24.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "نظام إنذار ذكي وحماية الإشعارات 🛡️",
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }

                Text(
                    text = "اضبط الصلاحيات والإعدادات الـ 5 لضمان تشغيل الأذان والمنبه والمذكرات في الخلفية دون توقف.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                OutlinedButton(
                    onClick = { onNavigate("app_diagnostics") },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Icon(Icons.Default.FactCheck, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (isEnglish) "App health check 🔎" else "فحص التطبيق 🔎",
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                OutlinedButton(
                    onClick = { onNavigate("notification_reliability_check") },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Icon(Icons.Default.FactCheck, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (isEnglish) "Full Reliability Report 📋" else "عرض تقرير الموثوقية الكامل 📋",
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                Button(
                    onClick = onOpenUniversalDialog,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Default.Tune, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("فتح فحص وضبط الأذونات الـ 5 ⚡", fontWeight = FontWeight.Bold)
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            NotificationReliabilityManager.showInstantTestNotification(context, isEnglish)
                            onRefresh()
                            Toast.makeText(context, "تم إرسال إشعار الاختبار الفوري 🔔", Toast.LENGTH_SHORT).show()
                        },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text("إشعار فوري 🔔", fontSize = 12.sp)
                    }

                    OutlinedButton(
                        onClick = {
                            NotificationReliabilityManager.scheduleTestAlarm(context, delayMinutes = 1, isEnglish = isEnglish)
                            onRefresh()
                            Toast.makeText(context, "تمت جدولة تنبيه اختبار بعد دقيقة ⏱️", Toast.LENGTH_SHORT).show()
                        },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text("جدولة (دقيقة) ⏱️", fontSize = 12.sp)
                    }
                }
            }
        }

        // Clean Status Checklist Card
        Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "حالة الصلاحيات الحيوية (الأذونات الـ 5)",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )

                PermissionStatusRow(
                    title = "إذن جدولة التنبيهات بدقة (Exact Alarm)",
                    isOk = exactAlarmGranted,
                    onClickFix = { NotificationReliabilityManager.openExactAlarmSettings(context) }
                )

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    PermissionStatusRow(
                        title = "عرض شاشة الأذان على شاشة القفل (Full-Screen)",
                        isOk = fullScreenIntentGranted,
                        onClickFix = { NotificationReliabilityManager.openFullScreenIntentSettings(context) }
                    )
                }

                PermissionStatusRow(
                    title = "درع القفل الفوري بملء الشاشة (بدون إعداد مقيد)",
                    isOk = overlayGranted,
                    onClickFix = {
                        NotificationReliabilityManager.openFullScreenIntentSettings(context)
                    }
                )

                PermissionStatusRow(
                    title = "استلام الإشعارات (POST_NOTIFICATIONS)",
                    isOk = notificationPermissionGranted,
                    onClickFix = onRequestNotification
                )

                PermissionStatusRow(
                    title = "تجاهل تحسين البطارية (Battery Saver)",
                    isOk = batteryOptimizationIgnored,
                    onClickFix = { NotificationReliabilityManager.openBatteryOptimizationSettings(context) }
                )

                PermissionStatusRow(
                    title = "عدم الإزعاج (Do Not Disturb Bypass)",
                    isOk = dndGranted,
                    onClickFix = { NotificationReliabilityManager.openNotificationPolicySettings(context) }
                )
            }
        }
    }

    if (showRestrictedOverlayGuide) {
        RestrictedOverlayGuideDialog(
            context = context,
            onDismiss = {
                showRestrictedOverlayGuide = false
                onRefresh()
            }
        )
    }
}

@Composable
private fun PermissionStatusRow(
    title: String,
    isOk: Boolean,
    onClickFix: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(if (isOk) Color(0xFF10B981).copy(alpha = 0.10f) else Color(0xFFEF4444).copy(alpha = 0.10f))
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = if (isOk) Icons.Default.CheckCircle else Icons.Default.Cancel,
                contentDescription = null,
                tint = if (isOk) Color(0xFF10B981) else Color(0xFFEF4444),
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = title,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium
            )
        }

        if (!isOk) {
            TextButton(
                onClick = onClickFix,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
            ) {
                Text("منح الإذن", fontSize = 11.5.sp, color = Color(0xFFEF4444), fontWeight = FontWeight.Bold)
            }
        } else {
            Text(
                text = "مفعل ✅",
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Bold,
                color = Color(0xFF10B981)
            )
        }
    }
}

/**
 * 4. Prayer & Azkar Section
 */
@Composable
fun PrayerAndAzkarTabSection(
    viewModel: MainViewModel,
    userSettings: UserSettings,
    isEnglish: Boolean
) {
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                text = "خيارات وتنبيهات الصلاة والأذكار 🕌",
                fontWeight = FontWeight.Bold,
                style = MaterialTheme.typography.titleMedium
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("تفعيل إشعارات مواقيت الصلاة", fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp)
                    Text("إرسال تنبيه في موعد كل صلاة", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(
                    checked = userSettings.isPrayerNotificationEnabled,
                    onCheckedChange = { viewModel.updatePrayerSettings(it, userSettings.isAdhanFullAudio, userSettings.muezzinVoice) }
                )
            }

            HorizontalDivider()

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("تشغيل الأذان الصوتي الكامل", fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp)
                    Text("سماع صوت الأذان كاملًا عند دخول الوقت", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(
                    checked = userSettings.isAdhanFullAudio,
                    onCheckedChange = { viewModel.updatePrayerSettings(userSettings.isPrayerNotificationEnabled, it, userSettings.muezzinVoice) }
                )
            }

            HorizontalDivider()

            // Azkar Reminders
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("أذكار الصباح والمساء", fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp)
                    Text("تذكير يومي بقراءة الأذكار الحصينة", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(
                    checked = userSettings.isMorningAzkarEnabled,
                    onCheckedChange = { viewModel.updateAzkarSettings(morningEnabled = it, eveningEnabled = userSettings.isEveningAzkarEnabled) }
                )
            }
        }
    }
}

/**
 * Small grey heading that sits above a settings group card.
 */
@Composable
private fun SettingsSectionHeading(text: String) {
    Text(
        text = text,
        fontSize = 12.sp,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
        modifier = Modifier.padding(start = 6.dp, top = 6.dp, bottom = 2.dp)
    )
}

/** بطاقة مجموعة في الإعدادات: عنوان صغير رمادي فوق صفوف بيضا. */
@Composable
private fun SettingsGroup(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        Text(
            text = title,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
            modifier = Modifier.padding(start = 6.dp, bottom = 6.dp)
        )
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))
        ) {
            Column(content = content)
        }
    }
}

/** صف بأيقونة 3D (WebP في drawable-xxhdpi) + عنوان + سطر توضيحي + سهم. */
@Composable
private fun SettingsIconRow(
    @androidx.annotation.DrawableRes icon: Int,
    title: String,
    subtitle: String,
    onClick: (() -> Unit)? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        androidx.compose.foundation.Image(
            painter = androidx.compose.ui.res.painterResource(icon),
            contentDescription = null,
            modifier = Modifier.size(34.dp)
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.SemiBold, fontSize = 15.sp,
                color = MaterialTheme.colorScheme.onSurface)
            if (subtitle.isNotBlank()) {
                Text(subtitle, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (onClick != null) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/** نفس الصف بس بمفتاح تبديل على الشمال. */
@Composable
private fun SettingsToggleIconRow(
    @androidx.annotation.DrawableRes icon: Int,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 14.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        androidx.compose.foundation.Image(
            painter = androidx.compose.ui.res.painterResource(icon),
            contentDescription = null,
            modifier = Modifier.size(34.dp)
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.SemiBold, fontSize = 15.sp,
                color = MaterialTheme.colorScheme.onSurface)
            if (subtitle.isNotBlank()) {
                Text(subtitle, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}


/** ١٧:٠٥ → «٥:٠٥ م» */
private fun arabicClock(hour: Int, minute: Int): String {
    val h12 = when {
        hour == 0 -> 12
        hour > 12 -> hour - 12
        else -> hour
    }
    val suffix = if (hour < 12) "ص" else "م"
    val hh = com.example.data.prayer.arabicDigits(h12.toString())
    val mm = com.example.data.prayer.arabicDigits(minute.toString().padStart(2, '0'))
    return "$hh:$mm $suffix"
}
