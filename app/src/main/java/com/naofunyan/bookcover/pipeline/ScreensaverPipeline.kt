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
import com.naofunyan.bookcover.preferences.HiddenBookBehavior
import com.naofunyan.bookcover.preferences.LastBookCoverSnapshot
import com.naofunyan.bookcover.preferences.MarginColor
import com.naofunyan.bookcover.preferences.OwnerInfoPosition
import com.naofunyan.bookcover.preferences.PrivacyExclusionMatcher
import com.naofunyan.bookcover.preferences.ProgressFormat
import com.naofunyan.bookcover.preferences.ProgressOverlayStyle
import com.naofunyan.bookcover.preferences.RenderConfig
import com.naofunyan.bookcover.preferences.ScaleMode
import com.naofunyan.bookcover.preferences.SyncPreferences
import com.naofunyan.bookcover.preferences.TypographicStyle
import com.naofunyan.bookcover.renderer.EinkCanvasRenderer
import com.naofunyan.bookcover.renderer.EinkImageOptimizer
import com.naofunyan.bookcover.renderer.OwnerInfoStyle
import com.naofunyan.bookcover.renderer.PlacementRect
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
import java.util.Locale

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
    val sidecarFileSize: Long = 0L,
    val coverPageIndex: Int = 0,
    val totalCoverPages: Int = 1,
    val autoDefaultCoverPageIndex: Int = 0,
    val isSmartFrontCoverDefault: Boolean = false
)

data class RenderedCoverMetadata(
    val sourceFormat: String,
    val originalWidth: Int,
    val originalHeight: Int,
    val isFallback: Boolean
)

