package com.example.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.RemoteViews
import com.example.MainActivity
import com.example.R
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import com.example.data.prayer.arabicDigits

/** نية فتح التطبيق على شاشة معيّنة من الويدجت. */
internal fun openAppIntent(context: Context, route: String): PendingIntent {
    val intent = Intent(context, MainActivity::class.java).apply {
        putExtra("NAVIGATE_TO", route)
        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
    }
    return PendingIntent.getActivity(
        context,
        route.hashCode(),
        intent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )
}

/**
 * التطبيق عربي أولًا، والويدجت بيتبع لغة التطبيق نفسها (العربي) مهما كانت لغة الجهاز،
 * عشان مايطلعش نص إنجليزي جوه تطبيق عربي على جهاز لغته إنجليزي.
 */
private fun isEnglish(context: Context): Boolean = false

private fun clockLabel(millis: Long): String {
    if (millis <= 0L) return ""
    return arabicDigits(SimpleDateFormat("h:mm a", Locale("ar", "EG")).format(Date(millis)))
}

private fun minutesLeft(millis: Long): Long {
    if (millis <= 0L) return -1
    val diff = millis - System.currentTimeMillis()
    return if (diff <= 0) 0 else diff / 60000L
}

/** ويدجت «أدواتي اليومية» الأساسي: صف الأدوات الأربعة. */
class ToolsWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        appWidgetIds.forEach { widgetId ->
            appWidgetManager.updateAppWidget(widgetId, buildToolsViews(context))
        }
    }
}

internal fun buildToolsViews(context: Context): RemoteViews {
    val views = RemoteViews(context.packageName, R.layout.widget_tools)
    val iconIds = intArrayOf(
        R.id.tool_1_icon, R.id.tool_2_icon, R.id.tool_3_icon, R.id.tool_4_icon
    )
    val labelIds = intArrayOf(
        R.id.tool_1_label, R.id.tool_2_label, R.id.tool_3_label, R.id.tool_4_label
    )
    val cellIds = intArrayOf(R.id.tool_1, R.id.tool_2, R.id.tool_3, R.id.tool_4)
    val english = isEnglish(context)
    WIDGET_TOOLS.take(4).forEachIndexed { index, tool ->
        views.setImageViewResource(iconIds[index], tool.iconRes)
        views.setTextViewText(labelIds[index], if (english) tool.labelEn else tool.labelAr)
        views.setOnClickPendingIntent(cellIds[index], openAppIntent(context, tool.route))
    }
    views.setOnClickPendingIntent(R.id.widget_tools_root, openAppIntent(context, "tools"))
    return views
}

/** ويدجت «أدواتي اليومية» بمعنى «أكتر ٤ أدوات بتستخدمها». */
class DailyToolsWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        appWidgetIds.forEach { widgetId ->
            appWidgetManager.updateAppWidget(widgetId, buildDailyToolsViews(context))
        }
    }
}

internal fun buildDailyToolsViews(context: Context): RemoteViews {
    val views = RemoteViews(context.packageName, R.layout.widget_daily_tools)
    val tools = WidgetData.topTools(context, 4)
    val english = isEnglish(context)
    val iconIds = intArrayOf(
        R.id.daily_1_icon, R.id.daily_2_icon, R.id.daily_3_icon, R.id.daily_4_icon
    )
    val labelIds = intArrayOf(
        R.id.daily_1_label, R.id.daily_2_label, R.id.daily_3_label, R.id.daily_4_label
    )
    val cellIds = intArrayOf(R.id.daily_1, R.id.daily_2, R.id.daily_3, R.id.daily_4)

    if (tools.isEmpty()) {
        // مفيش استخدام حقيقي لسه — بنقول الحقيقة بدل ما نعرض أدوات وهمية.
        views.setViewVisibility(R.id.daily_tools_row, View.GONE)
        views.setViewVisibility(R.id.daily_empty, View.VISIBLE)
        views.setTextViewText(
            R.id.daily_empty,
            if (english) {
                "No tools used yet — open the app and your most-used tools will show up here."
            } else {
                "لسه مفيش أدوات مستخدمة — افتح التطبيق واستخدم أدواتك وهتظهر هنا."
            }
        )
        views.setOnClickPendingIntent(R.id.daily_empty, openAppIntent(context, "tools"))
    } else {
        views.setViewVisibility(R.id.daily_tools_row, View.VISIBLE)
        views.setViewVisibility(R.id.daily_empty, View.GONE)
        iconIds.forEachIndexed { index, id ->
            val tool = tools.getOrNull(index)
            if (tool == null) {
                views.setViewVisibility(cellIds[index], View.INVISIBLE)
            } else {
                views.setViewVisibility(cellIds[index], View.VISIBLE)
                views.setImageViewResource(id, tool.iconRes)
                views.setTextViewText(labelIds[index], if (english) tool.labelEn else tool.labelAr)
                views.setOnClickPendingIntent(cellIds[index], openAppIntent(context, tool.route))
            }
        }
    }
    views.setOnClickPendingIntent(R.id.widget_daily_root, openAppIntent(context, "tools"))
    return views
}

