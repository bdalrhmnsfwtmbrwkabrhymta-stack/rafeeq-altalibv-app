package com.example.mahami

import android.content.Context
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AddTask
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.AlexandriaFontFamily
import java.time.LocalDate

/**
 * ألوان قسم «مهام» — الأساسي أزرق زي باقي التطبيق، وألوان التصنيفات زي المرجع.
 */
object MahamiColors {
    val Primary = Color(0xFF1A6FE3)
    val PrimaryDark = Color(0xFF1454B8)
    val PrimarySoft = Color(0xFFEAF1FE)
    val Page = Color(0xFFF7F8FA)
    val Card = Color(0xFFFFFFFF)
    val TextPrimary = Color(0xFF111827)
    val TextMuted = Color(0xFF6B7280)
    val Border = Color(0xFFE7E9EE)
    val Lavender = Color(0xFFF0EDFB)
    val Danger = Color(0xFFEF4444)

    val Study = Color(0xFF7C3AED)
    val Personal = Color(0xFF2563EB)
    val Home = Color(0xFF0D9488)
    val ExtraPalette = listOf(
        Color(0xFFEA580C),
        Color(0xFFDB2777),
        Color(0xFF059669),
        Color(0xFF7C3AED),
        Color(0xFF2563EB),
        Color(0xFF0D9488)
    )
}

/** قايمة من قوايم «مهامي» (مذاكرة / شخصي / بيت / أي قايمة جديدة). */
data class MahamiList(
    val id: String,
    val name: String,
    val colorHex: Long
) {
    val color: Color get() = Color(colorHex)
}

val DefaultMahamiLists = listOf(
    MahamiList("study", "مذاكرة", 0xFF7C3AED),
    MahamiList("personal", "شخصي", 0xFF2563EB),
    MahamiList("home", "بيت", 0xFF0D9488)
)

data class HabitMeta(val days: List<Int>, val times: List<String>)

/** تخزين القوايم المخصّصة وإعدادات العادات اللي المستخدم ظبطها. */
object MahamiStore {
    private const val PREF = "mahami_section_prefs"
    private const val KEY_LISTS = "custom_lists"

    fun lists(context: Context): List<MahamiList> {
        val raw = context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
            .getString(KEY_LISTS, null) ?: return DefaultMahamiLists
        val parsed = raw.split("\n").mapNotNull { line ->
            val parts = line.split("|")
            if (parts.size < 3) null else {
                val hex = parts[2].toLongOrNull() ?: return@mapNotNull null
                MahamiList(parts[0], parts[1], hex)
            }
        }
        return if (parsed.isEmpty()) DefaultMahamiLists else parsed
    }

    fun saveLists(context: Context, lists: List<MahamiList>) {
        val raw = lists.joinToString("\n") { "${it.id}|${it.name}|${it.colorHex}" }
        context.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit()
            .putString(KEY_LISTS, raw).apply()
    }

    fun addList(context: Context, name: String): List<MahamiList> {
        val current = lists(context)
        if (current.any { it.name == name }) return current
        val color = MahamiColors.ExtraPalette[current.size % MahamiColors.ExtraPalette.size].value.toLong()
        val updated = current + MahamiList("custom_${System.currentTimeMillis()}", name, color)
        saveLists(context, updated)
        return updated
    }

    fun habitMeta(context: Context, habitId: Long): HabitMeta {
        val p = context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
        val days = p.getString("habit_days_$habitId", null)
        val times = p.getString("habit_times_$habitId", null)
        return HabitMeta(
            days = days?.split(",")?.mapNotNull { it.toIntOrNull() } ?: listOf(1, 2, 3, 4, 5, 6, 7),
            times = times?.split(",")?.filter { it.isNotBlank() } ?: emptyList()
        )
    }

    fun saveHabitMeta(context: Context, habitId: Long, days: List<Int>, times: List<String>) {
        context.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit()
            .putString("habit_days_$habitId", days.joinToString(","))
            .putString("habit_times_$habitId", times.joinToString(","))
            .apply()
    }
}

