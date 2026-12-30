package com.example.ui.screens.rooms

import android.graphics.BitmapFactory
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.Alignment
import androidx.compose.material3.Text
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.example.ui.theme.ReadexProFontFamily
import androidx.compose.ui.geometry.CornerRadius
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
/** اسم الصورة اللي المستخدم هيبعتها — تتحط في `app/src/main/assets/`. */
private const val BACKDROP_ASSET = "qaada_rooftop_clean.png"

/** صورة الشخصية الكرتون اللي المستخدم هيبعتها (PNG بخلفية شفافة). */
private const val CHARACTER_ASSET = "qaada_character.png"

/**
 * وضعيات الشخصية الأربعة. الملفات في الـassets باسم:
 *   qaada_<char>_sit.png / _hand.png / _tea.png / _wave.png  (٩٠٠×١٦٥٠، نفس خط القدمين)
 * الترتيب في البحث: الوضعية المطلوبة → _sit → الصورة القديمة qaada_character.png → الرسم بالكود.
 */
const val POSE_SIT = "sit"
const val POSE_HAND = "hand"
const val POSE_TEA = "tea"
const val POSE_WAVE = "wave"

@Composable
fun rememberPoseBitmap(charKey: String, pose: String): androidx.compose.ui.graphics.ImageBitmap? {
    val context = LocalContext.current
    return remember(charKey, pose) {
        listOf(
            "qaada_${charKey}_${pose}.png",
            "qaada_${charKey}_$POSE_SIT.png",
            CHARACTER_ASSET
        ).firstNotNullOfOrNull { name ->
            runCatching {
                context.assets.open(name).use { BitmapFactory.decodeStream(it)?.asImageBitmap() }
            }.getOrNull()
        }
    }
}

/** بترجّع صورة الشخصية لو موجودة في الـassets، وإلا null (فنرجع للرسم بالكود). */
@Composable
fun rememberRoomCharacterBitmap(): androidx.compose.ui.graphics.ImageBitmap? {
    val context = LocalContext.current
    return remember {
        runCatching {
            context.assets.open(CHARACTER_ASSET).use { BitmapFactory.decodeStream(it)?.asImageBitmap() }
        }.getOrNull()
    }
}

/** هل الصورة الأصلية موجودة في الـassets؟ الشاشة بتستخدم ده لتحديد مكان الشخصية. */
/** نفس صورة السطح كـbitmap — عشان تتحط هيرو جوّه كارت مش ملء الشاشة. */
@Composable
fun rememberRooftopBackdropBitmap(): androidx.compose.ui.graphics.ImageBitmap? {
    val context = LocalContext.current
    return remember {
        runCatching {
            context.assets.open(BACKDROP_ASSET).use { BitmapFactory.decodeStream(it)?.asImageBitmap() }
        }.getOrNull()
    }
}

@Composable
fun rememberRooftopHasImage(): Boolean {
    val context = LocalContext.current
    return remember {
        runCatching { context.assets.open(BACKDROP_ASSET).close(); true }.getOrDefault(false)
    }
}

@Composable
fun RooftopSceneBackground(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    // لو الصورة الأصلية موجودة في الـassets بنستخدمها ونغطّي الشاشة بيها؛
    // لو لسه مش موجودة، بنرجع للرسم بالكود (fallback) عشان الشاشة تفضل شغالة.
    val hasAsset = remember {
        runCatching { context.assets.open(BACKDROP_ASSET).close(); true }.getOrDefault(false)
    }
    if (hasAsset) {
        val bitmap = remember {
            runCatching {
                context.assets.open(BACKDROP_ASSET).use { BitmapFactory.decodeStream(it) }
            }.getOrNull()
        }
        if (bitmap != null) {
            Image(
                bitmap = bitmap.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = modifier.fillMaxSize()
            )
            return
        }
    }
    Canvas(modifier = modifier.fillMaxSize()) {
        drawRooftopScene()
    }
}


/**
 * عدّاد التركيز الدائري اللي بيقعد على الحيطة فوق رؤوس الشخصيات.
 * الحلقة الرمادية = الوقت الكلي، والقوس الذهبي = الفاضل. لما الوقت يخلص بيبقى أحمر.
 */
