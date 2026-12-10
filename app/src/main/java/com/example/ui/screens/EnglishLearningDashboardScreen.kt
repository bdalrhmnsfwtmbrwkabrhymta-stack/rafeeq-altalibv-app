package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.speech.tts.TextToSpeech
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.MainViewModel
import com.example.domain.english.EnglishLevelCategory
import com.example.domain.english.EnglishPlacementTestData
import com.example.domain.english.PlacementTestResult
import com.example.ui.screens.english.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale

// Simple custom routing state for modular feature integration
sealed class EnglishSubScreen {
    object Dashboard : EnglishSubScreen()
    object LevelAssessmentIntro : EnglishSubScreen()
    class LevelAssessmentQuiz(val questionIndex: Int = 0) : EnglishSubScreen()
    object LevelAssessmentResult : EnglishSubScreen()
    object AiTutor : EnglishSubScreen()
    object MyPlan : EnglishSubScreen()
    class ReviewDue(val reviewIndex: Int = 0) : EnglishSubScreen()
    object AnalyticsDashboard : EnglishSubScreen()
    object LearningPath : EnglishSubScreen()
    object GrammarMap : EnglishSubScreen()
    object WordsDictionary : EnglishSubScreen()
    object PronunciationAssessment : EnglishSubScreen()
    object ListeningComprehension : EnglishSubScreen()
    object ConversationalSpeaking : EnglishSubScreen()
    object StoryReading : EnglishSubScreen()
    object WritingPrompts : EnglishSubScreen()
    object DailyExercises : EnglishSubScreen()
    object ReviewHub : EnglishSubScreen()
    object MistakeTrackerScreen : EnglishSubScreen()
    
    // Recommended Lesson (حرف A) sub-flows matching the screenshots
    class RecommendedLessonTutorial(val slideIndex: Int = 0) : EnglishSubScreen()
    object RecommendedLessonIntro : EnglishSubScreen()
    class RecommendedLessonListen(val progressIndex: Int = 0) : EnglishSubScreen()
    object RecommendedLessonPronounce : EnglishSubScreen()
    object RecommendedLessonWrite : EnglishSubScreen()
    object RecommendedLessonSuccess : EnglishSubScreen()

    // Real authored A1 curriculum
    object A1Curriculum : EnglishSubScreen()
    class A1LessonPlayer(val lessonId: String, val slideIndex: Int = 0) : EnglishSubScreen()
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EnglishLearningDashboardScreen(
    viewModel: MainViewModel,
    onNavigateBack: () -> Unit = {}
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    
    // State management representing sequential progress
    var currentScreen by remember { mutableStateOf<EnglishSubScreen>(EnglishSubScreen.Dashboard) }
    var userLevelCode by remember { mutableIntStateOf(EnglishPlacementTestData.getSavedLevelCode(context)) }
    var userProgressPercentage by remember { mutableIntStateOf(EnglishPlacementTestData.getSavedOverallPercentage(context)) }
    var lessonACompleted by remember { mutableStateOf(false) }
    var placementResult by remember { mutableStateOf<PlacementTestResult?>(null) }
    
    // Real server-side progress (Firestore) so the level survives reinstalls
    val progressRepository = remember(context) { com.example.domain.english.EnglishProgressRepository(context) }
    var profileLoadedFromServer by remember { mutableStateOf(false) }
    var lessonsCompleted by remember { mutableIntStateOf(0) }
    var exercisesDone by remember { mutableIntStateOf(0) }
    var reviewDueCount by remember { mutableIntStateOf(0) }
    var mistakesOpenCount by remember { mutableIntStateOf(0) }

    LaunchedEffect(Unit) {
        val savedMistakes = EnglishCurriculumRepository.getRecordedMistakes(context).size
        mistakesOpenCount = savedMistakes
        reviewDueCount = savedMistakes
        val remote = progressRepository.loadProfile()
        if (remote != null) {
            userLevelCode = remote.levelCode
            userProgressPercentage = remote.overallPercentage
            lessonsCompleted = remote.lessonsCompleted
            exercisesDone = remote.exercisesDone
            reviewDueCount = remote.reviewDue
            mistakesOpenCount = remote.mistakesOpen
            profileLoadedFromServer = true
        }
    }

    // Custom temporary quiz state for the 40-question placement assessment
    val quizAnswers = remember { mutableStateMapOf<Int, String>() }
    
    // Dynamic lists of recorded mistakes
    val userMistakes = remember { mutableStateListOf<String>() }

    DisposableEffect(context) {
        onDispose {
            viewModel.fahimVoiceEngine.stop()
        }
    }

    fun speak(text: String, isSlow: Boolean = false) {
        // قسم الإنجليزية بينطق إنجليزي دايماً، مهما كانت لغة الصوت المختارة في الإعدادات.
        viewModel.fahimVoiceEngine.speakSingleText(
            text = text,
            speed = if (isSlow) 0.75f else 1.0f,
            languageOverride = com.example.domain.ai.AppVoiceLanguage.ENGLISH
        )
    }

    // Hardware back key handler
    BackHandler(enabled = currentScreen != EnglishSubScreen.Dashboard) {
        currentScreen = EnglishSubScreen.Dashboard
    }

    // Soft pastel purple gradient background
    val purpleGradient = Brush.verticalGradient(
        colors = listOf(Color(0xFFF5F3FF), Color(0xFFFFFFFF))
    )

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        topBar = {
            val hideTopBar = currentScreen is EnglishSubScreen.MyPlan ||
                    currentScreen is EnglishSubScreen.ReviewDue ||
                    currentScreen is EnglishSubScreen.LevelAssessmentIntro ||
                    currentScreen is EnglishSubScreen.LevelAssessmentQuiz ||
                    currentScreen is EnglishSubScreen.LevelAssessmentResult ||
                    currentScreen is EnglishSubScreen.AnalyticsDashboard ||
                    currentScreen is EnglishSubScreen.LearningPath ||
                    currentScreen is EnglishSubScreen.WordsDictionary ||
                    currentScreen is EnglishSubScreen.RecommendedLessonTutorial ||
                    currentScreen is EnglishSubScreen.RecommendedLessonIntro ||
                    currentScreen is EnglishSubScreen.RecommendedLessonListen ||
                    currentScreen is EnglishSubScreen.RecommendedLessonPronounce ||
                    currentScreen is EnglishSubScreen.RecommendedLessonWrite ||
                    currentScreen is EnglishSubScreen.RecommendedLessonSuccess ||
                    currentScreen is EnglishSubScreen.A1Curriculum ||
                    currentScreen is EnglishSubScreen.A1LessonPlayer
            if (!hideTopBar) {
                TopAppBar(
                title = {
                    Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Text(
                            text = when (currentScreen) {
                                is EnglishSubScreen.Dashboard -> "تعلم الإنجليزية"
                                is EnglishSubScreen.LevelAssessmentIntro,
                                is EnglishSubScreen.LevelAssessmentQuiz,
                                is EnglishSubScreen.LevelAssessmentResult -> "تحديد المستوى"
                                is EnglishSubScreen.AiTutor -> "معلم الإنجليزية AI"
                                is EnglishSubScreen.MyPlan -> "خطتي وجلسة النهارده"
                                is EnglishSubScreen.ReviewDue -> "جلسة المراجعة"
                                is EnglishSubScreen.AnalyticsDashboard -> "لوحة المتابعة"
                                is EnglishSubScreen.LearningPath -> "مسار التعلم"
                                is EnglishSubScreen.GrammarMap -> "خريطة القواعد"
                                is EnglishSubScreen.WordsDictionary -> "الكلمات والمفردات"
                                is EnglishSubScreen.PronunciationAssessment -> "النطق"
                                is EnglishSubScreen.ListeningComprehension -> "الاستماع"
                                is EnglishSubScreen.ConversationalSpeaking -> "التحدث"
                                is EnglishSubScreen.StoryReading -> "القراءة"
                                is EnglishSubScreen.WritingPrompts -> "الكتابة"
                                is EnglishSubScreen.DailyExercises -> "تمارين مجمعة"
                                is EnglishSubScreen.ReviewHub -> "مركز المراجعة"
                                is EnglishSubScreen.MistakeTrackerScreen -> "أخطائي"
                                is EnglishSubScreen.RecommendedLessonTutorial,
                                is EnglishSubScreen.RecommendedLessonIntro,
                                is EnglishSubScreen.RecommendedLessonListen,
                                is EnglishSubScreen.RecommendedLessonPronounce,
                                is EnglishSubScreen.RecommendedLessonWrite,
                                is EnglishSubScreen.RecommendedLessonSuccess -> "حرف A"
                                is EnglishSubScreen.A1Curriculum -> "مسار المستوى A1"
                                is EnglishSubScreen.A1LessonPlayer -> "درس من مسار A1"
                            },
                            fontWeight = FontWeight.Black,
                            fontSize = 19.sp,
                            color = Color(0xFF1E1B4B),
                            modifier = Modifier.padding(end = 40.dp) // Offset for back button balance
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = {
                        if (currentScreen == EnglishSubScreen.Dashboard) {
                            onNavigateBack()
                        } else {
                            currentScreen = EnglishSubScreen.Dashboard
                        }
                    }) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            tint = Color(0xFF1E1B4B)
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color(0xFFF5F3FF))
            )
        }
    }
    ) { paddingValues ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(purpleGradient)
                .padding(paddingValues)
        ) {
            AnimatedContent(
                targetState = currentScreen,
                transitionSpec = {
                    slideInHorizontally { width -> width } + fadeIn() togetherWith
                            slideOutHorizontally { width -> -width } + fadeOut()
                },
                label = "EnglishNavigation"
            ) { screenState ->
                when (screenState) {
                    is EnglishSubScreen.Dashboard -> {
                        DashboardContent(
                            exercisesDone = exercisesDone,
                            reviewDue = reviewDueCount,
                            mistakesOpen = mistakesOpenCount,
                            userLevelCode = userLevelCode,
                            userProgressPercentage = userProgressPercentage,
                            lessonACompleted = lessonACompleted,
                            onNavigateToScreen = { currentScreen = it }
                        )
                    }
                    is EnglishSubScreen.LevelAssessmentIntro -> {
                        PlacementTestIntroView(
                            onStartQuiz = {
                                quizAnswers.clear()
                                currentScreen = EnglishSubScreen.LevelAssessmentQuiz(0)
                            },
                            onBack = { currentScreen = EnglishSubScreen.Dashboard }
                        )
                    }
                    is EnglishSubScreen.LevelAssessmentQuiz -> {
                        // نقرأ من currentScreen مباشرة، لأن screenState أثناء الأنيميشن ممكن تكون الحالة القديمة
                        val qIndex = (currentScreen as? EnglishSubScreen.LevelAssessmentQuiz)?.questionIndex ?: 0
                        val question = EnglishPlacementTestData.QUESTIONS_40.getOrElse(qIndex) { EnglishPlacementTestData.QUESTIONS_40[0] }
                        PlacementTestQuestionView(
                            currentQuestion = question,
                            currentIndex = qIndex,
                            totalQuestions = EnglishPlacementTestData.QUESTIONS_40.size,
                            selectedAnswer = quizAnswers[question.id],
                            onAnswerSelected = { answer ->
                                quizAnswers[question.id] = answer
                                if (qIndex < EnglishPlacementTestData.QUESTIONS_40.size - 1) {
                                    currentScreen = EnglishSubScreen.LevelAssessmentQuiz(qIndex + 1)
                                } else {
                                    // Complete Assessment of all 40 questions
                                    val evaluated = EnglishPlacementTestData.evaluateAssessment(quizAnswers)
                                    placementResult = evaluated
                                    userLevelCode = evaluated.determinedLevel.code
                                    userProgressPercentage = evaluated.overallPercentage
                                    EnglishPlacementTestData.savePlacementResult(context, evaluated)
                                    coroutineScope.launch {
                                        progressRepository.savePlacementResult(evaluated)
                                        progressRepository.addProgress(
                                            exercises = evaluated.totalQuestions,
                                            correct = evaluated.totalCorrect
                                        )
                                        exercisesDone += evaluated.totalQuestions
                                    }
                                    currentScreen = EnglishSubScreen.LevelAssessmentResult
                                }
                            },
                            onPreviousQuestion = {
                                if (qIndex > 0) {
                                    currentScreen = EnglishSubScreen.LevelAssessmentQuiz(qIndex - 1)
                                }
                            },
                            onBackToIntro = { currentScreen = EnglishSubScreen.LevelAssessmentIntro }
                        )
                    }
                    is EnglishSubScreen.LevelAssessmentResult -> {
                        val res = placementResult ?: EnglishPlacementTestData.evaluateAssessment(quizAnswers)
                        PlacementTestResultView(
                            result = res,
                            onApplyAndStart = {
                                userLevelCode = res.determinedLevel.code
                                userProgressPercentage = res.overallPercentage
                                EnglishPlacementTestData.savePlacementResult(context, res)
                                coroutineScope.launch { progressRepository.savePlacementResult(res) }
                                // If level is LETTERS, start with alphabet lesson; otherwise open learning path!
                                if (res.determinedLevel == EnglishLevelCategory.LETTERS) {
                                    currentScreen = EnglishSubScreen.RecommendedLessonTutorial(0)
                                } else {
                                    currentScreen = EnglishSubScreen.LearningPath
                                }
                            },
                            onRetakeQuiz = {
                                quizAnswers.clear()
                                currentScreen = EnglishSubScreen.LevelAssessmentQuiz(0)
                            },
                            onNavigateBack = { currentScreen = EnglishSubScreen.Dashboard }
                        )
                    }
                    is EnglishSubScreen.AiTutor -> {
                        AiTutorContent(speak = { speak(it) })
                    }
                    is EnglishSubScreen.MyPlan -> {
                        EnglishMyPlanScreen(
                            onNavigateBack = { currentScreen = EnglishSubScreen.Dashboard },
                            onOpenReviewDue = { currentScreen = EnglishSubScreen.ReviewDue(0) }
                        )
                    }
                    is EnglishSubScreen.ReviewDue -> {
                        val rIdx = (currentScreen as? EnglishSubScreen.ReviewDue)?.reviewIndex ?: 0
                        EnglishReviewDueScreen(
                            currentIndex = rIdx,
                            onNavigateBack = { currentScreen = EnglishSubScreen.MyPlan },
                            onNextItem = { nextIdx -> currentScreen = EnglishSubScreen.ReviewDue(nextIdx) },
                            speak = { text, isSlow -> speak(text, isSlow) },
                            onRecordMistake = { mistake -> userMistakes.add(mistake) }
                        )
                    }
                    is EnglishSubScreen.AnalyticsDashboard -> {
                        EnglishAnalyticsDashboardScreen(
                            userLevelCode = userLevelCode,
                            onNavigateBack = { currentScreen = EnglishSubScreen.Dashboard },
                            onStartPlacementTest = { currentScreen = EnglishSubScreen.LevelAssessmentIntro }
                        )
                    }
                    is EnglishSubScreen.LearningPath -> {
                        EnglishLearningPathScreen(
                            userLevelCode = userLevelCode,
                            onNavigateBack = { currentScreen = EnglishSubScreen.Dashboard },
                            onSelectUnit = { unitId ->
                                currentScreen = EnglishSubScreen.RecommendedLessonTutorial(0)
                            },
                            onStartPlacementTest = { currentScreen = EnglishSubScreen.LevelAssessmentIntro }
                        )
                    }
                    is EnglishSubScreen.GrammarMap -> {
                        EnglishGrammarMapScreen(
                            speak = { speak(it) },
                            onExit = { currentScreen = EnglishSubScreen.Dashboard }
                        )
                    }
                    is EnglishSubScreen.WordsDictionary -> {
                        EnglishVocabularyHomeScreen(
                            onNavigateBack = { currentScreen = EnglishSubScreen.Dashboard },
                            speak = { text -> speak(text) }
                        )
                    }
                    is EnglishSubScreen.PronunciationAssessment -> {
                        PronunciationAssessmentContent(speak = { speak(it) })
                    }
                    is EnglishSubScreen.ListeningComprehension -> {
                        EnglishListeningScreen(
                            speak = { speak(it) },
                            onExit = { currentScreen = EnglishSubScreen.Dashboard }
                        )
                    }
                    is EnglishSubScreen.ConversationalSpeaking -> {
                        EnglishSpeakingScreen(
                            speak = { speak(it) },
                            onExit = { currentScreen = EnglishSubScreen.Dashboard }
                        )
                    }
                    is EnglishSubScreen.StoryReading -> {
                        EnglishReadingScreen(
                            speak = { speak(it) },
                            onExit = { currentScreen = EnglishSubScreen.Dashboard }
                        )
                    }
                    is EnglishSubScreen.WritingPrompts -> {
                        EnglishWritingScreen(
                            speak = { speak(it) },
                            onExit = { currentScreen = EnglishSubScreen.Dashboard }
                        )
                    }
                    is EnglishSubScreen.DailyExercises -> {
                        EnglishDailyExercisesScreen(
                            speak = { speak(it) },
                            onExit = { currentScreen = EnglishSubScreen.Dashboard }
                        )
                    }
                    is EnglishSubScreen.ReviewHub -> {
                        EnglishReviewHubScreen(
                            speak = { speak(it) },
                            onExit = { currentScreen = EnglishSubScreen.Dashboard }
                        )
                    }
                    is EnglishSubScreen.MistakeTrackerScreen -> {
                        MistakeTrackerContent(userMistakes = userMistakes)
                    }
                    
                    // Recommended Lesson Flow: Interactive Lesson matching Screenshots 2-6
                    is EnglishSubScreen.RecommendedLessonTutorial,
                    is EnglishSubScreen.RecommendedLessonIntro,
                    is EnglishSubScreen.RecommendedLessonListen,
                    is EnglishSubScreen.RecommendedLessonPronounce,
                    is EnglishSubScreen.RecommendedLessonWrite -> {
                        EnglishInteractiveLessonScreen(
                            unitId = "letter_a",
                            onNavigateBack = { currentScreen = EnglishSubScreen.Dashboard },
                            onLessonCompleted = { xpEarned ->
                                lessonACompleted = true
                                currentScreen = EnglishSubScreen.Dashboard
                            },
                            speak = { text, isSlow -> speak(text, isSlow) }
                        )
                    }
                    is EnglishSubScreen.A1Curriculum -> {
                        A1CurriculumContent(
                            onOpenLesson = { lessonId -> currentScreen = EnglishSubScreen.A1LessonPlayer(lessonId, 0) },
                            onBack = { currentScreen = EnglishSubScreen.Dashboard }
                        )
                    }
                    is EnglishSubScreen.A1LessonPlayer -> {
                        val state = currentScreen as? EnglishSubScreen.A1LessonPlayer
                            ?: EnglishSubScreen.A1LessonPlayer("", 0)
                        val lesson = com.example.domain.english.EnglishA1Curriculum.lessonById(state.lessonId)
                        if (lesson == null) {
                            currentScreen = EnglishSubScreen.A1Curriculum
                        } else {
                            A1LessonPlayerContent(
                                lesson = lesson,
                                slideIndex = state.slideIndex,
                                speak = { text -> speak(text) },
                                onAdvance = { answeredCorrectly ->
                                    if (state.slideIndex < lesson.slides.size - 1) {
                                        currentScreen = EnglishSubScreen.A1LessonPlayer(lesson.id, state.slideIndex + 1)
                                    } else {
                                        lessonsCompleted += 1
                                        exercisesDone += 1
                                        coroutineScope.launch {
                                            progressRepository.addProgress(
                                                lessons = 1,
                                                exercises = 1,
                                                correct = if (answeredCorrectly) 1 else 0,
                                                mastered = if (answeredCorrectly) 1 else 0,
                                                reviewDue = if (answeredCorrectly) 0 else 1
                                            )
                                        }
                                        currentScreen = EnglishSubScreen.A1Curriculum
                                    }
                                },
                                onBack = { currentScreen = EnglishSubScreen.A1Curriculum }
                            )
                        }
                    }
                    is EnglishSubScreen.RecommendedLessonSuccess -> {
                        RecommendedLessonSuccessContent(
                            onFinish = {
                                // A real finished lesson: record it, then go back to the dashboard
                                lessonsCompleted += 1
                                exercisesDone += 4
                                coroutineScope.launch {
                                    progressRepository.addProgress(
                                        lessons = 1,
                                        exercises = 4,
                                        correct = 4,
                                        mastered = 1
                                    )
                                }
                                currentScreen = EnglishSubScreen.Dashboard
                            }
                        )
                    }
                }
            }
        }
    }
}

