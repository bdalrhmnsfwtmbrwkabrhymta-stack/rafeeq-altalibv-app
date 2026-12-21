package com.example.mahami

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.database.HabitEntity
import com.example.data.database.TaskEntity
import com.example.domain.habits.HabitAlarmScheduler
import com.example.ui.MainViewModel
import com.example.ui.theme.AlexandriaFontFamily
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/**
 * «اكتب بالعامية» — المستخدم بيكتب جملة بالمصري (ذاكر فيزيا بكرة ٨ المسا ومهم)
 * والتطبيق يفهم منها: المهمة، اليوم، الساعة، التكرار، الأولوية، التذكير، والقايمة.
 *
 * التحليل محلي بالكامل (من غير أي شبكة أو موديل خارجي) عشان يشتغل أوفلاين وبزيرو أعطال.
 */

/** نتيجة التحليل: كل حاجة المستخدم فهمها التطبيق من الجملة. */
data class QuickDraft(
    val raw: String,
    val title: String,
    val date: LocalDate,
    val hasTime: Boolean,
    val hour: Int,
    val minute: Int,
    val priority: String,
    val repeat: String,
    val repeatDays: List<Int>,
    val listName: String,
    val reminderMinutes: Int
) {
    val dueDateMillis: Long
        get() = date.atTime(hour, minute)
            .atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    fun dateLabel(today: LocalDate = LocalDate.now()): String = when (date) {
        today -> "النهارده"
        today.plusDays(1) -> "بكرة"
        today.plusDays(2) -> "بعد بكرة"
        else -> MahamiDates.longDate(date)
    }

    fun timeLabel(): String {
        if (!hasTime) return "من غير معاد"
        val h12 = if (hour % 12 == 0) 12 else hour % 12
        val m = minute.toString().padStart(2, '0')
        return MahamiDates.digits("$h12:$m") + " " + if (hour >= 12) "م" else "ص"
    }

    fun repeatLabel(): String = when (repeat) {
        "DAILY" -> "كل يوم"
        "WEEKLY" -> "كل أسبوع"
        "CUSTOM" -> "كل " + repeatDays.map { MahamiQuickParse.dayName(it) }.joinToString(" و")
        else -> "مرة واحدة"
    }

    fun reminderLabel(): String = when {
        reminderMinutes <= 0 -> "من غير تنبيه"
        reminderMinutes == 60 -> "قبل ساعة"
        reminderMinutes == 30 -> "قبل نص ساعة"
        else -> "قبل ${MahamiDates.digits(reminderMinutes)} دقيقة"
    }

    val isHabit: Boolean get() = repeat != "NONE"
}

object MahamiQuickParse {

    private val weekdays = linkedMapOf(
        "السبت" to 6, "سبت" to 6,
        "الاحد" to 7, "احد" to 7,
        "الاتنين" to 1, "اتنين" to 1, "الاثنين" to 1,
        "التلات" to 2, "تلات" to 2, "الثلاثاء" to 2, "ثلاثاء" to 2,
        "الاربع" to 3, "اربع" to 3, "الاربعاء" to 3,
        "الخميس" to 4, "خميس" to 4,
        "الجمعه" to 5, "جمعه" to 5
    )

    private val numberWords = mapOf(
        "واحد" to 1, "واحده" to 1, "اتنين" to 2, "تلاته" to 3, "تلات" to 3,
        "اربعه" to 4, "خمسه" to 5, "سته" to 6, "سبعه" to 7, "تمانيه" to 8,
        "تسعه" to 9, "عشره" to 10, "حداشر" to 11, "اتناشر" to 12
    )

    private val pmWords = setOf(
        "المسا", "مسا", "مساء", "مساءا", "مسائي", "بالليل", "الليل", "ليلا",
        "العصر", "عصر", "بالعصر", "الضهر", "الظهر", "ظهر", "بالظهر"
    )
    private val amWords = setOf(
        "الصبح", "صبح", "صباحا", "صباح", "الفجر", "فجر", "بالفجر"
    )

