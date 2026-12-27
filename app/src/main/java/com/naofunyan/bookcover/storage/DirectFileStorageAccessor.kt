package com.naofunyan.bookcover.storage

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import android.util.Log
import androidx.core.content.ContextCompat
import com.naofunyan.bookcover.R
import com.naofunyan.bookcover.localization.AppLocalization
import com.naofunyan.bookcover.preferences.PrivacyExclusionMatcher
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import java.util.Locale

class DirectFileStorageAccessor(
    private val context: Context,
    override val flavorName: String = "github",
    private val allowedReadRoots: List<File>? = null
) : StorageAccessor {

    companion object {
        private const val TAG = "DirectStorageAccessor"
        private const val MAX_DIRECT_SCAN_DIRS = 160
        private val PRIORITY_SCAN_DIR_NAMES = setOf(
            "pictures", "books", "download", "documents", "ebooks", "readest", "dcim", "manga"
        )
        private val SKIPPED_SCAN_DIR_NAMES = setOf(
            "android", "koreader", "librera", "moonreader", "tachiyomi", "mihon",
            "alarms", "music", "movies", "notifications", "podcasts", "recordings",
            "ringtones", "backups", "baidutts", "dicts", "notetemplate"
        )
        private val EMULATED_USER_ROOT_REGEX = Regex("""^/storage/emulated/\d+/.+""")
        private val REMOVABLE_VOLUME_ROOT_REGEX = Regex("""^/storage/(?!self/|emulated/)[^/]+/.+""")
        private val MNT_MEDIA_ROOT_REGEX = Regex("""^/mnt/(?:sdcard|media_rw/[^/]+)/.+""")

        private fun normalizeDirCanonical(dir: File): String? {
            return try {
                dir.canonicalPath
            } catch (_: Exception) {
                null
            }
        }

        private fun normalizeDirPrefix(dir: File): String? {
            val canonical = normalizeDirCanonical(dir) ?: return null
            return if (canonical.endsWith(File.separator)) canonical else canonical + File.separator
        }

        internal fun isCanonicalPathAllowed(
            canonicalPath: String,
            explicitRoots: List<File>? = null,
            primaryExternalRoot: File? = runCatching { Environment.getExternalStorageDirectory() }.getOrNull()
        ): Boolean {
            if (canonicalPath.isBlank() || canonicalPath.indexOf('\u0000') >= 0) return false

            if (explicitRoots != null) {
                val explicitPairs = explicitRoots.mapNotNull { root ->
                    val canonicalRoot = normalizeDirCanonical(root) ?: return@mapNotNull null
                    val prefix = if (canonicalRoot.endsWith(File.separator)) canonicalRoot else canonicalRoot + File.separator
                    canonicalRoot to prefix
                }
                return isCanonicalPathAllowedWithPrecomputed(canonicalPath, explicitPairs, null, null)
            }

            val primaryCanonical = primaryExternalRoot?.let(::normalizeDirCanonical)
            val primaryPrefix = primaryExternalRoot?.let(::normalizeDirPrefix)
            return isCanonicalPathAllowedWithPrecomputed(canonicalPath, null, primaryCanonical, primaryPrefix)
        }

        private fun isCanonicalPathAllowedWithPrecomputed(
            canonicalPath: String,
            explicitCanonicalPairs: List<Pair<String, String>>?,
            primaryCanonicalRoot: String?,
            primaryPrefix: String?
        ): Boolean {
            if (canonicalPath.isBlank() || canonicalPath.indexOf('\u0000') >= 0) return false

            if (explicitCanonicalPairs != null) {
                return explicitCanonicalPairs.any { (canonicalRoot, prefix) ->
                    canonicalPath == canonicalRoot || canonicalPath.startsWith(prefix)
                }
            }

            if ((primaryCanonicalRoot != null && canonicalPath == primaryCanonicalRoot) ||
                (primaryPrefix != null && canonicalPath.startsWith(primaryPrefix))
            ) {
                return true
            }

            // Standard Android external storage & removable SD / OTG volumes (blocks /data, /proc, /etc, /sys, etc.)
            return EMULATED_USER_ROOT_REGEX.matches(canonicalPath) ||
                REMOVABLE_VOLUME_ROOT_REGEX.matches(canonicalPath) ||
                MNT_MEDIA_ROOT_REGEX.matches(canonicalPath)
        }
    }

    /**
     * Resolves and canonicalizes [path], rejecting symlinks or traversal paths that escape
     * allowed external storage roots (e.g., `/data/data/...`, `/proc/...`, `/etc/...`).
     */
    internal fun resolveAllowedReadableFile(path: String): File? {
        if (path.isBlank() || path.indexOf('\u0000') >= 0) return null
        val canonical = try {
            File(path).canonicalFile
        } catch (_: Exception) {
            return null
        }
        if (!isCanonicalPathAllowed(canonical.path, explicitRoots = allowedReadRoots)) {
            runCatching { Log.w(TAG, "Rejected direct file read outside allowed external storage roots") }
            return null
        }
        return if (canonical.exists() && canonical.isFile && canonical.canRead()) canonical else null
    }

    internal fun resolveAllowedReadableDir(dirPath: String): File? {
        if (dirPath.isBlank() || dirPath.indexOf('\u0000') >= 0) return null
        val canonical = try {
            File(dirPath).canonicalFile
        } catch (_: Exception) {
            return null
        }
        if (!isCanonicalPathAllowed(canonical.path, explicitRoots = allowedReadRoots)) {
            runCatching { Log.w(TAG, "Rejected direct directory access outside allowed external storage roots") }
            return null
        }
        return if (canonical.exists() && canonical.isDirectory && canonical.canRead()) canonical else null
    }

    override fun isPathCoveredByGrant(path: String): Boolean {
        if (!hasStoragePermission() || path.isBlank() || path.indexOf('\u0000') >= 0) return false
        val canonical = try {
            File(path).canonicalFile
        } catch (_: Exception) {
            return false
        }
        return isCanonicalPathAllowed(canonical.path, explicitRoots = allowedReadRoots)
    }

    override fun isFileConfirmedMissing(path: String): Boolean {
        if (path.isBlank() || path.indexOf('\u0000') >= 0 || !hasStoragePermission()) return false
        val canonical = try {
            File(path).canonicalFile
        } catch (_: Exception) {
            return false
        }
        if (!isCanonicalPathAllowed(canonical.path, explicitRoots = allowedReadRoots)) return false

        if (allowedReadRoots != null) {
            val anyRootReadable = allowedReadRoots.any { it.exists() && it.isDirectory && it.canRead() }
            if (!anyRootReadable) return false
        } else {
            val normalized = PrivacyExclusionMatcher.normalizeCanonicalPath(path)
            val volumeRootPath = PrivacyExclusionMatcher.extractStorageVolumeRoot(normalized) ?: return false
            val volumeRoot = File(volumeRootPath)
            if (!volumeRoot.exists() || !volumeRoot.isDirectory || !volumeRoot.canRead() || volumeRoot.list() == null) {
                return false
            }
        }
        return !canonical.exists()
    }

    override fun listChildren(dirPath: String): List<StorageEntry> {
        val dir = resolveAllowedReadableDir(dirPath) ?: return emptyList()
        val children = dir.listFiles() ?: return emptyList()
        val explicitPairs = allowedReadRoots?.mapNotNull { root ->
            val canonicalRoot = normalizeDirCanonical(root) ?: return@mapNotNull null
            val prefix = if (canonicalRoot.endsWith(File.separator)) canonicalRoot else canonicalRoot + File.separator
            canonicalRoot to prefix
        }
        val primaryRoot = if (explicitPairs == null) {
            runCatching { Environment.getExternalStorageDirectory() }.getOrNull()
        } else {
            null
        }
        val primaryCanonical = primaryRoot?.let(::normalizeDirCanonical)
        val primaryPrefix = primaryRoot?.let(::normalizeDirPrefix)
        return children.mapNotNull { child ->
            val canonicalChild = try {
                child.canonicalFile
            } catch (_: Exception) {
                null
            } ?: return@mapNotNull null
            if (!isCanonicalPathAllowedWithPrecomputed(canonicalChild.path, explicitPairs, primaryCanonical, primaryPrefix)) {
                runCatching { Log.w(TAG, "Filtered symlink/child outside allowed external storage roots") }
                return@mapNotNull null
            }
            val isDir = canonicalChild.isDirectory
            StorageEntry(
                name = child.name,
                absolutePath = child.absolutePath,
                isDirectory = isDir,
                sizeBytes = if (!isDir && canonicalChild.isFile) canonicalChild.length() else 0L,
                lastModifiedMillis = canonicalChild.lastModified()
            )
        }
    }

    private fun collectDirectScanRoots(): List<File> {
        if (allowedReadRoots != null) {
            return allowedReadRoots
        }
        val roots = mutableListOf<File>()
        val primary = runCatching { Environment.getExternalStorageDirectory() }.getOrNull()
            ?: File("/storage/emulated/0")
        roots.add(primary)
        val storageDir = File("/storage")
        storageDir.listFiles()?.forEach { child ->
            val name = child.name.lowercase(Locale.ROOT)
            if (name != "emulated" && name != "self" && name != "enc_emulated" &&
                child.isDirectory && child.canRead()
            ) {
                roots.add(child)
            }
        }
        return roots
    }

    override fun getGrantedRootPaths(): List<String> {
        if (!hasStoragePermission()) return emptyList()
        return collectDirectScanRoots()
            .mapNotNull { runCatching { it.canonicalPath }.getOrNull() }
            .distinct()
    }

    override fun findFilesByName(fileName: String, maxDepth: Int): List<StorageEntry> {
        if (fileName.isBlank() || !hasStoragePermission()) return emptyList()

        val resultsByKey = LinkedHashMap<String, StorageEntry>()
        fun recordReadableFile(candidate: File) {
            val canonical = resolveAllowedReadableFile(candidate.path) ?: return
            val size = canonical.length().coerceAtLeast(0L)
            val modified = canonical.lastModified().coerceAtLeast(0L)
            if (size <= 0L && modified <= 0L) return
            val key = canonical.path.lowercase(Locale.ROOT)
            val existing = resultsByKey[key]
            if (existing == null || modified >= existing.lastModifiedMillis) {
                resultsByKey[key] = StorageEntry(
                    name = canonical.name,
                    absolutePath = canonical.path,
                    isDirectory = false,
                    sizeBytes = size,
                    lastModifiedMillis = modified
                )
            }
        }

        // Step 1: MediaStore.Files query when scanning real device storage
        if (allowedReadRoots == null) {
            queryMediaStoreByName(fileName, ::recordReadableFile)
        }

        // Step 2: Bounded direct BFS (covers .nomedia, MediaStore lag, SD card, and test roots)
        val depthLimit = maxDepth.coerceIn(0, if (allowedReadRoots != null) 3 else 2)
        val queue = ArrayDeque<Pair<File, Int>>()
        val visitedDirs = HashSet<String>()
        var scannedDirs = 0

        for (root in collectDirectScanRoots()) {
            queue.addLast(root to 0)
        }

        while (queue.isNotEmpty() && scannedDirs < MAX_DIRECT_SCAN_DIRS) {
            val (dir, depth) = queue.removeFirst()
            val canonicalDir = resolveAllowedReadableDir(dir.path) ?: continue
            val dirKey = canonicalDir.path.lowercase(Locale.ROOT)
            if (!visitedDirs.add(dirKey)) continue
            scannedDirs++

            recordReadableFile(File(canonicalDir, fileName))

            if (depth < depthLimit) {
                val childDirs = canonicalDir.listFiles()
                    ?.filter { child ->
                        child.isDirectory &&
                            child.canRead() &&
                            !child.name.startsWith(".") &&
                            !child.name.endsWith(".sdr", ignoreCase = true) &&
                            child.name.lowercase(Locale.ROOT) !in SKIPPED_SCAN_DIR_NAMES
                    }
                    ?.sortedWith(
                        compareByDescending<File> { it.name.lowercase(Locale.ROOT) in PRIORITY_SCAN_DIR_NAMES }
                            .thenBy { it.name.lowercase(Locale.ROOT) }
                    )
                    .orEmpty()
                for (childDir in childDirs) {
                    queue.addLast(childDir to (depth + 1))
                }
            }
        }

        return resultsByKey.values.toList()
    }

    @Suppress("DEPRECATION")
    private fun queryMediaStoreByName(fileName: String, onCandidate: (File) -> Unit) {
        try {
            val uri = MediaStore.Files.getContentUri("external")
            val projection = arrayOf(
                MediaStore.MediaColumns.DATA,
                MediaStore.MediaColumns.RELATIVE_PATH,
                MediaStore.MediaColumns.DISPLAY_NAME,
                MediaStore.MediaColumns.VOLUME_NAME
            )
            val selection = "${MediaStore.MediaColumns.DISPLAY_NAME} = ?"
            val selectionArgs = arrayOf(fileName)
            context.contentResolver.query(uri, projection, selection, selectionArgs, null)?.use { cursor ->
                val dataIdx = cursor.getColumnIndex(MediaStore.MediaColumns.DATA)
                val relIdx = cursor.getColumnIndex(MediaStore.MediaColumns.RELATIVE_PATH)
                val nameIdx = cursor.getColumnIndex(MediaStore.MediaColumns.DISPLAY_NAME)
                val volIdx = cursor.getColumnIndex(MediaStore.MediaColumns.VOLUME_NAME)
                while (cursor.moveToNext()) {
                    val dataPath = if (dataIdx >= 0 && !cursor.isNull(dataIdx)) cursor.getString(dataIdx) else null
                    if (!dataPath.isNullOrBlank()) {
                        onCandidate(File(dataPath))
                    } else {
                        val relPath = if (relIdx >= 0 && !cursor.isNull(relIdx)) cursor.getString(relIdx) else ""
                        val displayName = if (nameIdx >= 0 && !cursor.isNull(nameIdx)) cursor.getString(nameIdx) else null
                        val volumeName = if (volIdx >= 0 && !cursor.isNull(volIdx)) cursor.getString(volIdx) else null
                        if (!displayName.isNullOrBlank()) {
                            val baseDir = if (volumeName.isNullOrBlank() ||
                                volumeName.equals(MediaStore.VOLUME_EXTERNAL_PRIMARY, ignoreCase = true)
                            ) {
                                runCatching { Environment.getExternalStorageDirectory().absolutePath }
                                    .getOrDefault("/storage/emulated/0")
                            } else {
                                "/storage/$volumeName"
                            }
                            val cleanRel = relPath.trim('/')
                            val fullPath = if (cleanRel.isNotEmpty()) {
                                "$baseDir/$cleanRel/$displayName"
                            } else {
                                "$baseDir/$displayName"
                            }
                            onCandidate(File(fullPath))
                        }
                    }
                }
            }
        } catch (_: Exception) {
        }
    }

    override fun hasStoragePermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            runCatching { Environment.isExternalStorageManager() }.getOrDefault(false)
        } else {
            val readPerm = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.READ_EXTERNAL_STORAGE
            ) == PackageManager.PERMISSION_GRANTED
            val writePerm = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.WRITE_EXTERNAL_STORAGE
            ) == PackageManager.PERMISSION_GRANTED
            readPerm && writePerm
        }
    }

    override fun getPermissionSummary(): String {
        val localized = AppLocalization.localizedContext(context)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            if (runCatching { Environment.isExternalStorageManager() }.getOrDefault(false)) {
                localized.getString(R.string.storage_direct_all_granted)
            } else {
                localized.getString(R.string.storage_direct_all_denied)
            }
        } else {
            if (hasStoragePermission()) {
                localized.getString(R.string.storage_direct_legacy_granted)
            } else {
                localized.getString(R.string.storage_direct_legacy_denied)
            }
        }
    }

    override fun openParcelFileDescriptor(path: String): ParcelFileDescriptor? {
        val file = resolveAllowedReadableFile(path) ?: return null
        return try {
            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
        } catch (_: Exception) {
            null
        }
    }

    override fun openInputStream(path: String): InputStream? {
        val file = resolveAllowedReadableFile(path) ?: return null
        return try {
            FileInputStream(file)
        } catch (_: Exception) {
            null
        }
    }

    override fun resolveDirectFile(path: String): File? = resolveAllowedReadableFile(path)

    override fun getDirectFileStamp(path: String): FileStamp? {
        val file = resolveAllowedReadableFile(path) ?: return null
        return FileStamp(
            lastModifiedMillis = file.lastModified().coerceAtLeast(0L),
            sizeBytes = file.length().coerceAtLeast(0L)
        )
    }

    override fun probeFileAccess(path: String): FileProbeResult {
        val localized = AppLocalization.localizedContext(context)
        if (!hasStoragePermission()) {
            return FileProbeResult(
                isReadable = false,
                fileSizeBytes = -1L,
                canOpenDescriptor = false,
                statusMessage = localized.getString(R.string.storage_direct_probe_no_perm)
            )
        }

        val canonical = try {
            if (path.isBlank() || path.indexOf('\u0000') >= 0) null else File(path).canonicalFile
        } catch (_: Exception) {
            null
        }
        if (canonical == null || !isCanonicalPathAllowed(canonical.path, explicitRoots = allowedReadRoots)) {
            return FileProbeResult(
                isReadable = false,
                fileSizeBytes = -1L,
                canOpenDescriptor = false,
                statusMessage = localized.getString(R.string.storage_direct_probe_unreadable, path)
            )
        }

        if (!canonical.exists() || !canonical.isFile) {
            return FileProbeResult(
                isReadable = false,
                fileSizeBytes = -1L,
                canOpenDescriptor = false,
                statusMessage = localized.getString(R.string.storage_direct_probe_not_exist, path)
            )
        }

        if (!canonical.canRead()) {
            return FileProbeResult(
                isReadable = false,
                fileSizeBytes = canonical.length(),
                canOpenDescriptor = false,
                statusMessage = localized.getString(R.string.storage_direct_probe_unreadable, path)
            )
        }

        return try {
            ParcelFileDescriptor.open(canonical, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                FileProbeResult(
                    isReadable = true,
                    fileSizeBytes = canonical.length(),
                    canOpenDescriptor = pfd.fd >= 0,
                    statusMessage = localized.getString(
                        R.string.storage_direct_probe_verified,
                        canonical.length(),
                        pfd.fd
                    )
                )
            }
        } catch (e: Exception) {
            FileProbeResult(
                isReadable = true,
                fileSizeBytes = canonical.length(),
                canOpenDescriptor = false,
                statusMessage = localized.getString(R.string.storage_direct_probe_pfd_failed, e.message.orEmpty())
            )
        }
    }
}
