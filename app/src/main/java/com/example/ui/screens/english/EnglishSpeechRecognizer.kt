package com.example.ui.screens.english

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import java.util.Locale

const val SPEECH_NO_SERVICE_MESSAGE =
    "جهازك مش بيدعم التعرف على الكلام، فمش هنقدر نسمع نطقك. اسمع الكلمة من زر الصوت وكررها بصوت عالي."

const val SPEECH_PERMISSION_DENIED_MESSAGE =
    "التطبيق محتاج إذن المايك عشان يسمع نطقك. تقدر تسمح له من إعدادات التطبيق، أو تسمع الكلمة وتكررها بصوت عالي."

const val SPEECH_NETWORK_MESSAGE =
    "التعرف على الكلام محتاج نت ومفيش نت دلوقتي. جرب تاني لما النت يرجع."

const val SPEECH_NO_MATCH_MESSAGE =
    "مانسمعناش الكلمة. جرب تاني في مكان أهدى وقرّب المايك من بقك."

/**
 * حالة محرك التعرف على الكلام الإنجليزي داخل شاشات قسم الإنجليزية.
 * كل قراءة هنا مشتركة في إعادة الرسم، فالشاشة بتتحدث لوحدها مع كل تغيير.
 */
@Stable
class EnglishSpeechHandle internal constructor(
    private val serviceAvailableValue: Boolean,
    private val permissionGrantedState: androidx.compose.runtime.MutableState<Boolean>,
    private val listeningState: androidx.compose.runtime.MutableState<Boolean>,
    private val transcriptState: androidx.compose.runtime.MutableState<String?>,
    private val errorState: androidx.compose.runtime.MutableState<String?>,
    private val hypothesesState: androidx.compose.runtime.MutableState<List<String>>,
    private val startAction: (List<String>) -> Unit,
    private val stopAction: () -> Unit,
    private val permissionAction: () -> Unit
) {
    val serviceAvailable: Boolean get() = serviceAvailableValue
    val permissionGranted: Boolean get() = permissionGrantedState.value
    val isListening: Boolean get() = listeningState.value
    val transcript: String? get() = transcriptState.value
    val errorMessage: String? get() = errorState.value

    /**
     * كل اللي المحرك سمعه في آخر محاولة، الأفضل الأول.
     * بنقارن الكلمة المطلوبة بكل الفروض وناخد أحسنها، مش الفرض الأول بس،
     * لأن الفرض الأول ساعات بيبقى كلمة شائعة قريبة في النطق.
     */
    val hypotheses: List<String> get() = hypothesesState.value

    fun start(biasPhrases: List<String> = emptyList()) = startAction(biasPhrases)
    fun stop() = stopAction()
    fun askForPermission() = permissionAction()
}

/**
 * ميكروفون إنجليزي حقيقي: بيطلب إذن RECORD_AUDIO وقت الاستخدام، بيتأكد إن الجهاز فيه
 * خدمة تعرف على الكلام قبل ما يشغل الزرار، بيحتفظ بالمحرك بين المحاولات ويحرره لما الشاشة تقفل،
 * وبيترجم كل كود خطأ لرسالة عربية تقول السبب الحقيقي بدل ما تلوم نطق المستخدم.
 */