    private val studyWords = setOf(
        "ذاكر", "مذاكره", "ذاكره", "راجع", "مراجعه", "راجعلي", "حل", "تمارين",
        "بحث", "فيزيا", "كيميا", "رياضه", "عربي", "انجليزي", "درس", "امتحان",
        "ماث", "فرنساوي", "علوم", "تاريخ", "جغرافيا", "سلم", "مشروع", "كويز"
    )
    private val homeWords = setOf(
        "شنطه", "رتب", "اوضه", "غسيل", "سوق", "مكتب", "مطبخ", "بيت", "هدوم", "فوط"
    )
    private val personalWords = setOf(
        "مياه", "مايه", "نام", "اصحي", "اتمرن", "دكتور", "مصروف", "فلوس",
        "اهلك", "صحاب", "صيدليه", "شعر", "حلاق", "اتصل", "زور"
    )

    private fun normalizeToken(token: String): String {
        var s = token
        val arabicDigits = "٠١٢٣٤٥٦٧٨٩"
        val sb = StringBuilder()
        for (c in s) {
            val idx = arabicDigits.indexOf(c)
            if (idx >= 0) sb.append(('0' + idx)) else sb.append(c)
        }
        s = sb.toString()
        s = s.replace("\u0640", "")
        s = s.replace(Regex("[\u064B-\u0652]"), "")
        s = s.replace('أ', 'ا').replace('إ', 'ا').replace('آ', 'ا')
        s = s.replace('ى', 'ي').replace('ة', 'ه').replace('ؤ', 'و').replace('ئ', 'ي')
        return s.trim(' ', '.', '،', ',', '!', '؟', '?')
    }

    fun dayName(day: Int): String = when (day) {
        1 -> "اتنين"
        2 -> "تلات"
        3 -> "اربع"
        4 -> "خميس"
        5 -> "جمعة"
        6 -> "سبت"
        7 -> "حد"
        else -> ""
    }

    private fun resolveHour(hour: Int, pm: Boolean?, now: LocalTime): Pair<Int, Int> {
        val h = ((hour % 24) + 24) % 24
        if (h in 13..23) return h to 0
        if (pm == true) return (if (h == 12) 12 else h + 12) to 0
        if (pm == false) return (if (h == 12) 0 else h) to 0
        val am = if (h == 12) 0 else h
        val pmHour = if (h == 12) 12 else h + 12
        return if (LocalTime.of(am, 0).isAfter(now)) am to 0 else pmHour to 0
    }

