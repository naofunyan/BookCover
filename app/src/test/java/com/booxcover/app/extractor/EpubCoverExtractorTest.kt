package com.booxcover.app.extractor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream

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
}