@Composable
fun rememberEnglishSpeech(
    onHypotheses: ((List<String>) -> Unit)? = null,
    onResult: (String) -> Unit
): EnglishSpeechHandle {
    val context = LocalContext.current
    val serviceAvailable = remember(context) {
        runCatching { SpeechRecognizer.isRecognitionAvailable(context) }.getOrDefault(false)
    }
    val permissionState = remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    val listeningState = remember { mutableStateOf(false) }
    val transcriptState = remember { mutableStateOf<String?>(null) }
    val errorState = remember { mutableStateOf<String?>(null) }
    val hypothesesState = remember { mutableStateOf<List<String>>(emptyList()) }
    val biasState = remember { mutableStateOf<List<String>>(emptyList()) }
    val recognizerState = remember { mutableStateOf<SpeechRecognizer?>(null) }
    val pendingAutoStart = remember { mutableStateOf(false) }
    val latestResult = rememberUpdatedState(onResult)
    val latestHypotheses = rememberUpdatedState(onHypotheses)

    fun releaseRecognizer() {
        recognizerState.value?.let { engine ->
            runCatching { engine.cancel() }
            runCatching { engine.destroy() }
        }
        recognizerState.value = null
        listeningState.value = false
    }

    fun beginListening() {
        if (!serviceAvailable) {
            listeningState.value = false
            errorState.value = SPEECH_NO_SERVICE_MESSAGE
            return
        }
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            permissionState.value = false
            listeningState.value = false
            errorState.value = SPEECH_PERMISSION_DENIED_MESSAGE
            return
        }
        val engine = recognizerState.value ?: runCatching {
            SpeechRecognizer.createSpeechRecognizer(context)
        }.getOrNull()?.also { recognizerState.value = it }
        if (engine == null) {
            listeningState.value = false
            errorState.value = SPEECH_NO_SERVICE_MESSAGE
            return
        }

        errorState.value = null
        transcriptState.value = null
        hypothesesState.value = emptyList()
        engine.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {}
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {
                listeningState.value = false
            }

            override fun onError(error: Int) {
                listeningState.value = false
                errorState.value = when (error) {
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> SPEECH_PERMISSION_DENIED_MESSAGE
                    SpeechRecognizer.ERROR_NO_MATCH,
                    SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> SPEECH_NO_MATCH_MESSAGE
                    SpeechRecognizer.ERROR_NETWORK,
                    SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> SPEECH_NETWORK_MESSAGE
                    SpeechRecognizer.ERROR_RECOGNIZER_BUSY ->
                        "المايك مشغول دلوقتي. استنى ثانية وجرب تاني."
                    SpeechRecognizer.ERROR_AUDIO ->
                        "في مشكلة في المايك نفسه. اتأكد إن مفيش تطبيق تاني شغال عليه."
                    SpeechRecognizer.ERROR_SERVER ->
                        "خدمة التعرف على الكلام رجعت خطأ. جرب تاني."
                    SpeechRecognizer.ERROR_CLIENT ->
                        "الاستماع اتوقف. اضغط المايك تاني."
                    else -> SPEECH_NO_MATCH_MESSAGE
                }
            }

            override fun onResults(results: Bundle?) {
                listeningState.value = false
                val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.filter { it.isNotBlank() }
                    .orEmpty()
                val spoken = matches.firstOrNull().orEmpty()
                if (spoken.isBlank()) {
                    errorState.value = SPEECH_NO_MATCH_MESSAGE
                } else {
                    hypothesesState.value = matches
                    transcriptState.value = spoken
                    latestResult.value(spoken)
                    latestHypotheses.value?.invoke(matches)
                }
            }

            override fun onPartialResults(partialResults: Bundle?) {}
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })

        val bias = biasState.value.filter { it.isNotBlank() }
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-US")
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "en-US")
            putExtra(RecognizerIntent.EXTRA_ONLY_RETURN_LANGUAGE_PREFERENCE, "en-US")
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5)
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
            // كلمة واحدة قصيرة: من غير الأرقام دي المحرك بيقطع قبل ما يسمع آخر الحرف
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 600L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1500L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 1500L)
            // بنقول للمحرك الكلمة المتوقعة وجارتها في الزوج، فالفرض الصح بيبقى موجود
            // بدل ما يرجّع كلمة شائعة قريبة في الصوت. ده مش تسهيل للتقييم: التقييم نفسه
            // لسه بيقيس الكلمة المطلوبة بالحروف، والجار مش مقبول مكانها.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && bias.isNotEmpty()) {
                putStringArrayListExtra(RecognizerIntent.EXTRA_BIASING_STRINGS, ArrayList(bias))
            }
        }
        listeningState.value = true
        val started = runCatching { engine.startListening(intent) }.isSuccess
        if (!started) {
            listeningState.value = false
            errorState.value = "مش قادرين نشغل المايك. اقفل التطبيق وافتحه تاني وجرب."
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        permissionState.value = granted
        if (granted) {
            if (pendingAutoStart.value) {
                pendingAutoStart.value = false
                beginListening()
            }
        } else {
            pendingAutoStart.value = false
            listeningState.value = false
            errorState.value = SPEECH_PERMISSION_DENIED_MESSAGE
        }
    }

    // إفصاح قبل طلب الميكروفون (سياسة جوجل) — نفس الدايالوج المشترك.
    val askMicPermission = com.example.ui.components.permissionWithDisclosure(
        permissionLauncher, android.Manifest.permission.RECORD_AUDIO
    )

    fun startListening(biasPhrases: List<String> = emptyList()) {
        biasState.value = biasPhrases
        if (listeningState.value) return
        if (!serviceAvailable) {
            errorState.value = SPEECH_NO_SERVICE_MESSAGE
            return
        }
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        permissionState.value = granted
        if (!granted) {
            pendingAutoStart.value = true
            askMicPermission()
            return
        }
        beginListening()
    }

    fun stopListening() {
        recognizerState.value?.let { runCatching { it.stopListening() } }
        listeningState.value = false
    }

    DisposableEffect(context) {
        onDispose { releaseRecognizer() }
    }

    return remember(serviceAvailable) {
        EnglishSpeechHandle(
            serviceAvailableValue = serviceAvailable,
            permissionGrantedState = permissionState,
            listeningState = listeningState,
            transcriptState = transcriptState,
            errorState = errorState,
            hypothesesState = hypothesesState,
            startAction = { bias -> startListening(bias) },
            stopAction = { stopListening() },
            permissionAction = { askMicPermission() }
        )
    }
}

