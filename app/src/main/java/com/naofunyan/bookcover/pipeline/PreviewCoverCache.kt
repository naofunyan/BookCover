package com.naofunyan.bookcover.pipeline

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.naofunyan.bookcover.storage.FileStamp
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.Properties
import java.util.concurrent.atomic.AtomicLong

internal data class CachedPreviewMetadata(
    val uuid: String,
    val filePath: String,
    val sourceFormat: String,
    val strategyDescription: String,
    val originalWidth: Int,
    val originalHeight: Int,
    val extractedAuthor: String?,
    val fileLastModified: Long,
    val fileSize: Long,
    val coverImagePath: String = "",
    val sidecarCoverPath: String = "",
    val sidecarFileLastModified: Long = 0L,
    val sidecarFileSize: Long = 0L,
    val bookTitle: String = "",
    val bookAuthors: String = "",
    val bookExtension: String = "",
    val bookSourceId: String = "",
    val requestedCoverPageIndex: Int = -1,
    val coverPageIndex: Int = 0,
    val totalCoverPages: Int = 1,
    val autoDefaultCoverPageIndex: Int = 0,
    val isSmartFrontCoverDefault: Boolean = false
)

internal data class LoadedPreviewCache(
    val metadata: CachedPreviewMetadata,
    val sourcePreviewBitmap: Bitmap
)

/**
 * Single-entry internal disk cache for the active book's extracted preview artwork.
 * Keyed by book UUID and path (plus direct file mtime/size when available), so
 * continuing to read pages in NeoReader or reopening the app avoids slow SAF
 * EPUB re-extraction while switching to a different book refreshes cleanly.
 */
