package com.example.domain.ai

import android.content.Context
import android.util.Base64
import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.PublicPreviewAPI
import com.google.firebase.ai.type.ResponseModality
import com.google.firebase.ai.type.SpeechConfig
import com.google.firebase.ai.type.Voice
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.GenerativeBackend
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import java.io.File
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.TimeUnit

private const val TTS_TAG = "FirebaseAiTts"

/**
 * لغات الصوت الثلاث المعتمدة في الإعدادات وفي كل مكان يتحدث فيه التطبيق:
 * 1. العربية (المصرية) — افتراضي (ar-EG)
 * 2. الإنجليزية (en-US)
 * 3. الفرنسية (fr-FR)
 */
enum class AppVoiceLanguage(
    val code: String,
    val labelAr: String,
    val labelEn: String,
    val defaultVoiceName: String,
    val femaleVoiceName: String,
    val sampleText: String,
    val styleInstruction: String,
    val missingDeviceVoiceMessageAr: String,
    val locale: Locale
) {
    ARABIC_EG(
        code = "ar-EG",
        labelAr = "العربية (المصرية)",
        labelEn = "Arabic (Egyptian)",
        defaultVoiceName = "Puck",
        femaleVoiceName = "Aoede",
        sampleText = "أهلًا بيك في تطبيق متعلم، أنا جاهز أشرحلك أي درس باللهجة المصرية ببساطة ووضوح.",
        styleInstruction = "اقرأ النص حرفيًا كما هو بنبرة مصرية طبيعية وواضحة دون تغيير أو إعادة صياغة أي كلمة.",
        missingDeviceVoiceMessageAr = "صوت العربية مش متاح على الجهاز",
        locale = Locale("ar", "EG")
    ),
    ENGLISH(
        code = "en-US",
        labelAr = "الإنجليزية",
        labelEn = "English",
        defaultVoiceName = "Puck",
        femaleVoiceName = "Aoede",
        sampleText = "Welcome! I am ready to read and explain your lessons clearly.",
        styleInstruction = "Read the text literally as-is with a natural, clear English tone.",
        missingDeviceVoiceMessageAr = "صوت الإنجليزية مش متاح على الجهاز",
        locale = Locale.US
    ),
    FRENCH(
        code = "fr-FR",
        labelAr = "الفرنسية",
        labelEn = "French",
        defaultVoiceName = "Puck",
        femaleVoiceName = "Aoede",
        sampleText = "Bonjour ! Je suis prêt à lire et expliquer vos leçons clairement.",
        styleInstruction = "Lisez le texte littéralement tel quel avec un ton français naturel et clair.",
        missingDeviceVoiceMessageAr = "صوت الفرنسية مش متاح على الجهاز",
        locale = Locale.FRANCE
    );

    fun resolveVoiceName(gender: FahimVoiceGender = FahimVoiceGender.MALE): String =
        if (gender == FahimVoiceGender.FEMALE) femaleVoiceName else defaultVoiceName

    companion object {
        val DEFAULT = ARABIC_EG

        fun fromCodeOrName(raw: String?): AppVoiceLanguage {
            val clean = raw?.trim().orEmpty()
            if (clean.isEmpty()) return DEFAULT
            return entries.firstOrNull {
                it.code.equals(clean, ignoreCase = true) ||
                    it.name.equals(clean, ignoreCase = true)
            } ?: when {
                clean.startsWith("en", ignoreCase = true) -> ENGLISH
                clean.startsWith("fr", ignoreCase = true) -> FRENCH
                else -> ARABIC_EG
            }
        }
    }
}

/**
 * مخزن سريع ومباشر لاختيار لغة الصوت بحيث يكون متاحًا فورًا في جميع الشاشات والمحركات الصوتية.
 */
object VoiceLanguagePreferencesStore {
    private const val PREFS_NAME = "mutallim_voice_tts_prefs"
    private const val KEY_VOICE_LANGUAGE_CODE = "selected_voice_language_code"

    fun getSelectedLanguage(context: Context): AppVoiceLanguage {
        val raw = runCatching {
            context.applicationContext
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getString(KEY_VOICE_LANGUAGE_CODE, AppVoiceLanguage.DEFAULT.code)
        }.getOrNull()
        return AppVoiceLanguage.fromCodeOrName(raw)
    }

