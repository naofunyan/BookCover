package com.booxcover.app.pipeline

import android.content.Context
import android.graphics.Bitmap
import androidx.core.graphics.scale
import com.booxcover.app.data.ActiveBook
import com.booxcover.app.data.BookQueryResult
import com.booxcover.app.data.NeoReaderRepository
import com.booxcover.app.data.ReadingProgress
import com.booxcover.app.extractor.BitmapDecodeUtils
import com.booxcover.app.extractor.CoverExtractionResult
import com.booxcover.app.extractor.CoverExtractor
import com.booxcover.app.hardware.DeviceProfile
import com.booxcover.app.hardware.DeviceProfileResolver
import com.booxcover.app.localization.AppLocalization
import com.booxcover.app.R
import com.booxcover.app.preferences.FallbackMode
import com.booxcover.app.preferences.MarginColor
import com.booxcover.app.preferences.ProgressOverlayStyle
import com.booxcover.app.preferences.RenderConfig
import com.booxcover.app.preferences.ScaleMode
import com.booxcover.app.preferences.SyncPreferences
import com.booxcover.app.renderer.EinkCanvasRenderer
import com.booxcover.app.telemetry.BatterySessionMonitor
import com.booxcover.app.storage.StorageAccessor
import com.booxcover.app.storage.StorageAccessorFactory
import com.booxcover.app.writer.OnyxScreensaverNotifier
import com.booxcover.app.writer.ScreensaverWriteResult
import com.booxcover.app.writer.ScreensaverWriter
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
    val elapsedMs: Long,
    val sourcePreviewBitmap: Bitmap? = null,
    val sourceFileLastModified: Long = 0L,
    val sourceFileSize: Long = 0L,
    val cropOffsetX: Float = 0.5f,
    val cropOffsetY: Float = 0.5f
)

