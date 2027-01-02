package com.naofunyan.bookcover.extractor

import android.app.Application
import android.os.ParcelFileDescriptor
import com.naofunyan.bookcover.data.ActiveBook
import com.naofunyan.bookcover.storage.FileProbeResult
import com.naofunyan.bookcover.storage.StorageAccessor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class ParserSecurityTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun zipEntryNameValidation_rejectsTraversalAbsoluteDriveAndNullPaths() {
        assertTrue(isSafeZipEntryName("OEBPS/Images/cover.jpg"))
        assertTrue(isSafeZipEntryName("cover.png"))
        assertTrue(isSafeZipEntryName("Manga/Vol 1/001.webp"))
        assertTrue(isSafeZipEntryName("dir/..hidden/file.jpg")) // not a '..' segment

        assertFalse(isSafeZipEntryName(""))
        assertFalse(isSafeZipEntryName("   "))
        assertFalse(isSafeZipEntryName("../etc/passwd"))
        assertFalse(isSafeZipEntryName("OEBPS/../../secret.jpg"))
        assertFalse(isSafeZipEntryName("OEBPS\\..\\..\\secret.jpg"))
        assertFalse(isSafeZipEntryName("/etc/passwd"))
        assertFalse(isSafeZipEntryName("\\windows\\system32\\cmd.exe"))
        assertFalse(isSafeZipEntryName("C:\\cover.jpg"))
        assertFalse(isSafeZipEntryName("c:/cover.jpg"))
        assertFalse(isSafeZipEntryName("cover\u0000.jpg"))

        assertFalse(CbzCoverExtractor.isCandidateImageEntry("../escape.jpg"))
        assertFalse(CbzCoverExtractor.isCandidateImageEntry("/abs/cover.png"))
        assertFalse(CbzCoverExtractor.isCandidateImageEntry("C:\\cover.jpg"))
    }

    @Test
    fun allZipReaders_filterTraversalEntriesAndRejectHighRatioZipBombs() {
        // 2 MB of zeroes compresses to ~2 KB (~1000:1 ratio) -> well below 25 MB cap, caught by ratio guard!
        val zipFile = tempFolder.newFile("hostile_archive.zip")
        ZipOutputStream(FileOutputStream(zipFile)).use { zos ->
            zos.putNextEntry(ZipEntry("../evil.jpg"))
            zos.write("malicious".toByteArray())
            zos.closeEntry()

            zos.putNextEntry(ZipEntry("/etc/passwd"))
            zos.write("root:x:0:0".toByteArray())
            zos.closeEntry()

            zos.putNextEntry(ZipEntry("safe.txt"))
            zos.write("safe-content".toByteArray())
            zos.closeEntry()

            zos.putNextEntry(ZipEntry("ratio_bomb.bin"))
            val chunk = ByteArray(64 * 1024)
            repeat(32) { zos.write(chunk) } // 2 MB of zeroes -> ratio ~1000:1
            zos.closeEntry()
        }

        // 1. RandomAccessZipArchive
        RandomAccessZipArchive(ZipFile(zipFile)).use { zip ->
            assertFalse(zip.getEntryNames().contains("../evil.jpg"))
            assertFalse(zip.getEntryNames().contains("/etc/passwd"))
            assertTrue(zip.getEntryNames().contains("safe.txt"))
            assertNull(zip.openEntryStream("../evil.jpg"))
            assertNull(zip.openEntryStream("/etc/passwd"))
            assertNull("High compression-ratio zip bomb must be rejected", zip.openEntryStream("ratio_bomb.bin"))
            assertEquals("safe-content", zip.openEntryStream("safe.txt")!!.bufferedReader().use { it.readText() })
        }

        // 2. FileChannelZipArchive
        FileInputStream(zipFile).use { fis ->
            val archive = FileChannelZipArchive.open(fis.channel, listOf(fis))
            assertNotNull(archive)
            archive!!.use { zip ->
                assertFalse(zip.getEntryNames().contains("../evil.jpg"))
                assertFalse(zip.getEntryNames().contains("/etc/passwd"))
                assertNull(zip.openEntryStream("../evil.jpg"))
                assertNull("High compression-ratio zip bomb must be rejected", zip.openEntryStream("ratio_bomb.bin"))
                assertEquals("safe-content", zip.openEntryStream("safe.txt")!!.bufferedReader().use { it.readText() })
            }
        }

        // 3. SequentialZipArchive
        SequentialZipArchive { FileInputStream(zipFile) }.use { zip ->
            assertFalse(zip.getEntryNames().contains("../evil.jpg"))
            assertFalse(zip.getEntryNames().contains("/etc/passwd"))
            assertNull(zip.openEntryStream("../evil.jpg"))
            assertNull("High compression-ratio zip bomb must be rejected", zip.openEntryStream("ratio_bomb.bin"))
            assertEquals("safe-content", zip.openEntryStream("safe.txt")!!.bufferedReader().use { it.readText() })
        }
    }

    @Test
    fun opfParsers_rejectXxeBillionLaughsAndOversizedXml() {
        val billionLaughsOpf = """
            <?xml version="1.0" encoding="UTF-8"?>
            <!DOCTYPE lolz [
              <!ENTITY lol "lol">
              <!ENTITY lol2 "&lol;&lol;&lol;&lol;&lol;&lol;&lol;&lol;&lol;&lol;">
              <!ENTITY lol3 "&lol2;&lol2;&lol2;&lol2;&lol2;&lol2;&lol2;&lol2;&lol2;&lol2;">
              <!ENTITY lol4 "&lol3;&lol3;&lol3;&lol3;&lol3;&lol3;&lol3;&lol3;&lol3;&lol3;">
            ]>
            <package xmlns="http://www.idpf.org/2007/opf" version="3.0">
              <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
                <dc:title>&lol4;</dc:title>
              </metadata>
            </package>
        """.trimIndent()

        val xxeContainer = """
            <?xml version="1.0"?>
            <!DOCTYPE container [
              <!ENTITY xxe SYSTEM "file:///etc/passwd">
            ]>
            <container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
              <rootfiles><rootfile full-path="&xxe;"/></rootfiles>
            </container>
        """.trimIndent()

        val domParser = DomOpfXmlParser()
        // DOCTYPE must be disallowed cleanly (returning empty / null without expanding)
        val domOpf = domParser.parseOpf(ByteArrayInputStream(billionLaughsOpf.toByteArray()))
        assertNull("DomOpfXmlParser must disallow DOCTYPE / Billion Laughs", domOpf.dcTitle)
        assertNull(
            "DomOpfXmlParser must disallow DOCTYPE in container.xml",
            domParser.parseContainerXml(ByteArrayInputStream(xxeContainer.toByteArray()))
        )

        // Oversized XML (> 2 MB) must be rejected cleanly by BoundedInputStream
        val hugeXml = "<package><metadata><dc:title>" + "A".repeat(2_200_000) + "</dc:title></metadata></package>"
        val oversized = domParser.parseOpf(ByteArrayInputStream(hugeXml.toByteArray()))
        assertNull("Oversized OPF XML > 2 MB must be rejected", oversized.dcTitle)

        // Also test AndroidXmlPullParser when available under Robolectric
        val pullParser = AndroidXmlPullParser()
        val pullOpf = pullParser.parseOpf(ByteArrayInputStream(billionLaughsOpf.toByteArray()))
        assertTrue(
            "AndroidXmlPullParser must never expand Billion Laughs entities",
            pullOpf.dcTitle == null || pullOpf.dcTitle.length < 100
        )
        val pullOversized = pullParser.parseOpf(ByteArrayInputStream(hugeXml.toByteArray()))
        assertNull("AndroidXmlPullParser must bound XML input size", pullOversized.dcTitle)
    }

    @Test
    fun bitmapDecodeUtils_rejectsOversizedImageDimensionHeadersWithoutAllocating() {
        // Minimal PNG with valid signature + IHDR claiming 65000 x 65000 pixels
        val craftedPng = buildCraftedPngHeader(width = 65_000, height = 65_000)

        assertFalse(BitmapDecodeUtils.isSafeSourceDimensions(65_000, 65_000))
        assertFalse(BitmapDecodeUtils.isSafeSourceDimensions(25_000, 100))
        assertFalse(BitmapDecodeUtils.isSafeSourceDimensions(15_000, 15_000)) // 225M > 200M px
        assertTrue(BitmapDecodeUtils.isSafeSourceDimensions(12_000, 16_000)) // 192M <= 200M px

        assertNull(
            "Oversized PNG header must be rejected by decodeBounds",
            BitmapDecodeUtils.decodeBounds { ByteArrayInputStream(craftedPng) }
        )
        val wideBannerPng = buildCraftedPngHeader(width = 25_000, height = 100)
        assertNull(
            "Over-wide PNG header must be rejected by decodeBounds",
            BitmapDecodeUtils.decodeBounds { ByteArrayInputStream(wideBannerPng) }
        )
        assertNull(
            "Oversized knownBounds must be rejected by decodeSampledBitmap",
            BitmapDecodeUtils.decodeSampledBitmap(
                openStream = { ByteArrayInputStream(craftedPng) },
                reqWidth = 1264,
                reqHeight = 1680,
                knownBounds = ImageDimensions(65_000, 65_000)
            )
        )
    }

    @Test
    fun mobiParser_rejectsCraftedRecordCountsAndTruncatedHeadersCleanly() {
        // PalmDB header claiming 60,000 records (> MAX_PALMDB_RECORDS)
        val header = ByteBuffer.allocate(78).order(ByteOrder.BIG_ENDIAN)
        header.position(60)
        header.put("BOOKMOBI".toByteArray(Charsets.US_ASCII))
        header.position(76)
        header.putShort(60_000.toShort())

        val badMobi = tempFolder.newFile("huge_records.mobi").apply { writeBytes(header.array()) }
        FileInputStream(badMobi).use { fis ->
            assertNull(
                "PalmDB claiming > MAX_PALMDB_RECORDS must be rejected",
                MobiCoverExtractor.parsePalmDbRecordSpans(fis.channel)
            )
        }

        // Crafted EXTH header claiming 0x7FFFFFFF records in a small buffer must terminate immediately
        val buf = ByteBuffer.allocate(16 + 232 + 12).order(ByteOrder.BIG_ENDIAN)
        buf.position(16)
        buf.put("MOBI".toByteArray(Charsets.US_ASCII))
        buf.putInt(232) // headerLength
        buf.putInt(2)
        buf.putInt(65001)
        buf.putInt(1)
        buf.putInt(6)
        buf.putInt(128, 0x40) // hasExth
        buf.position(16 + 232)
        buf.put("EXTH".toByteArray(Charsets.US_ASCII))
        buf.putInt(12)
        buf.putInt(0x7FFFFFFF) // malicious record count

        val parsed = MobiCoverExtractor.parseMobiHeaderRecord(buf.array())
        assertNotNull("Truncated EXTH loop must terminate cleanly without hanging", parsed)
        assertNull(parsed!!.coverOffset)
    }

    @Test
    fun coverExtractor_catchesUnexpectedErrorsAtBoundary() {
        val throwingAccessor = object : StorageAccessor {
            override val flavorName: String = "test"
            override fun hasStoragePermission(): Boolean = true
            override fun getPermissionSummary(): String = "ok"
            override fun openParcelFileDescriptor(path: String): ParcelFileDescriptor = throw OutOfMemoryError("simulated OOM")
            override fun openInputStream(path: String): InputStream = throw OutOfMemoryError("simulated OOM")
            override fun resolveDirectFile(path: String): File = throw OutOfMemoryError("simulated OOM")
            override fun probeFileAccess(path: String): FileProbeResult = FileProbeResult(false, -1, false, "")
        }

        val extractor = CoverExtractor(epubExtractor = EpubCoverExtractor(DomOpfXmlParser()))
        val res = extractor.extractCover(
            storageAccessor = throwingAccessor,
            book = ActiveBook(
                uuid = "oom-book",
                title = "Evil Book",
                authors = "",
                nativeAbsolutePath = "/storage/emulated/0/Books/evil.epub",
                lastAccessMillis = 1L,
                extension = "epub",
                querySyntaxUsed = "test"
            ),
            reqWidth = 1264,
            reqHeight = 1680
        )
        assertTrue("Expected NoCoverFound instead of crashing on OOM, got $res", res is CoverExtractionResult.NoCoverFound)
    }

    @Test
    fun comicInfoPullParser_enforcesXxeDepthEventCapTokenMatchingAndMalformedRejection() {
        val pullFactory = org.xmlpull.v1.XmlPullParserFactory.newInstance()

        // 1. Valid ComicInfo v2.0 whitespace-delimited token & case-insensitive attributes
        val validXml = """
            <?xml version="1.0" encoding="utf-8"?>
            <ComicInfo>
              <Pages>
                <Page Image="0" Type="FrontCoverBack" />
                <Page Image="1" Type="InnerFrontCover" />
                <Page Image="-1" Type="FrontCover" />
                <Page Image="abc" Type="FrontCover" />
                <page image=" 2 " type="DoublePage frontcover" />
              </Pages>
            </ComicInfo>
        """.trimIndent().toByteArray(Charsets.UTF_8)
        assertEquals(
            2,
            CbzCoverExtractor.parseComicInfoFrontCoverIndexPull(pullFactory, ByteArrayInputStream(validXml))
        )

        // 2. Substring traps alone must not match
        val substringOnlyXml = """
            <ComicInfo><Pages>
              <Page Image="1" Type="FrontCoverBack" />
              <Page Image="2" Type="InnerFrontCover" />
            </Pages></ComicInfo>
        """.trimIndent().toByteArray(Charsets.UTF_8)
        assertNull(
            CbzCoverExtractor.parseComicInfoFrontCoverIndexPull(pullFactory, ByteArrayInputStream(substringOnlyXml))
        )

        // 3. DOCTYPE / XXE payload rejected cleanly by Android KXmlParser
        val xxeXml = """
            <?xml version="1.0"?>
            <!DOCTYPE foo [<!ENTITY xxe SYSTEM "file:///etc/passwd">]>
            <ComicInfo><Pages><Page Image="1" Type="FrontCover"/></Pages></ComicInfo>
        """.trimIndent().toByteArray(Charsets.UTF_8)
        assertNull(
            "Android XmlPullParser must reject DOCTYPE in ComicInfo.xml",
            CbzCoverExtractor.parseComicInfoFrontCoverIndexPull(pullFactory, ByteArrayInputStream(xxeXml))
        )

        // 4. Malformed unclosed XML rejected cleanly
        val malformedXml = "<ComicInfo><Pages><Page Image=\"1\" Type=\"FrontCover\"".toByteArray(Charsets.UTF_8)
        assertNull(
            CbzCoverExtractor.parseComicInfoFrontCoverIndexPull(pullFactory, ByteArrayInputStream(malformedXml))
        )

        // 5. Oversized > 256 KB rejected cleanly
        val oversizedXml = ("<ComicInfo><!-- " + "x".repeat(260 * 1024) + " --><Pages><Page Image=\"1\" Type=\"FrontCover\"/></Pages></ComicInfo>")
            .toByteArray(Charsets.UTF_8)
        assertNull(
            CbzCoverExtractor.parseComicInfoFrontCoverIndexPull(pullFactory, ByteArrayInputStream(oversizedXml))
        )

        // 6. Excessive XML nesting depth (> MAX_XML_NESTING_DEPTH) aborted cleanly
        val depth = MAX_XML_NESTING_DEPTH + 10
        val deepXml = buildString {
            append("<ComicInfo>")
            repeat(depth) { append("<a>") }
            append("<Page Image=\"1\" Type=\"FrontCover\"/>")
            repeat(depth) { append("</a>") }
            append("</ComicInfo>")
        }.toByteArray(Charsets.UTF_8)
        assertNull(
            "Deeply nested ComicInfo.xml must abort cleanly",
            CbzCoverExtractor.parseComicInfoFrontCoverIndexPull(pullFactory, ByteArrayInputStream(deepXml))
        )

        // 7. Event-cap exhaustion (> 10,000 events) stops before reaching trailing Page tag
        val manyEventsXml = buildString {
            append("<ComicInfo><Pages>")
            repeat(5_500) { append("<X/>") } // 11,000+ START_TAG/END_TAG events
            append("<Page Image=\"1\" Type=\"FrontCover\"/>")
            append("</Pages></ComicInfo>")
        }.toByteArray(Charsets.UTF_8)
        assertNull(
            "Event cap must bound ComicInfo.xml parsing work",
            CbzCoverExtractor.parseComicInfoFrontCoverIndexPull(pullFactory, ByteArrayInputStream(manyEventsXml))
        )
    }

    private fun buildCraftedPngHeader(width: Int, height: Int): ByteArray {
        val baos = ByteArrayOutputStream()
        val dos = DataOutputStream(baos)
        dos.write(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A))
        val ihdr = ByteBuffer.allocate(13)
            .putInt(width)
            .putInt(height)
            .put(8) // bit depth
            .put(2) // RGB
            .put(0)
            .put(0)
            .put(0)
            .array()
        val type = "IHDR".toByteArray(Charsets.US_ASCII)
        val crc = CRC32().apply {
            update(type)
            update(ihdr)
        }.value.toInt()
        dos.writeInt(13)
        dos.write(type)
        dos.write(ihdr)
        dos.writeInt(crc)
        dos.flush()
        return baos.toByteArray()
    }
}
