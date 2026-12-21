package com.app.games.curriculum

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * مسار الوحدة: ٦ مراحل (مفردات/قواعد/قراءة/تحدي/مراجعة/زعيم) مع النجوم والقفل والإتقان.
 * الشاشة بيانات فقط: بتستقبل الوحدة والتقدم وتطلّع حدث «العب مرحلة».
 */
@Composable
fun UnitPathScreen(
    unitTitle: String,
    subjectTitle: String,
    gradeTitle: String,
    progress: UnitProgress,
    accent: Color = Color(0xFF8B1842),
    accentSoft: Color = Color(0xFFFCE8EF),
    isPreparing: Boolean = false,
    preparingMessage: String? = null,
    onPlayStage: (Int) -> Unit,
    onBack: () -> Unit
) {
    val nextStage = (1..StageKind.STAGES_PER_UNIT).firstOrNull { progress.starsFor(it) == 0 }
        ?: StageKind.STAGES_PER_UNIT

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF12081A))
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Surface(
                shape = CircleShape,
                color = Color.White.copy(alpha = 0.10f),
                modifier = Modifier
                    .size(38.dp)
                    .clickable { onBack() }
            ) {
                Box(contentAlignment = Alignment.Center) { Text("‹", color = Color.White, fontSize = 20.sp) }
            }
            Spacer(Modifier.size(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "$subjectTitle • $gradeTitle",
                    color = accentSoft,
                    fontSize = 12.sp
                )
                Text(
                    text = unitTitle,
                    color = Color.White,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.ExtraBold
                )
            }
            MasteryRing(percent = progress.masteryPercent(), accent = accent)
        }

        Text(
            text = "مسار الوحدة: ٦ مراحل • ${progress.unitStars()} من ${progress.maxStars()} نجمة",
            color = Color.White.copy(alpha = 0.65f),
            fontSize = 12.sp
        )

        if (isPreparing) {
            Card(
                colors = CardDefaults.cardColors(containerColor = Color.White.copy(alpha = 0.08f)),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = preparingMessage ?: "بنجهّز أسئلة الوحدة من كتاب الوزارة…",
                    color = Color.White,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(14.dp)
                )
            }
        }

        StageKind.entries.forEach { kind ->
            StageRow(
                kind = kind,
                stars = progress.starsFor(kind.index),
                unlocked = progress.isUnlocked(kind.index),
                isNext = kind.index == nextStage,
                accent = accent,
                accentSoft = accentSoft,
                onClick = { onPlayStage(kind.index) }
            )
        }

        Spacer(Modifier.height(4.dp))

        Button(
            onClick = { onPlayStage(nextStage) },
            enabled = !isPreparing,
            shape = RoundedCornerShape(18.dp),
            colors = ButtonDefaults.buttonColors(containerColor = accent),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = "العب المرحلة $nextStage — ${StageKind.forIndex(nextStage).titleAr}",
                color = Color.White,
                fontSize = 15.sp,
                fontWeight = FontWeight.ExtraBold,
                modifier = Modifier.padding(vertical = 6.dp)
            )
        }
        Text(
            text = "الأسئلة بتتولد من محتوى الوحدة وتتغير كل جولة",
            color = Color.White.copy(alpha = 0.45f),
            fontSize = 11.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun StageRow(
    kind: StageKind,
    stars: Int,
    unlocked: Boolean,
    isNext: Boolean,
    accent: Color,
    accentSoft: Color,
    onClick: () -> Unit
) {
    val container = when {
        isNext -> accent
        stars > 0 -> Color.White.copy(alpha = 0.12f)
        else -> Color.White.copy(alpha = 0.06f)
    }
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = container),
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (unlocked) 1f else 0.45f)
            .clickable(enabled = unlocked) { onClick() }
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(42.dp)
                    .background(
                        color = if (isNext) Color.White.copy(alpha = 0.22f) else accentSoft.copy(alpha = 0.18f),
                        shape = CircleShape
                    )
            ) {
                Text(
                    text = if (unlocked) "${kind.index}" else "🔒",
                    color = Color.White,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 16.sp
                )
            }
            Spacer(Modifier.size(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = kind.titleAr,
                    color = Color.White,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = if (kind.boss) "٥ أسئلة تطبيق • مكافأة مضاعفة" else "${kind.questionCount} بوابات",
                    color = Color.White.copy(alpha = 0.6f),
                    fontSize = 11.sp
                )
            }
            Text(
                text = starText(stars),
                color = if (stars > 0) Color(0xFFFFD166) else Color.White.copy(alpha = 0.35f),
                fontSize = 14.sp
            )
        }
    }
}

@Composable
private fun MasteryRing(percent: Int, accent: Color) {
    Box(contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.size(56.dp)) {
            val stroke = 6.dp.toPx()
            val arcSize = Size(size.width - stroke, size.height - stroke)
            drawArc(
                color = Color.White.copy(alpha = 0.15f),
                startAngle = 0f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = androidx.compose.ui.geometry.Offset(stroke / 2f, stroke / 2f),
                size = arcSize,
                style = Stroke(width = stroke, cap = StrokeCap.Round)
            )
            drawArc(
                color = accent,
                startAngle = -90f,
                sweepAngle = 360f * (percent.coerceIn(0, 100) / 100f),
                useCenter = false,
                topLeft = androidx.compose.ui.geometry.Offset(stroke / 2f, stroke / 2f),
                size = arcSize,
                style = Stroke(width = stroke, cap = StrokeCap.Round)
            )
        }
        Text(text = "$percent%", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
    }
}

private fun starText(stars: Int): String {
    val filled = "★".repeat(stars.coerceIn(0, 3))
    val empty = "☆".repeat(3 - stars.coerceIn(0, 3))
    return filled + empty
}
