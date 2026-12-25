package com.naofunyan.bookcover.data

import com.naofunyan.bookcover.preferences.ProgressFormat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NeoReaderRepositoryTest {

    @Test
    fun testTitleExtractionWithExplicitTitle() {
        val title = NeoReaderRepository.extractTitle(
            rawTitle = " The Great Gatsby ",
            rawName = "ignored.epub",
            path = "/sdcard/Books/ignored.epub"
        )
        assertEquals("The Great Gatsby", title)
    }

    @Test
    fun testTitleExtractionWithRawNameFallback() {
        val title = NeoReaderRepository.extractTitle(
            rawTitle = "   ",
            rawName = "Moby Dick",
            path = "/sdcard/Books/doc.epub"
        )
        assertEquals("Moby Dick", title)
    }

    @Test
    fun testTitleExtractionWithFilenameFallback() {
        val title = NeoReaderRepository.extractTitle(
            rawTitle = null,
            rawName = null,
            path = "/storage/4A21-0000/Download/Rascal%20Does%20Not%20Dream.v12.epub"
        )
        assertEquals("Rascal Does Not Dream.v12", title)
    }

    @Test
    fun testTitleExtractionWithPlainPath() {
        val title = NeoReaderRepository.extractTitle(
            rawTitle = "",
            rawName = "",
            path = "/sdcard/Books/Calculus_Early_Transcendentals.pdf"
        )
        assertEquals("Calculus_Early_Transcendentals", title)
    }

    @Test
    fun testTitleExtractionPreservesLiteralPlusSigns() {
        val title = NeoReaderRepository.extractTitle(
            rawTitle = null,
            rawName = null,
            path = "/storage/emulated/0/Books/C++%20Primer%205th.epub"
        )
        assertEquals("C++ Primer 5th", title)
    }

    @Test
    fun testAuthorsExtraction() {
        assertEquals(
            "Hajime Kamoshida",
            NeoReaderRepository.extractAuthors(" Hajime Kamoshida ", null)
        )
        assertEquals(
            "Author From Singular Column",
            NeoReaderRepository.extractAuthors(null, "Author From Singular Column")
        )
        assertEquals(
            "",
            NeoReaderRepository.extractAuthors(null, null)
        )
    }

    @Test
    fun testExtensionExtraction() {
        assertEquals("epub", NeoReaderRepository.extractExtension("/path/book.EPUB"))
        assertEquals("pdf", NeoReaderRepository.extractExtension("/path/doc.pdf"))
        assertEquals("cbz", NeoReaderRepository.extractExtension("/path/comic.Cbz"))
        assertEquals("", NeoReaderRepository.extractExtension("/path/filewithoutdot"))
        assertEquals("", NeoReaderRepository.extractExtension(null))
    }

    @Test
    fun testParseProgressFractionFormatAndFallback() {
        val midBook = NeoReaderRepository.parseProgress("93/539")!!
        assertEquals(93, midBook.currentPage)
        assertEquals(539, midBook.totalPages)
        assertEquals(17, midBook.percentage)
        assertEquals("17%", midBook.formatted(ProgressFormat.PERCENT))
        assertEquals("93/539", midBook.formatted(ProgressFormat.PAGE))

        val finishedBook = NeoReaderRepository.parseProgress("534/534")!!
        assertEquals(100, finishedBook.percentage)
        assertEquals("100%", finishedBook.formatted(ProgressFormat.PERCENT))
        assertEquals("534/534", finishedBook.formatted(ProgressFormat.PAGE))

        assertNull(NeoReaderRepository.parseProgress(null))
        assertNull(NeoReaderRepository.parseProgress(""))
        assertNull(NeoReaderRepository.parseProgress("10/0"))

        val recovered = NeoReaderRepository.parseProgress(
            rawProgress = null,
            extraAttributesJson = """{"backend":{"total_page":539}}""",
            statsCurrPageZeroBased = 92,
            statsReadingProgress = 17.25
        )!!
        assertEquals(93, recovered.currentPage)
        assertEquals(539, recovered.totalPages)
        assertEquals(17, recovered.percentage)

        // When Metadata.progress holds NeoReader's synthetic "1570/10000" offset while
        // OnyxStatisticsModel has currPage=92 and extraAttributes has total_page=539,
        // keep 93/539 for PAGE and use NeoReader's floored 15% for PERCENT.
        val syntheticOverriddenByLiveStats = NeoReaderRepository.parseProgress(
            rawProgress = "1570/10000",
            extraAttributesJson = """{"backend":{"total_page":539}}""",
            statsCurrPageZeroBased = 92,
            statsReadingProgress = 17.25
        )!!
        assertEquals(93, syntheticOverriddenByLiveStats.currentPage)
        assertEquals(539, syntheticOverriddenByLiveStats.totalPages)
        assertEquals(15, syntheticOverriddenByLiveStats.percentage)
        assertEquals("15%", syntheticOverriddenByLiveStats.formatted(ProgressFormat.PERCENT))
        assertEquals("93/539", syntheticOverriddenByLiveStats.formatted(ProgressFormat.PAGE))

        // When stats are absent but Metadata.progress is "1570/10000" and total_page=539,
        // scale 1570/10000 onto 539 pages and floor percentage to 15%.
        val syntheticScaledToTotalPage = NeoReaderRepository.parseProgress(
            rawProgress = "1570/10000",
            extraAttributesJson = """{"backend":{"total_page":539}}"""
        )!!
        assertEquals(85, syntheticScaledToTotalPage.currentPage)
        assertEquals(539, syntheticScaledToTotalPage.totalPages)
        assertEquals(15, syntheticScaledToTotalPage.percentage)
    }

    @Test
    fun readingProgress_isComplete_handlesEdgeCasesAccurately() {
        assertFalse(ReadingProgress(currentPage = 1, totalPages = 1, percentage = 100).isComplete)
        assertTrue(ReadingProgress(currentPage = 2, totalPages = 2, percentage = 100).isComplete)
        assertFalse(ReadingProgress(currentPage = 299, totalPages = 300, percentage = 100).isComplete)
        assertTrue(ReadingProgress(currentPage = 300, totalPages = 300, percentage = 100).isComplete)
        assertTrue(ReadingProgress(currentPage = 0, totalPages = 0, percentage = 100).isComplete)
        assertFalse(ReadingProgress(currentPage = 0, totalPages = 300, percentage = 0).isComplete)
        assertTrue(
            ReadingProgress(
                currentPage = 285,
                totalPages = 300,
                percentage = 95,
                isMarkedComplete = true
            ).isComplete
        )
    }
}
