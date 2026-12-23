package com.hawas.study.dofaati.ui.screens

import android.graphics.Bitmap
import android.graphics.Paint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * محرر صورة قبل الإرسال في شات الدفعة: قص + رسم + اختيار الجودة.
 * HD = الأصل من غير أي ضغط (قاعدة المستخدم). النسخة المعدّلة هي اللي بتتبعت، والأصل بيتحفظ كمان على السيرفر.
 */
@Composable
fun DofaatiImageEditSheet(
    source: Bitmap,
    onCancel: () -> Unit,
    onConfirm: (edited: Bitmap, keepOriginal: Boolean) -> Unit
) {
    var mode by remember { mutableStateOf("none") }
    var keepOriginal by remember { mutableStateOf(true) }
    var brush by remember { mutableStateOf(Color(0xFFE11D48)) }
    val strokes = remember { mutableStateListOf<MutableList<Offset>>() }
    var cropRect by remember { mutableStateOf<Rect?>(null) }
    var boxSize by remember { mutableStateOf(IntSize.Zero) }
    val ratio = remember(source) {
        if (source.height > 0) source.width.toFloat() / source.height.toFloat() else 1f
    }

    Dialog(onDismissRequest = onCancel) {
        Surface(shape = RoundedCornerShape(18.dp), color = Color(0xFF0F172A)) {
            Column(Modifier.padding(12.dp)) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp)
                        .aspectRatio(ratio)
                        .onSizeChanged { boxSize = it }
                        .background(Color.Black)
                        .pointerInput(mode) {
                            detectDragGestures(
                                onDragStart = { offset ->
                                    if (mode == "crop") {
                                        cropRect = Rect(offset, offset)
                                    } else if (mode == "draw") {
                                        strokes.add(mutableListOf(offset))
                                    }
                                },
                                onDrag = { change, _ ->
                                    change.consume()
                                    if (mode == "crop") {
                                        val current = cropRect
                                        if (current != null) {
                                            cropRect = Rect(current.left, current.top, change.position.x, change.position.y)
                                        }
                                    } else if (mode == "draw") {
                                        strokes.lastOrNull()?.add(change.position)
                                    }
                                }
                            )
                        }
                ) {
                    Image(
                        bitmap = source.asImageBitmap(),
                        contentDescription = null,
                        modifier = Modifier.fillMaxWidth(),
                        contentScale = ContentScale.Fit
                    )
                    Canvas(Modifier.fillMaxWidth().aspectRatio(ratio)) {
                        strokes.forEach { points ->
                            if (points.size > 1) {
                                val path = Path().apply {
                                    moveTo(points.first().x, points.first().y)
                                    points.drop(1).forEach { lineTo(it.x, it.y) }
                                }
                                drawPath(path, color = brush, style = Stroke(width = 7f))
                            }
                        }
                        val r = cropRect
                        if (r != null) {
                            val left = min(r.left, r.right)
                            val top = min(r.top, r.bottom)
                            val width = max(1f, max(r.left, r.right) - left)
                            val height = max(1f, max(r.top, r.bottom) - top)
                            drawRect(
                                color = Color.White.copy(alpha = 0.16f),
                                topLeft = Offset(left, top),
                                size = androidx.compose.ui.geometry.Size(width, height)
                            )
                            drawRect(
                                color = Color.White,
                                topLeft = Offset(left, top),
                                size = androidx.compose.ui.geometry.Size(width, height),
                                style = Stroke(width = 3f)
                            )
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    ToolChip("قص", mode == "crop") { mode = if (mode == "crop") "none" else "crop" }
                    ToolChip("رسم", mode == "draw") { mode = if (mode == "draw") "none" else "draw" }
                    ToolChip("تراجع", false) {
                        if (mode == "crop") cropRect = null else if (strokes.isNotEmpty()) strokes.removeAt(strokes.lastIndex)
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(Color(0xFFE11D48), Color(0xFF2563EB), Color(0xFF16A34A), Color(0xFFF59E0B)).forEach { c ->
                        Box(
                            modifier = Modifier
                                .size(22.dp)
                                .background(c, CircleShape)
                                .pointerInput(c) { detectDragGestures(onDragStart = { brush = c }, onDrag = { _, _ -> }) }
                        )
                    }
                    Text("HD", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    Switch(checked = keepOriginal, onCheckedChange = { keepOriginal = it })
                }
                Text(
                    text = if (keepOriginal) "HD: الأصل بيتحفظ زي ما هو + النسخة المعدّلة تتبعت"
                    else "⚠️ بدون HD: النسخة المعدّلة بس — الأصل مش هيتحفظ",
                    color = if (keepOriginal) Color(0xFFCBD5F5) else Color(0xFFFCA5A5),
                    fontSize = 11.sp,
                    modifier = Modifier.padding(top = 2.dp)
                )
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(onClick = onCancel) { Text("إلغاء", color = Color(0xFFCBD5F5)) }
                    TextButton(onClick = {
                        val edited = applyEdits(source, cropRect, strokes, boxSize, brush)
                        onConfirm(edited, keepOriginal)
                    }) { Text("إرسال", color = Color(0xFF34D399), fontWeight = FontWeight.Bold) }
                }
            }
        }
    }
}

@Composable
private fun ToolChip(label: String, active: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .background(if (active) Color(0xFF2563EB) else Color(0xFF1E293B), RoundedCornerShape(10.dp))
            .clickable { onClick() }
    ) {
        Text(
            text = label,
            color = Color.White,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
        )
    }
}

private fun applyEdits(
    source: Bitmap,
    cropRect: Rect?,
    strokes: List<List<Offset>>,
    boxSize: IntSize,
    brush: Color
): Bitmap {
    var out = source
    if (cropRect != null && boxSize.width > 0 && boxSize.height > 0) {
        val scaleX = source.width.toFloat() / boxSize.width.toFloat()
        val scaleY = source.height.toFloat() / boxSize.height.toFloat()
        val left = (min(cropRect.left, cropRect.right) * scaleX).roundToInt().coerceIn(0, source.width - 1)
        val top = (min(cropRect.top, cropRect.bottom) * scaleY).roundToInt().coerceIn(0, source.height - 1)
        val right = (max(cropRect.left, cropRect.right) * scaleX).roundToInt().coerceIn(left + 1, source.width)
        val bottom = (max(cropRect.top, cropRect.bottom) * scaleY).roundToInt().coerceIn(top + 1, source.height)
        if (right - left > 8 && bottom - top > 8) {
            out = Bitmap.createBitmap(source, left, top, right - left, bottom - top)
        }
    }
    if (strokes.isNotEmpty() && boxSize.width > 0 && boxSize.height > 0) {
        val mutable = out.copy(Bitmap.Config.ARGB_8888, true) ?: return out
        val canvas = android.graphics.Canvas(mutable)
        val paint = Paint().apply {
            isAntiAlias = true
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            strokeWidth = (mutable.width / 140f).coerceAtLeast(4f)
            color = brush.toArgb()
        }
        val scaleX = mutable.width.toFloat() / boxSize.width.toFloat()
        val scaleY = mutable.height.toFloat() / boxSize.height.toFloat()
        strokes.forEach { points ->
            if (points.size > 1) {
                val path = android.graphics.Path()
                path.moveTo(points.first().x * scaleX, points.first().y * scaleY)
                points.drop(1).forEach { path.lineTo(it.x * scaleX, it.y * scaleY) }
                canvas.drawPath(path, paint)
            }
        }
        out = mutable
    }
    return out
}
