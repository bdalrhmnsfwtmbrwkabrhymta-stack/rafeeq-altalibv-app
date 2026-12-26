package com.example.domain.prayer

/**
 * تحويل اختيار الصوت المحفوظ من الشكل القديم لمعرّف الكتالوج المرخّص.
 *
 * قبل كده كان بيتخزن اسم/معرّف من ٣ أصوات قديمة (`egypt_mbc_hq`, `makkah_hq`,
 * `madinah_hq`, `makkah_2011`) أو نص عربي. الكتالوج الجديد بيستخدم معرّفات
 * زي `adhan-eg-azhar`. من غير التحويل ده، اختيار المستخدم القديم يبقى معرّف
 * مش موجود، والشاشة تفتح من غير أي صوت محدد.
 */
object AdhanVoiceMigration {

    const val DEFAULT_ID = "adhan-eg-azhar"

    fun resolve(stored: String?): String {
        val raw = stored?.trim().orEmpty()
        if (raw.isEmpty()) return DEFAULT_ID
        if (raw.startsWith("adhan-")) return raw

        val low = raw.lowercase()
        return when {
            low.contains("makkah") || raw.contains("مكة") -> "adhan-makkah-2011"
            low.contains("madinah") || low.contains("madina") || raw.contains("المدينة") -> "adhan-madinah"
            low.contains("egypt") || low.contains("cairo") || low.contains("mbc") ||
                raw.contains("مصر") || raw.contains("القاهرة") -> "adhan-eg-azhar"
            else -> DEFAULT_ID
        }
    }
}
