package com.example.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.studytools.files.FileToolItem
import com.example.studytools.files.StudyFileToolsScreen
import com.example.studytools.timer.StudyTimerCoordinator
import com.example.studytools.timer.StudyTimerForegroundService
import com.example.studytools.timer.StudyTimerPhase
import com.example.ui.MainViewModel
import com.example.ui.screens.home.*
import com.example.ui.theme.*
import java.util.Locale
import com.example.data.prayer.arabicDigits

private val learning = listOf(
    StudyCard("explain_pdf", "حدد واشرح PDF", "حدد الجزء ويتشرح لك", Icons.Default.PictureAsPdf, PastelPurple, VibrantPurple),
    StudyCard("cover_recall", "غطي وافتكر", "غطي النص وجرّب تفتكره", Icons.Default.VisibilityOff, PastelMint, EmeraldPrimary),
    StudyCard("vocabulary", "حفظ الكلمات", "اتدرّب على الكلمات", Icons.Default.Translate, PastelBlue, LibraryBluePrimary, "english_learning"),
    StudyCard("essay", "التدريب على المقالي", "اكتب إجابتك وراجعها", Icons.Default.FormatListNumbered, PastelPink, GamesCrimsonPrimary),
)
private val language = listOf(
    StudyCard("translator", "الترجمة", "من العربي للإنجليزي والعكس", Icons.Default.Translate, PastelBlue, LibraryBluePrimary, "study_translator"),
    StudyCard("dictionary", "قاموس الكلمات", "معنى الكلمة ونطقها", Icons.Default.Book, PastelCyan, PlansTealPrimary, "study_dictionary"),
    StudyCard("grammar", "الإعراب", "خطوة بخطوة", Icons.Default.Spellcheck, PastelPink, GamesCrimsonPrimary, "study_irab"),
)
private val calculation = listOf(
    StudyCard("calculator", "الآلة الحاسبة العلمية", "حاسبة علمية", Icons.Default.Calculate, PastelYellow, ToolsOrangePrimary, "calculator"),
    StudyCard("inheritance", "حاسبة المواريث", "حساب نصيب كل وارث", Icons.Default.Balance, PastelYellow, ToolsOrangePrimary, "study_inheritance"),
)
private val fileOrder = listOf(
    FileToolItem.MERGE_PDF, FileToolItem.SPLIT_PDF, FileToolItem.EXTRACT_PAGES_PDF,
    FileToolItem.COMPRESS_PDF, FileToolItem.WATERMARK_PDF, FileToolItem.IMAGES_TO_PDF,
    FileToolItem.PDF_TO_IMAGES, FileToolItem.MERGE_IMAGES_AND_PDF, FileToolItem.BOARD_ENHANCE,
    FileToolItem.REMOVE_BG, FileToolItem.BARCODE_READER, FileToolItem.BARCODE_GENERATOR,
)

@Composable
fun ToolsScreen(
    viewModel: MainViewModel,
    onNavigate: (String) -> Unit,
    onOpenDrawer: () -> Unit,
) {
    var fileTool by rememberSaveable { mutableStateOf<String?>(null) }
    var preview by remember { mutableStateOf<StudyCard?>(null) }
    val scroll = rememberScrollState()
    if (fileTool != null) {
        StudyFileToolsScreen(viewModel, { fileTool = null }, initialToolId = fileTool, backToCaller = true)
        return
    }
    val select: (StudyCard) -> Unit = { card -> card.route?.let(onNavigate) ?: run { preview = card } }
    val scan = StudyCard("scan", "صور الورق PDF", "حوّل صور الورق لملف", Icons.Default.DocumentScanner,
        PastelBlue, LibraryBluePrimary, "study_scanner")
    val lock = StudyCard("focus_lock", "اقفل تليفونك", "وأنت بتذاكر", Icons.Default.PhoneAndroid,
        PastelMint, EmeraldPrimary, "study_timer")
    val context = LocalContext.current
    val profile by viewModel.firebaseUser.collectAsState()
    val recent = remember(profile?.uid) { RecentStudyScreen.last(context, profile?.uid ?: "guest") }
    val resume = StudyCard("resume", "كمّل آخر حاجة فتحتها", recent?.second ?: "لسه مفيش نشاط محفوظ هنا", Icons.Default.PlayArrow,
        PastelBlue, LibraryBluePrimary, recent?.first)
    Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(horizontal = 16.dp)
        .testTag("home_tools_content"), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        StudyCardView(resume, { select(resume) }, Modifier.fillMaxWidth(), wide = true)
        ToolsFocusCard(viewModel, lock, select)
        StudySectionTitle("افهم واحفظ")
        StudyCardGrid(learning, 2, select)
        StudySectionTitle("اللغة")
        StudyCardGrid(language, 3, select)
        StudySectionTitle("الحساب")
        StudyCardGrid(calculation, 2, select)
        StudySectionTitle("الملفات")
        StudyCardView(scan, { select(scan) }, Modifier.fillMaxWidth(), wide = true)
        Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surface,
            tonalElevation = 1.dp, modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically) {
                    StudySectionTitle("أدوات الـPDF")
                    Text("١٢ أداة", fontFamily = AppFontFamily, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                StudyCardGrid(fileOrder.map { StudyCard(it.id, it.titleAr, "", it.icon, PastelPink, GamesCrimsonPrimary) }, 3) {
                    fileTool = it.id
                }
            }
        }
        StudySectionTitle("أدوات أخرى")
        StudyCardGrid(listOf(
            StudyCard("gpa", "المعدل والوحدات", "النسبة وتحويل الوحدات", Icons.Default.Calculate, PastelBlue, LibraryBluePrimary, "study_gpa"),
            StudyCard("whiteboard", "السبورة التفاعلية", "ارسم واكتب", Icons.Default.Brush, PastelPurple, VibrantPurple, "whiteboard"),
            StudyCard("traditional_grammar", "دليل الإعراب", "القواعد والأمثلة", Icons.Default.MenuBook, PastelPink, GamesCrimsonPrimary, "irab"),
            StudyCard("documents", "المستندات", "ملفاتك ومذكراتك", Icons.Default.Folder, PastelCyan, PlansTealPrimary, "documents"),
        ), 2, select)
        TextButton(onClick = onOpenDrawer, modifier = Modifier.testTag("tools_open_drawer_button")) {
            Text("قائمة التطبيق", fontFamily = AppFontFamily)
        }
        Spacer(Modifier.height(12.dp))
    }
    InterfaceOnlyDialog(preview) { preview = null }
}

