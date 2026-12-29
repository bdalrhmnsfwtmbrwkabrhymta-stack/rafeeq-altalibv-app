package com.example.domain.server

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * Server session (15 min TTL) built from a Firebase ID token.
 * Every request after that uses `Authorization: Bearer <session>` instead of the shared token.
 * Any failure returns null so the old shared-token path keeps working.
 */
object ServerSessionStore {
    private val lock = Mutex()

    @Volatile private var session: String? = null
    @Volatile private var expiresAt: Long = 0L
    @Volatile private var cohorts: List<String> = emptyList()

    /**
     * آخر مرة بنينا الجلسة من جديد بسبب ٤٠١.
     *
     * من غير الحد الزمني ده، كل الطلبات اللي بترد ٤٠١ في نفس اللحظة (خمس دفعات
     * بتـpoll في نفس الوقت) كانت هتعمل `/auth/session` خمس مرات ورا بعض.
     */
    @Volatile private var lastRebuildAt: Long = 0L
    private const val REBUILD_COOLDOWN_MS = 60_000L

    val currentCohorts: List<String> get() = cohorts
    val active: Boolean
        get() = session != null && System.currentTimeMillis() < expiresAt - 60_000L

    suspend fun start(
        root: String,
        cohortsHint: List<String> = emptyList(),
        firebaseToken: suspend () -> String?
    ): String? = withContext(Dispatchers.IO) {
        if (root.isBlank()) return@withContext null
        val idToken = firebaseToken()?.takeIf { it.isNotBlank() } ?: return@withContext null
        val payload = JSONObject()
            .put("cohorts", JSONArray((cohortsHint + cohorts).distinct()))
            .toString()
        val connection = (URL(root.trimEnd('/') + "/auth/session").openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            connectTimeout = 15_000
            readTimeout = 30_000
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            setRequestProperty("Authorization", "Bearer $idToken")
        }
        try {
            connection.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
            val code = connection.responseCode
            val text = (if (code in 200..299) connection.inputStream else connection.errorStream)
                ?.bufferedReader()?.use { it.readText() } ?: ""
            if (code != 200) return@withContext null
            val json = JSONObject(text)
            val token = json.optString("session")
            if (token.isBlank()) return@withContext null
            val expiresIn = json.optInt("expires_in", 900)
            session = token
            expiresAt = System.currentTimeMillis() + expiresIn * 1000L
            val verified = json.optJSONArray("cohorts")
            if (verified != null) {
                cohorts = (0 until verified.length())
                    .mapNotNull { verified.optString(it).takeIf { s -> s.isNotBlank() } }
            }
            token
        } catch (t: Throwable) {
            null
        } finally {
            connection.disconnect()
        }
    }

    /** Valid session token, refreshed on its own. Null when there is no signed-in user. */
    suspend fun ensure(root: String, firebaseToken: suspend () -> String?): String? = lock.withLock {
        val current = session
        if (current != null && System.currentTimeMillis() < expiresAt - 60_000L) return@withLock current
        start(root, emptyList(), firebaseToken)
    }

    /**
     * الجلسة الحالية اترفضت (٤٠١): نبني واحدة جديدة بتوكن Firebase متجدد بالإجبار.
     *
     * ده الفرق الحقيقي عن اللي كان بيحصل: الكود القديم كان بيبعت توكن Firebase
     * عريان بدل ما يبني جلسة، والسيرفر كان بيسجّل «admin session مرفوضة: epoch
     * قديم» ٦٣ مرة في ساعة. توكن متجدد بالإجبار بياخد epoch جديد، والجلسة
     * الجديدة بتتقبل.
     *
     * مرة واحدة كل [REBUILD_COOLDOWN_MS]: الطلبات المتزامنة بتستعمل نفس الجلسة
     * الجديدة بدل ما كل واحد يعمل جلسة.
     */
    suspend fun rebuild(root: String, forceToken: suspend () -> String?): String? = lock.withLock {
        if (root.isBlank()) return@withLock null
        val now = System.currentTimeMillis()
        // جلسة اتبنت من أقل من دقيقة: الطلبات المتزامنة كلها تاخدها بدل ما كل واحد
        // يفتح /auth/session لوحده. (الطلب اللي ضرب ٤٠١ الأول هو اللي بناها.)
        if (now - lastRebuildAt < REBUILD_COOLDOWN_MS) {
            val recent = session
            if (recent != null && now < expiresAt - 60_000L) return@withLock recent
        }
        lastRebuildAt = now
        session = null
        expiresAt = 0L
        start(root, emptyList(), forceToken)
    }

    /**
     * هل الدفعة متحققة في الجلسة الحالية؟
     *
     * السيرفر بيرجّع `cohorts` المتحققة مع الجلسة. لما تكون القايمة **فاضية**
     * معناها «مش عارفين» (جلسة قديمة أو السيرفر مابيرجّعهاش)، وساعتها منمنعش
     * حاجة — المنع بس لما نبقى عارفين إن الدفعة مش في القايمة.
     */
    fun isVerified(batchId: String): Boolean =
        cohorts.isEmpty() || cohorts.contains(batchId)

    fun clear() {
        session = null
        expiresAt = 0L
        cohorts = emptyList()
    }
}
