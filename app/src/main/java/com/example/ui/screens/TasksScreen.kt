package com.example.ui.screens

import android.widget.Toast
import androidx.compose.animation.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.database.SubjectEntity
import com.example.data.database.TaskEntity
import com.example.ui.MainViewModel
import com.example.ui.components.FirebaseAuthFirestoreCard
import com.example.ui.components.WeeklyTasksAchievementChart
import com.example.ui.screens.ai.AiScheduleSuggestionDialog
import com.example.ui.theme.AlexandriaFontFamily
import com.example.ui.theme.BackgroundLight
import com.example.ui.theme.EmeraldContainer
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.SurfaceWhite
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import com.example.data.prayer.arabicDigits

private val TasksScreenBg = BackgroundLight
private val TasksCardSurface = SurfaceWhite
private val TasksSecondarySurface = EmeraldContainer
private val TasksPrimaryBlue = EmeraldPrimary
private val TasksTextPrimary = TextPrimary
private val TasksTextSecondary = TextMuted

@Composable
fun TasksScreen(
    viewModel: MainViewModel,
    onNavigateBack: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val tasks by viewModel.tasks.collectAsState()
    val subjects by viewModel.subjects.collectAsState()

    var showAddDialog by remember { mutableStateOf(false) }
    var editingTask by remember { mutableStateOf<TaskEntity?>(null) }
    var selectedFilter by remember { mutableStateOf("ALL") } // ALL, TODAY, HIGH_PRIORITY, COMPLETED
    var showAiScheduleDialog by remember { mutableStateOf(false) }
    var showWeeklyChart by remember { mutableStateOf(true) }
    var showCloudSyncDialog by remember { mutableStateOf(false) }
    val firebaseUser by viewModel.firebaseUser.collectAsState()

    val filteredTasks = remember(tasks, selectedFilter) {
        when (selectedFilter) {
            "TODAY" -> tasks.filter { !it.isCompleted }
            "HIGH_PRIORITY" -> tasks.filter { it.priority == "HIGH" || it.priority == "URGENT" }
            "COMPLETED" -> tasks.filter { it.isCompleted }
            else -> tasks
        }
    }

    val remainingCount = remember(tasks) { tasks.count { !it.isCompleted } }
    val completedCount = remember(tasks) { tasks.count { it.isCompleted } }

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        if (showCloudSyncDialog) {
            AlertDialog(
                onDismissRequest = { showCloudSyncDialog = false },
                shape = RoundedCornerShape(16.dp),
                containerColor = TasksCardSurface,
                confirmButton = {
                    OutlinedButton(
                        onClick = { showCloudSyncDialog = false },
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, TasksSecondarySurface),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = TasksSecondarySurface,
                            contentColor = TasksTextSecondary
                        )
                    ) {
                        Text(
                            text = "إغلاق",
                            fontFamily = AlexandriaFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp
                        )
                    }
                },
                text = {
                    FirebaseAuthFirestoreCard(viewModel = viewModel)
                }
            )
        }

        if (showAiScheduleDialog) {
            AiScheduleSuggestionDialog(
                viewModel = viewModel,
                onDismiss = { showAiScheduleDialog = false }
            )
        }

        Scaffold(
            containerColor = TasksScreenBg,
            topBar = {
                TasksTopHeaderBar(
                    remainingCount = remainingCount,
                    showWeeklyChart = showWeeklyChart,
                    isCloudConnected = firebaseUser != null,
                    onNavigateBack = onNavigateBack,
                    onToggleWeeklyChart = { showWeeklyChart = !showWeeklyChart },
                    onOpenAiSchedule = { showAiScheduleDialog = true },
                    onCloudSyncClick = {
                        if (firebaseUser != null) {
                            viewModel.syncAllDataToFirestore { _, msg ->
                                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                            }
                        } else {
                            showCloudSyncDialog = true
                        }
                    },
                    onExportLocalBackup = {
                        viewModel.exportLocalBackupToFile(context) { file, _ ->
                            if (file != null) {
                                Toast.makeText(
                                    context,
                                    "تم تصدير المهام والجدول بنجاح إلى: ${file.name}",
                                    Toast.LENGTH_LONG
                                ).show()
                            } else {
                                Toast.makeText(
                                    context,
                                    "حدث خطأ أثناء حفظ الملف",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        }
                    }
                )
            },
            floatingActionButton = {
                FloatingActionButton(
                    onClick = { showAddDialog = true },
                    shape = RoundedCornerShape(16.dp),
                    containerColor = TasksPrimaryBlue,
                    contentColor = Color.White,
                    elevation = FloatingActionButtonDefaults.elevation(
                        defaultElevation = 2.dp,
                        pressedElevation = 4.dp
                    ),
                    modifier = Modifier.testTag("tasks_add_fab")
                ) {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = "إضافة مهمة"
                    )
                }
            }
        ) { paddingValues ->
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues)
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(top = 14.dp, bottom = 92.dp)
            ) {
                // 1. Primary Action & Quick Summary Card
                item {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = TasksCardSurface,
                        border = BorderStroke(1.dp, TasksSecondarySurface),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = "مهامك الدراسية",
                                    fontFamily = AlexandriaFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 15.sp,
                                    color = TasksTextPrimary
                                )
                                Text(
                                    text = "المتبقية: $remainingCount • المكتملة: $completedCount",
                                    fontFamily = AlexandriaFontFamily,
                                    fontWeight = FontWeight.Normal,
                                    fontSize = 12.sp,
                                    color = TasksTextSecondary
                                )
                            }

                            Button(
                                onClick = { showAddDialog = true },
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = TasksPrimaryBlue,
                                    contentColor = Color.White
                                ),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                                modifier = Modifier
                                    .heightIn(min = 42.dp)
                                    .testTag("tasks_header_add_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Add,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "إضافة مهمة",
                                    fontFamily = AlexandriaFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp
                                )
                            }
                        }
                    }
                }

                // 2. Weekly Tasks Achievement Chart
                if (showWeeklyChart) {
                    item {
                        WeeklyTasksAchievementChart(
                            tasks = tasks,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                // 3. Gemini AI Smart Schedule Suggestion Banner
                item {
                    Surface(
                        onClick = { showAiScheduleDialog = true },
                        shape = RoundedCornerShape(16.dp),
                        color = TasksCardSurface,
                        border = BorderStroke(1.dp, TasksSecondarySurface),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(40.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(TasksSecondarySurface),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.AutoAwesome,
                                        contentDescription = null,
                                        tint = TasksPrimaryBlue,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                                Column(
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text(
                                        text = "جدول يومي محدد بكتل التركيز",
                                        fontFamily = AlexandriaFontFamily,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 14.sp,
                                        color = TasksTextPrimary
                                    )
                                    Text(
                                        text = "حلل مهامك الحالية واحصل على ترتيب زمني موزع للدراسة",
                                        fontFamily = AlexandriaFontFamily,
                                        fontWeight = FontWeight.Normal,
                                        fontSize = 12.sp,
                                        color = TasksTextSecondary
                                    )
                                }
                            }

                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = TasksSecondarySurface
                            ) {
                                Text(
                                    text = "تحليل",
                                    fontFamily = AlexandriaFontFamily,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = TasksPrimaryBlue,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }
                }

                // 4. Filter Chips (الكل / غير المكتملة / المكتملة / عالية الأهمية)
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TaskFilterPill(
                            label = "الكل (${arabicDigits(tasks.size)})",
                            selected = selectedFilter == "ALL",
                            onClick = { selectedFilter = "ALL" }
                        )
                        TaskFilterPill(
                            label = "غير المكتملة ($remainingCount)",
                            selected = selectedFilter == "TODAY",
                            onClick = { selectedFilter = "TODAY" }
                        )
                        TaskFilterPill(
                            label = "المكتملة ($completedCount)",
                            selected = selectedFilter == "COMPLETED",
                            onClick = { selectedFilter = "COMPLETED" }
                        )
                        TaskFilterPill(
                            label = "عالية الأهمية",
                            selected = selectedFilter == "HIGH_PRIORITY",
                            onClick = { selectedFilter = "HIGH_PRIORITY" }
                        )
                    }
                }

                // 5. Tasks List or Empty State
                if (filteredTasks.isEmpty()) {
                    item {
                        TasksEmptyStateCard(
                            hasAnyTasksAtAll = tasks.isNotEmpty(),
                            selectedFilter = selectedFilter,
                            onAddFirstTask = { showAddDialog = true },
                            onResetFilter = { selectedFilter = "ALL" }
                        )
                    }
                } else {
                    items(filteredTasks, key = { it.id }) { task ->
                        val subject = subjects.find { it.id == task.subjectId }
                        TaskCardItem(
                            task = task,
                            subjectName = subject?.name,
                            onToggleComplete = { viewModel.toggleTaskCompletion(task) },
                            onDelete = { viewModel.deleteTask(task) },
                            onEdit = { editingTask = task }
                        )
                    }
                }
            }
        }

        if (showAddDialog) {
            AddTaskDialog(
                subjects = subjects,
                onDismiss = { showAddDialog = false },
                onConfirm = { title, desc, subjectId, priority, tag ->
                    viewModel.addTask(
                        title = title,
                        description = desc,
                        subjectId = subjectId,
                        priority = priority,
                        dueDateMillis = System.currentTimeMillis() + 86400000L,
                        tag = tag
                    )
                    showAddDialog = false
                }
            )
        }

        val currentEditingTask = editingTask
        if (currentEditingTask != null) {
            EditTaskDialog(
                task = currentEditingTask,
                subjects = subjects,
                onDismiss = { editingTask = null },
                onConfirm = { updatedTask ->
                    viewModel.updateTask(updatedTask)
                    editingTask = null
                }
            )
        }
    }
}