data class RenderedCoverMetadata(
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

sealed class ScreensaverSyncOutcome {
    data class Success(
        val book: ActiveBook,
        val renderedMetadata: RenderedCoverMetadata,
        val writeResult: ScreensaverWriteResult.Success,
        val isSkipped: Boolean = false
    ) : ScreensaverSyncOutcome()

    data class Error(
        val reason: String,
        val exceptionType: String? = null,
        val isNotOwnerError: Boolean = false
    ) : ScreensaverSyncOutcome()
}

sealed class HeadlessSyncResult {
    data class Synced(
        val book: ActiveBook,
        val elapsedMs: Long,
        val isSkipped: Boolean,
        val filePath: String,
        val progressSignature: String? = null
    ) : HeadlessSyncResult()

    data class UnchangedUuid(val book: ActiveBook) : HeadlessSyncResult()
    data class NoActiveBook(val note: String) : HeadlessSyncResult()
    data class PermissionMissing(val summary: String) : HeadlessSyncResult()
    data object AppDisabled : HeadlessSyncResult()
    data class Failure(
        val reason: String,
        val isNotOwnerError: Boolean = false,
        val book: ActiveBook? = null
    ) : HeadlessSyncResult()
}

sealed class InitialCoverResult {
    data class AlreadyExists(
        val filePath: String,
        val fileSizeBytes: Long
    ) : InitialCoverResult()

    data class GeneratedFromBook(
        val bookTitle: String,
        val filePath: String,
        val fileSizeBytes: Long
    ) : InitialCoverResult()

    data class GeneratedStarter(
        val filePath: String,
        val fileSizeBytes: Long
    ) : InitialCoverResult()

    data class Error(
        val reason: String,
        val isNotOwnerError: Boolean = false
    ) : InitialCoverResult()
}

class ScreensaverPipeline(
    private val context: Context,
    private val coverExtractor: CoverExtractor = CoverExtractor(),
    private val syncPreferences: SyncPreferences = SyncPreferences(context),
    private val screensaverWriter: ScreensaverWriter = ScreensaverWriter(context)
) {

    private val previewCoverCache: PreviewCoverCache by lazy {
        PreviewCoverCache(context.cacheDir)
    }

    fun clearPreviewCache() {
        previewCoverCache.clear()
    }

    companion object {
        const val PREVIEW_LONG_EDGE_PX = 700

        /**
         * Pure signature string capturing the active progress overlay configuration and value.
         * Returns empty string when the overlay is disabled or the book has no saved progress.
         */
        fun computeProgressSignature(
            progress: ReadingProgress?,
            config: RenderConfig
        ): String {
            if (!config.showProgressOverlay || progress == null) return ""
            val pos = config.effectiveProgressPosition()
            return if (config.progressOverlayStyle == ProgressOverlayStyle.EDGE_BAR) {
                "${config.progressOverlayStyle.name}:${pos.name}:${progress.percentage}"
            } else {
                "${config.progressOverlayStyle.name}:${pos.name}:${config.progressFormat.name}:${progress.formatted(config.progressFormat)}:${progress.percentage}"
            }
        }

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
            cropOffsetY: Float = 0.5f,
            fallbackScaleMode: ScaleMode = scaleMode,
            fallbackMarginColor: MarginColor = marginColor,
            progressSignature: String = "",
            customWallpaperRevision: Long = 0L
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
                append(cropOffsetX).append(',').append(cropOffsetY).append('|')
                append(fallbackScaleMode.name).append('|')
                append(fallbackMarginColor.name)
                if (progressSignature.isNotEmpty()) {
                    append('|').append(progressSignature)
                }
                if (customWallpaperRevision > 0L) {
                    append("|wprev=").append(customWallpaperRevision)
                }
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

    /**
     * Fast preview entry point: serves the cached extracted artwork from internal cacheDir
     * when the same book is still open (avoiding slow SAF EPUB re-extraction across launches),
     * falling back to full extraction on a new book or cache miss and saving to disk.
     */
    suspend fun renderForPreview(
        storageAccessor: StorageAccessor,
        book: ActiveBook,
        config: RenderConfig,
        profile: DeviceProfile,
        forceFallback: Boolean = false,
        cropOffsetX: Float? = null,
        cropOffsetY: Float? = null
    ): RenderedScreensaverResult = withContext(Dispatchers.IO) {
        val startTime = System.currentTimeMillis()
        if (!forceFallback) {
            val directFile = storageAccessor.resolveDirectFile(book.nativeAbsolutePath)
            val directMtime = directFile?.lastModified()
            val directSize = directFile?.length()
            val cached = previewCoverCache.loadIfValid(
                uuid = book.uuid,
                filePath = book.nativeAbsolutePath,
                directFileMtime = directMtime,
                directFileSize = directSize
            )
            if (cached != null) {
                val (savedX, savedY) = syncPreferences.getCropOffset(book.uuid)
                val effectiveCropX = (cropOffsetX ?: savedX).coerceIn(0f, 1f)
                val effectiveCropY = (cropOffsetY ?: savedY).coerceIn(0f, 1f)
                val fileMtime = directMtime ?: cached.metadata.fileLastModified
                val fileLength = if (directSize != null && directSize > 0L) directSize else cached.metadata.fileSize
                val wallpaperMtime = syncPreferences.getCustomWallpaperLastModified()
                val progressSignature = computeProgressSignature(book.readingProgress, config)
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
                    forceFallback = false,
                    cropOffsetX = effectiveCropX,
                    cropOffsetY = effectiveCropY,
                    fallbackScaleMode = config.fallbackScaleMode,
                    fallbackMarginColor = config.fallbackMarginColor,
                    progressSignature = progressSignature,
                    customWallpaperRevision = config.customWallpaperRevision
                )
                return@withContext RenderedScreensaverResult(
                    fullBitmap = cached.sourcePreviewBitmap,
                    previewBitmap = cached.sourcePreviewBitmap,
                    sourceFormat = cached.metadata.sourceFormat,
                    strategyDescription = "${cached.metadata.strategyDescription} (Cached)",
                    originalWidth = cached.metadata.originalWidth,
                    originalHeight = cached.metadata.originalHeight,
                    sampleSize = cached.metadata.sampleSize,
                    extractedAuthor = cached.metadata.extractedAuthor,
                    isFallback = false,
                    cacheKey = cacheKey,
                    elapsedMs = System.currentTimeMillis() - startTime,
                    sourcePreviewBitmap = cached.sourcePreviewBitmap,
                    sourceFileLastModified = fileMtime,
                    sourceFileSize = fileLength,
                    cropOffsetX = effectiveCropX,
                    cropOffsetY = effectiveCropY
                )
            }
        }

        val rendered = render(
            storageAccessor = storageAccessor,
            book = book,
            config = config,
            profile = profile,
            forceFallback = forceFallback,
            cropOffsetX = cropOffsetX,
            cropOffsetY = cropOffsetY,
            includeOverlay = false,
            includePreviews = true,
            previewOnly = true
        )

        if (!forceFallback) {
            if (!rendered.isFallback && rendered.sourcePreviewBitmap != null) {
                previewCoverCache.save(
                    metadata = CachedPreviewMetadata(
                        uuid = book.uuid,
                        filePath = book.nativeAbsolutePath,
                        sourceFormat = rendered.sourceFormat,
                        strategyDescription = rendered.strategyDescription,
                        originalWidth = rendered.originalWidth,
                        originalHeight = rendered.originalHeight,
                        sampleSize = rendered.sampleSize,
                        extractedAuthor = rendered.extractedAuthor,
                        fileLastModified = rendered.sourceFileLastModified,
                        fileSize = rendered.sourceFileSize
                    ),
                    sourcePreviewBitmap = rendered.sourcePreviewBitmap
                )
            } else if (rendered.isFallback) {
                previewCoverCache.clear()
            }
        }
        rendered
    }

    suspend fun render(
        storageAccessor: StorageAccessor,
        book: ActiveBook,
        config: RenderConfig,
        profile: DeviceProfile,
        forceFallback: Boolean = false,
        cropOffsetX: Float? = null,
        cropOffsetY: Float? = null,
        includeOverlay: Boolean = true,
        includePreviews: Boolean = true,
        previewOnly: Boolean = false
    ): RenderedScreensaverResult = withContext(Dispatchers.IO) {
        val overallStartTime = System.currentTimeMillis()

        val isCustomWallpaperFallback = forceFallback && config.fallbackMode == FallbackMode.CUSTOM_WALLPAPER
        val (savedX, savedY) = if (isCustomWallpaperFallback) {
            syncPreferences.getWallpaperCropOffset()
        } else {
            syncPreferences.getCropOffset(book.uuid)
        }

        val effectiveCropX = (cropOffsetX ?: savedX).coerceIn(0f, 1f)
        val effectiveCropY = (cropOffsetY ?: savedY).coerceIn(0f, 1f)

        val bookFile = storageAccessor.resolveDirectFile(book.nativeAbsolutePath)
        val fileMtime = bookFile?.lastModified() ?: 0L
        val fileLength = bookFile?.length() ?: 0L
        val wallpaperMtime = syncPreferences.getCustomWallpaperLastModified()
        val progressSignature = computeProgressSignature(book.readingProgress, config)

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
            cropOffsetY = effectiveCropY,
            fallbackScaleMode = config.fallbackScaleMode,
            fallbackMarginColor = config.fallbackMarginColor,
            progressSignature = progressSignature,
            customWallpaperRevision = config.customWallpaperRevision
        )

        // If not forcing fallback, attempt cover extraction
        val extractionResult = if (!forceFallback) {
            coverExtractor.extractCover(
                storageAccessor = storageAccessor,
                book = book,
                reqWidth = profile.panelWidth,
                reqHeight = profile.panelHeight,
                scaleMode = config.scaleMode
            )
        } else {
            CoverExtractionResult.NoCoverFound(
                reason = "User requested preview of fallback mode",
                elapsedMs = 0L
            )
        }

        when (extractionResult) {
            is CoverExtractionResult.Extracted -> {
                var sourcePreview: Bitmap? = null
                var fullBitmap: Bitmap? = null
                var preview: Bitmap? = null
                var handedOff = false
                try {
                    sourcePreview = if (includePreviews || previewOnly) {
                        createPreviewBitmap(extractionResult.bitmap)
                    } else {
                        null
                    }
                    if (previewOnly) {
                        val previewBmp = sourcePreview ?: createPreviewBitmap(extractionResult.bitmap)
                        sourcePreview = previewBmp
                        fullBitmap = previewBmp
                        preview = previewBmp
                    } else {
                        val renderedFull = EinkCanvasRenderer.renderCover(
                            sourceBitmap = extractionResult.bitmap,
                            panelWidth = profile.panelWidth,
                            panelHeight = profile.panelHeight,
                            scaleMode = config.scaleMode,
                            marginColor = config.marginColor,
                            cropOffsetX = effectiveCropX,
                            cropOffsetY = effectiveCropY
                        )
                        fullBitmap = renderedFull
                        maybeApplyProgressOverlay(renderedFull, book, config, includeOverlay)
                        preview = if (includePreviews) createPreviewBitmap(renderedFull) else renderedFull
                    }

                    val result = RenderedScreensaverResult(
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
                        elapsedMs = System.currentTimeMillis() - overallStartTime,
                        sourcePreviewBitmap = sourcePreview,
                        sourceFileLastModified = fileMtime,
                        sourceFileSize = fileLength,
                        cropOffsetX = effectiveCropX,
                        cropOffsetY = effectiveCropY
                    )
                    handedOff = true
                    result
                } catch (t: Throwable) {
                    recycleDistinct(preview, fullBitmap, sourcePreview, extractionResult.bitmap)
                    recycleDistinct(fullBitmap, sourcePreview, extractionResult.bitmap)
                    recycleDistinct(sourcePreview, extractionResult.bitmap)
                    throw t
                } finally {
                    // Recycle the decoded source bitmap unless it is aliased by a returned bitmap.
                    if (!handedOff || (fullBitmap !== extractionResult.bitmap &&
                            preview !== extractionResult.bitmap &&
                            sourcePreview !== extractionResult.bitmap)
                    ) {
                        recycleSafely(extractionResult.bitmap)
                    }
                }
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
                            val wallpaperCropX = (cropOffsetX ?: wpCropX).coerceIn(0f, 1f)
                            val wallpaperCropY = (cropOffsetY ?: wpCropY).coerceIn(0f, 1f)
                            val wallpaperCacheKey = computeCacheKey(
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
                                cropOffsetX = wallpaperCropX,
                                cropOffsetY = wallpaperCropY,
                                fallbackScaleMode = config.fallbackScaleMode,
                                fallbackMarginColor = config.fallbackMarginColor,
                                progressSignature = progressSignature,
                                customWallpaperRevision = config.customWallpaperRevision
                            )

                            var sourcePreview: Bitmap? = null
                            var fullBitmap: Bitmap? = null
                            var preview: Bitmap? = null
                            var handedOff = false
                            try {
                                sourcePreview = if (includePreviews || previewOnly) {
                                    createPreviewBitmap(decodedWallpaper.bitmap)
                                } else {
                                    null
                                }
                                if (previewOnly) {
                                    val previewBmp = sourcePreview ?: createPreviewBitmap(decodedWallpaper.bitmap)
                                    sourcePreview = previewBmp
                                    fullBitmap = previewBmp
                                    preview = previewBmp
                                } else {
                                    val renderedFull = EinkCanvasRenderer.renderCover(
                                        sourceBitmap = decodedWallpaper.bitmap,
                                        panelWidth = profile.panelWidth,
                                        panelHeight = profile.panelHeight,
                                        scaleMode = config.fallbackScaleMode,
                                        marginColor = config.fallbackMarginColor,
                                        cropOffsetX = wallpaperCropX,
                                        cropOffsetY = wallpaperCropY
                                    )
                                    fullBitmap = renderedFull
                                    maybeApplyProgressOverlay(renderedFull, book, config, includeOverlay)
                                    preview = if (includePreviews) createPreviewBitmap(renderedFull) else renderedFull
                                }

                                val result = RenderedScreensaverResult(
                                    fullBitmap = fullBitmap,
                                    previewBitmap = preview,
                                    sourceFormat = "CUSTOM_WALLPAPER",
                                    strategyDescription = "User Wallpaper Fallback (${wallpaperFile.name})",
                                    originalWidth = decodedWallpaper.originalWidth,
                                    originalHeight = decodedWallpaper.originalHeight,
                                    sampleSize = decodedWallpaper.sampleSize,
                                    extractedAuthor = resolvedAuthor,
                                    isFallback = true,
                                    cacheKey = wallpaperCacheKey,
                                    elapsedMs = System.currentTimeMillis() - overallStartTime,
                                    sourcePreviewBitmap = sourcePreview,
                                    sourceFileLastModified = fileMtime,
                                    sourceFileSize = fileLength,
                                    cropOffsetX = wallpaperCropX,
                                    cropOffsetY = wallpaperCropY
                                )
                                handedOff = true
                                return@withContext result
                            } catch (t: Throwable) {
                                recycleDistinct(preview, fullBitmap, sourcePreview, decodedWallpaper.bitmap)
                                recycleDistinct(fullBitmap, sourcePreview, decodedWallpaper.bitmap)
                                recycleDistinct(sourcePreview, decodedWallpaper.bitmap)
                                throw t
                            } finally {
                                if (!handedOff || (fullBitmap !== decodedWallpaper.bitmap &&
                                        preview !== decodedWallpaper.bitmap &&
                                        sourcePreview !== decodedWallpaper.bitmap)
                                ) {
                                    recycleSafely(decodedWallpaper.bitmap)
                                }
                            }
                        }
                    }
                }

                // Default Fallback: Procedurally rendered Typographic Cover
                val localized = AppLocalization.localizedContext(context)
                val (regularTf, boldTf, italicTf) = EinkCanvasRenderer.loadTypographicTypefaces(context)
                val standbyFallback = localized.getString(R.string.renderer_typo_format_fallback)
                var fullBitmap: Bitmap? = null
                var preview: Bitmap? = null
                try {
                    val renderedFull = EinkCanvasRenderer.renderTypographicCover(
                        title = book.title,
                        author = resolvedAuthor,
                        formatBadge = book.extension.ifEmpty { standbyFallback },
                        panelWidth = profile.panelWidth,
                        panelHeight = profile.panelHeight,
                        marginColor = config.fallbackMarginColor,
                        regularTypeface = regularTf,
                        boldTypeface = boldTf,
                        italicTypeface = italicTf,
                        standbyFallbackLabel = standbyFallback,
                        badgeFormatPattern = localized.getString(R.string.renderer_typo_badge),
                        untitledDocumentLabel = localized.getString(R.string.renderer_typo_untitled),
                        footerLabel = localized.getString(R.string.renderer_typo_footer)
                    )
                    fullBitmap = renderedFull
                    maybeApplyProgressOverlay(renderedFull, book, config, includeOverlay, boldTf)
                    val previewBmp = if (includePreviews || previewOnly) {
                        createPreviewBitmap(renderedFull)
                    } else {
                        renderedFull
                    }
                    preview = previewBmp
                    val returnedFull = if (previewOnly) {
                        recycleDistinct(renderedFull, previewBmp)
                        previewBmp
                    } else {
                        renderedFull
                    }

                    RenderedScreensaverResult(
                        fullBitmap = returnedFull,
                        previewBitmap = previewBmp,
                        sourceFormat = "TYPOGRAPHIC_COVER",
                        strategyDescription = "Typographic Fallback (${extractionResult.reason})",
                        originalWidth = profile.panelWidth,
                        originalHeight = profile.panelHeight,
                        sampleSize = 1,
                        extractedAuthor = resolvedAuthor,
                        isFallback = true,
                        cacheKey = cacheKey,
                        elapsedMs = System.currentTimeMillis() - overallStartTime,
                        sourceFileLastModified = fileMtime,
                        sourceFileSize = fileLength,
                        cropOffsetX = effectiveCropX,
                        cropOffsetY = effectiveCropY
                    )
                } catch (t: Throwable) {
                    recycleDistinct(preview, fullBitmap)
                    recycleSafely(fullBitmap)
                    throw t
                }
            }
        }
    }

    private fun recycleSafely(bitmap: Bitmap?) {
        if (bitmap != null && !bitmap.isRecycled) {
            try {
                bitmap.recycle()
            } catch (_: Exception) {}
        }
    }

    private fun recycleDistinct(candidate: Bitmap?, vararg keepRefs: Bitmap?) {
        if (candidate == null) return
        if (keepRefs.any { it === candidate }) return
        recycleSafely(candidate)
    }

    private fun maybeApplyProgressOverlay(
        bitmap: Bitmap,
        book: ActiveBook,
        config: RenderConfig,
        includeOverlay: Boolean,
        boldTypeface: android.graphics.Typeface? = null
    ) {
        if (!includeOverlay || !config.showProgressOverlay) return
        val progress = book.readingProgress ?: return
        val resolvedBold = when {
            boldTypeface != null -> boldTypeface
            config.progressOverlayStyle == ProgressOverlayStyle.EDGE_BAR -> null
            else -> EinkCanvasRenderer.loadTypographicTypefaces(context).second
        }
        EinkCanvasRenderer.renderProgressOverlay(
            bitmap = bitmap,
            progress = progress,
            style = config.progressOverlayStyle,
            format = config.progressFormat,
            position = config.effectiveProgressPosition(),
            boldTypeface = resolvedBold
        )
    }

    /**
     * Executes the complete end-to-end sync workflow:
     * 1. Renders the real screensaver cover (forceFallback = false).
     * 2. Checks if skip is requested and already in sync on disk.
     * 3. Writes output to Pictures/cover.png via ScreensaverWriter.
     * 4. Updates SyncPreferences with the new sync record.
     */
    suspend fun syncActiveBook(
        storageAccessor: StorageAccessor,
        book: ActiveBook,
        config: RenderConfig,
        profile: DeviceProfile,
        skipIfAlreadyInSync: Boolean = false,
        cropOffsetX: Float? = null,
        cropOffsetY: Float? = null,
        triggerSource: String = "Manual In-App"
    ): ScreensaverSyncOutcome = withContext(Dispatchers.IO) {
        val syncStartWallMs = System.currentTimeMillis()
        val syncStartCpuMs = android.os.Process.getElapsedCpuTime()

        // Fast pre-extraction cache-key check when skipIfAlreadyInSync is enabled
        if (skipIfAlreadyInSync) {
            val history = syncPreferences.loadSyncHistory()
            val lastKey = history.lastSyncedCacheKey
            if (!lastKey.isNullOrEmpty() && history.lastSyncedBookUuid == book.uuid) {
                val fileStatus = screensaverWriter.inspectExistingScreensaverFile()
                if (fileStatus.exists && fileStatus.fileSizeBytes > 0L) {
                    val bookFile = storageAccessor.resolveDirectFile(book.nativeAbsolutePath)
                    val fileMtime = bookFile?.lastModified() ?: 0L
                    val fileLength = bookFile?.length() ?: 0L
                    val wallpaperMtime = syncPreferences.getCustomWallpaperLastModified()
                    val progressSignature = computeProgressSignature(book.readingProgress, config)
                    val (savedBookX, savedBookY) = syncPreferences.getCropOffset(book.uuid)
                    val bookCropX = (cropOffsetX ?: savedBookX).coerceIn(0f, 1f)
                    val bookCropY = (cropOffsetY ?: savedBookY).coerceIn(0f, 1f)

                    val bookCacheKey = computeCacheKey(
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
                        forceFallback = false,
                        cropOffsetX = bookCropX,
                        cropOffsetY = bookCropY,
                        fallbackScaleMode = config.fallbackScaleMode,
                        fallbackMarginColor = config.fallbackMarginColor,
                        progressSignature = progressSignature,
                        customWallpaperRevision = config.customWallpaperRevision
                    )
                    val wallpaperCacheKey = if (config.fallbackMode == FallbackMode.CUSTOM_WALLPAPER && config.hasCustomWallpaper) {
                        val (savedWpX, savedWpY) = syncPreferences.getWallpaperCropOffset()
                        val wpCropX = (cropOffsetX ?: savedWpX).coerceIn(0f, 1f)
                        val wpCropY = (cropOffsetY ?: savedWpY).coerceIn(0f, 1f)
                        computeCacheKey(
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
                            forceFallback = false,
                            cropOffsetX = wpCropX,
                            cropOffsetY = wpCropY,
                            fallbackScaleMode = config.fallbackScaleMode,
                            fallbackMarginColor = config.fallbackMarginColor,
                            progressSignature = progressSignature,
                            customWallpaperRevision = config.customWallpaperRevision
                        )
                    } else {
                        null
                    }

                    val matchedBookKey = lastKey == bookCacheKey
                    val matchedWallpaperOnly = !matchedBookKey && wallpaperCacheKey != null && lastKey == wallpaperCacheKey
                    if (matchedBookKey || matchedWallpaperOnly) {
                        BatterySessionMonitor.recordSyncExecution(
                            context = context,
                            elapsedMs = 0L,
                            cpuDeltaMs = android.os.Process.getElapsedCpuTime() - syncStartCpuMs,
                            isSkipped = true
                        )
                        return@withContext ScreensaverSyncOutcome.Success(
                            book = book,
                            renderedMetadata = RenderedCoverMetadata(
                                sourceFormat = "CACHED",
                                strategyDescription = "Pre-extraction CacheMatch (Skipped)",
                                originalWidth = profile.panelWidth,
                                originalHeight = profile.panelHeight,
                                sampleSize = 1,
                                extractedAuthor = book.authors.ifBlank { null },
                                isFallback = matchedWallpaperOnly,
                                cacheKey = lastKey,
                                elapsedMs = 0L
                            ),
                            writeResult = ScreensaverWriteResult.Success(
                                filePath = fileStatus.absolutePath,
                                fileSizeBytes = fileStatus.fileSizeBytes,
                                writeMethod = history.lastSyncedWriteMethod ?: "CacheMatch (Skipped)",
                                mediaStoreUri = history.lastSyncedMediaUri,
                                scannedUri = history.lastSyncedMediaUri,
                                elapsedMs = 0L
                            ),
                            isSkipped = true
                        )
                    }
                }
            }
        }

        // Always render real book result (ignoring preview forceFallback) without extra preview bitmaps
        val rendered = render(
            storageAccessor = storageAccessor,
            book = book,
            config = config,
            profile = profile,
            forceFallback = false,
            cropOffsetX = cropOffsetX,
            cropOffsetY = cropOffsetY,
            includePreviews = false
        )
        val metadata = RenderedCoverMetadata(
            sourceFormat = rendered.sourceFormat,
            strategyDescription = rendered.strategyDescription,
            originalWidth = rendered.originalWidth,
            originalHeight = rendered.originalHeight,
            sampleSize = rendered.sampleSize,
            extractedAuthor = rendered.extractedAuthor,
            isFallback = rendered.isFallback,
            cacheKey = rendered.cacheKey,
            elapsedMs = rendered.elapsedMs
        )

        try {
            if (skipIfAlreadyInSync) {
                val history = syncPreferences.loadSyncHistory()
                val fileStatus = screensaverWriter.inspectExistingScreensaverFile()
                if (history.lastSyncedCacheKey == rendered.cacheKey &&
                    fileStatus.exists &&
                    fileStatus.fileSizeBytes > 0L
                ) {
                    BatterySessionMonitor.recordSyncExecution(
                        context = context,
                        elapsedMs = 0L,
                        cpuDeltaMs = android.os.Process.getElapsedCpuTime() - syncStartCpuMs,
                        isSkipped = true
                    )
                    return@withContext ScreensaverSyncOutcome.Success(
                        book = book,
                        renderedMetadata = metadata,
                        writeResult = ScreensaverWriteResult.Success(
                            filePath = fileStatus.absolutePath,
                            fileSizeBytes = fileStatus.fileSizeBytes,
                            writeMethod = history.lastSyncedWriteMethod ?: "CacheMatch (Skipped)",
                            mediaStoreUri = history.lastSyncedMediaUri,
                            scannedUri = history.lastSyncedMediaUri,
                            elapsedMs = 0L
                        ),
                        isSkipped = true
                    )
                }
            }

            val writeResForLog = screensaverWriter.write(rendered.fullBitmap)
            when (val writeRes = writeResForLog) {
                is ScreensaverWriteResult.Success -> {
                    val shouldRegister = triggerSource.startsWith("Manual") ||
                        triggerSource == "Quick Settings Tile" ||
                        triggerSource == "NaviBall" ||
                        triggerSource == "Onboarding Initial" ||
                        triggerSource == "Auto-Sync (Boot)"
                    // Explicitly notify Onyx Boox OS and Daydream that the screensaver has been updated
                    OnyxScreensaverNotifier.notifyScreensaverUpdated(context, writeRes.filePath, register = shouldRegister)

                    val progressSig = if (config.showProgressOverlay) {
                        computeProgressSignature(book.readingProgress, config)
                    } else {
                        null
                    }
                    syncPreferences.recordSuccessfulSync(
                        uuid = book.uuid,
                        title = book.title,
                        cacheKey = rendered.cacheKey,
                        timestampMillis = System.currentTimeMillis(),
                        fileSizeBytes = writeRes.fileSizeBytes,
                        writeMethod = writeRes.writeMethod,
                        mediaUri = writeRes.mediaStoreUri ?: writeRes.scannedUri,
                        triggerSource = triggerSource,
                        progressSignature = progressSig
                    )
                    BatterySessionMonitor.recordSyncExecution(
                        context = context,
                        elapsedMs = System.currentTimeMillis() - syncStartWallMs,
                        cpuDeltaMs = android.os.Process.getElapsedCpuTime() - syncStartCpuMs,
                        isSkipped = false
                    )
                    ScreensaverSyncOutcome.Success(
                        book = book,
                        renderedMetadata = metadata,
                        writeResult = writeRes,
                        isSkipped = false
                    )
                }
                is ScreensaverWriteResult.Error -> {
                    ScreensaverSyncOutcome.Error(
                        reason = writeRes.reason,
                        exceptionType = writeRes.exceptionType,
                        isNotOwnerError = writeRes.isNotOwnerError
                    )
                }
            }
        } finally {
            try {
                if (!rendered.fullBitmap.isRecycled) {
                    rendered.fullBitmap.recycle()
                }
            } catch (_: Exception) {}
            try {
                if (rendered.previewBitmap !== rendered.fullBitmap && !rendered.previewBitmap.isRecycled) {
                    rendered.previewBitmap.recycle()
                }
            } catch (_: Exception) {}
            try {
                val srcPrev = rendered.sourcePreviewBitmap
                if (srcPrev != null && srcPrev !== rendered.fullBitmap && srcPrev !== rendered.previewBitmap && !srcPrev.isRecycled) {
                    srcPrev.recycle()
                }
            } catch (_: Exception) {}
        }
    }

    /**
     * Ensures an initial cover.png exists on disk during first-time setup.
     * If an active book is available, syncs it directly; otherwise renders a crisp
     * Typographic starter cover so the user can immediately pick cover.png in Boox settings.
     */
    suspend fun ensureInitialScreensaverFile(
        storageAccessor: StorageAccessor,
        book: ActiveBook?,
        config: RenderConfig,
        profile: DeviceProfile
    ): InitialCoverResult = withContext(Dispatchers.IO) {
        val localized = AppLocalization.localizedContext(context)
        val existing = screensaverWriter.inspectExistingScreensaverFile()
        if (screensaverWriter.hasPlayOwnershipConflict()) {
            return@withContext InitialCoverResult.Error(
                reason = localized.getString(R.string.error_pipeline_cover_not_owner),
                isNotOwnerError = true
            )
        }
        if (existing.exists && existing.fileSizeBytes > 0L) {
            return@withContext InitialCoverResult.AlreadyExists(
                filePath = existing.absolutePath,
                fileSizeBytes = existing.fileSizeBytes
            )
        }

        val effectiveBook = if (storageAccessor.hasStoragePermission()) book else null
        if (effectiveBook != null) {
            return@withContext when (
                val outcome = syncActiveBook(
                    storageAccessor = storageAccessor,
                    book = effectiveBook,
                    config = config,
                    profile = profile,
                    skipIfAlreadyInSync = false,
                    triggerSource = "Onboarding Initial"
                )
            ) {
                is ScreensaverSyncOutcome.Success -> InitialCoverResult.GeneratedFromBook(
                    bookTitle = effectiveBook.title,
                    filePath = outcome.writeResult.filePath,
                    fileSizeBytes = outcome.writeResult.fileSizeBytes
                )
                is ScreensaverSyncOutcome.Error -> InitialCoverResult.Error(
                    reason = outcome.reason,
                    isNotOwnerError = outcome.isNotOwnerError
                )
            }
        }

        val (regularTf, boldTf, _) = EinkCanvasRenderer.loadTypographicTypefaces(context)
        val starterBitmap = EinkCanvasRenderer.renderStarterOnboardingCover(
            panelWidth = profile.panelWidth,
            panelHeight = profile.panelHeight,
            boldTypeface = boldTf,
            regularTypeface = regularTf,
            headerLabel = localized.getString(R.string.app_name).uppercase(java.util.Locale.US),
            titleLabel = localized.getString(R.string.renderer_starter_title),
            subtitleLabel = localized.getString(R.string.renderer_starter_subtitle),
            footerLabel = localized.getString(R.string.renderer_starter_footer)
        )

        val writeRes = try {
            screensaverWriter.write(starterBitmap)
        } finally {
            if (!starterBitmap.isRecycled) {
                starterBitmap.recycle()
            }
        }

        when (writeRes) {
            is ScreensaverWriteResult.Success -> {
                OnyxScreensaverNotifier.notifyScreensaverUpdated(context, writeRes.filePath, register = true)
                InitialCoverResult.GeneratedStarter(
                    filePath = writeRes.filePath,
                    fileSizeBytes = writeRes.fileSizeBytes
                )
            }
            is ScreensaverWriteResult.Error -> InitialCoverResult.Error(
                reason = writeRes.reason,
                isNotOwnerError = writeRes.isNotOwnerError
            )
        }
    }

    /**
     * Headless sync workflow designed for Quick Settings Tile, ContentObserver, and Screen-Off triggers.
     * Evaluates permissions, active book, deduplication, rendering, and screensaver writing.
     * Automatically recycles temporary bitmaps to minimize memory footprint.
     */
    suspend fun executeHeadlessSync(
        storageAccessor: StorageAccessor = StorageAccessorFactory.create(context),
        neoReaderRepository: NeoReaderRepository = NeoReaderRepository(context),
        triggerSource: String = "Quick Settings Tile",
        skipIfAlreadyInSync: Boolean = false,
        lastProcessedUuid: String? = null,
        targetBook: ActiveBook? = null
    ): HeadlessSyncResult = withContext(Dispatchers.IO) {
        val overallStartTime = System.currentTimeMillis()

        if (!syncPreferences.isAppEnabled) {
            return@withContext HeadlessSyncResult.AppDisabled
        }

        if (!storageAccessor.hasStoragePermission()) {
            return@withContext HeadlessSyncResult.PermissionMissing(storageAccessor.getPermissionSummary())
        }

        val book = if (targetBook != null) {
            targetBook
        } else {
            val bookResult = neoReaderRepository.queryActiveBook()
            when (bookResult) {
                is BookQueryResult.Success -> bookResult.book
                is BookQueryResult.EmptyLibrary -> return@withContext HeadlessSyncResult.NoActiveBook(bookResult.diagnosticNote)
                is BookQueryResult.Error -> return@withContext HeadlessSyncResult.Failure(bookResult.reason)
            }
        }

        val config = syncPreferences.loadConfig()
        val fileStatus = screensaverWriter.inspectExistingScreensaverFile()
        if (!config.showProgressOverlay &&
            !lastProcessedUuid.isNullOrBlank() &&
            lastProcessedUuid == book.uuid &&
            fileStatus.exists &&
            fileStatus.fileSizeBytes > 0L
        ) {
            return@withContext HeadlessSyncResult.UnchangedUuid(book)
        }

        val profile = DeviceProfileResolver.resolve(context)

        val outcome = syncActiveBook(
            storageAccessor = storageAccessor,
            book = book,
            config = config,
            profile = profile,
            skipIfAlreadyInSync = skipIfAlreadyInSync,
            cropOffsetX = null,
            cropOffsetY = null,
            triggerSource = triggerSource
        )

        when (outcome) {
            is ScreensaverSyncOutcome.Success -> {
                val progressSig = if (config.showProgressOverlay) {
                    computeProgressSignature(outcome.book.readingProgress, config)
                } else {
                    null
                }
                HeadlessSyncResult.Synced(
                    book = outcome.book,
                    elapsedMs = System.currentTimeMillis() - overallStartTime,
                    isSkipped = outcome.isSkipped,
                    filePath = outcome.writeResult.filePath,
                    progressSignature = progressSig
                )
            }
            is ScreensaverSyncOutcome.Error -> {
                HeadlessSyncResult.Failure(
                    reason = outcome.reason,
                    isNotOwnerError = outcome.isNotOwnerError,
                    book = book
                )
            }
        }
    }
}