    fun parse(
        input: String,
        today: LocalDate = LocalDate.now(),
        now: LocalTime = LocalTime.now()
    ): QuickDraft {
        val original = input.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
        val norm = original.map { normalizeToken(it) }
        val consumed = BooleanArray(original.size)

        fun consume(vararg idx: Int) {
            idx.forEach { if (it in consumed.indices) consumed[it] = true }
        }

        fun numAt(idx: Int): Int? {
            if (idx !in norm.indices) return null
            val t = norm[idx]
            t.toIntOrNull()?.let { return it }
            return numberWords[t] ?: numberWords[t.removePrefix("ال")]
        }

        // ١) التكرار
        var repeat = "NONE"
        var repeatDays: List<Int> = emptyList()
        var i = 0
        while (i < norm.size) {
            if (norm[i] == "كل" && !consumed[i]) {
                val nxt = norm.getOrNull(i + 1)
                if (nxt == "يوم" || nxt == "يوميا") {
                    repeat = "DAILY"
                    repeatDays = (1..7).toList()
                    consume(i, i + 1)
                    i += 2
                    continue
                }
                if (nxt == "اسبوع" || nxt == "اسبوعيا") {
                    repeat = "WEEKLY"
                    repeatDays = (1..7).toList()
                    consume(i, i + 1)
                    i += 2
                    continue
                }
                val days = mutableListOf<Int>()
                var j = i + 1
                while (j < norm.size) {
                    val cleaned = norm[j].removePrefix("و")
                    val d = weekdays[cleaned] ?: weekdays["ال$cleaned"]
                    if (d != null) {
                        days.add(d)
                        j++
                    } else break
                }
                if (days.isNotEmpty()) {
                    repeat = "CUSTOM"
                    repeatDays = days.distinct().sorted()
                    for (x in i until j) consume(x)
                    i = j
                    continue
                }
            }
            i++
        }

        // ٢) اليوم
        var date = today
        var dateFound = false

        for (k in 0 until norm.size - 1) {
            if (!consumed[k] && norm[k] == "بعد" && norm[k + 1].startsWith("بكره")) {
                date = today.plusDays(2)
                dateFound = true
                consume(k, k + 1)
            }
        }
        if (!dateFound) {
            for (k in norm.indices) {
                if (consumed[k]) continue
                val t = norm[k]
                when {
                    t.startsWith("بكره") || t == "غدا" -> {
                        date = today.plusDays(1); dateFound = true; consume(k)
                    }
                    t == "النهارده" || t == "اليوم" || t == "دلوقتي" -> {
                        date = today; dateFound = true; consume(k)
                    }
                }
            }
        }
        if (!dateFound) {
            for (k in norm.indices) {
                if (consumed[k]) continue
                val raw = norm[k]
                val d = weekdays[raw] ?: weekdays["ال$raw"]
                if (d == null) continue
                val nextWeek = norm.getOrNull(k + 1)?.let {
                    it == "الجاي" || it == "الجي" || it == "القادم" || it == "الجيه"
                } ?: false
                var delta = (d - today.dayOfWeek.value + 7) % 7
                if (delta == 0 && nextWeek) delta = 7
                date = today.plusDays(delta.toLong())
                dateFound = true
                consume(k)
                if (k > 0 && norm[k - 1] == "يوم") consume(k - 1)
                if (nextWeek) consume(k + 1)
                break
            }
        }

        // ٣) الوقت (وممكن يكون نسبي: بعد نص ساعة)
        var hasTime = false
        var hour24 = 9
        var minute = 0

        val relative = norm.indexOfFirst { it == "بعد" } .let { idx ->
            if (idx >= 0 && !consumed[idx]) {
                val a = norm.getOrNull(idx + 1)
                val b = norm.getOrNull(idx + 2)
                if (a == "نص" && (b == "ساعه" || b == "ساعة")) 30
                else if (a == "ساعه" || a == "ساعة") 60
                else -1
            } else -1
        }
        if (relative > 0) {
            val t = now.plusMinutes(relative.toLong())
            hasTime = true
            hour24 = t.hour
            minute = t.minute
            date = today
            val idx = norm.indexOfFirst { it == "بعد" }
            if (norm.getOrNull(idx + 2)?.let { it == "ساعه" || it == "ساعة" } == true) {
                consume(idx, idx + 1, idx + 2)
            } else {
                consume(idx, idx + 1)
            }
        } else {
            var timeIdx = -1
            for (k in norm.indices) {
                if (consumed[k]) continue
                val t = norm[k]
                if (t == "الساعه") {
                    if (numAt(k + 1) != null) {
                        timeIdx = k
                        break
                    }
                } else {
                    val n = numAt(k)
                    if (n != null && n <= 24) {
                        val nxt = norm.getOrNull(k + 1)
                        if (nxt != null && (pmWords.contains(nxt) || amWords.contains(nxt))) {
                            timeIdx = k
                            break
                        }
                    }
                }
            }
            if (timeIdx >= 0) {
                var j = if (norm[timeIdx] == "الساعه") timeIdx + 1 else timeIdx
                val h = numAt(j) ?: 0
                var m = 0
                var end = j + 1
                if (norm.getOrNull(end) == "ونص" || norm.getOrNull(end) == "ونصف") {
                    m = 30
                    end++
                }
                var pm: Boolean? = null
                val p = norm.getOrNull(end)
                if (p != null && pmWords.contains(p)) {
                    pm = true; end++
                } else if (p != null && amWords.contains(p)) {
                    pm = false; end++
                }
                val resolved = resolveHour(h, pm, now)
                hour24 = resolved.first
                minute = m
                hasTime = true
                for (x in timeIdx until end) consume(x)
            }
        }

        // ٤) التذكير
        var reminder = 0
        for (k in norm.indices) {
            if (consumed[k] || norm[k] != "قبل") continue
            val a = norm.getOrNull(k + 1)
            val b = norm.getOrNull(k + 2)
            when {
                a == "نص" && (b == "ساعه" || b == "ساعة") -> {
                    reminder = 30; consume(k, k + 1, k + 2)
                }
                a == "ساعه" || a == "ساعة" -> {
                    reminder = 60; consume(k, k + 1)
                }
                else -> {
                    val n = numAt(k + 1)
                    if (n != null && (b == "دقيقه" || b == "دقايق" || b == "دقيقة")) {
                        reminder = n; consume(k, k + 1, k + 2)
                    }
                }
            }
            if (reminder > 0) break
        }
        if (reminder == 0 && norm.any { it == "فكرني" || it == "ذكرني" || it == "فكرنى" }) {
            reminder = 10
        }
        if (reminder == 0 && hasTime) reminder = 10

        // ٥) الأولوية
        var priority = "MEDIUM"
        for (k in norm.indices) {
            if (consumed[k]) continue
            val t = norm[k].removePrefix("و")
            when {
                t == "مهم" -> {
                    priority = "HIGH"; consume(k)
                }
                t == "مستعجل" || t == "ضروري" || t == "لازم" -> {
                    priority = "URGENT"; consume(k)
                }
                t == "عادي" -> {
                    priority = "MEDIUM"; consume(k)
                }
            }
        }

        // ٦) القايمة
        val listName = when {
            norm.any { studyWords.contains(it.removePrefix("و")) } -> "مذاكرة"
            norm.any { homeWords.contains(it.removePrefix("و")) } -> "بيت"
            norm.any { personalWords.contains(it.removePrefix("و")) } -> "شخصي"
            else -> "شخصي"
        }

        // ٧) لو متكرر بأيام: أول يوم مطابق
        if (repeat == "CUSTOM" && repeatDays.isNotEmpty()) {
            var delta = 0L
            while (delta < 7 && repeatDays.none { it == today.plusDays(delta).dayOfWeek.value }) delta++
            date = today.plusDays(delta)
        }

        val title = original.filterIndexed { idx, _ -> !consumed[idx] }
            .joinToString(" ")
            .trim()
            .ifBlank { original.joinToString(" ") }

        return QuickDraft(
            raw = input.trim(),
            title = title,
            date = date,
            hasTime = hasTime,
            hour = hour24,
            minute = minute,
            priority = priority,
            repeat = repeat,
            repeatDays = repeatDays,
            listName = listName,
            reminderMinutes = reminder
        )
    }
}

