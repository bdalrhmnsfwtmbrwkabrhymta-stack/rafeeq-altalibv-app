package com.example.domain.prayer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

/**
 * التاريخ الهجري كان بيتحسب غلط: الشهر = الشهر الميلادي + ١ والسنة ثابتة ١٤٤٨،
 * فـ٢٦ ديسمبر ٢٠٢٦ كان بيطلع «٩ صفر ١٤٤٨» بدل رجب ١٤٤٨. الاختبارات دي بتقفل الباب.
 */
class HijriDateFormatterTest {

    private val cairo = ZoneId.of("Africa/Cairo")

    private fun millisOf(year: Int, month: Int, day: Int): Long =
        LocalDate.of(year, month, day).atStartOfDay(cairo).toInstant().toEpochMilli()

    @Test
    fun `٢٦ ديسمبر ٢٠٢٦ يقع في رجب ١٤٤٨`() {
        val parts = HijriDateFormatter.components(millisOf(2026, 12, 26), cairo)
        assertNotNull("الحساب رجع null", parts)
        parts!!
        assertEquals("السنة الهجرية", 1448, parts.third)
        assertEquals("الشهر الهجري (٧ = رجب)", 7, parts.second)
        assertTrue("اليوم ${parts.first} برّه المدى المتوقع لرجب", parts.first in 10..20)
    }

    @Test
    fun `١ محرم ١٤٤٨ يقع في يونيو ٢٠٢٦`() {
        // ١ محرم ١٤٤٨ ≈ ١٦ يونيو ٢٠٢٦ (أم القرى). بنسمح بيوم فرق.
        val parts = HijriDateFormatter.components(millisOf(2026, 6, 17), cairo)!!
        assertEquals(1448, parts.third)
        assertEquals("لازم يكون محرم", 1, parts.second)
    }

    @Test
    fun `التاريخ بيتغيّر مع تغيّر اليوم`() {
        val a = HijriDateFormatter.format(millisOf(2026, 12, 26), false, cairo)
        val b = HijriDateFormatter.format(millisOf(2027, 1, 26), false, cairo)
        assertNotEquals("التاريخ ثابت — يبقى مش محسوب من تاريخ الجهاز", a, b)
        assertTrue("الصيغة العربية لازم تنتهي بـ«هـ»: $a", a.endsWith("هـ"))
    }

    @Test
    fun `الصيغة الإنجليزية بتستخدم AH`() {
        val s = HijriDateFormatter.format(millisOf(2026, 12, 26), true, cairo)
        assertTrue("الصيغة الإنجليزية: $s", s.endsWith("AH"))
    }
}
