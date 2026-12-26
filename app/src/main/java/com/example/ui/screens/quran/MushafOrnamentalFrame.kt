package com.example.ui.screens.quran

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.screens.formatArabicDigits
import com.example.ui.screens.ayahCountLabel
import com.example.ui.theme.AmiriQuranFontFamily
import com.example.ui.theme.ReadexProFontFamily
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * إطار صفحة المصحف — بيتغيّر لونه وزخارفه مع ثيم المصحف (كلاسيكي / حديث / ليلي).
 *
 * [MushafFrameStyle.ORNATE]: مستطيل خارجي + خط رفيع داخلي، وبينهم شريط نجوم ثمانية وميداليات أركان.
 * [MushafFrameStyle.ROUNDED]: مستطيل مدوّر + خط داخلي، وبينهم شريط معينات وأقواس في الأركان.
 */
@Composable
fun MushafOrnamentalFrame(
    palette: MushafPalette,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(if (palette.frameStyle == MushafFrameStyle.ROUNDED) 10.dp else 4.dp))
            .background(Brush.verticalGradient(listOf(palette.paperTop, palette.paperBottom)))
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            when (palette.frameStyle) {
                MushafFrameStyle.ORNATE -> drawOrnateFrame(palette)
                MushafFrameStyle.ROUNDED -> drawRoundedFrame(palette)
            }
        }
        content()
    }
}

private fun DrawScope.drawOrnateFrame(palette: MushafPalette) {
    val w = size.width
    val h = size.height
    val outerInset = 6.dp.toPx()
    val outerStroke = 1.2.dp.toPx()
    val innerInset = outerInset + 7.dp.toPx()
    val innerStroke = 0.5.dp.toPx()

    drawRect(
        color = palette.frameOuter,
        topLeft = Offset(outerInset, outerInset),
        size = Size(w - 2 * outerInset, h - 2 * outerInset),
        style = Stroke(width = outerStroke)
    )
    drawRect(
        color = palette.frameInner,
        topLeft = Offset(innerInset, innerInset),
        size = Size(w - 2 * innerInset, h - 2 * innerInset),
        style = Stroke(width = innerStroke)
    )

    // شريط النجوم الثمانية بين الخطين
    val bandY = (outerInset + innerInset) / 2f
    val starStep = 18.7.dp.toPx()
    val starRadius = 3.7.dp.toPx()
    var x = innerInset + starStep / 2f
    while (x < w - innerInset) {
        drawStar8(Offset(x, bandY), starRadius, palette.frameInner)
        drawStar8(Offset(x, h - bandY), starRadius, palette.frameInner)
        x += starStep
    }
    var y = innerInset + starStep / 2f
    while (y < h - innerInset) {
        drawStar8(Offset(bandY, y), starRadius, palette.frameInner)
        drawStar8(Offset(w - bandY, y), starRadius, palette.frameInner)
        y += starStep
    }

    // ميداليات الأركان
    val cornerRadius = 8.7.dp.toPx()
    listOf(
        Offset(innerInset + cornerRadius, innerInset + cornerRadius),
        Offset(w - innerInset - cornerRadius, innerInset + cornerRadius),
        Offset(innerInset + cornerRadius, h - innerInset - cornerRadius),
        Offset(w - innerInset - cornerRadius, h - innerInset - cornerRadius)
    ).forEach { center ->
        drawCircle(palette.frameOuter, radius = cornerRadius, center = center, style = Stroke(1.dp.toPx()))
        drawStar8(center, 6.3.dp.toPx(), palette.frameOuter)
    }

    // ميداليات منتصف الأضلاع
    val midRadius = 6.7.dp.toPx()
    listOf(
        Offset(w / 2f, innerInset + midRadius),
        Offset(w / 2f, h - innerInset - midRadius),
        Offset(innerInset + midRadius, h / 2f),
        Offset(w - innerInset - midRadius, h / 2f)
    ).forEach { center ->
        drawCircle(palette.frameOuter, radius = midRadius, center = center, style = Stroke(1.dp.toPx()))
        drawStar8(center, 4.7.dp.toPx(), palette.frameOuter)
    }
}

