package com.example.domain.server

import android.content.Context
import android.net.Uri
import com.example.data.preferences.UserPreferencesRepository
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.UUID

/**
 * عميل سيرفر متعلم (لابتوب المستخدم) — رفع وتنزيل الملفات بأصلها، من غير أي ضغط.
 *
 * مطابق لـ storage/API.md:
 *   PUT  /f/<path>   بهيدر X-Token و Content-Length كامل والبايتات الخام (مش multipart)
 *                    → {"ok":true,"path":"...","size":123,"sha256":"..."}
 *   GET  /f/<path>              → الملف كـapplication/octet-stream
 *        المصادقة: Authorization: Bearer، أو رابط موقّع ?sig=&exp=&u= (من السيرفر)
 *
 * الحدود الحقيقية على السيرفر: ٥٠٠ ميجا للملف، ومهلة سكون ١٢٠ ثانية
 * (يعني ممنوع يتوقف الإرسال أكتر من دقيقتين — التحميل المتصل عادي).
 *
 * الاستخدام من الشات:
 *   val client = ServerStorageClient(baseUrl, token)
 *   val path = client.uploadFile(file, "audio/mp4", ServerStorageClient.suggestPath(cohortId, "voice", "m4a"))
 *   val url  = client.downloadUrl(path)     // ده اللي يتحفظ في attachmentUrl
 */