/** ويدجت «عرض سريع»: تقدّم النهارده + المهمة الحالية. */
class QuickViewWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        appWidgetIds.forEach { widgetId ->
            appWidgetManager.updateAppWidget(widgetId, buildQuickView(context))
        }
    }
}

internal fun buildQuickView(context: Context): RemoteViews {
    val views = RemoteViews(context.packageName, R.layout.widget_quick_view)
    val english = isEnglish(context)
    val (done, total) = WidgetData.readProgress(context)
    val (currentTitle, currentDue) = WidgetData.readCurrentTask(context)

    views.setTextViewText(R.id.qv_progress_text, "$done/$total")
    if (total > 0) {
        views.setProgressBar(R.id.qv_progress_bar, total, done, false)
        views.setTextViewText(
            R.id.qv_progress_hint,
            if (english) "$done of $total done today" else "$done من $total خلصوا النهارده"
        )
    } else {
        views.setProgressBar(R.id.qv_progress_bar, 1, 0, false)
        views.setTextViewText(
            R.id.qv_progress_hint,
            if (english) "No tasks today" else "مفيش مهام النهارده"
        )
    }

    if (currentTitle.isBlank()) {
        views.setViewVisibility(R.id.qv_current_block, View.GONE)
        views.setViewVisibility(R.id.qv_current_empty, View.VISIBLE)
        views.setTextViewText(
            R.id.qv_current_empty,
            if (english) "Nothing scheduled now — add a task." else "مفيش حاجة محددة دلوقتي — ضيف مهمة."
        )
        views.setOnClickPendingIntent(R.id.qv_current_empty, openAppIntent(context, "tasks"))
    } else {
        views.setViewVisibility(R.id.qv_current_block, View.VISIBLE)
        views.setViewVisibility(R.id.qv_current_empty, View.GONE)
        views.setTextViewText(R.id.qv_current_title, currentTitle)
        val left = minutesLeft(currentDue)
        views.setTextViewText(
            R.id.qv_current_time,
            when {
                currentDue <= 0L -> if (english) "No time set" else "من غير وقت"
                left <= 0L -> if (english) "Due now" else "وقتها جت"
                english -> "$left min left"
                else -> "$left دقيقة باقية"
            }
        )
        views.setOnClickPendingIntent(R.id.qv_current_block, openAppIntent(context, "tasks"))
    }
    views.setOnClickPendingIntent(R.id.widget_quick_root, openAppIntent(context, "tasks"))
    return views
}

/** ويدجت «مهام النهارده»: مهام النهارده الحقيقية مع علامة إتمام. */
class TodayTasksWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        appWidgetIds.forEach { widgetId ->
            appWidgetManager.updateAppWidget(widgetId, buildTodayTasks(context))
        }
    }
}

