package com.example

import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import java.io.File
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.hawas.study.dofaati.ui.screens.Lecture
import com.hawas.study.dofaati.ui.screens.LectureAudioTools
import com.hawas.study.dofaati.ui.screens.LectureAi
import com.hawas.study.dofaati.ui.screens.LectureStore
import com.hawas.study.dofaati.ui.screens.exportLecturePdf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** اختبارات الجهاز: أول واحد بيتأكد إن التطبيق اللي اتثبت هو التطبيق الصح. */
@RunWith(AndroidJUnit4::class)
class ExampleInstrumentedTest {
  @Test
  fun useAppContext() {
    val appContext = InstrumentationRegistry.getInstrumentation().targetContext
    assertEquals("com.aistudio.rafiqaltalib.app.tlzqbp", appContext.packageName)
  }
}

/**
 * اختبار حقيقي على جهاز/محاكي: بيبعت ملف صوت عربي حقيقي للموديل ويتأكد إن النص
 * اللي رجع فيه الجملة اللي اتقالت فعلًا، مش كلام عام ولا مختلق.
 *
 * الصوت مرفوع جوه الملف نفسه كـbase64 (٧ ثواني، جملة واحدة واضحة) عشان الاختبار
 * يفضل شغال من غير أي ملف خارجي. الجملة المنطوقة:
 * «الميتوكوندريا هي مصنع الطاقة في الخلية، وفيها بيحصل التنفس الخلوي اللي بينتج جزيئات الطاقة.»
 */
@RunWith(AndroidJUnit4::class)
class LectureTranscribeRealTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

    // ملف داخلي (filesDir) عشان نقدر نقراه بـadb shell run-as بعد الاختبار
    private val reportFile: File
        get() = File(context.filesDir, "instr_report.txt")

    /** بيطبع السطر وبيكتبه في ملف على الجهاز عشان أقدر أقرا النص الحقيقي بعد الاختبار. */
    private fun report(line: String) {
        android.util.Log.i("INSTR", line)
        runCatching { reportFile.appendText(line + "\n") }
    }

    private fun spokenAudio(): ByteArray =
        android.util.Base64.decode(AUDIO_B64, android.util.Base64.NO_WRAP)

    @Test
    fun realArabicAudioIsTranscribedFaithfully() = runBlocking {
        report("TEST>>> realArabicAudioIsTranscribedFaithfully")
        val result = LectureAi(context).transcribe(
            spokenAudio(), "audio/mp4", "أدق", "اختبار الميتوكوندريا", "أحياء"
        )
        val text = result.getOrNull()
        report("TRANSCRIPT>>> " + (text ?: ("FAILED: " + result.exceptionOrNull()?.message)))
        assertNotNull("التفريغ رجع فشل: " + result.exceptionOrNull()?.message, text)
        val squashed = text!!.replace(" ", "")
        assertTrue("النص مش فيه «الميتوكوندريا»: $text", squashed.contains("ميتوكوندريا"))
        assertTrue("النص مش فيه «الطاقة»: $text", squashed.contains("الطاقة"))
    }

    @Test
    fun corruptAudioFailsInsteadOfInventingText() = runBlocking {
        report("TEST>>> corruptAudioFailsInsteadOfInventingText")
        val junk = ByteArray(8192) { i -> ((i * 31) and 0xFF).toByte() }
        val result = LectureAi(context).transcribe(junk, "audio/mp4", "أدق", "تالف", "أحياء")
        val text = result.getOrNull()
        report("CORRUPT>>> failure=" + result.isFailure + " text=" + (text ?: result.exceptionOrNull()?.message))
        val invented = (text ?: "").replace("[غير واضح]", "").trim()
        assertTrue("ملف تالف رجّع نص طويل كأنه تفريغ: $text", result.isFailure || invented.length < 80)
    }

    @Test
    fun toolRunsOnTheRealTranscript() = runBlocking {
        report("TEST>>> toolRunsOnTheRealTranscript")
        val ai = LectureAi(context)
        val transcript = ai.transcribe(spokenAudio(), "audio/mp4", "أدق", "اختبار", "أحياء").getOrNull()
        assertNotNull("مفيش نص أتفره عشان الأدوات تشتغل عليه", transcript)
        val summary = ai.tool("ملخص", transcript!!)
        val out = summary.getOrNull()
        report("TOOL>>> " + (out ?: ("FAILED: " + summary.exceptionOrNull()?.message)))
        assertTrue("أداة الملخص رجعت فشل: " + summary.exceptionOrNull()?.message, summary.isSuccess)
        assertTrue("الملخص فاضي", !out.isNullOrBlank())
        assertTrue(
            "الملخص مش مبني على كلام المحاضرة: $out",
            out!!.contains("ميتوكوندريا") || out.contains("الطاقة") || out.contains("الخلية")
        )
    }

    @Test
    fun seedADemoLectureForTheUiWalk() {
        report("TEST>>> seedADemoLectureForTheUiWalk")
        val lecture = Lecture(
            id = "walk-demo",
            title = "محاضرة الاختبار",
            subject = "أحياء",
            mode = "أدق",
            transcript = "الميتوكوندريا هي مصنع الطاقة في الخلية، وفيها بيحصل التنفس الخلوي اللي بينتج جزيئات الطاقة.",
            createdAtMillis = System.currentTimeMillis()
        )
        LectureStore.save(context, lecture)
        val titles = LectureStore.list(context).map { it.title }
        report("SEED>>> " + titles.joinToString(" | "))
        assertTrue("المحاضرة التجريبية ماتحفظتش", titles.contains("محاضرة الاختبار"))
    }

    @Test
    fun generatedPdfOpensWithTheSameRendererTheViewerUses() {
        val lecture = Lecture(
            id = "pdf-test",
            title = "اختبار PDF",
            subject = "أحياء",
            mode = "أدق",
            transcript = "الميتوكوندريا هي مصنع الطاقة في الخلية.\nوفيها بيحصل التنفس الخلوي.",
            createdAtMillis = System.currentTimeMillis()
        )
        val file = exportLecturePdf(context, lecture)
        report("PDF>>> " + (file?.absolutePath ?: "null") + " size=" + (file?.length() ?: -1))
        assertNotNull("ملف الـPDF مااتعملش", file)
        assertTrue("ملف الـPDF فاضي", (file!!.length() > 800))
        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
            PdfRenderer(pfd).use { renderer ->
                assertTrue("عدد الصفحات صفر", renderer.pageCount >= 1)
                renderer.openPage(0).use { page ->
                    val bmp = Bitmap.createBitmap(page.width, page.height, Bitmap.Config.ARGB_8888)
                    page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    report("PDF>>> page0=" + page.width + "x" + page.height)
                }
            }
        }
    }
    @Test
    fun wavConversionAndCompressionProduceRealFiles() {
        report("TEST>>> wavConversionAndCompressionProduceRealFiles")
        val dir = File(context.cacheDir, "media-tools-test")
        dir.mkdirs()
        val src = File(dir, "src.m4a")
        src.writeBytes(spokenAudio())
        val wav = LectureAudioTools.toWav(src, dir)
        report("MEDIA>>> wav=" + (wav?.file?.length() ?: -1) + " from=" + (wav?.inputBytes ?: -1))
        assertNotNull("تحويل WAV فشل", wav)
        assertTrue("WAV صغير جدًا: " + wav!!.file.length(), wav.file.length() > 100_000L)
        val head = wav.file.readBytes().copyOfRange(0, 12).toString(Charsets.US_ASCII)
        assertTrue("الملف مش WAV سليم: " + head, head.startsWith("RIFF") && head.contains("WAVE"))
        val comp = LectureAudioTools.compress(wav.file, dir)
        report("MEDIA>>> compressed=" + (comp?.file?.length() ?: -1) + " from=" + (comp?.inputBytes ?: -1))
        assertNotNull("الضغط فشل", comp)
        assertTrue("الملف المضغوط مش أصغر", comp!!.file.length() < wav.file.length() / 2)
        // الملف المضغوط لازم يتقري بمستخرج الوسائط: مسار صوت + مدة قريبة من الأصل
        val extractor = android.media.MediaExtractor()
        extractor.setDataSource(comp.file.absolutePath)
        var audioTrack = -1
        var durationUs = 0L
        for (i in 0 until extractor.trackCount) {
            val f = extractor.getTrackFormat(i)
            val mime = f.getString(android.media.MediaFormat.KEY_MIME) ?: continue
            if (mime.startsWith("audio/")) {
                audioTrack = i
                durationUs = if (f.containsKey(android.media.MediaFormat.KEY_DURATION)) f.getLong(android.media.MediaFormat.KEY_DURATION) else 0L
                break
            }
        }
        extractor.release()
        report("MEDIA>>> compressed track=" + audioTrack + " durationMs=" + (durationUs / 1000))
        assertTrue("الملف المضغوط مش فيه مسار صوت", audioTrack >= 0)
        assertTrue("مدة الملف المضغوط غلط: " + durationUs, durationUs > 3_000_000L)
    }

    @Test
    fun noiseIsolationActuallyCleansTheRecording() {
        report("TEST>>> noiseIsolationActuallyCleansTheRecording")
        val dir = File(context.cacheDir, "noise-test")
        dir.mkdirs()
        val src = File(dir, "noise-src.m4a")
        src.writeBytes(spokenAudio())
        val clean = LectureAudioTools.cleanNoise(src, dir, strength = 1, fast = false)
        report(
            "NOISE>>> clean=" + (clean?.file?.length() ?: -1) +
                " from=" + (clean?.beforeBytes ?: -1) +
                " durationMs=" + (clean?.durationMs ?: -1) +
                " quieted=" + (clean?.quietedPercent ?: -1) +
                " waveBefore=" + (clean?.beforeWave?.size ?: -1) +
                " waveAfter=" + (clean?.afterWave?.size ?: -1)
        )
        assertNotNull("التنقية مارجّعتش ملف", clean)
        val out = clean!!.file
        assertTrue("ملف التنقية مش موجود", out.exists())
        assertTrue("ملف التنقية صغير جدًا: " + out.length(), out.length() > 50_000L)
        val head = out.readBytes().copyOfRange(0, 12).toString(Charsets.US_ASCII)
        assertTrue("الناتج مش WAV سليم: " + head, head.startsWith("RIFF") && head.contains("WAVE"))
        assertTrue("مفيش موجات للعرض", clean.beforeWave.isNotEmpty() && clean.afterWave.isNotEmpty())
        assertTrue("المدة غلط: " + clean.durationMs, clean.durationMs > 3_000L)
    }

    @Test
    fun toolsRefuseAJunkFileInsteadOfWritingFakeOutput() {
        report("TEST>>> toolsRefuseAJunkFileInsteadOfWritingFakeOutput")
        val dir = File(context.cacheDir, "media-tools-test")
        dir.mkdirs()
        val junk = File(dir, "junk.m4a")
        junk.writeBytes(ByteArray(4096) { i -> ((i * 13) and 0xFF).toByte() })
        val wav = LectureAudioTools.toWav(junk, dir)
        val comp = LectureAudioTools.compress(junk, dir)
        report("MEDIA>>> junk wav=" + (wav != null) + " compressed=" + (comp != null))
        assertTrue("ملف تالف رجّع WAV", wav == null)
        assertTrue("ملف تالف رجّع ملف مضغوط", comp == null)
    }
}