/**
 * أحسن فرض من فروض المحرك: بنقيس كل فرض وبناخد الأعلى.
 * الكلمة اللي اتقالت صح ساعات بتيجي في الفرض التاني أو التالت، والفرض الأول
 * بيبقى كلمة شائعة قريبة (van اتسمعت Rand)، فالمقارنة بالأول بس بتظلم النطق الصح.
 */
fun bestPronunciationMatch(expected: String, hypotheses: List<String>): Pair<String, Int> {
    var bestText = hypotheses.firstOrNull().orEmpty()
    var bestScore = 0
    for (hypothesis in hypotheses) {
        val score = pronunciationScore(expected, hypothesis)
        if (score > bestScore) {
            bestScore = score
            bestText = hypothesis
        }
    }
    return bestText to bestScore
}

/** تنظيف النص للمقارنة: حروف صغيرة وبس، بدون علامات ولا مسافات زيادة. */
fun normalizeSpokenEnglish(raw: String): String =
    raw.lowercase(Locale.US).replace(Regex("[^a-z\\s']"), " ").replace(Regex("\\s+"), " ").trim()

private fun levenshtein(a: String, b: String): Int {
    if (a == b) return 0
    if (a.isEmpty()) return b.length
    if (b.isEmpty()) return a.length
    var previous = IntArray(b.length + 1) { it }
    var current = IntArray(b.length + 1)
    for (i in 1..a.length) {
        current[0] = i
        for (j in 1..b.length) {
            val cost = if (a[i - 1] == b[j - 1]) 0 else 1
            current[j] = minOf(current[j - 1] + 1, previous[j] + 1, previous[j - 1] + cost)
        }
        val swap = previous
        previous = current
        current = swap
    }
    return previous[b.length]
}

/**
 * نسبة تطابق النطق بين الكلمة المطلوبة واللي اتسمع فعلًا.
 * الكلمة لو جوه الكلام المتسمع بالكامل تبقى 100، وإلا بنقيس مسافة الحروف.
 */
fun pronunciationScore(expected: String, spoken: String): Int {
    val target = normalizeSpokenEnglish(expected)
    val heard = normalizeSpokenEnglish(spoken)
    if (target.isEmpty() || heard.isEmpty()) return 0
    if (heard == target) return 100
    if (heard.split(" ").contains(target)) return 100
    val compactHeard = heard.replace(" ", "")
    val compactTarget = target.replace(" ", "")
    if (compactHeard == compactTarget) return 100
    val distance = levenshtein(compactTarget, compactHeard)
    val worst = maxOf(compactTarget.length, compactHeard.length)
    val score = 100 - ((distance * 100) / worst)
    return score.coerceIn(0, 100)
}
