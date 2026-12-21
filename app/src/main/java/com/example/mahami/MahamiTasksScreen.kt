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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.database.TaskEntity
import com.example.domain.tasks.TaskReminderScheduler
import com.example.ui.MainViewModel
import com.example.ui.theme.AlexandriaFontFamily
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

private val TABS = listOf("النهارده", "الأسبوع", "متأخر", "الكل")

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun MahamiTasksScreen(
    viewModel: MainViewModel,
    onBack: () -> Unit,
    onOpenHabits: () -> Unit,
    onOpenCalendar: () -> Unit,
    onOpenHelp: () -> Unit,
    onOpenQuickAdd: () -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val tasks by viewModel.tasks.collectAsState()
    var tab by remember { mutableStateOf(0) }
    var lists by remember { mutableStateOf(MahamiStore.lists(context)) }
    var selectedList by remember { mutableStateOf<String?>(null) }
    var showAdd by remember { mutableStateOf(false) }
    var showNewList by remember { mutableStateOf(false) }
    var showSuggestions by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<TaskEntity?>(null) }

    val today = MahamiDates.today()
    val filtered = remember(tasks, tab, selectedList, today) {
        val byTab = when (tab) {
            0 -> tasks.filter { !it.isCompleted && isTodayTask(it, today) }
            1 -> tasks.filter { !it.isCompleted && isThisWeekTask(it, today) }
            2 -> tasks.filter { !it.isCompleted && isLateTask(it, today) }
            else -> tasks
        }
        if (selectedList == null) byTab else byTab.filter { it.tag == selectedList }
    }

    Box(modifier = Modifier.fillMaxSize().background(MahamiColors.Page)) {
        Column(modifier = Modifier.fillMaxSize()) {
            MahamiHeader(
                title = "مهامي",
                onBack = onBack,
                actions = {
                    MahamiCircleAction(emoji = "▶️", onClick = onOpenHelp, background = Color(0xFFFFE9E9))
                    MahamiCircleAction(emoji = "🌱", onClick = onOpenHabits)
                    Box(
                        modifier = Modifier
                            .padding(start = 6.dp)
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(Color.White)
                            .clickable(onClick = onOpenCalendar)
                            .testTag("calendar_action"),
                        contentAlignment = Alignment.Center
                    ) {
                        MahamiCalendarGlyph()
                    }
                }
            )

            // تابات الفلترة
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(Color.White)
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                TABS.forEachIndexed { index, label ->
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (tab == index) MahamiColors.Primary else Color.Transparent)
                            .clickable { tab = index }
                            .padding(vertical = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = label,
                            fontFamily = AlexandriaFontFamily,
                            fontSize = 13.sp,
                            fontWeight = if (tab == index) FontWeight.Bold else FontWeight.Medium,
                            color = if (tab == index) Color.White else MahamiColors.TextMuted
                        )
                    }
                }
            }

            // القوايم — بتلف لسطر تاني بدل ما تتقص في سكرول أفقي
            FlowRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                horizontalArrangement = Arrangement.Start,
                verticalAlignment = Alignment.CenterVertically
            ) {
                MahamiChip(
                    text = "الكل",
                    selected = selectedList == null,
                    onClick = { selectedList = null }
                )
                lists.forEach { list ->
                    MahamiChip(
                        text = list.name,
                        selected = selectedList == list.name,
                        onClick = { selectedList = list.name },
                        dotColor = list.color
                    )
                }
                Row(
                    modifier = Modifier
                        .padding(start = 8.dp)
                        .clip(RoundedCornerShape(50))
                        .background(Color.White)
                        .clickable { showNewList = true }
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(text = "+", color = MahamiColors.TextMuted, fontSize = 15.sp)
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "قايمة جديدة",
                        fontFamily = AlexandriaFontFamily,
                        fontSize = 13.sp,
                        color = MahamiColors.TextMuted
                    )
                }
            }

            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(
                    start = 16.dp, end = 16.dp, bottom = 110.dp
                ),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (filtered.isEmpty()) {
                    item {
                        MahamiEmptyState(
                            title = when (tab) {
                                0 -> "مافيش مهام النهارده"
                                1 -> "أسبوعك فاضي"
                                2 -> "مافيش حاجة متأخرة"
                                else -> "ابدأ بأول مهمة"
                            },
                            subtitle = "دوس + وضيف اللي في دماغك.",
                        )
                    }
                } else {
                    items(filtered, key = { it.id }) { task ->
                        MahamiTaskRow(
                            task = task,
                            listColor = lists.firstOrNull { it.name == task.tag }?.color ?: MahamiColors.Primary,
                            onToggle = { viewModel.toggleTaskCompleted(task) },
                            onClick = { editing = task }
                        )
                    }
                }

                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .background(Color.White)
                            .clickable { onOpenHabits() }
                            .padding(horizontal = 14.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(RoundedCornerShape(13.dp))
                                .background(Color(0xFFEAF6EE)),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(text = "🌱", fontSize = 19.sp)
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "عاداتي",
                                fontFamily = AlexandriaFontFamily,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                color = MahamiColors.TextPrimary
                            )
                            Text(
                                text = "ضيف عادة جاهزة",
                                fontFamily = AlexandriaFontFamily,
                                fontSize = 12.sp,
                                color = MahamiColors.TextMuted
                            )
                        }
                        Text(text = "‹", fontSize = 20.sp, color = MahamiColors.TextMuted)
                    }
                }
            }
        }

        // أزرار تحت
        Column(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(start = 18.dp, bottom = 22.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color.White)
                    .testTag("quick_add_fab")
                    .clickable { onOpenQuickAdd() },
                contentAlignment = Alignment.Center
            ) {
                Text(text = "✨", fontSize = 20.sp)
            }
            Spacer(Modifier.height(10.dp))
            Box(
                modifier = Modifier
                    .size(58.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(MahamiColors.Primary)
                    .clickable { showAdd = true },
                contentAlignment = Alignment.Center
            ) {
                Text(text = "+", fontSize = 30.sp, color = Color.White)
            }
        }

        if (showAdd) {
            MahamiAddTaskSheet(
                lists = lists,
                initialList = selectedList ?: lists.firstOrNull()?.name ?: "مذاكرة",
                onDismiss = { showAdd = false },
                onSave = { title, description, listName, dueMillis, priority, repeat, reminderMinutes ->
                    showAdd = false
                    scope.launch {
                        insertTaskWithReminder(
                            viewModel = viewModel,
                            context = context,
                            title = title,
                            description = description,
                            listName = listName,
                            dueMillis = dueMillis,
                            priority = priority,
                            repeat = repeat,
                            reminderMinutes = reminderMinutes
                        )
                        Toast.makeText(context, "اتضافت مهمة جديدة", Toast.LENGTH_SHORT).show()
                    }
                }
            )
        }

        editing?.let { task ->
            MahamiTaskDetailsSheet(
                task = task,
                onDismiss = { editing = null },
                onToggle = {
                    viewModel.toggleTaskCompleted(task)
                    editing = null
                },
                onDelete = {
                    viewModel.deleteTask(task)
                    editing = null
                }
            )
        }

        if (showNewList) {
            var name by remember { mutableStateOf("") }
            MahamiSheet(onDismiss = { showNewList = false }) {
                Text(
                    text = "قايمة جديدة",
                    fontFamily = AlexandriaFontFamily,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Bold,
                    color = MahamiColors.TextPrimary
                )
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    placeholder = { Text("اسم القايمة (مثلاً: كيميا)", fontFamily = AlexandriaFontFamily, fontSize = 13.sp) },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(14.dp))
                MahamiPrimaryButton(text = "تمام") {
                    if (name.isNotBlank()) {
                        lists = MahamiStore.addList(context, name.trim())
                        selectedList = name.trim()
                    }
                    showNewList = false
                }
            }
        }

        if (showSuggestions) {
            MahamiSheet(onDismiss = { showSuggestions = false }) {
                Text(
                    text = "اقتراحات سريعة",
                    fontFamily = AlexandriaFontFamily,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Bold,
                    color = MahamiColors.TextPrimary
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "دوس على أي واحدة تتضاف على مهامك النهارده.",
                    fontFamily = AlexandriaFontFamily,
                    fontSize = 12.sp,
                    color = MahamiColors.TextMuted
                )
                Spacer(Modifier.height(12.dp))
                listOf(
                    "راجع اللي ذاكرته امبارح",
                    "حل ١٠ تمارين",
                    "جهز شنطة بكرة",
                    "اقرا ٥ صفحة"
                ).forEach { suggestion ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 8.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(MahamiColors.Page)
                            .clickable {
                                viewModel.addTask(title = suggestion, tag = "مذاكرة")
                                showSuggestions = false
                                Toast.makeText(context, "اتضافت: $suggestion", Toast.LENGTH_SHORT).show()
                            }
                            .padding(horizontal = 14.dp, vertical = 13.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(text = "＋", color = MahamiColors.Primary, fontSize = 15.sp)
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = suggestion,
                            fontFamily = AlexandriaFontFamily,
                            fontSize = 14.sp,
                            color = MahamiColors.TextPrimary
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MahamiTaskRow(
    task: TaskEntity,
    listColor: Color,
    onToggle: () -> Unit,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(Color.White)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(24.dp)
                .clip(CircleShape)
                .background(if (task.isCompleted) MahamiColors.Primary else Color.Transparent)
                .clickable(onClick = onToggle),
            contentAlignment = Alignment.Center
        ) {
            if (task.isCompleted) {
                Text(text = "✓", color = Color.White, fontSize = 14.sp)
            } else {
                Box(
                    modifier = Modifier
                        .size(20.dp)
                        .clip(CircleShape)
                        .background(Color(0xFFE3E6EC))
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = task.title,
                fontFamily = AlexandriaFontFamily,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                color = if (task.isCompleted) MahamiColors.TextMuted else MahamiColors.TextPrimary,
                textDecoration = if (task.isCompleted) TextDecoration.LineThrough else TextDecoration.None
            )
            val meta = buildString {
                append(task.tag)
                if (task.dueDateMillis > 0L) {
                    append(" • ")
                    append(MahamiDates.longDate(MahamiDates.dateOfMillis(task.dueDateMillis)))
                }
            }
            Text(
                text = meta,
                fontFamily = AlexandriaFontFamily,
                fontSize = 11.sp,
                color = MahamiColors.TextMuted
            )
        }
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(listColor)
        )
    }
}

/** إدخال مهمة واحدة + جدولة تنبيهها (لو المستخدم اختار تذكير). */
internal suspend fun insertTaskWithReminder(
    viewModel: MainViewModel,
    context: android.content.Context,
    title: String,
    description: String,
    listName: String,
    dueMillis: Long,
    priority: String,
    repeat: String,
    reminderMinutes: Int
) {
    val id = withContext(Dispatchers.IO) {
        viewModel.db.taskDao().insertTask(
            TaskEntity(
                title = title,
                description = description,
                dueDateMillis = dueMillis,
                priority = priority,
                tag = listName,
                isRecurring = repeat != "NONE",
                recurrenceFrequency = repeat
            )
        )
    }
    if (reminderMinutes > 0 && dueMillis > 0L) {
        withContext(Dispatchers.IO) {
            TaskReminderScheduler.schedule(
                context = context,
                taskId = id,
                title = title,
                desc = "فاضل شوية على مهمتك",
                triggerAtMillis = dueMillis - reminderMinutes * 60_000L
            )
        }
    }
}

@Composable
internal fun MahamiAddTaskSheet(
    lists: List<MahamiList>,
    initialList: String,
    onDismiss: () -> Unit,
    onSave: (title: String, description: String, listName: String, dueMillis: Long, priority: String, repeat: String, reminderMinutes: Int) -> Unit
) {
    var title by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    var listName by remember { mutableStateOf(initialList) }
    var dueMillis by remember { mutableStateOf(0L) }
    var priority by remember { mutableStateOf("MEDIUM") }
    var repeat by remember { mutableStateOf("NONE") }
    var reminderMinutes by remember { mutableStateOf(0) }
    var open by remember { mutableStateOf<String?>(null) }

    val dateChip = if (dueMillis > 0L)
        MahamiDates.longDate(MahamiDates.dateOfMillis(dueMillis)) else "التاريخ"
    val timeChip = if (dueMillis > 0L) {
        val h = MahamiDates.dateOfMillis(dueMillis).let { _ ->
            java.time.Instant.ofEpochMilli(dueMillis)
                .atZone(java.time.ZoneId.systemDefault()).hour
        }
        MahamiDates.digits(if (h % 12 == 0) 12 else h % 12) + " " + if (h < 12) "ص" else "م"
    } else "الوقت"
    val reminderChip = when {
        reminderMinutes <= 0 -> "تذكير"
        reminderMinutes == 60 -> "قبل ساعة"
        reminderMinutes == 30 -> "قبل نص ساعة"
        else -> "قبل " + MahamiDates.digits(reminderMinutes) + " د"
    }

    MahamiSheet(onDismiss = onDismiss) {
        OutlinedTextField(
            value = title,
            onValueChange = { title = it },
            placeholder = {
                Text(
                    "عايز تعمل إيه؟",
                    fontFamily = AlexandriaFontFamily,
                    fontSize = 14.sp,
                    color = MahamiColors.TextMuted
                )
            },
            singleLine = false,
            maxLines = 3,
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier.fillMaxWidth().testTag("add_title"),
            textStyle = androidx.compose.ui.text.TextStyle(
                fontFamily = AlexandriaFontFamily,
                fontSize = 15.sp,
                color = MahamiColors.TextPrimary
            ),
            colors = androidx.compose.material3.TextFieldDefaults.colors(
                focusedContainerColor = Color.White,
                unfocusedContainerColor = Color.White,
                focusedIndicatorColor = MahamiColors.Primary,
                unfocusedIndicatorColor = MahamiColors.Border
            )
        )
        Spacer(Modifier.height(12.dp))

        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            verticalAlignment = Alignment.CenterVertically
        ) {
            SheetChip("📁 $listName", true) { open = if (open == "lists") null else "lists" }
            SheetChip(
                text = dateChip,
                active = dueMillis > 0L,
                leading = {
                    MahamiCalendarGlyph(
                        iconSize = 14.dp,
                        tint = if (dueMillis > 0L) MahamiColors.Primary else MahamiColors.TextMuted
                    )
                }
            ) { open = if (open == "date") null else "date" }
            SheetChip("⏰ $reminderChip", reminderMinutes > 0) { open = if (open == "reminder") null else "reminder" }
        }
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            SheetChip("🚩 " + when (priority) {
                "HIGH" -> "مهم"
                "URGENT" -> "عاجل"
                else -> "عادي"
            }, priority != "MEDIUM") { open = if (open == "priority") null else "priority" }
            SheetChip("🔁 " + when (repeat) {
                "DAILY" -> "كل يوم"
                "WEEKLY" -> "كل أسبوع"
                else -> "تكرار"
            }, repeat != "NONE") { open = if (open == "repeat") null else "repeat" }
            Spacer(Modifier.weight(1f))
            Text(
                text = "تفاصيل " + if (open == "details") "⌃" else "⌄",
                fontFamily = AlexandriaFontFamily,
                fontSize = 13.sp,
                color = MahamiColors.TextMuted,
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { open = if (open == "details") null else "details" }
                    .padding(horizontal = 10.dp, vertical = 8.dp)
            )
        }

        when (open) {
            "lists" -> {
                Spacer(Modifier.height(8.dp))
                Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
                    lists.forEach { list ->
                        MahamiChip(
                            text = list.name,
                            selected = listName == list.name,
                            onClick = { listName = list.name },
                            dotColor = list.color
                        )
                    }
                }
            }
            "date" -> {
                Spacer(Modifier.height(8.dp))
                Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
                    listOf(0 to "النهارده", 1 to "بكرة", 2 to "بعد بكرة", 7 to "الأسبوع الجاي").forEach { (offset, label) ->
                        val day = MahamiDates.today().plusDays(offset.toLong())
                        val target = day.atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
                        MahamiChip(
                            text = label,
                            selected = dueMillis > 0L && MahamiDates.dateOfMillis(dueMillis) == day,
                            onClick = { dueMillis = target }
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
                    listOf(9, 12, 15, 18, 21).forEach { hour ->
                        val label = MahamiDates.digits(if (hour % 12 == 0) 12 else hour % 12) + " " + if (hour < 12) "ص" else "م"
                        MahamiChip(
                            text = label,
                            selected = dueMillis > 0L && java.time.Instant.ofEpochMilli(dueMillis)
                                .atZone(java.time.ZoneId.systemDefault()).hour == hour,
                            onClick = {
                                val baseDay = if (dueMillis > 0L) MahamiDates.dateOfMillis(dueMillis) else MahamiDates.today()
                                dueMillis = baseDay.atTime(hour, 0)
                                    .atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
                            }
                        )
                    }
                }
            }
            "reminder" -> {
                Spacer(Modifier.height(8.dp))
                Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
                    listOf(0 to "من غير", 10 to "قبل ١٠ د", 30 to "قبل نص ساعة", 60 to "قبل ساعة").forEach { (value, label) ->
                        MahamiChip(
                            text = label,
                            selected = reminderMinutes == value,
                            onClick = { reminderMinutes = value }
                        )
                    }
                }
                if (dueMillis <= 0L) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "اختار التاريخ والوقت الأول عشان التذكير يشتغل.",
                        fontFamily = AlexandriaFontFamily,
                        fontSize = 11.sp,
                        color = MahamiColors.TextMuted
                    )
                }
            }
            "priority" -> {
                Spacer(Modifier.height(8.dp))
                Row {
                    listOf("MEDIUM" to "عادي", "HIGH" to "مهم", "URGENT" to "عاجل").forEach { (value, label) ->
                        MahamiChip(text = label, selected = priority == value, onClick = { priority = value })
                    }
                }
            }
            "repeat" -> {
                Spacer(Modifier.height(8.dp))
                Row {
                    listOf("NONE" to "مرة واحدة", "DAILY" to "كل يوم", "WEEKLY" to "كل أسبوع").forEach { (value, label) ->
                        MahamiChip(text = label, selected = repeat == value, onClick = { repeat = value })
                    }
                }
            }
            "details" -> {
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    placeholder = {
                        Text(
                            "أي تفاصيل تحب تفتكرها",
                            fontFamily = AlexandriaFontFamily,
                            fontSize = 12.sp
                        )
                    },
                    maxLines = 3,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        Spacer(Modifier.height(16.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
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
            Spacer(Modifier.weight(1f))
            val enabled = title.isNotBlank()
            Box(
                modifier = Modifier
                    .height(48.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(if (enabled) MahamiColors.Primary else Color(0xFFE3E6EC))
                    .clickable(enabled = enabled) {
                        if (title.isNotBlank()) {
                            onSave(title.trim(), notes.trim(), listName, dueMillis, priority, repeat, reminderMinutes)
                        }
                    }
                    .padding(horizontal = 30.dp)
                    .testTag("add_save"),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "ضيف",
                    fontFamily = AlexandriaFontFamily,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (enabled) Color.White else MahamiColors.TextMuted
                )
            }
        }
    }
}

