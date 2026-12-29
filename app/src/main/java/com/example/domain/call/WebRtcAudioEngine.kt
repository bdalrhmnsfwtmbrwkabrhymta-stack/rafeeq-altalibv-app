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
import java.util.concurrent.atomic.AtomicBoolean

/**
 * محرك WebRTC للصوت فقط لمكالمات الدفعة ١:١.
 * يدير PeerConnectionFactory وPeerConnection وAudioTrack وإعدادات AudioManager.
 */
class WebRtcAudioEngine(private val appContext: Context) {

    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private var previousAudioMode: Int = AudioManager.MODE_NORMAL
    private var previousSpeakerphone: Boolean = false

    private var factory: PeerConnectionFactory? = null
    private var audioDeviceModule: org.webrtc.audio.JavaAudioDeviceModule? = null
    private var peerConnection: PeerConnection? = null
    private var audioSource: AudioSource? = null
    private var localAudioTrack: AudioTrack? = null
    private val pendingRemoteIce = mutableListOf<IceCandidate>()
    private var remoteDescriptionSet = false

    fun start(
        iceServers: List<IceServerSpec>,
        onLocalIceCandidate: (IceCandidate) -> Unit,
        onConnectionStateChanged: (PeerConnection.IceConnectionState) -> Unit
    ) {
        ensureFactoryInitialized(appContext)
        dispose()

        previousAudioMode = audioManager?.mode ?: AudioManager.MODE_NORMAL
        previousSpeakerphone = audioManager?.isSpeakerphoneOn ?: false
        // تركيز الصوت: من غيره الموسيقى/الفيديو اللي شغال قبل المكالمة بيفضل
        // شغال والمستخدم يسمع الاتنين. TRANSIENT عشان يرجع زي ما كان بعد المكالمة.
        requestAudioFocus()
        runCatching {
            audioManager?.mode = AudioManager.MODE_IN_COMMUNICATION
            audioManager?.isSpeakerphoneOn = false
        }

        // لازم AudioDeviceModule صريح. المصنع الافتراضي على أندرويد حديث بيعمل
        // مسار صوت فاضي: الـPeerConnection بيتصل، بس bytesSent بيفضل صفر —
        // يعني «المكالمة شغالة» والطرف التاني مش سامع حاجة. ده اللي المستخدم
        // قال عليه «الصوت مش بينتقل».
        val adm = org.webrtc.audio.JavaAudioDeviceModule.builder(appContext.applicationContext)
            .setUseHardwareAcousticEchoCanceler(true)
            .setUseHardwareNoiseSuppressor(true)
            .createAudioDeviceModule()
        audioDeviceModule = adm
        val pcFactory = PeerConnectionFactory.builder()
            .setAudioDeviceModule(adm)
            .createPeerConnectionFactory()
        factory = pcFactory

        val rtcIceServers = iceServers.mapNotNull { spec ->
            if (spec.urls.isEmpty()) null else {
                val builder = PeerConnection.IceServer.builder(spec.urls)
                if (!spec.username.isNullOrBlank()) builder.setUsername(spec.username)
                if (!spec.credential.isNullOrBlank()) builder.setPassword(spec.credential)
                builder.createIceServer()
            }
        }.ifEmpty {
            listOf(PeerConnection.IceServer.builder("stun:stun.l.google.com:19302").createIceServer())
        }

        val config = PeerConnection.RTCConfiguration(rtcIceServers).apply {
            sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN
            continualGatheringPolicy = PeerConnection.ContinualGatheringPolicy.GATHER_CONTINUALLY
        }

        val observer = object : PeerConnection.Observer {
            override fun onSignalingChange(newState: PeerConnection.SignalingState?) = Unit
            override fun onIceConnectionChange(newState: PeerConnection.IceConnectionState?) {
                if (newState != null) onConnectionStateChanged(newState)
            }
            override fun onIceConnectionReceivingChange(receiving: Boolean) = Unit
            override fun onIceGatheringChange(newState: PeerConnection.IceGatheringState?) = Unit
            override fun onIceCandidate(candidate: IceCandidate?) {
                if (candidate != null) onLocalIceCandidate(candidate)
            }
            override fun onIceCandidatesRemoved(candidates: Array<out IceCandidate>?) = Unit
            override fun onAddStream(stream: MediaStream?) = Unit
            override fun onRemoveStream(stream: MediaStream?) = Unit
            override fun onDataChannel(channel: DataChannel?) = Unit
            override fun onRenegotiationNeeded() = Unit
            override fun onAddTrack(receiver: RtpReceiver?, mediaStreams: Array<out MediaStream>?) = Unit
        }

        val pc = pcFactory.createPeerConnection(config, observer)
            ?: throw IllegalStateException("تعذّر تهيئة اتصال الصوت WebRTC")
        peerConnection = pc

        val audioConstraints = MediaConstraints().apply {
            mandatory.add(MediaConstraints.KeyValuePair("googEchoCancellation", "true"))
            mandatory.add(MediaConstraints.KeyValuePair("googNoiseSuppression", "true"))
            mandatory.add(MediaConstraints.KeyValuePair("googAutoGainControl", "true"))
        }
        val source = pcFactory.createAudioSource(audioConstraints)
        val track = pcFactory.createAudioTrack("ARDAMSa0", source).apply {
            setEnabled(true)
        }
        audioSource = source
        localAudioTrack = track
        pc.addTrack(track, listOf("ARDAMS"))
    }

