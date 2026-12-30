package com.example.ui.screens.rooms

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.ReadexProFontFamily
import org.json.JSONObject
import androidx.compose.foundation.layout.statusBarsPadding

/**
 * شخصية الطالب في القعدة — بتتخزن على السيرفر كـJSON في `character` وبتترسم من
 * الـsprites الأصلية (`qaada_<key>_<pose>.png`)، ومفيش بيانات افتراضية مخترعة.
 *
 * `style` هو شكل الشخصية (الشعر)، ومفيش اختيار «ولد/بنت»: المرجع المعتمد مفيهوش
 * الاختيار ده، والأصل المرسوم ليه ستايلين بس. الـ`gender` لسه بيتكتب في الـJSON
 * عشان القعدات القديمة اللي على السيرفر تفضل تقرا صح.
 */
data class StudyCharacter(
    val style: String = "a",         // a = كيرلي | b = مفرود
    val watch: Boolean = false,
    val glasses: Int = 2             // 0 مدورة | 1 نظارة | 2 من غير (الافتراضي)
) {
    /**
     * مفتاح الشخصية في الـassets: `qaada_<key>_<pose>.png`.
     * الموجود دلوقتي: "a" (ولد) و"g" (بنت). أي شخصية جديدة بيتضاف سطر هنا وفي
     * `CharacterStyles` وبس (وباقي الشاشة مابتتغيرش).
     */
    val assetKey: String get() = if (style == "g") "g" else "a"

    fun toJson(): String = JSONObject()
        .put("style", style)
        .put("gender", if (style == "g") "GIRL" else "BOY")
        .put("watch", watch)
        .put("glasses", glasses)
        .toString()

    companion object {
        fun fromJson(raw: String?): StudyCharacter {
            if (raw.isNullOrBlank()) return StudyCharacter()
            return runCatching {
                val json = JSONObject(raw)
                StudyCharacter(
                    // القعدات القديمة كانت بتخزّن "b" (بنت) — بقت "g".
                    style = json.optString("style", "").ifBlank {
                        if (json.optString("gender", "BOY") == "GIRL") "g" else "a"
                    }.let { if (it == "b") "g" else it },
                    watch = json.optBoolean("watch", false),
                    glasses = json.optInt("glasses", 2)
                )
            }.getOrDefault(StudyCharacter())
        }
    }
}

/** الشخصيات الموجودة فعلًا في الـassets: ولد (a) وبنت (g). */
val CharacterStyles = listOf("a" to "ولد", "g" to "بنت")

private val GoldAccent = Color(0xFFD9A441)
private val GlassFrame = Color(0xFF23262B)
private val WatchStrap = Color(0xFF3E2723)

/**
 * معاينة الشخصية على مشهد السطوح.
 *
 * بتستخدم **الـsprite الأصلي** (`qaada_<key>_sit.png`) مش الرسم بالكود: الرسم
 * بالكود كان بيطلع بلوك بنفسجي صغير ورا الحيطة، والـsprite هو الفن الحقيقي.
 * الرسم بالكود بيفضل fallback لو الصورة مش موجودة في الـassets.
 */
@Composable
fun CharacterPreview(
    character: StudyCharacter,
    modifier: Modifier = Modifier,
    micOn: Boolean = true
) {
    Box(modifier = modifier) {
        RooftopSceneBackground()
        val sprite = rememberPoseBitmap(character.assetKey, POSE_SIT)
        if (sprite != null) {
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(vertical = 6.dp)
            ) {
                if (size.width <= 0f || size.height <= 0f) return@Canvas
                val k = minOf(size.width / sprite.width, size.height / sprite.height)
                val dstW = sprite.width * k
                val dstH = sprite.height * k
                val left = (size.width - dstW) / 2f
                val top = (size.height - dstH) / 2f
                drawImage(
                    image = sprite,
                    dstOffset = androidx.compose.ui.unit.IntOffset(left.toInt(), top.toInt()),
                    dstSize = androidx.compose.ui.unit.IntSize(dstW.toInt(), dstH.toInt())
                )
                // الساعة والنظارة طبقة حقيقية فوق الصورة بنفس مقاسات الـsprite.
                drawCharacterAccessories(character, left, top, k, k)
            }
        } else {
            Canvas(modifier = Modifier.fillMaxSize()) {
                drawCharacterFigure(
                    character = character,
                    centerX = size.width * 0.5f,
                    baseY = size.height * 0.80f,
                    scale = size.width * 0.0011f,
                    micOn = micOn
                )
            }
        }
    }
}

