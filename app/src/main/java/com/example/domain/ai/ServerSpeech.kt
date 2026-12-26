package com.example.domain.ai

import android.content.Context
import android.media.MediaPlayer
import android.speech.tts.TextToSpeech
import android.speech.tts.Voice
import com.example.domain.server.ServerSessionStore
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.net.URLEncoder
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * صوت الشرح من سيرفر متعلم (`GET /tts?text=...&voice=achird`) — نفس توكن الجلسة
 * اللي بيستخدمه باقي التطبيق. لو السيرفر رجّع 503 أو الشبكة وقعت، بنرجع null
 * وبنسيب المكان اللي بينادي يكمّل بصوت الجهاز من غير أي رسالة خطأ للمستخدم.
 */
object ServerSpeech {
    const val SERVER_VOICE_ID = "server"
    const val SERVER_VOICE_NAME = "achird"
    const val MAX_CHARS_PER_REQUEST = 1000

    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .build()

    @Volatile
    private var blockedUntilMillis = 0L

    /** بيقسّم النص على حدود الجمل لحد ١٠٠٠ حرف للطلب الواحد. */
    fun splitText(text: String, maxChars: Int = MAX_CHARS_PER_REQUEST): List<String> {
        val clean = text.trim()
        if (clean.isEmpty()) return emptyList()
        if (clean.length <= maxChars) return listOf(clean)
        val chunks = mutableListOf<String>()
        val sentence = StringBuilder()
        val sentences = clean.split(Regex("(?<=[.!؟?،؛:])\\s+"))
        for (part in sentences) {
            if (part.length > maxChars) {
                // جملة واحدة أطول من الحد: بنقطعها على مسافات
                if (sentence.isNotEmpty()) {
                    chunks += sentence.toString()
                    sentence.clear()
                }
                var rest = part
                while (rest.length > maxChars) {
                    val cut = rest.lastIndexOf(' ', maxChars).takeIf { it > maxChars / 2 } ?: maxChars
                    chunks += rest.substring(0, cut)
                    rest = rest.substring(cut).trimStart()
                }
                if (rest.isNotEmpty()) sentence.append(rest)
                continue
            }
            if (sentence.length + part.length + 1 > maxChars) {
                chunks += sentence.toString()
                sentence.clear()
            }
            if (sentence.isNotEmpty()) sentence.append(' ')
            sentence.append(part)
        }
        if (sentence.isNotEmpty()) chunks += sentence.toString()
        return chunks.filter { it.isNotBlank() }
    }

    fun isBlocked(): Boolean = System.currentTimeMillis() < blockedUntilMillis

    /**
     * بيرجّع ملف WAV من السيرفر، أو null لو السيرفر مش متاح (503 / شبكة / مفيش توكن).
     * مفيش retry هنا: احترام retry_after معناه مانحاولش تاني قبل الوقت اللي قال عليه.
     */
    suspend fun synthesize(context: Context, text: String, voice: String = SERVER_VOICE_NAME): File? =
        withContext(Dispatchers.IO) {
            if (text.isBlank()) return@withContext null
            if (isBlocked()) return@withContext null

            val base = com.example.BuildConfig.SERVER_BASE_URL.trim().trimEnd('/')
            if (base.isBlank()) return@withContext null

            val cacheDir = File(context.cacheDir, "tts").apply { mkdirs() }
            val cacheFile = File(cacheDir, cacheKey(text, voice) + ".wav")
            if (cacheFile.exists() && cacheFile.length() > 1024) return@withContext cacheFile

            val token = runCatching {
                ServerSessionStore.ensure(base) {
                    FirebaseAuth.getInstance().currentUser?.getIdToken(false)?.await()?.token
                }
            }.getOrNull()?.takeIf { it.isNotBlank() }
                ?: com.example.BuildConfig.SERVER_TOKEN.takeIf { it.isNotBlank() }
                ?: run {
                    android.util.Log.i(TTS_LOG, "tts skipped: no session token")
                    return@withContext null
                }

            val encoded = URLEncoder.encode(text.take(MAX_CHARS_PER_REQUEST), "UTF-8")
            val request = Request.Builder()
                .url("$base/tts?text=$encoded&voice=$voice")
                .header("Authorization", "Bearer $token")
                .get()
                .build()

            try {
                client.newCall(request).execute().use { response ->
                    if (response.code == 503) {
                        val body = response.body?.string().orEmpty()
                        val retryAfter = runCatching {
                            JSONObject(body).optInt("retry_after", 60)
                        }.getOrDefault(60).coerceIn(5, 3600)
                        blockedUntilMillis = System.currentTimeMillis() + retryAfter * 1000L
                        return@withContext null
                    }
                    if (!response.isSuccessful) {
                        val body = runCatching { response.body?.string().orEmpty().take(200) }.getOrDefault("")
                        android.util.Log.i(TTS_LOG, "tts http=${response.code} body=$body")
                        return@withContext null
                    }
                    val bytes = response.body?.bytes() ?: return@withContext null
                    if (bytes.size < 1024) {
                        android.util.Log.i(TTS_LOG, "tts body too small: ${bytes.size} bytes")
                        return@withContext null
                    }
                    cacheFile.writeBytes(bytes)
                    android.util.Log.i(TTS_LOG, "tts ok bytes=${bytes.size} voice=$voice")
                    cacheFile
                }
            } catch (t: Throwable) {
                android.util.Log.i(TTS_LOG, "tts error ${t.javaClass.simpleName}: ${t.message}")
                null
            }
        }

