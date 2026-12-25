package com.example.domain.admin

import android.content.Context
import android.content.SharedPreferences
import com.example.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * دخول الأدمن على سيرفر اللابتوب: رقم موبايل + رقم سري.
 *
 * التحقق كله على السيرفر (`POST /admin/login` و`POST /admin/set-secret`) — مفيش
 * أي سر ولا بصمة باسورد في التطبيق. التطبيق بيبعت الرقم والباسورد على HTTPS
 * وبس، والرد جلسة `s1.` موقّعة مربوطة بـuid الأدمن.
 *
 * أول مرة: السيرفر بيرد `setup_required: true` (مفيش باسورد متظبط)، فالشاشة
 * بتظهر خانة كود الإعداد + تأكيد الباسورد، والكود بيتحرق بعد أول استخدام.
 */
class AdminServerAuth(
    context: Context,
    val baseUrl: String = BuildConfig.SERVER_BASE_URL.ifBlank { DEFAULT_BASE_URL }
) {

    private val root = baseUrl.trim().trimEnd('/')

    // توكن الأدمن بيتخزن مشفّر (EncryptedSharedPreferences). لو التشفير فشل لأي سبب
    // (keystore مش متاح) بنرجع لـSharedPreferences عادية بدل ما الشاشة تقع، بس بنسجّل ده.
    private val prefs: SharedPreferences = encryptedPrefs(context.applicationContext)

    private companion object {
        const val PREFS = "admin_server_session"
        const val PREFS_ENC = "admin_server_session_enc"
        const val KEY_TOKEN = "token"
        const val KEY_UID = "uid"
        const val DEFAULT_BASE_URL = "https://2009.tail8bfb3b.ts.net"

        fun encryptedPrefs(context: Context): SharedPreferences {
            val plain = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val encrypted = runCatching {
                val masterKey = androidx.security.crypto.MasterKey.Builder(context)
                    .setKeyScheme(androidx.security.crypto.MasterKey.KeyScheme.AES256_GCM)
                    .build()
                androidx.security.crypto.EncryptedSharedPreferences.create(
                    context,
                    PREFS_ENC,
                    masterKey,
                    androidx.security.crypto.EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                    androidx.security.crypto.EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
                )
            }.getOrNull() ?: return plain
            // ترحيل مرة واحدة: توكن قديم متخزن عادي بيتنقل للمشفّر ويتشال من العادي.
            runCatching {
                val oldToken = plain.getString(KEY_TOKEN, null)
                val oldUid = plain.getString(KEY_UID, null)
                if (!oldToken.isNullOrBlank() && encrypted.getString(KEY_TOKEN, null).isNullOrBlank()) {
                    encrypted.edit().putString(KEY_TOKEN, oldToken).putString(KEY_UID, oldUid ?: "").apply()
                }
                plain.edit().remove(KEY_TOKEN).remove(KEY_UID).apply()
            }
            return encrypted
        }
    }

    /** نتيجة محاولة الدخول: جلسة أدمن، أو إن السيرفر لسه محتاج إعداد أول مرة. */
    data class LoginOutcome(val session: AdminSession?, val setupRequired: Boolean)

    suspend fun login(phone: String, password: String): Result<LoginOutcome> =
        withContext(Dispatchers.IO) {
            val cleanPhone = phone.filter { it.isDigit() || it == '+' }
            if (cleanPhone.length < 8) {
                return@withContext Result.failure(IllegalArgumentException("اكتب رقم الموبايل كامل."))
            }
            if (password.length < 6) {
                return@withContext Result.failure(IllegalArgumentException("الرقم السري ٦ حروف على الأقل."))
            }
            val body = JSONObject().put("phone", cleanPhone).put("password", password)
            val response = post("/admin/login", body)
            if (response.status !in 200..299) {
                return@withContext Result.failure(
                    IllegalStateException(friendly(response.status, response.json))
                )
            }
            val json = response.json
                ?: return@withContext Result.failure(IllegalStateException("رد غير مفهوم من السيرفر."))
            if (json.optBoolean("setup_required", false)) {
                return@withContext Result.success(LoginOutcome(null, setupRequired = true))
            }
            val token = json.optString("token")
            val uid = json.optString("uid")
            if (token.isBlank() || uid.isBlank()) {
                return@withContext Result.failure(IllegalStateException("السيرفر مرجّعش جلسة."))
            }
            prefs.edit().putString(KEY_TOKEN, token).putString(KEY_UID, uid).apply()
            Result.success(LoginOutcome(AdminSession(uid = uid, email = "", role = "admin"), false))
        }

    /** الإعداد الأول: بيخزن الرقم والبصمة على السيرفر، وبعدها بيدخل على طول. */
    suspend fun setSecret(
        phone: String,
        password: String,
        uid: String,
        setupCode: String
    ): Result<AdminSession> = withContext(Dispatchers.IO) {
        val cleanPhone = phone.filter { it.isDigit() || it == '+' }
        val cleanCode = setupCode.trim()
        if (cleanPhone.length < 8) {
            return@withContext Result.failure(IllegalArgumentException("اكتب رقم الموبايل كامل."))
        }
        if (password.length < 6) {
            return@withContext Result.failure(IllegalArgumentException("الرقم السري ٦ حروف على الأقل."))
        }
        if (cleanCode.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("اكتب كود الإعداد."))
        }
        if (uid.isBlank()) {
            return@withContext Result.failure(IllegalStateException("سجّل دخول بحساب جوجل الأول."))
        }
        val body = JSONObject()
            .put("phone", cleanPhone)
            .put("password", password)
            .put("uid", uid)
        val response = post("/admin/set-secret", body, mapOf("X-Setup-Code" to cleanCode))
        if (response.status !in 200..299) {
            return@withContext Result.failure(
                IllegalStateException(friendly(response.status, response.json))
            )
        }
        // الإعداد نجح: ندخل بالرقم والباسورد الجديدين
        when (val outcome = login(cleanPhone, password).getOrNull()) {
            null -> Result.failure(IllegalStateException("الإعداد تم — ادخل بالرقم والرقم السري."))
            else -> outcome.session
                ?.let { Result.success(it) }
                ?: Result.failure(IllegalStateException("الإعداد تم — ادخل بالرقم والرقم السري."))
        }
    }

    /** جلسة الأدمن المحفوظة على الجهاز، أو null لو مفيش. */
    fun storedSession(): AdminSession? {
        val token = prefs.getString(KEY_TOKEN, null)?.takeIf { it.isNotBlank() } ?: return null
        val uid = prefs.getString(KEY_UID, null)?.takeIf { it.isNotBlank() } ?: return null
        return AdminSession(uid = uid, email = "", role = "admin")
    }

    fun storedToken(): String? = prefs.getString(KEY_TOKEN, null)?.takeIf { it.isNotBlank() }

    fun signOut() {
        prefs.edit().remove(KEY_TOKEN).remove(KEY_UID).apply()
    }

    // ---------------------------------------------------------------- http

    private class Response(val status: Int, val json: JSONObject?)

    private fun post(
        path: String,
        body: JSONObject,
        headers: Map<String, String> = emptyMap()
    ): Response {
        val connection = (URL("$root$path").openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            connectTimeout = 15_000
            readTimeout = 30_000
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            headers.forEach { (key, value) -> setRequestProperty(key, value) }
        }
        return try {
            connection.outputStream.use { out ->
                out.write(body.toString().toByteArray(Charsets.UTF_8))
                out.flush()
            }
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            Response(status, runCatching { JSONObject(text) }.getOrNull())
        } catch (t: Throwable) {
            // أي مشكلة شبكة (DNS، تايم أوت، شهادة SSL، السيرفر قافل) بترجع رد فاضي
            // بدل ما ترمي exception يقفل شاشة الدخول من غير رسالة.
            if (t is kotlinx.coroutines.CancellationException) throw t
            Response(0, null)
        } finally {
            connection.disconnect()
        }
    }

    private fun friendly(status: Int, json: JSONObject?): String {
        val serverMessage = json?.optString("error").orEmpty().ifBlank { json?.optString("message").orEmpty() }
        return when {
            serverMessage.isNotBlank() -> serverMessage
            status == 401 -> "الرقم أو الرقم السري غلط."
            status == 403 -> "كود الإعداد غلط أو مستخدم قبل كده."
            status == 429 -> "محاولات كتير — استنى شوية وجرّب تاني."
            status == 0 -> "مش قادر أوصل بالسيرفر ($root). اتأكد إن اللابتوب شغال وإن الجهاز على نفس الشبكة."
            else -> "مش قادر أدخل دلوقتي (كود $status)."
        }
    }

}