/**
 * وش الشخصية مقصوص من نفس الـsprite — لكروت أشكال الشخصية.
 *
 * قبل كده الكروت كانت بتعرض المشهد كامل فالشخصية كانت نقطة صغيرة، والاختيار
 * مش مفهوم من نظرة. النظارة بتترسم فوق القصّة كمان عشان تبان في الكارت.
 */
@Composable
fun CharacterFace(
    character: StudyCharacter,
    modifier: Modifier = Modifier
) {
    val sprite = rememberPoseBitmap(character.assetKey, POSE_SIT)
    if (sprite == null) {
        Box(modifier = modifier.background(Color(0xFF101724)))
        return
    }
    Canvas(modifier = modifier) {
        if (size.width <= 0f || size.height <= 0f) return@Canvas
        // الـsprite ٩٠٠×١٦٥٠ والراس بتبدأ عند ~١٧٪ من الارتفاع، فبنقص حواليها
        // بنسبة ثابتة من ارتفاع الصورة وبنحافظ على نسبة الكارت (مفيش تمطيط).
        val srcH = sprite.height * 0.22f
        val srcW = (srcH * (size.width / size.height)).coerceAtMost(sprite.width.toFloat())
        val srcX = ((sprite.width - srcW) / 2f).coerceAtLeast(0f)
        val srcY = (sprite.height * 0.16f).coerceAtLeast(0f)
        val safeH = srcH.toInt().coerceAtMost((sprite.height - srcY).toInt()).coerceAtLeast(1)
        drawImage(
            image = sprite,
            srcOffset = androidx.compose.ui.unit.IntOffset(srcX.toInt(), srcY.toInt()),
            srcSize = androidx.compose.ui.unit.IntSize(srcW.toInt().coerceAtLeast(1), safeH),
            dstSize = androidx.compose.ui.unit.IntSize(size.width.toInt(), size.height.toInt())
        )
        val kx = size.width / srcW
        val ky = size.height / safeH.toFloat()
        drawCharacterAccessories(character, -srcX * kx, -srcY * ky, kx, ky)
    }
}

/**
 * مواضع عينين كل شخصية بمقاسات الصورة الأصلية (٩٠٠×١٦٥٠) — اتقاست بالبكسل من
 * `qaada_a_sit.png` و`qaada_g_sit.png` (مراكز بياض العين) مش بالتخمين.
 * الرسغ عند (٥٦٥، ٩٩٥) في الاتنين تقريبًا.
 */
private fun faceAnchors(style: String): Triple<Float, Float, Float> =
    if (style == "g") Triple(382f, 504f, 502f) else Triple(395f, 490f, 494f)

