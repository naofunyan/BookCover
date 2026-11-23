package com.booxcover.app.extractor

import android.graphics.Bitmap
import com.booxcover.app.data.ActiveBook
import com.booxcover.app.preferences.ScaleMode
import com.booxcover.app.storage.StorageAccessor
import java.io.File
import java.util.Locale

sealed interface CoverExtractionResult {
    data class Extracted(
        val bitmap: Bitmap,
        val sourceFormat: String,
        val strategyDescription: String,
        val originalWidth: Int,
        val originalHeight: Int,
        val sampleSize: Int,
        val extractedAuthor: String? = null,
        val elapsedMs: Long
    ) : CoverExtractionResult

    data class NoCoverFound(
        val reason: String,
        val extractedAuthor: String? = null,
        val elapsedMs: Long
    ) : CoverExtractionResult
}

class CoverExtractor(
    private val epubExtractor: EpubCoverExtractor = EpubCoverExtractor(),
    private val pdfExtractor: PdfCoverExtractor = PdfCoverExtractor(),
    private val cbzExtractor: CbzCoverExtractor = CbzCoverExtractor()
) {

    fun extractCover(
        storageAccessor: StorageAccessor,
        book: ActiveBook,
        reqWidth: Int,
        reqHeight: Int,
        scaleMode: ScaleMode = ScaleMode.FIT_CENTER
    ): CoverExtractionResult {
        val ext = book.extension.lowercase(Locale.ROOT).ifEmpty {
            File(book.nativeAbsolutePath).extension.lowercase(Locale.ROOT)
        }

        return when (ext) {
            "epub" -> epubExtractor.extractCover(storageAccessor, book.nativeAbsolutePath, reqWidth, reqHeight)
            "pdf" -> pdfExtractor.extractCover(storageAccessor, book.nativeAbsolutePath, reqWidth, reqHeight, scaleMode)
            "cbz", "zip" -> cbzExtractor.extractCover(storageAccessor, book.nativeAbsolutePath, reqWidth, reqHeight)
            "mobi", "azw3" -> {
                CoverExtractionResult.NoCoverFound(
                    reason = "MOBI / AZW3 format extraction is deferred to v1.1. Using configured fallback.",
                    elapsedMs = 0L
                )
            }
            else -> {
                CoverExtractionResult.NoCoverFound(
                    reason = "Unsupported document format: ${if (ext.isEmpty()) "None" else ".$ext"}",
                    elapsedMs = 0L
                )
            }
        }
    }
}
