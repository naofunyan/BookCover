package com.naofunyan.bookcover.preferences

import android.annotation.SuppressLint
import com.naofunyan.bookcover.data.ActiveBook
import java.io.File
import java.text.Collator
import java.text.Normalizer
import java.util.Locale

enum class HiddenBookBehavior {
    PRIVACY_COVER,
    KEEP_PREVIOUS_COVER
}

enum class HiddenBooksSortOrder {
    NEWEST,
    OLDEST,
    TITLE_ASC,
    TITLE_DESC
}

enum class IgnoredFormatGroup(val extensions: Set<String>) {
    PDF(setOf("pdf")),
    CBZ_ZIP(setOf("cbz", "cbr", "cb7", "cbt", "zip")),
    EPUB(setOf("epub")),
    MOBI(setOf("mobi", "prc")),
    AZW(setOf("azw", "azw3", "kf8"));

    fun matchesExtension(ext: String): Boolean {
        val normalized = ext.trim().removePrefix(".").lowercase(Locale.ROOT)
        return normalized.isNotEmpty() && normalized in extensions
    }
}

data class HiddenBookEntry(
    val uuid: String = "",
    val title: String,
    val addedAtMillis: Long = 0L,
    val normalizedPath: String = ""
) {
    val stableKey: String
        get() = when {
            uuid.isNotBlank() && normalizedPath.isNotBlank() ->
                "$uuid|${normalizedPath.lowercase(Locale.ROOT)}"
            uuid.isNotBlank() -> uuid
            else -> normalizedPath.lowercase(Locale.ROOT)
        }
}

data class PrivacyExclusionsConfig(
    val hiddenBookBehavior: HiddenBookBehavior = HiddenBookBehavior.PRIVACY_COVER,
    val ignoredFormats: Set<IgnoredFormatGroup> = emptySet(),
    val ignoredFolders: List<String> = emptyList(),
    val hiddenBooks: List<HiddenBookEntry> = emptyList()
) {
    val activeRuleCount: Int
        get() = ignoredFormats.size + ignoredFolders.size + hiddenBooks.size

    val hasAnyRules: Boolean
        get() = activeRuleCount > 0
}

sealed interface BookExclusionMatch {
    data class HiddenBook(val entry: HiddenBookEntry) : BookExclusionMatch
    data class IgnoredFolder(val folderPath: String) : BookExclusionMatch
    data class IgnoredFormat(val group: IgnoredFormatGroup, val extension: String) : BookExclusionMatch
}

object PrivacyExclusionMatcher {

    private const val PRIMARY_STORAGE_ROOT = "/storage/emulated/0"
    private val MULTI_SLASH_REGEX = Regex("/{2,}")

    @SuppressLint("SdCardPath")
    fun normalizeCanonicalPath(rawPath: String): String {
        val cleaned = rawPath.trim()
            .replace('\\', '/')
            .replace(MULTI_SLASH_REGEX, "/")
            .trimEnd('/')
        if (cleaned.isEmpty()) return ""
        return when {
            cleaned.equals("/sdcard", ignoreCase = true) -> PRIMARY_STORAGE_ROOT
            cleaned.startsWith("/sdcard/", ignoreCase = true) ->
                "$PRIMARY_STORAGE_ROOT/" + cleaned.substring("/sdcard/".length)
            cleaned.equals("/mnt/sdcard", ignoreCase = true) -> PRIMARY_STORAGE_ROOT
            cleaned.startsWith("/mnt/sdcard/", ignoreCase = true) ->
                "$PRIMARY_STORAGE_ROOT/" + cleaned.substring("/mnt/sdcard/".length)
            cleaned.startsWith("/mnt/media_rw/", ignoreCase = true) -> {
                val rest = cleaned.substring("/mnt/media_rw/".length)
                "/storage/$rest"
            }
            cleaned.equals("/storage/self/primary", ignoreCase = true) -> PRIMARY_STORAGE_ROOT
            cleaned.startsWith("/storage/self/primary/", ignoreCase = true) ->
                "$PRIMARY_STORAGE_ROOT/" + cleaned.substring("/storage/self/primary/".length)
            else -> cleaned
        }
    }