@Composable
private fun TasksTopHeaderBar(
    remainingCount: Int,
    showWeeklyChart: Boolean,
    isCloudConnected: Boolean,
    onNavigateBack: (() -> Unit)?,
    onToggleWeeklyChart: () -> Unit,
    onOpenAiSchedule: () -> Unit,
    onCloudSyncClick: () -> Unit,
    onExportLocalBackup: () -> Unit
) {
    Surface(
        color = TasksCardSurface,
        border = BorderStroke(1.dp, TasksSecondarySurface),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f)
            ) {
                if (onNavigateBack != null) {
                    Surface(
                        onClick = onNavigateBack,
                        shape = RoundedCornerShape(12.dp),
                        color = TasksSecondarySurface,
                        modifier = Modifier
                            .size(40.dp)
                            .testTag("tasks_back_button")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "رجوع",
                                tint = TasksTextPrimary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }

                Column(
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = "إدارة المهام الدراسية",
                        fontFamily = AlexandriaFontFamily,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = TasksTextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "$remainingCount متبقية للإنجاز",
                        fontFamily = AlexandriaFontFamily,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = TasksPrimaryBlue
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                HeaderActionIconButton(
                    icon = Icons.Default.BarChart,
                    contentDescription = "عرض الرسم البياني الأسبوعي",
                    isActive = showWeeklyChart,
                    onClick = onToggleWeeklyChart
                )
                HeaderActionIconButton(
                    icon = Icons.Default.AutoAwesome,
                    contentDescription = "اقتراح جدول ذكي",
                    isActive = false,
                    onClick = onOpenAiSchedule
                )
                HeaderActionIconButton(
                    icon = if (isCloudConnected) Icons.Default.CloudDone else Icons.Default.CloudQueue,
                    contentDescription = "مزامنة السحابة",
                    isActive = isCloudConnected,
                    onClick = onCloudSyncClick
                )
                HeaderActionIconButton(
                    icon = Icons.Default.Download,
                    contentDescription = "تصدير المهام لملف محلي",
                    isActive = false,
                    onClick = onExportLocalBackup
                )
            }
        }
    }
}

