package com.example.ui.screens.home

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.*

internal data class StudyCard(
    val id: String,
    val title: String,
    val description: String,
    val icon: ImageVector,
    val tint: Color,
    val accent: Color,
    val route: String? = null,
)

@Composable
internal fun StudySectionTitle(title: String, modifier: Modifier = Modifier) {
    Text(title, modifier, fontFamily = AppFontFamily, fontWeight = FontWeight.Bold,
        fontSize = 18.sp, color = MaterialTheme.colorScheme.onSurface)
}

@Composable
internal fun StudyCardView(card: StudyCard, onClick: () -> Unit, modifier: Modifier = Modifier, wide: Boolean = false) {
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.2f
    val surface = MaterialTheme.colorScheme.surface
    Surface(onClick = onClick, modifier = modifier.testTag("study_card_${card.id}"),
        shape = RoundedCornerShape(22.dp), color = if (dark) surface else card.tint) {
        val icon: @Composable () -> Unit = {
            Surface(color = if (dark) MaterialTheme.colorScheme.surfaceVariant else Color.White, shape = RoundedCornerShape(14.dp)) {
                Icon(card.icon, null, Modifier.padding(10.dp).size(21.dp),
                    tint = if (dark) MaterialTheme.colorScheme.onSurface else card.accent)
            }
        }
        val labels: @Composable (TextAlign) -> Unit = { align ->
            Text(card.title, fontFamily = AppFontFamily, fontWeight = FontWeight.Bold,
                fontSize = 14.sp, textAlign = align, color = MaterialTheme.colorScheme.onSurface)
            if (card.description.isNotEmpty()) Text(card.description,
                fontFamily = AppFontFamily, fontSize = 11.sp, lineHeight = 16.sp,
                textAlign = align, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (wide) Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            icon()
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) { labels(TextAlign.Start) }
        } else Column(Modifier.fillMaxWidth().heightIn(min = 105.dp).padding(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterVertically)) {
            icon()
            labels(TextAlign.Center)
        }
    }
}

@Composable
internal fun StudyCardGrid(cards: List<StudyCard>, columns: Int, onCard: (StudyCard) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        cards.chunked(columns).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                row.forEach { card -> StudyCardView(card, { onCard(card) }, Modifier.weight(1f)) }
                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
internal fun InterfaceOnlyDialog(card: StudyCard?, onDismiss: () -> Unit) {
    if (card == null) return
    AlertDialog(onDismissRequest = onDismiss,
        icon = { Icon(card.icon, null) },
        title = { Text(card.title, fontFamily = AppFontFamily) },
        text = { Text("دي معاينة للواجهة. الميزة نفسها لسه مش متاحة.", fontFamily = AppFontFamily) },
        confirmButton = { TextButton(onClick = onDismiss) { Text("رجوع", fontFamily = AppFontFamily) } })
}

private val homeSections = listOf(
    StudyCard("understand", "الشرح والفهم", "اسأل فهيم عن أي جزء في المادة", Icons.Default.Lightbulb, PastelMint, EmeraldPrimary, "ai"),
    StudyCard("book", "درب على كتابك", "ارفع كتابك وقسّمه دروس", Icons.Default.MenuBook, PastelBlue, LibraryBluePrimary, "book_trainer"),
    StudyCard("exams", "الامتحانات والشيتات", "اتدرّب مع محاكي الامتحان", Icons.Default.Assignment, PastelPink, GamesCrimsonPrimary, "exam_simulator"),
    StudyCard("lectures", "محاضراتي", "سجّل المحاضرة وحوّلها نص وذاكر منها", Icons.Default.Mic, PastelCyan, PlansTealPrimary, "lectures_section"),
    StudyCard("summary", "التلخيص والمراجعة", "لخّص النص من الصور", Icons.Default.Summarize, PastelBlue, LibraryBluePrimary, "image_ocr_summary"),
    StudyCard("research", "البحث والمشاريع", "معاينة القسم", Icons.Default.ManageSearch, PastelYellow, ToolsOrangePrimary),
    StudyCard("review", "الحفظ والمراجعة", "راجع باستخدام البطاقات", Icons.Default.Style, PastelPurple, VibrantPurple, "flashcards"),
    StudyCard("studio", "استوديو المادة", "اقرأ ملفات المادة وذاكر منها", Icons.Default.SmartDisplay, PastelPurple, VibrantPurple, "pdf_studio"),
)

@Composable
fun HomeStudySections(onNavigate: (String) -> Unit) {
    var preview by remember { mutableStateOf<StudyCard?>(null) }
    val select: (StudyCard) -> Unit = { card -> card.route?.let(onNavigate) ?: run { preview = card } }
    Column(Modifier.fillMaxWidth().testTag("home_study_sections"), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        StudySectionTitle("الأقسام")
        StudyCardGrid(homeSections, 2, select)
        val islamiyat = StudyCard("islamiyat", "الإسلاميات", "صلاتك ووردك في مكان واحد", Icons.Default.Mosque,
            PastelMint, EmeraldPrimary, "prayer")
        StudyCardView(islamiyat, { select(islamiyat) }, Modifier.fillMaxWidth(), wide = true)
        val courses = StudyCard("courses", "الدورات", "كورسات خطوة بخطوة", Icons.Default.School,
            PastelBlue, LibraryBluePrimary, "courses")
        val lab = StudyCard("lab", "المعمل", "معاينة القسم", Icons.Default.Science, PastelMint, EmeraldPrimary)
        StudyCardView(courses, { select(courses) }, Modifier.fillMaxWidth(), wide = true)
        StudyCardView(lab, { select(lab) }, Modifier.fillMaxWidth(), wide = true)
    }
    InterfaceOnlyDialog(preview) { preview = null }
}
