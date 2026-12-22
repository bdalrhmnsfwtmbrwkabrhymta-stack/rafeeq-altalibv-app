package com.example.notifications

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.example.MainActivity
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage

/**
 * تنبيهات فورية (FCM): تسجيل توكن الجهاز في Firestore + عرض الإشعار.
 * التوكن بيتخزن في push_tokens/{token} ومربوط بـuid صاحبه، وده اللي
 * سيرفر اللابتوب بيقراه عشان يبعت الطلب للجهاز الصح.
 */
object MutaalimPush {
    const val CHANNEL_ID = "mutaalim_push_v1"
    private const val CHANNEL_NAME = "تنبيهات متعلم"
    private const val COLLECTION = "push_tokens"

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        val channel = NotificationChannel(CHANNEL_ID, CHANNEL_NAME, NotificationManager.IMPORTANCE_HIGH)
        channel.description = "طلبات الانضمام والرسائل الجديدة"
        manager.createNotificationChannel(channel)
    }

    fun saveToken(context: Context, token: String, uid: String) {
        runCatching {
            com.example.domain.firebase.resolveFirestoreDatabase(context).collection(COLLECTION).document(token)
                .set(
                    mapOf(
                        "token" to token,
                        "uid" to uid,
                        "platform" to "android",
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
        }
    }

    /** بيتنادى بعد الدخول: بياخد توكن الجهاز ويسجّله للمستخدم الحالي. */
    fun registerCurrentDevice(context: Context) {
        val uid = FirebaseAuth.getInstance().currentUser?.uid ?: return
        ensureChannel(context)
        runCatching {
            FirebaseMessaging.getInstance().token.addOnCompleteListener { task ->
                val token = if (task.isSuccessful) task.result else null
                if (!token.isNullOrBlank()) saveToken(context, token, uid)
            }
        }
    }

    fun show(context: Context, title: String?, body: String?, data: Map<String, String>) {
        ensureChannel(context)
        val route = data["route"].orEmpty()
        val batchId = data["batchId"].orEmpty()
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            if (route.isNotBlank()) putExtra("NAVIGATE_TO", route)
            if (batchId.isNotBlank()) putExtra("PUSH_BATCH_ID", batchId)
        }
        val key = (batchId.ifBlank { route.ifBlank { "mutaalim" } })
        val pending = PendingIntent.getActivity(
            context,
            key.hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(com.example.R.mipmap.ic_launcher)
            .setContentTitle(title?.takeIf { it.isNotBlank() } ?: "متعلم")
            .setContentText(body.orEmpty())
            .setStyle(NotificationCompat.BigTextStyle().bigText(body.orEmpty()))
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(pending)
            .build()
        runCatching {
            NotificationManagerCompat.from(context).notify(key.hashCode(), notification)
        }
    }
}

/** مستقبل رسائل Firebase: توكن جديد أو إشعار واصل والتطبيق مقفول. */
class MutaalimMessagingService : FirebaseMessagingService() {
    override fun onNewToken(token: String) {
        val uid = FirebaseAuth.getInstance().currentUser?.uid ?: return
        MutaalimPush.saveToken(this, token, uid)
    }

    override fun onMessageReceived(message: RemoteMessage) {
        val data = message.data
        MutaalimPush.show(
            this,
            message.notification?.title ?: data["title"],
            message.notification?.body ?: data["body"],
            data
        )
    }
}
