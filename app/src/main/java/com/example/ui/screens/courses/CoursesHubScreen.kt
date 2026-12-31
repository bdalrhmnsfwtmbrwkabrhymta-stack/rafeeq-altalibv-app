package com.example.ui.screens.courses

import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Assignment
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.TrendingUp
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.domain.computer.ComputerCurriculum
import com.example.domain.english.EnglishPlacementTestData
import com.example.ui.screens.home.ReferenceButton
import com.example.ui.screens.home.ReferenceCopy
import com.example.ui.screens.home.ReferencePanel
import com.example.ui.screens.home.StudyCard
import com.example.ui.screens.home.StudyCardGrid
import com.example.ui.screens.home.StudySectionTitle
import com.example.ui.theme.AlexandriaFontFamily
import com.example.ui.theme.BackgroundLight
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.GamesCrimsonPrimary
import com.example.ui.theme.LibraryBluePrimary
import com.example.ui.theme.PastelBlue
import com.example.ui.theme.PastelCyan
import com.example.ui.theme.PastelMint
import com.example.ui.theme.PastelPink
import com.example.ui.theme.PastelPurple
import com.example.ui.theme.PastelYellow
import com.example.ui.theme.PlansTealPrimary
import com.example.ui.theme.ToolsOrangePrimary
import com.example.ui.theme.VibrantPurple
import kotlinx.coroutines.launch

/**
 * «دوراتي» بنفس نظام شاشة «خطتي»: بانل أبيض بعنوان وتقدّم، بانل ملوّن بكارت،
 * مربّعين بستايل واحد، وعناوين أقسام مع شبكة أدوات ٤×٢.
 */
private data class CourseEntry(
    val id: String,
    val titleAr: String,
    val subtitleAr: String,
    val route: String,
    val accent: Color,
    val tint: Color,
    val progressFraction: Float?,
    val progressLabelAr: String?
)

@Composable
private fun SectionBadge(text: String, background: Color, contentColor: Color) {
    Surface(shape = RoundedCornerShape(999.dp), color = background) {
        Text(
            text = text,
            fontFamily = AlexandriaFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 10.5.sp,
            color = contentColor,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
        )
    }
}

