package com.naofunyan.bookcover.data

import android.annotation.SuppressLint
import android.content.Context
import com.naofunyan.bookcover.R
import com.naofunyan.bookcover.localization.AppLocalization
import com.naofunyan.bookcover.storage.DirectFileStorageAccessor
import com.naofunyan.bookcover.storage.StorageAccessor
import com.naofunyan.bookcover.storage.StorageEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import kotlin.math.roundToInt

class LibreraSource(
    private val context: Context
) : ReaderSource {

    companion object {
        const val DEFAULT_DATA_FOLDER = "/storage/emulated/0/Librera"
        private const val PROFILE_DIR_NAME = "profile.Librera"
        private const val RECENT_FILE_NAME = "app-Recent.json"
        private const val PROGRESS_FILE_NAME = "app-Progress.json"
        private const val MAX_JSON_BYTES = 512 * 1024
        private const val EPOCH_SECONDS_THRESHOLD = 10_000_000_000L

        val PACKAGE_NAMES: Set<String> = setOf(
            "com.foobnix.pro.pdf.reader",
            "com.foobnix.pdf.reader",
            "com.foobnix.libre.pdf.reader"
        )

        @SuppressLint("SdCardPath")
        internal fun normalizeLibreraPath(rawPath: String): String {
            var path = rawPath.trim()
            if (path.startsWith("file://", ignoreCase = true)) {
                path = path.removePrefix("file://").removePrefix("FILE://")
            }
            path = when {
                path.startsWith("internal-storage:/", ignoreCase = true) ->
                    "/storage/emulated/0/" + path.substring("internal-storage:/".length).trimStart('/')
                path.startsWith("internal-storage:", ignoreCase = true) ->
                    "/storage/emulated/0/" + path.substring("internal-storage:".length).trimStart('/')
                else -> path
            }
            return when {
                path.startsWith("/sdcard/") -> "/storage/emulated/0/" + path.removePrefix("/sdcard/")
                path == "/sdcard" -> "/storage/emulated/0"
                path.startsWith("/storage/self/primary/") ->
                    "/storage/emulated/0/" + path.removePrefix("/storage/self/primary/")
                path == "/storage/self/primary" -> "/storage/emulated/0"
                else -> path
            }
        }

        internal fun normalizeEpochMillis(rawTime: Long): Long {
            if (rawTime <= 0L) return 0L
            return if (rawTime < EPOCH_SECONDS_THRESHOLD) rawTime * 1000L else rawTime
        }

        internal data class RecentBookEntry(
            val rawPath: String,
            val normalizedPath: String,
            val timeMillis: Long
        )

        internal fun parseLatestRecentEntry(recentJson: String): RecentBookEntry? {
            if (recentJson.isBlank() || recentJson.length > MAX_JSON_BYTES) return null
            return try {
                val arr = JSONArray(recentJson)
                var best: RecentBookEntry? = null
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val rawPath = obj.optString("path", "").trim()
                    if (rawPath.isBlank()) continue
                    val normalized = normalizeLibreraPath(rawPath)
                    val timeMs = normalizeEpochMillis(obj.optLong("time", 0L))
                    if (best == null || timeMs > best.timeMillis) {
                        best = RecentBookEntry(
                            rawPath = rawPath,
                            normalizedPath = normalized,
                            timeMillis = timeMs
                        )
                    }
                }
                best
            } catch (_: Exception) {
                null
            }
        }

        internal data class ProgressMatch(
            val progress: ReadingProgress?,
            val timestampMillis: Long
        )

        internal fun parseProgressForBook(
            progressJson: String,
            recentEntry: RecentBookEntry
        ): ProgressMatch? {
            if (progressJson.isBlank() || progressJson.length > MAX_JSON_BYTES) return null
            return try {
                val root = JSONObject(progressJson)
                val fileName = File(recentEntry.normalizedPath).name
                val entryObj = root.optJSONObject(fileName)
                    ?: root.optJSONObject(recentEntry.rawPath)
                    ?: root.optJSONObject(recentEntry.normalizedPath)
                    ?: return null

                val totalPages = entryObj.optInt("pc", 0).takeIf { it > 0 }
                val rawFraction = entryObj.optDouble("p", Double.NaN)
                val fraction = if (!rawFraction.isNaN() && rawFraction in 0.0..1.0) rawFraction else null
                val progressTimeMs = normalizeEpochMillis(entryObj.optLong("t", 0L))

                val progress = if (totalPages != null && fraction != null) {
                    val currentPage = (fraction * totalPages.toDouble())
                        .roundToInt()
                        .coerceIn(if (fraction > 0.0) 1 else 0, totalPages)
                    val percentage = (fraction * 100.0).roundToInt().coerceIn(0, 100)
                    ReadingProgress(
                        currentPage = currentPage,
                        totalPages = totalPages,
                        percentage = percentage
                    )
                } else {
                    null
                }

                ProgressMatch(
                    progress = progress,
                    timestampMillis = progressTimeMs
                )
            } catch (_: Exception) {
                null
            }
        }
    }

    override val id: String = ReaderSourceIds.LIBRERA
    override val displayName: String = "Librera"
    override val candidatePackages: List<String> = PACKAGE_NAMES.toList()
    override val defaultDataFolders: List<String> = listOf(DEFAULT_DATA_FOLDER)
    override val supportsAutoTriggerOnPlay: Boolean = false

    private fun resolveRootDir(customFolderPath: String?): String {
        val raw = customFolderPath?.takeIf { it.isNotBlank() } ?: DEFAULT_DATA_FOLDER
        return normalizeLibreraPath(raw).trimEnd('/')
    }

    override fun watchedDirectories(customFolderPath: String?): List<WatchedDirectorySpec> =
        watchedDirectories(customFolderPath, explicitAllowedRoots = null)

    internal fun watchedDirectories(
        customFolderPath: String?,
        explicitAllowedRoots: List<File>?
    ): List<WatchedDirectorySpec> {
        val root = resolveRootDir(customFolderPath)
        if (root.isBlank() || root.indexOf('\u0000') >= 0) return emptyList()

        val canonicalRoot = runCatching { File(root).canonicalFile }.getOrNull() ?: return emptyList()
        if (!DirectFileStorageAccessor.isCanonicalPathAllowed(canonicalRoot.path, explicitRoots = explicitAllowedRoots)) {
            return emptyList()
        }

        val canonicalProfileRoot = runCatching { File(canonicalRoot, PROFILE_DIR_NAME).canonicalFile }
            .getOrNull() ?: return emptyList()
        if (!DirectFileStorageAccessor.isCanonicalPathAllowed(canonicalProfileRoot.path, explicitRoots = explicitAllowedRoots)) {
            return emptyList()
        }

        val specs = mutableListOf(
            WatchedDirectorySpec(
                directoryPath = canonicalProfileRoot.path,
                fileNameFilter = { it.startsWith("device.") }
            )
        )
        runCatching {
            canonicalProfileRoot.listFiles()
                ?.filter { it.name.startsWith("device.") }
                ?.forEach { deviceDir ->
                    val canonicalDeviceDir = runCatching { deviceDir.canonicalFile }.getOrNull() ?: return@forEach
                    if (canonicalDeviceDir.isDirectory &&
                        DirectFileStorageAccessor.isCanonicalPathAllowed(
                            canonicalDeviceDir.path,
                            explicitRoots = explicitAllowedRoots
                        )
                    ) {
                        specs.add(
                            WatchedDirectorySpec(
                                directoryPath = canonicalDeviceDir.path,
                                fileNameFilter = { it == RECENT_FILE_NAME || it == PROGRESS_FILE_NAME }
                            )
                        )
                    }
                }
        }
        return specs
    }

    override suspend fun inspectAvailability(
        storageAccessor: StorageAccessor,
        customFolderPath: String?
    ): ReaderSourceAvailability {
        if (!isPackageInstalled(context)) {
            return ReaderSourceAvailability.NOT_INSTALLED
        }
        val root = resolveRootDir(customFolderPath)
        if (storageAccessor.flavorName.equals("play", ignoreCase = true) &&
            root.contains("/Android/data/", ignoreCase = true)
        ) {
            return ReaderSourceAvailability.UNSUPPORTED_ON_FLAVOR
        }
        if (!storageAccessor.isPathCoveredByGrant(root)) {
            return ReaderSourceAvailability.FOLDER_ACCESS_MISSING
        }
        return ReaderSourceAvailability.READY
    }

    override suspend fun queryCurrentBook(
        storageAccessor: StorageAccessor,
        customFolderPath: String?
    ): BookQueryResult = withContext(Dispatchers.IO) {
        val localized = AppLocalization.localizedContext(context)
        val installed = isPackageInstalled(context)
        val root = resolveRootDir(customFolderPath)
        if (storageAccessor.flavorName.equals("play", ignoreCase = true) &&
            root.contains("/Android/data/", ignoreCase = true)
        ) {
            return@withContext BookQueryResult.Error(
                reason = localized.getString(R.string.librera_play_android_data_unsupported)
            )
        }
        if (!storageAccessor.isPathCoveredByGrant(root)) {
            return@withContext BookQueryResult.EmptyLibrary(
                providerResolved = false,
                neoReaderInstalled = installed,
                diagnosticNote = localized.getString(R.string.librera_folder_missing, root)
            )
        }

        val profileRoot = "$root/$PROFILE_DIR_NAME"
        val deviceDirs = storageAccessor.listChildren(profileRoot)
            .filter { it.isDirectory && it.name.startsWith("device.") }

        if (deviceDirs.isEmpty()) {
            return@withContext BookQueryResult.EmptyLibrary(
                providerResolved = true,
                neoReaderInstalled = installed,
                diagnosticNote = localized.getString(R.string.librera_no_profile_note, profileRoot)
            )
        }

        var selectedRecentEntry: StorageEntry? = null
        var selectedProgressEntry: StorageEntry? = null
        var bestDirScore = -1L

        for (dir in deviceDirs) {
            val children = storageAccessor.listChildren(dir.absolutePath)
            val recentEntry = children.firstOrNull { !it.isDirectory && it.name == RECENT_FILE_NAME } ?: continue
            val progressEntry = children.firstOrNull { !it.isDirectory && it.name == PROGRESS_FILE_NAME }
            val dirScore = maxOf(
                recentEntry.lastModifiedMillis,
                progressEntry?.lastModifiedMillis ?: 0L,
                dir.lastModifiedMillis
            )
            if (selectedRecentEntry == null || dirScore > bestDirScore) {
                selectedRecentEntry = recentEntry
                selectedProgressEntry = progressEntry
                bestDirScore = dirScore
            }
        }

        val recentFileEntry = selectedRecentEntry
            ?: return@withContext BookQueryResult.EmptyLibrary(
                providerResolved = true,
                neoReaderInstalled = installed,
                diagnosticNote = localized.getString(R.string.librera_no_recent_file_note, RECENT_FILE_NAME)
            )

        val recentText = readBoundedText(storageAccessor, recentFileEntry.absolutePath)
            ?: return@withContext BookQueryResult.EmptyLibrary(
                providerResolved = true,
                neoReaderInstalled = installed,
                diagnosticNote = localized.getString(R.string.librera_read_recent_failed_note, RECENT_FILE_NAME)
            )

        val recentBook = parseLatestRecentEntry(recentText)
            ?: return@withContext BookQueryResult.EmptyLibrary(
                providerResolved = true,
                neoReaderInstalled = installed,
                diagnosticNote = localized.getString(R.string.librera_empty_note)
            )

        val progressMatch = selectedProgressEntry?.let { entry ->
            readBoundedText(storageAccessor, entry.absolutePath)?.let { progressText ->
                parseProgressForBook(progressText, recentBook)
            }
        }

        val effectiveLastAccess = maxOf(
            recentBook.timeMillis,
            progressMatch?.timestampMillis ?: 0L
        )
        val normalizedPath = recentBook.normalizedPath
        val title = NeoReaderRepository.fallbackTitleFromPath(normalizedPath)
        val ext = NeoReaderRepository.extractExtension(normalizedPath)

        BookQueryResult.Success(
            ActiveBook(
                uuid = computeThirdPartyBookUuid(ReaderSourceIds.LIBRERA, normalizedPath),
                title = title,
                authors = "",
                nativeAbsolutePath = normalizedPath,
                lastAccessMillis = effectiveLastAccess,
                extension = ext,
                querySyntaxUsed = "Librera $RECENT_FILE_NAME",
                readingProgress = progressMatch?.progress,
                sourceId = ReaderSourceIds.LIBRERA
            )
        )
    }

    private fun readBoundedText(storageAccessor: StorageAccessor, path: String): String? {
        return try {
            storageAccessor.openInputStream(path)?.use { stream ->
                val buffer = ByteArray(MAX_JSON_BYTES)
                var offset = 0
                while (offset < buffer.size) {
                    val read = stream.read(buffer, offset, buffer.size - offset)
                    if (read <= 0) break
                    offset += read
                }
                if (offset == 0) null else String(buffer, 0, offset, Charsets.UTF_8)
            }
        } catch (_: Exception) {
            null
        }
    }
}