/** تواريخ عربية بأرقام عربية-هندية زي المرجع. */
object MahamiDates {
    private val arabicDigits = charArrayOf('٠', '١', '٢', '٣', '٤', '٥', '٦', '٧', '٨', '٩')
    private val weekdays = listOf("الاثنين", "الثلاثاء", "الأربعاء", "الخميس", "الجمعة", "السبت", "الأحد")
    private val months = listOf(
        "يناير", "فبراير", "مارس", "أبريل", "مايو", "يونيو",
        "يوليو", "أغسطس", "سبتمبر", "أكتوبر", "نوفمبر", "ديسمبر"
    )

    fun digits(value: Int): String = value.toString().map { c ->
        if (c.isDigit()) arabicDigits[c - '0'] else c
    }.joinToString("")

    fun digits(value: String): String = value.map { c ->
        if (c.isDigit()) arabicDigits[c - '0'] else c
    }.joinToString("")

    fun dayName(date: LocalDate): String = weekdays[date.dayOfWeek.value - 1]

    fun monthName(date: LocalDate): String = months[date.monthValue - 1]

    fun longDate(date: LocalDate): String = "${dayName(date)} ${digits(date.dayOfMonth)} ${monthName(date)}"

    fun monthTitle(date: LocalDate): String = "${monthName(date)} ${digits(date.year)}"

    fun key(date: LocalDate): String = date.toString()

    fun today(): LocalDate = LocalDate.now()

    fun startOfDayMillis(date: LocalDate): Long =
        date.atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()

    fun dateOfMillis(millis: Long): LocalDate =
        java.time.Instant.ofEpochMilli(millis).atZone(java.time.ZoneId.systemDefault()).toLocalDate()

    fun monthGrid(month: LocalDate): List<LocalDate?> {
        val first = month.withDayOfMonth(1)
        val length = month.lengthOfMonth()
        // الأسبوع يبدأ بالأحد زي المرجع
        val leading = if (first.dayOfWeek.value == 7) 0 else first.dayOfWeek.value
        val cells = ArrayList<LocalDate?>()
        repeat(leading) { cells.add(null) }
        for (d in 1..length) cells.add(month.withDayOfMonth(d))
        while (cells.size % 7 != 0) cells.add(null)
        return cells
    }
}

/** أيقونة تقويم مرسومة (الإيموجي 📅 بيطلع «17» جواها فمش بتشبه المرجع). */
@Composable
fun MahamiCalendarGlyph(
    modifier: Modifier = Modifier,
    iconSize: androidx.compose.ui.unit.Dp = 18.dp,
    tint: Color = MahamiColors.TextPrimary
) {
    Canvas(modifier = modifier.size(iconSize)) {
        val w = size.width
        val h = size.height
        val stroke = w * 0.11f
        drawRoundRect(
            color = tint,
            topLeft = Offset(w * 0.09f, h * 0.16f),
            size = Size(w * 0.82f, h * 0.76f),
            cornerRadius = CornerRadius(w * 0.18f),
            style = Stroke(width = stroke)
        )
        drawLine(
            color = tint,
            start = Offset(w * 0.09f, h * 0.40f),
            end = Offset(w * 0.91f, h * 0.40f),
            strokeWidth = stroke
        )
        drawLine(tint, Offset(w * 0.32f, h * 0.06f), Offset(w * 0.32f, h * 0.24f), strokeWidth = stroke, cap = StrokeCap.Round)
        drawLine(tint, Offset(w * 0.68f, h * 0.06f), Offset(w * 0.68f, h * 0.24f), strokeWidth = stroke, cap = StrokeCap.Round)
        drawCircle(tint, radius = w * 0.07f, center = Offset(w * 0.33f, h * 0.62f))
        drawCircle(tint, radius = w * 0.07f, center = Offset(w * 0.52f, h * 0.62f))
        drawCircle(tint, radius = w * 0.07f, center = Offset(w * 0.71f, h * 0.62f))
    }
}