@Composable
private fun HeaderActionIconButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    isActive: Boolean,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(8.dp),
        color = if (isActive) TasksPrimaryBlue else TasksSecondarySurface,
        modifier = Modifier.size(36.dp)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = if (isActive) Color.White else TasksTextSecondary,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
private fun TaskFilterPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = if (selected) TasksPrimaryBlue else TasksCardSurface,
        border = BorderStroke(
            width = 1.dp,
            color = if (selected) TasksPrimaryBlue else TasksSecondarySurface
        )
    ) {
        Text(
            text = label,
            fontFamily = AlexandriaFontFamily,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            fontSize = 12.sp,
            color = if (selected) Color.White else TasksTextSecondary,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
        )
    }
}

@Composable
private fun TasksEmptyStateCard(
    hasAnyTasksAtAll: Boolean,
    selectedFilter: String,
    onAddFirstTask: () -> Unit,
    onResetFilter: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = TasksCardSurface,
        border = BorderStroke(1.dp, TasksSecondarySurface),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(84.dp)
                    .clip(CircleShape)
                    .background(TasksSecondarySurface),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.CheckCircleOutline,
                    contentDescription = null,
                    modifier = Modifier.size(36.dp),
                    tint = TasksPrimaryBlue
                )
            }

            Text(
                text = if (!hasAnyTasksAtAll) {
                    "لا توجد مهام دراسية مضافة بعد"
                } else {
                    when (selectedFilter) {
                        "COMPLETED" -> "لا توجد مهام مكتملة بعد"
                        "TODAY" -> "أحسنت! لا توجد مهام غير مكتملة حاليًا"
                        "HIGH_PRIORITY" -> "لا توجد مهام عالية الأهمية في قائمتك"
                        else -> "لا توجد مهام في هذه القائمة حاليًا"
                    }
                },
                fontFamily = AlexandriaFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 17.sp,
                color = TasksTextPrimary,
                textAlign = TextAlign.Center
            )

            Text(
                text = if (!hasAnyTasksAtAll) {
                    "ابدأ بتنظيم يومك الدراسي وإضافة أول مهمة أو واجب أو مراجعة لمتابعة إنجازك أولًا بأول."
                } else {
                    "يمكنك عرض جميع المهام أو إضافة مهمة دراسية جديدة إلى قائمتك الآن."
                },
                fontFamily = AlexandriaFontFamily,
                fontWeight = FontWeight.Normal,
                fontSize = 13.sp,
                color = TasksTextSecondary,
                textAlign = TextAlign.Center,
                lineHeight = 20.sp
            )

            Spacer(modifier = Modifier.height(4.dp))

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(
                    onClick = onAddFirstTask,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = TasksPrimaryBlue,
                        contentColor = Color.White
                    ),
                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (!hasAnyTasksAtAll) "إضافة أول مهمة" else "إضافة مهمة جديدة",
                        fontFamily = AlexandriaFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp
                    )
                }

                if (hasAnyTasksAtAll && selectedFilter != "ALL") {
                    OutlinedButton(
                        onClick = onResetFilter,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, TasksSecondarySurface),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = TasksSecondarySurface,
                            contentColor = TasksTextSecondary
                        ),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)
                    ) {
                        Text(
                            text = "عرض الكل",
                            fontFamily = AlexandriaFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun TaskCardItem(
    task: TaskEntity,
    subjectName: String?,
    onToggleComplete: () -> Unit,
    onDelete: () -> Unit,
    onEdit: (() -> Unit)? = null
) {
    val formattedDate = remember(task.dueDateMillis, task.createdAtMillis) {
        val targetMillis = if (task.dueDateMillis > 0L) task.dueDateMillis else task.createdAtMillis
        if (targetMillis > 0L) {
            runCatching {
                SimpleDateFormat("yyyy/MM/dd", Locale.US).format(Date(targetMillis))
            }.getOrNull()
        } else {
            null
        }
    }

    val priorityLabelAr = remember(task.priority) {
        when (task.priority.uppercase(Locale.US)) {
            "URGENT", "HIGH" -> "أولوية عالية"
            "LOW" -> "أولوية عادية"
            else -> null
        }
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (task.isCompleted) 0.65f else 1f),
        shape = RoundedCornerShape(16.dp),
        color = TasksCardSurface,
        border = BorderStroke(1.dp, TasksSecondarySurface)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Checkbox(
                checked = task.isCompleted,
                onCheckedChange = { onToggleComplete() },
                colors = CheckboxDefaults.colors(
                    checkedColor = TasksPrimaryBlue,
                    uncheckedColor = TasksTextSecondary,
                    checkmarkColor = Color.White
                )
            )

            Spacer(modifier = Modifier.width(6.dp))

            Column(
                modifier = Modifier
                    .weight(1f)
                    .clickable { onToggleComplete() },
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = task.title,
                    fontFamily = AlexandriaFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                    textDecoration = if (task.isCompleted) TextDecoration.LineThrough else TextDecoration.None,
                    color = if (task.isCompleted) TasksTextSecondary else TasksTextPrimary
                )

                val secondaryNotesOrDate = buildString {
                    if (task.description.isNotBlank()) {
                        append(task.description.trim())
                    }
                    if (!formattedDate.isNullOrBlank()) {
                        if (isNotEmpty()) append(" • ")
                        append(formattedDate)
                    }
                }

                if (secondaryNotesOrDate.isNotBlank()) {
                    Text(
                        text = secondaryNotesOrDate,
                        fontFamily = AlexandriaFontFamily,
                        fontWeight = FontWeight.Normal,
                        fontSize = 12.sp,
                        lineHeight = 18.sp,
                        textDecoration = if (task.isCompleted) TextDecoration.LineThrough else TextDecoration.None,
                        color = TasksTextSecondary
                    )
                }

                // Meta tags row (Subject, Tag, Priority)
                if (subjectName != null || task.tag.isNotBlank() || priorityLabelAr != null) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(top = 2.dp)
                    ) {
                        if (subjectName != null) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = TasksSecondarySurface
                            ) {
                                Text(
                                    text = "المادة: $subjectName",
                                    fontFamily = AlexandriaFontFamily,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = TasksPrimaryBlue,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                        }

                        if (task.tag.isNotBlank()) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = TasksSecondarySurface
                            ) {
                                Text(
                                    text = task.tag,
                                    fontFamily = AlexandriaFontFamily,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = TasksTextSecondary,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                        }

                        if (priorityLabelAr != null) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = TasksSecondarySurface
                            ) {
                                Text(
                                    text = priorityLabelAr,
                                    fontFamily = AlexandriaFontFamily,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = TasksPrimaryBlue,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.width(6.dp))

            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (onEdit != null) {
                    Surface(
                        onClick = onEdit,
                        shape = RoundedCornerShape(8.dp),
                        color = TasksSecondarySurface,
                        modifier = Modifier.size(34.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.Edit,
                                contentDescription = "تعديل",
                                tint = TasksTextSecondary,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }

                Surface(
                    onClick = onDelete,
                    shape = RoundedCornerShape(8.dp),
                    color = TasksSecondarySurface,
                    modifier = Modifier.size(34.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.DeleteOutline,
                            contentDescription = "حذف",
                            tint = TasksTextSecondary,
                            modifier = Modifier.size(17.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun AddTaskDialog(
    subjects: List<SubjectEntity>,
    onDismiss: () -> Unit,
    onConfirm: (String, String, Long?, String, String) -> Unit
) {
    TaskEditorDialogContent(
        dialogTitle = "إضافة مهمة جديدة",
        initialTitle = "",
        initialDesc = "",
        initialSubjectId = null,
        initialPriority = "MEDIUM",
        initialTag = "واجب",
        subjects = subjects,
        onDismiss = onDismiss,
        onConfirm = onConfirm
    )
}

@Composable
private fun EditTaskDialog(
    task: TaskEntity,
    subjects: List<SubjectEntity>,
    onDismiss: () -> Unit,
    onConfirm: (TaskEntity) -> Unit
) {
    TaskEditorDialogContent(
        dialogTitle = "تعديل المهمة",
        initialTitle = task.title,
        initialDesc = task.description,
        initialSubjectId = task.subjectId,
        initialPriority = task.priority,
        initialTag = task.tag,
        subjects = subjects,
        onDismiss = onDismiss,
        onConfirm = { title, desc, subjectId, priority, tag ->
            onConfirm(
                task.copy(
                    title = title,
                    description = desc,
                    subjectId = subjectId,
                    priority = priority,
                    tag = tag
                )
            )
        }
    )
}

@Composable
private fun TaskEditorDialogContent(
    dialogTitle: String,
    initialTitle: String,
    initialDesc: String,
    initialSubjectId: Long?,
    initialPriority: String,
    initialTag: String,
    subjects: List<SubjectEntity>,
    onDismiss: () -> Unit,
    onConfirm: (String, String, Long?, String, String) -> Unit
) {
    var title by remember(initialTitle) { mutableStateOf(initialTitle) }
    var desc by remember(initialDesc) { mutableStateOf(initialDesc) }
    var selectedSubjectId by remember(initialSubjectId) { mutableStateOf(initialSubjectId) }
    var priority by remember(initialPriority) { mutableStateOf(initialPriority) }
    var tag by remember(initialTag) { mutableStateOf(initialTag) }

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = TasksPrimaryBlue,
        unfocusedBorderColor = TasksSecondarySurface,
        focusedLabelColor = TasksPrimaryBlue,
        unfocusedLabelColor = TasksTextSecondary,
        cursorColor = TasksPrimaryBlue,
        focusedContainerColor = TasksCardSurface,
        unfocusedContainerColor = TasksCardSurface
    )

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        AlertDialog(
            onDismissRequest = onDismiss,
            shape = RoundedCornerShape(16.dp),
            containerColor = TasksCardSurface,
            title = {
                Text(
                    text = dialogTitle,
                    fontFamily = AlexandriaFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 17.sp,
                    color = TasksTextPrimary
                )
            },
            text = {
                Column(
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    OutlinedTextField(
                        value = title,
                        onValueChange = { title = it },
                        textStyle = TextStyle(
                            fontFamily = AlexandriaFontFamily,
                            fontSize = 14.sp,
                            color = TasksTextPrimary
                        ),
                        label = {
                            Text(
                                text = "عنوان المهمة",
                                fontFamily = AlexandriaFontFamily,
                                fontSize = 12.sp
                            )
                        },
                        shape = RoundedCornerShape(12.dp),
                        colors = fieldColors,
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = desc,
                        onValueChange = { desc = it },
                        textStyle = TextStyle(
                            fontFamily = AlexandriaFontFamily,
                            fontSize = 14.sp,
                            color = TasksTextPrimary
                        ),
                        label = {
                            Text(
                                text = "الوصف أو التفاصيل (اختياري)",
                                fontFamily = AlexandriaFontFamily,
                                fontSize = 12.sp
                            )
                        },
                        shape = RoundedCornerShape(12.dp),
                        colors = fieldColors,
                        minLines = 2,
                        maxLines = 4,
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = tag,
                        onValueChange = { tag = it },
                        textStyle = TextStyle(
                            fontFamily = AlexandriaFontFamily,
                            fontSize = 14.sp,
                            color = TasksTextPrimary
                        ),
                        label = {
                            Text(
                                text = "التصنيف (واجب، مراجعة، امتحان)",
                                fontFamily = AlexandriaFontFamily,
                                fontSize = 12.sp
                            )
                        },
                        shape = RoundedCornerShape(12.dp),
                        colors = fieldColors,
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    // Priority Selection Row
                    Column(
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "الأهمية",
                            fontFamily = AlexandriaFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.sp,
                            color = TasksTextSecondary
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            listOf(
                                "LOW" to "عادية",
                                "MEDIUM" to "متوسطة",
                                "HIGH" to "عالية"
                            ).forEach { (code, labelAr) ->
                                val isSelected = priority == code || (code == "HIGH" && priority == "URGENT")
                                Surface(
                                    onClick = { priority = code },
                                    shape = RoundedCornerShape(8.dp),
                                    color = if (isSelected) TasksPrimaryBlue else TasksSecondarySurface,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text(
                                        text = labelAr,
                                        fontFamily = AlexandriaFontFamily,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                        fontSize = 12.sp,
                                        color = if (isSelected) Color.White else TasksTextSecondary,
                                        textAlign = TextAlign.Center,
                                        modifier = Modifier.padding(vertical = 8.dp)
                                    )
                                }
                            }
                        }
                    }

                    // Optional Subject Selection Row if subjects exist
                    if (subjects.isNotEmpty()) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "المادة الدراسية (اختياري)",
                                fontFamily = AlexandriaFontFamily,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 12.sp,
                                color = TasksTextSecondary
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                TaskFilterPill(
                                    label = "عام",
                                    selected = selectedSubjectId == null,
                                    onClick = { selectedSubjectId = null }
                                )
                                subjects.forEach { subject ->
                                    TaskFilterPill(
                                        label = subject.name,
                                        selected = selectedSubjectId == subject.id,
                                        onClick = { selectedSubjectId = subject.id }
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (title.isNotBlank()) {
                            onConfirm(title.trim(), desc.trim(), selectedSubjectId, priority, tag.trim())
                        }
                    },
                    enabled = title.isNotBlank(),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = TasksPrimaryBlue,
                        contentColor = Color.White,
                        disabledContainerColor = TasksSecondarySurface,
                        disabledContentColor = TasksTextSecondary
                    )
                ) {
                    Text(
                        text = "حفظ",
                        fontFamily = AlexandriaFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp
                    )
                }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = onDismiss,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, TasksSecondarySurface),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = TasksSecondarySurface,
                        contentColor = TasksTextSecondary
                    )
                ) {
                    Text(
                        text = "إلغاء",
                        fontFamily = AlexandriaFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp
                    )
                }
            }
        )
    }
}
