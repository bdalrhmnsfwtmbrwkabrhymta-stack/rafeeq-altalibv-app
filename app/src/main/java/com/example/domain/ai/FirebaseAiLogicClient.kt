package com.example.domain.ai

import android.graphics.BitmapFactory
import android.util.Base64
import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import com.google.firebase.ai.type.GenerativeBackend
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

private const val TAG = "FirebaseAiLogicClient"
private const val PRIMARY_TIMEOUT_MS = 10_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded"
)

enum class AiConnectionStatus(val labelAr: String, val isConnected: Boolean) {
    READY("متصل عبر Gemini AI", true),
    GENERATING("فهيم يفكر ويكتب الآن...", true),
    RECONNECTING("جارٍ التبديل للنموذج الاحتياطي...", true),
    ERROR("تعذر الاتصال بـ Gemini AI", false)
}

data class FirebaseAiTextOutput(
    val text: String,
    val modelUsed: String
)

/**
 * عميل الذكاء الاصطناعي الحقيقي عبر Firebase AI Logic SDK (`com.google.firebase:firebase-ai`):
 * - النموذج الأساسي: `gemini-4-hydrogen` مع `ThinkingLevel.LOW` ومهلة 25 ثانية.
 * - النموذج الاحتياطي التلقائي (عند انقطاع مؤقت / 429 / 503 / timeout فقط): `gemini-3.5-flash-lite` مع `ThinkingLevel.MINIMAL` ومهلة 35 ثانية.
 * - يدعم البث الحي `generateContentStream()` والـ Structured Output (`responseSchema`) والصور (Multimodal).
 * - لا يعيد أي إجابات وهمية أو بديلة عند الفشل؛ يرفع الخطأ الحقيقي مترجمًا بوضوح بالعربية.
 */
object FirebaseAiLogicClient {

    const val PRIMARY_MODEL = "gemini-4-hydrogen"
    const val FALLBACK_MODEL = "gemini-3.5-flash-lite"
    const val DEFAULT_MODEL = PRIMARY_MODEL
    val FALLBACK_MODELS = listOf(PRIMARY_MODEL, FALLBACK_MODEL)

    private val _connectionStatus = MutableStateFlow(AiConnectionStatus.READY)
    val connectionStatus: StateFlow<AiConnectionStatus> = _connectionStatus.asStateFlow()

    private val _lastUsedModel = MutableStateFlow(PRIMARY_MODEL)
    val lastUsedModel: StateFlow<String> = _lastUsedModel.asStateFlow()

    fun isAvailable(): Boolean = runCatching {
        FirebaseApp.getInstance() != null
    }.getOrDefault(false)

    private fun resolveThinkingLevel(modelName: String): ThinkingLevel = when (modelName) {
        FALLBACK_MODEL -> ThinkingLevel.MINIMAL
        else -> ThinkingLevel.LOW
    }

    private fun buildModel(
        modelName: String,
        systemInstruction: String,
        temperature: Float,
        responseMimeType: String?,
        responseSchema: Schema?,
        maxOutputTokens: Int,
        thinkingLevelOverride: ThinkingLevel? = null
    ): GenerativeModel {
        val level = thinkingLevelOverride ?: resolveThinkingLevel(modelName)
        val config = generationConfig {
            this.temperature = temperature
            this.maxOutputTokens = maxOutputTokens
            this.thinkingConfig = thinkingConfig {
                this.thinkingLevel = level
            }
            if (!responseMimeType.isNullOrBlank()) {
                this.responseMimeType = responseMimeType
            }
            if (responseSchema != null) {
                this.responseMimeType = "application/json"
                this.responseSchema = responseSchema
            }
        }
        val sysContent = systemInstruction.takeIf { it.isNotBlank() }?.let {
            content { text(it) }
        }
        return Firebase.ai(backend = GenerativeBackend.googleAI()).generativeModel(
            modelName = modelName,
            generationConfig = config,
            systemInstruction = sysContent
        )
    }

