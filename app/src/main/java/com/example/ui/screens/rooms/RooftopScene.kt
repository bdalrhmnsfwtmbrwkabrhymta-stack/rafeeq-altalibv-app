package com.example.ui.screens.rooms

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import kotlin.random.Random

/**
 * خلفية مشهد السطوح الليلي — **مرسومة بالكود (Compose Canvas)**، مش صورة.
 *
 * المستخدم ماعندهوش ملف أصلي للمشهد (اللي عنده سكرين شوتس موبايل)، فالقرار إننا
 * نرسمه بالكود بنفس المزاج والألوان: سماء كحلي متدرّجة، قمر، نجوم، بيوت القاهرة
 * بفتحات شبابيك مضيئة، فوانيس معلّقة، سور السطح، وطربيزة وكراسي وكتب وشاي.
 *
 * معزولة في composable واحد عن قصد: لو المستخدم لقى الصورة الأصلية بعدين،
 * الاستبدال بيبقى تعديل الملف ده بس.
 */
@Composable
fun RooftopSceneBackground(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier.fillMaxSize()) {
        drawRooftopScene()
    }
}

private val SkyTop = Color(0xFF070B1A)
private val SkyMid = Color(0xFF111A38)
private val SkyLow = Color(0xFF243055)
private val GlowWarm = Color(0xFFFFD98A)
private val WindowLight = Color(0xFFFFE3A3)
private val BuildingNear = Color(0xFF1B2136)
private val BuildingFar = Color(0xFF2A3252)
private val LanternBody = Color(0xFFFFC65C)
private val Parapet = Color(0xFF171C2E)
private val TableWood = Color(0xFF3B2A20)
private val BookSpine1 = Color(0xFF8D5B4C)
private val BookSpine2 = Color(0xFF4C6B8D)
private val TeaGlass = Color(0xFFE8C98A)

