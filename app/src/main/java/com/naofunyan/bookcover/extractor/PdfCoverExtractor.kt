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
    }

    fun extractCover(
        storageAccessor: StorageAccessor,
        path: String,
        reqWidth: Int,
        reqHeight: Int,
        scaleMode: ScaleMode = ScaleMode.FIT_CENTER
    ): CoverExtractionResult {
        val pfd = storageAccessor.openParcelFileDescriptor(path)
            ?: return CoverExtractionResult.NoCoverFound(
                reason = "Cannot open seekable file descriptor for PDF: $path"
            )

        var renderer: PdfRenderer? = null
        var page: PdfRenderer.Page? = null

        return try {
            renderer = PdfRenderer(pfd)
            if (renderer.pageCount <= 0) {
                return CoverExtractionResult.NoCoverFound(
                    reason = "PDF document has 0 pages: $path"
                )
            }

            page = renderer.openPage(0)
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
                    strategyDescription = "PdfRenderer Page 0 (${pageWidth}x${pageHeight} pt -> ${targetW}x${targetH} px)",
                    originalWidth = pageWidth,
                    originalHeight = pageHeight,
                    extractedAuthor = null
                )
            } catch (t: Throwable) {
                BitmapDecodeUtils.recycleSafely(bitmap)
                throw t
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
                page?.close()
            } catch (_: Exception) {}
            try {
                renderer?.close()
            } catch (_: Exception) {}
            try {
                pfd.close()
            } catch (_: Exception) {}
        }
    }
}
