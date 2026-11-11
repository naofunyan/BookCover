package com.booxcover.app.extractor

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.InputStream

data class DecodedCoverBitmap(
    val bitmap: Bitmap,
    val originalWidth: Int,
    val originalHeight: Int,
    val sampleSize: Int
)

data class ImageDimensions(
    val width: Int,
    val height: Int
)

object BitmapDecodeUtils {

    /**
     * Pure function to calculate a memory-safe power-of-two inSampleSize.
     * Keeps decoded dimensions >= target dimensions while enforcing a ceiling
     * of 2x max(targetW, targetH) to protect 2GB / 3GB Boox hardware from OOM.
     */
    fun calculateInSampleSize(
        srcWidth: Int,
        srcHeight: Int,
        reqWidth: Int,
        reqHeight: Int
    ): Int {
        var inSampleSize = 1
        val targetW = reqWidth.coerceAtLeast(1)
        val targetH = reqHeight.coerceAtLeast(1)

        if (srcHeight > targetH || srcWidth > targetW) {
            val halfHeight = srcHeight / 2
            val halfWidth = srcWidth / 2

            while ((halfHeight / inSampleSize) >= targetH && (halfWidth / inSampleSize) >= targetW) {
                inSampleSize *= 2
            }
        }

        // Ceiling protection for 4000px+ images: ensure neither dimension exceeds 2x max panel target
        val maxTargetDim = maxOf(targetW, targetH) * 2
        while ((srcWidth / inSampleSize) > maxTargetDim || (srcHeight / inSampleSize) > maxTargetDim) {
            inSampleSize *= 2
        }

        return inSampleSize
    }

    /**
     * Pass 1 helper: decodes bounds only without allocating pixel memory.
     */
    fun decodeBounds(openStream: () -> InputStream?): ImageDimensions? {
        val stream = openStream() ?: return null
        return try {
            val options = BitmapFactory.Options().apply {
                inJustDecodeBounds = true
            }
            stream.use {
                BitmapFactory.decodeStream(it, null, options)
            }
            if (options.outWidth > 0 && options.outHeight > 0) {
                ImageDimensions(options.outWidth, options.outHeight)
            } else {
                null
            }
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Two-pass safe bitmap decoder using an InputStream supplier.
     */
    fun decodeSampledBitmap(
        openStream: () -> InputStream?,
        reqWidth: Int,
        reqHeight: Int
    ): DecodedCoverBitmap? {
        val dims = decodeBounds(openStream) ?: return null
        val sampleSize = calculateInSampleSize(dims.width, dims.height, reqWidth, reqHeight)

        val stream = openStream() ?: return null
        return try {
            val options = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val bitmap = stream.use {
                BitmapFactory.decodeStream(it, null, options)
            } ?: return null

            DecodedCoverBitmap(
                bitmap = bitmap,
                originalWidth = dims.width,
                originalHeight = dims.height,
                sampleSize = sampleSize
            )
        } catch (_: OutOfMemoryError) {
            // Extreme fallback: try with 2x larger sampleSize
            try {
                val fallbackStream = openStream() ?: return null
                val fallbackOptions = BitmapFactory.Options().apply {
                    inSampleSize = sampleSize * 2
                    inPreferredConfig = Bitmap.Config.RGB_565
                }
                val bitmap = fallbackStream.use {
                    BitmapFactory.decodeStream(it, null, fallbackOptions)
                } ?: return null

                DecodedCoverBitmap(
                    bitmap = bitmap,
                    originalWidth = dims.width,
                    originalHeight = dims.height,
                    sampleSize = sampleSize * 2
                )
            } catch (_: Throwable) {
                null
            }
        } catch (_: Exception) {
            null
        }
    }
}
