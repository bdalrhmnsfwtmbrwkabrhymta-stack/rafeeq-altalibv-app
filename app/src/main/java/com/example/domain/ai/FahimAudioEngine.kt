package com.example.domain.ai

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.PlaybackParams
import android.os.Build
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import android.widget.Toast
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.File
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume

enum class FahimVoiceGender(val labelAr: String, val pitch: Float) {
    MALE("معلم", 0.94f),
    FEMALE("معلمة", 1.15f);

    companion object {
        fun fromName(name: String): FahimVoiceGender =
            entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: MALE
    }
}

/**
 * محرك الصوت الحقيقي على Firebase AI Logic (`gemini-3.8-flash-lite-tts`):
 * - يدعم 3 لغات: العربية (المصرية) افتراضي، الإنجليزية، والفرنسية.
 * - يستقبل ملفات WAV كاملة (24kHz mono 16-bit بـ RIFF header) ويشغلها من الكاش على الديسك بمفتاح SHA-256(text + language + voice).
 * - يرسل النص حرفيًا كما هو، ويقسم النصوص الطويلة على حدود الجمل ويشغلها بالتتابع.
 * - عند انقطاع الإنترنت أو فشل النداء، يرجع إلى Android TextToSpeech المحلي بنفس اللغة المختارة، ويعرض رسالة واضحة إذا كانت اللغة غير متاحة على الجهاز.
 */
