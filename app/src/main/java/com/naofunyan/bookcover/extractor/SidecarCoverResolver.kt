package com.naofunyan.bookcover.extractor

import com.naofunyan.bookcover.storage.StorageAccessor
import com.naofunyan.bookcover.storage.StorageEntry
import java.io.File
import java.util.Locale

data class SidecarLookupResult(
    val stemOverrideImage: StorageEntry? = null,
    val folderFallbackImage: StorageEntry? = null,
    val metadataOpfEntry: StorageEntry? = null
)

/**
 * Discovers local companion cover artwork and Calibre `metadata.opf` files in the
 * book's immediate parent directory using a single `StorageAccessor.listChildren` pass.
 */
class SidecarCoverResolver(
    private val opfParserFactory: () -> OpfXmlParser = { OpfXmlParserFactory.create() }
) {

    companion object {
        private val IMAGE_EXTENSION_PRIORITY = listOf("png", "jpg", "jpeg", "webp")
        private val IMAGE_EXTENSIONS = IMAGE_EXTENSION_PRIORITY.toSet()
        private val EBOOK_EXTENSIONS = setOf(
            "epub", "pdf", "cbz", "cbr", "mobi", "azw", "azw3",
            "fb2", "djvu", "djv", "azw4", "prc", "kfx", "chm",
            "docx", "doc", "rtf"
        )
        private const val METADATA_OPF_NAME = "metadata.opf"
    }

    /**
     * O(1) direct-storage lookup for `<bookStem>.{png,jpg,jpeg,webp}` without listing the parent folder.
     */
    fun resolveStemOverrideFast(storageAccessor: StorageAccessor, bookPath: String): StorageEntry? {
        if (bookPath.isBlank()) return null
        val bookFile = File(bookPath)
        val parentDir = bookFile.parent?.takeIf { it.isNotBlank() } ?: return null
        val bookStem = bookFile.nameWithoutExtension
        if (bookStem.isBlank()) return null

        for (ext in IMAGE_EXTENSION_PRIORITY) {
            val candidates = arrayOf("$bookStem.$ext", "$bookStem.${ext.uppercase(Locale.ROOT)}")
            for (candidateName in candidates) {
                if (!isSafeChildName(candidateName)) continue
                val candidatePath = File(parentDir, candidateName).path
                if (candidatePath == bookPath) continue
                val stamp = storageAccessor.getDirectFileStamp(candidatePath) ?: continue
                if (!storageAccessor.isPathCoveredByGrant(candidatePath)) continue
                return StorageEntry(
                    name = candidateName,
                    absolutePath = candidatePath,
                    isDirectory = false,
                    sizeBytes = stamp.sizeBytes,
                    lastModifiedMillis = stamp.lastModifiedMillis
                )
            }
        }
        return null
    }

    /**
     * O(1) direct-storage lookup for sibling Calibre `metadata.opf` without listing the parent folder.
     */
    fun resolveMetadataOpfFast(storageAccessor: StorageAccessor, bookPath: String): StorageEntry? {
        if (bookPath.isBlank()) return null
        val bookFile = File(bookPath)
        val parentDir = bookFile.parent?.takeIf { it.isNotBlank() } ?: return null

        val candidates = arrayOf(METADATA_OPF_NAME, METADATA_OPF_NAME.uppercase(Locale.ROOT))
        for (candidateName in candidates) {
            if (!isSafeChildName(candidateName)) continue
            val candidatePath = File(parentDir, candidateName).path
            if (candidatePath == bookPath) continue
            val stamp = storageAccessor.getDirectFileStamp(candidatePath) ?: continue
            if (!storageAccessor.isPathCoveredByGrant(candidatePath)) continue
            return StorageEntry(
                name = candidateName,
                absolutePath = candidatePath,
                isDirectory = false,
                sizeBytes = stamp.sizeBytes,
                lastModifiedMillis = stamp.lastModifiedMillis
            )
        }
        return null
    }

    fun resolve(storageAccessor: StorageAccessor, bookPath: String): SidecarLookupResult {
        if (bookPath.isBlank()) return SidecarLookupResult()
        val bookFile = File(bookPath)
        val parentDir = bookFile.parent?.takeIf { it.isNotBlank() } ?: return SidecarLookupResult()
        val bookStem = bookFile.nameWithoutExtension
        if (bookStem.isBlank()) return SidecarLookupResult()

        val children = try {
            storageAccessor.listChildren(parentDir)
        } catch (_: Throwable) {
            return SidecarLookupResult()
        }
        if (children.isEmpty()) return SidecarLookupResult()

        val safeFiles = children.filter { entry ->
            !entry.isDirectory && isSafeChildName(entry.name)
        }

        val stemOverrideImage = safeFiles
            .filter { entry ->
                if (entry.absolutePath == bookPath) return@filter false
                val ext = File(entry.name).extension.lowercase(Locale.ROOT)
                ext in IMAGE_EXTENSIONS &&
                    File(entry.name).nameWithoutExtension.equals(bookStem, ignoreCase = true)
            }
            .minByOrNull { entry ->
                IMAGE_EXTENSION_PRIORITY.indexOf(File(entry.name).extension.lowercase(Locale.ROOT))
            }
            ?.takeIf { storageAccessor.isPathCoveredByGrant(it.absolutePath) }

        val metadataOpfEntry = safeFiles.firstOrNull { entry ->
            entry.name.equals(METADATA_OPF_NAME, ignoreCase = true)
        }?.takeIf { storageAccessor.isPathCoveredByGrant(it.absolutePath) }

        val ebookCount = safeFiles.count { entry ->
            if (entry.name.startsWith(".")) return@count false
            val ext = File(entry.name).extension.lowercase(Locale.ROOT)
            ext in EBOOK_EXTENSIONS
        }

        val allowFolderFallback = metadataOpfEntry != null || ebookCount <= 1
        val folderFallbackImage = if (allowFolderFallback) {
            safeFiles
                .filter { entry ->
                    if (entry.absolutePath == bookPath) return@filter false
                    val ext = File(entry.name).extension.lowercase(Locale.ROOT)
                    ext in IMAGE_EXTENSIONS &&
                        File(entry.name).nameWithoutExtension.equals("cover", ignoreCase = true)
                }
                .minByOrNull { entry ->
                    IMAGE_EXTENSION_PRIORITY.indexOf(File(entry.name).extension.lowercase(Locale.ROOT))
                }
                ?.takeIf { storageAccessor.isPathCoveredByGrant(it.absolutePath) }
        } else {
            null
        }

        return SidecarLookupResult(
            stemOverrideImage = stemOverrideImage,
            folderFallbackImage = folderFallbackImage,
            metadataOpfEntry = metadataOpfEntry
        )
    }

    fun extractAuthorFromOpf(storageAccessor: StorageAccessor, opfEntry: StorageEntry): String? {
        if (!isSafeChildName(opfEntry.name)) return null
        if (!storageAccessor.isPathCoveredByGrant(opfEntry.absolutePath)) return null
        return try {
            storageAccessor.openInputStream(opfEntry.absolutePath)?.use { stream ->
                opfParserFactory().parseOpf(stream).dcCreator?.trim()?.ifBlank { null }
            }
        } catch (_: Throwable) {
            null
        }
    }

    private fun isSafeChildName(name: String): Boolean {
        if (name.isBlank()) return false
        if (name == "." || name == "..") return false
        return name.indexOf('/') < 0 && name.indexOf('\\') < 0 && name.indexOf('\u0000') < 0
    }
}