    private fun isTransientAiFailure(e: Throwable): Boolean {
        if (e is TimeoutCancellationException || e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    suspend fun generateTextWithMetadata(
        prompt: String,
        systemInstruction: String = "",
        imageBytesBase64: String? = null,
        chatHistory: List<Pair<Boolean, String>> = emptyList(),
        temperature: Float = 0.25f,
        responseMimeType: String? = null,
        responseSchema: Schema? = null,
        maxOutputTokens: Int = 4096,
        modelName: String = PRIMARY_MODEL,
        // مستوى التفكير بيحدد زمن أول توكن: MINIMAL أسرع بكتير من LOW.
        thinkingLevel: ThinkingLevel? = null
    ): Result<FirebaseAiTextOutput> = withContext(Dispatchers.IO) {
        if (!isAvailable()) {
            _connectionStatus.value = AiConnectionStatus.ERROR
            return@withContext Result.failure(
                IllegalStateException("لم يتم تهيئة محرك الذكاء الاصطناعي على هذا الجهاز.")
            )
        }

        val bitmap = imageBytesBase64
            ?.takeIf { it.isNotBlank() }
            ?.let { b64 ->
                runCatching {
                    val bytes = Base64.decode(b64, Base64.DEFAULT)
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                }.getOrNull()
            }

        val primaryName = modelName.takeIf { it in FALLBACK_MODELS } ?: PRIMARY_MODEL
        val secondaryName = if (primaryName == PRIMARY_MODEL) FALLBACK_MODEL else null

        suspend fun runStreamingAttempt(targetModelName: String, timeoutMs: Long): String {
            val model = buildModel(
                modelName = targetModelName,
                systemInstruction = systemInstruction,
                temperature = temperature,
                responseMimeType = responseMimeType,
                responseSchema = responseSchema,
                maxOutputTokens = maxOutputTokens,
                thinkingLevelOverride = thinkingLevel
            )
            return withTimeout(timeoutMs) {
                val accumulated = StringBuilder()
                if (chatHistory.isNotEmpty() && bitmap == null && responseSchema == null && responseMimeType.isNullOrBlank()) {
                    val mappedHistory = chatHistory
                        .filter { it.second.isNotBlank() }
                        .map { (isUser, msg) ->
                            content(role = if (isUser) "user" else "model") { text(msg) }
                        }
                    val chat = model.startChat(history = mappedHistory)
                    chat.sendMessageStream(prompt).collect { chunk ->
                        val delta = chunk.text
                        if (!delta.isNullOrEmpty()) accumulated.append(delta)
                    }
                } else {
                    val inputContent = content {
                        if (bitmap != null) {
                            image(bitmap)
                        }
                        if (chatHistory.isNotEmpty()) {
                            val recentContext = chatHistory.takeLast(4).joinToString("\n") { (isUser, msg) ->
                                val speaker = if (isUser) "الطالب" else "فهيم"
                                "$speaker: ${msg.take(360)}"
                            }
                            text("سياق المحادثة السابقة:\n$recentContext\n\nالسؤال الحالي:\n$prompt")
                        } else {
                            text(prompt)
                        }
                    }
                    model.generateContentStream(inputContent).collect { chunk ->
                        val delta = chunk.text
                        if (!delta.isNullOrEmpty()) accumulated.append(delta)
                    }
                }
                accumulated.toString().trim()
            }
        }

        _connectionStatus.value = AiConnectionStatus.GENERATING

        try {
            val primaryText = runStreamingAttempt(primaryName, PRIMARY_TIMEOUT_MS)
            if (primaryText.isNotBlank()) {
                _lastUsedModel.value = primaryName
                _connectionStatus.value = AiConnectionStatus.READY
                return@withContext Result.success(FirebaseAiTextOutput(primaryText, primaryName))
            }
            Log.w(TAG, "Primary model $primaryName returned empty text; trying fallback if available.")
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model $primaryName timed out after ${PRIMARY_TIMEOUT_MS}ms; switching to $secondaryName", e)
        } catch (e: CancellationException) {
            _connectionStatus.value = AiConnectionStatus.READY
            throw e
        } catch (e: Exception) {
            if (secondaryName == null || !isTransientAiFailure(e)) {
                Log.e(TAG, "Non-transient failure on $primaryName", e)
                _connectionStatus.value = AiConnectionStatus.ERROR
                return@withContext Result.failure(e)
            }
            Log.w(TAG, "Transient failure on $primaryName (${e.message}); failing over to $secondaryName", e)
        }

        if (secondaryName == null) {
            _connectionStatus.value = AiConnectionStatus.ERROR
            return@withContext Result.failure(IllegalStateException("أعاد النموذج استجابة فارغة."))
        }

        _connectionStatus.value = AiConnectionStatus.RECONNECTING
        try {
            val fallbackText = runStreamingAttempt(secondaryName, FALLBACK_TIMEOUT_MS)
            if (fallbackText.isNotBlank()) {
                _lastUsedModel.value = secondaryName
                _connectionStatus.value = AiConnectionStatus.READY
                return@withContext Result.success(FirebaseAiTextOutput(fallbackText, secondaryName))
            }
            _connectionStatus.value = AiConnectionStatus.ERROR
            Result.failure(IllegalStateException("أعاد النموذج الاحتياطي استجابة فارغة."))
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.e(TAG, "Fallback model $secondaryName also timed out", e)
            _connectionStatus.value = AiConnectionStatus.ERROR
            Result.failure(e)
        } catch (e: CancellationException) {
            _connectionStatus.value = AiConnectionStatus.READY
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Fallback model $secondaryName failed", e)
            _connectionStatus.value = AiConnectionStatus.ERROR
            Result.failure(e)
        }
    }

    suspend fun generateText(
        prompt: String,
        systemInstruction: String = "",
        imageBytesBase64: String? = null,
        chatHistory: List<Pair<Boolean, String>> = emptyList(),
        temperature: Float = 0.25f,
        responseMimeType: String? = null,
        responseSchema: Schema? = null,
        maxOutputTokens: Int = 4096,
        modelName: String = PRIMARY_MODEL
    ): Result<String> = generateTextWithMetadata(
        prompt = prompt,
        systemInstruction = systemInstruction,
        imageBytesBase64 = imageBytesBase64,
        chatHistory = chatHistory,
        temperature = temperature,
        responseMimeType = responseMimeType,
        responseSchema = responseSchema,
        maxOutputTokens = maxOutputTokens,
        modelName = modelName
    ).map { it.text }

    fun generateTextStream(
        prompt: String,
        systemInstruction: String = "",
        temperature: Float = 0.25f,
        modelName: String = PRIMARY_MODEL
    ): Flow<String> = flow {
        if (!isAvailable()) {
            _connectionStatus.value = AiConnectionStatus.ERROR
            throw IllegalStateException("لم يتم تهيئة محرك الذكاء الاصطناعي على هذا الجهاز.")
        }
        val targetModel = modelName.takeIf { it in FALLBACK_MODELS } ?: PRIMARY_MODEL
        _connectionStatus.value = AiConnectionStatus.GENERATING
        val model = buildModel(
            modelName = targetModel,
            systemInstruction = systemInstruction,
            temperature = temperature,
            responseMimeType = null,
            responseSchema = null,
            maxOutputTokens = 4096
        )
        try {
            withTimeout(PRIMARY_TIMEOUT_MS + FALLBACK_TIMEOUT_MS) {
                model.generateContentStream(prompt).collect { chunk ->
                    val text = chunk.text.orEmpty()
                    if (text.isNotEmpty()) emit(text)
                }
            }
            _lastUsedModel.value = targetModel
            _connectionStatus.value = AiConnectionStatus.READY
        } catch (e: CancellationException) {
            _connectionStatus.value = AiConnectionStatus.READY
            throw e
        } catch (e: Exception) {
            _connectionStatus.value = AiConnectionStatus.ERROR
            throw e
        }
    }

    fun formatArabicError(error: Throwable?): String {
        if (error == null) {
            return "تعذر الحصول على رد من نموذج Gemini حاليًا. تأكد من اتصالك بالإنترنت وحاول مرة أخرى."
        }
        val raw = error.message.orEmpty()
        val lower = raw.lowercase()
        return when {
            error is TimeoutCancellationException || error is RequestTimeoutException || error is SocketTimeoutException ||
                "timeout" in lower || "deadline exceeded" in lower ->
                "انتهت مهلة انتظار الرد من نموذج Gemini. تأكد من استقرار الإنترنت وحاول مرة أخرى."
            error is UnknownHostException || error is IOException && ("unable to resolve host" in lower || "failed to connect" in lower || "network" in lower) ->
                "لا يوجد اتصال بالإنترنت حاليًا. وصّل الجهاز بالإنترنت ثم أعد المحاولة."
            "app check" in lower || "403" in lower ->
                "تعذر التحقق من صلاحية الاتصال بـ محرك الذكاء الاصطناعي (خطأ 403 / App Check). تأكد من تفعيل محرك الذكاء الاصطناعي وإعدادات App Check للمشروع."
            "api key" in lower || "401" in lower || "permission_denied" in lower ->
                "مفتاح Gemini API غير صالح أو غير مفعّل. تحقق من إعداد GEMINI_API_KEY في Secrets أو تفعيل محرك الذكاء الاصطناعي."
            error is QuotaExceededException || "429" in lower || "quota" in lower || "resource_exhausted" in lower ->
                "تم الوصول للحد المؤقت لطلبات نموذج Gemini (خطأ 429). انتظر قليلًا ثم أعد المحاولة."
            "503" in lower || "overloaded" in lower || "unavailable" in lower ->
                "خدمة Gemini مزدحمة مؤقتًا (خطأ 503). أعد المحاولة بعد لحظات."
            "400" in lower ->
                "رفض الخادم صيغة الطلب (خطأ 400): ${raw.take(140)}"
            raw.isNotBlank() ->
                "حدث خطأ أثناء الاتصال بنموذج Gemini: ${raw.take(180)}"
            else ->
                "تعذر الاتصال بنموذج Gemini. تأكد من الإنترنت وحاول مرة أخرى."
        }
    }
}
