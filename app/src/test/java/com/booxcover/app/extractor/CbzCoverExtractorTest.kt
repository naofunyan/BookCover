package com.booxcover.app.extractor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CbzCoverExtractorTest {

    @Test
    fun testIsCandidateImageEntry() {
        // Legitimate comic image files
        assertTrue(CbzCoverExtractor.isCandidateImageEntry("001.jpg"))
        assertTrue(CbzCoverExtractor.isCandidateImageEntry("Manga/Chapter1/page_01.png"))
        assertTrue(CbzCoverExtractor.isCandidateImageEntry("cover.webp"))
        assertTrue(CbzCoverExtractor.isCandidateImageEntry("Vol01/cover.jpeg"))

        // Directories
        assertFalse(CbzCoverExtractor.isCandidateImageEntry("Manga/"))
        assertFalse(CbzCoverExtractor.isCandidateImageEntry("Manga/Chapter1/"))

        // macOS resource forks and AppleDouble files
        assertFalse(CbzCoverExtractor.isCandidateImageEntry("__MACOSX/._001.jpg"))
        assertFalse(CbzCoverExtractor.isCandidateImageEntry("Chapter1/._cover.jpg"))
        assertFalse(CbzCoverExtractor.isCandidateImageEntry(".DS_Store"))
        assertFalse(CbzCoverExtractor.isCandidateImageEntry("Folder/.DS_Store"))

        // Hidden files
        assertFalse(CbzCoverExtractor.isCandidateImageEntry(".hidden_image.jpg"))
        assertFalse(CbzCoverExtractor.isCandidateImageEntry("Chapter1/.hidden.png"))

        // Windows & XML junk
        assertFalse(CbzCoverExtractor.isCandidateImageEntry("Thumbs.db"))
        assertFalse(CbzCoverExtractor.isCandidateImageEntry("folder/Thumbs.db"))
        assertFalse(CbzCoverExtractor.isCandidateImageEntry("desktop.ini"))
        assertFalse(CbzCoverExtractor.isCandidateImageEntry("ComicInfo.xml"))
        assertFalse(CbzCoverExtractor.isCandidateImageEntry("info.txt"))
    }

    @Test
    fun testNaturalOrderComparator() {
        val list = listOf(
            "page_10.jpg",
            "page_1.jpg",
            "page_2.jpg",
            "page_20.jpg",
            "page_03.jpg"
        )
        val sorted = list.sortedWith(CbzCoverExtractor.naturalOrderComparator)
        assertEquals(
            listOf("page_1.jpg", "page_2.jpg", "page_03.jpg", "page_10.jpg", "page_20.jpg"),
            sorted
        )

        val simpleNums = listOf("10.png", "1.png", "2.png")
        assertEquals(
            listOf("1.png", "2.png", "10.png"),
            simpleNums.sortedWith(CbzCoverExtractor.naturalOrderComparator)
        )

        val zeroPrefixed = listOf("01.jpg", "1.jpg", "02.jpg")
        assertEquals(
            listOf("1.jpg", "01.jpg", "02.jpg"),
            zeroPrefixed.sortedWith(CbzCoverExtractor.naturalOrderComparator)
        )
    }
}
