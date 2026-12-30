package com.example.domain.call

import android.content.Context
import android.media.AudioManager
import org.webrtc.AudioSource
import org.webrtc.AudioTrack
import org.webrtc.DataChannel
import org.webrtc.IceCandidate
import org.webrtc.MediaConstraints
import org.webrtc.MediaStream
import org.webrtc.PeerConnection
import org.webrtc.PeerConnectionFactory
import org.webrtc.RtpReceiver
import org.webrtc.SdpObserver
import org.webrtc.SessionDescription
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

/**
 * محرك صوت mesh للمكالمة الجماعية: PeerConnection واحد لكل مشارك، صوت فقط.
 * المفتاح هو uid المشارك نفسه اللي السيرفر بيستخدمه في target.
 */
class MeshAudioEngine(private val appContext: Context) {

    private class PeerSession(val pc: PeerConnection) {
        val pendingRemoteIce = mutableListOf<IceCandidate>()
        var remoteDescriptionSet = false
    }

    // خريطة آمنة للخيوط: بتتكتب من كوروتين الـpoll وبتتقرا من خيوط WebRTC
    // (onLocalIceCandidate / addRemoteIceCandidate). mutableMapOf هنا كانت
    // ممكن ترمي ConcurrentModificationException وتقتل كوروتين الـpoll في نص
    // المكالمة — وده اللي بيبان للمستخدم كـ«الصوت قطع».
    private val peers = ConcurrentHashMap<String, PeerSession>()
    private var factory: PeerConnectionFactory? = null
    private var audioDeviceModule: org.webrtc.audio.JavaAudioDeviceModule? = null
    private var audioSource: AudioSource? = null
    private var localTrack: AudioTrack? = null
    private var audioManager: AudioManager? = null
    private var previousSpeakerphone: Boolean? = null
    private var previousAudioMode: Int? = null
    private var muted = false

    var onLocalIceCandidate: ((peerUid: String, candidate: IceCandidate) -> Unit)? = null
    var onPeerConnectionState: ((peerUid: String, state: PeerConnection.IceConnectionState) -> Unit)? = null

    fun prepare() {
        if (factory != null) return
        ensureFactoryInitialized()
        // نفس السبب في ١:١: من غير AudioDeviceModule صريح مفيش التقاط ميك.
        val adm = org.webrtc.audio.JavaAudioDeviceModule.builder(appContext.applicationContext)
            .setUseHardwareAcousticEchoCanceler(true)
            .setUseHardwareNoiseSuppressor(true)
            .createAudioDeviceModule()
        audioDeviceModule = adm
        val f = PeerConnectionFactory.builder()
            .setAudioDeviceModule(adm)
            .createPeerConnectionFactory()
        factory = f
        val constraints = MediaConstraints().apply {
            mandatory.add(MediaConstraints.KeyValuePair("googEchoCancellation", "true"))
            mandatory.add(MediaConstraints.KeyValuePair("googNoiseSuppression", "true"))
            mandatory.add(MediaConstraints.KeyValuePair("googAutoGainControl", "true"))
        }
        val source = f.createAudioSource(constraints)
        audioSource = source
        localTrack = f.createAudioTrack("meshAudio0", source).apply { setEnabled(!muted) }
        val am = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        if (am != null) {
            audioManager = am
            previousSpeakerphone = am.isSpeakerphoneOn
            previousAudioMode = am.mode
            runCatching {
                am.mode = AudioManager.MODE_IN_COMMUNICATION
                am.isSpeakerphoneOn = true
            }
        }
    }

    fun ensurePeer(peerUid: String, iceServers: List<IceServerSpec>): Boolean {
        if (peers.containsKey(peerUid)) return true
        prepare()
        val f = factory ?: return false
        val servers = iceServers.map { spec ->
            PeerConnection.IceServer.builder(spec.urls)
                .apply {
                    spec.username?.takeIf { it.isNotBlank() }?.let { setUsername(it) }
                    spec.credential?.takeIf { it.isNotBlank() }?.let { setPassword(it) }
                }
                .createIceServer()
        }
        val config = PeerConnection.RTCConfiguration(servers).apply {
            sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN
            bundlePolicy = PeerConnection.BundlePolicy.MAXBUNDLE
            rtcpMuxPolicy = PeerConnection.RtcpMuxPolicy.REQUIRE
            continualGatheringPolicy = PeerConnection.ContinualGatheringPolicy.GATHER_CONTINUALLY
        }
        val observer = object : PeerConnection.Observer {
            override fun onSignalingChange(newState: PeerConnection.SignalingState?) = Unit
            override fun onIceConnectionChange(newState: PeerConnection.IceConnectionState?) {
                if (newState != null) onPeerConnectionState?.invoke(peerUid, newState)
            }
            override fun onIceConnectionReceivingChange(receiving: Boolean) = Unit
            override fun onIceGatheringChange(newState: PeerConnection.IceGatheringState?) = Unit
            override fun onIceCandidate(candidate: IceCandidate?) {
                if (candidate != null) onLocalIceCandidate?.invoke(peerUid, candidate)
            }
            override fun onIceCandidatesRemoved(candidates: Array<out IceCandidate>?) = Unit
            override fun onAddStream(stream: MediaStream?) = Unit
            override fun onRemoveStream(stream: MediaStream?) = Unit
            override fun onDataChannel(channel: DataChannel?) = Unit
            override fun onRenegotiationNeeded() = Unit
            override fun onAddTrack(receiver: RtpReceiver?, mediaStreams: Array<out MediaStream>?) = Unit
        }
        val pc = f.createPeerConnection(config, observer) ?: return false
        localTrack?.let { track -> runCatching { pc.addTrack(track, listOf("mesh-$peerUid")) } }
        peers[peerUid] = PeerSession(pc)
        return true
    }