private fun DrawScope.drawRoundedFrame(palette: MushafPalette) {
    val w = size.width
    val h = size.height
    val outerInset = 6.dp.toPx()
    val innerInset = outerInset + 7.dp.toPx()

    drawRoundRect(
        color = palette.frameOuter,
        topLeft = Offset(outerInset, outerInset),
        size = Size(w - 2 * outerInset, h - 2 * outerInset),
        cornerRadius = androidx.compose.ui.geometry.CornerRadius(10.dp.toPx()),
        style = Stroke(width = 1.6.dp.toPx())
    )
    drawRoundRect(
        color = palette.frameInner,
        topLeft = Offset(innerInset, innerInset),
        size = Size(w - 2 * innerInset, h - 2 * innerInset),
        cornerRadius = androidx.compose.ui.geometry.CornerRadius(8.dp.toPx()),
        style = Stroke(width = 1.dp.toPx())
    )

    val bandY = (outerInset + innerInset) / 2f
    val step = 14.7.dp.toPx()
    val r = 2.4.dp.toPx()
    var x = innerInset + step / 2f
    while (x < w - innerInset) {
        drawDiamond(Offset(x, bandY), r, palette.frameInner)
        drawDiamond(Offset(x, h - bandY), r, palette.frameInner)
        x += step
    }
    var y = innerInset + step / 2f
    while (y < h - innerInset) {
        drawDiamond(Offset(bandY, y), r, palette.frameInner)
        drawDiamond(Offset(w - bandY, y), r, palette.frameInner)
        y += step
    }

    // نجمة في منتصف كل ضلع
    listOf(
        Offset(w / 2f, bandY),
        Offset(w / 2f, h - bandY),
        Offset(bandY, h / 2f),
        Offset(w - bandY, h / 2f)
    ).forEach { drawStar8(it, 4.7.dp.toPx(), palette.frameOuter) }
}

private fun DrawScope.drawStar8(center: Offset, radius: Float, color: Color) {
    val path = Path()
    val points = 8
    val inner = radius * 0.42f
    for (i in 0 until points * 2) {
        val r = if (i % 2 == 0) radius else inner
        val angle = (PI / points) * i - PI / 2
        val px = center.x + (r * cos(angle)).toFloat()
        val py = center.y + (r * sin(angle)).toFloat()
        if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
    }
    path.close()
    drawPath(path, color)
}

private fun DrawScope.drawDiamond(center: Offset, radius: Float, color: Color) {
    rotate(45f, pivot = center) {
        drawRect(
            color = color,
            topLeft = Offset(center.x - radius, center.y - radius),
            size = Size(radius * 2, radius * 2)
        )
    }
}

/**
 * شريط اسم السورة أعلى أول صفحة فيها السورة.
 * الكلاسيكي/الليلي بلسان سداسي، والحديث مستطيل مدوّر.
 */
@Composable
fun MushafSurahHeaderBanner(
    surahNameAr: String,
    surahNumber: Int,
    revelationType: String,
    ayahCount: Int,
    palette: MushafPalette,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 28.dp)
            .clip(
                if (palette.frameStyle == MushafFrameStyle.ROUNDED) RoundedCornerShape(14.dp)
                else RoundedCornerShape(6.dp)
            )
            .background(palette.bannerBackground),
        contentAlignment = Alignment.Center
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Text(
                text = "سورة ${surahNameAr}",
                fontFamily = AmiriQuranFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 15.3.sp,
                color = palette.bannerText,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = "${formatArabicDigits(surahNumber)} • ${formatArabicDigits(ayahCount)} ${ayahCountLabel(ayahCount)} • $revelationType",
                fontFamily = ReadexProFontFamily,
                fontSize = 8.7.sp,
                color = palette.bannerText.copy(alpha = 0.82f)
            )
        }
    }
}

/** وردة رقم الآية في نهاية كل آية، بلون الثيم. */
@Composable
fun AyahEndMedallion(
    ayahNumber: Int,
    palette: MushafPalette,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val radius = size.minDimension / 2f
            val center = Offset(size.width / 2f, size.height / 2f)
            drawCircle(palette.ayahRose.copy(alpha = 0.16f), radius = radius, center = center)
            drawCircle(palette.ayahRose, radius = radius, center = center, style = Stroke(0.9.dp.toPx()))
            drawCircle(
                palette.ayahRose,
                radius = radius * 0.78f,
                center = center,
                style = Stroke(0.5.dp.toPx())
            )
            // ٨ بتلات
            repeat(8) { i ->
                val angle = (PI / 4) * i
                val px = center.x + (radius * 0.86f * cos(angle)).toFloat()
                val py = center.y + (radius * 0.86f * sin(angle)).toFloat()
                drawCircle(palette.ayahRose.copy(alpha = 0.55f), radius = radius * 0.09f, center = Offset(px, py))
            }
        }
        Text(
            text = formatArabicDigits(ayahNumber),
            fontFamily = ReadexProFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 8.5.sp,
            color = palette.ayahRose
        )
    }
}
