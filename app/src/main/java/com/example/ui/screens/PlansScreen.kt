package com.example.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.MainViewModel
import com.example.ui.screens.home.*
import com.example.ui.theme.*
import java.text.DateFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Date
import java.util.Locale

private val planning = listOf(
    StudyCard("build_schedule", "أنشئ جدول مذاكرة", "", Icons.Default.CalendarMonth, PastelBlue, LibraryBluePrimary, "study_schedule_ai"),
    StudyCard("daily_sheet", "ورقة اليوم", "", Icons.Default.EditCalendar, PastelBlue, LibraryBluePrimary, "tasks"),
    StudyCard("review_plan", "خطة المراجعة", "", Icons.Default.History, PastelBlue, LibraryBluePrimary),
    StudyCard("exam_countdown", "عداد الامتحانات", "", Icons.Default.Event, PastelBlue, LibraryBluePrimary),
    StudyCard("today", "كل حاجة النهارده", "", Icons.Default.Today, PastelBlue, LibraryBluePrimary),
    StudyCard("night_before", "خطة ليلة الامتحان", "", Icons.Default.Nightlight, PastelBlue, LibraryBluePrimary),
    StudyCard("weekly", "تقدمي الأسبوعي", "", Icons.Default.TrendingUp, PastelBlue, LibraryBluePrimary),
    StudyCard("habits", "عاداتي اليومية", "", Icons.Default.Spa, PastelBlue, LibraryBluePrimary, "habits"),
)
private val plansPreviews = mapOf(
    "buddy" to FeaturePreview("رفيق المذاكرة", "لسه مفيش جلسة مع رفيق المذاكرة.", listOf("ابدأ معاه")),
    "better_self" to FeaturePreview("نسخة أفضل", "حدد عادة تحب تحسّنها. لسه مفيش خطة محفوظة.", listOf("ابدأ خطة")),
    "review_plan" to FeaturePreview("خطة المراجعة", "لسه مفيش خطة مراجعة محفوظة.", listOf("أنشئ خطة مراجعة")),
    "night_before" to FeaturePreview("خطة ليلة الامتحان", "لسه مفيش خطة محفوظة.", listOf("جهّز خطة")),
)

