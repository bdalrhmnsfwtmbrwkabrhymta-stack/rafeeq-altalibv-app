package com.example.mahami

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.database.HabitEntity
import com.example.data.database.HabitLogEntity
import com.example.domain.habits.HabitAlarmScheduler
import com.example.ui.MainViewModel
import com.example.ui.theme.AlexandriaFontFamily
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class HabitPreset(
    val title: String,
    val subtitle: String,
    val emoji: String
)

data class HabitCategory(
    val name: String,
    val emoji: String,
    val presets: List<HabitPreset>
)

val HabitCatalog = listOf(
    HabitCategory(
        name = "مذاكرة",
        emoji = "📚",
        presets = listOf(
            HabitPreset("راجع اللي ذاكرته امبارح", "المراجعة السريعة بتثبت اللي فهمته", "🔁"),
            HabitPreset("ذاكر ساعة", "ساعة كل يوم أنفع من ست ساعات يوم واحد", "⏳"),
            HabitPreset("جهز شنطة بكرة", "صباحك بيبقى أهدى بكتير", "🎒"),
            HabitPreset("حل تمارين", "الفهم بيتقاس بالحل مش بالقراية", "📝"),
            HabitPreset("سيب الموبايل ساعة", "ساعة من غير تشتيت بتساوي تلاتة معاه", "📵")
        )
    ),
    HabitCategory(
        name = "صحة",
        emoji = "💚",
        presets = listOf(
            HabitPreset("اشرب مياه", "التركيز بيقل أول ما تبتدي تعطش", "💧"),
            HabitPreset("نام بدري", "النوم هو اللي بيبثّت اللي ذاكرته", "🌙"),
            HabitPreset("اصحي بدري", "أول ساعتين في اليوم أنضف وقت للمذاكرة", "🌅"),
            HabitPreset("اتحرك شوية", "القعدة الطويلة بتنهّج الدماغ", "🏃"),
            HabitPreset("كل فطار", "المذاكرة على معدة فاضية بتتعب بسرعة", "🍎")
        )
    ),
    HabitCategory(
        name = "ديني",
        emoji = "🤍",
        presets = listOf(
            HabitPreset("ورد القرآن", "صفحة في اليوم أحسن من جزء كل شهر", "📖"),
            HabitPreset("أذكار الصباح", "دقايق بتبدأ يومك كله معاك", "🌅"),
            HabitPreset("أذكار المساء", "دقايق تقفل بيها يومك", "🌆")
        )
    ),
    HabitCategory(
        name = "حياة",
        emoji = "🏠",
        presets = listOf(
            HabitPreset("اطمن على حد بتحبه", "دقايق بتفرق معاهم", "☎️"),
            HabitPreset("رتب مكتبك", "مكتب مرتب بيسهّل المذاكرة", "🧹"),
            HabitPreset("سجل مصروف النهارده", "تعرف فلوسك راحت فين", "💰"),
            HabitPreset("حاسب نفسك", "راجع اللي ذاكرته قبل ما تنام", "📋")
        )
    )
)

