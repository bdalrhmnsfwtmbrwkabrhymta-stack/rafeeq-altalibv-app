package com.example.domain.prayer

import java.time.Instant
import java.time.ZoneId
import java.time.chrono.HijrahDate
import java.time.temporal.ChronoField

/**
 * التاريخ الهجري من تاريخ الجهاز، بتقويم أم القرى (`HijrahChronology` = islamic-umalqura).
 *
 * قبل كده كان «حساب» مش حساب: الشهر الهجري = الشهر الميلادي + ١، واليوم = (يوم الشهر + ١٢) % ٣٠ + ١،
 * والسنة ثابتة ١٤٤٨. النتيجة إن ٢٦ ديسمبر ٢٠٢٦ كان بيظهر «٩ صفر ١٤٤٨» بدل «رجب ١٤٤٨» — فرق ٥ شهور
 * تقريبًا، وده ظاهر للمستخدم على شاشة المواقيت.
 */
object HijriDateFormatter {

    private val monthsAr = listOf(
        "محرم", "صفر", "ربيع الأول", "ربيع الثاني", "جمادى الأولى", "جمادى الآخرة",
        "رجب", "شعبان", "رمضان", "شوال", "ذو القعدة", "ذو الحجة"
    )

    private val monthsEn = listOf(
        "Muharram", "Safar", "Rabi' al-Awwal", "Rabi' al-Thani", "Jumada al-Awwal", "Jumada al-Thani",
        "Rajab", "Sha'ban", "Ramadan", "Shawwal", "Dhu al-Qi'dah", "Dhu al-Hijjah"
    )

    /** التاريخ جاهز للعرض، أو نص فاضي لو الحساب فشل (أحسن من رقم غلط). */
    fun format(epochMillis: Long, isEnglish: Boolean, zone: ZoneId = ZoneId.systemDefault()): String {
        val parts = components(epochMillis, zone) ?: return ""
        val monthIndex = (parts.second - 1).coerceIn(0, 11)
        return if (isEnglish) {
            "${parts.first} ${monthsEn[monthIndex]} ${parts.third} AH"
        } else {
            "${parts.first} ${monthsAr[monthIndex]} ${parts.third} هـ"
        }
    }

    /** (اليوم، الشهر ١..١٢، السنة) بتقويم أم القرى، أو null لو الحساب فشل. */
    fun components(epochMillis: Long, zone: ZoneId = ZoneId.systemDefault()): Triple<Int, Int, Int>? =
        runCatching {
            val date = Instant.ofEpochMilli(epochMillis).atZone(zone).toLocalDate()
            val hijri = HijrahDate.from(date)
            Triple(
                hijri.get(ChronoField.DAY_OF_MONTH),
                hijri.get(ChronoField.MONTH_OF_YEAR),
                hijri.get(ChronoField.YEAR)
            )
        }.getOrNull()
}
