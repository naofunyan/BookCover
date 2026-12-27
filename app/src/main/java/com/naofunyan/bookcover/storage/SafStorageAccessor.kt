package com.naofunyan.bookcover.storage

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.UriPermission
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.util.Log
import androidx.core.content.edit
import androidx.core.net.toUri
import androidx.documentfile.provider.DocumentFile
import com.naofunyan.bookcover.R
import com.naofunyan.bookcover.localization.AppLocalization
import org.json.JSONArray
import java.io.File
import java.io.InputStream
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

data class SafGrantedFolder(
    val uri: Uri,
    val treeDocId: String,
    val displayLabel: String
)

class SafStorageAccessor(private val context: Context) : StorageAccessor {

    companion object {
        private const val TAG = "SafStorageAccessor"
        const val EXTERNAL_STORAGE_AUTHORITY = "com.android.externalstorage.documents"
        const val PREFS_NAME = "bookcover_storage_prefs"
        const val KEY_SAF_TREE_URI = "saf_tree_uri"
        const val KEY_SAF_TREE_URIS = "saf_tree_uris"
        private const val MAX_SAF_SCAN_DIRS = 24
        private const val MAX_SAF_LEAF_PROBES = 64
        private const val MAX_SAF_SCAN_BUDGET_NS = 350_000_000L
        private val COMMON_COVER_SUBFOLDERS = listOf("Readest", "Pictures", "Pictures/Readest")
        private val SKIPPED_SUBFOLDER_NAMES = setOf(
            "android", "koreader", "librera", "moonreader", "tachiyomi", "mihon",
            "onyx", "screenshots", "alarms", "music", "movies", "notifications",
            "podcasts", "recordings", "ringtones", "backups", "baidutts", "dicts",
            "notetemplate"
        )

        private fun shouldSkipSubfolderTraversal(dirName: String): Boolean {
            if (dirName.isBlank()) return false
            return dirName.startsWith(".") ||
                dirName.endsWith(".sdr", ignoreCase = true) ||
                dirName.lowercase(Locale.ROOT) in SKIPPED_SUBFOLDER_NAMES
        }

        private fun logWarn(msg: String) {
            try {
                Log.w(TAG, msg)
            } catch (_: Throwable) {}
        }

        private fun parseTreeDocId(treeDocId: String): Pair<String, String> {
            val colonIdx = treeDocId.indexOf(':')
            val volume = if (colonIdx >= 0) treeDocId.substring(0, colonIdx) else treeDocId
            val subPath = if (colonIdx >= 0) treeDocId.substring(colonIdx + 1).trim('/') else ""
            return volume to subPath
        }

        /**
         * Formats a SAF tree document ID (e.g. "primary:Books" or "4A21-0000:Manga")
         * into a clean user-facing path label.
         */
        fun formatTreeDocIdLabel(
            treeDocId: String,
            internalShortLabel: String = "Internal",
            internalFullLabel: String = "Internal Storage",
            sdCardFormatter: (String) -> String = { "SD ($it)" }
        ): String {
            val (volume, subPath) = parseTreeDocId(treeDocId)
            val volumeLabel = if (volume.equals("primary", ignoreCase = true)) {
                if (subPath.isNotEmpty()) internalShortLabel else internalFullLabel
            } else {
                sdCardFormatter(volume)
            }
            return if (subPath.isNotEmpty()) {
                "$volumeLabel / $subPath"
            } else {
                volumeLabel
            }
        }

        /**
         * Pure function to resolve relative path segments between a nativeAbsolutePath
         * and the granted SAF tree document ID.
         *
         * @param nativePath Absolute file path e.g. "/storage/emulated/0/Books/SciFi/Novel.epub"
         *                   or "/storage/4A21-0000/Download/Rascal.epub"
         * @param treeDocId Document ID from the picked tree e.g. "primary:Books" or "4A21-0000:Download"
         * @return Ordered list of child file names to traverse, or null if outside the granted volume/tree.
         */
        @SuppressLint("SdCardPath")
        fun resolveRelativeSegments(nativePath: String, treeDocId: String): List<String>? {
            val normalizedNative = when {
                nativePath == "/sdcard" -> "/storage/emulated/0"
                nativePath.startsWith("/sdcard/") ->
                    "/storage/emulated/0/" + nativePath.removePrefix("/sdcard/")
                nativePath == "/storage/self/primary" -> "/storage/emulated/0"
                nativePath.startsWith("/storage/self/primary/") ->
                    "/storage/emulated/0/" + nativePath.removePrefix("/storage/self/primary/")
                else -> nativePath
            }

            val (treeVolume, treeSubPath) = parseTreeDocId(treeDocId)

            val volumePrefix = if (treeVolume.equals("primary", ignoreCase = true)) {
                "/storage/emulated/0/"
            } else {
                "/storage/$treeVolume/"
            }

            if (normalizedNative.trimEnd('/').equals(volumePrefix.trimEnd('/'), ignoreCase = true)) {
                return if (treeSubPath.isEmpty()) emptyList() else null
            }

            if (!normalizedNative.startsWith(volumePrefix, ignoreCase = true)) {
                return null
            }

            val subPathInVolume = normalizedNative.substring(volumePrefix.length).trim('/')

            val relativePath = if (treeSubPath.isNotEmpty()) {
                if (subPathInVolume.equals(treeSubPath, ignoreCase = true)) {
                    ""
                } else if (subPathInVolume.startsWith("$treeSubPath/", ignoreCase = true)) {
                    subPathInVolume.substring(treeSubPath.length).trim('/')
                } else {
                    return null
                }
            } else {
                subPathInVolume
            }

            return relativePath.split('/').filter { it.isNotEmpty() }
        }

        /**
         * Builds the expected ExternalStorageProvider child document ID directly from a granted
         * tree document ID and relative path segments for O(1) URI resolution without directory scans.
         */
        internal fun buildDirectChildDocumentId(treeDocId: String, segments: List<String>): String {
            if (segments.isEmpty()) return treeDocId
            val joined = segments.joinToString("/")
            return if (treeDocId.endsWith(":")) {
                "$treeDocId$joined"
            } else {
                "${treeDocId.trimEnd('/')}/$joined"
            }
        }

        /**
         * Builds a best-effort ExternalStorageProvider initial document URI for [Intent.ACTION_OPEN_DOCUMENT_TREE]
         * from a native path such as `/sdcard/koreader` or `/storage/emulated/0/Books`.
         */
        @SuppressLint("SdCardPath")
        fun buildSuggestedInitialUri(folderPath: String): Uri? {
            if (folderPath.isBlank()) return null
            val trimmed = folderPath.trimEnd('/')
            val normalized = when {
                trimmed == "/sdcard" -> "/storage/emulated/0"
                trimmed.startsWith("/sdcard/") -> "/storage/emulated/0/" + trimmed.removePrefix("/sdcard/")
                trimmed == "/storage/self/primary" -> "/storage/emulated/0"
                trimmed.startsWith("/storage/self/primary/") ->
                    "/storage/emulated/0/" + trimmed.removePrefix("/storage/self/primary/")
                else -> trimmed
            }

            val docId = when {
                normalized == "/storage/emulated/0" -> "primary:"
                normalized.startsWith("/storage/emulated/0/") ->
                    "primary:" + normalized.removePrefix("/storage/emulated/0/").trim('/')
                normalized.startsWith("/storage/") -> {
                    val rest = normalized.removePrefix("/storage/").trim('/')
                    val slashIdx = rest.indexOf('/')
                    if (slashIdx < 0) {
                        if (rest.isBlank()) return null else "$rest:"
                    } else {
                        val vol = rest.substring(0, slashIdx)
                        val sub = rest.substring(slashIdx + 1).trim('/')
                        if (vol.isBlank()) return null else "$vol:$sub"
                    }
                }
                else -> return null
            }

            return runCatching {
                DocumentsContract.buildDocumentUri(EXTERNAL_STORAGE_AUTHORITY, docId)
            }.getOrNull()
        }

        /**
         * Resolves a native absolute path from an ExternalStorageProvider tree document ID
         * such as `primary:Pictures/Readest` or `4A21-0000:Readest`.
         */
        fun resolveNativePathFromTreeDocId(treeDocId: String): String? {
            if (treeDocId.isBlank()) return null
            val (volume, subPath) = parseTreeDocId(treeDocId)
            if (volume.isBlank()) return null
            val base = if (volume.equals("primary", ignoreCase = true)) {
                "/storage/emulated/0"
            } else {
                "/storage/$volume"
            }
            return if (subPath.isNotEmpty()) "$base/$subPath" else base
        }

        /**
         * Resolves a native absolute path from a SAF tree URI only when backed by
         * local storage ([EXTERNAL_STORAGE_AUTHORITY]); returns `null` for cloud providers.
         */
        fun resolveNativePathFromTreeUri(treeUri: Uri): String? {
            if (!EXTERNAL_STORAGE_AUTHORITY.equals(treeUri.authority, ignoreCase = true)) {
                return null
            }
            val docId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull()
                ?: return null
            return resolveNativePathFromTreeDocId(docId)
        }
    }

