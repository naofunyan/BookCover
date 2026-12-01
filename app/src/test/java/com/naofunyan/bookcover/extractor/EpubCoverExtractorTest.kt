package com.naofunyan.bookcover.extractor

import android.os.ParcelFileDescriptor
import com.naofunyan.bookcover.storage.FileProbeResult
import com.naofunyan.bookcover.storage.StorageAccessor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

class EpubCoverExtractorTest {

    private val xmlParser: OpfXmlParser = DomOpfXmlParser()

    @Test
    fun testParseContainerXml() {
        val containerXml = """
            <?xml version="1.0"?>
            <container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
                <rootfiles>
                    <rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/>
                </rootfiles>
            </container>
        """.trimIndent()

        val fullPath = xmlParser.parseContainerXml(ByteArrayInputStream(containerXml.toByteArray()))
        assertEquals("OEBPS/content.opf", fullPath)
    }

    @Test
    fun testEpub3CoverImageResolution() {
        val opfXml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <package xmlns="http://www.idpf.org/2007/opf" version="3.0" unique-identifier="pub-id">
                <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
                    <dc:title>Test EPUB 3 Title</dc:title>
                    <dc:creator>Test Author</dc:creator>
                </metadata>
                <manifest>
                    <item id="chapter1" href="chap1.xhtml" media-type="application/xhtml+xml"/>
                    <item id="cover-img" href="images/front_cover.jpg" media-type="image/jpeg" properties="cover-image"/>
                </manifest>
                <spine>
                    <itemref idref="chapter1"/>
                </spine>
            </package>
        """.trimIndent()

        val opfData = xmlParser.parseOpf(ByteArrayInputStream(opfXml.toByteArray()))
        assertEquals("Test EPUB 3 Title", opfData.dcTitle)
        assertEquals("Test Author", opfData.dcCreator)

        val (coverItem, strategy) = EpubCoverExtractor.resolveCoverManifestItem(opfData)
        assertNotNull(coverItem)
        assertEquals("cover-img", coverItem?.id)
        assertEquals("images/front_cover.jpg", coverItem?.href)
        assertTrue(strategy.contains("EPUB 3"))
    }

    @Test
    fun testEpub2MetaCoverResolution() {
        val opfXml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <package xmlns="http://www.idpf.org/2007/opf" version="2.0">
                <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
                    <dc:title>Rascal Does Not Dream</dc:title>
                    <dc:creator>Hajime Kamoshida</dc:creator>
                    <meta name="cover" content="my-custom-cover-id"/>
                </metadata>
                <manifest>
                    <item id="text1" href="text1.html" media-type="application/xhtml+xml"/>
                    <item id="my-custom-cover-id" href="cover_art.png" media-type="image/png"/>
                </manifest>
            </package>
        """.trimIndent()

        val opfData = xmlParser.parseOpf(ByteArrayInputStream(opfXml.toByteArray()))
        assertEquals("Rascal Does Not Dream", opfData.dcTitle)
        assertEquals("Hajime Kamoshida", opfData.dcCreator)

        val (coverItem, strategy) = EpubCoverExtractor.resolveCoverManifestItem(opfData)
        assertNotNull(coverItem)
        assertEquals("my-custom-cover-id", coverItem?.id)
        assertEquals("cover_art.png", coverItem?.href)
        assertTrue(strategy.contains("EPUB 2"))
    }

    @Test
    fun testManifestIdCoverFallback() {
        val opfXml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <package xmlns="http://www.idpf.org/2007/opf" version="2.0">
                <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
                    <dc:title>Heuristic Book</dc:title>
                </metadata>
                <manifest>
                    <item id="cover" href="Artwork.jpg" media-type="image/jpeg"/>
                </manifest>
            </package>
        """.trimIndent()

        val opfData = xmlParser.parseOpf(ByteArrayInputStream(opfXml.toByteArray()))
        val (coverItem, strategy) = EpubCoverExtractor.resolveCoverManifestItem(opfData)
        assertNotNull(coverItem)
        assertEquals("cover", coverItem?.id)
        assertEquals("Artwork.jpg", coverItem?.href)
        assertTrue(strategy.contains("Manifest ID"))
    }

    @Test
    fun testTextOnlyEpubHasNoDeclaredCover() {
        val opfXml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <package xmlns="http://www.idpf.org/2007/opf" version="2.0">
                <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
                    <dc:title>Plain Text Novel</dc:title>
                    <dc:creator>Anonymous Writer</dc:creator>
                </metadata>
                <manifest>
                    <item id="ch1" href="chapter1.xhtml" media-type="application/xhtml+xml"/>
                    <item id="toc" href="toc.ncx" media-type="application/x-dtbncx+xml"/>
                </manifest>
            </package>
        """.trimIndent()

        val opfData = xmlParser.parseOpf(ByteArrayInputStream(opfXml.toByteArray()))
        val (coverItem, _) = EpubCoverExtractor.resolveCoverManifestItem(opfData)
        assertNull(coverItem)
        assertEquals("Anonymous Writer", opfData.dcCreator)
    }

