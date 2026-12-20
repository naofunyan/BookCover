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
        val extractedAuthor: String? = null,
        val sidecarCoverPath: String? = null,
        val sidecarFileLastModified: Long = 0L,
        val sidecarFileSize: Long = 0L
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
    private val directImageExtractor: DirectImageCoverExtractor = DirectImageCoverExtractor(),
    private val sidecarResolver: SidecarCoverResolver = SidecarCoverResolver()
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

        val isDirectStorage = try {
            storageAccessor.resolveDirectFile(book.nativeAbsolutePath) != null
        } catch (_: Throwable) {
            false
        }
        val cachedSidecars: SidecarLookupResult?
        val stemOverrideEntry = if (isDirectStorage) {
            cachedSidecars = null
            sidecarResolver.resolveStemOverrideFast(storageAccessor, book.nativeAbsolutePath)
        } else {
            val resolved = sidecarResolver.resolve(storageAccessor, book.nativeAbsolutePath)
            cachedSidecars = resolved
            resolved.stemOverrideImage
        }

        stemOverrideEntry?.let { entry ->
            if (entry.sizeBytes > 0L) {
                val overrideResult = try {
                    directImageExtractor.extractCover(
                        storageAccessor = storageAccessor,
                        imagePath = entry.absolutePath,
                        reqWidth = reqWidth,
                        reqHeight = reqHeight
                    )
                } catch (_: Throwable) {
                    null
                }
                if (overrideResult is CoverExtractionResult.Extracted) {
                    return overrideResult.copy(
                        strategyDescription = "Sidecar override (${entry.name})",
                        sidecarCoverPath = entry.absolutePath,
                        sidecarFileLastModified = entry.lastModifiedMillis,
                        sidecarFileSize = entry.sizeBytes
                    )
                }
            }
        }

        val ext = book.extension.lowercase(Locale.ROOT).ifEmpty {
            File(book.nativeAbsolutePath).extension.lowercase(Locale.ROOT)
        }

        val embeddedResult = extractFromPath(
            storageAccessor = storageAccessor,
            path = book.nativeAbsolutePath,
            declaredExtension = ext,
            reqWidth = reqWidth,
            reqHeight = reqHeight,
            scaleMode = scaleMode
        )
        if (embeddedResult !is CoverExtractionResult.NoCoverFound) {
            return embeddedResult
        }

        val sidecars = cachedSidecars ?: sidecarResolver.resolve(storageAccessor, book.nativeAbsolutePath)

        val opfAuthor = if (embeddedResult.extractedAuthor.isNullOrBlank() && sidecars.metadataOpfEntry != null) {
            sidecarResolver.extractAuthorFromOpf(storageAccessor, sidecars.metadataOpfEntry)
        } else {
            null
        }
        val resolvedAuthor = embeddedResult.extractedAuthor?.ifBlank { null } ?: opfAuthor

        sidecars.folderFallbackImage?.let { entry ->
            if (entry.sizeBytes > 0L) {
                val fallbackResult = try {
                    directImageExtractor.extractCover(
                        storageAccessor = storageAccessor,
                        imagePath = entry.absolutePath,
                        reqWidth = reqWidth,
                        reqHeight = reqHeight
                    )
                } catch (_: Throwable) {
                    null
                }
                if (fallbackResult is CoverExtractionResult.Extracted) {
                    return fallbackResult.copy(
                        strategyDescription = "Folder sidecar (${entry.name})",
                        extractedAuthor = resolvedAuthor ?: fallbackResult.extractedAuthor,
                        sidecarCoverPath = entry.absolutePath,
                        sidecarFileLastModified = entry.lastModifiedMillis,
                        sidecarFileSize = entry.sizeBytes
                    )
                }
            }
        }

        return if (opfAuthor != null) {
            embeddedResult.copy(extractedAuthor = opfAuthor)
        } else {
            embeddedResult
        }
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