@Composable
fun PlansScreen(viewModel: MainViewModel, onNavigate: (String) -> Unit, onOpenDrawer: () -> Unit) {
    val tasks by viewModel.tasks.collectAsState()
    val exams by viewModel.examCountdowns.collectAsState()
    val logs by viewModel.pomodoroLogs.collectAsState()
    val zone = ZoneId.systemDefault()
    val today = LocalDate.now(zone)
    fun date(timestamp: Long) = Instant.ofEpochMilli(timestamp).atZone(zone).toLocalDate()
    val todaysTasks = tasks.filter { !it.isArchived && date(it.dueDateMillis.takeIf { due -> due > 0 } ?: it.createdAtMillis) == today }
    val upcoming = exams.filter { date(it.examTimestampMillis) >= today }.sortedBy { it.examTimestampMillis }
    val week = (0L..6L).map(today::minusDays)
    val focusPerDay = logs.filter { it.sessionType == "FOCUS" && date(it.timestampMillis) in week }
        .groupingBy { date(it.timestampMillis) }.fold(0) { acc, row -> acc + row.durationMinutes }
    var detail by rememberSaveable { mutableStateOf<String?>(null) }
    var showExam by remember { mutableStateOf(false) }
    val scroll = rememberScrollState()
    detail?.let(plansPreviews::get)?.let { preview ->
        FeaturePreviewPane(preview) { detail = null }
        return
    }
    if (detail == "weekly" || detail == "today") {
        androidx.activity.compose.BackHandler { detail = null }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            TextButton(onClick = { detail = null }) { Text("رجوع", fontFamily = AppFontFamily) }
            if (detail == "weekly") WeekPanel(week, focusPerDay)
            else {
                StudySectionTitle("كل حاجة النهارده")
                ReferencePanel {
                    ReferenceCopy("تركيز النهارده: ${focusPerDay[today] ?: 0} دقيقة")
                    ReferenceCopy("مهام النهارده: ${todaysTasks.count { it.isCompleted }} من ${todaysTasks.size}")
                    ReferenceButton("افتح مهامي", { onNavigate("tasks") })
                    ReferenceButton("افتح الجدول", { onNavigate("schedule") })
                }
            }
        }
        return
    }
    val select: (StudyCard) -> Unit = { card ->
        when {
            card.id == "exam_countdown" -> showExam = true
            card.route != null -> onNavigate(card.route)
            else -> detail = card.id
        }
    }
    Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(horizontal = 16.dp)
        .testTag("home_plans_content"), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        ReferencePanel {
            ReferenceCopy("الميدتيرم والفاينال")
            StudySectionTitle(upcoming.firstOrNull()?.examTitle ?: "ضيف مواعيد امتحاناتك")
            upcoming.firstOrNull()?.let { exam ->
                ReferenceCopy(DateFormat.getDateInstance(DateFormat.MEDIUM, Locale.forLanguageTag("ar-EG")).format(Date(exam.examTimestampMillis)))
            } ?: ReferenceCopy("وهنعدّ لك الأيام لحد ما ييجي الامتحان")
            ReferenceButton("حط ميعاد امتحان", { showExam = true }, Modifier.fillMaxWidth())
            HorizontalDivider()
            ReferenceCopy("إنجاز مهام النهارده: ${todaysTasks.count { it.isCompleted }} من ${todaysTasks.size}")
            LinearProgressIndicator(progress = { if (todaysTasks.isEmpty()) 0f else todaysTasks.count { it.isCompleted }.toFloat() / todaysTasks.size },
                modifier = Modifier.fillMaxWidth())
        }
        // رن ٤٦: كارت «رفيق المذاكرة» كان بيفتح شاشة فاضية (الميزة نفسها
        // لسه مش موجودة). زر بيوصّل لصفحة فاضية أسوأ من مفيش زر — مخفي
        // لحد ما الميزة تتحقق.
        if (false) {
            ReferencePanel(color = MaterialTheme.colorScheme.tertiaryContainer) {
                StudySectionTitle("رفيق المذاكرة")
                ReferenceCopy("يلا نذاكر سوا؟ · معاينة")
                ReferenceButton("ابدأ معاه", { detail = "buddy" })
            }
        }
        StudyCardGrid(listOf(
            StudyCard("better_self", "نسخة أفضل", "أحسن من امبارح", Icons.Default.Spa, PastelMint, EmeraldPrimary),
            StudyCard("notes", "ملاحظاتي", "اكتب اللي في بالك", Icons.Default.EditNote, PastelCyan, PlansTealPrimary, "notes"),
        ), 2, select)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            StudySectionTitle("مهام النهارده")
            TextButton(onClick = { onNavigate("tasks") }) { Text("مهامي", fontFamily = AppFontFamily) }
        }
        ReferencePanel(color = MaterialTheme.colorScheme.secondaryContainer) {
            if (todaysTasks.isEmpty()) {
                StudySectionTitle("مفيش مهام النهارده")
                ReferenceCopy("رتّب يومك من مهامي.")
            } else todaysTasks.take(3).forEach { task ->
                ReferenceCopy(if (task.isCompleted) "تم: ${task.title}" else task.title)
            }
            ReferenceButton("ضيف مهمة", { onNavigate("tasks") }, Modifier.fillMaxWidth())
        }
        StudyCardGrid(listOf(
            StudyCard("review_today", "مراجعة اليوم", "افتح بطاقات المراجعة", Icons.Default.Refresh, PastelMint, EmeraldPrimary, "flashcards"),
            StudyCard("focus_plan", "مؤقت المذاكرة", "ابدأ جلسة تركيز", Icons.Default.Timer, PastelPurple, VibrantPurple, "pomodoro"),
        ), 2, select)
        WeekPanel(week, focusPerDay)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            StudySectionTitle("نظّم مذاكرتك")
            TextButton(onClick = { onNavigate("schedule") }) { Text("الجدول الأسبوعي", fontFamily = AppFontFamily) }
        }
        StudyCardGrid(planning, 4, select)
        TextButton(onClick = onOpenDrawer) { Text("قائمة التطبيق", fontFamily = AppFontFamily) }
        Spacer(Modifier.height(10.dp))
    }
    if (showExam) ExamCountdownManagerDialog(
        exams = upcoming,
        onAddExam = { title, at, location -> viewModel.addExamCountdown(title, at, location) },
        onDeleteExam = viewModel::deleteExamCountdown,
        onOpenSchedule = { showExam = false; onNavigate("schedule") },
        onDismiss = { showExam = false },
    )
}

@Composable
private fun WeekPanel(week: List<LocalDate>, focus: Map<LocalDate, Int>) {
    StudySectionTitle("مذاكرتك آخر ٧ أيام")
    val maxMinutes = (focus.values.maxOrNull() ?: 0).coerceAtLeast(1)
    ReferencePanel {
        ReferenceCopy(if (focus.isEmpty()) "ابدأ المؤقت ودقايق المذاكرة هتظهر هنا يوم بيوم." else "إجمالي التركيز: ${focus.values.sum()} دقيقة")
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            week.forEach { day ->
                val minutes = focus[day] ?: 0
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(day.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.forLanguageTag("ar-EG")),
                        fontFamily = AppFontFamily, fontSize = 9.sp, fontWeight = FontWeight.Medium)
                    Text("$minutes", fontFamily = AppFontFamily, fontSize = 10.sp)
                    LinearProgressIndicator(progress = { minutes.toFloat() / maxMinutes }, modifier = Modifier.fillMaxWidth())
                }
            }
        }
    }
}
