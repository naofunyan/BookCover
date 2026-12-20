package com.naofunyan.bookcover.pipeline

import android.content.Context
import android.graphics.Bitmap
import androidx.core.graphics.createBitmap
import androidx.core.graphics.scale
import com.naofunyan.bookcover.data.ActiveBook
import com.naofunyan.bookcover.data.ActiveBookResolver
import com.naofunyan.bookcover.data.BookQueryResult
import com.naofunyan.bookcover.data.NeoReaderRepository
import com.naofunyan.bookcover.data.ReaderSourceIds
import com.naofunyan.bookcover.data.ReaderSourceRegistry
import com.naofunyan.bookcover.data.ReadingProgress
import com.naofunyan.bookcover.extractor.BitmapDecodeUtils
import com.naofunyan.bookcover.extractor.CoverExtractionResult
import com.naofunyan.bookcover.extractor.CoverExtractor
import com.naofunyan.bookcover.hardware.DeviceProfile
import com.naofunyan.bookcover.hardware.DeviceProfileResolver
import com.naofunyan.bookcover.localization.AppLocalization
import com.naofunyan.bookcover.R
import com.naofunyan.bookcover.preferences.CanvasOrientation
import com.naofunyan.bookcover.preferences.FallbackMode
import com.naofunyan.bookcover.preferences.MarginColor
import com.naofunyan.bookcover.preferences.ProgressFormat
import com.naofunyan.bookcover.preferences.ProgressOverlayStyle
import com.naofunyan.bookcover.preferences.RenderConfig
import com.naofunyan.bookcover.preferences.ScaleMode
import com.naofunyan.bookcover.preferences.SyncPreferences
import com.naofunyan.bookcover.renderer.EinkCanvasRenderer
import com.naofunyan.bookcover.renderer.EinkImageOptimizer
import com.naofunyan.bookcover.renderer.PreviewRenderCache
import com.naofunyan.bookcover.telemetry.BatterySessionMonitor
import com.naofunyan.bookcover.storage.StorageAccessor
import com.naofunyan.bookcover.storage.StorageAccessorFactory
import com.naofunyan.bookcover.writer.OnyxScreensaverNotifier
import com.naofunyan.bookcover.writer.ScreensaverWriteResult
import com.naofunyan.bookcover.writer.ScreensaverWriter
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
    val extractedAuthor: String?,
    val isFallback: Boolean,
    val cacheKey: String,
    val sourcePreviewBitmap: Bitmap? = null,
    val sourceFileLastModified: Long = 0L,
    val sourceFileSize: Long = 0L,
    val cropOffsetX: Float = 0.5f,
    val cropOffsetY: Float = 0.5f,
    val rotationDegrees: Int = 0,
    val accessDeniedPath: String? = null,
    val sidecarCoverPath: String = "",
    val sidecarFileLastModified: Long = 0L,
    val sidecarFileSize: Long = 0L
)

data class RenderedCoverMetadata(
    val sourceFormat: String,
    val originalWidth: Int,
    val originalHeight: Int,
    val isFallback: Boolean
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
        val isNotOwnerError: Boolean = false,
        val isPermissionError: Boolean = false,
        val missingPath: String? = null
    ) : ScreensaverSyncOutcome()
}

sealed class HeadlessSyncResult {
    data class Synced(
        val book: ActiveBook,
        val progressSignature: String? = null
    ) : HeadlessSyncResult()

    data class UnchangedUuid(val book: ActiveBook) : HeadlessSyncResult()
    data class NoActiveBook(val note: String) : HeadlessSyncResult()
    data class PermissionMissing(val summary: String) : HeadlessSyncResult()
    data object AppDisabled : HeadlessSyncResult()
    data class Failure(
        val reason: String,
        val isNotOwnerError: Boolean = false
    ) : HeadlessSyncResult()
}

sealed class InitialCoverResult {
    data object AlreadyExists : InitialCoverResult()

    data class GeneratedFromBook(
        val bookTitle: String
    ) : InitialCoverResult()

