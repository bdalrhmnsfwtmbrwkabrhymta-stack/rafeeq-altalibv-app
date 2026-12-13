package com.hawas.study.rafid.worker

import android.content.Context
import android.util.Log
import io.github.motalim_ai.zajil.engine.Downloads
import io.github.motalim_ai.zajil.engine.Listener
import io.github.motalim_ai.zajil.engine.Problem
import io.github.motalim_ai.zajil.engine.Tuning
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.coroutines.cancellation.CancellationException

/**
 * نقل الملف عبر محرك زاجِل بدل محركنا.
 *
 * ده الجزء اللي بنى عليه كل حاجة: زاجِل بيعمل التحميل على اتصالات متعددة،
 * وبيكتب ملف حالة يقدر يكمّل منه، فالتوقف مش بيرجع من الصفر. إحنا بناخد منه
 * النقل فقط؛ الاستخلاص (yt-dlp) لسه عندنا زي ما هو، لأن ده اللي بيشتغل على
 * جهاز المستخدم فعلًا.
 *
 * لسه على فرع الإثبات: كود زاجِل نفسه مش في المستودع، بيتنسخ وقت البناء.
 */
class ZajilTransfer(private val context: Context) {

    companion object {
        private const val TAG = "ZajilTransfer"

        /**
         * مفتاح التشغيل. شغّال افتراضيًا على فرع الإثبات عشان المشي يقدر
         * يقيسه؛ وأي تحميل يفشل فيه بيرجع للمحرك القديم في نفس المحاولة.
         */
        @Volatile
        var enabled: Boolean = true

        /**
         * مراقبة التوقف: زاجِل بيسيب الاتصال مفتوح من غير ما يبعت بايتات،
         * والمستخدم بيشوف «0 كيلو/ث» لساعات. القديم كان مستني لحد 6 ساعات
         * (سقف عملي) فمكانش فيه أي إشارة. دلوقتي لو مفيش تقدّم خالص بنوقف
         * النقل ونرمي استثناء، والمسار اللي فوق بيرجع لمحركنا اللي عنده
         * watchdog بتاعه.
         */
        private const val FIRST_BYTE_GRACE_MS = 45_000L
        private const val STALL_AFTER_BYTES_MS = 20_000L

        fun isEnabled(): Boolean = enabled

        /** زاجِل بياخد User-Agent وCookies وReferer فقط، مش أي هيدر. */
        private fun tuningFrom(headers: Map<String, String>): Tuning {
            val ua = headers.entries.firstOrNull { it.key.equals("User-Agent", true) }?.value
            val cookie = headers.entries.firstOrNull { it.key.equals("Cookie", true) }?.value
            val referer = headers.entries.firstOrNull { it.key.equals("Referer", true) }?.value
            return Tuning(
                name = null,
                userAgent = ua,
                connections = null,
                requestSize = null,
                cookies = cookie,
                cookieUrl = null,
                referrer = referer
            )
        }
    }

    private inner class Bridge(
        private val onProgress: (Long, Long) -> Unit,
        private val onFailure: (String) -> Unit
    ) : Listener {
        val finished = CountDownLatch(1)
        val paused = CountDownLatch(1)
        @Volatile var file: File? = null
        @Volatile var stateFile: String? = null
        @Volatile var failure: String? = null
        @Volatile var total: Long = 0L
        @Volatile var lastDone: Long = 0L
        @Volatile var lastProgressAt: Long = System.currentTimeMillis()

        override fun started(id: Long, file: String, stateFile: String, total: ULong?, from: ULong) {
            this.file = File(file)
            this.stateFile = stateFile
            this.lastProgressAt = System.currentTimeMillis()
            if (total != null) this.total = total.toLong()
        }

        override fun progress(id: Long, done: ULong, total: ULong?) {
            if (total != null && total.toLong() > 0L) this.total = total.toLong()
            this.lastDone = done.toLong()
            this.lastProgressAt = System.currentTimeMillis()
            onProgress(done.toLong(), this.total)
        }

        override fun finished(id: Long, file: String, bytes: ULong) {
            this.file = File(file)
            finished.countDown()
        }

        override fun paused(id: Long, stateFile: String?) {
            if (stateFile != null) this.stateFile = stateFile
            paused.countDown()
        }

        override fun failed(id: Long, problem: Problem, detail: String, stateFile: String?) {
            if (stateFile != null) this.stateFile = stateFile
            failure = "$problem: $detail"
            onFailure(failure!!)
            finished.countDown()
        }
    }

    /**
     * ينزّل [url] جوّه [dir] ويرجّع الملف. بيوقف لو [isPausedOrCanceled]
     * رجعت true (بنطلب من زاجِل يوقف ونستنى تأكيده)، وساعتها بيرمي
     * CancellationException زي محركنا القديم بالظبط عشان المسار اللي فوق
     * يتعامل معاه بنفس الطريقة.
     */
    fun download(
        id: Long,
        url: String,
        headers: Map<String, String>,
        dir: File,
        onProgress: (done: Long, total: Long) -> Unit,
        isPausedOrCanceled: () -> Boolean
    ): File {
        dir.mkdirs()
        var bridge: Bridge? = null
        bridge = Bridge(
            onProgress = { done, total -> onProgress(done, total) },
            onFailure = { detail -> Log.w(TAG, "engine failed: $detail") }
        )
        val downloads: Downloads = Downloads(bridge)
        downloads.startTuned(id, url, dir.absolutePath, tuningFrom(headers))

        val deadline = System.currentTimeMillis() + 6L * 60L * 60L * 1000L // سقف عملي، مش مهلة
        while (true) {
            if (bridge.finished.await(1, TimeUnit.SECONDS)) break
            if (isPausedOrCanceled()) {
                downloads.pause(id)
                bridge.paused.await(30, TimeUnit.SECONDS)
                throw CancellationException("download paused by the user")
            }
            if (System.currentTimeMillis() > deadline) {
                downloads.pause(id)
                throw java.io.IOException("zajil transfer exceeded the practical time limit")
            }
            val idleMs = System.currentTimeMillis() - bridge.lastProgressAt
            val idleLimit = if (bridge.lastDone > 0L) STALL_AFTER_BYTES_MS else FIRST_BYTE_GRACE_MS
            if (idleMs > idleLimit) {
                runCatching { downloads.pause(id) }
                throw java.io.IOException(
                    "zajil transfer stalled: no progress for ${idleMs / 1000}s at ${bridge.lastDone} bytes"
                )
            }
        }

        val failure = bridge.failure
        if (failure != null) throw java.io.IOException("zajil transfer failed: $failure")
        val out = bridge.file
            ?: throw java.io.IOException("zajil transfer finished without a file")
        if (!out.exists() || out.length() <= 0L) {
            throw java.io.IOException("zajil transfer produced an empty file: ${out.absolutePath}")
        }
        // أثر صريح إن النقل حصل بمحرك زاجِل مش بمحركنا: بيتقرأ من logcat في
        // الاختبار، عشان «الوايرنج» يبقى مُثبتًا في وقت التشغيل لا في الكود بس.
        Log.i(TAG, "ZAJIL_TRANSFER_OK id=$id bytes=${out.length()} file=${out.name}")
        return out
    }
}