// ==========================================
// 1. DASHBOARD CONTENT (Matches Screen 20)
// ==========================================
@Composable
fun DashboardContent(
    userLevelCode: Int,
    userProgressPercentage: Int,
    lessonACompleted: Boolean,
    onNavigateToScreen: (EnglishSubScreen) -> Unit,
    exercisesDone: Int = 0,
    reviewDue: Int = 0,
    mistakesOpen: Int = 0
) {
    val levels = listOf(
        "غير محدد (ابدأ بتحديد مستواك) 🎯",
        "🔤 الحروف والأصوات (Pre-A1)",
        "🟢 مبتدئ (Level A1)",
        "🟡 فوق المبتدئ (Level A2)",
        "🔵 متوسط (Level B1)",
        "🟣 فوق المتوسط (Level B2)"
    )
    val currentLevelTitle = levels.getOrElse(userLevelCode) { "مستوى معتمد (${userLevelCode})" }
    val progressLabel = if (userLevelCode == 0) {
        "اضغط على «حدد مستواك» لتشخيص مستواك من الحروف حتى B2 عبر 40 سؤالاً"
    } else {
        "نسبة النجاح: $userProgressPercentage% • المراحل والوحدات مفتوحة وفق مستواك"
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        contentPadding = PaddingValues(bottom = 24.dp)
    ) {
        // Level Card (مستواك)
        item {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .shadow(elevation = 2.dp, shape = RoundedCornerShape(20.dp)),
                colors = CardDefaults.cardColors(containerColor = Color.White),
                shape = RoundedCornerShape(20.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Surface(
                                color = Color(0xFFF3E8FF),
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Text(
                                    text = if (userLevelCode == 0) "اختبار التشخيص 🎯" else "Level $userLevelCode",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color(0xFF7C5CFC),
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = currentLevelTitle,
                                fontSize = 17.sp,
                                fontWeight = FontWeight.Black,
                                color = Color(0xFF1E1B4B)
                            )
                        }
                        
                        Button(
                            onClick = { onNavigateToScreen(EnglishSubScreen.LevelAssessmentIntro) },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF7C5CFC)),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(Icons.Default.Tune, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("حدد مستواك", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = progressLabel,
                        fontSize = 11.5.sp,
                        color = Color(0xFF64748B),
                        fontWeight = FontWeight.Medium
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    LinearProgressIndicator(
                        progress = { if (userLevelCode == 0) 0.05f else userProgressPercentage / 100f },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                            .clip(CircleShape),
                        color = Color(0xFF7C5CFC),
                        trackColor = Color(0xFFE2E8F0)
                    )
                }
            }
        }

        // Recommended Lesson (مرشح ليك)
        item {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .shadow(elevation = 2.dp, shape = RoundedCornerShape(20.dp)),
                colors = CardDefaults.cardColors(containerColor = Color.White),
                shape = RoundedCornerShape(20.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .background(Color(0xFFFEF3C7), shape = CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Default.Star, contentDescription = null, tint = Color(0xFFF59E0B))
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text("مرشح ليك", fontSize = 11.sp, color = Color(0xFFF59E0B), fontWeight = FontWeight.Bold)
                            Text(
                                text = "حرف A",
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFF1E1B4B)
                            )
                            Text("حرف A • 4 دقائق • 4 تمارين", fontSize = 11.5.sp, color = Color(0xFF64748B))
                        }
                    }
                    
                    IconButton(
                        onClick = { onNavigateToScreen(EnglishSubScreen.RecommendedLessonTutorial(0)) },
                        modifier = Modifier
                            .size(40.dp)
                            .background(Color(0xFF7C5CFC), shape = CircleShape)
                    ) {
                        Icon(Icons.Default.PlayArrow, contentDescription = null, tint = Color.White)
                    }
                }
            }
        }

        // Quick Practice Grid
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(80.dp)
                        .background(Color.White, RoundedCornerShape(16.dp))
                        .border(1.dp, Color(0xFFE2E8F0), RoundedCornerShape(16.dp))
                        .clickable { onNavigateToScreen(EnglishSubScreen.MistakeTrackerScreen) }
                        .padding(12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Default.ErrorOutline, contentDescription = null, tint = Color(0xFFEF4444), modifier = Modifier.size(20.dp))
                        Spacer(modifier = Modifier.height(4.dp))
                        Text("نمط غلط مفتوح", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color(0xFF1E1B4B))
                        Text(if (mistakesOpen > 0) "$mistakesOpen نمط" else "مفيش غلط مفتوح", fontSize = 10.5.sp, color = Color(0xFF64748B))
                    }
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(80.dp)
                        .background(Color.White, RoundedCornerShape(16.dp))
                        .border(1.dp, Color(0xFFE2E8F0), RoundedCornerShape(16.dp))
                        .clickable { onNavigateToScreen(EnglishSubScreen.ReviewHub) }
                        .padding(12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Default.Refresh, contentDescription = null, tint = Color(0xFF3B82F6), modifier = Modifier.size(20.dp))
                        Spacer(modifier = Modifier.height(4.dp))
                        Text("مستحق مراجعة", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color(0xFF1E1B4B))
                        Text(if (reviewDue > 0) "$reviewDue عنصر" else "مفيش حاجة مستحقة", fontSize = 10.5.sp, color = Color(0xFF64748B))
                    }
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(80.dp)
                        .background(Color.White, RoundedCornerShape(16.dp))
                        .border(1.dp, Color(0xFFE2E8F0), RoundedCornerShape(16.dp))
                        .clickable { onNavigateToScreen(EnglishSubScreen.DailyExercises) }
                        .padding(12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Default.CalendarToday, contentDescription = null, tint = Color(0xFF10B981), modifier = Modifier.size(20.dp))
                        Spacer(modifier = Modifier.height(4.dp))
                        Text("تمرين النهارده", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color(0xFF1E1B4B))
                        Text(if (exercisesDone > 0) "$exercisesDone تمرين اتجاوب" else "لسه مفيش تمارين", fontSize = 10.5.sp, color = Color(0xFF64748B))
                    }
                }
            }
        }

        // Main Sequential Features Navigation List
        item {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Feature 1
                DashboardListItem(
                    title = "معلم الإنجليزية",
                    subtitle = "اسأل عن قاعدة أو كلمة أو غلطة — بيعرف مستواك",
                    icon = Icons.Default.SmartToy,
                    iconBg = Color(0xFFEEF2FF),
                    iconColor = Color(0xFF4F46E5),
                    isLocked = false,
                    onClick = { onNavigateToScreen(EnglishSubScreen.AiTutor) }
                )
                // Feature 2
                DashboardListItem(
                    title = "خطتي وجلسة النهارده",
                    subtitle = "مراجعة ⬅️ كلمات ⬅️ درس ⬅️ تدريب، على قد دقايقك",
                    icon = Icons.Default.Assignment,
                    iconBg = Color(0xFFF0FDF4),
                    iconColor = Color(0xFF16A34A),
                    isLocked = false,
                    onClick = { onNavigateToScreen(EnglishSubScreen.MyPlan) }
                )
                // Feature 3
                DashboardListItem(
                    title = "لوحة المتابعة",
                    subtitle = "المهارات والمستويات و١٤ يوم نشاط وخريطة المعرفة",
                    icon = Icons.Default.QueryStats,
                    iconBg = Color(0xFFFFF7ED),
                    iconColor = Color(0xFFEA580C),
                    isLocked = false,
                    onClick = { onNavigateToScreen(EnglishSubScreen.AnalyticsDashboard) }
                )
                // Feature 4
                DashboardListItem(
                    title = "مسار التعلم",
                    subtitle = "مسار كامل من الحروف لحد B2 — بيتفتح معاك",
                    icon = Icons.Default.Timeline,
                    iconBg = Color(0xFFFAF5FF),
                    iconColor = Color(0xFF9333EA),
                    isLocked = false,
                    onClick = { onNavigateToScreen(EnglishSubScreen.A1Curriculum) }
                )
                // Feature 5
                DashboardListItem(
                    title = "خريطة القواعد",
                    subtitle = "قواعد مستواك مرتّبة خطوة بخطوة",
                    icon = Icons.Default.Schema,
                    iconBg = Color(0xFFF0FDFA),
                    iconColor = Color(0xFF0D9488),
                    isLocked = false,
                    onClick = { onNavigateToScreen(EnglishSubScreen.GrammarMap) }
                )
                // Feature 6
                DashboardListItem(
                    title = "الكلمات",
                    subtitle = "قاموس مدمج — الكلمات بتفتح مع المسار",
                    icon = Icons.Default.AutoStories,
                    iconBg = Color(0xFFECFEFF),
                    iconColor = Color(0xFF0891B2),
                    isLocked = false,
                    onClick = { onNavigateToScreen(EnglishSubScreen.WordsDictionary) }
                )
                // Feature 7
                DashboardListItem(
                    title = "النطق",
                    subtitle = "أصوات إنجليزية بتمارين نطق",
                    icon = Icons.Default.RecordVoiceOver,
                    iconBg = Color(0xFFFFF1F2),
                    iconColor = Color(0xFFE11D48),
                    isLocked = userLevelCode == 0,
                    onClick = { onNavigateToScreen(EnglishSubScreen.PronunciationAssessment) }
                )
                // Feature 8
                DashboardListItem(
                    title = "الاستماع",
                    subtitle = "دروس استماع بأسئلة فهم",
                    icon = Icons.Default.Headset,
                    iconBg = Color(0xFFF8FAFC),
                    iconColor = Color(0xFF475569),
                    isLocked = userLevelCode == 0,
                    onClick = { onNavigateToScreen(EnglishSubScreen.ListeningComprehension) }
                )
                // Feature 9
                DashboardListItem(
                    title = "التحدث",
                    subtitle = "مواقف محادثة حقيقية بالصوت",
                    icon = Icons.Default.Forum,
                    iconBg = Color(0xFFFAF5FF),
                    iconColor = Color(0xFF7C5CFC),
                    isLocked = userLevelCode == 0,
                    onClick = { onNavigateToScreen(EnglishSubScreen.ConversationalSpeaking) }
                )
                // Feature 10
                DashboardListItem(
                    title = "القراءة",
                    subtitle = "قصص قراءة بمستوى متدرّج",
                    icon = Icons.Default.MenuBook,
                    iconBg = Color(0xFFFDF2F8),
                    iconColor = Color(0xFFDB2777),
                    isLocked = userLevelCode == 0,
                    onClick = { onNavigateToScreen(EnglishSubScreen.StoryReading) }
                )
                // Feature 11
                DashboardListItem(
                    title = "الكتابة",
                    subtitle = "مواضيع كتابة بتصحيح فوري",
                    icon = Icons.Default.HistoryEdu,
                    iconBg = Color(0xFFFFFBEB),
                    iconColor = Color(0xFFD97706),
                    isLocked = userLevelCode < 2,
                    onClick = { onNavigateToScreen(EnglishSubScreen.WritingPrompts) }
                )
                // Feature 12
                DashboardListItem(
                    title = "تمارين مجمعة",
                    subtitle = "ترجم • كون الجملة • صحح الغلطة — على اللي تفتح لك",
                    icon = Icons.Default.Task,
                    iconBg = Color(0xFFF0FDF4),
                    iconColor = Color(0xFF16A34A),
                    isLocked = userLevelCode < 2,
                    onClick = { onNavigateToScreen(EnglishSubScreen.DailyExercises) }
                )
                // Feature 13
                DashboardListItem(
                    title = "مركز المراجعة",
                    subtitle = if (reviewDue > 0) "$reviewDue جملة مستحقة للمراجعة" else "جلسة مراجعة من بنك الجمل",
                    icon = Icons.Default.PublishedWithChanges,
                    iconBg = Color(0xFFF8FAFC),
                    iconColor = Color(0xFF475569),
                    isLocked = false,
                    onClick = { onNavigateToScreen(EnglishSubScreen.ReviewHub) }
                )
                // Feature 15
                DashboardListItem(
                    title = "أخطائي",
                    subtitle = if (mistakesOpen > 0) "$mistakesOpen غلطة محفوظة" else "لسه مافيش أخطاء مسجلة",
                    icon = Icons.Default.MoodBad,
                    iconBg = Color(0xFFFFF1F2),
                    iconColor = Color(0xFFE11D48),
                    isLocked = false,
                    onClick = { onNavigateToScreen(EnglishSubScreen.MistakeTrackerScreen) }
                )
            }
        }
    }
}

