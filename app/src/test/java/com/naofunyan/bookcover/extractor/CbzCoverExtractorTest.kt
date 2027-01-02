package com.naofunyan.bookcover.extractor

import android.os.ParcelFileDescriptor
import com.naofunyan.bookcover.storage.FileProbeResult
import com.naofunyan.bookcover.storage.StorageAccessor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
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

    private fun fakeZip(entries: Map<String, ByteArray>): ZipArchiveAccess = object : BaseZipArchiveAccess() {
        private val names = entries.keys.toList()
        override fun getEntryNames(): List<String> = names
        override fun hasExactEntry(entryName: String): Boolean = entries.containsKey(entryName)
        override fun openEntryStream(entryName: String): InputStream? {
            val exact = findEntryNameIgnoreCase(entryName) ?: return null
            return entries[exact]?.let { ByteArrayInputStream(it) }
        }
        override fun close() = Unit
    }

    @Test
    fun testComicInfoSmartDefault_rootSingleFolderMultiFlagAndSecurityGuards() {
        // 1. Official CBZ without ComicInfo.xml or cover.* defaults to index 0, isSmartDefault = false
        val officialCandidates = listOf("001.jpg", "002.jpg", "003.jpg")
        val officialZip = fakeZip(officialCandidates.associateWith { byteArrayOf(1) })
        assertEquals(0 to false, CbzCoverExtractor.resolveSmartDefaultIndex(officialZip, officialCandidates))

        // 2. Root ComicInfo.xml tagging Advertisement on 0 and FrontCover on 1
        val rootComicInfo = """
            <?xml version="1.0" encoding="utf-8"?>
            <ComicInfo>
              <Pages>
                <Page Image="0" Type="Advertisement" />
                <Page Image="1" Type="FrontCover" />
                <Page Image="2" Type="Story" />
              </Pages>
            </ComicInfo>
        """.trimIndent().toByteArray(Charsets.UTF_8)
        val rootZip = fakeZip(
            mapOf(
                "001.jpg" to byteArrayOf(1),
                "002.jpg" to byteArrayOf(2),
                "003.jpg" to byteArrayOf(3),
                "ComicInfo.xml" to rootComicInfo
            )
        )
        assertEquals(1 to true, CbzCoverExtractor.resolveSmartDefaultIndex(rootZip, officialCandidates))

        // 3. Single-folder-wrapped ComicInfo.xml with ComicInfo v2.0 multi-flag Type="FrontCover DoublePage"
        val wrappedCandidates = listOf("Vol01/001.jpg", "Vol01/002.jpg", "Vol01/003.jpg")
        assertEquals("Vol01/", CbzCoverExtractor.resolveSingleRootFolderPrefix(wrappedCandidates))
        assertNull(CbzCoverExtractor.resolveSingleRootFolderPrefix(listOf("Vol01/001.jpg", "Vol02/001.jpg")))

        val multiFlagXml = """
            <ComicInfo>
              <Pages>
                <Page Image="0" Type="InnerCover" />
                <Page Image="2" Type="DoublePage frontcover" />
              </Pages>
            </ComicInfo>
        """.trimIndent().toByteArray(Charsets.UTF_8)
        assertEquals(2, CbzCoverExtractor.parseComicInfoFrontCoverIndex(ByteArrayInputStream(multiFlagXml)))
        assertEquals(2, CbzCoverExtractor.parseComicInfoFrontCoverIndexDom(ByteArrayInputStream(multiFlagXml)))
        val wrappedZip = fakeZip(
            mapOf(
                "Vol01/001.jpg" to byteArrayOf(1),
                "Vol01/002.jpg" to byteArrayOf(2),
                "Vol01/003.jpg" to byteArrayOf(3),
                "Vol01/ComicInfo.xml" to multiFlagXml
            )
        )
        assertEquals(2 to true, CbzCoverExtractor.resolveSmartDefaultIndex(wrappedZip, wrappedCandidates))

        // 4. Named cover.* / frontcover.* detection ignores backcover.* and nested chapter covers
        val namedCandidates = listOf("001.jpg", "002.jpg", "backcover.jpg", "cover.jpg")
        assertEquals(3, CbzCoverExtractor.findNamedCoverIndex(namedCandidates))
        assertEquals(
            3 to true,
            CbzCoverExtractor.resolveSmartDefaultIndex(
                fakeZip(namedCandidates.associateWith { byteArrayOf(1) }),
                namedCandidates
            )
        )
        assertEquals(1, CbzCoverExtractor.findNamedCoverIndex(listOf("Vol01/001.jpg", "Vol01/FrontCover.PNG")))
        assertNull(CbzCoverExtractor.findNamedCoverIndex(listOf("Vol01/ch1/001.jpg", "Vol01/ch1/cover.jpg")))

        // 5. Malformed, oversized (> 256 KB), and DOCTYPE ComicInfo.xml fail closed to filename / index 0
        val doctypeXml = """
            <!DOCTYPE foo [<!ENTITY xxe "bad">]>
            <ComicInfo><Pages><Page Image="1" Type="FrontCover"/></Pages></ComicInfo>
        """.trimIndent().toByteArray(Charsets.UTF_8)
        assertNull(CbzCoverExtractor.parseComicInfoFrontCoverIndex(ByteArrayInputStream(doctypeXml)))
        assertNull(CbzCoverExtractor.parseComicInfoFrontCoverIndexDom(ByteArrayInputStream(doctypeXml)))

        val malformedXml = "<ComicInfo><Pages><Page Image=\"1\" Type=\"FrontCover\"".toByteArray(Charsets.UTF_8)
        assertNull(CbzCoverExtractor.parseComicInfoFrontCoverIndex(ByteArrayInputStream(malformedXml)))

        val oversizedXml = ("<ComicInfo><!-- " + "a".repeat(260 * 1024) + " --><Pages><Page Image=\"1\" Type=\"FrontCover\"/></Pages></ComicInfo>")
            .toByteArray(Charsets.UTF_8)
        assertNull(CbzCoverExtractor.parseComicInfoFrontCoverIndex(ByteArrayInputStream(oversizedXml)))

        val fallbackToNamedZip = fakeZip(
            mapOf(
                "001.jpg" to byteArrayOf(1),
                "002.jpg" to byteArrayOf(2),
                "backcover.jpg" to byteArrayOf(3),
                "cover.jpg" to byteArrayOf(4),
                "ComicInfo.xml" to doctypeXml
            )
        )
        assertEquals(3 to true, CbzCoverExtractor.resolveSmartDefaultIndex(fallbackToNamedZip, namedCandidates))

        // 6. Out-of-bounds / negative / non-numeric / substring-trap ComicInfo falls through to cover.jpg
        val outOfBoundsXml = """
            <ComicInfo><Pages>
              <Page Image="1" Type="FrontCoverBack" />
              <Page Image="-2" Type="FrontCover" />
              <Page Image="two" Type="FrontCover" />
              <Page Image="99" Type="FrontCover" />
            </Pages></ComicInfo>
        """.trimIndent().toByteArray(Charsets.UTF_8)
        val oobFallbackZip = fakeZip(
            mapOf(
                "001.jpg" to byteArrayOf(1),
                "002.jpg" to byteArrayOf(2),
                "backcover.jpg" to byteArrayOf(3),
                "cover.jpg" to byteArrayOf(4),
                "ComicInfo.xml" to outOfBoundsXml
            )
        )
        assertEquals(3 to true, CbzCoverExtractor.resolveSmartDefaultIndex(oobFallbackZip, namedCandidates))

        // 7. Multi-folder archive ignores nested chapter ComicInfo.xml and defaults to index 0
        val multiFolderCandidates = listOf("ch1/001.jpg", "ch1/002.jpg", "ch2/001.jpg")
        val nestedXml = """<ComicInfo><Pages><Page Image="1" Type="FrontCover"/></Pages></ComicInfo>"""
            .toByteArray(Charsets.UTF_8)
        val multiFolderZip = fakeZip(
            mapOf(
                "ch1/001.jpg" to byteArrayOf(1),
                "ch1/002.jpg" to byteArrayOf(2),
                "ch2/001.jpg" to byteArrayOf(3),
                "ch1/ComicInfo.xml" to nestedXml
            )
        )
        assertEquals(0 to false, CbzCoverExtractor.resolveSmartDefaultIndex(multiFolderZip, multiFolderCandidates))
    }
}
