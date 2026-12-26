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

    // الافتراضي بقى من الحرمين: أذان المغرب من الحرم المكي (CC0، ٣:٢٩).
    // قبل كده كان «adhan-eg-azhar» — تسجيل ميداني ٦٤ ثانية من حديقة الأزهر
    // بضجيج خلفية عالي، وده اللي خلّى المستخدم يقول الأصوات مش حلوة.
    const val DEFAULT_ID = "adhan-makkah-2011"

    /** معرّفات الكتالوج الحالية — لازم تتزامن مع assets/adhan_catalog.json. */
    private val KNOWN = setOf(
        "adhan-makkah-2011", "adhan-madinah", "adhan-doha-fajr", "adhan-eg-aswan",
        "adhan-hamtramck", "adhan-houston-icr", "adhan-maldives", "adhan-eg-hurghada",
        "adhan-casablanca", "adhan-marrakesh", "adhan-eg-karnak", "adhan-ternate",
        "adhan-eg-qusseir"
    )

    fun resolve(stored: String?): String {
        val raw = stored?.trim().orEmpty()
        if (raw.isEmpty()) return DEFAULT_ID
        // اختيار محفوظ لصوت اتشال من الكتالوج (زي adhan-eg-azhar) لازم يرجع
        // للافتراضي، وإلا الشاشة تفتح ومفيش صوت محدد.
        if (raw.startsWith("adhan-")) return if (raw in KNOWN) raw else DEFAULT_ID

        val low = raw.lowercase()
        return when {
            low.contains("makkah") || raw.contains("مكة") -> "adhan-makkah-2011"
            low.contains("madinah") || low.contains("madina") || raw.contains("المدينة") -> "adhan-madinah"
            // المصري القديم (MBC / إذاعة القرآن) كان بيحوّل لتسجيل الأزهر القصير؛
            // بنحوّله لأقرب تسجيل مصري كامل: أذان أسوان (٣:٥٧، CC BY 4.0).
            low.contains("egypt") || low.contains("cairo") || low.contains("mbc") ||
                raw.contains("مصر") || raw.contains("القاهرة") -> "adhan-eg-aswan"
            else -> DEFAULT_ID
        }
    }
}
