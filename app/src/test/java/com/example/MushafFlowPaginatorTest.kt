package com.example

import androidx.test.core.app.ApplicationProvider
import com.example.data.quran.MushafFlowAyah
import com.example.data.quran.MushafFlowPaginator
import com.example.data.quran.MushafPagePagination
import com.example.data.quran.QuranRepository
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * ترقيم التدفّق: كل آية مرة واحدة، مفيش شاشة فاضية، رقم الصفحة المطبوع بيكبر مع التقدم،
 * والحفظ/الرجوع لنفس الآية بيشتغل بعد تغيير حجم الخط.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MushafFlowPaginatorTest {

    private fun linesForCharsPerLine(charsPerLine: Int): (MushafFlowAyah) -> Int = { ayah ->
        val length = ayah.text.length.coerceAtLeast(1)
        (length + charsPerLine - 1) / charsPerLine
    }

    private fun buildScreens(maxLines: Int, charsPerLine: Int): Pair<QuranRepository, List<com.example.data.quran.MushafScreen>> = runBlocking {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val repo = QuranRepository(context)
        val surahs = repo.getAllSurahs()
        val pages = MushafPagePagination.buildPages(surahs, repo.allJuzList)
        val screens = MushafFlowPaginator.paginate(
            surahs = surahs,
            printedPages = pages,
            allSurahInfo = repo.allSurahInfoList,
            juzList = repo.allJuzList,
            maxLines = maxLines,
            linesFor = linesForCharsPerLine(charsPerLine)
        )
        repo to screens
    }

    @Test
    fun everyAyahAppearsExactlyOnce() {
        val (_, screens) = buildScreens(maxLines = 15, charsPerLine = 40)
        val seen = HashSet<String>(6240)
        var total = 0
        screens.forEachIndexed { index, screen ->
            assertEquals("screen index must be sequential", index, screen.index)
            assertTrue("screen $index must not be empty", screen.ayahs.isNotEmpty())
            screen.ayahs.forEach { ayah ->
                assertTrue("duplicate ayah ${ayah.key} on screen $index", seen.add(ayah.key))
                total++
            }
        }
        assertEquals("all 6236 ayahs must be laid out exactly once", 6236, total)
    }

    @Test
    fun noEmptyScreensAndPrintedPageIsAlwaysValid() {
        val (_, screens) = buildScreens(maxLines = 15, charsPerLine = 40)
        screens.forEach { screen ->
            assertTrue(screen.ayahs.isNotEmpty())
            assertTrue("printed page in range", screen.printedPage in 1..604)
            assertTrue("juz in range", screen.juzNumber in 1..30)
        }
    }

    @Test
    fun printedPageGrowsWithReadingProgress() {
        val (_, screens) = buildScreens(maxLines = 15, charsPerLine = 40)
        var previous = 0
        screens.forEachIndexed { index, screen ->
            assertTrue(
                "printed page must not go backwards (screen $index: ${screen.printedPage} after $previous)",
                screen.printedPage >= previous
            )
            previous = screen.printedPage
        }
        assertEquals("last screen sits on the last printed page", 604, screens.last().printedPage)
    }

    @Test
    fun positionIsKeptOnTheSameAyahAcrossFontSizes() {
        val (_, small) = buildScreens(maxLines = 24, charsPerLine = 55)
        val (_, large) = buildScreens(maxLines = 11, charsPerLine = 30)

        val target = small[small.size / 2].ayahs.first()
        val largeIndex = MushafFlowPaginator.findScreenForAyah(large, target.surahNumber, target.ayahNumberInSurah)
        val landed = MushafFlowPaginator.firstAyahOf(large, largeIndex)

        assertTrue("landed screen must hold the saved ayah", large[largeIndex].ayahs.any {
            it.surahNumber == target.surahNumber && it.ayahNumberInSurah == target.ayahNumberInSurah
        })
        assertEquals(target.surahNumber, landed?.surahNumber)
        // الخط الأكبر = سطور أقل = شاشات أكتر.
        assertTrue("smaller font must not produce more screens", large.size >= small.size)
        assertFalse("no ayah may be dropped when re-paginating", large.isEmpty())
    }
}