    fun extractParentFolderPath(filePath: String): String? {
        val normalized = normalizeCanonicalPath(filePath)
        val lastSlash = normalized.lastIndexOf('/')
        return if (lastSlash > 0) normalized.substring(0, lastSlash) else null
    }

    fun treeDocIdToCanonicalPath(treeDocId: String): String? {
        val colonIdx = treeDocId.indexOf(':')
        if (colonIdx < 0) return null
        val volume = treeDocId.substring(0, colonIdx).trim()
        val subPath = treeDocId.substring(colonIdx + 1)
            .replace('\\', '/')
            .replace(MULTI_SLASH_REGEX, "/")
            .trim('/')
        if (volume.isBlank()) return null
        val raw = if (volume.equals("primary", ignoreCase = true)) {
            if (subPath.isEmpty()) PRIMARY_STORAGE_ROOT else "$PRIMARY_STORAGE_ROOT/$subPath"
        } else {
            if (subPath.isEmpty()) "/storage/$volume" else "/storage/$volume/$subPath"
        }
        return normalizeCanonicalPath(raw).takeIf { it.isNotBlank() }
    }

    fun documentIdToCanonicalPath(authority: String?, documentId: String?): String? {
        if (documentId.isNullOrBlank()) return null
        return when {
            authority.equals("com.android.externalstorage.documents", ignoreCase = true) -> {
                val colonIdx = documentId.indexOf(':')
                if (colonIdx < 0) return null
                val volume = documentId.substring(0, colonIdx).trim()
                val subPath = documentId.substring(colonIdx + 1)
                    .replace('\\', '/')
                    .replace(MULTI_SLASH_REGEX, "/")
                    .trim('/')
                if (volume.isBlank() || subPath.isEmpty()) return null
                val raw = if (volume.equals("primary", ignoreCase = true)) {
                    "$PRIMARY_STORAGE_ROOT/$subPath"
                } else {
                    "/storage/$volume/$subPath"
                }
                normalizeCanonicalPath(raw).takeIf { it.isNotBlank() }
            }
            authority.equals("com.android.providers.downloads.documents", ignoreCase = true) &&
                documentId.startsWith("raw:", ignoreCase = true) -> {
                val normalized = normalizeCanonicalPath(documentId.substring(4))
                val volumeRoot = extractStorageVolumeRoot(normalized) ?: return null
                normalized.takeIf { it.length > volumeRoot.length && it.startsWith("$volumeRoot/", ignoreCase = true) }
            }
            else -> null
        }
    }

    fun extractStorageVolumeRoot(canonicalPath: String): String? {
        val normalized = normalizeCanonicalPath(canonicalPath)
        if (normalized.isEmpty()) return null
        return when {
            normalized.equals(PRIMARY_STORAGE_ROOT, ignoreCase = true) ||
                normalized.startsWith("$PRIMARY_STORAGE_ROOT/", ignoreCase = true) -> PRIMARY_STORAGE_ROOT
            normalized.startsWith("/storage/", ignoreCase = true) -> {
                val rest = normalized.substring("/storage/".length).trim('/')
                val vol = rest.substringBefore('/')
                if (vol.isBlank() || vol.equals("self", ignoreCase = true) || vol.equals("emulated", ignoreCase = true)) {
                    null
                } else {
                    "/storage/$vol"
                }
            }
            else -> null
        }
    }

    fun extractBookTitleFromPath(canonicalPath: String): String {
        val file = File(normalizeCanonicalPath(canonicalPath))
        return file.nameWithoutExtension.trim().ifBlank { file.name.trim() }
    }

    fun matchesHiddenBook(book: ActiveBook, entry: HiddenBookEntry): Boolean {
        if (entry.uuid.isNotBlank() && entry.uuid == book.uuid) return true
        if (entry.normalizedPath.isNotBlank() && book.nativeAbsolutePath.isNotBlank()) {
            return normalizeCanonicalPath(book.nativeAbsolutePath)
                .equals(entry.normalizedPath, ignoreCase = true)
        }
        return false
    }

