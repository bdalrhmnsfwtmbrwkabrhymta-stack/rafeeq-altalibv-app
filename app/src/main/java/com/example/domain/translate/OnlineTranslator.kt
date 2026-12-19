package com.example.domain.translate

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * مترجم حقيقي يعمل عبر الإنترنت بين أي لغتين (مع كشف اللغة تلقائيًا عند الحاجة).
 * يستخدم نقطة الترجمة العامة في Google Translate (لا تحتاج مفتاح API)،
 * ويعيد فشلًا واضحًا عند انقطاع الشبكة حتى تعرض الواجهة رسالة مفهومة بدل نتيجة وهمية.
 */
object OnlineTranslator {

    private const val TAG = "OnlineTranslator"
    private const val ENDPOINT = "https://translate.googleapis.com/translate_a/single"
    private const val MAX_CHUNK_CHARS = 1400
    private const val TIMEOUT_MS = 15_000

    data class Language(val code: String, val labelAr: String)

    data class TranslationOutput(
        val translatedText: String,
        val detectedSourceCode: String
    )

    val AUTO = Language("auto", "كشف اللغة تلقائيًا")

    val LANGUAGES: List<Language> = listOf(
        Language("ar", "العربية"),
        Language("en", "الإنجليزية"),
        Language("fr", "الفرنسية"),
        Language("de", "الألمانية"),
        Language("es", "الإسبانية"),
        Language("it", "الإيطالية"),
        Language("pt", "البرتغالية"),
        Language("ru", "الروسية"),
        Language("tr", "التركية"),
        Language("fa", "الفارسية"),
        Language("ur", "الأردية"),
        Language("hi", "الهندية"),
        Language("bn", "البنغالية"),
        Language("id", "الإندونيسية"),
        Language("ms", "الماليزية"),
        Language("zh-CN", "الصينية (المبسطة)"),
        Language("zh-TW", "الصينية (التقليدية)"),
        Language("ja", "اليابانية"),
        Language("ko", "الكورية"),
        Language("th", "التايلاندية"),
        Language("vi", "الفيتنامية"),
        Language("nl", "الهولندية"),
        Language("pl", "البولندية"),
        Language("uk", "الأوكرانية"),
        Language("ro", "الرومانية"),
        Language("el", "اليونانية"),
        Language("sv", "السويدية"),
        Language("no", "النرويجية"),
        Language("da", "الدنماركية"),
        Language("fi", "الفنلندية"),
        Language("cs", "التشيكية"),
        Language("hu", "المجرية"),
        Language("bg", "البلغارية"),
        Language("sr", "الصربية"),
        Language("hr", "الكرواتية"),
        Language("sk", "السلوفاكية"),
        Language("sl", "السلوفينية"),
        Language("lt", "الليتوانية"),
        Language("lv", "اللاتفية"),
        Language("et", "الإستونية"),
        Language("he", "العبرية"),
        Language("am", "الأمهرية"),
        Language("so", "الصومالية"),
        Language("sw", "السواحيلية"),
        Language("ha", "الهوسا"),
        Language("af", "الأفريكانية"),
        Language("sq", "الألبانية"),
        Language("mk", "المقدونية"),
        Language("hy", "الأرمينية"),
        Language("ka", "الجورجية"),
        Language("az", "الأذربيجانية"),
        Language("kk", "الكازاخية"),
        Language("uz", "الأوزبكية"),
        Language("tg", "الطاجيكية"),
        Language("ps", "الباشتوية"),
        Language("ku", "الكردية"),
        Language("sd", "السندية"),
        Language("ne", "النيبالية"),
        Language("si", "السنهالية"),
        Language("ta", "التاميلية"),
        Language("te", "التيلوغوية"),
        Language("ml", "المالايالامية"),
        Language("kn", "الكانادية"),
        Language("gu", "الغوجاراتية"),
        Language("mr", "الماراثية"),
        Language("pa", "البنجابية"),
        Language("my", "البورمية"),
        Language("km", "الخميرية"),
        Language("lo", "اللاوية"),
        Language("mn", "المنغولية"),
        Language("tl", "الفلبينية")
    )

