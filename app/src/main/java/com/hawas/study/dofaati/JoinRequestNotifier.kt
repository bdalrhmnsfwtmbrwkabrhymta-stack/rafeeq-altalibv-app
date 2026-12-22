package com.hawas.study.dofaati

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R

/**
 * إشعار «طلب انضمام جديد» على جهاز المشرف.
 *
 * الفكرة: التطبيق بيراقب طلبات الانضمام على الدفعات اللي المستخدم مشرف عليها
 * طول ما العملية شغالة، وأول ما يوصل طلب جديد بيطلع إشعار حقيقي في شريط
 * الإشعارات بصوت — مش مجرد رقم في الشاشة.
 *
 * الحد المعروف: الإشعار ده من جهاز المشرف نفسه (Firestore snapshot)، يعني
 * بيوصل والتطبيق شغال (مفتوح أو في الخلفية). لو العملية اتقفلت خالص، الإشعار
 * محتاج دفع من السيرفر (FCM) — والجزء ده مربوط بـ push.py على سيرفر اللابتوب.
 */
object JoinRequestNotifier {

    private const val TAG = "JoinRequestNotifier"
    const val CHANNEL_ID = "dofaati_join_requests"
    private const val CHANNEL_NAME = "طلبات الانضمام للدفعات"
    private const val GROUP_KEY = "dofaati_join_requests_group"

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            CHANNEL_NAME,
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "بيوصلك لما طالب يطلب ينضم لدفعة أنت مشرف عليها"
            enableVibration(true)
            setShowBadge(true)
        }
        manager.createNotificationChannel(channel)
    }

    /**
     * @param pendingCount عدد الطلبات المستنية على الدفعة بعد وصول الطلب ده
     */
    fun notifyNewRequest(
        context: Context,
        batchTitle: String,
        studentName: String,
        pendingCount: Int
    ) {
        ensureChannel(context)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            Log.w(TAG, "POST_NOTIFICATIONS غير ممنوح — الإشعار اتلغى")
            return
        }
        val openApp = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra("open_dofaati_join_requests", true)
        }
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        } else {
            PendingIntent.FLAG_UPDATE_CURRENT
        }
        val contentIntent = PendingIntent.getActivity(context, 7100, openApp, flags)
        val title = if (pendingCount > 1) "طلبات انضمام جديدة ($pendingCount)" else "طلب انضمام جديد"
        val body = "$studentName عايز ينضم لدفعة «$batchTitle» — افتح الدفعة للقبول أو الرفض."
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_SOCIAL)
            .setAutoCancel(true)
            .setGroup(GROUP_KEY)
            .setContentIntent(contentIntent)
            .build()
        runCatching {
            NotificationManagerCompat.from(context).notify(batchTitle.hashCode() and 0x0FFFFFFF, notification)
            Log.i(TAG, "join request notification posted: batch=$batchTitle student=$studentName pending=$pendingCount")
        }.onFailure { Log.e(TAG, "تعذر عرض إشعار طلب الانضمام: ${it.message}") }
    }
}
