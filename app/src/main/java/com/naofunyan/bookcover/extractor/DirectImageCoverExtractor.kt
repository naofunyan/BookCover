package com.naofunyan.bookcover.extractor

import com.naofunyan.bookcover.storage.StorageAccessor
import java.io.File
import java.util.Locale

class DirectImageCoverExtractor {

    fun extractCover(
        storageAccessor: StorageAccessor,
        imagePath: String,
        reqWidth: Int,
        reqHeight: Int
    ): CoverExtractionResult {
        if (imagePath.isBlank()) {
            return CoverExtractionResult.NoCoverFound("Image path is blank")
        }
        val ext = File(imagePath).extension.lowercase(Locale.US).ifBlank { "IMG" }
        val decoded = BitmapDecodeUtils.decodeSampledBitmap(
            openStream = { storageAccessor.openInputStream(imagePath) },
            reqWidth = reqWidth,
            reqHeight = reqHeight
        ) ?: return CoverExtractionResult.NoCoverFound("Could not decode image cover ($imagePath)")

        return CoverExtractionResult.Extracted(
            bitmap = decoded.bitmap,
            sourceFormat = ext.uppercase(Locale.US),
            strategyDescription = "Direct image cover (.$ext)",
            originalWidth = decoded.originalWidth,
            originalHeight = decoded.originalHeight
        )
    }
}