    private const val TTS_LOG = "ServerSpeech"

    private fun cacheKey(text: String, voice: String): String {
        val digest = MessageDigest.getInstance("MD5").digest("$voice|$text".toByteArray())
        return digest.joinToString("") { "%02x".format(it) }
    }
}

/**
 * الواجهة اللي الشاشات بتنادي عليها: بيجرّب صوت السيرفر الأول، ولو مش متاح
 * بيكمّل بصوت الجهاز من غير ما المستخدم يشوف أي رسالة خطأ.
 */
object AppSpeaker {
    /** اختيار المستخدم «صوت النظام الافتراضي» — يعني من غير السيرفر خالص. */
    const val DEVICE_ONLY = "device"

    /** بيتحكم فيه اختيار المستخدم في شاشة «الصوت»؛ افتراضيًا السيرفر شغال. */
    @Volatile
    var serverEnabled: Boolean = true

    private var player: MediaPlayer? = null
    private var deviceTts: TextToSpeech? = null
    private var deviceReady = false

    fun deviceVoices(context: Context, onReady: (List<Voice>) -> Unit) {
        val engine = ensureDeviceEngine(context) {
            val voices = runCatching {
                (deviceTts?.voices ?: emptySet<Voice>())
                    .filter { it.locale.language.equals("ar", ignoreCase = true) }
                    .sortedWith(compareByDescending<Voice> { it.quality }.thenBy { it.name })
            }.getOrDefault(emptyList())
            onReady(voices)
        }
        if (engine != null && deviceReady) {
            onReady(
                runCatching {
                    (deviceTts?.voices ?: emptySet<Voice>())
                        .filter { it.locale.language.equals("ar", ignoreCase = true) }
                        .sortedWith(compareByDescending<Voice> { it.quality }.thenBy { it.name })
                }.getOrDefault(emptyList())
            )
        }
    }

    private fun ensureDeviceEngine(context: Context, onReady: () -> Unit): TextToSpeech? {
        if (deviceTts != null) return deviceTts
        val engine = TextToSpeech(context.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                deviceReady = true
                onReady()
            }
        }
        deviceTts = engine
        return engine
    }

    /**
     * بينطق النص: السيرفر الأول (لو الخيار «server»)، وبعده صوت الجهاز.
     * rate = سرعة القراءة (0.5..2.0).
     */
    suspend fun speak(
        context: Context,
        text: String,
        voiceOption: String,
        rate: Float = 1f
    ) {
        if (text.isBlank()) return
        stop()
        android.util.Log.i(
            "ServerSpeech",
            "speak voiceOption=$voiceOption serverEnabled=$serverEnabled chars=${text.length}"
        )
        val useServer = serverEnabled && voiceOption != DEVICE_ONLY &&
            (voiceOption == ServerSpeech.SERVER_VOICE_ID || voiceOption.isBlank())
        if (useServer) {
            val chunks = ServerSpeech.splitText(text)
            var playedAny = false
            for (chunk in chunks) {
                val file = ServerSpeech.synthesize(context, chunk)
                if (file == null) break
                playedAny = true
                playFile(file, rate)
            }
            if (playedAny) return
        }
        speakWithDevice(context, text, voiceOption, rate)
    }

    private fun playFile(file: File, rate: Float) {
        runCatching {
            player?.release()
            val mp = MediaPlayer()
            mp.setDataSource(file.absolutePath)
            mp.prepare()
            runCatching {
                mp.playbackParams = mp.playbackParams.setSpeed(rate.coerceIn(0.5f, 2f))
            }
            mp.start()
            player = mp
        }
    }

    private fun speakWithDevice(context: Context, text: String, voiceOption: String, rate: Float) {
        val engine = ensureDeviceEngine(context) {}
        if (engine == null) return
        runCatching {
            val wanted = engine.voices?.firstOrNull { it.name == voiceOption }
            if (wanted != null) engine.voice = wanted
            engine.setSpeechRate(rate.coerceIn(0.5f, 2f))
            // النص الإنجليزي يتقرا بصوت إنجليزي، والعربي بصوت عربي.
            val hasArabic = text.any { it in '\u0600'..'\u06FF' }
            engine.setLanguage(if (hasArabic) Locale("ar") else Locale.US)
            engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, "mutallim_${System.currentTimeMillis()}")
        }
    }

    fun stop() {
        runCatching { player?.stop() }
        runCatching { player?.release() }
        player = null
        runCatching { deviceTts?.stop() }
    }
}
