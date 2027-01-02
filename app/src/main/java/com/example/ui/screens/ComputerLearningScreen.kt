package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Laptop
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.domain.computer.ComputerCurriculum
import com.example.domain.computer.ComputerLesson
import com.example.domain.computer.ComputerVideo
import com.example.domain.computer.ComputerProfile
import com.example.domain.computer.ComputerPlacementResult
import com.example.domain.computer.ComputerPlacementTestData
import com.example.domain.computer.ComputerProgressRepository
import com.example.domain.computer.ComputerUnit
import com.example.ui.theme.AlexandriaFontFamily
import com.example.ui.theme.LibraryBlueDark
import com.example.ui.theme.LibraryBlueLight
import com.example.ui.theme.LibraryBluePrimary
import com.example.ui.theme.VibrantEmerald
import com.example.ui.theme.VibrantRoyalBlue
import kotlinx.coroutines.launch
import com.example.data.prayer.arabicDigits

/**
 * قسم تعلم الحاسوب: صفحة الكورس + ورقة الدرس.
 *
 * كل رقم في الشاشة جاي من محتوى الكورس نفسه أو من صف محفوظ فعلًا في Firestore
 * (users/{uid}/computer/profile). مفيش أرقام مزينة ولا أزرار من غير وظيفة.
 */

private val CourseNavy = Color(0xFF0B1B33)
private val UnitTileBlue = Color(0xFFE3EDFD)
private val BlockBorder = Color(0xFFE2E8F0)
private val BlockSurface = Color(0xFFF8FAFC)
private val TextDark = Color(0xFF0F172A)
private val TextSlate = Color(0xFF64748B)
private val CorrectGreen = Color(0xFF0F7A54)
private val WrongRed = Color(0xFFB3261E)

private val BodySize = 17.sp
private val BodyLine = 30.sp
private val SmallSize = 14.sp
private val SmallLine = 24.sp

@Composable
fun ComputerLearningScreen(onNavigateBack: () -> Unit = {}) {
    // ميجريشن لمرة واحدة: الفيديوهات المكتوبة في الكود تترفع للسيرفر (idempotent)
    val migrationContext = LocalContext.current
    LaunchedEffect(Unit) {
        runCatching {
            com.example.domain.videos.VideoLibrary.syncBuiltIn(migrationContext.applicationContext)
        }
    }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val repository = remember { ComputerProgressRepository(context) }

    var profile by remember { mutableStateOf<ComputerProfile?>(null) }
    var loading by remember { mutableStateOf(true) }
    var openUnitId by remember { mutableStateOf<String?>(null) }
    var openLesson by remember { mutableStateOf<ComputerLesson?>(null) }
    var finishedBanner by remember { mutableStateOf<String?>(null) }
    var placementOpen by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        profile = repository.loadProfile()
        loading = false
    }

    val completedIds = remember(profile) { profile?.completedLessonIds?.toSet() ?: emptySet() }
    val totalLessons = ComputerCurriculum.totalLessons()

    fun openLessonSheet(lesson: ComputerLesson) {
        openLesson = lesson
    }

    fun recordLessonFinished(lesson: ComputerLesson, correct: Int, wrong: Int) {
        scope.launch {
            val saved = repository.addProgress(
                lessonId = lesson.id,
                lessons = 1,
                exercises = lesson.questions.size,
                correct = correct,
                mistakes = wrong
            )
            profile = repository.loadProfile()
            finishedBanner = if (saved) {
                "تم تسجيل الدرس في تقدمك"
            } else {
                "الدرس خلص، لكن مش قادر أسجل التقدم على السيرفر. اتأكد من النت."
            }
        }
    }

    BackHandler {
        when {
            openLesson != null -> openLesson = null
            else -> onNavigateBack()
        }
    }

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        Box(modifier = Modifier.fillMaxSize().background(CourseNavy)) {
            if (loading) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = Color.White)
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(
                        start = 16.dp, end = 16.dp, top = 20.dp, bottom = 32.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    item {
                        CourseHeaderCard(
                            completedCount = completedIds.count { id ->
                                ComputerCurriculum.lessonById(id) != null
                            },
                            totalLessons = totalLessons,
                            onBack = onNavigateBack
                        )
                    }
                    item {
                        ResumeCard(
                            completedIds = completedIds,
                            placementLevel = profile?.levelCode ?: 0,
                            onStart = { lesson -> openLessonSheet(lesson) }
                        )
                    }
                    item {
                        PlacementCard(
                            levelCode = profile?.levelCode ?: 0,
                            percentage = profile?.placementPercentage ?: 0,
                            onStart = { placementOpen = true }
                        )
                    }
                    finishedBanner?.let { message ->
                        item { StatusBanner(message) }
                    }
                    item {
                        Text(
                            text = "الوحدات",
                            color = Color.White,
                            fontSize = 20.sp,
                            lineHeight = 30.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = AlexandriaFontFamily,
                            modifier = Modifier.padding(top = 6.dp)
                        )
                    }
                    items(ComputerCurriculum.UNITS.size) { index ->
                        val unit = ComputerCurriculum.UNITS[index]
                        UnitCard(
                            unit = unit,
                            completedIds = completedIds,
                            expanded = openUnitId == unit.id,
                            onToggle = {
                                openUnitId = if (openUnitId == unit.id) null else unit.id
                            },
                            onLessonClick = { lesson -> openLessonSheet(lesson) }
                        )
                    }
                }
            }

            if (placementOpen) {
                PlacementFlow(
                    onClose = { placementOpen = false },
                    onFinished = { result ->
                        scope.launch {
                            repository.savePlacementResult(result)
                            profile = repository.loadProfile()
                        }
                    }
                )
            }

            openLesson?.let { lesson ->
                val unit = ComputerCurriculum.unitOf(lesson.id)
                LessonSheet(
                    lesson = lesson,
                    unitTitle = unit?.title.orEmpty(),
                    lessonNumber = ComputerCurriculum.allLessons().indexOfFirst { it.id == lesson.id } + 1,
                    totalLessons = totalLessons,
                    alreadyCompleted = lesson.id in completedIds,
                    onClose = { openLesson = null },
                    onFinished = { correct, wrong ->
                        recordLessonFinished(lesson, correct, wrong)
                        openLesson = null
                    }
                )
            }
        }
    }
}

