package com.booxcover.app.data

import android.content.Context
import android.database.Cursor
import androidx.core.net.toUri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.net.URLDecoder
import java.util.Locale

data class ActiveBook(
    val uuid: String,
    val title: String,
    val authors: String,
    val nativeAbsolutePath: String,
    val lastAccessMillis: Long,
    val extension: String,
    val querySyntaxUsed: String
)

sealed interface BookQueryResult {
    data class Success(
        val book: ActiveBook,
        val totalRowsMatched: Int? = null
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
        const val ONYX_AUTHORITY = "com.onyx.content.database.ContentProvider"
        const val METADATA_URI_STRING = "content://$ONYX_AUTHORITY/Metadata"
        const val STATS_URI_STRING = "content://$ONYX_AUTHORITY/OnyxStatisticsModel"
        const val NEO_READER_PACKAGE = "com.onyx.kreader"

        /**
         * Resolves book title safely:
         * 1. raw 'title' column from Metadata
         * 2. raw 'name' column from Metadata
         * 3. filename without extension derived from nativeAbsolutePath
         */
        fun extractTitle(rawTitle: String?, rawName: String?, path: String?): String {
            if (!rawTitle.isNullOrBlank()) return rawTitle.trim()
            if (!rawName.isNullOrBlank()) return rawName.trim()
            return fallbackTitleFromPath(path)
        }

        fun fallbackTitleFromPath(path: String?): String {
            if (path.isNullOrBlank()) return "Untitled Book"
            return try {
                val decoded = URLDecoder.decode(path, "UTF-8")
                val filename = File(decoded).name
                val dotIndex = filename.lastIndexOf('.')
                if (dotIndex > 0) filename.substring(0, dotIndex) else filename
            } catch (_: Exception) {
                File(path).nameWithoutExtension.ifBlank { "Untitled Book" }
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
    }

    suspend fun queryActiveBook(): BookQueryResult = withContext(Dispatchers.IO) {
        val pm = context.packageManager
        val isNeoReaderInstalled = try {
            pm.getPackageInfo(NEO_READER_PACKAGE, 0)
            true
        } catch (_: Exception) {
            false
        }

        val providerInfo = try {
            pm.resolveContentProvider(ONYX_AUTHORITY, 0)
        } catch (_: Exception) {
            null
        }
        val isProviderResolved = providerInfo != null

        val contentResolver = context.contentResolver
        val metadataUri = METADATA_URI_STRING.toUri()
        val selection = "lastAccess IS NOT NULL AND nativeAbsolutePath IS NOT NULL"

        // Strategy 1: Phase 0 verified optimal syntax ("lastAccess DESC LIMIT 1")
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
                        return@withContext BookQueryResult.Success(book, cursor.count)
                    }
                }
            }
        } catch (se: SecurityException) {
            return@withContext BookQueryResult.Error(
                reason = "SecurityException accessing Onyx ContentProvider: ${se.message}",
                exceptionType = se.javaClass.simpleName
            )
        } catch (_: Exception) {
            // Proceed to Strategy 2
        }

        // Strategy 2: Standard sort order without inline LIMIT ("lastAccess DESC")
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
                        return@withContext BookQueryResult.Success(book, cursor.count)
                    }
                }
            }
        } catch (se: SecurityException) {
            return@withContext BookQueryResult.Error(
                reason = "SecurityException accessing Onyx ContentProvider: ${se.message}",
                exceptionType = se.javaClass.simpleName
            )
        } catch (e: Exception) {
            return@withContext BookQueryResult.Error(
                reason = "Query error: ${e.message}",
                exceptionType = e.javaClass.simpleName
            )
        }

        // Strategy 3: Unfiltered probe (in case lastAccess is null in test environments)
        try {
            contentResolver.query(metadataUri, null, null, null, "lastAccess DESC")?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val book = parseActiveBook(cursor, "Metadata (unfiltered fallback)")
                    if (book != null) {
                        return@withContext BookQueryResult.Success(book, cursor.count)
                    }
                }
            }
        } catch (_: Exception) {
        }

        // Strategy 4: Fallback to OnyxStatisticsModel
        try {
            val statsUri = STATS_URI_STRING.toUri()
            contentResolver.query(statsUri, null, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val book = parseActiveBook(cursor, "OnyxStatisticsModel (fallback)")
                    if (book != null) {
                        return@withContext BookQueryResult.Success(book, cursor.count)
                    }
                }
            }
        } catch (_: Exception) {
        }

        BookQueryResult.EmptyLibrary(
            providerResolved = isProviderResolved,
            neoReaderInstalled = isNeoReaderInstalled,
            diagnosticNote = "No active book record found in NeoReader database. Open an EPUB, PDF, or CBZ in NeoReader first."
        )
    }

    private fun parseActiveBook(cursor: Cursor, syntaxUsed: String): ActiveBook? {
        fun getStringSafe(colName: String): String? {
            val idx = cursor.getColumnIndex(colName)
            return if (idx >= 0 && !cursor.isNull(idx)) cursor.getString(idx) else null
        }

        fun getLongSafe(colName: String): Long? {
            val idx = cursor.getColumnIndex(colName)
            return if (idx >= 0 && !cursor.isNull(idx)) cursor.getLong(idx) else null
        }

        val uuid = getStringSafe("uuid") ?: getStringSafe("guid") ?: getStringSafe("id") ?: ""
        val path = getStringSafe("nativeAbsolutePath") ?: getStringSafe("path") ?: getStringSafe("location")

        // If path is missing or blank, we cannot process this document
        if (path.isNullOrBlank()) return null

        val rawTitle = getStringSafe("title")
        val rawName = getStringSafe("name")
        val rawAuthors = getStringSafe("authors")
        val rawAuthor = getStringSafe("author")
        val lastAccess = getLongSafe("lastAccess") ?: getLongSafe("lastModified") ?: getLongSafe("updatedAt") ?: 0L

        val resolvedTitle = extractTitle(rawTitle, rawName, path)
        val resolvedAuthors = extractAuthors(rawAuthors, rawAuthor)
        val ext = extractExtension(path)

        return ActiveBook(
            uuid = uuid.ifBlank { path.hashCode().toString() },
            title = resolvedTitle,
            authors = resolvedAuthors,
            nativeAbsolutePath = path,
            lastAccessMillis = lastAccess,
            extension = ext,
            querySyntaxUsed = syntaxUsed
        )
    }
}