/** هيدر القسم: رجوع يمين، عنوان في النص، وأزرار شمال. */
@Composable
fun MahamiHeader(
    title: String,
    onBack: () -> Unit,
    actions: @Composable () -> Unit = {}
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = onBack, modifier = Modifier.size(40.dp)) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = "رجوع",
                tint = MahamiColors.TextPrimary
            )
        }
        Text(
            text = title,
            fontFamily = AlexandriaFontFamily,
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold,
            color = MahamiColors.TextPrimary,
            textAlign = TextAlign.Center,
            modifier = Modifier.weight(1f)
        )
        Row(verticalAlignment = Alignment.CenterVertically) { actions() }
    }
}

@Composable
fun MahamiCircleAction(
    emoji: String,
    onClick: () -> Unit,
    background: Color = Color.White,
    desc: String = emoji
) {
    Box(
        modifier = Modifier
            .padding(start = 6.dp)
            .size(38.dp)
            .clip(CircleShape)
            .background(background)
            .clickable(onClick = onClick)
            .semantics { contentDescription = desc },
        contentAlignment = Alignment.Center
    ) {
        Text(text = emoji, fontSize = 17.sp)
    }
}

/** شيت سفلي بسيط (سكريم + كارت أبيض). */
@Composable
fun MahamiSheet(onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Box(modifier = Modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.35f))
                .clickable(
                    indication = null,
                    interactionSource = remember { MutableInteractionSource() }
                ) { onDismiss() }
        )
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .imePadding()
                .navigationBarsPadding()
                .clip(RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp))
                .background(Color.White)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 18.dp),
            content = content
        )
    }
}

@Composable
fun MahamiPrimaryButton(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(52.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(MahamiColors.Primary)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            fontFamily = AlexandriaFontFamily,
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
            color = Color.White
        )
    }
}

@Composable
fun MahamiEmptyState(
    title: String,
    subtitle: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector = Icons.Default.AddTask
) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(vertical = 26.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(96.dp)
                .clip(RoundedCornerShape(28.dp))
                .background(MahamiColors.Lavender),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MahamiColors.Primary,
                modifier = Modifier.size(38.dp)
            )
        }
        Spacer(Modifier.height(14.dp))
        Text(
            text = title,
            fontFamily = AlexandriaFontFamily,
            fontSize = 19.sp,
            fontWeight = FontWeight.Bold,
            color = MahamiColors.TextPrimary,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = subtitle,
            fontFamily = AlexandriaFontFamily,
            fontSize = 13.sp,
            color = MahamiColors.TextMuted,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
fun MahamiChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    dotColor: Color? = null
) {
    Row(
        modifier = Modifier
            .padding(start = 8.dp)
            .clip(RoundedCornerShape(50))
            .background(if (selected) MahamiColors.PrimarySoft else Color.White)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (dotColor != null) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(dotColor)
            )
            Spacer(Modifier.width(6.dp))
        }
        Text(
            text = text,
            fontFamily = AlexandriaFontFamily,
            fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = if (selected) MahamiColors.Primary else MahamiColors.TextMuted
        )
    }
}

@Composable
fun MahamiSectionCard(
    title: String,
    subtitle: String,
    emoji: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(Color.White)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(42.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(MahamiColors.PrimarySoft),
            contentAlignment = Alignment.Center
        ) {
            Text(text = emoji, fontSize = 20.sp)
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontFamily = AlexandriaFontFamily,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                color = MahamiColors.TextPrimary
            )
            Text(
                text = subtitle,
                fontFamily = AlexandriaFontFamily,
                fontSize = 12.sp,
                color = MahamiColors.TextMuted
            )
        }
        Text(text = "‹", fontSize = 20.sp, color = MahamiColors.TextMuted)
    }
}
