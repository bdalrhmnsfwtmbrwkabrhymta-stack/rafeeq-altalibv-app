package com.example.mahami

import android.widget.Toast
import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.MainViewModel
import com.example.ui.theme.AlexandriaFontFamily
import kotlinx.coroutines.launch

@Composable
fun MahamiSection(
    viewModel: MainViewModel,
    onNavigateBack: () -> Unit,
    onNavigateToRoute: (String) -> Unit = {}
) {
    var route by remember { mutableStateOf("day") }
    var showHelp by remember { mutableStateOf(false) }

    BackHandler {
        when (route) {
            "day" -> onNavigateBack()
            "quickadd" -> route = "tasks"
            else -> route = "day"
        }
    }

    when (route) {
        "tasks" -> MahamiTasksScreen(
            viewModel = viewModel,
            onBack = { route = "day" },
            onOpenHabits = { route = "habits" },
            onOpenCalendar = { route = "calendar" },
            onOpenHelp = { showHelp = true },
            onOpenQuickAdd = { route = "quickadd" }
        )
        "quickadd" -> MahamiQuickAddScreen(
            viewModel = viewModel,
            onBack = { route = "tasks" },
            onOpenHelp = { showHelp = true },
            onSaved = { route = "tasks" }
        )
        "habits" -> MahamiHabitsScreen(
            viewModel = viewModel,
            onBack = { route = "day" },
            onOpenHelp = { showHelp = true }
        )
        "calendar" -> MahamiCalendarScreen(
            viewModel = viewModel,
            onBack = { route = "day" }
        )
        else -> MahamiDayScreen(
            viewModel = viewModel,
            onBack = onNavigateBack,
            onOpenTasks = { route = "tasks" },
            onOpenCalendar = { route = "calendar" },
            onOpenRoute = onNavigateToRoute,
            onOpenHelp = { showHelp = true }
        )
    }

    if (showHelp) {
        MahamiHelpSheet(onDismiss = { showHelp = false })
    }
}

@Composable
private fun MahamiHelpSheet(onDismiss: () -> Unit) {
    MahamiSheet(onDismiss = onDismiss) {
        Text(
            text = "إزاي تستخدم «مهام»",
            fontFamily = AlexandriaFontFamily,
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
            color = MahamiColors.TextPrimary
        )
        Spacer(Modifier.height(10.dp))
        listOf(
            "«يومي»: كل اللي مطلوب منك النهارده في مكان واحد — الدايرة فوق بتوريك خلصت كام وفاضل كام.",
            "«مهامي»: التابات (النهارده / الأسبوع / متأخر / الكل) والقوايم (مذاكرة / شخصي / بيت) وكل مهمة ليها تفاصيل اختيارية: تنبيه، ملاحظات، تذكير، وتكرار.",
            "«عاداتي»: اختار عادة جاهزة، ظبط أيامها ومواعيدها، وهي هتبقى مهمة متكررة في «يومي» ومعاها تذكير حقيقي.",
            "«تقويمي»: الشهر كله قدامك، تدوس على أي يوم تشوف مهامه، وتحته معدل إنجازك وعدد اللي خلصته ويومك المتواصل."
        ).forEachIndexed { index, line ->
            Row(modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                Box(
                    modifier = Modifier
                        .size(24.dp)
                        .clip(CircleShape)
                        .background(MahamiColors.PrimarySoft),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = MahamiDates.digits(index + 1),
                        fontFamily = AlexandriaFontFamily,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = MahamiColors.Primary
                    )
                }
                Spacer(Modifier.width(10.dp))
                Text(
                    text = line,
                    fontFamily = AlexandriaFontFamily,
                    fontSize = 13.sp,
                    color = MahamiColors.TextPrimary,
                    modifier = Modifier.weight(1f)
                )
            }
        }
        Spacer(Modifier.height(16.dp))
        MahamiPrimaryButton(text = "تمام", onClick = onDismiss)
    }
}