class StartupCachedPreview internal constructor(
    internal val metadata: CachedPreviewMetadata,
    val renderedResult: RenderedScreensaverResult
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

sealed class PrivacySyncOutcome {
    data class Success(
        val renderedMetadata: RenderedCoverMetadata,
        val writeResult: ScreensaverWriteResult.Success,
        val isSkipped: Boolean = false
    ) : PrivacySyncOutcome()

    data class Error(
        val reason: String,
        val isNotOwnerError: Boolean = false,
        val isPermissionError: Boolean = false
    ) : PrivacySyncOutcome()
}

sealed class PreviousCoverRestoreOutcome {
    data class Success(
        val snapshot: LastBookCoverSnapshot,
        val writeResult: ScreensaverWriteResult.Success
    ) : PreviousCoverRestoreOutcome()

    data class Unavailable(
        val reason: String
    ) : PreviousCoverRestoreOutcome()

    data class Error(
        val reason: String,
        val isNotOwnerError: Boolean = false
    ) : PreviousCoverRestoreOutcome()
}

sealed class HeadlessSyncResult {
    data class Synced(
        val book: ActiveBook,
        val progressSignature: String? = null
    ) : HeadlessSyncResult()

    data class PrivacyActive(val wasUpdated: Boolean, val isExcludedBook: Boolean = false) : HeadlessSyncResult()
    data class ExcludedKeepPrevious(val book: ActiveBook) : HeadlessSyncResult()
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

    internal suspend fun awaitPendingPreviewCacheWrites() {
        previewCoverCache.awaitPendingWrites()
    }

    suspend fun loadLastCachedPreviewForStartup(
        storageAccessor: StorageAccessor,
        config: RenderConfig,
        profile: DeviceProfile
    ): StartupCachedPreview? = withContext(Dispatchers.IO) {
        if (config.privacyModeEnabled) return@withContext null
        val cached = previewCoverCache.loadLatest() ?: return@withContext null
        val meta = cached.metadata
        val effectiveCoverPath = meta.coverImagePath.ifBlank { meta.filePath }
        if (effectiveCoverPath.isBlank() || !storageAccessor.isPathCoveredByGrant(effectiveCoverPath)) {
            return@withContext null
        }

        val inferredSourceId = meta.bookSourceId.ifBlank {
            when {
                meta.uuid.startsWith("${ReaderSourceIds.KOREADER}:") -> ReaderSourceIds.KOREADER
                meta.uuid.startsWith("${ReaderSourceIds.LIBRERA}:") -> ReaderSourceIds.LIBRERA
                meta.uuid.startsWith("${ReaderSourceIds.READEST}:") -> ReaderSourceIds.READEST
                else -> ReaderSourceIds.NEOREADER
            }
        }
        if (!syncPreferences.isReaderSourceEnabled(inferredSourceId)) {
            return@withContext null
        }
        if (inferredSourceId != ReaderSourceIds.READEST &&
            syncPreferences.isForceFallbackCover(meta.uuid)
        ) {
            return@withContext null
        }
        if (meta.requestedCoverPageIndex != (syncPreferences.getCoverPageIndex(meta.uuid) ?: -1)) {
            return@withContext null
        }

        val inferredExt = meta.bookExtension.ifBlank { java.io.File(meta.filePath).extension }
        val syntheticBook = ActiveBook(
            uuid = meta.uuid,
            title = meta.bookTitle,
            authors = meta.bookAuthors,
            nativeAbsolutePath = meta.filePath,
            lastAccessMillis = meta.fileLastModified,
            extension = inferredExt,
            querySyntaxUsed = "StartupCache",
            sourceId = inferredSourceId,
            coverImagePath = meta.coverImagePath.ifBlank { null }
        )
        if (PrivacyExclusionMatcher.match(syntheticBook, config.privacyExclusions) != null) {
            return@withContext null
        }

        val (savedX, savedY) = syncPreferences.getCropOffset(meta.uuid)
        val savedRot = EinkCanvasRenderer.normalizeRotationDegrees(
            syncPreferences.getRotationDegrees(meta.uuid)
        )
        val result = RenderedScreensaverResult(
            fullBitmap = cached.sourcePreviewBitmap,
            previewBitmap = cached.sourcePreviewBitmap,
            sourceFormat = meta.sourceFormat,
            strategyDescription = "${meta.strategyDescription} (Startup Cache)",
            originalWidth = meta.originalWidth,
            originalHeight = meta.originalHeight,
            extractedAuthor = meta.extractedAuthor,
            isFallback = false,
            cacheKey = "",
            sourcePreviewBitmap = cached.sourcePreviewBitmap,
            sourceFileLastModified = meta.fileLastModified,
            sourceFileSize = meta.fileSize,
            cropOffsetX = savedX.coerceIn(0f, 1f),
            cropOffsetY = savedY.coerceIn(0f, 1f),
            rotationDegrees = savedRot,
            sidecarCoverPath = meta.sidecarCoverPath,
            sidecarFileLastModified = meta.sidecarFileLastModified,
            sidecarFileSize = meta.sidecarFileSize,
            coverPageIndex = meta.coverPageIndex,
            totalCoverPages = meta.totalCoverPages,
            autoDefaultCoverPageIndex = meta.autoDefaultCoverPageIndex,
            isSmartFrontCoverDefault = meta.isSmartFrontCoverDefault
        )
        prewarmPreviewCache(result, config, profile)
        StartupCachedPreview(meta, result)
    }

    suspend fun promoteStartupPreviewIfValid(
        storageAccessor: StorageAccessor,
        book: ActiveBook,
        config: RenderConfig,
        profile: DeviceProfile,
        startupPreview: StartupCachedPreview,
        cropOffsetX: Float? = null,
        cropOffsetY: Float? = null,
        rotationDegrees: Int? = null
    ): RenderedScreensaverResult? = withContext(Dispatchers.IO) {
        val sourceBitmap = startupPreview.renderedResult.sourcePreviewBitmap ?: return@withContext null
        if (sourceBitmap.isRecycled) return@withContext null
        val effectiveCoverPath = resolveEffectiveCoverPath(book)
        if (!storageAccessor.isPathCoveredByGrant(effectiveCoverPath)) return@withContext null

        val directFile = storageAccessor.resolveDirectFile(effectiveCoverPath)
        val directMtime = directFile?.lastModified()
        val directSize = directFile?.length()
        val meta = startupPreview.metadata
        val expectedCoverPageIndex = syncPreferences.getCoverPageIndex(book.uuid)
        if (!PreviewCoverCache.isMetadataMatch(
                metadata = meta,
                uuid = book.uuid,
                filePath = book.nativeAbsolutePath,
                directFileMtime = directMtime,
                directFileSize = directSize,
                coverImagePath = book.coverImagePath.orEmpty(),
                expectedCoverPageIndex = expectedCoverPageIndex
            )
        ) {
            return@withContext null
        }
        if (meta.sidecarCoverPath.isNotBlank()) {
            val stamp = storageAccessor.getDirectFileStamp(meta.sidecarCoverPath)
            if (!PreviewCoverCache.isSidecarValid(meta, stamp)) {
                return@withContext null
            }
        }

        val (savedX, savedY) = syncPreferences.getCropOffset(book.uuid)
        val effectiveCropX = (cropOffsetX ?: savedX).coerceIn(0f, 1f)
        val effectiveCropY = (cropOffsetY ?: savedY).coerceIn(0f, 1f)
        val effectiveRotation = EinkCanvasRenderer.normalizeRotationDegrees(
            rotationDegrees ?: syncPreferences.getRotationDegrees(book.uuid)
        )
        val fileMtime = directMtime ?: meta.fileLastModified
        val fileLength = if (directSize != null && directSize > 0L) directSize else meta.fileSize
        val wallpaperMtime = syncPreferences.getCustomWallpaperLastModified()
        val effectiveLang = AppLocalization.resolveEffectiveLanguageCode(syncPreferences.selectedLanguageCode)
        val progressSignature = computeProgressSignature(book.readingProgress, config, effectiveLang)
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
            sidecarCoverPath = meta.sidecarCoverPath,
            sidecarLastModified = meta.sidecarFileLastModified,
            sidecarSize = meta.sidecarFileSize,
            coverPageIndex = expectedCoverPageIndex
        )
        val promoted = RenderedScreensaverResult(
            fullBitmap = sourceBitmap,
            previewBitmap = sourceBitmap,
            sourceFormat = meta.sourceFormat,
            strategyDescription = "${meta.strategyDescription} (Cached)",
            originalWidth = meta.originalWidth,
            originalHeight = meta.originalHeight,
            extractedAuthor = meta.extractedAuthor,
            isFallback = false,
            cacheKey = cacheKey,
            sourcePreviewBitmap = sourceBitmap,
            sourceFileLastModified = fileMtime,
            sourceFileSize = fileLength,
            cropOffsetX = effectiveCropX,
            cropOffsetY = effectiveCropY,
            rotationDegrees = effectiveRotation,
            sidecarCoverPath = meta.sidecarCoverPath,
            sidecarFileLastModified = meta.sidecarFileLastModified,
            sidecarFileSize = meta.sidecarFileSize,
            coverPageIndex = meta.coverPageIndex,
            totalCoverPages = meta.totalCoverPages,
            autoDefaultCoverPageIndex = meta.autoDefaultCoverPageIndex,
            isSmartFrontCoverDefault = meta.isSmartFrontCoverDefault
        )
        prewarmPreviewCache(promoted, config, profile)
        promoted
    }

    companion object {
        const val PREVIEW_LONG_EDGE_PX = 700
        const val PRIVACY_MODE_SYNC_UUID = "__bookcover_privacy_mode__"

        /**
         * Returns an 8-hex-char SHA-256 prefix for sanitized owner info text so cache keys
         * and config fingerprints invalidate reliably without leaking raw PII.
         */
        fun hashOwnerInfo(text: String): String {
            val sanitized = SyncPreferences.sanitizeOwnerInfoText(text)
            if (sanitized.isEmpty()) return ""
            val bytes = MessageDigest.getInstance("SHA-256")
                .digest(sanitized.toByteArray(Charsets.UTF_8))
            return bytes.take(4).joinToString("") { "%02x".format(Locale.US, it) }
        }

        /**
         * Pure signature string capturing the active progress overlay configuration and value.
         * Returns empty string when the overlay is disabled or the book has no saved progress.
         */
        fun computeProgressSignature(
            progress: ReadingProgress?,
            config: RenderConfig,
            languageCode: String = "EN"
        ): String {
            if (!config.showProgressOverlay || progress == null) return ""
            val pos = config.effectiveProgressPosition()
            return when {
                config.progressOverlayStyle == ProgressOverlayStyle.EDGE_BAR ->
                    "${config.progressOverlayStyle.name}:${pos.name}:${progress.currentPage}/${progress.totalPages}"
                progress.isComplete ->
                    "${config.progressOverlayStyle.name}:${pos.name}:COMPLETE:${languageCode.uppercase(Locale.ROOT)}"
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
            append(if (config.einkEnhancementEnabled) "eink=1:v4|panel=" else "eink=0:v4|panel=")
            append(if (isColorEink) "color" else "bw").append('|')
            append(if (config.showProgressOverlay) 1 else 0).append('|')
            append(config.progressOverlayStyle.name).append('|')
            append(config.progressFormat.name).append('|')
            append(config.effectiveProgressPosition().name)
            append(if (config.privacyModeEnabled) "|privacy=1" else "|privacy=0")
            append("|exBeh=").append(config.privacyExclusions.hiddenBookBehavior.name)
            append("|exFmt=").append(
                config.privacyExclusions.ignoredFormats.map { it.name }.sorted().joinToString(",")
            )
            append("|exDir=").append(
                config.privacyExclusions.ignoredFolders
                    .map { it.lowercase(Locale.ROOT) }
                    .sorted()
                    .joinToString(";")
            )
            append("|exBook=").append(
                config.privacyExclusions.hiddenBooks.map { it.stableKey }.sorted().joinToString(",")
            )
            if (config.hasOwnerInfo) {
                append("|own=").append(hashOwnerInfo(config.ownerInfoText))
                    .append(':').append(config.ownerInfoPosition.name)
            }
            if (config.typographicStyle != TypographicStyle.CLASSIC) {
                append("|typo=").append(config.typographicStyle.name)
            }
        }

        /**
         * Extends [computeRenderConfigFingerprint] with per-book cover overrides
         * so [com.naofunyan.bookcover.service.AutoSyncRuntime] detects page or forced-fallback
         * changes in O(1) without directory scans.
         */
        fun computeBookConfigFingerprint(
            config: RenderConfig,
            isColorEink: Boolean,
            coverPageIndex: Int? = null,
            forceFallbackForBook: Boolean = false
        ): String = buildString {
            append(computeRenderConfigFingerprint(config, isColorEink))
            if (forceFallbackForBook) {
                append("|forceFb=1")
            } else if (coverPageIndex != null) {
                append("|page=").append(coverPageIndex)
            }
        }

        /**
         * Pure SHA-256 cache key for Privacy Mode standby output (Custom Fallback Image or
         * Editorial Minimal Standby). Ignores book UUID/path/progress and E-Ink enhancement.
         */
        fun computePrivacyCacheKey(
            config: RenderConfig,
            customWallpaperModified: Long,
            profile: DeviceProfile,
            cropOffsetX: Float = 0.5f,
            cropOffsetY: Float = 0.5f,
            rotationDegrees: Int = 0
        ): String {
            val useWallpaper = config.fallbackMode == FallbackMode.CUSTOM_WALLPAPER && config.hasCustomWallpaper
            val effectiveMargin = if (useWallpaper) {
                config.fallbackMarginColor
            } else {
                config.effectiveTypographicMarginColor()
            }
            val effectiveCropX = if (useWallpaper) cropOffsetX.coerceIn(0f, 1f) else 0.5f
            val effectiveCropY = if (useWallpaper) cropOffsetY.coerceIn(0f, 1f) else 0.5f
            val effectiveRotation = if (useWallpaper) {
                EinkCanvasRenderer.normalizeRotationDegrees(rotationDegrees)
            } else {
                0
            }
            val raw = buildString {
                append(PRIVACY_MODE_SYNC_UUID).append('|')
                append(config.fallbackMode.name).append('|')
                append(if (config.hasCustomWallpaper) 1 else 0).append('|')
                append(config.customWallpaperRevision).append('|')
                append(customWallpaperModified).append('|')
                append(config.fallbackScaleMode.name).append('|')
                append(effectiveMargin.name).append('|')
                append(config.fallbackCanvasOrientation.name).append('|')
                append(profile.panelWidth).append('x').append(profile.panelHeight).append('|')
                append(effectiveCropX).append(',').append(effectiveCropY).append('|')
                append("rot=").append(effectiveRotation)
                if (!useWallpaper) append("|tpl=3")
                if (config.hasOwnerInfo) {
                    append("|own=").append(hashOwnerInfo(config.ownerInfoText))
                        .append(':').append(config.ownerInfoPosition.name)
                }
            }
            val md = MessageDigest.getInstance("SHA-256")
            val bytes = md.digest(raw.toByteArray(Charsets.UTF_8))
            return bytes.joinToString("") { "%02x".format(it) }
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
            sidecarSize: Long = 0L,
            ownerInfoHash: String = "",
            ownerInfoPosition: OwnerInfoPosition = OwnerInfoPosition.BOTTOM,
            typographicStyle: TypographicStyle = TypographicStyle.CLASSIC,
            coverPageIndex: Int? = null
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
                    append("|eink=1:v4|panel=").append(if (isColorEink) "color" else "bw")
                } else {
                    append("|eink=0:v4")
                }
                if (sidecarCoverPath.isNotBlank()) {
                    append("|sidecar=").append(sidecarCoverPath)
                        .append(':').append(sidecarLastModified)
                        .append(':').append(sidecarSize)
                }
                if (ownerInfoHash.isNotBlank()) {
                    append("|own=").append(ownerInfoHash)
                        .append(':').append(ownerInfoPosition.name)
                }
                if (typographicStyle != TypographicStyle.CLASSIC) {
                    append("|typo=").append(typographicStyle.name)
                }
                if (!forceFallback && coverPageIndex != null) {
                    append("|page=").append(coverPageIndex)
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
            sidecarSize: Long = 0L,
            coverPageIndex: Int? = null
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
            sidecarSize = sidecarSize,
            ownerInfoHash = hashOwnerInfo(config.ownerInfoText),
            ownerInfoPosition = config.ownerInfoPosition,
            typographicStyle = config.typographicStyle,
            coverPageIndex = coverPageIndex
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
        knownFallbackAuthor: String? = null,
        coverPageIndex: Int? = null
    ): RenderedScreensaverResult = withContext(Dispatchers.IO) {
        val effectiveCoverPath = resolveEffectiveCoverPath(book)
        val effectiveCoverPageIndex = if (forceFallback) {
            null
        } else {
            coverPageIndex ?: syncPreferences.getCoverPageIndex(book.uuid)
        }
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
                sidecarStampLookup = { path -> storageAccessor.getDirectFileStamp(path) },
                expectedCoverPageIndex = effectiveCoverPageIndex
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
                val effectiveLang = AppLocalization.resolveEffectiveLanguageCode(syncPreferences.selectedLanguageCode)
                val progressSignature = computeProgressSignature(book.readingProgress, config, effectiveLang)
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
                    sidecarSize = cached.metadata.sidecarFileSize,
                    coverPageIndex = effectiveCoverPageIndex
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
                    sidecarFileSize = cached.metadata.sidecarFileSize,
                    coverPageIndex = cached.metadata.coverPageIndex,
                    totalCoverPages = cached.metadata.totalCoverPages,
                    autoDefaultCoverPageIndex = cached.metadata.autoDefaultCoverPageIndex,
                    isSmartFrontCoverDefault = cached.metadata.isSmartFrontCoverDefault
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
            knownFallbackAuthor = knownFallbackAuthor,
            coverPageIndex = effectiveCoverPageIndex
        )

        if (!forceFallback) {
            if (!rendered.isFallback && rendered.accessDeniedPath == null && rendered.sourcePreviewBitmap != null) {
                previewCoverCache.saveAsync(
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
                        sidecarFileSize = rendered.sidecarFileSize,
                        bookTitle = book.title,
                        bookAuthors = book.authors,
                        bookExtension = book.extension,
                        bookSourceId = book.sourceId,
                        requestedCoverPageIndex = effectiveCoverPageIndex ?: -1,
                        coverPageIndex = rendered.coverPageIndex,
                        totalCoverPages = rendered.totalCoverPages,
                        autoDefaultCoverPageIndex = rendered.autoDefaultCoverPageIndex,
                        isSmartFrontCoverDefault = rendered.isSmartFrontCoverDefault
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

    /**
     * Renders Privacy Mode preview without requiring an active book or storage permission.
     * Returns sourcePreviewBitmap = null for Editorial Minimal Standby so PreviewCanvasBox
     * renders the frame edge-to-edge without double framing or applying ScaleMode/blur.
     */
    suspend fun renderPrivacyForPreview(
        config: RenderConfig,
        profile: DeviceProfile,
        cropOffsetX: Float? = null,
        cropOffsetY: Float? = null,
        rotationDegrees: Int? = null
    ): RenderedScreensaverResult = withContext(Dispatchers.IO) {
        val rendered = renderPrivacyInternal(
            config = config,
            profile = profile,
            cropOffsetX = cropOffsetX,
            cropOffsetY = cropOffsetY,
            rotationDegrees = rotationDegrees,
            includePreviews = true,
            previewOnly = true
        )
        if (rendered.sourceFormat == "CUSTOM_WALLPAPER" && rendered.sourcePreviewBitmap != null) {
            val sourcePreview = rendered.sourcePreviewBitmap
            if (!sourcePreview.isRecycled) {
                val (canvasW, canvasH) = EinkCanvasRenderer.resolveCanvasDimensions(
                    panelWidth = profile.panelWidth,
                    panelHeight = profile.panelHeight,
                    canvasOrientation = config.fallbackCanvasOrientation,
                    srcWidth = rendered.originalWidth,
                    srcHeight = rendered.originalHeight,
                    rotationDegrees = rendered.rotationDegrees
                )
                val placement = EinkCanvasRenderer.computeDestinationRect(
                    srcWidth = sourcePreview.width,
                    srcHeight = sourcePreview.height,
                    dstWidth = canvasW,
                    dstHeight = canvasH,
                    scaleMode = config.fallbackScaleMode,
                    rotationDegrees = rendered.rotationDegrees
                )
                val samplingEdges = EinkImageOptimizer.resolveTouchingSourceEdges(
                    placement = placement,
                    canvasWidth = canvasW,
                    canvasHeight = canvasH,
                    scaleMode = config.fallbackScaleMode,
                    rotationDegrees = rendered.rotationDegrees
                )
                PreviewRenderCache.getOrPrepare(
                    sourceBitmap = sourcePreview,
                    isColorEink = profile.isColorEink,
                    applyEnhancement = false,
                    marginColor = config.fallbackMarginColor,
                    scaleMode = config.fallbackScaleMode,
                    samplingEdges = samplingEdges
                )
            }
        }
        rendered
    }

    private fun renderPrivacyInternal(
        config: RenderConfig,
        profile: DeviceProfile,
        cropOffsetX: Float?,
        cropOffsetY: Float?,
        rotationDegrees: Int?,
        includePreviews: Boolean,
        previewOnly: Boolean
    ): RenderedScreensaverResult {
        val wallpaperMtime = syncPreferences.getCustomWallpaperLastModified()
        val (savedWpX, savedWpY) = syncPreferences.getWallpaperCropOffset()
        val wallpaperCropX = (cropOffsetX ?: savedWpX).coerceIn(0f, 1f)
        val wallpaperCropY = (cropOffsetY ?: savedWpY).coerceIn(0f, 1f)
        val wallpaperRotation = EinkCanvasRenderer.normalizeRotationDegrees(
            rotationDegrees ?: syncPreferences.getWallpaperRotationDegrees()
        )

        if (config.fallbackMode == FallbackMode.CUSTOM_WALLPAPER && config.hasCustomWallpaper) {
            val wallpaperFile = syncPreferences.getWallpaperFile()
            if (wallpaperFile.exists() && wallpaperFile.length() > 0L) {
                val decodedWallpaper = BitmapDecodeUtils.decodeSampledBitmap(
                    openStream = { FileInputStream(wallpaperFile) },
                    reqWidth = profile.panelWidth,
                    reqHeight = profile.panelHeight
                )
                if (decodedWallpaper != null) {
                    val cacheKey = computePrivacyCacheKey(
                        config = config,
                        customWallpaperModified = wallpaperMtime,
                        profile = profile,
                        cropOffsetX = wallpaperCropX,
                        cropOffsetY = wallpaperCropY,
                        rotationDegrees = wallpaperRotation
                    )
                    val sourceBitmap = decodedWallpaper.bitmap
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
                                canvasOrientation = config.fallbackCanvasOrientation,
                                srcWidth = decodedWallpaper.originalWidth,
                                srcHeight = decodedWallpaper.originalHeight,
                                rotationDegrees = wallpaperRotation
                            )
                            val renderedFull = EinkCanvasRenderer.renderCover(
                                sourceBitmap = sourceBitmap,
                                panelWidth = canvasW,
                                panelHeight = canvasH,
                                scaleMode = config.fallbackScaleMode,
                                marginColor = config.fallbackMarginColor,
                                cropOffsetX = wallpaperCropX,
                                cropOffsetY = wallpaperCropY,
                                rotationDegrees = wallpaperRotation,
                                isColorEink = profile.isColorEink,
                                einkEnhancementEnabled = false
                            )
                            fullBitmap = renderedFull
                            maybeApplyOwnerInfoOverlay(
                                bitmap = renderedFull,
                                config = config,
                                style = OwnerInfoStyle.PILL,
                                isDarkBackground = false,
                                progressBounds = null,
                                frameInsetFraction = 0f
                            )
                            preview = if (includePreviews) createPreviewBitmap(renderedFull) else renderedFull
                        }
                        val result = RenderedScreensaverResult(
                            fullBitmap = fullBitmap,
                            previewBitmap = preview,
                            sourceFormat = "CUSTOM_WALLPAPER",
                            strategyDescription = "Privacy Custom Wallpaper (${wallpaperFile.name})",
                            originalWidth = decodedWallpaper.originalWidth,
                            originalHeight = decodedWallpaper.originalHeight,
                            extractedAuthor = null,
                            isFallback = true,
                            cacheKey = cacheKey,
                            sourcePreviewBitmap = sourcePreview,
                            cropOffsetX = wallpaperCropX,
                            cropOffsetY = wallpaperCropY,
                            rotationDegrees = wallpaperRotation
                        )
                        handedOff = true
                        return result
                    } catch (t: Throwable) {
                        recycleDistinct(preview, fullBitmap, sourcePreview, sourceBitmap)
                        recycleDistinct(fullBitmap, sourcePreview, sourceBitmap)
                        recycleDistinct(sourcePreview, sourceBitmap)
                        throw t
                    } finally {
                        if (!handedOff || (fullBitmap !== sourceBitmap &&
                                preview !== sourceBitmap &&
                                sourcePreview !== sourceBitmap)
                        ) {
                            BitmapDecodeUtils.recycleSafely(sourceBitmap)
                        }
                    }
                }
            }
        }

        val localized = AppLocalization.localizedContext(context)
        val (regularTf, _, _) = EinkCanvasRenderer.loadTypographicTypefaces(context)
        val (standbyW, standbyH) = EinkCanvasRenderer.resolveCanvasDimensions(
            panelWidth = profile.panelWidth,
            panelHeight = profile.panelHeight,
            canvasOrientation = config.fallbackCanvasOrientation
        )
        val standbyCacheKey = computePrivacyCacheKey(
            config = config,
            customWallpaperModified = wallpaperMtime,
            profile = profile
        )
        var fullBitmap: Bitmap? = null
        var preview: Bitmap? = null
        try {
            val renderedFull = EinkCanvasRenderer.renderPrivacyStandbyCover(
                panelWidth = standbyW,
                panelHeight = standbyH,
                marginColor = config.effectiveTypographicMarginColor(),
                regularTypeface = regularTf,
                footerLabel = localized.getString(R.string.renderer_standby_label)
            )
            fullBitmap = renderedFull
            if (!previewOnly) {
                maybeApplyOwnerInfoOverlay(
                    bitmap = renderedFull,
                    config = config,
                    style = OwnerInfoStyle.EDITORIAL_BORDERLESS,
                    isDarkBackground = config.effectiveTypographicMarginColor() == MarginColor.BLACK,
                    progressBounds = null,
                    frameInsetFraction = EinkCanvasRenderer.FLYLEAF_INNER_MARGIN_FRACTION,
                    regularTypeface = regularTf
                )
            }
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
            return RenderedScreensaverResult(
                fullBitmap = returnedFull,
                previewBitmap = previewBmp,
                sourceFormat = "PRIVACY_STANDBY",
                strategyDescription = "Privacy Minimal Standby",
                originalWidth = standbyW,
                originalHeight = standbyH,
                extractedAuthor = null,
                isFallback = true,
                cacheKey = standbyCacheKey,
                sourcePreviewBitmap = null,
                cropOffsetX = 0.5f,
                cropOffsetY = 0.5f,
                rotationDegrees = 0
            )
        } catch (t: Throwable) {
            recycleDistinct(preview, fullBitmap)
            BitmapDecodeUtils.recycleSafely(fullBitmap)
            throw t
        }
    }

    /**
     * Renders and writes the Privacy Mode standby cover (Custom Fallback Image or Editorial
     * Minimal Standby) with zero reading progress overlay and zero E-Ink enhancement.
     */
    suspend fun syncPrivacyCover(
        config: RenderConfig,
        profile: DeviceProfile,
        skipIfAlreadyInSync: Boolean = false,
        cropOffsetX: Float? = null,
        cropOffsetY: Float? = null,
        rotationDegrees: Int? = null,
        triggerSource: String = "Manual In-App"
    ): PrivacySyncOutcome = withContext(Dispatchers.IO) {
        val syncStartWallMs = System.currentTimeMillis()
        val syncStartCpuMs = android.os.Process.getElapsedCpuTime()

        if (skipIfAlreadyInSync) {
            val history = syncPreferences.loadSyncHistory()
            val fileStatus = screensaverWriter.inspectExistingScreensaverFile()
            if (history.lastSyncedBookUuid == PRIVACY_MODE_SYNC_UUID &&
                fileStatus.exists &&
                fileStatus.fileSizeBytes > 0L
            ) {
                val wallpaperMtime = syncPreferences.getCustomWallpaperLastModified()
                val (savedWpX, savedWpY) = syncPreferences.getWallpaperCropOffset()
                val effectiveCropX = (cropOffsetX ?: savedWpX).coerceIn(0f, 1f)
                val effectiveCropY = (cropOffsetY ?: savedWpY).coerceIn(0f, 1f)
                val effectiveRotation = EinkCanvasRenderer.normalizeRotationDegrees(
                    rotationDegrees ?: syncPreferences.getWallpaperRotationDegrees()
                )
                val expectedKey = computePrivacyCacheKey(
                    config = config,
                    customWallpaperModified = wallpaperMtime,
                    profile = profile,
                    cropOffsetX = effectiveCropX,
                    cropOffsetY = effectiveCropY,
                    rotationDegrees = effectiveRotation
                )
                if (history.lastSyncedCacheKey == expectedKey) {
                    BatterySessionMonitor.recordSyncExecution(
                        context = context,
                        elapsedMs = 0L,
                        cpuDeltaMs = android.os.Process.getElapsedCpuTime() - syncStartCpuMs,
                        isSkipped = true
                    )
                    return@withContext PrivacySyncOutcome.Success(
                        renderedMetadata = RenderedCoverMetadata(
                            sourceFormat = "CACHED",
                            originalWidth = profile.panelWidth,
                            originalHeight = profile.panelHeight,
                            isFallback = true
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

        val rendered = renderPrivacyInternal(
            config = config,
            profile = profile,
            cropOffsetX = cropOffsetX,
            cropOffsetY = cropOffsetY,
            rotationDegrees = rotationDegrees,
            includePreviews = false,
            previewOnly = false
        )
        val metadata = RenderedCoverMetadata(
            sourceFormat = rendered.sourceFormat,
            originalWidth = rendered.originalWidth,
            originalHeight = rendered.originalHeight,
            isFallback = true
        )

        try {
            if (skipIfAlreadyInSync) {
                val history = syncPreferences.loadSyncHistory()
                val fileStatus = screensaverWriter.inspectExistingScreensaverFile()
                if (history.lastSyncedBookUuid == PRIVACY_MODE_SYNC_UUID &&
                    history.lastSyncedCacheKey == rendered.cacheKey &&
                    fileStatus.exists &&
                    fileStatus.fileSizeBytes > 0L
                ) {
                    BatterySessionMonitor.recordSyncExecution(
                        context = context,
                        elapsedMs = 0L,
                        cpuDeltaMs = android.os.Process.getElapsedCpuTime() - syncStartCpuMs,
                        isSkipped = true
                    )
                    return@withContext PrivacySyncOutcome.Success(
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

            capturePreviousBookSnapshotIfMissing()
            when (val writeRes = screensaverWriter.write(rendered.fullBitmap)) {
                is ScreensaverWriteResult.Success -> {
                    val shouldNotifyOnyx = triggerSource != "Settings Update"
                    val shouldRegister = triggerSource.startsWith("Manual") ||
                        triggerSource == "Quick Settings Tile" ||
                        triggerSource == "Privacy Mode Tile" ||
                        triggerSource == "NaviBall" ||
                        triggerSource == "Onboarding Initial" ||
                        triggerSource == "Auto-Sync (Boot)"
                    if (shouldNotifyOnyx) {
                        OnyxScreensaverNotifier.notifyScreensaverUpdated(context, writeRes.filePath, register = shouldRegister)
                    }
                    val localized = AppLocalization.localizedContext(context)
                    syncPreferences.recordSuccessfulSync(
                        uuid = PRIVACY_MODE_SYNC_UUID,
                        title = localized.getString(R.string.privacy_mode_title),
                        cacheKey = rendered.cacheKey,
                        timestampMillis = System.currentTimeMillis(),
                        writeMethod = writeRes.writeMethod,
                        mediaUri = writeRes.mediaStoreUri,
                        progressSignature = null,
                        configFingerprint = computeRenderConfigFingerprint(config, profile.isColorEink),
                        sidecarCoverPath = null,
                        sidecarFileLastModified = 0L,
                        sidecarFileSize = 0L
                    )
                    BatterySessionMonitor.recordSyncExecution(
                        context = context,
                        elapsedMs = System.currentTimeMillis() - syncStartWallMs,
                        cpuDeltaMs = android.os.Process.getElapsedCpuTime() - syncStartCpuMs,
                        isSkipped = false
                    )
                    PrivacySyncOutcome.Success(
                        renderedMetadata = metadata,
                        writeResult = writeRes,
                        isSkipped = false
                    )
                }
                is ScreensaverWriteResult.Error -> {
                    PrivacySyncOutcome.Error(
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

    private fun capturePreviousBookSnapshotIfMissing() {
        try {
            val history = syncPreferences.loadSyncHistory()
            val prevUuid = history.lastSyncedBookUuid?.takeIf { it.isNotBlank() } ?: return
            if (prevUuid == PRIVACY_MODE_SYNC_UUID) return
            val existing = syncPreferences.loadLastBookCoverSnapshot()
            if (existing != null && existing.uuid == prevUuid) return
            val stream = screensaverWriter.openExistingScreensaverInputStream(history.lastSyncedMediaUri) ?: return
            val snapshot = LastBookCoverSnapshot(
                uuid = prevUuid,
                title = history.lastSyncedBookTitle.orEmpty(),
                cacheKey = history.lastSyncedCacheKey.orEmpty(),
                progressSignature = history.lastSyncedProgressSignature,
                configFingerprint = history.lastSyncedConfigFingerprint,
                sidecarCoverPath = history.lastSyncedSidecarPath,
                sidecarFileLastModified = history.lastSyncedSidecarLastModified,
                sidecarFileSize = history.lastSyncedSidecarSize
            )
            stream.use { input ->
                syncPreferences.saveLastBookCoverSnapshot(snapshot) { out ->
                    input.copyTo(out)
                    true
                }
            }
        } catch (_: Exception) {
            // Best-effort capture; never block Privacy Cover from writing.
        }
    }

    suspend fun restorePreviousBookCover(
        config: RenderConfig,
        currentBook: ActiveBook?,
        triggerSource: String = "Settings Update"
    ): PreviousCoverRestoreOutcome = withContext(Dispatchers.IO) {
        val candidates = syncPreferences.loadBookCoverSnapshots()
        if (candidates.isEmpty()) {
            return@withContext PreviousCoverRestoreOutcome.Unavailable("No saved previous cover")
        }
        val selected = candidates.firstOrNull { (snapshot, snapshotFile) ->
            if (!snapshotFile.exists() || snapshotFile.length() <= 0L) return@firstOrNull false
            if (currentBook != null && snapshot.uuid == currentBook.uuid) return@firstOrNull false
            val syntheticBook = ActiveBook(
                uuid = snapshot.uuid,
                title = snapshot.title,
                authors = "",
                nativeAbsolutePath = snapshot.bookPath,
                lastAccessMillis = 0L,
                extension = snapshot.extension,
                querySyntaxUsed = "Snapshot"
            )
            PrivacyExclusionMatcher.match(syntheticBook, config.privacyExclusions) == null
        } ?: return@withContext PreviousCoverRestoreOutcome.Unavailable("No eligible non-excluded previous cover")

        val (snapshot, snapshotFile) = selected
        when (val writeRes = screensaverWriter.writePngFile(snapshotFile)) {
            is ScreensaverWriteResult.Success -> {
                val shouldNotifyOnyx = triggerSource != "Settings Update"
                val shouldRegister = triggerSource.startsWith("Manual") ||
                    triggerSource == "Quick Settings Tile" ||
                    triggerSource == "NaviBall" ||
                    triggerSource == "Onboarding Initial" ||
                    triggerSource == "Auto-Sync (Boot)"
                if (shouldNotifyOnyx) {
                    OnyxScreensaverNotifier.notifyScreensaverUpdated(context, writeRes.filePath, register = shouldRegister)
                }
                syncPreferences.recordSuccessfulSync(
                    uuid = snapshot.uuid,
                    title = snapshot.title,
                    cacheKey = snapshot.cacheKey,
                    timestampMillis = System.currentTimeMillis(),
                    writeMethod = writeRes.writeMethod,
                    mediaUri = writeRes.mediaStoreUri,
                    progressSignature = snapshot.progressSignature,
                    configFingerprint = snapshot.configFingerprint,
                    sidecarCoverPath = snapshot.sidecarCoverPath,
                    sidecarFileLastModified = snapshot.sidecarFileLastModified,
                    sidecarFileSize = snapshot.sidecarFileSize
                )
                PreviousCoverRestoreOutcome.Success(snapshot = snapshot, writeResult = writeRes)
            }
            is ScreensaverWriteResult.Error -> {
                PreviousCoverRestoreOutcome.Error(
                    reason = writeRes.reason,
                    isNotOwnerError = writeRes.isNotOwnerError
                )
            }
        }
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
        sidecarFileSize: Long = 0L,
        coverPageIndex: Int = 0,
        totalCoverPages: Int = 1,
        autoDefaultCoverPageIndex: Int = 0,
        isSmartFrontCoverDefault: Boolean = false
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
                val progressBounds = maybeApplyProgressOverlay(renderedFull, book, config, includeOverlay)
                maybeApplyOwnerInfoOverlay(
                    bitmap = renderedFull,
                    config = config,
                    style = OwnerInfoStyle.PILL,
                    isDarkBackground = false,
                    progressBounds = progressBounds,
                    progressHasShadow = progressBounds != null &&
                        config.progressOverlayStyle == ProgressOverlayStyle.CORNER_PILL,
                    frameInsetFraction = 0f
                )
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
                sidecarFileSize = sidecarFileSize,
                coverPageIndex = coverPageIndex,
                totalCoverPages = totalCoverPages,
                autoDefaultCoverPageIndex = autoDefaultCoverPageIndex,
                isSmartFrontCoverDefault = isSmartFrontCoverDefault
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
        knownFallbackAuthor: String? = null,
        coverPageIndex: Int? = null
    ): RenderedScreensaverResult = withContext(Dispatchers.IO) {
        val effectiveCoverPageIndex = if (forceFallback) {
            null
        } else {
            coverPageIndex ?: syncPreferences.getCoverPageIndex(book.uuid)
        }
        val isCustomWallpaperFallback = forceFallback &&
            config.fallbackMode == FallbackMode.CUSTOM_WALLPAPER &&
            config.hasCustomWallpaper
        val isForcedTypographicFallback = forceFallback && !isCustomWallpaperFallback

        val effectiveCropX: Float
        val effectiveCropY: Float
        val effectiveRotation: Int
        if (isForcedTypographicFallback) {
            effectiveCropX = 0.5f
            effectiveCropY = 0.5f
            effectiveRotation = 0
        } else {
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
            effectiveCropX = (cropOffsetX ?: savedX).coerceIn(0f, 1f)
            effectiveCropY = (cropOffsetY ?: savedY).coerceIn(0f, 1f)
            effectiveRotation = EinkCanvasRenderer.normalizeRotationDegrees(rotationDegrees ?: savedRotation)
        }

        val effectiveCoverPath = resolveEffectiveCoverPath(book)
        val bookFile = storageAccessor.resolveDirectFile(effectiveCoverPath)
        val fileMtime = bookFile?.lastModified() ?: 0L
        val fileLength = bookFile?.length() ?: 0L
        val wallpaperMtime = syncPreferences.getCustomWallpaperLastModified()
        val effectiveLang = AppLocalization.resolveEffectiveLanguageCode(syncPreferences.selectedLanguageCode)
        val progressSignature = computeProgressSignature(book.readingProgress, config, effectiveLang)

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
            rotationDegrees = effectiveRotation,
            coverPageIndex = effectiveCoverPageIndex
        )

        // If not forcing fallback, attempt cover extraction
        val extractionResult = if (!forceFallback) {
            coverExtractor.extractCover(
                storageAccessor = storageAccessor,
                book = book,
                reqWidth = profile.panelWidth,
                reqHeight = profile.panelHeight,
                scaleMode = config.scaleMode,
                coverPageIndex = effectiveCoverPageIndex
            )
        } else {
            val fallbackAuthor = knownFallbackAuthor?.ifBlank { null }
                ?: if (book.authors.isBlank() && isForcedTypographicFallback) {
                    coverExtractor.extractAuthorOnly(storageAccessor, book)
                } else {
                    null
                }
            CoverExtractionResult.NoCoverFound(
                reason = "User requested preview of fallback mode",
                extractedAuthor = fallbackAuthor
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
                        sidecarSize = extractionResult.sidecarFileSize,
                        coverPageIndex = effectiveCoverPageIndex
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
                    sidecarFileSize = extractionResult.sidecarFileSize,
                    coverPageIndex = extractionResult.coverPageIndex,
                    totalCoverPages = extractionResult.totalCoverPages,
                    autoDefaultCoverPageIndex = extractionResult.autoDefaultCoverPageIndex,
                    isSmartFrontCoverDefault = extractionResult.isSmartFrontCoverDefault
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
                                rotationDegrees = wallpaperRotation,
                                coverPageIndex = effectiveCoverPageIndex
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
                val standbyFallback = localized.getString(R.string.renderer_standby_label)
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
                        ReaderSourceIds.READEST -> "READEST"
                        else -> "NEOREADER"
                    }
                    val hasReadingProgress = book.readingProgress != null
                    val hideTypoFooter = EinkCanvasRenderer.shouldHideTypographicFooter(config, hasReadingProgress)
                    val reserveTopTypoInset = EinkCanvasRenderer.shouldReserveTopTypographicInset(config, hasReadingProgress)
                    val ownerInsets = EinkCanvasRenderer.typographicOwnerInfoInsets(config.typographicStyle)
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
                        footerLabel = if (hideTypoFooter) {
                            ""
                        } else {
                            localized.getString(R.string.renderer_typo_footer, readerFooterName)
                        },
                        style = config.typographicStyle,
                        reserveTopInset = reserveTopTypoInset
                    )
                    fullBitmap = renderedFull
                    val progressBounds = maybeApplyProgressOverlay(
                        bitmap = renderedFull,
                        book = book,
                        config = config,
                        includeOverlay = includeOverlay,
                        boldTypeface = boldTf,
                        safeLeftInsetFraction = ownerInsets.safeLeftInsetFraction
                    )
                    if (!previewOnly) {
                        maybeApplyOwnerInfoOverlay(
                            bitmap = renderedFull,
                            config = config,
                            style = OwnerInfoStyle.EDITORIAL_BORDERLESS,
                            isDarkBackground = config.effectiveTypographicMarginColor() == MarginColor.BLACK,
                            progressBounds = progressBounds,
                            progressHasShadow = progressBounds != null &&
                                config.progressOverlayStyle == ProgressOverlayStyle.CORNER_PILL,
                            frameInsetFraction = ownerInsets.frameInsetFraction,
                            safeLeftInsetFraction = ownerInsets.safeLeftInsetFraction,
                            horizontalInsetFraction = ownerInsets.horizontalInsetFraction,
                            preferStartAlign = ownerInsets.preferStartAlign,
                            regularTypeface = regularTf
                        )
                    }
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
        boldTypeface: android.graphics.Typeface? = null,
        safeLeftInsetFraction: Float = 0f
    ): PlacementRect? {
        if (!includeOverlay || !config.showProgressOverlay) return null
        val progress = book.readingProgress ?: return null
        val resolvedBold = when {
            boldTypeface != null -> boldTypeface
            config.progressOverlayStyle == ProgressOverlayStyle.EDGE_BAR -> null
            else -> EinkCanvasRenderer.loadTypographicTypefaces(context).second
        }
        val completeLabel = if (progress.isComplete) {
            AppLocalization.localizedContext(context).getString(R.string.progress_complete_label)
        } else {
            "COMPLETE"
        }
        return EinkCanvasRenderer.renderProgressOverlay(
            bitmap = bitmap,
            progress = progress,
            style = config.progressOverlayStyle,
            format = config.progressFormat,
            position = config.effectiveProgressPosition(),
            boldTypeface = resolvedBold,
            completeLabel = completeLabel,
            safeLeftInsetFraction = safeLeftInsetFraction
        )
    }

    private fun maybeApplyOwnerInfoOverlay(
        bitmap: Bitmap,
        config: RenderConfig,
        style: OwnerInfoStyle,
        isDarkBackground: Boolean,
        progressBounds: PlacementRect?,
        frameInsetFraction: Float,
        progressHasShadow: Boolean = false,
        safeLeftInsetFraction: Float = 0f,
        horizontalInsetFraction: Float = 0f,
        preferStartAlign: Boolean = false,
        regularTypeface: android.graphics.Typeface? = null
    ) {
        if (!config.hasOwnerInfo) return
        val resolvedRegular = regularTypeface ?: EinkCanvasRenderer.loadTypographicTypefaces(context).first
        EinkCanvasRenderer.renderOwnerInfoOverlay(
            bitmap = bitmap,
            text = config.ownerInfoText,
            position = config.ownerInfoPosition,
            style = style,
            isDarkBackground = isDarkBackground,
            progressStyle = if (progressBounds != null) config.progressOverlayStyle else null,
            progressPosition = if (progressBounds != null) config.effectiveProgressPosition() else null,
            progressBounds = progressBounds,
            progressHasShadow = progressHasShadow,
            frameInsetFraction = frameInsetFraction,
            safeLeftInsetFraction = safeLeftInsetFraction,
            horizontalInsetFraction = horizontalInsetFraction,
            preferStartAlign = preferStartAlign,
            regularTypeface = resolvedRegular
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

        val effectiveForceFallback = book.sourceId != ReaderSourceIds.READEST &&
            syncPreferences.isForceFallbackCover(book.uuid)
        val effectiveCoverPageIndex = if (effectiveForceFallback) {
            null
        } else {
            syncPreferences.getCoverPageIndex(book.uuid)
        }

        // Fast pre-extraction cache-key check when skipIfAlreadyInSync is enabled
        if (skipIfAlreadyInSync) {
            val history = syncPreferences.loadSyncHistory()
            val lastKey = history.lastSyncedCacheKey
            if (!lastKey.isNullOrEmpty() && history.lastSyncedBookUuid == book.uuid) {
                val fileStatus = screensaverWriter.inspectExistingScreensaverFile()
                if (fileStatus.exists && fileStatus.fileSizeBytes > 0L) {
                    val boundSidecar = if (effectiveForceFallback) "" else history.lastSyncedSidecarPath.orEmpty()
                    val sidecarStamp = if (boundSidecar.isNotBlank()) {
                        storageAccessor.getDirectFileStamp(boundSidecar)
                    } else {
                        null
                    }
                    val boundSidecarFresh = effectiveForceFallback || boundSidecar.isBlank() || (
                        sidecarStamp != null &&
                            sidecarStamp.lastModifiedMillis == history.lastSyncedSidecarLastModified &&
                            sidecarStamp.sizeBytes == history.lastSyncedSidecarSize
                        )
                    if (boundSidecarFresh) {
                        val bookFile = storageAccessor.resolveDirectFile(effectiveCoverPath)
                        val fileMtime = bookFile?.lastModified() ?: 0L
                        val fileLength = bookFile?.length() ?: 0L
                        val wallpaperMtime = syncPreferences.getCustomWallpaperLastModified()
                        val effectiveLang = AppLocalization.resolveEffectiveLanguageCode(syncPreferences.selectedLanguageCode)
                        val progressSignature = computeProgressSignature(book.readingProgress, config, effectiveLang)
                        val useCustomWallpaper = config.fallbackMode == FallbackMode.CUSTOM_WALLPAPER &&
                            config.hasCustomWallpaper
                        val bookCropX: Float
                        val bookCropY: Float
                        val bookRotation: Int
                        if (effectiveForceFallback && !useCustomWallpaper) {
                            bookCropX = 0.5f
                            bookCropY = 0.5f
                            bookRotation = 0
                        } else {
                            val (savedBookX, savedBookY) = syncPreferences.getCropOffset(book.uuid)
                            bookCropX = (cropOffsetX ?: savedBookX).coerceIn(0f, 1f)
                            bookCropY = (cropOffsetY ?: savedBookY).coerceIn(0f, 1f)
                            bookRotation = EinkCanvasRenderer.normalizeRotationDegrees(
                                rotationDegrees ?: syncPreferences.getRotationDegrees(book.uuid)
                            )
                        }

                        val bookCacheKey = computeCacheKey(
                            book = book,
                            fileLastModified = fileMtime,
                            fileSize = fileLength,
                            config = config,
                            customWallpaperModified = wallpaperMtime,
                            profile = profile,
                            forceFallback = effectiveForceFallback,
                            cropOffsetX = bookCropX,
                            cropOffsetY = bookCropY,
                            progressSignature = progressSignature,
                            rotationDegrees = bookRotation,
                            sidecarCoverPath = boundSidecar,
                            sidecarLastModified = if (effectiveForceFallback) 0L else (sidecarStamp?.lastModifiedMillis ?: 0L),
                            sidecarSize = if (effectiveForceFallback) 0L else (sidecarStamp?.sizeBytes ?: 0L),
                            coverPageIndex = effectiveCoverPageIndex
                        )
                        val wallpaperCacheKey = if (useCustomWallpaper) {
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
                                forceFallback = effectiveForceFallback,
                                cropOffsetX = wpCropX,
                                cropOffsetY = wpCropY,
                                progressSignature = progressSignature,
                                rotationDegrees = wpRotation,
                                coverPageIndex = effectiveCoverPageIndex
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
                                    isFallback = effectiveForceFallback || matchedWallpaperOnly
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

        // Render active book honoring persisted per-book fallback and cover-page overrides
        val rendered = render(
            storageAccessor = storageAccessor,
            book = book,
            config = config,
            profile = profile,
            forceFallback = effectiveForceFallback,
            cropOffsetX = cropOffsetX,
            cropOffsetY = cropOffsetY,
            rotationDegrees = rotationDegrees,
            includePreviews = false,
            coverPageIndex = effectiveCoverPageIndex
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
                    val shouldNotifyOnyx = triggerSource != "Settings Update"
                    val shouldRegister = triggerSource.startsWith("Manual") ||
                        triggerSource == "Quick Settings Tile" ||
                        triggerSource == "NaviBall" ||
                        triggerSource == "Onboarding Initial" ||
                        triggerSource == "Auto-Sync (Boot)"
                    if (shouldNotifyOnyx) {
                        // Explicitly notify Onyx Boox OS and Daydream that the screensaver has been updated
                        OnyxScreensaverNotifier.notifyScreensaverUpdated(context, writeRes.filePath, register = shouldRegister)
                    }

                    val progressSig = if (config.showProgressOverlay) {
                        val effectiveLang = AppLocalization.resolveEffectiveLanguageCode(syncPreferences.selectedLanguageCode)
                        computeProgressSignature(book.readingProgress, config, effectiveLang)
                    } else {
                        null
                    }
                    val configFp = computeBookConfigFingerprint(
                        config = config,
                        isColorEink = profile.isColorEink,
                        coverPageIndex = effectiveCoverPageIndex,
                        forceFallbackForBook = effectiveForceFallback
                    )
                    val sidecarPath = rendered.sidecarCoverPath.takeIf { it.isNotBlank() }
                    syncPreferences.recordSuccessfulSync(
                        uuid = book.uuid,
                        title = book.title,
                        cacheKey = rendered.cacheKey,
                        timestampMillis = System.currentTimeMillis(),
                        writeMethod = writeRes.writeMethod,
                        mediaUri = writeRes.mediaStoreUri,
                        progressSignature = progressSig,
                        configFingerprint = configFp,
                        sidecarCoverPath = sidecarPath,
                        sidecarFileLastModified = rendered.sidecarFileLastModified,
                        sidecarFileSize = rendered.sidecarFileSize
                    )
                    runCatching {
                        val snapshot = LastBookCoverSnapshot(
                            uuid = book.uuid,
                            title = book.title,
                            bookPath = book.nativeAbsolutePath,
                            extension = book.extension,
                            cacheKey = rendered.cacheKey,
                            progressSignature = progressSig,
                            configFingerprint = configFp,
                            sidecarCoverPath = sidecarPath,
                            sidecarFileLastModified = rendered.sidecarFileLastModified,
                            sidecarFileSize = rendered.sidecarFileSize
                        )
                        val saved = screensaverWriter.openExistingScreensaverInputStream(writeRes.mediaStoreUri)
                            ?.use { input ->
                                syncPreferences.saveLastBookCoverSnapshot(snapshot) { out ->
                                    input.copyTo(out)
                                    true
                                }
                            } ?: false
                        if (!saved) {
                            syncPreferences.saveLastBookCoverSnapshot(snapshot) { out ->
                                ScreensaverWriter.writeFastPng(rendered.fullBitmap, out)
                            }
                        }
                    }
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
     * Uses the active book cover on a best-effort basis when covered by storage grants,
     * falling back automatically to a crisp Typographic starter cover if the book is
     * missing, ungranted, or fails to extract so onboarding Step 2 can still complete.
     */
    suspend fun ensureInitialScreensaverFile(
        storageAccessor: StorageAccessor,
        book: ActiveBook?,
        config: RenderConfig,
        profile: DeviceProfile,
        preferActiveBookOverExisting: Boolean = false
    ): InitialCoverResult = withContext(Dispatchers.IO) {
        val localized = AppLocalization.localizedContext(context)
        if (screensaverWriter.hasPlayOwnershipConflict()) {
            return@withContext InitialCoverResult.Error(
                reason = localized.getString(R.string.error_cover_not_owner),
                isNotOwnerError = true
            )
        }

        val effectiveBook = book?.takeIf {
            storageAccessor.hasStoragePermission() &&
                storageAccessor.isPathCoveredByGrant(resolveEffectiveCoverPath(it))
        }
        val existing = screensaverWriter.inspectExistingScreensaverFile()
        val hasValidExisting = existing.exists && existing.fileSizeBytes > 0L
        if (hasValidExisting) {
            if (!preferActiveBookOverExisting || effectiveBook == null) {
                return@withContext InitialCoverResult.AlreadyExists
            }
            val history = syncPreferences.loadSyncHistory()
            if (history.lastSyncedTimestampMillis > 0L && history.lastSyncedBookUuid == effectiveBook.uuid) {
                return@withContext InitialCoverResult.AlreadyExists
            }
            return@withContext when (
                val outcome = syncActiveBook(
                    storageAccessor = storageAccessor,
                    book = effectiveBook,
                    config = config,
                    profile = profile,
                    skipIfAlreadyInSync = true,
                    triggerSource = "Onboarding Initial"
                )
            ) {
                is ScreensaverSyncOutcome.Success -> InitialCoverResult.GeneratedFromBook(
                    bookTitle = effectiveBook.title
                )
                is ScreensaverSyncOutcome.Error -> {
                    if (outcome.isNotOwnerError) {
                        InitialCoverResult.Error(
                            reason = outcome.reason,
                            isNotOwnerError = true
                        )
                    } else {
                        InitialCoverResult.AlreadyExists
                    }
                }
            }
        }

        if (effectiveBook != null) {
            when (
                val outcome = syncActiveBook(
                    storageAccessor = storageAccessor,
                    book = effectiveBook,
                    config = config,
                    profile = profile,
                    skipIfAlreadyInSync = false,
                    triggerSource = "Onboarding Initial"
                )
            ) {
                is ScreensaverSyncOutcome.Success -> {
                    return@withContext InitialCoverResult.GeneratedFromBook(
                        bookTitle = effectiveBook.title
                    )
                }
                is ScreensaverSyncOutcome.Error -> {
                    if (outcome.isNotOwnerError) {
                        return@withContext InitialCoverResult.Error(
                            reason = outcome.reason,
                            isNotOwnerError = true
                        )
                    }
                    // Fall through to starter cover so Step 2 is never blocked by book read issues.
                }
            }
        }

        val (regularTf, boldTf, _) = EinkCanvasRenderer.loadTypographicTypefaces(context)
        val starterBitmap = EinkCanvasRenderer.renderStarterOnboardingCover(
            panelWidth = profile.panelWidth,
            panelHeight = profile.panelHeight,
            boldTypeface = boldTf,
            regularTypeface = regularTf,
            headerLabel = localized.getString(R.string.app_name).uppercase(Locale.US),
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

        val config = syncPreferences.loadConfig()
        if (config.privacyModeEnabled) {
            if (storageAccessor.flavorName != "play" && !storageAccessor.hasStoragePermission()) {
                return@withContext HeadlessSyncResult.PermissionMissing(storageAccessor.getPermissionSummary())
            }
            val profile = DeviceProfileResolver.resolve(context)
            return@withContext when (
                val outcome = syncPrivacyCover(
                    config = config,
                    profile = profile,
                    skipIfAlreadyInSync = skipIfAlreadyInSync,
                    triggerSource = triggerSource
                )
            ) {
                is PrivacySyncOutcome.Success -> HeadlessSyncResult.PrivacyActive(
                    wasUpdated = !outcome.isSkipped
                )
                is PrivacySyncOutcome.Error -> if (outcome.isPermissionError) {
                    HeadlessSyncResult.PermissionMissing(outcome.reason)
                } else {
                    HeadlessSyncResult.Failure(
                        reason = outcome.reason,
                        isNotOwnerError = outcome.isNotOwnerError
                    )
                }
            }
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

        val exclusion = PrivacyExclusionMatcher.match(book, config.privacyExclusions)
        if (exclusion != null) {
            if (config.privacyExclusions.hiddenBookBehavior == HiddenBookBehavior.KEEP_PREVIOUS_COVER) {
                val lastUuid = syncPreferences.loadSyncHistory().lastSyncedBookUuid
                if (lastUuid == PRIVACY_MODE_SYNC_UUID || lastUuid == book.uuid) {
                    val restored = restorePreviousBookCover(
                        config = config,
                        currentBook = book,
                        triggerSource = triggerSource
                    )
                    if (restored !is PreviousCoverRestoreOutcome.Success && lastUuid == book.uuid) {
                        val profile = DeviceProfileResolver.resolve(context)
                        syncPrivacyCover(
                            config = config,
                            profile = profile,
                            skipIfAlreadyInSync = false,
                            triggerSource = triggerSource
                        )
                    }
                }
                return@withContext HeadlessSyncResult.ExcludedKeepPrevious(book)
            }
            val profile = DeviceProfileResolver.resolve(context)
            return@withContext when (
                val outcome = syncPrivacyCover(
                    config = config,
                    profile = profile,
                    skipIfAlreadyInSync = skipIfAlreadyInSync,
                    triggerSource = triggerSource
                )
            ) {
                is PrivacySyncOutcome.Success -> HeadlessSyncResult.PrivacyActive(
                    wasUpdated = !outcome.isSkipped,
                    isExcludedBook = true
                )
                is PrivacySyncOutcome.Error -> if (outcome.isPermissionError) {
                    HeadlessSyncResult.PermissionMissing(outcome.reason)
                } else {
                    HeadlessSyncResult.Failure(
                        reason = outcome.reason,
                        isNotOwnerError = outcome.isNotOwnerError
                    )
                }
            }
        }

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
                    val effectiveLang = AppLocalization.resolveEffectiveLanguageCode(syncPreferences.selectedLanguageCode)
                    computeProgressSignature(outcome.book.readingProgress, config, effectiveLang)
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
