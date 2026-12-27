package com.naofunyan.bookcover.data

import android.content.Context
import android.database.Cursor
import android.util.Log
import androidx.core.net.toUri
import com.naofunyan.bookcover.R
import com.naofunyan.bookcover.localization.AppLocalization
import com.naofunyan.bookcover.preferences.ProgressFormat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.net.URLDecoder
import java.security.MessageDigest
import java.util.Locale
import kotlin.math.roundToInt

object ReaderSourceIds {
    const val NEOREADER = "neoreader"
    const val KOREADER = "koreader"
    const val LIBRERA = "librera"
    const val READEST = "readest"
}

fun computeThirdPartyBookUuid(sourceId: String, canonicalOrNormalizedPath: String): String {
    val digest = MessageDigest.getInstance("SHA-256")
        .digest(canonicalOrNormalizedPath.toByteArray(Charsets.UTF_8))
        .joinToString("") { "%02x".format(Locale.US, it) }
    return "$sourceId:$digest"
}

data class ReadingProgress(
    val currentPage: Int,
    val totalPages: Int,
    val percentage: Int,
    val isMarkedComplete: Boolean = false
) {
    val isComplete: Boolean
        get() = isMarkedComplete || when {
            totalPages > 1 -> currentPage >= totalPages
            totalPages <= 0 -> percentage >= 100
            else -> false
        }

    val fraction: Float
        get() = (currentPage.toFloat() / totalPages.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f)

    fun formatted(format: ProgressFormat): String = when (format) {
        ProgressFormat.PERCENT -> "$percentage%"
        ProgressFormat.PAGE -> "$currentPage/$totalPages"
    }
}

data class ActiveBook(
    val uuid: String,
    val title: String,
    val authors: String,
    val nativeAbsolutePath: String,
    val lastAccessMillis: Long,
    val extension: String,
    val querySyntaxUsed: String,
    val readingProgress: ReadingProgress? = null,
    val sourceId: String = ReaderSourceIds.NEOREADER,
    val coverImagePath: String? = null,
    val isHeuristic: Boolean = false
)

sealed interface BookQueryResult {
    data class Success(
        val book: ActiveBook
    ) : BookQueryResult

    data class EmptyLibrary(
        val providerResolved: Boolean,
        val neoReaderInstalled: Boolean,
        val diagnosticNote: String
    ) : BookQueryResult

    data class Error(
        val reason: String,
        val exceptionType: String? = null
    ) : BookQueryResult
}

class NeoReaderRepository(private val context: Context) {