@Composable
fun DashboardListItem(
    title: String,
    subtitle: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    iconBg: Color,
    iconColor: Color,
    isLocked: Boolean,
    onClick: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = !isLocked) { onClick() }
            .shadow(elevation = 1.dp, shape = RoundedCornerShape(16.dp)),
        colors = CardDefaults.cardColors(containerColor = if (isLocked) Color(0xFFF1F5F9).copy(alpha = 0.6f) else Color.White),
        shape = RoundedCornerShape(16.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .background(if (isLocked) Color(0xFFCBD5E1) else iconBg, shape = CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (isLocked) Icons.Default.Lock else icon,
                        contentDescription = null,
                        tint = if (isLocked) Color.White else iconColor,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column {
                    Text(
                        text = title,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (isLocked) Color(0xFF94A3B8) else Color(0xFF1E1B4B)
                    )
                    Text(
                        text = subtitle,
                        fontSize = 11.5.sp,
                        color = Color(0xFF64748B)
                    )
                }
            }
            
            if (!isLocked) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                    contentDescription = null,
                    tint = Color(0xFF94A3B8),
                    modifier = Modifier.size(16.dp)
                )
            } else {
                Text(
                    text = "مقفول",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFF94A3B8)
                )
            }
        }
    }
}

// ==========================================
// 2. LEVEL ASSESSMENT (Matches Intro & Quiz 1-5)
// ==========================================
@Composable
fun LevelAssessmentIntroContent(onStartQuiz: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 24.dp),
            colors = CardDefaults.cardColors(containerColor = Color.White),
            shape = RoundedCornerShape(20.dp),
            border = BorderStroke(1.dp, Color(0xFFF3E8FF))
        ) {
            Column(modifier = Modifier.padding(20.dp)) {
                Text(
                    text = "إزاي بيشتغل",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Black,
                    color = Color(0xFF1E1B4B)
                )
                Spacer(modifier = Modifier.height(12.dp))
                
                val bullets = listOf(
                    "• أسئلة من كل مستوى، من غير رد بعد كل سؤال — النتيجة في الآخر.",
                    "• لو عديت مستوى (70٪) بيتفتح لك اللي بعده وتبدأ منه.",
                    "• مش بيعلم أي حاجة «متقنة»: الإتقان بيتحسب من إجاباتك عبر الأيام، ومستواك الرسمي كمان.",
                    "• كل إجابة بتتسجل كدليل حقيقي — فمافيش داعي تخمن."
                )
                
                bullets.forEach { text ->
                    Text(
                        text = text,
                        fontSize = 13.5.sp,
                        color = Color(0xFF475569),
                        modifier = Modifier.padding(vertical = 4.dp),
                        lineHeight = 18.sp
                    )
                }
            }
        }
        
        Button(
            onClick = onStartQuiz,
            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF7C5CFC)),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 52.dp),
            shape = RoundedCornerShape(12.dp)
        ) {
            Text("ابدأ الاختبار", fontSize = 16.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
fun LevelAssessmentResultContent(
    userLevelCode: Int,
    userProgressPercentage: Int,
    onFinish: () -> Unit
) {
    val levels = listOf("Level 0 (مبتدئ تماماً)", "Level 1 (تمهيدي)", "Level 2 (مبتدئ)", "Level 3 (فوق المبتدئ)")
    
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = Icons.Default.CheckCircle,
            contentDescription = null,
            tint = Color(0xFF10B981),
            modifier = Modifier.size(72.dp)
        )
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = "اكتمل الاختبار! 🎉",
            fontSize = 22.sp,
            fontWeight = FontWeight.Black,
            color = Color(0xFF1E1B4B)
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = "نسبة إجاباتك الصحيحة: $userProgressPercentage%",
            fontSize = 15.sp,
            color = Color(0xFF475569)
        )
        Spacer(modifier = Modifier.height(16.dp))
        
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            colors = CardDefaults.cardColors(containerColor = Color.White),
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, Color(0xFFE2E8F0))
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text("مستواك الحالي المعتمد:", fontSize = 12.sp, color = Color(0xFF64748B))
                Text(
                    text = levels[userLevelCode],
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Black,
                    color = Color(0xFF7C5CFC)
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "تم فتح كافة الوحدات المتوافقة مع مستواك تلقائياً لتبدأ رحلتك التفاعلية فوراً!",
                    fontSize = 12.sp,
                    color = Color(0xFF475569),
                    textAlign = TextAlign.Center
                )
            }
        }
        
        Spacer(modifier = Modifier.height(24.dp))
        
        Button(
            onClick = onFinish,
            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF7C5CFC)),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp),
            shape = RoundedCornerShape(12.dp)
        ) {
            Text("العودة إلى لوحة التحكم", fontSize = 14.sp, fontWeight = FontWeight.Bold)
        }
    }
}

