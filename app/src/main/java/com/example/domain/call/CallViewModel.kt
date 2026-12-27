package com.example.domain.call

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.BuildConfig
import com.example.data.preferences.UserPreferencesRepository
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import org.json.JSONObject
import org.webrtc.PeerConnection
import org.webrtc.SessionDescription
import java.util.UUID
import com.google.firebase.firestore.FirebaseFirestore

enum class CallState {
    IDLE,
    RINGING_IN,
    RINGING_OUT,
    IN_CALL,
    ENDED
}

data class CallUiState(
    val state: CallState = CallState.IDLE,
    val callId: String = "",
    val room: String = "",
    val peerUid: String = "",
    val peerName: String = "",
    val isMuted: Boolean = false,
    val isSpeakerOn: Boolean = false,
    val elapsedSec: Int = 0,
    val statusMessage: String? = null
)

/**
 * إدارة دورة حياة المكالمة الصوتية ١:١ في شات الدفعة:
 * - loop على GET /call/incoming أثناء IDLE
 * - loop على GET /call/poll بـ since_id أثناء المكالمة
 * - تبادل accept / reject / offer / answer / ice / hangup عبر POST /call/signal
 * - ربط WebRtcAudioEngine وإدارة الكتم ومكبر الصوت والمؤقت
 */
class CallViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val prefsRepo = UserPreferencesRepository(appContext)
    private val engine = WebRtcAudioEngine(appContext)
    private var statsThread: Thread? = null

    private val _uiState = MutableStateFlow(CallUiState())
    val uiState: StateFlow<CallUiState> = _uiState.asStateFlow()

    private var incomingLoopJob: Job? = null
    private var signalPollJob: Job? = null
    private var durationTimerJob: Job? = null
    private var peerNameLookup: (String) -> String? = { null }
    private var pendingOfferSdp: String? = null
    private var isCaller: Boolean = false

    fun setPeerNameLookup(lookup: (String) -> String?) {
        peerNameLookup = lookup
    }

    fun startIncomingWatcher() {
        if (incomingLoopJob?.isActive == true) return
        incomingLoopJob = viewModelScope.launch(Dispatchers.IO) {
            while (isActive) {
                if (_uiState.value.state != CallState.IDLE) {
                    delay(1_000L)
                    continue
                }
                val uid = currentUid()
                if (uid.isNullOrBlank()) {
                    delay(3_000L)
                    continue
                }
                val client = buildClient()
                val res = client.pollIncoming(calleeUid = uid, waitSec = 20)
                val incoming = res.getOrNull()
                if (incoming != null &&
                    incoming.callId.isNotBlank() &&
                    incoming.callerUid != uid &&
                    incoming.status == "ringing" &&
                    _uiState.value.state == CallState.IDLE
                ) {
                    isCaller = false
                    pendingOfferSdp = null
                    val resolvedName = incoming.callerName.takeIf { it.isNotBlank() }
                        ?: peerNameLookup(incoming.callerUid)?.takeIf { it.isNotBlank() }
                        ?: resolveCallerName(incoming.callerUid, incoming.room)
                        ?: "عضو في الدفعة"
                    _uiState.value = CallUiState(
                        state = CallState.RINGING_IN,
                        callId = incoming.callId,
                        room = incoming.room,
                        peerUid = incoming.callerUid,
                        peerName = resolvedName,
                        statusMessage = "مكالمة صوتية واردة..."
                    )
                    CallRinger.start(getApplication(), CallRinger.OWNER_IN_APP)
                    incomingRingTimeoutJob?.cancel()
                    incomingRingTimeoutJob = viewModelScope.launch {
                        delay(45_000L)
                        if (_uiState.value.state == CallState.RINGING_IN &&
                            _uiState.value.callId == incoming.callId
                        ) {
                            CallRinger.stop()
                            runCatching {
                                com.example.notifications.IncomingCallService.cancelRinging(getApplication())
                            }
                            val me = currentUid()
                            if (!me.isNullOrBlank()) {
                                runCatching { buildClient().sendSignal(incoming.callId, me, "reject") }
                            }
                            finishCall("انتهت مدة الرنين")
                        }
                    }
                    startSignalPollLoop(incoming.callId, uid)
                } else if (res.isFailure) {
                    delay(4_000L)
                } else {
                    delay(400L)
                }
            }
        }
    }

    private var incomingRingTimeoutJob: Job? = null

    private suspend fun resolveCallerName(callerUid: String, room: String): String? {
        if (callerUid.isBlank()) return null
        val fromUser = runCatching {
            FirebaseFirestore.getInstance().collection("users").document(callerUid)
                .get().await().getString("displayName")
        }.getOrNull()
        if (!fromUser.isNullOrBlank()) return fromUser
        return runCatching {
            FirebaseFirestore.getInstance().collection("cohorts").document(room)
                .collection("members").document(callerUid)
                .get().await().getString("displayName")
        }.getOrNull()?.takeIf { it.isNotBlank() }
    }
    fun stopIncomingWatcher() {
        incomingLoopJob?.cancel()
        incomingLoopJob = null
    }

    fun startCall(room: String, peerUid: String, peerName: String) {
        if (_uiState.value.state != CallState.IDLE) return
        val myUid = currentUid()
        if (myUid.isNullOrBlank() || peerUid.isBlank() || peerUid == myUid) {
            val reason = when {
                myUid.isNullOrBlank() -> "مش قادر أتأكد من حسابك — سجّل الدخول تاني"
                peerUid.isBlank() -> "مش لاقي بيانات العضو اللي بتحاول تتصل بيه"
                else -> "مينفعش تتصل بنفسك — اختار عضو تاني"
            }
            _uiState.value = CallUiState(state = CallState.IDLE, statusMessage = reason)
            runCatching {
                android.widget.Toast.makeText(getApplication(), reason, android.widget.Toast.LENGTH_LONG).show()
            }
            return
        }

        isCaller = true
        pendingOfferSdp = null
        _uiState.value = CallUiState(
            state = CallState.RINGING_OUT,
            room = room,
            peerUid = peerUid,
            peerName = peerName.ifBlank { "عضو في الدفعة" },
            statusMessage = "جاري الاتصال..."
        )
        CallRinger.startRingback(getApplication())

        viewModelScope.launch(Dispatchers.IO) {
            val client = buildClient()
            val clientId = UUID.randomUUID().toString()
            val res = client.startCall(
                room = room,
                toUid = peerUid,
                senderUid = myUid,
                clientId = clientId
            )
            res.onSuccess { record ->
                _uiState.update {
                    it.copy(
                        callId = record.callId,
                        statusMessage = "يرن..."
                    )
                }
                startSignalPollLoop(record.callId, myUid)
            }.onFailure { err ->
                finishCall(err.message ?: "تعذّر بدء المكالمة")
            }
        }
    }

    fun acceptIncomingCall() {
        // أول لمسة لازم تبان: بنقفل الرنة فورًا وبنحوّل الشاشة للمكالمة قبل أي شبكة
        if (_uiState.value.state != CallState.RINGING_IN) return
        CallRinger.stop()
        // الإشعار كمان لازم يتقفل من هنا، مش بس الرنة
        runCatching {
            com.example.notifications.IncomingCallService.cancelRinging(getApplication())
        }
        val current = _uiState.value
        _uiState.update {
            it.copy(state = CallState.IN_CALL, statusMessage = "جاري التوصيل...")
        }
        if (current.state != CallState.RINGING_IN || current.callId.isBlank()) return
        val myUid = currentUid() ?: return

        viewModelScope.launch(Dispatchers.IO) {
            val client = buildClient()
            val iceServers = client.fetchIceServers().getOrDefault(emptyList())
            runCatching {
                setupWebRtc(iceServers, current.callId, myUid)
                // التطبيق في المقدمة دلوقتي (المستخدم داس «رد») — ده الوقت المسموح
                // فيه بإضافة نوع «مايكروفون» للـforeground service.
                runCatching { com.example.notifications.IncomingCallService.callActive(getApplication()) }
            }.onFailure { err ->
                finishCall(err.message ?: "تعذّر تشغيل الصوت")
                return@launch
            }

            val ack = client.sendSignal(current.callId, myUid, "accept")
            if (ack.isFailure) {
                finishCall(ack.exceptionOrNull()?.message ?: "تعذّر قبول المكالمة")
                return@launch
            }
            // «متصل» مش بتتقال قبل ما ICE يوصل — الشاشة تفضل «جاري التوصيل»
            // والعدّاد ما يمشيش، والتحويل لـ«متصل» بيحصل من onConnectionStateChanged.
            _uiState.update { it.copy(state = CallState.IN_CALL, statusMessage = "جاري التوصيل...") }
            armConnectTimeout()

            val bufferedOffer = pendingOfferSdp
            pendingOfferSdp = null
            if (!bufferedOffer.isNullOrBlank()) {
                handleRemoteOffer(current.callId, myUid, bufferedOffer)
            }
        }
    }

    fun rejectIncomingCall() {
        CallRinger.stop()
        val current = _uiState.value
        if (current.callId.isBlank()) {
            resetToIdle()
            return
        }
        val myUid = currentUid()
        viewModelScope.launch(Dispatchers.IO) {
            if (!myUid.isNullOrBlank()) {
                runCatching { buildClient().sendSignal(current.callId, myUid, "reject") }
            }
            finishCall("تم رفض المكالمة")
        }
    }

    fun hangup() {
        CallRinger.stop()
        val current = _uiState.value
        if (current.state == CallState.IDLE) return
        val myUid = currentUid()
        viewModelScope.launch(Dispatchers.IO) {
            if (!myUid.isNullOrBlank() && current.callId.isNotBlank()) {
                runCatching { buildClient().sendSignal(current.callId, myUid, "hangup") }
            }
            finishCall("انتهت المكالمة")
        }
    }

    fun toggleMute() {
        val next = !_uiState.value.isMuted
        engine.setMuted(next)
        _uiState.update { it.copy(isMuted = next) }
    }

    fun toggleSpeaker() {
        val next = !_uiState.value.isSpeakerOn
        engine.setSpeakerphone(next)
        _uiState.update { it.copy(isSpeakerOn = next) }
    }

    private fun startSignalPollLoop(callId: String, myUid: String) {
        signalPollJob?.cancel()
        signalPollJob = viewModelScope.launch(Dispatchers.IO) {
            var sinceId = 0L
            while (isActive && _uiState.value.callId == callId && _uiState.value.state != CallState.IDLE && _uiState.value.state != CallState.ENDED) {
                val client = buildClient()
                val res = client.pollSignals(callId = callId, senderUid = myUid, sinceId = sinceId, waitSec = 20)
                val poll = res.getOrNull()
                if (poll != null) {
                    sinceId = maxOf(sinceId, poll.lastId)
                    for (sig in poll.signals) {
                        if (sig.sender == myUid) continue
                        handleIncomingSignal(callId, myUid, sig)
                    }
                    val callStatus = poll.call?.status.orEmpty().lowercase()
                    if (callStatus in setOf("ended", "rejected", "missed", "busy")) {
                        val msg = when (callStatus) {
                            "rejected" -> "تم رفض المكالمة"
                            "missed" -> "لم يتم الرد"
                            "busy" -> "الطرف التاني مشغول"
                            else -> "انتهت المكالمة"
                        }
                        finishCall(msg)
                        break
                    }
                } else {
                    delay(1_500L)
                }
            }
        }
    }

    private suspend fun handleIncomingSignal(callId: String, myUid: String, sig: CallSignal) {
        when (sig.type.lowercase()) {
            "accept" -> {
                if (isCaller && _uiState.value.state == CallState.RINGING_OUT) {
                    val client = buildClient()
                    val iceServers = client.fetchIceServers().getOrDefault(emptyList())
                    runCatching {
                        setupWebRtc(iceServers, callId, myUid)
                        runCatching { com.example.notifications.IncomingCallService.callActive(getApplication()) }
                    }.onFailure { err ->
                        finishCall(err.message ?: "تعذّر بدء الصوت")
                        return
                    }
                    _uiState.update { it.copy(state = CallState.IN_CALL, statusMessage = "جاري التوصيل...") }
                    armConnectTimeout()
                    engine.createOffer(
                        onSuccess = { sdp ->
                            viewModelScope.launch(Dispatchers.IO) {
                                val payload = JSONObject().apply {
                                    put("type", "offer")
                                    put("sdp", sdp.description)
                                }
                                buildClient().sendSignal(callId, myUid, "offer", payload)
                            }
                        },
                        onFailure = { err ->
                            viewModelScope.launch(Dispatchers.IO) { finishCall(err) }
                        }
                    )
                }
            }
            "offer" -> {
                val sdp = sig.payload.optString("sdp")
                if (sdp.isBlank()) return
                if (_uiState.value.state == CallState.IN_CALL) {
                    handleRemoteOffer(callId, myUid, sdp)
                } else {
                    pendingOfferSdp = sdp
                }
            }
            "answer" -> {
                val sdp = sig.payload.optString("sdp")
                if (sdp.isNotBlank()) {
                    CallRinger.stopRingback()
                engine.setRemoteDescription(SessionDescription.Type.ANSWER, sdp)
                }
            }
            "ice" -> {
                val candidate = sig.payload.optString("candidate")
                val sdpMid = sig.payload.optString("sdpMid")
                val sdpMLineIndex = sig.payload.optInt("sdpMLineIndex", 0)
                if (candidate.isNotBlank()) {
                    engine.addRemoteIceCandidate(sdpMid, sdpMLineIndex, candidate)
                }
            }
            "reject" -> finishCall("تم رفض المكالمة")
            "busy" -> finishCall("الطرف التاني مشغول")
            "hangup" -> finishCall("انتهت المكالمة")
        }
    }

    private fun handleRemoteOffer(callId: String, myUid: String, offerSdp: String) {
        engine.setRemoteDescription(
            type = SessionDescription.Type.OFFER,
            sdp = offerSdp,
            onSuccess = {
                engine.createAnswer(
                    onSuccess = { answer ->
                        viewModelScope.launch(Dispatchers.IO) {
                            val payload = JSONObject().apply {
                                put("type", "answer")
                                put("sdp", answer.description)
                            }
                            buildClient().sendSignal(callId, myUid, "answer", payload)
                        }
                    },
                    onFailure = { err ->
                        viewModelScope.launch(Dispatchers.IO) { finishCall(err) }
                    }
                )
            },
            onFailure = { err ->
                viewModelScope.launch(Dispatchers.IO) { finishCall(err) }
            }
        )
    }

    private fun setupWebRtc(iceServers: List<IceServerSpec>, callId: String, myUid: String) {
        engine.start(
            iceServers = iceServers,
            onLocalIceCandidate = { candidate ->
                viewModelScope.launch(Dispatchers.IO) {
                    val payload = JSONObject().apply {
                        put("candidate", candidate.sdp)
                        put("sdpMid", candidate.sdpMid ?: "")
                        put("sdpMLineIndex", candidate.sdpMLineIndex)
                    }
                    runCatching { buildClient().sendSignal(callId, myUid, "ice", payload) }
                }
            },
            onConnectionStateChanged = { state ->
                // أول ما الاتصال يوصل CONNECTED بنبدأ نسجّل إحصائيات الميديا،
                // فالدليل على إن الصوت واصل يبقى أرقام مش «الشاشة فتحت».
                if (state == PeerConnection.IceConnectionState.CONNECTED ||
                    state == PeerConnection.IceConnectionState.COMPLETED
                ) {
                    android.util.Log.i("CallStats", "ICE connected")
                    if (statsThread == null) {
                        statsThread = engine.startStatsLogging()
                    }
                    // دلوقتي بس مسموح نضيف نوع «مايكروفون» للـforeground service
                    runCatching {
                        com.example.notifications.IncomingCallService.callActive(getApplication())
                    }
                    // دلوقتي بس نعلن «متصل» ونشغّل العدّاد.
                    if (_uiState.value.state == CallState.IN_CALL) {
                        _uiState.update { it.copy(statusMessage = "متصل") }
                        startDurationTimer()
                    }
                }
                if (state == PeerConnection.IceConnectionState.DISCONNECTED) {
                    // تغيّر شبكة (واي فاي → داتا): بنحاول من غير ما نقطع المكالمة.
                    android.util.Log.i("CallStats", "ICE disconnected — restarting ICE")
                    runCatching { engine.restartIce() }
                    _uiState.update { it.copy(statusMessage = "جاري إعادة الاتصال...") }
                }
                if (state == PeerConnection.IceConnectionState.FAILED) {
                    viewModelScope.launch(Dispatchers.IO) {
                        finishCall("انقطع الاتصال الصوتي")
                    }
                }
            }
        )
    }

    /**
     * لو ICE ماوصلش خلال ٢٠ ثانية، الحالة تبقى «مش قادر أوصل» — مش «متصل»
     * ولا «انقطع الاتصال» بعد ما قال متصل.
     */
    private fun armConnectTimeout() {
        viewModelScope.launch {
            delay(20_000L)
            if (_uiState.value.state == CallState.IN_CALL &&
                _uiState.value.statusMessage != "متصل"
            ) {
                android.util.Log.w("CallStats", "no ICE connection after 20s")
                // «مش قادر أوصل» معناها المكالمة مش هتوصل: الرنين يقف معاها،
                // مش يفضل شغال على شاشة بتقول مش قادر أوصل.
                CallRinger.stopRingback()
                _uiState.update { it.copy(statusMessage = "مش قادر أوصل — جرّب تاني") }
            }
        }
    }

    /** إعادة محاولة التوصيل: ICE restart من غير قطع المكالمة. */
    fun retryConnect() {
        if (_uiState.value.state != CallState.IN_CALL) return
        _uiState.update { it.copy(statusMessage = "جاري التوصيل...") }
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { engine.restartIce() }
        }
        armConnectTimeout()
    }

    private fun startDurationTimer() {
        durationTimerJob?.cancel()
        durationTimerJob = viewModelScope.launch {
            while (isActive && _uiState.value.state == CallState.IN_CALL) {
                delay(1_000L)
                _uiState.update { it.copy(elapsedSec = it.elapsedSec + 1) }
            }
        }
    }

    private suspend fun finishCall(reason: String) {
        runCatching { com.example.notifications.IncomingCallService.callEnded(getApplication()) }
        CallRinger.stop()
        CallRinger.stopRingback()
        signalPollJob?.cancel()
        signalPollJob = null
        durationTimerJob?.cancel()
        durationTimerJob = null
        pendingOfferSdp = null
        statsThread?.interrupt()
        statsThread = null
        engine.dispose()
        _uiState.update {
            if (it.state == CallState.IDLE) it else it.copy(
                state = CallState.ENDED,
                statusMessage = reason
            )
        }
        try {
            delay(1_600L)
        } catch (_: CancellationException) {
        }
        resetToIdle()
    }

    private fun resetToIdle() {
        _uiState.value = CallUiState(state = CallState.IDLE)
    }

    private fun currentUid(): String? =
        runCatching { FirebaseAuth.getInstance().currentUser?.uid }.getOrNull()?.takeIf { it.isNotBlank() }

    private suspend fun buildClient(): CallSignalingClient {
        val settings = runCatching { prefsRepo.userSettingsFlow.first() }.getOrNull()
        val baseUrl = settings?.serverBaseUrl?.takeIf { it.isNotBlank() } ?: BuildConfig.SERVER_BASE_URL
        val token = settings?.serverToken.orEmpty()
        return CallSignalingClient(
            baseUrl = baseUrl,
            token = token,
            bearerProvider = {
                runCatching {
                    FirebaseAuth.getInstance().currentUser?.getIdToken(false)?.await()?.token
                }.getOrNull()
            }
        )
    }

    override fun onCleared() {
        super.onCleared()
        incomingLoopJob?.cancel()
        signalPollJob?.cancel()
        durationTimerJob?.cancel()
        statsThread?.interrupt()
        statsThread = null
        engine.dispose()
    }
}