@Composable
fun MahamiDayScreen(
    viewModel: MainViewModel,
    onBack: () -> Unit,
    onOpenTasks: () -> Unit,
    onOpenCalendar: () -> Unit,
    onOpenRoute: (String) -> Unit,
    onOpenHelp: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val tasks by viewModel.tasks.collectAsState()
    val notes by viewModel.notes.collectAsState()
    val today = MahamiDates.today()
    var showAdd by remember { mutableStateOf(false) }
    val lists = remember { MahamiStore.lists(context) }

    val todayTasks = tasks.filter { !it.isCompleted && isTodayTask(it, today) }
    val doneToday = tasks.count {
        it.isCompleted && it.dueDateMillis > 0L && MahamiDates.dateOfMillis(it.dueDateMillis) == today
    }
    val totalToday = todayTasks.size + doneToday
    val remaining = todayTasks.size

    Box(modifier = Modifier.fillMaxSize().background(MahamiColors.Page)) {
        Column(modifier = Modifier.fillMaxSize()) {
            MahamiHeader(
                title = "يومي",
                onBack = onBack,
                actions = {
                    MahamiCircleAction(
                        emoji = "\u25B6\uFE0F",
                        onClick = onOpenHelp,
                        background = Color(0xFFFFE9E9),
                        desc = "فيديو الشرح"
                    )
                    MahamiCircleAction(
                        emoji = "\uD83D\uDCC5",
                        onClick = onOpenCalendar,
                        desc = "تقويمي"
                    )
                    MahamiCircleAction(
                        emoji = "+",
                        onClick = { showAdd = true },
                        desc = "إضافة مهمة"
                    )
                }
            )

            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(
                    start = 16.dp, end = 16.dp, bottom = 100.dp
                ),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(22.dp))
                            .background(Color(0xFFEAF1FE))
                            .padding(horizontal = 16.dp, vertical = 16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Canvas(modifier = Modifier.size(64.dp)) {
                                val stroke = 7.dp.toPx()
                                drawArc(
                                    color = Color(0xFFD7E4FB),
                                    startAngle = 0f,
                                    sweepAngle = 360f,
                                    useCenter = false,
                                    topLeft = Offset(stroke / 2, stroke / 2),
                                    size = Size(size.width - stroke, size.height - stroke),
                                    style = Stroke(width = stroke, cap = StrokeCap.Round)
                                )
                                val progress = if (totalToday == 0) 0f else doneToday.toFloat() / totalToday
                                drawArc(
                                    color = MahamiColors.Primary,
                                    startAngle = -90f,
                                    sweepAngle = 360f * progress,
                                    useCenter = false,
                                    topLeft = Offset(stroke / 2, stroke / 2),
                                    size = Size(size.width - stroke, size.height - stroke),
                                    style = Stroke(width = stroke, cap = StrokeCap.Round)
                                )
                            }
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    text = "${MahamiDates.digits(doneToday)}/${MahamiDates.digits(totalToday)}",
                                    fontFamily = AlexandriaFontFamily,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MahamiColors.TextPrimary
                                )
                                Text(
                                    text = "خلصت",
                                    fontFamily = AlexandriaFontFamily,
                                    fontSize = 10.sp,
                                    color = MahamiColors.TextMuted
                                )
                            }
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = MahamiDates.longDate(today),
                                fontFamily = AlexandriaFontFamily,
                                fontSize = 17.sp,
                                fontWeight = FontWeight.Bold,
                                color = MahamiColors.TextPrimary
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = if (remaining == 0) "خلصت كل حاجة النهارده" else "فاضل ${MahamiDates.digits(remaining)} حاجة.",
                                fontFamily = AlexandriaFontFamily,
                                fontSize = 13.sp,
                                color = MahamiColors.TextMuted
                            )
                        }
                    }
                }

                item {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "من أقسامك",
                            fontFamily = AlexandriaFontFamily,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                            color = MahamiColors.TextPrimary
                        )
                        Spacer(Modifier.weight(1f))
                        Text(
                            text = "اضغط عشان تروح للقسم",
                            fontFamily = AlexandriaFontFamily,
                            fontSize = 11.sp,
                            color = MahamiColors.TextMuted
                        )
                    }
                }
                item {
                    MahamiSectionCard(
                        title = "تحدي النهارده",
                        subtitle = "جرب تحدي سريع يثبّت اللي ذاكرته",
                        emoji = "\uD83C\uDF31",
                        onClick = { onOpenRoute("games") }
                    )
                }
                item {
                    MahamiSectionCard(
                        title = "حاسب نفسك",
                        subtitle = "راجع كروتك السريعة قبل ما تنسى",
                        emoji = "\uD83D\uDCCB",
                        onClick = { onOpenRoute("flashcards") }
                    )
                }

                item {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "الملاحظات",
                            fontFamily = AlexandriaFontFamily,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                            color = MahamiColors.TextPrimary
                        )
                        Spacer(Modifier.weight(1f))
                        Text(
                            text = "كل الملاحظات",
                            fontFamily = AlexandriaFontFamily,
                            fontSize = 11.sp,
                            color = MahamiColors.Primary,
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { onOpenRoute("notes") }
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
                item {
                    val lastNote = notes.firstOrNull()
                    MahamiSectionCard(
                        title = lastNote?.title?.takeIf { it.isNotBlank() } ?: "مفيش ملاحظات لسه",
                        subtitle = lastNote?.content?.take(60)?.takeIf { it.isNotBlank() } ?: "اكتب أول ملاحظة من هنا",
                        emoji = "\uD83D\uDCDD",
                        onClick = { onOpenRoute("notes") }
                    )
                }

                item {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "مهامي",
                            fontFamily = AlexandriaFontFamily,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                            color = MahamiColors.TextPrimary
                        )
                        Spacer(Modifier.weight(1f))
                        Text(
                            text = "كل المهام",
                            fontFamily = AlexandriaFontFamily,
                            fontSize = 11.sp,
                            color = MahamiColors.Primary,
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { onOpenTasks() }
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }

                if (todayTasks.isEmpty()) {
                    item {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(18.dp))
                                .background(Color.White)
                                .padding(horizontal = 16.dp, vertical = 18.dp)
                        ) {
                            Text(
                                text = "مافيش مهام من عندك النهارده — دوس «مهمة» وضيف اللي في دماغك.",
                                fontFamily = AlexandriaFontFamily,
                                fontSize = 13.sp,
                                color = MahamiColors.TextMuted,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                } else {
                    items(todayTasks, key = { it.id }) { task ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(Color.White)
                                .clickable { viewModel.toggleTaskCompleted(task) }
                                .padding(horizontal = 14.dp, vertical = 13.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(22.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFFE3E6EC))
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = task.title,
                                    fontFamily = AlexandriaFontFamily,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = MahamiColors.TextPrimary
                                )
                                Text(
                                    text = task.tag,
                                    fontFamily = AlexandriaFontFamily,
                                    fontSize = 11.sp,
                                    color = MahamiColors.TextMuted
                                )
                            }
                        }
                    }
                }
            }
        }

        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(horizontal = 16.dp, vertical = 18.dp)
                .fillMaxWidth()
        ) {
            MahamiPrimaryButton(text = "+ مهمة", onClick = { showAdd = true })
        }

        if (showAdd) {
            MahamiAddTaskSheet(
                lists = lists,
                initialList = lists.firstOrNull()?.name ?: "مذاكرة",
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
    }
}