    data object GeneratedStarter : InitialCoverResult()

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
        PreviewRenderCache.clear()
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
            return when {
                config.progressOverlayStyle == ProgressOverlayStyle.EDGE_BAR ->
                    "${config.progressOverlayStyle.name}:${pos.name}:${progress.currentPage}/${progress.totalPages}"
                config.progressFormat == ProgressFormat.PAGE ->
                    "${config.progressOverlayStyle.name}:${pos.name}:${config.progressFormat.name}:${progress.formatted(ProgressFormat.PAGE)}"
                else ->
                    "${config.progressOverlayStyle.name}:${pos.name}:${config.progressFormat.name}:${progress.formatted(ProgressFormat.PERCENT)}"
            }
        }

        /**
         * Pure 0 ms fingerprint capturing render-affecting settings and panel color capability.
         * Used by background auto-sync to detect upgrades or setting changes without directory scans.
         */
        fun computeRenderConfigFingerprint(
            config: RenderConfig,
            isColorEink: Boolean
        ): String = buildString {
            append(config.scaleMode.name).append('|')
            append(config.marginColor.name).append('|')
            append(config.canvasOrientation.name).append('|')
            append(config.fallbackScaleMode.name).append('|')
            append(config.fallbackMarginColor.name).append('|')
            append(config.fallbackCanvasOrientation.name).append('|')
            append(config.fallbackMode.name).append('|')
            append(if (config.hasCustomWallpaper) 1 else 0).append('|')
            append(config.customWallpaperRevision).append('|')
            append(if (config.einkEnhancementEnabled) "eink=1:v3|panel=" else "eink=0:v3|panel=")
            append(if (isColorEink) "color" else "bw").append('|')
            append(if (config.showProgressOverlay) 1 else 0).append('|')
            append(config.progressOverlayStyle.name).append('|')
            append(config.progressFormat.name).append('|')
            append(config.effectiveProgressPosition().name)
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
            customWallpaperRevision: Long = 0L,
            rotationDegrees: Int = 0,
            canvasOrientation: CanvasOrientation = CanvasOrientation.AUTO,
            fallbackCanvasOrientation: CanvasOrientation = canvasOrientation,
            coverImagePath: String = "",
            einkEnhancementEnabled: Boolean = true,
            isColorEink: Boolean = false,
            sidecarCoverPath: String = "",
            sidecarLastModified: Long = 0L,
            sidecarSize: Long = 0L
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
                val normalizedRotation = EinkCanvasRenderer.normalizeRotationDegrees(rotationDegrees)
                if (normalizedRotation != 0) {
                    append("|rot=").append(normalizedRotation)
                }
                append("|orient=").append(canvasOrientation.name)
                append("|fborient=").append(fallbackCanvasOrientation.name)
                if (coverImagePath.isNotBlank()) {
                    append("|cover=").append(coverImagePath)
                }
                if (einkEnhancementEnabled) {
                    append("|eink=1:v3|panel=").append(if (isColorEink) "color" else "bw")
                } else {
                    append("|eink=0:v3")
                }
                if (sidecarCoverPath.isNotBlank()) {
                    append("|sidecar=").append(sidecarCoverPath)
                        .append(':').append(sidecarLastModified)
                        .append(':').append(sidecarSize)
                }
            }
            val md = MessageDigest.getInstance("SHA-256")
            val bytes = md.digest(raw.toByteArray(Charsets.UTF_8))
            return bytes.joinToString("") { "%02x".format(it) }
        }

        fun computeCacheKey(
            book: ActiveBook,
            fileLastModified: Long,
            fileSize: Long,
            config: RenderConfig,
            customWallpaperModified: Long,
            profile: DeviceProfile,
            forceFallback: Boolean,
            cropOffsetX: Float,
            cropOffsetY: Float,
            progressSignature: String,
            rotationDegrees: Int,
            sidecarCoverPath: String = "",
            sidecarLastModified: Long = 0L,
            sidecarSize: Long = 0L
        ): String = computeCacheKey(
            uuid = book.uuid,
            filePath = book.nativeAbsolutePath,
            fileLastModified = fileLastModified,
            fileSize = fileSize,
            scaleMode = config.scaleMode,
            marginColor = config.marginColor,
            fallbackMode = config.fallbackMode,
            customWallpaperModified = customWallpaperModified,
            panelWidth = profile.panelWidth,
            panelHeight = profile.panelHeight,
            forceFallback = forceFallback,
            cropOffsetX = cropOffsetX,
            cropOffsetY = cropOffsetY,
            fallbackScaleMode = config.fallbackScaleMode,
            fallbackMarginColor = config.fallbackMarginColor,
            progressSignature = progressSignature,
            customWallpaperRevision = config.customWallpaperRevision,
            rotationDegrees = rotationDegrees,
            canvasOrientation = config.canvasOrientation,
            fallbackCanvasOrientation = config.fallbackCanvasOrientation,
            coverImagePath = book.coverImagePath.orEmpty(),
            einkEnhancementEnabled = config.einkEnhancementEnabled,
            isColorEink = profile.isColorEink,
            sidecarCoverPath = sidecarCoverPath,
            sidecarLastModified = sidecarLastModified,
            sidecarSize = sidecarSize
        )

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
        cropOffsetY: Float? = null,
        rotationDegrees: Int? = null,
        knownFallbackAuthor: String? = null
    ): RenderedScreensaverResult = withContext(Dispatchers.IO) {
        val effectiveCoverPath = resolveEffectiveCoverPath(book)
        if (!forceFallback && storageAccessor.isPathCoveredByGrant(effectiveCoverPath)) {
            val directFile = storageAccessor.resolveDirectFile(effectiveCoverPath)
            val directMtime = directFile?.lastModified()
            val directSize = directFile?.length()
            val cached = previewCoverCache.loadIfValid(
                uuid = book.uuid,
                filePath = book.nativeAbsolutePath,
                directFileMtime = directMtime,
                directFileSize = directSize,
                coverImagePath = book.coverImagePath.orEmpty(),
                sidecarStampLookup = { path -> storageAccessor.getDirectFileStamp(path) }
            )
            if (cached != null) {
                val (savedX, savedY) = syncPreferences.getCropOffset(book.uuid)
                val effectiveCropX = (cropOffsetX ?: savedX).coerceIn(0f, 1f)
                val effectiveCropY = (cropOffsetY ?: savedY).coerceIn(0f, 1f)
                val effectiveRotation = EinkCanvasRenderer.normalizeRotationDegrees(
                    rotationDegrees ?: syncPreferences.getRotationDegrees(book.uuid)
                )
                val fileMtime = directMtime ?: cached.metadata.fileLastModified
                val fileLength = if (directSize != null && directSize > 0L) directSize else cached.metadata.fileSize
                val wallpaperMtime = syncPreferences.getCustomWallpaperLastModified()
                val progressSignature = computeProgressSignature(book.readingProgress, config)
                val cacheKey = computeCacheKey(
                    book = book,
                    fileLastModified = fileMtime,
                    fileSize = fileLength,
                    config = config,
                    customWallpaperModified = wallpaperMtime,
                    profile = profile,
                    forceFallback = false,
                    cropOffsetX = effectiveCropX,
                    cropOffsetY = effectiveCropY,
                    progressSignature = progressSignature,
                    rotationDegrees = effectiveRotation,
                    sidecarCoverPath = cached.metadata.sidecarCoverPath,
                    sidecarLastModified = cached.metadata.sidecarFileLastModified,
                    sidecarSize = cached.metadata.sidecarFileSize
                )
                val cachedResult = RenderedScreensaverResult(
                    fullBitmap = cached.sourcePreviewBitmap,
                    previewBitmap = cached.sourcePreviewBitmap,
                    sourceFormat = cached.metadata.sourceFormat,
                    strategyDescription = "${cached.metadata.strategyDescription} (Cached)",
                    originalWidth = cached.metadata.originalWidth,
                    originalHeight = cached.metadata.originalHeight,
                    extractedAuthor = cached.metadata.extractedAuthor,
                    isFallback = false,
                    cacheKey = cacheKey,
                    sourcePreviewBitmap = cached.sourcePreviewBitmap,
                    sourceFileLastModified = fileMtime,
                    sourceFileSize = fileLength,
                    cropOffsetX = effectiveCropX,
                    cropOffsetY = effectiveCropY,
                    rotationDegrees = effectiveRotation,
                    sidecarCoverPath = cached.metadata.sidecarCoverPath,
                    sidecarFileLastModified = cached.metadata.sidecarFileLastModified,
                    sidecarFileSize = cached.metadata.sidecarFileSize
                )
                prewarmPreviewCache(cachedResult, config, profile)
                return@withContext cachedResult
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
            rotationDegrees = rotationDegrees,
            includeOverlay = false,
            includePreviews = true,
            previewOnly = true,
            knownFallbackAuthor = knownFallbackAuthor
        )

        if (!forceFallback) {
            if (!rendered.isFallback && rendered.accessDeniedPath == null && rendered.sourcePreviewBitmap != null) {
                previewCoverCache.save(
                    metadata = CachedPreviewMetadata(
                        uuid = book.uuid,
                        filePath = book.nativeAbsolutePath,
                        sourceFormat = rendered.sourceFormat,
                        strategyDescription = rendered.strategyDescription,
                        originalWidth = rendered.originalWidth,
                        originalHeight = rendered.originalHeight,
                        extractedAuthor = rendered.extractedAuthor,
                        fileLastModified = rendered.sourceFileLastModified,
                        fileSize = rendered.sourceFileSize,
                        coverImagePath = book.coverImagePath.orEmpty(),
                        sidecarCoverPath = rendered.sidecarCoverPath,
                        sidecarFileLastModified = rendered.sidecarFileLastModified,
                        sidecarFileSize = rendered.sidecarFileSize
                    ),
                    sourcePreviewBitmap = rendered.sourcePreviewBitmap
                )
            } else if (rendered.isFallback && rendered.accessDeniedPath == null) {
                previewCoverCache.clear()
            }
        }
        prewarmPreviewCache(rendered, config, profile)
        rendered
    }

    private fun prewarmPreviewCache(
        result: RenderedScreensaverResult,
        config: RenderConfig,
        profile: DeviceProfile
    ) {
        val sourcePreview = result.sourcePreviewBitmap ?: return
        if (sourcePreview.isRecycled || result.accessDeniedPath != null) return
        val effectiveScaleMode = config.effectiveScaleMode(result.isFallback)
        val effectiveMarginColor = config.effectiveMarginColor(result.isFallback)
        val effectiveOrientation = config.effectiveCanvasOrientation(result.isFallback)
        val applyEnhancement = config.einkEnhancementEnabled && !result.isFallback
        val (canvasW, canvasH) = EinkCanvasRenderer.resolveCanvasDimensions(
            panelWidth = profile.panelWidth,
            panelHeight = profile.panelHeight,
            canvasOrientation = effectiveOrientation,
            srcWidth = result.originalWidth,
            srcHeight = result.originalHeight,
            rotationDegrees = result.rotationDegrees
        )
        val placement = EinkCanvasRenderer.computeDestinationRect(
            srcWidth = sourcePreview.width,
            srcHeight = sourcePreview.height,
            dstWidth = canvasW,
            dstHeight = canvasH,
            scaleMode = effectiveScaleMode,
            rotationDegrees = result.rotationDegrees
        )
        val samplingEdges = EinkImageOptimizer.resolveTouchingSourceEdges(
            placement = placement,
            canvasWidth = canvasW,
            canvasHeight = canvasH,
            scaleMode = effectiveScaleMode,
            rotationDegrees = result.rotationDegrees
        )
        PreviewRenderCache.getOrPrepare(
            sourceBitmap = sourcePreview,
            isColorEink = profile.isColorEink,
            applyEnhancement = applyEnhancement,
            marginColor = effectiveMarginColor,
            scaleMode = effectiveScaleMode,
            samplingEdges = samplingEdges
        )
    }

    private fun renderBitmapSource(
        sourceBitmap: Bitmap,
        book: ActiveBook,
        config: RenderConfig,
        profile: DeviceProfile,
        scaleMode: ScaleMode,
        marginColor: MarginColor,
        canvasOrientation: CanvasOrientation,
        cropOffsetX: Float,
        cropOffsetY: Float,
        rotationDegrees: Int,
        includeOverlay: Boolean,
        includePreviews: Boolean,
        previewOnly: Boolean,
        sourceFormat: String,
        strategyDescription: String,
        originalWidth: Int,
        originalHeight: Int,
        extractedAuthor: String?,
        isFallback: Boolean,
        cacheKey: String,
        fileMtime: Long,
        fileLength: Long,
        sidecarCoverPath: String = "",
        sidecarFileLastModified: Long = 0L,
        sidecarFileSize: Long = 0L
    ): RenderedScreensaverResult {
        var sourcePreview: Bitmap? = null
        var fullBitmap: Bitmap? = null
        var preview: Bitmap? = null
        var handedOff = false
        try {
            sourcePreview = if (includePreviews || previewOnly) {
                createPreviewBitmap(sourceBitmap)
            } else {
                null
            }
            if (previewOnly) {
                val previewBmp = sourcePreview!!
                fullBitmap = previewBmp
                preview = previewBmp
            } else {
                val (canvasW, canvasH) = EinkCanvasRenderer.resolveCanvasDimensions(
                    panelWidth = profile.panelWidth,
                    panelHeight = profile.panelHeight,
                    canvasOrientation = canvasOrientation,
                    srcWidth = originalWidth,
                    srcHeight = originalHeight,
                    rotationDegrees = rotationDegrees
                )
                val renderedFull = EinkCanvasRenderer.renderCover(
                    sourceBitmap = sourceBitmap,
                    panelWidth = canvasW,
                    panelHeight = canvasH,
                    scaleMode = scaleMode,
                    marginColor = marginColor,
                    cropOffsetX = cropOffsetX,
                    cropOffsetY = cropOffsetY,
                    rotationDegrees = rotationDegrees,
                    isColorEink = profile.isColorEink,
                    einkEnhancementEnabled = config.einkEnhancementEnabled && !isFallback
                )
                fullBitmap = renderedFull
                maybeApplyProgressOverlay(renderedFull, book, config, includeOverlay)
                preview = if (includePreviews) createPreviewBitmap(renderedFull) else renderedFull
            }

            val result = RenderedScreensaverResult(
                fullBitmap = fullBitmap,
                previewBitmap = preview,
                sourceFormat = sourceFormat,
                strategyDescription = strategyDescription,
                originalWidth = originalWidth,
                originalHeight = originalHeight,
                extractedAuthor = extractedAuthor,
                isFallback = isFallback,
                cacheKey = cacheKey,
                sourcePreviewBitmap = sourcePreview,
                sourceFileLastModified = fileMtime,
                sourceFileSize = fileLength,
                cropOffsetX = cropOffsetX,
                cropOffsetY = cropOffsetY,
                rotationDegrees = rotationDegrees,
                sidecarCoverPath = sidecarCoverPath,
                sidecarFileLastModified = sidecarFileLastModified,
                sidecarFileSize = sidecarFileSize
            )
            handedOff = true
            return result
        } catch (t: Throwable) {
            recycleDistinct(preview, fullBitmap, sourcePreview, sourceBitmap)
            recycleDistinct(fullBitmap, sourcePreview, sourceBitmap)
            recycleDistinct(sourcePreview, sourceBitmap)
            throw t
        } finally {
            // Recycle the decoded source bitmap unless it is aliased by a returned bitmap.
            if (!handedOff || (fullBitmap !== sourceBitmap &&
                    preview !== sourceBitmap &&
                    sourcePreview !== sourceBitmap)
            ) {
                BitmapDecodeUtils.recycleSafely(sourceBitmap)
            }
        }
    }

    suspend fun render(
        storageAccessor: StorageAccessor,
        book: ActiveBook,
        config: RenderConfig,
        profile: DeviceProfile,
        forceFallback: Boolean = false,
        cropOffsetX: Float? = null,
        cropOffsetY: Float? = null,
        rotationDegrees: Int? = null,
        includeOverlay: Boolean = true,
        includePreviews: Boolean = true,
        previewOnly: Boolean = false,
        knownFallbackAuthor: String? = null
    ): RenderedScreensaverResult = withContext(Dispatchers.IO) {
        val isCustomWallpaperFallback = forceFallback && config.fallbackMode == FallbackMode.CUSTOM_WALLPAPER
        val (savedX, savedY) = if (isCustomWallpaperFallback) {
            syncPreferences.getWallpaperCropOffset()
        } else {
            syncPreferences.getCropOffset(book.uuid)
        }
        val savedRotation = if (isCustomWallpaperFallback) {
            syncPreferences.getWallpaperRotationDegrees()
        } else {
            syncPreferences.getRotationDegrees(book.uuid)
        }

        val effectiveCropX = (cropOffsetX ?: savedX).coerceIn(0f, 1f)
        val effectiveCropY = (cropOffsetY ?: savedY).coerceIn(0f, 1f)
        val effectiveRotation = EinkCanvasRenderer.normalizeRotationDegrees(rotationDegrees ?: savedRotation)

        val effectiveCoverPath = resolveEffectiveCoverPath(book)
        val bookFile = storageAccessor.resolveDirectFile(effectiveCoverPath)
        val fileMtime = bookFile?.lastModified() ?: 0L
        val fileLength = bookFile?.length() ?: 0L
        val wallpaperMtime = syncPreferences.getCustomWallpaperLastModified()
        val progressSignature = computeProgressSignature(book.readingProgress, config)

        val cacheKey = computeCacheKey(
            book = book,
            fileLastModified = fileMtime,
            fileSize = fileLength,
            config = config,
            customWallpaperModified = wallpaperMtime,
            profile = profile,
            forceFallback = forceFallback,
            cropOffsetX = effectiveCropX,
            cropOffsetY = effectiveCropY,
            progressSignature = progressSignature,
            rotationDegrees = effectiveRotation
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
                extractedAuthor = knownFallbackAuthor
            )
        }

        when (extractionResult) {
            is CoverExtractionResult.Extracted -> {
                val sidecarPath = extractionResult.sidecarCoverPath.orEmpty()
                val extractedCacheKey = if (sidecarPath.isNotBlank()) {
                    computeCacheKey(
                        book = book,
                        fileLastModified = fileMtime,
                        fileSize = fileLength,
                        config = config,
                        customWallpaperModified = wallpaperMtime,
                        profile = profile,
                        forceFallback = forceFallback,
                        cropOffsetX = effectiveCropX,
                        cropOffsetY = effectiveCropY,
                        progressSignature = progressSignature,
                        rotationDegrees = effectiveRotation,
                        sidecarCoverPath = sidecarPath,
                        sidecarLastModified = extractionResult.sidecarFileLastModified,
                        sidecarSize = extractionResult.sidecarFileSize
                    )
                } else {
                    cacheKey
                }
                renderBitmapSource(
                    sourceBitmap = extractionResult.bitmap,
                    book = book,
                    config = config,
                    profile = profile,
                    scaleMode = config.scaleMode,
                    marginColor = config.marginColor,
                    canvasOrientation = config.canvasOrientation,
                    cropOffsetX = effectiveCropX,
                    cropOffsetY = effectiveCropY,
                    rotationDegrees = effectiveRotation,
                    includeOverlay = includeOverlay,
                    includePreviews = includePreviews,
                    previewOnly = previewOnly,
                    sourceFormat = extractionResult.sourceFormat,
                    strategyDescription = extractionResult.strategyDescription,
                    originalWidth = extractionResult.originalWidth,
                    originalHeight = extractionResult.originalHeight,
                    extractedAuthor = extractionResult.extractedAuthor ?: book.authors,
                    isFallback = false,
                    cacheKey = extractedCacheKey,
                    fileMtime = fileMtime,
                    fileLength = fileLength,
                    sidecarCoverPath = sidecarPath,
                    sidecarFileLastModified = extractionResult.sidecarFileLastModified,
                    sidecarFileSize = extractionResult.sidecarFileSize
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
                            val wallpaperCropX = (cropOffsetX ?: wpCropX).coerceIn(0f, 1f)
                            val wallpaperCropY = (cropOffsetY ?: wpCropY).coerceIn(0f, 1f)
                            val wallpaperRotation = EinkCanvasRenderer.normalizeRotationDegrees(
                                rotationDegrees ?: syncPreferences.getWallpaperRotationDegrees()
                            )
                            val wallpaperCacheKey = computeCacheKey(
                                book = book,
                                fileLastModified = fileMtime,
                                fileSize = fileLength,
                                config = config,
                                customWallpaperModified = wallpaperMtime,
                                profile = profile,
                                forceFallback = forceFallback,
                                cropOffsetX = wallpaperCropX,
                                cropOffsetY = wallpaperCropY,
                                progressSignature = progressSignature,
                                rotationDegrees = wallpaperRotation
                            )
                            return@withContext renderBitmapSource(
                                sourceBitmap = decodedWallpaper.bitmap,
                                book = book,
                                config = config,
                                profile = profile,
                                scaleMode = config.fallbackScaleMode,
                                marginColor = config.fallbackMarginColor,
                                canvasOrientation = config.fallbackCanvasOrientation,
                                cropOffsetX = wallpaperCropX,
                                cropOffsetY = wallpaperCropY,
                                rotationDegrees = wallpaperRotation,
                                includeOverlay = includeOverlay,
                                includePreviews = includePreviews,
                                previewOnly = previewOnly,
                                sourceFormat = "CUSTOM_WALLPAPER",
                                strategyDescription = "User Wallpaper Fallback (${wallpaperFile.name})",
                                originalWidth = decodedWallpaper.originalWidth,
                                originalHeight = decodedWallpaper.originalHeight,
                                extractedAuthor = resolvedAuthor,
                                isFallback = true,
                                cacheKey = wallpaperCacheKey,
                                fileMtime = fileMtime,
                                fileLength = fileLength
                            )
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
                    val (typoW, typoH) = EinkCanvasRenderer.resolveCanvasDimensions(
                        panelWidth = profile.panelWidth,
                        panelHeight = profile.panelHeight,
                        canvasOrientation = config.fallbackCanvasOrientation
                    )
                    val readerFooterName = when (book.sourceId) {
                        ReaderSourceIds.KOREADER -> "KOREADER"
                        ReaderSourceIds.LIBRERA -> "LIBRERA"
                        else -> "NEOREADER"
                    }
                    val renderedFull = EinkCanvasRenderer.renderTypographicCover(
                        title = book.title,
                        author = resolvedAuthor,
                        formatBadge = book.extension.ifEmpty { standbyFallback },
                        panelWidth = typoW,
                        panelHeight = typoH,
                        marginColor = config.effectiveTypographicMarginColor(),
                        regularTypeface = regularTf,
                        boldTypeface = boldTf,
                        italicTypeface = italicTf,
                        standbyFallbackLabel = standbyFallback,
                        badgeFormatPattern = localized.getString(R.string.renderer_typo_badge),
                        untitledDocumentLabel = localized.getString(R.string.renderer_typo_untitled),
                        footerLabel = localized.getString(R.string.renderer_typo_footer, readerFooterName)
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
                        originalWidth = typoW,
                        originalHeight = typoH,
                        extractedAuthor = resolvedAuthor,
                        isFallback = true,
                        cacheKey = cacheKey,
                        sourceFileLastModified = fileMtime,
                        sourceFileSize = fileLength,
                        cropOffsetX = effectiveCropX,
                        cropOffsetY = effectiveCropY
                    )
                } catch (t: Throwable) {
                    recycleDistinct(preview, fullBitmap)
                    BitmapDecodeUtils.recycleSafely(fullBitmap)
                    throw t
                }
            }
            is CoverExtractionResult.AccessDenied -> {
                val placeholder = createBitmap(2, 2).apply {
                    eraseColor(android.graphics.Color.WHITE)
                }
                RenderedScreensaverResult(
                    fullBitmap = placeholder,
                    previewBitmap = placeholder,
                    sourceFormat = "ACCESS_DENIED",
                    strategyDescription = extractionResult.reason,
                    originalWidth = 2,
                    originalHeight = 2,
                    extractedAuthor = book.authors,
                    isFallback = true,
                    cacheKey = cacheKey,
                    sourcePreviewBitmap = null,
                    sourceFileLastModified = fileMtime,
                    sourceFileSize = fileLength,
                    cropOffsetX = effectiveCropX,
                    cropOffsetY = effectiveCropY,
                    rotationDegrees = effectiveRotation,
                    accessDeniedPath = extractionResult.missingPath
                )
            }
        }
    }

    private fun resolveEffectiveCoverPath(book: ActiveBook): String =
        book.coverImagePath?.takeIf { it.isNotBlank() } ?: book.nativeAbsolutePath

    private fun recycleDistinct(candidate: Bitmap?, vararg keepRefs: Bitmap?) {
        if (candidate == null) return
        if (keepRefs.any { it === candidate }) return
        BitmapDecodeUtils.recycleSafely(candidate)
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
        rotationDegrees: Int? = null,
        triggerSource: String = "Manual In-App"
    ): ScreensaverSyncOutcome = withContext(Dispatchers.IO) {
        val syncStartWallMs = System.currentTimeMillis()
        val syncStartCpuMs = android.os.Process.getElapsedCpuTime()
        val effectiveCoverPath = resolveEffectiveCoverPath(book)

        if (!storageAccessor.isPathCoveredByGrant(effectiveCoverPath)) {
            return@withContext ScreensaverSyncOutcome.Error(
                reason = "Outside granted storage folders: $effectiveCoverPath",
                isPermissionError = true,
                missingPath = effectiveCoverPath
            )
        }

        // Fast pre-extraction cache-key check when skipIfAlreadyInSync is enabled
        if (skipIfAlreadyInSync) {
            val history = syncPreferences.loadSyncHistory()
            val lastKey = history.lastSyncedCacheKey
            if (!lastKey.isNullOrEmpty() && history.lastSyncedBookUuid == book.uuid) {
                val fileStatus = screensaverWriter.inspectExistingScreensaverFile()
                if (fileStatus.exists && fileStatus.fileSizeBytes > 0L) {
                    val boundSidecar = history.lastSyncedSidecarPath.orEmpty()
                    val sidecarStamp = if (boundSidecar.isNotBlank()) {
                        storageAccessor.getDirectFileStamp(boundSidecar)
                    } else {
                        null
                    }
                    val boundSidecarFresh = boundSidecar.isBlank() || (
                        sidecarStamp != null &&
                            sidecarStamp.lastModifiedMillis == history.lastSyncedSidecarLastModified &&
                            sidecarStamp.sizeBytes == history.lastSyncedSidecarSize
                        )
                    if (boundSidecarFresh) {
                        val bookFile = storageAccessor.resolveDirectFile(effectiveCoverPath)
                        val fileMtime = bookFile?.lastModified() ?: 0L
                        val fileLength = bookFile?.length() ?: 0L
                        val wallpaperMtime = syncPreferences.getCustomWallpaperLastModified()
                        val progressSignature = computeProgressSignature(book.readingProgress, config)
                        val (savedBookX, savedBookY) = syncPreferences.getCropOffset(book.uuid)
                        val bookCropX = (cropOffsetX ?: savedBookX).coerceIn(0f, 1f)
                        val bookCropY = (cropOffsetY ?: savedBookY).coerceIn(0f, 1f)
                        val bookRotation = EinkCanvasRenderer.normalizeRotationDegrees(
                            rotationDegrees ?: syncPreferences.getRotationDegrees(book.uuid)
                        )

                        val bookCacheKey = computeCacheKey(
                            book = book,
                            fileLastModified = fileMtime,
                            fileSize = fileLength,
                            config = config,
                            customWallpaperModified = wallpaperMtime,
                            profile = profile,
                            forceFallback = false,
                            cropOffsetX = bookCropX,
                            cropOffsetY = bookCropY,
                            progressSignature = progressSignature,
                            rotationDegrees = bookRotation,
                            sidecarCoverPath = boundSidecar,
                            sidecarLastModified = sidecarStamp?.lastModifiedMillis ?: 0L,
                            sidecarSize = sidecarStamp?.sizeBytes ?: 0L
                        )
                        val wallpaperCacheKey = if (config.fallbackMode == FallbackMode.CUSTOM_WALLPAPER && config.hasCustomWallpaper) {
                            val (savedWpX, savedWpY) = syncPreferences.getWallpaperCropOffset()
                            val wpCropX = (cropOffsetX ?: savedWpX).coerceIn(0f, 1f)
                            val wpCropY = (cropOffsetY ?: savedWpY).coerceIn(0f, 1f)
                            val wpRotation = EinkCanvasRenderer.normalizeRotationDegrees(
                                rotationDegrees ?: syncPreferences.getWallpaperRotationDegrees()
                            )
                            computeCacheKey(
                                book = book,
                                fileLastModified = fileMtime,
                                fileSize = fileLength,
                                config = config,
                                customWallpaperModified = wallpaperMtime,
                                profile = profile,
                                forceFallback = false,
                                cropOffsetX = wpCropX,
                                cropOffsetY = wpCropY,
                                progressSignature = progressSignature,
                                rotationDegrees = wpRotation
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
                                    originalWidth = profile.panelWidth,
                                    originalHeight = profile.panelHeight,
                                    isFallback = matchedWallpaperOnly
                                ),
                                writeResult = ScreensaverWriteResult.Success(
                                    filePath = fileStatus.absolutePath,
                                    fileSizeBytes = fileStatus.fileSizeBytes,
                                    writeMethod = history.lastSyncedWriteMethod ?: "CacheMatch (Skipped)",
                                    mediaStoreUri = history.lastSyncedMediaUri
                                ),
                                isSkipped = true
                            )
                        }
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
            rotationDegrees = rotationDegrees,
            includePreviews = false
        )
        val metadata = RenderedCoverMetadata(
            sourceFormat = rendered.sourceFormat,
            originalWidth = rendered.originalWidth,
            originalHeight = rendered.originalHeight,
            isFallback = rendered.isFallback
        )

        try {
            if (rendered.accessDeniedPath != null) {
                return@withContext ScreensaverSyncOutcome.Error(
                    reason = rendered.strategyDescription,
                    isPermissionError = true,
                    missingPath = rendered.accessDeniedPath
                )
            }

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
                            mediaStoreUri = history.lastSyncedMediaUri
                        ),
                        isSkipped = true
                    )
                }
            }

            when (val writeRes = screensaverWriter.write(rendered.fullBitmap)) {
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
                        writeMethod = writeRes.writeMethod,
                        mediaUri = writeRes.mediaStoreUri,
                        progressSignature = progressSig,
                        configFingerprint = computeRenderConfigFingerprint(config, profile.isColorEink),
                        sidecarCoverPath = rendered.sidecarCoverPath.takeIf { it.isNotBlank() },
                        sidecarFileLastModified = rendered.sidecarFileLastModified,
                        sidecarFileSize = rendered.sidecarFileSize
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
                        isNotOwnerError = writeRes.isNotOwnerError
                    )
                }
            }
        } finally {
            recycleDistinct(rendered.sourcePreviewBitmap, rendered.fullBitmap, rendered.previewBitmap)
            recycleDistinct(rendered.previewBitmap, rendered.fullBitmap)
            BitmapDecodeUtils.recycleSafely(rendered.fullBitmap)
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
                reason = localized.getString(R.string.error_cover_not_owner),
                isNotOwnerError = true
            )
        }
        if (existing.exists && existing.fileSizeBytes > 0L) {
            return@withContext InitialCoverResult.AlreadyExists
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
                    bookTitle = effectiveBook.title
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
            BitmapDecodeUtils.recycleSafely(starterBitmap)
        }

        when (writeRes) {
            is ScreensaverWriteResult.Success -> {
                OnyxScreensaverNotifier.notifyScreensaverUpdated(context, writeRes.filePath, register = true)
                InitialCoverResult.GeneratedStarter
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
        targetBook: ActiveBook? = null,
        activeBookResolver: ActiveBookResolver? = null
    ): HeadlessSyncResult = withContext(Dispatchers.IO) {
        if (!syncPreferences.isAppEnabled) {
            return@withContext HeadlessSyncResult.AppDisabled
        }

        if (!storageAccessor.hasStoragePermission()) {
            return@withContext HeadlessSyncResult.PermissionMissing(storageAccessor.getPermissionSummary())
        }

        val book = if (targetBook != null) {
            targetBook
        } else {
            val resolver = activeBookResolver ?: ReaderSourceRegistry.createResolver(
                context = context,
                syncPreferences = syncPreferences,
                neoReaderRepository = neoReaderRepository
            )
            val bookResult = resolver.resolveActiveBook(storageAccessor)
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
                    progressSignature = progressSig
                )
            }
            is ScreensaverSyncOutcome.Error -> {
                if (outcome.isPermissionError) {
                    HeadlessSyncResult.PermissionMissing(outcome.missingPath ?: outcome.reason)
                } else {
                    HeadlessSyncResult.Failure(
                        reason = outcome.reason,
                        isNotOwnerError = outcome.isNotOwnerError
                    )
                }
            }
        }
    }
}