    fun formatFolderDisplayLabel(
        canonicalPath: String,
        internalShortLabel: String = "Internal",
        internalFullLabel: String = "Internal Storage",
        sdCardFormatter: (String) -> String = { "SD ($it)" }
    ): String {
        val normalized = normalizeCanonicalPath(canonicalPath)
        if (normalized.isEmpty()) return ""
        return when {
            normalized.equals(PRIMARY_STORAGE_ROOT, ignoreCase = true) -> internalFullLabel
            normalized.startsWith("$PRIMARY_STORAGE_ROOT/", ignoreCase = true) -> {
                val subPath = normalized.substring("$PRIMARY_STORAGE_ROOT/".length).trim('/')
                "$internalShortLabel / " + subPath.replace("/", " / ")
            }
            normalized.startsWith("/storage/", ignoreCase = true) -> {
                val rest = normalized.substring("/storage/".length).trim('/')
                val slashIdx = rest.indexOf('/')
                if (slashIdx < 0) {
                    sdCardFormatter(rest)
                } else {
                    val vol = rest.substring(0, slashIdx)
                    val subPath = rest.substring(slashIdx + 1).trim('/')
                    if (subPath.isEmpty()) {
                        sdCardFormatter(vol)
                    } else {
                        "${sdCardFormatter(vol)} / " + subPath.replace("/", " / ")
                    }
                }
            }
            else -> normalized
        }
    }

    fun isTopLevelOrRootFolder(canonicalPath: String): Boolean {
        val normalized = normalizeCanonicalPath(canonicalPath)
        if (normalized.isEmpty()) return false
        return when {
            normalized.equals(PRIMARY_STORAGE_ROOT, ignoreCase = true) -> true
            normalized.startsWith("$PRIMARY_STORAGE_ROOT/", ignoreCase = true) -> {
                val subPath = normalized.substring("$PRIMARY_STORAGE_ROOT/".length).trim('/')
                subPath.isEmpty() || !subPath.contains('/')
            }
            normalized.startsWith("/storage/", ignoreCase = true) -> {
                val rest = normalized.substring("/storage/".length).trim('/')
                val slashIdx = rest.indexOf('/')
                if (slashIdx < 0) {
                    rest.isNotEmpty()
                } else {
                    val subPath = rest.substring(slashIdx + 1).trim('/')
                    subPath.isEmpty() || !subPath.contains('/')
                }
            }
            else -> false
        }
    }

    fun isPathInsideFolder(filePath: String, folderPath: String): Boolean {
        val normalizedFile = normalizeCanonicalPath(filePath)
        val normalizedFolder = normalizeCanonicalPath(folderPath)
        if (normalizedFile.isEmpty() || normalizedFolder.isEmpty()) return false
        return normalizedFile.equals(normalizedFolder, ignoreCase = true) ||
            normalizedFile.startsWith("$normalizedFolder/", ignoreCase = true)
    }

    fun match(book: ActiveBook, config: PrivacyExclusionsConfig): BookExclusionMatch? {
        if (!config.hasAnyRules) return null

        val hiddenMatch = config.hiddenBooks.firstOrNull { matchesHiddenBook(book, it) }
        if (hiddenMatch != null) {
            return BookExclusionMatch.HiddenBook(hiddenMatch)
        }

        val folderMatch = config.ignoredFolders.firstOrNull { folder ->
            isPathInsideFolder(book.nativeAbsolutePath, folder)
        }
        if (folderMatch != null) {
            return BookExclusionMatch.IgnoredFolder(folderMatch)
        }

        val rawExt = book.extension.trim()
            .ifBlank { File(book.nativeAbsolutePath).extension.trim() }
            .removePrefix(".")
        if (rawExt.isNotBlank()) {
            val formatMatch = config.ignoredFormats.firstOrNull { it.matchesExtension(rawExt) }
            if (formatMatch != null) {
                return BookExclusionMatch.IgnoredFormat(
                    group = formatMatch,
                    extension = rawExt.uppercase(Locale.ROOT)
                )
            }
        }

        return null
    }
}

object HiddenBooksQuery {

    private val COMBINING_DIACRITICS_REGEX = Regex("\\p{Mn}+")

