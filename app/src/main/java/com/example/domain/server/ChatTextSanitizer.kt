package com.example.domain.server

import org.json.JSONObject

/**
 * رسايل المكالمات كانت بتوصل لشات الدفعة كنص JSON خام:
 *
 *   {"call_id": 30, "status": "hangup", "duration": 7, "caller": "…", "callee": "…"}
 *
 * المستخدم شافها بعينه (٢٩ ديسمبر ٨:٤٥م) ووصفها بأنها فضيحة قدام الطلبة.
 * المصدر مش التطبيق: مفيش أي كود Kotlin بيكتب السجل ده — السيرفر بيضيف صف في
 * رسايل الدفعة بنص الـJSON. فالإصلاح هنا: **مانعرضش JSON خام أبدًا**، وأي
 * سجل مكالمة بيتحوّل لسطر مفهوم.
 *
 * قاعدة الأمان: النص العربي العادي مايتلمسش. التحويل بس لما النص يبقى JSON
 * فعلاً (يبدأ بـ{ أو [ وينتهي بالقفل المناسب).
 */
object ChatTextSanitizer {

    private const val CALL_LABEL = "📞 مكالمة صوتية"

    fun display(raw: String): String {
        val text = raw.trim()
        if (text.length < 2) return raw
        if (!(text.startsWith("{") && text.endsWith("}")) &&
            !(text.startsWith("[") && text.endsWith("]"))
        ) {
            return raw
        }
        val obj = runCatching { JSONObject(text) }.getOrNull() ?: return raw

        // ١) سجل مكالمة: فيه call_id أو (status + طرف من أطراف المكالمة)
        val isCall = obj.has("call_id") ||
            (obj.has("status") && (obj.has("caller") || obj.has("callee") || obj.has("duration")))
        if (isCall) {
            val seconds = obj.optInt("duration", 0)
            val status = obj.optString("status").lowercase()
            val suffix = when {
                seconds > 0 -> " · $seconds ثانية"
                status == "missed" -> " · مكالمة فايتة"
                status == "hangup" || status == "ended" -> " · انتهت"
                status == "ringing" -> " · لم يتم الرد"
                else -> ""
            }
            return CALL_LABEL + suffix
        }

        // ٢) JSON تاني مش مفهوم: نعرضه نص عادي بعد التنضيف — مش خام.
        val cleaned = text
            .replace(Regex("[{}\\[\\]\"]"), " ")
            .replace(Regex("\\s*[:,]\\s*"), " · ")
            .replace(Regex("\\s+"), " ")
            .trim()
        return cleaned.ifBlank { raw }
    }
}
