package com.booxcover.app.pipeline

import android.content.Context
import android.graphics.Bitmap
import androidx.core.graphics.scale
import com.booxcover.app.data.ActiveBook
import com.booxcover.app.data.BookQueryResult
import com.booxcover.app.data.NeoReaderRepository
import com.booxcover.app.extractor.BitmapDecodeUtils
import com.booxcover.app.extractor.CoverExtractionResult
import com.booxcover.app.extractor.CoverExtractor
import com.booxcover.app.hardware.DeviceProfile
import com.booxcover.app.hardware.DeviceProfileResolver
import com.booxcover.app.preferences.FallbackMode
import com.booxcover.app.preferences.MarginColor
import com.booxcover.app.preferences.RenderConfig
import com.booxcover.app.preferences.ScaleMode
import com.booxcover.app.preferences.SyncPreferences
import com.booxcover.app.renderer.EinkCanvasRenderer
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
    val elapsedMs: Long
)

sealed class ScreensaverSyncOutcome {
    data class Success(
        val book: ActiveBook,
        val renderedResult: RenderedScreensaverResult,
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
        val filePath: String
    ) : HeadlessSyncResult()

    data class UnchangedUuid(val book: ActiveBook) : HeadlessSyncResult()
    data class NoActiveBook(val note: String) : HeadlessSyncResult()
    data class PermissionMissing(val summary: String) : HeadlessSyncResult()
    data class Failure(
        val reason: String,
        val isNotOwnerError: Boolean = false,
        val book: ActiveBook? = null
    ) : HeadlessSyncResult()
}

class ScreensaverPipeline(
    private val context: Context,
    private val coverExtractor: CoverExtractor = CoverExtractor(),
    private val syncPreferences: SyncPreferences = SyncPreferences(context),
    private val screensaverWriter: ScreensaverWriter = ScreensaverWriter(context)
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

        val isCustomWallpaperFallback = forceFallback && config.fallbackMode == FallbackMode.CUSTOM_WALLPAPER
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

    /**
     * Executes the complete end-to-end sync workflow:
     * 1. Renders the real screensaver cover (forceFallback = false).
     * 2. Checks if skip is requested and already in sync on disk.
     * 3. Writes output to Pictures/Screensaver/cover.png via ScreensaverWriter.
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
        // Always render real book result (ignoring preview forceFallback)
        val rendered = render(
            storageAccessor = storageAccessor,
            book = book,
            config = config,
            profile = profile,
            forceFallback = false,
            cropOffsetX = cropOffsetX,
            cropOffsetY = cropOffsetY
        )

        if (skipIfAlreadyInSync) {
            val history = syncPreferences.loadSyncHistory()
            val fileStatus = screensaverWriter.inspectExistingScreensaverFile()
            if (history.lastSyncedCacheKey == rendered.cacheKey && fileStatus.exists) {
                return@withContext ScreensaverSyncOutcome.Success(
                    book = book,
                    renderedResult = rendered,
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
                // Explicitly notify Onyx Boox OS and Daydream that the screensaver has been updated
                OnyxScreensaverNotifier.notifyScreensaverUpdated(context, writeRes.filePath, register = triggerSource.startsWith("Manual") || !(context.getSystemService(android.os.PowerManager::class.java)?.isInteractive ?: true))

                syncPreferences.recordSuccessfulSync(
                    uuid = book.uuid,
                    title = book.title,
                    cacheKey = rendered.cacheKey,
                    timestampMillis = System.currentTimeMillis(),
                    fileSizeBytes = writeRes.fileSizeBytes,
                    writeMethod = writeRes.writeMethod,
                    mediaUri = writeRes.mediaStoreUri ?: writeRes.scannedUri,
                    triggerSource = triggerSource
                )
                ScreensaverSyncOutcome.Success(
                    book = book,
                    renderedResult = rendered,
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

        val fileStatus = screensaverWriter.inspectExistingScreensaverFile()
        if (!lastProcessedUuid.isNullOrBlank() && lastProcessedUuid == book.uuid && fileStatus.exists) {
            return@withContext HeadlessSyncResult.UnchangedUuid(book)
        }

        val profile = DeviceProfileResolver.resolve(context)
        val config = syncPreferences.loadConfig()
        val (cropX, cropY) = syncPreferences.getCropOffset(book.uuid)

        val outcome = syncActiveBook(
            storageAccessor = storageAccessor,
            book = book,
            config = config,
            profile = profile,
            skipIfAlreadyInSync = skipIfAlreadyInSync,
            cropOffsetX = cropX,
            cropOffsetY = cropY,
            triggerSource = triggerSource
        )

        when (outcome) {
            is ScreensaverSyncOutcome.Success -> {
                try {
                    if (!outcome.renderedResult.fullBitmap.isRecycled) {
                        outcome.renderedResult.fullBitmap.recycle()
                    }
                    if (!outcome.renderedResult.previewBitmap.isRecycled) {
                        outcome.renderedResult.previewBitmap.recycle()
                    }
                } catch (_: Exception) {}

                HeadlessSyncResult.Synced(
                    book = outcome.book,
                    elapsedMs = System.currentTimeMillis() - overallStartTime,
                    isSkipped = outcome.isSkipped,
                    filePath = outcome.writeResult.filePath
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
