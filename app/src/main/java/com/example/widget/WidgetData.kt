package com.example.widget

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import com.example.R
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

/** أداة واحدة من أدوات التطبيق بتظهر في الويدجتس. */
data class WidgetTool(
    val id: String,
    val labelAr: String,
    val labelEn: String,
    val iconRes: Int,
    val route: String
)

/** كتالوج الأدوات اللي ممكن تظهر في ويدجت «أدواتي اليومية». */
val WIDGET_TOOLS: List<WidgetTool> = listOf(
    WidgetTool("focus", "ركز", "Focus", R.drawable.ic_widget_timer, "pomodoro"),
    WidgetTool("ai", "اسأل فهيم", "Ask Fahim", R.drawable.ic_widget_spark, "ai"),
    WidgetTool("lecture", "فرع محاضرة", "Record lecture", R.drawable.ic_widget_mic, "lectures_section"),
    WidgetTool("ocr", "صور واشرح", "Photo & explain", R.drawable.ic_widget_camera, "image_ocr_summary"),
    WidgetTool("tasks", "مهامي", "My tasks", R.drawable.ic_widget_check, "tasks"),
    WidgetTool("quran", "المصحف", "Quran", R.drawable.ic_widget_book, "quran"),
    WidgetTool("azkar", "الأذكار", "Azkar", R.drawable.ic_widget_beads, "azkar"),
    WidgetTool("cards", "بطاقات", "Flashcards", R.drawable.ic_widget_cards, "flashcards")
)

/** مهمة واحدة جوه ويدجت «مهام النهارده». */
data class WidgetTask(
    val id: Long,
    val title: String,
    val dueMillis: Long,
    val done: Boolean
)

/**
 * لقطة حقيقية من بيانات التطبيق بيكتبها التطبيق نفسه وبيقراها الويدجت.
 * مفيش أي بيانات افتراضية: لو مفيش مهام، الويدجت بيقول «مفيش مهام النهارده».
 */
