package com.example.domain.dofaat

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.Build
import android.util.Base64
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private const val VOICE_TAG = "DofaatVoiceAudio"

/**
 * Low-bitrate AAC voice recorder (<= 60s, <= 800 KB Base64) and cached Base64 MediaPlayer
 * designed for Firestore-stored voice messages without Firebase Storage.
 */
class DofaatVoiceAudioManager(
    private val context: Context,
    private val scope: CoroutineScope
) {
    private var recorder: MediaRecorder? = null
    private var currentRecordingFile: File? = null
    private var recordingStartMillis: Long = 0L

    private var mediaPlayer: MediaPlayer? = null
    private var playbackProgressJob: Job? = null

    private val _playbackState = MutableStateFlow(VoicePlaybackUiState())
    val playbackState: StateFlow<VoicePlaybackUiState> = _playbackState.asStateFlow()

    private val audioCacheDir: File by lazy {
        File(context.cacheDir, "dofaat_voice_cache").apply { mkdirs() }
    }

    fun startRecording(onMaxDurationReached: () -> Unit): Result<Unit> {
        stopPlayback()
        cancelRecording()

        return try {
            val outFile = File(context.cacheDir, "dofaat_rec_${System.currentTimeMillis()}.m4a")
            val mr = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                MediaRecorder(context)
            } else {
                @Suppress("DEPRECATION")
                MediaRecorder()
            }

            mr.apply {
                setAudioSource(MediaRecorder.AudioSource.MIC)
                setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                setAudioChannels(1)
                setAudioSamplingRate(16000)
                setAudioEncodingBitRate(24000) // ~3 KB/s -> ~180 KB raw (~240 KB Base64) for full 60s
                setMaxDuration(DOFAAT_MAX_VOICE_DURATION_MS.toInt())
                setOutputFile(outFile.absolutePath)
                setOnInfoListener { _, what, _ ->
                    if (what == MediaRecorder.MEDIA_RECORDER_INFO_MAX_DURATION_REACHED) {
                        onMaxDurationReached()
                    }
                }
                prepare()
                start()
            }

            recorder = mr
            currentRecordingFile = outFile
            recordingStartMillis = System.currentTimeMillis()
            Result.success(Unit)
        } catch (e: Exception) {
            Log.e(VOICE_TAG, "Failed to start AAC recording", e)
            cancelRecording()
            Result.failure(
                IllegalStateException("تعذر تشغيل الميكروفون للتسجيل. تأكد من منح صلاحية الميكروفون وحاول مرة أخرى.")
            )
        }
    }

    suspend fun stopRecordingAndEncode(): Result<VoiceRecordingResult> = withContext(Dispatchers.IO) {
        val activeRecorder = recorder
        val outFile = currentRecordingFile
        val elapsedMs = (System.currentTimeMillis() - recordingStartMillis)
            .coerceIn(0L, DOFAAT_MAX_VOICE_DURATION_MS)

        recorder = null
        currentRecordingFile = null
        recordingStartMillis = 0L

        if (activeRecorder == null || outFile == null) {
            return@withContext Result.failure(IllegalStateException("لا يوجد تسجيل نشط حاليًا."))
        }

        try {
            runCatching { activeRecorder.stop() }
            runCatching { activeRecorder.reset() }
            runCatching { activeRecorder.release() }

            if (!outFile.exists() || outFile.length() == 0L) {
                runCatching { outFile.delete() }
                return@withContext Result.failure(IllegalStateException("التسجيل قصير جدًا أو فارغ، حاول مرة أخرى."))
            }

            if (elapsedMs < 350L) {
                runCatching { outFile.delete() }
                return@withContext Result.failure(IllegalStateException("التسجيل قصير جدًا، سجّل ثانية واحدة على الأقل."))
            }

            val rawBytes = outFile.readBytes()
            runCatching { outFile.delete() }

            val base64 = Base64.encodeToString(rawBytes, Base64.NO_WRAP)
            val encodedBytes = base64.toByteArray(Charsets.UTF_8).size
            if (encodedBytes > DOFAAT_MAX_MESSAGE_BYTES) {
                return@withContext Result.failure(
                    IllegalArgumentException(
                        "حجم الرسالة الصوتية (${encodedBytes / 1024} كيلوبايت) تجاوز الحد الأقصى (800 كيلوبايت). سجّل رسالة أقصر."
                    )
                )
            }

            Result.success(
                VoiceRecordingResult(
                    audioBase64 = base64,
                    durationMs = elapsedMs.coerceAtLeast(500L),
                    encodedBytes = encodedBytes
                )
            )
        } catch (e: Exception) {
            Log.e(VOICE_TAG, "Failed stopping/encoding AAC recording", e)
            runCatching { outFile.delete() }
            Result.failure(IllegalStateException("تعذر تجهيز الرسالة الصوتية. حاول التسجيل مرة أخرى."))
        }
    }

    fun cancelRecording() {
        val activeRecorder = recorder
        val outFile = currentRecordingFile
        recorder = null
        currentRecordingFile = null
        recordingStartMillis = 0L
        if (activeRecorder != null) {
            runCatching { activeRecorder.stop() }
            runCatching { activeRecorder.reset() }
            runCatching { activeRecorder.release() }
        }
        if (outFile != null) {
            runCatching { outFile.delete() }
        }
    }

    fun togglePlayback(messageId: String, audioBase64: String, fallbackDurationMs: Long) {
        val current = _playbackState.value
        if (current.playingMessageId == messageId && current.isPlaying) {
            stopPlayback()
            return
        }

        stopPlayback()
        scope.launch {
            try {
                val audioFile = withContext(Dispatchers.IO) {
                    val safeId = messageId.replace(Regex("[^a-zA-Z0-9_\\-]"), "_")
                    val cached = File(audioCacheDir, "$safeId.m4a")
                    if (!cached.exists() || cached.length() == 0L) {
                        val decoded = Base64.decode(audioBase64, Base64.DEFAULT)
                        cached.writeBytes(decoded)
                    }
                    cached
                }

                val player = MediaPlayer().apply {
                    setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build()
                    )
                    setDataSource(audioFile.absolutePath)
                    prepare()
                }
                mediaPlayer = player
                val totalMs = player.duration.toLong().takeIf { it > 0L } ?: fallbackDurationMs.coerceAtLeast(1000L)

                player.setOnCompletionListener {
                    stopPlayback()
                }
                player.setOnErrorListener { _, _, _ ->
                    _playbackState.value = VoicePlaybackUiState(errorMessage = "تعذر تشغيل الرسالة الصوتية.")
                    stopPlayback()
                    true
                }

                player.start()
                _playbackState.value = VoicePlaybackUiState(
                    playingMessageId = messageId,
                    isPlaying = true,
                    currentPositionMs = 0L,
                    totalDurationMs = totalMs
                )

                playbackProgressJob = scope.launch {
                    while (isActive) {
                        val activePlayer = mediaPlayer ?: break
                        val running = runCatching { activePlayer.isPlaying }.getOrDefault(false)
                        if (!running) break
                        val pos = runCatching { activePlayer.currentPosition.toLong() }.getOrDefault(0L)
                        _playbackState.value = _playbackState.value.copy(
                            currentPositionMs = pos.coerceAtMost(totalMs),
                            totalDurationMs = totalMs
                        )
                        delay(150L)
                    }
                }
            } catch (e: Exception) {
                Log.e(VOICE_TAG, "Voice playback failed for $messageId", e)
                _playbackState.value = VoicePlaybackUiState(errorMessage = "تعذر تشغيل الرسالة الصوتية.")
            }
        }
    }

    fun stopPlayback() {
        playbackProgressJob?.cancel()
        playbackProgressJob = null
        val player = mediaPlayer
        mediaPlayer = null
        if (player != null) {
            runCatching {
                if (player.isPlaying) player.stop()
            }
            runCatching { player.release() }
        }
        _playbackState.value = VoicePlaybackUiState()
    }

    fun releaseAll() {
        cancelRecording()
        stopPlayback()
    }
}
