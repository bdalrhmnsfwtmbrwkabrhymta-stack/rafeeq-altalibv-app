package com.example.domain.call

import android.content.Context
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap
import org.webrtc.SessionDescription

/**
 * القعدة الجماعية (٣–٦ أفراد) على مكالمات الغرف في السيرفر.
 *
 * الفكرة: mesh — كل جهاز بيفتح PeerConnection مع كل مشارك تاني (N-1)، وكل
 * اتصال بيتفاوض لوحده عن طريق `/call/room/signal` بـ`target` = uid المشارك.
 * السيرفر مش بيمرّر الصوت؛ هو بس بيوصّل الإشارات (offer/answer/ice).
 *
 * قاعدة تمنع التصادم: الطرف اللي `uid` بتاعه أصغر هو اللي يبعت الـoffer.
 * من غير القاعدة دي، الاتنين بيبعتوا offer في نفس اللحظة وكل واحد بيرفض
 * عرض التاني.
 *
 * مقصود إنه منفصل عن `CallViewModel` (اللي بيعمل ١:١): مسار ١:١ مستقر
 * ومجرّب على جهازين، ومفيش داعي نلمسه عشان نضيف الغرفة.
 */
class RoomCallController(
    private val appContext: Context,
    private val signaling: CallSignalingClient,
    private val myUid: String,
    private val myName: String,
    /** /call/room = مكالمة دفعة · /call/sr = مكالمة قاعة تحديات. */
    private val path: String = "/call/room"
) {
    data class Participant(
        val uid: String,
        val name: String,
        val state: String,
        val connected: Boolean
    )

    data class State(
        val callId: String = "",
        val roomId: String = "",
        val active: Boolean = false,
        val status: String = "idle",
        val participants: List<Participant> = emptyList(),
        val muted: Boolean = false,
        val speaker: Boolean = false,
        val error: String? = null
    )

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val engine = MeshAudioEngine(appContext)
    private var pollJob: Job? = null
    private var statsThread: Thread? = null
    private var iceServers: List<IceServerSpec> = emptyList()
    private val peerState = ConcurrentHashMap<String, Boolean>()
    // المشاركين اللي بدأنا معاهم الربط — عشان العضو اللي بينضم بعد بدء القعدة
    // يتربط برضه (الربط القديم كان مرة واحدة وقت start/join بس).
    private val knownPeers = ConcurrentHashMap.newKeySet<String>()
    // عدد محاولات إعادة الاتصال لكل مشارك — بنسقّفها عشان ما نلفّش في حلقة.
    private val retryAttempts = ConcurrentHashMap<String, Int>()

    init {
        engine.onLocalIceCandidate = { peerUid, candidate ->
            // عدد مرشّحي الـICE المتبادلين هو دليل إن المسار مفتوح فعلًا —
            // الهارنس بيعدّ السطور دي على الجهازين.
            Log.d(TAG, "ice-out peer=$peerUid")
            val callId = _state.value.callId
            if (callId.isNotBlank()) {
                val payload = JSONObject()
                    .put("candidate", candidate.sdp)
                    .put("sdpMid", candidate.sdpMid ?: "")
                    .put("sdpMLineIndex", candidate.sdpMLineIndex)
                scope.launch {
                    runCatching { signaling.sendRoomSignal(callId, myUid, peerUid, "ice", payload, path) }
                }
            }
        }
        engine.onPeerConnectionState = { peerUid, connectionState ->
            val connected = connectionState == org.webrtc.PeerConnection.IceConnectionState.CONNECTED
            peerState[peerUid] = connected
            if (connected) {
                // وصلنا — نصفّر العدّاد عشان أي قطع جاي يبدأ من أول وجديد.
                retryAttempts[peerUid] = 0
            } else if (
                connectionState == org.webrtc.PeerConnection.IceConnectionState.FAILED ||
                connectionState == org.webrtc.PeerConnection.IceConnectionState.DISCONNECTED
            ) {
                // قبل كده كنا بنسجّل boolean وخلاص، فالرجل اللي تفصل تفضل فاصلة للأبد.
                scheduleReconnect(peerUid)
            }
            publishParticipants(_state.value.participants)
        }
    }

    /**
     * أي عطل في القعدة الجماعية (class ناقص في الـartifact، مكتبة native مش
     * موجودة، أي حاجة) بيتحوّل لحالة خطأ — **مش استثناء بيوصل للمستخدم**.
     * القعدة الجماعية لسه تحت التجربة، وممنوع تسقّط التطبيق بسببها.
     */
    fun start(roomId: String) {
        if (_state.value.active) return
        _state.value = State(roomId = roomId, active = true, status = "starting")
        scope.launch {
          try {
            startInner(roomId)
          } catch (t: Throwable) {
            Log.e(TAG, "startRoomCall وقع", t)
            _state.value = _state.value.copy(
                active = false,
                status = "failed",
                error = "القعدة الجماعية لسه تحت التجربة — جرّب تاني بعدين"
            )
          }
        }
    }

    private suspend fun startInner(roomId: String) {
        run {
            val ice = signaling.fetchIceServers().getOrNull().orEmpty()
            iceServers = ice
            val res = signaling.startRoomCall(roomId, myUid, path)
            val started = res.getOrNull()
            if (started == null) {
                val failure = res.exceptionOrNull()
                // ٤٠٩ = فيه مكالمة شغالة في القاعة وأنا مش اللي بدأتها. السيرفر
                // بيرجّع call_id في جسم الرد — بننضم بيها بدل ما نفشل.
                val existing = (failure as? CallSignalingException)
                    ?.takeIf { it.code == 409 }
                    ?.body?.optString("call_id")?.takeIf { it.isNotBlank() }
                if (existing != null) {
                    Log.i(TAG, "فيه مكالمة شغالة ($existing) — بننضم")
                    joinInner(existing, roomId)
                    return
                }
                Log.w(TAG, "startRoomCall فشل: ${failure?.message}")
                _state.value = _state.value.copy(
                    active = false,
                    status = "failed",
                    error = failure?.message ?: "مش قادر أبدأ القعدة"
                )
                return
            }
            runCatching { engine.prepare() }
            startStats()
            val members = started.members.ifEmpty {
                listOf(RoomMember(uid = myUid, name = myName, state = "CONNECTED"))
            }
            _state.value = _state.value.copy(
                callId = started.callId,
                status = "ringing",
                participants = members.map {
                    Participant(it.uid, it.name, it.state, it.uid == myUid)
                }
            )
            // سطر صريح عند بدء المكالمة. قبل كده مفيش أي لوج على المسار
            // الناجح — فغيابه في اللوج كان ممكن يكون «بدأت بصمت» أو «ما بدأتش»،
            // ومفيش طريقة نعرف.
            Log.i(TAG, "المكالمة بدأت call_id=${started.callId} room=$roomId members=${members.size}")
            members.map { it.uid }.filter { it != myUid }.forEach { peer ->
                connectToPeer(peer, started.callId)
            }
            startPolling(started.callId)
        }
    }

    /** عضو بينضم لقعدة شغالة (بعد ما يعرف الـcallId من السيرفر). */
    fun join(callId: String, roomId: String) {
        if (_state.value.active) return
        _state.value = State(callId = callId, roomId = roomId, active = true, status = "joining")
        scope.launch {
          try {
            joinInner(callId, roomId)
          } catch (t: Throwable) {
            Log.e(TAG, "joinRoomCall وقع", t)
            _state.value = _state.value.copy(
                active = false,
                status = "failed",
                error = "مش قادر أنضم للقعدة — جرّب تاني بعدين"
            )
          }
        }
    }

    private suspend fun joinInner(callId: String, roomId: String) {
        run {
            iceServers = signaling.fetchIceServers().getOrNull().orEmpty()
            val poll = signaling.joinRoomCall(callId, myUid, path).getOrNull()
            if (poll == null) {
                _state.value = _state.value.copy(active = false, status = "failed", error = "مش قادر أنضم للقعدة")
                return
            }
            runCatching { engine.prepare() }
            startStats()
            _state.value = _state.value.copy(
                status = poll.state.ifBlank { "connected" },
                participants = poll.members.map {
                    Participant(it.uid, it.name, it.state, it.uid == myUid)
                }
            )
            poll.members.map { it.uid }.filter { it != myUid }.forEach { peer ->
                connectToPeer(peer, callId)
            }
            startPolling(callId)
        }
    }

    fun toggleMute() {
        val muted = !_state.value.muted
        engine.setMuted(muted)
        _state.value = _state.value.copy(muted = muted)
    }

    fun toggleSpeaker() {
        val speaker = !_state.value.speaker
        engine.setSpeakerphone(speaker)
        _state.value = _state.value.copy(speaker = speaker)
    }

    fun leave() {
        val callId = _state.value.callId
        pollJob?.cancel()
        pollJob = null
        if (callId.isNotBlank()) {
            scope.launch { runCatching { signaling.leaveRoomCall(callId, myUid, path) } }
        }
        runCatching { statsThread?.interrupt() }
        statsThread = null
        runCatching { engine.dispose() }
        knownPeers.clear()
        retryAttempts.clear()
        peerState.clear()
        _state.value = State(roomId = _state.value.roomId, status = "ended")
    }

    fun dispose() {
        leave()
        runCatching { scope.coroutineContext[Job]?.cancel() }
    }

    // ---------- داخلي ----------

    /** الطرف صاحب الـuid الأصغر هو اللي يبعت الـoffer (منع تصادم). */
    private fun connectToPeer(peerUid: String, callId: String) {
        if (peerUid.isBlank() || peerUid == myUid) return
        knownPeers.add(peerUid)
        if (!engine.ensurePeer(peerUid, iceServers)) {
            Log.w(TAG, "ensurePeer فشل مع $peerUid")
            return
        }
        if (myUid > peerUid) return  // أنا اللي أستقبل الـoffer
        engine.createOffer(peerUid, { sdp ->
            val payload = JSONObject().put("type", "offer").put("sdp", sdp.description)
            scope.launch { runCatching { signaling.sendRoomSignal(callId, myUid, peerUid, "offer", payload, path) } }
        }, { err -> Log.w(TAG, "createOffer فشل مع $peerUid: $err") })
    }

    /**
     * إعادة اتصال بعد FAILED/DISCONNECTED: بنقفل الـPeerConnection القديم ونبني
     * واحد جديد بنفس القاعدة (الـuid الأصغر هو اللي يبعت الـoffer). بمهلة متزايدة
     * وبحد أقصى ٣ محاولات — بعدها بنسيبها ومش بنلفّ في حلقة.
     */
    private fun scheduleReconnect(peerUid: String) {
        if (peerUid.isBlank() || peerUid == myUid) return
        if (!_state.value.active) return
        val attempt = (retryAttempts[peerUid] ?: 0) + 1
        if (attempt > MAX_RECONNECT_ATTEMPTS) {
            Log.w(TAG, "استسلمنا في إعادة الاتصال مع $peerUid بعد $MAX_RECONNECT_ATTEMPTS محاولات")
            return
        }
        retryAttempts[peerUid] = attempt
        val callId = _state.value.callId
        if (callId.isBlank()) return
        Log.i(TAG, "إعادة اتصال مع $peerUid — محاولة $attempt")
        scope.launch {
            delay(1200L * attempt)
            if (!_state.value.active) return@launch
            runCatching { engine.removePeer(peerUid) }
            knownPeers.remove(peerUid)
            connectToPeer(peerUid, callId)
        }
    }

    /** لوج دوري لأرقام كل مشارك (bytesSent/bytesReceived) — الدليل على إن الصوت بيعدّي. */
    private fun startStats() {
        if (statsThread != null) return
        statsThread = runCatching { engine.startStatsLogging() }.getOrNull()
    }

    private fun startPolling(callId: String) {
        pollJob?.cancel()
        pollJob = scope.launch {
            var since = 0L
            var failures = 0
            while (_state.value.active) {
                val polled = signaling.pollRoom(callId, myUid, since, waitSec = 20, path = path)
                val poll = polled.getOrNull()
                if (poll == null) {
                    failures++
                    // ٤٠٤ = القعدة اتقفلت. غير كده نستنى بتباعد لحد ٣٠ ثانية.
                    val code = (polled.exceptionOrNull() as? CallSignalingException)?.code
                    if (code == 404) {
                        _state.value = _state.value.copy(active = false, status = "ended")
                        break
                    }
                    delay((1000L * failures).coerceAtMost(30_000L))
                    continue
                }
                failures = 0
                since = poll.lastId
                if (poll.state.isNotBlank() && poll.state != _state.value.status) {
                    _state.value = _state.value.copy(status = poll.state)
                }
                publishParticipants(
                    poll.members.map {
                        Participant(it.uid, it.name, it.state, peerState[it.uid] == true || it.uid == myUid)
                    }
                )
                // أي عضو ظهر بعد ما القعدة بدأت لازم يتربط — قبل كده كان بيتعرض
                // في القايمة بس من غير ما نفتح معاه PeerConnection، فالصوت ما
                // كانش يوصل ولا بيوصل منه.
                poll.members.forEach { member ->
                    if (member.uid.isNotBlank() && member.uid != myUid && knownPeers.add(member.uid)) {
                        connectToPeer(member.uid, callId)
                    }
                }
                poll.signals.forEach { sig -> handleSignal(sig, callId) }
                if (poll.state == "ended" || poll.state == "closed") {
                    _state.value = _state.value.copy(active = false, status = "ended")
                    break
                }
            }
        }
    }

    private fun publishParticipants(list: List<Participant>) {
        _state.value = _state.value.copy(
            participants = list.map { it.copy(connected = peerState[it.uid] == true || it.uid == myUid) }
        )
    }

    private fun handleSignal(sig: CallSignal, callId: String) {
        if (sig.sender.isBlank() || sig.sender == myUid) return
        when (sig.type) {
            "offer" -> {
                val sdp = sig.payload.optString("sdp")
                if (sdp.isBlank()) return
                engine.ensurePeer(sig.sender, iceServers)
                engine.setRemoteDescription(
                    sig.sender,
                    SessionDescription.Type.OFFER,
                    sdp,
                    onSuccess = {
                        engine.createAnswer(sig.sender, { answer ->
                            val payload = JSONObject().put("type", "answer").put("sdp", answer.description)
                            scope.launch {
                                runCatching {
                                    signaling.sendRoomSignal(callId, myUid, sig.sender, "answer", payload, path)
                                }
                            }
                        }, { err -> Log.w(TAG, "createAnswer فشل: $err") })
                    },
                    onFailure = { err -> Log.w(TAG, "setRemote(offer) فشل: $err") }
                )
            }
            "answer" -> {
                val sdp = sig.payload.optString("sdp")
                if (sdp.isNotBlank()) {
                    engine.setRemoteDescription(sig.sender, SessionDescription.Type.ANSWER, sdp)
                }
            }
            "ice" -> {
                Log.d(TAG, "ice-in from=${sig.sender}")
                val candidate = sig.payload.optString("candidate")
                if (candidate.isNotBlank()) {
                    engine.addRemoteIceCandidate(
                        sig.sender,
                        sig.payload.optString("sdpMid"),
                        sig.payload.optInt("sdpMLineIndex", 0),
                        candidate
                    )
                }
            }
            "leave", "hangup", "reject" -> {
                engine.removePeer(sig.sender)
                peerState.remove(sig.sender)
                publishParticipants(_state.value.participants)
            }
        }
    }

    companion object {
        private const val TAG = "RoomCall"
        private const val MAX_RECONNECT_ATTEMPTS = 3

        /** عميل إشارات بنفس إعدادات السيرفر اللي بيستخدمها مسار ١:١. */
        suspend fun signalingClient(context: Context): CallSignalingClient {
            val settings = runCatching {
                com.example.data.preferences.UserPreferencesRepository(context)
                    .userSettingsFlow.first()
            }.getOrNull()
            val baseUrl = settings?.serverBaseUrl?.takeIf { it.isNotBlank() }
                ?: com.example.BuildConfig.SERVER_BASE_URL
            return CallSignalingClient(
                baseUrl = baseUrl,
                token = settings?.serverToken.orEmpty(),
                bearerProvider = {
                    runCatching {
                        com.google.firebase.auth.FirebaseAuth.getInstance()
                            .currentUser?.getIdToken(false)?.await()?.token
                    }.getOrNull()
                }
            )
        }
    }
}