/**
 * النظارة والساعة فوق الـsprite — نفس الكود بيشتغل في المعاينة الكبيرة وفي
 * كارت الوش.
 */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawCharacterAccessories(
    character: StudyCharacter,
    originX: Float,
    originY: Float,
    scaleX: Float,
    scaleY: Float
) {
    fun px(v: Float) = originX + v * scaleX
    fun py(v: Float) = originY + v * scaleY

    val (eyeLx, eyeRx, eyeYy) = faceAnchors(character.assetKey)
    val eyeY = py(eyeYy)
    val eyeL = px(eyeLx)
    val eyeR = px(eyeRx)
    val lens = 27f * scaleX
    val stroke = (lens * 0.24f).coerceAtLeast(1f)

    when (character.glasses) {
        0 -> {
            drawCircle(GlassFrame, lens, Offset(eyeL, eyeY), style = Stroke(stroke))
            drawCircle(GlassFrame, lens, Offset(eyeR, eyeY), style = Stroke(stroke))
            drawLine(GlassFrame, Offset(eyeL + lens, eyeY), Offset(eyeR - lens, eyeY), stroke)
        }
        1 -> {
            val w = lens * 1.85f
            val h = lens * 1.45f
            val corner = androidx.compose.ui.geometry.CornerRadius(h * 0.34f, h * 0.34f)
            drawRoundRect(
                GlassFrame,
                topLeft = Offset(eyeL - w / 2f, eyeY - h / 2f),
                size = Size(w, h),
                cornerRadius = corner,
                style = Stroke(stroke)
            )
            drawRoundRect(
                GlassFrame,
                topLeft = Offset(eyeR - w / 2f, eyeY - h / 2f),
                size = Size(w, h),
                cornerRadius = corner,
                style = Stroke(stroke)
            )
            drawLine(GlassFrame, Offset(eyeL + w / 2f, eyeY), Offset(eyeR - w / 2f, eyeY), stroke)
        }
        else -> Unit
    }

    if (character.watch) {
        val wx = px(565f)
        val wy = py(995f)
        val ww = 64f * scaleX
        val wh = 20f * scaleX
        drawRoundRect(
            WatchStrap,
            topLeft = Offset(wx - ww / 2f, wy - wh / 2f),
            size = Size(ww, wh),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(wh / 2f, wh / 2f)
        )
        drawCircle(GoldAccent, wh * 0.62f, Offset(wx, wy))
    }
}

