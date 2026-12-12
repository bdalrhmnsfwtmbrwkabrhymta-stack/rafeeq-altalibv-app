package com.example.download.core.resolver

import android.content.Context
import android.util.Log
import com.example.download.core.media.MediaMergeEngine
import com.example.download.core.model.AudioLanguageOption
import com.example.download.core.model.ResolvedCollectionEntry
import com.example.download.core.model.ResolvedMediaFormat
import com.example.download.core.updater.AndroidEngineRuntimeInspector
import com.example.download.core.updater.BundledExtractorInstaller
import com.example.download.extract.HeadlessWebViewSniffer
import com.example.download.extract.SniffedMediaResult
import com.yausername.aria2c.Aria2c
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import com.yausername.youtubedl_android.mapper.VideoFormat
import com.yausername.youtubedl_android.mapper.VideoInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import java.util.concurrent.TimeUnit

data class YtDlpUpdateStatusSnapshot(
    val lastKnownVersion: String,
    val installedVersion: String,
    val lastSuccessCheckMs: Long,
    val lastAttemptMs: Long,
    val lastCheckFailed: Boolean,
    // السبب الحقيقي لآخر فشل (كود HTTP أو اسم الاستثناء ورسالته).
    // الرسالة العربية اللي بتظهر للمستخدم بتقول «مشكلة في الشبكة أو السيرفر»،
    // وده مش تشخيص: من غيره إحنا بنخمّن كل مرة. السطر ده هو اللي بيقول الحقيقة.
    val lastFailureDetail: String = ""
) {
    val hasPreviousSuccessfulCheck: Boolean
        get() = lastSuccessCheckMs > 0L && lastKnownVersion.isNotBlank()

    val effectiveDisplayVersion: String
        get() = lastKnownVersion.ifBlank { installedVersion }
}

class AndroidYtDlpGateway(private val context: Context) : YtDlpGateway {

    private val appContext = context.applicationContext
    private val initMutex = Mutex()
    private val updateMutex = Mutex()
    @Volatile
    private var initialized = false

    private val backgroundScope = kotlinx.coroutines.CoroutineScope(
        kotlinx.coroutines.SupervisorJob() + Dispatchers.IO
    )

    suspend fun ensureInitialized(): Boolean {
        if (initialized) {
            triggerBackgroundAutoUpdateIfNeeded()
            return true
        }
        return initMutex.withLock {
            if (initialized) return@withLock true
            withContext(Dispatchers.IO) {
                try {
                    // المكتبة بتهيّئ نفسها بنفسها الأول (بتفكّ الـpython والـyt-dlp بتاعها)،
                    // وبعد ما التهيئة تنجح بنحط نسختنا الأحدث مكانها. قبل كده كنا بنحط
                    // نسختنا قبل init، والمكتبة كانت بتفشل وهي بتتحقق من مجلدها — وده
                    // كان بيطلع للمستخدم كرسالة «تعذر تحديث محرك الاستخلاص» قبل أي تحميل.
                    YoutubeDL.getInstance().init(appContext)
                    runCatching { BundledExtractorInstaller.ensureInstalled(appContext) }
                    runCatching { FFmpeg.getInstance().init(appContext) }
                    runCatching { Aria2c.getInstance().init(appContext) }
                    runCatching { MediaMergeEngine.ensureRuntimeReady(appContext) }
                    initialized = true
                    triggerBackgroundAutoUpdateIfNeeded()
                    true
                } catch (t: Throwable) {
                    // الخطأ هنا كان بيتبلع، فكل رسالة فشل كانت بتقول «مشكلة في الشبكة»
                    // وإحنا مش عارفين السبب الحقيقي. بنسجّله عشان يظهر تحت الرسالة.
                    noteUpdateFailure(
                        "engine init: ${t.javaClass.simpleName}: ${t.message ?: "no message"}"
                    )
                    // إصلاح ذاتي: أشهر سبب ليه هو ملف محرك تلف في منتصف كتابة سابقة
                    // (تحديث ذاتي انقطع أو عملية اتقتلت). بنعيد نسخ النسخة المدمجة من
                    // الـAPK — وهي سليمة دائمًا — وبنهيّئ تاني مرة واحدة قبل ما نستسلم.
                    // من غير ده كان التحميل بيفشل نهائيًّا برسالة «تعذر تحديث المحرك»
                    // حتى لو النسخة المدمجة جاهزة.
                    recoverEngineInit()
                }
            }
        }
    }

    /**
     * محاولة إصلاح واحدة بعد فشل التهيئة: نسخ المحرك المدمج من الـAPK فوق الملف الحالي،
     * ثم تهيئة من جديد. بترجع true لو التهيئة نجحت في المحاولة التانية.
     */
    private fun recoverEngineInit(): Boolean {
        val reinstalled = runCatching {
            BundledExtractorInstaller.ensureInstalled(appContext, force = true)
        }.getOrDefault(false)
        noteUpdateFailure("engine init recovery: bundled reinstall = $reinstalled")
        return runCatching {
            YoutubeDL.getInstance().init(appContext)
            runCatching { FFmpeg.getInstance().init(appContext) }
            runCatching { Aria2c.getInstance().init(appContext) }
            runCatching { MediaMergeEngine.ensureRuntimeReady(appContext) }
            initialized = true
            clearUpdateFailure()
            triggerBackgroundAutoUpdateIfNeeded()
            true
        }.getOrElse { t ->
            noteUpdateFailure(
                "engine init recovery failed: ${t.javaClass.simpleName}: ${t.message ?: "no message"}"
            )
            false
        }
    }

    /**
     * يطلب تحديث المحرك في الخلفية بلا انتظار. المسار الحرج للتحميل مابيقفش عليه:
     * التحديث لو فشل أو اتأخر، التحميل بيكمّل بالنسخة اللي على الجهاز.
     */
    fun requestBackgroundUpdate() {
        runCatching { triggerBackgroundAutoUpdateIfNeeded() }
    }

    private fun triggerBackgroundAutoUpdateIfNeeded() {
        val prefs = appContext.getSharedPreferences(PREFS_UPDATER, Context.MODE_PRIVATE)
        val lastSuccessMs = prefs.getLong(KEY_LAST_AUTO_UPDATE_MS, 0L)
        val lastAttemptMs = prefs.getLong(KEY_LAST_ATTEMPT_MS, 0L)
        val lastCheckMs = maxOf(lastSuccessMs, lastAttemptMs)
        val now = System.currentTimeMillis()
        if (lastCheckMs > 0L && now - lastCheckMs < AUTO_UPDATE_INTERVAL_MS) return
        backgroundScope.launch {
            forceUpdateYtDlpNow(throttleIfRecent = true)
        }
    }

    suspend fun forceUpdateYtDlpNow(throttleIfRecent: Boolean = false): Boolean = withContext(Dispatchers.IO) {
        if (!initialized && !ensureInitialized()) return@withContext false
        updateMutex.withLock {
            val prefs = appContext.getSharedPreferences(PREFS_UPDATER, Context.MODE_PRIVATE)
            val now = System.currentTimeMillis()
            val lastSuccessMs = prefs.getLong(KEY_LAST_AUTO_UPDATE_MS, 0L)
            val lastAttemptMs = prefs.getLong(KEY_LAST_ATTEMPT_MS, 0L)
            val lastCheckMs = maxOf(lastSuccessMs, lastAttemptMs)
            if (throttleIfRecent && lastCheckMs > 0L && now - lastCheckMs < AUTO_UPDATE_INTERVAL_MS) {
                return@withLock !prefs.getBoolean(KEY_LAST_CHECK_FAILED, false) && lastSuccessMs > 0L
            }

            prefs.edit().putLong(KEY_LAST_ATTEMPT_MS, now).apply()

            val latestTag = fetchLatestReleaseTagFromRedirect()
            if (latestTag.isNullOrBlank()) {
                prefs.edit()
                    .putLong(KEY_LAST_ATTEMPT_MS, System.currentTimeMillis())
                    .putBoolean(KEY_LAST_CHECK_FAILED, true)
                    .apply()
                return@withLock false
            }

            val currentInstalled = readInstalledVersion(appContext)
            val binaryFile = File(appContext.noBackupFilesDir, "youtubedl-android/yt-dlp/yt-dlp")
            val binaryNeedsUpdate = currentInstalled != latestTag ||
                !AndroidEngineRuntimeInspector.validateStagedYtDlpArtifact(binaryFile)

            val binaryReady = if (binaryNeedsUpdate) {
                downloadAndInstallReleaseAsset(latestTag, binaryFile)
            } else {
                true
            }

            if (binaryReady) {
                clearUpdateFailure()
                val successTime = System.currentTimeMillis()
                prefs.edit()
                    .putString(KEY_LAST_KNOWN_VERSION, latestTag)
                    .putLong(KEY_LAST_AUTO_UPDATE_MS, successTime)
                    .putLong(KEY_LAST_ATTEMPT_MS, successTime)
                    .putBoolean(KEY_LAST_CHECK_FAILED, false)
                    .apply()
                runCatching {
                    appContext.getSharedPreferences(YOUTUBEDL_INTERNAL_PREFS, Context.MODE_PRIVATE)
                        .edit()
                        .putString(KEY_YOUTUBEDL_INTERNAL_VERSION, latestTag)
                        .apply()
                }
                true
            } else {
                prefs.edit()
                    .putLong(KEY_LAST_ATTEMPT_MS, System.currentTimeMillis())
                    .putBoolean(KEY_LAST_CHECK_FAILED, true)
                    .apply()
                false
            }
        }
    }

