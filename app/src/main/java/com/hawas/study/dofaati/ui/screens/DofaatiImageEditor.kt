package com.hawas.study.dofaati.ui.screens

import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.graphics.Matrix
import android.graphics.Paint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.ReadexProFontFamily

/**
 * محرر الصورة قبل الإرسال: قص، تدوير، رسم بالإصبع، وجودة HD أو مضغوطة.
 * الأصل مش بيتلمس — اللي بيتبعت نسخة جديدة.
 */
@Composable
fun DofaatiImageEditor(
    bitmap: Bitmap,
    onCancel: () -> Unit,
    onDone: (Bitmap, Boolean) -> Unit
) {
    var scale by remember { mutableStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    var boxW by remember { mutableStateOf(0f) }
    var boxH by remember { mutableStateOf(0f) }
    var drawMode by remember { mutableStateOf(false) }
    var hd by remember { mutableStateOf(true) }
    var rotation by remember { mutableStateOf(0) }
    val strokes = remember { mutableStateListOf<List<Offset>>() }
    var current by remember { mutableStateOf<List<Offset>>(emptyList()) }
    val rotated = remember(bitmap, rotation) { rotateBitmap(bitmap, rotation) }
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = "تعديل الصورة",
            fontFamily = ReadexProFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 15.sp,
            color = Color(0xFF1F2937)
        )
        Spacer(modifier = Modifier.height(10.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(300.dp)
                .background(Color(0xFF0B1220), RoundedCornerShape(16.dp))
                .onSizeChanged { boxW = it.width.toFloat(); boxH = it.height.toFloat() }
                .pointerInput(drawMode) {
                    if (drawMode) {
                        detectDragGestures(
                            onDragStart = { current = listOf(it) },
                            onDrag = { change, _ -> current = current + change.position },
                            onDragEnd = {
                                if (current.size > 1) strokes.add(current)
                                current = emptyList()
                            }
                        )
                    } else {
                        detectTransformGestures { _, pan, zoom, _ ->
                            scale = (scale * zoom).coerceIn(1f, 5f)
                            offset += pan
                        }
                    }
                }
        ) {
            Image(
                bitmap = rotated.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer(
                        scaleX = scale,
                        scaleY = scale,
                        translationX = offset.x,
                        translationY = offset.y
                    )
            )
            Canvas(modifier = Modifier.fillMaxSize()) {
                strokes.forEach { stroke ->
                    for (i in 1 until stroke.size) {
                        drawLine(Color(0xFFEF4444), stroke[i - 1], stroke[i], strokeWidth = 6f)
                    }
                }
                for (i in 1 until current.size) {
                    drawLine(Color(0xFFEF4444), current[i - 1], current[i], strokeWidth = 6f)
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(10.dp)
                    .border(2.dp, Color.White.copy(alpha = 0.9f), RoundedCornerShape(14.dp))
            )
        }
        Spacer(modifier = Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedButton(onClick = { rotation = (rotation + 90) % 360 }) {
                Text("تدوير", fontFamily = ReadexProFontFamily, fontSize = 12.sp)
            }
            OutlinedButton(onClick = { drawMode = !drawMode }) {
                Text(
                    if (drawMode) "إنهاء الرسم" else "رسم",
                    fontFamily = ReadexProFontFamily,
                    fontSize = 12.sp
                )
            }
            OutlinedButton(onClick = { strokes.clear(); current = emptyList() }) {
                Text("مسح", fontFamily = ReadexProFontFamily, fontSize = 12.sp)
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = if (hd) "HD — الصورة زي ما هي، بدون ضغط" else "مضغوطة — حجم أصغر وجودة أقل",
                fontFamily = ReadexProFontFamily,
                fontSize = 12.sp,
                color = Color(0xFF64748B)
            )
            Switch(checked = hd, onCheckedChange = { hd = it })
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedButton(onClick = onCancel, modifier = Modifier.weight(1f)) {
                Text("إلغاء", fontFamily = ReadexProFontFamily)
            }
            Button(
                onClick = {
                    val result = buildEditedBitmap(rotated, strokes, current, scale, offset, boxW, boxH)
                    if (result == null) onCancel() else onDone(result, hd)
                },
                modifier = Modifier.weight(1f),
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2563EB))
            ) {
                Text("تم", fontFamily = ReadexProFontFamily)
            }
        }
    }
}

private fun rotateBitmap(source: Bitmap, degrees: Int): Bitmap {
    if (degrees % 360 == 0) return source
    val matrix = Matrix().apply { postRotate(degrees.toFloat()) }
    return runCatching {
        Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
    }.getOrDefault(source)
}

private fun buildEditedBitmap(
    source: Bitmap,
    strokes: List<List<Offset>>,
    current: List<Offset>,
    scale: Float,
    offset: Offset,
    boxW: Float,
    boxH: Float
): Bitmap? {
    if (boxW <= 0f || boxH <= 0f) return null
    val bw = source.width.toFloat()
    val bh = source.height.toFloat()
    val baseScale = maxOf(boxW / bw, boxH / bh)
    val eff = baseScale * scale
    val visW = (boxW / eff).toInt().coerceIn(1, source.width)
    val visH = (boxH / eff).toInt().coerceIn(1, source.height)
    val centerX = bw / 2f - offset.x / eff
    val centerY = bh / 2f - offset.y / eff
    val left = (centerX - visW / 2f).toInt().coerceIn(0, source.width - visW)
    val top = (centerY - visH / 2f).toInt().coerceIn(0, source.height - visH)
    val cropped = runCatching {
        Bitmap.createBitmap(source, left, top, visW, visH)
    }.getOrNull() ?: return null
    val all = if (current.size > 1) strokes + listOf(current) else strokes
    if (all.isEmpty()) return cropped
    val output = cropped.copy(Bitmap.Config.ARGB_8888, true)
    val canvas = android.graphics.Canvas(output)
    val paint = Paint().apply {
        color = AndroidColor.RED
        style = Paint.Style.STROKE
        isAntiAlias = true
        strokeCap = Paint.Cap.ROUND
        strokeWidth = 6f * (visW.toFloat() / boxW.coerceAtLeast(1f))
    }
    val sx = visW.toFloat() / boxW.coerceAtLeast(1f)
    val sy = visH.toFloat() / boxH.coerceAtLeast(1f)
    all.forEach { stroke ->
        val path = android.graphics.Path()
        stroke.forEachIndexed { index, point ->
            val x = point.x * sx
            val y = point.y * sy
            if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        canvas.drawPath(path, paint)
    }
    return output
}
