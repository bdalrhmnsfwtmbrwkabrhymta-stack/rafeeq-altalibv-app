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
     * @param requestId معرّف فريد للطلب (مثلاً "$batchId|$requesterUid") عشان كل حدث ياخد معرّف إشعار مختلف
     */
    fun notifyNewRequest(
        context: Context,
        batchTitle: String,
        studentName: String,
        pendingCount: Int,
        requestId: String = "",
        batchId: String = ""
    ) {
        ensureChannel(context)
        if (!hasNotificationPermission(context)) {
            Log.w(TAG, "POST_NOTIFICATIONS غير ممنوح — الإشعار اتلغى")
            return
        }
        val eventKey = requestId.ifBlank { "${batchId.ifBlank { batchTitle }}|$studentName|PENDING" }
        val notifId = eventKey.hashCode() and 0x0FFFFFFF

        val openApp = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra("NAVIGATE_TO", "dofaati")
            putExtra("open_dofaati_join_requests", true)
            if (batchId.isNotBlank()) putExtra("PUSH_BATCH_ID", batchId)
        }
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        } else {
            PendingIntent.FLAG_UPDATE_CURRENT
        }
        val contentIntent = PendingIntent.getActivity(context, notifId, openApp, flags)
        val title = if (pendingCount > 1) "طلبات انضمام جديدة ($pendingCount)" else "طلب انضمام جديد"
        val cleanName = studentName.trim()
        val body = if (cleanName.isNotBlank() && cleanName != "طالب") {
            "حد عايز ينضم لدفعة «$batchTitle» ($cleanName) — افتح الدفعة للقبول أو الرفض."
        } else {
            "حد عايز ينضم لدفعة «$batchTitle» — افتح الدفعة للقبول أو الرفض."
        }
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
            NotificationManagerCompat.from(context).notify(notifId, notification)
            Log.i(TAG, "join request notification posted: key=$eventKey batch=$batchTitle student=$studentName pending=$pendingCount")
        }.onFailure { Log.e(TAG, "تعذر عرض إشعار طلب الانضمام: ${it.message}") }
    }

    /**
     * إشعار محلي للطالب عند تغيّر حالة طلبه إلى APPROVED أو REJECTED.
     * يستخدم معرّف فريد مبني على batchId + status.
     */
    fun notifyRequestDecision(
        context: Context,
        batchId: String,
        batchTitle: String,
        status: String
    ) {
        val normalized = status.trim().uppercase()
        if (normalized != "APPROVED" && normalized != "REJECTED") return
        ensureChannel(context)
        if (!hasNotificationPermission(context)) {
            Log.w(TAG, "POST_NOTIFICATIONS غير ممنوح — إشعار قرار الطلب اتلغى")
            return
        }
        val eventKey = "$batchId|$normalized"
        val notifId = eventKey.hashCode() and 0x0FFFFFFF

        val openApp = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra("NAVIGATE_TO", "dofaati")
            if (batchId.isNotBlank()) putExtra("PUSH_BATCH_ID", batchId)
        }
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        } else {
            PendingIntent.FLAG_UPDATE_CURRENT
        }
        val contentIntent = PendingIntent.getActivity(context, notifId, openApp, flags)

        val cleanTitle = batchTitle.trim().ifBlank { "الدفعة" }
        val (title, body) = if (normalized == "APPROVED") {
            "تم قبول طلب الانضمام" to "تمت الموافقة على طلبك للانضمام إلى دفعة «$cleanTitle» — افتح الدفعة الآن."
        } else {
            "تم رفض طلب الانضمام" to "المشرف رفض طلب انضمامك إلى دفعة «$cleanTitle»."
        }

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
            NotificationManagerCompat.from(context).notify(notifId, notification)
            Log.i(TAG, "request decision notification posted: key=$eventKey title=$cleanTitle")
        }.onFailure { Log.e(TAG, "تعذر عرض إشعار قرار الطلب: ${it.message}") }
    }

    private fun hasNotificationPermission(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
        return ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
    }
}
