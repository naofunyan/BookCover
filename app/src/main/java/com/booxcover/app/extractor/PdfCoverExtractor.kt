package com.booxcover.app.extractor

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import androidx.core.graphics.createBitmap
import com.booxcover.app.storage.StorageAccessor

class PdfCoverExtractor {

    fun extractCover(
        storageAccessor: StorageAccessor,
        path: String,
        reqWidth: Int,
        reqHeight: Int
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

            // Scale page proportionally to fit within panel dimensions
            val scale = minOf(
                reqWidth.toFloat() / pageWidth.toFloat(),
                reqHeight.toFloat() / pageHeight.toFloat()
            ).coerceAtLeast(0.1f)

            val targetW = (pageWidth * scale).toInt().coerceAtLeast(1)
            val targetH = (pageHeight * scale).toInt().coerceAtLeast(1)

            val bitmap = createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)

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
        } catch (se: SecurityException) {
            CoverExtractionResult.NoCoverFound(
                reason = "PDF is password-protected or encrypted: ${se.message}",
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