@Composable
fun MahamiQuickAddScreen(
    viewModel: MainViewModel,
    onBack: () -> Unit,
    onOpenHelp: () -> Unit,
    onSaved: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var text by remember { mutableStateOf("") }
    var draft by remember { mutableStateOf<QuickDraft?>(null) }

    val examples = listOf(
        "ذاكر فيزيا بكرة ٨ المسا ومهم",
        "اشرب مياه كل يوم الساعة ١١",
        "سلم البحث يوم الخميس",
        "مذاكرة رياضة كل اتنين وخميس ٥ العصر"
    )

    Box(modifier = Modifier.fillMaxSize().background(MahamiColors.Page)) {
        Column(modifier = Modifier.fillMaxSize()) {
            MahamiHeader(
                title = "اكتب بالعامية",
                onBack = onBack,
                actions = {
                    MahamiCircleAction(
                        emoji = "▶️",
                        onClick = onOpenHelp,
                        background = Color(0xFFFFE9E9)
                    )
                }
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .weight(1f)
            ) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "عايز تعمل إيه؟",
                    fontFamily = AlexandriaFontFamily,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = MahamiColors.TextPrimary,
                    modifier = Modifier.fillMaxWidth(),
                    textAlign = TextAlign.Start
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 118.dp)
                        .testTag("quick_input"),
                    placeholder = {
                        Text(
                            text = "مثال: ذاكر فيزيا بكرة ٨ المسا ومهم",
                            fontFamily = AlexandriaFontFamily,
                            fontSize = 13.sp,
                            color = MahamiColors.TextMuted
                        )
                    },
                    shape = RoundedCornerShape(20.dp),
                    textStyle = androidx.compose.ui.text.TextStyle(
                        fontFamily = AlexandriaFontFamily,
                        fontSize = 15.sp,
                        color = MahamiColors.TextPrimary
                    ),
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = Color.White,
                        unfocusedContainerColor = Color.White,
                        focusedIndicatorColor = MahamiColors.Primary,
                        unfocusedIndicatorColor = MahamiColors.Border,
                        cursorColor = MahamiColors.Primary
                    )
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    text = "اكتب اللي في دماغك بلغتك — والتطبيق يطلع منها المهمة ومعادها وتكرارها، ويوريهالك قبل ما تتسجل.",
                    fontFamily = AlexandriaFontFamily,
                    fontSize = 12.sp,
                    color = MahamiColors.TextMuted,
                    modifier = Modifier.fillMaxWidth(),
                    textAlign = TextAlign.Start
                )
                Spacer(Modifier.height(14.dp))

                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.End
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.End
                    ) {
                        examples.take(2).forEach { ex ->
                            QuickExampleChip(ex) { text = ex }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.End
                    ) {
                        QuickExampleChip(examples[2]) { text = examples[2] }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.End
                    ) {
                        QuickExampleChip(examples[3]) { text = examples[3] }
                    }
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 16.dp)
            ) {
                MahamiPrimaryButton(text = "✦ قصصها مهام") {
                    val trimmed = text.trim()
                    if (trimmed.isBlank()) {
                        Toast.makeText(context, "اكتب الجملة الأول", Toast.LENGTH_SHORT).show()
                    } else {
                        draft = MahamiQuickParse.parse(trimmed)
                    }
                }
            }
        }

        draft?.let { d ->
            MahamiQuickDraftSheet(
                draft = d,
                onDismiss = { draft = null },
                onEdit = {
                    text = d.raw
                    draft = null
                },
                onSave = {
                    draft = null
                    scope.launch {
                        withContext(Dispatchers.IO) { saveDraft(viewModel, context, d) }
                        withContext(Dispatchers.Main) {
                            Toast.makeText(
                                context,
                                if (d.isHabit) "اتسجلت كعادة متكررة" else "اتسجلت مهمة",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                        text = ""
                        onSaved()
                    }
                }
            )
        }
    }
}