    @Test
    fun testResolveZipEntryPath() {
        // Base in OEBPS/content.opf referencing relative subfolder
        val path1 = EpubCoverExtractor.resolveZipEntryPath(
            opfFullPath = "OEBPS/content.opf",
            rawHref = "images/cover.jpg"
        )
        assertEquals("OEBPS/images/cover.jpg", path1)

        // URL encoded characters (%20)
        val path2 = EpubCoverExtractor.resolveZipEntryPath(
            opfFullPath = "OEBPS/package.opf",
            rawHref = "Images/My%20Front%20Cover.jpeg"
        )
        assertEquals("OEBPS/Images/My Front Cover.jpeg", path2)

        // Parent directory traversal (..)
        val path3 = EpubCoverExtractor.resolveZipEntryPath(
            opfFullPath = "OEBPS/metadata/content.opf",
            rawHref = "../images/cover.png"
        )
        assertEquals("OEBPS/images/cover.png", path3)

        // Fragment stripping (#fragment)
        val path4 = EpubCoverExtractor.resolveZipEntryPath(
            opfFullPath = "content.opf",
            rawHref = "cover.jpg#cover-page"
        )
        assertEquals("cover.jpg", path4)

        // Literal '+' signs in filenames must not be converted to spaces
        val path5 = EpubCoverExtractor.resolveZipEntryPath(
            opfFullPath = "OEBPS/content.opf",
            rawHref = "Images/C++%20Cover+v1.jpg"
        )
        assertEquals("OEBPS/Images/C++ Cover+v1.jpg", path5)
    }

    @Test
    fun testDomParserBlocksExternalEntityExpansion() {
        val maliciousOpf = """
            <?xml version="1.0" encoding="UTF-8"?>
            <!DOCTYPE package [
              <!ENTITY xxe SYSTEM "file:///etc/passwd">
            ]>
            <package xmlns="http://www.idpf.org/2007/opf" version="2.0">
                <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
                    <dc:title>&xxe;Safe Title</dc:title>
                </metadata>
                <manifest>
                    <item id="cover" href="cover.jpg" media-type="image/jpeg"/>
                </manifest>
            </package>
        """.trimIndent()

        val opfData = xmlParser.parseOpf(ByteArrayInputStream(maliciousOpf.toByteArray()))
        // Must never expand external file contents into dcTitle
        assertTrue(opfData.dcTitle == null || !opfData.dcTitle.contains("root:"))
    }

    @Test
    fun testNormalizePath() {
        assertEquals("a/b/c", EpubCoverExtractor.normalizePath("a/b/c"))
        assertEquals("a/c", EpubCoverExtractor.normalizePath("a/b/../c"))
        assertEquals("c", EpubCoverExtractor.normalizePath("a/b/../../c"))
        assertEquals("a/b", EpubCoverExtractor.normalizePath("./a/b/."))
        assertEquals("images/cover.png", EpubCoverExtractor.normalizePath("OEBPS/Text/../../images/cover.png"))
    }

    @Test
    fun testCorruptArchiveAndThrowingStreamDoNotCrashEpubExtractorOrBitmapDecodeUtils() {
        val truncatedZip = byteArrayOf(0x50, 0x4B, 0x03, 0x04, 0x14, 0x00, 0x00, 0x00)
        val corruptAccessor = object : StorageAccessor {
            override val flavorName: String = "test"
            override fun hasStoragePermission(): Boolean = true
            override fun getPermissionSummary(): String = "test"
            override fun openInputStream(path: String): InputStream = ByteArrayInputStream(truncatedZip)
            override fun openParcelFileDescriptor(path: String): ParcelFileDescriptor? = null
            override fun resolveDirectFile(path: String): File? = null
            override fun probeFileAccess(path: String): FileProbeResult =
                FileProbeResult(true, truncatedZip.size.toLong(), false, "test")
        }

        val result = EpubCoverExtractor(xmlParser).extractCover(corruptAccessor, "/Books/corrupt.epub", 400, 600)
        assertTrue("Expected NoCoverFound for truncated EPUB, got $result", result is CoverExtractionResult.NoCoverFound)

        assertNull(BitmapDecodeUtils.decodeBounds { throw IOException("stream failure") })
        assertNull(
            BitmapDecodeUtils.decodeSampledBitmap(
                openStream = { throw IOException("stream failure") },
                reqWidth = 400,
                reqHeight = 600,
                knownBounds = ImageDimensions(400, 600)
            )
        )
    }

