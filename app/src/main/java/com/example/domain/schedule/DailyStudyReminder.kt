package com.example.domain.schedule

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.MainActivity
import java.util.Calendar
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.first

/**
 * تذكير مذاكرة يومي — محلي بالكامل، مفيش أي سيرفر.
 *
 * المستخدم بيختار وقت، وWorkManager بيصحّي إشعار كل يوم في الوقت ده،
 * وبيحاول يقول له حصص النهاردة من جدول المذاكرة لو موجود.
 */
object DailyStudyReminder {
    private const val PREFS = "daily_study_reminder"
    private const val KEY_ENABLED = "enabled"
    private const val KEY_HOUR = "hour"
    private const val KEY_MINUTE = "minute"
    private const val WORK_NAME = "daily_study_reminder_work"
    const val CHANNEL_ID = "study_reminder"

    fun isEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_ENABLED, false)

    fun hour(context: Context): Int = prefs(context).getInt(KEY_HOUR, 17)

    fun minute(context: Context): Int = prefs(context).getInt(KEY_MINUTE, 0)

    fun setEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_ENABLED, enabled).apply()
        if (enabled) schedule(context) else cancel(context)
    }

    fun setTime(context: Context, hour: Int, minute: Int) {
        prefs(context).edit()
            .putInt(KEY_HOUR, hour.coerceIn(0, 23))
            .putInt(KEY_MINUTE, minute.coerceIn(0, 59))
            .apply()
        if (isEnabled(context)) schedule(context)
    }

    fun schedule(context: Context) {
        val now = Calendar.getInstance()
        val target = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, hour(context))
            set(Calendar.MINUTE, minute(context))
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        if (target.timeInMillis <= now.timeInMillis) {
            target.add(Calendar.DAY_OF_YEAR, 1)
        }
        val delay = target.timeInMillis - now.timeInMillis
        val request = PeriodicWorkRequestBuilder<DailyStudyReminderWorker>(24, TimeUnit.HOURS)
            .setInitialDelay(delay, TimeUnit.MILLISECONDS)
            .setConstraints(Constraints.NONE)
            .build()
        runCatching {
            WorkManager.getInstance(context.applicationContext)
                .enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.UPDATE, request)
        }
    }

    fun cancel(context: Context) {
        runCatching {
            WorkManager.getInstance(context.applicationContext).cancelUniqueWork(WORK_NAME)
        }
    }

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    internal fun notifyNow(context: Context, body: String) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            ?: return
        if (Build.VERSION.SDK_INT >= 26) {
            manager.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    "تذكير المذاكرة",
                    NotificationManager.IMPORTANCE_DEFAULT
                ).apply { description = "تذكير يومي بمواعيد المذاكرة" }
            )
        }
        val open = PendingIntent.getActivity(
            context,
            9101,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra("open_route", "schedule")
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(com.example.R.drawable.ic_launcher_foreground)
            .setContentTitle("وقت المذاكرة 📚")
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setAutoCancel(true)
            .setContentIntent(open)
            .build()
        runCatching { manager.notify(9101, notification) }
    }
}

/** بيبني نص التذكير من جدول النهاردة، ولو مفيش حصص بيبقى تذكير عام. */
class DailyStudyReminderWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        if (!DailyStudyReminder.isEnabled(applicationContext)) return Result.success()
        val body = runCatching { todaySummary(applicationContext) }
            .getOrDefault("خد ٢٥ دقيقة مذاكرة مركزة دلوقتي — المهمة الصغيرة النهاردة أحسن من خطة كبيرة بكرة.")
        DailyStudyReminder.notifyNow(applicationContext, body)
        android.util.Log.i("StudyReminder", "daily reminder fired: $body")
        return Result.success()
    }

    private suspend fun todaySummary(context: Context): String {
        // 1 = السبت … 7 = الجمعة (نفس ترتيب التطبيق)
        val appDay = when (Calendar.getInstance().get(Calendar.DAY_OF_WEEK)) {
            Calendar.SATURDAY -> 1
            Calendar.SUNDAY -> 2
            Calendar.MONDAY -> 3
            Calendar.TUESDAY -> 4
            Calendar.WEDNESDAY -> 5
            Calendar.THURSDAY -> 6
            else -> 7
        }
        val db = com.example.data.database.AppDatabase.getInstance(context)
        val sessions = db.scheduleDao().getSessionsForDay(1, appDay)
        val first = sessions.first()
        if (first.isEmpty()) {
            return "مفيش حصص في جدولك النهاردة — حدّد هدف صغير وابدأ."
        }
        val subjects = runCatching { db.subjectDao().getAllSubjectsList() }.getOrNull().orEmpty()
        val names = subjects.associate { it.id to it.name }
        val parts = first.take(3).mapNotNull { s ->
            val name = names[s.subjectId] ?: return@mapNotNull null
            "$name ${s.startTimeString}"
        }
        return if (parts.isEmpty()) {
            "عندك ${first.size} حصة في جدول النهاردة."
        } else {
            "النهاردة: " + parts.joinToString(" · ") +
                if (first.size > parts.size) " (+${first.size - parts.size})" else ""
        }
    }
}
