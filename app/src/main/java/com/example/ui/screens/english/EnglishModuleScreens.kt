package com.example.ui.screens.english

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.domain.english.EnglishCurriculumRepository
import com.example.domain.english.EnglishProgressRepository
import com.example.domain.english.EnglishReviewDueData
import kotlinx.coroutines.launch
import com.example.data.prayer.arabicDigits

private val Purple = Color(0xFF7C5CFC)
private val DeepInk = Color(0xFF1E1B4B)
private val SoftGrey = Color(0xFF64748B)
private val GreenOk = Color(0xFF15803D)
private val RedNo = Color(0xFFB91C1C)

/** سؤال واحد في محرك التمارين المشترك بين شاشات قسم الإنجليزية. */
data class EnglishQuizItem(
    val id: String,
    val promptAr: String,
    val options: List<String>,
    val correctIndex: Int,
    val explanationAr: String,
    val audioText: String? = null
)

/**
 * محرك تمارين حقيقي: سؤال واحد في المرة، تصحيح فوري، شرح عربي بعد كل إجابة،
 * ونتيجة آخر الجلسة. كل الشاشات بتستخدمه، فمفيش زرار بيعمل حاجة واحدة بس شكلًا.
 */
@Composable
fun EnglishQuizRunner(
    items: List<EnglishQuizItem>,
    speak: (String) -> Unit,
    onFinished: (correct: Int, total: Int) -> Unit,
    onExit: () -> Unit
) {
    val quizContext = LocalContext.current
    var index by remember(items) { mutableIntStateOf(0) }
    var correctCount by remember(items) { mutableIntStateOf(0) }
    var chosen by remember(items) { mutableStateOf<Int?>(null) }
    var finished by remember(items) { mutableStateOf(false) }

    if (items.isEmpty()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text("مفيش أسئلة جاهزة في الجزء ده دلوقتي.", fontSize = 15.sp, color = SoftGrey, textAlign = TextAlign.Center)
            Spacer(modifier = Modifier.height(12.dp))
            Button(onClick = onExit, colors = ButtonDefaults.buttonColors(containerColor = Purple)) {
                Text("رجوع")
            }
        }
        return
    }

    if (finished) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(Icons.Default.EmojiEvents, contentDescription = null, tint = Purple, modifier = Modifier.size(56.dp))
            Spacer(modifier = Modifier.height(12.dp))
            Text("خلصت الجلسة", fontSize = 18.sp, fontWeight = FontWeight.Black, color = DeepInk)
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "جاوبت $correctCount صح من ${arabicDigits(items.size)}",
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                color = if (correctCount * 2 >= items.size) GreenOk else RedNo
            )
            Spacer(modifier = Modifier.height(18.dp))
            Button(
                onClick = { onFinished(correctCount, items.size) },
                colors = ButtonDefaults.buttonColors(containerColor = Purple),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp),
                shape = RoundedCornerShape(12.dp)
            ) {
                Text("تمام", fontWeight = FontWeight.Bold)
            }
        }
        return
    }

    val item = items[index]
    // الاختيارات بتتلف لكل سؤال، عشان الإجابة الصح ما تبقاش دايمًا أول اختيار
    val optionCount = item.options.size
    val rotation = remember(item.id) {
        if (optionCount == 0) 0 else ((item.id.hashCode() % optionCount) + optionCount) % optionCount
    }
    val shownOptions = remember(item.id) {
        if (rotation == 0) item.options else item.options.drop(rotation) + item.options.take(rotation)
    }
    val shownCorrect = if (optionCount == 0) 0 else ((item.correctIndex - rotation) % optionCount + optionCount) % optionCount
    val answered = chosen != null
    val isRight = answered && chosen == shownCorrect

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
    ) {
        Text(
            text = "سؤال ${arabicDigits(index + 1)} من ${arabicDigits(items.size)}",
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            color = SoftGrey
        )
        Spacer(modifier = Modifier.height(8.dp))
        LinearProgressIndicator(
            progress = { (index + 1) / items.size.toFloat() },
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp),
            color = Purple,
            trackColor = Color(0xFFEDE9FE)
        )

        Spacer(modifier = Modifier.height(18.dp))

        if (item.audioText != null) {
            Button(
                onClick = { speak(item.audioText) },
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFEEF2FF)),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Default.VolumeUp, contentDescription = null, tint = Purple)
                Spacer(modifier = Modifier.width(8.dp))
                Text("اسمع الجملة", color = Purple, fontWeight = FontWeight.Bold)
            }
            Spacer(modifier = Modifier.height(14.dp))
        }

        Text(item.promptAr, fontSize = 17.sp, fontWeight = FontWeight.Black, color = DeepInk)

        Spacer(modifier = Modifier.height(14.dp))

        shownOptions.forEachIndexed { optionIndex, option ->
            val isChosen = chosen == optionIndex
            val isCorrectOption = optionIndex == shownCorrect
            val container = when {
                !answered -> Color.White
                isCorrectOption -> Color(0xFFDCFCE7)
                isChosen -> Color(0xFFFEE2E2)
                else -> Color.White
            }
            val border = when {
                !answered -> Color(0xFFE2E8F0)
                isCorrectOption -> GreenOk
                isChosen -> RedNo
                else -> Color(0xFFE2E8F0)
            }
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 10.dp)
                    .clickable(enabled = !answered) {
                        chosen = optionIndex
                        if (optionIndex == shownCorrect) correctCount++ else {
                            EnglishCurriculumRepository.recordMistake(
                                context = quizContext,
                                frontText = item.options[item.correctIndex],
                                arabicExplanation = item.explanationAr,
                                userSpeechLog = option
                            )
                        }
                    },
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = container),
                border = BorderStroke(1.2.dp, border)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = option,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = DeepInk,
                        modifier = Modifier.weight(1f)
                    )
                    // كل اختيار إنجليزي بيتسمع لوحده، عشان الطالب يعرف بينطق إيه قبل ما يجاوب
                    IconButton(
                        onClick = { speak(option) },
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(
                            Icons.Default.VolumeUp,
                            contentDescription = "اسمع الاختيار",
                            tint = Purple,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                }
            }
        }

        if (answered) {
            Surface(
                color = if (isRight) Color(0xFFECFDF5) else Color(0xFFFFF7ED),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = if (isRight) "صح. ${item.explanationAr}" else "الإجابة الصح: ${item.options[item.correctIndex]}. ${item.explanationAr}",
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (isRight) GreenOk else Color(0xFF9A3412),
                    modifier = Modifier.padding(12.dp)
                )
            }
            Spacer(modifier = Modifier.weight(1f))
            Button(
                onClick = {
                    if (index + 1 < items.size) {
                        index++
                        chosen = null
                    } else {
                        finished = true
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = Purple),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 50.dp),
                shape = RoundedCornerShape(12.dp)
            ) {
                Text(if (index + 1 < items.size) "السؤال اللي بعده" else "شوف النتيجة", fontWeight = FontWeight.Bold)
                Spacer(modifier = Modifier.width(6.dp))
                Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, modifier = Modifier.size(16.dp))
            }
        }
    }
}

