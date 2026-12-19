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