open class FahimAudioEngine(private val context: Context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()
    private val neuralTtsClient by lazy { EdgeNeuralTtsClient(context.applicationContext, httpClient) }

    private var tts: TextToSpeech? = null
    private var isTtsReady = false
    private var isTtsInitFailed = false
    private var mediaPlayer: MediaPlayer? = null
    private var playbackJob: Job? = null

    private val _isSpeaking = MutableStateFlow(false)
    val isSpeaking: StateFlow<Boolean> = _isSpeaking.asStateFlow()

    private val _previewingLanguage = MutableStateFlow<AppVoiceLanguage?>(null)
    val previewingLanguage: StateFlow<AppVoiceLanguage?> = _previewingLanguage.asStateFlow()

    private val _activeStepIndex = MutableStateFlow(-1)
    val activeStepIndex: StateFlow<Int> = _activeStepIndex.asStateFlow()

    // نطاق الكلمة اللي بتتنطق دلوقتي (من onRangeStart) عشان النص يتظلل مع الصوت.
    private val _spokenWordRange = MutableStateFlow<IntRange?>(null)
    val spokenWordRange: StateFlow<IntRange?> = _spokenWordRange.asStateFlow()

    private val _selectedLanguage = MutableStateFlow(
        VoiceLanguagePreferencesStore.getSelectedLanguage(context)
    )
    val selectedLanguage: StateFlow<AppVoiceLanguage> = _selectedLanguage.asStateFlow()

    private val _activeEngineLabel = MutableStateFlow(
        "صوت Gemini • ${_selectedLanguage.value.labelAr}"
    )
    val activeEngineLabel: StateFlow<String> = _activeEngineLabel.asStateFlow()

    private val _lastVoiceWarningMessage = MutableStateFlow<String?>(null)
    val lastVoiceWarningMessage: StateFlow<String?> = _lastVoiceWarningMessage.asStateFlow()

    private val _voiceGender = MutableStateFlow(FahimVoiceGender.MALE)
    val voiceGender: StateFlow<FahimVoiceGender> = _voiceGender.asStateFlow()

    private val _speechRate = MutableStateFlow(1.0f)
    val speechRate: StateFlow<Float> = _speechRate.asStateFlow()

    init {
        initAndroidTts()
    }

    fun setVoiceLanguage(language: AppVoiceLanguage) {
        VoiceLanguagePreferencesStore.setSelectedLanguage(context, language)
        _selectedLanguage.value = language
        _activeEngineLabel.value = "صوت Gemini • ${language.labelAr}"
    }

    fun getCurrentVoiceLanguage(): AppVoiceLanguage {
        val stored = VoiceLanguagePreferencesStore.getSelectedLanguage(context)
        if (_selectedLanguage.value != stored) {
            _selectedLanguage.value = stored
        }
        return stored
    }

    fun setVoiceGender(gender: FahimVoiceGender) {
        _voiceGender.value = gender
    }

    fun setSpeechRate(rate: Float) {
        _speechRate.value = rate.coerceIn(0.75f, 1.5f)
    }

    fun cycleSpeechRate(): Float {
        val next = when {
            _speechRate.value < 0.9f -> 1.0f
            _speechRate.value < 1.15f -> 1.25f
            _speechRate.value < 1.4f -> 1.5f
            else -> 0.75f
        }
        _speechRate.value = next
        return next
    }

    private fun initAndroidTts() {
        runCatching {
            tts = TextToSpeech(context.applicationContext) { status ->
                if (status == TextToSpeech.SUCCESS) {
                    isTtsReady = true
                    isTtsInitFailed = false
                } else {
                    isTtsReady = false
                    isTtsInitFailed = true
                }
            }
        }.onFailure {
            isTtsReady = false
            isTtsInitFailed = true
        }
    }

    /**
     * تشغيل نموذج صوتي قصير («اسمع نموذج») لأي لغة قبل اختيارها في الإعدادات.
     */
    fun previewVoiceSample(language: AppVoiceLanguage) {
        stop()
        playbackJob = scope.launch {
            _isSpeaking.value = true
            _previewingLanguage.value = language
            try {
                speakLiteralTextInternal(
                    literalText = language.sampleText,
                    language = language,
                    dialect = FahimDialect.EGYPTIAN,
                    gender = _voiceGender.value,
                    speed = 1.0f,
                    stepIndexForCallback = 0
                )
            } finally {
                _previewingLanguage.value = null
                _isSpeaking.value = false
            }
        }
    }

    fun speakLessonSteps(
        steps: List<WhiteboardStep>,
        dialect: FahimDialect,
        piperUrl: String = "",
        coquiUrl: String = "",
        voiceApiKey: String = "",
        gender: FahimVoiceGender = _voiceGender.value,
        speed: Float = _speechRate.value
    ) {
        stop()
        if (steps.isEmpty()) return

        _voiceGender.value = gender
        _speechRate.value = speed.coerceIn(0.75f, 1.5f)

        val effectivePiper = FahimConfig.resolvePiperTtsUrl(piperUrl)
        val effectiveCoqui = FahimConfig.resolveCoquiTtsUrl(coquiUrl)
        val activeLanguage = getCurrentVoiceLanguage()

        playbackJob = scope.launch {
            _isSpeaking.value = true
            try {
                for ((idx, step) in steps.withIndex()) {
                    _activeStepIndex.value = idx
                    // Send literal text as-is without altering wording
                    val literalSpeech = step.speechLine.ifBlank { step.displayArabicTitle() }.trim()
                    if (literalSpeech.isBlank()) {
                        delay(800L)
                        continue
                    }

                    val endpoint = effectivePiper.ifBlank { effectiveCoqui }
                    var playedViaCustomServer = false
                    if (endpoint.isNotBlank()) {
                        _activeEngineLabel.value = if (effectivePiper.isNotBlank()) "Piper TTS" else "Coqui TTS"
                        playedViaCustomServer = playRemoteTtsAndAwait(
                            endpoint = endpoint,
                            text = literalSpeech,
                            dialect = dialect,
                            gender = gender,
                            speed = _speechRate.value,
                            apiKey = voiceApiKey.ifBlank { FahimAiConfig.VOICE_TTS_API_KEY }
                        )
                    }

                    if (!playedViaCustomServer) {
                        speakLiteralTextInternal(
                            literalText = literalSpeech,
                            language = activeLanguage,
                            dialect = dialect,
                            gender = gender,
                            speed = _speechRate.value,
                            stepIndexForCallback = idx
                        )
                    }

                    delay((260L / _speechRate.value).toLong().coerceIn(150L, 420L))
                }
            } finally {
                _isSpeaking.value = false
            }
        }
    }

    /** false لما المستخدم يختار «صوت النظام الافتراضي» في شاشة الصوت. */
    @Volatile
    private var serverVoiceEnabled: Boolean = true

    fun setServerVoiceEnabled(enabled: Boolean) {
        serverVoiceEnabled = enabled
    }

    fun speakSingleText(
        text: String,
        dialect: FahimDialect = FahimDialect.EGYPTIAN,
        gender: FahimVoiceGender = _voiceGender.value,
        speed: Float = _speechRate.value,
        languageOverride: AppVoiceLanguage? = null,
        allowNetwork: Boolean = true
    ) {
        val literal = text.trim()
        if (literal.isBlank()) return
        stop()

        _voiceGender.value = gender
        _speechRate.value = speed.coerceIn(0.75f, 1.5f)
        val targetLang = languageOverride ?: getCurrentVoiceLanguage()

        playbackJob = scope.launch {
            _isSpeaking.value = true
            _activeStepIndex.value = 0
            try {
                speakLiteralTextInternal(
                    literalText = literal,
                    language = targetLang,
                    dialect = dialect,
                    gender = gender,
                    speed = _speechRate.value,
                    stepIndexForCallback = 0,
                    allowNetwork = allowNetwork
                )
            } finally {
                _isSpeaking.value = false
            }
        }
    }

    /**
     * يشغّل النص كاملًا بصوت واحد من أوله لآخره (لا تبديل للصوت داخل نفس الإجابة):
     * 1. تُولَّد الجملة الأولى — مع إعادة المحاولة على المسار الجيد — قبل بدء أي تشغيل، وهي التي تحدد صوت الإجابة كلها.
     * 2. إن فشلت الجملة الأولى بعد كل المحاولات، تتحول الإجابة كلها إلى صوت الجهاز قبل أن يبدأ الصوت، ويُسجَّل السبب.
     * 3. أثناء تشغيل كل جملة تُجهَّز الجملة التالية في الخلفية، فإعادة المحاولة تختبئ خلف الصوت الجاري.
     * 4. إذا فشلت جملة في منتصف الإجابة بعد كل المحاولات، تُسجَّل جملتها وسببها وتُتخطى وحدها، ويستمر باقي الإجابة بنفس الصوت.
     */

    /** بيشغّل ملف WAV من السيرفر ويستنى لحد ما يخلص (نفس أسلوب صوت الجهاز). */
    private suspend fun playWavAndAwait(file: java.io.File, speed: Float): Boolean =
        kotlinx.coroutines.suspendCancellableCoroutine { continuation ->
            var player: android.media.MediaPlayer? = null
            try {
                player = android.media.MediaPlayer().apply {
                    setDataSource(file.absolutePath)
                    prepare()
                    runCatching { playbackParams = playbackParams.setSpeed(speed.coerceIn(0.5f, 2f)) }
                    setOnCompletionListener {
                        if (continuation.isActive) continuation.resumeWith(Result.success(true))
                    }
                    setOnErrorListener { _, _, _ ->
                        if (continuation.isActive) continuation.resumeWith(Result.success(false))
                        true
                    }
                    start()
                }
            } catch (t: Throwable) {
                if (continuation.isActive) continuation.resumeWith(Result.success(false))
            }
            continuation.invokeOnCancellation {
                runCatching { player?.stop() }
                runCatching { player?.release() }
            }
        }

    private suspend fun speakLiteralTextInternal(
        literalText: String,
        language: AppVoiceLanguage,
        dialect: FahimDialect,
        gender: FahimVoiceGender,
        speed: Float,
        stepIndexForCallback: Int,
        allowNetwork: Boolean = true
    ) = coroutineScope {
        val sentenceChunks = neuralTtsClient.splitTextOnSentenceBoundaries(
            text = literalText,
            maxCharsPerRequest = EdgeNeuralTtsClient.MAX_CHARS_PER_TTS_REQUEST
        )
        if (sentenceChunks.isEmpty()) return@coroutineScope

        val includeStyleInstruction =
            (dialect == FahimDialect.EGYPTIAN || language != AppVoiceLanguage.ARABIC_EG)

        // 1) الجملة الأولى تقرر صوت الإجابة كلها.
        // كلمة قصيرة واحدة (زي كلمات شاشة النطق) مش محتاجة صوت الشبكة: محاولاتها
        // بتاخد لحد ٢٥ ثانية قبل ما ترجع لصوت الجهاز، والكلمة بتوصل بعد ما المستخدم
        // خلص. لو مش مسموح بالشبكة، صوت الجهاز على طول.
        val firstWav = if (!allowNetwork) null else synthesizeNeuralChunkWithRetries(
            text = sentenceChunks.first(),
            language = language,
            gender = gender,
            includeStyleInstruction = includeStyleInstruction,
            chunkIdx = 0,
            chunkCount = sentenceChunks.size
        )

        if (firstWav == null) {
            Log.w(
                VOICE_TAG,
                "Neural TTS unavailable for the whole answer; using device voice before playback starts " +
                    "(chunks=${sentenceChunks.size}, language=${language.code}, " +
                    "reason=${neuralTtsClient.lastFailureReason ?: "unknown"})"
            )
            // ٢) صوت السيرفر (achird) قبل صوت الجهاز — نفس صوت إنستنكت، ولو مش متاح بنكمّل
            //    بصوت الجهاز من غير أي رسالة خطأ للمستخدم.
            var serverChunksPlayed = 0
            if (serverVoiceEnabled) {
                for (chunk in sentenceChunks) {
                    val file = runCatching { ServerSpeech.synthesize(context, chunk) }.getOrNull() ?: break
                    if (playWavAndAwait(file, speed)) serverChunksPlayed++ else break
                }
            }
            if (serverChunksPlayed > 0) {
                _activeEngineLabel.value = "صوت السيرفر"
                Log.i(VOICE_TAG, "played $serverChunksPlayed chunk(s) from the server voice")
                return@coroutineScope
            }

            _activeEngineLabel.value = "صوت الجهاز المحلي (${language.labelAr})"
            var notifiedMissingDeviceVoice = false
            for ((chunkIdx, chunk) in sentenceChunks.withIndex()) {
                val ok = speakViaAndroidTtsAndAwait(
                    text = chunk,
                    language = language,
                    gender = gender,
                    speed = speed,
                    stepIdx = stepIndexForCallback * 100 + chunkIdx,
                    showMissingWarning = !notifiedMissingDeviceVoice
                )
                if (!ok) notifiedMissingDeviceVoice = true
            }
            return@coroutineScope
        }

        // 2) تجهيز الجملة التالية في الخلفية أثناء تشغيل الجملة الحالية.
        var prefetched: Deferred<Pair<File, String>?>? =
            if (sentenceChunks.size > 1) {
                async {
                    synthesizeNeuralChunkWithRetries(
                        text = sentenceChunks[1],
                        language = language,
                        gender = gender,
                        includeStyleInstruction = includeStyleInstruction,
                        chunkIdx = 1,
                        chunkCount = sentenceChunks.size
                    )
                }
            } else {
                null
            }

        var currentWav: Pair<File, String>? = firstWav
        for (chunkIdx in sentenceChunks.indices) {
            val wav = currentWav
            if (wav != null) {
                _activeEngineLabel.value = wav.second
                val played = playAudioFileAndAwait(wav.first, speed)
                if (!played) {
                    // ملف تالف أو مشغّل فشل: احذفه من الكاش حتى يُعاد توليده لاحقًا، ولا نغيّر الصوت داخل الإجابة.
                    runCatching { wav.first.delete() }
                    Log.w(
                        VOICE_TAG,
                        "Playback failed on chunk ${chunkIdx + 1}/${sentenceChunks.size}; kept the same voice and dropped the bad cached file"
                    )
                }
            } else {
                Log.w(
                    VOICE_TAG,
                    "Skipped audio for chunk ${chunkIdx + 1}/${sentenceChunks.size} to keep one voice for the answer " +
                        "(reason=${neuralTtsClient.lastFailureReason ?: "unknown"})"
                )
            }

            if (chunkIdx + 1 < sentenceChunks.size) {
                currentWav = prefetched?.await()
                val nextToPrefetch = chunkIdx + 2
                prefetched = if (nextToPrefetch < sentenceChunks.size) {
                    async {
                        synthesizeNeuralChunkWithRetries(
                            text = sentenceChunks[nextToPrefetch],
                            language = language,
                            gender = gender,
                            includeStyleInstruction = includeStyleInstruction,
                            chunkIdx = nextToPrefetch,
                            chunkCount = sentenceChunks.size
                        )
                    }
                } else {
                    null
                }
            }
        }
    }

    /**
     * محاولات متعددة على المسار الجيد قبل أي تفكير في البديل، مع تسجيل سبب كل فشل.
     * كاش الديسك يُرجع الملف فورًا عند وجوده، فالمحاولة الثانية بعد الفشل لا تكرر طلبًا ناجحًا.
     */
    private suspend fun synthesizeNeuralChunkWithRetries(
        text: String,
        language: AppVoiceLanguage,
        gender: FahimVoiceGender,
        includeStyleInstruction: Boolean,
        chunkIdx: Int,
        chunkCount: Int
    ): Pair<File, String>? {
        val startedAt = System.currentTimeMillis()
        for ((attempt, waitMs) in NEURAL_RETRY_DELAYS_MS.withIndex()) {
            if (waitMs > 0L) delay(waitMs)
            if (!currentCoroutineContext().isActive) return null
            if (attempt > 0 && System.currentTimeMillis() - startedAt > NEURAL_RETRY_TOTAL_BUDGET_MS) {
                Log.w(
                    VOICE_TAG,
                    "Neural TTS retry budget exhausted for chunk ${chunkIdx + 1}/$chunkCount " +
                        "after ${System.currentTimeMillis() - startedAt}ms"
                )
                return null
            }

            val result = neuralTtsClient.synthesizeChunkToWavFile(
                literalChunkText = text,
                language = language,
                gender = gender,
                includeStyleInstruction = includeStyleInstruction
            )
            if (result != null) {
                if (attempt > 0) {
                    Log.i(
                        VOICE_TAG,
                        "Neural TTS recovered on attempt ${attempt + 1} for chunk " +
                            "${chunkIdx + 1}/$chunkCount"
                    )
                }
                return result
            }
            Log.w(
                VOICE_TAG,
                "Neural TTS attempt ${attempt + 1}/${NEURAL_RETRY_DELAYS_MS.size} failed for chunk " +
                    "${chunkIdx + 1}/$chunkCount (len=${text.length}, " +
                    "reason=${neuralTtsClient.lastFailureReason ?: "unknown"})"
            )
        }
        return null
    }

    private suspend fun playRemoteTtsAndAwait(
        endpoint: String,
        text: String,
        dialect: FahimDialect,
        gender: FahimVoiceGender,
        speed: Float,
        apiKey: String
    ): Boolean {
        val tempFile = withContext(Dispatchers.IO) {
            runCatching {
                val json = JSONObject().apply {
                    put("text", text)
                    put("language", dialect.bcp47Tag)
                    put("dialect", dialect.name.lowercase())
                    put("gender", gender.name.lowercase())
                    put("speed", speed)
                }
                val builder = Request.Builder()
                    .url(endpoint)
                    .addHeader("Content-Type", "application/json")
                    .post(json.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
                if (apiKey.isNotBlank()) {
                    builder.addHeader("Authorization", "Bearer $apiKey")
                }
                httpClient.newCall(builder.build()).execute().use { resp ->
                    if (!resp.isSuccessful) return@runCatching null
                    val bytes = resp.body?.bytes() ?: return@runCatching null
                    if (bytes.size < 256) return@runCatching null
                    val f = File(context.cacheDir, "fahim_tts_${System.currentTimeMillis()}.wav")
                    f.writeBytes(bytes)
                    f
                }
            }.getOrNull()
        } ?: return false

        val ok = playAudioFileAndAwait(tempFile, speed)
        runCatching { tempFile.delete() }
        return ok
    }

    private suspend fun playAudioFileAndAwait(file: File, speed: Float = 1.0f): Boolean =
        suspendCancellableCoroutine { cont ->
            runCatching {
                releaseMediaPlayer()
                val mp = MediaPlayer().apply {
                    setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build()
                    )
                    setDataSource(file.absolutePath)
                    setOnCompletionListener {
                        releaseMediaPlayer()
                        if (cont.isActive) cont.resume(true)
                    }
                    setOnErrorListener { _, _, _ ->
                        releaseMediaPlayer()
                        if (cont.isActive) cont.resume(false)
                        true
                    }
                    prepare()
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && speed != 1.0f) {
                        runCatching {
                            playbackParams = PlaybackParams().setSpeed(speed.coerceIn(0.75f, 1.5f))
                        }
                    }
                    start()
                }
                mediaPlayer = mp
                cont.invokeOnCancellation { releaseMediaPlayer() }
            }.onFailure {
                releaseMediaPlayer()
                if (cont.isActive) cont.resume(false)
            }
        }

    /**
     * البديل المحلي عبر Android TextToSpeech بنفس اللغة المختارة.
     * إذا كانت اللغة غير متاحة على الجهاز، يعرض رسالة واضحة للمستخدم بدلًا من الصمت أو الكراش.
     */
    private suspend fun speakViaAndroidTtsAndAwait(
        text: String,
        language: AppVoiceLanguage,
        gender: FahimVoiceGender,
        speed: Float,
        stepIdx: Int,
        showMissingWarning: Boolean
    ): Boolean {
        // Wait briefly if TTS is still initializing
        if (!isTtsReady && !isTtsInitFailed) {
            var waited = 0L
            while (!isTtsReady && !isTtsInitFailed && waited < 1200L) {
                delay(100L)
                waited += 100L
            }
        }

        val engine = tts
        if (engine == null || !isTtsReady) {
            if (showMissingWarning) {
                notifyMissingDeviceLanguage(language)
            }
            return false
        }

        val isLanguageSupported = runCatching {
            configureAndroidTtsLanguage(engine, language, gender, speed)
        }.getOrDefault(false)

        if (!isLanguageSupported) {
            if (showMissingWarning) {
                notifyMissingDeviceLanguage(language)
            }
            return false
        }

        val utteranceId = "fahim_step_${stepIdx}_${System.currentTimeMillis()}"
        return suspendCancellableCoroutine { cont ->
            engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(id: String?) = Unit

                // بيشتغل من أندرويد 8: بيقول أول وآخر حرف للكلمة اللي بتتنطق دلوقتي.
                override fun onRangeStart(id: String?, start: Int, end: Int, frame: Int) {
                    if (id == utteranceId) _spokenWordRange.value = start until end
                }

                override fun onDone(id: String?) {
                    if (id == utteranceId) {
                        _spokenWordRange.value = null
                        if (cont.isActive) cont.resume(true)
                    }
                }

                @Deprecated("Deprecated in Java")
                override fun onError(id: String?) {
                    if (id == utteranceId) {
                        _spokenWordRange.value = null
                        if (cont.isActive) cont.resume(false)
                    }
                }
            })
            val params = Bundle().apply {
                putString(TextToSpeech.Engine.KEY_PARAM_UTTERANCE_ID, utteranceId)
            }
            val result = runCatching {
                engine.speak(text, TextToSpeech.QUEUE_FLUSH, params, utteranceId)
            }.getOrDefault(TextToSpeech.ERROR)

            if (result != TextToSpeech.SUCCESS) {
                if (showMissingWarning) {
                    notifyMissingDeviceLanguage(language)
                }
                if (cont.isActive) cont.resume(false)
            }
            cont.invokeOnCancellation { runCatching { engine.stop() } }
        }
    }

    private fun configureAndroidTtsLanguage(
        engine: TextToSpeech,
        language: AppVoiceLanguage,
        gender: FahimVoiceGender,
        speed: Float
    ): Boolean {
        val targetLocale = language.locale
        val targetLangCode = targetLocale.language.lowercase(Locale.US)
        val targetCountryCode = targetLocale.country.uppercase(Locale.US)

        val voices = runCatching { engine.voices.orEmpty() }.getOrDefault(emptySet())
        val matchingVoice = voices
            .filter { v ->
                v.locale.language.lowercase(Locale.US) == targetLangCode &&
                    !v.features.orEmpty().contains("notInstalled")
            }
            .sortedByDescending { v ->
                var score = 0
                if (targetCountryCode.isNotEmpty() && v.locale.country.equals(targetCountryCode, ignoreCase = true)) {
                    score += 10
                }
                if (!v.isNetworkConnectionRequired) score += 3
                if (v.quality >= 400) score += 4
                score
            }
            .firstOrNull()

        if (matchingVoice != null) {
            engine.voice = matchingVoice
            engine.setSpeechRate(speed.coerceIn(0.75f, 1.5f))
            engine.setPitch(gender.pitch)
            return true
        }

        val availability = engine.isLanguageAvailable(targetLocale)
        if (availability == TextToSpeech.LANG_MISSING_DATA || availability == TextToSpeech.LANG_NOT_SUPPORTED) {
            // For Arabic (ar-EG), check generic Arabic locale ("ar") before declaring missing
            if (targetLangCode == "ar") {
                val genericAr = Locale("ar")
                val genericAvail = engine.isLanguageAvailable(genericAr)
                if (genericAvail != TextToSpeech.LANG_MISSING_DATA && genericAvail != TextToSpeech.LANG_NOT_SUPPORTED) {
                    val res = engine.setLanguage(genericAr)
                    if (res != TextToSpeech.LANG_MISSING_DATA && res != TextToSpeech.LANG_NOT_SUPPORTED) {
                        engine.setSpeechRate(speed.coerceIn(0.75f, 1.5f))
                        engine.setPitch(gender.pitch)
                        return true
                    }
                }
            }
            return false
        }

        val setRes = engine.setLanguage(targetLocale)
        if (setRes == TextToSpeech.LANG_MISSING_DATA || setRes == TextToSpeech.LANG_NOT_SUPPORTED) {
            return false
        }

        engine.setSpeechRate(speed.coerceIn(0.75f, 1.5f))
        engine.setPitch(gender.pitch)
        return true
    }

    private fun notifyMissingDeviceLanguage(language: AppVoiceLanguage) {
        val message = language.missingDeviceVoiceMessageAr
        _lastVoiceWarningMessage.value = message
        scope.launch(Dispatchers.Main.immediate) {
            runCatching {
                Toast.makeText(context.applicationContext, message, Toast.LENGTH_LONG).show()
            }
        }
    }

    fun cleanMathForArabicSpeech(raw: String): String {
        return raw
            .replace("Area_shaded", "المساحة المظللة")
            .replace("Area_rect", "مساحة المستطيل")
            .replace("Area_circle", "مساحة الدائرة")
            .replace("R_eq", "المقاومة المكافئة")
            .replace("π", " باي ")
            .replace("×", " ضرب ")
            .replace("÷", " على ")
            .replace("=", " يساوي ")
            .replace("≈", " يساوي تقريبًا ")
            .replace("√", " الجذر التربيعي لـ ")
            .replace("²", " تربيع ")
            .replace("Ω", " أوم ")
            .replace("→", " يؤدي إلى ")
            .replace("←", " إذن ")
            .replace("|", " ، ")
            .replace(Regex("[*_`#]+"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private fun releaseMediaPlayer() {
        runCatching {
            mediaPlayer?.stop()
            mediaPlayer?.release()
        }
        mediaPlayer = null
    }

    fun stop() {
        playbackJob?.cancel()
        playbackJob = null
        releaseMediaPlayer()
        runCatching { tts?.stop() }
        _spokenWordRange.value = null
        _isSpeaking.value = false
        _previewingLanguage.value = null
        _activeStepIndex.value = -1
    }

    fun shutdown() {
        stop()
        runCatching { tts?.shutdown() }
        tts = null
    }

    companion object {
        private const val VOICE_TAG = "FahimVoice"

        /**
         * انتظار متزايد بين محاولات الصوت العصبي: ~13.5 ثانية إجمالًا على المسار الجيد
         * قبل أن يُعدّ الطلب فاشلًا فعلًا.
         */
        private val NEURAL_RETRY_DELAYS_MS = longArrayOf(0L, 700L, 1_800L, 4_000L, 7_000L)

        /** سقف زمني لكل جملة حتى لا يطول الصمت إذا كان الاتصال معلقًا. */
        private const val NEURAL_RETRY_TOTAL_BUDGET_MS = 25_000L

        @Volatile
        private var sharedInstance: FahimAudioEngine? = null

        fun getShared(context: Context): FahimAudioEngine {
            return sharedInstance ?: synchronized(this) {
                sharedInstance ?: FahimAudioEngine(context.applicationContext).also {
                    sharedInstance = it
                }
            }
        }
    }
}
