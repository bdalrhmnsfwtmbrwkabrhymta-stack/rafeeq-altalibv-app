package com.hawas.study.rafid

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import io.github.motalim_ai.zajil.engine.Downloads
import io.github.motalim_ai.zajil.engine.Listener
import io.github.motalim_ai.zajil.engine.Problem

/**
 * إثبات جسر زاجِل على جهاز: هل مكتبة Rust بتتحمّل، وهل روابط UniFFI اللي
 * اتولّدت بتطابقها، وهل المحرك بيتبني فعلًا من Kotlin؟
 *
 * ده أول دليل مطلوب قبل أي كلام عن نقل المحرك: من غيره كل حاجة تخمين.
 * الاختبار مابينزّلش من الإنترنت ولا من يوتيوب — بيثبت الجسر فقط.
 */
private class RecordingListener : Listener {
    @Volatile var finishedBytes: Long = -1L
    @Volatile var failure: String? = null

    override fun started(id: Long, file: String, stateFile: String, total: ULong?, from: ULong) {}
    override fun progress(id: Long, done: ULong, total: ULong?) {}
    override fun finished(id: Long, file: String, bytes: ULong) {
        finishedBytes = bytes.toLong()
    }
    override fun paused(id: Long, stateFile: String?) {}
    override fun failed(id: Long, problem: Problem, detail: String, stateFile: String?) {
        failure = "$problem: $detail"
    }
}

@RunWith(AndroidJUnit4::class)
class ZajilBridgeProofTest {

    @Test
    fun engineLoadsAndStarts() {
        val listener = RecordingListener()
        val downloads = Downloads(listener)
        assertNotNull(downloads)
        println("ZAJIL_PROOF: engine constructed on this device")
    }
}