/** رسم الشخصية: راس، شعر، جسم بهودي بلون مختار، دراعين، ساعة، نظارة، ومايك. */
fun androidx.compose.ui.graphics.drawscope.DrawScope.drawCharacterFigure(
    character: StudyCharacter,
    centerX: Float,
    baseY: Float,
    scale: Float,
    micOn: Boolean = true
) {
    // الرسم بالكود fallback بس (لو الصورة مش موجودة) — ألوان ثابتة لأن التخصيص
    // بالألوان محتاج أصول مرسومة، فمفيش اختيار للمستخدم هنا.
    val skin = Color(0xFFDDA87F)
    val hoodie = Color(0xFF1E88E5)
    val hairColor = Color(0xFF241C18)

    val headR = 26f * scale
    val headY = baseY - 150f * scale
    val shoulderY = headY + headR * 1.9f
    val bodyH = 110f * scale
    val bodyW = 92f * scale

    // ظل على الأرض
    drawOval(
        color = Color.Black.copy(alpha = 0.35f),
        topLeft = Offset(centerX - bodyW * 0.75f, baseY - 8f * scale),
        size = Size(bodyW * 1.5f, 16f * scale)
    )

    // الجسم (هودي)
    val bodyPath = Path().apply {
        moveTo(centerX - bodyW / 2f, baseY)
        lineTo(centerX - bodyW / 2f, shoulderY + 20f * scale)
        quadraticBezierTo(centerX - bodyW / 2f, shoulderY, centerX - bodyW / 4f, shoulderY)
        lineTo(centerX + bodyW / 4f, shoulderY)
        quadraticBezierTo(centerX + bodyW / 2f, shoulderY, centerX + bodyW / 2f, shoulderY + 20f * scale)
        lineTo(centerX + bodyW / 2f, baseY)
        close()
    }
    drawPath(bodyPath, color = hoodie)
    // كابوشن الهودي
    drawArc(
        color = hoodie.copy(alpha = 0.85f),
        startAngle = 200f,
        sweepAngle = 140f,
        useCenter = true,
        topLeft = Offset(centerX - headR * 1.5f, headY - headR * 0.4f),
        size = Size(headR * 3f, headR * 2.4f)
    )

    // الرقبة والراس
    drawRect(
        color = skin,
        topLeft = Offset(centerX - headR * 0.28f, headY + headR * 0.7f),
        size = Size(headR * 0.56f, headR * 0.7f)
    )
    drawCircle(color = skin, radius = headR, center = Offset(centerX, headY))

    // الشعر
    if (character.style == "g") {
        drawArc(
            color = hairColor,
            startAngle = 180f,
            sweepAngle = 180f,
            useCenter = true,
            topLeft = Offset(centerX - headR * 1.08f, headY - headR * 1.12f),
            size = Size(headR * 2.16f, headR * 2.1f)
        )
        drawRect(
            color = hairColor,
            topLeft = Offset(centerX - headR * 1.08f, headY - headR * 0.2f),
            size = Size(headR * 0.34f, headR * 1.9f)
        )
        drawRect(
            color = hairColor,
            topLeft = Offset(centerX + headR * 0.74f, headY - headR * 0.2f),
            size = Size(headR * 0.34f, headR * 1.9f)
        )
    } else {
        drawArc(
            color = hairColor,
            startAngle = 180f,
            sweepAngle = 180f,
            useCenter = true,
            topLeft = Offset(centerX - headR * 1.02f, headY - headR * 1.05f),
            size = Size(headR * 2.04f, headR * 1.35f)
        )
    }

    // العينين
    drawCircle(color = Color(0xFF241C18), radius = headR * 0.10f, center = Offset(centerX - headR * 0.34f, headY + headR * 0.05f))
    drawCircle(color = Color(0xFF241C18), radius = headR * 0.10f, center = Offset(centerX + headR * 0.34f, headY + headR * 0.05f))

    // النظارة
    when (character.glasses) {
        0 -> {
            drawCircle(color = GoldAccent.copy(alpha = 0.85f), radius = headR * 0.30f, center = Offset(centerX - headR * 0.34f, headY + headR * 0.05f), style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2.2f * scale))
            drawCircle(color = GoldAccent.copy(alpha = 0.85f), radius = headR * 0.30f, center = Offset(centerX + headR * 0.34f, headY + headR * 0.05f), style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2.2f * scale))
            drawLine(color = GoldAccent.copy(alpha = 0.85f), start = Offset(centerX - headR * 0.04f, headY + headR * 0.05f), end = Offset(centerX + headR * 0.04f, headY + headR * 0.05f), strokeWidth = 2f * scale)
        }
        1 -> {
            drawRoundRect(
                color = Color(0xFF11151F).copy(alpha = 0.9f),
                topLeft = Offset(centerX - headR * 0.72f, headY - headR * 0.12f),
                size = Size(headR * 1.44f, headR * 0.40f),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(4f * scale)
            )
        }
        else -> Unit
    }

    // ابتسامة
    drawArc(
        color = Color(0xFF8D4B3C),
        startAngle = 20f,
        sweepAngle = 140f,
        useCenter = false,
        topLeft = Offset(centerX - headR * 0.30f, headY + headR * 0.18f),
        size = Size(headR * 0.60f, headR * 0.40f),
        style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2f * scale)
    )

    // ساعة على المعصم
    if (character.watch) {
        drawCircle(
            color = GoldAccent,
            radius = 5f * scale,
            center = Offset(centerX - bodyW * 0.62f, baseY - bodyH * 0.42f)
        )
    }

    // سماعة + مايك
    drawArc(
        color = Color(0xFF151A26),
        startAngle = 190f,
        sweepAngle = 160f,
        useCenter = false,
        topLeft = Offset(centerX - headR * 1.15f, headY - headR * 1.15f),
        size = Size(headR * 2.3f, headR * 2.3f),
        style = androidx.compose.ui.graphics.drawscope.Stroke(width = 4f * scale)
    )
    drawCircle(color = Color(0xFF151A26), radius = headR * 0.22f, center = Offset(centerX - headR * 1.1f, headY))
    if (micOn) {
        drawLine(
            color = Color(0xFF151A26),
            start = Offset(centerX - headR * 1.1f, headY + headR * 0.15f),
            end = Offset(centerX - headR * 0.55f, headY + headR * 0.62f),
            strokeWidth = 2.4f * scale
        )
        drawCircle(color = GoldAccent, radius = 4f * scale, center = Offset(centerX - headR * 0.55f, headY + headR * 0.62f))
    }
}

