package com.naofunyan.bookcover.extractor

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color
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
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.Charset

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MobiCoverExtractorTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private class TestFileStorageAccessor(
        private val files: Map<String, File>,
        private val exposeDirectFile: Boolean = true,
        private val exposePfd: Boolean = true
    ) : StorageAccessor {
        override val flavorName: String = if (exposeDirectFile) "github" else "play"
        override fun hasStoragePermission(): Boolean = true
        override fun getPermissionSummary(): String = "Granted"

        override fun openParcelFileDescriptor(path: String): ParcelFileDescriptor? {
            if (!exposePfd) return null
            val f = files[path] ?: return null
            return ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY)
        }

        override fun openInputStream(path: String): InputStream? {
            val f = files[path] ?: return null
            return FileInputStream(f)
        }

        override fun resolveDirectFile(path: String): File? {
            return if (exposeDirectFile) files[path] else null
        }

        override fun probeFileAccess(path: String): FileProbeResult {
            val f = files[path]
            return FileProbeResult(f != null, f?.length() ?: -1L, exposePfd && f != null, "test")
        }
    }

    private fun createTestImageBytes(
        width: Int,
        height: Int,
        color: Int,
        format: Bitmap.CompressFormat = Bitmap.CompressFormat.PNG
    ): ByteArray {
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(color)
        val out = ByteArrayOutputStream()
        bmp.compress(format, 100, out)
        bmp.recycle()
        return out.toByteArray()
    }

    private fun buildExthHeader(records: List<Pair<Int, ByteArray>>): ByteArray {
        val body = ByteArrayOutputStream()
        for ((type, payload) in records) {
            val len = 8 + payload.size
            val hdr = ByteBuffer.allocate(8).order(ByteOrder.BIG_ENDIAN)
                .putInt(type)
                .putInt(len)
                .array()
            body.write(hdr)
            body.write(payload)
        }
        val bodyBytes = body.toByteArray()
        val totalLen = 12 + bodyBytes.size
        val exth = ByteBuffer.allocate(totalLen).order(ByteOrder.BIG_ENDIAN)
        exth.put("EXTH".toByteArray(Charsets.US_ASCII))
        exth.putInt(totalLen)
        exth.putInt(records.size)
        exth.put(bodyBytes)
        return exth.array()
    }

    private fun uint32Bytes(value: Long): ByteArray {
        return ByteBuffer.allocate(4).order(ByteOrder.BIG_ENDIAN).putInt(value.toInt()).array()
    }

    private fun buildMobiHeaderRecord(
        encryptionType: Int = 0,
        textEncoding: Int = 65001,
        mobiVersion: Long = 6L,
        firstImageIndex: Long = 0xFFFFFFFFL,
        exthRecords: List<Pair<Int, ByteArray>>? = null
    ): ByteArray {
        val mobiHeaderLen = 232
        val exthBytes = exthRecords?.let { buildExthHeader(it) } ?: ByteArray(0)
        val totalSize = 16 + mobiHeaderLen + exthBytes.size
        val buf = ByteBuffer.allocate(totalSize).order(ByteOrder.BIG_ENDIAN)

        // PalmDOC header (bytes 0..15)
        buf.putShort(1) // compression = none
        buf.putShort(0) // unused
        buf.putInt(0) // text length
        buf.putShort(1) // text record count
        buf.putShort(4096) // record size
        buf.putShort(encryptionType.toShort()) // offset 12
        buf.putShort(0) // unused

        // MOBI header (starts at offset 16)
        buf.put("MOBI".toByteArray(Charsets.US_ASCII)) // 16..19
        buf.putInt(mobiHeaderLen) // 20..23
        buf.putInt(2) // mobiType = book (24..27)
        buf.putInt(textEncoding) // 28..31
        buf.putInt(12345) // uniqueId (32..35)
        buf.putInt(mobiVersion.toInt()) // 36..39

        // Write firstImageIndex at offset 108
        buf.putInt(108, firstImageIndex.toInt())

        // Write exthFlags at offset 128 (bit 0x40 indicates EXTH present)
        val exthFlags = if (exthRecords != null) 0x50 else 0x00
        buf.putInt(128, exthFlags)

        if (exthBytes.isNotEmpty()) {
            buf.position(16 + mobiHeaderLen)
            buf.put(exthBytes)
        }
        return buf.array()
    }

    private fun writePalmDbFile(
        filename: String,
        records: List<ByteArray>,
        typeCreator: String = "BOOKMOBI"
    ): File {
        val file = tempFolder.newFile(filename)
        val numRecords = records.size
        val headerAndTableSize = 78 + numRecords * 8
        val out = ByteArrayOutputStream()

        // 78-byte PalmDB header
        val header = ByteBuffer.allocate(78).order(ByteOrder.BIG_ENDIAN)
        val nameBytes = "TestBook".toByteArray(Charsets.US_ASCII)
        header.put(nameBytes)
        header.position(60)
        header.put(typeCreator.toByteArray(Charsets.US_ASCII).copyOf(8))
        header.position(76)
        header.putShort(numRecords.toShort())
        out.write(header.array())

        // Record offset table
        var runningOffset = headerAndTableSize
        for ((idx, rec) in records.withIndex()) {
            val entry = ByteBuffer.allocate(8).order(ByteOrder.BIG_ENDIAN)
            entry.putInt(runningOffset)
            entry.putInt(idx)
            out.write(entry.array())
            runningOffset += rec.size
        }

        // Record payloads
        for (rec in records) {
            out.write(rec)
        }

        file.writeBytes(out.toByteArray())
        return file
    }

    @Test
    fun mobi6_exth201CoverAndUtf8Author_extractsViaDirectAndSafPfd() {
        val coverPng = createTestImageBytes(400, 600, Color.RED)
        val record0 = buildMobiHeaderRecord(
            textEncoding = 65001,
            mobiVersion = 6L,
            firstImageIndex = 2L,
            exthRecords = listOf(
                100 to "Nguyễn Nhật Ánh".toByteArray(Charsets.UTF_8),
                201 to uint32Bytes(0L)
            )
        )
        val mobiFile = writePalmDbFile(
            "vietnamese_book.mobi",
            listOf(record0, "text".toByteArray(), coverPng)
        )

        val extractor = MobiCoverExtractor()

        // Direct FileChannel (github/fdroid)
        val directAccessor = TestFileStorageAccessor(mapOf("/books/vietnamese_book.mobi" to mobiFile), exposeDirectFile = true)
        val directRes = extractor.extractCover(directAccessor, "/books/vietnamese_book.mobi", 1264, 1680, "mobi")
        assertTrue("Expected Extracted, got $directRes", directRes is CoverExtractionResult.Extracted)
        directRes as CoverExtractionResult.Extracted
        assertEquals("MOBI", directRes.sourceFormat)
        assertEquals("EXTH CoverOffset (201)", directRes.strategyDescription)
        assertEquals("Nguyễn Nhật Ánh", directRes.extractedAuthor)
        assertEquals(400, directRes.originalWidth)
        assertEquals(600, directRes.originalHeight)
        assertEquals(Color.RED, directRes.bitmap.getPixel(10, 10))
        directRes.bitmap.recycle()

        // SAF ParcelFileDescriptor FileChannel (play)
        val safAccessor = TestFileStorageAccessor(mapOf("/books/vietnamese_book.mobi" to mobiFile), exposeDirectFile = false, exposePfd = true)
        val safRes = extractor.extractCover(safAccessor, "/books/vietnamese_book.mobi", 1264, 1680, "mobi")
        assertTrue("Expected Extracted over SAF PFD, got $safRes", safRes is CoverExtractionResult.Extracted)
        safRes as CoverExtractionResult.Extracted
        assertEquals("MOBI", safRes.sourceFormat)
        assertEquals("Nguyễn Nhật Ánh", safRes.extractedAuthor)
        assertEquals(Color.RED, safRes.bitmap.getPixel(10, 10))
        safRes.bitmap.recycle()
    }

    @Test
    fun standaloneAzw3_kf8HeaderAndCp1252Author_extractsCoverWithAzw3Format() {
        val coverJpeg = createTestImageBytes(480, 720, Color.BLUE, Bitmap.CompressFormat.JPEG)
        val cp1252 = Charset.forName("windows-1252")
        val record0 = buildMobiHeaderRecord(
            textEncoding = 1252,
            mobiVersion = 8L,
            firstImageIndex = 2L,
            exthRecords = listOf(
                100 to "José Saramago".toByteArray(cp1252),
                201 to uint32Bytes(1L) // points to record 2 + 1 = 3
            )
        )
        val azw3File = writePalmDbFile(
            "kf8_book.azw3",
            listOf(record0, "kf8 text".toByteArray(), "dummy".toByteArray(), coverJpeg)
        )

        val extractor = CoverExtractor(epubExtractor = EpubCoverExtractor(DomOpfXmlParser()))
        val accessor = TestFileStorageAccessor(mapOf("/books/kf8_book.azw3" to azw3File))
        val res = extractor.extractCover(
            storageAccessor = accessor,
            book = ActiveBook(
                uuid = "azw3-1",
                title = "Blindness",
                authors = "",
                nativeAbsolutePath = "/books/kf8_book.azw3",
                lastAccessMillis = 1L,
                extension = "azw3",
                querySyntaxUsed = "test"
            ),
            reqWidth = 1264,
            reqHeight = 1680
        )

        assertTrue("Expected Extracted for .azw3, got $res", res is CoverExtractionResult.Extracted)
        res as CoverExtractionResult.Extracted
        assertEquals("AZW3", res.sourceFormat)
        assertEquals("José Saramago", res.extractedAuthor)
        assertEquals(480, res.originalWidth)
        assertEquals(720, res.originalHeight)
        res.bitmap.recycle()
    }

    @Test
    fun dualFormatComboMobiKf8_prefersKf8CoverOverMobi6Cover_withBoundaryMarker() {
        val mobi6Cover = createTestImageBytes(300, 450, Color.RED)
        val kf8Cover = createTestImageBytes(600, 900, Color.GREEN)

        // Record layout:
        // 0: MOBI6 header (firstImageIndex=2, EXTH 201=0 -> rec 2 RED, EXTH 121=3 -> BOUNDARY marker)
        // 1: MOBI6 text
        // 2: MOBI6 cover (RED)
        // 3: "BOUNDARY" marker (8 bytes)
        // 4: KF8 header (firstImageIndex=5, EXTH 201=0 -> rec 5 GREEN)
        // 5: KF8 cover (GREEN)
        val record0 = buildMobiHeaderRecord(
            mobiVersion = 6L,
            firstImageIndex = 2L,
            exthRecords = listOf(
                100 to "Old Author".toByteArray(Charsets.UTF_8),
                121 to uint32Bytes(3L),
                201 to uint32Bytes(0L)
            )
        )
        val kf8Record = buildMobiHeaderRecord(
            mobiVersion = 8L,
            firstImageIndex = 5L,
            exthRecords = listOf(
                100 to "KF8 Author".toByteArray(Charsets.UTF_8),
                201 to uint32Bytes(0L)
            )
        )

        val comboFile = writePalmDbFile(
            "dual_combo.mobi",
            listOf(
                record0,
                "mobi6 text".toByteArray(),
                mobi6Cover,
                "BOUNDARY".toByteArray(Charsets.US_ASCII),
                kf8Record,
                kf8Cover
            )
        )

        val extractor = MobiCoverExtractor()
        val accessor = TestFileStorageAccessor(mapOf("/books/dual_combo.mobi" to comboFile))
        val res = extractor.extractCover(accessor, "/books/dual_combo.mobi", 1264, 1680, "mobi")

        assertTrue("Expected Extracted, got $res", res is CoverExtractionResult.Extracted)
        res as CoverExtractionResult.Extracted
        assertEquals("KF8 EXTH CoverOffset (201)", res.strategyDescription)
        assertEquals("KF8 Author", res.extractedAuthor)
        assertEquals(600, res.originalWidth)
        assertEquals(900, res.originalHeight)
        assertEquals(Color.GREEN, res.bitmap.getPixel(10, 10))
        res.bitmap.recycle()
    }

    @Test
    fun exth202ThumbOffsetFallback_usedWhenCoverOffsetIsSentinel() {
        val thumbPng = createTestImageBytes(180, 240, Color.MAGENTA)
        val record0 = buildMobiHeaderRecord(
            mobiVersion = 6L,
            firstImageIndex = 2L,
            exthRecords = listOf(
                201 to uint32Bytes(0xFFFFFFFFL),
                202 to uint32Bytes(0L)
            )
        )
        val file = writePalmDbFile("thumb_only.azw", listOf(record0, "text".toByteArray(), thumbPng))

        val extractor = CoverExtractor(epubExtractor = EpubCoverExtractor(DomOpfXmlParser()))
        val accessor = TestFileStorageAccessor(mapOf("/books/thumb_only.azw" to file))
        val res = extractor.extractCover(
            storageAccessor = accessor,
            book = ActiveBook(
                uuid = "azw-1",
                title = "Legacy Kindle",
                authors = "",
                nativeAbsolutePath = "/books/thumb_only.azw",
                lastAccessMillis = 1L,
                extension = "azw",
                querySyntaxUsed = "test"
            ),
            reqWidth = 1264,
            reqHeight = 1680
        )

        assertTrue("Expected Extracted via EXTH 202, got $res", res is CoverExtractionResult.Extracted)
        res as CoverExtractionResult.Extracted
        assertEquals("EXTH ThumbOffset (202)", res.strategyDescription)
        // Explicit EXTH 202 is accepted even when narrower than 300px
        assertEquals(180, res.originalWidth)
        assertEquals(240, res.originalHeight)
        res.bitmap.recycle()
    }

    @Test
    fun guardedHeuristicScan_skipsMarkersSmallAndLandscapeImages_andPicksValidPortraitCover() {
        val tinyOrnament = createTestImageBytes(120, 180, Color.YELLOW) // width < 300 -> skip
        val wideBanner = createTestImageBytes(600, 200, Color.CYAN) // ratio 0.33 -> skip
        val validPortrait = createTestImageBytes(400, 600, Color.BLUE) // width >= 300 & ratio 1.5 -> accept

        val record0 = buildMobiHeaderRecord(
            mobiVersion = 6L,
            firstImageIndex = 2L,
            exthRecords = emptyList() // no 201 and no 202
        )
        val file = writePalmDbFile(
            "no_exth_cover.mobi",
            listOf(
                record0,
                "text".toByteArray(),
                "FLIS\u0000\u0000\u0000\u0008".toByteArray(Charsets.ISO_8859_1),
                "FONT\u0000\u0000\u0000\u0008".toByteArray(Charsets.ISO_8859_1),
                tinyOrnament,
                wideBanner,
                validPortrait
            )
        )

        val extractor = MobiCoverExtractor()
        val accessor = TestFileStorageAccessor(mapOf("/books/no_exth_cover.mobi" to file))
        val res = extractor.extractCover(accessor, "/books/no_exth_cover.mobi", 1264, 1680, "mobi")

        assertTrue("Expected guarded heuristic Extracted, got $res", res is CoverExtractionResult.Extracted)
        res as CoverExtractionResult.Extracted
        assertTrue(res.strategyDescription.startsWith("Guarded Heuristic"))
        assertEquals(400, res.originalWidth)
        assertEquals(600, res.originalHeight)
        assertEquals(Color.BLUE, res.bitmap.getPixel(10, 10))
        res.bitmap.recycle()
    }

    @Test
    fun drmFlaggedFiles_extractWhenCoverIsUnencrypted_andFallbackCleanlyWhenEncrypted() {
        val unencryptedCover = createTestImageBytes(400, 600, Color.RED)
        val record0 = buildMobiHeaderRecord(
            encryptionType = 2, // Kindle DRM
            mobiVersion = 8L,
            firstImageIndex = 2L,
            exthRecords = listOf(
                100 to "DRM Author".toByteArray(Charsets.UTF_8),
                201 to uint32Bytes(0L)
            )
        )

        // Case 1: DRM text, unencrypted JPEG/PNG cover -> extracts cleanly
        val unencryptedFile = writePalmDbFile(
            "drm_unencrypted_cover.azw3",
            listOf(record0, "encrypted text".toByteArray(), unencryptedCover)
        )
        val extractor = MobiCoverExtractor()
        val okRes = extractor.extractCover(
            TestFileStorageAccessor(mapOf("/books/drm1.azw3" to unencryptedFile)),
            "/books/drm1.azw3",
            1264,
            1680,
            "azw3"
        )
        assertTrue("Expected unencrypted cover in DRM book to extract, got $okRes", okRes is CoverExtractionResult.Extracted)
        (okRes as CoverExtractionResult.Extracted).bitmap.recycle()

        // Case 2: DRM encrypted cover payload -> fails magic check gracefully and preserves author
        val scrambledBytes = ByteArray(1024) { (it * 37 + 11).toByte() }
        val encryptedFile = writePalmDbFile(
            "drm_encrypted_cover.azw3",
            listOf(record0, "encrypted text".toByteArray(), scrambledBytes)
        )
        val fallbackRes = extractor.extractCover(
            TestFileStorageAccessor(mapOf("/books/drm2.azw3" to encryptedFile)),
            "/books/drm2.azw3",
            1264,
            1680,
            "azw3"
        )
        assertTrue("Expected NoCoverFound for encrypted cover, got $fallbackRes", fallbackRes is CoverExtractionResult.NoCoverFound)
        fallbackRes as CoverExtractionResult.NoCoverFound
        assertEquals("DRM Author", fallbackRes.extractedAuthor)
        assertTrue(fallbackRes.reason.contains("DRM"))
    }

    @Test
    fun textOnlyMobi_returnsNoCoverFoundAndPreservesAuthor() {
        val record0 = buildMobiHeaderRecord(
            mobiVersion = 6L,
            firstImageIndex = 0xFFFFFFFFL,
            exthRecords = listOf(100 to "Jane Austen".toByteArray(Charsets.UTF_8))
        )
        val file = writePalmDbFile("text_only.mobi", listOf(record0, "chapter 1 text".toByteArray()))

        val extractor = MobiCoverExtractor()
        val res = extractor.extractCover(
            TestFileStorageAccessor(mapOf("/books/text_only.mobi" to file)),
            "/books/text_only.mobi",
            1264,
            1680,
            "mobi"
        )
        assertTrue(res is CoverExtractionResult.NoCoverFound)
        assertEquals("Jane Austen", (res as CoverExtractionResult.NoCoverFound).extractedAuthor)
    }

    @Test
    fun corruptTruncatedNonBookMobiAndMissingChannel_returnNoCoverFoundWithoutThrowing() {
        val extractor = MobiCoverExtractor()

        // 1. Missing file / no channel
        val missing = extractor.extractCover(TestFileStorageAccessor(emptyMap()), "/books/missing.mobi", 1264, 1680)
        assertTrue(missing is CoverExtractionResult.NoCoverFound)

        // 2. Non-seekable (neither direct file nor PFD)
        val dummyFile = tempFolder.newFile("no_channel.mobi").apply { writeBytes(ByteArray(200)) }
        val noChannel = extractor.extractCover(
            TestFileStorageAccessor(mapOf("/books/no_channel.mobi" to dummyFile), exposeDirectFile = false, exposePfd = false),
            "/books/no_channel.mobi",
            1264,
            1680
        )
        assertTrue(noChannel is CoverExtractionResult.NoCoverFound)

        // 3. Truncated (< 78 bytes)
        val truncated = tempFolder.newFile("truncated.mobi").apply { writeBytes(ByteArray(32)) }
        val truncRes = extractor.extractCover(
            TestFileStorageAccessor(mapOf("/books/truncated.mobi" to truncated)),
            "/books/truncated.mobi",
            1264,
            1680
        )
        assertTrue(truncRes is CoverExtractionResult.NoCoverFound)

        // 4. Wrong PalmDB type/creator (not BOOKMOBI)
        val wrongType = writePalmDbFile("not_mobi.mobi", listOf("hello".toByteArray()), typeCreator = "TEXtREAd")
        val wrongRes = extractor.extractCover(
            TestFileStorageAccessor(mapOf("/books/not_mobi.mobi" to wrongType)),
            "/books/not_mobi.mobi",
            1264,
            1680
        )
        assertTrue(wrongRes is CoverExtractionResult.NoCoverFound)

        // 5. Out-of-bounds cover offset
        val oobRecord0 = buildMobiHeaderRecord(
            mobiVersion = 6L,
            firstImageIndex = 500L,
            exthRecords = listOf(201 to uint32Bytes(99L))
        )
        val oobFile = writePalmDbFile("oob.mobi", listOf(oobRecord0, "text".toByteArray()))
        val oobRes = extractor.extractCover(
            TestFileStorageAccessor(mapOf("/books/oob.mobi" to oobFile)),
            "/books/oob.mobi",
            1264,
            1680
        )
        assertTrue(oobRes is CoverExtractionResult.NoCoverFound)
    }

    @Test
    fun pureHelpers_validateMagicBytesGuardedHeuristicsAndBoundsCap() {
        assertTrue(MobiCoverExtractor.isLikelyRasterImage(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 0, 0, 0, 0, 0, 0, 0, 0)))
        assertTrue(MobiCoverExtractor.isLikelyRasterImage(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 0)))
        assertTrue(MobiCoverExtractor.isLikelyRasterImage("GIF89a000000".toByteArray(Charsets.US_ASCII)))
        assertTrue(MobiCoverExtractor.isLikelyRasterImage("RIFF1234WEBP".toByteArray(Charsets.US_ASCII)))
        assertTrue(MobiCoverExtractor.isLikelyRasterImage("BM0000000000".toByteArray(Charsets.US_ASCII)))
        assertFalse(MobiCoverExtractor.isLikelyRasterImage("NOT_AN_IMAGE_PAYLOAD".toByteArray(Charsets.US_ASCII)))
        assertFalse(MobiCoverExtractor.isLikelyRasterImage(ByteArray(4)))

        assertTrue(MobiCoverExtractor.meetsGuardedCoverHeuristic(300, 450))
        assertFalse(MobiCoverExtractor.meetsGuardedCoverHeuristic(299, 450))
        assertFalse(MobiCoverExtractor.meetsGuardedCoverHeuristic(500, 400)) // ratio 0.8
        assertFalse(MobiCoverExtractor.meetsGuardedCoverHeuristic(300, 900)) // ratio 3.0

        // Oversized span (> 25 MB) must be rejected without allocating a ByteArray
        val smallFile = tempFolder.newFile("cap_check.bin").apply { writeBytes(ByteArray(16)) }
        FileInputStream(smallFile).use { fis ->
            val rejected = MobiCoverExtractor.readBoundedRecord(
                fis.channel,
                PalmDbRecordSpan(offset = 0L, length = (MobiCoverExtractor.MAX_IMAGE_RECORD_BYTES + 1).toLong()),
                MobiCoverExtractor.MAX_IMAGE_RECORD_BYTES
            )
            assertNull(rejected)
        }
        assertNotNull(MobiCoverExtractor.parseMobiHeaderRecord(buildMobiHeaderRecord()))
    }
}
