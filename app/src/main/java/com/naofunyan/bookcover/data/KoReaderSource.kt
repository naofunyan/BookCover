package com.naofunyan.bookcover.data

import android.annotation.SuppressLint
import android.content.Context
import com.naofunyan.bookcover.R
import com.naofunyan.bookcover.localization.AppLocalization
import com.naofunyan.bookcover.storage.StorageAccessor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

class KoReaderSource(
    private val context: Context
) : ReaderSource {

    companion object {
        const val DEFAULT_DATA_FOLDER = "/storage/emulated/0/koreader"
        private const val EPOCH_SECONDS_THRESHOLD = 10_000_000_000L

        val PACKAGE_NAMES: Set<String> = setOf(
            "org.koreader.launcher",
            "org.koreader.launcher.fdroid"
        )

        internal fun resolveRootDir(customFolderPath: String?): String {
            val raw = customFolderPath?.takeIf { it.isNotBlank() } ?: DEFAULT_DATA_FOLDER
            return normalizeStoragePath(raw).trimEnd('/')
        }

        @SuppressLint("SdCardPath")
        internal fun normalizeStoragePath(path: String): String {
            val trimmed = path.trim()
            return when {
                trimmed.startsWith("/sdcard/") -> "/storage/emulated/0/" + trimmed.removePrefix("/sdcard/")
                trimmed == "/sdcard" -> "/storage/emulated/0"
                trimmed.startsWith("/storage/self/primary/") ->
                    "/storage/emulated/0/" + trimmed.removePrefix("/storage/self/primary/")
                trimmed == "/storage/self/primary" -> "/storage/emulated/0"
                else -> trimmed
            }
        }

        internal fun normalizeEpochMillis(rawTime: Long): Long {
            if (rawTime <= 0L) return 0L
            return if (rawTime < EPOCH_SECONDS_THRESHOLD) rawTime * 1000L else rawTime
        }

        internal fun buildSidecarCandidatePaths(rootDir: String, normalizedBookPath: String): List<String> {
            val cleanPath = normalizedBookPath.replace('\\', '/').trimEnd('/')
            val lastSlash = cleanPath.lastIndexOf('/')
            val parent = if (lastSlash >= 0) cleanPath.substring(0, lastSlash) else ""
            val fileName = if (lastSlash >= 0) cleanPath.substring(lastSlash + 1) else cleanPath
            val lastDot = fileName.lastIndexOf('.')
            val nameWithoutExt = if (lastDot > 0) fileName.substring(0, lastDot) else fileName
            val ext = if (lastDot > 0 && lastDot < fileName.length - 1) fileName.substring(lastDot + 1) else ""
            if (nameWithoutExt.isBlank()) return emptyList()

            val metadataFileName = if (ext.isNotBlank()) "metadata.$ext.lua" else "metadata.lua"
            val candidates = mutableListOf<String>()
            if (parent.isNotBlank()) {
                candidates.add("$parent/$nameWithoutExt.sdr/$metadataFileName")
            }

            // Centralized KOReader docsettings fallback
            val cleanRoot = rootDir.replace('\\', '/').trimEnd('/')
            val trimmedBookWithoutExt = buildString {
                val trimmedParent = parent.trim('/')
                if (trimmedParent.isNotBlank()) {
                    append(trimmedParent)
                    append('/')
                }
                append(nameWithoutExt)
            }
            if (trimmedBookWithoutExt.isNotBlank()) {
                candidates.add("$cleanRoot/docsettings/$trimmedBookWithoutExt.sdr/$metadataFileName")
            }
            return candidates
        }

        internal fun parseHistoryLatestEntry(historyText: String): Pair<String, Long>? {
            val table = LuaTableMiniParser.parseRootTable(historyText) ?: return null
            val allItems = (table.listEntries + table.entries.values).distinct()
            var bestPath: String? = null
            var bestTime = -1L

            for (item in allItems) {
                val entry = item as? LuaValue.LuaTable ?: continue
                val file = entry.string("file")?.takeIf { it.isNotBlank() } ?: continue
                val timeMs = normalizeEpochMillis(entry.long("time") ?: 0L)
                if (bestPath == null || timeMs > bestTime) {
                    bestPath = file
                    bestTime = timeMs
                }
            }
            return bestPath?.let { it to bestTime.coerceAtLeast(0L) }
        }

        internal fun parseSettingsLastFile(settingsText: String): String? {
            val table = LuaTableMiniParser.parseRootTable(settingsText) ?: return null
            return table.string("lastfile")?.takeIf { it.isNotBlank() }
        }

        internal data class SidecarMetadata(
            val title: String?,
            val authors: String?,
            val progress: ReadingProgress?
        )

        internal fun parseSidecarMetadata(sidecarText: String): SidecarMetadata? {
            val table = LuaTableMiniParser.parseRootTable(sidecarText) ?: return null
            val docProps = table.table("doc_props")
            val stats = table.table("stats")

            val title = docProps?.string("title")?.takeIf { it.isNotBlank() }
                ?: stats?.string("title")?.takeIf { it.isNotBlank() }
            val authors = docProps?.string("authors")?.takeIf { it.isNotBlank() }
                ?: stats?.string("authors")?.takeIf { it.isNotBlank() }

            val totalPages = table.int("doc_pages")?.takeIf { it > 0 }
                ?: stats?.int("pages")?.takeIf { it > 0 }
            val lastPage = table.int("last_page")?.takeIf { it > 0 }
            val percentFinished = table.double("percent_finished")?.coerceIn(0.0, 1.0)
            val isMarkedComplete = table.table("summary")
                ?.string("status")
                ?.equals("complete", ignoreCase = true) == true

            val progress = if (totalPages != null && (lastPage != null || percentFinished != null)) {
                val currentPage = lastPage?.coerceIn(1, totalPages)
                    ?: ((percentFinished!! * totalPages.toDouble())
                        .roundToInt()
                        .coerceIn(if (percentFinished > 0.0) 1 else 0, totalPages))
                val percentage = ((percentFinished ?: (currentPage.toDouble() / totalPages.toDouble())) * 100.0)
                    .roundToInt()
                    .coerceIn(0, 100)
                ReadingProgress(
                    currentPage = currentPage,
                    totalPages = totalPages,
                    percentage = percentage,
                    isMarkedComplete = isMarkedComplete
                )
            } else if (isMarkedComplete) {
                ReadingProgress(
                    currentPage = 1,
                    totalPages = 0,
                    percentage = 100,
                    isMarkedComplete = true
                )
            } else {
                null
            }

            return SidecarMetadata(
                title = title,
                authors = authors,
                progress = progress
            )
        }
    }

    override val id: String = ReaderSourceIds.KOREADER
    override val displayName: String = "KOReader"
    override val candidatePackages: List<String> = PACKAGE_NAMES.toList()
    override val defaultDataFolders: List<String> = listOf(DEFAULT_DATA_FOLDER)
    override val supportsAutoTriggerOnPlay: Boolean = false

    override fun watchedDirectories(customFolderPath: String?): List<WatchedDirectorySpec> {
        val root = resolveRootDir(customFolderPath)
        return listOf(
            WatchedDirectorySpec(
                directoryPath = root,
                fileNameFilter = { name -> name == "history.lua" || name == "settings.reader.lua" }
            )
        )
    }

    override fun activeBookWatchedDirectories(
        book: ActiveBook,
        customFolderPath: String?
    ): List<WatchedDirectorySpec> {
        if (book.sourceId != id || book.nativeAbsolutePath.isBlank()) {
            return emptyList()
        }
        val root = resolveRootDir(customFolderPath)
        val normalizedBookPath = normalizeStoragePath(book.nativeAbsolutePath)
        val specsByDir = LinkedHashMap<String, WatchedDirectorySpec>()
        for (candidate in buildSidecarCandidatePaths(root, normalizedBookPath)) {
            val dirPath = candidate.substringBeforeLast('/', "")
            val expectedFileName = candidate.substringAfterLast('/')
            if (dirPath.isBlank() || expectedFileName.isBlank() || dirPath in specsByDir) continue
            specsByDir[dirPath] = WatchedDirectorySpec(
                directoryPath = dirPath,
                fileNameFilter = { name ->
                    name == expectedFileName || (name.startsWith("metadata.") && name.endsWith(".lua"))
                }
            )
        }
        return specsByDir.values.toList()
    }

    override suspend fun inspectAvailability(
        storageAccessor: StorageAccessor,
        customFolderPath: String?
    ): ReaderSourceAvailability {
        if (!isPackageInstalled(context)) {
            return ReaderSourceAvailability.NOT_INSTALLED
        }
        val root = resolveRootDir(customFolderPath)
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
        if (!storageAccessor.isPathCoveredByGrant(root)) {
            return@withContext BookQueryResult.EmptyLibrary(
                providerResolved = false,
                neoReaderInstalled = installed,
                diagnosticNote = localized.getString(R.string.koreader_folder_missing, root)
            )
        }

        val historyPath = "$root/history.lua"
        val settingsPath = "$root/settings.reader.lua"

        var querySyntax = "KOReader history.lua"
        var rawBookPath: String? = null
        var lastAccessMillis = 0L

        readBoundedText(storageAccessor, historyPath)?.let { historyText ->
            parseHistoryLatestEntry(historyText)?.let { (path, timeMs) ->
                rawBookPath = path
                val historyMtime = storageAccessor.getLastModifiedMillis(historyPath)
                lastAccessMillis = maxOf(timeMs, historyMtime)
            }
        }

        val settingsLastFile = readBoundedText(storageAccessor, settingsPath)?.let(::parseSettingsLastFile)
        val settingsMtime = if (settingsLastFile != null) {
            storageAccessor.getLastModifiedMillis(settingsPath)
        } else {
            0L
        }
        val currentRawPath = rawBookPath
        if (currentRawPath == null && settingsLastFile != null) {
            rawBookPath = settingsLastFile
            lastAccessMillis = settingsMtime
            querySyntax = "KOReader settings.reader.lua (lastfile)"
        } else if (currentRawPath != null && settingsLastFile != null && settingsMtime > lastAccessMillis) {
            if (normalizeStoragePath(settingsLastFile) == normalizeStoragePath(currentRawPath)) {
                lastAccessMillis = settingsMtime
            } else {
                rawBookPath = settingsLastFile
                lastAccessMillis = settingsMtime
                querySyntax = "KOReader settings.reader.lua (lastfile)"
            }
        }

        val resolvedRawPath = rawBookPath
            ?: return@withContext BookQueryResult.EmptyLibrary(
                providerResolved = true,
                neoReaderInstalled = installed,
                diagnosticNote = localized.getString(R.string.koreader_empty_note)
            )

        val normalizedBookPath = normalizeStoragePath(resolvedRawPath)
        var sidecar: SidecarMetadata? = null
        for (candidateSidecar in buildSidecarCandidatePaths(root, normalizedBookPath)) {
            if (!storageAccessor.isPathCoveredByGrant(candidateSidecar)) continue
            val sidecarText = readBoundedText(storageAccessor, candidateSidecar) ?: continue
            val parsed = parseSidecarMetadata(sidecarText)
            if (parsed != null) {
                sidecar = parsed
                val sidecarMtime = storageAccessor.getLastModifiedMillis(candidateSidecar)
                if (sidecarMtime > lastAccessMillis) {
                    lastAccessMillis = sidecarMtime
                }
                break
            }
        }

        val title = sidecar?.title ?: NeoReaderRepository.fallbackTitleFromPath(normalizedBookPath)
        val authors = sidecar?.authors.orEmpty()
        val ext = NeoReaderRepository.extractExtension(normalizedBookPath)

        BookQueryResult.Success(
            ActiveBook(
                uuid = computeThirdPartyBookUuid(ReaderSourceIds.KOREADER, normalizedBookPath),
                title = title,
                authors = authors,
                nativeAbsolutePath = normalizedBookPath,
                lastAccessMillis = lastAccessMillis,
                extension = ext,
                querySyntaxUsed = querySyntax,
                readingProgress = sidecar?.progress,
                sourceId = ReaderSourceIds.KOREADER
            )
        )
    }

    private fun readBoundedText(storageAccessor: StorageAccessor, path: String): String? {
        return try {
            storageAccessor.openInputStream(path)?.use { stream ->
                val buffer = ByteArray(LuaTableMiniParser.MAX_INPUT_CHARS)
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