    companion object {
        private const val TAG = "NeoReaderRepository"
        const val ONYX_AUTHORITY = "com.onyx.content.database.ContentProvider"
        const val METADATA_URI_STRING = "content://$ONYX_AUTHORITY/Metadata"
        const val STATS_AUTHORITY = "com.onyx.kreader.statistics.provider"
        const val STATS_URI_STRING = "content://$STATS_AUTHORITY/OnyxStatisticsModel"
        const val NEO_READER_PACKAGE = "com.onyx.kreader"

        /**
         * Resolves book title safely:
         * 1. raw 'title' column from Metadata
         * 2. raw 'name' column from Metadata
         * 3. filename without extension derived from nativeAbsolutePath
         */
        fun extractTitle(
            rawTitle: String?,
            rawName: String?,
            path: String?,
            untitledFallback: String = "Untitled Book"
        ): String {
            if (!rawTitle.isNullOrBlank()) return rawTitle.trim()
            if (!rawName.isNullOrBlank()) return rawName.trim()
            return fallbackTitleFromPath(path, untitledFallback)
        }

        fun fallbackTitleFromPath(path: String?, untitledFallback: String = "Untitled Book"): String {
            if (path.isNullOrBlank()) return untitledFallback
            return try {
                val decoded = URLDecoder.decode(path.replace("+", "%2B"), "UTF-8")
                val filename = File(decoded).name
                val dotIndex = filename.lastIndexOf('.')
                if (dotIndex > 0) filename.substring(0, dotIndex) else filename
            } catch (_: Exception) {
                File(path).nameWithoutExtension.ifBlank { untitledFallback }
            }
        }

        fun extractAuthors(rawAuthors: String?, rawAuthor: String?): String {
            if (!rawAuthors.isNullOrBlank()) return rawAuthors.trim()
            if (!rawAuthor.isNullOrBlank()) return rawAuthor.trim()
            return ""
        }

        fun extractExtension(path: String?): String {
            if (path.isNullOrBlank()) return ""
            return File(path).extension.lowercase(Locale.US)
        }

        private val TOTAL_PAGE_JSON_REGEX = Regex(""""total_page"\s*:\s*(\d+)""")

        /**
         * Parses NeoReader reading progress cleanly from `Metadata.progress` (e.g. "93/539"),
         * `extraAttributes` (`total_page`), and `OnyxStatisticsModel` (`currPage` 0-indexed /
         * `readingProgress` percentage).
         *
         * Handles NeoReader's synthetic `/10000` character-offset progress (e.g. `1570/10000`)
         * by preferring live 0-based `currPage` + `total_page` when available, or scaling the
         * `/10000` ratio onto `total_page`.
         */
        fun parseProgress(
            rawProgress: String?,
            extraAttributesJson: String? = null,
            statsCurrPageZeroBased: Int? = null,
            statsReadingProgress: Double? = null
        ): ReadingProgress? {
            val totalFromExtra = extraAttributesJson?.let { json ->
                TOTAL_PAGE_JSON_REGEX.find(json)?.groupValues?.getOrNull(1)?.toIntOrNull()
            }?.takeIf { it > 0 }

            var rawCur: Int? = null
            var rawTotal: Int? = null
            if (!rawProgress.isNullOrBlank()) {
                val parts = rawProgress.trim().split('/')
                if (parts.size == 2) {
                    val cur = parts[0].trim().toIntOrNull()
                    val total = parts[1].trim().toIntOrNull()
                    if (cur != null && total != null && total > 0 && cur >= 0) {
                        rawCur = cur
                        rawTotal = total
                    }
                }
            }

            val realTotalPages = totalFromExtra ?: rawTotal?.takeIf { it != 10000 }
            val neoReaderFlooredPercent = if (rawCur != null && rawTotal == 10000) {
                ((rawCur.coerceIn(0, 10000) * 100) / 10000).coerceIn(0, 100)
            } else {
                null
            }

            // 1. Live 0-based page from OnyxStatisticsModel paired with real total page count
            if (statsCurrPageZeroBased != null && statsCurrPageZeroBased >= 0 && realTotalPages != null) {
                val page = (statsCurrPageZeroBased + 1).coerceIn(1, realTotalPages)
                val pct = neoReaderFlooredPercent ?: ((page.toFloat() / realTotalPages.toFloat()) * 100f)
                    .roundToInt()
                    .coerceIn(0, 100)
                return ReadingProgress(
                    currentPage = page,
                    totalPages = realTotalPages,
                    percentage = pct
                )
            }

            // 2. Metadata.progress ("93/539" or synthetic "1570/10000" scaled to total_page)
            if (rawCur != null && rawTotal != null) {
                if (rawTotal == 10000 && totalFromExtra != null && totalFromExtra != 10000) {
                    val scaledPage = ((rawCur.toDouble() / 10000.0) * totalFromExtra)
                        .roundToInt()
                        .coerceIn(if (rawCur > 0) 1 else 0, totalFromExtra)
                    return ReadingProgress(
                        currentPage = scaledPage,
                        totalPages = totalFromExtra,
                        percentage = neoReaderFlooredPercent!!
                    )
                }

                val clampedCurrent = rawCur.coerceIn(0, rawTotal)
                val pct = ((clampedCurrent.toFloat() / rawTotal.toFloat()) * 100f)
                    .roundToInt()
                    .coerceIn(0, 100)
                return ReadingProgress(
                    currentPage = clampedCurrent,
                    totalPages = rawTotal,
                    percentage = pct
                )
            }

            // 3. Percentage-only fallback from OnyxStatisticsModel + total_page
            if (totalFromExtra != null && statsReadingProgress != null && statsReadingProgress > 0.0) {
                val pageFromStats = ((statsReadingProgress / 100.0) * totalFromExtra)
                    .roundToInt()
                    .coerceIn(1, totalFromExtra)
                val pct = statsReadingProgress.roundToInt().coerceIn(0, 100)
                return ReadingProgress(
                    currentPage = pageFromStats,
                    totalPages = totalFromExtra,
                    percentage = pct
                )
            }

            return null
        }
    }

