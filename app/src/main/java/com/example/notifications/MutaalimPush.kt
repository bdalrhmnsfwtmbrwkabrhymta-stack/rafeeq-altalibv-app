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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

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
        postTokenToServer(context, token)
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

    const val EXTRA_PUSH_BATCH_ID = "PUSH_BATCH_ID"
    const val EXTRA_PUSH_MESSAGE_ID = "PUSH_MESSAGE_ID"

    fun show(context: Context, title: String?, body: String?, data: Map<String, String>) {
        val currentUid = runCatching { FirebaseAuth.getInstance().currentUser?.uid }.getOrNull()
        val senderUid = data["senderUid"].orEmpty().ifBlank { data["sender"].orEmpty() }
        if (!currentUid.isNullOrBlank() && senderUid.isNotBlank() && senderUid == currentUid) {
            return
        }

        ensureChannel(context)
        val route = data["route"].orEmpty()
        val batchId = data["batchId"].orEmpty().ifBlank { data["cohortId"].orEmpty() }
        val messageId = data["messageId"].orEmpty()
        val group = data["group"].orEmpty().ifBlank {
            if (batchId.isNotBlank()) "dofaati_batch_$batchId" else ""
        }
        val senderName = data["senderName"].orEmpty()
        val kind = data["kind"].orEmpty()

        // كتم الدفعة: الرسالة بتوصل في التطبيق، الإشعار بس هو اللي بيتوقف.
        if (batchId.isNotBlank() && BatchMute.isMuted(context, batchId)) {
            return
        }

        // الرقم على أيقونة «دفعات» يتحرك فورًا مع الإشعار بدل ما يستنى النداء الدوري.
        if (batchId.isNotBlank() && messageId.isNotBlank()) {
            val current = com.hawas.study.dofaati.data.DofaatiUnread.byBatch.value[batchId] ?: 0
            com.hawas.study.dofaati.data.DofaatiUnread.setOne(batchId, current + 1)
        }

        val targetRoute = route.ifBlank {
            if (messageId.isNotBlank() || batchId.isNotBlank()) "dofaati" else ""
        }

        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            if (targetRoute.isNotBlank()) putExtra("NAVIGATE_TO", targetRoute)
            if (batchId.isNotBlank()) putExtra(EXTRA_PUSH_BATCH_ID, batchId)
            if (messageId.isNotBlank()) putExtra(EXTRA_PUSH_MESSAGE_ID, messageId)
        }

        val notifKey = messageId.ifBlank { batchId.ifBlank { targetRoute.ifBlank { "mutaalim" } } }
        val pending = PendingIntent.getActivity(
            context,
            notifKey.hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val resolvedTitle = title?.takeIf { it.isNotBlank() }
            ?: senderName.takeIf { it.isNotBlank() }
            ?: "متعلم"
        val fallbackKindText = when (kind.uppercase()) {
            "AUDIO", "VOICE" -> "رسالة صوتية"
            "IMAGE", "PHOTO" -> "صورة"
            "FILE", "DOCUMENT" -> "ملف"
            else -> ""
        }
        val resolvedBody = body?.takeIf { it.isNotBlank() }
            ?: if (senderName.isNotBlank() && fallbackKindText.isNotBlank()) {
                "$senderName: $fallbackKindText"
            } else {
                fallbackKindText
            }

        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(com.example.R.mipmap.ic_launcher)
            .setContentTitle(resolvedTitle)
            .setContentText(resolvedBody)
            .setStyle(NotificationCompat.BigTextStyle().bigText(resolvedBody))
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(pending)
        if (group.isNotBlank()) {
            builder.setGroup(group)
        }
        runCatching {
            NotificationManagerCompat.from(context).notify(notifKey.hashCode(), builder.build())
        }
    }
}

    /** عميل السيرفر بتوكن Bearer — مستخدم في تسجيل التوكن وسحبه. */
    private suspend fun serverClient(context: Context): com.example.domain.server.ServerStorageClient? {
        val app = context.applicationContext
        val settings = com.example.data.preferences.UserPreferencesRepository(app).userSettingsFlow.first()
        val baseUrl = settings.serverBaseUrl.takeIf { it.isNotBlank() }
            ?: com.example.BuildConfig.SERVER_BASE_URL
        if (baseUrl.isBlank()) return null
        val tokenProvider: suspend () -> String? = {
            runCatching {
                FirebaseAuth.getInstance().currentUser?.getIdToken(false)?.await()?.token
            }.getOrNull()
        }
        return com.example.domain.server.ServerStorageClient(baseUrl, settings.serverToken, tokenProvider)
    }

    /** تسجيل التوكن على سيرفر اللابتوب كمان — من غيره مفيش دفع والتطبيق مقفول. */
    private fun postTokenToServer(context: Context, token: String) {
        val app = context.applicationContext
        CoroutineScope(Dispatchers.IO).launch {
            val client = runCatching { serverClient(app) }.getOrNull() ?: return@launch
            runCatching {
                client.postJson(
                    "/notify/token",
                    org.json.JSONObject().put("token", token).put("platform", "android"),
                    bearerOnly = true
                )
            }
        }
    }

    /** عند الخروج من الحساب: نسحب التوكن من السيرفر عشان مفيش إشعارات بعد كده. */
    fun unregisterCurrentDevice(context: Context) {
        val app = context.applicationContext
        runCatching {
            FirebaseMessaging.getInstance().token.addOnCompleteListener { task ->
                val token = if (task.isSuccessful) task.result else null
                if (token.isNullOrBlank()) return@addOnCompleteListener
                CoroutineScope(Dispatchers.IO).launch {
                    val client = runCatching { serverClient(app) }.getOrNull() ?: return@launch
                    runCatching {
                        client.deleteJson(
                            "/notify/token",
                            org.json.JSONObject().put("token", token),
                            bearerOnly = true
                        )
                    }
                }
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
        val callKind = data["type"] ?: data["kind"]
        // القعدة الجماعية: حمولة مستقلة (`groupCall:"1"`) ومسارات سيرفر مختلفة
        // تمامًا عن ١:١ — لازم تتفرّق قبل معالجة call_ring العادية.
        if (callKind == "call_ring" && data["groupCall"] == "1") {
            val callId = data["callId"].orEmpty()
            if (callId.isNotBlank()) {
                com.example.domain.call.GroupCallBus.incoming(
                    com.example.domain.call.GroupCallBus.Ring(
                        callId = callId,
                        batchId = data["batchId"].orEmpty(),
                        room = data["room"].orEmpty(),
                        fromUid = data["fromUid"].orEmpty(),
                        fromName = data["fromName"].orEmpty(),
                        members = data["members"]?.toIntOrNull() ?: 0
                    )
                )
                val who = data["fromName"].orEmpty().ifBlank { "عضو في الدفعة" }
                MutaalimPush.show(
                    this,
                    "مكالمة جماعية من $who",
                    "مكالمة صوتية جماعية — افتح التطبيق للانضمام",
                    data
                )
            }
            return
        }
        if (callKind == "call_cancel" && data["groupCall"] == "1") {
            com.example.domain.call.GroupCallBus.clear(data["callId"])
            return
        }
        if (callKind == "call_ring") {
            // the server told us who is calling: ring now, do not wait for the poll
            IncomingCallService.ringFromPush(
                context = this,
                callId = data["callId"].orEmpty(),
                batchId = data["batchId"].orEmpty(),
                callerName = data["fromName"].orEmpty()
            )
            return
        }
        if (callKind == "call_cancel") {
            // caller hung up before anyone answered: silence, post nothing
            IncomingCallService.cancelRinging(this)
            return
        }
        MutaalimPush.show(
            this,
            message.notification?.title ?: data["title"],
            message.notification?.body ?: data["body"],
            data
        )
    }
}