    const val DEFAULT_PAGE_SIZE = 5

    data class PaginatedHiddenBooks(
        val pageItems: List<HiddenBookEntry>,
        val currentPage: Int,
        val totalPages: Int,
        val totalItems: Int
    )

    fun paginate(
        entries: List<HiddenBookEntry>,
        requestedPage: Int,
        pageSize: Int = DEFAULT_PAGE_SIZE
    ): PaginatedHiddenBooks {
        val safePageSize = pageSize.coerceAtLeast(1)
        if (entries.isEmpty()) {
            return PaginatedHiddenBooks(
                pageItems = emptyList(),
                currentPage = 0,
                totalPages = 1,
                totalItems = 0
            )
        }
        val totalPages = (entries.size + safePageSize - 1) / safePageSize
        val clampedPage = requestedPage.coerceIn(0, totalPages - 1)
        val start = clampedPage * safePageSize
        val end = (start + safePageSize).coerceAtMost(entries.size)
        return PaginatedHiddenBooks(
            pageItems = entries.subList(start, end),
            currentPage = clampedPage,
            totalPages = totalPages,
            totalItems = entries.size
        )
    }

    internal fun normalizeForSearch(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return ""
        val decomposed = Normalizer.normalize(trimmed, Normalizer.Form.NFD)
        return COMBINING_DIACRITICS_REGEX.replace(decomposed, "")
            .replace('đ', 'd')
            .replace('Đ', 'd')
            .lowercase(Locale.ROOT)
    }

    fun filterAndSort(
        entries: List<HiddenBookEntry>,
        query: String,
        sortOrder: HiddenBooksSortOrder,
        locale: Locale = Locale.getDefault()
    ): List<HiddenBookEntry> {
        val trimmedQuery = query.trim()
        val normalizedQuery = normalizeForSearch(trimmedQuery)
        val filtered = entries.mapIndexed { index, entry -> index to entry }
            .filter { (_, entry) ->
                if (normalizedQuery.isEmpty()) {
                    true
                } else {
                    entry.title.contains(trimmedQuery, ignoreCase = true) ||
                        normalizeForSearch(entry.title).contains(normalizedQuery)
                }
            }
        val collator by lazy(LazyThreadSafetyMode.NONE) {
            Collator.getInstance(locale).apply { strength = Collator.PRIMARY }
        }
        val sorted = when (sortOrder) {
            HiddenBooksSortOrder.NEWEST -> filtered.sortedWith { (idxA, a), (idxB, b) ->
                val ts = b.addedAtMillis.compareTo(a.addedAtMillis)
                if (ts != 0) ts else idxA.compareTo(idxB)
            }
            HiddenBooksSortOrder.OLDEST -> filtered.sortedWith { (idxA, a), (idxB, b) ->
                val ts = a.addedAtMillis.compareTo(b.addedAtMillis)
                if (ts != 0) ts else idxB.compareTo(idxA)
            }
            HiddenBooksSortOrder.TITLE_ASC -> filtered.sortedWith { (idxA, a), (idxB, b) ->
                val base = normalizeForSearch(a.title).compareTo(normalizeForSearch(b.title))
                if (base != 0) {
                    base
                } else {
                    val primary = collator.compare(a.title, b.title)
                    if (primary != 0) primary
                    else {
                        val secondary = a.title.lowercase(locale).compareTo(b.title.lowercase(locale))
                        if (secondary != 0) secondary else idxA.compareTo(idxB)
                    }
                }
            }
            HiddenBooksSortOrder.TITLE_DESC -> filtered.sortedWith { (idxA, a), (idxB, b) ->
                val base = normalizeForSearch(b.title).compareTo(normalizeForSearch(a.title))
                if (base != 0) {
                    base
                } else {
                    val primary = collator.compare(b.title, a.title)
                    if (primary != 0) primary
                    else {
                        val secondary = b.title.lowercase(locale).compareTo(a.title.lowercase(locale))
                        if (secondary != 0) secondary else idxA.compareTo(idxB)
                    }
                }
            }
        }
        return sorted.map { it.second }
    }
}

