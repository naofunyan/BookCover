package com.booxcover.app.pipeline

import android.content.Context
import android.graphics.Bitmap
import androidx.core.graphics.scale
import com.booxcover.app.data.ActiveBook
import com.booxcover.app.extractor.BitmapDecodeUtils
import com.booxcover.app.extractor.CoverExtractionResult
import com.booxcover.app.extractor.CoverExtractor
import com.booxcover.app.hardware.DeviceProfile
import com.booxcover.app.preferences.FallbackMode
import com.booxcover.app.preferences.MarginColor
import com.booxcover.app.preferences.RenderConfig
import com.booxcover.app.preferences.ScaleMode
import com.booxcover.app.preferences.SyncPreferences
import com.booxcover.app.renderer.EinkCanvasRenderer
import com.booxcover.app.storage.StorageAccessor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.FileInputStream
import java.security.MessageDigest

data class RenderedScreensaverResult(
    val fullBitmap: Bitmap,
    val previewBitmap: Bitmap,
    val sourceFormat: String,
    val strategyDescription: String,
    val originalWidth: Int,
    val originalHeight: Int,
    val sampleSize: Int,
    val extractedAuthor: String?,
    val isFallback: Boolean,
    val cacheKey: String,
    val elapsedMs: Long
)

class ScreensaverPipeline(
    private val context: Context,
    private val coverExtractor: CoverExtractor = CoverExtractor(),
    private val syncPreferences: SyncPreferences = SyncPreferences(context)
) {

    companion object {
        const val PREVIEW_LONG_EDGE_PX = 700

        /**
         * Pure function to compute a stable SHA-256 cache key.
         */
        fun computeCacheKey(
            uuid: String,
            filePath: String,
            fileLastModified: Long,
            fileSize: Long,
            scaleMode: ScaleMode,
            marginColor: MarginColor,
            fallbackMode: FallbackMode,
            customWallpaperModified: Long,
            panelWidth: Int,
            panelHeight: Int,
            forceFallback: Boolean,
            cropOffsetX: Float = 0.5f,
            cropOffsetY: Float = 0.5f
        ): String {
            val raw = buildString {
                append(uuid).append('|')
                append(filePath).append('|')
                append(fileLastModified).append('|')
                append(fileSize).append('|')
                append(scaleMode.name).append('|')
                append(marginColor.name).append('|')
                append(fallbackMode.name).append('|')
                append(customWallpaperModified).append('|')
                append(panelWidth).append('x').append(panelHeight).append('|')
                append(forceFallback).append('|')
                append(cropOffsetX).append(',').append(cropOffsetY)
            }
            val md = MessageDigest.getInstance("SHA-256")
            val bytes = md.digest(raw.toByteArray(Charsets.UTF_8))
            return bytes.joinToString("") { "%02x".format(it) }
        }

        fun createPreviewBitmap(fullBitmap: Bitmap, longEdge: Int = PREVIEW_LONG_EDGE_PX): Bitmap {
            val width = fullBitmap.width
            val height = fullBitmap.height
            if (width <= 0 || height <= 0) return fullBitmap

            val maxDim = maxOf(width, height)
            if (maxDim <= longEdge) return fullBitmap

            val scale = longEdge.toFloat() / maxDim.toFloat()
            val dstW = (width * scale).toInt().coerceAtLeast(1)
            val dstH = (height * scale).toInt().coerceAtLeast(1)

            return fullBitmap.scale(dstW, dstH, true)
        }
    }

    suspend fun render(
        storageAccessor: StorageAccessor,
        book: ActiveBook,
        config: RenderConfig,
        profile: DeviceProfile,
        forceFallback: Boolean = false,
        cropOffsetX: Float? = null,
        cropOffsetY: Float? = null
    ): RenderedScreensaverResult = withContext(Dispatchers.IO) {
        val overallStartTime = System.currentTimeMillis()

        val isCustomWallpaperFallback = (forceFallback || config.fallbackMode == FallbackMode.CUSTOM_WALLPAPER)
        val (savedX, savedY) = if (isCustomWallpaperFallback) {
            syncPreferences.getWallpaperCropOffset()
        } else {
            syncPreferences.getCropOffset(book.uuid)
        }

        val effectiveCropX = (cropOffsetX ?: savedX).coerceIn(0f, 1f)
        val effectiveCropY = (cropOffsetY ?: savedY).coerceIn(0f, 1f)

        val bookFile = storageAccessor.resolveDirectFile(book.nativeAbsolutePath)
        val fileMtime = bookFile?.lastModified() ?: book.lastAccessMillis
        val fileLength = bookFile?.length() ?: 0L
        val wallpaperMtime = syncPreferences.getCustomWallpaperLastModified()

        val cacheKey = computeCacheKey(
            uuid = book.uuid,
            filePath = book.nativeAbsolutePath,
            fileLastModified = fileMtime,
            fileSize = fileLength,
            scaleMode = config.scaleMode,
            marginColor = config.marginColor,
            fallbackMode = config.fallbackMode,
            customWallpaperModified = wallpaperMtime,
            panelWidth = profile.panelWidth,
            panelHeight = profile.panelHeight,
            forceFallback = forceFallback,
            cropOffsetX = effectiveCropX,
            cropOffsetY = effectiveCropY
        )

        // If not forcing fallback, attempt cover extraction
        val extractionResult = if (!forceFallback) {
            coverExtractor.extractCover(
                storageAccessor = storageAccessor,
                book = book,
                reqWidth = profile.panelWidth,
                reqHeight = profile.panelHeight
            )
        } else {
            CoverExtractionResult.NoCoverFound(
                reason = "User requested preview of fallback mode",
                elapsedMs = 0L
            )
        }

        when (extractionResult) {
            is CoverExtractionResult.Extracted -> {
                val fullBitmap = EinkCanvasRenderer.renderCover(
                    sourceBitmap = extractionResult.bitmap,
                    panelWidth = profile.panelWidth,
                    panelHeight = profile.panelHeight,
                    scaleMode = config.scaleMode,
                    marginColor = config.marginColor,
                    cropOffsetX = effectiveCropX,
                    cropOffsetY = effectiveCropY
                )

                // The extracted bitmap can be recycled after rendering canvas
                if (fullBitmap !== extractionResult.bitmap) {
                    try {
                        extractionResult.bitmap.recycle()
                    } catch (_: Exception) {}
                }

                val preview = createPreviewBitmap(fullBitmap)

                RenderedScreensaverResult(
                    fullBitmap = fullBitmap,
                    previewBitmap = preview,
                    sourceFormat = extractionResult.sourceFormat,
                    strategyDescription = extractionResult.strategyDescription,
                    originalWidth = extractionResult.originalWidth,
                    originalHeight = extractionResult.originalHeight,
                    sampleSize = extractionResult.sampleSize,
                    extractedAuthor = extractionResult.extractedAuthor ?: book.authors,
                    isFallback = false,
                    cacheKey = cacheKey,
                    elapsedMs = System.currentTimeMillis() - overallStartTime
                )
            }
            is CoverExtractionResult.NoCoverFound -> {
                val resolvedAuthor = extractionResult.extractedAuthor?.ifBlank { null }
                    ?: book.authors.ifBlank { "" }

                // Check if Custom Wallpaper is configured and available
                if (config.fallbackMode == FallbackMode.CUSTOM_WALLPAPER && config.hasCustomWallpaper) {
                    val wallpaperFile = syncPreferences.getWallpaperFile()
                    if (wallpaperFile.exists() && wallpaperFile.length() > 0) {
                        val decodedWallpaper = BitmapDecodeUtils.decodeSampledBitmap(
                            openStream = { FileInputStream(wallpaperFile) },
                            reqWidth = profile.panelWidth,
                            reqHeight = profile.panelHeight
                        )
                        if (decodedWallpaper != null) {
                            val (wpCropX, wpCropY) = syncPreferences.getWallpaperCropOffset()
                            val wallpaperCropX = cropOffsetX ?: wpCropX
                            val wallpaperCropY = cropOffsetY ?: wpCropY

                            val fullBitmap = EinkCanvasRenderer.renderCover(
                                sourceBitmap = decodedWallpaper.bitmap,
                                panelWidth = profile.panelWidth,
                                panelHeight = profile.panelHeight,
                                scaleMode = config.scaleMode,
                                marginColor = config.marginColor,
                                cropOffsetX = wallpaperCropX,
                                cropOffsetY = wallpaperCropY
                            )
                            if (fullBitmap !== decodedWallpaper.bitmap) {
                                try {
                                    decodedWallpaper.bitmap.recycle()
                                } catch (_: Exception) {}
                            }
                            val preview = createPreviewBitmap(fullBitmap)

                            return@withContext RenderedScreensaverResult(
                                fullBitmap = fullBitmap,
                                previewBitmap = preview,
                                sourceFormat = "CUSTOM_WALLPAPER",
                                strategyDescription = "User Wallpaper Fallback (${wallpaperFile.name})",
                                originalWidth = decodedWallpaper.originalWidth,
                                originalHeight = decodedWallpaper.originalHeight,
                                sampleSize = decodedWallpaper.sampleSize,
                                extractedAuthor = resolvedAuthor,
                                isFallback = true,
                                cacheKey = cacheKey,
                                elapsedMs = System.currentTimeMillis() - overallStartTime
                            )
                        }
                    }
                }

                // Default Fallback: Procedurally rendered Typographic Cover
                val fullBitmap = EinkCanvasRenderer.renderTypographicCover(
                    title = book.title,
                    author = resolvedAuthor,
                    formatBadge = book.extension.ifEmpty { "STANDBY" },
                    panelWidth = profile.panelWidth,
                    panelHeight = profile.panelHeight,
                    marginColor = config.marginColor
                )
                val preview = createPreviewBitmap(fullBitmap)

                RenderedScreensaverResult(
                    fullBitmap = fullBitmap,
                    previewBitmap = preview,
                    sourceFormat = "TYPOGRAPHIC_COVER",
                    strategyDescription = "Typographic Fallback (${extractionResult.reason})",
                    originalWidth = profile.panelWidth,
                    originalHeight = profile.panelHeight,
                    sampleSize = 1,
                    extractedAuthor = resolvedAuthor,
                    isFallback = true,
                    cacheKey = cacheKey,
                    elapsedMs = System.currentTimeMillis() - overallStartTime
                )
            }
        }
    }
}