// ==========================================================
// 1) الاستماع: جملة حقيقية تتقال بصوت إنجليزي + سؤال فهم
// ==========================================================
private val listeningItems = listOf(
    EnglishQuizItem(
        id = "listen_1",
        promptAr = "اسمع الجملة: إيه اللي الراجل طلبه؟",
        audioText = "Can I have a cup of tea, please?",
        options = listOf("كوباية قهوة", "كوباية شاي", "كوباية مياه"),
        correctIndex = 1,
        explanationAr = "a cup of tea يعني كوباية شاي."
    ),
    EnglishQuizItem(
        id = "listen_2",
        promptAr = "اسمع الجملة: هو رايح فين؟",
        audioText = "I am going to the school now.",
        options = listOf("المستشفى", "المدرسة", "السوق"),
        correctIndex = 1,
        explanationAr = "school يعني مدرسة، و going to يعني رايح."
    ),
    EnglishQuizItem(
        id = "listen_3",
        promptAr = "اسمع الجملة: الساعة كام؟",
        audioText = "The meeting starts at eight o'clock.",
        options = listOf("الثانية", "العاشرة", "الثامنة"),
        correctIndex = 2,
        explanationAr = "eight يعني ثمانية، و o'clock للساعة المضبوطة."
    ),
    EnglishQuizItem(
        id = "listen_4",
        promptAr = "اسمع الجملة: الجو عامل إيه؟",
        audioText = "It is very cold outside today.",
        options = listOf("حر", "برد", "مطر"),
        correctIndex = 1,
        explanationAr = "cold يعني برد، و outside يعني بره."
    ),
    EnglishQuizItem(
        id = "listen_5",
        promptAr = "اسمع الجملة: الكلمة دي بتعني إيه؟",
        audioText = "My brother works in a big company.",
        options = listOf("مدرسة", "مطعم", "شركة"),
        correctIndex = 2,
        explanationAr = "company يعني شركة."
    ),
    EnglishQuizItem(
        id = "listen_6",
        promptAr = "اسمع الجملة: هو بيصحى الساعة كام؟",
        audioText = "He wakes up at six every morning.",
        options = listOf("سبعة", "ستة", "خمسة"),
        correctIndex = 1,
        explanationAr = "six يعني ستة، و wakes up يعني بيصحى."
    )
)