// ==========================================
// 3. MULTIPLAYER CHALLENGE ROOM (Matches Screen 8)
// ==========================================
// ==========================================
// 4. MISTAKE TRACKER (Matches Screen 7)
// ==========================================
@Composable
fun MistakeTrackerContent(userMistakes: List<String>) {
    val context = LocalContext.current
    var reloadKey by remember { mutableIntStateOf(0) }
    val mistakes = remember(reloadKey) { EnglishCurriculumRepository.getRecordedMistakes(context) }

    if (mistakes.isEmpty()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = Icons.Default.SentimentVerySatisfied,
                contentDescription = null,
                tint = Color(0xFF10B981),
                modifier = Modifier.size(72.dp)
            )
            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = "مافيش أخطاء مسجلة لسه",
                fontSize = 18.sp,
                fontWeight = FontWeight.Black,
                color = Color(0xFF1E1B4B)
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "أول ما تغلط في تمرين أو في النطق، الغلطة بتتسجل هنا بالإجابة الصح وسببها.",
                fontSize = 13.sp,
                color = Color(0xFF64748B),
                textAlign = TextAlign.Center
            )
        }
        return
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Text(
                text = "${mistakes.size} غلطة محفوظة، الأحدث الأول",
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = Color(0xFF4F46E5)
            )
        }
        items(mistakes) { mistake ->
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = Color.White),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, Color(0xFFFECACA))
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Error, contentDescription = null, tint = Color(0xFFEF4444))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = mistake.frontText,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Black,
                            color = Color(0xFF1E1B4B),
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = "×${mistake.mistakeCount}",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFFEF4444)
                        )
                    }
                    if (mistake.arabicExplanation.isNotBlank()) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = mistake.arabicExplanation,
                            fontSize = 12.5.sp,
                            color = Color(0xFF475569)
                        )
                    }
                    if (mistake.userSpeechLog.isNotBlank()) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "اللي كتبته أو نطقته: «${mistake.userSpeechLog}»",
                            fontSize = 12.sp,
                            color = Color(0xFFB91C1C)
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { speakWord(context, mistake.frontText) },
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Icon(Icons.Default.VolumeUp, contentDescription = null, tint = Color(0xFF7C5CFC), modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("اسمع الصح", fontSize = 12.sp, color = Color(0xFF7C5CFC), fontWeight = FontWeight.Bold)
                        }
                        OutlinedButton(
                            onClick = {
                                EnglishCurriculumRepository.removeMistake(context, mistake.id)
                                reloadKey++
                            },
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Icon(Icons.Default.Check, contentDescription = null, tint = Color(0xFF10B981), modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("اتعلمتها", fontSize = 12.sp, color = Color(0xFF10B981), fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}

/** نطق إنجليزي مباشر لكلمة من سجل الأخطاء بدون الحاجة لتمرير لامدا من الأعلى. */
private fun speakWord(context: android.content.Context, word: String) {
    runCatching {
        val engine = android.speech.tts.TextToSpeech(context.applicationContext) { status ->
            if (status == android.speech.tts.TextToSpeech.SUCCESS) {
                // التهيئة تمت، والنطق بيبدأ من الكول باك نفسه
            }
        }
        engine.language = java.util.Locale.US
        engine.setSpeechRate(0.9f)
        engine.speak(word, android.speech.tts.TextToSpeech.QUEUE_FLUSH, null, "mistake_word")
    }
}

@Composable
fun AiTutorContent(speak: (String) -> Unit) {
    val scope = rememberCoroutineScope()
    var queryText by remember { mutableStateOf("") }
    var isThinking by remember { mutableStateOf(false) }
    var lastError by remember { mutableStateOf<String?>(null) }
    val chatMessages = remember {
        mutableStateListOf(
            Pair(
                "أهلاً بيك. أنا معلم الإنجليزي بتاعك. اسألني أي حاجة في القواعد أو الكلمات وأنا أشرحها بالعربي المصري البسيط.",
                false
            )
        )
    }
    val keyboardController = LocalSoftwareKeyboardController.current

    fun sendQuestion() {
        val question = queryText.trim()
        if (question.isEmpty() || isThinking) return
        chatMessages.add(Pair(question, true))
        queryText = ""
        lastError = null
        keyboardController?.hide()
        isThinking = true
        val history = chatMessages.dropLast(1).takeLast(10)
        scope.launch {
            val result = com.example.domain.ai.FirebaseAiLogicClient.generateText(
                prompt = question,
                systemInstruction = ENGLISH_TUTOR_SYSTEM_PROMPT,
                chatHistory = history
            )
            isThinking = false
            result.onSuccess { reply ->
                if (reply.isBlank()) {
                    lastError = "مفيش رد رجع من الخدمة. جرب تبعت السؤال تاني."
                } else {
                    chatMessages.add(Pair(reply.trim(), false))
                }
            }.onFailure { error ->
                lastError = com.example.domain.ai.FirebaseAiLogicClient.formatArabicError(error)
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
    ) {
        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(chatMessages) { msg ->
                val isUser = msg.second
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start
                ) {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = if (isUser) Color(0xFF7C5CFC) else Color.White),
                        shape = RoundedCornerShape(16.dp),
                        border = if (isUser) null else BorderStroke(1.dp, Color(0xFFE2E8F0))
                    ) {
                        Text(
                            text = msg.first,
                            color = if (isUser) Color.White else Color(0xFF1E1B4B),
                            fontSize = 13.5.sp,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }
            }
            if (isThinking) {
                item {
                    Text(
                        text = "بيفكر...",
                        fontSize = 12.sp,
                        color = Color(0xFF64748B),
                        modifier = Modifier.padding(start = 8.dp)
                    )
                }
            }
        }

        lastError?.let { message ->
            Surface(
                color = Color(0xFFFFF7ED),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 6.dp)
            ) {
                Text(
                    text = message,
                    fontSize = 12.5.sp,
                    color = Color(0xFF9A3412),
                    modifier = Modifier.padding(10.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = queryText,
                onValueChange = { queryText = it },
                placeholder = { Text("اكتب سؤالك هنا بالكامل...") },
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(12.dp),
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { sendQuestion() })
            )
            IconButton(
                onClick = { sendQuestion() },
                enabled = queryText.isNotBlank() && !isThinking
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.Send,
                    contentDescription = "ابعت",
                    tint = if (queryText.isNotBlank() && !isThinking) Color(0xFF7C5CFC) else Color(0xFFCBD5E1)
                )
            }
        }
    }
}

private const val ENGLISH_TUTOR_SYSTEM_PROMPT =
    "أنت معلم لغة إنجليزية لمتعلم مصري مبتدئ. اشرح بالعربي المصري البسيط، واكتب الكلمات والجمل الإنجليزية " +
        "بالإنجليزية. خلي الإجابة قصيرة وواضحة من 3 إلى 6 سطور، وبعد الشرح مثال إنجليزي ومعناه بالعربي. " +
        "لو السؤال مش عن تعلم الإنجليزية، رجّع السؤال بلطف لتعلم الإنجليزية. " +
        "ممنوع تذكر أي اسم موديل أو مزود أو تفاصيل تقنية عن نفسك أو عن طريقة عملك."

@Composable
fun MyPlanContent() {
    var showSessionModal by remember { mutableStateOf(false) }
    var currentSessionStep by remember { mutableIntStateOf(0) } // 0: Grammar, 1: Words, 2: Pronunciation, 3: Listening

    if (showSessionModal) {
        AlertDialog(
            onDismissRequest = { showSessionModal = false },
            confirmButton = {
                Button(
                    onClick = {
                        if (currentSessionStep < 3) currentSessionStep++ else showSessionModal = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF7C5CFC))
                ) {
                    Text(if (currentSessionStep < 3) "التالي ➡️" else "إنهاء الجلسة 🎉")
                }
            },
            dismissButton = {
                TextButton(onClick = { showSessionModal = false }) {
                    Text("إغلاق")
                }
            },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = Color(0xFF7C5CFC))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("جلسة اليوم المخصصة (١٥ دقيقة)", fontSize = 20.sp, fontWeight = FontWeight.Bold)
                }
            },
            text = {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("الخطوة ${currentSessionStep + 1} من ٤", fontSize = 12.sp, color = Color(0xFF7C5CFC), fontWeight = FontWeight.Bold)
                        Text("مستوى A2", fontSize = 12.sp, color = Color(0xFF10B981), fontWeight = FontWeight.Bold)
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    LinearProgressIndicator(
                        progress = { (currentSessionStep + 1) / 4f },
                        modifier = Modifier.fillMaxWidth().height(6.dp),
                        color = Color(0xFF7C5CFC),
                        trackColor = Color(0xFFE2E8F0)
                    )
                    Spacer(modifier = Modifier.height(16.dp))

                    when (currentSessionStep) {
                        0 -> {
                            Text("١. قواعد: المضارع البسيط والماضي البسيط", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            Spacer(modifier = Modifier.height(6.dp))
                            Text("المضارع البسيط يعبر عن العادات (I play tennis), بينما الماضي البسيط يعبر عن حدث انتهى (I played tennis yesterday).", fontSize = 13.sp, color = Color(0xFF475569))
                        }
                        1 -> {
                            Text("٢. كلمات: ٢٠ كلمة جديدة من مستوى A2", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            Spacer(modifier = Modifier.height(6.dp))
                            Text("كلمات اليوم: Achieve (يحقق), Challenge (تحدي), Efficient (فعال), Solution (حل).", fontSize = 13.sp, color = Color(0xFF475569))
                        }
                        2 -> {
                            Text("٣. نطق: اختبار الثنائيات /b/ و /p/", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            Spacer(modifier = Modifier.height(6.dp))
                            Text("انطق الكلمتين لتحديد الفرق: Pat vs Bat. اضغط على الميكروفون للتسجيل.", fontSize = 13.sp, color = Color(0xFF475569))
                        }
                        3 -> {
                            Text("٤. استماع: محادثة طلب القهوة في الكافيه", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            Spacer(modifier = Modifier.height(6.dp))
                            Text("استمع للحوار: \"Can I get a medium cappuccino with oat milk, please?\"", fontSize = 13.sp, color = Color(0xFF475569))
                        }
                    }
                }
            }
        )
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFFF8FAFC))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Hero Session Card
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = Color(0xFF1E1B4B)),
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(20.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .background(Color(0xFF7C5CFC).copy(alpha = 0.3f), RoundedCornerShape(28.dp))
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Text("١٥ دقيقة • ٤ مهارات مدمجة", fontSize = 11.sp, color = Color(0xFFA5B4FC), fontWeight = FontWeight.Bold)
                        }
                        Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = Color(0xFFFBBF24))
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    Text("جلسة النهارده المخصصة 🚀", fontSize = 19.sp, fontWeight = FontWeight.Black, color = Color.White)
                    Spacer(modifier = Modifier.height(4.dp))
                    Text("جلسة ذكية مصممة لك بناءً على مستواك A2 وأخطائك الأخيرة في التكرار المتباعد.", fontSize = 12.5.sp, color = Color(0xFFCBD5E1))
                    Spacer(modifier = Modifier.height(16.dp))
                    Button(
                        onClick = { showSessionModal = true },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF7C5CFC)),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 46.dp)
                    ) {
                        Text("ابدأ الجلسة الآن 🚀", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        // Progress Card
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = Color.White),
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, Color(0xFFE2E8F0)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("المستوى الحالي: A2 (مبتدئ متقدم)", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Color(0xFF1E1B4B))
                        Text("٤٥%", fontSize = 14.sp, fontWeight = FontWeight.Black, color = Color(0xFF7C5CFC))
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    LinearProgressIndicator(
                        progress = { 0.45f },
                        modifier = Modifier.fillMaxWidth().height(8.dp),
                        color = Color(0xFF7C5CFC),
                        trackColor = Color(0xFFEEF2FF)
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text("تم إنجاز ٤٥% من خريطة الطريق الإجمالية لتعلم الإنجليزية.", fontSize = 11.5.sp, color = Color(0xFF64748B))
                }
            }
        }

        // Today Tasks Breakdown Header
        item {
            Text("قائمة مهام الجلسة اليومية:", fontSize = 15.sp, fontWeight = FontWeight.Black, color = Color(0xFF1E1B4B))
        }

        // Tasks List Items
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = Color.White),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, Color(0xFFE2E8F0)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    // Task 1
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.CheckCircle, contentDescription = null, tint = Color(0xFF10B981), modifier = Modifier.size(20.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Column {
                                Text("١. قواعد: المضارع والماضي البسيط (٥ د)", fontSize = 13.5.sp, fontWeight = FontWeight.Bold)
                                Text("شرح وتطبيق أمثلة يومية", fontSize = 11.sp, color = Color(0xFF64748B))
                            }
                        }
                        Text("مكتمل ✅", fontSize = 11.sp, color = Color(0xFF10B981), fontWeight = FontWeight.Bold)
                    }

                    HorizontalDivider(color = Color(0xFFF1F5F9))

                    // Task 2
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.HourglassTop, contentDescription = null, tint = Color(0xFF7C5CFC), modifier = Modifier.size(20.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Column {
                                Text("٢. كلمات: ٢٠ كلمة جديدة من A2 (٤ د)", fontSize = 13.5.sp, fontWeight = FontWeight.Bold)
                                Text("حفظ بالصور والنطق التفاعلي", fontSize = 11.sp, color = Color(0xFF64748B))
                            }
                        }
                        Text("جاري التعلم ⚡", fontSize = 11.sp, color = Color(0xFF7C5CFC), fontWeight = FontWeight.Bold)
                    }

                    HorizontalDivider(color = Color(0xFFF1F5F9))

                    // Task 3
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Lock, contentDescription = null, tint = Color(0xFF94A3B8), modifier = Modifier.size(20.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Column {
                                Text("٣. نطق: اختبار الثنائيات /b/ و /p/ (٣ د)", fontSize = 13.5.sp, fontWeight = FontWeight.Bold, color = Color(0xFF64748B))
                                Text("تقييم الصوت الذكي بالـ AI", fontSize = 11.sp, color = Color(0xFF94A3B8))
                            }
                        }
                        Text("قيد الانتظار 🔒", fontSize = 11.sp, color = Color(0xFF94A3B8))
                    }

                    HorizontalDivider(color = Color(0xFFF1F5F9))

                    // Task 4
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Lock, contentDescription = null, tint = Color(0xFF94A3B8), modifier = Modifier.size(20.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Column {
                                Text("٤. استماع: محادثة طلب القهوة (٣ د)", fontSize = 13.5.sp, fontWeight = FontWeight.Bold, color = Color(0xFF64748B))
                                Text("سماع الاستجابة والأسئلة السريعة", fontSize = 11.sp, color = Color(0xFF94A3B8))
                            }
                        }
                        Text("قيد الانتظار 🔒", fontSize = 11.sp, color = Color(0xFF94A3B8))
                    }
                }
            }
        }

        // Spaced Repetition Section
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = Color(0xFFEEF2FF)),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Psychology, contentDescription = null, tint = Color(0xFF7C5CFC))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("جدول التكرار المتباعد اليومي (Spaced Repetition)", fontSize = 14.5.sp, fontWeight = FontWeight.Black, color = Color(0xFF1E1B4B))
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text("كلمات وقواعد تحتاج مراجعته اليوم لمنع النسيان المفهومي:", fontSize = 12.sp, color = Color(0xFF475569))
                    Spacer(modifier = Modifier.height(12.dp))

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("Apple 🍎", "Book 📖", "Water 💧", "Friend 🤝", "Study 📚").forEach { word ->
                            Box(
                                modifier = Modifier
                                    .background(Color.White, RoundedCornerShape(20.dp))
                                    .border(1.dp, Color(0xFFCBD5E1), RoundedCornerShape(20.dp))
                                    .padding(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Text(word, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color(0xFF1E1B4B))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun AnalyticsDashboardContent() {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFFF8FAFC))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Card(
            colors = CardDefaults.cardColors(containerColor = Color.White),
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, Color(0xFFE2E8F0)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text("لوحة المتابعة والنشاط (14-Day Heatmap)", fontSize = 15.sp, fontWeight = FontWeight.Black, color = Color(0xFF1E1B4B))
                Spacer(modifier = Modifier.height(4.dp))
                Text("متابعة الاستمرارية اليومية وإجمالي الساعات المنجزة.", fontSize = 12.sp, color = Color(0xFF64748B))
                Spacer(modifier = Modifier.height(16.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    repeat(14) { index ->
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(
                                modifier = Modifier
                                    .width(14.dp)
                                    .height(if (index % 2 == 0) 48.dp else 16.dp)
                                    .background(if (index % 2 == 0) Color(0xFF10B981) else Color(0xFFCBD5E1), RoundedCornerShape(4.dp))
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text("${index + 1}", fontSize = 9.sp, color = Color(0xFF64748B))
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun LearningPathContent(userLevelCode: Int, onSelectLesson: (EnglishSubScreen) -> Unit) {
    var selectedLevelTab by remember { mutableIntStateOf(0) } // 0: All, 1: A1, 2: A2, 3: B1, 4: B2

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFFF8FAFC))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Hero Header
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = Color(0xFFEEF2FF)),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("مسار التعلم والتحديات التتابعية 🗺️", fontSize = 17.sp, fontWeight = FontWeight.Black, color = Color(0xFF1E1B4B))
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = if (userLevelCode == 0)
                                    "قم بإجراء اختبار تحديد المستوى لتشخيص مستواك وفتح المراحل المتوافقة فوراً."
                                else
                                    "مستواك الحالي: Level $userLevelCode • تم فتح المراحل المناسبة بناءً على نتيجتك في الاختبار.",
                                fontSize = 12.sp,
                                color = Color(0xFF475569)
                            )
                        }

                        Button(
                            onClick = { onSelectLesson(EnglishSubScreen.LevelAssessmentIntro) },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF6C5CE7)),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text("تحديد المستوى 🎯", fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        // Level Filter Chips
        item {
            ScrollableTabRow(
                selectedTabIndex = selectedLevelTab,
                edgePadding = 0.dp,
                containerColor = Color.Transparent,
                divider = {}
            ) {
                listOf("الكل", "مستوى A1 (مبتدئ)", "مستوى A2 (مبتدئ متقدم)", "مستوى B1 (متوسط)", "مستوى B2 (فوق المتوسط)").forEachIndexed { idx, label ->
                    Tab(
                        selected = selectedLevelTab == idx,
                        onClick = { selectedLevelTab = idx },
                        text = {
                            Text(
                                label,
                                fontSize = 12.sp,
                                fontWeight = if (selectedLevelTab == idx) FontWeight.Bold else FontWeight.Normal,
                                color = if (selectedLevelTab == idx) Color(0xFF7C5CFC) else Color(0xFF64748B)
                            )
                        }
                    )
                }
            }
        }

        // LEVEL A1 SECTION
        if (selectedLevelTab == 0 || selectedLevelTab == 1) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("مستوى A1 (أساسيات اللغة الإنجليزية)", fontSize = 15.sp, fontWeight = FontWeight.Black, color = Color(0xFF1E1B4B))
                    Button(
                        onClick = { onSelectLesson(EnglishSubScreen.LevelAssessmentIntro) },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF10B981)),
                        shape = RoundedCornerShape(20.dp),
                        modifier = Modifier.heightIn(min = 32.dp)
                    ) {
                        Text("اختبار تحديد المستوى 📝", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }

            listOf(
                Triple("وحدة ١: الحروف والأصوات الأساسية (Alphabet & Phonics)", "حروف A-Z والتمييز السمعي للأصوات القصيرة", if (userLevelCode >= 2) "مكتمل ومتجاوز ✅" else if (userLevelCode == 1) "ابدأ هنا 🚀 (حرف A)" else "جاري التعلم ⚡"),
                Triple("وحدة ٢: ضمائر الفاعل والجمل البسيطة", "I, You, He, She, It, We, They وتكوين الجملة", if (userLevelCode >= 2) "مكتمل ومتجاوز ✅" else "مفتوح 🔓"),
                Triple("وحدة ٣: الكلمات اليومية الشائعة (١٠٠ كلمة)", "الأرقام، الألوان، العائلة، والأيام", if (userLevelCode >= 3) "مكتمل ومتجاوز ✅" else "مفتوح 🔓"),
                Triple("وحدة ٤: قواعد A1 الأساسية (Verb To Be & Articles)", "am, is, are وأدوات النكرة a/an", if (userLevelCode >= 3) "مكتمل ومتجاوز ✅" else "مفتوح 🔓")
            ).forEachIndexed { idx, unit ->
                item {
                    val isDone = unit.third.contains("مكتمل")
                    val isStart = unit.third.contains("ابدأ")
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelectLesson(EnglishSubScreen.RecommendedLessonTutorial(0)) },
                        colors = CardDefaults.cardColors(containerColor = Color.White),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, if (isStart) Color(0xFF7C5CFC) else Color(0xFFE2E8F0))
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(unit.first, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Color(0xFF1E1B4B))
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(unit.second, fontSize = 11.5.sp, color = Color(0xFF64748B))
                            }
                            Box(
                                modifier = Modifier
                                    .background(
                                        if (isDone) Color(0xFFD1FAE5) else if (isStart) Color(0xFFEDE9FE) else Color(0xFFF1F5F9),
                                        RoundedCornerShape(20.dp)
                                    )
                                    .padding(horizontal = 10.dp, vertical = 4.dp)
                            ) {
                                Text(
                                    unit.third,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isDone) Color(0xFF059669) else if (isStart) Color(0xFF6C5CE7) else Color(0xFF475569)
                                )
                            }
                        }
                    }
                }
            }
        }

        // LEVEL A2 SECTION
        if (selectedLevelTab == 0 || selectedLevelTab == 2) {
            val isA2Unlocked = userLevelCode >= 3
            item {
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("مستوى A2 (مبتدئ متقدم)", fontSize = 15.sp, fontWeight = FontWeight.Black, color = Color(0xFF1E1B4B))
                    Button(
                        onClick = { onSelectLesson(EnglishSubScreen.LevelAssessmentIntro) },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF7C5CFC)),
                        shape = RoundedCornerShape(20.dp),
                        modifier = Modifier.heightIn(min = 32.dp)
                    ) {
                        Text("اختبار Level A2 📝", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }

            listOf(
                Triple("وحدة ١: زمن المضارع والماضي البسيط", "Present & Past Simple Tenses", if (isA2Unlocked) (if (userLevelCode >= 4) "مكتمل ومتجاوز ✅" else "مفتوح للدراسة 🔓") else "مقفول 🔒 (اجتز اختبار A2)"),
                Triple("وحدة ٢: الأفعال المساعدة وحروف الجر", "Auxiliary Verbs & Prepositions of Time/Place", if (isA2Unlocked) (if (userLevelCode >= 4) "مكتمل ومتجاوز ✅" else "مفتوح للدراسة 🔓") else "مقفول 🔒 (اجتز اختبار A2)"),
                Triple("وحدة ٣: كلمات A2 الشائعة (٢٠٠ كلمة)", "الوظائف، السفر، الطعام، والأنشطة", if (isA2Unlocked) (if (userLevelCode >= 4) "مكتمل ومتجاوز ✅" else "مفتوح للدراسة 🔓") else "مقفول 🔒 (اجتز اختبار A2)")
            ).forEach { unit ->
                item {
                    val isUnlocked = isA2Unlocked
                    val isDone = unit.third.contains("مكتمل")
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = isUnlocked) {
                                onSelectLesson(EnglishSubScreen.GrammarMap)
                            },
                        colors = CardDefaults.cardColors(containerColor = if (isUnlocked) Color.White else Color(0xFFF8FAFC)),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, if (isUnlocked) Color(0xFFE2E8F0) else Color(0xFFF1F5F9))
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(unit.first, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = if (isUnlocked) Color(0xFF1E1B4B) else Color(0xFF64748B))
                                Text(unit.second, fontSize = 11.5.sp, color = if (isUnlocked) Color(0xFF64748B) else Color(0xFF94A3B8))
                            }
                            if (isUnlocked) {
                                Box(
                                    modifier = Modifier
                                        .background(if (isDone) Color(0xFFD1FAE5) else Color(0xFFFEF3C7), RoundedCornerShape(20.dp))
                                        .padding(horizontal = 10.dp, vertical = 4.dp)
                                ) {
                                    Text(
                                        unit.third,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (isDone) Color(0xFF059669) else Color(0xFFB45309)
                                    )
                                }
                            } else {
                                Icon(Icons.Default.Lock, contentDescription = null, tint = Color(0xFF94A3B8))
                            }
                        }
                    }
                }
            }
        }

        // LEVEL B1 SECTION
        if (selectedLevelTab == 0 || selectedLevelTab == 3) {
            val isB1Unlocked = userLevelCode >= 4
            item {
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("مستوى B1 (متوسط)", fontSize = 15.sp, fontWeight = FontWeight.Black, color = Color(0xFF1E1B4B))
                    Button(
                        onClick = { onSelectLesson(EnglishSubScreen.LevelAssessmentIntro) },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF6C5CE7)),
                        shape = RoundedCornerShape(20.dp),
                        modifier = Modifier.heightIn(min = 32.dp)
                    ) {
                        Text("اختبار Level B1 📝", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
            listOf(
                Triple("وحدة ١: الأزمنة المركبة (Present Perfect)", "المضارع التام والماضي المستمر", if (isB1Unlocked) (if (userLevelCode >= 5) "مكتمل ومتجاوز ✅" else "مفتوح للدراسة 🔓") else "مقفول 🔒 (اجتز اختبار B1)"),
                Triple("وحدة ٢: محادثات واستماع متقدم", "الحوارات اليومية والطلاقة الكلامية", if (isB1Unlocked) (if (userLevelCode >= 5) "مكتمل ومتجاوز ✅" else "مفتوح للدراسة 🔓") else "مقفول 🔒 (اجتز اختبار B1)")
            ).forEach { unit ->
                item {
                    val isUnlocked = isB1Unlocked
                    val isDone = unit.third.contains("مكتمل")
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = isUnlocked) {
                                onSelectLesson(EnglishSubScreen.ConversationalSpeaking)
                            },
                        colors = CardDefaults.cardColors(containerColor = if (isUnlocked) Color.White else Color(0xFFF8FAFC)),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, if (isUnlocked) Color(0xFFE2E8F0) else Color(0xFFF1F5F9))
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(unit.first, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = if (isUnlocked) Color(0xFF1E1B4B) else Color(0xFF64748B))
                                Text(unit.second, fontSize = 11.5.sp, color = if (isUnlocked) Color(0xFF64748B) else Color(0xFF94A3B8))
                            }
                            if (isUnlocked) {
                                Box(
                                    modifier = Modifier
                                        .background(if (isDone) Color(0xFFD1FAE5) else Color(0xFFE0F2FE), RoundedCornerShape(20.dp))
                                        .padding(horizontal = 10.dp, vertical = 4.dp)
                                ) {
                                    Text(
                                        unit.third,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (isDone) Color(0xFF059669) else Color(0xFF0369A1)
                                    )
                                }
                            } else {
                                Icon(Icons.Default.Lock, contentDescription = null, tint = Color(0xFF94A3B8))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun WordsDictionaryContent(speak: (String) -> Unit) {
    var searchQuery by remember { mutableStateOf("") }
    var selectedLevelTab by remember { mutableIntStateOf(0) } // 0: All, 1: Level 1, 2: Level 2, 3: Level 3, 4: Level 4

    val dictionaryData = listOf(
        // ================= LEVEL 1 (A1 - Starter / Basic Words) =================
        Triple("apple", "تفاحة - [ˈæp.əl]", 1),
        Triple("ant", "نملة - [ænt]", 1),
        Triple("actor", "ممثل - [ˈæk.tər]", 1),
        Triple("air", "هواء - [eər]", 1),
        Triple("animal", "حيوان - [ˈæn.ɪ.məl]", 1),
        Triple("arm", "ذراع - [ɑːm]", 1),
        Triple("art", "فن - [ɑːt]", 1),
        Triple("bag", "حقيبة / شنطة - [bæɡ]", 1),
        Triple("ball", "كرة - [bɔːl]", 1),
        Triple("banana", "موزة - [bəˈnɑː.nə]", 1),
        Triple("bank", "بنك / مصرف - [bæŋk]", 1),
        Triple("bear", "دب - [beər]", 1),
        Triple("bed", "سرير - [bed]", 1),
        Triple("bird", "طائر / عصفور - [bɜːd]", 1),
        Triple("black", "أسود - [blæk]", 1),
        Triple("blue", "أزرق - [bluː]", 1),
        Triple("boat", "قارب / مركب - [bəʊt]", 1),
        Triple("book", "كتاب - [bʊk]", 1),
        Triple("boy", "ولد - [bɔɪ]", 1),
        Triple("bread", "خبز - [bred]", 1),
        Triple("brother", "أخ - [ˈbrʌð.ər]", 1),
        Triple("bus", "حافلة / أتوبيس - [bʌs]", 1),
        Triple("butter", "زبدة - [ˈbʌt.ər]", 1),
        Triple("cake", "كعكة / كيك - [keɪk]", 1),
        Triple("car", "سيارة - [kɑːr]", 1),
        Triple("cat", "قطة - [kæt]", 1),
        Triple("chair", "كرسي - [tʃeər]", 1),
        Triple("cheese", "جبنة - [tʃiːz]", 1),
        Triple("chicken", "دجاج - [ˈtʃɪk.ɪn]", 1),
        Triple("child", "طفل - [tʃaɪld]", 1),
        Triple("city", "مدينة - [ˈsɪt.i]", 1),
        Triple("clean", "نظيف / ينظف - [kliːn]", 1),
        Triple("clock", "ساعة حائط - [klɒk]", 1),
        Triple("coat", "معطف / بالطو - [kəʊt]", 1),
        Triple("coffee", "قهوة - [ˈkɒf.i]", 1),
        Triple("cold", "بارد / برد - [kəʊld]", 1),
        Triple("color", "لون - [ˈkʌl.ər]", 1),
        Triple("cow", "بقرة - [kaʊ]", 1),
        Triple("cup", "فنجان / كوب - [kʌp]", 1),
        Triple("day", "يوم - [deɪ]", 1),
        Triple("doctor", "طبيب / دكتور - [ˈdɒk.tər]", 1),
        Triple("dog", "كلب - [dɒɡ]", 1),
        Triple("door", "باب - [dɔːr]", 1),
        Triple("drink", "يشرب / مشروب - [drɪŋk]", 1),
        Triple("egg", "بيضة - [eɡ]", 1),
        Triple("eye", "عين - [aɪ]", 1),
        Triple("family", "عائلة / أسرة - [ˈfæm.əl.i]", 1),
        Triple("father", "أب - [ˈfɑː.ðər]", 1),
        Triple("fish", "سمكة / سمك - [fɪʃ]", 1),
        Triple("food", "طعام / أكل - [fuːd]", 1),
        Triple("friend", "صديق - [frend]", 1),
        Triple("fruit", "فاكهة - [fruːt]", 1),
        Triple("girl", "بنت - [ɡɜːl]", 1),
        Triple("glass", "كوب زجاج / زجاج - [ɡlɑːs]", 1),
        Triple("goodbye", "مع السلامة - [ˌɡʊdˈbaɪ]", 1),
        Triple("green", "أخضر - [ɡriːn]", 1),
        Triple("hand", "يد - [hænd]", 1),
        Triple("hat", "قبعة / طاقية - [hæt]", 1),
        Triple("hello", "أهلاً / مرحباً - [həˈləʊ]", 1),
        Triple("horse", "حصان - [hɔːs]", 1),
        Triple("house", "منزل / بيت - [haʊs]", 1),
        Triple("ice", "ثلج - [aɪs]", 1),
        Triple("juice", "عصير - [dʒuːs]", 1),
        Triple("key", "مفتاح - [kiː]", 1),
        Triple("king", "ملك - [kɪŋ]", 1),
        Triple("lamp", "مصباح / لمبة - [læmp]", 1),
        Triple("lemon", "ليمون - [ˈlem.ən]", 1),
        Triple("letter", "خطاب / حرف - [ˈlet.ər]", 1),
        Triple("lion", "أسد - [ˈlaɪ.ən]", 1),
        Triple("man", "رجل - [mæn]", 1),
        Triple("milk", "حليب / لبن - [mɪlk]", 1),
        Triple("money", "نقود / فلوس - [ˈmʌn.i]", 1),
        Triple("mother", "أم - [ˈmʌð.ər]", 1),
        Triple("night", "ليل / ليلة - [naɪt]", 1),
        Triple("orange", "برتقال / برتقالي - [ˈɒr.ɪndʒ]", 1),
        Triple("pen", "قلم جاف - [pen]", 1),
        Triple("pencil", "قلم رصاص - [ˈpen.səl]", 1),
        Triple("phone", "هاتف / تليفون - [fəʊn]", 1),
        Triple("picture", "صورة - [ˈpɪk.tʃər]", 1),
        Triple("pink", "وردي / بنبي - [pɪŋk]", 1),
        Triple("plane", "طائرة - [pleɪn]", 1),
        Triple("please", "من فضلك - [pliːz]", 1),
        Triple("rain", "مطر - [reɪn]", 1),
        Triple("red", "أحمر - [red]", 1),
        Triple("rice", "أرز - [raɪs]", 1),
        Triple("river", "نهر - [ˈrɪv.ər]", 1),
        Triple("school", "مدرسة - [skuːl]", 1),
        Triple("shoe", "حذاء - [ʃuː]", 1),
        Triple("sister", "أخت - [ˈsɪs.tər]", 1),
        Triple("star", "نجمة - [stɑːr]", 1),
        Triple("student", "طالب - [ˈstjuː.dənt]", 1),
        Triple("sun", "شمس - [sʌn]", 1),
        Triple("table", "طاولة / تربيزة - [ˈteɪ.bəl]", 1),
        Triple("tea", "شاي - [tiː]", 1),
        Triple("teacher", "معلم / مدرس - [ˈtiː.tʃər]", 1),
        Triple("thank you", "شكراً لك - [θæŋk juː]", 1),
        Triple("time", "وقت / زمن - [taɪm]", 1),
        Triple("tree", "شجرة - [triː]", 1),
        Triple("water", "ماء - [ˈwɔː.tər]", 1),
        Triple("window", "شباك / نافذة - [ˈwɪn.dəʊ]", 1),
        Triple("yellow", "أصفر - [ˈjel.əʊ]", 1),

        // ================= LEVEL 2 (A2 - Elementary Words) =================
        Triple("ability", "قدرة / مهارة - [əˈbɪl.ə.ti]", 2),
        Triple("abroad", "في الخارج / سفر - [əˈbrɔːd]", 2),
        Triple("accept", "يقبل / يوافق - [əkˈsept]", 2),
        Triple("accident", "حادث - [ˈæk.sɪ.dənt]", 2),
        Triple("achieve", "يحقق / ينجز - [əˈtʃiːv]", 2),
        Triple("activity", "نشاط - [ækˈtɪv.ə.ti]", 2),
        Triple("advice", "نصيحة - [ədˈvaɪs]", 2),
        Triple("afraid", "خائف - [əˈfreɪd]", 2),
        Triple("airport", "مطار - [ˈeə.pɔːt]", 2),
        Triple("allow", "يسمح / يأذن - [əˈlaʊ]", 2),
        Triple("already", "بالفعل / سبق أن - [ɔːlˈred.i]", 2),
        Triple("amount", "كمية / مبلغ - [əˈmaʊnt]", 2),
        Triple("ancient", "قديم جداً / عتيق - [ˈeɪn.ʃənt]", 2),
        Triple("angry", "غاضب / زعلان - [ˈæŋ.ɡri]", 2),
        Triple("annoy", "يضايق / يزعج - [əˈnɔɪ]", 2),
        Triple("anxious", "قلق / متوتر - [ˈæŋk.ʃəs]", 2),
        Triple("apartment", "شقة سكنية - [əˈpɑːt.mənt]", 2),
        Triple("appear", "يظهر / يبدو - [əˈpɪər]", 2),
        Triple("arrive", "يصل - [əˈraɪv]", 2),
        Triple("article", "مقالة / أداة - [ˈɑː.tɪ.kəl]", 2),
        Triple("asleep", "نائم - [əˈsliːp]", 2),
        Triple("attack", "يهاجم / هجوم - [əˈtæk]", 2),
        Triple("attend", "يحضر - [əˈtend]", 2),
        Triple("attention", "انتباه / اهتمام - [əˈten.ʃən]", 2),
        Triple("attractive", "جذاب / جميل - [əˈtræk.tɪv]", 2),
        Triple("audience", "جمهور / مشاهدين - [ˈɔː.di.əns]", 2),
        Triple("author", "مؤلف / كاتب - [ˈɔː.θər]", 2),
        Triple("available", "متاح / متوفر - [əˈveɪ.lə.bəl]", 2),
        Triple("avoid", "يتجنب / يتفادى - [əˈvɔɪd]", 2),
        Triple("awesome", "رائع / مذهل - [ˈɔː.səm]", 2),
        Triple("awful", "سيء جداً / فظيع - [ˈɔː.fəl]", 2),
        Triple("bake", "يخبز - [beɪk]", 2),
        Triple("balance", "توازن - [ˈbæl.əns]", 2),
        Triple("beach", "شاطئ - [biːts]", 2),
        Triple("beautiful", "جميل - [ˈbjuː.tɪ.fəl]", 2),
        Triple("become", "يصبح - [bɪˈkʌm]", 2),
        Triple("behavior", "سلوك - [bɪˈheɪ.vjər]", 2),
        Triple("behind", "خلف / وراء - [bɪˈhaɪnd]", 2),
        Triple("believe", "يعتقد / يصدق - [bɪˈliːv]", 2),
        Triple("belong", "ينتمي إلى / يخص - [bɪˈlɒŋ]", 2),
        Triple("beside", "بجوار / بجانب - [bɪˈsaɪd]", 2),
        Triple("better", "أفضل - [ˈbet.ər]", 2),
        Triple("between", "بين - [bɪˈtwiːn]", 2),
        Triple("bicycle", "دراجة / عجلة - [ˈbaɪ.sɪ.kəl]", 2),
        Triple("borrow", "يستعير / يتسلف - [ˈbɒr.əʊ]", 2),
        Triple("bottle", "زجاجة / إزازة - [ˈbɒt.əl]", 2),
        Triple("bottom", "قاع / أسفل - [ˈbɒt.əm]", 2),
        Triple("brave", "شجاع - [breɪv]", 2),
        Triple("bridge", "جسر / كوبري - [brɪdʒ]", 2),
        Triple("bright", "مشرق / لامع - [braɪt]", 2),
        Triple("building", "مبنى / عمارة - [ˈbɪl.dɪŋ]", 2),
        Triple("busy", "مشغول / زحمة - [ˈbɪz.i]", 2),
        Triple("camera", "كاميرا - [ˈkæm.ərə]", 2),
        Triple("candle", "شمعة - [ˈkæn.dəl]", 2),

        // ================= LEVEL 3 (B1 - Intermediate Words) =================
        Triple("background", "خلفية / بيئة - [ˈbæk.ɡraʊnd]", 3),
        Triple("bargain", "صفقة / فصال - [ˈbɑː.ɡɪn]", 3),
        Triple("benefit", "فائدة / منفعة - [ˈben.ɪ.fɪt]", 3),
        Triple("breathe", "يتنفس - [briːð]", 3),
        Triple("budget", "ميزانية مالية - [ˈbʌdʒ.ɪt]", 3),
        Triple("candidate", "مرشح لوظيفة - [ˈkæn.dɪ.dət]", 3),
        Triple("challenge", "تحدي - [ˈtʃæl.ɪndʒ]", 3),
        Triple("character", "شخصية - [ˈkær.ək.tər]", 3),
        Triple("charity", "جمعية خيرية - [ˈtʃær.ə.ti]", 3),
        Triple("climate", "مناخ / طقس - [ˈklaɪ.mət]", 3),
        Triple("column", "عمود / خانة - [ˈkɒl.əm]", 3),
        Triple("combine", "دمج / يربط - [kəmˈbaɪn]", 3),
        Triple("commercial", "تجاري / إعلان - [kəˈmɜː.ʃəl]", 3),
        Triple("commit", "يلتزم / يرتكب - [kəˈmɪt]", 3),
        Triple("community", "مجتمع local - [kəˈmjuː.nə.ti]", 3),
        Triple("compete", "ينافس / يتسابق - [kəmˈpiːt]", 3),
        Triple("complain", "يشتكي - [kəmˈpleɪn]", 3),
        Triple("concentrate", "يركز - [ˈkɒn.sən.treɪt]", 3),
        Triple("conclusion", "خاتمة / استنتاج - [kənˈkluː.ʒən]", 3),
        Triple("confidence", "ثقة بالنفس - [ˈkɒn.fɪ.dəns]", 3),
        Triple("confirm", "يؤكد / يثبت - [kənˈfɜːm]", 3),
        Triple("confuse", "يربك / يحيّر - [kənˈfjuːz]", 3),
        Triple("consequence", "نتيجة / عاقبة - [ˈkɒn.sɪ.kwəns]", 3),
        Triple("consider", "يعتبر / يفكر بجدية - [kənˈsɪd.ər]", 3),
        Triple("consist", "يتكون من - [kənˈsɪst]", 3),
        Triple("consume", "يستهلك - [kənˈsjuːm]", 3),
        Triple("contact", "يتصل / تواصل - [ˈkɒn.tækt]", 3),
        Triple("contain", "يحتوي على - [kənˈteɪn]", 3),
        Triple("continent", "قارة - [ˈkɒn.tɪ.nənt]", 3),
        Triple("continue", "يستمر - [kənˈtɪn.juː]", 3),
        Triple("contract", "عقد / اتفاقية - [ˈkɒn.trækt]", 3),
        Triple("contribute", "يساهم / يشارك - [kənˈtrɪb.juːt]", 3),
        Triple("convenient", "مريح / ملائم - [kənˈviː.ni.ənt]", 3),
        Triple("convinces", "يقنع - [kənˈvɪns]", 3),
        Triple("creativity", "إبداع - [ˌkriː.eɪˈtɪv.ə.ti]", 3),
        Triple("cultural", "ثقافي - [ˈkʌl.tʃər.əl]", 3),
        Triple("cure", "علاج / يشفى - [kjʊər]", 3),
        Triple("curious", "فضولي / عايز يعرف - [ˈkjʊə.ri.əs]", 3),
        Triple("damage", "تلف / ضرر - [ˈdæm.ɪdʒ]", 3),
        Triple("decision", "قرار - [dɪˈsɪʒ.ən]", 3),
        Triple("decrease", "ينخفض / يقلل - [dɪˈkriːs]", 3),
        Triple("defend", "يدافع - [dɪˈfend]", 3),
        Triple("delay", "تأخير / يؤجل - [dɪˈleɪ]", 3),
        Triple("delight", "سرور / بهجة - [dɪˈlaɪt]", 3),
        Triple("deliver", "يوصل طلبات - [dɪˈlɪv.ər]", 3),
        Triple("demand", "طلب / يطالب - [dɪˈmɑːnd]", 3),
        Triple("department", "قسم / إدارة - [dɪˈpɑːt.mənt]", 3),
        Triple("description", "وصف - [dɪˈskrɪp.ʃən]", 3),
        Triple("determine", "يحدد / يصر - [dɪˈtɜː.mɪn]", 3),
        Triple("development", "تطوير / تنمية - [dɪˈvel.əp.mənt]", 3),

        // ================= LEVEL 4 (B2 - Upper Intermediate Words) =================
        Triple("accomplish", "ينجز بمثابرة - [əˈkʌm.plɪʃ]", 4),
        Triple("accumulate", "يتراكم / يجمع - [əˈkjuː.mjə.leɪt]", 4),
        Triple("adequate", "كافٍ وبالمقدار المطلوب - [ˈæd.ə.kwət]", 4),
        Triple("advocate", "يدافع عن قضية - [ˈæd.və.keɪt]", 4),
        Triple("ambiguous", "غامض / يحتمل أوجهاً - [æmˈbɪɡ.ju.əs]", 4),
        Triple("analyze", "يحلل البيانات - [ˈæn.əl.aɪz]", 4),
        Triple("anticipate", "يتوقع وينتظر - [ænˈtɪs.ɪ.peɪt]", 4),
        Triple("apparent", "واضح / ظاهري - [əˈpær.ənt]", 4),
        Triple("appreciate", "يقدر / يمتن - [əˈpriː.ʃi.eɪt]", 4),
        Triple("approach", "نهج / يقترب من - [əˈprəʊtʃ]", 4),
        Triple("appropriate", "مناسب / ملائم - [əˈprəʊ.pri.ət]", 4),
        Triple("approximate", "تقريبي - [əˈprɒk.sɪ.mət]", 4),
        Triple("arbitrary", "عشوائي / تحكمي - [ˈɑː.bɪ.trər.i]", 4),
        Triple("articulate", "فصيح / يعبر بوضوح - [ɑːˈtɪk.jə.lət]", 4),
        Triple("aspect", "جانب / مظهر - [ˈæs.pekt]", 4),
        Triple("assertion", "تأكيد / إصرار - [əˈsɜː.ʃən]", 4),
        Triple("assessment", "تقييم / تقدير - [əˈses.mənt]", 4),
        Triple("assume", "يفترض / يطرح - [əˈsjuːm]", 4),
        Triple("attain", "ينال / يصل إلى - [əˈteɪn]", 4),
        Triple("attitude", "موقف / اتجاه نفسي - [ˈæt.ɪ.tjuːd]", 4),
        Triple("attribute", "يعزو إلى / صفة - [əˈtrɪb.juːt]", 4),
        Triple("authentic", "أصلي / موثوق - [ɔːˈθen.tɪk]", 4),
        Triple("authority", "سلطة / هيئة - [ɔːˈθɒr.ə.ti]", 4),
        Triple("autonomous", "مستقل ذاتياً - [ɔːˈtɒn.ə.məs]", 4),
        Triple("capacity", "سعة / قدرة استيعاب - [kəˈpæs.ə.ti]", 4),
        Triple("clarify", "يوضح / يزيل الإبهام - [ˈklær.ɪ.faɪ]", 4),
        Triple("coincide", "يتزامن مع - [ˌkəʊ.ɪnˈsaɪd]", 4),
        Triple("collaborate", "يتعاون في عمل - [kəˈlæb.ə.reɪt]", 4),
        Triple("compensate", "يعوض عن خسارة - [ˈkɒm.pən.seɪt]", 4),
        Triple("competent", "كفء / ذو مهارة - [ˈkɒm.pɪ.tənt]", 4),
        Triple("comply", "يمتثل للقواعد - [kəmˈplaɪ]", 4),
        Triple("comprehensive", "شامل / مستوفٍ - [ˌkɒm.prɪˈhen.sɪv]", 4),
        Triple("concede", "يعترف بالهزيمة / يقر - [kənˈsiːd]", 4),
        Triple("conceive", "يتصور / يبتكر - [kənˈsiːv]", 4),
        Triple("concurrent", "متزامن في نفس الوقت - [kənˈkʌr.ənt]", 4),
        Triple("conduct", "يجري تجربة / سلوك - [kənˈdʌkt]", 4),
        Triple("consecutive", "متتالي / متعاقب - [kənˈsek.jə.tɪv]", 4),
        Triple("consensus", "إجماع بالآراء - [kənˈsen.səs]", 4),
        Triple("consequent", "مترتب عليه - [ˈkɒn.sɪ.kwənt]", 4),
        Triple("considerable", "كبير / ملحوظ - [kənˈsɪd.ər.ə.bəl]", 4),
        Triple("consistent", "متسق / ثابت - [kənˈsɪs.tənt]", 4),
        Triple("constitute", "يشكل / يمثل - [ˈkɒn.stɪ.tjuːt]", 4),
        Triple("constraint", "قيد / كبح - [kənˈstreɪnt]", 4),
        Triple("constructive", "بناء / مثمر - [kənˈstrʌk.tɪv]", 4),
        Triple("contemporary", "معاصر / حديث - [kənˈtem.pər.ər.i]", 4),
        Triple("context", "سياق الكلام - [ˈkɒn.tekst]", 4),
        Triple("contradict", "يناقض / يخالف - [ˌkɒn.trəˈdɪkt]", 4),
        Triple("conventional", "تقليدي / متبع - [kənˈven.ʃən.əl]", 4),
        Triple("crucial", "حاسم / جوهري - [ˈkruː.ʃəl]", 4),
        Triple("demonstrate", "يوضح ببرهان - [ˈdem.ən.streɪt]", 4)
    )

    val filteredList = dictionaryData.filter { item ->
        val levelMatches = selectedLevelTab == 0 || item.third == selectedLevelTab
        val searchMatches = searchQuery.isBlank() ||
                item.first.contains(searchQuery, ignoreCase = true) ||
                item.second.contains(searchQuery)
        levelMatches && searchMatches
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
    ) {
        Card(
            colors = CardDefaults.cardColors(containerColor = Color(0xFFEEF2FF)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Text("قاموس المستويات الكلي (مكتوب بالكامل):", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Color(0xFF1E1B4B))
                Text("يعرض الآن ${filteredList.size} كلمة فعلية ومكتوبة بالكامل من أصل ٥٠٠+ مفردة مع الناطق الآلي IPA والترجمة.", fontSize = 12.sp, color = Color(0xFF475569))
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Level Filter Tabs
        ScrollableTabRow(
            selectedTabIndex = selectedLevelTab,
            edgePadding = 0.dp,
            containerColor = Color.Transparent,
            contentColor = Color(0xFF7C5CFC)
        ) {
            val tabs = listOf("الكل (${dictionaryData.size})", "مستوى 1 (A1)", "مستوى 2 (A2)", "مستوى 3 (B1)", "مستوى 4 (B2)")
            tabs.forEachIndexed { idx, label ->
                Tab(
                    selected = selectedLevelTab == idx,
                    onClick = { selectedLevelTab = idx },
                    text = {
                        Text(
                            text = label,
                            fontSize = 12.sp,
                            fontWeight = if (selectedLevelTab == idx) FontWeight.Bold else FontWeight.Normal
                        )
                    }
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            placeholder = { Text("ابحث في القاموس عن كلمة أو معنى...") },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = Color(0xFF7C5CFC)) },
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
            singleLine = true
        )

        Spacer(modifier = Modifier.height(10.dp))

        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            items(filteredList) { item ->
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = Color.White)
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(item.first, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp, color = Color(0xFF7C5CFC))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("مستوى ${item.third}", fontSize = 10.sp, color = Color(0xFF10B981), fontWeight = FontWeight.Bold)
                            }
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(item.second, fontSize = 12.5.sp, color = Color(0xFF475569))
                        }
                        IconButton(onClick = { speak(item.first) }) {
                            Icon(Icons.Default.VolumeUp, contentDescription = "استمع للكلمة", tint = Color(0xFF7C5CFC))
                        }
                    }
                }
            }
        }
    }
}