@Composable
private fun SheetChip(
    text: String,
    active: Boolean,
    leading: (@Composable () -> Unit)? = null,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .padding(start = 8.dp)
            .clip(RoundedCornerShape(50))
            .background(if (active) MahamiColors.PrimarySoft else Color(0xFFF1F3F7))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        leading?.let {
            it()
            Spacer(Modifier.width(6.dp))
        }
        Text(
            text = text,
            fontFamily = AlexandriaFontFamily,
            fontSize = 13.sp,
            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
            color = if (active) MahamiColors.Primary else MahamiColors.TextPrimary
        )
    }
}

@Composable
private fun MahamiTaskDetailsSheet(
    task: TaskEntity,
    onDismiss: () -> Unit,
    onToggle: () -> Unit,
    onDelete: () -> Unit
) {
    MahamiSheet(onDismiss = onDismiss) {
        Text(
            text = task.title,
            fontFamily = AlexandriaFontFamily,
            fontSize = 19.sp,
            fontWeight = FontWeight.Bold,
            color = MahamiColors.TextPrimary
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = buildString {
                append(task.tag)
                if (task.dueDateMillis > 0L) {
                    append(" • ")
                    append(MahamiDates.longDate(MahamiDates.dateOfMillis(task.dueDateMillis)))
                }
            },
            fontFamily = AlexandriaFontFamily,
            fontSize = 12.sp,
            color = MahamiColors.TextMuted
        )
        if (task.description.isNotBlank()) {
            Spacer(Modifier.height(10.dp))
            Text(
                text = task.description,
                fontFamily = AlexandriaFontFamily,
                fontSize = 13.sp,
                color = MahamiColors.TextPrimary
            )
        }
        Spacer(Modifier.height(16.dp))
        MahamiPrimaryButton(
            text = if (task.isCompleted) "رجّعها غير مكتملة" else "علّمها خلصت",
            onClick = onToggle
        )
        Spacer(Modifier.height(10.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(Color(0xFFFDECEC))
                .clickable(onClick = onDelete),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "امسح المهمة",
                fontFamily = AlexandriaFontFamily,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                color = MahamiColors.Danger
            )
        }
    }
}

private fun dueAt(hour: Int): Long {
    val date = LocalDate.now().atTime(hour, 0)
    return date.atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
}

internal fun isTodayTask(task: TaskEntity, today: LocalDate): Boolean {
    // العادات مهمة متكررة كل يوم، فبتظهر في «يومي» طول ما هي مش مكتملة.
    if (task.isRecurring) return true
    if (task.dueDateMillis > 0L) return MahamiDates.dateOfMillis(task.dueDateMillis) == today
    val created = MahamiDates.dateOfMillis(task.createdAtMillis)
    return created == today
}

internal fun isThisWeekTask(task: TaskEntity, today: LocalDate): Boolean {
    if (task.dueDateMillis <= 0L) return false
    val due = MahamiDates.dateOfMillis(task.dueDateMillis)
    return !due.isBefore(today) && due.isBefore(today.plusDays(7))
}

internal fun isLateTask(task: TaskEntity, today: LocalDate): Boolean {
    if (task.dueDateMillis <= 0L) return false
    return MahamiDates.dateOfMillis(task.dueDateMillis).isBefore(today)
}