    override val flavorName: String = "play"

    private val resolvedUriCache = ConcurrentHashMap<String, Uri>()

    fun getSavedTreeUris(): List<Uri> {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val result = mutableListOf<Uri>()
        val seen = mutableSetOf<String>()

        val jsonStr = prefs.getString(KEY_SAF_TREE_URIS, null)
        if (!jsonStr.isNullOrBlank()) {
            try {
                val arr = JSONArray(jsonStr)
                for (i in 0 until arr.length()) {
                    val raw = arr.optString(i, "")
                    if (raw.isNotBlank() && seen.add(raw)) {
                        runCatching { raw.toUri() }.getOrNull()?.let { result.add(it) }
                    }
                }
            } catch (_: Exception) {
            }
        }

        // Backward compatibility migration for single KEY_SAF_TREE_URI
        val legacyRaw = prefs.getString(KEY_SAF_TREE_URI, null)
        if (!legacyRaw.isNullOrBlank() && seen.add(legacyRaw)) {
            runCatching { legacyRaw.toUri() }.getOrNull()?.let { result.add(it) }
        }

        return result
    }

    fun addTreeUri(uri: Uri) {
        val existing = getSavedTreeUris().map { it.toString() }.toMutableList()
        val uriStr = uri.toString()
        if (!existing.contains(uriStr)) {
            existing.add(uriStr)
        }
        persistTreeUriStrings(existing)
        resolvedUriCache.clear()
    }

