package com.example.notifications

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.example.MainActivity
import com.example.domain.call.CallSignalingClient
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

/**
 * Keeps the /call/incoming long poll running while the app is not in the foreground,
 * so a call rings with the app closed. Same poll CallViewModel uses; this only adds
 * the full-screen ringing notification and the accept/reject actions.
 */
class IncomingCallService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var loop: Job? = null
    private var baseUrl: String = ""
    private var token: String = ""
    private var ringingCallId: String? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        intent?.getStringExtra(EXTRA_BASE_URL)?.takeIf { it.isNotBlank() }?.let { baseUrl = it }
        intent?.getStringExtra(EXTRA_TOKEN)?.let { token = it }
        ensureChannels()
        ServiceCompat.startForeground(
            this,
            SERVICE_NOTIFICATION_ID,
            serviceNotification(),
            if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0
        )
        if (loop == null) loop = scope.launch { pollLoop() }
        return START_STICKY
    }

    override fun onDestroy() {
        cancelIncoming()
        scope.cancel()
        super.onDestroy()
    }

    private suspend fun pollLoop() {
        while (scope.isActive) {
            val uid = FirebaseAuth.getInstance().currentUser?.uid
            if (uid.isNullOrBlank() || baseUrl.isBlank()) {
                delay(3_000L)
                continue
            }
            val client = client()
            val incoming = runCatching {
                client.pollIncoming(calleeUid = uid, waitSec = 20).getOrNull()
            }.getOrNull()
            if (incoming != null &&
                incoming.callId.isNotBlank() &&
                incoming.callerUid != uid &&
                incoming.status == "ringing"
            ) {
                if (ringingCallId != incoming.callId) {
                    ringingCallId = incoming.callId
                    showIncomingCall(incoming.callId, incoming.callerUid)
                }
            } else if (ringingCallId != null) {
                ringingCallId = null
                cancelIncoming()
            }
            delay(500L)
        }
    }

    private fun client(): CallSignalingClient = CallSignalingClient(
        baseUrl = baseUrl,
        token = token,
        bearerProvider = {
            runCatching {
                FirebaseAuth.getInstance().currentUser?.getIdToken(false)?.await()?.token
            }.getOrNull()
        }
    )

    private fun ensureChannels() {
        if (Build.VERSION.SDK_INT < 26) return
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val service = NotificationChannel(CHANNEL_SERVICE, "استقبال المكالمات", NotificationManager.IMPORTANCE_MIN).apply {
            setShowBadge(false)
            description = "يبقي التطبيق مستمعاً للمكالمات الواردة"
        }
        val calls = NotificationChannel(CHANNEL_CALLS, "المكالمات الواردة", NotificationManager.IMPORTANCE_HIGH).apply {
            setShowBadge(true)
            lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
            setSound(
                RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE),
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
            enableVibration(true)
            vibrationPattern = longArrayOf(0L, 800L, 600L, 800L)
        }
        nm.createNotificationChannel(service)
        nm.createNotificationChannel(calls)
    }

    private fun serviceNotification() = NotificationCompat.Builder(this, CHANNEL_SERVICE)
        .setSmallIcon(android.R.drawable.stat_sys_phone_call)
        .setContentTitle("استقبال المكالمات")
        .setContentText("جاهز لاستقبال مكالمات الدفعة")
        .setPriority(NotificationCompat.PRIORITY_MIN)
        .setOngoing(true)
        .setSilent(true)
        .build()

    private fun showIncomingCall(callId: String, callerUid: String) {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val open = callIntent(callId, callerUid)
        val openPi = PendingIntent.getActivity(this, 7100, open, piFlags())
        val decline = Intent(this, IncomingCallActionReceiver::class.java).apply {
            action = ACTION_REJECT
            putExtra(EXTRA_CALL_ID, callId)
            putExtra(EXTRA_BASE_URL, baseUrl)
            putExtra(EXTRA_TOKEN, token)
        }
        val declinePi = PendingIntent.getBroadcast(this, 7101, decline, piFlags())

        val builder = NotificationCompat.Builder(this, CHANNEL_CALLS)
            .setSmallIcon(android.R.drawable.stat_sys_phone_call)
            .setContentTitle("مكالمة واردة")
            .setContentText("من أحد أعضاء الدفعة")
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setOngoing(true)
            .setAutoCancel(false)
            .setContentIntent(openPi)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .addAction(0, "رفض", declinePi)
            .addAction(0, "رد", openPi)

        val fullScreenAllowed = Build.VERSION.SDK_INT < 34 || nm.canUseFullScreenIntent()
        if (fullScreenAllowed) builder.setFullScreenIntent(openPi, true)
        runCatching { nm.notify(CALL_NOTIFICATION_ID, builder.build()) }
    }

    private fun cancelIncoming() {
        runCatching {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.cancel(CALL_NOTIFICATION_ID)
        }
    }

    private fun callIntent(callId: String, callerUid: String) = Intent(this, MainActivity::class.java).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        putExtra(EXTRA_CALL_ACCEPT, true)
        putExtra(EXTRA_CALL_ID, callId)
        putExtra(EXTRA_CALLER_UID, callerUid)
    }

    private fun piFlags() = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE

    companion object {
        const val ACTION_STOP = "com.example.notifications.STOP_INCOMING_CALLS"
        const val ACTION_REJECT = "com.example.notifications.REJECT_CALL"
        const val EXTRA_BASE_URL = "EXTRA_CALL_BASE_URL"
        const val EXTRA_TOKEN = "EXTRA_CALL_TOKEN"
        const val EXTRA_CALL_ID = "EXTRA_CALL_ID"
        const val EXTRA_CALLER_UID = "EXTRA_CALLER_UID"
        const val EXTRA_CALL_ACCEPT = "EXTRA_CALL_ACCEPT"
        const val CHANNEL_SERVICE = "incoming_calls_service"
        const val CHANNEL_CALLS = "incoming_calls"
        const val SERVICE_NOTIFICATION_ID = 7100
        const val CALL_NOTIFICATION_ID = 7101

        fun start(context: Context, baseUrl: String, token: String) {
            val intent = Intent(context, IncomingCallService::class.java)
                .putExtra(EXTRA_BASE_URL, baseUrl)
                .putExtra(EXTRA_TOKEN, token)
            if (Build.VERSION.SDK_INT >= 26) context.startForegroundService(intent)
            else context.startService(intent)
        }

        fun stop(context: Context) {
            context.startService(Intent(context, IncomingCallService::class.java).setAction(ACTION_STOP))
        }
    }
}

/** Reject from the notification without opening the app. */
class IncomingCallActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != IncomingCallService.ACTION_REJECT) return
        val callId = intent.getStringExtra(IncomingCallService.EXTRA_CALL_ID).orEmpty()
        val baseUrl = intent.getStringExtra(IncomingCallService.EXTRA_BASE_URL).orEmpty()
        val token = intent.getStringExtra(IncomingCallService.EXTRA_TOKEN).orEmpty()
        runCatching {
            (context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager)
                .cancel(IncomingCallService.CALL_NOTIFICATION_ID)
        }
        if (callId.isBlank() || baseUrl.isBlank()) return
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            runCatching {
                val uid = FirebaseAuth.getInstance().currentUser?.uid
                if (!uid.isNullOrBlank()) {
                    CallSignalingClient(baseUrl, token) {
                        runCatching {
                            FirebaseAuth.getInstance().currentUser?.getIdToken(false)?.await()?.token
                        }.getOrNull()
                    }.sendSignal(callId, uid, "reject")
                }
            }
            pending.finish()
        }
    }
}
