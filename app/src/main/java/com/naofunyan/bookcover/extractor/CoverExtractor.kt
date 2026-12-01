package com.naofunyan.bookcover.extractor

import android.graphics.Bitmap
import com.naofunyan.bookcover.data.ActiveBook
import com.naofunyan.bookcover.preferences.ScaleMode
import com.naofunyan.bookcover.storage.StorageAccessor
import java.io.File
import java.util.Locale

sealed interface CoverExtractionResult {
    data class Extracted(
        val bitmap: Bitmap,
        val sourceFormat: String,
        val strategyDescription: String,
        val originalWidth: Int,
        val originalHeight: Int,
        val extractedAuthor: String? = null
    ) : CoverExtractionResult

    data class NoCoverFound(
        val reason: String,
        val extractedAuthor: String? = null
    ) : CoverExtractionResult
}

class CoverExtractor(
    private val epubExtractor: EpubCoverExtractor = EpubCoverExtractor(),
    private val pdfExtractor: PdfCoverExtractor = PdfCoverExtractor(),
    private val cbzExtractor: CbzCoverExtractor = CbzCoverExtractor(),
    private val mobiExtractor: MobiCoverExtractor = MobiCoverExtractor()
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

        return try {
            when (ext) {
                "epub" -> epubExtractor.extractCover(storageAccessor, book.nativeAbsolutePath, reqWidth, reqHeight)
                "pdf" -> pdfExtractor.extractCover(storageAccessor, book.nativeAbsolutePath, reqWidth, reqHeight, scaleMode)
                "cbz", "zip" -> cbzExtractor.extractCover(storageAccessor, book.nativeAbsolutePath, reqWidth, reqHeight)
                "mobi", "azw3", "azw" -> mobiExtractor.extractCover(storageAccessor, book.nativeAbsolutePath, reqWidth, reqHeight, ext)
                else -> {
                    CoverExtractionResult.NoCoverFound(
                        reason = "Unsupported document format: ${if (ext.isEmpty()) "None" else ".$ext"}"
                    )
                }
            }
        } catch (_: OutOfMemoryError) {
            CoverExtractionResult.NoCoverFound(
                reason = "Out of memory while extracting cover"
            )
        } catch (t: Throwable) {
            CoverExtractionResult.NoCoverFound(
                reason = "Cover extraction aborted safely: ${t.javaClass.simpleName}"
            )
        }
    }
}
