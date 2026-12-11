package com.hawas.study.rafid.worker

import android.media.MediaExtractor
import android.media.MediaFormat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.nio.ByteBuffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * إثبات الدمج الداخلي على الجهاز نفسه، بلا يوتيوب وبلا شبكة:
 * بناخد صورة منفصلة (mp4 بلا صوت) وصوت منفصل (m4a)، بندمجهم بدالة
 * التطبيق نفسها (MediaExtractor + MediaMuxer)، وبعدين بنقرا الملف
 * الناتج ونتأكد إن فيه مسار صورة ومسار صوت وعينات مكتوبة في الاتنين.
 * الاختبار ده هو اللي بيثبت إن الفيديو الطويل مابقاش محتاج ffmpeg.
 */
@RunWith(AndroidJUnit4::class)
class MuxTracksMergeTest {

    @Test
    fun pictureAndSoundAreJoinedByTheInAppMuxer() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val dir = File(instrumentation.targetContext.cacheDir, "mux-test").apply { mkdirs() }
        val picture = File(dir, "picture.mp4")
        val sound = File(dir, "sound.m4a")
        copyAsset(instrumentation.context, "mux_picture.mp4", picture)
        copyAsset(instrumentation.context, "mux_sound.m4a", sound)
        val joined = File(dir, "joined.mp4")
        if (joined.exists()) joined.delete()

        val ok = SerialFFmpegMuxerWorker.muxTracks(
            primaryMediaFile = picture,
            secondaryAudioFile = sound,
            outputFile = joined,
            audioOnly = false
        )
        assertTrue("muxTracks returned false", ok)
        assertTrue("joined file missing or empty", joined.exists() && joined.length() > 0L)

        var videoTracks = 0
        var audioTracks = 0
        var videoSamples = 0
        var audioSamples = 0
        var videoLastUs = 0L
        var audioLastUs = 0L
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(joined.absolutePath)
            for (track in 0 until extractor.trackCount) {
                val mime = extractor.getTrackFormat(track).getString(MediaFormat.KEY_MIME).orEmpty()
                val isVideo = mime.startsWith("video/")
                val isAudio = mime.startsWith("audio/")
                if (!isVideo && !isAudio) continue
                extractor.selectTrack(track)
                val buffer = ByteBuffer.allocate(512 * 1024)
                while (true) {
                    val size = extractor.readSampleData(buffer, 0)
                    if (size < 0) break
                    if (isVideo) {
                        videoSamples++
                        videoLastUs = extractor.sampleTime
                    } else {
                        audioSamples++
                        audioLastUs = extractor.sampleTime
                    }
                    extractor.advance()
                }
                extractor.unselectTrack(track)
                if (isVideo) videoTracks++ else audioTracks++
            }
        } finally {
            runCatching { extractor.release() }
        }

        println(
            "MUXTEST joined=${joined.length()} bytes tracks video=$videoTracks audio=$audioTracks " +
                "samples video=$videoSamples audio=$audioSamples lastUs video=$videoLastUs audio=$audioLastUs"
        )

        assertEquals("one video track", 1, videoTracks)
        assertEquals("one audio track", 1, audioTracks)
        assertTrue("no video samples written", videoSamples > 0)
        assertTrue("no audio samples written", audioSamples > 0)
        // الملفين الأصليين ٦ ثواني، فآخر عينة لازم تكون قريبة من ٦ ثواني في الاتنين.
        assertTrue("video timeline wrong: $videoLastUs", videoLastUs > 5_000_000L)
        assertTrue("audio timeline wrong: $audioLastUs", audioLastUs > 5_000_000L)
    }

    private fun copyAsset(context: android.content.Context, name: String, to: File) {
        context.assets.open(name).use { input ->
            to.outputStream().use { output -> input.copyTo(output) }
        }
    }
}
