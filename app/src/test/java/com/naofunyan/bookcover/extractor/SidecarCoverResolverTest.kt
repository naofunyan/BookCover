package com.naofunyan.bookcover.extractor

import android.app.Application
import android.graphics.Color
import android.os.ParcelFileDescriptor
import com.naofunyan.bookcover.data.ActiveBook
import com.naofunyan.bookcover.storage.FileProbeResult
import com.naofunyan.bookcover.storage.StorageAccessor
import com.naofunyan.bookcover.storage.StorageEntry
import com.naofunyan.bookcover.writer.ScreensaverWriter
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.io.path.createTempDirectory

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class)
class SidecarCoverResolverTest {

    private lateinit var tempDir: File

    @Before
    fun setUp() {
        tempDir = createTempDirectory("sidecar_resolver_test").toFile()
    }

    @After
    fun tearDown() {
        tempDir.deleteRecursively()
    }

    private fun createValidPng(file: File, color: Int): File {
        val baos = ByteArrayOutputStream()
        assertTrue(
            ScreensaverWriter.encodeRgbStripsToPng(40, 60, baos) { _, rows, dest ->
                dest.fill(color, 0, 40 * rows)
            }
        )
        file.writeBytes(baos.toByteArray())
        return file
    }

    private fun createEpub(file: File, includeCover: Boolean, coverColor: Int = Color.BLUE): File {
        val containerXml = """
            <?xml version="1.0"?>
            <container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
              <rootfiles><rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/></rootfiles>
            </container>
        """.trimIndent()
        val manifestItem = if (includeCover) {
            """<item id="c" href="cover.png" media-type="image/png" properties="cover-image"/>"""
        } else {
            ""
        }
        val opfXml = """
            <?xml version="1.0" encoding="utf-8"?>
            <package xmlns="http://www.idpf.org/2007/opf" version="3.0">
              <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
                <dc:title>Book</dc:title>
                <dc:creator></dc:creator>
              </metadata>
              <manifest>$manifestItem</manifest>
              <spine/>
            </package>
        """.trimIndent()
        ZipOutputStream(FileOutputStream(file)).use { zos ->
            zos.putNextEntry(ZipEntry("META-INF/container.xml"))
            zos.write(containerXml.toByteArray())
            zos.closeEntry()
            zos.putNextEntry(ZipEntry("OEBPS/content.opf"))
            zos.write(opfXml.toByteArray())
            zos.closeEntry()
            if (includeCover) {
                val baos = ByteArrayOutputStream()
                ScreensaverWriter.encodeRgbStripsToPng(40, 60, baos) { _, rows, dest ->
                    dest.fill(coverColor, 0, 40 * rows)
                }
                zos.putNextEntry(ZipEntry("OEBPS/cover.png"))
                zos.write(baos.toByteArray())
                zos.closeEntry()
            }
        }
        return file
    }

    private fun fakeStorageFor(deniedPaths: Set<String> = emptySet()): StorageAccessor =
        object : StorageAccessor {
            override val flavorName: String = "test"
            override fun hasStoragePermission(): Boolean = true
            override fun isPathCoveredByGrant(path: String): Boolean = path !in deniedPaths
            override fun listChildren(dirPath: String): List<StorageEntry> {
                val d = File(dirPath)
                if (!d.isDirectory) return emptyList()
                return d.listFiles().orEmpty().map { f ->
                    StorageEntry(
                        name = f.name,
                        absolutePath = f.absolutePath,
                        isDirectory = f.isDirectory,
                        sizeBytes = if (f.isFile) f.length() else 0L,
                        lastModifiedMillis = f.lastModified()
                    )
                }
            }
            override fun getPermissionSummary(): String = "Granted"
            override fun openParcelFileDescriptor(path: String): ParcelFileDescriptor? =
                File(path).takeIf { it.isFile }?.let { ParcelFileDescriptor.open(it, ParcelFileDescriptor.MODE_READ_ONLY) }
            override fun openInputStream(path: String): InputStream? =
                File(path).takeIf { it.isFile }?.let { FileInputStream(it) }
            override fun resolveDirectFile(path: String): File? = File(path).takeIf { it.isFile }
            override fun probeFileAccess(path: String): FileProbeResult = FileProbeResult(true, 0L, true, "ok")
        }

