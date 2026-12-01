package com.naofunyan.bookcover.extractor

import android.os.ParcelFileDescriptor
import com.naofunyan.bookcover.storage.FileProbeResult
import com.naofunyan.bookcover.storage.StorageAccessor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class ArchiveExtractionEndToEndTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private class FakeStorageAccessor(
        private val filesByPath: Map<String, File>,
        private val exposeDirectFile: Boolean = true
    ) : StorageAccessor {
        var openInputStreamCalls: Int = 0
            private set

        override val flavorName: String = if (exposeDirectFile) "github" else "play"
        override fun hasStoragePermission(): Boolean = true
        override fun getPermissionSummary(): String = "Granted"
        override fun openParcelFileDescriptor(path: String): ParcelFileDescriptor? = null

        override fun openInputStream(path: String): InputStream? {
            openInputStreamCalls++
            val file = filesByPath[path] ?: return null
            return if (file.exists()) FileInputStream(file) else null
        }

        override fun resolveDirectFile(path: String): File? {
            if (!exposeDirectFile) return null
            return filesByPath[path]?.takeIf { it.exists() }
        }

        override fun probeFileAccess(path: String): FileProbeResult {
            val file = filesByPath[path]
            val exists = file?.exists() == true
            return FileProbeResult(exists, file?.length() ?: -1L, exists, "fake")
        }
    }

    private fun createZip(name: String, entries: Map<String, ByteArray>): File {
        val file = tempFolder.newFile(name)
        ZipOutputStream(FileOutputStream(file)).use { zos ->
            entries.forEach { (entryName, bytes) ->
                zos.putNextEntry(ZipEntry(entryName))
                zos.write(bytes)
                zos.closeEntry()
            }
        }
        return file
    }

    @Test
    fun `ZipArchiveReader opens direct File as RandomAccessZipArchive with case-insensitive lookup`() {
        val zipFile = createZip(
            "direct.epub",
            mapOf(
                "META-INF/container.xml" to "<container/>".toByteArray(),
                "OEBPS/Images/Cover.JPG" to "fake-image-payload".toByteArray()
            )
        )
        val accessor = FakeStorageAccessor(mapOf("/books/direct.epub" to zipFile), exposeDirectFile = true)

        val archive = ZipArchiveReader.open(accessor, "/books/direct.epub")
        assertNotNull(archive)
        assertTrue(archive is RandomAccessZipArchive)
        archive!!.use { zip ->
            assertEquals(2, zip.getEntryNames().size)
            assertEquals("OEBPS/Images/Cover.JPG", zip.findEntryNameIgnoreCase("oebps/images/cover.jpg"))
            val content = zip.openEntryStream("OEBPS/Images/Cover.JPG")!!.bufferedReader().use { it.readText() }
            assertEquals("fake-image-payload", content)
            assertNull(zip.openEntryStream("missing/entry.png"))
        }
    }

    @Test
    fun `ZipArchiveReader falls back to SequentialZipArchive when direct file is unavailable`() {
        val zipFile = createZip(
            "saf.epub",
            mapOf(
                "META-INF/container.xml" to "<container/>".toByteArray(),
                "OEBPS/Text/Cover.XHTML" to "<html></html>".toByteArray()
            )
        )
        val accessor = FakeStorageAccessor(mapOf("/books/saf.epub" to zipFile), exposeDirectFile = false)

        val archive = ZipArchiveReader.open(accessor, "/books/saf.epub")
        assertNotNull(archive)
        assertTrue(archive is SequentialZipArchive)
        archive!!.use { zip ->
            assertEquals("OEBPS/Text/Cover.XHTML", zip.findEntryNameIgnoreCase("oebps/text/cover.xhtml"))
            val text = zip.openEntryStream("oebps/text/cover.xhtml")!!.bufferedReader().use { it.readText() }
            assertEquals("<html></html>", text)
            assertNull(zip.openEntryStream("does/not/exist.jpg"))
        }
    }

    @Test
    fun `FileChannelZipArchive reads STORED, DEFLATED, and UTF-8 entries with random access and safety cap`() {
        val zipFile = tempFolder.newFile("channel_test.epub")
        val storedBytes = "application/epub+zip".toByteArray(Charsets.UTF_8)
        val deflatedText = "Hello BookCover! ".repeat(500)
        val utf8EntryName = "OEBPS/Images/Bìa Tiếng Việt.jpg"
        val utf8Bytes = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0x01, 0x02, 0xFF.toByte(), 0xD9.toByte())

        ZipOutputStream(FileOutputStream(zipFile)).use { zos ->
            val storedEntry = ZipEntry("mimetype").apply {
                method = ZipEntry.STORED
                size = storedBytes.size.toLong()
                compressedSize = storedBytes.size.toLong()
                crc = java.util.zip.CRC32().apply { update(storedBytes) }.value
            }
            zos.putNextEntry(storedEntry)
            zos.write(storedBytes)
            zos.closeEntry()

            zos.putNextEntry(ZipEntry("OEBPS/content.opf"))
            zos.write(deflatedText.toByteArray(Charsets.UTF_8))
            zos.closeEntry()

            zos.putNextEntry(ZipEntry(utf8EntryName))
            zos.write(utf8Bytes)
            zos.closeEntry()
        }

        FileInputStream(zipFile).use { fis ->
            val archive = FileChannelZipArchive.open(fis.channel, listOf(fis))
            assertNotNull("FileChannelZipArchive must open valid ZIP", archive)
            archive!!.use { zip ->
                assertEquals(3, zip.getEntryNames().size)
                assertEquals(
                    "application/epub+zip",
                    zip.openEntryStream("mimetype")!!.bufferedReader().use { it.readText() }
                )
                // Read same entry twice to exercise 1-slot cache
                val opf1 = zip.openEntryStream("oebps/content.opf")!!.bufferedReader().use { it.readText() }
                val opf2 = zip.openEntryStream("OEBPS/content.opf")!!.bufferedReader().use { it.readText() }
                assertEquals(deflatedText, opf1)
                assertEquals(deflatedText, opf2)

                assertEquals(utf8EntryName, zip.findEntryNameIgnoreCase("oebps/images/bìa tiếng việt.jpg"))
                assertTrue(utf8Bytes.contentEquals(zip.openEntryStream(utf8EntryName)!!.readBytes()))
                assertNull(zip.openEntryStream("nonexistent.png"))
            }
        }

        // Verify 25 MB safety cap in FileChannelZipArchive
        val bombZip = tempFolder.newFile("channel_bomb.epub")
        ZipOutputStream(FileOutputStream(bombZip)).use { zos ->
            zos.putNextEntry(ZipEntry("huge.bin"))
            val chunk = ByteArray(1024 * 1024)
            repeat(26) { zos.write(chunk) }
            zos.closeEntry()
        }
        FileInputStream(bombZip).use { fis ->
            FileChannelZipArchive.open(fis.channel, listOf(fis))!!.use { zip ->
                assertNull("Entry > 25 MB must be rejected", zip.openEntryStream("huge.bin"))
            }
        }

        // Corrupt file must return null cleanly
        val badFile = tempFolder.newFile("not_a_zip.epub").apply { writeText("just plain text") }
        FileInputStream(badFile).use { fis ->
            assertNull(FileChannelZipArchive.open(fis.channel))
        }
    }

    @Test
    fun `SequentialZipArchive enforces 25MB safety cap against zip bombs`() {
        // 26 MB of zeroes compresses to ~26 KB in DEFLATE, testing the cap quickly and safely.
        val zipFile = tempFolder.newFile("bomb.epub")
        ZipOutputStream(FileOutputStream(zipFile)).use { zos ->
            zos.putNextEntry(ZipEntry("huge.bin"))
            val chunk = ByteArray(1024 * 1024) // 1 MB of zeroes
            repeat(26) { zos.write(chunk) }
            zos.closeEntry()
        }
        val accessor = FakeStorageAccessor(mapOf("/books/bomb.epub" to zipFile), exposeDirectFile = false)

        ZipArchiveReader.open(accessor, "/books/bomb.epub")!!.use { zip ->
            assertNull("Entry exceeding 25 MB cap must be rejected", zip.openEntryStream("huge.bin"))
        }
    }

    @Test
    fun `EpubCoverExtractor handles missing, corrupt, and incomplete archives gracefully`() {
        val extractor = EpubCoverExtractor(DomOpfXmlParser())

        // 1. Missing file
        val missingAccessor = FakeStorageAccessor(emptyMap())
        val missingRes = extractor.extractCover(missingAccessor, "/books/missing.epub", 1264, 1680)
        assertTrue(missingRes is CoverExtractionResult.NoCoverFound)

        // 2. Corrupt non-ZIP file (even when direct file fails, sequential fallback sees 0 entries -> missing container.xml)
        val corruptFile = tempFolder.newFile("corrupt.epub").apply { writeText("NOT A VALID ZIP FILE") }
        val corruptAccessor = FakeStorageAccessor(mapOf("/books/corrupt.epub" to corruptFile))
        val corruptRes = extractor.extractCover(corruptAccessor, "/books/corrupt.epub", 1264, 1680)
        assertTrue(corruptRes is CoverExtractionResult.NoCoverFound)

        // 3. Valid ZIP missing META-INF/container.xml
        val noContainer = createZip("no_container.epub", mapOf("readme.txt" to "hi".toByteArray()))
        val noContainerRes = extractor.extractCover(
            FakeStorageAccessor(mapOf("/books/no_container.epub" to noContainer)),
            "/books/no_container.epub",
            1264,
            1680
        )
        assertTrue(noContainerRes is CoverExtractionResult.NoCoverFound)
        assertTrue((noContainerRes as CoverExtractionResult.NoCoverFound).reason.contains("container.xml"))

        // 4. container.xml pointing to non-existent OPF
        val missingOpf = createZip(
            "missing_opf.epub",
            mapOf(
                "META-INF/container.xml" to """
                    <?xml version="1.0"?>
                    <container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
                        <rootfiles><rootfile full-path="OEBPS/missing.opf"/></rootfiles>
                    </container>
                """.trimIndent().toByteArray()
            )
        )
        val missingOpfRes = extractor.extractCover(
            FakeStorageAccessor(mapOf("/books/missing_opf.epub" to missingOpf)),
            "/books/missing_opf.epub",
            1264,
            1680
        )
        assertTrue(missingOpfRes is CoverExtractionResult.NoCoverFound)
        assertTrue((missingOpfRes as CoverExtractionResult.NoCoverFound).reason.contains("OPF file not found"))
    }

    @Test
    fun `EpubCoverExtractor preserves dc creator author when text-only epub has no cover`() {
        val textOnlyEpub = createZip(
            "text_only.epub",
            mapOf(
                "META-INF/container.xml" to """
                    <?xml version="1.0"?>
                    <container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
                        <rootfiles><rootfile full-path="OEBPS/content.opf"/></rootfiles>
                    </container>
                """.trimIndent().toByteArray(),
                "OEBPS/content.opf" to """
                    <?xml version="1.0" encoding="UTF-8"?>
                    <package xmlns="http://www.idpf.org/2007/opf" version="3.0">
                        <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
                            <dc:title>Meditations</dc:title>
                            <dc:creator>Marcus Aurelius</dc:creator>
                        </metadata>
                        <manifest>
                            <item id="ch1" href="ch1.xhtml" media-type="application/xhtml+xml"/>
                        </manifest>
                        <spine><itemref idref="ch1"/></spine>
                    </package>
                """.trimIndent().toByteArray(),
                "OEBPS/ch1.xhtml" to "<html><body><p>Plain text chapter</p></body></html>".toByteArray()
            )
        )
        val extractor = EpubCoverExtractor(DomOpfXmlParser())
        val result = extractor.extractCover(
            FakeStorageAccessor(mapOf("/books/text_only.epub" to textOnlyEpub)),
            "/books/text_only.epub",
            1264,
            1680
        )
        assertTrue(result is CoverExtractionResult.NoCoverFound)
        assertEquals("Marcus Aurelius", (result as CoverExtractionResult.NoCoverFound).extractedAuthor)
    }

    @Test
    fun `EpubCoverExtractor extracts image href from XHTML img, SVG xlink href, and respects 64KB sniff cap`() {
        val padding70Kb = " ".repeat(70 * 1024)
        val zipFile = createZip(
            "html_wrappers.epub",
            mapOf(
                "OEBPS/svg_cover.xhtml" to """
                    <html xmlns="http://www.w3.org/1999/xhtml">
                      <body>
                        <svg xmlns:xlink="http://www.w3.org/1999/xlink">
                          <image width="600" height="900" xlink:href="../Images/svg_art.jpg"/>
                        </svg>
                      </body>
                    </html>
                """.trimIndent().toByteArray(),
                "OEBPS/img_cover.xhtml" to """
                    <html><body><div class="cover"><img alt="Cover" src="images/front.png"/></div></body></html>
                """.trimIndent().toByteArray(),
                "OEBPS/late_img.xhtml" to "<html><body>$padding70Kb<img src=\"too_far.jpg\"/></body></html>".toByteArray()
            )
        )
        val extractor = EpubCoverExtractor(DomOpfXmlParser())
        val accessor = FakeStorageAccessor(mapOf("/books/html_wrappers.epub" to zipFile))

        ZipArchiveReader.open(accessor, "/books/html_wrappers.epub")!!.use { zip ->
            assertEquals("../Images/svg_art.jpg", extractor.extractImageHrefFromHtml(zip, "OEBPS/svg_cover.xhtml"))
            assertEquals("images/front.png", extractor.extractImageHrefFromHtml(zip, "OEBPS/img_cover.xhtml"))
            assertNull(
                "Image beyond 64 KB sniff window must not be read",
                extractor.extractImageHrefFromHtml(zip, "OEBPS/late_img.xhtml")
            )
        }
    }

    @Test
    fun `EpubCoverExtractor guarded heuristics find cover filename and first spine image`() {
        val opfXml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <package xmlns="http://www.idpf.org/2007/opf" version="2.0">
                <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
                    <dc:title>Undeclared Cover Book</dc:title>
                </metadata>
                <manifest>
                    <item id="titlepage" href="Text/titlepage.xhtml" media-type="application/xhtml+xml"/>
                    <item id="img_cover" href="Images/book_cover_hires.jpg" media-type="image/jpeg"/>
                    <item id="img_spine" href="Images/frontispiece.png" media-type="image/png"/>
                    <item id="img_other" href="Images/diagram01.png" media-type="image/png"/>
                </manifest>
                <spine>
                    <itemref idref="titlepage"/>
                </spine>
            </package>
        """.trimIndent()
        val zipFile = createZip(
            "heuristics.epub",
            mapOf(
                "OEBPS/content.opf" to opfXml.toByteArray(),
                "OEBPS/Text/titlepage.xhtml" to """<html><body><img src="../Images/frontispiece.png"/></body></html>""".toByteArray(),
                "OEBPS/Images/book_cover_hires.jpg" to byteArrayOf(1, 2, 3),
                "OEBPS/Images/frontispiece.png" to byteArrayOf(4, 5, 6),
                "OEBPS/Images/diagram01.png" to byteArrayOf(7, 8, 9)
            )
        )
        val parser = DomOpfXmlParser()
        val opfData = parser.parseOpf(opfXml.byteInputStream())
        val extractor = EpubCoverExtractor(parser)
        val accessor = FakeStorageAccessor(mapOf("/books/heuristics.epub" to zipFile))

        ZipArchiveReader.open(accessor, "/books/heuristics.epub")!!.use { zip ->
            val candidates = extractor.findGuardedCandidateImages(zip, "OEBPS/content.opf", opfData)
            assertEquals(2, candidates.size)
            assertEquals("OEBPS/Images/book_cover_hires.jpg", candidates[0].first)
            assertEquals("OEBPS/Images/frontispiece.png", candidates[1].first)
        }
    }

    @Test
    fun `CbzCoverExtractor ignores macOS junk and caps corrupt decode attempts`() {
        val junkOnlyCbz = createZip(
            "junk_only.cbz",
            mapOf(
                "__MACOSX/._page_01.jpg" to byteArrayOf(0x01, 0x02),
                ".DS_Store" to byteArrayOf(0x00),
                "Chapter1/.hidden.png" to byteArrayOf(0x03),
                "Thumbs.db" to byteArrayOf(0x04),
                "ComicInfo.xml" to "<ComicInfo/>".toByteArray()
            )
        )
        val cbzExtractor = CbzCoverExtractor()
        val junkResult = cbzExtractor.extractCover(
            FakeStorageAccessor(mapOf("/comics/junk_only.cbz" to junkOnlyCbz)),
            "/comics/junk_only.cbz",
            1264,
            1680
        )
        assertTrue(junkResult is CoverExtractionResult.NoCoverFound)
        assertTrue((junkResult as CoverExtractionResult.NoCoverFound).reason.contains("No valid comic page images"))

        // Archive with 15 corrupt candidate images in unsorted order: must cap decode attempts at 10
        val manyCorruptEntries = (15 downTo 1).associate { i ->
            "page_$i.jpg" to "not-a-real-jpeg-$i".toByteArray()
        }
        val corruptCbz = createZip("corrupt_pages.cbz", manyCorruptEntries)
        val streamAccessor = FakeStorageAccessor(
            mapOf("/comics/corrupt_pages.cbz" to corruptCbz),
            exposeDirectFile = false
        )
        val corruptResult = cbzExtractor.extractCover(streamAccessor, "/comics/corrupt_pages.cbz", 1264, 1680)
        assertTrue(corruptResult is CoverExtractionResult.NoCoverFound)
        assertTrue((corruptResult as CoverExtractionResult.NoCoverFound).reason.contains("could not be decoded"))
        // 1 open test + 1 getEntryNames scan + at most 10 decode attempts (each opens bounds stream once before failing)
        assertTrue(
            "Expected bounded stream opens (<= 15), got ${streamAccessor.openInputStreamCalls}",
            streamAccessor.openInputStreamCalls <= 15
        )
    }

    @Test
    fun `CoverExtractor routes MOBI to MobiCoverExtractor and rejects unsupported extensions with clear fallback reason`() {
        val extractor = CoverExtractor(
            epubExtractor = EpubCoverExtractor(DomOpfXmlParser())
        )
        val accessor = FakeStorageAccessor(emptyMap())

        val mobi = extractor.extractCover(
            storageAccessor = accessor,
            book = com.naofunyan.bookcover.data.ActiveBook(
                uuid = "u1",
                title = "Kindle Book",
                authors = "Author",
                nativeAbsolutePath = "/sdcard/Books/missing.mobi",
                lastAccessMillis = 1L,
                extension = "mobi",
                querySyntaxUsed = "test"
            ),
            reqWidth = 1264,
            reqHeight = 1680
        )
        assertTrue(mobi is CoverExtractionResult.NoCoverFound)
        assertTrue((mobi as CoverExtractionResult.NoCoverFound).reason.contains("MOBI/AZW3"))

        val txt = extractor.extractCover(
            storageAccessor = accessor,
            book = com.naofunyan.bookcover.data.ActiveBook(
                uuid = "u2",
                title = "Plain Notes",
                authors = "",
                nativeAbsolutePath = "/sdcard/Books/notes.txt",
                lastAccessMillis = 1L,
                extension = "txt",
                querySyntaxUsed = "test"
            ),
            reqWidth = 1264,
            reqHeight = 1680
        )
        assertTrue(txt is CoverExtractionResult.NoCoverFound)
        assertTrue((txt as CoverExtractionResult.NoCoverFound).reason.contains(".txt"))
    }
}