// ==========================================
// 44 PHONETIC SOUNDS SCREEN (الـ ٤٤ صوت)
// ==========================================
data class MinimalPairData(
    val symbol: String,
    val title: String,
    val words: List<Pair<String, String>>,
    val explanation: String
)

data class SoundItemData(
    val symbol: String,
    val title: String,
    val isHardForArabs: Boolean,
    val words: List<String>,
    val description: String,
    val tryWord: String
)

@Composable
fun PronunciationAssessmentContent(speak: (String) -> Unit) {
    var selectedTab by remember { mutableIntStateOf(0) } // 0: Minimal Pairs, 1: 44 Phonetic Sounds
    var showRecordingModal by remember { mutableStateOf(false) }
    var activeTestPair by remember { mutableStateOf("") }
    var activeTestWord by remember { mutableStateOf("") }
    var testHeard by remember { mutableStateOf<String?>(null) }
    val testSpeech = rememberEnglishSpeech { spoken -> testHeard = spoken }

    if (showRecordingModal) {
        AlertDialog(
            onDismissRequest = { showRecordingModal = false },
            confirmButton = {
                Button(
                    onClick = { showRecordingModal = false },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF7C5CFC))
                ) {
                    Text("حفظ النتيجة وإغلاق ✅")
                }
            },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Mic, contentDescription = null, tint = Color(0xFF7C5CFC))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("اختبار تقييم نطق الثنائية ($activeTestPair)", fontSize = 20.sp, fontWeight = FontWeight.Bold)
                }
            },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text("انطق الكلمة دي بصوت واضح:", fontSize = 12.5.sp, color = Color(0xFF475569))
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = activeTestWord.ifBlank { "—" },
                        fontSize = 26.sp,
                        fontWeight = FontWeight.Black,
                        color = Color(0xFF7C5CFC)
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedButton(
                            onClick = { if (activeTestWord.isNotBlank()) speak(activeTestWord) },
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Icon(Icons.Default.VolumeUp, contentDescription = null, tint = Color(0xFF7C5CFC), modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("اسمعها", fontSize = 12.sp, color = Color(0xFF7C5CFC), fontWeight = FontWeight.Bold)
                        }
                        Button(
                            onClick = { if (testSpeech.isListening) testSpeech.stop() else testSpeech.start() },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (testSpeech.isListening) Color(0xFFDC2626) else Color(0xFF7C5CFC)
                            ),
                            shape = RoundedCornerShape(10.dp),
                            enabled = testSpeech.serviceAvailable
                        ) {
                            Icon(Icons.Default.Mic, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                if (testSpeech.isListening) "جاري الاستماع" else "اتكلم",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    if (!testSpeech.serviceAvailable) {
                        Text(
                            SPEECH_NO_SERVICE_MESSAGE,
                            fontSize = 12.sp,
                            color = Color(0xFF9A3412),
                            textAlign = TextAlign.Center
                        )
                    }
                    testSpeech.errorMessage?.let { message ->
                        Text(
                            message,
                            fontSize = 12.sp,
                            color = Color(0xFF9A3412),
                            textAlign = TextAlign.Center
                        )
                    }
                    testHeard?.let { spoken ->
                        val score = pronunciationScore(activeTestWord, spoken)
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "سمعنا: «$spoken»",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF1E1B4B),
                            textAlign = TextAlign.Center
                        )
                        Text(
                            text = if (score >= 70) "تطابق $score٪، نطق قريب من الصح." else "تطابق $score٪. اسمعها تاني وجرب.",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (score >= 70) Color(0xFF15803D) else Color(0xFFB91C1C),
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        )
    }

    // Exact Phonetic dataset matching the uploaded image reference!
    val shortVowels = listOf(
        SoundItemData("/ɪ/", "كسرة", true, listOf("sit", "ship", "big"), "كسرة قصيرة خفيفة، الفم مرتخي، أقصر من «أي».", "sit"),
        SoundItemData("/e/", "فتحة ممالة", false, listOf("bed", "ten", "red"), "فتحة مايلة للكسرة زي «بت» في «بتاع».. الفم نص مفتوح.", "bed"),
        SoundItemData("/æ/", "فتحة عريضة", true, listOf("cat", "bad", "man"), "فتحة والفم مفتوح جامد وعريض — أوسع من فتحة العربي.", "cat"),
        SoundItemData("/ʌ/", "فتحة", false, listOf("cup", "sun", "bus"), "فتحة قصيرة مقفولة من وسط الفم زي «كَب» مش «كاب».", "cup"),
        SoundItemData("/ɒ/", "فتحة مفخمة", false, listOf("hot", "dog", "not"), "فتحة مدورة قصيرة من ورا الفم. بالأمريكي بتبقى «آ».", "hot"),
        SoundItemData("/ʊ/", "ضمة", false, listOf("book", "good", "put"), "ضمة قصيرة مرتخية، أقصر من «أو».", "book"),
        SoundItemData("/ə/", "شوا", true, listOf("about", "teacher", "banana"), "الشوا: أخف صوت في اللغة — همسة قصيرة في المقطع اللي مش عليه نبر. أكثر صوت في الإنجليزي.", "about")
    )

    val longVowels = listOf(
        SoundItemData("/iː/", "ياء مد", false, listOf("see", "sheep", "eat"), "ياء مد طويلة والشفايف مبتسمة.. «إييه».", "see"),
        SoundItemData("/ɑː/", "ألف مد", false, listOf("car", "father", "park"), "ألف مد من الزور، الفم مفتوح: «آآ».", "car"),
        SoundItemData("/ɔː/", "واو مفخمة", false, listOf("door", "four", "more"), "واو ممثلة طويلة والشفايف مدورة: «أوو» مفخمة.", "door"),
        SoundItemData("/uː/", "واو مد", false, listOf("blue", "food", "two"), "واو مد طويلة والشفايف مضمومة: «أووو».", "blue"),
        SoundItemData("/ɜː/", "صوت طويل من وسط الفم", true, listOf("bird", "work", "girl"), "صوت طويل من وسط الفم من غير تدوير، مافيش زيه في العربي — زي «إِر» بس من غير ر.", "bird")
    )

    val diphthongs = listOf(
        SoundItemData("/eɪ/", "إي", false, listOf("day", "name", "eight"), "يبدأ بفتحة ممالة وينتهي بياء «إي».", "day"),
        SoundItemData("/aɪ/", "آي", false, listOf("my", "time", "five"), "ألف وبعدها ياء: «آي».", "my"),
        SoundItemData("/ɔɪ/", "أوي", false, listOf("boy", "coin", "toy"), "واو مفخمة وبعدها ياء: «أوي».", "boy"),
        SoundItemData("/əʊ/", "أو", true, listOf("go", "home", "no"), "شوا وبعدها ضمة: «أوو».. مش «أو» واحدة طويلة.", "go"),
        SoundItemData("/aʊ/", "ناو", false, listOf("now", "house", "town"), "ألف وبعدها واو: «أو».", "now"),
        SoundItemData("/ɪə/", "إير", false, listOf("here", "ear", "near"), "كسرة وبعدها شوا: «إي».", "here"),
        SoundItemData("/eə/", "إير", false, listOf("hair", "chair", "where"), "فتحة ممالة وبعدها شوا: «إي» مفتوحة.", "hair"),
        SoundItemData("/ʊə/", "أور", false, listOf("tour", "pure", "sure"), "ضمة وبعدها شوا: «أو».", "tour")
    )

    val consonants = listOf(
        SoundItemData("/p/", "بـ", true, listOf("pen", "park", "cup"), "الشفايف مقفولة والهوا محبوس ويطلع بفرقعة ب غير صوت من الزور، العربي مالهوش p فبتطلع b — احط إيدك قدام بقك: لازم تحس بهوا.", "pen"),
        SoundItemData("/b/", "ب", false, listOf("bad", "big", "job"), "زي م بس الحبال الصوتية تهتز، الباء العربية.", "bad"),
        SoundItemData("/t/", "ت", false, listOf("tea", "ten", "cat"), "التاء، بس اللسان على اللثة فوق الأسنان مش على الأسنان، وتطلع بهوا.", "tea"),
        SoundItemData("/d/", "د", false, listOf("dog", "day", "bed"), "الدال، اللسان على اللثة.", "dog"),
        SoundItemData("/k/", "ك", false, listOf("cat", "key", "book"), "الكاف، الهوا بعدها.", "cat"),
        SoundItemData("/ɡ/", "ج مصرية", false, listOf("go", "good", "big"), "الجيم المصرية.", "go"),
        SoundItemData("/tʃ/", "تش", false, listOf("chair", "chicken", "watch"), "ت + ش مع بعض بسرعة «تش».", "chair"),
        SoundItemData("/dʒ/", "ج فصحى", true, listOf("job", "jam", "page"), "الجيم الشامية/الفصحى: د + ج، مش الجيم المصرية.", "job"),
        SoundItemData("/f/", "ف", false, listOf("fish", "fan", "leaf"), "الفاء: الأسنان العليا على الشفة السفلى وهوا.", "fish"),
        SoundItemData("/v/", "ڤ", true, listOf("van", "very", "love"), "نفس وضع الفاء بس الحبال الصوتية بتهتز — حط إيدك على زورك: لازم ترن. العربي مافيهاش v فتطلع f.", "van"),
        SoundItemData("/θ/", "ث", true, listOf("think", "three", "bath"), "الثاء: طرف اللسان بين الأسنان وهوا، مش س ولا ت.", "think"),
        SoundItemData("/ð/", "ذ", false, listOf("this", "that", "mother"), "الذال: نفس وضع الثاء بس برنين، مش ز ولا د.", "this"),
        SoundItemData("/s/", "س", false, listOf("sun", "see", "bus"), "السين.", "sun"),
        SoundItemData("/z/", "ز", false, listOf("zoo", "zero", "is"), "الزاي، وتيجي كتير في آخر الكلمة مكتوبة s: is, dogs, plays.", "zoo"),
        SoundItemData("/ʃ/", "ش", false, listOf("ship", "she", "fish"), "الشين.", "ship"),
        SoundItemData("/ʒ/", "ج معطشة", true, listOf("vision", "usual", "measure"), "شين برنين — زي الجيم في «جورنال» بالمصري، نادرة.", "vision"),
        SoundItemData("/h/", "هـ", false, listOf("hat", "home", "hello"), "الهاء الخفيفة — مش الخاء.", "hat"),
        SoundItemData("/m/", "م", false, listOf("man", "mother", "home"), "الميم.", "man"),
        SoundItemData("/n/", "ن", false, listOf("no", "name", "ten"), "النون.", "no"),
        SoundItemData("/ŋ/", "نغ", true, listOf("sing", "thing", "morning"), "نون من الأنف من ورا اللسان من غير ما تنطق g معها: sing مش «سينج»، اللسان يقفل من ورا.", "sing"),
        SoundItemData("/l/", "ل", false, listOf("leg", "like", "ball"), "اللام، في آخر الكلمة بتبقى تقيلة شوية (ball).", "leg"),
        SoundItemData("/r/", "ر", true, listOf("red", "read", "car"), "الراء الإنجليزية مابتخبطش: اللسان يتفوس لورا ومايلمسش سقف الحلق، الراء العربية بتخبط مضربة.", "red"),
        SoundItemData("/w/", "و", false, listOf("we", "water", "window"), "الواو الساكنة في أول الكلمة: الشفايف مدورة «و».", "we"),
        SoundItemData("/j/", "ي", false, listOf("yes", "you", "year"), "الياء الساكنة في أول الكلمة: «ي»، الرمز في IPA هو y=j مش g.", "yes")
    )

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFFF8FAFC))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Top Header Info Matching Screenshot 1
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = Color(0xFF1E1B4B)),
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(18.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("إزاي بنقيس نطقك؟ 🎙️", fontSize = 17.sp, fontWeight = FontWeight.Black, color = Color.White)
                            Spacer(modifier = Modifier.height(4.dp))
                            Text("نحلل صوتك بدقة بالـ AI لمنحك تقييم في الوضوح والطلاقة ومخارج الحروف.", fontSize = 12.sp, color = Color(0xFFCBD5E1))
                        }
                        Icon(Icons.Default.GraphicEq, contentDescription = null, tint = Color(0xFFA5B4FC), modifier = Modifier.size(36.dp))
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Color.White.copy(alpha = 0.1f), RoundedCornerShape(8.dp))
                            .padding(10.dp)
                    ) {
                        Text("💡 نصيحة اليوم: اتدرب على الفرق بين P و B قدام المراية عشان تميز اندفاع الهواء.", fontSize = 11.5.sp, color = Color(0xFFFDE047), fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }

        // Tab Selector Row
        item {
            TabRow(
                selectedTabIndex = selectedTab,
                containerColor = Color.Transparent,
                contentColor = Color(0xFF7C5CFC)
            ) {
                Tab(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    text = { Text("الأصوات المتلخبطة (Minimal Pairs)", fontSize = 12.sp, fontWeight = FontWeight.Bold) }
                )
                Tab(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    text = { Text("الـ ٤٤ صوت (44 Phonemes)", fontSize = 12.sp, fontWeight = FontWeight.Bold) }
                )
            }
        }

        // TAB 0: MINIMAL PAIRS
        if (selectedTab == 0) {
            val pairs = listOf(
                MinimalPairData("/b/ vs /p/", "صوت ب الثقيل والخفيف", listOf("pat" to "bat", "pin" to "bin", "park" to "bark"), "الشفايف مقفولة والهوا بيخرج بقوة في P بدون اهتزاز الزور، بينما B مع اهتزاز الحبال الصوتية."),
                MinimalPairData("/v/ vs /f/", "صوت ف والـ V المجهورة", listOf("van" to "fan", "vine" to "fine", "very" to "ferry"), "الأسنان العليا على الشفة السفلى: V مع رنين الزور، بينما F هوا فقط."),
                MinimalPairData("/s/ vs /θ/", "صوت س والـ ث", listOf("think" to "sink", "three" to "tree", "thought" to "sought"), "الثاء (th) طرف اللسان يخرج بين الأسنان، بينما السين (s) اللسان داخل الفم."),
                MinimalPairData("/iː/ vs /ɪ/", "الأصوات الطويلة والقصيرة", listOf("sheep" to "ship", "seat" to "sit", "feet" to "fit"), "sheep ياء مد طويلة ومبتسمة، بينما ship كسرة قصيرة مرتخية.")
            )

            items(pairs) { pair ->
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = Color.White),
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, Color(0xFFE2E8F0))
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = Modifier
                                        .background(Color(0xFFEEF2FF), RoundedCornerShape(8.dp))
                                        .padding(horizontal = 10.dp, vertical = 6.dp)
                                ) {
                                    Text(pair.symbol, fontSize = 15.sp, fontWeight = FontWeight.Black, color = Color(0xFF7C5CFC))
                                }
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(pair.title, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Color(0xFF1E1B4B))
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        // Word Pairs
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            pair.words.forEach { wordPair ->
                                Box(
                                    modifier = Modifier
                                        .background(Color(0xFFF1F5F9), RoundedCornerShape(8.dp))
                                        .clickable {
                                            speak(wordPair.first)
                                        }
                                        .padding(horizontal = 10.dp, vertical = 6.dp)
                                ) {
                                    Text("${wordPair.first} / ${wordPair.second}", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color(0xFF334155))
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))
                        Text(pair.explanation, fontSize = 12.sp, color = Color(0xFF64748B), lineHeight = 17.sp)

                        Spacer(modifier = Modifier.height(12.dp))
                        Button(
                            onClick = {
                                activeTestPair = pair.symbol
                                activeTestWord = pair.words.firstOrNull()?.first ?: ""
                                testHeard = null
                                showRecordingModal = true
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF7C5CFC)),
                            modifier = Modifier.fillMaxWidth().heightIn(min = 40.dp),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Icon(Icons.Default.Mic, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("اختبار الثنائية بالـ AI 🎙️", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        // TAB 1: 44 PHONEMES
        if (selectedTab == 1) {
            // SECTION 1: متحرك قصير (7)
            item { SoundSectionHeader("متحرك قصير (٧)") }
            items(shortVowels) { sound -> SoundItemCard(sound = sound, speak = speak) }

            // SECTION 2: متحرك طويل (5)
            item { SoundSectionHeader("متحرك طويل (٥)") }
            items(longVowels) { sound -> SoundItemCard(sound = sound, speak = speak) }

            // SECTION 3: متحرك مزدوج (8)
            item { SoundSectionHeader("متحرك مزدوج (٨)") }
            items(diphthongs) { sound -> SoundItemCard(sound = sound, speak = speak) }

            // SECTION 4: ساكن (24)
            item { SoundSectionHeader("ساكن (٢٤)") }
            items(consonants) { sound -> SoundItemCard(sound = sound, speak = speak) }
        }
    }
}

