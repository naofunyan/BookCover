package com.naofunyan.bookcover.extractor

import android.app.Application
import android.graphics.Color
import android.os.ParcelFileDescriptor
import com.naofunyan.bookcover.data.ActiveBook
import com.naofunyan.bookcover.data.ReaderSourceIds
import com.naofunyan.bookcover.storage.FileProbeResult
import com.naofunyan.bookcover.storage.StorageAccessor
import com.naofunyan.bookcover.writer.ScreensaverWriter
import org.junit.Assert.assertEquals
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

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DirectImageCoverExtractorTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private class MapStorageAccessor(
        private val files: Map<String, File>,
        private val grantedPaths: Set<String> = files.keys
    ) : StorageAccessor {
        override val flavorName: String = "test"
        override fun hasStoragePermission(): Boolean = true
        override fun isPathCoveredByGrant(path: String): Boolean = path in grantedPaths
        override fun getPermissionSummary(): String = "Test"
        override fun openParcelFileDescriptor(path: String): ParcelFileDescriptor? =
            files[path]?.let { ParcelFileDescriptor.open(it, ParcelFileDescriptor.MODE_READ_ONLY) }
        override fun openInputStream(path: String): InputStream? =
            files[path]?.let { FileInputStream(it) }
        override fun resolveDirectFile(path: String): File? = files[path]
        override fun probeFileAccess(path: String): FileProbeResult =
            FileProbeResult(path in grantedPaths, files[path]?.length() ?: -1L, true, "OK")
    }

    private fun writePngFile(name: String, width: Int = 120, height: Int = 180): File {
        val file = tempFolder.newFile(name)
        val baos = ByteArrayOutputStream()
        val ok = ScreensaverWriter.encodeRgbStripsToPng(width, height, baos) { _, rows, dest ->
            dest.fill(Color.DKGRAY, 0, width * rows)
        }
        assertTrue(ok)
        file.writeBytes(baos.toByteArray())
        return file
    }

    @Test
    fun extractCover_decodesValidImageAndHandlesCorruptOrMissing() {
        val validPng = writePngFile("cover.png", 140, 210)
        val corruptJpg = tempFolder.newFile("corrupt.jpg").apply { writeText("not-an-image") }
        val storage = MapStorageAccessor(
            mapOf(
                validPng.absolutePath to validPng,
                corruptJpg.absolutePath to corruptJpg
            )
        )
        val extractor = DirectImageCoverExtractor()

        val ok = extractor.extractCover(storage, validPng.absolutePath, 300, 400)
        assertTrue(ok is CoverExtractionResult.Extracted)
        val extracted = ok as CoverExtractionResult.Extracted
        assertEquals("PNG", extracted.sourceFormat)
        assertEquals(140, extracted.originalWidth)
        assertEquals(210, extracted.originalHeight)
        extracted.bitmap.recycle()

        val corrupt = extractor.extractCover(storage, corruptJpg.absolutePath, 300, 400)
        assertTrue(corrupt is CoverExtractionResult.NoCoverFound)

        val missing = extractor.extractCover(storage, "/missing/cover.webp", 300, 400)
        assertTrue(missing is CoverExtractionResult.NoCoverFound)
    }

    @Test
    fun coverExtractor_prefersCoverImagePathAndReturnsAccessDeniedWhenOutsideGrant() {
        val coverPng = writePngFile("standalone_cover.png", 160, 240)
        val storage = MapStorageAccessor(
            files = mapOf(coverPng.absolutePath to coverPng),
            grantedPaths = setOf(coverPng.absolutePath)
        )
        val coverExtractor = CoverExtractor()

        val bookWithCover = ActiveBook(
            uuid = "koreader:123",
            title = "Local Manga",
            authors = "",
            nativeAbsolutePath = "/storage/emulated/0/Books/Series/ch1.cbz",
            lastAccessMillis = 1_000L,
            extension = "cbz",
            querySyntaxUsed = "Test",
            sourceId = ReaderSourceIds.KOREADER,
            coverImagePath = coverPng.absolutePath,
            isHeuristic = true
        )

        val extractedRes = coverExtractor.extractCover(storage, bookWithCover, 300, 400)
        assertTrue(extractedRes is CoverExtractionResult.Extracted)
        (extractedRes as CoverExtractionResult.Extracted).bitmap.recycle()

        // When coverImagePath is outside granted SAF tree, returns AccessDenied instead of NoCoverFound
        val deniedStorage = MapStorageAccessor(
            files = mapOf(coverPng.absolutePath to coverPng),
            grantedPaths = emptySet()
        )
        val deniedRes = coverExtractor.extractCover(deniedStorage, bookWithCover, 300, 400)
        assertTrue(deniedRes is CoverExtractionResult.AccessDenied)
        assertEquals(coverPng.absolutePath, (deniedRes as CoverExtractionResult.AccessDenied).missingPath)
    }
}