    suspend fun queryActiveBook(): BookQueryResult = withContext(Dispatchers.IO) {
        val contentResolver = context.contentResolver

        // Strategy 1: Instant detection via OnyxStatisticsModel (recorded right when NeoReader opens any book)
        try {
            val statsUri = STATS_URI_STRING.toUri()
            val statsProjection = arrayOf("id", "type", "docId", "path", "title", "name", "author", "eventTime")
            val statsSelection = "type = 0 AND (path IS NOT NULL OR docId IS NOT NULL)"
            val statsCursor = try {
                contentResolver.query(
                    statsUri,
                    statsProjection,
                    statsSelection,
                    null,
                    "id DESC LIMIT 1"
                )
            } catch (se: SecurityException) {
                throw se
            } catch (_: Exception) {
                // Retry without inline LIMIT for stricter ContentProviders
                contentResolver.query(
                    statsUri,
                    statsProjection,
                    statsSelection,
                    null,
                    "id DESC"
                )
            }
            statsCursor?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val docIdCol = cursor.getColumnIndex("docId")
                    val docId = if (docIdCol >= 0 && !cursor.isNull(docIdCol)) cursor.getString(docIdCol) else null
                    val pathCol = cursor.getColumnIndex("path")
                    val path = if (pathCol >= 0 && !cursor.isNull(pathCol)) cursor.getString(pathCol) else null

                    // Query Metadata table to retrieve full book details (e.g. authors, cover extraction path)
                    val fullMatch = queryBookByPathOrUuidInternal(path, docId)
                    if (fullMatch != null) {
                        return@withContext BookQueryResult.Success(fullMatch)
                    }

                    val fallbackBook = parseActiveBook(cursor, "OnyxStatisticsModel (Instant Open Event)")
                    if (fallbackBook != null) {
                        return@withContext BookQueryResult.Success(fallbackBook)
                    }
                }
            }
        } catch (se: SecurityException) {
            Log.w(TAG, "SecurityException querying OnyxStatisticsModel: ${se.message}")
        } catch (e: Exception) {
            Log.d(TAG, "OnyxStatisticsModel strategy failed: ${e.message}")
        }

        val metadataUri = METADATA_URI_STRING.toUri()
        val selection = "lastAccess IS NOT NULL AND nativeAbsolutePath IS NOT NULL"

        // Strategy 2: Primary query sorted by lastAccess DESC with LIMIT 1
        try {
            contentResolver.query(
                metadataUri,
                null,
                selection,
                null,
                "lastAccess DESC LIMIT 1"
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val book = parseActiveBook(cursor, "Metadata (lastAccess DESC LIMIT 1)")
                    if (book != null) {
                        return@withContext BookQueryResult.Success(book)
                    }
                }
            }
        } catch (se: SecurityException) {
            val localized = AppLocalization.localizedContext(context)
            return@withContext BookQueryResult.Error(
                reason = localized.getString(R.string.neoreader_error_security, se.message.orEmpty()),
                exceptionType = se.javaClass.simpleName
            )
        } catch (_: Exception) {
            // Proceed to Strategy 3
        }

        // Strategy 3: Standard sort order without inline LIMIT ("lastAccess DESC")
        try {
            contentResolver.query(
                metadataUri,
                null,
                selection,
                null,
                "lastAccess DESC"
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val book = parseActiveBook(cursor, "Metadata (lastAccess DESC)")
                    if (book != null) {
                        return@withContext BookQueryResult.Success(book)
                    }
                }
            }
        } catch (se: SecurityException) {
            val localized = AppLocalization.localizedContext(context)
            return@withContext BookQueryResult.Error(
                reason = localized.getString(R.string.neoreader_error_security, se.message.orEmpty()),
                exceptionType = se.javaClass.simpleName
            )
        } catch (e: Exception) {
            val localized = AppLocalization.localizedContext(context)
            return@withContext BookQueryResult.Error(
                reason = localized.getString(R.string.neoreader_error_query, e.message.orEmpty()),
                exceptionType = e.javaClass.simpleName
            )
        }

        // Strategy 4: Unfiltered probe (in case lastAccess is null in test environments)
        try {
            contentResolver.query(metadataUri, null, "nativeAbsolutePath IS NOT NULL", null, "lastAccess DESC")?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val book = parseActiveBook(cursor, "Metadata (unfiltered fallback)")
                    if (book != null) {
                        return@withContext BookQueryResult.Success(book)
                    }
                }
            }
        } catch (_: Exception) {
        }

        val pm = context.packageManager
        val isNeoReaderInstalled = try {
            pm.getPackageInfo(NEO_READER_PACKAGE, 0)
            true
        } catch (_: Exception) {
            false
        }
        val isProviderResolved = try {
            pm.resolveContentProvider(ONYX_AUTHORITY, 0) != null
        } catch (_: Exception) {
            false
        }
        val localized = AppLocalization.localizedContext(context)
        BookQueryResult.EmptyLibrary(
            providerResolved = isProviderResolved,
            neoReaderInstalled = isNeoReaderInstalled,
            diagnosticNote = localized.getString(R.string.neoreader_empty_note)
        )
    }

    private fun queryBookByPathOrUuidInternal(path: String?, uuid: String?): ActiveBook? {
        val validPath = path?.takeIf { it.isNotBlank() }
        val validUuid = uuid?.takeIf { it.isNotBlank() }
        if (validPath == null && validUuid == null) return null
        val metadataUri = METADATA_URI_STRING.toUri()
        val (selection, selectionArgs) = when {
            validPath != null && validUuid != null ->
                "nativeAbsolutePath = ? OR location = ? OR nocasePath = ? OR uuid = ?" to
                    arrayOf(validPath, validPath, validPath, validUuid)
            validPath != null ->
                "nativeAbsolutePath = ? OR location = ? OR nocasePath = ?" to
                    arrayOf(validPath, validPath, validPath)
            validUuid != null ->
                "uuid = ?" to arrayOf(validUuid)
            else -> return null
        }

        fun runMetadataQuery(sel: String, args: Array<String>): ActiveBook? {
            return context.contentResolver.query(
                metadataUri,
                null,
                sel,
                args,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    parseActiveBook(cursor, "Metadata (Direct Match: path=$path, uuid=$uuid)")
                } else null
            }
        }

        return try {
            runMetadataQuery(selection, selectionArgs)
        } catch (e: Exception) {
            // Some Boox firmware schemas omit optional location / nocasePath columns; retry minimal columns
            if (validPath != null) {
                val (fallbackSel, fallbackArgs) = if (validUuid != null) {
                    "nativeAbsolutePath = ? OR uuid = ?" to arrayOf(validPath, validUuid)
                } else {
                    "nativeAbsolutePath = ?" to arrayOf(validPath)
                }
                try {
                    return runMetadataQuery(fallbackSel, fallbackArgs)
                } catch (fallbackEx: Exception) {
                    Log.d(TAG, "queryBookByPathOrUuidInternal fallback failed: ${fallbackEx.message}")
                }
            } else {
                Log.d(TAG, "queryBookByPathOrUuidInternal failed: ${e.message}")
            }
            null
        }
    }

    private fun parseActiveBook(cursor: Cursor, syntaxUsed: String): ActiveBook? {
        fun getStringSafe(colName: String): String? {
            val idx = cursor.getColumnIndex(colName)
            return if (idx >= 0 && !cursor.isNull(idx)) cursor.getString(idx) else null
        }

        fun getIntSafe(colName: String): Int? {
            val idx = cursor.getColumnIndex(colName)
            return if (idx >= 0 && !cursor.isNull(idx)) cursor.getInt(idx) else null
        }

        fun getDoubleSafe(colName: String): Double? {
            val idx = cursor.getColumnIndex(colName)
            return if (idx >= 0 && !cursor.isNull(idx)) cursor.getDouble(idx) else null
        }

        fun getLongSafe(colName: String): Long? {
            val idx = cursor.getColumnIndex(colName)
            return if (idx >= 0 && !cursor.isNull(idx)) cursor.getLong(idx) else null
        }

        val uuid = getStringSafe("uuid") ?: getStringSafe("docId") ?: getStringSafe("guid") ?: getStringSafe("id") ?: ""
        val path = getStringSafe("nativeAbsolutePath") ?: getStringSafe("path") ?: getStringSafe("location")

        // If path is missing or blank, we cannot process this document
        if (path.isNullOrBlank()) return null

        val rawTitle = getStringSafe("title")
        val rawName = getStringSafe("name")
        val rawAuthors = getStringSafe("authors")
        val rawAuthor = getStringSafe("author")
        val rawProgress = getStringSafe("progress")
        val rawExtraAttributes = getStringSafe("extraAttributes")
        val statsCurrPage = getIntSafe("currPage")
        val statsReadingProgress = getDoubleSafe("readingProgress")
        val rawLastAccess = getLongSafe("lastAccess") ?: 0L
        val rawUpdatedAt = getLongSafe("updatedAt") ?: 0L
        val rawLastModified = getLongSafe("lastModified") ?: 0L
        val rawEventTime = getLongSafe("eventTime") ?: 0L
        val lastAccess = maxOf(rawLastAccess, rawUpdatedAt, rawEventTime).let { if (it > 0L) it else rawLastModified }

        val resolvedTitle = extractTitle(
            rawTitle = rawTitle,
            rawName = rawName,
            path = path,
            untitledFallback = if (rawTitle.isNullOrBlank() && rawName.isNullOrBlank()) {
                AppLocalization.localizedContext(context).getString(R.string.book_untitled)
            } else {
                ""
            }
        )
        val resolvedAuthors = extractAuthors(rawAuthors, rawAuthor)
        val ext = extractExtension(path)
        val (effectiveCurrPage, effectiveStatsPct) = if (statsCurrPage == null && uuid.isNotBlank()) {
            queryLatestStatsFields(uuid)
        } else {
            statsCurrPage to statsReadingProgress
        }
        val resolvedProgress = parseProgress(
            rawProgress = rawProgress,
            extraAttributesJson = rawExtraAttributes,
            statsCurrPageZeroBased = effectiveCurrPage,
            statsReadingProgress = effectiveStatsPct
        )

        return ActiveBook(
            uuid = uuid.ifBlank { path.hashCode().toString() },
            title = resolvedTitle,
            authors = resolvedAuthors,
            nativeAbsolutePath = path,
            lastAccessMillis = lastAccess,
            extension = ext,
            querySyntaxUsed = syntaxUsed,
            readingProgress = resolvedProgress
        )
    }

    private fun queryLatestStatsFields(docUuid: String): Pair<Int?, Double?> {
        return try {
            val statsUri = STATS_URI_STRING.toUri()
            val projection = arrayOf("currPage", "readingProgress")
            val selection = "docId = ? AND (currPage >= 0 OR readingProgress > 0)"
            val selectionArgs = arrayOf(docUuid)
            val statsCursor = try {
                context.contentResolver.query(
                    statsUri,
                    projection,
                    selection,
                    selectionArgs,
                    "id DESC LIMIT 5"
                )
            } catch (_: Exception) {
                context.contentResolver.query(
                    statsUri,
                    projection,
                    selection,
                    selectionArgs,
                    "id DESC"
                )
            }
            statsCursor?.use { cursor ->
                var foundCurrPage: Int? = null
                var foundPct: Double? = null
                var rowsScanned = 0
                while (cursor.moveToNext() && rowsScanned < 5) {
                    rowsScanned++
                    val currPageIdx = cursor.getColumnIndex("currPage")
                    val rowPage = if (currPageIdx >= 0 && !cursor.isNull(currPageIdx)) {
                        cursor.getInt(currPageIdx).takeIf { it >= 0 }
                    } else {
                        null
                    }
                    val pctIdx = cursor.getColumnIndex("readingProgress")
                    val rowPct = if (pctIdx >= 0 && !cursor.isNull(pctIdx)) {
                        cursor.getDouble(pctIdx).takeIf { it > 0.0 }
                    } else {
                        null
                    }
                    if (foundCurrPage == null && rowPage != null) {
                        foundCurrPage = rowPage
                    }
                    if (foundPct == null && rowPct != null && (foundCurrPage == null || rowPage == foundCurrPage)) {
                        foundPct = rowPct
                    }
                    if (foundCurrPage != null && foundPct != null) break
                }
                foundCurrPage to foundPct
            } ?: (null to null)
        } catch (_: Exception) {
            null to null
        }
    }
}
