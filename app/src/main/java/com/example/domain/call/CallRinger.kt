package com.example.domain.call

import android.content.Context
import android.media.AudioAttributes
import android.media.Ringtone
import android.media.RingtoneManager
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

/**
 * رنة واحدة للمكالمة، مشتركة بين خدمة المكالمة (بوش / التطبيق مقفول)
 * وشاشة المكالمة جوه التطبيق. اللي يبدأ الأول هو اللي بيرن، والتاني بيعدّي.
 */
object CallRinger {

    const val OWNER_SERVICE = "service"
    const val OWNER_IN_APP = "in_app"

    private var ringtone: Ringtone? = null
    private var vibrator: Vibrator? = null
    private var owner: String? = null
    private var ringback: Ringtone? = null

    @Synchronized
    fun start(context: Context, requester: String): Boolean {
        if (ringtone != null) return owner == requester
        // رنة شغالة فعلًا: منعملش رنة تانية فوقها. رنة ساكتة أو ميتة: بنشيلها ونبدأ واحدة جديدة
        val existing = ringtone
        if (existing != null && runCatching { existing.isPlaying }.getOrDefault(false)) return true
        runCatching { existing?.stop() }
        ringtone = null
        val app = context.applicationContext
        runCatching {
            val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            ringtone = RingtoneManager.getRingtone(app, uri)?.apply {
                audioAttributes = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
                if (Build.VERSION.SDK_INT >= 28) isLooping = true
                play()
            }
        }
        runCatching {
            val v = if (Build.VERSION.SDK_INT >= 31) {
                (app.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)
                    ?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                app.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
            val pattern = longArrayOf(0L, 1_000L, 1_000L)
            if (v != null) {
                if (Build.VERSION.SDK_INT >= 26) {
                    v.vibrate(VibrationEffect.createWaveform(pattern, 0))
                } else {
                    @Suppress("DEPRECATION")
                    v.vibrate(pattern, 0)
                }
            }
            vibrator = v
        }
        owner = requester
        return true
    }

    /** نغمة رنين للمتصل لحاد ما يرد، مفصولة عن رنة المتصل بيه. */
    @Synchronized
    fun startRingback(context: Context) {
        if (ringback != null) return
        val app = context.applicationContext
        runCatching {
            val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            ringback = RingtoneManager.getRingtone(app, uri)?.apply {
                audioAttributes = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION_SIGNALLING)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
                if (Build.VERSION.SDK_INT >= 28) isLooping = true
                play()
            }
        }
    }

    @Synchronized
    fun stopRingback() {
        runCatching { ringback?.stop() }
        ringback = null
    }

    @Synchronized
    fun stop(requester: String? = null) {
        if (requester != null && owner != null && owner != requester) return
        // الرنة والرنة الراجعة بيتقفلوا مع بعض: نداء واحد يسكّت كل حاجة
        runCatching { ringback?.stop() }
        ringback = null
        runCatching { ringtone?.stop() }
        ringtone = null
        runCatching { vibrator?.cancel() }
        vibrator = null
        owner = null
    }

    @Synchronized
    fun isRinging(): Boolean = ringtone != null
}