    private fun noteUpdateFailure(reason: String) {
        val text = reason.trim().ifBlank { "unknown failure" }.take(400)
        runCatching {
            appContext.getSharedPreferences(PREFS_UPDATER, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_LAST_FAILURE_DETAIL, text)
                .putLong(KEY_LAST_FAILURE_AT_MS, System.currentTimeMillis())
                .apply()
        }
        runCatching { Log.w(UPDATER_LOG_TAG, "engine update failed: $text") }
    }

    private fun clearUpdateFailure() {
        runCatching {
            appContext.getSharedPreferences(PREFS_UPDATER, Context.MODE_PRIVATE)
                .edit()
                .remove(KEY_LAST_FAILURE_DETAIL)
                .remove(KEY_LAST_FAILURE_AT_MS)
                .apply()
        }
    }

    private fun fetchLatestReleaseTagFromRedirect(): String? {
        val headReq = Request.Builder()
            .url(GITHUB_LATEST_RELEASE_URL)
            .head()
            .header("User-Agent", UPDATER_USER_AGENT)
            .header("Accept", "text/html,application/xhtml+xml")
            .build()
        var headProblem = ""
        val tagFromHead = runCatching {
            updaterHttpClient.newCall(headReq).execute().use { resp ->
                if (!resp.isSuccessful) headProblem = "HEAD HTTP ${resp.code}"
                extractTagFromRedirectedUrl(resp.request.url.toString())
            }
        }.getOrElse { t ->
            headProblem = "HEAD ${t.javaClass.simpleName}: ${t.message}"
            null
        }
        if (!tagFromHead.isNullOrBlank()) return tagFromHead

        val getReq = Request.Builder()
            .url(GITHUB_LATEST_RELEASE_URL)
            .get()
            .header("User-Agent", UPDATER_USER_AGENT)
            .header("Accept", "text/html,application/xhtml+xml")
            .build()
        var getProblem = ""
        val tagFromGet = runCatching {
            updaterHttpClient.newCall(getReq).execute().use { resp ->
                if (!resp.isSuccessful) getProblem = "GET HTTP ${resp.code}"
                extractTagFromRedirectedUrl(resp.request.url.toString())
            }
        }.getOrElse { t ->
            getProblem = "GET ${t.javaClass.simpleName}: ${t.message}"
            null
        }
        if (tagFromGet.isNullOrBlank()) {
            noteUpdateFailure(
                "release lookup failed - " +
                    headProblem.ifBlank { "HEAD returned no tag" } + " / " +
                    getProblem.ifBlank { "GET returned no tag" }
            )
        }
        return tagFromGet
    }

    /**
     * تنزيل نسخة جديدة من المحرك من إصدارات مشروع yt-dlp الرسمية بس.
     *
     * القواعد: البصمة المنشورة لازم تطابق الملف، والملف لازم يطلع zipapp سليم،
     * والتبديل بيحصل ذرّي مع الاحتفاظ بالنسخة اللي كانت شغالة كاحتياطي.
     * مفيش لحظة في المسار ده يبقى فيها التطبيق من غير محرك يشتغل بيه.
     */
    private fun downloadAndInstallReleaseAsset(tag: String, targetBinaryFile: File): Boolean {
        val assetUrl = "https://github.com/yt-dlp/yt-dlp/releases/download/$tag/yt-dlp"
        val sumsUrl = "https://github.com/yt-dlp/yt-dlp/releases/download/$tag/SHA2-256SUMS"
        val stageDir = File(appContext.cacheDir, "ytdlp_update_stage").apply { mkdirs() }
        val stagedFile = File(stageDir, "yt-dlp-$tag.tmp")
        return runCatching {
            // 1) البصمة المنشورة. من غيرها إحنا بنحطّ ملف من النت على تليفونه وخلاص.
            val expectedSha = fetchExpectedSha256(sumsUrl)
            if (expectedSha.isNullOrBlank()) {
                noteUpdateFailure("checksum list for $tag could not be read or parsed ($sumsUrl)")
                return@runCatching false
            }

            val req = Request.Builder()
                .url(assetUrl)
                .get()
                .header("User-Agent", UPDATER_USER_AGENT)
                .build()
            updaterHttpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    noteUpdateFailure("asset download HTTP ${resp.code} for $tag")
                    return@runCatching false
                }
                val body = resp.body
                if (body == null) {
                    noteUpdateFailure("asset download returned an empty body for $tag")
                    return@runCatching false
                }
                val expectedBytes = body.contentLength()
                body.byteStream().use { input ->
                    FileOutputStream(stagedFile).use { output ->
                        input.copyTo(output, bufferSize = 64 * 1024)
                        output.fd.sync()
                    }
                }
                if (expectedBytes > 0L && stagedFile.length() != expectedBytes) {
                    noteUpdateFailure(
                        "asset download incomplete for $tag: expected $expectedBytes bytes, got ${stagedFile.length()}"
                    )
                    stagedFile.delete()
                    return@runCatching false
                }
            }

            // 2) الملف لازم يطابق البصمة، ولازم يطلع zipapp سليم قبل ما يقرب من مكانه.
            val actualSha = sha256Hex(stagedFile)
            if (!actualSha.equals(expectedSha, ignoreCase = true)) {
                noteUpdateFailure("checksum mismatch for $tag: expected $expectedSha, got $actualSha")
                stagedFile.delete()
                return@runCatching false
            }
            if (!AndroidEngineRuntimeInspector.validateStagedYtDlpArtifact(stagedFile)) {
                noteUpdateFailure("downloaded asset for $tag is not a runnable yt-dlp zipapp")
                stagedFile.delete()
                return@runCatching false
            }

            // 3) تبديل ذرّي: القديم بيتنقل جنبه كاحتياطي، والجديد بياخد مكانه.
            val parent = targetBinaryFile.parentFile
            if (parent == null) {
                noteUpdateFailure("engine target path has no parent directory: ${targetBinaryFile.absolutePath}")
                return@runCatching false
            }
            parent.mkdirs()
            val previous = File(parent, targetBinaryFile.name + ".prev")
            if (targetBinaryFile.exists()) {
                runCatching { previous.delete() }
                if (!targetBinaryFile.renameTo(previous)) {
                    runCatching { targetBinaryFile.copyTo(previous, overwrite = true) }
                }
            }
            val swapped = stagedFile.renameTo(targetBinaryFile)
            if (!swapped) {
                stagedFile.copyTo(targetBinaryFile, overwrite = true)
                stagedFile.delete()
            }
            targetBinaryFile.setReadable(true, false)
            targetBinaryFile.setExecutable(true, false)

