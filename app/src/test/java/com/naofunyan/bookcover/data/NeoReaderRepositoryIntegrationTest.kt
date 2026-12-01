package com.naofunyan.bookcover.data

import android.app.Application
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.ProviderInfo
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class NeoReaderRepositoryIntegrationTest {

    private lateinit var context: Context
    private lateinit var repository: NeoReaderRepository

    private var statsHandler: QueryHandler? = null
    private var metadataHandler: QueryHandler? = null

    fun interface QueryHandler {
        fun query(
            uri: Uri,
            projection: Array<out String>?,
            selection: String?,
            selectionArgs: Array<out String>?,
            sortOrder: String?
        ): Cursor?
    }

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        repository = NeoReaderRepository(context)
        statsHandler = null
        metadataHandler = null

        val statsInfo = ProviderInfo().apply { authority = NeoReaderRepository.STATS_AUTHORITY }
        Robolectric.buildContentProvider(FakeStatsProvider::class.java)
            .create(statsInfo)
            .get()
            .handler = QueryHandler { u, p, s, a, o -> statsHandler?.query(u, p, s, a, o) }

        val metadataInfo = ProviderInfo().apply { authority = NeoReaderRepository.ONYX_AUTHORITY }
        Robolectric.buildContentProvider(FakeMetadataProvider::class.java)
            .create(metadataInfo)
            .get()
            .handler = QueryHandler { u, p, s, a, o -> metadataHandler?.query(u, p, s, a, o) }
    }

    @Test
    fun strategy1_statsOpenEventMatchesMetadataAndMergesLiveProgress() = runTest {
        statsHandler = QueryHandler { _, _, selection, selectionArgs, sortOrder ->
            when {
                selection?.contains("type = 0") == true -> {
                    // Reject inline LIMIT to also verify stats retry without LIMIT
                    if (sortOrder?.contains("LIMIT") == true) {
                        throw IllegalArgumentException("Strict provider rejects inline LIMIT")
                    }
                    MatrixCursor(arrayOf("id", "type", "docId", "path", "title", "eventTime")).apply {
                        addRow(arrayOf<Any?>(99L, 0, "uuid-dune", "/storage/emulated/0/Books/Dune.epub", "Dune Stats", 5000L))
                    }
                }
                selection?.contains("docId = ?") == true && selectionArgs?.firstOrNull() == "uuid-dune" -> {
                    MatrixCursor(arrayOf("currPage", "readingProgress")).apply {
                        addRow(arrayOf<Any?>(49, 15.7))
                    }
                }
                else -> null
            }
        }

        metadataHandler = QueryHandler { _, _, selection, _, _ ->
            if (selection?.contains("nativeAbsolutePath = ?") == true) {
                MatrixCursor(
                    arrayOf("uuid", "nativeAbsolutePath", "title", "authors", "progress", "extraAttributes", "lastAccess")
                ).apply {
                    addRow(
                        arrayOf<Any?>(
                            "uuid-dune",
                            "/storage/emulated/0/Books/Dune.epub",
                            "Dune",
                            "Frank Herbert",
                            "1570/10000",
                            """{"total_page":320}""",
                            8000L
                        )
                    )
                }
            } else {
                null
            }
        }

        val result = repository.queryActiveBook()
        assertTrue("Expected Success but got $result", result is BookQueryResult.Success)
        val book = (result as BookQueryResult.Success).book
        assertEquals("uuid-dune", book.uuid)
        assertEquals("Dune", book.title)
        assertEquals("Frank Herbert", book.authors)
        assertEquals("epub", book.extension)
        assertTrue(book.querySyntaxUsed.contains("Direct Match"))
        val progress = book.readingProgress
        assertNotNull(progress)
        // 0-based currPage 49 => 1-based page 50 of 320, with /10000 floored percentage = 15%
        assertEquals(50, progress!!.currentPage)
        assertEquals(320, progress.totalPages)
        assertEquals(15, progress.percentage)
    }

    @Test
    fun strategy1_fallsBackToStatsCursorDirectlyWhenMetadataReturnsEmpty() = runTest {
        statsHandler = QueryHandler { _, _, selection, _, _ ->
            if (selection?.contains("type = 0") == true) {
                MatrixCursor(arrayOf("id", "type", "docId", "path", "title", "author", "eventTime")).apply {
                    addRow(arrayOf<Any?>(10L, 0, "uuid-solo", "/sdcard/Books/SoloBook.pdf", "Solo Title", "A. Author", 7777L))
                }
            } else {
                null
            }
        }
        metadataHandler = QueryHandler { _, _, _, _, _ -> MatrixCursor(arrayOf("uuid")) }

        val result = repository.queryActiveBook()
        assertTrue(result is BookQueryResult.Success)
        val book = (result as BookQueryResult.Success).book
        assertEquals("uuid-solo", book.uuid)
        assertEquals("Solo Title", book.title)
        assertEquals("A. Author", book.authors)
        assertEquals("pdf", book.extension)
        assertTrue(book.querySyntaxUsed.contains("OnyxStatisticsModel"))
    }

    @Test
    fun strategy2And3_fallsBackFromInlineLimitToStandardSortOrder() = runTest {
        statsHandler = QueryHandler { _, _, _, _, _ -> MatrixCursor(arrayOf("id")) }

        val observedSortOrders = mutableListOf<String?>()
        metadataHandler = QueryHandler { _, _, _, _, sortOrder ->
            observedSortOrders.add(sortOrder)
            if (sortOrder == "lastAccess DESC LIMIT 1") {
                throw IllegalArgumentException("Inline LIMIT unsupported")
            }
            if (sortOrder == "lastAccess DESC") {
                MatrixCursor(arrayOf("uuid", "nativeAbsolutePath", "title", "authors", "lastAccess")).apply {
                    addRow(arrayOf<Any?>("uuid-3", "/storage/emulated/0/Books/Neuromancer.epub", "Neuromancer", "William Gibson", 12345L))
                }
            } else {
                null
            }
        }

        val result = repository.queryActiveBook()
        assertTrue(result is BookQueryResult.Success)
        val book = (result as BookQueryResult.Success).book
        assertEquals("uuid-3", book.uuid)
        assertEquals("Neuromancer", book.title)
        assertEquals("Metadata (lastAccess DESC)", book.querySyntaxUsed)
        assertEquals(listOf("lastAccess DESC LIMIT 1", "lastAccess DESC"), observedSortOrders)
    }

    @Test
    fun strategy4_unfilteredProbeRecoversBookWhenLastAccessIsNull() = runTest {
        statsHandler = QueryHandler { _, _, _, _, _ -> MatrixCursor(arrayOf("id")) }
        metadataHandler = QueryHandler { _, _, selection, _, _ ->
            if (selection?.contains("lastAccess IS NOT NULL") == true) {
                MatrixCursor(arrayOf("uuid"))
            } else if (selection == "nativeAbsolutePath IS NOT NULL") {
                MatrixCursor(arrayOf("uuid", "nativeAbsolutePath", "name")).apply {
                    addRow(arrayOf("uuid-4", "/storage/emulated/0/Books/NullAccess.cbz", "Manga Vol. 1"))
                }
            } else {
                null
            }
        }

        val result = repository.queryActiveBook()
        assertTrue(result is BookQueryResult.Success)
        val book = (result as BookQueryResult.Success).book
        assertEquals("uuid-4", book.uuid)
        assertEquals("Manga Vol. 1", book.title)
        assertEquals("cbz", book.extension)
        assertEquals("Metadata (unfiltered fallback)", book.querySyntaxUsed)
    }

    @Test
    fun securityExceptionOnMetadataQuery_returnsError() = runTest {
        statsHandler = QueryHandler { _, _, _, _, _ -> throw SecurityException("Stats denied") }
        metadataHandler = QueryHandler { _, _, _, _, _ -> throw SecurityException("Metadata permission denied") }

        val result = repository.queryActiveBook()
        assertTrue("Expected Error but got $result", result is BookQueryResult.Error)
        val err = result as BookQueryResult.Error
        assertEquals("SecurityException", err.exceptionType)
        assertTrue(err.reason.contains("Metadata permission denied"))
    }

    @Test
    fun emptyCursors_returnsEmptyLibraryWithAccurateDiagnostics() = runTest {
        statsHandler = QueryHandler { _, _, _, _, _ -> MatrixCursor(arrayOf("id")) }
        metadataHandler = QueryHandler { _, _, _, _, _ -> MatrixCursor(arrayOf("uuid")) }

        // Without NeoReader package or manifest provider registered in PackageManager
        val emptyWithoutPkg = repository.queryActiveBook()
        assertTrue(emptyWithoutPkg is BookQueryResult.EmptyLibrary)
        val diag1 = emptyWithoutPkg as BookQueryResult.EmptyLibrary
        assertFalse(diag1.providerResolved)
        assertFalse(diag1.neoReaderInstalled)

        // Install com.onyx.kreader package + Onyx ContentProvider into ShadowPackageManager
        val shadowPm = Shadows.shadowOf(context.packageManager)
        val neoPkg = PackageInfo().apply {
            packageName = NeoReaderRepository.NEO_READER_PACKAGE
            providers = arrayOf(
                ProviderInfo().apply {
                    packageName = NeoReaderRepository.NEO_READER_PACKAGE
                    name = FakeMetadataProvider::class.java.name
                    authority = NeoReaderRepository.ONYX_AUTHORITY
                }
            )
        }
        shadowPm.installPackage(neoPkg)

        val emptyWithPkg = repository.queryActiveBook()
        assertTrue(emptyWithPkg is BookQueryResult.EmptyLibrary)
        val diag2 = emptyWithPkg as BookQueryResult.EmptyLibrary
        assertTrue(diag2.providerResolved)
        assertTrue(diag2.neoReaderInstalled)
    }

    @Test
    fun strategy1_directLookupFallsBackWhenFirmwareSchemaOmitsLocationAndNocasePath() = runTest {
        statsHandler = QueryHandler { _, _, _, _, _ ->
            MatrixCursor(arrayOf("id", "type", "docId", "path", "title", "name", "author", "eventTime")).apply {
                addRow(arrayOf<Any?>(1L, 0, "uuid-min", "/storage/emulated/0/Books/Minimal.epub", "Minimal", null, null, 5000L))
            }
        }
        val observedSelections = mutableListOf<String?>()
        metadataHandler = QueryHandler { _, _, selection, _, _ ->
            observedSelections.add(selection)
            if (selection?.contains("location") == true || selection?.contains("nocasePath") == true) {
                throw android.database.sqlite.SQLiteException("no such column: location")
            }
            MatrixCursor(arrayOf("uuid", "nativeAbsolutePath", "title", "authors", "lastAccess")).apply {
                addRow(arrayOf<Any?>("uuid-min", "/storage/emulated/0/Books/Minimal.epub", "Minimal Full Title", "Jane Doe", 9000L))
            }
        }

        val result = repository.queryActiveBook()
        assertTrue("Expected Success via minimal schema fallback, got $result", result is BookQueryResult.Success)
        val book = (result as BookQueryResult.Success).book
        assertEquals("Minimal Full Title", book.title)
        assertEquals("Jane Doe", book.authors)
        assertEquals(2, observedSelections.size)
        assertEquals("nativeAbsolutePath = ? OR uuid = ?", observedSelections[1])
    }

    class FakeStatsProvider : BaseFakeProvider()
    class FakeMetadataProvider : BaseFakeProvider()

    open class BaseFakeProvider : ContentProvider() {
        var handler: QueryHandler? = null

        override fun onCreate(): Boolean = true

        override fun query(
            uri: Uri,
            projection: Array<out String>?,
            selection: String?,
            selectionArgs: Array<out String>?,
            sortOrder: String?
        ): Cursor? = handler?.query(uri, projection, selection, selectionArgs, sortOrder)

        override fun getType(uri: Uri): String? = null
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
        override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0
    }
}