    fun removeTreeUri(uri: Uri) {
        val uriStr = uri.toString()
        val remaining = getSavedTreeUris().map { it.toString() }.filter { it != uriStr }
        persistTreeUriStrings(remaining)
        resolvedUriCache.clear()
        try {
            context.contentResolver.releasePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        } catch (e: Exception) {
            logWarn("Failed to release SAF URI permission: ${e.javaClass.simpleName}")
        }
    }

    private fun persistTreeUriStrings(uriStrings: List<String>) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val arr = JSONArray()
        uriStrings.forEach { arr.put(it) }
        prefs.edit {
            putString(KEY_SAF_TREE_URIS, arr.toString())
            if (uriStrings.isNotEmpty()) {
                putString(KEY_SAF_TREE_URI, uriStrings.first())
            } else {
                remove(KEY_SAF_TREE_URI)
            }
        }
    }

    fun getGrantedFolders(): List<SafGrantedFolder> {
        val saved = getSavedTreeUris()
        if (saved.isEmpty()) return emptyList()

        val persistedList: List<UriPermission> = try {
            ArrayList(context.contentResolver.persistedUriPermissions)
        } catch (_: Exception) {
            emptyList()
        }
        val activeUris = persistedList.filter { it.isReadPermission }.map { it.uri }.toSet()

        val localized = AppLocalization.localizedContext(context)
        val internalShort = localized.getString(R.string.storage_internal_short)
        val internalFull = localized.getString(R.string.storage_internal_full)
        return saved.mapNotNull { uri ->
            if (uri !in activeUris) return@mapNotNull null
            val treeDocId = try {
                DocumentsContract.getTreeDocumentId(uri)
            } catch (_: Exception) {
                null
            } ?: return@mapNotNull null
            SafGrantedFolder(
                uri = uri,
                treeDocId = treeDocId,
                displayLabel = formatTreeDocIdLabel(
                    treeDocId = treeDocId,
                    internalShortLabel = internalShort,
                    internalFullLabel = internalFull,
                    sdCardFormatter = { vol -> localized.getString(R.string.storage_sd_card, vol) }
                )
            )
        }
    }

    override fun hasStoragePermission(): Boolean = getGrantedFolders().isNotEmpty()

    override fun isPathCoveredByGrant(path: String): Boolean {
        if (path.isBlank()) return false
        return getGrantedFolders().any { folder ->
            resolveRelativeSegments(path, folder.treeDocId) != null
        }
    }

    override fun isFileConfirmedMissing(path: String): Boolean {
        if (path.isBlank()) return false
        val matchingFolders = getGrantedFolders().mapNotNull { folder ->
            resolveRelativeSegments(path, folder.treeDocId)?.let { segments -> folder to segments }
        }
        if (matchingFolders.isEmpty()) return false
        val hasMountedTree = matchingFolders.any { (folder, _) ->
            val root = runCatching { DocumentFile.fromTreeUri(context, folder.uri) }.getOrNull()
            root != null && root.exists() && root.canRead()
        }
        if (!hasMountedTree) return false
        val docFile = resolveDocumentFileFromMatches(matchingFolders)
        return docFile == null || !docFile.exists()
    }

    override fun listChildren(dirPath: String): List<StorageEntry> {
        if (dirPath.isBlank()) return emptyList()
        val matchingFolders = getGrantedFolders().mapNotNull { folder ->
            resolveRelativeSegments(dirPath, folder.treeDocId)?.let { segments -> folder to segments }
        }
        if (matchingFolders.isEmpty()) return emptyList()

        val cleanDirPath = dirPath.trimEnd('/')
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED
        )

        for ((folder, segments) in matchingFolders) {
            val directDocId = buildDirectChildDocumentId(folder.treeDocId, segments)
            val directEntries = queryChildEntries(folder.uri, directDocId, cleanDirPath, projection)
            if (directEntries != null) {
                return directEntries
            }

            // Fallback via DocumentFile traversal for non-standard SAF providers
            val resolvedDoc = resolveDocumentFileFromMatches(listOf(folder to segments))
            if (resolvedDoc != null && resolvedDoc.isDirectory) {
                val resolvedDocId = runCatching { DocumentsContract.getDocumentId(resolvedDoc.uri) }.getOrNull()
                if (resolvedDocId != null) {
                    queryChildEntries(folder.uri, resolvedDocId, cleanDirPath, projection)?.let { return it }
                }
                return resolvedDoc.listFiles().mapNotNull { child ->
                    val name = child.name ?: return@mapNotNull null
                    StorageEntry(
                        name = name,
                        absolutePath = "$cleanDirPath/$name",
                        isDirectory = child.isDirectory,
                        sizeBytes = if (child.isFile) child.length() else 0L,
                        lastModifiedMillis = child.lastModified()
                    )
                }
            }
        }
        return emptyList()
    }

    override fun getGrantedRootPaths(): List<String> =
        getGrantedFolders().mapNotNull { resolveNativePathFromTreeDocId(it.treeDocId) }.distinct()

    override fun findFilesByName(fileName: String, maxDepth: Int): List<StorageEntry> {
        if (fileName.isBlank()) return emptyList()
        val folders = getGrantedFolders()
        if (folders.isEmpty()) return emptyList()

        val resultsByPath = LinkedHashMap<String, StorageEntry>()
        fun recordEntry(entry: StorageEntry) {
            if (entry.lastModifiedMillis <= 0L && entry.sizeBytes <= 0L) return
            val key = entry.absolutePath.trimEnd('/').lowercase()
            val existing = resultsByPath[key]
            if (existing == null || entry.lastModifiedMillis >= existing.lastModifiedMillis) {
                resultsByPath[key] = entry
            }
        }

        val rootPaths = folders.mapNotNull { resolveNativePathFromTreeDocId(it.treeDocId)?.trimEnd('/') }
            .distinct()

        val scanStartNs = System.nanoTime()
        val probedPaths = HashSet<String>()

        // Phase 1: guaranteed O(1) root and common cover subfolder checks across eligible granted folders
        for (rootPath in rootPaths) {
            if (shouldSkipSubfolderTraversal(rootPath.substringAfterLast('/'))) continue
            val isPicturesRoot = rootPath.endsWith("/Pictures", ignoreCase = true)
            val candidatePaths = buildList {
                add("$rootPath/$fileName")
                for (sub in COMMON_COVER_SUBFOLDERS) {
                    if (isPicturesRoot && sub.startsWith("Pictures", ignoreCase = true)) continue
                    add("$rootPath/$sub/$fileName")
                }
            }
            for (candidatePath in candidatePaths) {
                if (!probedPaths.add(candidatePath.lowercase(Locale.ROOT))) continue
                val stamp = getDirectFileStamp(candidatePath) ?: continue
                recordEntry(
                    StorageEntry(
                        name = fileName,
                        absolutePath = candidatePath,
                        isDirectory = false,
                        sizeBytes = stamp.sizeBytes,
                        lastModifiedMillis = stamp.lastModifiedMillis
                    )
                )
            }
        }

        // Phase 2: bounded BFS into subfolders
        val depthLimit = maxDepth.coerceAtLeast(0)
        if (depthLimit > 0) {
            val queue = ArrayDeque<Pair<String, Int>>()
            val visitedDirs = HashSet<String>()
            var listedDirs = 0
            var probedLeaves = 0

            for (rootPath in rootPaths) {
                if (!shouldSkipSubfolderTraversal(rootPath.substringAfterLast('/'))) {
                    queue.addLast(rootPath to 0)
                }
            }

            while (queue.isNotEmpty()) {
                if (listedDirs >= MAX_SAF_SCAN_DIRS ||
                    (listedDirs > 0 && System.nanoTime() - scanStartNs >= MAX_SAF_SCAN_BUDGET_NS)
                ) {
                    break
                }
                val (dirPath, depth) = queue.removeFirst()
                val dirKey = dirPath.trimEnd('/').lowercase()
                if (!visitedDirs.add(dirKey)) continue
                listedDirs++

                val children = listChildren(dirPath)
                for (child in children) {
                    if (!child.isDirectory && child.name.equals(fileName, ignoreCase = true)) {
                        recordEntry(child)
                    } else if (
                        child.isDirectory &&
                        !shouldSkipSubfolderTraversal(child.name)
                    ) {
                        val nextDepth = depth + 1
                        if (nextDepth < depthLimit) {
                            queue.addLast(child.absolutePath.trimEnd('/') to nextDepth)
                        } else if (nextDepth == depthLimit && probedLeaves < MAX_SAF_LEAF_PROBES) {
                            if (System.nanoTime() - scanStartNs >= MAX_SAF_SCAN_BUDGET_NS) {
                                break
                            }
                            probedLeaves++
                            val leafPath = "${child.absolutePath.trimEnd('/')}/$fileName"
                            val stamp = getDirectFileStamp(leafPath)
                            if (stamp != null) {
                                recordEntry(
                                    StorageEntry(
                                        name = fileName,
                                        absolutePath = leafPath,
                                        isDirectory = false,
                                        sizeBytes = stamp.sizeBytes,
                                        lastModifiedMillis = stamp.lastModifiedMillis
                                    )
                                )
                            }
                        }
                    }
                }
            }
        }

        return resultsByPath.values.toList()
    }

    private fun queryChildEntries(
        treeUri: Uri,
        parentDocId: String,
        cleanDirPath: String,
        projection: Array<String>
    ): List<StorageEntry>? {
        return try {
            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
            context.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                val entries = mutableListOf<StorageEntry>()
                val nameIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                val mimeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                val sizeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
                val modIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)
                while (cursor.moveToNext()) {
                    val name = if (nameIdx >= 0 && !cursor.isNull(nameIdx)) cursor.getString(nameIdx) else null
                    if (name.isNullOrBlank()) continue
                    val mime = if (mimeIdx >= 0 && !cursor.isNull(mimeIdx)) cursor.getString(mimeIdx) else null
                    val isDir = mime == DocumentsContract.Document.MIME_TYPE_DIR
                    val size = if (!isDir && sizeIdx >= 0 && !cursor.isNull(sizeIdx)) cursor.getLong(sizeIdx) else 0L
                    val modified = if (modIdx >= 0 && !cursor.isNull(modIdx)) cursor.getLong(modIdx) else 0L
                    entries.add(
                        StorageEntry(
                            name = name,
                            absolutePath = "$cleanDirPath/$name",
                            isDirectory = isDir,
                            sizeBytes = size,
                            lastModifiedMillis = modified
                        )
                    )
                }
                entries
            }
        } catch (_: Exception) {
            null
        }
    }

    override fun getPermissionSummary(): String {
        val localized = AppLocalization.localizedContext(context)
        val folders = getGrantedFolders()
        return if (folders.isNotEmpty()) {
            localized.getString(
                R.string.storage_saf_summary_configured,
                folders.size,
                folders.joinToString(", ") { it.displayLabel }
            )
        } else {
            localized.getString(R.string.storage_saf_summary_unconfigured)
        }
    }

    /**
     * Resolves a native path to a DocumentFile content Uri by checking all granted SAF folders.
     */
    private fun resolveDocumentFile(path: String): DocumentFile? {
        val matches = getGrantedFolders().mapNotNull { folder ->
            resolveRelativeSegments(path, folder.treeDocId)?.let { segments -> folder to segments }
        }
        return resolveDocumentFileFromMatches(matches)
    }

    private fun resolveDocumentFileFromMatches(
        matchingFolders: List<Pair<SafGrantedFolder, List<String>>>
    ): DocumentFile? {
        for ((folder, segments) in matchingFolders) {
            var current: DocumentFile = DocumentFile.fromTreeUri(context, folder.uri) ?: continue
            var matched = true
            for (segment in segments) {
                val child = current.findFile(segment)
                if (child == null) {
                    matched = false
                    break
                }
                current = child
            }
            if (matched) {
                return current
            }
        }
        return null
    }

    private fun resolveDirectCandidateUris(path: String): List<Uri> {
        val uris = mutableListOf<Uri>()
        for (folder in getGrantedFolders()) {
            val segments = resolveRelativeSegments(path, folder.treeDocId) ?: continue
            val childDocId = buildDirectChildDocumentId(folder.treeDocId, segments)
            runCatching {
                DocumentsContract.buildDocumentUriUsingTree(folder.uri, childDocId)
            }.getOrNull()?.let { uris.add(it) }
        }
        return uris
    }

    private inline fun <T> openWithCachedUri(path: String, crossinline opener: (Uri) -> T?): T? {
        resolvedUriCache[path]?.let { cachedUri ->
            try {
                opener(cachedUri)?.let { return it }
            } catch (_: Exception) {}
            resolvedUriCache.remove(path, cachedUri)
        }
        // Fast O(1) path: construct child document URI directly from the granted tree URI
        for (directUri in resolveDirectCandidateUris(path)) {
            try {
                opener(directUri)?.let {
                    resolvedUriCache[path] = directUri
                    return it
                }
            } catch (_: Exception) {}
        }
        // Fallback: O(N) DocumentFile directory traversal (handles case-insensitive / custom providers)
        val docFile = resolveDocumentFile(path) ?: return null
        val uri = docFile.uri
        return try {
            opener(uri)?.also { resolvedUriCache[path] = uri }
        } catch (_: Exception) {
            null
        }
    }

    override fun openParcelFileDescriptor(path: String): ParcelFileDescriptor? =
        openWithCachedUri(path) { uri -> context.contentResolver.openFileDescriptor(uri, "r") }

    override fun openInputStream(path: String): InputStream? =
        openWithCachedUri(path) { uri -> context.contentResolver.openInputStream(uri) }

    override fun resolveDirectFile(path: String): File? {
        // Scoped storage under Play flavor operates via DocumentFile content URIs
        return null
    }

    override fun getLastModifiedMillis(path: String): Long = getFileStamp(path).lastModifiedMillis

    override fun getFileStamp(path: String): FileStamp {
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_LAST_MODIFIED,
            DocumentsContract.Document.COLUMN_SIZE
        )
        return openWithCachedUri(path) { uri ->
            queryFileStamp(uri, projection)
        } ?: FileStamp()
    }

    override fun getDirectFileStamp(path: String): FileStamp? {
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_LAST_MODIFIED,
            DocumentsContract.Document.COLUMN_SIZE
        )
        resolvedUriCache[path]?.let { cachedUri ->
            try {
                queryFileStamp(cachedUri, projection)?.let { return it }
            } catch (_: Exception) {}
            resolvedUriCache.remove(path, cachedUri)
        }
        // Strictly O(1): only try direct tree-document URIs; never fall back to DocumentFile.findFile().
        for (directUri in resolveDirectCandidateUris(path)) {
            try {
                queryFileStamp(directUri, projection)?.let {
                    resolvedUriCache[path] = directUri
                    return it
                }
            } catch (_: Exception) {}
        }
        return null
    }

    private fun queryFileStamp(uri: Uri, projection: Array<String>): FileStamp? {
        return context.contentResolver.query(uri, projection, null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val modIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)
                val sizeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
                val lastMod = if (modIdx >= 0 && !cursor.isNull(modIdx)) cursor.getLong(modIdx) else 0L
                val size = if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) cursor.getLong(sizeIdx) else 0L
                FileStamp(
                    lastModifiedMillis = lastMod.coerceAtLeast(0L),
                    sizeBytes = size.coerceAtLeast(0L)
                )
            } else {
                null
            }
        }
    }

    override fun probeFileAccess(path: String): FileProbeResult {
        val localized = AppLocalization.localizedContext(context)
        val folders = getGrantedFolders()
        if (folders.isEmpty()) {
            return FileProbeResult(
                isReadable = false,
                fileSizeBytes = -1L,
                canOpenDescriptor = false,
                statusMessage = localized.getString(R.string.storage_saf_probe_no_folder)
            )
        }

        val matchingFolders = folders.mapNotNull { folder ->
            resolveRelativeSegments(path, folder.treeDocId)?.let { segments -> folder to segments }
        }
        if (matchingFolders.isEmpty()) {
            return FileProbeResult(
                isReadable = false,
                fileSizeBytes = -1L,
                canOpenDescriptor = false,
                statusMessage = localized.getString(
                    R.string.storage_saf_probe_outside,
                    path,
                    folders.joinToString { it.displayLabel }
                )
            )
        }

        val docFile = resolveDocumentFileFromMatches(matchingFolders)
        if (docFile == null || !docFile.exists()) {
            val expectedSegs = matchingFolders.first().second.joinToString("/")
            return FileProbeResult(
                isReadable = false,
                fileSizeBytes = -1L,
                canOpenDescriptor = false,
                statusMessage = localized.getString(R.string.storage_saf_probe_not_found, expectedSegs)
            )
        }

        val length = docFile.length()
        return try {
            context.contentResolver.openFileDescriptor(docFile.uri, "r")?.use { pfd ->
                FileProbeResult(
                    isReadable = true,
                    fileSizeBytes = length,
                    canOpenDescriptor = pfd.fd >= 0,
                    statusMessage = localized.getString(R.string.storage_saf_probe_verified, length, pfd.fd)
                )
            } ?: FileProbeResult(
                isReadable = false,
                fileSizeBytes = length,
                canOpenDescriptor = false,
                statusMessage = localized.getString(R.string.storage_saf_probe_pfd_failed, docFile.uri.toString())
            )
        } catch (e: Exception) {
            FileProbeResult(
                isReadable = false,
                fileSizeBytes = length,
                canOpenDescriptor = false,
                statusMessage = localized.getString(R.string.storage_saf_probe_pfd_exception, e.message.orEmpty())
            )
        }
    }
}
