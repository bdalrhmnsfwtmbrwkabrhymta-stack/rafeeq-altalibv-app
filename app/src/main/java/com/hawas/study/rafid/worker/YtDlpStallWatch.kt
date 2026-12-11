package com.hawas.study.rafid.worker

/**
 * حارس توقف لمسار yt-dlp في [RafidDownloadExecutor].
 *
 * المحرك بيبلّغ عن السرعة اللي هو شايفها، لكن مفيش حاجة كانت بتراقب البايتات اللي
 * وصلت فعلاً على الجهاز. لما الرابط يكون مقيَّد من يوتيوب التحميل بيمشي شوية وبعدين
 * يقف على 0 ك.ب/ث للأبد، والشريط بيفضل مكانه. الحارس ده بيقيس آخر لحظة اتقدّم فيها
 * بايت أو اتغيّرت فيها نسبة، ولو عدت نافذة التوقف بيقتل عملية yt-dlp عشان المسار
 * اللي فوق يقرر: يعيد المحاولة، وبعد كده يقول للمستخدم إن التحميل وقف ولية.
 *
 * نافذتين: واحدة طويلة قبل أول بايت (الاستخلاص على الموبايل ممكن يتأخر)، وواحدة
 * أقصر بعد ما البايتات تبدأ تنزل. وقت الدمج مفيش بايتات بتنزل أصلاً، فالحارس
 * بيتعطّل لما المحرك يقول إنه بدأ يدمج.
 */
internal class YtDlpStallWatch(
    private val stallWindowMs: Long = YTDLP_STALL_WINDOW_MS,
    private val firstByteGraceMs: Long = YTDLP_FIRST_BYTE_GRACE_MS
) {
    private var lastActivityAt = System.currentTimeMillis()
    private var highestBytes = 0L
    private var lastPercent = 0
    private var sawProgress = false
    private var merging = false

    @Volatile
    var killed = false
        private set

    /** أي دليل على إن التحميل لسه بيتنفّس: بايتات أكتر، نسبة أعلى، أو سرعة غير صفر. */
    @Synchronized
    fun onProgress(downloadedBytes: Long, percent: Float, speedBytesPerSec: Long) {
        var advanced = false
        if (downloadedBytes > highestBytes) {
            highestBytes = downloadedBytes
            advanced = true
        }
        val pct = percent.coerceIn(0f, 100f).toInt()
        if (pct > lastPercent) {
            lastPercent = pct
            advanced = true
        }
        if (speedBytesPerSec > 0L) advanced = true
        if (advanced) {
            sawProgress = true
            lastActivityAt = System.currentTimeMillis()
        }
    }

    @Synchronized
    fun onMerging() {
        merging = true
        lastActivityAt = System.currentTimeMillis()
    }

    @Synchronized
    fun isStalled(): Boolean {
        if (merging || killed) return false
        val window = if (sawProgress) stallWindowMs else firstByteGraceMs
        return System.currentTimeMillis() - lastActivityAt >= window
    }

    @Synchronized
    fun markKilled() {
        killed = true
    }

    @Synchronized
    fun bytes(): Long = highestBytes

    @Synchronized
    fun percent(): Int = lastPercent

    fun windowSeconds(): Long = stallWindowMs / 1000
}

/** إزاي بنسأل الحارس، بالمللي ثانية. */
internal const val YTDLP_WATCHDOG_TICK_MS = 2_000L

/** نافذة التوقف بعد ما البايتات تبدأ تنزل. */
internal const val YTDLP_STALL_WINDOW_MS = 30_000L

/** نافذة أطول قبل أول بايت، عشان الاستخلاص البطيء مايتحسبش توقف. */
// أول تحدي JavaScript في يوتيوب بياخد من دقيقة ونص لثلاث دقايق على جهاز بطيء،
// وبعد كده بيتخزن فبيبقى سريع. 90 ثانية كانت بتقتل استخراج سليم وهو شغال.
internal const val YTDLP_FIRST_BYTE_GRACE_MS = 240_000L

/** كام محاولة قبل ما نقول للمستخدم إن التحميل وقف. */
internal const val YTDLP_MAX_STALL_ATTEMPTS = 2
