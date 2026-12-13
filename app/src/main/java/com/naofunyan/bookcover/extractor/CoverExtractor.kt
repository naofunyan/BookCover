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

    data class AccessDenied(
        val missingPath: String,
        val reason: String
    ) : CoverExtractionResult
}

class CoverExtractor(
    private val epubExtractor: EpubCoverExtractor = EpubCoverExtractor(),
    private val pdfExtractor: PdfCoverExtractor = PdfCoverExtractor(),
    private val cbzExtractor: CbzCoverExtractor = CbzCoverExtractor(),
    private val mobiExtractor: MobiCoverExtractor = MobiCoverExtractor(),
    private val directImageExtractor: DirectImageCoverExtractor = DirectImageCoverExtractor()
) {

    companion object {
        private val IMAGE_EXTENSIONS = setOf("jpg", "jpeg", "png", "webp")
    }

    fun extractCover(
        storageAccessor: StorageAccessor,
        book: ActiveBook,
        reqWidth: Int,
        reqHeight: Int,
        scaleMode: ScaleMode = ScaleMode.FIT_CENTER
    ): CoverExtractionResult {
        val explicitCoverPath = book.coverImagePath?.takeIf { it.isNotBlank() }
        if (explicitCoverPath != null) {
            if (!storageAccessor.isPathCoveredByGrant(explicitCoverPath)) {
                return CoverExtractionResult.AccessDenied(
                    missingPath = explicitCoverPath,
                    reason = "Outside granted storage folders"
                )
            }
            val coverResult = extractFromPath(
                storageAccessor = storageAccessor,
                path = explicitCoverPath,
                declaredExtension = File(explicitCoverPath).extension.lowercase(Locale.ROOT),
                reqWidth = reqWidth,
                reqHeight = reqHeight,
                scaleMode = scaleMode
            )
            if (coverResult is CoverExtractionResult.Extracted ||
                book.nativeAbsolutePath.isBlank() ||
                book.nativeAbsolutePath == explicitCoverPath
            ) {
                return coverResult
            }
        }

        if (!storageAccessor.isPathCoveredByGrant(book.nativeAbsolutePath)) {
            return CoverExtractionResult.AccessDenied(
                missingPath = book.nativeAbsolutePath,
                reason = "Outside granted storage folders"
            )
        }

        val ext = book.extension.lowercase(Locale.ROOT).ifEmpty {
            File(book.nativeAbsolutePath).extension.lowercase(Locale.ROOT)
        }

        return extractFromPath(
            storageAccessor = storageAccessor,
            path = book.nativeAbsolutePath,
            declaredExtension = ext,
            reqWidth = reqWidth,
            reqHeight = reqHeight,
            scaleMode = scaleMode
        )
    }

    private fun extractFromPath(
        storageAccessor: StorageAccessor,
        path: String,
        declaredExtension: String,
        reqWidth: Int,
        reqHeight: Int,
        scaleMode: ScaleMode
    ): CoverExtractionResult {
        val ext = declaredExtension.lowercase(Locale.ROOT).ifEmpty {
            File(path).extension.lowercase(Locale.ROOT)
        }

        return try {
            when (ext) {
                in IMAGE_EXTENSIONS -> directImageExtractor.extractCover(storageAccessor, path, reqWidth, reqHeight)
                "epub" -> epubExtractor.extractCover(storageAccessor, path, reqWidth, reqHeight)
                "pdf" -> pdfExtractor.extractCover(storageAccessor, path, reqWidth, reqHeight, scaleMode)
                "cbz", "zip" -> cbzExtractor.extractCover(storageAccessor, path, reqWidth, reqHeight)
                "mobi", "azw3", "azw" -> mobiExtractor.extractCover(storageAccessor, path, reqWidth, reqHeight, ext)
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
