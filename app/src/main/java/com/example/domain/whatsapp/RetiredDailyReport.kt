package com.example.domain.whatsapp

import android.app.NotificationManager
import android.content.Context
import androidx.work.WorkManager

/** Clears a previous install's scheduled Telegram report and any notification it left behind. */
internal object RetiredDailyReport {
    fun cancel(context: Context) {
        runCatching { WorkManager.getInstance(context).cancelUniqueWork("daily_whatsapp_report_worker") }
        runCatching {
            context.getSystemService(NotificationManager::class.java)?.apply {
                cancel(8820)
                deleteNotificationChannel("daily_telegram_reminders_channel")
            }
        }
    }
}