@Composable
private fun CourseHeaderCard(completedCount: Int, totalLessons: Int, onBack: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(Color.White)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.horizontalGradient(
                        listOf(LibraryBlueDark, LibraryBluePrimary, VibrantRoyalBlue)
                    )
                )
                .padding(horizontal = 18.dp, vertical = 18.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color.White.copy(alpha = 0.18f))
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "رجوع",
                        tint = Color.White,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Spacer(modifier = Modifier.width(10.dp))
                Box(
                    modifier = Modifier
                        .size(52.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color.White.copy(alpha = 0.18f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Laptop,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(30.dp)
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = ComputerCurriculum.COURSE_TITLE,
                        color = Color.White,
                        fontSize = 24.sp,
                        lineHeight = 34.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = AlexandriaFontFamily
                    )
                    Text(
                        text = "${com.example.data.prayer.arabicDigits(ComputerCurriculum.UNITS.size)} وحدات • ${com.example.data.prayer.arabicDigits(totalLessons)} درس • بالعامية",
                        color = Color.White.copy(alpha = 0.85f),
                        fontSize = SmallSize,
                        lineHeight = SmallLine,
                        fontFamily = AlexandriaFontFamily
                    )
                }
            }
        }
        Column(modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "اتعلمت ${com.example.data.prayer.arabicDigits(completedCount)} من ${com.example.data.prayer.arabicDigits(totalLessons)} درس",
                    color = TextDark,
                    fontSize = SmallSize,
                    lineHeight = SmallLine,
                    fontWeight = FontWeight.Bold,
                    fontFamily = AlexandriaFontFamily,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    // عزل bidi: كان بيتقري «47 / 0» بدل «0 / 47»
                    text = "\u2066$completedCount / $totalLessons\u2069",
                    color = LibraryBluePrimary,
                    fontSize = SmallSize,
                    lineHeight = SmallLine,
                    fontWeight = FontWeight.Bold,
                    fontFamily = AlexandriaFontFamily
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            LinearProgressIndicator(
                progress = { if (totalLessons == 0) 0f else completedCount.toFloat() / totalLessons },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp)),
                color = LibraryBluePrimary,
                trackColor = UnitTileBlue
            )
        }
    }
}

@Composable
private fun ResumeCard(
    completedIds: Set<String>,
    placementLevel: Int,
    onStart: (ComputerLesson) -> Unit
) {
    // لو لسه مابدأش ومحدد مستوى، نبدأه من أول درس في الوحدة المناسبة لمستواه
    val placementStartUnitId = if (completedIds.isEmpty()) startUnitIdForLevel(placementLevel) else null
    val placementFirstLesson = placementStartUnitId
        ?.let { ComputerCurriculum.unitById(it) }
        ?.lessons
        ?.firstOrNull()
    val next = placementFirstLesson ?: ComputerCurriculum.nextLesson(completedIds)
    val unit = ComputerCurriculum.unitOf(next.id)
    val allDone = completedIds.size >= ComputerCurriculum.totalLessons()
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(Color.White)
            .padding(16.dp)
    ) {
        Text(
            text = if (allDone) "راجع من الأول" else "ابدأ من هنا",
            color = LibraryBluePrimary,
            fontSize = SmallSize,
            lineHeight = SmallLine,
            fontWeight = FontWeight.Bold,
            fontFamily = AlexandriaFontFamily
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = next.title,
            color = TextDark,
            fontSize = 18.sp,
            lineHeight = 28.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = AlexandriaFontFamily
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = "${unit?.title.orEmpty()} • ${com.example.data.prayer.arabicDigits(next.minutes)} دقايق",
            color = TextSlate,
            fontSize = SmallSize,
            lineHeight = SmallLine,
            fontFamily = AlexandriaFontFamily
        )
        Spacer(modifier = Modifier.height(12.dp))
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(12.dp))
                .background(LibraryBluePrimary)
                .clickable { onStart(next) }
                .padding(horizontal = 22.dp, vertical = 10.dp)
        ) {
            Text(
                text = "ابدأ",
                color = Color.White,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = AlexandriaFontFamily
            )
        }
    }
}

