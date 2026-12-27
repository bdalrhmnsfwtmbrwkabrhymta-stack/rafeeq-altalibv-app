package com.example.domain.call

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.util.Log
import kotlin.math.PI
import kotlin.math.min
import kotlin.math.sin

/**
 * نغمة رنين (ringback) للمتصل — **متولّدة في الكود**.
 *
 * مفيش ملف صوتي في التطبيق ومفيش حاجة منزّلة من النت، فمفيش أي التزام ترخيص:
 * النغمة بتتحسب رياضيًا على الجهاز وقت التشغيل.
 *
 * الشكل: نغمة مزدوجة ٤٤٠ + ٤٨٠ هرتز (زي نغمة الشبكة)، ٢ ثانية صوت و٤ ثواني
 * سكوت، بتتكرر لحد ما توقف. البداية والنهاية فيهم fade ١٠ms عشان مفيش طقطقة.
 *
 * الاستخدام: [start] أول ما المتصل يبدأ، و[stop] عند الرد أو الرفض أو الفشل
 * أو الإنهاء أو لما الشاشة تقول «مش قادر أوصل».
 */
object CallRingback {

    private const val TAG = "CallRingback"
    private const val RATE = 8_000
    private const val ON_MS = 2_000
    private const val OFF_MS = 4_000
    private const val AMPLITUDE = 0.16

    @Volatile
    private var running = false

    private var worker: Thread? = null

    val isPlaying: Boolean get() = running

    @Synchronized
    fun start() {
        if (running) return
        running = true
        worker = Thread({ loop() }, "call-ringback").also {
            it.isDaemon = true
            it.start()
        }
        Log.i(TAG, "ringback start")
    }

    @Synchronized
    fun stop() {
        if (!running && worker == null) return
        running = false
        worker?.interrupt()
        worker = null
        Log.i(TAG, "ringback stop")
    }

    /** نغمة واحدة: ٢ ثانية من ٤٤٠+٤٨٠ هرتز مع fade في الطرفين. */
    private fun buildTone(): ShortArray {
        val frames = RATE * ON_MS / 1000
        val fade = (RATE * 0.01).toInt().coerceAtLeast(1)
        val out = ShortArray(frames)
        for (i in 0 until frames) {
            val t = i.toDouble() / RATE
            val wave = (sin(2.0 * PI * 440.0 * t) + sin(2.0 * PI * 480.0 * t)) / 2.0
            val edge = min(i, frames - 1 - i).toDouble() / fade
            val gain = if (edge < 1.0) edge else 1.0
            out[i] = (wave * gain * AMPLITUDE * Short.MAX_VALUE).toInt().toShort()
        }
        return out
    }

    private fun loop() {
        var track: AudioTrack? = null
        try {
            val tone = buildTone()
            val at = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION_SIGNALLING)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(RATE)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setBufferSizeInBytes(tone.size * 2 * 2)
                .setTransferMode(AudioTrack.MODE_STATIC)
                .build()
            track = at
            at.write(tone, 0, tone.size)
            while (running) {
                // في MODE_STATIC أي play بعد stop بيبدأ من أول العينة تاني.
                runCatching { at.stop() }
                at.play()
                Thread.sleep(ON_MS.toLong())
                if (!running) break
                runCatching { at.stop() }
                Thread.sleep(OFF_MS.toLong())
            }
        } catch (ie: InterruptedException) {
            Log.i(TAG, "ringback interrupted")
        } catch (t: Throwable) {
            Log.w(TAG, "ringback failed: ${t.message}")
        } finally {
            running = false
            runCatching { track?.stop() }
            runCatching { track?.release() }
        }
    }
}