@Composable
fun EnglishListeningScreen(speak: (String) -> Unit, onExit: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val repository = remember(context) { EnglishProgressRepository(context) }
    EnglishQuizRunner(
        items = listeningItems,
        speak = speak,
        onFinished = { correct, total ->
            scope.launch {
                repository.addProgress(
                    exercises = total,
                    correct = correct,
                    mistakes = total - correct,
                    reviewDue = total - correct
                )
            }
            onExit()
        },
        onExit = onExit
    )
}

// ==========================================================
// 2) القراءة: نصوص قصيرة حقيقية + سؤال على كل نص
// ==========================================================
private data class EnglishStory(
    val titleAr: String,
    val textEn: String,
    val questionAr: String,
    val options: List<String>,
    val correctIndex: Int,
    val explanationAr: String
)

private val stories = listOf(
    EnglishStory(
        titleAr = "عيلتي",
        textEn = "My name is Omar. I live in a small flat with my father, my mother and my sister. " +
            "My father is a driver and my mother is a teacher. My sister is ten years old and she likes cats.",
        questionAr = "أخته عندها كام سنة؟",
        options = listOf("ست سنين", "عشر سنين", "خمستاشر سنة"),
        correctIndex = 1,
        explanationAr = "ten years old يعني عندها عشر سنين."
    ),
    EnglishStory(
        titleAr = "يوم في حياة سارة",
        textEn = "Sara gets up at seven. She eats bread and milk for breakfast, then she goes to work by bus. " +
            "She works in a library. In the evening she reads a book and goes to bed at ten.",
        questionAr = "سارة بتروح الشغل بإيه؟",
        options = listOf("بالعربية", "بالأتوبيس", "ماشي"),
        correctIndex = 1,
        explanationAr = "by bus يعني بالأتوبيس."
    ),
    EnglishStory(
        titleAr = "في السوق",
        textEn = "We go to the market on Friday. My mother buys apples and tomatoes. I buy two kilos of oranges. " +
            "The market is near our house and it is not expensive.",
        questionAr = "اشترى كام كيلو برتقان؟",
        options = listOf("تلاتة كيلو", "كيلو واحد", "اتنين كيلو"),
        correctIndex = 2,
        explanationAr = "two kilos يعني اتنين كيلو."
    )
)

