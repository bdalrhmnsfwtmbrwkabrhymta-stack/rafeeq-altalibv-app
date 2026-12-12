package com.hawas.study.rafid.worker

import android.content.Context
import android.os.Build
import java.io.File

/**
 * سجل التحميل كما يراه المحرك: أسطر yt-dlp والمراحل، محفوظة على الجهاز حتى يستطيع
 * المستخدم إرسالها بضغطة واحدة.
 *
 * السبب: رسالة «تعذر تحديث محرك الاستخلاص» كانت تقول للمستخدم إن هناك مشكلة في الشبكة،
 * وإحنا لا نملك سطرًا واحدًا من المحرك نفسه. الملف ده هو الحقيقة التي تُرسل إلينا.
 */
object RafidDownloadLogs {

    private const val MAX_LINES = 400
    private const val DIR_NAME = "download-logs"

    private fun dir(context: Context): File =
        File(context.applicationContext.filesDir, DIR_NAME).apply { runCatching { mkdirs() } }

    fun file(context: Context, downloadId: String): File =
        File(dir(context), "$downloadId.log")

    fun hasLog(context: Context, downloadId: String): Boolean =
        runCatching { file(context, downloadId).let { it.exists() && it.length() > 0L } }
            .getOrDefault(false)

    /** يكتب السجل مع رأس فيه معلومات الجهاز والبناء، ثم آخر [MAX_LINES] سطرًا. */
    fun write(
        context: Context,
        downloadId: String,
        lines: List<String>,
        reason: String? = null,
        bytesDownloaded: Long = 0L,
        totalBytes: Long = 0L
    ) {
        runCatching {
            val header = buildList {
                add("# سجل التحميل - مُتعلِّم")
                add("# downloadId: $downloadId")
                add("# الوقت: ${java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.US).format(java.util.Date())}")
                add("# الجهاز: ${Build.MANUFACTURER} ${Build.MODEL} - Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
                add("# المعمارية: ${Build.SUPPORTED_ABIS.joinToString(",")}")
                add("# الحجم: $bytesDownloaded / $totalBytes")
                if (!reason.isNullOrBlank()) add("# السبب: ${reason.take(400)}")
                add("# ---")
            }
            val body = if (lines.size > MAX_LINES) lines.takeLast(MAX_LINES) else lines
            file(context, downloadId).writeText((header + body).joinToString("\n"), Charsets.UTF_8)
        }
    }

    fun read(context: Context, downloadId: String): String =
        runCatching {
            val f = file(context, downloadId)
            if (f.exists()) f.readText(Charsets.UTF_8).take(60_000) else ""
        }.getOrDefault("")

    fun clear(context: Context, downloadId: String) {
        runCatching { file(context, downloadId).delete() }
    }
}