@Composable
private fun ToolsFocusCard(viewModel: MainViewModel, lock: StudyCard, select: (StudyCard) -> Unit) {
    val context = LocalContext.current
    val timer by StudyTimerCoordinator.snapshot.collectAsState()
    val logs by viewModel.pomodoroLogs.collectAsState()
    val week = System.currentTimeMillis() - 7 * 86_400_000L
    val sessions = logs.count { it.timestampMillis >= week && it.sessionType == "FOCUS" }
    val time = if (timer.mode.isCountUp) timer.elapsedSeconds else timer.remainingSeconds
    LaunchedEffect(timer.pendingCompletedMinutesToLog) {
        if (timer.pendingCompletedMinutesToLog > 0) {
            val minutes = StudyTimerCoordinator.consumePendingLoggedMinutes()
            if (minutes > 0) viewModel.logPomodoroSession(durationMinutes = minutes, subjectName = timer.subjectLabel, sessionType = "FOCUS")
        }
    }
    Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically) {
                StudySectionTitle("التركيز")
                Text(if (sessions == 0) "لسه مفيش جلسات الأسبوع ده" else "جلسات الأسبوع: $sessions",
                    fontFamily = AppFontFamily, fontSize = 11.sp)
            }
            StudyCardView(lock, { select(lock) }, Modifier.fillMaxWidth(), wide = true)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Box(Modifier.size(86.dp), contentAlignment = Alignment.Center) {
                    val remaining = if (timer.totalTargetSeconds > 0) (timer.remainingSeconds.toFloat() / timer.totalTargetSeconds).coerceIn(0f, 1f) else 0f
                    CircularProgressIndicator(progress = { remaining }, modifier = Modifier.fillMaxSize())
                    Text(arabicDigits(String.format(Locale.US, "%02d:%02d", time / 60, time % 60)),
                        fontFamily = AppFontFamily, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                }
                Column(Modifier.weight(1f)) {
                    StudySectionTitle("مؤقت المذاكرة")
                    listOf(listOf(25, 15), listOf(50, 5)).forEach { group ->
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            group.forEach { minutes ->
                                FilterChip(
                                    selected = timer.totalTargetSeconds == minutes * 60 && (timer.phase == StudyTimerPhase.BREAK) == (minutes == 5),
                                    onClick = { StudyTimerCoordinator.selectQuickPreset(minutes, isBreak = minutes == 5) },
                                    enabled = !timer.isRunning,
                                    label = { Text(if (minutes == 5) "راحة ٥ د" else "$minutes د", fontFamily = AppFontFamily, fontSize = 10.sp) },
                                )
                            }
                        }
                    }
                }
            }
            Button(onClick = {
                if (timer.isRunning) StudyTimerForegroundService.pause(context)
                else StudyTimerForegroundService.startOrResume(context)
            }, modifier = Modifier.fillMaxWidth().testTag("tools_focus_toggle")) {
                Text(when {
                    timer.isRunning -> "وقّف المؤقت مؤقتًا"
                    timer.phase == StudyTimerPhase.BREAK -> "ابدأ الاستراحة"
                    else -> "ابدأ جلسة تركيز"
                }, fontFamily = AppFontFamily)
            }
        }
    }
}