@Composable
fun EnglishReadingScreen(speak: (String) -> Unit, onExit: () -> Unit) {
    var openStory by remember { mutableStateOf<EnglishStory?>(null) }
    val story = openStory
    if (story == null) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(stories) { item ->
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { openStory = item },
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = Color.White),
                    border = BorderStroke(1.dp, Color(0xFFE2E8F0))
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(item.titleAr, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = DeepInk)
                            Text("نص إنجليزي قصير + سؤال فهم", fontSize = 12.sp, color = SoftGrey)
                        }
                        Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, tint = Purple)
                    }
                }
            }
        }
        return
    }

    var chosen by remember(story) { mutableStateOf<Int?>(null) }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { openStory = null }) {
                Icon(Icons.Default.Close, contentDescription = "رجوع", tint = DeepInk)
            }
            Text(story.titleAr, fontSize = 16.sp, fontWeight = FontWeight.Black, color = DeepInk)
        }
        Spacer(modifier = Modifier.height(8.dp))
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            colors = CardDefaults.cardColors(containerColor = Color.White),
            border = BorderStroke(1.dp, Color(0xFFE2E8F0))
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(story.textEn, fontSize = 16.sp, color = DeepInk, lineHeight = 26.sp)
                Spacer(modifier = Modifier.height(10.dp))
                Button(
                    onClick = { speak(story.textEn) },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFEEF2FF)),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Icon(Icons.Default.VolumeUp, contentDescription = null, tint = Purple)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("اسمع النص", color = Purple, fontWeight = FontWeight.Bold)
                }
            }
        }
        Spacer(modifier = Modifier.height(16.dp))
        Text(story.questionAr, fontSize = 16.sp, fontWeight = FontWeight.Black, color = DeepInk)
        Spacer(modifier = Modifier.height(10.dp))
        story.options.forEachIndexed { optionIndex, option ->
            val answered = chosen != null
            val isCorrectOption = optionIndex == story.correctIndex
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 10.dp)
                    .clickable(enabled = !answered) { chosen = optionIndex },
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(
                    containerColor = when {
                        !answered -> Color.White
                        isCorrectOption -> Color(0xFFDCFCE7)
                        chosen == optionIndex -> Color(0xFFFEE2E2)
                        else -> Color.White
                    }
                ),
                border = BorderStroke(
                    1.2.dp,
                    when {
                        !answered -> Color(0xFFE2E8F0)
                        isCorrectOption -> GreenOk
                        chosen == optionIndex -> RedNo
                        else -> Color(0xFFE2E8F0)
                    }
                )
            ) {
                Text(
                    option,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = DeepInk,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)
                )
            }
        }
        if (chosen != null) {
            Surface(
                color = Color(0xFFECFDF5),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    story.explanationAr,
                    fontSize = 12.5.sp,
                    color = GreenOk,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(12.dp)
                )
            }
        }
    }
}

// ==========================================================
// 3) التحدث: سيناريو حقيقي + مايك حقيقي + نسبة تطابق
// ==========================================================
private data class SpeakingScenario(
    val titleAr: String,
    val lineEn: String,
    val tipAr: String
)

private val speakingScenarios = listOf(
    SpeakingScenario("في القهوة", "I would like a cup of coffee, please.", "اطلب بأدب باستخدام I would like."),
    SpeakingScenario("عرف نفسك", "My name is Omar and I am a student.", "ابدأ بالاسم ثم المهنة."),
    SpeakingScenario("اسأل عن مكان", "Excuse me, where is the station?", "ابدأ بـ Excuse me للسؤال بأدب."),
    SpeakingScenario("عند الدكتور", "I have a headache since yesterday.", "قول المشكلة والوقت اللي بدأت فيه.")
)