private fun DrawScope.drawRooftopScene() {
    val w = size.width
    val h = size.height
    val rnd = Random(20261225)

    // ١) السماء
    drawRect(
        brush = Brush.verticalGradient(
            colors = listOf(SkyTop, SkyMid, SkyLow),
            startY = 0f,
            endY = h * 0.72f
        ),
        size = Size(w, h * 0.72f)
    )

    // ٢) النجوم
    repeat(90) {
        val x = rnd.nextFloat() * w
        val y = rnd.nextFloat() * h * 0.5f
        val r = 0.6f + rnd.nextFloat() * 1.6f
        drawCircle(
            color = Color.White.copy(alpha = 0.25f + rnd.nextFloat() * 0.6f),
            radius = r,
            center = Offset(x, y)
        )
    }

    // ٣) القمر + هالته
    val moonCenter = Offset(w * 0.78f, h * 0.16f)
    val moonR = w * 0.075f
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(GlowWarm.copy(alpha = 0.30f), Color.Transparent),
            center = moonCenter,
            radius = moonR * 3.2f
        ),
        radius = moonR * 3.2f,
        center = moonCenter
    )
    drawCircle(color = Color(0xFFFDF3D8), radius = moonR, center = moonCenter)
    drawCircle(
        color = Color(0xFFE9DCB6).copy(alpha = 0.55f),
        radius = moonR * 0.28f,
        center = Offset(moonCenter.x - moonR * 0.3f, moonCenter.y + moonR * 0.2f)
    )

    // ٤) صف بيوت بعيدة (مآذن وقباب) — صمت أسطع ورا
    val farBaseline = h * 0.62f
    var fx = -w * 0.05f
    while (fx < w * 1.05f) {
        val bw = w * (0.10f + rnd.nextFloat() * 0.09f)
        val bh = h * (0.06f + rnd.nextFloat() * 0.10f)
        drawRect(
            color = BuildingFar,
            topLeft = Offset(fx, farBaseline - bh),
            size = Size(bw, bh + h * 0.02f)
        )
        // قبة
        drawCircle(
            color = BuildingFar,
            radius = bw * 0.28f,
            center = Offset(fx + bw * 0.5f, farBaseline - bh)
        )
        // مأذنة رفيعة
        if (rnd.nextFloat() > 0.55f) {
            val mx = fx + bw * (0.2f + rnd.nextFloat() * 0.6f)
            drawRect(
                color = BuildingFar,
                topLeft = Offset(mx, farBaseline - bh - h * 0.07f),
                size = Size(w * 0.012f, h * 0.07f)
            )
            drawCircle(
                color = BuildingFar,
                radius = w * 0.014f,
                center = Offset(mx + w * 0.006f, farBaseline - bh - h * 0.075f)
            )
        }
        fx += bw * 1.05f
    }

    // ٥) صف بيوت قريب + شبابيك مضيئة
    val nearBaseline = h * 0.70f
    var nx = -w * 0.08f
    while (nx < w * 1.08f) {
        val bw = w * (0.14f + rnd.nextFloat() * 0.12f)
        val bh = h * (0.10f + rnd.nextFloat() * 0.13f)
        val top = nearBaseline - bh
        drawRect(color = BuildingNear, topLeft = Offset(nx, top), size = Size(bw, bh + h * 0.06f))

        // شبابيك
        val cols = 2 + rnd.nextInt(2)
        val rows = 2 + rnd.nextInt(2)
        for (c in 0 until cols) {
            for (r in 0 until rows) {
                if (rnd.nextFloat() > 0.45f) {
                    val ww = bw * 0.14f
                    val wh = bh * 0.16f
                    val wx = nx + bw * (0.18f + c * 0.30f)
                    val wy = top + bh * (0.20f + r * 0.30f)
                    drawRect(
                        color = WindowLight.copy(alpha = 0.55f + rnd.nextFloat() * 0.45f),
                        topLeft = Offset(wx, wy),
                        size = Size(ww, wh)
                    )
                }
            }
        }
        nx += bw * 1.02f
    }

    // ٦) فوانيس معلّقة على خيط
    val lanternY = h * 0.40f
    val lanternPath = Path().apply {
        moveTo(0f, lanternY)
        quadraticBezierTo(w * 0.5f, lanternY + h * 0.06f, w, lanternY - h * 0.01f)
    }
    drawPath(lanternPath, color = Color(0xFF2E2A24), style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.6f))
    val lanternCount = 7
    for (i in 0 until lanternCount) {
        val t = (i + 0.5f) / lanternCount
        // نقطة على المنحنى التربيعي
        val x = (1 - t) * (1 - t) * 0f + 2 * (1 - t) * t * (w * 0.5f) + t * t * w
        val y = (1 - t) * (1 - t) * lanternY + 2 * (1 - t) * t * (lanternY + h * 0.06f) + t * t * (lanternY - h * 0.01f)
        val drop = h * 0.02f
        drawLine(
            color = Color(0xFF2E2A24),
            start = Offset(x, y),
            end = Offset(x, y + drop),
            strokeWidth = 1.4f
        )
        val lr = w * 0.018f
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(LanternBody.copy(alpha = 0.55f), Color.Transparent),
                center = Offset(x, y + drop + lr * 1.4f),
                radius = lr * 3.4f
            ),
            radius = lr * 3.4f,
            center = Offset(x, y + drop + lr * 1.4f)
        )
        drawRoundRect(
            color = LanternBody,
            topLeft = Offset(x - lr, y + drop),
            size = Size(lr * 2f, lr * 2.6f),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(lr * 0.8f)
        )
    }

    // ٧) سور السطح
    drawRect(
        color = Parapet,
        topLeft = Offset(0f, h * 0.735f),
        size = Size(w, h * 0.06f)
    )
    // درابزين
    var bx = 0f
    while (bx < w) {
        drawRect(
            color = Parapet.copy(alpha = 0.85f),
            topLeft = Offset(bx, h * 0.72f),
            size = Size(w * 0.008f, h * 0.02f)
        )
        bx += w * 0.06f
    }
    drawRect(
        color = Parapet,
        topLeft = Offset(0f, h * 0.718f),
        size = Size(w, h * 0.006f)
    )

    // ٨) أرض السطح
    drawRect(
        brush = Brush.verticalGradient(
            colors = listOf(Color(0xFF1A1F31), Color(0xFF0E1220)),
            startY = h * 0.795f,
            endY = h
        ),
        topLeft = Offset(0f, h * 0.795f),
        size = Size(w, h * 0.205f)
    )

    // ٩) طربيزة + كرسيين + كتب + شاي
    val tableTop = h * 0.86f
    val tableW = w * 0.34f
    val tableX = w * 0.33f
    // سطح الطربيزة
    drawRoundRect(
        color = TableWood,
        topLeft = Offset(tableX, tableTop),
        size = Size(tableW, h * 0.014f),
        cornerRadius = androidx.compose.ui.geometry.CornerRadius(6f)
    )
    // أرجل
    drawRect(color = TableWood, topLeft = Offset(tableX + tableW * 0.08f, tableTop + h * 0.012f), size = Size(w * 0.012f, h * 0.075f))
    drawRect(color = TableWood, topLeft = Offset(tableX + tableW * 0.86f, tableTop + h * 0.012f), size = Size(w * 0.012f, h * 0.075f))
    // كتب
    drawRoundRect(
        color = BookSpine1,
        topLeft = Offset(tableX + tableW * 0.10f, tableTop - h * 0.018f),
        size = Size(tableW * 0.30f, h * 0.016f),
        cornerRadius = androidx.compose.ui.geometry.CornerRadius(3f)
    )
    drawRoundRect(
        color = BookSpine2,
        topLeft = Offset(tableX + tableW * 0.12f, tableTop - h * 0.032f),
        size = Size(tableW * 0.26f, h * 0.014f),
        cornerRadius = androidx.compose.ui.geometry.CornerRadius(3f)
    )
    // كباية شاي
    drawRoundRect(
        color = TeaGlass.copy(alpha = 0.9f),
        topLeft = Offset(tableX + tableW * 0.70f, tableTop - h * 0.026f),
        size = Size(w * 0.030f, h * 0.026f),
        cornerRadius = androidx.compose.ui.geometry.CornerRadius(6f)
    )
    // كرسيين
    drawRect(color = TableWood.copy(alpha = 0.9f), topLeft = Offset(tableX - w * 0.09f, tableTop + h * 0.012f), size = Size(w * 0.07f, h * 0.012f))
    drawRect(color = TableWood.copy(alpha = 0.9f), topLeft = Offset(tableX + tableW + w * 0.02f, tableTop + h * 0.012f), size = Size(w * 0.07f, h * 0.012f))
}
