package com.naofunyan.bookcover.extractor

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class PdfCoverExtractorTest {

    private fun extractedPage(index: Int, totalPages: Int): CoverExtractionResult.Extracted =
        CoverExtractionResult.Extracted(
            bitmap = Bitmap.createBitmap(10, 14, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) },
            sourceFormat = "PDF",
            strategyDescription = "PdfRenderer Page $index",
            originalWidth = 100,
            originalHeight = 140,
            coverPageIndex = index,
            totalCoverPages = totalPages,
            autoDefaultCoverPageIndex = 0,
            isSmartFrontCoverDefault = false
        )

    @Test
    fun extractWithPageFallback_retriesPageZeroWhenNonZeroPageHasInvalidDimensionsOrThrows() {
        val dimAttempts = mutableListOf<Int>()
        val dimResult = PdfCoverExtractor.extractWithPageFallback(
            pageCount = 6,
            requestedPageIndex = 3
        ) { idx ->
            dimAttempts.add(idx)
            if (idx == 3) {
                CoverExtractionResult.NoCoverFound("Invalid PDF page dimensions (0x0)")
            } else {
                extractedPage(idx, totalPages = 6)
            }
        }
        assertEquals(listOf(3, 0), dimAttempts)
        assertTrue(dimResult is CoverExtractionResult.Extracted)
        assertEquals(0, (dimResult as CoverExtractionResult.Extracted).coverPageIndex)
        assertEquals(6, dimResult.totalCoverPages)

        val throwAttempts = mutableListOf<Int>()
        val throwResult = PdfCoverExtractor.extractWithPageFallback(
            pageCount = 5,
            requestedPageIndex = 2
        ) { idx ->
            throwAttempts.add(idx)
            if (idx == 2) throw IllegalStateException("Corrupt PDF page stream")
            extractedPage(idx, totalPages = 5)
        }
        assertEquals(listOf(2, 0), throwAttempts)
        assertTrue(throwResult is CoverExtractionResult.Extracted)
        assertEquals(0, (throwResult as CoverExtractionResult.Extracted).coverPageIndex)
    }

    @Test
    fun extractWithPageFallback_clampsOutOfBoundsAndPropagatesSecurityException() {
        val clampedAttempts = mutableListOf<Int>()
        val clamped = PdfCoverExtractor.extractWithPageFallback(
            pageCount = 4,
            requestedPageIndex = 99
        ) { idx ->
            clampedAttempts.add(idx)
            extractedPage(idx, totalPages = 4)
        }
        assertEquals(listOf(3), clampedAttempts)
        assertEquals(3, (clamped as CoverExtractionResult.Extracted).coverPageIndex)

        var securityCaught = false
        val secAttempts = mutableListOf<Int>()
        try {
            PdfCoverExtractor.extractWithPageFallback(
                pageCount = 4,
                requestedPageIndex = 2
            ) { idx ->
                secAttempts.add(idx)
                throw SecurityException("Encrypted PDF")
            }
        } catch (_: SecurityException) {
            securityCaught = true
        }
        assertTrue(securityCaught)
        assertEquals(listOf(2), secAttempts)

        val empty = PdfCoverExtractor.extractWithPageFallback(pageCount = 0, requestedPageIndex = 0) {
            extractedPage(it, 0)
        }
        assertTrue(empty is CoverExtractionResult.NoCoverFound)

        // Negative pageIndex clamps to 0 with a single attempt
        val negAttempts = mutableListOf<Int>()
        val negResult = PdfCoverExtractor.extractWithPageFallback(pageCount = 4, requestedPageIndex = -3) { idx ->
            negAttempts.add(idx)
            extractedPage(idx, totalPages = 4)
        }
        assertEquals(listOf(0), negAttempts)
        assertEquals(0, (negResult as CoverExtractionResult.Extracted).coverPageIndex)

        // Page 0 failing returns NoCoverFound directly without retrying itself
        val zeroFailAttempts = mutableListOf<Int>()
        val zeroFail = PdfCoverExtractor.extractWithPageFallback(pageCount = 4, requestedPageIndex = 0) { idx ->
            zeroFailAttempts.add(idx)
            CoverExtractionResult.NoCoverFound("Corrupt page 0")
        }
        assertEquals(listOf(0), zeroFailAttempts)
        assertTrue(zeroFail is CoverExtractionResult.NoCoverFound)

        // OutOfMemoryError on a non-zero page propagates immediately without retrying page 0
        val oomAttempts = mutableListOf<Int>()
        var oomCaught = false
        try {
            PdfCoverExtractor.extractWithPageFallback(pageCount = 4, requestedPageIndex = 2) { idx ->
                oomAttempts.add(idx)
                throw OutOfMemoryError("Simulated OOM")
            }
        } catch (_: OutOfMemoryError) {
            oomCaught = true
        }
        assertTrue(oomCaught)
        assertEquals(listOf(2), oomAttempts)
    }
}
