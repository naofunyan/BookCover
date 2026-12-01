package com.naofunyan.bookcover.extractor

import android.os.ParcelFileDescriptor
import com.naofunyan.bookcover.storage.FileProbeResult
import com.naofunyan.bookcover.storage.StorageAccessor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.io.InputStream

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

    @Test
    fun testNaturalOrderComparatorMaintainsTransitivityWithUnicodeFullwidthDigits() {
        // Verify strict weak ordering across ASCII digits, Latin letters, and fullwidth Japanese digits
        val cmp = CbzCoverExtractor.naturalOrderComparator
        val a = "10.jpg"
        val b = "a.jpg"
        val c = "\uFF11.jpg" // fullwidth '１'
        assertTrue(cmp.compare(a, b) < 0)
        assertTrue(cmp.compare(b, c) < 0)
        assertTrue(cmp.compare(a, c) < 0)

        // >= 32 items triggers TimSort merge checks that throw IllegalArgumentException on contract violations
        val mixedMangaPages = buildList {
            for (i in 1..15) {
                add("${16 - i}.jpg")
                add("cover_${('a' + (i % 10))}.jpg")
                add("\uFF10\uFF11_${i}.jpg")
                add("\uFF11.jpg")
            }
        }
        val sorted = mixedMangaPages.sortedWith(cmp)
        assertEquals(mixedMangaPages.size, sorted.size)
    }

    @Test
    fun testCorruptOrMalformedArchiveReturnsNoCoverFoundWithoutThrowing() {
        // Raw ZIP local file header with invalid UTF-8 bytes in filename (simulates Shift-JIS/CP932 CBZ)
        val badUtf8Zip = byteArrayOf(
            0x50, 0x4B, 0x03, 0x04, // local file header sig
            0x14, 0x00,             // version
            0x00, 0x00,             // flags
            0x00, 0x00,             // stored
            0x00, 0x00, 0x00, 0x00, // mod time/date
            0x00, 0x00, 0x00, 0x00, // crc32
            0x00, 0x00, 0x00, 0x00, // comp size
            0x00, 0x00, 0x00, 0x00, // uncomp size
            0x04, 0x00,             // filename len = 4
            0x00, 0x00,             // extra len = 0
            0x82.toByte(), 0xA0.toByte(), 0x82.toByte(), 0xA2.toByte() // invalid UTF-8 (Shift-JIS)
        )
        val streamOnlyAccessor = object : StorageAccessor {
            override val flavorName: String = "test"
            override fun hasStoragePermission(): Boolean = true
            override fun getPermissionSummary(): String = "test"
            override fun openInputStream(path: String): InputStream = ByteArrayInputStream(badUtf8Zip)
            override fun openParcelFileDescriptor(path: String): ParcelFileDescriptor? = null
            override fun resolveDirectFile(path: String): File? = null
            override fun probeFileAccess(path: String): FileProbeResult =
                FileProbeResult(true, badUtf8Zip.size.toLong(), false, "test")
        }

        val result = CbzCoverExtractor().extractCover(streamOnlyAccessor, "/Books/manga.cbz", 400, 600)
        assertTrue("Expected NoCoverFound, got $result", result is CoverExtractionResult.NoCoverFound)

        // Throwing stream provider must also return NoCoverFound rather than crashing
        val throwingAccessor = object : StorageAccessor by streamOnlyAccessor {
            override fun openInputStream(path: String): InputStream {
                throw IOException("Simulated FUSE read error")
            }
        }
        val errResult = CbzCoverExtractor().extractCover(throwingAccessor, "/Books/broken.cbz", 400, 600)
        assertTrue("Expected NoCoverFound on IOException, got $errResult", errResult is CoverExtractionResult.NoCoverFound)
    }
}
