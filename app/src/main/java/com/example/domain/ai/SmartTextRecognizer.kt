package com.example.domain.ai

import android.graphics.Bitmap
import android.util.Base64
import android.util.Log
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.ByteArrayOutputStream
import kotlin.coroutines.resume

/**
 * قارئ نصوص ذكي يدعم العربية والإنجليزية وكل اللغات:
 * - المسار الأساسي: تحويل الصفحة إلى صورة وإرسالها لنموذج Gemini لنسخ النص حرفياً
 *   (وهو المسار الوحيد الذي يقرأ العربية بدقة، لأن قارئ ML Kit المدمج لاتيني فقط
 *   ويعيد الحروف العربية كنص لاتيني مشوّه).
 * - المسار الاحتياطي عند انقطاع الإنترنت أو فشل الطلب: ML Kit اللاتيني.
 */
object SmartTextRecognizer {

    private const val TAG = "SmartTextRecognizer"
    private const val MAX_EDGE_PX = 1700
    private const val JPEG_QUALITY = 88

    private const val TRANSCRIBE_PROMPT =
        "انسخ كل النص الظاهر في الصورة حرفياً كما هو، بنفس اللغة وبنفس ترتيب الأسطر والفقرات. " +
            "لا تترجم، ولا تشرح، ولا تضف أي كلمة من عندك، ولا تعلّق على الصورة. " +
            "إن كانت الصورة لا تحتوي على نص قابل للقراءة فأعد نصاً فارغاً فقط."

    suspend fun recognize(bitmap: Bitmap): String {
        val prepared = scaleDown(bitmap)
        val aiText = runCatching { transcribeWithGemini(prepared) }.getOrElse {
            Log.w(TAG, "Gemini transcription failed: ${it.message}")
            ""
        }.trim()

        if (aiText.isNotEmpty() && aiText.count { isArabicLetter(it) } > 0) {
            return aiText
        }

        val mlText = runCatching { recognizeWithMlKit(prepared) }.getOrElse { "" }.trim()

        return when {
            aiText.isEmpty() -> mlText
            mlText.isEmpty() -> aiText
            scriptScore(aiText) >= scriptScore(mlText) -> aiText
            else -> mlText
        }
    }

    private suspend fun transcribeWithGemini(bitmap: Bitmap): String {
        if (!FirebaseAiLogicClient.isAvailable()) return ""
        val base64 = bitmapToJpegBase64(bitmap) ?: return ""
        val result = FirebaseAiLogicClient.generateText(
            prompt = TRANSCRIBE_PROMPT,
            systemInstruction = "أنت أداة نسخ نصوص دقيقة. تعيد النص الموجود في الصورة فقط دون أي إضافة.",
            imageBytesBase64 = base64,
            temperature = 0.05f,
            maxOutputTokens = 4096
        )
        return result.getOrElse {
            Log.w(TAG, "Gemini OCR error: ${it.message}")
            ""
        }
    }

    private suspend fun recognizeWithMlKit(bitmap: Bitmap): String = suspendCancellableCoroutine { cont ->
        try {
            val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
            recognizer.process(InputImage.fromBitmap(bitmap, 0))
                .addOnSuccessListener { text ->
                    if (cont.isActive) cont.resume(text.text.orEmpty())
                }
                .addOnFailureListener {
                    if (cont.isActive) cont.resume("")
                }
        } catch (t: Throwable) {
            if (cont.isActive) cont.resume("")
        }
    }

    private fun bitmapToJpegBase64(bitmap: Bitmap): String? = runCatching {
        val out = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)
        Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
    }.getOrNull()

    private fun scaleDown(bitmap: Bitmap): Bitmap {
        val longest = maxOf(bitmap.width, bitmap.height)
        if (longest <= MAX_EDGE_PX) return bitmap
        val ratio = MAX_EDGE_PX.toFloat() / longest.toFloat()
        val width = (bitmap.width * ratio).toInt().coerceAtLeast(1)
        val height = (bitmap.height * ratio).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(bitmap, width, height, true)
    }

    private fun scriptScore(text: String): Int {
        var arabic = 0
        var latin = 0
        text.forEach { ch ->
            if (isArabicLetter(ch)) arabic++ else if (ch in 'a'..'z' || ch in 'A'..'Z') latin++
        }
        return arabic * 3 + latin
    }

    private fun isArabicLetter(ch: Char): Boolean =
        ch in '\u0621'..'\u064A' || ch in '\u0660'..'\u0669' || ch in '\uFB50'..'\uFDFF' || ch in '\uFE70'..'\uFEFF'
}
