package com.example.domain.voice

import android.content.Context
import android.content.res.AssetFileDescriptor
import android.media.MediaPlayer
import java.security.MessageDigest

/**
 * صوت إنجليزي شايله التطبيق جواه.
 *
 * ليه: صوت أندرويد (TTS) محتاج صوت إنجليزي متثبت على الجهاز. لو الجهاز مفيهوش،
 * مفيش نطق خالص. الملفات دي بتتولد وقت البناء (tools/gen_english_audio.py) وبتتحط في
 * assets/english، فالجملة بتتنطق من ملف جوه التطبيق مهما كان الجهاز.
 *
 * القاعدة: الملف لو موجود، هو المصدر الأول. لو مش موجود، الدالة بترجع false
 * وبس، وصاحب النداء بيرجع لصوت الجهاز. مفيش استثناء بيطلع من هنا.
 */
object EnglishBundledVoice {

    private const val ASSET_DIR = "english"
    private var player: MediaPlayer? = null
    private var descriptor: AssetFileDescriptor? = null

    /** اسم الملف من النص: أول 16 حرف من SHA-1، نفس اللي بيعمله السكربت. */
    fun assetNameFor(text: String): String {
        val digest = MessageDigest.getInstance("SHA-1").digest(text.trim().toByteArray(Charsets.UTF_8))
        val hex = StringBuilder()
        for (b in digest) hex.append(String.format("%02x", b))
        return "$ASSET_DIR/${hex.substring(0, 16)}.ogg"
    }

    /**
     * يشغّل الملف لو موجود. true يعني الصوت بيتنطق من الملف، false يعني مفيش ملف.
     * [speed] أقل من 1 بيبطّأ نفس الملف بدل ما نولّد نسخة تانية منه.
     */
    fun play(context: Context, text: String, speed: Float = 1.0f): Boolean {
        val key = text.trim()
        if (key.isEmpty()) return false
        stop()
        val afd = try {
            context.assets.openFd(assetNameFor(key))
        } catch (missing: Exception) {
            return false
        }
        val mp = MediaPlayer()
        return try {
            mp.setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
            mp.prepare()
            if (speed != 1.0f) {
                // ببطّأ الملف من غير ما أغيّر نبرة الصوت، ومن غير نسخة تانية على القرص
                runCatching { mp.playbackParams = mp.playbackParams.setSpeed(speed) }
            }
            mp.setOnCompletionListener { stop() }
            mp.start()
            player = mp
            descriptor = afd
            true
        } catch (failed: Exception) {
            runCatching { afd.close() }
            runCatching { mp.release() }
            player = null
            descriptor = null
            false
        }
    }

    /** يوقف اللي شغال. آمن لو مفيش حاجة. */
    fun stop() {
        val current = player
        player = null
        if (current != null) {
            runCatching { current.stop() }
            runCatching { current.release() }
        }
        val afd = descriptor
        descriptor = null
        if (afd != null) runCatching { afd.close() }
    }
}
