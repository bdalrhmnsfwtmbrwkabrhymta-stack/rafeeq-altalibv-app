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
import android.media.Ringtone
import android.media.RingtoneManager
import android.os.Build
import android.os.IBinder
import android.os.VibrationEffect
import android.os.Vibrator
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.example.BuildConfig
import com.example.MainActivity
import com.example.data.preferences.UserPreferencesRepository
import com.example.domain.call.CallRecord
import com.example.domain.call.CallSignalingClient
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import com.example.domain.call.CallRinger
import com.google.firebase.firestore.FirebaseFirestore
import androidx.core.app.NotificationManagerCompat
import android.widget.Toast

/**
 * Keeps the /call/incoming long poll running while the app is not in the foreground,
 * so a call rings with the app closed. Same poll CallViewModel uses; this only adds
 * the full-screen ringing notification and the accept/reject actions.
 */
class IncomingCallService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var loop: Job? = null
    private val prefs by lazy { UserPreferencesRepository(this) }
    private var ringingCallId: String? = null
    /** عدد الردود الفاضية المتتالية — peek مش pop، فمش بنلغي من أول واحد. */
    private var missingPolls = 0
    private var ringtone: Ringtone? = null
    private var vibrator: Vibrator? = null

    override fun onBind(intent: Intent?): IBinder? = null

    /**
     * نوع الـforeground service.
     *
     * على Android 14 النوع اللي بيتحسب هو اللي بيتبعت وقت التشغيل. لكن **نوع
     * المايك ممنوع** لو الخدمة بدأت والتطبيق في الخلفية (بعد الريستارت مثلًا):
     * النظام بيرمي SecurityException والتطبيق يدخل في «keeps stopping» عند
     * الإقلاع. فبنبدأ بـDATA_SYNC (مسموح دايمًا)، وبعد ما المستخدم يرد على
     * مكالمة والتطبيق في المقدمة بنرقّي النوع لمايك+داتاسync.
     */
    /** بترجّع true لو النوع المطلوب اتسجّل فعلًا — النداء محتاج يعرف. */
    private fun ensureForeground(): Boolean {
        val type = when {
            Build.VERSION.SDK_INT < 29 -> 0
            Build.VERSION.SDK_INT >= 30 && micActive ->
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            else -> ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        }
        var ok = true
        runCatching {
            ServiceCompat.startForeground(this, SERVICE_NOTIFICATION_ID, serviceNotification(), type)
        }.onFailure {
            ok = false
            android.util.Log.w("IncomingCall", "startForeground(type=$type) failed: ${it.message}")
        }
        return ok
    }

    private var micActive = false

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_CALL_ACTIVE -> {
                micActive = true
                if (!ensureForeground()) {
                    // الترقية لنوع «مايكروفون» مرفوضة (التطبيق في الخلفية ساعتها):
                    // لو سيبناها كده المايك بيتقطع في نص المكالمة والخدمة تفضل
                    // DATA_SYNC. بنرجع للنوع القديم ونفتح التطبيق في المقدمة،
                    // لأن المستخدم لازم يبقى شايف شاشة المكالمة عشان المايك يشتغل.
                    micActive = false
                    ensureForeground()
                    android.util.Log.w("IncomingCall", "mic foreground type refused — bringing the app forward")
                    runCatching {
                        startActivity(
                            Intent(this, MainActivity::class.java).apply {
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                            }
                        )
                    }.onFailure {
                        android.util.Log.w("IncomingCall", "could not open the app: ${it.message}")
                    }
                }
                return START_STICKY
            }
            ACTION_CALL_ENDED -> {
                micActive = false
                ensureForeground()
                return START_STICKY
            }
            ACTION_CANCEL_RING -> {
                // answered in the app or declined: silence now, keep listening for the next call
                ringingCallId = null
                cancelIncoming()
                return START_STICKY
            }
        }
        ensureChannels()
        ensureForeground()
        if (loop == null) loop = scope.launch { pollLoop() }
        // a call_ring push rings immediately, without waiting for the next poll
        val startIntent = intent
        val pushCallId = startIntent?.getStringExtra(EXTRA_PUSH_CALL_ID).orEmpty()
        if (pushCallId.isNotBlank() && pushCallId != ringingCallId) {
            ringingCallId = pushCallId
            showIncomingCall(
                pushCallId,
                startIntent?.getStringExtra(EXTRA_PUSH_BATCH).orEmpty(),
                startIntent?.getStringExtra(EXTRA_PUSH_CALLER_NAME).orEmpty()
            )
        }
        return START_STICKY
    }

    override fun onDestroy() {
        // بنوقف الرنة بس. الإشعار بيتقفل من مسار القبول أو الرفض أو انتهاء المكالمة.
        stopRinger()
        scope.cancel()
        super.onDestroy()
    }

    private suspend fun pollLoop() {
        while (scope.isActive) {
            val uid = FirebaseAuth.getInstance().currentUser?.uid
            val client = client()
            if (uid.isNullOrBlank() || client == null) {
                delay(3_000L)
                continue
            }
            val pollResult = client.pollIncoming(calleeUid = uid, waitSec = 20)
            if (pollResult.isFailure) {
                // فشل شبكة مش معناه إن المكالمة خلصت: منلمسش الإشعار
                delay(500L)
                continue
            }
            val incoming = pollResult.getOrNull()
            when {
                incoming == null -> {
                    // /call/incoming بيرجّع peek مش pop: الرد الفاضي ممكن يكون لحظة
                    // اتاخدت فيها المكالمة من مسار تاني (شاشة المكالمة نفسها) وهي
                    // لسه شغالة. عشان كده مش بنلغي الرنة من أول رد فاضي — بنستنى
                    // ٣ ردود متتالية (حوالي ٢ ثانية) وبعدها نعتبرها خلصت.
                    if (ringingCallId != null) {
                        missingPolls++
                        if (missingPolls >= 3) {
                            ringingCallId = null
                            missingPolls = 0
                            cancelIncoming()
                        }
                    }
                }
                incoming.callId.isNotBlank() &&
                    incoming.callerUid != uid &&
                    incoming.status == "ringing" -> {
                    missingPolls = 0
                    if (ringingCallId != incoming.callId) {
                        ringingCallId = incoming.callId
                        val callerName = incoming.callerName.takeIf { it.isNotBlank() }
                            ?: resolveCallerName(incoming.callerUid, incoming.room)
                        showIncomingCall(incoming.callId, incoming.room, callerName)
                    }
                }
                ringingCallId != null && incoming.callId == ringingCallId -> {
                    missingPolls = 0
                    ringingCallId = null
                    cancelIncoming()
                }
            }
            delay(500L)
        }
    }

    private suspend fun client(): CallSignalingClient? {
        val settings = runCatching { prefs.userSettingsFlow.first() }.getOrNull()
        val baseUrl = settings?.serverBaseUrl?.takeIf { it.isNotBlank() } ?: BuildConfig.SERVER_BASE_URL
        if (baseUrl.isBlank()) return null
        return CallSignalingClient(
        baseUrl = baseUrl,
        token = settings?.serverToken.orEmpty(),
        bearerProvider = {
            runCatching {
                FirebaseAuth.getInstance().currentUser?.getIdToken(false)?.await()?.token
            }.getOrNull()
        }
        )
    }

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
            // audio and vibration come from the looping ringer, not the channel,
            // so a call rings until it is answered or dismissed instead of once
            setSound(null, null)
            enableVibration(false)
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

    private fun showIncomingCall(callId: String, room: String, callerName: String) {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val open = callIntent(callId, room)
        val openPi = PendingIntent.getActivity(this, 7100, open, piFlags())
        val decline = Intent(this, IncomingCallActionReceiver::class.java).apply {
            action = ACTION_REJECT
            putExtra(EXTRA_CALL_ID, callId)
        }
        val declinePi = PendingIntent.getBroadcast(this, 7101, decline, piFlags())
        val acceptPi = PendingIntent.getActivity(this, 7102, callIntent(callId, room), piFlags())

        val builder = NotificationCompat.Builder(this, CHANNEL_CALLS)
            .setSmallIcon(android.R.drawable.stat_sys_phone_call)
            .setContentTitle("مكالمة واردة")
            .setContentText(callerName.takeIf { it.isNotBlank() } ?: "من أحد أعضاء الدفعة")
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setOngoing(true)
            .setAutoCancel(false)
            .setContentIntent(openPi)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .addAction(0, "رفض", declinePi)
            .addAction(0, "رد", acceptPi)

        // الإشعار هو الطريقة الوحيدة للرد من برّه التطبيق. لو المستخدم رافض
        // صلاحية الإشعارات، الرنة بتشتغل ومفيش إشعار — فيسمع رنة ومش عارف يرد.
        // بنقول له ده بصراحة بدل ما الرنة تفضل شغالة لوحدها.
        val notificationsAllowed = NotificationManagerCompat.from(this).areNotificationsEnabled() &&
            (Build.VERSION.SDK_INT < 33 ||
                checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) ==
                android.content.pm.PackageManager.PERMISSION_GRANTED)
        if (!notificationsAllowed) {
            // الإشعار هو الطريقة الوحيدة للرد من برّه التطبيق. رنة من غير إشعار
            // = صوت المستخدم مش عارف يرد منه، وأسوأ من مفيش رنة. فبنقول له
            // وبنقف: مفيش notify ومفيش startRinger.
            android.util.Log.w("IncomingCall", "POST_NOTIFICATIONS مرفوض — مفيش رنة ومفيش إشعار")
            Toast.makeText(this, "فعّل إشعارات متعلم عشان تقدر ترد على المكالمات", Toast.LENGTH_LONG).show()
            return
        }

        // setFullScreenIntent محتاجة صلاحية على Android 14+، وسياسة Play بتحصرها
        // في تطبيقات المكالمات/المنبهات. بنستخدمها **بس** لو النظام لسه بيسمح
        // بيها، وإلا بنقع على إشعار عالي الأولوية بيظهر في النص (heads-up) —
        // المستخدم بيدوس عليه فبتفتح شاشة المكالمة.
        val fullScreenAllowed = Build.VERSION.SDK_INT < 34 || nm.canUseFullScreenIntent()
        if (fullScreenAllowed) {
            builder.setFullScreenIntent(openPi, true)
        } else {
            builder.setPriority(NotificationCompat.PRIORITY_MAX)
        }
        runCatching { nm.notify(CALL_NOTIFICATION_ID, builder.build()) }
        startRinger()
    }

    /** الرنة بقت مشتركة مع شاشة المكالمة جوه التطبيق: رنة واحدة بس. */
    private fun startRinger() {
        CallRinger.start(applicationContext, CallRinger.OWNER_SERVICE)
    }
    private fun stopRinger() {
        CallRinger.stop()
    }

    /** اسم المتصل من وثيقة المستخدم أو العضوية، وبديل مقروء لو مفيش اسم. */
    private suspend fun resolveCallerName(callerUid: String, room: String): String {
        if (callerUid.isBlank()) return "عضو في الدفعة"
        val fromUser = runCatching {
            FirebaseFirestore.getInstance().collection("users").document(callerUid)
                .get().await().getString("displayName")
        }.getOrNull()
        if (!fromUser.isNullOrBlank()) return fromUser
        val fromMember = runCatching {
            FirebaseFirestore.getInstance().collection("cohorts").document(room)
                .collection("members").document(callerUid)
                .get().await().getString("displayName")
        }.getOrNull()
        if (!fromMember.isNullOrBlank()) return fromMember
        return "عضو في الدفعة"
    }
    private fun cancelIncoming() {
        stopRinger()
        runCatching {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.cancel(CALL_NOTIFICATION_ID)
        }
    }

    private fun callIntent(callId: String, room: String) = Intent(this, MainActivity::class.java).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        putExtra(EXTRA_CALL_ACCEPT, true)
        putExtra(EXTRA_CALL_ID, callId)
        // routes MainActivity straight to the batch chat, which is where the call UI lives
        if (room.isNotBlank()) putExtra(EXTRA_PUSH_BATCH, room)
    }

    private fun piFlags() = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE

    companion object {
        const val ACTION_STOP = "com.example.notifications.STOP_INCOMING_CALLS"
        const val ACTION_REJECT = "com.example.notifications.REJECT_CALL"
        const val ACTION_CANCEL_RING = "com.example.notifications.CANCEL_RING"
        /** بيتنادى لما مكالمة تبدأ فعلًا: ساعتها بس نقدر نضيف نوع «مايكروفون». */
        const val ACTION_CALL_ACTIVE = "com.example.notifications.CALL_ACTIVE"
        /** رجوع النوع لـDATA_SYNC بعد ما المكالمة تخلص. */
        const val ACTION_CALL_ENDED = "com.example.notifications.CALL_ENDED"
        const val EXTRA_BASE_URL = "EXTRA_CALL_BASE_URL"
        const val EXTRA_TOKEN = "EXTRA_CALL_TOKEN"
        const val EXTRA_CALL_ID = "EXTRA_CALL_ID"
        const val EXTRA_CALLER_UID = "EXTRA_CALLER_UID"
        const val EXTRA_CALL_ACCEPT = "EXTRA_CALL_ACCEPT"
        const val EXTRA_PUSH_CALL_ID = "EXTRA_PUSH_CALL_ID"
        const val EXTRA_PUSH_CALLER_NAME = "EXTRA_PUSH_CALLER_NAME"
        const val EXTRA_PUSH_BATCH = "EXTRA_PUSH_BATCH"
        const val CHANNEL_SERVICE = "incoming_calls_service"
        const val CHANNEL_CALLS = "incoming_calls_v2"
        const val SERVICE_NOTIFICATION_ID = 7100
        const val CALL_NOTIFICATION_ID = 7101

        fun start(context: Context) {
            val intent = Intent(context, IncomingCallService::class.java)
            runCatching {
                if (Build.VERSION.SDK_INT >= 26) context.startForegroundService(intent)
                else context.startService(intent)
            }
        }

        /** Ring from a call_ring push: the server already told us who is calling. */
        fun ringFromPush(context: Context, callId: String, batchId: String, callerName: String) {
            if (callId.isBlank()) return
            val intent = Intent(context, IncomingCallService::class.java)
                .putExtra(EXTRA_PUSH_CALL_ID, callId)
                .putExtra(EXTRA_PUSH_BATCH, batchId)
                .putExtra(EXTRA_PUSH_CALLER_NAME, callerName)
            runCatching {
                if (Build.VERSION.SDK_INT >= 26) context.startForegroundService(intent)
                else context.startService(intent)
            }
        }

        /** Silence the ringing banner right away, without stopping the poll. */
        /** مكالمة بقت شغالة: نضيف نوع المايك للخدمة (التطبيق في المقدمة ساعتها). */
        fun callActive(context: Context) {
            runCatching {
                context.startService(
                    Intent(context, IncomingCallService::class.java).setAction(ACTION_CALL_ACTIVE)
                )
            }
        }

        /** المكالمة خلصت: نرجّع النوع لـDATA_SYNC بس. */
        fun callEnded(context: Context) {
            runCatching {
                context.startService(
                    Intent(context, IncomingCallService::class.java).setAction(ACTION_CALL_ENDED)
                )
            }
        }

        fun cancelRinging(context: Context) {
            runCatching {
                context.startService(
                    Intent(context, IncomingCallService::class.java).setAction(ACTION_CANCEL_RING)
                )
            }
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
        IncomingCallService.cancelRinging(context)
        if (callId.isBlank()) return
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            runCatching {
                val settings = runCatching {
                    UserPreferencesRepository(context).userSettingsFlow.first()
                }.getOrNull()
                val baseUrl = settings?.serverBaseUrl?.takeIf { it.isNotBlank() } ?: BuildConfig.SERVER_BASE_URL
                val uid = FirebaseAuth.getInstance().currentUser?.uid
                if (!uid.isNullOrBlank() && baseUrl.isNotBlank()) {
                    CallSignalingClient(baseUrl, settings?.serverToken.orEmpty()) {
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
