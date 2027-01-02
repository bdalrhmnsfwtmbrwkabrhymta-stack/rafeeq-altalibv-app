package com.example.ui.screens.english

import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.prayer.arabicDigits

private val GPurple = Color(0xFF7C5CFC)
private val GInk = Color(0xFF1E1B4B)
private val GGrey = Color(0xFF64748B)
private val GGreen = Color(0xFF15803D)

/** قاعدة نحوية واحدة: شرح بالعربي المصري، أمثلة حقيقية، وأسئلة عليها. */
data class EnglishGrammarTopic(
    val id: String,
    val titleAr: String,
    val ruleAr: String,
    val examples: List<Pair<String, String>>,
    val questions: List<EnglishQuizItem>
)

private fun q(id: String, prompt: String, options: List<String>, correct: Int, explanation: String) =
    EnglishQuizItem(id = id, promptAr = prompt, options = options, correctIndex = correct, explanationAr = explanation)

val englishGrammarTopics: List<EnglishGrammarTopic> = listOf(
    EnglishGrammarTopic(
        id = "g_pronouns",
        titleAr = "الضمائر الشخصية",
        ruleAr = "الضمائر هي اللي بتحل محل الاسم: I أنا، You أنت، He هو، She هي، It لغير العاقل، We إحنا، They هم.",
        examples = listOf(
            "I am a student." to "أنا طالب.",
            "She is my sister." to "هي أختي.",
            "They are at school." to "هم في المدرسة."
        ),
        questions = listOf(
            q("g_pronouns_1", "اختار الضمير: ___ am from Egypt.", listOf("I", "He", "They"), 0, "مع am بنستخدم I."),
            q("g_pronouns_2", "اختار الضمير: ___ is my brother.", listOf("He", "We", "They"), 0, "الأخ مفرد مذكر فبنستخدم He."),
            q("g_pronouns_3", "اختار الضمير: ___ are my friends.", listOf("They", "She", "It"), 0, "الأصدقاء جمع فبنستخدم They.")
        )
    ),
    EnglishGrammarTopic(
        id = "g_be",
        titleAr = "فعل الكينونة am / is / are",
        ruleAr = "مع I بنقول am، ومع He و She و It بنقول is، ومع You و We و They بنقول are.",
        examples = listOf(
            "I am ready." to "أنا جاهز.",
            "He is a doctor." to "هو دكتور.",
            "We are happy." to "إحنا مبسوطين."
        ),
        questions = listOf(
            q("g_be_1", "كمل: She ___ a teacher.", listOf("is", "are", "am"), 0, "She بتاخد is."),
            q("g_be_2", "كمل: They ___ here.", listOf("are", "is", "am"), 0, "They جمع فبتاخد are."),
            q("g_be_3", "كمل: I ___ tired.", listOf("am", "is", "are"), 0, "I بتاخد am.")
        )
    ),
    EnglishGrammarTopic(
        id = "g_neg_be",
        titleAr = "النفي مع am / is / are",
        ruleAr = "بنحط not بعد الفعل: I am not، He is not، They are not. وممكن نختصرها: isn't و aren't.",
        examples = listOf(
            "I am not late." to "أنا مش متأخر.",
            "She is not here." to "هي مش هنا.",
            "They aren't ready." to "هم مش جاهزين."
        ),
        questions = listOf(
            q("g_neg_be_1", "كمل النفي: He ___ a driver.", listOf("is not", "are not", "am not"), 0, "He بتاخد is not."),
            q("g_neg_be_2", "انهي جملة نفي صح؟", listOf("They are not students.", "They not are students.", "They is not students."), 0, "not بتيجي بعد الفعل مباشرة.")
        )
    ),
    EnglishGrammarTopic(
        id = "g_aan",
        titleAr = "a و an",
        ruleAr = "بنستخدم a قبل الكلمة اللي بتبدأ بحرف ساكن، و an قبل الكلمة اللي بتبدأ بحرف متحرك (a, e, i, o, u).",
        examples = listOf(
            "a book" to "كتاب",
            "an apple" to "تفاحة",
            "an hour" to "ساعة (الحرف h مش بينطق)"
        ),
        questions = listOf(
            q("g_aan_1", "اختار الصح: I ate ___ apple.", listOf("an", "a", "the"), 0, "apple بتبدأ بحرف متحرك فبنستخدم an."),
            q("g_aan_2", "اختار الصح: She has ___ cat.", listOf("a", "an", "the"), 0, "cat بتبدأ بحرف ساكن فبنستخدم a.")
        )
    ),
    EnglishGrammarTopic(
        id = "g_plural",
        titleAr = "الجمع بإضافة s",
        ruleAr = "معظم الأسماء بتجمع بإضافة s، والأسماء اللي بتنتهي بـ s أو sh أو ch أو x بنزود es.",
        examples = listOf(
            "book → books" to "كتاب → كتب",
            "bus → buses" to "أتوبيس → أتوبيسات",
            "child → children" to "طفل → أطفال (جمع شاذ)"
        ),
        questions = listOf(
            q("g_plural_1", "جمع book إيه؟", listOf("books", "bookes", "bookies"), 0, "بنزود s بس."),
            q("g_plural_2", "جمع bus إيه؟", listOf("buses", "buss", "busies"), 0, "الاسم بينتهي بـ s فبنزود es.")
        )
    ),
    EnglishGrammarTopic(
        id = "g_possessive",
        titleAr = "الملكية بـ 's",
        ruleAr = "بنحط 's على الاسم عشان نقول إن الحاجة بتاعته: Omar's book يعني كتاب عمر.",
        examples = listOf(
            "Omar's car" to "عربية عمر",
            "my mother's name" to "اسم أمي",
            "the teacher's room" to "أوضة المدرس"
        ),
        questions = listOf(
            q("g_possessive_1", "اختار الصح: كتاب سارة", listOf("Sara's book", "Sara book's", "book Sara's"), 0, "'s بتتحط على صاحب الحاجة.")
        )
    ),
    EnglishGrammarTopic(
        id = "g_possadj",
        titleAr = "صفات الملكية",
        ruleAr = "my, your, his, her, its, our, their بتيجي قبل الاسم عشان تقول الحاجة بتاعة مين.",
        examples = listOf(
            "my pen" to "قلمي",
            "her bag" to "شنطتها",
            "their house" to "بيتهم"
        ),
        questions = listOf(
            q("g_possadj_1", "كمل: She loves ___ cat.", listOf("her", "his", "their"), 0, "She بتاخد her."),
            q("g_possadj_2", "كمل: We clean ___ room.", listOf("our", "his", "her"), 0, "We بتاخد our.")
        )
    ),
    EnglishGrammarTopic(
        id = "g_demonstratives",
        titleAr = "This / That / These / Those",
        ruleAr = "This للقريب المفرد، These للقريب الجمع، That للبعيد المفرد، Those للبعيد الجمع.",
        examples = listOf(
            "This is my book." to "ده كتابي (قريب).",
            "Those are my friends." to "دول أصحابي (بعيد)."
        ),
        questions = listOf(
            q("g_demonstratives_1", "قريب وجمع: ___ are my pens.", listOf("These", "This", "Those"), 0, "القريب الجمع بياخد These."),
            q("g_demonstratives_2", "بعيد ومفرد: ___ is my school.", listOf("That", "This", "These"), 0, "البعيد المفرد بياخد That.")
        )
    ),
    EnglishGrammarTopic(
        id = "g_there",
        titleAr = "There is / There are",
        ruleAr = "بنستخدم There is للمفرد و There are للجمع عشان نقول فيه إيه في المكان.",
        examples = listOf(
            "There is a book on the desk." to "فيه كتاب على المكتب.",
            "There are two chairs." to "فيه كرسيين."
        ),
        questions = listOf(
            q("g_there_1", "كمل: ___ a cat in the room.", listOf("There is", "There are", "There be"), 0, "المفرد بياخد There is."),
            q("g_there_2", "كمل: ___ three books on the desk.", listOf("There are", "There is", "There be"), 0, "الجمع بياخد There are.")
        )
    ),
    EnglishGrammarTopic(
        id = "g_present",
        titleAr = "المضارع البسيط",
        ruleAr = "بنستخدمه للحقائق والعادات. مع I و You و We و They الفعل بيفضل زي ما هو، ومع He و She و It بنزود s.",
        examples = listOf(
            "I drink tea every morning." to "بشرب شاي كل صباح.",
            "She speaks English well." to "هي بتتكلم إنجليزي كويس."
        ),
        questions = listOf(
            q("g_present_1", "كمل: He ___ to school every day.", listOf("goes", "go", "going"), 0, "مع He بنزود es للفعل go."),
            q("g_present_2", "كمل: They ___ football.", listOf("play", "plays", "playing"), 0, "مع They الفعل بيفضل زي ما هو.")
        )
    ),
    EnglishGrammarTopic(
        id = "g_dont",
        titleAr = "النفي بـ don't / doesn't",
        ruleAr = "مع I و You و We و They بنقول don't + الفعل، ومع He و She و It بنقول doesn't + الفعل من غير s.",
        examples = listOf(
            "I don't like coffee." to "أنا مش بحب القهوة.",
            "She doesn't work here." to "هي مش بتشتغل هنا."
        ),
        questions = listOf(
            q("g_dont_1", "كمل: He ___ like fish.", listOf("doesn't", "don't", "isn't"), 0, "He بياخد doesn't."),
            q("g_dont_2", "كمل: They ___ live here.", listOf("don't", "doesn't", "aren't"), 0, "They بياخدوا don't.")
        )
    ),
    EnglishGrammarTopic(
        id = "g_questions",
        titleAr = "السؤال بـ Do / Does",
        ruleAr = "بنبدأ السؤال بـ Do مع I و You و We و They، و Does مع He و She و It، وبعدها الفعل من غير s.",
        examples = listOf(
            "Do you speak English?" to "بتتكلم إنجليزي؟",
            "Does she work here?" to "هي بتشتغل هنا؟"
        ),
        questions = listOf(
            q("g_questions_1", "كمل: ___ he play tennis?", listOf("Does", "Do", "Is"), 0, "He بياخد Does."),
            q("g_questions_2", "كمل: ___ they live in Cairo?", listOf("Do", "Does", "Are"), 0, "They بياخدوا Do.")
        )
    ),
    EnglishGrammarTopic(
        id = "g_prepositions",
        titleAr = "in / on / at",
        ruleAr = "in للشهور والسنين والأماكن المغلقة، on للأيام والأسطح، at للساعات والأماكن المحددة.",
        examples = listOf(
            "in July" to "في يوليو",
            "on Friday" to "يوم الجمعة",
            "at seven o'clock" to "الساعة سبعة"
        ),
        questions = listOf(
            q("g_prepositions_1", "كمل: The meeting is ___ Friday.", listOf("on", "in", "at"), 0, "الأيام بتاخد on."),
            q("g_prepositions_2", "كمل: I wake up ___ six.", listOf("at", "in", "on"), 0, "الساعات بتاخد at.")
        )
    ),
    EnglishGrammarTopic(
        id = "g_can",
        titleAr = "Can للقدرة والطلب",
        ruleAr = "can + الفعل في المصدر عشان تقول إنك تقدر تعمل حاجة، أو تطلب حاجة بأدب. النفي can't.",
        examples = listOf(
            "I can swim." to "أنا أعرف أعوم.",
            "Can you help me?" to "ممكن تساعدني؟",
            "She can't come today." to "هي مش هتقدر تيجي النهارده."
        ),
        questions = listOf(
            q("g_can_1", "كمل: He ___ speak French.", listOf("can", "cans", "can to"), 0, "can مابتاخدش s ولا to."),
            q("g_can_2", "نفي can إيه؟", listOf("can't", "don't can", "not can"), 0, "نفي can هو can't.")
        )
    )
)

