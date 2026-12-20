package com.naofunyan.bookcover.pipeline

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.naofunyan.bookcover.storage.FileStamp
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.Properties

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
    val sidecarFileSize: Long = 0L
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
internal class PreviewCoverCache(cacheRootDir: File) {

    private val dir = File(cacheRootDir, "preview_cover_cache")
    private val metaFile = File(dir, "meta.properties")
    private val imageFile = File(dir, "source_preview.png")

    companion object {
        internal fun isMetadataMatch(
            metadata: CachedPreviewMetadata,
            uuid: String,
            filePath: String,
            directFileMtime: Long?,
            directFileSize: Long?,
            coverImagePath: String = ""
        ): Boolean {
            if (metadata.uuid != uuid || metadata.filePath != filePath) return false
            if (metadata.coverImagePath != coverImagePath) return false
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
                    sidecarFileSize = props.getProperty("sidecarFileSize")?.toLongOrNull() ?: 0L
                )
            } catch (_: Exception) {
                null
            }
        }
    }

    @Synchronized
    fun loadIfValid(
        uuid: String,
        filePath: String,
        directFileMtime: Long?,
        directFileSize: Long?,
        coverImagePath: String = "",
        sidecarStampLookup: ((String) -> FileStamp?)? = null
    ): LoadedPreviewCache? {
        if (!imageFile.exists() || imageFile.length() <= 0L) return null
        val metadata = readMetadata(metaFile) ?: return null
        if (!isMetadataMatch(metadata, uuid, filePath, directFileMtime, directFileSize, coverImagePath)) {
            return null
        }
        if (metadata.sidecarCoverPath.isNotBlank() && sidecarStampLookup != null) {
            if (!isSidecarValid(metadata, sidecarStampLookup(metadata.sidecarCoverPath))) {
                return null
            }
        }
        val bitmap = try {
            BitmapFactory.decodeFile(imageFile.absolutePath)
        } catch (_: Exception) {
            null
        } ?: return null

        return LoadedPreviewCache(
            metadata = metadata,
            sourcePreviewBitmap = bitmap
        )
    }

    @Synchronized
    fun save(metadata: CachedPreviewMetadata, sourcePreviewBitmap: Bitmap) {
        if (sourcePreviewBitmap.isRecycled) return
        val tmpImage = File(dir, "${imageFile.name}.tmp")
        val tmpMeta = File(dir, "${metaFile.name}.tmp")
        try {
            if (!dir.exists() && !dir.mkdirs()) return
            FileOutputStream(tmpImage).use { out ->
                val ok = sourcePreviewBitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
                out.flush()
                if (!ok) return
            }
            val props = buildMetadataProperties(metadata)
            FileOutputStream(tmpMeta).use { out ->
                props.store(out, null)
                out.flush()
            }
            // Invalidate old metadata before swapping image so a partial failure can never pair
            // old metadata with a new book's artwork.
            if (metaFile.exists()) {
                metaFile.delete()
            }
            replaceAtomically(tmpImage, imageFile)
            replaceAtomically(tmpMeta, metaFile)
        } catch (_: Exception) {
            // Best-effort cache; failure must never block rendering
        } finally {
            if (tmpImage.exists()) tmpImage.delete()
            if (tmpMeta.exists()) tmpMeta.delete()
        }
    }

    @Synchronized
    fun clear() {
        try {
            if (metaFile.exists()) metaFile.delete()
        } catch (_: Exception) {}
        try {
            if (imageFile.exists()) imageFile.delete()
        } catch (_: Exception) {}
    }
}