@Composable
fun SoundSectionHeader(title: String) {
    Text(
        text = title,
        fontSize = 16.sp,
        fontWeight = FontWeight.Black,
        color = Color(0xFF1E1B4B),
        modifier = Modifier.padding(top = 8.dp, bottom = 4.dp)
    )
}

@Composable
fun SoundItemCard(sound: SoundItemData, speak: (String) -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, Color(0xFFE2E8F0))
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            // Header Row: Symbol, Title, Badge
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .background(Color(0xFFEEF2FF), RoundedCornerShape(8.dp))
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Text(sound.symbol, fontSize = 16.sp, fontWeight = FontWeight.Black, color = Color(0xFF7C5CFC))
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(sound.title, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Color(0xFF1E1B4B))
                }

                if (sound.isHardForArabs) {
                    Box(
                        modifier = Modifier
                            .background(Color(0xFFFFF1F2), RoundedCornerShape(20.dp))
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Text("صعب على العربي", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color(0xFFE11D48))
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Word Pills Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                sound.words.forEach { word ->
                    Box(
                        modifier = Modifier
                            .background(Color(0xFFF1F5F9), RoundedCornerShape(8.dp))
                            .clickable { speak(word) }
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(word, fontSize = 13.5.sp, fontWeight = FontWeight.Bold, color = Color(0xFF334155))
                            Spacer(modifier = Modifier.width(4.dp))
                            Icon(Icons.Default.VolumeUp, contentDescription = null, tint = Color(0xFF7C5CFC), modifier = Modifier.size(14.dp))
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Description Text
            Text(
                text = sound.description,
                fontSize = 12.5.sp,
                color = Color(0xFF475569),
                lineHeight = 18.sp
            )

            Spacer(modifier = Modifier.height(12.dp))

            // Try Button
            Button(
                onClick = { speak(sound.tryWord) },
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF7C5CFC)),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 40.dp),
                shape = RoundedCornerShape(8.dp)
            ) {
                Icon(Icons.Default.VolumeUp, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("جرب: ${sound.tryWord}", fontSize = 13.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

// ==========================================
// 6. RECOMMENDED LESSON DETAILS (حرف A)
// ==========================================
@Composable
fun RecommendedLessonTutorialContent(
    slideIndex: Int,
    onNext: (Int) -> Unit
) {
    val slideTexts = listOf(
        "تعلم إنجليزي من الصفر بالعربي المصري: حروف، كلمات، جمل، وبعدين قواعد ومهارات.",
        "كل إجابة دليل: الإتقان بيتحسب من إجاباتك الفعلية على أيام مختلفة، مش من إنك شفت الدرس.",
        "مش فاهم؟ الزرار مابيكررش الشرح — بينزل لطريقة أبسط، وبعدها تشبيه، وبعدها مثال من الحياة.",
        "الدروس بتتفتح بالاستعداد مش بالترتيب: اللي متطلباته متقنة بيتفتح، والمقفول بيقولك ناقصك إيه.",
        "غلطاتك بتتجمع «أنماط» بسببها بالعربي، ولكل نمط تدريب مخصوص، والمراجعة بتتحدد لكل مفهوم لوحده."
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = "شريحة ${slideIndex + 1} / 5",
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            color = Color(0xFF7C5CFC)
        )
        Spacer(modifier = Modifier.height(16.dp))
        
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            colors = CardDefaults.cardColors(containerColor = Color.White),
            shape = RoundedCornerShape(20.dp),
            border = BorderStroke(1.dp, Color(0xFFE2E8F0))
        ) {
            Text(
                text = slideTexts[slideIndex],
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                color = Color(0xFF1E1B4B),
                modifier = Modifier.padding(24.dp),
                textAlign = TextAlign.Center,
                lineHeight = 22.sp
            )
        }
        
        Spacer(modifier = Modifier.height(24.dp))
        
        Button(
            onClick = { onNext(slideIndex) },
            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF7C5CFC)),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp),
            shape = RoundedCornerShape(12.dp)
        ) {
            Text(
                text = if (slideIndex == 4) "فهمت، ابدأ الدرس" else "التالي",
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
fun RecommendedLessonIntroContent(
    speak: (String) -> Unit,
    onNext: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text("ده حرف A", fontSize = 20.sp, fontWeight = FontWeight.Black, color = Color(0xFF1E1B4B))
        Spacer(modifier = Modifier.height(12.dp))
        
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = Color.White),
            shape = RoundedCornerShape(16.dp)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text("• الحرف ده اسمه «إيه».", fontSize = 14.sp, color = Color(0xFF1E1B4B))
                Text("• ليه شكلين: كبير A وصغير a.", fontSize = 14.sp, color = Color(0xFF1E1B4B))
                Text("• الكبير بنستخدمه في أول الجملة وأول الأسماء، والصغير في باقي الكلمة.", fontSize = 14.sp, color = Color(0xFF1E1B4B))
            }
        }
        
        Spacer(modifier = Modifier.height(16.dp))
        
        // Listen options
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = Color.White)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("الشكل الكبير A", fontWeight = FontWeight.Bold)
                    Text("/eɪ/", fontSize = 12.sp, color = Color(0xFF64748B))
                }
                IconButton(onClick = { speak("A") }) {
                    Icon(Icons.Default.VolumeUp, contentDescription = null, tint = Color(0xFF7C5CFC))
                }
            }
        }
        
        Spacer(modifier = Modifier.height(24.dp))
        
        Button(
            onClick = onNext,
            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF7C5CFC)),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp),
            shape = RoundedCornerShape(12.dp)
        ) {
            Text("فهمت، كمل", fontSize = 14.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
fun RecommendedLessonListenContent(
    speak: (String) -> Unit,
    onNext: () -> Unit
) {
    var selectedOption by remember { mutableStateOf<String?>(null) }
    
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("٣ / ٥", fontWeight = FontWeight.Bold, color = Color(0xFF64748B))
        }
        
        Spacer(modifier = Modifier.height(16.dp))
        Text("اسمع واختار الحرف اللي سمعته", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Color(0xFF1E1B4B))
        
        Spacer(modifier = Modifier.height(14.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Button(
                onClick = { speak("A") },
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFEEF2FF)),
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Default.VolumeUp, contentDescription = null, tint = Color(0xFF7C5CFC))
                Spacer(modifier = Modifier.width(4.dp))
                Text("اسمع", color = Color(0xFF7C5CFC))
            }
            
            Button(
                onClick = { speak("A") },
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFEEF2FF)),
                modifier = Modifier.weight(1.2f)
            ) {
                Icon(Icons.Default.DirectionsRun, contentDescription = null, tint = Color(0xFF7C5CFC))
                Spacer(modifier = Modifier.width(4.dp))
                Text("اسمعها ببطء", color = Color(0xFF7C5CFC))
            }
        }
        
        Spacer(modifier = Modifier.height(24.dp))
        
        val options = listOf("A", "H", "V")
        options.forEach { opt ->
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 6.dp)
                    .clickable { selectedOption = opt }
                    .border(
                        1.5.dp,
                        if (selectedOption == opt) Color(0xFF10B981) else Color.Transparent,
                        RoundedCornerShape(12.dp)
                    ),
                colors = CardDefaults.cardColors(containerColor = Color.White)
            ) {
                Text(
                    text = opt,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(16.dp)
                )
            }
        }
        
        if (selectedOption == "A") {
            Spacer(modifier = Modifier.height(14.dp))
            Card(
                colors = CardDefaults.cardColors(containerColor = Color(0xFFECFDF5)),
                border = BorderStroke(1.dp, Color(0xFFA7F3D0)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Text("صح ✅", color = Color(0xFF047857), fontWeight = FontWeight.Bold)
                    Text("حرف A: إتقان ٩٢٪ • ثقة ٢٩٪", color = Color(0xFF065F46), fontSize = 12.sp)
                }
            }
        }
        
        Spacer(modifier = Modifier.weight(1f))
        
        Button(
            onClick = onNext,
            enabled = selectedOption == "A",
            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF7C5CFC)),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp),
            shape = RoundedCornerShape(12.dp)
        ) {
            Text("كمل", fontSize = 14.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
fun RecommendedLessonPronounceContent(
    speak: (String) -> Unit,
    onNext: () -> Unit
) {
    val expectedWord = "apple"
    var attemptScore by remember { mutableStateOf<Int?>(null) }
    var heardText by remember { mutableStateOf<String?>(null) }
    val speech = rememberEnglishSpeech { spoken ->
        heardText = spoken
        attemptScore = pronunciationScore(expectedWord, spoken)
    }
    val score = attemptScore
    val passed = score != null && score >= 70

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text("٤ / ٥", fontWeight = FontWeight.Bold, color = Color(0xFF64748B))
        Spacer(modifier = Modifier.height(12.dp))
        Text("قولها بصوتك", fontSize = 16.sp, fontWeight = FontWeight.Bold)
        Text("قول الكلمة اللي فيها صوت a", fontSize = 12.sp, color = Color(0xFF64748B))

        Spacer(modifier = Modifier.height(24.dp))
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = Color.White)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(expectedWord, fontSize = 28.sp, fontWeight = FontWeight.Black, color = Color(0xFF7C5CFC))
                Spacer(modifier = Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    IconButton(onClick = { speak(expectedWord) }) {
                        Icon(
                            Icons.Default.VolumeUp,
                            contentDescription = "اسمع الكلمة",
                            tint = Color(0xFF7C5CFC)
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = if (speech.serviceAvailable)
                "اضغط الميكروفون وقولها. هنسمعك ونقولك نسبة التطابق الحقيقية."
            else
                "الجهاز مش فيه خدمة تعرف على الكلام، فمش هينفع نسمع نطقك. اسمع الكلمة من الزر فوق وكررها بصوت عالي.",
            fontSize = 11.sp,
            color = Color(0xFF64748B),
            textAlign = TextAlign.Center
        )

        Spacer(modifier = Modifier.weight(1f))

        heardText?.let { heard ->
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = if (passed) Color(0xFFECFDF5) else Color(0xFFFEF2F2)
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp)
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Text(
                        text = "سمعنا: «$heard»",
                        color = Color(0xFF1E1B4B),
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        modifier = Modifier.fillMaxWidth(),
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = if (passed)
                            "نطقك قريب جداً من الكلمة، تطابق ${score ?: 0}٪ 🎉"
                        else
                            "تطابق ${score ?: 0}٪ بس. اسمع الكلمة تاني وجرب تنطقها أوضح.",
                        color = if (passed) Color(0xFF047857) else Color(0xFFB91C1C),
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.5.sp,
                        modifier = Modifier.fillMaxWidth(),
                        textAlign = TextAlign.Center
                    )
                }
            }
        }

        speech.errorMessage?.let { message ->
            Card(
                colors = CardDefaults.cardColors(containerColor = Color(0xFFFFF7ED)),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp)
            ) {
                Text(
                    text = message,
                    color = Color(0xFF9A3412),
                    fontSize = 12.5.sp,
                    modifier = Modifier.padding(12.dp),
                    textAlign = TextAlign.Center
                )
            }
        }

        if (speech.serviceAvailable) {
            Button(
                onClick = {
                    if (speech.isListening) speech.stop() else speech.start()
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (speech.isListening) Color(0xFFDC2626) else Color(0xFF7C5CFC)
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp),
                shape = RoundedCornerShape(12.dp)
            ) {
                Icon(Icons.Default.Mic, contentDescription = null, tint = Color.White)
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    if (speech.isListening) "جاري الاستماع... اضغط للإيقاف" else "اتكلم",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        if (score != null || !speech.serviceAvailable) {
            Spacer(modifier = Modifier.height(10.dp))
            Button(
                onClick = onNext,
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF10B981)),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp),
                shape = RoundedCornerShape(12.dp)
            ) {
                Text("كمل", fontSize = 14.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
fun RecommendedLessonWriteContent(onSuccess: () -> Unit) {
    var textInput by remember { mutableStateOf("") }
    var isError by remember { mutableStateOf(false) }
    
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text("٥ / ٥", fontWeight = FontWeight.Bold, color = Color(0xFF64748B))
        Spacer(modifier = Modifier.height(12.dp))
        Text("اكتب حرف «إيه» الصغير", fontSize = 16.sp, fontWeight = FontWeight.Bold)
        
        Spacer(modifier = Modifier.height(24.dp))
        OutlinedTextField(
            value = textInput,
            onValueChange = {
                textInput = it
                isError = false
            },
            placeholder = { Text("Type here") },
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
            singleLine = true
        )
        
        if (isError) {
            Spacer(modifier = Modifier.height(10.dp))
            Text("المدخل غير صحيح. جرب كتابة حرف 'a' الصغير.", color = Color.Red, fontSize = 12.sp)
        }
        
        Spacer(modifier = Modifier.weight(1f))
        
        Button(
            onClick = {
                if (textInput.trim().lowercase() == "a") {
                    onSuccess()
                } else {
                    isError = true
                }
            },
            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF7C5CFC)),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp),
            shape = RoundedCornerShape(12.dp)
        ) {
            Text("تحقق", fontSize = 14.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
fun RecommendedLessonSuccessContent(onFinish: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(Icons.Default.EmojiEvents, contentDescription = null, tint = Color(0xFFF59E0B), modifier = Modifier.size(72.dp))
        Spacer(modifier = Modifier.height(16.dp))
        Text("درس ممتاز! مكتمل بالكامل 🎓", fontSize = 20.sp, fontWeight = FontWeight.Black, color = Color(0xFF1E1B4B))
        Spacer(modifier = Modifier.height(8.dp))
        Text("لقد أتقنت حرف A بنجاح وحصلت على ١٥ نقطة إضافية!", fontSize = 13.5.sp, color = Color(0xFF475569), textAlign = TextAlign.Center)
        
        Spacer(modifier = Modifier.height(24.dp))
        Button(
            onClick = onFinish,
            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF7C5CFC)),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp),
            shape = RoundedCornerShape(12.dp)
        ) {
            Text("العودة للرئيسية", fontSize = 14.sp, fontWeight = FontWeight.Bold)
        }
    }
}