@Composable
fun MahamiHabitsScreen(
    viewModel: MainViewModel,
    onBack: () -> Unit,
    onOpenHelp: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val habits by viewModel.habits.collectAsState()
    val todayKey = MahamiDates.key(MahamiDates.today())
    var doneToday by remember { mutableStateOf<Set<Long>>(emptySet()) }
    var selectedPreset by remember { mutableStateOf<HabitPreset?>(null) }
    var refreshTick by remember { mutableStateOf(0) }

    suspend fun loadDone(): Set<Long> = withContext(Dispatchers.IO) {
        viewModel.db.habitDao().getLogsForDate(todayKey).first()
            .map { it.habitId }
            .toSet()
    }

    LaunchedEffect(todayKey, refreshTick) {
        doneToday = loadDone()
    }

    Box(modifier = Modifier.fillMaxSize().background(MahamiColors.Page)) {
        Column(modifier = Modifier.fillMaxSize()) {
            MahamiHeader(
                title = "عاداتي",
                onBack = onBack,
                actions = {
                    MahamiCircleAction(emoji = "▶️", onClick = onOpenHelp, background = Color(0xFFFFE9E9))
                }
            )

            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(
                    start = 16.dp, end = 16.dp, bottom = 30.dp
                ),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .background(Color(0xFFEAF6EE))
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "اختار عادة، ظبط أيامها ومواعيدها، وهي هتبقى مهمة متكررة في «مهامي» — ومعاها تذكير.",
                            fontFamily = AlexandriaFontFamily,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            color = MahamiColors.TextPrimary,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(text = "🌱", fontSize = 22.sp)
                    }
                }

                if (habits.isNotEmpty()) {
                    item {
                        Text(
                            text = "عاداتك",
                            fontFamily = AlexandriaFontFamily,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                            color = MahamiColors.TextPrimary,
                            modifier = Modifier.padding(top = 10.dp, bottom = 2.dp)
                        )
                    }
                    items(habits, key = { it.id }) { habit ->
                        val done = doneToday.contains(habit.id)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(Color.White)
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(26.dp)
                                    .clip(CircleShape)
                                    .background(if (done) MahamiColors.Primary else Color(0xFFE3E6EC))
                                    .clickable {
                                        scope.launch {
                                            withContext(Dispatchers.IO) {
                                                if (done) {
                                                    viewModel.db.habitDao().deleteHabitLog(habit.id, todayKey)
                                                    viewModel.db.habitDao().updateHabit(
                                                        habit.copy(streakCount = (habit.streakCount - 1).coerceAtLeast(0))
                                                    )
                                                } else {
                                                    viewModel.db.habitDao().insertHabitLog(
                                                        HabitLogEntity(habitId = habit.id, dateString = todayKey)
                                                    )
                                                    viewModel.db.habitDao().updateHabit(
                                                        habit.copy(streakCount = habit.streakCount + 1)
                                                    )
                                                }
                                            }
                                            refreshTick++
                                        }
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                if (done) Text(text = "✓", color = Color.White, fontSize = 14.sp)
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = habit.title,
                                    fontFamily = AlexandriaFontFamily,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MahamiColors.TextPrimary
                                )
                                val meta = MahamiStore.habitMeta(context, habit.id)
                                val daysText = if (meta.days.size >= 7) "كل يوم" else
                                    meta.days.sorted().joinToString(" ") { dayShort(it) }
                                val timesText = if (meta.times.isEmpty()) "من غير تذكير" else meta.times.joinToString(" • ")
                                Text(
                                    text = "$daysText • $timesText",
                                    fontFamily = AlexandriaFontFamily,
                                    fontSize = 11.sp,
                                    color = MahamiColors.TextMuted
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .size(30.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFFFDECEC))
                                    .clickable {
                                        scope.launch {
                                            withContext(Dispatchers.IO) {
                                                viewModel.deleteHabit(habit)
                                            }
                                            refreshTick++
                                        }
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(text = "🗑", fontSize = 13.sp)
                            }
                        }
                    }
                }

                HabitCatalog.forEach { category ->
                    item {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 14.dp, bottom = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Start
                        ) {
                            Text(
                                text = category.name,
                                fontFamily = AlexandriaFontFamily,
                                fontSize = 17.sp,
                                fontWeight = FontWeight.Bold,
                                color = MahamiColors.TextPrimary
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(text = category.emoji, fontSize = 17.sp)
                        }
                    }
                    items(category.presets.chunked(2), key = { "${category.name}-${it.first().title}" }) { pair ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            pair.forEach { preset ->
                                HabitPresetCard(preset = preset, modifier = Modifier.weight(1f)) {
                                    selectedPreset = preset
                                }
                            }
                            if (pair.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
        }

        selectedPreset?.let { preset ->
            MahamiHabitSheet(
                preset = preset,
                onDismiss = { selectedPreset = null },
                onSave = { title, days, times, notify ->
                    selectedPreset = null
                    scope.launch {
                        withContext(Dispatchers.IO) {
                            val id = viewModel.db.habitDao().insertHabit(
                                HabitEntity(
                                    title = title,
                                    description = preset.subtitle,
                                    targetFrequencyPerWeek = days.size.coerceIn(1, 7),
                                    iconName = "CheckCircle"
                                )
                            )
                            MahamiStore.saveHabitMeta(context, id, days, if (notify) times else emptyList())
                            // العادة بتبقى مهمة متكررة في «يومي» زي المرجع
                            viewModel.db.taskDao().insertTask(
                                com.example.data.database.TaskEntity(
                                    title = title,
                                    description = preset.subtitle,
                                    tag = "عادات",
                                    isRecurring = true,
                                    recurrenceFrequency = "DAILY",
                                    dueDateMillis = MahamiDates.startOfDayMillis(MahamiDates.today())
                                )
                            )
                            if (notify && times.isNotEmpty()) {
                                HabitAlarmScheduler.scheduleHabitReminders(
                                    context = context,
                                    habitId = id,
                                    title = title,
                                    description = preset.subtitle,
                                    selectedDays = days,
                                    reminders = times,
                                    soundType = "DEFAULT"
                                )
                            }
                        }
                        refreshTick++
                        withContext(Dispatchers.Main) {
                            Toast.makeText(context, "العادة اتضافت", Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            )
        }
    }
}

@Composable
private fun HabitPresetCard(preset: HabitPreset, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Column(
        modifier = modifier
            .heightIn(min = 136.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(Color.White)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(text = preset.emoji, fontSize = 22.sp)
            Spacer(Modifier.weight(1f))
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .clip(CircleShape)
                    .background(Color(0xFFF1F3F7)),
                contentAlignment = Alignment.Center
            ) {
                Text(text = "+", fontSize = 15.sp, color = MahamiColors.TextMuted)
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = preset.title,
            fontFamily = AlexandriaFontFamily,
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold,
            color = MahamiColors.TextPrimary,
            maxLines = 2,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = preset.subtitle,
            fontFamily = AlexandriaFontFamily,
            fontSize = 11.sp,
            color = MahamiColors.TextMuted,
            maxLines = 3,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
@OptIn(ExperimentalLayoutApi::class)
private fun MahamiHabitSheet(
    preset: HabitPreset,
    onDismiss: () -> Unit,
    onSave: (title: String, days: List<Int>, times: List<String>, notify: Boolean) -> Unit
) {
    var title by remember { mutableStateOf(preset.title) }
    var notify by remember { mutableStateOf(true) }
    var days by remember { mutableStateOf(listOf(1, 2, 3, 4, 5, 6, 7)) }
    var times by remember { mutableStateOf(listOf("08:00 م")) }
    var hour by remember { mutableStateOf(8) }
    var isPm by remember { mutableStateOf(true) }

    MahamiSheet(onDismiss = onDismiss) {
        Text(
            text = "تفاصيل العادة",
            fontFamily = AlexandriaFontFamily,
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
            color = MahamiColors.TextPrimary
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = preset.subtitle,
            fontFamily = AlexandriaFontFamily,
            fontSize = 12.sp,
            color = MahamiColors.TextMuted
        )
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(
            value = title,
            onValueChange = { title = it },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(14.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "تنبيه",
                fontFamily = AlexandriaFontFamily,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                color = MahamiColors.TextPrimary,
                modifier = Modifier.weight(1f)
            )
            Switch(
                checked = notify,
                onCheckedChange = { notify = it },
                colors = SwitchDefaults.colors(
                    checkedThumbColor = Color.White,
                    checkedTrackColor = MahamiColors.Primary
                )
            )
        }
        if (notify) {
            Text(
                text = "التذكير",
                fontFamily = AlexandriaFontFamily,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                color = MahamiColors.TextPrimary
            )
            Spacer(Modifier.height(6.dp))
            // شرايح أوقات التذكير بتلف بدل التمرير الأفقي (2027-01-01).
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                times.forEach { time ->
                    MahamiChip(
                        text = time,
                        selected = false,
                        onClick = { times = times - time }
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically
            ) {
                (1..12).forEach { h ->
                    Box(
                        modifier = Modifier
                            .padding(start = 6.dp)
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(if (hour == h) MahamiColors.Primary else Color(0xFFF1F3F7))
                            .clickable { hour = h },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = MahamiDates.digits(h),
                            fontFamily = AlexandriaFontFamily,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (hour == h) Color.White else MahamiColors.TextMuted
                        )
                    }
                }
                Spacer(Modifier.width(8.dp))
                listOf(true to "م", false to "ص").forEach { (pm, label) ->
                    Box(
                        modifier = Modifier
                            .padding(start = 6.dp)
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(if (isPm == pm) MahamiColors.Primary else Color(0xFFF1F3F7))
                            .clickable { isPm = pm },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = label,
                            fontFamily = AlexandriaFontFamily,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (isPm == pm) Color.White else MahamiColors.TextMuted
                        )
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .background(MahamiColors.PrimarySoft)
                    .clickable {
                        val time = String.format(java.util.Locale.US, "%02d:00 %s", hour, if (isPm) "م" else "ص")
                        if (!times.contains(time)) times = times + time
                    }
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(text = "+", color = MahamiColors.Primary, fontSize = 15.sp)
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "ضيف الموعد ده",
                    fontFamily = AlexandriaFontFamily,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = MahamiColors.Primary
                )
            }
        }
        Spacer(Modifier.height(14.dp))
        Text(
            text = "تكرار",
            fontFamily = AlexandriaFontFamily,
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold,
            color = MahamiColors.TextPrimary
        )
        Spacer(Modifier.height(8.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            listOf(6, 7, 1, 2, 3, 4, 5).forEach { day ->
                val selected = days.contains(day)
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(if (selected) MahamiColors.Primary else Color(0xFFF1F3F7))
                        .clickable {
                            days = if (selected) days - day else (days + day).sorted()
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = dayShort(day),
                        fontFamily = AlexandriaFontFamily,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (selected) Color.White else MahamiColors.TextMuted,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
        Spacer(Modifier.height(18.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "إلغاء",
                fontFamily = AlexandriaFontFamily,
                fontSize = 14.sp,
                color = MahamiColors.TextMuted,
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(onClick = onDismiss)
                    .padding(horizontal = 12.dp, vertical = 10.dp)
            )
            Spacer(Modifier.width(10.dp))
            MahamiPrimaryButton(text = "تم", modifier = Modifier.weight(1f)) {
                if (title.isNotBlank()) {
                    onSave(title.trim(), days.ifEmpty { listOf(1, 2, 3, 4, 5, 6, 7) }, times, notify)
                }
            }
        }
    }
}

internal fun dayShort(day: Int): String = when (day) {
    1 -> "ن"
    2 -> "ث"
    3 -> "ر"
    4 -> "خ"
    5 -> "ج"
    6 -> "س"
    7 -> "ح"
    else -> ""
}