class ServerStorageClient(
    baseUrl: String,
    private val token: String,
    private val firebaseIdTokenProvider: (suspend () -> String?)? = null,
    /**
     * نفس الـprovider بس بـforceRefresh=true. بيتنادى مرة واحدة لما السيرفر يرد 401:
     * التوكن المخزّن أو الجلسة بيبقوا منتهيين، والسيرفر بيرفضهم بنفس الرسالة.
     */
    private val firebaseIdTokenForceProvider: (suspend () -> String?)? = null,
    /** بينضّف التوكن القديم المحفوظ لما السيرفر يرفض المصادقة (شفاء ذاتي). */
    private val onUnauthorized: (suspend () -> Unit)? = null
) {
    private val root: String = baseUrl.trim().trimEnd('/')

    /** رفع بايتات في الرام — للصور الصغيرة والرسايل الصوتية القصيرة. */
    suspend fun upload(bytes: ByteArray, contentType: String, pathHint: String): String =
        uploadStream(bytes.size.toLong(), contentType, pathHint) { output -> output.write(bytes) }

    /** رفع ملف من القرص — للملفات الكبيرة والفيديو، من غير ما يتحمّل كله في الرام. */
    suspend fun uploadFile(
        file: File,
        contentType: String,
        pathHint: String,
        onProgress: (uploadedBytes: Long, totalBytes: Long) -> Unit = { _, _ -> }
    ): String {
        require(file.exists() && file.length() > 0) { "الملف مش موجود أو فاضي" }
        val total = file.length()
        return uploadStream(total, contentType, pathHint) { output ->
            file.inputStream().use { input ->
                val buf = ByteArray(256 * 1024)
                var sent = 0L
                while (true) {
                    val read = input.read(buf)
                    if (read <= 0) break
                    output.write(buf, 0, read)
                    sent += read
                    onProgress(sent, total)
                }
            }
        }
    }

    /**
     * رفع ملف أو صورة مباشرة من Uri بأصله كاملًا بدون أي ضغط وبدون تحميله في الرام (لحد ٥٠٠ ميجا).
     */
    suspend fun uploadUri(
        context: Context,
        uri: Uri,
        contentType: String,
        pathHint: String,
        onProgress: (uploadedBytes: Long, totalBytes: Long) -> Unit = { _, _ -> }
    ): String = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val exactLength = runCatching {
            resolver.openAssetFileDescriptor(uri, "r")?.use { afd ->
                afd.length.takeIf { it > 0L }
            }
        }.getOrNull()

        if (exactLength != null) {
            if (exactLength > MAX_BYTES) {
                throw ServerStorageException(413, "الملف أكبر من ٥٠٠ ميجا — قسّمه أو اضغطه")
            }
            return@withContext uploadStream(exactLength, contentType, pathHint) { output ->
                val input = resolver.openInputStream(uri)
                    ?: throw ServerStorageException(0, "مش قادر أقرا الملف من الجهاز")
                input.use { stream ->
                    val buf = ByteArray(256 * 1024)
                    var sent = 0L
                    while (true) {
                        val read = stream.read(buf)
                        if (read <= 0) break
                        output.write(buf, 0, read)
                        sent += read
                        onProgress(sent, exactLength)
                    }
                }
            }
        }

        // لو مزوّد الملفات ما رجّعش طول ثابت للـContent-Length، بننسخ البايتات الخام لملف مؤقت على القرص
        val tempFile = File(context.cacheDir, "upload_staging_${UUID.randomUUID()}.tmp")
        try {
            val input = resolver.openInputStream(uri)
                ?: throw ServerStorageException(0, "مش قادر أقرا الملف من الجهاز")
            var copied = 0L
            input.use { stream ->
                tempFile.outputStream().use { out ->
                    val buf = ByteArray(256 * 1024)
                    while (true) {
                        val read = stream.read(buf)
                        if (read <= 0) break
                        copied += read
                        if (copied > MAX_BYTES) {
                            throw ServerStorageException(413, "الملف أكبر من ٥٠٠ ميجا — قسّمه أو اضغطه")
                        }
                        out.write(buf, 0, read)
                    }
                }
            }
            if (copied <= 0L) throw ServerStorageException(0, "الملف فاضي")
            uploadFile(tempFile, contentType, pathHint, onProgress)
        } finally {
            runCatching { tempFile.delete() }
        }
    }

    /** جذر السيرفر — المسارات النسبية اللي بترجع من الـAPI بتتبني عليه. */
    /** عنوان السيرفر — بيتقدّم على أي مسار مرفق نسبي بيرجع من الـAPI. */
    val attachmentBase: String get() = root

    /**
     * رابط الملف اللي بيتحفظ في الرسالة (attachmentUrl) — **من غير أي توكن**.
     *
     * الدالة دي كانت بتضيف `?token=…`، والتوكن بيتخزن جوه الرسالة، يعني كل
     * عضو في الدفعة بيشوفه: تسريب سر لكل الطلبة. والسيرفر أصلاً مابيقراش
     * توكن من الكويري (`?token=` بيرجع 401)، فالتوكن في الرابط كان تسريب
     * خالص من غير أي فايدة. التنزيل بيتم بالهيدر (Authorization: Bearer)
     * أو بالرابط الموقّع (?sig=&exp=&u=) اللي السيرفر بيرجّعه في الرسالة.
     */
    fun downloadUrl(path: String): String = root + "/f/" + encodePath(path)

    /** تنزيل ملف صغير في الرام (صور مصغّرة). للملفات الكبيرة استخدم downloadToFile. */
    suspend fun download(path: String): ByteArray = withContext(Dispatchers.IO) {
        val bearer = resolveBearerIfNeeded()
        val connection = openGet(downloadUrl(path), bearer)
        try {
            val code = connection.responseCode
            if (code != 200) throw ServerStorageException(code, readBody(connection, code))
            connection.inputStream.use { it.readBytes() }
        } finally {
            connection.disconnect()
        }
    }

    /** تنزيل ملف كبير على القرص بالمسار. */
    suspend fun downloadToFile(path: String, target: File) {
        downloadUrlToFile(downloadUrl(path), target)
    }

    /** تنزيل أي رابط مرفق (attachmentUrl) على القرص لتشغيل الصوت أو فتح الملفات. */
    suspend fun downloadUrlToFile(fullUrl: String, target: File) {
        // شبكة أمان: لو حد نادى بدالة بمسار نسبي («/f/…») نبني الرابط هنا كمان،
        // بدل ما HttpURLConnection يرمي MalformedURLException: no protocol.
        val safeUrl = if (fullUrl.startsWith("http")) fullUrl else root.trimEnd('/') + (if (fullUrl.startsWith("/")) fullUrl else "/f/" + fullUrl)
        withContext(Dispatchers.IO) {
            val bearer = if (root.isNotBlank() && safeUrl.startsWith(root)) resolveBearerIfNeeded() else null
            val connection = openGet(safeUrl, bearer)
            try {
                val code = connection.responseCode
                if (code != 200) throw ServerStorageException(code, friendly(code, readBody(connection, code)))
                target.outputStream().use { output ->
                    connection.inputStream.use { input -> input.copyTo(output, 256 * 1024) }
                }
            } finally {
                connection.disconnect()
            }
        }
    }

    suspend fun getJson(
        path: String,
        query: Map<String, String> = emptyMap(),
        longPollSec: Int = 0,
        bearerOnly: Boolean = false
    ): Result<JSONObject> = withContext(Dispatchers.IO) {
        val first = withTransientRetry("GET $path") {
            getJsonOnce(path, query, longPollSec, bearerOnly, null)
        }
        if (!authFailure(first)) return@withContext first
        val signedIn = runCatching { FirebaseAuth.getInstance().currentUser }.getOrNull() != null
        if (!signedIn) {
            return@withContext Result.failure(
                ServerStorageException(401, "مش مسجل دخول — سجّل دخول بحساب Google وجرّب تاني")
            )
        }
        val retry = getJsonOnce(path, query, longPollSec, bearerOnly, freshBearer())
        android.util.Log.w("ServerStorage", "GET $path -> 401 · إعادة بتوكن متجدد: ${retry.isSuccess}")
        retry
    }

    /**
     * ٥٠٢/٥٠٣/٥٠٤ والانقطاع المؤقت: السيرفر بيدّي ٥٠٢ متقطع وهو شغال، والمستخدم
     * مكانش المفروض يشوف «السيرفر رد ٥٠٢» على أول مرة. بنعيد ٣ مرات بمهلة أطول
     * وبفاصل بينهم، وبعد كده بس بنعرض الخطأ. ٤٠١ مالوش دعوة — ده بيتعامل معاه
     * في getJson/postJson (توكن متجدد).
     */
    private suspend fun <T> withTransientRetry(label: String, attempt: suspend () -> Result<T>): Result<T> {
        var last = attempt()
        var tries = 0
        while (tries < 2 && transient(last)) {
            tries++
            val waitMs = 1_500L * tries
            android.util.Log.w(
                "ServerStorage",
                "$label -> فشل مؤقت (${last.exceptionOrNull()?.message}) · محاولة ${tries + 1} بعد ${waitMs}ms"
            )
            delay(waitMs)
            last = attempt()
        }
        return last
    }

    private fun <T> transient(result: Result<T>): Boolean {
        val err = result.exceptionOrNull() as? ServerStorageException ?: return result.isFailure
        return err.code == 0 || err.code == 408 || err.code == 502 || err.code == 503 || err.code == 504
    }

    private suspend fun getJsonOnce(
        path: String,
        query: Map<String, String>,
        longPollSec: Int,
        bearerOnly: Boolean,
        forcedBearer: String?
    ): Result<JSONObject> = withContext(Dispatchers.IO) {
        val bearer = forcedBearer ?: if (bearerOnly) requireBearer() else resolveBearerIfNeeded()
        if (bearerOnly && bearer.isNullOrBlank()) {
            return@withContext Result.failure(
                ServerStorageException(401, "سجّل دخولك الأول — الدخول بحساب Google مطلوب")
            )
        }
        val qs = if (query.isEmpty()) "" else query.entries.joinToString("&") { (k, v) ->
            java.net.URLEncoder.encode(k, "UTF-8") + "=" + java.net.URLEncoder.encode(v, "UTF-8")
        }
        val target = if (qs.isBlank()) "$root$path" else "$root$path?$qs"
        val connection = openGet(target, bearer, bearerOnly).apply {
            readTimeout = if (longPollSec > 0) (longPollSec + 15) * 1000 else 45_000
        }
        try {
            val statusCode = connection.responseCode
            val body = readBody(connection, statusCode)
            if (statusCode !in 200..299) {
                return@withContext Result.failure(ServerStorageException(statusCode, friendly(statusCode, body)))
            }
            val json = runCatching { JSONObject(body) }.getOrNull()
                ?: return@withContext Result.failure(ServerStorageException(statusCode, "bad json"))
            Result.success(json)
        } catch (e: Exception) {
            // فشل الشبكة: اقفل الاتصال (مش هينفع نعيد استخدامه).
            runCatching { connection.disconnect() }
            Result.failure(ServerStorageException(0, e.message ?: "no connection"))
        }
        // ملاحظة مقصودة: **مفيش** `disconnect()` بعد رد ناجح.
        // `disconnect()` بيقفل السوكيت، فالـkeep-alive بيموت، وكل طلب بيدفع
        // TLS handshake من جديد (~0.44 ثانية مقاسة على سيرفر المستخدم:
        // 0.72s لطلب على اتصال جديد مقابل 0.21s على اتصال مفتوح).
        // فتح الشات كان بيعمل كذا طلب ورا بعض = إحساس بلاج.
        // Body مقروء بالكامل فوق، فالسوكيت بيرجع للـpool لوحده.
    }

    suspend fun postJson(
        path: String,
        body: JSONObject = JSONObject(),
        longPollSec: Int = 0,
        bearerOnly: Boolean = false
    ): Result<JSONObject> = withContext(Dispatchers.IO) {
        val first = withTransientRetry("POST $path") {
            postOnce(path, body, longPollSec, bearerOnly, null)
        }
        if (!authFailure(first)) return@withContext first
        val signedIn = runCatching { FirebaseAuth.getInstance().currentUser }.getOrNull() != null
        if (!signedIn) {
            return@withContext Result.failure(
                ServerStorageException(401, "مش مسجل دخول — سجّل دخول بحساب Google وجرّب تاني")
            )
        }
        val retry = postOnce(path, body, longPollSec, bearerOnly, freshBearer())
        android.util.Log.w("ServerStorage", "POST $path -> 401 · إعادة بتوكن متجدد: ${retry.isSuccess}")
        retry
    }

    private suspend fun postOnce(
        path: String,
        body: JSONObject,
        longPollSec: Int,
        bearerOnly: Boolean,
        forcedBearer: String?
    ): Result<JSONObject> = withContext(Dispatchers.IO) {
        val bearer = forcedBearer ?: if (bearerOnly) requireBearer() else resolveBearerIfNeeded()
        if (bearerOnly && bearer.isNullOrBlank()) {
            return@withContext Result.failure(
                ServerStorageException(401, "سجّل دخولك الأول — الدخول بحساب Google مطلوب")
            )
        }
        val target = "$root$path"
        val connection = (URL(target).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            connectTimeout = 15_000
            readTimeout = if (longPollSec > 0) (longPollSec + 15) * 1000 else 45_000
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            if (!bearerOnly && token.isNotBlank() && target.startsWith(root)) {
                setRequestProperty("X-Token", token)
            } else if (!bearer.isNullOrBlank()) {
                setRequestProperty("Authorization", "Bearer $bearer")
            }
        }
        try {
            connection.outputStream.use { out ->
                out.write(body.toString().toByteArray(Charsets.UTF_8))
                out.flush()
            }
            val statusCode = connection.responseCode
            val responseBody = readBody(connection, statusCode)
            if (statusCode !in 200..299) {
                // لازم يبان في اللوج: الرد بالكود والجسم، مش توست بيختفي.
                android.util.Log.w(
                    "ServerStorage",
                    "POST $path -> $statusCode :: ${responseBody.take(400)}"
                )
                return@withContext Result.failure(
                    ServerStorageException(statusCode, friendly(statusCode, responseBody))
                )
            }
            val json = runCatching { JSONObject(responseBody) }.getOrNull()
                ?: return@withContext Result.failure(ServerStorageException(statusCode, "bad json"))
            Result.success(json)
        } catch (e: Exception) {
            android.util.Log.w("ServerStorage", "POST $path threw ${e.javaClass.simpleName}: ${e.message}")
            runCatching { connection.disconnect() }
            Result.failure(ServerStorageException(0, e.message ?: "no connection"))
        }
        // مفيش disconnect بعد نجاح — عشان الاتصال يفضل مفتوح ويتعاد استخدامه
        // (شوف التعليق في getJsonOnce: TLS لكل طلب = ~0.44 ثانية زيادة).
    }

    suspend fun deleteJson(
        path: String,
        body: JSONObject = JSONObject(),
        bearerOnly: Boolean = false
    ): Result<JSONObject> = withContext(Dispatchers.IO) {
        val bearer = if (bearerOnly) requireBearer() else resolveBearerIfNeeded()
        val target = "$root$path"
        val connection = (URL(target).openConnection() as HttpURLConnection).apply {
            requestMethod = "DELETE"
            doOutput = true
            connectTimeout = 15_000
            readTimeout = 30_000
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            if (!bearerOnly && token.isNotBlank() && target.startsWith(root)) {
                setRequestProperty("X-Token", token)
            } else if (!bearer.isNullOrBlank()) {
                setRequestProperty("Authorization", "Bearer $bearer")
            }
        }
        try {
            connection.outputStream.use { out ->
                out.write(body.toString().toByteArray(Charsets.UTF_8))
                out.flush()
            }
            val statusCode = connection.responseCode
            val responseBody = readBody(connection, statusCode)
            if (statusCode !in 200..299) {
                return@withContext Result.failure(
                    ServerStorageException(statusCode, friendly(statusCode, responseBody))
                )
            }
            val json = runCatching { JSONObject(responseBody) }.getOrNull()
                ?: return@withContext Result.failure(ServerStorageException(statusCode, "bad json"))
            Result.success(json)
        } catch (e: Exception) {
            // الاتصال بيتقفل في مسار الفشل بس — النجاح بيسيبه مفتوح للـkeep-alive.
            runCatching { connection.disconnect() }
            Result.failure(ServerStorageException(0, e.message ?: "no connection"))
        }
    }

    /** زي deleteJson بس بـPATCH — مسارات الدفعة اللي بتعدّل (زي دور عضو) بتستخدمه. */
    suspend fun patchJson(
        path: String,
        body: JSONObject = JSONObject(),
        bearerOnly: Boolean = false
    ): Result<JSONObject> = withContext(Dispatchers.IO) {
        val bearer = if (bearerOnly) requireBearer() else resolveBearerIfNeeded()
        val target = "$root$path"
        val connection = (URL(target).openConnection() as HttpURLConnection).apply {
            requestMethod = "PATCH"
            doOutput = true
            connectTimeout = 15_000
            readTimeout = 30_000
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            if (!bearerOnly && token.isNotBlank() && target.startsWith(root)) {
                setRequestProperty("X-Token", token)
            } else if (!bearer.isNullOrBlank()) {
                setRequestProperty("Authorization", "Bearer $bearer")
            }
        }
        try {
            connection.outputStream.use { out ->
                out.write(body.toString().toByteArray(Charsets.UTF_8))
                out.flush()
            }
            val statusCode = connection.responseCode
            val responseBody = readBody(connection, statusCode)
            if (statusCode !in 200..299) {
                return@withContext Result.failure(
                    ServerStorageException(statusCode, friendly(statusCode, responseBody))
                )
            }
            val json = runCatching { JSONObject(responseBody) }.getOrNull()
                ?: return@withContext Result.failure(ServerStorageException(statusCode, "bad json"))
            Result.success(json)
        } catch (e: Exception) {
            // الاتصال بيتقفل في مسار الفشل بس — النجاح بيسيبه مفتوح للـkeep-alive.
            runCatching { connection.disconnect() }
            Result.failure(ServerStorageException(0, e.message ?: "no connection"))
        }
    }

    /** زي postJson بس بـPUT — مسارات التقدّم بتكتب البروفايل كله في مرة. */
    suspend fun putJson(
        path: String,
        body: JSONObject = JSONObject(),
        bearerOnly: Boolean = false
    ): Result<JSONObject> = withContext(Dispatchers.IO) {
        val bearer = if (bearerOnly) requireBearer() else resolveBearerIfNeeded()
        val target = "$root$path"
        val connection = (URL(target).openConnection() as HttpURLConnection).apply {
            requestMethod = "PUT"
            doOutput = true
            connectTimeout = 15_000
            readTimeout = 30_000
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            if (!bearerOnly && token.isNotBlank() && target.startsWith(root)) {
                setRequestProperty("X-Token", token)
            } else if (!bearer.isNullOrBlank()) {
                setRequestProperty("Authorization", "Bearer $bearer")
            }
        }
        try {
            connection.outputStream.use { out ->
                out.write(body.toString().toByteArray(Charsets.UTF_8))
                out.flush()
            }
            val statusCode = connection.responseCode
            val responseBody = readBody(connection, statusCode)
            if (statusCode !in 200..299) {
                return@withContext Result.failure(
                    ServerStorageException(statusCode, friendly(statusCode, responseBody))
                )
            }
            val json = runCatching { JSONObject(responseBody) }.getOrNull()
                ?: return@withContext Result.failure(ServerStorageException(statusCode, "bad json"))
            Result.success(json)
        } catch (e: Exception) {
            // الاتصال بيتقفل في مسار الفشل بس — النجاح بيسيبه مفتوح للـkeep-alive.
            runCatching { connection.disconnect() }
            Result.failure(ServerStorageException(0, e.message ?: "no connection"))
        }
    }

    /** توكن جديد بعد 401: نمسح الجلسة المخزّنة ونجيب ID token متجدد بالإجبار. */
    private suspend fun freshBearer(): String? {
        // ملاحظة: مفيش `ServerSessionStore.clear()` هنا بقصد. المسح بيسيب الجلسة
        // فاضية لحظة، فكل الطلبات المتزامنة كانت هتبني جلسة جديدة لوحدها. إعادة
        // البناء تحت بتعمل المسح والبناء تحت قفل واحد وبحد زمني.
        runCatching { onUnauthorized?.invoke() }
        val forced = runCatching {
            firebaseIdTokenForceProvider?.invoke()?.takeIf { it.isNotBlank() }
        }.getOrNull()
        // ١) جلسة جديدة من توكن متجدد بالإجبار — ده اللي بيصلّح «epoch قديم».
        //    قبل كده كنا بنبعت توكن Firebase عريان، والسيرفر كان بيرفضه هو كمان
        //    (٦٣ مرة في لوج ٢٩ ديسمبر) فالتطبيق يعيد كل ٣ ثواني.
        if (root.isNotBlank()) {
            val rebuilt = runCatching {
                ServerSessionStore.rebuild(root) {
                    forced
                        ?: firebaseIdTokenForceProvider?.invoke()?.takeIf { it.isNotBlank() }
                        ?: firebaseIdTokenProvider?.invoke()?.takeIf { it.isNotBlank() }
                }
            }.getOrNull()
            if (!rebuilt.isNullOrBlank()) return rebuilt
        }
        // ٢) ماقدرناش نبني جلسة: توكن Firebase المتجدد أفضل من مفيش هيدر خالص.
        if (forced != null) return forced
        return runCatching { firebaseIdTokenProvider?.invoke()?.takeIf { it.isNotBlank() } }.getOrNull()
    }

    private fun authFailure(result: Result<JSONObject>): Boolean =
        (result.exceptionOrNull() as? ServerStorageException)?.code == 401

    private suspend fun resolveBearerIfNeeded(): String? {
        ServerSessionStore.ensure(root) { firebaseIdTokenProvider?.invoke()?.takeIf { it.isNotBlank() } }?.let { return it }
        // Firebase قبل التوكن القديم: وجود `server_token` قديم في الإعدادات كان بيرجّع
        // null هنا، والطلب كان بيخرج عريان من غير أي هيدر والسيرفر يرد 401.
        runCatching { firebaseIdTokenProvider?.invoke()?.takeIf { it.isNotBlank() } }.getOrNull()?.let { return it }
        return null
    }

    private suspend fun uploadStream(
        length: Long,
        contentType: String,
        pathHint: String,
        write: (OutputStream) -> Unit
    ): String = withContext(Dispatchers.IO) {
        // نفس منطق postJson: أول محاولة بالتوكن القديم (لو موجود)، ولو السيرفر
        // رد 401 بنعيد مرة واحدة بتوكن Firebase متجدد. قبل كده الرفع كان بيرمي
        // الاستثناء على أول 401، فالصوت والصورة والملف كانوا بيفشلوا عند أي
        // جهاز فيه `server_token` قديم — والنص كان شغال لأنه مش بيرفع ملف.
        val first = runCatching { uploadOnce(length, contentType, pathHint, write, null) }
        val err = first.exceptionOrNull()
        if (err is ServerStorageException && err.code == 401) {
            // مش بنشترط FirebaseAuth.currentUser: التطبيق بياخد التوكن من
            // firebaseIdTokenProvider، والـcurrentUser ممكن يكون فاضي في لحظة
            // الرفع فالإعادة ماتحصلش خالص. بنجرّب نجيب توكن متجدد، ولو رجع
            // فاضي بنقولها في اللوج صريح بدل ما نسكت.
            val fresh = runCatching { freshBearer() }.getOrNull()
            if (!fresh.isNullOrBlank()) {
                val retry = runCatching { uploadOnce(length, contentType, pathHint, write, fresh) }
                android.util.Log.w("ServerStorage", "PUT /f -> 401 · إعادة بتوكن متجدد: ${retry.isSuccess}")
                return@withContext retry.getOrThrow()
            }
            android.util.Log.w("ServerStorage", "PUT /f -> 401 · مفيش توكن Firebase متاح لإعادة المحاولة")
        }
        first.getOrThrow()
    }

    private suspend fun uploadOnce(
        length: Long,
        contentType: String,
        pathHint: String,
        write: (OutputStream) -> Unit,
        forcedBearer: String?
    ): String = withContext(Dispatchers.IO) {
        if (root.isBlank()) {
            throw ServerStorageException(0, "عنوان السيرفر مش مضبوط في الإعدادات")
        }
        if (length <= 0L) throw ServerStorageException(0, "الملف فاضي")
        if (length > MAX_BYTES) {
            throw ServerStorageException(413, "الملف أكبر من ٥٠٠ ميجا — قسّمه أو اضغطه")
        }
        val bearer = forcedBearer ?: resolveBearerIfNeeded()
        val path = normalize(pathHint)
        val connection = (URL(root + "/f/" + encodePath(path)).openConnection() as HttpURLConnection).apply {
            requestMethod = "PUT"
            doOutput = true
            connectTimeout = 15_000
            readTimeout = 600_000
            if (!forcedBearer.isNullOrBlank()) {
                // إعادة المحاولة بتوكن Firebase متجدد: الأولوية ليه على التوكن القديم.
                setRequestProperty("Authorization", "Bearer $forcedBearer")
            } else if (token.isNotBlank()) {
                setRequestProperty("X-Token", token)
            } else if (!bearer.isNullOrBlank()) {
                setRequestProperty("Authorization", "Bearer $bearer")
            }
            setRequestProperty("Content-Type", contentType)
            // لازم طول ثابت: السيرفر بيرفض chunked وبيحتاج Content-Length
            setFixedLengthStreamingMode(length)
        }
        try {
            try {
                connection.outputStream.use(write)
            } catch (io: java.io.IOException) {
                // السيرفر بيرفض (توكن غلط / حجم كبير) ويقفل بدري → الأنبوب بيتقطع
                throw ServerStorageException(0, "الاتصال اتقطع أثناء الرفع: ${io.message}")
            }
            val code = connection.responseCode
            val body = readBody(connection, code)
            if (code != 200) throw ServerStorageException(code, friendly(code, body))
            val returned = runCatching { JSONObject(body).optString("path") }.getOrDefault("")
            if (returned.isBlank()) throw ServerStorageException(code, "الرد مفيهوش path: ${body.take(120)}")
            returned
        } finally {
            connection.disconnect()
        }
    }

    /**
     * رفع snapshot المذاكرة (مواد، واجبات، امتحانات، جلسات) عبر PUT /study
     * مطابق لـ storage/API.md قسم ٥ — بدون أي توكن ثابت في الكود.
     */
    suspend fun uploadStudySnapshot(
        senderUid: String,
        subjects: List<StudySubjectPayload>,
        tasks: List<StudyTaskPayload>,
        exams: List<StudyExamPayload>,
        sessions: List<StudySessionPayload>
    ): Result<Unit> = withContext(Dispatchers.IO) {
        if (root.isBlank()) {
            return@withContext Result.failure(ServerStorageException(0, "عنوان السيرفر مش مضبوط"))
        }
        val cleanSender = senderUid.trim().take(64)
        if (cleanSender.isBlank()) {
            return@withContext Result.failure(ServerStorageException(401, "المستخدم غير مسجّل الدخول"))
        }
        val bearer = resolveBearerIfNeeded()
        if (token.isBlank() && bearer.isNullOrBlank()) {
            return@withContext Result.failure(ServerStorageException(401, "لا يوجد توكن مصادقة للسيرفر"))
        }

        val cappedSubjects = subjects.take(60)
        val cappedTasks = tasks.take(500)
        val cappedExams = exams.take(100)
        var sessionsLimit = sessions.size.coerceAtMost(3000)

        fun buildPayloadBytes(maxSessions: Int): ByteArray {
            val json = JSONObject().apply {
                put("sender", cleanSender)
                put("subjects", org.json.JSONArray().apply {
                    cappedSubjects.forEach { s ->
                        put(JSONObject().apply {
                            put("id", s.id)
                            put("name", s.name)
                            put("target_weekly_hours", s.targetWeeklyHours.coerceIn(0, 168))
                        })
                    }
                })
                put("tasks", org.json.JSONArray().apply {
                    cappedTasks.forEach { t ->
                        put(JSONObject().apply {
                            put("id", t.id)
                            put("subject_id", t.subjectId)
                            put("title", t.title)
                            put("due_at", t.dueAtMillis)
                            put("priority", t.priority)
                            put("done", t.done)
                        })
                    }
                })
                put("exams", org.json.JSONArray().apply {
                    cappedExams.forEach { e ->
                        put(JSONObject().apply {
                            put("id", e.id)
                            put("subject_id", e.subjectId)
                            put("title", e.title)
                            put("at", e.atMillis)
                            put("location", e.location)
                            put("total_topics", e.totalTopics.coerceAtLeast(0))
                            put("studied_topics", e.studiedTopics.coerceAtLeast(0))
                        })
                    }
                })
                put("sessions", org.json.JSONArray().apply {
                    sessions.take(maxSessions).forEach { sess ->
                        put(JSONObject().apply {
                            put("subject_id", sess.subjectId)
                            put("minutes", sess.minutes.coerceIn(1, 600))
                            put("started_at", sess.startedAtMillis)
                        })
                    }
                })
            }
            return json.toString().toByteArray(Charsets.UTF_8)
        }

        // احترام حد جسم طلب JSON (٦٤ كيلو في API.md)
        var bodyBytes = buildPayloadBytes(sessionsLimit)
        while (bodyBytes.size > 60_000 && sessionsLimit > 0) {
            sessionsLimit = (sessionsLimit / 2).coerceAtLeast(0)
            bodyBytes = buildPayloadBytes(sessionsLimit)
        }

        val connection = (URL("$root/study").openConnection() as HttpURLConnection).apply {
            requestMethod = "PUT"
            doOutput = true
            connectTimeout = 15_000
            readTimeout = 30_000
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            if (token.isNotBlank()) {
                setRequestProperty("X-Token", token)
            } else if (!bearer.isNullOrBlank()) {
                setRequestProperty("Authorization", "Bearer $bearer")
            }
            setFixedLengthStreamingMode(bodyBytes.size)
        }
        try {
            connection.outputStream.use { it.write(bodyBytes) }
            val code = connection.responseCode
            val body = readBody(connection, code)
            if (code !in 200..299) {
                return@withContext Result.failure(ServerStorageException(code, friendly(code, body)))
            }
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(ServerStorageException(0, e.message ?: "تعذّر رفع بيانات المذاكرة للسيرفر"))
        } finally {
            connection.disconnect()
        }
    }

    /**
     * طلب كود ربط تليجرام (٨ حروف، صالح ١٠ دقايق، استخدام واحد) عبر POST /link/code.
     * مطابق لـ storage/API.md:
     *   POST /link/code  {"sender":"<uid>"}  → {ok, code, deep_link, expires_in, bot_username}
     */
    suspend fun requestLinkCode(sender: String): Result<TelegramLinkCodeResponse> = withContext(Dispatchers.IO) {
        if (root.isBlank()) {
            return@withContext Result.failure(ServerStorageException(0, "عنوان السيرفر مش مضبوط في الإعدادات"))
        }
        val cleanSender = sender.trim().take(64)
        if (cleanSender.isBlank()) {
            return@withContext Result.failure(ServerStorageException(401, "سجّل الدخول أولًا لربط تليجرام"))
        }
        val bearer = runCatching { firebaseIdTokenProvider?.invoke()?.takeIf { it.isNotBlank() } }.getOrNull()
        if (bearer.isNullOrBlank() && token.isBlank()) {
            return@withContext Result.failure(ServerStorageException(401, "تعذّر الحصول على توكن الدخول — سجّل الدخول وجرّب تاني"))
        }

        val bodyBytes = JSONObject().apply {
            put("sender", cleanSender)
        }.toString().toByteArray(Charsets.UTF_8)

        val connection = (URL("$root/link/code").openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            connectTimeout = 15_000
            readTimeout = 30_000
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            if (!bearer.isNullOrBlank()) {
                setRequestProperty("Authorization", "Bearer $bearer")
            }
            if (token.isNotBlank()) {
                setRequestProperty("X-Token", token)
            }
            setFixedLengthStreamingMode(bodyBytes.size)
        }
        try {
            connection.outputStream.use { it.write(bodyBytes) }
            val statusCode = connection.responseCode
            val body = readBody(connection, statusCode)
            if (statusCode !in 200..299) {
                return@withContext Result.failure(ServerStorageException(statusCode, friendly(statusCode, body)))
            }
            val json = runCatching { JSONObject(body) }.getOrNull()
                ?: return@withContext Result.failure(ServerStorageException(statusCode, "رد السيرفر غير مفهوم"))
            val code = json.optString("code").trim()
            if (code.isBlank()) {
                return@withContext Result.failure(ServerStorageException(statusCode, "السيرفر لم يرجّع كود ربط"))
            }
            val deepLink = json.optString("deep_link").trim()
            val expiresIn = json.optInt("expires_in", 600).coerceAtLeast(60)
            val botUsername = json.optString("bot_username").trim().trimStart('@')
            Result.success(
                TelegramLinkCodeResponse(
                    code = code,
                    deepLink = deepLink,
                    expiresInSec = expiresIn,
                    botUsername = botUsername
                )
            )
        } catch (e: Exception) {
            // الاتصال بيتقفل في مسار الفشل بس — النجاح بيسيبه مفتوح للـkeep-alive.
            runCatching { connection.disconnect() }
            Result.failure(ServerStorageException(0, e.message ?: "تعذّر الاتصال بالسيرفر لطلب كود تليجرام"))
        }
    }

    /**
     * التحقق من حالة ربط تليجرام عبر GET /link/status (بدون body).
     * يرجّع {ok:true, linked:true, chat_id, linked_at, phone}.
     */
    suspend fun fetchLinkStatus(): Result<TelegramLinkStatus> = withContext(Dispatchers.IO) {
        if (root.isBlank()) {
            return@withContext Result.failure(ServerStorageException(0, "عنوان السيرفر مش مضبوط"))
        }
        val bearer = runCatching { firebaseIdTokenProvider?.invoke()?.takeIf { it.isNotBlank() } }.getOrNull()
        if (bearer.isNullOrBlank() && token.isBlank()) {
            return@withContext Result.failure(ServerStorageException(401, "لا يوجد توكن دخول"))
        }
        val connection = (URL("$root/link/status").openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 10_000
            readTimeout = 15_000
            if (!bearer.isNullOrBlank()) {
                setRequestProperty("Authorization", "Bearer $bearer")
            }
            if (token.isNotBlank()) {
                setRequestProperty("X-Token", token)
            }
        }
        try {
            val statusCode = connection.responseCode
            val body = readBody(connection, statusCode)
            if (statusCode !in 200..299) {
                return@withContext Result.failure(ServerStorageException(statusCode, friendly(statusCode, body)))
            }
            val json = runCatching { JSONObject(body) }.getOrNull()
                ?: return@withContext Result.failure(ServerStorageException(statusCode, "رد غير مفهوم"))
            if (!json.optBoolean("ok", true)) {
                return@withContext Result.failure(ServerStorageException(statusCode, "السيرفر لم يؤكد الحالة"))
            }
            Result.success(
                TelegramLinkStatus(
                    linked = json.optBoolean("linked", false),
                    chatId = json.optString("chat_id").trim(),
                    linkedAt = json.optLong("linked_at", 0L),
                    phone = json.optString("phone").trim()
                )
            )
        } catch (e: Exception) {
            // الاتصال بيتقفل في مسار الفشل بس — النجاح بيسيبه مفتوح للـkeep-alive.
            runCatching { connection.disconnect() }
            Result.failure(ServerStorageException(0, e.message ?: "خطأ شبكة"))
        }
    }

    private suspend fun requireBearer(): String? =
        resolveBearerIfNeeded()
            ?: runCatching { firebaseIdTokenProvider?.invoke()?.takeIf { it.isNotBlank() } }.getOrNull()

    private fun openGet(targetUrl: String, bearer: String?, bearerOnly: Boolean = false): HttpURLConnection =
        (URL(targetUrl).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 15_000
            readTimeout = 600_000
            if (!bearerOnly && token.isNotBlank() && root.isNotBlank() && targetUrl.startsWith(root) && !targetUrl.contains("token=")) {
                setRequestProperty("X-Token", token)
            } else if (!bearer.isNullOrBlank()) {
                setRequestProperty("Authorization", "Bearer $bearer")
            }
        }

    private fun readBody(connection: HttpURLConnection, code: Int): String {
        val stream = if (code in 200..299) connection.inputStream else connection.errorStream
        return runCatching { stream?.bufferedReader()?.use { it.readText() }.orEmpty() }.getOrDefault("")
    }

    private fun friendly(code: Int, body: String): String = when (code) {
        401 -> "التوكن غلط أو مش متسجل — راجع إعدادات السيرفر في التطبيق"
        403 -> "مش مسموح ترفع المسار ده"
        413 -> "الملف أكبر من ٥٠٠ ميجا"
        408 -> "الرفع وقف أكتر من دقيقتين — جرّب تاني على نت أحسن"
        429 -> "طلبات كتير — استنى شوية وجرّب تاني"
        else -> "السيرفر رد $code: ${body.take(140)}"
    }

    /** ترميز كل جزء من المسار لوحده — أسماء عربية أو مسافات بتبوظ الطلب من غير كده. */
    private fun encodePath(path: String): String =
        path.trim().trimStart('/').split('/').joinToString("/") { segment ->
            URLEncoder.encode(segment, "UTF-8").replace("+", "%20")
        }

    private fun normalize(hint: String): String {
        val clean = hint.trim().replace('\\', '/').trim('/')
        require(clean.isNotEmpty()) { "مسار فاضي" }
        require(!clean.contains("..")) { "مسار مرفوض: $hint" }
        require(clean.length <= 200) { "مسار طويل أوي" }
        return clean
    }

    companion object {
        const val MAX_BYTES: Long = 500L * 1024 * 1024

        /** مسار مقترح: batches/<cohortId>/<voice|img|files>/<uuid>.<ext> */
        fun suggestPath(cohortId: String, kind: String, extension: String): String {
            val cleanKind = when (kind) {
                "voice", "img", "files" -> kind
                else -> "files"
            }
            val cleanExt = extension.trim('.').lowercase().replace(Regex("[^a-z0-9]"), "").ifBlank { "bin" }
            val cleanCohort = cohortId.trim().ifBlank { "shared" }
            return "batches/$cleanCohort/$cleanKind/${UUID.randomUUID()}.$cleanExt"
        }
    }
}

