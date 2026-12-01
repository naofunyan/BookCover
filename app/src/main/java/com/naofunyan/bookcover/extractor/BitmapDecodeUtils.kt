package com.naofunyan.bookcover.extractor

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import java.io.InputStream

data class DecodedCoverBitmap(
    val bitmap: Bitmap,
    val originalWidth: Int,
    val originalHeight: Int
)

data class ImageDimensions(
    val width: Int,
    val height: Int
)

object BitmapDecodeUtils {

    internal const val GUARDED_MIN_COVER_WIDTH = 300
    internal const val GUARDED_MIN_ASPECT_RATIO = 1.2f
    internal const val GUARDED_MAX_ASPECT_RATIO = 2.0f
    internal const val MAX_SOURCE_IMAGE_DIMENSION = 20_000
    internal const val MAX_SOURCE_IMAGE_PIXELS = 200_000_000L

    internal fun isSafeSourceDimensions(width: Int, height: Int): Boolean {
        if (width <= 0 || height <= 0) return false
        if (width > MAX_SOURCE_IMAGE_DIMENSION || height > MAX_SOURCE_IMAGE_DIMENSION) return false
        return width.toLong() * height.toLong() <= MAX_SOURCE_IMAGE_PIXELS
    }

    internal fun meetsGuardedCoverHeuristic(width: Int, height: Int): Boolean {
        if (width < GUARDED_MIN_COVER_WIDTH || height <= 0) return false
        val ratio = height.toFloat() / width.toFloat()
        return ratio in GUARDED_MIN_ASPECT_RATIO..GUARDED_MAX_ASPECT_RATIO
    }

    internal fun recycleSafely(bitmap: Bitmap?) {
        if (bitmap == null) return
        try {
            if (!bitmap.isRecycled) {
                bitmap.recycle()
            }
        } catch (_: Exception) {}
    }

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
        val maxTargetDim = maxOf(targetW.toLong(), targetH.toLong()) * 2L
        while ((srcWidth.toLong() / inSampleSize) > maxTargetDim ||
            (srcHeight.toLong() / inSampleSize) > maxTargetDim
        ) {
            inSampleSize *= 2
        }

        // Total-pixel ceiling protects 2GB/3GB Boox RAM from square ultra-high-res images
        // (e.g. 6000x6000 = 144 MB ARGB_8888, doubling to 288 MB during EXIF rotation).
        val maxPixels = (targetW.toLong() * targetH.toLong() * 3L).coerceIn(4_000_000L, 16_000_000L)
        while ((srcWidth.toLong() / inSampleSize) * (srcHeight.toLong() / inSampleSize) > maxPixels) {
            inSampleSize *= 2
        }

        return inSampleSize
    }

    /**
     * Pass 1 helper: decodes bounds only without allocating pixel memory.
     */
    fun decodeBounds(openStream: () -> InputStream?): ImageDimensions? {
        return try {
            val stream = openStream() ?: return null
            val options = BitmapFactory.Options().apply {
                inJustDecodeBounds = true
            }
            stream.use {
                BitmapFactory.decodeStream(it, null, options)
            }
            if (isSafeSourceDimensions(options.outWidth, options.outHeight)) {
                ImageDimensions(options.outWidth, options.outHeight)
            } else {
                null
            }
        } catch (_: Throwable) {
            null
        }
    }

    private fun readExifOrientation(openStream: () -> InputStream?): Int {
        return try {
            openStream()?.use { stream ->
                ExifInterface(stream).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL
                )
            } ?: ExifInterface.ORIENTATION_NORMAL
        } catch (_: Throwable) {
            ExifInterface.ORIENTATION_NORMAL
        }
    }

    private fun isSwappedDimensionsOrientation(orientation: Int): Boolean {
        return orientation == ExifInterface.ORIENTATION_ROTATE_90 ||
            orientation == ExifInterface.ORIENTATION_ROTATE_270 ||
            orientation == ExifInterface.ORIENTATION_TRANSPOSE ||
            orientation == ExifInterface.ORIENTATION_TRANSVERSE
    }

    private fun applyExifOrientation(bitmap: Bitmap, orientation: Int): Bitmap {
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.postRotate(90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.postRotate(270f)
                matrix.postScale(-1f, 1f)
            }
            else -> return bitmap
        }
        return try {
            val transformed = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
            if (transformed !== bitmap) {
                recycleSafely(bitmap)
            }
            transformed
        } catch (_: Throwable) {
            bitmap
        }
    }

    private fun decodeOrientedPass(
        openStream: () -> InputStream?,
        sampleSize: Int,
        preferredConfig: Bitmap.Config,
        orientation: Int,
        orientedWidth: Int,
        orientedHeight: Int
    ): DecodedCoverBitmap? {
        val stream = openStream() ?: return null
        val options = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = preferredConfig
        }
        val rawBitmap = stream.use {
            BitmapFactory.decodeStream(it, null, options)
        } ?: return null
        val bitmap = applyExifOrientation(rawBitmap, orientation)
        return DecodedCoverBitmap(
            bitmap = bitmap,
            originalWidth = orientedWidth,
            originalHeight = orientedHeight
        )
    }

    /**
     * Two-pass safe bitmap decoder using an InputStream supplier.
     * Applies EXIF orientation when present (e.g., portrait photos chosen as custom wallpapers).
     */
    fun decodeSampledBitmap(
        openStream: () -> InputStream?,
        reqWidth: Int,
        reqHeight: Int,
        knownBounds: ImageDimensions? = null
    ): DecodedCoverBitmap? {
        val dims = knownBounds ?: decodeBounds(openStream) ?: return null
        if (!isSafeSourceDimensions(dims.width, dims.height)) return null
        val orientation = readExifOrientation(openStream)
        val swapped = isSwappedDimensionsOrientation(orientation)
        val orientedWidth = if (swapped) dims.height else dims.width
        val orientedHeight = if (swapped) dims.width else dims.height
        val isLandscapeSource = orientedWidth > orientedHeight
        val effReqW = if (isLandscapeSource) maxOf(reqWidth, reqHeight) else minOf(reqWidth, reqHeight)
        val effReqH = if (isLandscapeSource) minOf(reqWidth, reqHeight) else maxOf(reqWidth, reqHeight)
        val sampleSize = calculateInSampleSize(orientedWidth, orientedHeight, effReqW, effReqH)

        return try {
            decodeOrientedPass(openStream, sampleSize, Bitmap.Config.ARGB_8888, orientation, orientedWidth, orientedHeight)
        } catch (_: OutOfMemoryError) {
            // Extreme fallback: try with 2x larger sampleSize
            try {
                decodeOrientedPass(openStream, sampleSize * 2, Bitmap.Config.RGB_565, orientation, orientedWidth, orientedHeight)
            } catch (_: Throwable) {
                null
            }
        } catch (_: Throwable) {
            null
        }
    }
}