@Composable
fun RoomFocusRing(
    secondsLeft: Int,
    totalSeconds: Int,
    modifier: Modifier = Modifier
) {
    val total = totalSeconds.coerceAtLeast(1)
    val left = secondsLeft.coerceAtLeast(0)
    val frac = (left.toFloat() / total).coerceIn(0f, 1f)
    val done = left <= 0
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val stroke = size.minDimension * 0.11f
            val r = size.minDimension / 2f - stroke / 2f
            drawCircle(color = Color(0xFF2A3450), radius = r, style = Stroke(width = stroke))
            drawArc(
                color = if (done) Color(0xFFF87171) else Color(0xFFD9A441),
                startAngle = -90f,
                sweepAngle = 360f * frac,
                useCenter = false,
                style = Stroke(width = stroke, cap = StrokeCap.Round),
                topLeft = Offset(size.width / 2f - r, size.height / 2f - r),
                size = Size(r * 2f, r * 2f)
            )
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = "%d:%02d".format(left / 60, left % 60),
                color = Color(0xFFEDEFF7),
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = ReadexProFontFamily
            )
            Text(
                text = "تركيز",
                color = Color(0xFF9EB0D6),
                fontSize = 9.sp,
                fontFamily = ReadexProFontFamily
            )
        }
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

    // ١) السماء: تدرّج بثلاث طبقات + وهج دافي عند الأفق
    drawRect(
        brush = Brush.verticalGradient(
            colors = listOf(SkyTop, SkyMid, SkyLow),
            startY = 0f,
            endY = h * 0.74f
        ),
        size = Size(w, h * 0.74f)
    )
    drawRect(
        brush = Brush.verticalGradient(
            colors = listOf(Color.Transparent, Color(0xFF6B4A2A).copy(alpha = 0.55f)),
            startY = h * 0.48f,
            endY = h * 0.74f
        ),
        topLeft = Offset(0f, h * 0.48f),
        size = Size(w, h * 0.26f)
    )

    // ٢) النجوم
    repeat(110) {
        val x = rnd.nextFloat() * w
        val y = rnd.nextFloat() * h * 0.52f
        val r = 0.5f + rnd.nextFloat() * 1.5f
        drawCircle(Color.White.copy(alpha = 0.18f + rnd.nextFloat() * 0.65f), r, Offset(x, y))
    }

    // ٣) القمر: هالة على ٣ طبقات + فوهات
    val moon = Offset(w * 0.76f, h * 0.15f)
    val moonR = w * 0.082f
    listOf(4.2f to 0.10f, 2.6f to 0.18f, 1.5f to 0.28f).forEach { (mul, alpha) ->
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Color(0xFFFFE9B8).copy(alpha = alpha), Color.Transparent),
                center = moon,
                radius = moonR * mul
            ),
            radius = moonR * mul,
            center = moon
        )
    }
    drawCircle(Color(0xFFFDF4DC), moonR, moon)
    listOf(
        Triple(0.30f, 0.18f, 0.22f), Triple(-0.35f, 0.28f, 0.15f),
        Triple(0.05f, -0.30f, 0.12f), Triple(-0.15f, -0.10f, 0.09f)
    ).forEach { (dx, dy, rr) ->
        drawCircle(Color(0xFFE7D9B2).copy(alpha = 0.5f), moonR * rr, Offset(moon.x + moonR * dx, moon.y + moonR * dy))
    }

    // ٤) أفق بعيد: بيوت وقباب ومآذن باهتة (عمق)
    val farBase = h * 0.635f
    var fx = -w * 0.06f
    while (fx < w * 1.06f) {
        val bw = w * (0.09f + rnd.nextFloat() * 0.08f)
        val bh = h * (0.05f + rnd.nextFloat() * 0.075f)
        drawRect(BuildingFar.copy(alpha = 0.75f), Offset(fx, farBase - bh), Size(bw, bh + h * 0.03f))
        drawCircle(BuildingFar.copy(alpha = 0.75f), bw * 0.26f, Offset(fx + bw * 0.5f, farBase - bh))
        if (rnd.nextFloat() > 0.45f) {
            val mx = fx + bw * (0.25f + rnd.nextFloat() * 0.5f)
            val mh = h * (0.05f + rnd.nextFloat() * 0.035f)
            drawRect(BuildingFar.copy(alpha = 0.8f), Offset(mx, farBase - bh - mh), Size(w * 0.011f, mh))
            drawCircle(BuildingFar.copy(alpha = 0.85f), w * 0.016f, Offset(mx + w * 0.005f, farBase - bh - mh))
            drawRect(BuildingFar.copy(alpha = 0.85f), Offset(mx - w * 0.006f, farBase - bh - mh * 0.62f), Size(w * 0.023f, h * 0.006f))
        }
        fx += bw * 1.04f
    }

    // ٥) صف بيوت أوسط: أعمق وأغمق، خزانات مياه وطبق دش وهوائيات
    val midBase = h * 0.675f
    var mx2 = -w * 0.05f
    while (mx2 < w * 1.05f) {
        val bw = w * (0.13f + rnd.nextFloat() * 0.10f)
        val bh = h * (0.07f + rnd.nextFloat() * 0.08f)
        val top = midBase - bh
        drawRect(BuildingNear.copy(alpha = 0.92f), Offset(mx2, top), Size(bw, bh + h * 0.04f))
        drawRect(Color(0xFF0E1322), Offset(mx2, top), Size(bw, h * 0.004f))  // حافة السطح
        if (rnd.nextFloat() > 0.5f) {  // خزان مياه
            val tx = mx2 + bw * (0.15f + rnd.nextFloat() * 0.6f)
            drawRoundRect(
                Color(0xFF2F3A55), Offset(tx, top - h * 0.022f), Size(w * 0.035f, h * 0.022f),
                CornerRadius(3f)
            )
        }
        if (rnd.nextFloat() > 0.65f) {  // طبق دش
            val dx = mx2 + bw * (0.2f + rnd.nextFloat() * 0.6f)
            drawOval(Color(0xFF4A5570), Offset(dx, top - h * 0.012f), Size(w * 0.028f, h * 0.014f))
        }
        mx2 += bw * 1.03f
    }

    // ٦) صف البيوت القريب: واجهات وشبابيك مضيئة وهالة دافية حول كل شباك
    val nearBase = h * 0.715f
    var nx = -w * 0.08f
    while (nx < w * 1.08f) {
        val bw = w * (0.15f + rnd.nextFloat() * 0.12f)
        val bh = h * (0.09f + rnd.nextFloat() * 0.12f)
        val top = nearBase - bh
        drawRect(
            brush = Brush.verticalGradient(
                listOf(Color(0xFF202842), Color(0xFF151B2E)),
                startY = top, endY = nearBase
            ),
            topLeft = Offset(nx, top), size = Size(bw, bh + h * 0.05f)
        )
        drawRect(Color(0xFF2B3352), Offset(nx, top), Size(bw, h * 0.005f))
        val cols = 2 + rnd.nextInt(2)
        val rows = 2 + rnd.nextInt(2)
        for (c in 0 until cols) for (r in 0 until rows) {
            if (rnd.nextFloat() > 0.35f) {
                val ww = bw * 0.15f
                val wh = bh * 0.17f
                val wx = nx + bw * (0.16f + c * 0.30f)
                val wy = top + bh * (0.18f + r * 0.30f)
                drawCircle(
                    brush = Brush.radialGradient(
                        listOf(Color(0xFFFFC978).copy(alpha = 0.30f), Color.Transparent),
                        center = Offset(wx + ww / 2f, wy + wh / 2f),
                        radius = ww * 1.9f
                    ),
                    radius = ww * 1.9f, center = Offset(wx + ww / 2f, wy + wh / 2f)
                )
                drawRect(
                    Color(0xFFFFE0A8).copy(alpha = 0.62f + rnd.nextFloat() * 0.35f),
                    Offset(wx, wy), Size(ww, wh)
                )
                drawRect(Color(0xFF3A2A18).copy(alpha = 0.35f), Offset(wx, wy + wh * 0.5f), Size(ww, wh * 0.08f))
            }
        }
        // بلكونة بشبك
        if (rnd.nextFloat() > 0.55f) {
            val bx0 = nx + bw * 0.55f
            drawRect(Color(0xFF10162A), Offset(bx0, top + bh * 0.55f), Size(bw * 0.3f, h * 0.016f))
            var rx = bx0
            while (rx < bx0 + bw * 0.3f) {
                drawRect(Color(0xFF3B4569), Offset(rx, top + bh * 0.55f), Size(1.4f, h * 0.014f))
                rx += w * 0.007f
            }
        }
        nx += bw * 1.01f
    }

    // ٧) فوانيس معلّقة: سلك متهادى + شكل فانوس (غطا، جسم، شرابة) + وهج
    val wireY = h * 0.375f
    val wire = Path().apply {
        moveTo(-w * 0.02f, wireY)
        quadraticBezierTo(w * 0.5f, wireY + h * 0.075f, w * 1.02f, wireY - h * 0.005f)
    }
    drawPath(wire, Color(0xFF2B2620), style = Stroke(width = 2.2f))
    val lanterns = 7
    for (i in 0 until lanterns) {
        val t = (i + 0.5f) / lanterns
        val x = (1 - t) * (1 - t) * (-w * 0.02f) + 2 * (1 - t) * t * (w * 0.5f) + t * t * (w * 1.02f)
        val y = (1 - t) * (1 - t) * wireY + 2 * (1 - t) * t * (wireY + h * 0.075f) + t * t * (wireY - h * 0.005f)
        val drop = h * 0.018f
        val bodyH = h * 0.032f
        val bodyW = w * 0.036f
        val cy = y + drop
        drawLine(Color(0xFF2B2620), Offset(x, y), Offset(x, cy), strokeWidth = 1.6f)
        drawCircle(
            brush = Brush.radialGradient(
                listOf(Color(0xFFFFB74D).copy(alpha = 0.55f), Color.Transparent),
                center = Offset(x, cy + bodyH * 0.6f), radius = bodyW * 2.6f
            ),
            radius = bodyW * 2.6f, center = Offset(x, cy + bodyH * 0.6f)
        )
        drawRect(Color(0xFF7A5A2E), Offset(x - bodyW * 0.35f, cy), Size(bodyW * 0.7f, bodyH * 0.14f))
        val body = Path().apply {
            moveTo(x - bodyW * 0.5f, cy + bodyH * 0.16f)
            lineTo(x + bodyW * 0.5f, cy + bodyH * 0.16f)
            lineTo(x + bodyW * 0.34f, cy + bodyH * 0.86f)
            lineTo(x - bodyW * 0.34f, cy + bodyH * 0.86f)
            close()
        }
        drawPath(
            body,
            brush = Brush.verticalGradient(
                listOf(Color(0xFFFFD27A), Color(0xFFE8873A)),
                startY = cy, endY = cy + bodyH
            )
        )
        drawRect(Color(0xFFFFE7B0).copy(alpha = 0.5f), Offset(x - bodyW * 0.1f, cy + bodyH * 0.2f), Size(bodyW * 0.2f, bodyH * 0.5f))
        drawRect(Color(0xFF7A5A2E), Offset(x - bodyW * 0.3f, cy + bodyH * 0.86f), Size(bodyW * 0.6f, bodyH * 0.12f))
        drawLine(Color(0xFFB9873F), Offset(x, cy + bodyH * 0.98f), Offset(x, cy + bodyH * 1.5f), strokeWidth = 2f)
    }

    // ٨) سور السطح: جسم + كورنيش سميك + ظل على الأرض
    drawRect(
        brush = Brush.verticalGradient(listOf(Color(0xFF232A42), Color(0xFF12172A))),
        topLeft = Offset(0f, h * 0.728f), size = Size(w, h * 0.075f)
    )
    drawRect(Color(0xFF39415F), Offset(0f, h * 0.722f), Size(w, h * 0.014f))
    drawRect(Color(0xFF0B0F1C).copy(alpha = 0.55f), Offset(0f, h * 0.803f), Size(w, h * 0.012f))
    var bx = 0f
    while (bx < w) {
        drawRect(Color(0xFF2C3350).copy(alpha = 0.8f), Offset(bx, h * 0.736f), Size(w * 0.006f, h * 0.06f))
        bx += w * 0.055f
    }

    // ٩) أرض السطح: خشب بخطوط ألواح + تظليل
    drawRect(
        brush = Brush.verticalGradient(
            listOf(Color(0xFF3A2C22), Color(0xFF241A14)),
            startY = h * 0.815f, endY = h
        ),
        topLeft = Offset(0f, h * 0.815f), size = Size(w, h * 0.185f)
    )
    var py = h * 0.83f
    while (py < h) {
        drawRect(Color(0xFF120C09).copy(alpha = 0.55f), Offset(0f, py), Size(w, 1.6f))
        py += h * 0.028f
    }
    var px = w * 0.08f
    while (px < w) {
        drawRect(Color(0xFF120C09).copy(alpha = 0.35f), Offset(px, h * 0.818f), Size(1.4f, h * 0.185f))
        px += w * 0.22f
    }

    // ١٠) طربيزة خشب + كتب + شاي ببخار + كرسيين + ظلال
    val tableTop = h * 0.885f
    val tableW = w * 0.40f
    val tableX = w * 0.30f
    drawOval(Color(0xFF000000).copy(alpha = 0.45f), Offset(tableX - w * 0.02f, tableTop + h * 0.035f), Size(tableW + w * 0.04f, h * 0.03f))
    drawRoundRect(
        brush = Brush.verticalGradient(listOf(Color(0xFF6B4B33), Color(0xFF3E2A1C))),
        topLeft = Offset(tableX, tableTop), size = Size(tableW, h * 0.018f), cornerRadius = CornerRadius(7f)
    )
    drawRect(Color(0xFF8A6440).copy(alpha = 0.5f), Offset(tableX, tableTop + h * 0.003f), Size(tableW, 2.2f))
    drawRect(Color(0xFF3E2A1C), Offset(tableX + tableW * 0.06f, tableTop + h * 0.016f), Size(w * 0.014f, h * 0.075f))
    drawRect(Color(0xFF3E2A1C), Offset(tableX + tableW * 0.88f, tableTop + h * 0.016f), Size(w * 0.014f, h * 0.075f))
    // كتب
    drawRoundRect(Color(0xFF8D5B4C), Offset(tableX + tableW * 0.08f, tableTop - h * 0.020f), Size(tableW * 0.32f, h * 0.019f), CornerRadius(3f))
    drawRect(Color(0xFFF0E6D2).copy(alpha = 0.85f), Offset(tableX + tableW * 0.10f, tableTop - h * 0.012f), Size(tableW * 0.28f, h * 0.004f))
    drawRoundRect(Color(0xFF4C6B8D), Offset(tableX + tableW * 0.10f, tableTop - h * 0.036f), Size(tableW * 0.26f, h * 0.016f), CornerRadius(3f))
    // شاي
    val teaX = tableX + tableW * 0.70f
    drawRoundRect(
        brush = Brush.verticalGradient(listOf(Color(0xFFF3DFB0), Color(0xFFC89A4E))),
        topLeft = Offset(teaX, tableTop - h * 0.030f), size = Size(w * 0.034f, h * 0.030f), cornerRadius = CornerRadius(6f)
    )
    drawRect(Color(0xFFFFF6DC).copy(alpha = 0.35f), Offset(teaX + w * 0.006f, tableTop - h * 0.026f), Size(w * 0.006f, h * 0.022f))
    listOf(0f, w * 0.012f).forEach { off ->
        val steam = Path().apply {
            moveTo(teaX + off + w * 0.012f, tableTop - h * 0.032f)
            quadraticBezierTo(teaX + off + w * 0.004f, tableTop - h * 0.048f, teaX + off + w * 0.014f, tableTop - h * 0.062f)
        }
        drawPath(steam, Color.White.copy(alpha = 0.18f), style = Stroke(width = 2f))
    }
    // كرسيين
    listOf(tableX - w * 0.10f, tableX + tableW + w * 0.02f).forEach { cx ->
        drawRoundRect(Color(0xFF4A3424), Offset(cx, tableTop + h * 0.004f), Size(w * 0.08f, h * 0.012f), CornerRadius(4f))
        drawRect(Color(0xFF4A3424), Offset(cx + w * 0.004f, tableTop + h * 0.012f), Size(w * 0.008f, h * 0.055f))
        drawRect(Color(0xFF4A3424), Offset(cx + w * 0.068f, tableTop + h * 0.012f), Size(w * 0.008f, h * 0.055f))
        drawRoundRect(Color(0xFF4A3424), Offset(cx + w * 0.004f, tableTop - h * 0.036f), Size(w * 0.072f, h * 0.010f), CornerRadius(4f))
        drawRect(Color(0xFF4A3424), Offset(cx + w * 0.004f, tableTop - h * 0.030f), Size(w * 0.008f, h * 0.034f))
    }

    // ١١) تظليل حواف (vignette) عشان المشهد يبقى أعمق
    drawRect(
        brush = Brush.radialGradient(
            colors = listOf(Color.Transparent, Color(0xFF05070F).copy(alpha = 0.55f)),
            center = Offset(w * 0.5f, h * 0.45f),
            radius = w * 0.85f
        )
    )
}