object WidgetData {
    private const val PREFS = "mutallim_widget_data"
    private const val KEY_DATE = "snapshot_date"
    private const val KEY_TASKS = "snapshot_tasks"
    private const val KEY_CURRENT_TITLE = "current_task_title"
    private const val KEY_CURRENT_DUE = "current_task_due"
    private const val KEY_DONE = "done_count"
    private const val KEY_TOTAL = "total_count"
    private const val KEY_USAGE = "tool_usage"
    private const val SEP = "\u001F"

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun todayKey(): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Calendar.getInstance().time)

    /** بيتنادى من التطبيق كل مرة المهام تتغير. */
    fun writeSnapshot(
        context: Context,
        tasks: List<WidgetTask>,
        currentTitle: String?,
        currentDueMillis: Long
    ) {
        val today = todayKey()
        val todayTasks = tasks.filter { task ->
            if (task.dueMillis <= 0L) return@filter !task.done
            val cal = Calendar.getInstance().apply { timeInMillis = task.dueMillis }
            val calToday = Calendar.getInstance()
            cal.get(Calendar.YEAR) == calToday.get(Calendar.YEAR) &&
                cal.get(Calendar.DAY_OF_YEAR) == calToday.get(Calendar.DAY_OF_YEAR)
        }
        val encoded = todayTasks.joinToString("\n") { task ->
            listOf(
                task.id.toString(),
                task.title.replace("\n", " ").replace(SEP, " "),
                task.dueMillis.toString(),
                if (task.done) "1" else "0"
            ).joinToString(SEP)
        }
        prefs(context).edit()
            .putString(KEY_DATE, today)
            .putString(KEY_TASKS, encoded)
            .putString(KEY_CURRENT_TITLE, currentTitle ?: "")
            .putLong(KEY_CURRENT_DUE, currentDueMillis)
            .putInt(KEY_DONE, todayTasks.count { it.done })
            .putInt(KEY_TOTAL, todayTasks.size)
            .apply()
        updateAllWidgets(context)
    }

    fun readTasks(context: Context): List<WidgetTask> {
        val p = prefs(context)
        if (p.getString(KEY_DATE, "") != todayKey()) return emptyList()
        val raw = p.getString(KEY_TASKS, "") ?: return emptyList()
        if (raw.isBlank()) return emptyList()
        return raw.split("\n").mapNotNull { line ->
            val parts = line.split(SEP)
            if (parts.size < 4) return@mapNotNull null
            val id = parts[0].toLongOrNull() ?: return@mapNotNull null
            WidgetTask(
                id = id,
                title = parts[1],
                dueMillis = parts[2].toLongOrNull() ?: 0L,
                done = parts[3] == "1"
            )
        }
    }

    fun readProgress(context: Context): Pair<Int, Int> {
        val p = prefs(context)
        if (p.getString(KEY_DATE, "") != todayKey()) return 0 to 0
        return p.getInt(KEY_DONE, 0) to p.getInt(KEY_TOTAL, 0)
    }

    fun readCurrentTask(context: Context): Pair<String, Long> {
        val p = prefs(context)
        if (p.getString(KEY_DATE, "") != todayKey()) return "" to 0L
        return (p.getString(KEY_CURRENT_TITLE, "") ?: "") to p.getLong(KEY_CURRENT_DUE, 0L)
    }

    /** عدّاد استخدام حقيقي للأدوات — بيغذّي ويدجت «أدواتي اليومية». */
    fun recordToolUsage(context: Context, toolId: String) {
        if (WIDGET_TOOLS.none { it.id == toolId }) return
        val p = prefs(context)
        val current = readUsageMap(context).toMutableMap()
        current[toolId] = (current[toolId] ?: 0) + 1
        val encoded = current.entries.joinToString(";") { "${it.key}=${it.value}" }
        p.edit().putString(KEY_USAGE, encoded).apply()
        updateAllWidgets(context)
    }

    private fun readUsageMap(context: Context): Map<String, Int> {
        val raw = prefs(context).getString(KEY_USAGE, "") ?: return emptyMap()
        if (raw.isBlank()) return emptyMap()
        return raw.split(";").mapNotNull { entry ->
            val idx = entry.indexOf('=')
            if (idx <= 0) return@mapNotNull null
            val id = entry.substring(0, idx)
            val count = entry.substring(idx + 1).toIntOrNull() ?: return@mapNotNull null
            id to count
        }.toMap()
    }

    /** الأدوات اللي المستخدم بيستخدمها فعلًا، الأكتر استخدامًا الأول. */
    fun topTools(context: Context, limit: Int = 4): List<WidgetTool> {
        val usage = readUsageMap(context)
        return WIDGET_TOOLS
            .filter { (usage[it.id] ?: 0) > 0 }
            .sortedByDescending { usage[it.id] ?: 0 }
            .take(limit)
    }

    fun routeToToolId(route: String): String? = when (route) {
        "pomodoro" -> "focus"
        "ai", "fahim_whiteboard" -> "ai"
        "lectures_section" -> "lecture"
        "image_ocr_summary" -> "ocr"
        "tasks" -> "tasks"
        "quran", "quran_audio" -> "quran"
        "azkar" -> "azkar"
        "flashcards" -> "cards"
        else -> null
    }

    fun updateAllWidgets(context: Context) {
        val appWidgetManager = AppWidgetManager.getInstance(context.applicationContext)
        listOf(
            ToolsWidgetProvider::class.java,
            DailyToolsWidgetProvider::class.java,
            QuickViewWidgetProvider::class.java,
            TodayWidgetProvider::class.java,
            TodayTasksWidgetProvider::class.java
        ).forEach { providerClass ->
            val component = ComponentName(context.applicationContext, providerClass)
            val ids = appWidgetManager.getAppWidgetIds(component)
            if (ids.isNotEmpty()) {
                val intent = Intent(context.applicationContext, providerClass).apply {
                    action = AppWidgetManager.ACTION_APPWIDGET_UPDATE
                    putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids)
                }
                context.applicationContext.sendBroadcast(intent)
            }
        }
    }
}