    fun labelOf(code: String): String {
        if (code.isBlank()) return ""
        return LANGUAGES.firstOrNull { it.code.equals(code, ignoreCase = true) }?.labelAr
            ?: LANGUAGES.firstOrNull { it.code.substringBefore('-').equals(code.substringBefore('-'), true) }?.labelAr
            ?: code.uppercase()
    }

    suspend fun translate(
        text: String,
        sourceCode: String,
        targetCode: String
    ): Result<TranslationOutput> = withContext(Dispatchers.IO) {
        val clean = text.trim()
        if (clean.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("لا يوجد نص للترجمة"))
        }
        if (sourceCode == targetCode && sourceCode != AUTO.code) {
            return@withContext Result.success(TranslationOutput(clean, sourceCode))
        }

        try {
            val builder = StringBuilder()
            var detected = if (sourceCode == AUTO.code) "" else sourceCode
            for (chunk in chunkText(clean)) {
                val parsed = requestChunk(chunk, sourceCode, targetCode)
                if (builder.isNotEmpty()) builder.append('\n')
                builder.append(parsed.first)
                if (detected.isBlank()) detected = parsed.second
            }
            val result = builder.toString().trim()
            if (result.isEmpty()) {
                Result.failure(IllegalStateException("لم تُرجع خدمة الترجمة أي نص. حاول مرة أخرى."))
            } else {
                Result.success(TranslationOutput(result, detected.ifBlank { sourceCode }))
            }
        } catch (e: Exception) {
            Log.e(TAG, "Online translation failed", e)
            Result.failure(e)
        }
    }

    private fun requestChunk(chunk: String, sourceCode: String, targetCode: String): Pair<String, String> {
        val url = buildString {
            append(ENDPOINT)
            append("?client=gtx")
            append("&sl=").append(URLEncoder.encode(sourceCode, "UTF-8"))
            append("&tl=").append(URLEncoder.encode(targetCode, "UTF-8"))
            append("&dt=t")
            append("&q=").append(URLEncoder.encode(chunk, "UTF-8"))
        }

        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = TIMEOUT_MS
            readTimeout = TIMEOUT_MS
            setRequestProperty("User-Agent", "Mozilla/5.0 (Android) RafiqAlTalib")
            setRequestProperty("Accept", "application/json")
        }

        try {
            val code = connection.responseCode
            if (code !in 200..299) {
                throw IllegalStateException("خدمة الترجمة ردت بالرمز $code")
            }
            val body = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            return parseResponse(body)
        } finally {
            connection.disconnect()
        }
    }

    private fun parseResponse(body: String): Pair<String, String> {
        val root = JSONArray(body)
        val segments = root.optJSONArray(0)
        val translated = StringBuilder()
        if (segments != null) {
            for (i in 0 until segments.length()) {
                val part = segments.optJSONArray(i) ?: continue
                val piece = part.optString(0, "")
                if (piece.isNotEmpty()) translated.append(piece)
            }
        }
        val detected = root.optString(2, "")
        return translated.toString() to detected
    }

    private fun chunkText(text: String): List<String> {
        if (text.length <= MAX_CHUNK_CHARS) return listOf(text)
        val chunks = mutableListOf<String>()
        var current = StringBuilder()
        text.split('\n').forEach { line ->
            if (line.length > MAX_CHUNK_CHARS) {
                if (current.isNotEmpty()) {
                    chunks.add(current.toString())
                    current = StringBuilder()
                }
                line.chunked(MAX_CHUNK_CHARS).forEach { chunks.add(it) }
            } else if (current.length + line.length + 1 > MAX_CHUNK_CHARS) {
                chunks.add(current.toString())
                current = StringBuilder(line)
            } else {
                if (current.isNotEmpty()) current.append('\n')
                current.append(line)
            }
        }
        if (current.isNotEmpty()) chunks.add(current.toString())
        return chunks.filter { it.isNotBlank() }
    }
}