/** بيسجل النتيجة فعليًا: عادة (مع تنبيه حقيقي) لو فيها تكرار، أو مهمة عادية. */
suspend fun saveDraft(viewModel: MainViewModel, context: android.content.Context, d: QuickDraft) {
    if (d.isHabit) {
        val days = if (d.repeatDays.isEmpty()) (1..7).toList() else d.repeatDays
        val timeText = if (d.hasTime) d.timeLabel() else ""
        val habitId = viewModel.db.habitDao().insertHabit(
            HabitEntity(
                title = d.title,
                description = "من «اكتب بالعامية»",
                targetFrequencyPerWeek = days.size.coerceIn(1, 7),
                iconName = "CheckCircle"
            )
        )
        MahamiStore.saveHabitMeta(context, habitId, days, if (timeText.isNotBlank()) listOf(timeText) else emptyList())
        viewModel.db.taskDao().insertTask(
            TaskEntity(
                title = d.title,
                description = "عادة متكررة من «اكتب بالعامية»",
                tag = "عادات",
                isRecurring = true,
                recurrenceFrequency = if (d.repeat == "DAILY") "DAILY" else "WEEKLY",
                dueDateMillis = MahamiDates.startOfDayMillis(MahamiDates.today())
            )
        )
        if (timeText.isNotBlank()) {
            HabitAlarmScheduler.scheduleHabitReminders(
                context = context,
                habitId = habitId,
                title = d.title,
                description = "من «اكتب بالعامية»",
                selectedDays = days,
                reminders = listOf(timeText),
                soundType = "DEFAULT"
            )
        }
    } else {
        viewModel.addTask(
            title = d.title,
            description = "من «اكتب بالعامية»: ${d.raw}",
            dueDateMillis = d.dueDateMillis,
            priority = d.priority,
            tag = d.listName
        )
    }
}

