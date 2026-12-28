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
    const val NOT_MEMBER = "انت مش عضو في الدفعة دي. اطلب الانضمام الأول."
    const val NOT_ALLOWED = NOT_MEMBER
    const val SESSION_EXPIRED = "جلسة الدخول انتهت. سجّل دخولك تاني واعمل الدفعة."
    const val SERVER_REFUSED = "السيرفر رفض إنشاء الدفعة على الحساب ده"
    const val OFFLINE = "مش قادر أوصل للسيرفر. اتأكد من النت وجرّب تاني."
    const val NOT_FOUND = "مفيش البيانات المطلوبة."
    const val ALREADY_EXISTS = "الحاجة دي موجودة بالفعل."
    const val UNKNOWN = "حصلت مشكلة غير متوقعة. جرّب تاني."
    const val APP_CHECK_FAILED =
        "مشكلة تحقق الجهاز (App Check) — التطبيق مش قادر يثبت إنه نسخة أصلية على الجهاز ده. " +
            "لو المشكلة مستمرة، اتحقق من إعداد App Check أو جرّب تحديث خدمات Google Play."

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
            rawMessage?.lowercase()?.let { m ->
                m.contains("app check") || m.contains("appcheck") || m.contains("attestation")
            } == true -> APP_CHECK_FAILED
            isPermissionDenied(rawMessage) -> if (signedIn) NOT_ALLOWED else NOT_SIGNED_IN
            isOffline(rawMessage) -> OFFLINE
            rawMessage?.lowercase()?.contains("not_found") == true -> NOT_FOUND
            rawMessage?.lowercase()?.contains("already_exists") == true -> ALREADY_EXISTS
            else -> UNKNOWN
        }
    }

    /**
     * رسالة الواجهة لأي استثناء — **من غير نص الاستثناء**.
     *
     * المستخدم شاف في «أفكار متعلم»: «Failed to connect to 2009.tail8bfb3b.ts.net/[2a00:...]:443».
     * ده بيكشف عنوان السيرفر وبيلخبط. أي استثناء شبكة بيرجع رسالة عربي قصيرة،
     * وأي استثناء تاني بيرجع UNKNOWN. النص الخام يتكتب في اللوج بس.
     */
    fun forThrowable(t: Throwable?): String {
        val chain = generateSequence(t) { it.cause }.take(8).toList()
        val offline = chain.any {
            it is java.net.UnknownHostException ||
                it is java.net.ConnectException ||
                it is java.net.SocketTimeoutException ||
                it is java.net.NoRouteToHostException ||
                it is java.io.IOException ||
                it is java.util.concurrent.TimeoutException
        }
        if (offline) return OFFLINE
        val ssl = chain.any { it is javax.net.ssl.SSLException }
        if (ssl) return OFFLINE
        // أخطاء Google Sign-In / Firebase Auth بتوصل كـ ApiException برسالة زي
        // «10: DEVELOPER_ERROR» أو «12500». الرسالة العامة «حصلت مشكلة غير
        // متوقعة» بتخلي المستخدم مش عارف السبب، فبنطلّع الكود الرقمي نفسه
        // (رقم، مش نص إنجليزي خام) عشان صورة واحدة تكفي للتشخيص.
        val gms = chain.firstOrNull {
            it.javaClass.name == "com.google.android.gms.common.api.ApiException" ||
                it.javaClass.name == "com.google.firebase.auth.FirebaseAuthException"
        }
        if (gms != null) {
            val rawGms = gms.message.orEmpty()
            val code = Regex("(\\d{1,5})\\s*:").find(rawGms)?.groupValues?.get(1)
                ?: Regex("ERROR_([A-Z_]+)").find(rawGms)?.groupValues?.get(1)
                ?: "غير معروف"
            return "مشكلة في إعدادات الدخول — كود $code. جرّب تدخل برقم الموبايل، وابعت الصورة دي للدعم."
        }
        // رسالة عربي جاهزة (زي رسايل Firebase المترجمة: «البريد أو كلمة المرور
        // غير صحيحة») بترجع زي ما هي — قبل كده كانت بتتحوّل لـ«حصلت مشكلة غير
        // متوقعة»، فأي غلط في كلمة السر كان بيطلع رسالة عامة.
        val raw = t?.message.orEmpty()
        if (raw.any { it in '\u0600'..'\u06FF' }) return raw
        return fromRaw(raw, true)
    }

    /**
     * زي [forThrowable] بالظبط، بس لو الحالة مش معروفة بيرجّع رسالة الشاشة
     * الخاصّة بالعملية بدل «حصلت مشكلة غير متوقعة». مفيش نص استثناء خام هنا.
     */
    fun forThrowableOr(t: Throwable?, fallback: String): String {
        val mapped = forThrowable(t)
        return if (mapped == UNKNOWN || mapped.isBlank()) fallback else mapped
    }

    /**
     * رسالة خطأ لعمليات الملفات على الجهاز (PDF، صور، OCR).
     *
     * فرقها عن [forThrowable] إن `IOException` هنا معناه «الملف مش قادر يتقرا»،
     * مش «مفيش نت» — فالعمليات المحلية ما لازمش تقول للمستخدم إن السيرفر واقع.
     * الرسالة العربي اللي جاية من كودنا بترجع زي ما هي، والنص الإنجليزي الخام
     * بيتشال وبيتحوّل لرسالة الأداة نفسها.
     */
    fun forLocalFile(t: Throwable?, fallback: String): String {
        val chain = generateSequence(t) { it.cause }.take(8).toList()
        val arabic = t?.message?.takeIf { m ->
            m.isNotBlank() && m.any { it in '\u0600'..'\u06FF' }
        }
        return when {
            // رسالتنا العربي (زي «الملف محمي بكلمة سر») أدق من أي تصنيف عام.
            arabic != null -> arabic
            chain.any { it is OutOfMemoryError } ->
                "الملف كبير أوي على الجهاز. جرّب ملف أصغر."
            chain.any { it is java.io.FileNotFoundException } ->
                "الملف مش موجود في مكانه. اختاره تاني."
            chain.any { it is SecurityException } ->
                "مفيش صلاحية للوصول للملف ده."
            else -> fallback
        }
    }
}
