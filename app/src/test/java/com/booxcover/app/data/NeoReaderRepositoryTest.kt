package com.booxcover.app.data

import org.junit.Assert.assertEquals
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
}
