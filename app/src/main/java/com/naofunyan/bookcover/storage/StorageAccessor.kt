package com.naofunyan.bookcover.storage

import android.content.Context
import android.os.ParcelFileDescriptor
import com.naofunyan.bookcover.BuildConfig
import java.io.File
import java.io.InputStream
import java.util.Locale

/**
 * Result of probing file accessibility via a StorageAccessor implementation.
 */
data class FileProbeResult(
    val isReadable: Boolean,
    val fileSizeBytes: Long,
    val canOpenDescriptor: Boolean,
    val statusMessage: String
)

data class StorageEntry(
    val name: String,
    val absolutePath: String,
    val isDirectory: Boolean,
    val sizeBytes: Long,
    val lastModifiedMillis: Long
)

data class FileStamp(
    val lastModifiedMillis: Long = 0L,
    val sizeBytes: Long = 0L
)

/**
 * Unified storage abstraction shielding the cover extractors from
 * whether the app runs under MANAGE_EXTERNAL_STORAGE (github / fdroid flavor)
 * or Storage Access Framework (SAF) DocumentFile trees (play flavor).
 */
interface StorageAccessor {

    val flavorName: String

    /**
     * Whether the user has granted necessary permissions for this flavor.
     */
    fun hasStoragePermission(): Boolean

    /**
     * Whether the given [path] is covered by the app's currently granted storage scope.
     */
    fun isPathCoveredByGrant(path: String): Boolean = hasStoragePermission()

    /**
     * Returns true ONLY when the storage volume / granted tree covering [path] is actively
     * mounted and readable, AND [path] itself does not exist as a file.
     * Conservatively returns false whenever permission is missing, [path] is outside granted
     * scope, or the volume/tree cannot be verified as mounted.
     */
    fun isFileConfirmedMissing(path: String): Boolean = false

    /**
     * Lists direct children of [dirPath] within the granted storage scope, or empty if inaccessible.
     */
    fun listChildren(dirPath: String): List<StorageEntry> = emptyList()

    /**
     * Returns normalized local root paths currently covered by storage grants or active volumes.
     */
    fun getGrantedRootPaths(): List<String> = emptyList()

    /**
     * Searches within granted storage scope for files matching [fileName] (case-insensitive)
     * up to [maxDepth] levels below each root.
     */
    fun findFilesByName(fileName: String, maxDepth: Int = 2): List<StorageEntry> = emptyList()

    /**
     * Human-readable permission summary for diagnostic UI.
     */
    fun getPermissionSummary(): String

    /**
     * Opens a seekable ParcelFileDescriptor for the given path.
     * Required by PdfRenderer and random-access zip parsing.
     */
    fun openParcelFileDescriptor(path: String): ParcelFileDescriptor?

    /**
     * Opens an InputStream for sequential reading.
     */
    fun openInputStream(path: String): InputStream?

    /**
     * Directly resolves a File handle if available on this flavor (github / fdroid),
     * or returns null if scoped to SAF URIs (play).
     */
    fun resolveDirectFile(path: String): File?

    /**
     * Returns the file's last-modified epoch timestamp in milliseconds, or `0L` if unavailable.
     * Works across both direct-file (`github`/`fdroid`) and SAF (`play`) flavors.
     */
    fun getLastModifiedMillis(path: String): Long = resolveDirectFile(path)?.lastModified() ?: 0L

    /**
     * Returns the file's modification timestamp and size in a single metadata lookup where supported.
     */
    fun getFileStamp(path: String): FileStamp {
        val file = resolveDirectFile(path)
        if (file != null) {
            return FileStamp(
                lastModifiedMillis = file.lastModified().coerceAtLeast(0L),
                sizeBytes = if (file.isFile) file.length().coerceAtLeast(0L) else 0L
            )
        }
        return FileStamp(
            lastModifiedMillis = getLastModifiedMillis(path).coerceAtLeast(0L),
            sizeBytes = 0L
        )
    }

    /**
     * Fast O(1) file existence + stamp lookup without directory traversal.
     * Returns null if the file does not exist, is not readable, or cannot be resolved directly.
     */
    fun getDirectFileStamp(path: String): FileStamp? {
        val file = resolveDirectFile(path) ?: return null
        if (!file.exists() || !file.isFile || !file.canRead()) return null
        return FileStamp(
            lastModifiedMillis = file.lastModified().coerceAtLeast(0L),
            sizeBytes = file.length().coerceAtLeast(0L)
        )
    }

    /**
     * Probes the given book path to diagnose whether it can be read.
     */
    fun probeFileAccess(path: String): FileProbeResult
}

object StorageAccessorFactory {

    fun create(context: Context): StorageAccessor {
        val appContext = context.applicationContext
        val flavor: String = BuildConfig.FLAVOR_DISTRIBUTION
        return if (flavor.equals("play", ignoreCase = true)) {
            SafStorageAccessor(appContext)
        } else {
            DirectFileStorageAccessor(appContext, flavor.lowercase(Locale.ROOT))
        }
    }
}
