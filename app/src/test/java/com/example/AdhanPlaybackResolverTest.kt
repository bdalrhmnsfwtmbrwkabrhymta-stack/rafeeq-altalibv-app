package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.domain.prayer.AdhanPlaybackResolver
import com.example.domain.prayer.AdhanVoiceMigration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * ترتيب مصدر صوت الأذان: الصوت المنزّل من الكتالوج الأول، وإلا الملف المدمج.
 *
 * الاختبار ده بيثبت الجزء اللي ممكن يثبت من غير جهاز: القرار والترتيب. إن
 * الصوت نفسه بيطلع من السماعة ده بيتأكد منه في التشغيل الحقيقي.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class AdhanPlaybackResolverTest {

    private val context: Context get() = ApplicationProvider.getApplicationContext()

    private fun voiceDir(): File =
        File(context.filesDir, "adhan_voices").apply { mkdirs() }

    @Test
    fun usesTheDownloadedCatalogFileWhenItExists() {
        val file = File(voiceDir(), "adhan-makkah-2011.mp3")
        file.writeBytes(ByteArray(20_000))

        val resolved = AdhanPlaybackResolver.catalogFile(context, "adhan-makkah-2011")

        assertNotNull(resolved)
        assertEquals(file.absolutePath, resolved!!.absolutePath)
        file.delete()
    }

    @Test
    fun fallsBackToNothingWhenTheFileIsMissingOrTooSmall() {
        File(voiceDir(), "adhan-madinah.mp3").delete()
        assertNull(AdhanPlaybackResolver.catalogFile(context, "adhan-madinah"))

        val tiny = File(voiceDir(), "adhan-madinah.mp3")
        tiny.writeBytes(ByteArray(10))
        assertNull(AdhanPlaybackResolver.catalogFile(context, "adhan-madinah"))
        tiny.delete()
    }

    @Test
    fun legacySelectionsMapToCatalogIds() {
        assertEquals("adhan-eg-aswan", AdhanVoiceMigration.resolve("egypt_mbc_hq"))
        assertEquals("adhan-makkah-2011", AdhanVoiceMigration.resolve("makkah_2011"))
        assertEquals("adhan-madinah", AdhanVoiceMigration.resolve("madinah_hq"))
        assertEquals("adhan-makkah-2011", AdhanVoiceMigration.resolve(""))
        assertEquals("adhan-eg-aswan", AdhanVoiceMigration.resolve("adhan-eg-aswan"))
    }

    @Test
    fun aLegacyStoredValueStillFindsTheDownloadedFile() {
        val file = File(voiceDir(), "adhan-eg-aswan.mp3")
        file.writeBytes(ByteArray(20_000))

        val resolved = AdhanPlaybackResolver.catalogFile(context, "egypt_mbc_hq")

        assertEquals(file.absolutePath, resolved?.absolutePath)
        file.delete()
    }
}
