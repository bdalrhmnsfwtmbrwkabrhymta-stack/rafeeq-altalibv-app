package com.example.mahami

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.database.TaskEntity
import com.example.ui.MainViewModel
import com.example.ui.theme.AlexandriaFontFamily
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.time.LocalDate

private val CALENDAR_HEADERS = listOf("ح", "ن", "ث", "ر", "خ", "ج", "س")

@Composable
fun MahamiCalendarScreen(
    viewModel: MainViewModel,
    onBack: () -> Unit
) {
    val tasks by viewModel.tasks.collectAsState()
    var month by remember { mutableStateOf(MahamiDates.today().withDayOfMonth(1)) }
    var selected by remember { mutableStateOf(MahamiDates.today()) }
    var streak by remember { mutableStateOf(0) }

    LaunchedEffect(tasks) {
        streak = withContext(Dispatchers.IO) {
            runCatching {
                val habits = viewModel.db.habitDao().getAllHabitsList()
                val dates = HashSet<LocalDate>()
                habits.forEach { habit ->
                    viewModel.db.habitDao().getLogsForHabit(habit.id).first().forEach { log ->
                        runCatching { LocalDate.parse(log.dateString) }.getOrNull()?.let { dates.add(it) }
                    }
                }
                var cursor = LocalDate.now()
                var count = 0
                while (dates.contains(cursor)) {
                    count++
                    cursor = cursor.minusDays(1)
                }
                count
            }.getOrDefault(0)
        }
    }

    val doneTasks = tasks.count { it.isCompleted }
    val totalTasks = tasks.size
    val rate = if (totalTasks == 0) 0 else (doneTasks * 100) / totalTasks
    val dayTasks = tasks.filter {
        !it.isCompleted && it.dueDateMillis > 0L &&
            MahamiDates.dateOfMillis(it.dueDateMillis) == selected
    }

    Column(modifier = Modifier.fillMaxSize().background(MahamiColors.Page)) {
        MahamiHeader(title = "تقويمي", onBack = onBack)

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(Color.White)
                    .padding(horizontal = 14.dp, vertical = 14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "‹",
                        fontSize = 22.sp,
                        color = MahamiColors.TextMuted,
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable { month = month.minusMonths(1) }
                            .padding(horizontal = 12.dp)
                    )
                    Text(
                        text = MahamiDates.monthTitle(month),
                        fontFamily = AlexandriaFontFamily,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = MahamiColors.TextPrimary,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = "›",
                        fontSize = 22.sp,
                        color = MahamiColors.TextMuted,
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable { month = month.plusMonths(1) }
                            .padding(horizontal = 12.dp)
                    )
                }
                Spacer(Modifier.height(8.dp))
                Row(modifier = Modifier.fillMaxWidth()) {
                    CALENDAR_HEADERS.forEach { header ->
                        Text(
                            text = header,
                            fontFamily = AlexandriaFontFamily,
                            fontSize = 12.sp,
                            color = MahamiColors.TextMuted,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
                val cells = MahamiDates.monthGrid(month)
                cells.chunked(7).forEach { week ->
                    Row(modifier = Modifier.fillMaxWidth()) {
                        week.forEach { date ->
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .aspectRatio(1f)
                                    .padding(3.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                if (date != null) {
                                    val isSelected = date == selected
                                    val isToday = date == MahamiDates.today()
                                    Box(
                                        modifier = Modifier
                                            .size(34.dp)
                                            .clip(CircleShape)
                                            .background(
                                                when {
                                                    isSelected -> MahamiColors.Primary
                                                    isToday -> MahamiColors.PrimarySoft
                                                    else -> Color.Transparent
                                                }
                                            )
                                            .clickable { selected = date },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = MahamiDates.digits(date.dayOfMonth),
                                            fontFamily = AlexandriaFontFamily,
                                            fontSize = 13.sp,
                                            fontWeight = if (isSelected || isToday) FontWeight.Bold else FontWeight.Normal,
                                            color = if (isSelected) Color.White else MahamiColors.TextPrimary
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(14.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "النهارده",
                    fontFamily = AlexandriaFontFamily,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = MahamiColors.TextPrimary,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = if (dayTasks.isEmpty()) "فاضي" else "${MahamiDates.digits(dayTasks.size)} مهمة",
                    fontFamily = AlexandriaFontFamily,
                    fontSize = 12.sp,
                    color = MahamiColors.TextMuted
                )
            }
            Spacer(Modifier.height(8.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(Color.White)
                    .padding(horizontal = 14.dp, vertical = 18.dp)
            ) {
                if (dayTasks.isEmpty()) {
                    Text(
                        text = "مافيش مهام في اليوم ده.",
                        fontFamily = AlexandriaFontFamily,
                        fontSize = 13.sp,
                        color = MahamiColors.TextMuted,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth()
                    )
                } else {
                    dayTasks.forEach { task: TaskEntity ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(9.dp)
                                    .clip(CircleShape)
                                    .background(MahamiColors.Primary)
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = task.title,
                                fontFamily = AlexandriaFontFamily,
                                fontSize = 14.sp,
                                color = MahamiColors.TextPrimary
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(14.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                MahamiStatCard(
                    title = MahamiDates.digits(rate) + "٪",
                    subtitle = "معدل الإنجاز",
                    emoji = "📈",
                    modifier = Modifier.weight(1f)
                )
                MahamiStatCard(
                    title = MahamiDates.digits(doneTasks),
                    subtitle = "خلصت",
                    emoji = "✅",
                    modifier = Modifier.weight(1f)
                )
                MahamiStatCard(
                    title = MahamiDates.digits(streak),
                    subtitle = "يوم متواصل",
                    emoji = "🔥",
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun MahamiStatCard(
    title: String,
    subtitle: String,
    emoji: String,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .background(Color.White)
            .padding(vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(text = emoji, fontSize = 18.sp)
        Spacer(Modifier.height(4.dp))
        Text(
            text = title,
            fontFamily = AlexandriaFontFamily,
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
            color = MahamiColors.TextPrimary
        )
        Text(
            text = subtitle,
            fontFamily = AlexandriaFontFamily,
            fontSize = 11.sp,
            color = MahamiColors.TextMuted
        )
    }
}
