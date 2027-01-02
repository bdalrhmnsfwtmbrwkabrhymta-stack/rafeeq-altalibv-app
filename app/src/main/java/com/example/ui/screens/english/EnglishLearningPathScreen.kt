package com.example.ui.screens.english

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.domain.english.A1Lesson
import com.example.domain.english.A1Unit
import com.example.domain.english.EnglishA1Curriculum
import com.example.domain.english.EnglishProgressRepository
import com.example.data.prayer.arabicDigits

/**
 * مسار التعلم في قسم الإنجليزية.
 *
 * كل وحدة وكل درس في الشاشة دي موجودين فعلًا في منهج A1 (EnglishA1Curriculum)،
 * والضغط على درس بيفتح الدرس نفسه. الأرقام كلها محسوبة من الدروس المخلّصة
 * المحفوظة على السيرفر، مفيش نسبة مزينة ولا وحدة ملهاش محتوى.
 */

private val Ink = Color(0xFF1E1B4B)
private val Muted = Color(0xFF64748B)
private val Accent = Color(0xFF7C5CFC)
private val AccentSoft = Color(0xFFEDE9FE)
private val DoneGreen = Color(0xFF0F7A54)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EnglishLearningPathScreen(
    onNavigateBack: () -> Unit,
    onOpenLesson: (String) -> Unit,
    onStartPlacementTest: () -> Unit
) {
    val context = LocalContext.current
    val repository = remember(context) { EnglishProgressRepository(context) }
    var completedIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var loading by remember { mutableStateOf(true) }
    var expandedUnitId by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        val profile = repository.loadProfile()
        completedIds = profile?.completedLessonIds?.toSet() ?: emptySet()
        loading = false
    }

    val units = EnglishA1Curriculum.UNITS
    val totalLessons = units.sumOf { it.lessons.size }
    val doneLessons = units.sumOf { unit -> unit.lessons.count { it.id in completedIds } }
    val nextLesson = units.flatMap { it.lessons }.firstOrNull { it.id !in completedIds }

    val purpleGradient = Brush.verticalGradient(
        colors = listOf(Color(0xFFF9F7FF), Color(0xFFF4F0FF), Color(0xFFFFFFFF))
    )

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Text(
                            text = "مسار التعلم",
                            fontSize = 19.sp,
                            fontWeight = FontWeight.Black,
                            color = Ink,
                            modifier = Modifier.padding(end = 40.dp)
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "رجوع",
                            tint = Ink
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color(0xFFF9F7FF))
            )
        }
    ) { paddingValues ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .background(purpleGradient)
                .padding(paddingValues)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(top = 8.dp, bottom = 32.dp)
        ) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = Color.White),
                    shape = RoundedCornerShape(18.dp),
                    border = BorderStroke(1.dp, Color(0xFFE2E8F0))
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = "مستوى A1",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = Accent
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = if (loading) "بجيب تقدمك..." else "خلصت $doneLessons من $totalLessons درس",
                            fontSize = 19.sp,
                            lineHeight = 30.sp,
                            fontWeight = FontWeight.Black,
                            color = Ink
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        LinearProgressIndicator(
                            progress = { if (totalLessons == 0) 0f else doneLessons.toFloat() / totalLessons },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(3.dp)),
                            color = Accent,
                            trackColor = AccentSoft
                        )
                    }
                }
            }

            if (nextLesson != null) {
                item {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onOpenLesson(nextLesson.id) },
                        colors = CardDefaults.cardColors(containerColor = Color.White),
                        shape = RoundedCornerShape(18.dp),
                        border = BorderStroke(1.dp, Accent)
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Text(
                                text = "كمّل من هنا",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = Accent
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = nextLesson.title,
                                fontSize = 18.sp,
                                lineHeight = 28.sp,
                                fontWeight = FontWeight.Bold,
                                color = Ink
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "${nextLesson.minutes} دقايق • ${arabicDigits(nextLesson.slides.size)} خطوات",
                                fontSize = 13.sp,
                                lineHeight = 22.sp,
                                color = Muted
                            )
                        }
                    }
                }
            }

            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color(0xFF0F766E))
                        .clickable { onStartPlacementTest() }
                        .padding(vertical = 13.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "اختبار تحديد المستوى",
                        color = Color.White,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            item {
                Text(
                    text = "الوحدات",
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Black,
                    color = Ink,
                    modifier = Modifier.padding(top = 6.dp, bottom = 2.dp)
                )
            }

            items(units.size) { index ->
                val unit = units[index]
                UnitCard(
                    unit = unit,
                    completedIds = completedIds,
                    expanded = expandedUnitId == unit.id,
                    onToggle = {
                        expandedUnitId = if (expandedUnitId == unit.id) null else unit.id
                    },
                    onOpenLesson = onOpenLesson
                )
            }
        }
    }
}

@Composable
private fun UnitCard(
    unit: A1Unit,
    completedIds: Set<String>,
    expanded: Boolean,
    onToggle: () -> Unit,
    onOpenLesson: (String) -> Unit
) {
    val done = unit.lessons.count { it.id in completedIds }
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onToggle() },
        colors = CardDefaults.cardColors(containerColor = Color.White),
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, Color(0xFFE2E8F0))
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = unit.title,
                        fontSize = 17.sp,
                        lineHeight = 28.sp,
                        fontWeight = FontWeight.Bold,
                        color = Ink
                    )
                    Text(
                        text = unit.summaryArabic,
                        fontSize = 13.sp,
                        lineHeight = 22.sp,
                        color = Muted
                    )
                    Text(
                        text = "$done من ${arabicDigits(unit.lessons.size)} درس",
                        fontSize = 12.5.sp,
                        lineHeight = 20.sp,
                        color = if (done == unit.lessons.size) DoneGreen else Muted,
                        fontWeight = FontWeight.Bold
                    )
                }
                Icon(
                    imageVector = if (expanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                    contentDescription = null,
                    tint = Muted
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            LinearProgressIndicator(
                progress = { if (unit.lessons.isEmpty()) 0f else done.toFloat() / unit.lessons.size },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp)),
                color = DoneGreen,
                trackColor = AccentSoft
            )
            if (expanded) {
                Spacer(modifier = Modifier.height(10.dp))
                unit.lessons.forEach { lesson ->
                    LessonRow(
                        lesson = lesson,
                        isDone = lesson.id in completedIds,
                        onClick = { onOpenLesson(lesson.id) }
                    )
                }
            }
        }
    }
}

@Composable
private fun LessonRow(lesson: A1Lesson, isDone: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable { onClick() }
            .padding(vertical = 9.dp, horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(26.dp)
                .clip(RoundedCornerShape(13.dp))
                .background(if (isDone) DoneGreen else AccentSoft),
            contentAlignment = Alignment.Center
        ) {
            if (isDone) {
                Icon(
                    imageVector = Icons.Default.CheckCircle,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(16.dp)
                )
            } else {
                Icon(
                    imageVector = Icons.Default.PlayArrow,
                    contentDescription = null,
                    tint = Accent,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
        Spacer(modifier = Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = lesson.title,
                fontSize = 15.5.sp,
                lineHeight = 26.sp,
                color = Ink
            )
            Text(
                text = "${lesson.minutes} دقايق • ${arabicDigits(lesson.slides.size)} خطوات",
                fontSize = 12.sp,
                lineHeight = 20.sp,
                color = Muted
            )
        }
    }
}
