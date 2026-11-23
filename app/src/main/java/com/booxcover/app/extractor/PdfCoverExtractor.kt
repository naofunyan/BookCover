package com.booxcover.app.extractor

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import androidx.core.graphics.createBitmap
import com.booxcover.app.preferences.ScaleMode
import com.booxcover.app.storage.StorageAccessor

class PdfCoverExtractor {

    fun extractCover(
        storageAccessor: StorageAccessor,
        path: String,
        reqWidth: Int,
        reqHeight: Int,
        scaleMode: ScaleMode = ScaleMode.FIT_CENTER
    ): CoverExtractionResult {
        val startTime = System.currentTimeMillis()
        val pfd = storageAccessor.openParcelFileDescriptor(path)
            ?: return CoverExtractionResult.NoCoverFound(
                reason = "Cannot open seekable file descriptor for PDF: $path",
                elapsedMs = System.currentTimeMillis() - startTime
            )

        var renderer: PdfRenderer? = null
        var page: PdfRenderer.Page? = null

        return try {
            renderer = PdfRenderer(pfd)
            if (renderer.pageCount <= 0) {
                return CoverExtractionResult.NoCoverFound(
                    reason = "PDF document has 0 pages: $path",
                    elapsedMs = System.currentTimeMillis() - startTime
                )
            }

            page = renderer.openPage(0)
            val pageWidth = page.width
            val pageHeight = page.height

            if (pageWidth <= 0 || pageHeight <= 0) {
                return CoverExtractionResult.NoCoverFound(
                    reason = "Invalid PDF page dimensions (${pageWidth}x${pageHeight}): $path",
                    elapsedMs = System.currentTimeMillis() - startTime
                )
            }

            // Scale page proportionally to match the active framing mode so FIT_CENTER doesn't
            // waste CPU rendering 2x oversized bitmaps on heavy artbook/scanned PDFs.
            val maxTargetDim = if (scaleMode == ScaleMode.FIT_CENTER) {
                maxOf(reqWidth, reqHeight).coerceAtLeast(1)
            } else {
                (maxOf(reqWidth, reqHeight).coerceAtLeast(1) * 3) / 2
            }
            val desiredScale = if (scaleMode == ScaleMode.FIT_CENTER) {
                minOf(
                    reqWidth.toFloat() / pageWidth.toFloat(),
                    reqHeight.toFloat() / pageHeight.toFloat()
                )
            } else {
                maxOf(
                    reqWidth.toFloat() / pageWidth.toFloat(),
                    reqHeight.toFloat() / pageHeight.toFloat()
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
                    sampleSize = 1,
                    extractedAuthor = null,
                    elapsedMs = System.currentTimeMillis() - startTime
                )
            } catch (t: Throwable) {
                try {
                    if (bitmap != null && !bitmap.isRecycled) {
                        bitmap.recycle()
                    }
                } catch (_: Exception) {}
                throw t
            }
        } catch (se: SecurityException) {
            CoverExtractionResult.NoCoverFound(
                reason = "PDF is password-protected or encrypted: ${se.message}",
                elapsedMs = System.currentTimeMillis() - startTime
            )
        } catch (_: OutOfMemoryError) {
            CoverExtractionResult.NoCoverFound(
                reason = "PDF page too large to render within available memory",
                elapsedMs = System.currentTimeMillis() - startTime
            )
        } catch (e: Exception) {
            CoverExtractionResult.NoCoverFound(
                reason = "PDF render failed: ${e.message}",
                elapsedMs = System.currentTimeMillis() - startTime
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