            // 4) لو الجديد مش سليم بعد التبديل، القديم بيرجع فوراً.
            if (!AndroidEngineRuntimeInspector.validateStagedYtDlpArtifact(targetBinaryFile)) {
                noteUpdateFailure("engine failed validation after the swap for $tag; previous copy restored")
                if (previous.exists()) {
                    runCatching { previous.copyTo(targetBinaryFile, overwrite = true) }
                }
                return@runCatching false
            }
            true
        }.getOrElse { t ->
            noteUpdateFailure("engine download threw ${t.javaClass.simpleName}: ${t.message}")
            runCatching { stagedFile.delete() }
            false
        }
    }

    /** البصمة الرسمية للملف yt-dlp من ملف SHA2-256SUMS اللي بينزل مع نفس الإصدار. */
    private fun fetchExpectedSha256(sumsUrl: String): String? {
        val req = Request.Builder()
            .url(sumsUrl)
            .get()
            .header("User-Agent", UPDATER_USER_AGENT)
            .build()
        return runCatching {
            updaterHttpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@runCatching null
                val text = resp.body?.string().orEmpty()
                text.lineSequence().firstNotNullOfOrNull { line ->
                    val parts = line.trim().split(Regex("\\s+"))
                    if (parts.size >= 2 && parts.last().trim() == "yt-dlp") parts.first().trim() else null
                }
            }
        }.getOrNull()
    }

    private fun sha256Hex(file: File): String {
        val digest = java.security.MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buf)
                if (read <= 0) break
                digest.update(buf, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    override suspend fun isAvailable(): Boolean = ensureInitialized()

    override suspend fun extractSingle(
        url: String,
        cookiesFile: File?,
        extraArgs: Map<String, String>
    ): Result<YtDlpExtractedInfo> = withContext(Dispatchers.IO) {
        if (!ensureInitialized()) {
            return@withContext Result.failure(IllegalStateException("yt-dlp initialization failed"))
        }

        val isYouTube = url.contains("youtube.com", ignoreCase = true) ||
            url.contains("youtu.be", ignoreCase = true)

        val variantsToTry: List<Map<String, String>> = when {
            // يوتيوب: من غير player_client، زي zajil. القائمة اليدوية بترجّع صيغ فاضية.
            isYouTube -> listOf(extraArgs)
            url.contains("tiktok.com", ignoreCase = true) && !extraArgs.containsKey("extractor-args") -> listOf(
                extraArgs,
                extraArgs + ("extractor-args" to "tiktok:api_hostname=api22-normal-c-useast2a.tiktokv.com"),
                extraArgs + ("extractor-args" to "tiktok:api_hostname=api16-normal-c-useast1a.tiktokv.com")
            )
            else -> listOf(extraArgs)
        }

        var lastError: Throwable? = null
        for (variantArgs in variantsToTry) {
            val attempt = runCatching {
                extractWithDumpSingleJson(url, cookiesFile, variantArgs)
                    ?: extractFallbackGetInfo(url, cookiesFile, variantArgs)
            }
            val info = attempt.getOrNull()
            if (info != null && info.formats.isNotEmpty()) {
                return@withContext Result.success(info)
            }
            lastError = attempt.exceptionOrNull()
        }

        // If extraction failed on YouTube or any platform, self-update yt-dlp if 12h interval elapsed and retry once!
        val updated = forceUpdateYtDlpNow(throttleIfRecent = true)
        if (updated) {
            for (variantArgs in variantsToTry.take(2)) {
                val retryAttempt = runCatching {
                    extractWithDumpSingleJson(url, cookiesFile, variantArgs)
                        ?: extractFallbackGetInfo(url, cookiesFile, variantArgs)
                }
                val info = retryAttempt.getOrNull()
                if (info != null && info.formats.isNotEmpty()) {
                    return@withContext Result.success(info)
                }
                lastError = retryAttempt.exceptionOrNull() ?: lastError
            }
        }

        Result.failure(lastError ?: IllegalStateException("yt-dlp returned no formats for $url"))
    }

    private fun extractWithDumpSingleJson(
        url: String,
        cookiesFile: File?,
        args: Map<String, String>
    ): YtDlpExtractedInfo? = runCatching {
        val req = YoutubeDLRequest(url).apply {
            addOption("--no-playlist")
            addOption("--no-warnings")
            addOption("--no-check-certificates")
            addOption("--dump-single-json")
            // لو مفيش JS runtime شغّال، منمرّرش --no-js-runtimes خالص عشان yt-dlp يقدر
            // يستخدم الـjsinterp المدمج بدل ما يقف عاجز عن حل التحدي.
            MediaMergeEngine.jsRuntimeOption(appContext)?.let {
                addOption("--no-js-runtimes")
                addOption("--js-runtimes", it)
            }
            // Zajil's isolation set: no user config file and no plugin folder can change
            // what yt-dlp does, so the run behaves the same on every phone.
            addOption("--ignore-config")
            addOption("--no-plugin-dirs")
            addOption("--no-remote-components")
            addOption("--no-cache-dir")
            args.forEach { (k, v) -> addOption("--$k", v) }
            if (cookiesFile != null && cookiesFile.exists() && cookiesFile.length() > 20L) {
                addOption("--cookies", cookiesFile.absolutePath)
            }
        }
        // NOTE: YoutubeDL.execute passes 4096-byte buffer chunks to the callback, NOT lines!
        // Always read response.out for the complete JSON payload.
        val response = YoutubeDL.getInstance().execute(req, "probe_${System.nanoTime()}", null)
        val rawOut = response.out.orEmpty().trim()
        if (rawOut.isEmpty()) return@runCatching null

        val jsonCandidate = rawOut
            .lineSequence()
            .map { it.trim() }
            .lastOrNull { it.startsWith("{") && it.endsWith("}") }
            ?: run {
                val firstBrace = rawOut.indexOf('{')
                val lastBrace = rawOut.lastIndexOf('}')
                if (firstBrace >= 0 && lastBrace > firstBrace) {
                    rawOut.substring(firstBrace, lastBrace + 1)
                } else {
                    null
                }
            }
            ?: return@runCatching null

        val jsonObj = JSONObject(jsonCandidate)
        parseRawYtDlpJson(url, jsonObj).takeIf { it.formats.isNotEmpty() }
    }.getOrNull()

    private fun extractFallbackGetInfo(
        url: String,
        cookiesFile: File?,
        args: Map<String, String>
    ): YtDlpExtractedInfo {
        val req = YoutubeDLRequest(url).apply {
            addOption("--no-playlist")
            addOption("--no-warnings")
            addOption("--no-check-certificates")
            args.forEach { (k, v) -> addOption("--$k", v) }
            if (cookiesFile != null && cookiesFile.exists() && cookiesFile.length() > 20L) {
                addOption("--cookies", cookiesFile.absolutePath)
            }
        }
        val info = YoutubeDL.getInstance().getInfo(req)
        return mapVideoInfo(url, info)
    }

    override suspend fun extractCollection(
        url: String,
        cookiesFile: File?,
        maxItems: Int
    ): Result<List<ResolvedCollectionEntry>> =
        extractCollectionInfo(url, cookiesFile, maxItems).map { it.entries }

    override suspend fun extractCollectionInfo(
        url: String,
        cookiesFile: File?,
        maxItems: Int
    ): Result<YtDlpCollectionInfo> = withContext(Dispatchers.IO) {
        if (!ensureInitialized()) {
            return@withContext Result.failure(IllegalStateException("yt-dlp initialization failed"))
        }
        runCatching {
            val isYouTubeCollection = url.contains("youtube.com", ignoreCase = true) ||
                url.contains("youtu.be", ignoreCase = true)
            val req = YoutubeDLRequest(url).apply {
                addOption("--flat-playlist")
                addOption("-J")
                addOption("--no-warnings")
                addOption("--no-check-certificates")
                addOption("--ignore-errors")
                addOption("--no-abort-on-error")
                addOption("--playlist-end", maxItems.coerceIn(1, 200).toString())
                if (cookiesFile != null && cookiesFile.exists() && cookiesFile.length() > 20L) {
                    addOption("--cookies", cookiesFile.absolutePath)
                }
            }
            val response = YoutubeDL.getInstance().execute(req, "col_${System.nanoTime()}", null)
            val rawOut = response.out.orEmpty().trim()
            val jsonCandidate = rawOut
                .lineSequence()
                .map { it.trim() }
                .lastOrNull { it.startsWith("{") && it.endsWith("}") }
                ?: run {
                    val firstBrace = rawOut.indexOf('{')
                    val lastBrace = rawOut.lastIndexOf('}')
                    if (firstBrace >= 0 && lastBrace > firstBrace) {
                        rawOut.substring(firstBrace, lastBrace + 1)
                    } else {
                        null
                    }
                }
                ?: throw IllegalStateException("yt-dlp --flat-playlist -J returned no JSON object")

            val rootObj = JSONObject(jsonCandidate)
            val playlistTitle = optCleanString(rootObj, "title").takeIf { it.isNotBlank() }
            val uploader = optCleanString(rootObj, "uploader").ifBlank { optCleanString(rootObj, "channel") }.takeIf { it.isNotBlank() }
            val entriesArr = rootObj.optJSONArray("entries") ?: JSONArray()

            val validEntries = mutableListOf<ResolvedCollectionEntry>()
            var skippedCount = 0

            for (i in 0 until entriesArr.length()) {
                if (entriesArr.isNull(i)) {
                    skippedCount++
                    continue
                }
                val entryObj = entriesArr.optJSONObject(i)
                if (entryObj == null) {
                    skippedCount++
                    continue
                }
                val rawId = optCleanString(entryObj, "id").takeIf { it.isNotBlank() && it != "NA" }
                val rawTitle = optCleanString(entryObj, "title").takeIf { it.isNotBlank() && it != "NA" }
                val availability = optCleanString(entryObj, "availability")

                if (ResolverHttpUtils.isUnavailablePlaylistEntry(rawTitle, availability)) {
                    skippedCount++
                    continue
                }

                val webpageUrl = optCleanString(entryObj, "webpage_url").takeIf { it.startsWith("http", true) }
                val directUrlField = optCleanString(entryObj, "url").takeIf { it.startsWith("http", true) }
                val entryUrl = webpageUrl
                    ?: directUrlField
                    ?: if (isYouTubeCollection && rawId != null) "https://www.youtube.com/watch?v=$rawId" else null

                if (entryUrl == null) {
                    skippedCount++
                    continue
                }

                val dur = entryObj.optDouble("duration", 0.0)
                    .takeIf { !it.isNaN() && it > 0.0 }
                    ?.toInt()
                    ?: 0

                val directThumb = optCleanString(entryObj, "thumbnail").takeIf { it.startsWith("http", true) }
                val arrayThumb = entryObj.optJSONArray("thumbnails")?.let { tArr ->
                    var best: String? = null
                    for (tIdx in tArr.length() - 1 downTo 0) {
                        val u = tArr.optJSONObject(tIdx)?.optString("url")?.trim()
                        if (!u.isNullOrBlank() && u.startsWith("http", true)) {
                            best = u
                            break
                        }
                    }
                    best
                }
                val thumbUrl = directThumb
                    ?: arrayThumb
                    ?: if (isYouTubeCollection && rawId != null) "https://i.ytimg.com/vi/$rawId/hqdefault.jpg" else null

                val seqIndex = validEntries.size + 1
                validEntries += ResolvedCollectionEntry(
                    index = seqIndex,
                    itemId = rawId ?: "item_$seqIndex",
                    title = rawTitle ?: "فيديو رقم $seqIndex",
                    url = entryUrl,
                    durationSeconds = dur,
                    thumbnailUrl = thumbUrl,
                    selected = true
                )
            }

            YtDlpCollectionInfo(
                title = playlistTitle,
                uploader = uploader,
                entries = validEntries,
                skippedCount = skippedCount
            )
        }
    }

    internal data class RawFormatNode(
        val formatId: String,
        val ext: String,
        val url: String,
        val width: Int,
        val height: Int,
        val fps: Int,
        val vcodec: String,
        val acodec: String,
        val protocol: String,
        val formatNote: String,
        val language: String,
        val languagePreference: Int,
        val isDubbed: Boolean,
        val isOriginal: Boolean,
        val tbrKbps: Double,
        val abrKbps: Double,
        val vbrKbps: Double,
        val filesize: Long,
        val filesizeApprox: Long,
        val headers: Map<String, String>
    ) {
        private val vcodecMissing: Boolean
            get() = vcodec.isBlank() || vcodec == "none" || vcodec == "null"
        private val acodecMissing: Boolean
            get() = acodec.isBlank() || acodec == "none" || acodec == "null"
        private val urlLower: String
            get() = url.lowercase(Locale.ROOT)
        private val isAudioHintUrlOrExt: Boolean
            get() = ext in AUDIO_ONLY_EXTS ||
                urlLower.contains("mime_type=audio") ||
                urlLower.contains("mime=audio") ||
                urlLower.substringBefore('?').let { p -> AUDIO_ONLY_EXTS.any { p.endsWith(".$it") } }
        private val isVideoContainerExt: Boolean
            get() = ext in VIDEO_CONTAINER_EXTS

        val hasVideo: Boolean
            get() = (!vcodecMissing) ||
                (!isAudioHintUrlOrExt && (width > 0 || height > 0 || vbrKbps > 0.0 ||
                    (isVideoContainerExt && acodecMissing && abrKbps <= 0.0)))
        val hasAudio: Boolean
            get() = (!acodecMissing) ||
                (!hasVideo && isAudioHintUrlOrExt)
        val hasDeclaredMuxedOrUnknownAudio: Boolean
            get() = hasAudio || (hasVideo && vcodecMissing && acodecMissing &&
                !formatNote.contains("video only", ignoreCase = true) &&
                !formatId.contains("dash", ignoreCase = true) &&
                !protocol.contains("dash", ignoreCase = true))
        val isVideoOnly: Boolean get() = hasVideo && !hasAudio
        val isAudioOnly: Boolean get() = !hasVideo && (hasAudio || isAudioHintUrlOrExt)
        val effectiveHeight: Int
            get() = when {
                width > 0 && height > 0 -> minOf(width, height)
                height > 0 -> height
                else -> 0
            }

        fun resolvedSizeBytes(durationSec: Int): Pair<Long, Boolean> {
            if (filesize > 0L) return filesize to false
            if (filesizeApprox > 0L) return filesizeApprox to true
            if (tbrKbps > 0.0 && durationSec > 0) {
                val est = ((tbrKbps * 1000.0 / 8.0) * durationSec).toLong()
                if (est > 0L) return est to true
            }
            return -1L to true
        }
    }

    internal fun parseRawYtDlpJson(canonicalUrl: String, info: JSONObject): YtDlpExtractedInfo {
        val durationSec = info.optDouble("duration", 0.0).toInt().coerceAtLeast(0)
        val baseHeaders = jsonObjectToHeaderMap(info.optJSONObject("http_headers"))
        val rawArr = info.optJSONArray("formats") ?: JSONArray()

        val nodes = buildList {
            for (i in 0 until rawArr.length()) {
                val f = rawArr.optJSONObject(i) ?: continue
                val streamUrl = f.optString("url").trim()
                if (!streamUrl.startsWith("http", true)) continue
                val protocol = optCleanString(f, "protocol").lowercase(Locale.ROOT)
                // Skip non-media storyboard image grids
                val ext = optCleanString(f, "ext").lowercase(Locale.ROOT)
                if (ext == "mhtml" || protocol == "mhtml") continue

                val note = optCleanString(f, "format_note")
                val lang = optCleanString(f, "language").lowercase(Locale.ROOT)
                val langPref = f.optInt("language_preference", 0)
                val lowerNote = note.lowercase(Locale.ROOT)
                val isDubbed = lowerNote.contains("dub") || lowerNote.contains("مدبلج") || lowerNote.contains("auto")
                val isOrig = lowerNote.contains("original") || langPref >= 10
                val rawVcodec = optCleanString(f, "vcodec").lowercase(Locale.ROOT).ifBlank { "none" }
                val rawAcodec = optCleanString(f, "acodec").lowercase(Locale.ROOT).ifBlank { "none" }

                add(
                    RawFormatNode(
                        formatId = optCleanString(f, "format_id").ifBlank { "fmt_$i" },
                        ext = ext.ifBlank { "mp4" },
                        url = streamUrl,
                        width = f.optInt("width", 0),
                        height = f.optInt("height", 0),
                        fps = f.optDouble("fps", 0.0).toInt().coerceAtLeast(0),
                        vcodec = rawVcodec,
                        acodec = rawAcodec,
                        protocol = protocol,
                        formatNote = note,
                        language = lang,
                        languagePreference = langPref,
                        isDubbed = isDubbed,
                        isOriginal = isOrig,
                        tbrKbps = f.optDouble("tbr", 0.0).takeIf { !it.isNaN() } ?: 0.0,
                        abrKbps = f.optDouble("abr", 0.0).takeIf { !it.isNaN() } ?: 0.0,
                        vbrKbps = f.optDouble("vbr", 0.0).takeIf { !it.isNaN() } ?: 0.0,
                        filesize = f.optLong("filesize", -1L).takeIf { it > 0L } ?: -1L,
                        filesizeApprox = f.optLong("filesize_approx", -1L).takeIf { it > 0L } ?: -1L,
                        headers = ResolverHttpUtils.defaultHeadersForUrl(
                            streamUrl,
                            jsonObjectToHeaderMap(f.optJSONObject("http_headers")).ifEmpty { baseHeaders }
                        )
                    )
                )
            }
        }

        val audioNodes = nodes.filter { it.isAudioOnly }
        val distinctAudioByLang = selectDistinctAudioByLanguage(audioNodes, durationSec)
        val primaryAudio = selectPrimaryAudioTrack(audioNodes, durationSec)

        // Check if multiple distinct language audio tracks exist (e.g. MrBeast dubbed Arabic + Original English)
        val multiLangAudioTracks = if (distinctAudioByLang.size > 1) distinctAudioByLang else emptyList()

        // Group real video streams by (effectiveHeight, fpsBucket) keeping every authentic resolution
        val videoNodes = nodes.filter { it.hasVideo }
        val builtOptions = mutableListOf<ResolvedMediaFormat>()
        val seenFormatKeys = HashSet<String>()

        val groupedVideos = videoNodes
            .groupBy { node ->
                val res = node.effectiveHeight
                val fpsTag = if (node.fps >= 48) 60 else 30
                res to fpsTag
            }
            .entries
            .sortedWith(
                compareByDescending<Map.Entry<Pair<Int, Int>, List<RawFormatNode>>> { it.key.first }
                    .thenByDescending { it.key.second }
            )

        for ((key, group) in groupedVideos) {
            val (resHeight, fpsTag) = key
            // Prefer muxed (hasAudio && hasVideo) non-manifest progressive MP4 first ONLY if we don't need DASH higher quality
            val progressive = group
                .filter { it.hasAudio && !ResolverHttpUtils.isManifestUrl(it.url) }
                .maxByOrNull { (if (it.ext == "mp4") 1_000_000_000L else 0L) + it.resolvedSizeBytes(durationSec).first.coerceAtLeast(0L) + (it.tbrKbps * 100).toLong() }

            val bestVideoOnly = group
                .maxByOrNull {
                    val h264Bonus = if (it.vcodec.startsWith("avc")) 2_000_000_000L else if (it.ext == "mp4") 1_000_000_000L else 0L
                    h264Bonus + it.resolvedSizeBytes(durationSec).first.coerceAtLeast(0L) + (it.tbrKbps * 100).toLong()
                }

            val chosen = progressive ?: bestVideoOnly ?: continue
            val chosenHasOwnAudio = chosen.hasAudio
            val pairedAudio = if (!chosenHasOwnAudio) primaryAudio else null

            val isHls = chosen.protocol.contains("m3u8") || (ResolverHttpUtils.isManifestUrl(chosen.url) && !chosen.url.contains(".mpd", true))
            val isDash = chosen.protocol.contains("dash") || chosen.url.contains(".mpd", true)
            val needsMux = (!chosenHasOwnAudio && pairedAudio != null) || isHls || isDash
            val effectivelyHasAudio = chosenHasOwnAudio || pairedAudio != null || chosen.hasDeclaredMuxedOrUnknownAudio

            val (vSize, vApprox) = chosen.resolvedSizeBytes(durationSec)
            val (aSize, aApprox) = pairedAudio?.resolvedSizeBytes(durationSec) ?: (0L to false)
            val totalEst = when {
                vSize > 0L && aSize > 0L -> vSize + aSize
                vSize > 0L -> vSize
                else -> -1L
            }

            val fpsSuffix = if (fpsTag >= 60 && chosen.fps >= 48) " ${chosen.fps}fps" else ""
            val resLabel = if (resHeight > 0) "${resHeight}p$fpsSuffix" else chosen.formatNote.ifBlank { chosen.ext.uppercase(Locale.ROOT) }
            val primaryLangLabel = buildLanguageDisplayLabel(pairedAudio ?: chosen)

            val formatExpr = if (!chosenHasOwnAudio && pairedAudio != null) {
                "${chosen.formatId}+${pairedAudio.formatId}"
            } else {
                chosen.formatId
            }

            val dedupKey = "v_${resHeight}_${fpsTag}_${pairedAudio?.language.orEmpty()}_${chosen.ext}"
            if (seenFormatKeys.add(dedupKey)) {
                val baseId = if (resHeight > 0) {
                    if (fpsTag >= 60 && chosen.fps >= 48 && builtOptions.any { it.resolutionHeight == resHeight }) {
                        "${resHeight}p_${chosen.fps}"
                    } else "${resHeight}p"
                } else {
                    chosen.formatId
                }

                builtOptions += ResolvedMediaFormat(
                    id = baseId,
                    labelAr = if (resHeight > 0) qualityLabelAr(resHeight, chosen.fps) else resLabel,
                    labelEn = resLabel,
                    subLabelAr = when {
                        !effectivelyHasAudio -> "فيديو فقط (بدون صوت في المصدر)"
                        isHls || isDash -> "بث مجزأ + دمج تلقائي"
                        needsMux -> "دمج فيديو + صوت (FFmpeg)"
                        else -> "فيديو + صوت • تحميل مباشر"
                    },
                    containerExt = if (needsMux) "mp4" else chosen.ext.takeIf { it in setOf("mp4", "webm", "mkv") } ?: "mp4",
                    mimeType = "video/mp4",
                    resolutionHeight = resHeight,
                    bitrateKbps = chosen.tbrKbps.toInt(),
                    streamUrl = chosen.url,
                    audioStreamUrl = if (!chosenHasOwnAudio) pairedAudio?.url else null,
                    formatExpression = formatExpr,
                    exactBytes = totalEst,
                    isApproximateBytes = vApprox || aApprox || totalEst <= 0L,
                    isAudioOnly = false,
                    isHls = isHls,
                    isDash = isDash,
                    needsMux = needsMux,
                    headers = chosen.headers,
                    badgeAr = badgeArForHeight(resHeight),
                    badgeEn = badgeEnForHeight(resHeight),
                    width = chosen.width,
                    fps = chosen.fps,
                    vcodec = chosen.vcodec,
                    acodec = pairedAudio?.acodec ?: chosen.acodec,
                    protocol = chosen.protocol,
                    languageCode = pairedAudio?.language ?: chosen.language,
                    languageLabel = primaryLangLabel,
                    isAutoDubbed = pairedAudio?.isDubbed ?: chosen.isDubbed,
                    isOriginalAudio = pairedAudio?.isOriginal ?: chosen.isOriginal,
                    hasVideo = true,
                    hasAudio = effectivelyHasAudio
                )
            }

            // If multi-language audio tracks exist (e.g. Arabic dubbed + English original on YouTube),
            // also expose alternate language variants cleanly for HD/FullHD tiers so user can pick dubbed or original.
            if (multiLangAudioTracks.isNotEmpty() && bestVideoOnly != null && resHeight >= 720) {
                for (altAudio in multiLangAudioTracks) {
                    if (pairedAudio != null && altAudio.formatId == pairedAudio.formatId) continue
                    if (altAudio.language == pairedAudio?.language && altAudio.isDubbed == pairedAudio.isDubbed) continue
                    val altLang = altAudio.language.ifBlank { "alt" }
                    val altKey = "v_${resHeight}_${fpsTag}_${altLang}_${altAudio.isDubbed}"
                    if (!seenFormatKeys.add(altKey)) continue
                    val (avSz, avApprox) = bestVideoOnly.resolvedSizeBytes(durationSec)
                    val (aaSz, aaApprox) = altAudio.resolvedSizeBytes(durationSec)
                    val altEst = if (avSz > 0L && aaSz > 0L) avSz + aaSz else avSz
                    val altLabel = buildLanguageDisplayLabel(altAudio)
                    builtOptions += ResolvedMediaFormat(
                        id = "${resHeight}p_${altLang}",
                        labelAr = "${qualityLabelAr(resHeight, bestVideoOnly.fps)} • $altLabel",
                        labelEn = "${resHeight}p ($altLang)",
                        subLabelAr = "دمج فيديو + مسار $altLabel (FFmpeg)",
                        containerExt = "mp4",
                        mimeType = "video/mp4",
                        resolutionHeight = resHeight,
                        bitrateKbps = bestVideoOnly.tbrKbps.toInt(),
                        streamUrl = bestVideoOnly.url,
                        audioStreamUrl = altAudio.url,
                        formatExpression = "${bestVideoOnly.formatId}+${altAudio.formatId}",
                        exactBytes = altEst,
                        isApproximateBytes = avApprox || aaApprox || altEst <= 0L,
                        isAudioOnly = false,
                        needsMux = true,
                        headers = bestVideoOnly.headers,
                        badgeAr = if (altAudio.language.startsWith("ar")) "مدبلج عربي" else altLang.uppercase(Locale.ROOT),
                        badgeEn = altLang.uppercase(Locale.ROOT),
                        width = bestVideoOnly.width,
                        fps = bestVideoOnly.fps,
                        vcodec = bestVideoOnly.vcodec,
                        acodec = altAudio.acodec,
                        protocol = bestVideoOnly.protocol,
                        languageCode = altAudio.language,
                        languageLabel = altLabel,
                        isAutoDubbed = altAudio.isDubbed,
                        isOriginalAudio = altAudio.isOriginal,
                        hasVideo = true,
                        hasAudio = true
                    )
                }
            }
        }

        // Single-URL fallback when formats array is empty in yt-dlp payload
        var fallbackAudioUrl: String? = null
        if (builtOptions.isEmpty()) {
            val topUrl = optCleanString(info, "url").takeIf { it.startsWith("http", true) }
            if (topUrl != null) {
                val topW = info.optInt("width", 0)
                val topH = info.optInt("height", 0)
                val effH = if (topW > 0 && topH > 0) minOf(topW, topH) else topH.coerceAtLeast(0)
                val isHls = ResolverHttpUtils.isManifestUrl(topUrl)
                val topVcodec = optCleanString(info, "vcodec").lowercase(Locale.ROOT)
                val topAcodec = optCleanString(info, "acodec").lowercase(Locale.ROOT)
                val topExt = optCleanString(info, "ext").lowercase(Locale.ROOT)
                val topUrlLower = topUrl.lowercase(Locale.ROOT)
                val topIsAudioOnly = topExt in AUDIO_ONLY_EXTS ||
                    topUrlLower.contains("mime_type=audio") ||
                    topUrlLower.contains("mime=audio") ||
                    (topVcodec == "none" && effH == 0 && topW == 0 && topAcodec.isNotBlank() && topAcodec != "none")
                if (topIsAudioOnly) {
                    fallbackAudioUrl = topUrl
                } else {
                    builtOptions += ResolvedMediaFormat(
                        id = if (effH > 0) "${effH}p" else "best",
                        labelAr = if (effH > 0) qualityLabelAr(effH, 0) else "أفضل جودة متاحة",
                        labelEn = if (effH > 0) "${effH}p" else "Best",
                        subLabelAr = if (isHls) "بث مجزأ + دمج تلقائي" else "تحميل مباشر سريع",
                        containerExt = topExt.takeIf { it in setOf("mp4", "webm", "mkv") } ?: "mp4",
                        mimeType = "video/mp4",
                        resolutionHeight = effH,
                        streamUrl = topUrl,
                        formatExpression = optCleanString(info, "format_id").ifBlank { "best" },
                        isHls = isHls,
                        needsMux = isHls,
                        headers = baseHeaders,
                        width = topW,
                        vcodec = topVcodec,
                        acodec = topAcodec,
                        hasVideo = true,
                        hasAudio = topAcodec != "none" || effH > 0
                    )
                }
            }
        }

        // Audio-only options (preserving multi-language choices if present + M4A & MP3)
        if (primaryAudio != null || builtOptions.isNotEmpty() || fallbackAudioUrl != null) {
            val mainAudio = primaryAudio
            val (audioSz, audioApprox) = mainAudio?.resolvedSizeBytes(durationSec) ?: (-1L to true)
            val resolvedAudioSource = mainAudio?.url ?: fallbackAudioUrl
            val directAudioUrl = resolvedAudioSource?.takeIf { !ResolverHttpUtils.isManifestUrl(it) }
            builtOptions += ResolvedMediaFormat(
                id = "audio_m4a",
                labelAr = "صوت فقط • M4A عالي النقاء",
                labelEn = "M4A",
                subLabelAr = "صوت أصلي سريع بدون فيديو",
                containerExt = "m4a",
                mimeType = "audio/mp4",
                streamUrl = directAudioUrl ?: canonicalUrl,
                formatExpression = mainAudio?.formatId ?: "bestaudio/best",
                exactBytes = audioSz,
                isApproximateBytes = audioApprox,
                isAudioOnly = true,
                isHls = directAudioUrl == null,
                needsMux = directAudioUrl == null,
                headers = mainAudio?.headers ?: baseHeaders,
                badgeAr = "صوت أصلي",
                badgeEn = "Original Audio",
                acodec = mainAudio?.acodec.orEmpty(),
                languageCode = mainAudio?.language.orEmpty(),
                languageLabel = buildLanguageDisplayLabel(mainAudio),
                hasVideo = false,
                hasAudio = true
            )

            for (langTrack in multiLangAudioTracks) {
                if (mainAudio != null && langTrack.formatId == mainAudio.formatId) continue
                val (lsz, lapprox) = langTrack.resolvedSizeBytes(durationSec)
                val langLabel = buildLanguageDisplayLabel(langTrack)
                val code = langTrack.language.ifBlank { langTrack.formatId }
                builtOptions += ResolvedMediaFormat(
                    id = "audio_m4a_$code",
                    labelAr = "صوت ($langLabel) • M4A",
                    labelEn = "M4A ($code)",
                    subLabelAr = "مسار صوتي بلغة $langLabel",
                    containerExt = "m4a",
                    mimeType = "audio/mp4",
                    streamUrl = langTrack.url,
                    formatExpression = langTrack.formatId,
                    exactBytes = lsz,
                    isApproximateBytes = lapprox,
                    isAudioOnly = true,
                    needsMux = !langTrack.ext.equals("m4a", true),
                    headers = langTrack.headers,
                    badgeAr = langLabel,
                    badgeEn = code.uppercase(Locale.ROOT),
                    acodec = langTrack.acodec,
                    languageCode = langTrack.language,
                    languageLabel = langLabel,
                    isAutoDubbed = langTrack.isDubbed,
                    isOriginalAudio = langTrack.isOriginal,
                    hasVideo = false,
                    hasAudio = true
                )
            }

            builtOptions += ResolvedMediaFormat(
                id = "audio_mp3",
                labelAr = "صوت فقط • MP3",
                labelEn = "MP3",
                subLabelAr = "تحويل تلقائي متوافق مع كل المشغلات",
                containerExt = "mp3",
                mimeType = "audio/mpeg",
                bitrateKbps = 320,
                streamUrl = resolvedAudioSource ?: canonicalUrl,
                formatExpression = mainAudio?.formatId ?: "bestaudio/best",
                exactBytes = audioSz,
                isApproximateBytes = true,
                isAudioOnly = true,
                isHls = resolvedAudioSource == null,
                needsMux = true,
                headers = mainAudio?.headers ?: baseHeaders,
                badgeAr = "للمحاضرات",
                badgeEn = "For Lectures",
                languageCode = mainAudio?.language.orEmpty(),
                languageLabel = buildLanguageDisplayLabel(mainAudio),
                hasVideo = false,
                hasAudio = true
            )
        }

        val availableAudioLanguages = buildAudioLanguageOptionsFromNodes(audioNodes)

        return YtDlpExtractedInfo(
            title = info.optString("title").takeIf { it.isNotBlank() }
                ?: ResolverHttpUtils.deriveTitleFromUrl(canonicalUrl),
            uploader = info.optString("uploader").takeIf { it.isNotBlank() }
                ?: info.optString("channel").takeIf { it.isNotBlank() },
            thumbnailUrl = info.optString("thumbnail").takeIf { it.startsWith("http", true) },
            durationSeconds = durationSec,
            baseHeaders = baseHeaders,
            formats = builtOptions,
            availableAudioLanguages = availableAudioLanguages
        )
    }

    private fun buildAudioLanguageOptionsFromNodes(audioNodes: List<RawFormatNode>): List<AudioLanguageOption> {
        val withLangOrNote = audioNodes.filter { it.language.isNotBlank() || it.formatNote.isNotBlank() }
        if (withLangOrNote.isEmpty()) return emptyList()

        data class LangEntry(
            val codeKey: String,
            val rawLangCode: String,
            val humanNameAr: String,
            val isOriginal: Boolean,
            val isDubbed: Boolean,
            val languagePreference: Int
        )

        val entries = withLangOrNote.mapNotNull { node ->
            val rawLang = node.language.trim()
            val rawNote = node.formatNote.trim()
            val humanAr = ResolverHttpUtils.humanLanguageNameAr(rawLang.ifBlank { rawNote })
            val primaryCode = if (rawLang.isNotBlank()) {
                rawLang.lowercase(Locale.ROOT).substringBefore('-').substringBefore('_')
            } else {
                when (humanAr) {
                    "العربية" -> "ar"
                    "الإنجليزية" -> "en"
                    "الفرنسية" -> "fr"
                    "الإسبانية" -> "es"
                    "الألمانية" -> "de"
                    "التركية" -> "tr"
                    "الروسية" -> "ru"
                    "الهندية" -> "hi"
                    "البرتغالية" -> "pt"
                    "الإيطالية" -> "it"
                    "اليابانية" -> "ja"
                    "الكورية" -> "ko"
                    "الصينية" -> "zh"
                    "الإندونيسية" -> "id"
                    else -> ""
                }
            }
            if (primaryCode.isBlank() && !node.isOriginal && !node.isDubbed) {
                return@mapNotNull null
            }
            val effectiveCode = rawLang.ifBlank { primaryCode.ifBlank { "original" } }
            val key = primaryCode.ifBlank { if (node.isOriginal) "orig" else rawNote.lowercase(Locale.ROOT) }
            LangEntry(
                codeKey = key,
                rawLangCode = effectiveCode,
                humanNameAr = humanAr.takeIf { it.isNotBlank() && it != rawNote } ?: ResolverHttpUtils.humanLanguageNameAr(primaryCode),
                isOriginal = node.isOriginal,
                isDubbed = node.isDubbed,
                languagePreference = node.languagePreference
            )
        }

        val grouped = entries.groupBy { it.codeKey }
        if (grouped.size <= 1) return emptyList()

        val collapsed = grouped.values.map { group ->
            group.maxWithOrNull(
                compareBy<LangEntry> { it.isOriginal }
                    .thenBy { !it.isDubbed }
                    .thenBy { it.languagePreference }
            ) ?: group.first()
        }

        val originalEntry = collapsed.firstOrNull { it.isOriginal }
            ?: collapsed.firstOrNull { !it.isDubbed }
            ?: collapsed.maxByOrNull { it.languagePreference }
            ?: collapsed.first()

        val result = mutableListOf<AudioLanguageOption>()
        result += AudioLanguageOption(
            code = originalEntry.rawLangCode.ifBlank { "original" },
            labelAr = "الأصل",
            labelEn = "Original",
            isOriginal = true
        )

        collapsed
            .filter { it.codeKey != originalEntry.codeKey }
            .sortedWith(
                compareByDescending<LangEntry> { it.codeKey == "ar" }
                    .thenBy { it.humanNameAr }
            )
            .forEach { entry ->
                val labelAr = entry.humanNameAr.ifBlank { entry.rawLangCode.uppercase(Locale.ROOT) }
                result += AudioLanguageOption(
                    code = entry.rawLangCode,
                    labelAr = labelAr,
                    labelEn = labelAr,
                    isOriginal = false
                )
            }

        return if (result.size > 1) result else emptyList()
    }

    private fun selectDistinctAudioByLanguage(
        audioNodes: List<RawFormatNode>,
        durationSec: Int
    ): List<RawFormatNode> {
        if (audioNodes.isEmpty()) return emptyList()
        return audioNodes
            .groupBy { "${it.language.ifBlank { "default" }}_${it.isDubbed}" }
            .values
            .mapNotNull { list ->
                list.maxByOrNull { node ->
                    val m4aBonus = if (node.ext == "m4a" || node.acodec.startsWith("mp4a")) 1_000_000_000L else 0L
                    m4aBonus + node.resolvedSizeBytes(durationSec).first.coerceAtLeast(0L) + (node.abrKbps * 1000).toLong()
                }
            }
            .sortedWith(
                compareByDescending<RawFormatNode> { it.isOriginal }
                    .thenByDescending { it.language == "ar" }
                    .thenByDescending { it.languagePreference }
                    .thenByDescending { it.abrKbps }
            )
    }

    private fun selectPrimaryAudioTrack(
        audioNodes: List<RawFormatNode>,
        durationSec: Int
    ): RawFormatNode? {
        if (audioNodes.isEmpty()) return null
        return audioNodes.maxByOrNull { node ->
            val arOrOriginalScore = when {
                node.isOriginal -> 3_000_000_000L
                node.language == "ar" -> 2_000_000_000L
                !node.isDubbed -> 1_500_000_000L
                else -> 0L
            }
            val m4aBonus = if (node.ext == "m4a" || node.acodec.startsWith("mp4a")) 500_000_000L else 0L
            arOrOriginalScore + m4aBonus + (node.abrKbps * 1000).toLong() + node.resolvedSizeBytes(durationSec).first.coerceAtLeast(0L)
        }
    }

    private fun buildLanguageDisplayLabel(node: RawFormatNode?): String {
        if (node == null) return "الأصلي"
        val langNameAr = ResolverHttpUtils.humanLanguageNameAr(node.language.ifBlank { node.formatNote })
        return when {
            node.isDubbed && langNameAr.isNotBlank() -> "$langNameAr (مدبلج)"
            node.isDubbed -> "مسار مدبلج"
            langNameAr.isNotBlank() && node.isOriginal -> "الأصلي ($langNameAr)"
            langNameAr.isNotBlank() -> langNameAr
            else -> "الأصلي"
        }
    }

    private fun jsonObjectToHeaderMap(obj: JSONObject?): Map<String, String> {
        if (obj == null) return emptyMap()
        return buildMap {
            val keys = obj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val v = obj.optString(k)
                if (k.isNotBlank() && v.isNotBlank()) put(k, v)
            }
        }
    }

    private fun mapVideoInfo(canonicalUrl: String, info: VideoInfo): YtDlpExtractedInfo {
        val rawFormats = info.formats.orEmpty()
        val durationSec = info.duration
        val baseHeaders = info.httpHeaders ?: emptyMap()

        val audioCandidates = rawFormats.filter { fmt ->
            val vcodec = fmt.vcodec?.lowercase(Locale.ROOT).orEmpty().takeUnless { it == "null" } ?: "none"
            val acodec = fmt.acodec?.lowercase(Locale.ROOT).orEmpty().takeUnless { it == "null" } ?: "none"
            val ext = fmt.ext?.lowercase(Locale.ROOT).orEmpty()
            val urlLower = fmt.url.orEmpty().lowercase(Locale.ROOT)
            val isAudioHint = ext in AUDIO_ONLY_EXTS || urlLower.contains("mime_type=audio") || urlLower.contains("mime=audio")
            ((vcodec == "none" || vcodec.isBlank()) && (acodec != "none" || isAudioHint)) && !fmt.url.isNullOrBlank()
        }
        val bestAudio = audioCandidates.maxByOrNull { parseSize(it, durationSec).first }

        val builtOptions = mutableListOf<ResolvedMediaFormat>()
        val videoByRes = rawFormats
            .filter { fmt ->
                val fh = fmt.height
                val fw = fmt.width
                val vcodec = fmt.vcodec?.lowercase(Locale.ROOT).orEmpty().takeUnless { it == "null" } ?: "none"
                val ext = fmt.ext?.lowercase(Locale.ROOT).orEmpty()
                val urlLower = fmt.url.orEmpty().lowercase(Locale.ROOT)
                val isAudioHint = ext in AUDIO_ONLY_EXTS || urlLower.contains("mime_type=audio") || urlLower.contains("mime=audio")
                val hasVid = (vcodec != "none" && vcodec.isNotBlank()) ||
                    (!isAudioHint && (fh > 0 || fw > 0 || ext in VIDEO_CONTAINER_EXTS))
                hasVid && !fmt.url.isNullOrBlank()
            }
            .groupBy { fmt ->
                val fw = fmt.width
                val fh = fmt.height
                if (fw > 0 && fh > 0) minOf(fw, fh) else fh
            }
            .entries
            .sortedByDescending { it.key }

        for ((h, matching) in videoByRes) {
            val progressive = matching.filter {
                val ac = it.acodec?.lowercase(Locale.ROOT) ?: "none"
                ac != "none" && !ResolverHttpUtils.isManifestUrl(it.url)
            }.maxByOrNull { (if (it.ext == "mp4") 1L else 0L) * 1_000_000_000L + parseSize(it, durationSec).first }

            val chosen = progressive ?: matching.maxByOrNull {
                val mp4Bonus = if (it.ext == "mp4") 1_000_000_000L else 0L
                mp4Bonus + parseSize(it, durationSec).first
            } ?: continue

            val isHls = ResolverHttpUtils.isManifestUrl(chosen.url)
            val isDash = chosen.url?.contains(".mpd", ignoreCase = true) == true
            val vcodecClean = chosen.vcodec?.lowercase(Locale.ROOT).orEmpty().takeUnless { it == "null" } ?: "none"
            val acodecClean = chosen.acodec?.lowercase(Locale.ROOT).orEmpty().takeUnless { it == "null" } ?: "none"
            val hasAudio = acodecClean != "none" && acodecClean.isNotBlank()
            val implicitMuxed = vcodecClean == "none" && acodecClean == "none" &&
                bestAudio == null && !isDash
            val effectivelyHasAudio = hasAudio || bestAudio != null || implicitMuxed
            val needsMux = (!hasAudio && bestAudio != null) || isHls || isDash
            val (videoSize, videoApprox) = parseSize(chosen, durationSec)
            val (audioSize, audioApprox) = if (!hasAudio && bestAudio != null) {
                parseSize(bestAudio, durationSec)
            } else {
                0L to false
            }
            val totalEst = when {
                videoSize > 0L && audioSize > 0L -> videoSize + audioSize
                videoSize > 0L -> videoSize
                else -> -1L
            }

            val formatExpr = if (!hasAudio && bestAudio?.formatId != null && chosen.formatId != null) {
                "${chosen.formatId}+${bestAudio.formatId}"
            } else {
                chosen.formatId ?: if (h > 0) "best[height<=$h]" else "best"
            }

            builtOptions += ResolvedMediaFormat(
                id = if (h > 0) "${h}p" else (chosen.formatId ?: "best"),
                labelAr = if (h > 0) qualityLabelAr(h, 0) else "أفضل جودة متاحة",
                labelEn = if (h > 0) "${h}p" else "Best",
                subLabelAr = when {
                    !effectivelyHasAudio -> "فيديو فقط (بدون صوت في المصدر)"
                    isHls || isDash -> "بث مجزأ + دمج تلقائي"
                    needsMux -> "دمج فيديو + صوت (FFmpeg)"
                    else -> "فيديو + صوت • تحميل فائق متعدد الأجزاء"
                },
                containerExt = "mp4",
                mimeType = "video/mp4",
                resolutionHeight = h,
                bitrateKbps = (chosen.tbr.toString().toDoubleOrNull() ?: 0.0).toInt(),
                streamUrl = chosen.url.orEmpty(),
                audioStreamUrl = if (!hasAudio) bestAudio?.url else null,
                formatExpression = formatExpr,
                exactBytes = totalEst,
                isApproximateBytes = videoApprox || audioApprox,
                isAudioOnly = false,
                isHls = isHls,
                isDash = isDash,
                needsMux = needsMux,
                headers = chosen.headersMap(),
                badgeAr = badgeArForHeight(h),
                badgeEn = badgeEnForHeight(h),
                width = chosen.width,
                vcodec = chosen.vcodec.orEmpty(),
                acodec = if (!hasAudio) bestAudio?.acodec.orEmpty() else chosen.acodec.orEmpty(),
                hasVideo = true,
                hasAudio = effectivelyHasAudio
            )
        }

        if (builtOptions.isNotEmpty() || bestAudio != null) {
            val (audioSz, audioApprox) = bestAudio?.let { parseSize(it, durationSec) } ?: (-1L to true)
            val directAudioUrl = bestAudio?.url?.takeIf { !ResolverHttpUtils.isManifestUrl(it) }
            builtOptions += ResolvedMediaFormat(
                id = "audio_m4a",
                labelAr = "صوت فقط • M4A عالي النقاء",
                labelEn = "M4A",
                subLabelAr = "صوت أصلي سريع بدون فيديو",
                containerExt = "m4a",
                mimeType = "audio/mp4",
                streamUrl = directAudioUrl ?: canonicalUrl,
                formatExpression = bestAudio?.formatId ?: "bestaudio/best",
                exactBytes = audioSz,
                isApproximateBytes = audioApprox,
                isAudioOnly = true,
                isHls = directAudioUrl == null,
                needsMux = directAudioUrl == null,
                headers = bestAudio?.httpHeaders ?: baseHeaders,
                badgeAr = "صوت أصلي",
                badgeEn = "Original Audio",
                hasVideo = false,
                hasAudio = true
            )
            builtOptions += ResolvedMediaFormat(
                id = "audio_mp3",
                labelAr = "صوت فقط • MP3",
                labelEn = "MP3",
                subLabelAr = "تحويل تلقائي متوافق مع كل المشغلات",
                containerExt = "mp3",
                mimeType = "audio/mpeg",
                bitrateKbps = 320,
                streamUrl = bestAudio?.url ?: canonicalUrl,
                formatExpression = bestAudio?.formatId ?: "bestaudio/best",
                exactBytes = audioSz,
                isApproximateBytes = true,
                isAudioOnly = true,
                isHls = bestAudio == null,
                needsMux = true,
                headers = bestAudio?.httpHeaders ?: baseHeaders,
                badgeAr = "للمحاضرات",
                badgeEn = "For Lectures",
                hasVideo = false,
                hasAudio = true
            )
        }

        return YtDlpExtractedInfo(
            title = info.title?.takeIf { it.isNotBlank() } ?: ResolverHttpUtils.deriveTitleFromUrl(canonicalUrl),
            uploader = info.uploader,
            thumbnailUrl = info.thumbnail,
            durationSeconds = durationSec,
            baseHeaders = baseHeaders,
            formats = builtOptions
        )
    }

    private fun parseSize(format: VideoFormat, durationSec: Int): Pair<Long, Boolean> {
        val exact = format.fileSize
        if (exact > 0L) return exact to false
        val approx = format.fileSizeApproximate
        if (approx > 0L) return approx to true
        val tbrKbps = format.tbr.toString().toDoubleOrNull() ?: 0.0
        if (tbrKbps > 0.0 && durationSec > 0) {
            val est = ((tbrKbps * 1000.0 / 8.0) * durationSec).toLong()
            if (est > 0L) return est to true
        }
        return -1L to true
    }

    private fun qualityLabelAr(h: Int, fps: Int): String {
        val fpsText = if (fps >= 48) " • ${fps}fps" else ""
        return when {
            h >= 2160 -> "${h}p • 4K فائقة الدقة$fpsText"
            h >= 1440 -> "${h}p • 2K QHD$fpsText"
            h >= 1080 -> "${h}p • Full HD$fpsText"
            h >= 720 -> "${h}p • HD$fpsText"
            h >= 480 -> "${h}p • متوسطة"
            h >= 360 -> "${h}p • اقتصادية"
            h >= 240 -> "${h}p • منخفضة"
            h > 0 -> "${h}p • أقل بيانات"
            else -> "الجودة الأصلية"
        }
    }

    private fun badgeArForHeight(h: Int): String? = when {
        h >= 2160 -> "الأوضح"
        h == 1440 -> "2K فائق"
        h == 1080 -> "Full HD"
        h == 720 -> "HD"
        h in 1..144 -> "أقل استهلاكًا للبيانات"
        else -> null
    }

    private fun badgeEnForHeight(h: Int): String? = when {
        h >= 2160 -> "Highest"
        h == 1440 -> "2K QHD"
        h == 1080 -> "Full HD"
        h == 720 -> "HD"
        h in 1..144 -> "Data Saver"
        else -> null
    }

    private fun optCleanString(obj: JSONObject, key: String): String {
        if (obj.isNull(key)) return ""
        val raw = obj.optString(key, "").trim()
        return if (raw.equals("null", ignoreCase = true)) "" else raw
    }

    private fun VideoFormat.headersMap(): Map<String, String> =
        ResolverHttpUtils.defaultHeadersForUrl(url.orEmpty(), httpHeaders ?: emptyMap())

    companion object {
        const val PREFS_UPDATER = "rafid_engine_updater"
        private const val UPDATER_LOG_TAG = "RafidEngineUpdater"
        const val KEY_LAST_AUTO_UPDATE_MS = "last_ytdlp_auto_update_ms"
        const val KEY_LAST_ATTEMPT_MS = "last_ytdlp_attempt_ms"
        const val KEY_LAST_KNOWN_VERSION = "last_ytdlp_known_version"
        const val KEY_LAST_CHECK_FAILED = "last_ytdlp_check_failed"
        const val KEY_LAST_FAILURE_DETAIL = "last_ytdlp_failure_detail"
        const val KEY_LAST_FAILURE_AT_MS = "last_ytdlp_failure_at_ms"
        const val AUTO_UPDATE_INTERVAL_MS = 24L * 60L * 60L * 1000L // مرة كل يوم
        const val GITHUB_LATEST_RELEASE_URL = "https://github.com/yt-dlp/yt-dlp/releases/latest"
        private const val UPDATER_USER_AGENT = "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36"
        private const val YOUTUBEDL_INTERNAL_PREFS = "youtubedl-android"
        private const val KEY_YOUTUBEDL_INTERNAL_VERSION = "yt-dlp-version"

        private val updaterHttpClient: OkHttpClient by lazy {
            OkHttpClient.Builder()
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(30, TimeUnit.SECONDS)
                .followRedirects(true)
                .followSslRedirects(true)
                .build()
        }

        internal fun extractTagFromRedirectedUrl(finalUrl: String): String? {
            val marker = "/releases/tag/"
            val idx = finalUrl.indexOf(marker, ignoreCase = true)
            if (idx < 0) return null
            val tag = finalUrl.substring(idx + marker.length)
                .substringBefore('?')
                .substringBefore('#')
                .trim('/')
                .trim()
            return tag.takeIf { it.isNotBlank() && !it.contains('/') }
        }

        fun readInstalledVersion(context: Context): String {
            val appCtx = context.applicationContext
            val fromPrefs = runCatching {
                appCtx.getSharedPreferences(YOUTUBEDL_INTERNAL_PREFS, Context.MODE_PRIVATE)
                    .getString(KEY_YOUTUBEDL_INTERNAL_VERSION, null)
                    .orEmpty()
                    .trim()
            }.getOrDefault("")
            if (fromPrefs.isNotBlank()) return fromPrefs
            return runCatching { YoutubeDL.getInstance().version(appCtx) }.getOrNull().orEmpty().trim()
        }

        fun getLastFailureDetail(context: Context): String {
            val appCtx = context.applicationContext
            return appCtx.getSharedPreferences(PREFS_UPDATER, Context.MODE_PRIVATE)
                .getString(KEY_LAST_FAILURE_DETAIL, null).orEmpty().trim()
        }

        fun getLastKnownVersion(context: Context): String {
            val appCtx = context.applicationContext
            val prefs = appCtx.getSharedPreferences(PREFS_UPDATER, Context.MODE_PRIVATE)
            return prefs.getString(KEY_LAST_KNOWN_VERSION, null).orEmpty().trim()
                .ifBlank { readInstalledVersion(appCtx) }
        }

        fun getUpdateStatusSnapshot(context: Context): YtDlpUpdateStatusSnapshot {
            val appCtx = context.applicationContext
            val prefs = appCtx.getSharedPreferences(PREFS_UPDATER, Context.MODE_PRIVATE)
            val lastKnown = prefs.getString(KEY_LAST_KNOWN_VERSION, null).orEmpty().trim()
            val installed = readInstalledVersion(appCtx)
            val lastSuccessMs = prefs.getLong(KEY_LAST_AUTO_UPDATE_MS, 0L)
            val lastAttemptMs = prefs.getLong(KEY_LAST_ATTEMPT_MS, 0L)
            val lastFailed = prefs.getBoolean(KEY_LAST_CHECK_FAILED, false)
            return YtDlpUpdateStatusSnapshot(
                lastKnownVersion = lastKnown,
                installedVersion = installed,
                lastSuccessCheckMs = lastSuccessMs,
                lastAttemptMs = lastAttemptMs,
                lastCheckFailed = lastFailed,
                lastFailureDetail = prefs.getString(KEY_LAST_FAILURE_DETAIL, null).orEmpty().trim()
            )
        }

        val AUDIO_ONLY_EXTS = setOf("mp3", "m4a", "aac", "opus", "ogg", "wav", "flac", "weba")
        val VIDEO_CONTAINER_EXTS = setOf("mp4", "mov", "webm", "m4v", "mkv", "ts", "3gp")
    }
}

class AndroidWebViewSniffGateway(private val context: Context) : WebViewSniffGateway {
    private val appContext = context.applicationContext
    override suspend fun sniff(url: String, timeoutMs: Long): SniffedMediaResult? =
        HeadlessWebViewSniffer.sniffMediaUrl(appContext, url, timeoutMs)
}
