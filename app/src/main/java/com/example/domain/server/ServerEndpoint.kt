package com.example.domain.server

import android.content.Context
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.tasks.await

/**
 * عنوان السيرفر: إعداد عن بعد في Firestore بيغلب القيمة المدمجة في البناء.
 *
 * ليه: `SERVER_BASE_URL` بيتحط وقت البناء، فلو العنوان اتغير (لابتوب جديد،
 * دومين، Tailscale Funnel) كل نسخة متسطبة كانت هتفضل تضرب العنوان القديم
 * لحد ما المستخدم يعمل تحديث من المتجر. المستند `app_config/server` بيتقرا
 * مرة، بيتكاش محليًا، وبيغلب BuildConfig لو موجود.
 */
object ServerEndpoint {
    private const val PREFS = "server_endpoint"
    private const val KEY_REMOTE = "remote_base_url"
    private const val COLLECTION = "app_config"
    private const val DOCUMENT = "server"
    private const val FIELD = "baseUrl"

    /** آخر قيمة اتقرت من Firestore (أو null لو لسه مفيش). */
    fun cached(context: Context): String? = runCatching {
        context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_REMOTE, null)
            ?.trim()
            ?.takeIf { it.startsWith("http") }
    }.getOrNull()

    /**
     * بيقرا المستند ويحدّث الكاش. بيرجع null لو القراءة فشلت أو المستند مش
     * موجود — في الحالة دي بنكمل بالكاش أو بالعنوان المدمج، من غير ما نكسر حاجة.
     */
    suspend fun refresh(context: Context): String? = runCatching {
        val appCtx = context.applicationContext
        // قراءة Firestore من غير سقف وقت كانت بتعلّق أول طلب شبكة للتطبيق
        // (الدفعة بتتعمل بعدها)، فالشاشة تفضل زي ما هي من غير أي رسالة.
        val doc = kotlinx.coroutines.withTimeoutOrNull(4_000) {
            FirebaseFirestore.getInstance()
                .collection(COLLECTION)
                .document(DOCUMENT)
                .get()
                .await()
        } ?: return@runCatching cached(appCtx)
        val remote = doc.getString(FIELD)?.trim()?.takeIf { it.startsWith("http") }
        if (remote != null) {
            appCtx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_REMOTE, remote)
                .apply()
        }
        remote
    }.getOrNull()

    /**
     * العنوان الفعلي: الإعداد عن بعد ← الكاش ← اللي في إعدادات المستخدم ←
     * المدمج في البناء.
     */
    suspend fun resolve(context: Context, fallback: String): String {
        val remote = refresh(context) ?: cached(context)
        val resolved = if (!remote.isNullOrBlank()) {
            remote
        } else {
            fallback.ifBlank { com.example.BuildConfig.SERVER_BASE_URL }
        }
        android.util.Log.i("ServerEndpoint", "baseUrl=$resolved (remote=$remote)")
        return resolved
    }
}
