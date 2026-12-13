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
     * Lists direct children of [dirPath] within the granted storage scope, or empty if inaccessible.
     */
    fun listChildren(dirPath: String): List<StorageEntry> = emptyList()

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