internal fun buildTodayTasks(context: Context): RemoteViews {
    val views = RemoteViews(context.packageName, R.layout.widget_today_tasks)
    val english = isEnglish(context)
    val tasks = WidgetData.readTasks(context)
    val done = tasks.count { it.done }
    views.setTextViewText(
        R.id.tt_header_count,
        if (tasks.isEmpty()) "" else if (english) "$done of ${tasks.size}" else "$done من ${tasks.size}"
    )
    val rowIds = intArrayOf(R.id.task_row_1, R.id.task_row_2, R.id.task_row_3, R.id.task_row_4, R.id.task_row_5)
    val checkIds = intArrayOf(R.id.task_check_1, R.id.task_check_2, R.id.task_check_3, R.id.task_check_4, R.id.task_check_5)
    val titleIds = intArrayOf(R.id.task_title_1, R.id.task_title_2, R.id.task_title_3, R.id.task_title_4, R.id.task_title_5)
    val timeIds = intArrayOf(R.id.task_time_1, R.id.task_time_2, R.id.task_time_3, R.id.task_time_4, R.id.task_time_5)

    rowIds.forEachIndexed { index, rowId ->
        val task = tasks.getOrNull(index)
        if (task == null) {
            views.setViewVisibility(rowId, View.GONE)
        } else {
            views.setViewVisibility(rowId, View.VISIBLE)
            views.setTextViewText(titleIds[index], task.title)
            views.setTextViewText(timeIds[index], clockLabel(task.dueMillis))
            views.setImageViewResource(
                checkIds[index],
                if (task.done) R.drawable.ic_widget_check_on else R.drawable.ic_widget_check_off
            )
            val toggle = Intent(context, TaskToggleReceiver::class.java).apply {
                action = TaskToggleReceiver.ACTION_TOGGLE
                putExtra(TaskToggleReceiver.EXTRA_TASK_ID, task.id)
                putExtra(TaskToggleReceiver.EXTRA_DONE, !task.done)
            }
            val pending = PendingIntent.getBroadcast(
                context,
                (task.id * 31 + index).toInt(),
                toggle,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(rowId, pending)
            views.setOnClickPendingIntent(checkIds[index], pending)
        }
    }
    views.setViewVisibility(R.id.tt_empty, if (tasks.isEmpty()) View.VISIBLE else View.GONE)
    views.setTextViewText(
        R.id.tt_empty,
        if (english) "No tasks today — add one" else "مفيش مهام النهارده — ضيف مهمة"
    )
    views.setOnClickPendingIntent(R.id.tt_add_task, openAppIntent(context, "tasks"))
    views.setOnClickPendingIntent(R.id.tt_empty, openAppIntent(context, "tasks"))
    views.setOnClickPendingIntent(R.id.widget_tasks_root, openAppIntent(context, "tasks"))
    return views
}

/** ضغطة علامة الإتمام جوه الويدجت بتتكتب في قاعدة بيانات التطبيق فعلًا. */
class TaskToggleReceiver : android.content.BroadcastReceiver() {
    companion object {
        const val ACTION_TOGGLE = "com.example.widget.ACTION_TOGGLE_TASK"
        const val EXTRA_TASK_ID = "extra_task_id"
        const val EXTRA_DONE = "extra_done"
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_TOGGLE) return
        val taskId = intent.getLongExtra(EXTRA_TASK_ID, -1L)
        val done = intent.getBooleanExtra(EXTRA_DONE, false)
        if (taskId <= 0L) return
        val appContext = context.applicationContext
        val pendingResult = goAsync()
        val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO)
        scope.launch {
            try {
                val db = com.example.data.database.AppDatabase.getInstance(appContext)
                db.taskDao().setTaskCompleted(taskId, done)
                val tasks = db.taskDao().getAllActiveTasksList().map { task ->
                    WidgetTask(
                        id = task.id,
                        title = task.title,
                        dueMillis = task.dueDateMillis,
                        done = task.isCompleted
                    )
                }
                val now = Calendar.getInstance().timeInMillis
                val current = tasks
                    .filter { !it.done && it.dueMillis > 0L }
                    .minByOrNull { Math.abs(it.dueMillis - now) }
                WidgetData.writeSnapshot(
                    appContext,
                    tasks,
                    current?.title,
                    current?.dueMillis ?: 0L
                )
            } catch (t: Throwable) {
                android.util.Log.w("TaskToggleReceiver", "toggle failed: ${t.message}")
            } finally {
                pendingResult.finish()
            }
        }
    }
}
