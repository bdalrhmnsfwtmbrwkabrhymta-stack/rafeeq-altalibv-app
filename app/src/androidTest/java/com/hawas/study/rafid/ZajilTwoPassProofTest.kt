package com.hawas.study.rafid

import android.media.MediaExtractor
import android.media.MediaFormat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.hawas.study.rafid.worker.SerialFFmpegMuxerWorker
import com.hawas.study.rafid.worker.ZajilTransfer
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * إثبات المسار ذي التمريرتين كما هو في التطبيق: الصورة عبر محرك زاجِل لملف،
 * والصوت عبر محرك زاجِل لملف تاني، وبعدين دمجنا إحنا (MediaMuxer)، والنتيجة
 * فيها مسار صورة ومسار صوت. الملفان حقيقيان (mp4 وm4a) من سيرفر الاختبار.
 *
 * ده أقرب دليل ممكن على المحاكي لمسار يوتيوب؛ الفرق الوحيد الباقي هو روابط
 * يوتيوب نفسها، واللي بتتجرّب على جهاز المستخدم.
 */
@RunWith(AndroidJUnit4::class)
class ZajilTwoPassProofTest {

    private fun context() = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun bothPassesThroughZajilThenOurMuxer() {
        val base = InstrumentationRegistry.getArguments().getString("zajilBase")
        assertTrue("zajilBase argument is missing", !base.isNullOrBlank())
        val root = File(context().cacheDir, "zajil-2pass").apply {
            deleteRecursively()
            mkdirs()
        }
        val videoDir = File(root, "video").apply { mkdirs() }
        val audioDir = File(root, "audio").apply { mkdirs() }
        val transfer = ZajilTransfer(context())

        val video = transfer.download(
            id = 11L,
            url = "${base!!.trimEnd('/')}/video.mp4",
            headers = emptyMap(),
            dir = videoDir,
            onProgress = { _, _ -> },
            isPausedOrCanceled = { false }
        )
        assertTrue("video pass produced nothing", video.exists() && video.length() > 0L)

        val audio = transfer.download(
            id = 12L,
            url = "${base.trimEnd('/')}/audio.m4a",
            headers = emptyMap(),
            dir = audioDir,
            onProgress = { _, _ -> },
            isPausedOrCanceled = { false }
        )
        assertTrue("audio pass produced nothing", audio.exists() && audio.length() > 0L)

        val merged = File(root, "merged.mp4")
        val ok = SerialFFmpegMuxerWorker.muxTracks(
            primaryMediaFile = video,
            secondaryAudioFile = audio,
            outputFile = merged,
            audioOnly = false
        )
        assertTrue("our muxer refused the two Zajil transfers", ok)
        assertTrue("merged file is empty", merged.exists() && merged.length() > 0L)

        val extractor = MediaExtractor().apply { setDataSource(merged.absolutePath) }
        var hasVideo = false
        var hasAudio = false
        try {
            for (i in 0 until extractor.trackCount) {
                val mime = extractor.getTrackFormat(i).getString(MediaFormat.KEY_MIME).orEmpty()
                if (mime.startsWith("video/")) hasVideo = true
                if (mime.startsWith("audio/")) hasAudio = true
            }
        } finally {
            extractor.release()
        }
        assertTrue("the merged file has no video track", hasVideo)
        assertTrue("the merged file has no audio track", hasAudio)
        println("ZAJIL_TWO_PASS: video=${video.length()} audio=${audio.length()} merged=${merged.length()}")
    }
}
