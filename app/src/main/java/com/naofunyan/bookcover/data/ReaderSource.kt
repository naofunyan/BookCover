package com.naofunyan.bookcover.data

import android.content.Context
import android.content.pm.PackageManager
import com.naofunyan.bookcover.storage.StorageAccessor

enum class ReaderSourceAvailability {
    READY,
    NOT_INSTALLED,
    FOLDER_ACCESS_MISSING,
    SETUP_REQUIRED,
    UNSUPPORTED_ON_FLAVOR,
    ERROR
}

data class ReaderSourceStatus(
    val sourceId: String,
    val displayName: String,
    val availability: ReaderSourceAvailability,
    val isEnabled: Boolean = false,
    val supportsAutoTriggerOnPlay: Boolean = false,
    val defaultDataFolders: List<String> = emptyList(),
    val customFolderPath: String? = null,
    val detectedFolderPath: String? = null,
    val lastDetectedBook: ActiveBook? = null,
    val detailMessage: String? = null
)

data class WatchedDirectorySpec(
    val directoryPath: String,
    val fileNameFilter: (String) -> Boolean = { true }
)

interface ReaderSource {
    val id: String
    val displayName: String
    val candidatePackages: List<String>
    val defaultDataFolders: List<String>
    val supportsAutoTriggerOnPlay: Boolean

    fun isPackageInstalled(context: Context): Boolean {
        val pm = context.packageManager
        return candidatePackages.any { pkg ->
            try {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(pkg, 0)
                true
            } catch (_: PackageManager.NameNotFoundException) {
                false
            } catch (_: Exception) {
                false
            }
        }
    }

    fun watchedDirectories(customFolderPath: String? = null): List<WatchedDirectorySpec> = emptyList()

    fun activeBookWatchedDirectories(
        book: ActiveBook,
        customFolderPath: String? = null
    ): List<WatchedDirectorySpec> = emptyList()

    suspend fun inspectAvailability(
        storageAccessor: StorageAccessor,
        customFolderPath: String? = null
    ): ReaderSourceAvailability

    suspend fun queryCurrentBook(
        storageAccessor: StorageAccessor,
        customFolderPath: String? = null
    ): BookQueryResult

    suspend fun resolveDetectedFolderPath(
        storageAccessor: StorageAccessor,
        customFolderPath: String? = null,
        lastDetectedBook: ActiveBook? = null
    ): String? = null
}