    private fun bookFor(file: File): ActiveBook = ActiveBook(
        uuid = "uuid-${file.name}",
        title = file.nameWithoutExtension,
        authors = "",
        nativeAbsolutePath = file.absolutePath,
        lastAccessMillis = file.lastModified(),
        extension = file.extension,
        querySyntaxUsed = "Test"
    )

    @Test
    fun stemOverride_takesPrecedenceInMultiBookDir_andCorruptOverrideFallsBackToEmbedded() {
        val bookA = createEpub(File(tempDir, "Dune.epub"), includeCover = true, coverColor = Color.BLUE)
        createEpub(File(tempDir, "Foundation.epub"), includeCover = true, coverColor = Color.GREEN)
        val overrideImg = createValidPng(File(tempDir, "Dune.jpg"), Color.RED)

        val extractor = CoverExtractor()
        val result = extractor.extractCover(fakeStorageFor(), bookFor(bookA), 200, 300)
        assertTrue(result is CoverExtractionResult.Extracted)
        val extracted = result as CoverExtractionResult.Extracted
        assertEquals(overrideImg.absolutePath, extracted.sidecarCoverPath)
        assertTrue(extracted.strategyDescription.contains("Sidecar override"))
        assertEquals(overrideImg.length(), extracted.sidecarFileSize)
        extracted.bitmap.recycle()

        // Corrupt override falls back to embedded cover without binding broken sidecar
        overrideImg.writeBytes(byteArrayOf(1, 2, 3, 4))
        val fallbackResult = extractor.extractCover(fakeStorageFor(), bookFor(bookA), 200, 300)
        assertTrue(fallbackResult is CoverExtractionResult.Extracted)
        val embedded = fallbackResult as CoverExtractionResult.Extracted
        assertNull(embedded.sidecarCoverPath)
        assertEquals("EPUB", embedded.sourceFormat)
        embedded.bitmap.recycle()
    }

    @Test
    fun calibreCoverFallback_matchesSingleBookDir_andRejectsSharedMultiBookDir() {
        val singleDir = File(tempDir, "calibre_single").apply { mkdirs() }
        val coverless = createEpub(File(singleDir, "Novel.epub"), includeCover = false)
        val calibreCover = createValidPng(File(singleDir, "cover.jpg"), Color.MAGENTA)
        File(singleDir, "metadata.opf").writeText(
            """
            <?xml version="1.0" encoding="utf-8"?>
            <package xmlns="http://www.idpf.org/opf/2007" version="2.0">
              <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
                <dc:creator>Frank Herbert</dc:creator>
              </metadata>
            </package>
            """.trimIndent()
        )

        val extractor = CoverExtractor()
        val singleRes = extractor.extractCover(fakeStorageFor(), bookFor(coverless), 200, 300)
        assertTrue(singleRes is CoverExtractionResult.Extracted)
        val extractedSingle = singleRes as CoverExtractionResult.Extracted
        assertEquals(calibreCover.absolutePath, extractedSingle.sidecarCoverPath)
        assertEquals("Frank Herbert", extractedSingle.extractedAuthor)
        extractedSingle.bitmap.recycle()

        // Multi-book shared directory with stray cover.jpg must reject folder fallback
        val sharedDir = File(tempDir, "shared_books").apply { mkdirs() }
        val coverlessA = createEpub(File(sharedDir, "BookA.epub"), includeCover = false)
        createEpub(File(sharedDir, "BookB.epub"), includeCover = false)
        createValidPng(File(sharedDir, "cover.jpg"), Color.YELLOW)

        val sharedRes = extractor.extractCover(fakeStorageFor(), bookFor(coverlessA), 200, 300)
        assertTrue("Stray cover.jpg in shared folder must not hijack BookA", sharedRes is CoverExtractionResult.NoCoverFound)
    }