/** سطر عنوان الشاشة: عنوان + سهم رجوع (RTL). */
@Composable
fun RoomHeader(title: String, subtitle: String? = null, onBack: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            // العنوان كان بيتغطى بساعة النظام في الهَب والمعالج (اللقطة 19 و20).
            .statusBarsPadding()
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontFamily = ReadexProFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 20.sp,
                color = Color(0xFF111111)
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    fontFamily = ReadexProFontFamily,
                    fontSize = 12.sp,
                    color = Color(0xFF6B6B6B)
                )
            }
        }
        Box(
            modifier = Modifier
                .size(38.dp)
                .background(Color(0xFFF1F1F1), CircleShape)
                .clickable { onBack() },
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                contentDescription = "رجوع",
                tint = Color(0xFF111111),
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

/** كارت اختيار بلون/شكل، وعليه علامة صح لو مختار. */
@Composable
fun SelectableCard(
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    label: String? = null,
    content: @Composable () -> Unit
) {
    Box(
        modifier = modifier
            .background(
                if (selected) Color(0xFFFFF6E2) else Color.White,
                RoundedCornerShape(16.dp)
            )
            .border(
                width = if (selected) 2.dp else 1.dp,
                color = if (selected) GoldAccent else Color(0xFFE6E6E6),
                shape = RoundedCornerShape(16.dp)
            )
            .clickable { onClick() }
            // قارئ الشاشة لازم يسمع الخيار و«مختار ولا لأ» — من غير ده الكارت بيطلع
            // عقدة من غير اسم في شجرة الـaccessibility (uiautomator بيشوف ٥ عناصر بس).
            .semantics(mergeDescendants = true) {
                role = Role.RadioButton
                this.selected = selected
                if (label != null) contentDescription = label
            }
            .padding(10.dp)
    ) {
        content()
        if (selected) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .size(20.dp)
                    .background(GoldAccent, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Check,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(14.dp)
                )
            }
        }
    }
}

@Composable
fun WizardProgress(currentStep: Int, steps: List<String>) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // من اليمين للشمال: القعدة ← الصحاب ← شخصيتك ← الكود
        steps.reversed().forEachIndexed { reversedIndex, label ->
            val index = steps.lastIndex - reversedIndex
            val done = index < currentStep
            val active = index == currentStep
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    modifier = Modifier
                        .size(if (active) 30.dp else 24.dp)
                        .background(
                            when {
                                done -> Color(0xFF2E7D32)
                                active -> GoldAccent
                                else -> Color(0xFFE0E0E0)
                            },
                            CircleShape
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    if (done) {
                        Icon(Icons.Default.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(14.dp))
                    } else {
                        Text(
                            "${index + 1}",
                            fontFamily = ReadexProFontFamily,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (active) Color.White else Color(0xFF8A8A8A)
                        )
                    }
                }
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    label,
                    fontFamily = ReadexProFontFamily,
                    fontSize = 10.sp,
                    color = if (active || done) Color(0xFF333333) else Color(0xFF9E9E9E)
                )
            }
            if (reversedIndex < steps.lastIndex) {
                Box(
                    modifier = Modifier
                        .width(14.dp)
                        .height(2.dp)
                        .background(Color(0xFFE0E0E0))
                )
            }
        }
    }
}

/** زرار أساسي (دهبي باليت التطبيق) بعرض الشاشة. */
@Composable
fun RoomPrimaryButton(text: String, enabled: Boolean = true, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .height(52.dp)
            .background(
                if (enabled) GoldAccent else Color(0xFFEDEDED),
                RoundedCornerShape(16.dp)
            )
            .clickable(enabled = enabled) { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Text(
            text,
            fontFamily = ReadexProFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 16.sp,
            color = if (enabled) Color(0xFF1B1B1B) else Color(0xFFBDBDBD)
        )
    }
}

/** خلفية الشاشات الداخلية (بيضاء بنفس هوية التطبيق). */
@Composable
fun RoomScreenBackground(content: @Composable () -> Unit) {
    Box(modifier = Modifier.fillMaxSize().background(Color(0xFFF7F7FA))) {
        content()
    }
}