private const val GRAMMAR_PREFS = "english_grammar_progress"
private const val GRAMMAR_KEY = "mastered_topics"

private fun loadMastered(context: Context): Set<String> =
    context.getSharedPreferences(GRAMMAR_PREFS, Context.MODE_PRIVATE)
        .getStringSet(GRAMMAR_KEY, emptySet())
        ?.toSet()
        ?: emptySet()

private fun saveMastered(context: Context, ids: Set<String>) {
    context.getSharedPreferences(GRAMMAR_PREFS, Context.MODE_PRIVATE)
        .edit()
        .putStringSet(GRAMMAR_KEY, ids)
        .apply()
}

/**
 * خريطة القواعد الحقيقية: كل قاعدة ليها شرح وأمثلة وأسئلة، والحالة بتتغير من إجاباته
 * الفعلية مش من نص مكتوب في الكود.
 */
@Composable
fun EnglishGrammarMapScreen(speak: (String) -> Unit, onExit: () -> Unit) {
    val context = LocalContext.current
    var mastered by remember { mutableStateOf(loadMastered(context)) }
    var openTopic by remember { mutableStateOf<EnglishGrammarTopic?>(null) }
    var quizRunning by remember { mutableStateOf(false) }

    val topic = openTopic
    if (topic != null && quizRunning) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier.padding(start = 8.dp, top = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { quizRunning = false }) {
                    Icon(Icons.Default.Close, contentDescription = "رجوع", tint = GInk)
                }
                Text(topic.titleAr, fontSize = 15.sp, fontWeight = FontWeight.Black, color = GInk)
            }
            EnglishQuizRunner(
                items = topic.questions,
                speak = speak,
                onFinished = { correct, total ->
                    if (correct == total && total > 0) {
                        mastered = mastered + topic.id
                        saveMastered(context, mastered)
                    }
                    quizRunning = false
                },
                onExit = { quizRunning = false }
            )
        }
        return
    }

    if (topic != null) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { openTopic = null }) {
                    Icon(Icons.Default.Close, contentDescription = "رجوع", tint = GInk)
                }
                Text(topic.titleAr, fontSize = 17.sp, fontWeight = FontWeight.Black, color = GInk)
            }
            Spacer(modifier = Modifier.height(10.dp))
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = Color.White),
                border = BorderStroke(1.dp, Color(0xFFE2E8F0))
            ) {
                Text(
                    text = topic.ruleAr,
                    fontSize = 14.sp,
                    color = GInk,
                    lineHeight = 24.sp,
                    modifier = Modifier.padding(14.dp)
                )
            }
            Spacer(modifier = Modifier.height(12.dp))
            topic.examples.forEach { example ->
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 8.dp),
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFFF8FAFC))
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(example.first, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = GInk)
                            Text(example.second, fontSize = 12.sp, color = GGrey)
                        }
                        IconButton(onClick = { speak(example.first) }) {
                            Icon(Icons.Default.VolumeUp, contentDescription = "اسمع", tint = GPurple)
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            Button(
                onClick = { quizRunning = true },
                colors = ButtonDefaults.buttonColors(containerColor = GPurple),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 50.dp),
                shape = RoundedCornerShape(12.dp)
            ) {
                Text("اختبر نفسك في القاعدة دي", fontWeight = FontWeight.Bold)
            }
            if (mastered.contains(topic.id)) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    "متقن ✅ إجاباتك كلها كانت صح.",
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = GGreen
                )
            }
        }
        return
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = "خريطة القواعد",
                fontSize = 18.sp,
                fontWeight = FontWeight.Black,
                color = GInk
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "متقن ${arabicDigits(mastered.size)} من ${arabicDigits(englishGrammarTopics.size)} قاعدة",
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = GPurple
            )
            Spacer(modifier = Modifier.height(8.dp))
            LinearProgressIndicator(
                progress = { if (englishGrammarTopics.isEmpty()) 0f else mastered.size / englishGrammarTopics.size.toFloat() },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp),
                color = GPurple,
                trackColor = Color(0xFFEDE9FE)
            )
        }
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(englishGrammarTopics) { item ->
                val done = mastered.contains(item.id)
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { openTopic = item },
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = Color.White),
                    border = BorderStroke(1.dp, if (done) Color(0xFFBBF7D0) else Color(0xFFE2E8F0))
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(item.titleAr, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = GInk)
                            Text(
                                text = if (done) "متقن ✅" else "لسه محتاج اختبار",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (done) GGreen else GGrey
                            )
                        }
                        Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, tint = GPurple)
                    }
                }
            }
            item { Spacer(modifier = Modifier.height(12.dp)) }
        }
    }
}