@Composable
fun EnglishSpeakingScreen(speak: (String) -> Unit, onExit: () -> Unit) {
    var openScenario by remember { mutableStateOf<SpeakingScenario?>(null) }
    val scenario = openScenario
    if (scenario == null) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(speakingScenarios) { item ->
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { openScenario = item },
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = Color.White),
                    border = BorderStroke(1.dp, Color(0xFFE2E8F0))
                ) {
                    Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(item.titleAr, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = DeepInk)
                            Text(item.lineEn, fontSize = 12.sp, color = SoftGrey)
                        }
                        Icon(Icons.Default.PlayArrow, contentDescription = null, tint = Color(0xFF10B981))
                    }
                }
            }
        }
        return
    }

    var heard by remember(scenario) { mutableStateOf<String?>(null) }
    val speech = rememberEnglishSpeech { spoken -> heard = spoken }
    val score = heard?.let { pronunciationScore(scenario.lineEn, it) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { openScenario = null }) {
                Icon(Icons.Default.Close, contentDescription = "رجوع", tint = DeepInk)
            }
            Text(scenario.titleAr, fontSize = 16.sp, fontWeight = FontWeight.Black, color = DeepInk)
        }
        Spacer(modifier = Modifier.height(10.dp))
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            colors = CardDefaults.cardColors(containerColor = Color.White),
            border = BorderStroke(1.dp, Color(0xFFE2E8F0))
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text("قول الجملة دي:", fontSize = 12.sp, color = SoftGrey)
                Spacer(modifier = Modifier.height(6.dp))
                Text(scenario.lineEn, fontSize = 18.sp, fontWeight = FontWeight.Black, color = DeepInk)
                Spacer(modifier = Modifier.height(10.dp))
                Button(
                    onClick = { speak(scenario.lineEn) },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFEEF2FF)),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Icon(Icons.Default.VolumeUp, contentDescription = null, tint = Purple)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("اسمعها الأول", color = Purple, fontWeight = FontWeight.Bold)
                }
                Spacer(modifier = Modifier.height(8.dp))
                Text(scenario.tipAr, fontSize = 12.sp, color = SoftGrey)
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        if (speech.serviceAvailable) {
            Button(
                onClick = { if (speech.isListening) speech.stop() else speech.start() },
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (speech.isListening) Color(0xFFDC2626) else Purple
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 50.dp),
                shape = RoundedCornerShape(12.dp)
            ) {
                Icon(Icons.Default.Mic, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text(if (speech.isListening) "جاري الاستماع... اضغط للإيقاف" else "اتكلم", fontWeight = FontWeight.Bold)
            }
        } else {
            Surface(color = Color(0xFFFFF7ED), shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                Text(
                    SPEECH_NO_SERVICE_MESSAGE,
                    fontSize = 12.5.sp,
                    color = Color(0xFF9A3412),
                    modifier = Modifier.padding(12.dp)
                )
            }
        }

        speech.errorMessage?.let { message ->
            Spacer(modifier = Modifier.height(10.dp))
            Surface(color = Color(0xFFFFF7ED), shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                Text(message, fontSize = 12.5.sp, color = Color(0xFF9A3412), modifier = Modifier.padding(12.dp))
            }
        }

        heard?.let { spoken ->
            Spacer(modifier = Modifier.height(12.dp))
            Surface(
                color = if ((score ?: 0) >= 70) Color(0xFFECFDF5) else Color(0xFFFEF2F2),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Text("سمعنا: «$spoken»", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = DeepInk)
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = if ((score ?: 0) >= 70) "تطابق ${score ?: 0}٪، كويس جدًا." else "تطابق ${score ?: 0}٪. اسمعها تاني وجرب.",
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = if ((score ?: 0) >= 70) GreenOk else RedNo
                    )
                }
            }
        }
    }
}

// ==========================================================
// 4) الكتابة: موضوع حقيقي + فحص فعلي للكلام اللي كتبه
// ==========================================================
private data class WritingTask(
    val titleAr: String,
    val promptAr: String,
    val minWords: Int,
    val mustContain: List<String>,
    val modelAnswer: String
)

private val writingTasks = listOf(
    WritingTask(
        titleAr = "عرف نفسك",
        promptAr = "اكتب جملتين بالإنجليزي تعرّف نفسك فيهم: اسمك وإنك طالب.",
        minWords = 6,
        mustContain = listOf("my name", "i am"),
        modelAnswer = "My name is Omar. I am a student."
    ),
    WritingTask(
        titleAr = "يومك",
        promptAr = "اكتب 3 جمل عن يومك: بتصحى إمتى، وبتروح فين، وبترجع إمتى.",
        minWords = 12,
        mustContain = listOf("i "),
        modelAnswer = "I get up at seven. I go to school by bus. I come back at three."
    ),
    WritingTask(
        titleAr = "طلب مهذب",
        promptAr = "اكتب جملة تطلب بيها كوباية شاي بأدب.",
        minWords = 5,
        mustContain = listOf("please"),
        modelAnswer = "Can I have a cup of tea, please?"
    )
)