@Composable
private fun QuickExampleChip(text: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .padding(start = 8.dp)
            .clip(RoundedCornerShape(50))
            .background(Color.White)
            .border(1.dp, MahamiColors.Border, RoundedCornerShape(50))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 9.dp)
    ) {
        Text(
            text = text,
            fontFamily = AlexandriaFontFamily,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            color = MahamiColors.TextPrimary
        )
    }
}

@Composable
private fun MahamiQuickDraftSheet(
    draft: QuickDraft,
    onDismiss: () -> Unit,
    onEdit: () -> Unit,
    onSave: () -> Unit
) {
    MahamiSheet(onDismiss = onDismiss) {
        Text(
            text = "فهمت كده",
            fontFamily = AlexandriaFontFamily,
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
            color = MahamiColors.TextPrimary
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = "راجع قبل ما تتسجل",
            fontFamily = AlexandriaFontFamily,
            fontSize = 12.sp,
            color = MahamiColors.TextMuted
        )
        Spacer(Modifier.height(14.dp))

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(MahamiColors.Page)
                .padding(14.dp)
        ) {
            DraftRow("المهمة", draft.title, "quick_title")
            DraftRow("اليوم", draft.dateLabel(), "quick_date")
            DraftRow("الساعة", draft.timeLabel(), "quick_time")
            DraftRow("التكرار", draft.repeatLabel(), "quick_repeat")
            DraftRow("التنبيه", draft.reminderLabel(), "quick_reminder")
            DraftRow("القايمة", draft.listName, "quick_list")
            DraftRow(
                "الأولوية",
                when (draft.priority) {
                    "HIGH" -> "مهم"
                    "URGENT" -> "مستعجل"
                    else -> "عادي"
                },
                "quick_priority"
            )
        }

        Spacer(Modifier.height(16.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "عدّل",
                fontFamily = AlexandriaFontFamily,
                fontSize = 14.sp,
                color = MahamiColors.TextMuted,
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(onClick = onEdit)
                    .padding(horizontal = 14.dp, vertical = 10.dp)
            )
            Spacer(Modifier.width(10.dp))
            MahamiPrimaryButton(text = "سجلها", modifier = Modifier.weight(1f)) { onSave() }
        }
    }
}

@Composable
private fun DraftRow(label: String, value: String, tag: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = value,
            fontFamily = AlexandriaFontFamily,
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold,
            color = MahamiColors.TextPrimary,
            modifier = Modifier
                .weight(1f)
                .testTag(tag),
            textAlign = TextAlign.Start
        )
        Spacer(Modifier.width(10.dp))
        Text(
            text = label,
            fontFamily = AlexandriaFontFamily,
            fontSize = 12.sp,
            color = MahamiColors.TextMuted
        )
    }
}