    fun createOffer(peerUid: String, onSuccess: (SessionDescription) -> Unit, onFailure: (String) -> Unit) {
        val session = peers[peerUid] ?: return onFailure("الاتصال غير مهيّأ")
        val constraints = MediaConstraints().apply {
            mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveAudio", "true"))
            mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveVideo", "false"))
        }
        session.pc.createOffer(object : SimpleSdpObserver() {
            override fun onCreateSuccess(sdp: SessionDescription?) {
                if (sdp == null) {
                    onFailure("فشل إنشاء Offer")
                    return
                }
                session.pc.setLocalDescription(object : SimpleSdpObserver() {
                    override fun onSetSuccess() = onSuccess(sdp)
                    override fun onSetFailure(error: String?) = onFailure(error ?: "فشل حفظ Local SDP")
                }, sdp)
            }
            override fun onCreateFailure(error: String?) = onFailure(error ?: "فشل إنشاء Offer")
        }, constraints)
    }

    fun createAnswer(peerUid: String, onSuccess: (SessionDescription) -> Unit, onFailure: (String) -> Unit) {
        val session = peers[peerUid] ?: return onFailure("الاتصال غير مهيّأ")
        val constraints = MediaConstraints().apply {
            mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveAudio", "true"))
            mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveVideo", "false"))
        }
        session.pc.createAnswer(object : SimpleSdpObserver() {
            override fun onCreateSuccess(sdp: SessionDescription?) {
                if (sdp == null) {
                    onFailure("فشل إنشاء SDP Answer")
                    return
                }
                session.pc.setLocalDescription(object : SimpleSdpObserver() {
                    override fun onSetSuccess() = onSuccess(sdp)
                    override fun onSetFailure(error: String?) = onFailure(error ?: "فشل حفظ Local Answer")
                }, sdp)
            }
            override fun onCreateFailure(error: String?) = onFailure(error ?: "فشل إنشاء Answer")
        }, constraints)
    }

    fun setRemoteDescription(
        peerUid: String,
        type: SessionDescription.Type,
        sdp: String,
        onSuccess: () -> Unit = {},
        onFailure: (String) -> Unit = {}
    ) {
        val session = peers[peerUid] ?: return onFailure("الاتصال غير مهيّأ")
        session.pc.setRemoteDescription(object : SimpleSdpObserver() {
            override fun onSetSuccess() {
                synchronized(session.pendingRemoteIce) {
                    session.remoteDescriptionSet = true
                    session.pendingRemoteIce.forEach { session.pc.addIceCandidate(it) }
                    session.pendingRemoteIce.clear()
                }
                onSuccess()
            }
            override fun onSetFailure(error: String?) = onFailure(error ?: "فشل حفظ Remote SDP")
        }, SessionDescription(type, sdp))
    }

    fun addRemoteIceCandidate(peerUid: String, sdpMid: String, sdpMLineIndex: Int, candidateSdp: String) {
        val session = peers[peerUid] ?: return
        val candidate = IceCandidate(sdpMid, sdpMLineIndex, candidateSdp)
        synchronized(session.pendingRemoteIce) {
            if (!session.remoteDescriptionSet) {
                session.pendingRemoteIce.add(candidate)
            } else {
                session.pc.addIceCandidate(candidate)
            }
        }
    }

    fun removePeer(peerUid: String) {
        val session = peers.remove(peerUid) ?: return
        runCatching { session.pc.close() }
        runCatching { session.pc.dispose() }
    }

    fun hasPeer(peerUid: String): Boolean = peers.containsKey(peerUid)

