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
     * توليد أو استرجاع ملف WAV كامل لجملة واحدة من سيرفر المستخدم (/tts).
     * المسار المباشر لجوجل من الجهاز اتشال من الصوت.
     */
    suspend fun synthesizeChunkToWavFile(
        literalChunkText: String,
        language: AppVoiceLanguage = VoiceLanguagePreferencesStore.getSelectedLanguage(context),
        gender: FahimVoiceGender = FahimVoiceGender.MALE,
        includeStyleInstruction: Boolean = true
    ): Pair<File, String>? {
        // مسار واحد للصوت: سيرفر المستخدم (/tts). مفيش أي نداء مباشر لجوجل من الجهاز.
        // لو السيرفر مش متاح بيرجع null، واللي بينادي بيستعمل صوت الجهاز.
        val textAsIs = literalChunkText.trim()
        if (textAsIs.isEmpty()) {
            lastFailureReason = "empty_text"
            return null
        }
        val file = runCatching { ServerSpeech.synthesize(context, textAsIs) }.getOrNull()
        if (file == null) {
            lastFailureReason = "server_unavailable"
            return null
        }
        lastFailureReason = null
        return file to "صوت السيرفر"
    }

    /**
     * واجهة متوافقة مع الاستدعاءات السابقة، تُرجع ملف WAV من السيرفر (أو null لو مش متاح).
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