object ExcludedFoldersQuery {

    const val DEFAULT_PAGE_SIZE = HiddenBooksQuery.DEFAULT_PAGE_SIZE

    data class PaginatedExcludedFolders(
        val pageItems: List<String>,
        val currentPage: Int,
        val totalPages: Int,
        val totalItems: Int
    )

    fun paginate(
        folders: List<String>,
        requestedPage: Int,
        pageSize: Int = DEFAULT_PAGE_SIZE
    ): PaginatedExcludedFolders {
        val safePageSize = pageSize.coerceAtLeast(1)
        if (folders.isEmpty()) {
            return PaginatedExcludedFolders(
                pageItems = emptyList(),
                currentPage = 0,
                totalPages = 1,
                totalItems = 0
            )
        }
        val totalPages = (folders.size + safePageSize - 1) / safePageSize
        val clampedPage = requestedPage.coerceIn(0, totalPages - 1)
        val start = clampedPage * safePageSize
        val end = (start + safePageSize).coerceAtMost(folders.size)
        return PaginatedExcludedFolders(
            pageItems = folders.subList(start, end),
            currentPage = clampedPage,
            totalPages = totalPages,
            totalItems = folders.size
        )
    }

    fun filterAndSort(
        folders: List<String>,
        query: String,
        sortOrder: HiddenBooksSortOrder,
        formatLabel: (String) -> String = { PrivacyExclusionMatcher.formatFolderDisplayLabel(it) },
        locale: Locale = Locale.getDefault()
    ): List<String> {
        val trimmedQuery = query.trim()
        val normalizedQuery = HiddenBooksQuery.normalizeForSearch(trimmedQuery)
        val filtered = folders.mapIndexed { index, path -> Triple(index, path, formatLabel(path)) }
            .filter { (_, path, label) ->
                if (normalizedQuery.isEmpty()) {
                    true
                } else {
                    label.contains(trimmedQuery, ignoreCase = true) ||
                        path.contains(trimmedQuery, ignoreCase = true) ||
                        HiddenBooksQuery.normalizeForSearch(label).contains(normalizedQuery) ||
                        HiddenBooksQuery.normalizeForSearch(path).contains(normalizedQuery)
                }
            }
        val collator by lazy(LazyThreadSafetyMode.NONE) {
            Collator.getInstance(locale).apply { strength = Collator.PRIMARY }
        }
        val sorted = when (sortOrder) {
            HiddenBooksSortOrder.NEWEST -> filtered.sortedWith { (idxA, _, _), (idxB, _, _) ->
                idxB.compareTo(idxA)
            }
            HiddenBooksSortOrder.OLDEST -> filtered.sortedWith { (idxA, _, _), (idxB, _, _) ->
                idxA.compareTo(idxB)
            }
            HiddenBooksSortOrder.TITLE_ASC -> filtered.sortedWith { (idxA, _, labelA), (idxB, _, labelB) ->
                val base = HiddenBooksQuery.normalizeForSearch(labelA)
                    .compareTo(HiddenBooksQuery.normalizeForSearch(labelB))
                if (base != 0) {
                    base
                } else {
                    val primary = collator.compare(labelA, labelB)
                    if (primary != 0) primary
                    else {
                        val secondary = labelA.lowercase(locale).compareTo(labelB.lowercase(locale))
                        if (secondary != 0) secondary else idxA.compareTo(idxB)
                    }
                }
            }
            HiddenBooksSortOrder.TITLE_DESC -> filtered.sortedWith { (idxA, _, labelA), (idxB, _, labelB) ->
                val base = HiddenBooksQuery.normalizeForSearch(labelB)
                    .compareTo(HiddenBooksQuery.normalizeForSearch(labelA))
                if (base != 0) {
                    base
                } else {
                    val primary = collator.compare(labelB, labelA)
                    if (primary != 0) primary
                    else {
                        val secondary = labelB.lowercase(locale).compareTo(labelA.lowercase(locale))
                        if (secondary != 0) secondary else idxA.compareTo(idxB)
                    }
                }
            }
        }
        return sorted.map { it.second }
    }
}