internal class PreviewCoverCache(
    cacheRootDir: File,
    writeDispatcher: CoroutineDispatcher = Dispatchers.IO
) {

    private val dir = File(cacheRootDir, "preview_cover_cache")
    private val metaFile = File(dir, "meta.properties")
    private val imageFile = File(dir, "source_preview.png")
    private val diskLock = Any()
    private val writeMutex = Mutex()
    private val writeGeneration = AtomicLong(0L)
    @Volatile private var inMemoryEntry: LoadedPreviewCache? = null
    @Volatile private var pendingWriteJob: Job? = null
    private val writeScope = CoroutineScope(SupervisorJob() + writeDispatcher)

    companion object {
        internal fun isMetadataMatch(
            metadata: CachedPreviewMetadata,
            uuid: String,
            filePath: String,
            directFileMtime: Long?,
            directFileSize: Long?,
            coverImagePath: String = "",
            expectedCoverPageIndex: Int? = null
        ): Boolean {
            if (metadata.uuid != uuid || metadata.filePath != filePath) return false
            if (metadata.coverImagePath != coverImagePath) return false
            if (metadata.requestedCoverPageIndex != (expectedCoverPageIndex ?: -1)) return false
            if (metadata.originalWidth <= 0 || metadata.originalHeight <= 0) return false
            if (directFileMtime != null && directFileSize != null) {
                if (metadata.fileLastModified != directFileMtime || metadata.fileSize != directFileSize) {
                    return false
                }
            }
            return true
        }

        internal fun isSidecarValid(
            metadata: CachedPreviewMetadata,
            currentStamp: FileStamp?
        ): Boolean {
            if (metadata.sidecarCoverPath.isBlank()) return true
            if (currentStamp == null) return false
            return currentStamp.lastModifiedMillis == metadata.sidecarFileLastModified &&
                currentStamp.sizeBytes == metadata.sidecarFileSize
        }

        private fun replaceAtomically(tmpFile: File, targetFile: File) {
            if (!tmpFile.renameTo(targetFile)) {
                if (targetFile.exists()) targetFile.delete()
                if (!tmpFile.renameTo(targetFile)) {
                    tmpFile.copyTo(targetFile, overwrite = true)
                    tmpFile.delete()
                }
            }
        }

        private fun buildMetadataProperties(metadata: CachedPreviewMetadata): Properties = Properties().apply {
            setProperty("uuid", metadata.uuid)
            setProperty("filePath", metadata.filePath)
            setProperty("sourceFormat", metadata.sourceFormat)
            setProperty("strategyDescription", metadata.strategyDescription)
            setProperty("originalWidth", metadata.originalWidth.toString())
            setProperty("originalHeight", metadata.originalHeight.toString())
            setProperty("extractedAuthor", metadata.extractedAuthor.orEmpty())
            setProperty("hasExtractedAuthor", (metadata.extractedAuthor != null).toString())
            setProperty("fileLastModified", metadata.fileLastModified.toString())
            setProperty("fileSize", metadata.fileSize.toString())
            setProperty("coverImagePath", metadata.coverImagePath)
            setProperty("sidecarCoverPath", metadata.sidecarCoverPath)
            setProperty("sidecarFileLastModified", metadata.sidecarFileLastModified.toString())
            setProperty("sidecarFileSize", metadata.sidecarFileSize.toString())
            setProperty("bookTitle", metadata.bookTitle)
            setProperty("bookAuthors", metadata.bookAuthors)
            setProperty("bookExtension", metadata.bookExtension)
            setProperty("bookSourceId", metadata.bookSourceId)
            setProperty("requestedCoverPageIndex", metadata.requestedCoverPageIndex.toString())
            setProperty("coverPageIndex", metadata.coverPageIndex.toString())
            setProperty("totalCoverPages", metadata.totalCoverPages.toString())
            setProperty("autoDefaultCoverPageIndex", metadata.autoDefaultCoverPageIndex.toString())
            setProperty("isSmartFrontCoverDefault", metadata.isSmartFrontCoverDefault.toString())
        }

        internal fun writeMetadata(targetFile: File, metadata: CachedPreviewMetadata) {
            val props = buildMetadataProperties(metadata)
            val tmp = File(targetFile.parentFile, "${targetFile.name}.tmp")
            try {
                FileOutputStream(tmp).use { out ->
                    props.store(out, null)
                    out.flush()
                }
                replaceAtomically(tmp, targetFile)
            } finally {
                if (tmp.exists()) {
                    tmp.delete()
                }
            }
        }

        internal fun readMetadata(file: File): CachedPreviewMetadata? {
            if (!file.exists() || !file.isFile) return null
            return try {
                val props = Properties()
                FileInputStream(file).use { props.load(it) }
                val uuid = props.getProperty("uuid") ?: return null
                val filePath = props.getProperty("filePath") ?: return null
                val hasAuthor = props.getProperty("hasExtractedAuthor")?.toBooleanStrictOrNull() ?: false
                val rawAuthor = props.getProperty("extractedAuthor")
                CachedPreviewMetadata(
                    uuid = uuid,
                    filePath = filePath,
                    sourceFormat = props.getProperty("sourceFormat") ?: "EPUB",
                    strategyDescription = props.getProperty("strategyDescription") ?: "Cached preview",
                    originalWidth = props.getProperty("originalWidth")?.toIntOrNull() ?: return null,
                    originalHeight = props.getProperty("originalHeight")?.toIntOrNull() ?: return null,
                    extractedAuthor = if (hasAuthor) rawAuthor else null,
                    fileLastModified = props.getProperty("fileLastModified")?.toLongOrNull() ?: 0L,
                    fileSize = props.getProperty("fileSize")?.toLongOrNull() ?: 0L,
                    coverImagePath = props.getProperty("coverImagePath").orEmpty(),
                    sidecarCoverPath = props.getProperty("sidecarCoverPath").orEmpty(),
                    sidecarFileLastModified = props.getProperty("sidecarFileLastModified")?.toLongOrNull() ?: 0L,
                    sidecarFileSize = props.getProperty("sidecarFileSize")?.toLongOrNull() ?: 0L,
                    bookTitle = props.getProperty("bookTitle").orEmpty(),
                    bookAuthors = props.getProperty("bookAuthors").orEmpty(),
                    bookExtension = props.getProperty("bookExtension").orEmpty(),
                    bookSourceId = props.getProperty("bookSourceId").orEmpty(),
                    requestedCoverPageIndex = props.getProperty("requestedCoverPageIndex")?.toIntOrNull() ?: -1,
                    coverPageIndex = props.getProperty("coverPageIndex")?.toIntOrNull()?.coerceAtLeast(0) ?: 0,
                    totalCoverPages = props.getProperty("totalCoverPages")?.toIntOrNull()?.coerceAtLeast(1) ?: 1,
                    autoDefaultCoverPageIndex = props.getProperty("autoDefaultCoverPageIndex")?.toIntOrNull()?.coerceAtLeast(0) ?: 0,
                    isSmartFrontCoverDefault = props.getProperty("isSmartFrontCoverDefault")?.toBooleanStrictOrNull() ?: false
                )
            } catch (_: Exception) {
                null
            }
        }
    }

    fun loadIfValid(
        uuid: String,
        filePath: String,
        directFileMtime: Long?,
        directFileSize: Long?,
        coverImagePath: String = "",
        sidecarStampLookup: ((String) -> FileStamp?)? = null,
        expectedCoverPageIndex: Int? = null
    ): LoadedPreviewCache? {
        val mem = inMemoryEntry
        if (mem != null && !mem.sourcePreviewBitmap.isRecycled) {
            if (isMetadataMatch(
                    metadata = mem.metadata,
                    uuid = uuid,
                    filePath = filePath,
                    directFileMtime = directFileMtime,
                    directFileSize = directFileSize,
                    coverImagePath = coverImagePath,
                    expectedCoverPageIndex = expectedCoverPageIndex
                )
            ) {
                val sidecarOk = mem.metadata.sidecarCoverPath.isBlank() ||
                    sidecarStampLookup == null ||
                    isSidecarValid(mem.metadata, sidecarStampLookup(mem.metadata.sidecarCoverPath))
                if (sidecarOk) {
                    return mem
                }
            }
        }
        return synchronized(diskLock) {
            if (!imageFile.exists() || imageFile.length() <= 0L) return@synchronized null
            val metadata = readMetadata(metaFile) ?: return@synchronized null
            if (!isMetadataMatch(
                    metadata = metadata,
                    uuid = uuid,
                    filePath = filePath,
                    directFileMtime = directFileMtime,
                    directFileSize = directFileSize,
                    coverImagePath = coverImagePath,
                    expectedCoverPageIndex = expectedCoverPageIndex
                )
            ) {
                return@synchronized null
            }
            if (metadata.sidecarCoverPath.isNotBlank() && sidecarStampLookup != null) {
                if (!isSidecarValid(metadata, sidecarStampLookup(metadata.sidecarCoverPath))) {
                    return@synchronized null
                }
            }
            val bitmap = try {
                BitmapFactory.decodeFile(imageFile.absolutePath)
            } catch (_: Exception) {
                null
            } ?: return@synchronized null

            LoadedPreviewCache(
                metadata = metadata,
                sourcePreviewBitmap = bitmap
            ).also { inMemoryEntry = it }
        }
    }

    fun loadLatest(): LoadedPreviewCache? {
        val mem = inMemoryEntry
        if (mem != null &&
            !mem.sourcePreviewBitmap.isRecycled &&
            mem.metadata.originalWidth > 0 &&
            mem.metadata.originalHeight > 0
        ) {
            return mem
        }
        return synchronized(diskLock) {
            if (!imageFile.exists() || imageFile.length() <= 0L) return@synchronized null
            val metadata = readMetadata(metaFile) ?: return@synchronized null
            if (metadata.originalWidth <= 0 || metadata.originalHeight <= 0) {
                return@synchronized null
            }
            val bitmap = try {
                BitmapFactory.decodeFile(imageFile.absolutePath)
            } catch (_: Exception) {
                null
            } ?: return@synchronized null

            LoadedPreviewCache(
                metadata = metadata,
                sourcePreviewBitmap = bitmap
            ).also { inMemoryEntry = it }
        }
    }

    fun saveAsync(metadata: CachedPreviewMetadata, sourcePreviewBitmap: Bitmap) {
        if (sourcePreviewBitmap.isRecycled) return
        val gen = writeGeneration.incrementAndGet()
        inMemoryEntry = LoadedPreviewCache(
            metadata = metadata,
            sourcePreviewBitmap = sourcePreviewBitmap
        )
        val bitmapForDisk = runCatching {
            sourcePreviewBitmap.copy(sourcePreviewBitmap.config ?: Bitmap.Config.ARGB_8888, false)
        }.getOrNull() ?: sourcePreviewBitmap
        val shouldRecycleCopy = bitmapForDisk !== sourcePreviewBitmap
        pendingWriteJob = writeScope.launch {
            try {
                writeMutex.withLock {
                    if (writeGeneration.get() != gen || bitmapForDisk.isRecycled) return@withLock
                    writeToDiskIfCurrent(gen, metadata, bitmapForDisk)
                }
            } finally {
                if (shouldRecycleCopy && !bitmapForDisk.isRecycled) {
                    bitmapForDisk.recycle()
                }
            }
        }
    }

    fun save(metadata: CachedPreviewMetadata, sourcePreviewBitmap: Bitmap) {
        if (sourcePreviewBitmap.isRecycled) return
        val gen = writeGeneration.incrementAndGet()
        inMemoryEntry = LoadedPreviewCache(
            metadata = metadata,
            sourcePreviewBitmap = sourcePreviewBitmap
        )
        writeToDiskIfCurrent(gen, metadata, sourcePreviewBitmap)
    }

    private fun writeToDiskIfCurrent(
        gen: Long,
        metadata: CachedPreviewMetadata,
        bitmap: Bitmap
    ) {
        if (bitmap.isRecycled || writeGeneration.get() != gen) return
        val tmpImage = File(dir, "${imageFile.name}.tmp")
        val tmpMeta = File(dir, "${metaFile.name}.tmp")
        try {
            if (!dir.exists() && !dir.mkdirs()) return
            FileOutputStream(tmpImage).use { out ->
                val ok = bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
                out.flush()
                if (!ok) return
            }
            val props = buildMetadataProperties(metadata)
            FileOutputStream(tmpMeta).use { out ->
                props.store(out, null)
                out.flush()
            }
            synchronized(diskLock) {
                if (writeGeneration.get() != gen) return@synchronized
                // Invalidate old metadata before swapping image so a partial failure can never pair
                // old metadata with a new book's artwork.
                if (metaFile.exists()) {
                    metaFile.delete()
                }
                replaceAtomically(tmpImage, imageFile)
                replaceAtomically(tmpMeta, metaFile)
            }
        } catch (_: Exception) {
            // Best-effort cache; failure must never block rendering
        } finally {
            if (tmpImage.exists()) tmpImage.delete()
            if (tmpMeta.exists()) tmpMeta.delete()
        }
    }

    fun clear() {
        writeGeneration.incrementAndGet()
        inMemoryEntry = null
        synchronized(diskLock) {
            try {
                if (metaFile.exists()) metaFile.delete()
            } catch (_: Exception) {}
            try {
                if (imageFile.exists()) imageFile.delete()
            } catch (_: Exception) {}
        }
    }

    internal suspend fun awaitPendingWrites() {
        pendingWriteJob?.join()
    }
}
