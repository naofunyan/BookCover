package com.naofunyan.bookcover.data

import android.content.Context
import android.graphics.BitmapFactory
import com.naofunyan.bookcover.R
import com.naofunyan.bookcover.localization.AppLocalization
import com.naofunyan.bookcover.storage.DirectFileStorageAccessor
import com.naofunyan.bookcover.storage.FileStamp
import com.naofunyan.bookcover.storage.SafStorageAccessor
import com.naofunyan.bookcover.storage.StorageAccessor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.InputStream
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlin.time.Duration.Companion.milliseconds

class ReadestSource(
    private val context: Context,
    private val retryDelayMs: Long = MID_WRITE_RETRY_DELAY_MS,
    private val imageBoundsValidator: (InputStream) -> Boolean = ::defaultImageBoundsValidator
) : ReaderSource {

    internal data class ResolvedCoverCandidate(
        val coverPath: String,
        val folderPath: String,
        val stamp: FileStamp
    )

    companion object {
        const val DEFAULT_DATA_FOLDER = "/storage/emulated/0/Pictures"
        const val COVER_FILE_NAME = "last-book-cover.png"
        const val MAX_COVER_BYTES = 25L * 1024L * 1024L
        private const val HASH_BUFFER_BYTES = 8192
        const val MID_WRITE_RETRY_DELAY_MS = 350L

        val PACKAGE_NAMES: Set<String> = setOf("com.bilingify.readest")
        private val COMMON_COVER_SUBFOLDERS = listOf("Readest", "Pictures", "Pictures/Readest")
        private val SKIPPED_ROOT_NAMES = setOf("android", "koreader", "librera")
        private const val DEEP_SCAN_TTL_WHEN_FOUND_NS = 60_000_000_000L
        private const val DEEP_SCAN_TTL_WHEN_MISSING_NS = 5_000_000_000L

        private fun isSkippedRootDir(rootDir: String): Boolean =
            rootDir.substringAfterLast('/').lowercase(Locale.ROOT) in SKIPPED_ROOT_NAMES

        private data class DeepScanRecord(
            val rootsKey: String,
            val scannedAtNano: Long
        )

        private data class VerifiedCoverHash(
            val storageKey: String,
            val coverPath: String,
            val stamp: FileStamp,
            val sha256: String
        )

        private val knownDiscoveredCoverPaths: MutableSet<String> = ConcurrentHashMap.newKeySet()

        @Volatile
        private var lastDeepScanRecord: DeepScanRecord? = null

        @Volatile
        private var lastVerifiedCoverHash: VerifiedCoverHash? = null

        internal fun clearDiscoveryCache() {
            knownDiscoveredCoverPaths.clear()
            lastDeepScanRecord = null
            lastVerifiedCoverHash = null
        }

        private fun storageCacheKey(storageAccessor: StorageAccessor): String =
            if (storageAccessor is SafStorageAccessor || storageAccessor is DirectFileStorageAccessor) {
                "real:${storageAccessor.flavorName}"
            } else {
                "fake:${System.identityHashCode(storageAccessor)}"
            }

        internal fun resolveRootDir(customFolderPath: String?): String {
            val raw = customFolderPath?.takeIf { it.isNotBlank() } ?: DEFAULT_DATA_FOLDER
            return KoReaderSource.normalizeStoragePath(raw).trimEnd('/', '\\')
        }

        @Suppress("unused")
        internal fun resolveCoverPath(customFolderPath: String?): String =
            "${resolveRootDir(customFolderPath)}/$COVER_FILE_NAME"

        internal fun shouldPersistCustomFolderSelection(
            flavorName: String,
            selectedFolderPath: String,
            existingCustomFolderPath: String?,
            isDefaultFolderAlreadyGranted: Boolean
        ): Boolean {
            val normalized = resolveRootDir(selectedFolderPath)
            val isInitialDefaultGrantOnPlay = flavorName.equals("play", ignoreCase = true) &&
                normalized.equals(DEFAULT_DATA_FOLDER, ignoreCase = true) &&
                existingCustomFolderPath.isNullOrBlank() &&
                !isDefaultFolderAlreadyGranted
            return !isInitialDefaultGrantOnPlay
        }

        internal fun extractParentDir(filePath: String): String {
            val normalized = KoReaderSource.normalizeStoragePath(filePath).trimEnd('/', '\\')
            val idx = normalized.lastIndexOfAny(charArrayOf('/', '\\'))
            return if (idx > 0) normalized.substring(0, idx) else normalized
        }

        internal fun resolveCoverCandidate(
            storageAccessor: StorageAccessor,
            customFolderPath: String?,
            forceDeepScan: Boolean = false,
            skipDeepScanIfFound: Boolean = false
        ): ResolvedCoverCandidate? {
            if (!customFolderPath.isNullOrBlank()) {
                val rootDir = resolveRootDir(customFolderPath)
                if (!storageAccessor.isPathCoveredByGrant(rootDir)) {
                    return null
                }
                val coverPath = "$rootDir/$COVER_FILE_NAME"
                val stamp = storageAccessor.getDirectFileStamp(coverPath) ?: storageAccessor.getFileStamp(coverPath)
                return if (stamp.lastModifiedMillis <= 0L && stamp.sizeBytes <= 0L) {
                    null
                } else {
                    ResolvedCoverCandidate(
                        coverPath = coverPath,
                        folderPath = rootDir,
                        stamp = stamp
                    )
                }
            }

            // Auto-detect mode: Tier 1 O(1) direct probes across default, granted roots, common subfolders, and cached paths
            val candidates = LinkedHashMap<String, ResolvedCoverCandidate>()
            val probedPaths = HashSet<String>()
            fun registerCandidate(rawPath: String, stamp: FileStamp) {
                if (stamp.lastModifiedMillis <= 0L && stamp.sizeBytes <= 0L) return
                val normalizedPath = KoReaderSource.normalizeStoragePath(rawPath)
                val key = normalizedPath.lowercase(Locale.ROOT)
                val candidate = ResolvedCoverCandidate(
                    coverPath = normalizedPath,
                    folderPath = extractParentDir(normalizedPath),
                    stamp = stamp
                )
                val existing = candidates[key]
                if (existing == null ||
                    candidate.stamp.lastModifiedMillis > existing.stamp.lastModifiedMillis ||
                    (candidate.stamp.lastModifiedMillis == existing.stamp.lastModifiedMillis &&
                        candidate.stamp.sizeBytes > existing.stamp.sizeBytes)
                ) {
                    candidates[key] = candidate
                }
            }
            fun probeDirectOnce(rawPath: String) {
                val normalized = KoReaderSource.normalizeStoragePath(rawPath)
                if (!probedPaths.add(normalized.lowercase(Locale.ROOT))) return
                storageAccessor.getDirectFileStamp(normalized)?.let { registerCandidate(normalized, it) }
            }

            if (storageAccessor.isPathCoveredByGrant(DEFAULT_DATA_FOLDER)) {
                val defaultCover = "$DEFAULT_DATA_FOLDER/$COVER_FILE_NAME"
                probedPaths.add(KoReaderSource.normalizeStoragePath(defaultCover).lowercase(Locale.ROOT))
                val stamp = storageAccessor.getDirectFileStamp(defaultCover)
                    ?: storageAccessor.getFileStamp(defaultCover)
                registerCandidate(defaultCover, stamp)
            }

            val grantedRoots = storageAccessor.getGrantedRootPaths()
            for (grantedRoot in grantedRoots) {
                val rootDir = resolveRootDir(grantedRoot)
                if (isSkippedRootDir(rootDir)) continue
                probeDirectOnce("$rootDir/$COVER_FILE_NAME")
                val isPicturesRoot = rootDir.endsWith("/Pictures", ignoreCase = true)
                for (sub in COMMON_COVER_SUBFOLDERS) {
                    if (isPicturesRoot && sub.startsWith("Pictures", ignoreCase = true)) continue
                    probeDirectOnce("$rootDir/$sub/$COVER_FILE_NAME")
                }
            }

            for (knownPath in knownDiscoveredCoverPaths.toList()) {
                if (!storageAccessor.isPathCoveredByGrant(knownPath)) continue
                val normalizedKnown = KoReaderSource.normalizeStoragePath(knownPath)
                val knownKey = normalizedKnown.lowercase(Locale.ROOT)
                if (knownKey in probedPaths) {
                    if (knownKey !in candidates) {
                        knownDiscoveredCoverPaths.remove(knownPath)
                    }
                    continue
                }
                probedPaths.add(knownKey)
                val stamp = storageAccessor.getDirectFileStamp(normalizedKnown)
                if (stamp != null && (stamp.lastModifiedMillis > 0L || stamp.sizeBytes > 0L)) {
                    registerCandidate(normalizedKnown, stamp)
                } else {
                    knownDiscoveredCoverPaths.remove(knownPath)
                }
            }

            // Tier 2: TTL-throttled bounded discovery scan
            val isRealAccessor = storageAccessor is SafStorageAccessor || storageAccessor is DirectFileStorageAccessor
            val rootsKey = if (isRealAccessor) {
                "${storageAccessor.flavorName}:${grantedRoots.sorted().joinToString("|")}"
            } else {
                ""
            }
            val shouldRunDeepScan = if (skipDeepScanIfFound && candidates.isNotEmpty()) {
                false
            } else if (storageAccessor is SafStorageAccessor && !forceDeepScan && candidates.isNotEmpty()) {
                false
            } else if (!isRealAccessor || forceDeepScan) {
                true
            } else {
                val prev = lastDeepScanRecord
                val nowNano = System.nanoTime()
                val ttlNs = if (candidates.isNotEmpty()) DEEP_SCAN_TTL_WHEN_FOUND_NS else DEEP_SCAN_TTL_WHEN_MISSING_NS
                prev == null || prev.rootsKey != rootsKey || (nowNano - prev.scannedAtNano) >= ttlNs
            }

            if (shouldRunDeepScan) {
                for (entry in storageAccessor.findFilesByName(COVER_FILE_NAME)) {
                    if (entry.isDirectory) continue
                    registerCandidate(
                        entry.absolutePath,
                        FileStamp(
                            lastModifiedMillis = entry.lastModifiedMillis.coerceAtLeast(0L),
                            sizeBytes = entry.sizeBytes.coerceAtLeast(0L)
                        )
                    )
                    knownDiscoveredCoverPaths.add(KoReaderSource.normalizeStoragePath(entry.absolutePath))
                }
                if (isRealAccessor) {
                    lastDeepScanRecord = DeepScanRecord(rootsKey, System.nanoTime())
                }
            }

            return candidates.values.maxWithOrNull(
                compareBy<ResolvedCoverCandidate> { it.stamp.lastModifiedMillis }
                    .thenBy { it.stamp.sizeBytes > 0L }
                    .thenBy { it.folderPath.equals(DEFAULT_DATA_FOLDER, ignoreCase = true) }
                    .thenByDescending { it.coverPath.lowercase(Locale.ROOT) }
            )
        }

        private fun defaultImageBoundsValidator(stream: InputStream): Boolean {
            return try {
                val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeStream(stream, null, options)
                options.outWidth > 0 && options.outHeight > 0
            } catch (_: Throwable) {
                false
            }
        }
    }

    override val id: String = ReaderSourceIds.READEST
    override val displayName: String = "Readest"
    override val candidatePackages: List<String> = PACKAGE_NAMES.toList()
    override val defaultDataFolders: List<String> = listOf(DEFAULT_DATA_FOLDER)
    override val supportsAutoTriggerOnPlay: Boolean = true

    override fun watchedDirectories(customFolderPath: String?): List<WatchedDirectorySpec> {
        val filter: (String) -> Boolean = { it.equals(COVER_FILE_NAME, ignoreCase = true) }
        return if (!customFolderPath.isNullOrBlank()) {
            listOf(
                WatchedDirectorySpec(
                    directoryPath = resolveRootDir(customFolderPath),
                    fileNameFilter = filter
                )
            )
        } else {
            listOf(
                WatchedDirectorySpec(
                    directoryPath = DEFAULT_DATA_FOLDER,
                    fileNameFilter = filter
                ),
                WatchedDirectorySpec(
                    directoryPath = "$DEFAULT_DATA_FOLDER/Readest",
                    fileNameFilter = filter
                )
            )
        }
    }

    override fun activeBookWatchedDirectories(
        book: ActiveBook,
        customFolderPath: String?
    ): List<WatchedDirectorySpec> {
        if (book.sourceId != ReaderSourceIds.READEST) return emptyList()
        val rawPath = book.coverImagePath?.takeIf { it.isNotBlank() }
            ?: book.nativeAbsolutePath.takeIf { it.isNotBlank() }
            ?: return emptyList()
        val coverDir = extractParentDir(rawPath)
        if (coverDir.isBlank() ||
            watchedDirectories(customFolderPath).any { it.directoryPath.equals(coverDir, ignoreCase = true) }
        ) {
            return emptyList()
        }
        return listOf(
            WatchedDirectorySpec(
                directoryPath = coverDir,
                fileNameFilter = { it.equals(COVER_FILE_NAME, ignoreCase = true) }
            )
        )
    }

    override suspend fun resolveDetectedFolderPath(
        storageAccessor: StorageAccessor,
        customFolderPath: String?,
        lastDetectedBook: ActiveBook?
    ): String? {
        if (!customFolderPath.isNullOrBlank()) {
            return resolveRootDir(customFolderPath)
        }
        val bookPath = lastDetectedBook?.coverImagePath?.takeIf { it.isNotBlank() }
            ?: lastDetectedBook?.nativeAbsolutePath?.takeIf { it.isNotBlank() }
        if (bookPath != null) {
            return extractParentDir(bookPath)
        }
        return withContext(Dispatchers.IO) {
            resolveCoverCandidate(storageAccessor, null, forceDeepScan = false)?.folderPath
        }
    }

    override suspend fun inspectAvailability(
        storageAccessor: StorageAccessor,
        customFolderPath: String?
    ): ReaderSourceAvailability = withContext(Dispatchers.IO) {
        if (!isPackageInstalled(context)) {
            return@withContext ReaderSourceAvailability.NOT_INSTALLED
        }
        if (!customFolderPath.isNullOrBlank()) {
            val rootDir = resolveRootDir(customFolderPath)
            if (!storageAccessor.isPathCoveredByGrant(rootDir)) {
                return@withContext ReaderSourceAvailability.FOLDER_ACCESS_MISSING
            }
            return@withContext if (resolveCoverCandidate(storageAccessor, customFolderPath) != null) {
                ReaderSourceAvailability.READY
            } else {
                ReaderSourceAvailability.SETUP_REQUIRED
            }
        }
        if (!storageAccessor.hasStoragePermission()) {
            return@withContext ReaderSourceAvailability.FOLDER_ACCESS_MISSING
        }
        if (resolveCoverCandidate(
                storageAccessor,
                null,
                forceDeepScan = true,
                skipDeepScanIfFound = true
            ) != null
        ) {
            return@withContext ReaderSourceAvailability.READY
        }
        if (!storageAccessor.isPathCoveredByGrant(DEFAULT_DATA_FOLDER)) {
            return@withContext ReaderSourceAvailability.FOLDER_ACCESS_MISSING
        }
        ReaderSourceAvailability.SETUP_REQUIRED
    }

    override suspend fun queryCurrentBook(
        storageAccessor: StorageAccessor,
        customFolderPath: String?
    ): BookQueryResult = withContext(Dispatchers.IO) {
        val localized = AppLocalization.localizedContext(context)
        val installed = isPackageInstalled(context)
        if (!customFolderPath.isNullOrBlank()) {
            val rootDir = resolveRootDir(customFolderPath)
            if (!storageAccessor.isPathCoveredByGrant(rootDir)) {
                return@withContext BookQueryResult.EmptyLibrary(
                    providerResolved = false,
                    neoReaderInstalled = installed,
                    diagnosticNote = localized.getString(R.string.readest_folder_missing, rootDir)
                )
            }
        } else if (!storageAccessor.hasStoragePermission()) {
            return@withContext BookQueryResult.EmptyLibrary(
                providerResolved = false,
                neoReaderInstalled = installed,
                diagnosticNote = localized.getString(R.string.readest_folder_missing, DEFAULT_DATA_FOLDER)
            )
        }

        val missingNote = localized.getString(R.string.reading_app_readest_missing_cover_note)
        val candidate = resolveCoverCandidate(storageAccessor, customFolderPath, forceDeepScan = false)
            ?: return@withContext if (customFolderPath.isNullOrBlank() &&
                !storageAccessor.isPathCoveredByGrant(DEFAULT_DATA_FOLDER)
            ) {
                BookQueryResult.EmptyLibrary(
                    providerResolved = false,
                    neoReaderInstalled = installed,
                    diagnosticNote = localized.getString(R.string.readest_folder_missing, DEFAULT_DATA_FOLDER)
                )
            } else {
                BookQueryResult.EmptyLibrary(
                    providerResolved = true,
                    neoReaderInstalled = installed,
                    diagnosticNote = missingNote
                )
            }

        val coverPath = candidate.coverPath
        val cacheKey = storageCacheKey(storageAccessor)

        for (attempt in 0..1) {
            val stampBefore = if (attempt == 0) {
                candidate.stamp
            } else {
                storageAccessor.getFileStamp(coverPath)
            }
            if (stampBefore.lastModifiedMillis <= 0L && stampBefore.sizeBytes <= 0L) {
                return@withContext BookQueryResult.EmptyLibrary(
                    providerResolved = true,
                    neoReaderInstalled = installed,
                    diagnosticNote = missingNote
                )
            }
            if (stampBefore.sizeBytes > MAX_COVER_BYTES) {
                return@withContext BookQueryResult.EmptyLibrary(
                    providerResolved = true,
                    neoReaderInstalled = installed,
                    diagnosticNote = missingNote
                )
            }
            if (stampBefore.sizeBytes <= 0L) {
                if (attempt == 0 && retryDelayMs > 0L) {
                    delay(retryDelayMs.milliseconds)
                    continue
                }
                return@withContext BookQueryResult.EmptyLibrary(
                    providerResolved = true,
                    neoReaderInstalled = installed,
                    diagnosticNote = missingNote
                )
            }

            val cached = lastVerifiedCoverHash
            if (attempt == 0 &&
                stampBefore.lastModifiedMillis > 0L &&
                cached != null &&
                cached.storageKey == cacheKey &&
                cached.coverPath == coverPath &&
                cached.stamp == stampBefore
            ) {
                val confirmStamp = storageAccessor.getDirectFileStamp(coverPath)
                    ?: storageAccessor.getFileStamp(coverPath)
                if (confirmStamp == stampBefore) {
                    return@withContext BookQueryResult.Success(
                        ActiveBook(
                            uuid = "${ReaderSourceIds.READEST}:${cached.sha256}",
                            title = localized.getString(R.string.reading_app_readest_fallback_title),
                            authors = "",
                            nativeAbsolutePath = coverPath,
                            lastAccessMillis = confirmStamp.lastModifiedMillis,
                            extension = "",
                            querySyntaxUsed = "ReadestCoverFile",
                            readingProgress = null,
                            sourceId = ReaderSourceIds.READEST,
                            coverImagePath = coverPath,
                            isHeuristic = false
                        )
                    )
                }
            }

            val sha256 = computeSha256(storageAccessor, coverPath)
            val boundsValid = sha256 != null && try {
                storageAccessor.openInputStream(coverPath)?.use { stream ->
                    imageBoundsValidator(stream)
                } == true
            } catch (_: Exception) {
                false
            }
            val stampAfter = storageAccessor.getFileStamp(coverPath)

            if (sha256 != null && boundsValid && stampBefore == stampAfter) {
                lastVerifiedCoverHash = VerifiedCoverHash(cacheKey, coverPath, stampAfter, sha256)
                return@withContext BookQueryResult.Success(
                    ActiveBook(
                        uuid = "${ReaderSourceIds.READEST}:$sha256",
                        title = localized.getString(R.string.reading_app_readest_fallback_title),
                        authors = "",
                        nativeAbsolutePath = coverPath,
                        lastAccessMillis = stampAfter.lastModifiedMillis,
                        extension = "",
                        querySyntaxUsed = "ReadestCoverFile",
                        readingProgress = null,
                        sourceId = ReaderSourceIds.READEST,
                        coverImagePath = coverPath,
                        isHeuristic = false
                    )
                )
            }

            if (attempt == 0 && retryDelayMs > 0L) {
                delay(retryDelayMs.milliseconds)
            }
        }

        BookQueryResult.EmptyLibrary(
            providerResolved = true,
            neoReaderInstalled = installed,
            diagnosticNote = missingNote
        )
    }

    private fun computeSha256(storageAccessor: StorageAccessor, path: String): String? {
        return try {
            storageAccessor.openInputStream(path)?.use { stream ->
                val digest = MessageDigest.getInstance("SHA-256")
                val buffer = ByteArray(HASH_BUFFER_BYTES)
                var totalBytes = 0L
                while (true) {
                    val read = stream.read(buffer)
                    if (read <= 0) break
                    totalBytes += read
                    if (totalBytes > MAX_COVER_BYTES) {
                        return null
                    }
                    digest.update(buffer, 0, read)
                }
                if (totalBytes <= 0L) return null
                digest.digest().joinToString("") { "%02x".format(Locale.US, it) }
            }
        } catch (_: Exception) {
            null
        }
    }
}