@Composable
private fun StatusBanner(message: String) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Color.White.copy(alpha = 0.12f))
            .padding(horizontal = 14.dp, vertical = 10.dp)
    ) {
        Text(
            text = message,
            color = Color.White,
            fontSize = SmallSize,
            lineHeight = SmallLine,
            fontFamily = AlexandriaFontFamily
        )
    }
}

@Composable
private fun UnitCard(
    unit: ComputerUnit,
    completedIds: Set<String>,
    expanded: Boolean,
    onToggle: () -> Unit,
    onLessonClick: (ComputerLesson) -> Unit
) {
    val done = unit.lessons.count { it.id in completedIds }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(Color.White)
            .clickable { onToggle() }
            .padding(14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(UnitTileBlue),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Computer,
                    contentDescription = null,
                    tint = LibraryBluePrimary,
                    modifier = Modifier.size(26.dp)
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "الوحدة ${unit.order}",
                    color = LibraryBluePrimary,
                    fontSize = 13.sp,
                    lineHeight = 20.sp,
                    fontFamily = AlexandriaFontFamily
                )
                Text(
                    text = unit.title,
                    color = TextDark,
                    fontSize = 18.sp,
                    lineHeight = 28.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = AlexandriaFontFamily
                )
                Text(
                    text = "${unit.lessons.size} دروس",
                    color = TextSlate,
                    fontSize = 13.sp,
                    lineHeight = 20.sp,
                    fontFamily = AlexandriaFontFamily
                )
            }
            Icon(
                imageVector = if (expanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                contentDescription = null,
                tint = TextSlate
            )
        }
        Spacer(modifier = Modifier.height(10.dp))
        LinearProgressIndicator(
            progress = { if (unit.lessons.isEmpty()) 0f else done.toFloat() / unit.lessons.size },
            modifier = Modifier
                .fillMaxWidth()
                .height(4.dp)
                .clip(RoundedCornerShape(2.dp)),
            color = VibrantEmerald,
            trackColor = UnitTileBlue
        )
        if (expanded) {
            Spacer(modifier = Modifier.height(10.dp))
            unit.lessons.forEachIndexed { index, lesson ->
                val isDone = lesson.id in completedIds
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { onLessonClick(lesson) }
                        .padding(vertical = 9.dp, horizontal = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(26.dp)
                            .clip(RoundedCornerShape(13.dp))
                            .background(if (isDone) VibrantEmerald else UnitTileBlue),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "${index + 1}",
                            color = if (isDone) Color.White else LibraryBluePrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = AlexandriaFontFamily
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = lesson.title,
                            color = TextDark,
                            fontSize = 16.sp,
                            lineHeight = 26.sp,
                            fontFamily = AlexandriaFontFamily
                        )
                        Text(
                            text = "${lesson.minutes} دقايق • ${arabicDigits(lesson.questions.size)} أسئلة",
                            color = TextSlate,
                            fontSize = 12.sp,
                            lineHeight = 18.sp,
                            fontFamily = AlexandriaFontFamily
                        )
                    }
                    if (isDone) {
                        Icon(
                            imageVector = Icons.Default.CheckCircle,
                            contentDescription = null,
                            tint = VibrantEmerald,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LessonSheet(
    lesson: ComputerLesson,
    unitTitle: String,
    lessonNumber: Int,
    totalLessons: Int,
    alreadyCompleted: Boolean,
    onClose: () -> Unit,
    onFinished: (correct: Int, wrong: Int) -> Unit
) {
    val context = LocalContext.current
    var quizOpen by remember { mutableStateOf(false) }
    var questionIndex by remember { mutableStateOf(0) }
    var selectedOption by remember { mutableStateOf<Int?>(null) }
    var feedbackShown by remember { mutableStateOf(false) }
    var revealedAnswer by remember { mutableStateOf(false) }
    var correctCount by remember { mutableStateOf(0) }
    var wrongCount by remember { mutableStateOf(0) }
    var quizFinished by remember { mutableStateOf(false) }

    Box(modifier = Modifier.fillMaxSize().background(Color.White)) {
        Column(modifier = Modifier.fillMaxSize()) {
            LinearProgressIndicator(
                progress = { lessonNumber.toFloat() / totalLessons.toFloat() },
                modifier = Modifier.fillMaxWidth().height(4.dp),
                color = LibraryBluePrimary,
                trackColor = UnitTileBlue
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "$lessonNumber من $totalLessons",
                    color = TextSlate,
                    fontSize = 13.sp,
                    lineHeight = 20.sp,
                    fontFamily = AlexandriaFontFamily,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = onClose) {
                    Icon(Icons.Default.Close, contentDescription = "قفل الدرس", tint = TextDark)
                }
            }
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(start = 16.dp, end = 16.dp, bottom = 32.dp)
            ) {
                Text(
                    text = unitTitle,
                    color = LibraryBluePrimary,
                    fontSize = 13.sp,
                    lineHeight = 20.sp,
                    fontFamily = AlexandriaFontFamily
                )
                Text(
                    text = lesson.title,
                    color = TextDark,
                    fontSize = 24.sp,
                    lineHeight = 36.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = AlexandriaFontFamily
                )
                Spacer(modifier = Modifier.height(14.dp))

                lesson.explanation.forEach { paragraph ->
                    Text(
                        text = paragraph,
                        color = TextDark,
                        fontSize = BodySize,
                        lineHeight = BodyLine,
                        fontFamily = AlexandriaFontFamily,
                        modifier = Modifier.padding(bottom = 12.dp)
                    )
                }

                VideoCard(lesson = lesson, onOpen = { url ->
                    runCatching {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                    }
                })
                Spacer(modifier = Modifier.height(14.dp))

                BlockCard(title = "مثال", icon = null) {
                    Text(
                        text = lesson.example.title,
                        color = TextDark,
                        fontSize = 15.sp,
                        lineHeight = 24.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = AlexandriaFontFamily,
                        modifier = Modifier.padding(bottom = 6.dp)
                    )
                    lesson.example.lines.forEach { line ->
                        BulletRow(text = line, color = TextDark)
                    }
                }

                IdeaCard(text = lesson.idea)

                lesson.table?.let { table ->
                    BlockCard(title = "مقارنة", icon = null) {
                        ComparisonTable(headers = table.headers, rows = table.rows)
                    }
                }

                lesson.caution?.let { caution ->
                    BlockCard(title = "خلي بالك", icon = Icons.Default.Warning, accent = WrongRed) {
                        Text(
                            text = caution,
                            color = TextDark,
                            fontSize = BodySize,
                            lineHeight = BodyLine,
                            fontFamily = AlexandriaFontFamily
                        )
                    }
                }

                BlockCard(title = "جرب بنفسك", icon = Icons.Default.PlayArrow) {
                    lesson.tryIt.forEachIndexed { index, step ->
                        BulletRow(text = "${index + 1}. $step", color = TextDark)
                    }
                }

                BlockCard(title = "الخلاصة", icon = Icons.Default.CheckCircle, accent = CorrectGreen) {
                    lesson.summary.forEach { line ->
                        BulletRow(text = line, color = TextDark, bullet = "✓")
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(LibraryBluePrimary)
                        .clickable {
                            quizOpen = true
                            questionIndex = 0
                            selectedOption = null
                            feedbackShown = false
                            revealedAnswer = false
                            correctCount = 0
                            wrongCount = 0
                            quizFinished = false
                        }
                        .padding(vertical = 14.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (alreadyCompleted) "اختبر نفسك تاني" else "اختبر نفسك",
                        color = Color.White,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = AlexandriaFontFamily
                    )
                }

                if (quizOpen && !quizFinished) {
                    val question = lesson.questions.getOrNull(questionIndex)
                    if (question != null) {
                        // ترتيب الاختيارات بيتغيّر لكل سؤال، عشان الإجابة الصح ما تبقاش في مكان ثابت
                        val optionCount = question.options.size
                        val rotation = remember(questionIndex, question.prompt) {
                            if (optionCount <= 1) 0 else ((question.prompt.hashCode() % optionCount) + optionCount) % optionCount
                        }
                        val shownOptions = remember(questionIndex, question.prompt) {
                            if (rotation == 0) question.options
                            else question.options.drop(rotation) + question.options.take(rotation)
                        }
                        val shownCorrect = if (optionCount == 0) 0 else ((question.correctIndex - rotation) % optionCount + optionCount) % optionCount
                        Spacer(modifier = Modifier.height(14.dp))
                        QuizCard(
                            questionText = question.prompt,
                            options = shownOptions,
                            correctIndex = shownCorrect,
                            selectedOption = selectedOption,
                            feedbackShown = feedbackShown,
                            revealedAnswer = revealedAnswer,
                            feedbackText = question.feedback,
                            questionNumber = questionIndex + 1,
                            questionTotal = lesson.questions.size,
                            onSelect = { index ->
                                if (!feedbackShown) selectedOption = index
                            },
                            onAnswer = {
                                // فتح الإجابة من غير ما يجاوب بيتحسب غلط، عشان الدرجة تبقى حقيقية
                                revealedAnswer = true
                                feedbackShown = true
                                wrongCount += 1
                            },
                            onCancel = {
                                quizOpen = false
                                selectedOption = null
                                feedbackShown = false
                                revealedAnswer = false
                            },
                            onConfirm = {
                                val chosen = selectedOption
                                if (chosen != null) {
                                    if (chosen == shownCorrect) correctCount += 1 else wrongCount += 1
                                    feedbackShown = true
                                }
                            },
                            onNext = {
                                if (questionIndex + 1 < lesson.questions.size) {
                                    questionIndex += 1
                                    selectedOption = null
                                    feedbackShown = false
                                    revealedAnswer = false
                                } else {
                                    quizFinished = true
                                }
                            },
                            isLast = questionIndex + 1 >= lesson.questions.size
                        )
                    }
                }

                if (quizOpen && quizFinished) {
                    QuizResultCard(
                        correct = correctCount,
                        wrong = wrongCount,
                        total = lesson.questions.size,
                        onDone = { onFinished(correctCount, wrongCount) }
                    )
                }
                Spacer(modifier = Modifier.height(20.dp))
            }
        }
    }
}

@Composable
private fun VideoCard(lesson: ComputerLesson, onOpen: (String) -> Unit) {
    // السيرفر بيكسب لو فيه فيديو للدرس، وإلا المكتوب في الكود — والكاش لو مفيش نت
    val context = androidx.compose.ui.platform.LocalContext.current
    var serverVideo by remember(lesson.id) { mutableStateOf<ComputerVideo?>(null) }
    // السيرفر مش متاح ≠ مفيش فيديو: الحالة دي بتظهر للمستخدم بزر محاولة،
    // بدل ما يشوف فيديو مدمج ويحسب إن المكتبة ناقصة.
    var serverUnavailable by remember(lesson.id) { mutableStateOf(false) }
    var retryTick by remember(lesson.id) { mutableStateOf(0) }
    LaunchedEffect(lesson.id, retryTick) {
        when (val res = com.example.domain.videos.VideoLibrary.lessonVideoState(
            context = context.applicationContext,
            module = com.example.domain.videos.VideoLibrary.MODULE_COMPUTER,
            lessonId = lesson.id
        )) {
            is com.example.domain.videos.VideoLibrary.LessonVideoResult.Found -> {
                serverVideo = res.video
                serverUnavailable = false
            }
            com.example.domain.videos.VideoLibrary.LessonVideoResult.None -> {
                serverVideo = null
                serverUnavailable = false
            }
            com.example.domain.videos.VideoLibrary.LessonVideoResult.Unavailable -> {
                serverVideo = null
                serverUnavailable = true
            }
        }
    }
    val video = serverVideo ?: lesson.video
    val label: String
    val sub: String
    val url: String
    if (video != null) {
        label = video.title
        sub = "يوتيوب • ${video.channel}"
        url = "https://www.youtube.com/watch?v=${video.videoId}"
    } else {
        label = "بحث على يوتيوب"
        sub = lesson.searchQuery ?: lesson.title
        url = "https://www.youtube.com/results?search_query=" +
            Uri.encode(lesson.searchQuery ?: lesson.title)
    }
    if (serverUnavailable) {
        com.hawas.study.dofaati.ui.screens.ServerUnavailableCard(
            message = "فيديوهات الدرس بتتجاب من السيرفر. اللي بيتعرض دلوقتي نسخة مدمجة في التطبيق.",
            onRetry = { retryTick++ },
            modifier = Modifier.padding(bottom = 8.dp)
        )
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(UnitTileBlue)
            .clickable { onOpen(url) }
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(42.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(Color.White),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = if (video != null) Icons.Default.PlayArrow else Icons.Default.Search,
                contentDescription = null,
                tint = LibraryBluePrimary
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                color = TextDark,
                fontSize = 15.sp,
                lineHeight = 24.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = AlexandriaFontFamily
            )
            Text(
                text = sub,
                color = TextSlate,
                fontSize = 13.sp,
                lineHeight = 20.sp,
                fontFamily = AlexandriaFontFamily
            )
        }
    }
}

@Composable
private fun IdeaCard(text: String) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(Color(0xFFFFF6E0))
            .padding(14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = Icons.Default.Lightbulb,
                contentDescription = null,
                tint = Color(0xFFB07A00),
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = "فكرة في سطر",
                color = Color(0xFFB07A00),
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = AlexandriaFontFamily
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = text,
            color = TextDark,
            fontSize = BodySize,
            lineHeight = BodyLine,
            fontWeight = FontWeight.Bold,
            fontFamily = AlexandriaFontFamily
        )
    }
}