// ==========================================
// A1 CURRICULUM (authored content)
// ==========================================
@Composable
fun A1CurriculumContent(
    onOpenLesson: (String) -> Unit,
    onBack: () -> Unit
) {
    val units = com.example.domain.english.EnglishA1Curriculum.UNITS
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFFF8FAFC))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "رجوع", tint = Color(0xFF1E1B4B))
            }
            Text(
                text = "مسار المستوى A1",
                fontSize = 17.sp,
                fontWeight = FontWeight.Black,
                color = Color(0xFF1E1B4B)
            )
        }
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(bottom = 24.dp)
        ) {
            items(units) { unit ->
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = Color.White),
                    shape = RoundedCornerShape(18.dp)
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text(
                            text = unit.title,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Black,
                            color = Color(0xFF1E1B4B)
                        )
                        Spacer(modifier = Modifier.height(3.dp))
                        Text(
                            text = unit.summaryArabic,
                            fontSize = 12.sp,
                            color = Color(0xFF64748B)
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        unit.lessons.forEach { lesson ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onOpenLesson(lesson.id) }
                                    .padding(vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    Icons.Default.PlayCircle,
                                    contentDescription = null,
                                    tint = Color(0xFF7C5CFC),
                                    modifier = Modifier.size(22.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = lesson.title,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color(0xFF1E1B4B)
                                    )
                                    Text(
                                        text = "${lesson.minutes} دقايق • ${lesson.slides.size} خطوات",
                                        fontSize = 11.sp,
                                        color = Color(0xFF64748B)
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

@Composable
fun A1LessonPlayerContent(
    lesson: com.example.domain.english.A1Lesson,
    slideIndex: Int,
    onAdvance: (Boolean) -> Unit,
    onBack: () -> Unit,
    speak: (String) -> Unit = {}
) {
    val slide = lesson.slides.getOrNull(slideIndex) ?: lesson.slides.first()
    val context = LocalContext.current
    var typedAnswer by remember(slideIndex) { mutableStateOf("") }
    var feedback by remember(slideIndex) { mutableStateOf<String?>(null) }
    var spokenText by remember(slideIndex) { mutableStateOf<String?>(null) }
    val slideSpeech = rememberEnglishSpeech { spoken -> spokenText = spoken }

    fun normalise(text: String): String =
        text.trim().lowercase().replace(Regex("\\s+"), " ").replace(Regex("[.؟?]"), "")

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFFF8FAFC))
            .padding(16.dp)
            .verticalScroll(rememberScrollState())
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "رجوع", tint = Color(0xFF1E1B4B))
            }
            Text(
                text = "${slideIndex + 1} / ${lesson.slides.size}",
                fontSize = 12.sp,
                color = Color(0xFF64748B)
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = lesson.title,
            fontSize = 18.sp,
            fontWeight = FontWeight.Black,
            color = Color(0xFF1E1B4B)
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = slide.title,
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold,
            color = Color(0xFF7C5CFC)
        )
        Spacer(modifier = Modifier.height(12.dp))
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = Color.White),
            shape = RoundedCornerShape(18.dp)
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                slide.bullets.forEach { bullet ->
                    Text(
                        text = "• $bullet",
                        fontSize = 13.sp,
                        color = Color(0xFF1E1B4B),
                        modifier = Modifier.padding(vertical = 3.dp)
                    )
                }
                if (slide.exampleEnglish.isNotBlank()) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(text = slide.exampleEnglish, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Color(0xFF0F766E))
                    Text(text = slide.exampleArabic, fontSize = 12.sp, color = Color(0xFF64748B))
                }
            }
        }
        Spacer(modifier = Modifier.height(14.dp))
        if (slide.kind == com.example.domain.english.A1SlideKind.EXERCISE ||
            slide.kind == com.example.domain.english.A1SlideKind.SPEAK
        ) {
            Text(
                text = slide.exercisePrompt,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                color = Color(0xFF1E1B4B)
            )
            Spacer(modifier = Modifier.height(8.dp))
            if (slide.kind == com.example.domain.english.A1SlideKind.SPEAK) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFFF5F3FF)),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = "انطق: «${slide.expectedAnswer}»",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Black,
                            color = Color(0xFF1E1B4B),
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedButton(
                                onClick = { speak(slide.expectedAnswer) },
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Icon(Icons.Default.VolumeUp, contentDescription = null, tint = Color(0xFF7C5CFC), modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("اسمعها", fontSize = 12.sp, color = Color(0xFF7C5CFC), fontWeight = FontWeight.Bold)
                            }
                            Button(
                                onClick = { if (slideSpeech.isListening) slideSpeech.stop() else slideSpeech.start() },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (slideSpeech.isListening) Color(0xFFDC2626) else Color(0xFF7C5CFC)
                                ),
                                shape = RoundedCornerShape(10.dp),
                                enabled = slideSpeech.serviceAvailable
                            ) {
                                Icon(Icons.Default.Mic, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    if (slideSpeech.isListening) "جاري الاستماع" else "اتكلم",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                        if (!slideSpeech.serviceAvailable) {
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                SPEECH_NO_SERVICE_MESSAGE,
                                fontSize = 11.5.sp,
                                color = Color(0xFF9A3412),
                                textAlign = TextAlign.Center
                            )
                        }
                        slideSpeech.errorMessage?.let { message ->
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(message, fontSize = 11.5.sp, color = Color(0xFF9A3412), textAlign = TextAlign.Center)
                        }
                        spokenText?.let { spoken ->
                            val score = pronunciationScore(slide.expectedAnswer, spoken)
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "سمعنا: «$spoken» — تطابق $score٪",
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (score >= 70) Color(0xFF15803D) else Color(0xFFB91C1C),
                                textAlign = TextAlign.Center
                            )
                            if (score >= 70) {
                                Spacer(modifier = Modifier.height(6.dp))
                                Button(
                                    onClick = { onAdvance(true) },
                                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF10B981)),
                                    shape = RoundedCornerShape(10.dp)
                                ) {
                                    Text("كمل", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = "أو اكتبها لو المايك مش متاح:",
                    fontSize = 12.sp,
                    color = Color(0xFF64748B)
                )
                Spacer(modifier = Modifier.height(6.dp))
            }
            OutlinedTextField(
                value = typedAnswer,
                onValueChange = {
                    typedAnswer = it
                    feedback = null
                },
                label = { Text("إجابتك") },
                placeholder = { Text(slide.exerciseHint) },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true
            )
            Spacer(modifier = Modifier.height(10.dp))
            feedback?.let {
                Text(
                    text = it,
                    fontSize = 12.5.sp,
                    color = if (it.startsWith("صح")) Color(0xFF15803D) else Color(0xFFB91C1C)
                )
                Spacer(modifier = Modifier.height(8.dp))
            }
            Button(
                onClick = {
                    val correct = normalise(typedAnswer) == normalise(slide.expectedAnswer)
                    if (correct) {
                        feedback = "صح 👏"
                        onAdvance(true)
                    } else {
                        // الغلطة بتتسجل في سجل الأخطاء عشان تظهر له في "أخطائي"
                        EnglishCurriculumRepository.recordMistake(
                            context = context,
                            frontText = slide.expectedAnswer,
                            arabicExplanation = slide.explanationOnWrong.ifBlank { slide.exercisePrompt },
                            userSpeechLog = typedAnswer
                        )
                        feedback = "مش مظبوط: ${slide.explanationOnWrong}"
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                enabled = typedAnswer.isNotBlank()
            ) {
                Text("تحقّق من الإجابة")
            }
            Spacer(modifier = Modifier.height(6.dp))
            TextButton(onClick = { onAdvance(false) }, modifier = Modifier.fillMaxWidth()) {
                Text("عدّي، هشوف الشرح بعدين", fontSize = 12.sp, color = Color(0xFF64748B))
            }
        } else {
            Button(onClick = { onAdvance(true) }, modifier = Modifier.fillMaxWidth()) {
                Text(if (slideIndex < lesson.slides.size - 1) "الخطوة اللي بعدها" else "خلّص الدرس")
            }
        }
    }
}