    @Test
    fun metadataOpf_authorFallback_enforcesGrantScopeAndXxeSafety() {
        val dir = File(tempDir, "opf_security").apply { mkdirs() }
        val coverless = createEpub(File(dir, "Doc.epub"), includeCover = false)
        val opfFile = File(dir, "metadata.opf").apply {
            writeText(
                """
                <?xml version="1.0" encoding="utf-8"?>
                <!DOCTYPE package [<!ENTITY xxe SYSTEM "file:///etc/passwd">]>
                <package xmlns="http://www.idpf.org/opf/2007" version="2.0">
                  <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
                    <dc:creator>&xxe;</dc:creator>
                  </metadata>
                </package>
                """.trimIndent()
            )
        }

        val resolver = SidecarCoverResolver()
        val lookup = resolver.resolve(fakeStorageFor(), coverless.absolutePath)
        assertNotNull(lookup.metadataOpfEntry)
        val xxeAuthor = resolver.extractAuthorFromOpf(fakeStorageFor(), lookup.metadataOpfEntry!!)
        assertNull("DOCTYPE/XXE payload must be rejected safely", xxeAuthor)

        // Denied path must be excluded from resolve()
        val deniedLookup = resolver.resolve(
            fakeStorageFor(deniedPaths = setOf(opfFile.absolutePath)),
            coverless.absolutePath
        )
        assertNull(deniedLookup.metadataOpfEntry)
    }

    @Test
    fun directStorage_embeddedCoverAndStemOverride_neverCallsListChildren() {
        val dir = File(tempDir, "fast_direct").apply { mkdirs() }
        val embeddedBook = createEpub(File(dir, "Embedded.epub"), includeCover = true, coverColor = Color.BLUE)
        val overrideImg = createValidPng(File(dir, "Override.jpg"), Color.RED)
        val overrideBook = createEpub(File(dir, "Override.epub"), includeCover = true, coverColor = Color.GREEN)

        var listChildrenCount = 0
        val countingStorage = object : StorageAccessor {
            override val flavorName: String = "github"
            override fun hasStoragePermission(): Boolean = true
            override fun isPathCoveredByGrant(path: String): Boolean = true
            override fun listChildren(dirPath: String): List<StorageEntry> {
                listChildrenCount++
                return emptyList()
            }
            override fun getPermissionSummary(): String = "Granted"
            override fun openParcelFileDescriptor(path: String): ParcelFileDescriptor? =
                File(path).takeIf { it.isFile }?.let { ParcelFileDescriptor.open(it, ParcelFileDescriptor.MODE_READ_ONLY) }
            override fun openInputStream(path: String): InputStream? =
                File(path).takeIf { it.isFile }?.let { FileInputStream(it) }
            override fun resolveDirectFile(path: String): File? = File(path).takeIf { it.isFile }
            override fun probeFileAccess(path: String): FileProbeResult = FileProbeResult(true, 0L, true, "ok")
        }

        val extractor = CoverExtractor()
        val embeddedRes = extractor.extractCover(countingStorage, bookFor(embeddedBook), 200, 300)
        assertTrue(embeddedRes is CoverExtractionResult.Extracted)
        assertEquals("EPUB", (embeddedRes as CoverExtractionResult.Extracted).sourceFormat)
        assertEquals("Direct storage embedded cover must not call listChildren()", 0, listChildrenCount)
        embeddedRes.bitmap.recycle()

        val overrideRes = extractor.extractCover(countingStorage, bookFor(overrideBook), 200, 300)
        assertTrue(overrideRes is CoverExtractionResult.Extracted)
        assertEquals(overrideImg.absolutePath, (overrideRes as CoverExtractionResult.Extracted).sidecarCoverPath)
        assertEquals("Direct storage stem override must not call listChildren()", 0, listChildrenCount)
        overrideRes.bitmap.recycle()
    }

