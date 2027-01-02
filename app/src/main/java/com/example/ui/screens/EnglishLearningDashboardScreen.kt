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
import com.example.domain.english.EnglishCurriculumRepository
import com.example.domain.english.EnglishLevelCategory
import com.example.domain.english.EnglishPlacementTestData
import com.example.domain.english.PlacementTestResult
import com.example.ui.screens.english.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale
import com.example.data.prayer.arabicDigits
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics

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
    // سطر هادي لما حفظ التقدم على السحابة يفشل، عشان ميفضلش يتساءل إذا شغله اتحفظ ولا لأ
    var progressNotice by remember { mutableStateOf<String?>(null) }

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
            com.example.domain.voice.EnglishBundledVoice.stop()
        }
    }

    fun speak(text: String, isSlow: Boolean = false) {
        // الأول: ملف صوت شايله التطبيق جواه، فالجملة بتتنطق حتى لو الجهاز مفيهوش صوت إنجليزي.
        // البطيء هو نفس الملف بسرعة 0.75، مش ملف تاني.
        val bundledSpeed = if (isSlow) 0.75f else 1.0f
        if (com.example.domain.voice.EnglishBundledVoice.play(context, text, bundledSpeed)) return
        // الاحتياطي: صوت الجهاز، زي ما كان.
        // كلمة قصيرة (كلمة أو اتنين) بتاخد صوت الجهاز على طول: صوت الشبكة بيحاول
        // لحد ٢٥ ثانية قبل ما يرجع لصوت الجهاز، فالكلمة بتوصل متأخرة.
        val words = text.trim().split(" ").count { it.isNotBlank() }
        viewModel.fahimVoiceEngine.speakSingleText(
            text = text,
            speed = if (isSlow) 0.75f else 1.0f,
            languageOverride = com.example.domain.ai.AppVoiceLanguage.ENGLISH,
            allowNetwork = words > 3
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
                                is EnglishSubScreen.RecommendedLessonWrite -> "حرف A"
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
                            contentDescription = "رجوع",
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
                            progressNotice = progressNotice,
                            lessonsCompleted = lessonsCompleted,
                            exercisesDone = exercisesDone,
                            reviewDue = reviewDueCount,
                            mistakesOpen = mistakesOpenCount,
                            userLevelCode = userLevelCode,
                            userProgressPercentage = userProgressPercentage,
                            lessonACompleted = lessonACompleted,
                            onNavigateToScreen = { currentScreen = it },
                            onOpenA1Lesson = { lessonId ->
                                currentScreen = EnglishSubScreen.A1LessonPlayer(lessonId, 0)
                            }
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
                            speak = { text -> speak(text) },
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
                            onOpenReviewDue = { currentScreen = EnglishSubScreen.ReviewDue(0) },
                            onOpenLesson = { lessonId ->
                                currentScreen = EnglishSubScreen.A1LessonPlayer(lessonId, 0)
                            }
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
                            onStartPlacementTest = { currentScreen = EnglishSubScreen.LevelAssessmentIntro },
                            onOpenLesson = { lessonId ->
                                currentScreen = EnglishSubScreen.A1LessonPlayer(lessonId, 0)
                            }
                        )
                    }
                    is EnglishSubScreen.LearningPath -> {
                        EnglishLearningPathScreen(
                            onNavigateBack = { currentScreen = EnglishSubScreen.Dashboard },
                            onOpenLesson = { lessonId ->
                                currentScreen = EnglishSubScreen.A1LessonPlayer(lessonId, 0)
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
                        MistakeTrackerContent(onSpeak = { text -> speak(text) })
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
                            onLessonCompleted = { _ ->
                                lessonACompleted = true
                                lessonsCompleted += 1
                                coroutineScope.launch {
                                    // الدرس اتعمل فعلًا، فبنسجّل إتمامه من غير أي أرقام مخترعة
                                    val saved = progressRepository.addProgress(lessonId = "letter_a", lessons = 1)
                                    if (!saved) {
                                        progressNotice = "الدرس خلص، بس مش قادر أحفظ التقدم على السحابة. لو قفلت التطبيق ممكن ما يبانش."
                                    }
                                }
                                currentScreen = EnglishSubScreen.Dashboard
                            },
                            speak = { text, isSlow -> speak(text, isSlow) },
                            spokenRange = viewModel.fahimVoiceEngine.spokenWordRange.collectAsState().value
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
                            currentScreen = EnglishSubScreen.LearningPath
                        } else {
                            A1LessonPlayerContent(
                                lesson = lesson,
                                slideIndex = state.slideIndex,
                                speak = { text -> speak(text) },
                                spokenRange = viewModel.fahimVoiceEngine.spokenWordRange.collectAsState().value,
                                voiceWarning = viewModel.fahimVoiceEngine.lastVoiceWarningMessage.collectAsState().value,
                                onAdvance = { answeredCorrectly ->
                                    if (state.slideIndex < lesson.slides.size - 1) {
                                        currentScreen = EnglishSubScreen.A1LessonPlayer(lesson.id, state.slideIndex + 1)
                                    } else {
                                        lessonsCompleted += 1
                                        exercisesDone += 1
                                        coroutineScope.launch {
                                            val saved = progressRepository.addProgress(
                                                lessonId = lesson.id,
                                                lessons = 1,
                                                exercises = 1,
                                                correct = if (answeredCorrectly) 1 else 0,
                                                mastered = if (answeredCorrectly) 1 else 0,
                                                reviewDue = if (answeredCorrectly) 0 else 1
                                            )
                                            if (!saved) {
                                                progressNotice = "الدرس خلص، بس مش قادر أحفظ التقدم على السحابة. لو قفلت التطبيق ممكن ما يبانش."
                                            }
                                        }
                                        currentScreen = EnglishSubScreen.LearningPath
                                    }
                                },
                                onBack = { currentScreen = EnglishSubScreen.LearningPath }
                            )
                        }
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
    onOpenA1Lesson: (String) -> Unit,
    exercisesDone: Int = 0,
    reviewDue: Int = 0,
    mistakesOpen: Int = 0,
    lessonsCompleted: Int = 0,
    progressNotice: String? = null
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
    // أول درس حقيقي في منهج A1، الأرقام اللي بتظهر في الكارت جاية من الدرس نفسه
    val firstA1Lesson = com.example.domain.english.EnglishA1Curriculum.UNITS
        .firstOrNull()?.lessons?.firstOrNull()
    // التقدم الحقيقي: عدد الدروس اللي خلصها من دروس مسار A1 نفسه
    val totalA1Lessons = com.example.domain.english.EnglishA1Curriculum.UNITS.sumOf { it.lessons.size }
    val doneLessons = if (totalA1Lessons > 0) lessonsCompleted.coerceIn(0, totalA1Lessons) else 0
    val progressLabel = if (userLevelCode == 0) {
        "اضغط على «حدد مستواك» لتشخيص مستواك من الحروف حتى B2 عبر 40 سؤالًا"
    } else {
        arabicDigits("خلصت $doneLessons من $totalA1Lessons درس في مسار A1 • نتيجة اختبار تحديد المستوى: $userProgressPercentage%")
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
                        Column(modifier = Modifier.weight(1f)) {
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
                            Text(
                                "حدد مستواك",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                softWrap = false
                            )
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
                    if (progressNotice != null) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = progressNotice.orEmpty(),
                            fontSize = 11.5.sp,
                            color = Color(0xFFB45309),
                            fontWeight = FontWeight.Medium
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    LinearProgressIndicator(
                        progress = {
                            if (userLevelCode == 0 || totalA1Lessons == 0) 0f
                            else doneLessons.toFloat() / totalA1Lessons.toFloat()
                        },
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

        // Recommended Lesson (ابدأ من هنا) — أول درس حقيقي في منهج A1
        firstA1Lesson?.let { lesson ->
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
                            Text("ابدأ من هنا", fontSize = 11.sp, color = Color(0xFFF59E0B), fontWeight = FontWeight.Bold)
                            Text(
                                text = lesson.title,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFF1E1B4B)
                            )
                            Text(arabicDigits("${lesson.minutes} دقايق • ${arabicDigits(lesson.slides.size)} خطوات"), fontSize = 11.5.sp, color = Color(0xFF64748B))
                        }
                    }
                    
                    IconButton(
                        onClick = { onOpenA1Lesson(lesson.id) },
                        modifier = Modifier
                            .size(40.dp)
                            .background(Color(0xFF7C5CFC), shape = CircleShape)
                    ) {
                        Icon(Icons.Default.PlayArrow, contentDescription = "افتح الدرس", tint = Color.White)
                    }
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
                        .heightIn(min = 92.dp)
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
                        .heightIn(min = 92.dp)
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
                        .heightIn(min = 92.dp)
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
                    subtitle = "مستواك وأرقامك الحقيقية والدرس اللي بعده",
                    icon = Icons.Default.QueryStats,
                    iconBg = Color(0xFFFFF7ED),
                    iconColor = Color(0xFFEA580C),
                    isLocked = false,
                    onClick = { onNavigateToScreen(EnglishSubScreen.AnalyticsDashboard) }
                )
                // Feature 4
                DashboardListItem(
                    title = "مسار التعلم",
                    subtitle = "وحدات ودروس A1 بالترتيب، وتقدمك محفوظ",
                    icon = Icons.Default.Timeline,
                    iconBg = Color(0xFFFAF5FF),
                    iconColor = Color(0xFF9333EA),
                    isLocked = false,
                    onClick = { onNavigateToScreen(EnglishSubScreen.LearningPath) }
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
            .clickable(enabled = !isLocked) { onClick() }.semantics { contentDescription = "افتح الدرس" }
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
// ==========================================
// 3. MULTIPLAYER CHALLENGE ROOM (Matches Screen 8)
// ==========================================
// ==========================================
// 4. MISTAKE TRACKER (Matches Screen 7)
// ==========================================
@Composable
fun MistakeTrackerContent(onSpeak: (String) -> Unit) {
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
                            onClick = { onSpeak(mistake.frontText) },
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

@Composable
fun AiTutorContent(speak: (String) -> Unit) {
    val scope = rememberCoroutineScope()
    var queryText by remember { mutableStateOf("") }
    var isThinking by remember { mutableStateOf(false) }
    var lastError by remember { mutableStateOf<String?>(null) }
    val chatMessages = remember {
        mutableStateListOf(
            Pair(
                "أهلًا بيك. أنا معلم الإنجليزي بتاعك. اسألني أي حاجة في القواعد أو الكلمات وأنا أشرحها بالعربي المصري البسيط.",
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
        val history = chatMessages.dropLast(1).takeLast(10).map { (text, isUser) -> isUser to text }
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
                    imageVector = Icons.Default.Send,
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
    var activeTestPartner by remember { mutableStateOf("") }
    val testHypotheses = remember { mutableStateListOf<String>() }
    val testSpeech = rememberEnglishSpeech(
        onResult = { spoken -> testHeard = spoken },
        onHypotheses = { all ->
            testHypotheses.clear()
            testHypotheses.addAll(all)
        }
    )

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
                            onClick = {
                                if (testSpeech.isListening) {
                                    testSpeech.stop()
                                } else {
                                    testHeard = null
                                    testHypotheses.clear()
                                    testSpeech.start(
                                        listOf(activeTestWord, activeTestPartner).filter { it.isNotBlank() }
                                    )
                                }
                            },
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
                    testHeard?.let {
                        val heardList = if (testHypotheses.isNotEmpty()) testHypotheses.toList() else listOf(it)
                        val (spoken, score) = bestPronunciationMatch(activeTestWord, heardList)
                        val heardThePartner = activeTestPartner.isNotBlank() &&
                            score < 70 && pronunciationScore(activeTestPartner, spoken) >= 85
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
                        if (heardThePartner) {
                            Text(
                                text = "ده نطق «$activeTestPartner»، الكلمة التانية في الزوج. الفرق بينهم صوت واحد.",
                                fontSize = 12.sp,
                                color = Color(0xFF9A3412),
                                textAlign = TextAlign.Center
                            )
                        }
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
                            Text("نحلل صوتك بدقة لمنحك تقييم في الوضوح والطلاقة ومخارج الحروف.", fontSize = 12.sp, color = Color(0xFFCBD5E1))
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
                    text = { Text("الأصوات المتلخبطة", fontSize = 12.sp, fontWeight = FontWeight.Bold) }
                )
                Tab(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    text = { Text("الـ ٤٤ صوت", fontSize = 12.sp, fontWeight = FontWeight.Bold) }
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
                                listOf(wordPair.first, wordPair.second).forEach { word ->
                                    Row(
                                        modifier = Modifier
                                            .background(Color(0xFFF1F5F9), RoundedCornerShape(8.dp))
                                            .clickable { speak(word) }
                                            .padding(horizontal = 8.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            Icons.Default.VolumeUp,
                                            contentDescription = "اسمع $word",
                                            tint = Color(0xFF7C5CFC),
                                            modifier = Modifier.size(13.dp)
                                        )
                                        Spacer(modifier = Modifier.width(3.dp))
                                        Text(word, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color(0xFF334155))
                                    }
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
                                activeTestPartner = pair.words.firstOrNull()?.second ?: ""
                                testHeard = null
                                testHypotheses.clear()
                                showRecordingModal = true
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF7C5CFC)),
                            modifier = Modifier.fillMaxWidth().heightIn(min = 40.dp),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Icon(Icons.Default.Mic, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("اختبار الثنائية الصوتية 🎙️", fontSize = 13.sp, fontWeight = FontWeight.Bold)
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
                                        text = "${lesson.minutes} دقايق • ${arabicDigits(lesson.slides.size)} خطوات",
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
    speak: (String) -> Unit = {},
    spokenRange: IntRange? = null,
    voiceWarning: String? = null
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
                text = "\u2066${slideIndex + 1} / ${lesson.slides.size}\u2069",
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
        if (!voiceWarning.isNullOrBlank()) {
            com.example.ui.screens.english.MissingVoiceNotice(
                message = voiceWarning,
                onOpenSettings = { com.example.ui.screens.english.openAndroidTtsSettings(context) },
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(modifier = Modifier.height(8.dp))
        }
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = Color.White),
            shape = RoundedCornerShape(18.dp)
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                slide.bullets.forEach { bullet ->
                    // السطور اللي فيها إنجليزي بتتنطق بالدوس على الكلمة، والعربي بيفضل نص عادي.
                    if (bullet.any { it in 'a'..'z' || it in 'A'..'Z' }) {
                        EnglishSpokenText(
                            text = "• $bullet",
                            speak = speak,
                            spokenRange = spokenRange,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Normal,
                            color = Color(0xFF1E1B4B),
                            modifier = Modifier.padding(vertical = 3.dp)
                        )
                    } else {
                        Text(
                            text = "• $bullet",
                            fontSize = 13.sp,
                            color = Color(0xFF1E1B4B),
                            modifier = Modifier.padding(vertical = 3.dp)
                        )
                    }
                }
                if (slide.exampleEnglish.isNotBlank()) {
                    Spacer(modifier = Modifier.height(8.dp))
                    EnglishSpokenText(
                        text = slide.exampleEnglish,
                        speak = speak,
                        spokenRange = spokenRange,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF0F766E)
                    )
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