@Composable
private fun BlockCard(
    title: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector?,
    accent: Color = LibraryBluePrimary,
    content: @Composable () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(BlockSurface)
            .border(1.dp, BlockBorder, RoundedCornerShape(16.dp))
            .padding(14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
            }
            Text(
                text = title,
                color = accent,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = AlexandriaFontFamily
            )
        }
        Spacer(modifier = Modifier.height(8.dp))
        content()
    }
}

@Composable
private fun BulletRow(text: String, color: Color, bullet: String = "•") {
    Row(modifier = Modifier.padding(bottom = 6.dp)) {
        Text(
            text = bullet,
            color = LibraryBluePrimary,
            fontSize = BodySize,
            lineHeight = BodyLine,
            fontFamily = AlexandriaFontFamily
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = text,
            color = color,
            fontSize = BodySize,
            lineHeight = BodyLine,
            fontFamily = AlexandriaFontFamily
        )
    }
}

@Composable
private fun ComparisonTable(headers: List<String>, rows: List<List<String>>) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .border(1.dp, BlockBorder, RoundedCornerShape(12.dp))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(UnitTileBlue)
                .padding(vertical = 8.dp, horizontal = 8.dp)
        ) {
            headers.forEach { header ->
                Text(
                    text = header,
                    color = LibraryBlueDark,
                    fontSize = 13.sp,
                    lineHeight = 20.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = AlexandriaFontFamily,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f)
                )
            }
        }
        rows.forEachIndexed { index, row ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(if (index % 2 == 0) Color.White else BlockSurface)
                    .padding(vertical = 8.dp, horizontal = 8.dp)
            ) {
                row.forEach { cell ->
                    Text(
                        text = cell,
                        color = TextDark,
                        fontSize = 14.sp,
                        lineHeight = 24.sp,
                        fontFamily = AlexandriaFontFamily,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
private fun QuizCard(
    questionText: String,
    options: List<String>,
    correctIndex: Int,
    selectedOption: Int?,
    feedbackShown: Boolean,
    revealedAnswer: Boolean,
    feedbackText: String,
    questionNumber: Int,
    questionTotal: Int,
    onSelect: (Int) -> Unit,
    onAnswer: () -> Unit,
    onCancel: () -> Unit,
    onConfirm: () -> Unit,
    onNext: () -> Unit,
    isLast: Boolean
) {
    val answered = feedbackShown && selectedOption != null
    val wasCorrect = answered && selectedOption == correctIndex
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(Color.White)
            .border(1.dp, BlockBorder, RoundedCornerShape(18.dp))
            .padding(16.dp)
    ) {
        Text(
            text = "سؤال $questionNumber من $questionTotal",
            color = TextSlate,
            fontSize = 13.sp,
            lineHeight = 20.sp,
            fontFamily = AlexandriaFontFamily
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = questionText,
            color = TextDark,
            fontSize = 17.sp,
            lineHeight = 30.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = AlexandriaFontFamily
        )
        Spacer(modifier = Modifier.height(10.dp))
        options.forEachIndexed { index, option ->
            val isSelected = selectedOption == index
            val showAsCorrect = (feedbackShown && index == correctIndex)
            val showAsWrongPick = (answered && isSelected && index != correctIndex)
            val bg = when {
                showAsCorrect -> Color(0xFFE4F6EE)
                showAsWrongPick -> Color(0xFFFCE9E7)
                isSelected -> UnitTileBlue
                else -> Color.White
            }
            val borderColor = when {
                showAsCorrect -> CorrectGreen
                showAsWrongPick -> WrongRed
                isSelected -> LibraryBluePrimary
                else -> BlockBorder
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(bg)
                    .border(1.dp, borderColor, RoundedCornerShape(12.dp))
                    .clickable { onSelect(index) }
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = option,
                    color = TextDark,
                    fontSize = 16.sp,
                    lineHeight = 26.sp,
                    fontFamily = AlexandriaFontFamily,
                    modifier = Modifier.weight(1f)
                )
            }
        }
        Spacer(modifier = Modifier.height(12.dp))
        if (!feedbackShown) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                QuizButton(
                    text = "إجابة",
                    filled = false,
                    enabled = true,
                    onClick = onAnswer,
                    modifier = Modifier.weight(1f)
                )
                QuizButton(
                    text = "إلغاء",
                    filled = false,
                    enabled = true,
                    onClick = onCancel,
                    modifier = Modifier.weight(1f)
                )
                QuizButton(
                    text = "تأكيد",
                    filled = true,
                    enabled = selectedOption != null,
                    onClick = onConfirm,
                    modifier = Modifier.weight(1f)
                )
            }
        } else {
            val feedbackTitle = when {
                revealedAnswer && !answered -> "الإجابة الصحيحة"
                wasCorrect -> "إجابة صح"
                else -> "إجابة غلط"
            }
            val feedbackColor = when {
                revealedAnswer && !answered -> LibraryBluePrimary
                wasCorrect -> CorrectGreen
                else -> WrongRed
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(feedbackColor.copy(alpha = 0.08f))
                    .padding(14.dp)
            ) {
                Text(
                    text = feedbackTitle,
                    color = feedbackColor,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = AlexandriaFontFamily
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = feedbackText,
                    color = TextDark,
                    fontSize = 16.sp,
                    lineHeight = 28.sp,
                    fontFamily = AlexandriaFontFamily
                )
                Spacer(modifier = Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    QuizButton(
                        text = if (isLast) "خلصت الاختبار" else "السؤال التالي",
                        filled = true,
                        enabled = true,
                        onClick = onNext,
                        modifier = Modifier.weight(1f)
                    )
                    QuizButton(
                        text = "إلغاء",
                        filled = false,
                        enabled = true,
                        onClick = onCancel,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
private fun QuizResultCard(correct: Int, wrong: Int, total: Int, onDone: () -> Unit) {
    val percentage = if (total == 0) 0 else correct * 100 / total
    val accent = if (correct * 2 >= total) CorrectGreen else WrongRed
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(Color.White)
            .border(1.dp, BlockBorder, RoundedCornerShape(18.dp))
            .padding(16.dp)
    ) {
        Text(
            text = "نتيجة الاختبار",
            color = accent,
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = AlexandriaFontFamily
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "جاوبت $correct من $total صح ($percentage٪)",
            color = TextDark,
            fontSize = 17.sp,
            lineHeight = 30.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = AlexandriaFontFamily
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = if (wrong > 0) {
                "فيه $wrong إجابة غلط. اقرأ الدرس تاني وارجع جرّب."
            } else {
                "كل الإجابات صح."
            },
            color = TextSlate,
            fontSize = SmallSize,
            lineHeight = SmallLine,
            fontFamily = AlexandriaFontFamily
        )
        Spacer(modifier = Modifier.height(12.dp))
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(12.dp))
                .background(LibraryBluePrimary)
                .clickable { onDone() }
                .padding(horizontal = 22.dp, vertical = 10.dp)
        ) {
            Text(
                text = "تمام، سجّل الدرس",
                color = Color.White,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = AlexandriaFontFamily
            )
        }
    }
}

@Composable
private fun QuizButton(
    text: String,
    filled: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bg = when {
        !enabled -> BlockBorder
        filled -> LibraryBluePrimary
        else -> Color.White
    }
    val fg = when {
        !enabled -> TextSlate
        filled -> Color.White
        else -> LibraryBluePrimary
    }
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(bg)
            .border(1.dp, if (filled && enabled) LibraryBluePrimary else BlockBorder, RoundedCornerShape(12.dp))
            .clickable(enabled = enabled) { onClick() }
            .padding(vertical = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            color = fg,
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = AlexandriaFontFamily
        )
    }
}

/** أي وحدة يبدأ منها الطالب حسب مستوى تحديد المستوى (1..5). */
internal fun startUnitIdForLevel(levelCode: Int): String? {
    val index = when (levelCode) {
        1 -> 0
        2 -> 4
        3 -> 7
        4 -> 8
        5 -> 9
        else -> return null
    }
    return ComputerCurriculum.UNITS.getOrNull(index)?.id
}

@Composable
private fun PlacementCard(levelCode: Int, percentage: Int, onStart: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(Color.White)
            .padding(16.dp)
    ) {
        Text(
            text = if (levelCode > 0) "مستواك: ${ComputerPlacementTestData.levelTitle(levelCode)}" else "حدد مستواك الأول",
            color = TextDark,
            fontSize = 17.sp,
            lineHeight = 26.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = AlexandriaFontFamily
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = if (levelCode > 0)
                "نتيجة اختبارك $percentage٪. تقدر تعيده في أي وقت، والنتيجة الجديدة بتحدد بداية المسار."
            else
                "اختبار قصير من 15 سؤال على مستويات الكورس، ونتيجته بتحدد الوحدة اللي تبدأ منها.",
            color = TextSlate,
            fontSize = SmallSize,
            lineHeight = SmallLine,
            fontFamily = AlexandriaFontFamily
        )
        Spacer(modifier = Modifier.height(12.dp))
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(12.dp))
                .background(Color(0xFF0F766E))
                .clickable { onStart() }
                .padding(horizontal = 22.dp, vertical = 10.dp)
        ) {
            Text(
                text = if (levelCode > 0) "أعد الاختبار" else "ابدأ الاختبار",
                color = Color.White,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = AlexandriaFontFamily
            )
        }
    }
}