    @Test
    fun testRandomAccessZipArchiveEnforcesEntryCapAndClosesAttachedCloseables() {
        val tempZip = File.createTempFile("bookcover_zip_cap_", ".zip")
        try {
            ZipOutputStream(FileOutputStream(tempZip)).use { zos ->
                zos.putNextEntry(ZipEntry("small.txt"))
                zos.write("hello".toByteArray())
                zos.closeEntry()

                // Highly compressible 26 MB entry (zeros compress to ~26 KB on disk, exceeds 25 MB cap)
                zos.putNextEntry(ZipEntry("bomb.bin"))
                val zeros = ByteArray(64 * 1024)
                repeat((26 * 1024 * 1024) / zeros.size) {
                    zos.write(zeros)
                }
                zos.closeEntry()
            }

            var closedExtra1 = false
            var closedExtra2 = false
            val archive = RandomAccessZipArchive(
                zipFile = ZipFile(tempZip),
                closeables = listOf(
                    AutoCloseable { closedExtra1 = true },
                    AutoCloseable { closedExtra2 = true }
                )
            )
            archive.use { zip ->
                val small = zip.openEntryStream("small.txt")?.bufferedReader()?.use { it.readText() }
                assertEquals("hello", small)
                assertNull(
                    "Entries larger than 25 MB must be rejected by RandomAccessZipArchive",
                    zip.openEntryStream("bomb.bin")
                )
            }
            assertTrue("Expected all attached closeables to be closed (1)", closedExtra1)
            assertTrue("Expected all attached closeables to be closed (2)", closedExtra2)
        } finally {
            tempZip.delete()
        }
    }

    @Test
    fun testSvgExcludedFromRasterImageClassificationAndTurkishLocaleSafe() {
        assertFalse(
            "image/svg+xml must not be classified as a raster image entry",
            EpubCoverExtractor.isImageEntry("OEBPS/cover.svg", "image/svg+xml")
        )
        assertTrue(
            "SVG cover wrapper must be recognized by isSvgEntry",
            EpubCoverExtractor.isSvgEntry("OEBPS/cover.svg", "image/svg+xml")
        )
        assertTrue(
            "JPEG cover must remain classified as a raster image entry",
            EpubCoverExtractor.isImageEntry("OEBPS/COVER.JPG", "IMAGE/JPEG")
        )

        val previousLocale = Locale.getDefault()
        try {
            Locale.setDefault(Locale.forLanguageTag("tr-TR"))
            val opfXml = """
                <?xml version="1.0" encoding="UTF-8"?>
                <package xmlns="http://www.idpf.org/2007/opf" version="3.0">
                    <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
                        <dc:title>Istanbul Cover</dc:title>
                    </metadata>
                    <manifest>
                        <item id="COVER_IMG" href="Images/COVER.JPG" media-type="IMAGE/JPEG" properties="COVER-IMAGE"/>
                    </manifest>
                    <spine/>
                </package>
            """.trimIndent()
            val parsed = xmlParser.parseOpf(ByteArrayInputStream(opfXml.toByteArray()))
            val (resolved, _) = EpubCoverExtractor.resolveCoverManifestItem(parsed)
            assertNotNull(resolved)
            assertEquals("Images/COVER.JPG", resolved!!.href)
            assertTrue(EpubCoverExtractor.isImageEntry(resolved.href, resolved.mediaType))
        } finally {
            Locale.setDefault(previousLocale)
        }
    }

    @Test
    fun testDomParserHandlesNamespacePrefixedOpfElements() {
        val prefixedContainer = """
            <?xml version="1.0" encoding="UTF-8"?>
            <c:container version="1.0" xmlns:c="urn:oasis:names:tc:opendocument:xmlns:container">
                <c:rootfiles>
                    <c:rootfile full-path="OPS/package.opf" media-type="application/oebps-package+xml"/>
                </c:rootfiles>
            </c:container>
        """.trimIndent()
        assertEquals("OPS/package.opf", xmlParser.parseContainerXml(ByteArrayInputStream(prefixedContainer.toByteArray())))

        val prefixedOpf = """
            <?xml version="1.0" encoding="UTF-8"?>
            <opf:package xmlns:opf="http://www.idpf.org/2007/opf" version="3.0">
                <opf:metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
                    <dc:title>Prefixed Book</dc:title>
                    <opf:meta name="cover" content="cover-id"/>
                </opf:metadata>
                <opf:manifest>
                    <opf:item id="cover-id" href="images/cover.png" media-type="image/png" properties="cover-image"/>
                </opf:manifest>
                <opf:spine>
                    <opf:itemref idref="ch1"/>
                </opf:spine>
            </opf:package>
        """.trimIndent()
        val parsed = xmlParser.parseOpf(ByteArrayInputStream(prefixedOpf.toByteArray()))
        assertEquals("Prefixed Book", parsed.dcTitle)
        assertEquals(1, parsed.manifestItems.size)
        assertEquals("images/cover.png", parsed.manifestItems.first().href)
        assertEquals(listOf("ch1"), parsed.spineItemrefs)

        // Root-relative manifest hrefs (starting with '/') must resolve from ZIP root, not opfDir
        assertEquals(
            "OEBPS/images/cover.jpg",
            EpubCoverExtractor.resolveZipEntryPath("OEBPS/content.opf", "/OEBPS/images/cover.jpg")
        )
        assertEquals(
            "images/cover.jpg",
            EpubCoverExtractor.resolveZipEntryPath("OEBPS/content.opf", "/images/cover.jpg")
        )
    }
}
