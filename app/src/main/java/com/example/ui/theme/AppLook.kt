package com.example.ui.theme

import androidx.compose.material3.Typography as M3Typography
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import com.example.R

/**
 * اختيار خط التطبيق — الشاشة بتعرض الأربعة دول بالظبط زي المرجع،
 * وكل واحد بيترسم بخطه الحقيقي (الملفات في res/font) مش باسم بس.
 */
enum class AppFontChoice(
    val id: String,
    val labelAr: String,
    val labelEn: String
) {
    CAIRO("CAIRO", "القاهرة", "Cairo"),
    NASKH("NASKH", "نسخ", "Naskh"),
    KUFI("KUFI", "كوفي", "Kufi"),
    DEVICE("DEVICE", "خط جهازك", "Device font"),
    // خط التطبيق الأصلي اللي المستخدم اختاره بنفسه — الاختيار الافتراضي.
    ALEXANDRIA("ALEXANDRIA", "الإسكندرية (خط التطبيق)", "Alexandria (app font)");

    companion object {
        fun fromId(id: String?): AppFontChoice =
            entries.firstOrNull { it.id.equals(id?.trim(), ignoreCase = true) } ?: ALEXANDRIA
    }
}

// الخطوط الحقيقية (رخصة OFL 1.1) — Alexandria خط التطبيق الأصلي، والتلاتة التانية اختيارات المستخدم.
val AlexandriaRawFontFamily = FontFamily(
    Font(R.font.alexandria_regular, FontWeight.Normal),
    Font(R.font.alexandria_medium, FontWeight.Medium),
    Font(R.font.alexandria_semibold, FontWeight.SemiBold),
    Font(R.font.alexandria_bold, FontWeight.Bold)
)

val CairoRawFontFamily = FontFamily(
    Font(R.font.cairo_regular, FontWeight.Normal),
    Font(R.font.cairo_semibold, FontWeight.Medium),
    Font(R.font.cairo_semibold, FontWeight.SemiBold),
    Font(R.font.cairo_bold, FontWeight.Bold)
)

val NaskhRawFontFamily = FontFamily(
    Font(R.font.noto_naskh_regular, FontWeight.Normal),
    Font(R.font.noto_naskh_regular, FontWeight.Medium),
    Font(R.font.noto_naskh_bold, FontWeight.SemiBold),
    Font(R.font.noto_naskh_bold, FontWeight.Bold)
)

val KufiRawFontFamily = FontFamily(
    Font(R.font.reem_kufi_regular, FontWeight.Normal),
    Font(R.font.reem_kufi_regular, FontWeight.Medium),
    Font(R.font.reem_kufi_bold, FontWeight.SemiBold),
    Font(R.font.reem_kufi_bold, FontWeight.Bold)
)

fun fontFamilyFor(choice: AppFontChoice): FontFamily = when (choice) {
    AppFontChoice.ALEXANDRIA -> AlexandriaRawFontFamily
    AppFontChoice.CAIRO -> CairoRawFontFamily
    AppFontChoice.NASKH -> NaskhRawFontFamily
    AppFontChoice.KUFI -> KufiRawFontFamily
    // خط جهازك = خط النظام الحقيقي، مش خط مزروع في التطبيق.
    AppFontChoice.DEVICE -> FontFamily.Default
}

/**
 * الخط الحالي للتطبيق. بيتقرأ من [LocalAppFontFamily] جوه الكومبوزيبل،
 * فأي تغيير في الإعداد بيوصل لكل النصوص فورًا من غير إعادة تشغيل.
 */
val LocalAppFontFamily = compositionLocalOf { AlexandriaRawFontFamily }

/**
 * الخط الحالي كحالة Compose — أي نص بيقرا الخط (حتى لو مكتوب بالاسم القديم
 * AppFontFamily) بيتحدث تلقائيًا لما المستخدم يغير الخط.
 */
object AppLookFonts {
    private val state = androidx.compose.runtime.mutableStateOf<FontFamily>(AlexandriaRawFontFamily)

    var family: FontFamily
        get() = state.value
        set(value) {
            state.value = value
        }
}

/** «حركة أقل» — لما تبقى مفعّلة الأنيميشنز والانتقالات بتتقفل في التطبيق. */
val LocalReduceMotion = compositionLocalOf { false }

/** أقل مدة أنيميشن مسموحة حسب إعداد «حركة أقل». */
fun motionDurationMillis(millis: Int, reduceMotion: Boolean): Int =
    if (reduceMotion) 0 else millis

/** تايبوغرافي التطبيق كامل بالخط المختار — كل أنماط Material بتتبدل بنفس المقاسات. */
fun appTypographyFor(family: FontFamily): M3Typography {
    val base = com.example.ui.theme.Typography
    return M3Typography(
        displayLarge = base.displayLarge.copy(fontFamily = family),
        displayMedium = base.displayMedium.copy(fontFamily = family),
        displaySmall = base.displaySmall.copy(fontFamily = family),
        headlineLarge = base.headlineLarge.copy(fontFamily = family),
        headlineMedium = base.headlineMedium.copy(fontFamily = family),
        headlineSmall = base.headlineSmall.copy(fontFamily = family),
        titleLarge = base.titleLarge.copy(fontFamily = family),
        titleMedium = base.titleMedium.copy(fontFamily = family),
        titleSmall = base.titleSmall.copy(fontFamily = family),
        bodyLarge = base.bodyLarge.copy(fontFamily = family),
        bodyMedium = base.bodyMedium.copy(fontFamily = family),
        bodySmall = base.bodySmall.copy(fontFamily = family),
        labelLarge = base.labelLarge.copy(fontFamily = family),
        labelMedium = base.labelMedium.copy(fontFamily = family),
        labelSmall = base.labelSmall.copy(fontFamily = family)
    )
}

/** حدود حجم الخط في الإعداد (نسبة من حجم النظام). */
const val APP_FONT_SCALE_MIN = 0.85f
const val APP_FONT_SCALE_MAX = 1.35f