@Composable
fun CoursesHubScreen(
    onNavigateBack: () -> Unit = {},
    onOpenCourse: (String) -> Unit = {}
) {
    val context = LocalContext.current
    val englishPercent = remember(context) {
        runCatching { EnglishPlacementTestData.getSavedOverallPercentage(context) }.getOrDefault(0)
    }
    val computerUnits = remember { ComputerCurriculum.totalUnits() }
    val computerLessons = remember { ComputerCurriculum.totalLessons() }

    val scroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    var coursesSectionY by remember { mutableStateOf(0f) }
    var toolsSectionY by remember { mutableStateOf(0f) }

    val courses = listOf(
        CourseEntry(
            id = "english",
            titleAr = "الإنجليزي",
            subtitleAr = "المستوى، النطق، القواعد والقاموس",
            route = "english_learning",
            accent = LibraryBluePrimary,
            tint = PastelBlue,
            progressFraction = if (englishPercent > 0) englishPercent / 100f else null,
            progressLabelAr = if (englishPercent > 0) "تقدمك $englishPercent٪" else "لسه مبدأتش"
        ),
        CourseEntry(
            id = "computer",
            titleAr = "الكمبيوتر",
            subtitleAr = "$computerUnits وحدات و$computerLessons درس من الصفر",
            route = "computer_learning",
            accent = EmeraldPrimary,
            tint = PastelMint,
            progressFraction = null,
            progressLabelAr = "من أول درس"
        )
    )

    val courseTools = listOf(
        StudyCard("course_path", "مسار الدروس", "", Icons.Default.MenuBook, PastelBlue, LibraryBluePrimary, "english_learning"),
        StudyCard("course_grammar", "القواعد", "", Icons.Default.List, PastelMint, EmeraldPrimary, "english_learning"),
        StudyCard("course_dictionary", "القاموس", "", Icons.Default.Search, PastelCyan, PlansTealPrimary, "dictionary"),
        StudyCard("course_speech", "النطق", "", Icons.Default.Mic, PastelPurple, VibrantPurple, "english_learning"),
        StudyCard("course_test", "الاختبار", "", Icons.Default.Assignment, PastelYellow, ToolsOrangePrimary, "english_learning"),
        StudyCard("course_review", "المراجعة", "", Icons.Default.Refresh, PastelMint, EmeraldPrimary, "flashcards"),
        StudyCard("course_progress", "تقدمي", "", Icons.Default.TrendingUp, PastelBlue, LibraryBluePrimary, "english_learning"),
        StudyCard("course_plan", "خطة الكورس", "", Icons.Default.CalendarMonth, PastelPink, GamesCrimsonPrimary, "english_learning")
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(BackgroundLight)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .verticalScroll(scroll)
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .testTag("courses_hub_screen"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // شريط علوي بسيط
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onNavigateBack,
                modifier = Modifier.testTag("courses_back")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "رجوع",
                    tint = Color(0xFF0F172A)
                )
            }
            Text(
                text = "دوراتي",
                fontFamily = AlexandriaFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 19.sp,
                color = Color(0xFF0F172A),
                textAlign = TextAlign.Center,
                modifier = Modifier.weight(1f)
            )
            Spacer(Modifier.width(40.dp))
        }

        // 1) البانل الأبيض: الحالة والتقدّم
        ReferencePanel {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    SectionBadge("دوراتي", PastelBlue, LibraryBluePrimary)
                    Text(
                        text = "كمّل من حيث وقفت",
                        fontFamily = AlexandriaFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 19.sp,
                        color = Color(0xFF0F172A)
                    )
                    ReferenceCopy("الإنجليزي والكمبيوتر، درس ورا درس.")
                }
                Box(
                    modifier = Modifier
                        .size(62.dp)
                        .background(Color(0xFFFEF3C7), RoundedCornerShape(18.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.School,
                        contentDescription = null,
                        tint = Color(0xFFB45309),
                        modifier = Modifier.size(26.dp)
                    )
                }
            }
            ReferenceCopy(
                if (englishPercent > 0) "تقدمك في الكورسات: $englishPercent٪"
                else "لسه مبدأتش، افتح أي كورس وابدأ من أول درس."
            )
            LinearProgressIndicator(
                progress = { if (englishPercent > 0) englishPercent / 100f else 0f },
                modifier = Modifier.fillMaxWidth()
            )
        }

        // 2) البانل الملوّن: الكورس الحالي
        ReferencePanel(color = PastelYellow) {
            SectionBadge("الكورس الحالي", Color(0xFFFDE68A), Color(0xFF92400E))
            Text(
                text = "الإنجليزي — مسار A1",
                fontFamily = AlexandriaFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 19.sp,
                color = Color(0xFF0F172A)
            )
            ReferenceCopy("النطق والقواعد والقاموس في درس واحد.")
            ReferenceButton(
                label = "كمّل الدرس",
                onClick = { onOpenCourse("english_learning") },
                modifier = Modifier.testTag("courses_continue_lesson")
            )
        }

        // 3) مربّعين
        StudyCardGrid(
            cards = listOf(
                StudyCard("courses_computer", "الكمبيوتر", "$computerUnits وحدات من الصفر", Icons.Default.Computer, PastelMint, EmeraldPrimary, "computer_learning"),
                StudyCard("courses_notes", "ملاحظاتي", "اكتب اللي في بالك", Icons.Default.EditNote, PastelCyan, PlansTealPrimary, "notes")
            ),
            columns = 2,
            onCard = { card -> card.route?.let(onOpenCourse) }
        )

        // 4) كورساتي
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            StudySectionTitle("كورساتي")
            TextButton(onClick = { scope.launch { scroll.animateScrollTo(coursesSectionY.toInt()) } }) {
                Text("الكل", fontFamily = AlexandriaFontFamily, fontSize = 12.sp, color = LibraryBluePrimary)
            }
        }

        Column(modifier = Modifier.onGloballyPositioned { coursesSectionY = it.positionInParent().y }) {
            ReferencePanel {
                courses.forEachIndexed { index, course ->
                    if (index > 0) {
                        Spacer(Modifier.height(1.dp).fillMaxWidth().background(Color(0xFFE2E8F0)))
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                            .testTag("course_card_${course.id}"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .background(course.tint, RoundedCornerShape(14.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (course.id == "english") Icons.Default.School else Icons.Default.Computer,
                                contentDescription = null,
                                tint = course.accent,
                                modifier = Modifier.size(21.dp)
                            )
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Text(
                                text = course.titleAr,
                                fontFamily = AlexandriaFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.5.sp,
                                color = Color(0xFF0F172A)
                            )
                            ReferenceCopy(course.progressLabelAr ?: course.subtitleAr)
                            val fraction = course.progressFraction
                            if (fraction != null) {
                                LinearProgressIndicator(
                                    progress = { fraction },
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                        IconButton(
                            onClick = { onOpenCourse(course.route) },
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                contentDescription = "فتح ${course.titleAr}",
                                tint = Color(0xFF94A3B8)
                            )
                        }
                    }
                }
            }
        }

        // 5) أدوات الكورس
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            StudySectionTitle("أدوات الكورس")
            TextButton(onClick = { scope.launch { scroll.animateScrollTo(toolsSectionY.toInt()) } }) {
                Text("الكل", fontFamily = AlexandriaFontFamily, fontSize = 12.sp, color = LibraryBluePrimary)
            }
        }

        Column(modifier = Modifier.onGloballyPositioned { toolsSectionY = it.positionInParent().y }) {
            ReferencePanel {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    courseTools.chunked(4).forEach { row ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            row.forEach { card ->
                                CourseToolTile(
                                    card = card,
                                    modifier = Modifier.weight(1f),
                                    onClick = { card.route?.let(onOpenCourse) }
                                )
                            }
                            repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(6.dp))
    }
}

@Composable
private fun CourseToolTile(card: StudyCard, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 6.dp)
            .testTag("course_tool_${card.id}"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .background(card.tint, RoundedCornerShape(15.dp)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = card.icon,
                contentDescription = null,
                tint = card.accent,
                modifier = Modifier.size(21.dp)
            )
        }
        Text(
            text = card.title,
            fontFamily = AlexandriaFontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 10.5.sp,
            lineHeight = 14.sp,
            color = Color(0xFF0F172A),
            textAlign = TextAlign.Center,
            maxLines = 2
        )
    }
}