    fun setSelectedLanguage(context: Context, language: AppVoiceLanguage) {
        runCatching {
            context.applicationContext
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_VOICE_LANGUAGE_CODE, language.code)
                .apply()
        }
    }
}

/**
 * محرك الأصوات الحقيقية عبر Firebase AI Logic (`Firebase.ai.generativeModel`)
 * مع موديل الصوت `gemini-3.8-flash-lite-tts` بدون أي مفتاح API أو BuildConfig أو .env:
 * - يستقبل مخرج WAV كامل (24kHz mono 16-bit بـ RIFF header: base64 -> bytes -> ملف .wav) بدون أي تحويل كونتينر.
 * - يرسل النص حرفيًا كما هو مع style instruction اختياري للنبرة المصرية.
 * - يقسم النصوص الطويلة على حدود الجمل بحد أقصى لطول الطلب.
 * - يحفظ ملفات الـ WAV على الديسك بمفتاح SHA-256(text + language + voice) ويشغلها من الكاش فورًا عند توفرها.
 */
class EdgeNeuralTtsClient(
    private val context: Context,
    @Suppress("UNUSED_PARAMETER")
    private val httpClient: OkHttpClient = defaultClient()
) {

    data class NeuralVoiceProfile(
        val shortName: String,
        val displayLabelAr: String
    )

    /**
     * سبب آخر فشل في توليد الصوت (مهلة، حصة، App Check، بدون رد)، يُكتب في السجل
     * حتى يُعرف سبب التحول لصوت الجهاز بدل تخمينه.
     */
    @Volatile
    var lastFailureReason: String? = null
        private set

    fun resolveVoice(dialect: FahimDialect, gender: FahimVoiceGender): NeuralVoiceProfile {
        val selectedLang = VoiceLanguagePreferencesStore.getSelectedLanguage(context)
        return resolveVoiceForLanguage(selectedLang, dialect, gender)
    }

    fun resolveVoiceForLanguage(
        language: AppVoiceLanguage,
        dialect: FahimDialect = FahimDialect.EGYPTIAN,
        gender: FahimVoiceGender = FahimVoiceGender.MALE
    ): NeuralVoiceProfile {
        val voiceName = language.resolveVoiceName(gender)
        val label = when (language) {
            AppVoiceLanguage.ARABIC_EG -> "صوت Gemini الحقيقي • ${language.labelAr} (${dialect.labelAr})"
            AppVoiceLanguage.ENGLISH -> "صوت Gemini الحقيقي • ${language.labelAr}"
            AppVoiceLanguage.FRENCH -> "صوت Gemini الحقيقي • ${language.labelAr}"
        }
        return NeuralVoiceProfile(voiceName, label)
    }

    /**
     * تقسيم النص الطويل على حدود الجمل بحد أقصى لطول الطلب مع الحفاظ على النص حرفيًا كما هو.
     */
    fun splitTextOnSentenceBoundaries(
        text: String,
        maxCharsPerRequest: Int = MAX_CHARS_PER_TTS_REQUEST
    ): List<String> {
        val literal = text.trim()
        if (literal.isEmpty()) return emptyList()
        if (literal.length <= maxCharsPerRequest) return listOf(literal)

        val sentences = literal
            .split(SENTENCE_BOUNDARY_REGEX)
            .map { it.trim() }
            .filter { it.isNotEmpty() }

        val chunks = mutableListOf<String>()
        val current = StringBuilder()

        for (sentence in sentences) {
            if (sentence.length > maxCharsPerRequest) {
                if (current.isNotEmpty()) {
                    chunks += current.toString()
                    current.clear()
                }
                chunks += splitLongSentenceOnClauses(sentence, maxCharsPerRequest)
                continue
            }

            val separator = if (current.isEmpty()) "" else " "
            if (current.isNotEmpty() && current.length + separator.length + sentence.length > maxCharsPerRequest) {
                chunks += current.toString()
                current.clear()
            }
            if (current.isNotEmpty()) current.append(' ')
            current.append(sentence)
        }

        if (current.isNotEmpty()) {
            chunks += current.toString()
        }

        return chunks.ifEmpty { listOf(literal) }
    }

    private fun splitLongSentenceOnClauses(sentence: String, maxLen: Int): List<String> {
        val clauses = sentence
            .split(CLAUSE_BOUNDARY_REGEX)
            .map { it.trim() }
            .filter { it.isNotEmpty() }

        val result = mutableListOf<String>()
        val current = StringBuilder()

        for (clause in clauses) {
            if (clause.length > maxLen) {
                if (current.isNotEmpty()) {
                    result += current.toString()
                    current.clear()
                }
                val words = clause.split(Regex("\\s+")).filter { it.isNotEmpty() }
                for (word in words) {
                    if (current.isNotEmpty() && current.length + 1 + word.length > maxLen) {
                        result += current.toString()
                        current.clear()
                    }
                    if (current.isNotEmpty()) current.append(' ')
                    current.append(word)
                }
                continue
            }

            if (current.isNotEmpty() && current.length + 1 + clause.length > maxLen) {
                result += current.toString()
                current.clear()
            }
            if (current.isNotEmpty()) current.append(' ')
            current.append(clause)
        }

        if (current.isNotEmpty()) {
            result += current.toString()
        }
        return result
    }

    /**
     * يحسب مفتاح الكاش: SHA-256(text + language + voice)
     */
    fun computeWavCacheKey(text: String, languageCode: String, voiceName: String): String {
        return sha256Hex(text + languageCode + voiceName)
    }

    fun getCachedWavFile(text: String, languageCode: String, voiceName: String): File {
        val cacheKey = computeWavCacheKey(text, languageCode, voiceName)
        val cacheDir = File(context.cacheDir, WAV_CACHE_DIR_NAME).apply { mkdirs() }
        return File(cacheDir, "tts_$cacheKey.wav")
    }

    /**
     * توليد أو استرجاع ملف WAV كامل (24kHz mono 16-bit بـ RIFF header) لجملة واحدة
     * عبر Firebase AI Logic (`Firebase.ai.generativeModel`) مع الموديل `gemini-3.8-flash-lite-tts`.
     */
    suspend fun synthesizeChunkToWavFile(
        literalChunkText: String,
        language: AppVoiceLanguage = VoiceLanguagePreferencesStore.getSelectedLanguage(context),
        gender: FahimVoiceGender = FahimVoiceGender.MALE,
        includeStyleInstruction: Boolean = true
    ): Pair<File, String>? = withContext(Dispatchers.IO) {
        val textAsIs = literalChunkText.trim()
        if (textAsIs.isEmpty()) {
            lastFailureReason = "empty_text"
            return@withContext null
        }

        val voiceName = language.resolveVoiceName(gender)
        val cachedFile = getCachedWavFile(textAsIs, language.code, voiceName)
        val displayLabel = "صوت Gemini • ${language.labelAr}"

        // 1. Check on-disk WAV cache first: if present, return immediately without network call
        if (cachedFile.exists() && cachedFile.length() > 44L) {
            lastFailureReason = null
            return@withContext cachedFile to displayLabel
        }

        // 2. Verify FirebaseApp is initialized
        val isFirebaseReady = runCatching { FirebaseApp.getInstance() != null }.getOrDefault(false)
        if (!isFirebaseReady) {
            lastFailureReason = "firebase_not_initialized"
            Log.w(TTS_TAG, "FirebaseApp is not initialized; skipping Firebase AI TTS.")
            return@withContext null
        }

        // 3. Call Firebase.ai(backend = GenerativeBackend.googleAI()).generativeModel("gemini-3.8-flash-lite-tts") without any API key
        lastFailureReason = null
        val wavBytes = synthesizeViaFirebaseAiLogic(
            literalText = textAsIs,
            language = language,
            voiceName = voiceName,
            includeStyleInstruction = includeStyleInstruction
        )

        if (wavBytes != null && wavBytes.size > 44) {
            runCatching {
                cachedFile.writeBytes(wavBytes)
            }.onFailure { e ->
                Log.w(TTS_TAG, "Failed writing WAV cache file: ${e.message}")
            }
            if (cachedFile.exists() && cachedFile.length() > 44L) {
                lastFailureReason = null
                return@withContext cachedFile to displayLabel
            }
        }

        if (lastFailureReason == null) {
            lastFailureReason = "no_audio_returned"
        }
        Log.w(TTS_TAG, "TTS produced no usable audio (reason=$lastFailureReason, len=${textAsIs.length})")
        null
    }

    /**
     * واجهة متوافقة مع الاستدعاءات السابقة، تُرجع ملف WAV من كاش أو من `gemini-3.8-flash-lite-tts`.
     */
    suspend fun synthesizeToMp3File(
        text: String,
        dialect: FahimDialect,
        gender: FahimVoiceGender,
        @Suppress("UNUSED_PARAMETER")
        speed: Float = 1.0f
    ): Pair<File, String>? {
        val selectedLang = VoiceLanguagePreferencesStore.getSelectedLanguage(context)
        return synthesizeChunkToWavFile(
            literalChunkText = text,
            language = selectedLang,
            gender = gender,
            includeStyleInstruction = (dialect == FahimDialect.EGYPTIAN || selectedLang != AppVoiceLanguage.ARABIC_EG)
        )
    }

    @OptIn(PublicPreviewAPI::class)
    private suspend fun synthesizeViaFirebaseAiLogic(
        literalText: String,
        language: AppVoiceLanguage,
        voiceName: String,
        includeStyleInstruction: Boolean
    ): ByteArray? {
        val startedAt = System.currentTimeMillis()
        val bytes = withTimeoutOrNull(TTS_REQUEST_TIMEOUT_MS) {
            try {
                val config = generationConfig {
                    responseModalities = listOf(ResponseModality.AUDIO)
                    speechConfig = SpeechConfig(
                        voice = Voice(voiceName),
                        languageCode = language.code
                    )
                }
                val sysInstruction = if (includeStyleInstruction && language.styleInstruction.isNotBlank()) {
                    content { text(language.styleInstruction) }
                } else {
                    null
                }
                val model = Firebase.ai(backend = GenerativeBackend.googleAI()).generativeModel(
                    modelName = TTS_MODEL_NAME,
                    generationConfig = config,
                    systemInstruction = sysInstruction
                )

                // Send the text literally as-is
                val response = model.generateContent(literalText)

                // Extract WAV bytes (base64 -> bytes -> .wav file without any container conversion)
                val inlineBytes = response.inlineDataParts.firstOrNull()?.inlineData
                if (inlineBytes != null && inlineBytes.isNotEmpty()) {
                    return@withTimeoutOrNull inlineBytes
                }

                // If returned as base64 string inside a text part, decode base64 -> bytes directly
                val textPayload = runCatching { response.text?.trim() }.getOrNull()
                if (!textPayload.isNullOrBlank()) {
                    val decoded = runCatching {
                        Base64.decode(textPayload, Base64.DEFAULT)
                    }.getOrNull()
                    if (decoded != null && decoded.size > 44) {
                        return@withTimeoutOrNull decoded
                    }
                }

                null
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                lastFailureReason = e.message?.take(200) ?: e::class.java.simpleName
                Log.w(TTS_TAG, "Firebase AI Logic TTS ($TTS_MODEL_NAME) call failed: ${e.message}")
                null
            }
        }

        if (bytes == null && lastFailureReason == null) {
            lastFailureReason = "timeout_${TTS_REQUEST_TIMEOUT_MS}ms"
            Log.w(
                TTS_TAG,
                "محرك الذكاء الاصطناعي TTS ($TTS_MODEL_NAME) timed out after " +
                    "${System.currentTimeMillis() - startedAt}ms (limit ${TTS_REQUEST_TIMEOUT_MS}ms, len=${literalText.length})"
            )
        }
        return bytes
    }

    private fun sha256Hex(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    companion object {
        const val TTS_MODEL_NAME = "gemini-3.8-flash-lite-tts"
        const val MAX_CHARS_PER_TTS_REQUEST = 320
        private const val TTS_REQUEST_TIMEOUT_MS = 20_000L
        private const val WAV_CACHE_DIR_NAME = "firebase_ai_tts_wav"

        private val SENTENCE_BOUNDARY_REGEX = Regex("(?<=[.!؟?۔\\n؛;])\\s+")
        private val CLAUSE_BOUNDARY_REGEX = Regex("(?<=[،,:])\\s+")

        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .writeTimeout(10, TimeUnit.SECONDS)
            .build()
    }
}