private const val AUDIO_B64 = "AAAAHGZ0eXBNNEEgAAACAE00QSBpc29taXNvMgAAAAhmcmVlAABSr21kYXTeAgBMYXZjNjIuMjguMTAzAAIwQA4BGCAHARggBwDkNS0Va2PX3m7cfpH1N1Ny61Mq8uapplaXvVAQmQyBhYIAgMOPJfVZACyDC606QICHUgDvDCBQUyGibCFn+j7//fvWB/r2K4FgYfjauv4tW97Xj1zAhmrQMSCw2GekaHCNDLlose+P7fLaVPFmlA8zaHx2WIYIRPrm0VhgodtxlCePLeLASUog5aX8vW8hdSdnrbxmP/nkssxeA0A3Iav8HVx8B+0svwePbzIT2XG8Dwu+LwjNvTx0h/E5V7rpvt/YeUJAb/o93gubZE30/+rs8EZYRrzsDXew9eRXNcIikYQx7jOLt7MEUmzMEMsCkLnf7fpujNmQnC2J0N+m8ZIDHCMkYv0x4o14ZVr+/geGQDIAPpl94vD5EfL/9s6gyGOxww+e25HOz8ZRu39Waogc97j9jvjYn2D7xxZxY7XV+owAHVFe6H6Q95sfnj0i44u79Jx+qvLgsOHYpCZjT0+6qYSZQhvG8hxnT3/DNs3fEVuK7ycE3Y/uyFWtAYAObYdGkX7Q/ePh2NHun/heleeuX5yUb+f1WmsDLnTfXeUIK/tiLNwdUUvBqQ1/ZfM/4vMndH1z+JrTpDxTRfQxAhP9qbR4m7qYYPhN65PFY4ON+85G4AEWVSCJ8pCdeLZ1XOnGSHWK1nt64RlXKWmTMEGRrfnbNVw8taAkCpUYxKGOYsBx0L1EgQMjkxomLCSheQhY7rAxVxkCDN5eoGBPpOL+3YpRAdTu1JKfA0oNpyReIxzonsFT/UrCCUGPnBmJElSqJLYLqlHwMIwQdpaQ+8WXszFRF0gfF3NDnY+6iIum6nsCewHH9mI4IrMcs6mUvQhr3e29/y4cuQAg9VmtXZNVcOCnWnxXqT0KXgj0gZwBHJuMWnSm/dN/X8/FffOPUfXNz88ceZ7/EltPP/+5H4+3f131fHnf/7ZP3779q+udfGO/aCPwATnbK+NTPNIifcClwHxdxS3eAABVO7Biihzk+kbnCKd8H7rT7A00asMP7P+Okxk793OQGPv+jeNVNvhs8WVC+K0WX7xdYcOuAgIPifO/+2QwEBCyeXnR/dj0YyyeH1jorABa+5U5bJiBg4SaWeR5L60JlbQZyAy+f4sQAXxSUycKBu+AdILqgJgAL0zuGUiEAB9km+HvLkyyTGWsgkCk9AchABpZGTELRxAAHS/stEFE8L1l8b1fkyAQaLLO76Np+/nP8eCZx8C8Axz0n3Xh1sccDyu0dRqcrhWqzBOg+t1CXB+G9C9B6sIBDTMh+KbsoETR95jz93ujtT6h8b3/WAuu4ftGtEfgKs7gyGKXTc0NP7OJ8k/wIjIv41jA7n4FJhOufSuSOjGecfFPxoLyXQyfDXTZU/FnPr/Op3RmIScTjzrkvI/sFuj7dYIwLGczQ3JPKWVqz3XReT3zQNBu49M8Y24aTE1KKoxVYAF/H1Gqzgdo1YIWVYp+fJbFckaillcBTPUIcJVxqEzPfhzWu+t631mfHt9onOaueE9k9T78+fv8+vIf+H/zhCZydW8Yzh0qkgIiJ+bkV/1/kXORWKmazFaBqQdoMAxlTPH93bFQzMUvhgGkdlFLGkw77y1WklpRvX7oc/mKapNPvxvpfvL2POLBzYB68GT1/z7ZP0/iAwCX7f+H5HrA/y+GOTHbZKEZDw02euCKmUcBSjUAVoJ6KE7x5+fr7e283/jvf6/bzlcO89ffjvK4zNZ1Pxz53Ab0PTS8c0cJZc2CgGMiJ0gYysoC8fWQDZaElLV7w3thEKZ2gNmweWyYfNmqjwGc+of80R0JAtFVQV5ss7Yl0nq3bTTsvhMFXfpe1aa47+qhS4WVYjVfz9dogHk+GN2w+aAAFv4+FF5O2EetN8Lb44f3/T9JMBcADfmcATw1CCAbSVzQ/vfHc/fxzdT/G/Was3q2ZnE6tm+JWpnQlBDfnWrlgYfkEmg2Bih4xh46n+bWsXJ8LFdQ/P7vijjROrG1jI3l/EJ+suzsoSMFzpu2+1a5hKnD7A0qFyRnwZ96FHafHhifnCYWkUPOn4y/bmbm9EyRuJ7VJX5Gq0AAdhyM8XUQ171AZ1t302FYGSGMORzxuA9N9ScBOjUIdnKwqZ/FfHzMTftx1rfq9XM+mvHj1LntdeOHHd7oc9Z0TF8lmlOAGAKxPLgRm0OT2WQ87Dug6BloNWtMKHYmq51ms7eLiVOgH5OviKG+pYJuDbNQlwmCrCZofTxGPAUiPDmz343fLw7dG68ZByhmpf2YwCWimY0aN37aJ2zM4Z/8ftv/PRoBnj14M/61i/x+z8ZAcAFSVQAoOxMUqCtmuve+N5Pv1v4+10+/z5tzfPO71nmfbU67zjwCN3jL9ysjLyOVDRg1/9+Cbs0+fIbpSn3chb94Q9DmEXyDTbmZ9Z4GJufhPzvQp0Z3fckwhMLsLed4shvf+GANcMV9iY1n9TL/DnF5v4Tibxhlz6eT+IAvjeKqNapU7fx/j0gYzEw4vN1cemr+HiZR/D+EPN5MKoHAARqbpoj7ZTk5ZrrTSs11ppM8/fdd+fVazWmuOdK1tzx69a4yq1vT80/jnXG1znz4rQVakSqLIiRI3jMxER7qIFAmDAAKgDAAMNjvvC1xMNmOnEjWxz+K3oAQ/n29PAmCLuy9gi6rHvxV0/cj4p0/i6ATMP9vY4DjEYt4Pa1U5OLJPjb1xgzX/R71xzhGOLh02IWq2ZaacWyd28RgPhdj/3P37wu25Np9rLFYZrYA21QSOG8u5BPtVWMzVWbdNRmgHH3nWhgFVXCxtdUP0dA6LNDUfCr1OP3qGeODZa7gpNTh82nAaTd2RsxdaX5RhOABYPUZhTNbXXqtXnPnfHn3leeb17M4fXdb5e2ZxvrPlmgBo5CfZ57/NMQZ5/Pr8+ljXPOIjrqLVtHyXXF3xaB26B8B8GfGQJLiup83uAcV5gAJwPR1j/lY3mZ6lPPeFk4Z/lb82gN6sZeHopbX7PlOlRdE099AAA6UB1m8xsZFn6uG8vghJfdydiAW7aWtbGphTlwBTFUEVNKRn0IhZrdshd63Hnny6q7631nu31Ofx8z/z//i7elilQE/PcarRSIzsTgutY4o8zBP0jYZRQoDKSXTH4UBk2P0N+6fcZhCJm3M4yAD4GdgToDj5oPckzZgHB7kB7n+Gw+0CyZgAAv6drkLmgy+ld25DK6ViBuulYgEAyYDswrPDHdYsLW62Eub0qObMeJkPDkD+Ho4AQybpsj1pFWWRcC7ac0rMd0nrn/aSqU7OzhrqX6vXpme+urAP7fbz7ffPLu9e9I37RiCAfxr15pWfhmzGSBHn3RSoQRtKgWqTuBcDnEAJ1GzxBxZPur0BcgJbH2jbwMtVPx5DM75mCOfIRZ1SrPGTB7IRtbjW/rmwTiACpGk3Bw9O4Cc9g0Iw+15WvEzjbCcTYu8P1zAZHk7srUUHh6UFPBK3QT7EplJnjyCHALucngQ3b8is5GF6KWg7/WjQyafGB6W0UT33I5ZwGIw6QVer5hQRsmoEaCVOOrJuDfeaxqoc3DcAVD1GWhyeKNCznJM6zJphea6avStbr1+PHfXCvP5lPQAzQV/v9UOZfPR9vNapeX9atUo8LciBYtUtt4psGTEM8t4B9NPhdQsC3esyDzS6Qe5SBGnywHX8wrD2VGMoTGJLRJvkT0jTgwXBBp4M/x0/Ky9Y1j+VP6SimAEgGv9ow7FINuZtgNvXZoH9meXAUQ1CCAXMxCkK9C/vt7d1q+/bWfX6U41U61rm85ziq5/Fddflt+B2tDSlXgd3EqGbu7XF8cH/CzBm5/4z5J9zwogXWQCOZoVvdvm+LlnV5kZGLDghWlOCdJ/h/YCkdbyQ64vwf62LRChSK2ysmkDx9MWoqp56BmCAweIUinPya6h5CoBwAFUVSjMUsaEzL3UzSqX5avuta74tOZW8+uJ88O3fV88egAAYkMJnxSDCE9aXTX6fgzHnQ+rL0bWw6D7k6SN6uN5wnQr74yJdbhUhJBb9IyMP4mpOBSfhQxsle5MAyPk7c/9w8Wgz4AAO36/nE6QwixsT61zwAAMwDUfhubejrJb6uUAAlOujllwAT6bstH5ZjhGqtpzqsx1rdaauq1fJ3x/iAD+nX4ErW43n6eP8TLq6n2nbv28cDgGfuXuiZDdjAtmvow6V1la7SWWTezQ5jpMNNcBLEDmlgMpuC9Gb6Ue/3Aw2mXD8wtrD7zxDYq4x/S9CXNeKs7wflBGmT3PuUkBZTJredGaAmXrzvSpy3RSyT2b3rzkUWrKcTHgMZIN8dRNSJ3FfLrDv7Sowxgx7d/+MmfdyyAeIS8NxjKhhZH5ZLkMjFu7uqle+6cxQAyfb9uVUVE3d5c9UEvLjk7Pd93rzu4BQJu2iftplEW2oy18+3nvOMr6qb18+xUA6/PkAE36tgBwGTmp9HsmWsfiGC0MbJ+yhAkZ3t9AO2FmAJ6bi6sXZeA6YFpoOrdj3NWpuuSaF9PetzYbrE/ngZ6tCiLBYqnC8TVnL14a+fqIFNNwQm1aRYSNCgDU5oVdcMcj7zXb9Eny1h+3wgzhBTAVmAxWQjQMTRSWriIlXaYvBb7iMVRAQMrv7rOPg8+jELgHCWAs6PQLt0wyiy+TXxVDt6Z5RuG+P+ngdHRA3qRGgFg102xmxRGocAFe9QAssoIETaIQ6ERq2vGt8aua5nmc8PW12yuLeLc/j6/0vfYA28HADs0Cglr2G3X/3vlQ7Z64OTnOT7bH/Wh9prNCIsYVpDVnd6TJD7SWNLDU9qjf4UF6e7eYsmWafjgU3xYryxwesyMvoUBN4gAlA/OfiyrUlgDAABbG5x4BUjUlhZMehEKt3Fa5e3PnXOuN6ud7MYnHxzIrrs8dhcTfs+VMMvx71nZkvkb4mWuQnUEsKmdxLYPCLKAIQDIbiTlMA5CyeM3nRhESPUQvXMBDpGpgtjHsTgQODZmoffEAGfuQR1PEExht0OpYPPB5jJrPoqgAnwoFogG9IkmY1+CsDTwBWDUAUpK4l0IiXrxxPHtm/371dcb1bnW87qy+rzrxnl0++hfiemjAy+q+b0zL3P9P6eRfxPUHXozz3B7eJ9pPfNE5BtaR3WmOR7gD7eW2pEngyhKB9QeTyEZRezRvQBkISu5uLZYta/3Wt1US24P6ZiaK/fBkAAPSgG9ed3p+89PyT7f0SAOAATw1CCAZPAzvoRM/7fX1/Gt6NTxft38Y8+pmV1Kqebrb6uuveoJ1/JNlQv3rjSXy5k44XXESCxeLOZYpF4JxS1yCcUteOr7DXhzOwo6bDsdtaLT6JTrO3wq4g1DHRerHRvrcPMvUPAmvJPL4JLRAAFKRCk3y8pigymKGfLhnxvR6M+vYXOABPDUeAz0ImZ/Djxrr1brvzzfj9/HXXe8Oq1u/ObP29/9/+0wYwpl6+nJfcoL6nUgrqv/bmF8X7yBepck4PSp8M1svgebXR8KU9kf4e4xZE3/Y4L2pf4Sl5On13fuI8zcvJz12DfSu+1600lGVUfKFvFiJ2uAB9+4SwNlZEaTlxjNDFXhn8F15JDEtwAE8NQggGUFrQiV88zL1lZcvju/OdXzzwyYtKmR96vGxNfzP27hSYd1xxLviwj9wn6movP4Mg6iGJz58SDwxEtTUncmuTrFSFYpfcMHUG4UUYkM5lkoVhgCmKclmuA2gwWkOyX0kDagQQdT43GcTRAHAKZOUP0meQ8RLxShVrIM0ucmVatuAATw1JUUxIghJohC596tPj7OM+NbL1re749blTN/VVvWt+z1zkKZOf+4cCKbu75oVoYTHUYWBjHD+oOYgbDMlQ+h62/ubQmni6nLPzN+JJFCU/RUrH1J9QRKfR9mVeQaqnIqI7hJDLn76Cz0d4MJYYmFXp5PFIAAJbH3nWM+0m0OAAVw1AFCCkKtCItCcMlTWfz4uq6Tj1xuVvwlPb1fl9Oz37oOlYpLl053QfcM44wT7Y/X7NDDf5X71VRFHcUiRInyJg24K8MEmURql75PDbf8m29lmnMlVm0PnCUT45tpxCX+G37gA25lZJKS0Hu4yAU6h8tqu+2YZ8+htgOABWjUALmghUEuhEehELkOM3xNdec74Xx3e68ZvjLfXvn4eF0rAqtGDd4OjCRzOM4255fUWBeBA17pxzMMz+IUo10mFYZcfBV4AqAtiZOJvpfyQyyMdwOTWsNwZEn8cZwe0sl6Nvt77QapQMWWcZ7LRzgD+DKTXZMsFjCQxKyiSgy4+AVw1ACiqETjdoW+N89eOGfVblzOMyOKq56nF/f858XOp26hZs1vx2P+kq57/xSMhxqqwNEseJXz2+BMVMolK/XZBvTHfJebWfnHOEoTj7/J/gM20DrcmOkosUdWy3aw1YECDcdAkstl3mWTpQQADZaLUp77G0tnewABduZ4i+yaWIkaIsdnpZXABVjUANFZBOM+hEx13NpTrMXK1v2548y8e/Gptjk9s/XKwIMCor/djDnA2NgchAnFo8lnhbIFeEgBofMhE27LAn3JvI6RoTQwe43EY9H2gXJOnOM5CXSvVcMotto1GEcqk0+bJamlSvSrq9d0C4N6bBDbokpEACXi/z08UtUSmJlyYCx+kZKfxE6RMX6TWeTgBVDUALRKWhEmheuLTfHNdMu2a8q83N1xU58V1z7Onr63zppBkEDgg2OxwPrEA7vGrDT4dCBMyADlAm/rxzthVV7Fzejx8els9mcqgN++E90jytZYFxFQQfzMs01jCbYZlRiUMqck60oMOwCpXzQVFyjIG0c8zTDhA58miinFzvJwACL5meL5w/p9wAAppjo+aCQkq3/04AVQ1C+TQiHQkRz7+ea8uuapNce+fvXGsvhU1tvmHjzW94B0OQnbL4M+2fMPh0oNGRYd0D3cz4waCFiiHXUJdRKsa7l4sXHhLgQaqKQCNQSvW1YKXYTvnRkzCsAG6RPpboFwNOBM/oAR/buoMAADVd0hk0YTaem4G7PDbHVp+cZ7vtdHH3G+cHz3gDgFGNQvk0qCd19/Pv7VeuYur8ZOPXtfM1spHJ7c857/1NIN3DjkGf+ADhlxOtYtFy4Fgbdipx1CQZ1YWt9gEHRsOiHIYnAzPE8sDGKZgRCT7qcgAnWoilP4r51Yl8eNZkJhW3mQ44xxJ1AOFUT7k+IUEouW/VSPY6aq6x+Zb5232booL23ZadvcBQDUZJa0Qk0LxvLZe5578+267vzPHtc1W7ZX1ni3nnee8/gGCnZ4vk2fZ/XR50VdsXgCMqpid96d+F3TNcfwuwuZXcOwA+2rqmQBHGqrsFph8zQfM3zgsr2gAGOrNHB13mcFppPnGI6bhT7ZGzkBiiHmEoHhADzQlgAU/jEph4AFENQggGIjHQiV+29W79q561N2qnGTi5XXiZm76jm6/0/tfhpBlcgcg2APgfHbHc6DkZwzOGkUtYjCC8CfEjy6uq5hYxMOYQNTKlpzyrS3eKoXi/6avU1kSO3nzvqvKcPHVfjHB2E4IuVuJn0/KNf3tn0Sjqpmhp2yaPnV+cakEI8iIAJRAD5RBQeIABnjr1PBz5gOAAV41ACxCRBiUKNCJFcc5Gs1jRN15lcal785z83XHmeXH13rsAemYDsrJbZ2tUQSQEYzJNRNaFImJhoeRoYyKKyTuX7xMgahESmW3unBvSXS4DHBfwd5LoXUq/I6aMdRGOn8Py7iyl+vw2nz+e5wt+39PeUiD+kBtXxed9wXkpan/fzhKIABiri4tlCEg4AFWNQAtEoCPQmRVVms3PrdVUrXjzWviJd8883z9Vwc3138egDfDNT53QATCAHAQnWIWZzgY/CQD8zoeOSmCfYnfyGBCEaAGZyVzJlCWekQhz6B7vduKYUw0JZ2xZ9icoMaJsRH4P/EbawuMMTD8Dw+lLnEfw8QD+E9YLRkZB5IA8HCD7jgYAdvSjC7QLnABTjUgqNJQo0Ik0KpnVZx3Ws6xnEde03rVLn5ltZbm9td8aDlqR4NSSqlVbaCqiaBWX/mjoSyaFON+KovjX/K3FMHSDqYR8Gacd90DOtTuh/dC2HFbtgy+joweSJT+PTmme+H8f44WJQfxAYsJdUeHF0wFMJLAtkxfDzahKAjSJT+KlAKcASZVIGjWEU9CJF5UvnzV1vfUyE9r1VcKrJvQt1tTYKjD8L5TVxu244yguSsXyF7FXRikxvX5JTBrwQzsM6nQwMnmr56BmPmrhnN5vmalMT6WklCBAOCUK5m2fgVtuZvR/3fsZCDgJLgycUM8oWToMkeozAgs3aCV9+OvGP9PJ0fxiPMd7uPw/eZFtKd9vTnEicABGJpse9dkvbTIapN2YaRkJZLz7pXVcues5/i5aSq67e/vr4viuwevWvPXU8AQ3+MsOApWUY0k2dVnqH7guyv2uwPqm9rgL/DwHh9tqxbFUVEHsHxMiABo6VNXi2ArP3YuOkbpIM/Ouzwgk/U41w/6kSPljNkhyW6E5a/xT+t0Q28iW5+Z8nGuQfzQ3tfyjDIeOfHrZsymhMsadcbWGxVHC+R6xTx3oOM4pra3MjwsW05Vbr72Fv3SB40KXJnsZAbaRmsJLUPM4GXOq6LHhUC+SxVCEBL5b6Et4AFI9Rpk0x6ERaMQvWZrNU3dpKZr8Gp5uV6ru98+z0zzlV8gGBkm+NQgB+7uIARsqgAit/EET4dvESeuvbAE9W3qRAZsgpyO2o8rnBMxMIH4jVoXHK4EKLEKASA+mBdCJHJRR0kjutyE1slU6N1i9O0MWyg24W25LuYKfdXU3ceG1zILDgFCVRiI0kizQiN7yZrmXKcbVF/W/bnq+K0r7V649r5PjwABAnr8mCmolilgoKCorIjrwsu/802/8Amn2x7zfCQPcQFmzvmJLxP4YFMMoCkXwB5PC81P4/xKYfNiy4GI8OTzeQ80H8IKdo0wh5ImISeSP8MFDCeIAPNB4mXxAw+bB4XhlAOAARqbNYj1pE6bJYdRVn1ZZFyyezjzz9et24543xjL+q9Xr+11/Res/Hvy1tr1v5/089fkOUDfq4PA37QQQXWjJH6SXnm7wTKqrLnSCSh94M688ZPkw0+WwzfoSiLWAZae1f/ofRxG8fxIfH7DoxgV0AtzgfHgwAJYAUbj/gdiBV8RpyNvoWN+BfZ7X8tB7iyICOE/CULBVeWG7y8PFtZBegHdxqmlPHRX5HQezpZFgOf3+GGDhwEum7bJYdZZj1ZP1/0uv1/E/r8c3t/n/s0+Ov2+syp1+et/Xxnrjx57oZ0TKAbeNTeQ3WYZxr9GZOyhQClV0HrgJEZ55bgiiuVKicTmidwAIzJBPCX86ZIkdF3yiODteW4m12zwDqg8HchzQjAqtSMkiYtuf8fspAgDwgKU9JhJDxnvOBPPl200EIShya2GPWVoIAXkqV44BwEqm7LI+2R9tFzrst1phPt9V5+M2keOK9l6vx1m5XPpLqZVvXmuPzq+eAwd+0A8AN/o/gkcys+Rj2ezszEYTAj2KG2BVjxJH8f4rmHGkDf6zHYlVOIBpiP+PkEpgVZxj4MChExvyokwEXQZ+Af4pk9AIgPjK0LXiD+l1uD/Pq4mMf209ONemO5WxP6HjO9UsyDP9WhN2LFIEzSC2hWWPRa2OkOP9y+dfAE2m7aI+2R9sl1qEv0/fzvKz49cZ3/n/+z/vNeq38ON8/z//F/v1nLn4t5PlG/fkeOb92I45Jq8xvf7DcDQaW70FKUxEZLQxFvna9EALBgQl3NJZahSJQJTJ5Gjhp/0RPFzSE+cRnHjGOKdbxRzYqJeXbe0ZsTF7owPZEK+7tAzJWioGJn/nKVWdNMlRnkalcjEcSWAwPBuTlJ0OFxhSHubKxpbzJTBv4ABXvUAKiLgk0giQLWskS79r6c1U1nO7kk2VLOhV7yBXwZPj4+PjNatJKOcsO81Z6UGS8mZ5vBgG9Jtt5dRYt1/LuRQYcUTEFyGo7KDlNVtVEmN1tO2inud+mfpN98jQcEADgKaUNfp4Kce9o0owepBfMUNcQqDPDPgAVw1ACyi3oRGvL1uSZetc6vLzXatcTO9TjvOulONzABftTAn2b9qy3U7pvnjVlSV2X+MQV0SqiBEpDXMAkcQi4YhOkaWBxjgR3vMeZujSa3pOxYjUFLCl9IAX1RnOCQiQbZRfKkwMCUdvO+YA96cww25w3nlYDsAJe8T8PpBhw8hTsVvii/iHAFWNQAsgeaERaEQsq9zVK+Os1fi7vnFdFVtV1PNO+JsB55WCMBA2CHpm6anmhOa0d/OqSmxW33+uj506m3+iefXw0KZ4J69lBXjF50obFIygJWYo9/zjfhH/2a25l9/hB+t5fFlXEqU++3NrwcDYAIh+O394RM/+EExz4ABUDUAJXFeiErPb9fC9831jWvnTddleeLqOd5p41ZyC5SkxhwJBsBUzFRyNcFlvR1qrqcARHFBRPjNfbEp9qK/HnXjJKPbPIiwTeKELrfCtKRrTBeTjuty+V+yljtmlHVo4WQPFSvlAZCkbR/kgj0QUv/SEtny18uGb3SZbV/L4uABRjUEIBZZVEWjEWhfaZGVxnU50nGNdt354b8da2cPer4+exLs05GFmYoYKIIoLKV2WTDHzjEhgPAj7RhcXgB4XC9HYYWBvOQApXMikh9pV6gBJvjFWG0YED6r9QEtQ9LVZYze1OD5wiDyRA4AABLF0h/BTw8BXjUALLKAo0Ij0IhZ58aZJvzzbjjI1z2410+a83vc/0c3i7rkAWIoZzgN1ICVhOQ41+Sp19uZsPtn+H8w+A+aHM6AWfLnyNHNkbO3RXAGFwnCDA3xphxfZWMzD4hlhlwIMWGk7x3MAi+IH0h5sAAA/hl8ROHOIqj5h/ASgcABVDUAMILWhEOld6k5889d+3TWXx31zM3w33WnxTHX97vJgca8FyecIRCLg0y3jKhZH6qaYTWCp7gD1IIMOqfKwaFFliWs0Xc8uNBaYAEvX9FbxjHHzAB8ewGAxINjQzJQ0o7wNoTT0gAhKn+eAUI1ADBy3pRDoXvrFys18c/ec8Xvjje9c8b/TWuXtOXp8eEugn9+aah7rljtijpk4ZcydhAlshdImrYnSCmHdU7D4orzA6M0LaeYB9sQjMqFZsg3EEg7vueg0KqEDaQhQW4QjnR6gLN3kcICJHDSH7cuAVI1ADCSkJ9CIdEI3VczRF8e0mcVXG0nPfdyq445d346363A6IQvOIdh0ZQCC3QEBT3wGvH2GKN/Zh4YbYxvMPBYT1qtYf2xN2KB/sAOzfhd84/qB/g+fX4tNM1IGnbDbA0L/0M8Sx8u0Pvo++gJXgRNoAUgf40dYkc4DgFcNQAswoifRiJe5pM01k85qWTe+eu71U4rrPH8ueceIDIVcTdTenroN/J7u5sfr+2jxlAx9pTXLrulXdqwZcsXYC44Z9sNoU9WFiIjZg1Ag5mEuyLK9ffxGNJkY6R9bA5VEFcQ8Tw+S2UDxcZgABlhTlWCXDtfGHABUDUAKLgpMFrcV1RUvfttV3WUu9St+fx6XWVNSmkGQAMiDZAxDXAkrLZg1iKTUkqmqqqOJavy4luwmY6JzklesDwin6GATKvZpRFC0GnYYdEqSKx1ch8+hcsv5j+nBBd89KSMt2BScalI4x+CIBTHi32q+U9IUl8K2Zv2zO+v8Osbz+Ki2zwSripGbTAKtGZ3t4vf4u4lccABRjUAMDTYq0KSsl/GXN8wzWqm64vWvFanXz5vuV0dYBH92cejsTVrNVSpMbVRLhhNWFPhQU6KlYus9tJKiGa87LbGllHGvddp7bDtpOJ4XyhBWXc75RatZY/G+KIU6FiP8IHvlQJ8JYQpreF5GLDcMsseEY4YsNIgP4yt+mGwUwsPoXZYfxU4ATI1GGmRToRIrzTqVTWXnMvfGa501rTe5XBq3VmsADLpy+BZZpd61WEVqpYTeEMoz+vfKazswudK2OCqTEkJz4LVquaUaCneytFCapM0iYxbze7C8XT3RxYQU7YUkfEZcE7+7CGLw+7YHkwqCGr0+SvmggrBDyRwCdMX8UEsBV5B5sGVilviKfZbgAEWNSiqwpaETN+avmXT69cUypxJma1VCVcx3SZMCITJca3qa1IKCyVlUWhiSzF4JMwVHf2nSdT2o0TnbfWMimp215DBX4nHumLv7QH2JJYcfMhSIjwLP9AmFOU7eTnCQ4h0gsaH09sKjwzYL7PhD0YcOWFcEMDIbDFclAS1XJc4g/jFkLsNb1yhkYOAAPI1C0MDm555qVXt9vrNw16viTnLtkVElMgruU0RWmvxXidYZjhfjCMjJVVKAOd8wgS9Dj3UazefvCuMCryKVz9E52oUjTVWrhl4a4WcqPR3916Z+9rLfrL1zji38dahBK9+V8XonCPf9THh5ZBaeI0p0ejRfIiNhK3XSrg6vtSxSNL+/6Q4AO41CwMmMnW+vHFWblVX3/Ty161KlFVFWKC1VGpuPQivdOGI/34OM4QoeVnrjUKcIAd0xEdaF/x+yOYxbpq7PPyMHSEdd8deJnsnvvLzKzp0haXvPdO2KUf3l4eyR0C9TJK+3D44YIwxrRXdsdV3nohKEIX5JQ1w89SstK3ilJitARwzzS4A8jUK4za2q6vjN8eJwy92lTIvJkq8hJlC4kMPdiWyZhYISDQocgWHPWSCPsbmlxCY/73s47VKyIqVze/HHBpkfXl3/WuusqFfHox7rqLfspx8PB7iiyP/fT96sVIc/jGMp3hLzb4dc8azpnWnTQJ225bCDlftf5vjoZMyW2C+p/93gzaM86MUzgDuNQAl9Sbr28ccdxteVGubyyaxVXkJSgfzmShme/DB1CwgdzjQOYH3T0xh3nbC1h1BILGIfAl7p0TwhQstkHbG2YdqzBMoZaGD6Yki2jzTcixRyRGxFaZq6GbwwjRPugAQz1raTsGUgGbkMXKI0KeRFAUpTzt3yA4SDAMYpZWWwKUdYglBLpQbgADoNQvkMJGZzGt/HqVxW9Gc/G9cwhMKqQQP+mxiepOC1Lw8LeCDMNSdIOkLTCz0MVzlYpYLKY21eg0szOvrAF1FgP7PE5JOpdhSr4BL9/+50hRHTlYp4BIWRcGfvyTXpAAQrS12wu0otYq1ZlGILMpdsSWTMxMcWLlAOru4thkZ2KdtJJn7iUEh+gY8AOg1C+tvnWuWnnxviYk71kusJN2hURgOpdPlO5/r9tgf8IJxtH6DG42eaLFjZIwSNG7uIWfFa8gMoCtQWMiyTaYwGAWg1oNOKEYyvGkzh5f6eieMhVSEho0VxjIBUA6nGBVS2T5Fr0hYAQZBLvSVU9x4Jbl9VCEQGSf5sBzoKZIhYcYazD8AFfKzgAEENRBF85iazq4cVvWTa6KhOOYyVrJVTVUCPgI6mdXczM32JqvUPLpFImSsrFM+d9MxAh8/1UZFRo78VDaKZtUuoNl1rVzeDAvsZquMF7UBbn7jwlLyC09iOoGFUYgfXqwB7hGAMCtwGFdK2KHWxAAqp8B4UYWxhjo+2omEj1EjEca67Al5jWvWWglNOVUOAQw1KOXNEItCInLWVO9dePPt4ziom9ZbWEyLj1UKFc6TlWRt2is/PLb5aUSNPP6qE98SFMQ6YTRVJ5wkwnWycBi24wByiCKuKIqghcA5N3A7SDzqvSE9cDFUR4U2BSGcyCqjBsA8Ex86w6fsvJgZs0teoH3S2Tos8ePVS5XfC8rbPy4BMDUtTEKujEOjS9b1lab4xnnzKvV3zxVN5p8+dOS614lADRj0cesY8B94hlgf8OuL77XsuJ/V/vcfU50Xs8eg2eNXf1QBbwjwHhUJI5N/grwKkCAiFg8EXX3JQiNiKOEYUnq09TxgKyHlgoXKXiAEYd2H8ORgq+t6MGQN5WkqrS0Q4AFKNQhUliE4TaERaRWb6pfOl70zV+dXOlcc5476v+vn2d/HWqgJ8MI4ROF8RCKXDHzbsiwKQycOI59/PMSehZTHLLLr648LhiaO14b1J6UmkXOB4FvV4eAOS8B9gPttwZ/8RQEtDTo+a4Pm/PQEX3/xoCHzAAEv8cABRDUdVCY5JFz13rx1O01ba7K6z7usrv83f3/LjXHn5nPAm6njcubT+/aK6rZFYuPLI5KPk+z0kBKAAsosSejwoqTvx+t092SHqkFwXdVVdIZR/KIhTcnemQyTB85V+5AE9L1erkJ4vLqy8CqWjjqBbHB80Jsiv//24RPuE46oSBr287tbfQzb41x/n+EWbNtAJzRqRaBwAUY1BFC0LASmZHylVeNVV1qVvW+J8XUnp3549a43o3ltIM5HgEGwOOFa0MYsx6LwnKWyS4BVzahMvJ3M0zoWYv1pZJ7ril0alks7g0DM1Ow8vjp0VWqJHTK2ABoA9+Z2Ee4GiHMAFTeS9EoAN2wsW/bbk+M3U545rcwMAwB33lDjqCbQKc2OzwipIAb85PS6AxOikCUHYWzuip1ZeBalOi12+Ujwf0GIW2E+ATY1C+TRiHQoJ8/n6a1UnG5xzbc3GTWVU9cXUP7Nq3A16ua1XGp9vttmNnVAhoB34YDYMGEovEovLC8//f3RH+wFmGwVXvq9ZAgeG0KSoyTQBTOypPzWlYEnzgDdoI3lvBADZv4U/czi2W2pfrzI2JlOGaQ027u9tyU7ytLZwAFWNQAkKzF0yOrvOdZnt6+/V+PPcrL3rL9VdVOKzqhvBE6gq+zCT0lVTwq1Gk9l87wu0BLeRoRmCLsz4+PgP2QnzMCfdpMIsI47YQGogbaAWzP2peD6MKgJDUKvUHwQrvHwYEAlhkHqDE7TWotzgXDfBWt+1x33aMsx4FRy7AfQHDGYHVb2elxCFvFpEOVMSxOUZjgBODUdhMMoteK+d/jvN+c1/p8+3MnHf8/OTnjv3q2T48R9e99hERTDX4faxdK1NX1SjPl7baiqHhTp5JjDbNqoV+yMporzXLjwnD0InQZVn+i7bLHJArSZt8C0D0YSWA54SguSvjp5eN71NuyunM3YRFS8rvliTrOmWPm/gj4KfD/XrAAHlU/LDm9FcktnxBpcATg1JMxR5oRE7+aa5vno48sk40977451lStTN6kt+90MVZuX/m/qOjCjz82KARd64Wh2+/wv8ulrZn3pq7Zk23U0RHxzqv8bYyLexlMGpavs1/ow2jg7bZZO8y/xzUhozfgcPGp+3PPDPLSadDfUcNc+2KCehjseEBTUxfOKwqlF4+MMUcLDRCqxwAE0NR3FbQmTQvt9r837z4/bq9VfMz28+9VdXdTc85OdQGa7YLhDV//fV5k5+HKbXpQMOx0oQadwX9phgPmvfsCAJwFoxpuJ39YwjNMAg1PB96tJAF56bQAcG8ZymbtdiYKsY6nSq81PFPWwCfMfnAkBj68U8TLlANvQPpBKZy2gxkU78UCum4+AAW41AEqYEiyUItCI9En09/j31v43nW5Ft5d8a1476u/HEdXx4rI0gyuAAQbAA+L7og3zQb+Nybp/PlSXnD4ANtbqvAeeup7ZprHxH4QCP3Zy6oH/4sE0xA188SnhfvRVhGf+PJYAEmYcjJ16T8Z04J6dMg+IFIfKM/n+YykwaRc4OGlWD9tEM834b83AAUxVACyykLH5rV7TGjpJzdVjjrVc98db54vr9/61AJgwcIy7KcUc8WBiws/fwIZ9AyGmzQt5yGQx3SdypfgIZPhtOgHMds7YGjIcAaG32/f3H8f4xBN/GQn/GP8PE8n8RhAUjl/hgfxAS8QAU+AAl/CFP4/xj/CACovi/jGX8IP4hHFNlg4BOppuiPWoTSSDxZSrBdlOhZ8c8feeNdOC39/HWa+ud/FOr/t/b78evhuW65n9/5rx5vnoukDfvpII37SBwGzwsIUhSsbMl1BcOQDlsAA9PTMzW+NIB/hyVsrpHu38Nnh87D+occnvb2FdDSK5BpXLcyqt80WPlqXI0Lib+hOsh0AAHIuaTl0CosKr/44R2PxtzcB8d/s7En2zdT6UG732muT9QFWAvybPwbOZ4VeEw6a34rXcDs/lVTm9n8p+b+EEJMnrJTHp1b3iHAFk9QAqsmoEjiPQmTQrmFSs1rXENRtvuV1zfU50t2avK8hXzN9Oc118FfHnhrr+6CHNkMyzTCMhm159Q+A6RFkMO107bvMgyfFPWAyjDQsjvEGUgaK3+DB2xMYxIVbDHjDs1xFWXViS4jSGKMoNhAABPsEzEXzdfmnqw7vSo9Na1IDgAVo1ACyixohHoRCpN8R46z4k1vrLvd87yjq6zg6Hmb8bAWbACmYAZmPHGYC7u0gNAlxUPQ8pOk6W26z0Up1VnuoXq7s+NisreQHD5uAfA0JaAZYLBYFy4lYlUsoAr+GIAADlPw2ZE9NfQ1FwPkY90PeLYOtv3huzZIea8opA4AFYNQAlwTaETHn78uJ443u/HVajnU3L3NzjO+PLq7jKsZG1MYqWhBkofepSsdyjuzGJzZmYyvnUR0jPoUD2ukgZ8c4S4fIltDkeFB+YJeHJ/uqm1luzfh+y9DJhyyiC0/1z/7R2Rz64helvjllN/S+u9cEq6fjXNUJ/u+3B81ZEp9dIXQrwAU5VACyisI9CQ9E7m+Kk5uZeTzV66i98bc8278/j5ekzN6aQZwH4IM8AgCM7PR8QiLsqMxQoSyUfPAovAh4XG6vsTL/NplS+6dJqj0ggFv1gB0MMPjgBmC3LZqoqCPzkKM/vNwS+IqKTevybAmKeEpcJPybCzoO0GBZjUGQofcvXhmSwAUfBhBwBPJuaiPtkutdke0LGyWXP6+3X66nzeqytPH1vquffT6zPv770tPd4P/f553xPO/nnseP4j7gArkn5pRV6N8UYZiGA1YT7mgBexS0s7HG0Ej5dt0rilaQxRGQ+M23p98eSWkwKG1J4un5E71s/tQD400lV5ZKRjL2GH/+6CjOkYO16THxkrl/vvvpK4Ij4nlakuAQCCK+hrzYHTfaorcP4I8iBbkRjOjOLCkd9YS7+fHy8N/GOpwE+9QtCrSEJme2ea5xvXmlZqd5cavM4ypXNVA+dv0oPK6N3bxTJb8+z5jaxkaIPKBCo46avJCgEQRqtUdinlkM28URi1fXnmowpY5q9I9OtmOmMhRP3+TEZdy+mO/1vHqEnu3/12ZDD3yuBIdi+FpE+cDviz6NZj8ABSDUdBYMulP26y9eOOXnn417p7ZL4zOM1rn1wzicvfcrYXJfx+HExPif5NBpPcJIwPC5MkY8No5WWCpSZQ5xtRlzuNMXkUAPZjuYPr8c+ZZmbwcfYj3AbzD7XNPn8SRuIIm3+xRIdPoEQnygcAVQ1ADSUEVhJoRGc3fM1fjzNr3LzXm84uOefHtuutfH7O/VUEQx6+oPDiEWPxIIAr/1zt1aD4aR8oDz7c+6ETZhuyB9K4DmPAATeBiCm3hoA4JJZ2wIc7iRC4B7iHhQywDI6WjIGQtxAUj4cmvH6kUQYgABhZUo62Fn1fnDGK+jCkr6LHG9bar87XcABQlUhhWE2hELziqjemo9u689upxnBrmqzepd73bu5DlwfNwv13JKNS8KElTQ2SGlmU0U58N6Evh/dDnLQBkoBZMhmgHZoMdAcABsjYSNBgx3QA57hxpiYXYQHShdhbBgHxkb9/eEJe+n8f4x8JKAPMAeH+McPix0k838IKRFMLw5KCXiAy0/jlLOAASybNLDdImyntpGfNtuBb/Ti64rxxMcO3/SQ/G++p3qvyLvk0r9f7aARSA470OB0UZrh1KmVgeq9FzQis13DesAkw5AYgAAoh7YAYMWMCM3Hh72GBDBh8wfUMgRqBCSWTBYwF0bNeuKvRFtGvGCzL7lDDsXqsbeyFOVFgfCCBKCxVpkgL1liyYiYdGQRiyFhpGUPP+o6MjJ4PwxY4dUvT+q/HNBVUIRMclXbiRX2zCpfnx4IH5dn23QsIOKmj8zpycABTPURTDJ4n0QlevXt86xrnrRqLnMzevOrnfd6zunlz/njvYBWPuY+G1BVqxNjXr+FeDmXu+M+RybxdcbyvinMH1n3EmEZwkg0PyrKoN4vnhn9Rl6/w1eLIQZGWDIyniZZSwN+FhBg8IAAHkw3vi6QAAx5En8OcRRanhzYdOHgAT41ECAWWixfoRDoX9r543bd61teamXzer4mVzq83X1M8vTfoDO90J80FmuBHBQFjuTLPfxRGwCujvV3sUHZwWZFr9g7nXydjFHjCmqenqwNIaW/VzztU8UNebTnmnXq/PNVX8mrXKz76PyjLZ326aGoACXb87av6QAIgAAqZvx18AFCNRjJAaP0a3rjx1dVVS966318z4cM3cqbmsmt94HAC7pDQ6fNMNG0E0KogrvfioLEdc08QU41Qo7hecaC4D4QEc3rFem3+mNMU4ssLc31w5YEWiGaePLYxRlwweYeKXiDkAAYn8FOULwW/L9qbf6ZgYx/T6+lL+v/vjJKJpUg76R8krRtZtHAAT41C+TRiRz76nxXV9uObeONrxu7nPF5V0t8VTeUE+ilXb7+ryVImO8EAcfPpOvwujLY8EBKd4HgPZDDheF0hgSLvZxpJgOq5SUVpBh1XC7arbQvyWGYJVFZedi+i7eSUaM/CUdsAMVwlqPMSfOj+U4PV8W3S+LSYsmXgAFaNQAwkpCfSCHROJ7+2b8+rvWXN8a6q8vW7rXIrTprbe9tINpfgEGRwABhy8/7lc42RczoqnWdJ5+G+hh5wjTFLQK4jYrboUe2x9gTWaEE4gDxghO3nxamcurDZSU0X2TflXDtb5QlaS8Y//bG5NLaD5/0r8oy0cABaDUAJaFOiESCV+P3/Sb80n7+Ld9a58nPE3eDxzWPGu0NINrHgEGQAACShryfHxQ9ocGWl0jZDIWF5PFgPsZa35Z1CQAU3Dv1702oZL5aBpFPrTM4f7Fu+3NfrKLQbfyjXtxeflQ23Qs2yjit4Ntfy7QkTE/iQdaNHx3rMOJDqF7CzDRhe7z1P3m0hYDw8n4MQGDxnAFSNQApEZaEyve6TKur9qqpk44nVXV678MqX4fk497DD8PvkH4DQdO3/n0w91ACoHD42xEAAr+jRWqOa3DPHlRtlLVoVg3RfJTjBWkh/SG37s/Y4f03SfKKkFlukHmnrmcn8cgF2EBKy6XSgA3vZYs06DCb0OqYlxHNGG+/Nd3m7rgBRjUZhNF2hET179TNU5dTjlWdccXxkplerle19Yx6bgBAK0CKOusYSTHHzU2m2LMnvLmNzwu5TJOag9fw0IpzcxqbNEyXN8frub3gOvduGs1/wyRHLDlwYkuX6eFC5D9I46a36+Ip0u3Zbs+WnQTNP8Y8n1Vc8359oS3ZMByfExTnim70hK6yPKK26kajgAFMNQvCrRPVfv6vLpPaY5vOetSV55cZXO811e3dvgEncRnJ33932tDma/3ClhyFk9AL8nIHCzLFTCsSe1Cw64gN+75jgB82hPx8Y/N5LKhlxJUye7DT5vsn+27PhXzpUuooe6l6NRTVDZWDZTpq4ySnXVpINs9Lm/7A/I4BOjUR5UEWiEOifPvxtSJxLzjdcds44nFa53dVvqU/t7wMogAAEUQ8PD4AD/gIw/4es/AAfYgjsAMw8yhUNVw21Rg5dUrAlaTDuvrOi/sMjAhItPUAT2rqCqgcBSP0mijXUFRdSyXE8fbkbgDK2dNf7ZcdNgYxwAFENRnFQR6ESPt2mvnz3V+Uyrk1nMv437b8bvreX9zt2qgDgd+Ejr2d0gHmQogAs/f03dddUxz1NRuEPMkNh/0592VWWAzv7e9TYfkjqCfZ5QESTgMI/rbRrqiIACKhYK4LNERdM5rhzFx2M4MZlgYDU85lAJY+uM8b1b/6xBKaplrrguTVLUitdwFaNQAwwkKYXiqtTV1w51Jk71rVyvtfV14n7vOcsCx1wVKuBmXDbMrA6pdMT17DPDxyxjeG9coCd59sfYunuLOE71HxmK0VI2tqG5SpBvnJIPlv0fe/KCM2nipPly3C3H7pI7qQn7Y7w8AMy9M9GZ8e33yxpD4gCWBC/xtTi+UfmGPi0LplatsDPFAbUb8BWjUALJgRVFGhZfMTOK1u7ZAX8ezn5nGu64+u68vDqaQZv44INn/gC9EoH7HELjQLBFeVJJPHzRU6JP9r12eR2u5kbv054ocjvuXuMwDQC1hwYB0hmSBzk/n0HcEMC2PmSQjG04k1ox8/CqsnStNkgAb8JWSmzVqwgADV6qw/jhywMX8fD5vEEUJ3YZQhwAFONQA0pjlAQ6ESaJVTWb1mrqVWqmp5cXbx7ta7q3D+OM6/jgI4V8IQr0C3N5zfTjA3jHiSxS5t5sJRCBivhjLBUhjSpWyXZXIiWi7f4E0Rqgd5NihKLRPSvuUoLIDC7s6xLTm6zykAEGd7SflWLaaRZafaI5/OoAMvieLd5DKArJ6PngsPNgAcOAFUNQBWRiEw5aJTXa2+Ned0yVqTrVZ8y78+s1+u/b5jx4E5mAQBg00/BblqbHGZr3hMM686Zcwd9yzZs4zLc0c/VGEZqzhXMv2UiWHJ9G2bbK+C18EYDn883GZFY5mHS67sudv/xWPqeBAT6pkrjlpxiJmrjrAAGraE/vjf6AAY274BTDUANmQw20Imb4zfxr3nWfe/fzxnnObmTN+93qqzh4y/HnsANE07dhQIWGC+sVQxFq+gdB24c58tD8pvVbF/XqpOLUcaX3TZ40gZ+iWgizcJz/p9dXVplGuumzJgt2PjlvCfS3aFTV1N9KSj+8vBz2AzB+az4wo9LctDbcEtXipSs82bNg0Vf9qla8yJz/KjgAFYNQBUgpIETaETFynXrzvzNzW9d37Xm2ble3HPP07JOc3QQwA50SDD2zgVKET3jzB8m/kneUm8pI+7r3o27z/aovBFPgBhVFhVFKiKE3eVQy2pqx9qUMI7jBw0TtsCWwH6/jtN/MCUGz+GXBLAAAjVSPr377QAFIBiow4vp1x+JIsW2DzZUeABRDUIVHRjCJmiEr137SpO5XHPUX61HnJrK5Xr68V8PD69vW92IpD4cUIB79uqqxVA51tMLW8BsZm7knuosNO/zT2BbEqiz19VmblZKoApWyf0FdhL08Y6jw+uoHQptiOou/GYlSEN57gEKCSfgPS5mz4kBhcPSBXuCRGIYsXLXAFIlim8PNCAYg1P4ugi4AFaNQA0gpoIS6ISrvWb0zfX3rON1xzxzVa5m+M1XnnTi5+pU8NIMrkDkG/yOESN/DBHJ/3fXRUADby7D6jHLxL07H6blB70W5aamkZ9FsKmImMZSwE/PqYDnQ7r+9fFNefn45E5mTHHa/tto+sJB44I/PfsejA+FuHxA/P4gD+htACNkfn+f+P2+/xoiNqn3AU/pm/x+3X48AFcNQAukqIET6EQ6EQt9Ym5rWffEaWpXO+UzivPc/G6c+eKDDkbVanqcpcb0NS14g2QpcDQ2NJyg/gjQlwjNoU9ARjRTseIOyvrS3N2WtqOkn03iebXdNz+CPFbIgLW4w3zeV08GPy7Zwh67PPcAJV7aK+j5cFAACeS3IiJxtfw/n24AUxVADCiehRToRC767qNVK6886uutpOVeJS+/rt1p9beXYQ6nGCRsLeKdDV5oTzLYSgpGBhXOYP1tTUTtTtKaDQdPGgVmFDYb3ZoQisN+xdVzpJSveUGcWPRZ27UN1IsGziYgUjisyLqKfx8gr/DrDCAAGIp8OcQejLesoAAyqfxj4gGKOFLgAEum7LKIe7SVSNsx3qsx1rV7Trvxf1z18fPz15BrfFb/O/5zu/XxwPLf8X+qq/T78Prnwt+igAHft4H4A7uhtOTTi+yNjcGCpsDZUyEqPWsM2TRY8TYsWAVlbTMCW4ahPyXRsoi5fd3NS0Pewq4digUhx0w4/u3y3MsQ+ELq4MY8OKKNMnHwNN6AWxxoA6gsOx755u8Ge6w1Ow8Osr9Z08SHXZjdDaRCwN3DMcwzOTa0p9W9p7PkJTLudWJwUJlmBnuq0IB3NOv4AFQ9SDlYUaERaJvbGubua++uevTzkk3eu/thrrGvLwq9g4RzlZjwQ0cEwhX0+fXtsDAqajpkzrZKBEc4MEpZxQcINOZ1qEgf4D4XDmPWzovbCmZmpT+YGebVmpWlMFqX9X4L9FsNgAKd+nDc0T4ckwUhLYzoHABQDUkkGLWiIjx9vbmTW+KnXWbx+HOt+cvmvfiur3NPOL7ppBmgHgg2ASASwa38/8/OENH2bd8zg2U/+/EBxucfgZkdYCaVo511NGEoBHNcZJICDhwKgTlToDgbcyBGQOkA0OYwC+d9WZwBtASULTpZRKwmC9MEBlgISWQwQHAA+YZy7ffQtgAABh76Pf8cPgCJBd/IBPv78ABPDUIVGUZY0Qh0JC0LvO/PHi/be/jx99+tT/Hzi4vnziave3m39+M/RpBujkEgyAQQT4OmFw6dLPBZo41UErVfwWh0gnIAmEJ9+g2FN8uq8dnE89IPbJ/HRNMxIq8sz+4PikKQoQxTHOK+iCwwHgfaBAqTeAfbMj5eSurNPEAAO+8I+Pj4+ABn9+0DxfT7gDgATpVIOXdGIdEvwuW1Va9rnbz2vvqZfeuLut5xtza785Qcjtalm6+bwr63IzTO46H2wg00FlJ8nxmb0Z/f3zwwh/48TE7N8fBgHff3Hw/m4GAhXNSf4rNo95RzZPgGzWwIXKAhxvIBoX2+5BvIC0TB8+YAwSPxRU44ahwATya2HvXaSDxZhIxpK2XKJ53Uq/Zw5fffPoJThzxXz5K1gla7sF4BGNIUzTzPlebBAZ93N2ZaU2iHqSV2r+gHHG108mMllLDr2l7BjcU8fhCKkkAS7WXsgspDtP+2Jzz+ycifB9YX2RCa60yqXsSvk0fnUED4r1O8sKCUNarV3SbWki9CZBCCF5VvWzsLJkEafALoYlilwTBe76J46vBiZtgLaVI6lrhYuy+tFAf2YwG917LgAFO9RmjbQiZuty8l8umR8e/X13mVz5+vF937V4t5yfj9tgDk44fXQzHPj3VPGd33nESMfNMAMkVcHXdhLY6YsCWMtFKB4zFdAp/I3n0KbD+0GKLF5TxD7HiBTC4+G6UDHSOR5JQyAAAfIYpMuNq8WwEgW8PgeIlzUiWcAFGVSDoUpCXRCTQr5kzrla611rflxN34vV5VdTe9OvVOa8AY026ftWoGLjsOCSQAc20XNoYRpYoGlHP7hp0gxjjbxNLELWZJLDagaEZzh3KYSnfmGZmcjFsP4yhOY+2WEAiYvhCkUse/w4kgABziA80vF4pmMDw4kuAASKbstD5TSKhltKa12Yq3Uy/MvXjXFt/2+POkvbSs/p5661eZXDj9V/q9vNgv7eEcd2AH4OA1mGti1ku64OzFQV3Jo9T9IpkyZE5MbQTXGcbFyzR/wUyiSWcAhD5T4X+l0XoPNlyrcKvBOKqVKOtaP6s0VBjhwGWVBitP3bvNyc5JjjpfpkmdUIrNfoFiAYe5lXI0hNLrb1LnKeoyjcPDluRysP1mNKYfD9ty/aeYyLSAgcVNc9VfCP8cqSDgAE4m7aKoetNmksHWmRUY9P31J65++vD0rxHUrtx13zx78L4rtfXogN+igAFiJV647zn9/d5eiuTM2vG0A/I2k2YDRcSiASxXWi0UvkAXltDhIrf9VJwkqgPsx9TVsChUjogl6pm7aShW0Nrm9T/EUH8lwjckCl4WzMWBoYBcUzK4F01g5cAbm4pziXZTPkGIm51aRNOKiP8YToW2DpORLV7fQsYK6nAAVz1EkM9CQdCInJl5PPfH6pp3fPPDV6vT1355vL+1vWc+LGFuhmmmbFtClnnFLtNKO0Kh1obJjl5iDG82FlI2cYyZMO/dT7LmWHk80B4WXEA8WFkx38w/LXLXh3PuEwfsaB/S1XXg9tgZiwgJjfNopa1xoaa5lIfLVzzV0fk4AFoNQAosrCLRCNAt/r86+/7TnrX33ErSb7fzUeK11zzWnVXrkaQb2JAIMgAALV3qjdOBUGwD27j3Df4bQmMbUeUY2iTCbw7PnGBpjHheAfC5MmGokIH2uOPn1ibb2QYC/j1sCQBfNHAJcd/XgOH1++kAGKanuiA/ljyey01PN5MvjeaDFcPWyLiSvVrPjndFBv0ngFiNQAssnCvQiRnnM673pwl3pnFZvvUuV37cV4v2Ou+s20gzwAAQb+RAAuAAvZiwfLudzGlsvD+dfhDZLpjbVu9Bpc7Uym8WklmzIGYNUP1acTsWgZ5SSp+/9Z1sft+pja9ev1YrP5tV8ob448FsNPdXwCXzAAYP+YvX6wCabMBoIHbVTVZTTwuPwLHmrwBXlUALKKBq0rrbOPHCtfrlXbUrLreeoa1V9z/dy358YApmQJpBCfUp24Od8wTt1Pv8H+GRDPcdvfLn9XWs4ay20qXEzJAdsNjOR4+3hq49BxbpTeoa+DhjSOSMnXUvXh7OwjTLJGTNTj2MtbbmtLgDdZYd/gBMJuy0MVDbT4bZjI9InTaRwVmkTpe/xdcfbzWfr46r9vxeCV9cc/n+P9LwSnd561/0/XWUa36+NPHThzw47iCNjjrAHAGs/JhZsgFMPwGZaAvWnrNZ4IcH+Grd+en5ZzmC2v10G3QHunMCwBKgAfk7oDhPPEfOvVK+LDLytDPRylWNjLGxyoSeX+7sf0TfwuRnVpWSB/X4vCEIEDfewiNgDgcs/TsSJNjqAs9xuCS/+jpLKJ8AgZbokrXkkNJJcGdh34nJUX3/TMDgAE+mmy712S9sj7ZH1+n+fjr14647cuTz//F9/POfHj25+s1f/8X49uefrnrn6i//w9uua+/N57aO/UTxwALaYY6iSER4XTqeZof2K4+3ZtDN/gRD/mA8FMEIdOCClwudhdhK1Ri+/NKRhdpH9HmEPkifJcTslVUaAUwjncnF8xzLkIn7qtSSuu97RYDrtptgaD+mbK0TbRL+g0QAdcMAXCYJczgAU71FaSxZpBDoXznXv5y+Ptx0aONV23U9pfPPWt5Xs9K88X6C1+ku80YhESV8pxXR9OJ52ptgYIf8ladM5gBs2bh3vZsFDwjzFqRtjfwZGXmvv69MN+faNevo7ZRisMcvdh8TKlgHiAACW+9sfABTFUZhZ0IkZcqv1/Nay6/XvrJdvFZq/ijvzXq+Kd1dc8gCO3u9ou7myCTu5044zABQgaH2883xBD8G9x7j4HvoCdAHv7k2nQBmd9wPcA3vlbW7l3EnPkg5mxCvN7g7ege52wABnhACvj4AP8GLJmAAAA+E+/ufF4QASgy/wlfzYA8QHm/gP4fwyOQHAE0mm0712k8ssR5V2kZ0W44qrko6+a+/9QlXg45Q47lDOfI8+ADr1kW4KK1Z1I4HIMBmZwDehXTdLi7E2eSsXEJFfEtAiPxzvtgudJlQOvkGwf2TFPNZ8sqfU7gUw97NCmnf1lsuFfLAAM3173szGZMTRV/x398jfl7emB3dkSb+uGuRcl7EzC0DHDk8iJdXTv9TR89/jIWBEdJfQHkpTroOqo/n750HAzCqnJWcxw67c6PytwBVPUZROF+jVwnN113OJdqmu61w4v2d+OfL1Pqs6dOABpT69UgV/xI+Egg9+M3w6XuWcg+2+3kzPwQphzlk+MzegZyGI/jhKZcRjyTdMGHxCX8GL+PhP4UAGUD+OFl/gCB6wGTwyyeJfyRLYsIw4MIBwEqVSyFMWaIQ6RruvpnGccdx1xzx60vUxVRSYdMuZWAEcN6R4bsk6HloxVmOkPpPmbaM8iyFf3O21zPTMgRnTC1YMar9zK33KqXhUfp2dd765d3k8VNFl9G5Dj3xi30eGSPloyk3fdAjwEqmzR+sph1mEfdxcK0vx8Zx6+t38/XL+f/7Wt8arjN8M9/Hs0rjuvPhX9v9jX4/gH6IwRp1nHNmfFmW7/IsLJD71G3bmBo+YnxrRVtS1BGHl6YfocfrmNMpL05jpmvycxVqT0txphE20NCJD7HM1vUPgkYkji4iWxETjtN+jIItFOpRg0NXfgH350Bp24CJzsf7kKIMGcFDDc+mlvwsuJUmJgZQ6ta1ra/TPSnM25H7mPHlq/bgAFU9RmIYlCfQiPRteKvM+PXBPXxuPb3/ea1w4j9lV3p4b+qybAGzHr9ruJXVA7lbSyMd+wX1gy/F/1Jw/4y4juiPcLHAHpSHof5Gpy7hpe33AFf2dcTPoZopYawn305060yg07mNO3Lwfz/CAKpRAAOA5w9vSEjgAFYNQAtIbaFb699yus65q0z2+fxxnnU1XOdt11Ofb1rbvAHZ5faKvH8uAI4ARv1+aZiNCEDLBxGHAHaSlmYvvX//ugmZPXxi+0x4/lNKP7/9OMQYE79vgfDxU6PEQjJZG335QjSMn8flKGMcYj+Fv05PJhpLB65MGqsPzayQUiZIqkmLLCXi1YDw4/tkQOM/DwBPlUWZKE+jEbjnhXGcZTqmvtKnt1UnE6yq8e7jh1VWc0FfPp/l9fzmotBiTE1AyYM5GRRnMMfP5yvQCHwHZszugDQD88LZtBwEnNkGR73LIl7lI4gMeD/TzQZXki80GFTwgUw5fEUwsIBT+IxqYX8cMb4vC8jLDyeHLgDgAEGm7LJe2T9ttxrtNzqonnvpDVHrvl+Na8L39nXvVdL48IN6qeLS/x+TrvB4Ov24v6SbAIyvqAbao4WYK0GAe5HAbyu9Mqr/s636pYCZ31imwFo62B8BJYdRqvEzXRHKYI9yjD3JVxzyddn1FyOYnljHtgVaTp2nODQl2MwbanQwDIAeo6Gd6FpCCKjKMPqUJYMGrwtkt37cVFbNHUwm/ZOP7frw3g4sBjbVP6jrh22GFVP2PXxwTXAAVT1AC0iOKdCJk3pRWl5u9Ofia449q6j+mRXDs37e71gay2SgUGaQ4NzhQa6Viu7Mf59Zh/c5MLV0kOXOJcvv//rtQAxfJcdEnMgSRRTycpinVE29PVEfLliHuZ+cKh6MnrkMssdMqaUPdGJ08BMniiOeApAYaspiwvNDUy5VMIp2+AAH8Xm8T+IBwFINQAtIY6EQ6IRLb31vismqyXk1OreZxx68eLp7R3c51fYebRuexicGggZBE0JwOHbG3tv8Cc2BxZsJTjukx4uUWWT3NM7ZonFAe/MtPyPEZfRhJftzdeySv3vm0FPupn35owCOUBW1WPF2kDbp0sydAzk3gUHzrmBwAFGNQApMYaQQ6FxzNS/ad5mqy8lV9x1L8Z3M1rh201yHGvjQUFJimQsiaZfNQ0maqvgDsigrpv5rRLyNm7FHwr/TxistWQPAq/bD+2Uu524/1x+zsvc5hg8i/7eT2qMAADfGaUEbsrKtXgBMjUSpNEeiEZV1NZeuq7OYkcK6vTHjXO/1qncXyMoxi8MbcmTRVypJp6r1jWfhDQUFCb3xrTRSFxwc8JDOKGm6EBj7cKHSDoDfwHzNcxwD/AAa7SP8NtPtN+593uTYA8VIicoAoTJYD+E/44RYoYDv/BLxMpjZJn8cNjFGLgBIDUYhTF2hEOhEOhXV0uefHt6zVVVrmpM4wvLirx2SKF93Xp36uL5fiNW/nQtQSr8Nvv9DqfdKndAHpFKDc8v+gh8mqtl5XXtaSV3e8pVzXjxc9/xWl7OufBPZ//U6s2OHUrXz3pKBkjKDvW8xFLLLER1k0JvbOs1CXABFjUghVGGhTU3fauJrdSVwqOMjLmRmkyynkHQ9rSqW5DL1efKaFwIMqsygxP+S0/nTkVoSeuxm4Wsxt6tGNGK+Q68b1nrw1tO9VLypHZ1vF6916hj/vOtcfmvW13e8baYo+6OUlfDOFKy2OaOunGm7xyxe/xXjP1f9iy2xlGDmay6XfnGwcABDDUYRfOIlV1nnqpzxjcLbuedzbDWVXXNpk2DpxTRDmdxmabynfbAyfAm3dsOjOEwvrd9CE4T75An3cfd9yh58dADpAAfD7YayZ3Ge8LQQDtge4caZkr+AHzCYzuRtpDQ9wAJq/g2fmMG3BnP8JLP7hsJ+UHv7+4CdCg+YB33Q/nAaJYsNjIKhXzKeGeQ4ACiMYPgsUBEL/y//b9BJeza+x0duaPrlplUjJ1SnArBGV3kcbsyPBuAkdHJJW9mS4XuCdauRy9sk3IEs3iCcJxHD6ObKjXO1YqpM2VjYcUJL3RS58ABGCAHARggBwEYIAcBGCAHARggBwEYIAcBGCAHARggBwEYIAcBGCAHARggBwEYIAcBGCAHARggBwEYIAcAAAV/bW9vdgAAAGxtdmhkAAAAAAAAAAAAAAAAAAAD6AAAHOAAAQAAAQAAAAAAAAAAAAAAAAEAAAAAAAAAAAAAAAAAAAABAAAAAAAAAAAAAAAAAABAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAgAABKl0cmFrAAAAXHRraGQAAAADAAAAAAAAAAAAAAABAAAAAAAAHOAAAAAAAAAAAAAAAAEBAAAAAAEAAAAAAAAAAAAAAAAAAAABAAAAAAAAAAAAAAAAAABAAAAAAAAAAAAAAAAAAAAkZWR0cwAAABxlbHN0AAAAAAAAAAEAABzgAAAEAAABAAAAAAQhbWRpYQAAACBtZGhkAAAAAAAAAAAAAAAAAABWIgACgLFVxAAAAAAALWhkbHIAAAAAAAAAAHNvdW4AAAAAAAAAAAAAAABTb3VuZEhhbmRsZXIAAAADzG1pbmYAAAAQc21oZAAAAAAAAAAAAAAAJGRpbmYAAAAcZHJlZgAAAAAAAAABAAAADHVybCAAAAABAAADkHN0YmwAAABqc3RzZAAAAAAAAAABAAAAWm1wNGEAAAAAAAAAAQAAAAAAAAAAAAEAEAAAAABWIgAAAAAANmVzZHMAAAAAA4CAgCUAAQAEgICAF0AVAAAAAABdwAAAWOQFgICABROIVuUABoCAgAECAAAAIHN0dHMAAAAAAAAAAgAAAKAAAAQAAAAAAQAAALEAAAAcc3RzYwAAAAAAAAABAAAAAQAAAKEAAAABAAACmHN0c3oAAAAAAAAAAAAAAKEAAAAVAAAABAAAAAQAAAHUAAAAuwAAAbkAAACZAAAAoAAAAJsAAACYAAAAngAAAO8AAACTAAAAmgAAAOQAAACNAAAAhQAAAIkAAADaAAAA1AAAAH8AAACEAAAAiAAAAIYAAACMAAAAhgAAAIEAAAB9AAAAggAAAIkAAACQAAAAlwAAAIsAAACIAAAAgAAAAJUAAACOAAAAjgAAAIUAAACSAAAA2gAAAIQAAACGAAAAtQAAAJkAAACoAAAAqQAAAHkAAACIAAAAfAAAAIEAAAB1AAAAfgAAAG0AAAByAAAAfAAAAHkAAACZAAAAiAAAAIsAAACMAAAAhwAAAIYAAACJAAAAigAAAIwAAACLAAAAjwAAAIMAAACDAAAAeQAAAJcAAACrAAAAfwAAAJQAAACRAAAAiwAAAIkAAACNAAAAhgAAAMsAAACDAAAAfwAAAIYAAACJAAAAtgAAAHkAAABtAAAAjAAAAIsAAADCAAAAfwAAAIIAAACJAAAAfAAAAHkAAACVAAAAggAAAI8AAAB8AAAAdwAAAIoAAACOAAAAjwAAAIoAAACCAAAAkgAAAIgAAACPAAAAmQAAAIMAAACIAAAAyQAAAHYAAACZAAAAkQAAAHsAAAC1AAAAewAAAHoAAAC+AAAApwAAAH8AAACTAAAAjgAAAHUAAADLAAAApAAAAG4AAACMAAAAtQAAAHEAAABpAAAAtwAAAHgAAACRAAAAfQAAALkAAACLAAAAewAAAGoAAAB+AAAAewAAAIcAAACPAAAAVQAAAAQAAAAEAAAABAAAAAQAAAAEAAAABAAAAAQAAAAEAAAABAAAAAQAAAAEAAAABAAAAAQAAAAEAAAABAAAABRzdGNvAAAAAAAAAAEAAAAsAAAAGnNncGQBAAAAcm9sbAAAAAIAAAAB//8AAAAcc2JncAAAAAByb2xsAAAAAQAAAKEAAAABAAAAYnVkdGEAAABabWV0YQAAAAAAAAAhaGRscgAAAAAAAAAAbWRpcmFwcGwAAAAAAAAAAAAAAAAtaWxzdAAAACWpdG9vAAAAHWRhdGEAAAABAAAAAExhdmY2Mi4xMi4xMDM="
