package com.hawas.study.rafid

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.motalim_ai.zajil.engine.Downloads
import io.github.motalim_ai.zajil.engine.Listener
import io.github.motalim_ai.zajil.engine.Problem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

/**
 * إثبات النقل الطويل على جهاز: ٥٠ ميجابايت من سيرفر زاجِل المحلي، بتجزئة
 * متعددة الاتصالات، مع مطابقة SHA-256، ثم إثبات أن الاستئناف بيكمّل من
 * البايت اللي وقف عنده مش من الصفر.
 *
 * الرابط والبصمة بييجوا من arguments الـinstrumentation (zajilUrl وzajilSha)،
 * والسيرفر بيشتغل على مضيف الـrunner وبيتوصّل بـadb reverse.
 */
private class ProofListener : Listener {
    val finished = CountDownLatch(1)
    val paused = CountDownLatch(1)
    @Volatile var finishedFile: String? = null
    @Volatile var finishedBytes: Long = 0
    @Volatile var failure: String? = null
    @Volatile var stateFile: String? = null
    @Volatile var resumedFrom: Long = -1
    val highestDone = AtomicLong(0)

    override fun started(id: Long, file: String, stateFile: String, total: ULong?, from: ULong) {
        this.stateFile = stateFile
        resumedFrom = from.toLong()
    }

    override fun progress(id: Long, done: ULong, total: ULong?) {
        val d = done.toLong()
        highestDone.updateAndGet { if (d > it) d else it }
    }

    override fun finished(id: Long, file: String, bytes: ULong) {
        finishedFile = file
        finishedBytes = bytes.toLong()
        finished.countDown()
    }

    override fun paused(id: Long, stateFile: String?) {
        if (stateFile != null) this.stateFile = stateFile
        paused.countDown()
    }

    override fun failed(id: Long, problem: Problem, detail: String, stateFile: String?) {
        failure = "$problem: $detail"
        if (stateFile != null) this.stateFile = stateFile
        finished.countDown()
    }
}

@RunWith(AndroidJUnit4::class)
class ZajilTransferProofTest {

    private fun sha256(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(1 shl 16)
            while (true) {
                val n = input.read(buf)
                if (n <= 0) break
                md.update(buf, 0, n)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    private fun args() = InstrumentationRegistry.getArguments()
    private fun context() = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun longDownloadCompletesAndResumeContinues() {
        val url = args().getString("zajilUrl")
        val expectedSha = args().getString("zajilSha")
        assertTrue("zajilUrl argument is missing", !url.isNullOrBlank())
        assertTrue("zajilSha argument is missing", !expectedSha.isNullOrBlank())

        val dir = File(context().cacheDir, "zajil-proof").apply {
            deleteRecursively()
            mkdirs()
        }

        // 1) تحميل كامل ٥٠ ميجا ومطابقة البصمة.
        val first = ProofListener()
        val downloads = Downloads(first)
        downloads.start(1L, url!!, dir.absolutePath)
        assertTrue("the download did not finish within 10 minutes", first.finished.await(10, TimeUnit.MINUTES))
        assertEquals("the engine reported a failure: ${first.failure}", null, first.failure)
        val file = File(first.finishedFile!!)
        assertTrue("the finished file does not exist: ${file.absolutePath}", file.exists())
        assertEquals("finished size differs from what the engine reported", first.finishedBytes, file.length())
        assertEquals("SHA-256 of the downloaded file does not match the server's", expectedSha, sha256(file))
        println("ZAJIL_TRANSFER: completed ${file.length()} bytes sha256=$expectedSha")

        // 2) استئناف: نبدأ تاني، نوقف في النص، ونكمّل — لازم `from` يكون > 0.
        val second = ProofListener()
        val dl2 = Downloads(second)
        val dir2 = File(context().cacheDir, "zajil-resume").apply {
            deleteRecursively()
            mkdirs()
        }
        dl2.start(2L, url, dir2.absolutePath)
        // نستنى لما يوصل ٤ ميجا على الأقل، وبعدين نوقف.
        val deadline = System.currentTimeMillis() + 3 * 60_000
        while (System.currentTimeMillis() < deadline && second.highestDone.get() < 4L * 1024 * 1024) {
            Thread.sleep(200)
        }
        assertTrue("the download never reached 4 MB before pausing", second.highestDone.get() >= 4L * 1024 * 1024)
        dl2.pause(2L)
        assertTrue("pause did not settle", second.paused.await(2, TimeUnit.MINUTES))
        val state = second.stateFile
        assertTrue("no state file after pausing", !state.isNullOrBlank())

        val third = ProofListener()
        val dl3 = Downloads(third)
        dl3.resume(2L, state!!)
        assertTrue("the resume did not finish", third.finished.await(10, TimeUnit.MINUTES))
        assertEquals("the resumed download failed: ${third.failure}", null, third.failure)
        assertTrue("the resume started over from byte 0", third.resumedFrom > 0)
        val resumed = File(third.finishedFile!!)
        assertEquals("SHA-256 after resume does not match", expectedSha, sha256(resumed))
        println("ZAJIL_RESUME: continued from ${third.resumedFrom} bytes and finished with the same sha256")
    }
}
