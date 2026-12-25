package com.example.ui.screens.quran

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/**
 * ثيمات المصحف الثلاثة.
 *
 * المصحف مش زي باقي الشاشات: الورقة والإطار والحبر كلهم بيتغيّروا مع بعض،
 * فالألوان متجمّعة هنا في بالِت واحد بدل ما تتكتب في كل كومبوزابل.
 */
enum class MushafTheme {
    CLASSIC,
    MODERN,
    NIGHT;

    val storageKey: String get() = name

    companion object {
        /** الثيم المختار، أو الثيم اللي يتبع وضع التطبيق لو المستخدم مختارش. */
        fun resolve(stored: String?, systemDark: Boolean): MushafTheme {
            return when (stored?.uppercase()) {
                "CLASSIC" -> CLASSIC
                "MODERN" -> MODERN
                "NIGHT" -> NIGHT
                else -> if (systemDark) NIGHT else MODERN
            }
        }

        fun fromStorage(stored: String?): MushafTheme? = when (stored?.uppercase()) {
            "CLASSIC" -> CLASSIC
            "MODERN" -> MODERN
            "NIGHT" -> NIGHT
            else -> null
        }
    }
}

/** شكل الإطار: كلاسيكي/ليلي زخارفه نجوم ثمانية، والحديث معينات وأقواس مدوّرة. */
enum class MushafFrameStyle { ORNATE, ROUNDED }

data class MushafPalette(
    val screenTop: Color,
    val screenBottom: Color,
    val paperTop: Color,
    val paperBottom: Color,
    val ink: Color,
    val inkSecondary: Color,
    val frameOuter: Color,
    val frameInner: Color,
    val bannerBackground: Color,
    val bannerText: Color,
    val ayahRose: Color,
    val buttonBackground: Color,
    val buttonBorder: Color,
    val buttonText: Color,
    val primaryBackground: Color,
    val primaryText: Color,
    val pageLabel: Color,
    val shadow: Color,
    val frameStyle: MushafFrameStyle,
    val isDark: Boolean
)

private fun c(hex: Long): Color = Color(0xFF000000L or hex)

private val ClassicPalette = MushafPalette(
    screenTop = c(0xE7DFCB),
    screenBottom = c(0xDCD2B8),
    paperTop = c(0xFBF4E0),
    paperBottom = c(0xF3E9CE),
    ink = c(0x221A10),
    inkSecondary = c(0x6B5B3E),
    frameOuter = c(0xA67C2E),
    frameInner = c(0xC9A961),
    bannerBackground = c(0xF2E4C2),
    bannerText = c(0x5C451C),
    ayahRose = c(0xA67C2E),
    buttonBackground = c(0xFFFFFF),
    buttonBorder = c(0xD9C79A),
    buttonText = c(0x4A3A1C),
    primaryBackground = c(0xA67C2E),
    primaryText = c(0xFFFFFF),
    pageLabel = c(0x7A5A1E),
    shadow = Color(0x47463414),
    frameStyle = MushafFrameStyle.ORNATE,
    isDark = false
)

private val ModernPalette = MushafPalette(
    screenTop = c(0xEEF3FA),
    screenBottom = c(0xE4ECF8),
    paperTop = c(0xFFFFFF),
    paperBottom = c(0xF4F8FF),
    ink = c(0x0F172A),
    inkSecondary = c(0x64748B),
    frameOuter = c(0x1A6FE3),
    frameInner = c(0x5B9CFF),
    bannerBackground = c(0x1A6FE3),
    bannerText = c(0xFFFFFF),
    ayahRose = c(0x1A6FE3),
    buttonBackground = c(0xFFFFFF),
    buttonBorder = c(0xD7E3F5),
    buttonText = c(0x0F172A),
    primaryBackground = c(0x1A6FE3),
    primaryText = c(0xFFFFFF),
    pageLabel = c(0x1A6FE3),
    shadow = Color(0x2E173C78),
    frameStyle = MushafFrameStyle.ROUNDED,
    isDark = false
)

private val NightPalette = MushafPalette(
    screenTop = c(0x060A12),
    screenBottom = c(0x0A1220),
    paperTop = c(0x0D1524),
    paperBottom = c(0x0A111D),
    ink = c(0xEFE6D0),
    inkSecondary = c(0x9AA8C0),
    frameOuter = c(0xC9A44C),
    frameInner = c(0x8C7433),
    bannerBackground = c(0x152340),
    bannerText = c(0xE8CE8E),
    ayahRose = c(0xC9A44C),
    buttonBackground = c(0x111B2E),
    buttonBorder = c(0x243350),
    buttonText = c(0xDCE6F5),
    primaryBackground = c(0xC9A44C),
    primaryText = c(0x0D1524),
    pageLabel = c(0xC9A44C),
    shadow = Color(0xA6000000.toInt()),
    frameStyle = MushafFrameStyle.ORNATE,
    isDark = true
)

fun mushafPaletteFor(theme: MushafTheme): MushafPalette = when (theme) {
    MushafTheme.CLASSIC -> ClassicPalette
    MushafTheme.MODERN -> ModernPalette
    MushafTheme.NIGHT -> NightPalette
}

/** الثيم الفعلي للشاشة: المختار، ولو AUTO يتبع وضع النظام. */
@Composable
fun rememberResolvedMushafTheme(storedPreference: String?): MushafTheme =
    MushafTheme.resolve(storedPreference, isSystemInDarkTheme())

/** ٦ مستويات حجم خط المصحف — الاختيار بيتحفظ في DataStore. */
object MushafFontSizes {
    val levels = listOf(18, 20, 22, 24, 27, 30)
    const val DEFAULT = 22

    fun normalize(value: Int): Int = levels.minByOrNull { kotlin.math.abs(it - value) } ?: DEFAULT

    fun indexOf(value: Int): Int = levels.indexOf(normalize(value)).coerceAtLeast(0)

    fun smallerThan(value: Int): Int = levels[(indexOf(value) - 1).coerceAtLeast(0)]

    fun largerThan(value: Int): Int = levels[(indexOf(value) + 1).coerceAtMost(levels.lastIndex)]

    fun canShrink(value: Int): Boolean = indexOf(value) > 0

    fun canGrow(value: Int): Boolean = indexOf(value) < levels.lastIndex

    fun label(value: Int, isEnglish: Boolean): String {
        val idx = indexOf(value)
        return if (isEnglish) {
            listOf("Small", "Medium", "Comfortable", "Large", "Larger", "Huge")[idx]
        } else {
            listOf("صغير", "متوسط", "مريح", "كبير", "أكبر", "ضخم")[idx]
        }
    }
}
