package com.naofunyan.bookcover.extractor

import android.content.Context
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.os.ParcelFileDescriptor
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.naofunyan.bookcover.preferences.ScaleMode
import com.naofunyan.bookcover.storage.FileProbeResult
import com.naofunyan.bookcover.storage.StorageAccessor
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream

@RunWith(AndroidJUnit4::class)
class PdfCoverExtractorInstrumentedTest {

    private lateinit var context: Context
    private lateinit var testDir: File
    private val extractor = PdfCoverExtractor()

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        testDir = File(context.cacheDir, "pdf_instrumented_tests").apply {
            deleteRecursively()
            mkdirs()
        }
    }

    @After
    fun tearDown() {
        testDir.deleteRecursively()
    }

    private fun createSimplePdf(fileName: String, pageWidth: Int, pageHeight: Int): File {
        val file = File(testDir, fileName)
        val doc = PdfDocument()
        try {
            val pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, 1).create()
            val page = doc.startPage(pageInfo)
            val paint = Paint().apply {
                color = Color.BLACK
                style = Paint.Style.FILL
            }
            // Draw a solid black rectangle in the middle 1/3, leaving borders completely transparent
            page.canvas.drawRect(
                pageWidth * 0.35f,
                pageHeight * 0.35f,
                pageWidth * 0.65f,
                pageHeight * 0.65f,
                paint
            )
            doc.finishPage(page)
            FileOutputStream(file).use { out -> doc.writeTo(out) }
        } finally {
            doc.close()
        }
        return file
    }

    private class TrackingStorageAccessor : StorageAccessor {
        override val flavorName: String = "androidTest"
        var lastOpenedPfd: ParcelFileDescriptor? = null

        override fun hasStoragePermission(): Boolean = true
        override fun getPermissionSummary(): String = "Test"
        override fun openParcelFileDescriptor(path: String): ParcelFileDescriptor? {
            val file = File(path)
            if (!file.exists()) return null
            return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).also {
                lastOpenedPfd = it
            }
        }

        override fun openInputStream(path: String): InputStream? {
            val file = File(path)
            return if (file.exists()) FileInputStream(file) else null
        }

        override fun resolveDirectFile(path: String): File? = File(path).takeIf { it.exists() }
        override fun probeFileAccess(path: String): FileProbeResult =
            FileProbeResult(true, File(path).length(), true, "OK")
    }

    @Test
    fun transparentPdf_fillsWhiteBackgroundAndRendersBlackCenter() {
        val pdfFile = createSimplePdf("transparent_cover.pdf", pageWidth = 300, pageHeight = 400)
        val accessor = TrackingStorageAccessor()

        val result = extractor.extractCover(
            storageAccessor = accessor,
            path = pdfFile.absolutePath,
            reqWidth = 300,
            reqHeight = 400,
            scaleMode = ScaleMode.FIT_CENTER
        )

        assertTrue("Expected Extracted, got $result", result is CoverExtractionResult.Extracted)
        val extracted = result as CoverExtractionResult.Extracted
        try {
            val bmp = extracted.bitmap
            assertEquals("PDF", extracted.sourceFormat)
            assertEquals(300, bmp.width)
            assertEquals(400, bmp.height)

            // Critical E-Ink invariant: transparent PDF margins must render pure opaque WHITE, not black
            assertEquals(Color.WHITE, bmp.getPixel(5, 5))
            assertEquals(Color.WHITE, bmp.getPixel(bmp.width - 6, 5))
            assertEquals(Color.WHITE, bmp.getPixel(5, bmp.height - 6))
            assertEquals(Color.WHITE, bmp.getPixel(bmp.width - 6, bmp.height - 6))

            // Center drawn black rectangle must render solid BLACK
            assertEquals(Color.BLACK, bmp.getPixel(bmp.width / 2, bmp.height / 2))
        } finally {
            extracted.bitmap.recycle()
        }
    }

    @Test
    fun oversizedBlueprintPdf_isClampedWithinScaleModeCeilingWithoutOom() {
        val blueprintPdf = createSimplePdf("blueprint_5000.pdf", pageWidth = 5000, pageHeight = 5000)
        val accessor = TrackingStorageAccessor()

        // FIT_CENTER clamps max dimension to 1x max(reqWidth, reqHeight)
        val fitResult = extractor.extractCover(
            storageAccessor = accessor,
            path = blueprintPdf.absolutePath,
            reqWidth = 600,
            reqHeight = 800,
            scaleMode = ScaleMode.FIT_CENTER
        )
        assertTrue("Expected Extracted for FIT_CENTER, got $fitResult", fitResult is CoverExtractionResult.Extracted)
        val fitBitmap = (fitResult as CoverExtractionResult.Extracted).bitmap
        try {
            assertTrue("Expected width <= 800, was ${fitBitmap.width}", fitBitmap.width <= 800)
            assertTrue("Expected height <= 800, was ${fitBitmap.height}", fitBitmap.height <= 800)
        } finally {
            fitBitmap.recycle()
        }

        // CENTER_CROP clamps max dimension to 1.5x max(reqWidth, reqHeight) = 1200
        val cropResult = extractor.extractCover(
            storageAccessor = accessor,
            path = blueprintPdf.absolutePath,
            reqWidth = 600,
            reqHeight = 800,
            scaleMode = ScaleMode.CENTER_CROP
        )
        assertTrue("Expected Extracted for CENTER_CROP, got $cropResult", cropResult is CoverExtractionResult.Extracted)
        val cropBitmap = (cropResult as CoverExtractionResult.Extracted).bitmap
        try {
            assertTrue("Expected width <= 1200, was ${cropBitmap.width}", cropBitmap.width <= 1200)
            assertTrue("Expected height <= 1200, was ${cropBitmap.height}", cropBitmap.height <= 1200)
        } finally {
            cropBitmap.recycle()
        }
    }

    @Test
    fun corruptPdf_returnsNoCoverFoundAndClosesParcelFileDescriptor() {
        val corruptFile = File(testDir, "corrupt.pdf").apply {
            writeText("NOT A VALID PDF HEADER %%%%")
        }
        val accessor = TrackingStorageAccessor()

        val result = extractor.extractCover(
            storageAccessor = accessor,
            path = corruptFile.absolutePath,
            reqWidth = 400,
            reqHeight = 600
        )

        assertTrue("Expected NoCoverFound, got $result", result is CoverExtractionResult.NoCoverFound)
        val pfd = accessor.lastOpenedPfd
        assertNotNull("Expected StorageAccessor to have opened a PFD", pfd)
        assertFalse(
            "Expected ParcelFileDescriptor to be closed in finally block",
            pfd!!.fileDescriptor.valid()
        )
    }
}
