package com.hawas.study.dofaati.data

/**
 * رسائل أخطاء السيرفر بالعربي.
 *
 * المستخدم عمره ما يشوف نص إنجليزي خام زي
 * «PERMISSION_DENIED: Missing or insufficient permissions» — بيتحوّل دايمًا
 * لرسالة عربي بتقول له يعمل إيه.
 */
object CloudErrorMessages {

    const val NOT_SIGNED_IN = "سجّل دخولك بحساب Google الأول، والدفعات المشتركة بتحتاج حساب."
    const val NOT_ALLOWED = "مش مسموح بالعملية دي على حسابك دلوقتي."
    const val SESSION_EXPIRED = "جلسة الدخول انتهت. سجّل دخولك تاني واعمل الدفعة."
    const val SERVER_REFUSED = "السيرفر رفض إنشاء الدفعة على الحساب ده"
    const val OFFLINE = "مش قادر أوصل للسيرفر. اتأكد من النت وجرّب تاني."
    const val NOT_FOUND = "مفيش البيانات المطلوبة."
    const val ALREADY_EXISTS = "الحاجة دي موجودة بالفعل."
    const val UNKNOWN = "حصلت مشكلة غير متوقعة. جرّب تاني."

    fun isPermissionDenied(rawMessage: String?): Boolean {
        val m = rawMessage?.lowercase().orEmpty()
        return m.contains("permission_denied") ||
            m.contains("permission denied") ||
            m.contains("insufficient permissions")
    }

    fun isOffline(rawMessage: String?): Boolean {
        val m = rawMessage?.lowercase().orEmpty()
        return m.contains("unavailable") ||
            m.contains("network") ||
            m.contains("timeout") ||
            m.contains("deadline") ||
            m.contains("failed to get document")
    }

    /**
     * رسالة الكتابة على الدفعات: الرفض بعد تجديد التوكن معناه رفض حقيقي من السيرفر،
     * ولو مفيش مستخدم في Firebase يبقى الجلسة انتهت — مش «مش مسموح».
     */
    fun forWrite(rawMessage: String?, signedIn: Boolean): String {
        return when {
            isPermissionDenied(rawMessage) ->
                if (!signedIn) SESSION_EXPIRED
                else SERVER_REFUSED + (rawMessage?.takeIf { it.isNotBlank() }?.let { " (" + it.take(90) + ")" } ?: "")
            else -> fromRaw(rawMessage, signedIn)
        }
    }

    /** بيحوّل أي رسالة سيرفر لرسالة عربي مفهومة، على حسب حالة تسجيل الدخول. */
    fun fromRaw(rawMessage: String?, signedIn: Boolean): String {
        return when {
            isPermissionDenied(rawMessage) -> if (signedIn) NOT_ALLOWED else NOT_SIGNED_IN
            isOffline(rawMessage) -> OFFLINE
            rawMessage?.lowercase()?.contains("not_found") == true -> NOT_FOUND
            rawMessage?.lowercase()?.contains("already_exists") == true -> ALREADY_EXISTS
            else -> UNKNOWN
        }
    }
}