@Composable
private fun PlacementFlow(onClose: () -> Unit, onFinished: (ComputerPlacementResult) -> Unit) {
    val questions = remember { ComputerPlacementTestData.QUESTIONS }
    val answers = remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var index by remember { mutableIntStateOf(0) }
    var chosen by remember { mutableStateOf<String?>(null) }
    var result by remember { mutableStateOf<ComputerPlacementResult?>(null) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(CourseNavy.copy(alpha = 0.97f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "تحديد المستوى",
                    color = Color.White,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = AlexandriaFontFamily
                )
                IconButton(onClick = onClose) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "إغلاق",
                        tint = Color.White
                    )
                }
            }
            Spacer(modifier = Modifier.height(8.dp))

            val finished = result
            if (finished != null) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(Color.White)
                        .padding(18.dp)
                ) {
                    Text(
                        text = ComputerPlacementTestData.levelTitle(finished.determinedLevel),
                        color = TextDark,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = AlexandriaFontFamily
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "جاوبت ${finished.totalCorrect} من ${finished.totalQuestions} صح (${finished.percentage}٪).",
                        color = TextSlate,
                        fontSize = SmallSize,
                        lineHeight = SmallLine,
                        fontFamily = AlexandriaFontFamily
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "من هنا ورايح، زر «ابدأ من هنا» هيفتح لك أول درس في الوحدة المناسبة لمستواك.",
                        color = TextSlate,
                        fontSize = SmallSize,
                        lineHeight = SmallLine,
                        fontFamily = AlexandriaFontFamily
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(LibraryBluePrimary)
                            .clickable { onClose() }
                            .padding(horizontal = 22.dp, vertical = 10.dp)
                    ) {
                        Text(
                            text = "تمام",
                            color = Color.White,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = AlexandriaFontFamily
                        )
                    }
                }
                return@Column
            }

            val question = questions.getOrNull(index)
            if (question == null) {
                onClose()
                return@Column
            }

            Text(
                text = "سؤال ${arabicDigits(index + 1)} من ${arabicDigits(questions.size)}",
                color = Color.White.copy(alpha = 0.85f),
                fontSize = SmallSize,
                fontFamily = AlexandriaFontFamily
            )
            Spacer(modifier = Modifier.height(10.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(Color.White)
                    .padding(16.dp)
            ) {
                Text(
                    text = question.prompt,
                    color = TextDark,
                    fontSize = 17.sp,
                    lineHeight = 28.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = AlexandriaFontFamily
                )
                Spacer(modifier = Modifier.height(12.dp))
                // ترتيب الاختيارات بيتغيّر لكل سؤال، عشان الإجابة الصح ما تبقاش أول اختيار دايمًا
                val orderedChoices = remember(question.id) {
                    val count = question.choices.size
                    if (count <= 1) question.choices
                    else {
                        val h = question.id.hashCode()
                        val rotation = ((h % count) + count) % count
                        question.choices.drop(rotation) + question.choices.take(rotation)
                    }
                }
                orderedChoices.forEach { choice ->
                    val answered = chosen != null
                    val isCorrect = choice == question.expectedAnswer
                    val container = when {
                        !answered -> Color(0xFFF8FAFC)
                        isCorrect -> Color(0xFFDCFCE7)
                        choice == chosen -> Color(0xFFFEE2E2)
                        else -> Color(0xFFF8FAFC)
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 8.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(container)
                            .clickable(enabled = !answered) { chosen = choice }
                            .padding(horizontal = 14.dp, vertical = 12.dp)
                    ) {
                        Text(
                            text = choice,
                            color = TextDark,
                            fontSize = 15.sp,
                            lineHeight = 24.sp,
                            fontFamily = AlexandriaFontFamily
                        )
                    }
                }
                if (chosen != null) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = question.explanation,
                        color = if (chosen == question.expectedAnswer) Color(0xFF15803D) else Color(0xFF9A3412),
                        fontSize = SmallSize,
                        lineHeight = SmallLine,
                        fontFamily = AlexandriaFontFamily
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(LibraryBluePrimary)
                            .clickable {
                                val updated = answers.value + (question.id to (chosen ?: ""))
                                answers.value = updated
                                chosen = null
                                if (index + 1 < questions.size) {
                                    index += 1
                                } else {
                                    val evaluated = ComputerPlacementTestData.evaluate(updated)
                                    result = evaluated
                                    onFinished(evaluated)
                                }
                            }
                            .padding(horizontal = 22.dp, vertical = 10.dp)
                    ) {
                        Text(
                            text = if (index + 1 < questions.size) "السؤال اللي بعده" else "شوف نتيجتي",
                            color = Color.White,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = AlexandriaFontFamily
                        )
                    }
                }
            }
        }
    }
}
