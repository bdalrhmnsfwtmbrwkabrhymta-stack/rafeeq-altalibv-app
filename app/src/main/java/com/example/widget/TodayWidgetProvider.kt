package com.example.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.View
import android.widget.RemoteViews
import com.example.R

/**
 * ويدجت «النهارده» — الشكل اللي المستخدم اختاره من الماكيت:
 * حلقة تقدّم + المهمة الحالية + زر «ابدأ التركيز» + صف الأدوات بأيقونات 3D.
 * كل الأرقام والنصوص جاية من بيانات المستخدم الحقيقية، مش نص ثابت.
 */
class TodayWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        appWidgetIds.forEach { widgetId ->
            appWidgetManager.updateAppWidget(widgetId, buildTodayWidget(context))
        }
    }
}

/** حلقة التقدّم بترسم bitmap — RemoteViews مش بيرسم أقواس. */
private fun progressRing(done: Int, total: Int, sizePx: Int): Bitmap {
    val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val stroke = sizePx * 0.11f
    val inset = stroke / 2f + sizePx * 0.02f
    val rect = RectF(inset, inset, sizePx - inset, sizePx - inset)

    val track = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = stroke
        color = 0xFFE4ECF8.toInt()
        strokeCap = Paint.Cap.ROUND
    }
    canvas.drawArc(rect, 0f, 360f, false, track)

    if (total > 0 && done > 0) {
        val sweep = (360f * done.toFloat() / total.toFloat()).coerceIn(0f, 360f)
        val progress = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = stroke
            color = 0xFF2563EB.toInt()
            strokeCap = Paint.Cap.ROUND
        }
        canvas.drawArc(rect, -90f, sweep, false, progress)
    }
    return bitmap
}

internal fun buildTodayWidget(context: Context): RemoteViews {
    val views = RemoteViews(context.packageName, R.layout.widget_today_v2)
    val (done, total) = WidgetData.readProgress(context)
    val (currentTitle, currentDue) = WidgetData.readCurrentTask(context)

    // الحلقة + العدد
    val ring = progressRing(done, total, 240)
    views.setImageViewBitmap(R.id.today_ring, ring)
    views.setTextViewText(R.id.today_count, "$done/$total")

    if (currentTitle.isBlank()) {
        views.setTextViewText(R.id.today_task_title, "مفيش مهمة محددة دلوقتي")
        views.setTextViewText(R.id.today_task_time, "ضيف مهمة من التطبيق")
        views.setViewVisibility(R.id.today_start_button, View.GONE)
    } else {
        views.setTextViewText(R.id.today_task_title, currentTitle)
        val left = if (currentDue <= 0L) -1L else (currentDue - System.currentTimeMillis()) / 60000L
        views.setTextViewText(
            R.id.today_task_time,
            when {
                currentDue <= 0L -> "من غير وقت"
                left <= 0L -> "وقتها جت"
                else -> "فاضل $left دقيقة"
            }
        )
        views.setViewVisibility(R.id.today_start_button, View.VISIBLE)
        views.setOnClickPendingIntent(R.id.today_start_button, openAppIntent(context, "pomodoro"))
    }

    // صف الأدوات: أيقونات 3D حقيقية
    val cells = intArrayOf(R.id.today_tool_1, R.id.today_tool_2, R.id.today_tool_3, R.id.today_tool_4)
    val icons = intArrayOf(R.id.today_tool_1_icon, R.id.today_tool_2_icon, R.id.today_tool_3_icon, R.id.today_tool_4_icon)
    val labels = intArrayOf(R.id.today_tool_1_label, R.id.today_tool_2_label, R.id.today_tool_3_label, R.id.today_tool_4_label)
    val tools = listOf(
        Triple("ركز", R.drawable.ic_widget3d_focus, "pomodoro"),
        Triple("فهيم", R.drawable.ic_widget3d_fahim, "ai"),
        Triple("محاضرة", R.drawable.ic_widget3d_lecture, "lectures_section"),
        Triple("صور واشرح", R.drawable.ic_widget3d_photo, "image_ocr_summary")
    )
    tools.forEachIndexed { index, (label, iconRes, route) ->
        views.setImageViewResource(icons[index], iconRes)
        views.setTextViewText(labels[index], label)
        views.setOnClickPendingIntent(cells[index], openAppIntent(context, route))
    }

    views.setOnClickPendingIntent(R.id.widget_today_root, openAppIntent(context, "tasks"))
    views.setOnClickPendingIntent(R.id.today_ring_block, openAppIntent(context, "tasks"))
    return views
}