    /**
     * لوج دوري لإحصائيات WebRTC — ده الدليل الوحيد الصادق إن الصوت واصل:
     * bytesSent/bytesReceived لازم يكونوا أكبر من صفر في الاتجاهين، وaudioLevel
     * مش صفر. «الشاشة فتحت» مش دليل على مكالمة شغالة.
     */
    fun startStatsLogging(tag: String = "WebRtcStats", intervalMs: Long = 3_000L): Thread {
        val worker = Thread {
            var lastSent = 0L
            var lastRecv = 0L
            while (!Thread.currentThread().isInterrupted) {
                val pc = peerConnection ?: break
                val latch = java.util.concurrent.CountDownLatch(1)
                var sent = -1L
                var recv = -1L
                var audioLevel = -1.0
                var state = "?"
                runCatching {
                    pc.getStats { report ->
                        runCatching {
                            report.statsMap.values.forEach { stat ->
                                when (stat.type) {
                                    "outbound-rtp" -> {
                                        stat.members["bytesSent"]?.let { sent = (it as? Number)?.toLong() ?: sent }
                                        stat.members["audioLevel"]?.let { audioLevel = (it as? Number)?.toDouble() ?: audioLevel }
                                    }
                                    "inbound-rtp" -> {
                                        stat.members["bytesReceived"]?.let { recv = (it as? Number)?.toLong() ?: recv }
                                        stat.members["audioLevel"]?.let { audioLevel = (it as? Number)?.toDouble() ?: audioLevel }
                                    }
                                    "transport" -> {
                                        stat.members["dtlsState"]?.let { state = it.toString() }
                                    }
                                }
                            }
                        }
                        latch.countDown()
                    }
                }
                latch.await(2, java.util.concurrent.TimeUnit.SECONDS)
                val dSent = if (sent >= 0) sent - lastSent else -1
                val dRecv = if (recv >= 0) recv - lastRecv else -1
                if (sent >= 0) lastSent = sent
                if (recv >= 0) lastRecv = recv
                android.util.Log.i(
                    tag,
                    "sent=$sent recv=$recv dSent=$dSent dRecv=$dRecv audioLevel=$audioLevel dtls=$state"
                )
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

    /**
     * إعادة التفاوض على مسار الميديا من غير قطع المكالمة — بتتنادى لما المستخدم
     * ينقل من واي فاي لداتا (أو العكس)، وإلا المكالمة تموت.
     */
    fun restartIce(): Boolean = runCatching {
        val pc = peerConnection ?: return false
        pc.restartIce()
        true
    }.getOrDefault(false)

    fun createOffer(onSuccess: (SessionDescription) -> Unit, onFailure: (String) -> Unit) {
        val pc = peerConnection ?: return onFailure("الاتصال غير مهيّأ")
        val constraints = MediaConstraints().apply {
            mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveAudio", "true"))
            mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveVideo", "false"))
        }
        pc.createOffer(object : SimpleSdpObserver() {
            override fun onCreateSuccess(sdp: SessionDescription?) {
                if (sdp == null) {
                    onFailure("فشل إنشاء SDP Offer")
                    return
                }
                pc.setLocalDescription(object : SimpleSdpObserver() {
                    override fun onSetSuccess() = onSuccess(sdp)
                    override fun onSetFailure(error: String?) = onFailure(error ?: "فشل حفظ Local SDP")
                }, sdp)
            }
            override fun onCreateFailure(error: String?) = onFailure(error ?: "فشل إنشاء Offer")
        }, constraints)
    }

    fun createAnswer(onSuccess: (SessionDescription) -> Unit, onFailure: (String) -> Unit) {
        val pc = peerConnection ?: return onFailure("الاتصال غير مهيّأ")
        val constraints = MediaConstraints().apply {
            mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveAudio", "true"))
            mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveVideo", "false"))
        }
        pc.createAnswer(object : SimpleSdpObserver() {
            override fun onCreateSuccess(sdp: SessionDescription?) {
                if (sdp == null) {
                    onFailure("فشل إنشاء SDP Answer")
                    return
                }
                pc.setLocalDescription(object : SimpleSdpObserver() {
                    override fun onSetSuccess() = onSuccess(sdp)
                    override fun onSetFailure(error: String?) = onFailure(error ?: "فشل حفظ Local Answer")
                }, sdp)
            }
            override fun onCreateFailure(error: String?) = onFailure(error ?: "فشل إنشاء Answer")
        }, constraints)
    }

    fun setRemoteDescription(
        type: SessionDescription.Type,
        sdp: String,
        onSuccess: () -> Unit = {},
        onFailure: (String) -> Unit = {}
    ) {
        val pc = peerConnection ?: return onFailure("الاتصال غير مهيّأ")
        pc.setRemoteDescription(object : SimpleSdpObserver() {
            override fun onSetSuccess() {
                synchronized(pendingRemoteIce) {
                    remoteDescriptionSet = true
                    pendingRemoteIce.forEach { pc.addIceCandidate(it) }
                    pendingRemoteIce.clear()
                }
                onSuccess()
            }
            override fun onSetFailure(error: String?) = onFailure(error ?: "فشل حفظ Remote SDP")
        }, SessionDescription(type, sdp))
    }

    fun addRemoteIceCandidate(sdpMid: String, sdpMLineIndex: Int, candidateSdp: String) {
        val candidate = IceCandidate(sdpMid, sdpMLineIndex, candidateSdp)
        val pc = peerConnection ?: return
        synchronized(pendingRemoteIce) {
            if (!remoteDescriptionSet) {
                pendingRemoteIce.add(candidate)
            } else {
                pc.addIceCandidate(candidate)
            }
        }
    }

    fun setMuted(muted: Boolean) {
        runCatching { localAudioTrack?.setEnabled(!muted) }
    }

    fun setSpeakerphone(enabled: Boolean) {
        runCatching { audioManager?.isSpeakerphoneOn = enabled }
    }

    fun dispose() {
        synchronized(pendingRemoteIce) {
            pendingRemoteIce.clear()
            remoteDescriptionSet = false
        }
        runCatching { peerConnection?.close() }
        runCatching { peerConnection?.dispose() }
        peerConnection = null
        runCatching { localAudioTrack?.dispose() }
        localAudioTrack = null
        runCatching { audioSource?.dispose() }
        audioSource = null
        runCatching { factory?.dispose() }
        factory = null
        abandonAudioFocus()
        runCatching {
            audioManager?.isSpeakerphoneOn = previousSpeakerphone
            audioManager?.mode = previousAudioMode
        }
    }

    private var focusRequest: android.media.AudioFocusRequest? = null
    private val focusListener = android.media.AudioManager.OnAudioFocusChangeListener { change ->
        // ضياع التركيز (مكالمة تانية، مساعد صوتي) معناه نسكت فورًا.
        if (change == android.media.AudioManager.AUDIOFOCUS_LOSS ||
            change == android.media.AudioManager.AUDIOFOCUS_LOSS_TRANSIENT
        ) {
            runCatching { audioManager?.isSpeakerphoneOn = previousSpeakerphone }
        }
    }

    private fun requestAudioFocus() {
        val am = audioManager ?: return
        runCatching {
            if (android.os.Build.VERSION.SDK_INT >= 26) {
                val request = android.media.AudioFocusRequest.Builder(
                    android.media.AudioManager.AUDIOFOCUS_GAIN_TRANSIENT
                )
                    .setAudioAttributes(
                        android.media.AudioAttributes.Builder()
                            .setUsage(android.media.AudioAttributes.USAGE_VOICE_COMMUNICATION)
                            .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build()
                    )
                    .setWillPauseWhenDucked(false)
                    .setOnAudioFocusChangeListener(focusListener)
                    .build()
                focusRequest = request
                val granted = am.requestAudioFocus(request)
                android.util.Log.i("WebRtcAudio", "audio focus granted=$granted")
            } else {
                @Suppress("DEPRECATION")
                val granted = am.requestAudioFocus(
                    focusListener,
                    AudioManager.STREAM_VOICE_CALL,
                    AudioManager.AUDIOFOCUS_GAIN_TRANSIENT
                )
                android.util.Log.i("WebRtcAudio", "audio focus granted=$granted")
            }
        }
    }

    private fun abandonAudioFocus() {
        val am = audioManager ?: return
        runCatching {
            if (android.os.Build.VERSION.SDK_INT >= 26) {
                focusRequest?.let { am.abandonAudioFocusRequest(it) }
            } else {
                @Suppress("DEPRECATION")
                am.abandonAudioFocus(focusListener)
            }
            focusRequest = null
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

        private fun ensureFactoryInitialized(context: Context) {
            if (initialized.compareAndSet(false, true)) {
                PeerConnectionFactory.initialize(
                    PeerConnectionFactory.InitializationOptions.builder(context.applicationContext)
                        .setEnableInternalTracer(false)
                        .createInitializationOptions()
                )
            }
        }
    }
}