@Composable
fun EnglishWritingScreen(speak: (String) -> Unit, onExit: () -> Unit) {
    val context = LocalContext.current
    var openTask by remember { mutableStateOf<WritingTask?>(null) }
    val task = openTask
    if (task == null) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(writingTasks) { item ->
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { openTask = item },
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = Color.White),
                    border = BorderStroke(1.dp, Color(0xFFE2E8F0))
                ) {
                    Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(item.titleAr, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = DeepInk)
                            Text(item.promptAr, fontSize = 12.sp, color = SoftGrey)
                        }
                        Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, tint = Purple)
                    }
                }
            }
        }
        return
    }

    var text by remember(task) { mutableStateOf("") }
    var checked by remember(task) { mutableStateOf(false) }
    val keyboard = LocalSoftwareKeyboardController.current
    val words = text.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
    val lower = text.lowercase()
    val longEnough = words.size >= task.minWords
    val hasKeywords = task.mustContain.all { lower.contains(it) }
    val startsCapital = text.trim().firstOrNull()?.isUpperCase() == true
    val endsWithPunctuation = text.trim().let { it.endsWith(".") || it.endsWith("?") || it.endsWith("!") }
    val allGood = longEnough && hasKeywords && startsCapital && endsWithPunctuation

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { openTask = null }) {
                Icon(Icons.Default.Close, contentDescription = "رجوع", tint = DeepInk)
            }
            Text(task.titleAr, fontSize = 16.sp, fontWeight = FontWeight.Black, color = DeepInk)
        }
        Spacer(modifier = Modifier.height(8.dp))
        Text(task.promptAr, fontSize = 14.sp, color = DeepInk)
        Spacer(modifier = Modifier.height(12.dp))
        OutlinedTextField(
            value = text,
            onValueChange = {
                text = it
                checked = false
            },
            placeholder = { Text("اكتب هنا بالإنجليزي...", fontSize = 14.sp) },
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 120.dp),
            shape = RoundedCornerShape(14.dp),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = {
                keyboard?.hide()
                checked = true
            })
        )
        Spacer(modifier = Modifier.height(10.dp))
        Button(
            onClick = {
                keyboard?.hide()
                checked = true
                if (!allGood) {
                    EnglishCurriculumRepository.recordMistake(
                        context = context,
                        frontText = task.modelAnswer,
                        arabicExplanation = "كتابة: ${task.promptAr}",
                        userSpeechLog = text
                    )
                }
            },
            colors = ButtonDefaults.buttonColors(containerColor = Purple),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp),
            shape = RoundedCornerShape(12.dp)
        ) {
            Text("راجع كتابتي", fontWeight = FontWeight.Bold)
        }

        if (checked) {
            Spacer(modifier = Modifier.height(12.dp))
            Surface(
                color = if (allGood) Color(0xFFECFDF5) else Color(0xFFFFF7ED),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Text(
                        if (allGood) "كتابتك ماشية صح من ناحية الشكل والكلمات المطلوبة." else "لسه فيه حاجات تظبطها:",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (allGood) GreenOk else Color(0xFF9A3412)
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = buildString {
                            append(if (longEnough) "✓ " else "✗ ")
                            append("عدد الكلمات ${arabicDigits(words.size)} والمطلوب ${task.minWords} على الأقل\n")
                            append(if (hasKeywords) "✓ " else "✗ ")
                            append("لازم تستخدم: ${task.mustContain.joinToString(", ")}\n")
                            append(if (startsCapital) "✓ " else "✗ ")
                            append("ابدأ بحرف كبير\n")
                            append(if (endsWithPunctuation) "✓ " else "✗ ")
                            append("اقفل الجملة بنقطة أو علامة سؤال")
                        },
                        fontSize = 12.5.sp,
                        color = DeepInk
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Text("نموذج للإجابة:", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = SoftGrey)
                    Text(task.modelAnswer, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = DeepInk)
                    Spacer(modifier = Modifier.height(8.dp))
                    Button(
                        onClick = { speak(task.modelAnswer) },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFEEF2FF)),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Icon(Icons.Default.VolumeUp, contentDescription = null, tint = Purple)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("اسمع النموذج", color = Purple, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

// ==========================================================
// 5) تمارين مجمعة: أسئلة من منهج A1 الحقيقي
// ==========================================================
private val dailyExerciseItems = listOf(
    EnglishQuizItem(
        "daily_1", "اختار الضمير الصح: ___ am a student.",
        listOf("You", "I", "He"), 1, "مع am بنستخدم I."
    ),
    EnglishQuizItem(
        "daily_2", "كمل: She ___ a doctor.",
        listOf("are", "am", "is"), 2, "She مفرد غائب فبتاخد is."
    ),
    EnglishQuizItem(
        "daily_3", "يعني إيه book؟",
        listOf("قلم", "كتاب", "شنطة"), 1, "book يعني كتاب."
    ),
    EnglishQuizItem(
        "daily_4", "كمل: They ___ at school.",
        listOf("is", "are", "am"), 1, "They جمع فبتاخد are."
    ),
    EnglishQuizItem(
        "daily_5", "انهي جملة صح؟",
        listOf("I has a cat.", "I having a cat.", "I have a cat."), 2, "مع I بنستخدم have."
    ),
    EnglishQuizItem(
        "daily_6", "كمل: He ___ English every day.",
        listOf("speak", "speaks", "speaking"), 1, "المفرد الغائب بياخد s مع الفعل."
    ),
    EnglishQuizItem(
        "daily_7", "اختار أداة التعريف الصح: I ate ___ apple.",
        listOf("a", "the", "an"), 2, "قبل حرف متحرك بنستخدم an."
    ),
    EnglishQuizItem(
        "daily_8", "يعني إيه I am hungry؟",
        listOf("أنا عطشان", "أنا جعان", "أنا تعبان"), 1, "hungry يعني جعان."
    )
)

@Composable
fun EnglishDailyExercisesScreen(speak: (String) -> Unit, onExit: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val repository = remember(context) { EnglishProgressRepository(context) }
    EnglishQuizRunner(
        items = dailyExerciseItems,
        speak = speak,
        onFinished = { correct, total ->
            scope.launch {
                repository.addProgress(
                    exercises = total,
                    correct = correct,
                    mistakes = total - correct,
                    reviewDue = total - correct
                )
            }
            onExit()
        },
        onExit = onExit
    )
}

// ==========================================================
// 6) مركز المراجعة: جلسة مراجعة حقيقية من بنك الجمل
// ==========================================================
@Composable
fun EnglishReviewHubScreen(speak: (String) -> Unit, onExit: () -> Unit) {
    val context = LocalContext.current
    val items = remember { EnglishReviewDueData.ITEMS_80.take(10) }
    var index by remember { mutableIntStateOf(0) }
    var answer by remember { mutableStateOf("") }
    var checked by remember { mutableStateOf(false) }
    var correctCount by remember { mutableIntStateOf(0) }
    var showHint by remember { mutableStateOf(false) }
    var finished by remember { mutableStateOf(false) }
    val keyboard = LocalSoftwareKeyboardController.current
    val reviewRepository = remember(context) { EnglishProgressRepository(context) }

    LaunchedEffect(finished) {
        if (finished) {
            reviewRepository.addProgress(
                exercises = items.size,
                correct = correctCount,
                mistakes = items.size - correctCount,
                reviewDue = items.size - correctCount
            )
        }
    }

    if (finished) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(Icons.Default.PublishedWithChanges, contentDescription = null, tint = Color(0xFF10B981), modifier = Modifier.size(56.dp))
            Spacer(modifier = Modifier.height(12.dp))
            Text("خلصت مراجعة النهارده", fontSize = 18.sp, fontWeight = FontWeight.Black, color = DeepInk)
            Spacer(modifier = Modifier.height(6.dp))
            Text(arabicDigits("$correctCount صح من ${arabicDigits(items.size)}"), fontSize = 15.sp, fontWeight = FontWeight.Bold, color = if (correctCount * 2 >= items.size) GreenOk else RedNo)
            Spacer(modifier = Modifier.height(16.dp))
            Button(onClick = onExit, colors = ButtonDefaults.buttonColors(containerColor = Purple)) {
                Text("رجوع")
            }
        }
        return
    }

    val item = items[index]
    val normalizedAnswer = normalizeSpokenEnglish(answer)
    val normalizedExpected = normalizeSpokenEnglish(item.englishSentence)
    val isRight = normalizedAnswer == normalizedExpected

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
    ) {
        Text(arabicDigits("${arabicDigits(index + 1)} من ${arabicDigits(items.size)}"), fontSize = 13.sp, fontWeight = FontWeight.Bold, color = SoftGrey)
        Spacer(modifier = Modifier.height(8.dp))
        LinearProgressIndicator(
            progress = { (index + 1) / items.size.toFloat() },
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp),
            color = Color(0xFF10B981),
            trackColor = Color(0xFFD1FAE5)
        )
        Spacer(modifier = Modifier.height(16.dp))
        Text("اكتب الجملة دي بالإنجليزي:", fontSize = 13.sp, color = SoftGrey)
        Spacer(modifier = Modifier.height(6.dp))
        Text(item.arabicPrompt, fontSize = 18.sp, fontWeight = FontWeight.Black, color = DeepInk)
        Spacer(modifier = Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { showHint = !showHint }) {
                Icon(Icons.Default.Lightbulb, contentDescription = null, tint = Purple, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text(if (showHint) "اقفل التلميح" else "تلميح", color = Purple, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
        }
        if (showHint) {
            Text(item.hintArabic, fontSize = 12.5.sp, color = SoftGrey)
        }
        Spacer(modifier = Modifier.height(10.dp))
        OutlinedTextField(
            value = answer,
            onValueChange = {
                answer = it
                checked = false
            },
            placeholder = { Text("Write in English...", fontSize = 14.sp) },
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
            singleLine = false,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = {
                keyboard?.hide()
                if (!checked && answer.isNotBlank()) {
                    checked = true
                    if (isRight) correctCount++ else {
                        EnglishCurriculumRepository.recordMistake(
                            context = context,
                            frontText = item.englishSentence,
                            arabicExplanation = item.hintArabic,
                            userSpeechLog = answer
                        )
                    }
                }
            })
        )
        Spacer(modifier = Modifier.height(10.dp))
        Button(
            onClick = {
                keyboard?.hide()
                if (!checked && answer.isNotBlank()) {
                    checked = true
                    if (isRight) correctCount++ else {
                        EnglishCurriculumRepository.recordMistake(
                            context = context,
                            frontText = item.englishSentence,
                            arabicExplanation = item.hintArabic,
                            userSpeechLog = answer
                        )
                    }
                }
            },
            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF10B981)),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp),
            shape = RoundedCornerShape(12.dp)
        ) {
            Text("راجع", fontWeight = FontWeight.Bold)
        }

        if (checked) {
            Spacer(modifier = Modifier.height(12.dp))
            Surface(
                color = if (isRight) Color(0xFFECFDF5) else Color(0xFFFEF2F2),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Text(
                        if (isRight) "صح تمامًا." else "الجملة الصح: ${item.englishSentence}",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (isRight) GreenOk else RedNo
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Button(
                        onClick = { speak(item.englishSentence) },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFEEF2FF)),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Icon(Icons.Default.VolumeUp, contentDescription = null, tint = Purple)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("اسمعها", color = Purple, fontWeight = FontWeight.Bold)
                    }
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
            Button(
                onClick = {
                    if (index + 1 < items.size) {
                        index++
                        answer = ""
                        checked = false
                        showHint = false
                    } else {
                        finished = true
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = Purple),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp),
                shape = RoundedCornerShape(12.dp)
            ) {
                Text(if (index + 1 < items.size) "الجملة اللي بعدها" else "شوف النتيجة", fontWeight = FontWeight.Bold)
            }
        }
    }
}