    /**
     * لوج دوري لكل مشارك: bytesSent / bytesReceived / audioLevel / حالة ICE.
     * ده الدليل الوحيد الصادق إن الصوت بيعدّي فعلًا لكل واحد في القعدة —
     * «الاتصال CONNECTED» لوحده مش دليل.
     */
    fun startStatsLogging(tag: String = "MeshStats", intervalMs: Long = 3_000L): Thread {
        val worker = Thread {
            val lastSent = java.util.HashMap<String, Long>()
            val lastRecv = java.util.HashMap<String, Long>()
            // سطر واحد عند بداية اللوجر: بيفرّق بين «مفيش أقران» و«اللوجر مش
            // شغال أصلًا». لوج رن #20 كان فاضي تمامًا فمقدرناش نعرف أي واحد
            // فيهم. وبعد كده كل ~١٥ ثانية بنقول peers=0 ما دام مفيش أقران.
            android.util.Log.i(tag, "stats logger started intervalMs=$intervalMs")
            var emptyTicks = 0
            while (!Thread.currentThread().isInterrupted) {
                val snapshot = peers.entries.toList()
                if (snapshot.isEmpty()) {
                    emptyTicks += 1
                    if (emptyTicks % 5 == 0) {
                        android.util.Log.d(tag, "peers=0 — لسه مفيش اتصال بأي حد")
                    }
                    try {
                        Thread.sleep(intervalMs)
                    } catch (_: InterruptedException) {
                        break
                    }
                    continue
                }
                emptyTicks = 0
                for ((uid, session) in snapshot) {
                    var sent = -1L
                    var recv = -1L
                    var level = -1.0
                    val latch = java.util.concurrent.CountDownLatch(1)
                    runCatching {
                        session.pc.getStats { report ->
                            runCatching {
                                report.statsMap.values.forEach { stat ->
                                    when (stat.type) {
                                        "outbound-rtp" -> {
                                            stat.members["bytesSent"]?.let { sent = (it as? Number)?.toLong() ?: sent }
                                            stat.members["audioLevel"]?.let { level = (it as? Number)?.toDouble() ?: level }
                                        }
                                        "inbound-rtp" -> {
                                            stat.members["bytesReceived"]?.let { recv = (it as? Number)?.toLong() ?: recv }
                                            stat.members["audioLevel"]?.let { level = (it as? Number)?.toDouble() ?: level }
                                        }
                                        else -> Unit
                                    }
                                }
                            }
                            latch.countDown()
                        }
                    }
                    latch.await(2, java.util.concurrent.TimeUnit.SECONDS)
                    val dSent = if (sent >= 0) sent - (lastSent[uid] ?: 0L) else -1L
                    val dRecv = if (recv >= 0) recv - (lastRecv[uid] ?: 0L) else -1L
                    if (sent >= 0) lastSent[uid] = sent
                    if (recv >= 0) lastRecv[uid] = recv
                    android.util.Log.i(tag, "peer=$uid sent=$sent recv=$recv dSent=$dSent dRecv=$dRecv audioLevel=$level")
                }
                try {
                    Thread.sleep(intervalMs)
                } catch (_: InterruptedException) {
                    break
                }
            }
        }
        worker.isDaemon = true
        worker.start()
        return worker
    }

    fun setMuted(value: Boolean) {
        muted = value
        runCatching { localTrack?.setEnabled(!value) }
    }

    fun setSpeakerphone(enabled: Boolean) {
        runCatching { audioManager?.isSpeakerphoneOn = enabled }
    }

    fun peerCount(): Int = peers.size

    fun dispose() {
        peers.keys.toList().forEach { removePeer(it) }
        runCatching { localTrack?.dispose() }
        localTrack = null
        runCatching { audioSource?.dispose() }
        audioSource = null
        runCatching { factory?.dispose() }
        factory = null
        runCatching {
            audioManager?.isSpeakerphoneOn = previousSpeakerphone ?: false
            previousAudioMode?.let { audioManager?.mode = it }
        }
        audioManager = null
    }

    private fun ensureFactoryInitialized() {
        if (!initialized.compareAndSet(false, true)) return
        runCatching {
            PeerConnectionFactory.initialize(
                PeerConnectionFactory.InitializationOptions.builder(appContext.applicationContext)
                    .setEnableInternalTracer(false)
                    .createInitializationOptions()
            )
        }
    }

    private open class SimpleSdpObserver : SdpObserver {
        override fun onCreateSuccess(sdp: SessionDescription?) = Unit
        override fun onSetSuccess() = Unit
        override fun onCreateFailure(error: String?) = Unit
        override fun onSetFailure(error: String?) = Unit
    }

    companion object {
        private val initialized = AtomicBoolean(false)
    }
}
