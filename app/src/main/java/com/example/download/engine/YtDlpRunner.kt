package com.example.download.engine

import com.example.download.core.resolver.AndroidYtDlpGateway
import android.content.Context
import com.example.download.core.media.MediaMergeEngine
import com.example.download.core.model.DownloadEngineException
import com.example.download.core.model.DownloadError
import com.example.download.data.DownloadEntity
import com.example.download.data.DownloadSettingsRepo
import com.example.download.data.LiveProgressSnapshot
import com.example.download.extract.LinkExtractor
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

class YtDlpRunner(
    private val context: Context,
    private val settingsRepo: DownloadSettingsRepo
) {
    private companion object {
        /** لو مفيش بايت واحد نزل خلال المدة دي، التحميل متوقف مش بطيء. */
        const val STALL_TIMEOUT_MS = 60_000L
    }

    suspend fun executeDownload(
        entity: DownloadEntity,
        speedLimitKBps: Int,
        onMerging: suspend () -> Unit,
        onProgress: (downloadedBytes: Long, totalBytes: Long, snapshot: LiveProgressSnapshot) -> Unit
    ): File = withContext(Dispatchers.IO) {
        if (!LinkExtractor.ensureInitialized(context)) {
            val updateDetail = AndroidYtDlpGateway.getLastFailureDetail(context)
            throw DownloadEngineException(
                DownloadError.EngineUpdateFailed(
                    "yt-dlp/FFmpeg engine unavailable" +
                        if (updateDetail.isBlank()) "" else " - last update failure: $updateDetail",
                    diagnostics = com.example.download.core.media.EngineDiagnostics.summary(context)
                )
            )
        }

        val runtimePaths = MediaMergeEngine.ensureRuntimeReady(context)
        val tempBase = StorageHelper.prepareYtDlpTempBase(context, entity.id)
        val outputTemplate = "${tempBase.absolutePath}.%(ext)s"
        val storedHeaders = decodeHeaders(entity.headersJson)

        fun buildRequest(extraExtractorArgs: String? = null, formatOverride: String? = null): YoutubeDLRequest =
            YoutubeDLRequest(entity.originalUrl).apply {
                addOption("--no-playlist")
                addOption("--no-warnings")
                addOption("--no-check-certificates")
                addOption("--continue")
                addOption("--newline")
                addOption("--no-mtime")
                addOption("--http-chunk-size", "10M")
                addOption("--retries", "10")
                addOption("--fragment-retries", "10")
                addOption("--socket-timeout", "20")
                addOption("--throttled-rate", "100K")
                addOption("--retry-sleep", "http:exp=1:20")
                addOption("--retry-sleep", "fragment:exp=1:20")
                addOption("--part")
                addOption("--no-abort-on-error")
                addOption("--progress-delta", "0.3")
                // يوتيوب بيعمل throttle للاتصالات المتوازية: aria2c بثمانية اتصالات
                // بيوصل لحد معيّن بعدين يقف عند صفر. يوتيوب بيروح للمحرك الأصلي،
                // و aria2c بيفضل للملفات المباشرة اللي بيستفيد منها فعلاً.
                val isYouTube = entity.originalUrl.contains("youtube.com", true) ||
                    entity.originalUrl.contains("youtu.be", true)
                if (isYouTube) {
                    addOption("--downloader", "native")
                    // الرقم ده متقاس، مش مزاج: على نفس البث، السقف الحقيقي كان
                    // 4.93 م.ب/ث لاتصال واحد، 11.73 لأربعة، 16.43 لتمانية، 23.34 لستاشر
                    // (مقاس بالساعة الحقيقية مش بسرعة yt-dlp المعلنة).
                    // يوتيوب نفسه مش قادر أقيسه من هنا (بيرد بفحص بوت)، فبياخد خطوة
                    // تحت السقف المتقاس لحد ما المشي يطبع سرعة حقيقية على الجهاز.
                    addOption("--concurrent-fragments", "8")
                } else if (entity.originalUrl.contains("youtube.com", true) || entity.originalUrl.contains("youtu.be", true)) {
                    // زي zajil: ليوتيوب بنستخدم محمّل yt-dlp نفسه. aria2c بيقسّم الطلب
                    // على اتصالات كتير، ويوتيوب بيردّ عليها بالخنق بدل السرعة.
                    addOption("--downloader", "native")
                } else {
                    addOption("--downloader", "aria2c")
                    addOption("--downloader-args", "aria2c:-x8 -s8 -k1M --file-allocation=none --console-log-level=warn")
                    // المقاطع (HLS/DASH) بتتنزّل بالتوازي من غير ما الرابط الواحد يتحمّل
                    // كله على اتصال واحد: ده اللي بيستفيد من الأجزاء.
                    addOption("--concurrent-fragments", "16")
                }
                addOption("--downloader", "dash,m3u8:native")
                // yt-dlp بيشغّل Deno افتراضيًا وبياخد أي deno موجود في PATH قبل
                // أي حاجة؛ بنقفل الافتراضي الأول وبعدين نحدد QuickJS بتاعنا بالمسار
                // الكامل، عشان الـJS اللي بيحل تحدي يوتيوب يبقى هو هو دايمًا.
                // من غير JS runtime فعلي، --no-js-runtimes بيمنع yt-dlp من أي محاولة لحل
                // تحدي يوتيوب، فالسرعة تقف على صفر. بنمرّرها بس لما يكون عندنا runtime شغّال.
                MediaMergeEngine.jsRuntimeOption(context)?.let {
                    addOption("--no-js-runtimes")
                    addOption("--js-runtimes", it)
                }
                // Zajil's isolation set: no user config file and no plugin folder can change
                // what yt-dlp does, so the run behaves the same on every phone.
                addOption("--ignore-config")
                addOption("--no-plugin-dirs")
                addOption("--no-remote-components")
                addOption("--no-cache-dir")
                // yt-dlp لما بتاخد مجلد بتدوّر جواه على ملف اسمه «ffmpeg» بالظبط،
                // واحنا الملف عندنا libffmpeg.so. فلما نسلمها المجلد مابتلاقيش حاجة
                // وبتفشل في الدمج، وده اللي بيخلي الفيديو الطويل (صوت وصورة منفصلين)
                // يفشل والشورت (ملف واحد جاهز) ينزل. نسلمها الملف نفسه بدل المجلد:
                // كودها بياخد الاسم اللي فيه «ffmpeg» ويبدّله بـ«ffprobe»، فالملفين
                // بيتحلّوا من نفس المكان القابل للتنفيذ.
                addOption("--ffmpeg-location", (runtimePaths.ffmpegBinary ?: File(runtimePaths.binDir, "libffmpeg.so")).absolutePath)
                addOption("-o", outputTemplate)

                if (speedLimitKBps > 0) {
                    addOption("--limit-rate", "${speedLimitKBps}K")
                }

                storedHeaders.forEach { (k, v) ->
                    when {
                        k.equals("User-Agent", true) -> addOption("--user-agent", v)
                        else -> addOption("--add-header", "$k:$v")
                    }
                }
                if (storedHeaders.keys.none { it.equals("Referer", true) } && !entity.referer.isNullOrBlank()) {
                    addOption("--add-header", "Referer:${entity.referer}")
                }

                val cookiesFile = settingsRepo.getCookiesFile()
                if (cookiesFile.exists() && cookiesFile.length() > 20L) {
                    addOption("--cookies", cookiesFile.absolutePath)
                }

                if (!extraExtractorArgs.isNullOrBlank()) {
                    addOption("--extractor-args", extraExtractorArgs)
                } else if (entity.originalUrl.contains("youtube.com", ignoreCase = true) ||
                    entity.originalUrl.contains("youtu.be", ignoreCase = true)
                ) {
                    // zajil مبتحددش player_client خالص؛ القائمة اليدوية هي أول حاجة بنشك فيها
                    addOption("--extractor-retries", "3")
                }

                if (entity.isAudioOnly) {
                    val audioFmtSelector = formatOverride?.takeIf { it.isNotBlank() }
                        ?: entity.formatId?.takeIf { it.isNotBlank() }
                    if (!audioFmtSelector.isNullOrBlank()) {
                        addOption("-f", audioFmtSelector)
                    }
                    addOption("-x")
                    val audioFmt = if (entity.fileName.endsWith(".mp3", true)) "mp3" else "m4a"
                    addOption("--audio-format", audioFmt)
                    addOption("--audio-quality", "0")
                } else {
                    val fmt = formatOverride?.takeIf { it.isNotBlank() }
                        ?: entity.formatId?.takeIf { it.isNotBlank() }
                        ?: "bestvideo[ext=mp4]+bestaudio[ext=m4a]/bestvideo+bestaudio/best"
                    addOption("-f", fmt)
                    addOption("--merge-output-format", "mp4")
                }
            }

        val processId = processIdFor(entity.id)
        var lastUiEmitMs = 0L
        val triggeredMerge = AtomicBoolean(false)
        var knownTotal = entity.totalBytes

        val requestsToTry = if (entity.originalUrl.contains("tiktok.com", ignoreCase = true)) {
            listOf(
                buildRequest(null),
                buildRequest("tiktok:api_hostname=api22-normal-c-useast2a.tiktokv.com"),
                buildRequest("tiktok:api_hostname=api16-normal-c-useast1a.tiktokv.com")
            )
        } else if (!entity.isAudioOnly) {
            val h264FallbackFmt = "bestvideo[height<=1080][vcodec^=avc1]+bestaudio[ext=m4a]/bestvideo[height<=1080][ext=mp4]+bestaudio[ext=m4a]/bestvideo[height<=1080]+bestaudio/best[height<=1080][ext=mp4]/best[ext=mp4]/best"
            val progressiveFmt = "best[height<=720][ext=mp4]/best[ext=mp4]/best"
            listOfNotNull(
                buildRequest(null),
                if (entity.formatId != h264FallbackFmt) buildRequest(null, h264FallbackFmt) else null,
                if (entity.formatId != progressiveFmt) buildRequest(null, progressiveFmt) else null
            )
        } else {
            listOfNotNull(
                buildRequest(null),
                if (!entity.formatId.isNullOrBlank() && entity.formatId != "bestaudio/best") buildRequest(null, "bestaudio/best") else null
            )
        }

        var lastException: Throwable? = null
        // حارس التوقف: من غير كده الشريط يفضل على 0 ك.ب/ث للأبد.
        val lastActivityAt = java.util.concurrent.atomic.AtomicLong(System.currentTimeMillis())
        val stallDetected = AtomicBoolean(false)
        var lastPercentSeen = -1f
        // السرعة اللي بنعرضها بتتحسب من البايتات اللي وصلت فعلاً على الزمن،
        // مش من رقم المحرك. المحرك بيبالغ في سرعة التحميل المجزّأ (قِسنا 101
        // و174 م.ب/ث لتحميل حقيقي معدّله 16.4 و23.3)، فالرقم بتاعه بيكدب على
        // المستخدم والشريط بيخلص بدري ويقف عند 100%.
        var lastSpeedSampleMs = 0L
        var lastSpeedSampleBytes = 0L
        var measuredSpeedBps = 0.0
        val watchdog = launch {
            while (true) {
                delay(5_000)
                if (System.currentTimeMillis() - lastActivityAt.get() > STALL_TIMEOUT_MS) {
                    stallDetected.set(true)
                    runCatching { YoutubeDL.getInstance().destroyProcessById(processId) }
                    break
                }
            }
        }

        var executedSuccessfully = false
        for (req in requestsToTry) {
            lastException = null
            // الحارس بيشتغل لكل محاولة لوحدها: لو محاولة وقفت وطلعنا اللي بعدها
            // نجحت، النجاح هو اللي بيتحسب. قبل كده كان وقفة في أول محاولة بترمي
            // DownloadStalled بعد ما المحاولة التانية تكون نزّلت الملف كله.
            stallDetected.set(false)
            lastActivityAt.set(System.currentTimeMillis())
            try {
                YoutubeDL.getInstance().execute(req, processId) { progress, etaInSeconds, line ->
                    val now = System.currentTimeMillis()
                    val cleanLine = line ?: ""
                    if ((cleanLine.contains("[Merger]", true) ||
                            cleanLine.contains("[ExtractAudio]", true) ||
                            cleanLine.contains("[FixupM3u8]", true) ||
                            cleanLine.contains("Fixing", true)) &&
                        triggeredMerge.compareAndSet(false, true)
                    ) {
                        runCatching {
                            runBlocking { onMerging() }
                        }
                    }

                    val parsedSpeed = parseSpeedBytesPerSec(cleanLine)
                    val parsedTotal = parseTotalBytes(cleanLine)?.takeIf { it > 0L } ?: knownTotal
                    if (parsedTotal > 0L) knownTotal = parsedTotal

                    val clampedPercent = progress.coerceIn(0f, 100f)
                    if (clampedPercent > lastPercentSeen) {
                        lastPercentSeen = clampedPercent
                        lastActivityAt.set(now)
                    }
                    val estDownloaded = if (knownTotal > 0L) {
                        ((clampedPercent / 100f) * knownTotal).toLong()
                    } else {
                        (clampedPercent * 1024f).toLong()
                    }

                    if (lastSpeedSampleMs == 0L) {
                        lastSpeedSampleMs = now
                        lastSpeedSampleBytes = estDownloaded
                    } else if (now - lastSpeedSampleMs >= 1_000L) {
                        val dtSeconds = (now - lastSpeedSampleMs) / 1000.0
                        val deltaBytes = (estDownloaded - lastSpeedSampleBytes).coerceAtLeast(0L)
                        val instantBps = if (dtSeconds > 0.0) deltaBytes / dtSeconds else 0.0
                        measuredSpeedBps = if (measuredSpeedBps <= 0.0) instantBps else measuredSpeedBps * 0.6 + instantBps * 0.4
                        lastSpeedSampleMs = now
                        lastSpeedSampleBytes = estDownloaded
                    }

                    if (now - lastUiEmitMs >= 450L) {
                        lastUiEmitMs = now
                        onProgress(
                            estDownloaded,
                            knownTotal,
                            LiveProgressSnapshot(
                                speedBytesPerSec = measuredSpeedBps.toLong(),
                                etaSeconds = etaInSeconds.coerceAtLeast(-1L),
                                activeThreads = if (triggeredMerge.get()) 1 else 8
                            )
                        )
                    }
                }
                executedSuccessfully = true
                break
            } catch (t: Throwable) {
                lastException = t
            }
        }

        watchdog.cancel()
        if (!executedSuccessfully && stallDetected.get()) {
            throw DownloadEngineException(
                DownloadError.DownloadStalled(
                    "no progress for ${STALL_TIMEOUT_MS / 1000}s at ${lastPercentSeen.coerceAtLeast(0f).toInt()}%"
                )
            )
        }

        if (!executedSuccessfully) {
            val err = lastException
            if (triggeredMerge.get() && err != null) {
                throw DownloadEngineException(
                    DownloadError.MergeFailed("FFmpeg merge interrupted while keeping partial files intact: ${err.message}"),
                    err
                )
            }
            if (err != null) throw err
        }

        val parentDir = tempBase.parentFile ?: StorageHelper.getTempPartDir(context)
        val producedCandidates = parentDir.listFiles()
            ?.filter {
                it.name.startsWith(tempBase.name + ".") &&
                    !it.name.endsWith(".part") &&
                    !it.name.endsWith(".ytdl") &&
                    it.length() > 0L
            }
            .orEmpty()

        val desiredExt = entity.fileName.substringAfterLast('.', if (entity.isAudioOnly) "m4a" else "mp4")
        val finalFile: File = if (!entity.isAudioOnly && producedCandidates.size >= 2) {
            val videoPart = producedCandidates.firstOrNull {
                val ext = it.extension.lowercase(Locale.ROOT)
                ext !in setOf("m4a", "mp3", "aac", "opus", "ogg", "wav", "flac")
            }
            val audioPart = producedCandidates.firstOrNull { it != videoPart }
            if (videoPart != null && audioPart != null) {
                runCatching { onMerging() }
                val mergedOut = File(parentDir, "${tempBase.name}_merged.$desiredExt")
                MediaMergeEngine.muxTracksWithFfmpeg(
                    context = context,
                    primaryMediaFile = videoPart,
                    secondaryAudioFile = audioPart,
                    desiredOutputFile = mergedOut,
                    desiredExtension = desiredExt,
                    audioOnly = false
                ).outputFile
            } else {
                producedCandidates.maxByOrNull { it.lastModified() }
            }
        } else {
            producedCandidates.maxByOrNull { it.lastModified() }
        } ?: throw DownloadEngineException(
            DownloadError.MergeFailed("لم يتم العثور على الملف النهائي بعد الدمج (تم الحفاظ على الأجزاء المؤقتة)")
        )

        val isImageOrDoc = entity.mimeType.startsWith("image/") || entity.mimeType.contains("pdf", true)
        MediaMergeEngine.verifyFinalArtifact(
            context = context,
            file = finalFile,
            requireVideo = !entity.isAudioOnly && !isImageOrDoc,
            requireAudio = entity.isAudioOnly || (!isImageOrDoc && entity.needsMux),
            isImageOrDocument = isImageOrDoc
        )

        finalFile
    }

    private fun decodeHeaders(json: String?): Map<String, String> {
        if (json.isNullOrBlank()) return emptyMap()
        return runCatching {
            val obj = JSONObject(json)
            buildMap {
                obj.keys().forEach { key ->
                    val v = obj.optString(key)
                    if (key.isNotBlank() && v.isNotBlank()) put(key, v)
                }
            }
        }.getOrDefault(emptyMap())
    }

    fun cancelOrPauseProcess(downloadId: String) {
        runCatching {
            YoutubeDL.getInstance().destroyProcessById(processIdFor(downloadId))
        }
    }

    private fun processIdFor(downloadId: String): String = "dl_$downloadId"

    private fun parseSpeedBytesPerSec(line: String): Long {
        val match = Regex("""at\s+([\d.]+)\s*(KiB|MiB|GiB|KB|MB|GB)/s""", RegexOption.IGNORE_CASE).find(line)
            ?: return 0L
        val num = match.groupValues[1].toDoubleOrNull() ?: return 0L
        return when (match.groupValues[2].lowercase(Locale.ROOT)) {
            "kib", "kb" -> (num * 1024.0).toLong()
            "mib", "mb" -> (num * 1024.0 * 1024.0).toLong()
            "gib", "gb" -> (num * 1024.0 * 1024.0 * 1024.0).toLong()
            else -> 0L
        }
    }

    private fun parseTotalBytes(line: String): Long? {
        val match = Regex("""of\s+~?([\d.]+)\s*(KiB|MiB|GiB|KB|MB|GB)""", RegexOption.IGNORE_CASE).find(line)
            ?: return null
        val num = match.groupValues[1].toDoubleOrNull() ?: return null
        return when (match.groupValues[2].lowercase(Locale.ROOT)) {
            "kib", "kb" -> (num * 1024.0).toLong()
            "mib", "mb" -> (num * 1024.0 * 1024.0).toLong()
            "gib", "gb" -> (num * 1024.0 * 1024.0 * 1024.0).toLong()
            else -> null
        }
    }
}
