package com.naofunyan.bookcover.extractor

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import androidx.core.graphics.createBitmap
import com.naofunyan.bookcover.preferences.ScaleMode
import com.naofunyan.bookcover.storage.StorageAccessor

class PdfCoverExtractor {

    companion object {
        internal const val MAX_PDF_PAGE_POINTS = 20_000

        /**
         * Attempts to render [requestedPageIndex] (clamped to `0..pageCount - 1`),
         * retrying page `0` if a non-zero page fails dimension validation or throws
         * a non-security, non-OOM error so a single corrupt page never hides the cover stepper.
         */
        internal fun extractWithPageFallback(
            pageCount: Int,
            requestedPageIndex: Int,
            renderPage: (Int) -> CoverExtractionResult
        ): CoverExtractionResult {
            if (pageCount <= 0) {
                return CoverExtractionResult.NoCoverFound(
                    reason = "PDF document has 0 pages"
                )
            }
            val safeIndex = requestedPageIndex.coerceIn(0, pageCount - 1)
            val firstResult = try {
                renderPage(safeIndex)
            } catch (se: SecurityException) {
                throw se
            } catch (oom: OutOfMemoryError) {
                throw oom
            } catch (t: Throwable) {
                if (safeIndex == 0) throw t
                null
            }
            if (firstResult is CoverExtractionResult.Extracted) {
                return firstResult
            }
            if (safeIndex != 0) {
                return renderPage(0)
            }
            return firstResult ?: CoverExtractionResult.NoCoverFound(
                reason = "PDF render failed on page 0"
            )
        }
    }

    fun extractCover(
        storageAccessor: StorageAccessor,
        path: String,
        reqWidth: Int,
        reqHeight: Int,
        scaleMode: ScaleMode = ScaleMode.FIT_CENTER,
        pageIndex: Int = 0
    ): CoverExtractionResult {
        val pfd = storageAccessor.openParcelFileDescriptor(path)
            ?: return CoverExtractionResult.NoCoverFound(
                reason = "Cannot open seekable file descriptor for PDF: $path"
            )

        var renderer: PdfRenderer? = null

        return try {
            renderer = PdfRenderer(pfd)
            val pageCount = renderer.pageCount
            if (pageCount <= 0) {
                return CoverExtractionResult.NoCoverFound(
                    reason = "PDF document has 0 pages: $path"
                )
            }

            extractWithPageFallback(
                pageCount = pageCount,
                requestedPageIndex = pageIndex
            ) { candidateIndex ->
                renderSinglePage(
                    renderer = renderer,
                    pageIndex = candidateIndex,
                    pageCount = pageCount,
                    reqWidth = reqWidth,
                    reqHeight = reqHeight,
                    scaleMode = scaleMode
                )
            }
        } catch (se: SecurityException) {
            CoverExtractionResult.NoCoverFound(
                reason = "PDF is password-protected or encrypted: ${se.message}"
            )
        } catch (_: OutOfMemoryError) {
            CoverExtractionResult.NoCoverFound(
                reason = "PDF page too large to render within available memory"
            )
        } catch (t: Throwable) {
            CoverExtractionResult.NoCoverFound(
                reason = "PDF render failed: ${t.javaClass.simpleName}: ${t.message}"
            )
        } finally {
            try {
                renderer?.close()
            } catch (_: Exception) {}
            try {
                pfd.close()
            } catch (_: Exception) {}
        }
    }

    private fun renderSinglePage(
        renderer: PdfRenderer,
        pageIndex: Int,
        pageCount: Int,
        reqWidth: Int,
        reqHeight: Int,
        scaleMode: ScaleMode
    ): CoverExtractionResult {
        var page: PdfRenderer.Page? = null
        return try {
            page = renderer.openPage(pageIndex)
            val pageWidth = page.width
            val pageHeight = page.height

            if (pageWidth <= 0 || pageHeight <= 0 ||
                pageWidth > MAX_PDF_PAGE_POINTS || pageHeight > MAX_PDF_PAGE_POINTS
            ) {
                return CoverExtractionResult.NoCoverFound(
                    reason = "Invalid PDF page dimensions (${pageWidth}x${pageHeight})"
                )
            }

            // Scale page proportionally to match the active framing mode so FIT_CENTER / FRAMED
            // don't waste CPU rendering 2x oversized bitmaps on heavy artbook/scanned PDFs, while
            // matching landscape pages against the panel's long edge so landscape covers stay crisp.
            val isFitLike = scaleMode == ScaleMode.FIT_CENTER || scaleMode == ScaleMode.FRAMED
            val isLandscapePage = pageWidth > pageHeight
            val effReqW = if (isLandscapePage) maxOf(reqWidth, reqHeight) else minOf(reqWidth, reqHeight)
            val effReqH = if (isLandscapePage) minOf(reqWidth, reqHeight) else maxOf(reqWidth, reqHeight)
            val maxTargetDim = if (isFitLike) {
                maxOf(effReqW, effReqH).coerceAtLeast(1)
            } else {
                (maxOf(effReqW, effReqH).coerceAtLeast(1) * 3) / 2
            }
            val desiredScale = if (isFitLike) {
                minOf(
                    effReqW.toFloat() / pageWidth.toFloat(),
                    effReqH.toFloat() / pageHeight.toFloat()
                )
            } else {
                maxOf(
                    effReqW.toFloat() / pageWidth.toFloat(),
                    effReqH.toFloat() / pageHeight.toFloat()
                )
            }
            val ceilingScale = minOf(
                maxTargetDim.toFloat() / pageWidth.toFloat(),
                maxTargetDim.toFloat() / pageHeight.toFloat()
            )
            val scale = minOf(desiredScale, ceilingScale).coerceAtMost(4f)

            val targetW = (pageWidth * scale).toInt().coerceIn(1, maxTargetDim)
            val targetH = (pageHeight * scale).toInt().coerceIn(1, maxTargetDim)

            var bitmap: Bitmap? = null
            try {
                bitmap = createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)

                // CRITICAL for E-Ink: Fill background with pure white (#FFFFFF)
                // because PdfRenderer defaults to transparent (#00000000), which turns black on E-Ink
                val canvas = Canvas(bitmap)
                canvas.drawColor(Color.WHITE)

                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)

                CoverExtractionResult.Extracted(
                    bitmap = bitmap,
                    sourceFormat = "PDF",
                    strategyDescription = "PdfRenderer Page $pageIndex (${pageWidth}x${pageHeight} pt -> ${targetW}x${targetH} px)",
                    originalWidth = pageWidth,
                    originalHeight = pageHeight,
                    extractedAuthor = null,
                    coverPageIndex = pageIndex,
                    totalCoverPages = pageCount,
                    autoDefaultCoverPageIndex = 0,
                    isSmartFrontCoverDefault = false
                )
            } catch (t: Throwable) {
                BitmapDecodeUtils.recycleSafely(bitmap)
                throw t
            }
        } finally {
            try {
                page?.close()
            } catch (_: Exception) {}
        }
    }
}