class ServerStorageException(val code: Int, message: String) : Exception(message)

data class StudySubjectPayload(
    val id: String,
    val name: String,
    val targetWeeklyHours: Int
)

data class StudyTaskPayload(
    val id: String,
    val subjectId: String,
    val title: String,
    val dueAtMillis: Long,
    val priority: String,
    val done: Boolean
)

data class StudyExamPayload(
    val id: String,
    val subjectId: String,
    val title: String,
    val atMillis: Long,
    val location: String,
    val totalTopics: Int,
    val studiedTopics: Int
)

/**
 * عميل السيرفر من إعدادات الجهاز (serverBaseUrl + serverToken) مع توكن Firebase للحساب.
 *
 * بيرجع null لو المستخدم لسه مختارش سيرفر أو الإعدادات مش متاحة، وبيتبني بره أي
 * constructor عن قصد: أي lambda جوّه تفويض الـconstructor بتحاول تلمس `this` قبل ما الكاين يتعمل.
 */
suspend fun storageClientFor(context: Context): ServerStorageClient? = runCatching {
    val prefsRepo = UserPreferencesRepository(context.applicationContext)
    val settings = prefsRepo.userSettingsFlow.first()
    val baseUrl = ServerEndpoint.resolve(context.applicationContext, settings.serverBaseUrl)
    // نسخة المتجر بتتكلم مع السيرفر بتوكن Firebase بس. التوكن القديم المحفوظ من
    // إعداد سيرفر قديم بيتمسح مرة واحدة هنا، ومش بيتقرا خالص بعد كده.
    val storeBuild = com.example.BuildConfig.STORE_BUILD
    if (storeBuild && settings.serverToken.isNotBlank()) {
        runCatching { prefsRepo.updateServerToken("") }
    }
    if (baseUrl.isBlank()) {
        null
    } else {
        ServerStorageClient(
            baseUrl = baseUrl,
            token = if (storeBuild) "" else settings.serverToken,
            firebaseIdTokenProvider = {
                runCatching {
                    FirebaseAuth.getInstance().currentUser?.getIdToken(false)?.await()?.token
                }.getOrNull()
            },
            firebaseIdTokenForceProvider = {
                runCatching {
                    FirebaseAuth.getInstance().currentUser?.getIdToken(true)?.await()?.token
                }.getOrNull()
            },
            onUnauthorized = {
                runCatching { prefsRepo.updateServerToken("") }
            }
        )
    }
}.getOrNull()

data class StudySessionPayload(
    val subjectId: String,
    val minutes: Int,
    val startedAtMillis: Long
)

data class TelegramLinkCodeResponse(
    val code: String,
    val deepLink: String,
    val expiresInSec: Int = 600,
    val botUsername: String = ""
)

data class TelegramLinkStatus(
    val linked: Boolean,
    val chatId: String = "",
    val linkedAt: Long = 0L,
    val phone: String = ""
)
