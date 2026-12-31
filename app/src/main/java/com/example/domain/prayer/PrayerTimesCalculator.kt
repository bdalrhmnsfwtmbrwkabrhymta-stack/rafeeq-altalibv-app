package com.example.domain.prayer

import com.example.data.prayer.PrayerTimeCalculator
import java.util.Date

enum class CalculationMethod(val titleArabic: String, val fajrAngle: Double, val ishaAngle: Double) {
    EGYPTIAN("الهيئة المصرية العامة للمساحة", 19.5, 17.5),
    UMM_AL_QURA("أم القرى - مكة المكرمة", 18.5, 0.0),
    MWL("رابطة العالم الإسلامي", 18.0, 17.0),
    ISNA("الجمعية الإسلامية لأمريكا الشمالية (ISNA)", 15.0, 15.0),
    KARACHI("جامعة العلوم الإسلامية بكراتشي", 18.0, 18.0)
}

data class PrayerTime(
    val id: String,
    val nameArabic: String,
    val nameEnglish: String,
    val timeString: String,
    val timestampMillis: Long,
    val isNext: Boolean = false
)

data class PrayerTimesResult(
    val fajr: PrayerTime,
    val sunrise: PrayerTime,
    val dhuhr: PrayerTime,
    val asr: PrayerTime,
    val maghrib: PrayerTime,
    val isha: PrayerTime,
    val nextPrayerName: String,
    val nextPrayerTimeMs: Long,
    val timeRemainingString: String,
    val hijriDateString: String,
    val isOnlineSynced: Boolean = false,
    val isSummerTimeActive: Boolean = false,
    val dstMode: String = "AUTO",
    val dstStatusText: String = "",
    /** false = الأرقام مستحيلة، فالشاشات بتقول «مش متاحة» بدل ما تعرضها. */
    val isPlausible: Boolean = true
)

/**
 * فحص منطقي لمواقيت اليوم — مصدر واحد للرئيسية وشاشة المواقيت.
 *
 * لقطة ١٣ (حساب Ukiah على إيميوليتر بمنطقة تانية) طلعت الفجر ٧:١٧ م والظهر
 * ١:٠٦ ص. الظهر ١ ص مستحيل في أي توقيت، فبدل ما نعرض أرقام غلط في تطبيق
 * ديني، الكارت بيقول «مش متاحة».
 */
object PrayerTimePlausibility {
    // TODO: المدى ده مضبوط لمصر. مستخدم في أوروبا في الصيف (شروق ٣:٣٠ مثلاً)
    // هيتعامل معاه كـ«مش متاحة» — محتاج مدى حسب خط العرض، مش حل دلوقتي.
    fun check(
        sunriseMs: Long,
        dhuhrMs: Long,
        maghribMs: Long,
        timeZone: java.util.TimeZone? = null
    ): Boolean {
        // رن ٤١–٤٦: المواقيت كانت بتتحسب صح (بتوقيت القاهرة) وتطلع «مش متاحة»
        // على الإيموليتور، لأن الفحص كان بياخد الساعة من **توقيت الجهاز** مش
        // من توقيت المواقيت نفسها. إيموليتور في توقيت أمريكا = الظهر ٢٢ ساعة
        // = «مستحيل» = كارت فاضي رغم إن الأرقام سليمة.
        val tz = timeZone ?: java.util.TimeZone.getDefault()
        fun hour(ms: Long): Int = java.util.Calendar.getInstance(tz)
            .apply { timeInMillis = ms }
            .get(java.util.Calendar.HOUR_OF_DAY)
        return hour(sunriseMs) in 4..9 && hour(dhuhrMs) in 10..16 && hour(maghribMs) in 15..21
    }
}

/**
 * Adapter delegating to the Adhan-powered PrayerTimeCalculator
 */
object PrayerTimesCalculator {

    fun calculatePrayerTimes(
        latitude: Double = 30.0444,
        longitude: Double = 31.2357,
        date: Date = Date(),
        method: CalculationMethod = CalculationMethod.EGYPTIAN,
        onlineResult: AlAdhanTimingResult? = null,
        isEnglish: Boolean = false,
        dstMode: String = "AUTO",
        madhabName: String = "SHAFI"
    ): PrayerTimesResult {
        return PrayerTimeCalculator.calculatePrayerTimes(
            latitude = latitude,
            longitude = longitude,
            date = date,
            methodName = method.name,
            madhabName = madhabName,
            onlineResult = onlineResult,
            isEnglish = isEnglish,
            dstMode = dstMode
        )
    }
}