    @Test
    fun extractAuthorOnly_handlesNonEpubDirectAndSafMetadataOpfCorruptEpubAndUngrantedPaths() {
        val dir = File(tempDir, "author_only_edge").apply { mkdirs() }
        val pdfFile = File(dir, "Manual.pdf").apply { writeBytes(byteArrayOf(0x25, 0x50, 0x44, 0x46)) }
        val corruptEpub = File(dir, "Corrupt.epub").apply { writeBytes(byteArrayOf(1, 2, 3, 4)) }
        File(dir, "metadata.opf").writeText(
            """
            <?xml version="1.0" encoding="utf-8"?>
            <package xmlns="http://www.idpf.org/opf/2007" version="2.0">
              <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
                <dc:creator>Ursula K. Le Guin</dc:creator>
              </metadata>
            </package>
            """.trimIndent()
        )

        val extractor = CoverExtractor()

        // 1. Direct storage non-EPUB reads sibling metadata.opf via O(1) fast path (zero listChildren calls)
        var directListCalls = 0
        val directStorage = object : StorageAccessor {
            override val flavorName: String = "github"
            override fun hasStoragePermission(): Boolean = true
            override fun isPathCoveredByGrant(path: String): Boolean = true
            override fun listChildren(dirPath: String): List<StorageEntry> {
                directListCalls++
                return emptyList()
            }
            override fun getPermissionSummary(): String = "Granted"
            override fun openParcelFileDescriptor(path: String): ParcelFileDescriptor? = null
            override fun openInputStream(path: String): InputStream? =
                File(path).takeIf { it.isFile }?.let { FileInputStream(it) }
            override fun resolveDirectFile(path: String): File? = File(path).takeIf { it.isFile }
            override fun probeFileAccess(path: String): FileProbeResult = FileProbeResult(true, 0L, true, "ok")
        }
        assertEquals("Ursula K. Le Guin", extractor.extractAuthorOnly(directStorage, bookFor(pdfFile)))
        assertEquals("Direct storage metadata.opf lookup must not list directory", 0, directListCalls)

        // 2. SAF storage (resolveDirectFile == null) falls back to resolve().metadataOpfEntry
        var safListCalls = 0
        val safStorage = object : StorageAccessor {
            override val flavorName: String = "play"
            override fun hasStoragePermission(): Boolean = true
            override fun isPathCoveredByGrant(path: String): Boolean = true
            override fun listChildren(dirPath: String): List<StorageEntry> {
                safListCalls++
                val d = File(dirPath)
                return d.listFiles().orEmpty().map { f ->
                    StorageEntry(f.name, f.absolutePath, f.isDirectory, f.length(), f.lastModified())
                }
            }
            override fun getPermissionSummary(): String = "SAF"
            override fun openParcelFileDescriptor(path: String): ParcelFileDescriptor? = null
            override fun openInputStream(path: String): InputStream? =
                File(path).takeIf { it.isFile }?.let { FileInputStream(it) }
            override fun resolveDirectFile(path: String): File? = null
            override fun probeFileAccess(path: String): FileProbeResult = FileProbeResult(true, 0L, true, "ok")
        }
        assertEquals("Ursula K. Le Guin", extractor.extractAuthorOnly(safStorage, bookFor(pdfFile)))
        assertTrue("SAF storage must resolve metadata.opf via listChildren()", safListCalls > 0)

        // 3. Corrupt EPUB falls back cleanly to sibling metadata.opf, and to null when absent
        assertEquals("Ursula K. Le Guin", extractor.extractAuthorOnly(directStorage, bookFor(corruptEpub)))
        val isolatedDir = File(tempDir, "corrupt_no_opf").apply { mkdirs() }
        val isolatedCorruptEpub = File(isolatedDir, "Broken.epub").apply { writeBytes(byteArrayOf(9, 8, 7)) }
        assertNull(extractor.extractAuthorOnly(directStorage, bookFor(isolatedCorruptEpub)))

        // 4. Ungranted book path fails closed to null without touching storage
        assertNull(
            extractor.extractAuthorOnly(
                fakeStorageFor(deniedPaths = setOf(pdfFile.absolutePath)),
                bookFor(pdfFile)
            )
        )
    }
}
