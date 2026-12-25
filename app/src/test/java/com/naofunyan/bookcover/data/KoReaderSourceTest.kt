package com.naofunyan.bookcover.data

import android.app.Application
import android.content.Context
import android.os.ParcelFileDescriptor
import androidx.test.core.app.ApplicationProvider
import com.naofunyan.bookcover.storage.FileProbeResult
import com.naofunyan.bookcover.storage.StorageAccessor
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.File
import java.io.InputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class KoReaderSourceTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var app: Application
    private lateinit var context: Context

    private class MemoryStorageAccessor(
        override val flavorName: String = "play",
        private val filesByPath: Map<String, String>,
        private val coveredPaths: Set<String> = filesByPath.keys + "/storage/emulated/0/koreader",
        private val fileMtimes: Map<String, Long> = emptyMap()
    ) : StorageAccessor {
        override fun hasStoragePermission(): Boolean = true
        override fun isPathCoveredByGrant(path: String): Boolean =
            path in coveredPaths || coveredPaths.any { path.startsWith("$it/") }
        override fun getPermissionSummary(): String = "Test"
        override fun openParcelFileDescriptor(path: String): ParcelFileDescriptor? = null
        override fun openInputStream(path: String): InputStream? =
            filesByPath[path]?.let { ByteArrayInputStream(it.toByteArray(Charsets.UTF_8)) }
        override fun resolveDirectFile(path: String): File? = null
        override fun getLastModifiedMillis(path: String): Long = fileMtimes[path] ?: 0L
        override fun probeFileAccess(path: String) = FileProbeResult(true, 100L, false, "OK")
    }

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        context = app
        Shadows.shadowOf(app.packageManager).apply {
            val pkgInfo = android.content.pm.PackageInfo().apply {
                packageName = "org.koreader.launcher"
            }
            installPackage(pkgInfo)
        }
    }

    private fun readFixture(name: String): String =
        javaClass.classLoader!!.getResourceAsStream("fixtures/$name")!!.bufferedReader().use { it.readText() }

    @Test
    fun parseHistoryAndSidecarFixtures_extractsTitleAuthorsEpochMillisAndEpubProgress() = runTest {
        val historyText = readFixture("koreader_history.lua")
        val metadataText = readFixture("koreader_metadata.epub.lua")
        val storage = MemoryStorageAccessor(
            filesByPath = mapOf(
                "/storage/emulated/0/koreader/history.lua" to historyText,
                "/storage/emulated/0/Download/test/The Call of the Wild.sdr/metadata.epub.lua" to metadataText
            ),
            coveredPaths = setOf(
                "/storage/emulated/0/koreader",
                "/storage/emulated/0/Download/test"
            )
        )

        val source = KoReaderSource(context)
        assertEquals(ReaderSourceAvailability.READY, source.inspectAvailability(storage))

        val result = source.queryCurrentBook(storage)
        assertTrue(result is BookQueryResult.Success)
        val book = (result as BookQueryResult.Success).book
        assertEquals(ReaderSourceIds.KOREADER, book.sourceId)
        assertTrue(book.uuid.startsWith("koreader:"))
        assertEquals("The Call of the Wild", book.title)
        assertEquals("Jack London", book.authors)
        assertEquals("/storage/emulated/0/Download/test/The Call of the Wild.epub", book.nativeAbsolutePath)
        assertEquals(1796526908L * 1000L, book.lastAccessMillis)
        assertEquals("epub", book.extension)
        val progress = requireNotNull(book.readingProgress)
        assertEquals(40, progress.currentPage)
        assertEquals(158, progress.totalPages)
        assertEquals(25, progress.percentage)
    }

    @Test
    fun queryCurrentBook_fallsBackToSettingsLastFileAndMissingSidecarFilename() = runTest {
        val settingsLua = """
            return {
                ["lastfile"] = "/sdcard/Books/Escaped \"Quote\" [Draft].pdf",
            }
        """.trimIndent()
        val storage = MemoryStorageAccessor(
            filesByPath = mapOf(
                "/storage/emulated/0/koreader/settings.reader.lua" to settingsLua
            ),
            coveredPaths = setOf("/storage/emulated/0/koreader")
        )

        val source = KoReaderSource(context)
        val result = source.queryCurrentBook(storage) as BookQueryResult.Success
        assertEquals("/storage/emulated/0/Books/Escaped \"Quote\" [Draft].pdf", result.book.nativeAbsolutePath)
        assertEquals("Escaped \"Quote\" [Draft]", result.book.title)
        assertEquals("pdf", result.book.extension)
        assertNull(result.book.readingProgress)
    }

    @Test
    fun queryCurrentBook_supportsPdfLastPageAndCentralizedDocSettingsFallback() = runTest {
        val historyLua = """
            return {
                [1] = {
                    ["time"] = 1796526900,
                    ["file"] = "/storage/emulated/0/Books/Manual.pdf",
                },
            }
        """.trimIndent()
        val pdfMeta = """
            return {
                ["doc_pages"] = 200,
                ["last_page"] = 50,
                ["percent_finished"] = 0.25,
                ["doc_props"] = {
                    ["title"] = "Boox User Manual",
                    ["authors"] = "Onyx",
                },
            }
        """.trimIndent()
        val storage = MemoryStorageAccessor(
            filesByPath = mapOf(
                "/storage/emulated/0/koreader/history.lua" to historyLua,
                "/storage/emulated/0/koreader/docsettings/storage/emulated/0/Books/Manual.sdr/metadata.pdf.lua" to pdfMeta
            ),
            coveredPaths = setOf("/storage/emulated/0/koreader")
        )

        val result = KoReaderSource(context).queryCurrentBook(storage) as BookQueryResult.Success
        assertEquals("Boox User Manual", result.book.title)
        assertEquals("Onyx", result.book.authors)
        assertEquals(ReadingProgress(50, 200, 25), result.book.readingProgress)
    }

    @Test
    fun activeBookWatchedDirectories_watchesSiblingAndDocsettingsSdrSidecars() {
        val source = KoReaderSource(context)
        val koBook = ActiveBook(
            uuid = "koreader:123",
            title = "The Hound of the Baskervilles",
            authors = "Arthur Conan Doyle",
            nativeAbsolutePath = "/sdcard/Books/The Hound of the Baskervilles.epub",
            lastAccessMillis = 1_000L,
            extension = "epub",
            querySyntaxUsed = "KOReader history.lua",
            sourceId = ReaderSourceIds.KOREADER
        )

        val specs = source.activeBookWatchedDirectories(koBook)
        assertEquals(
            listOf(
                "/storage/emulated/0/Books/The Hound of the Baskervilles.sdr",
                "/storage/emulated/0/koreader/docsettings/storage/emulated/0/Books/The Hound of the Baskervilles.sdr"
            ),
            specs.map { it.directoryPath }
        )

        val siblingFilter = specs.first().fileNameFilter
        assertTrue(siblingFilter("metadata.epub.lua"))
        assertTrue(siblingFilter("metadata.pdf.lua"))
        assertFalse(siblingFilter("metadata.epub.lua.tmp"))
        assertFalse(siblingFilter("notes.txt"))

        val nonKoBook = koBook.copy(sourceId = ReaderSourceIds.NEOREADER)
        assertTrue(source.activeBookWatchedDirectories(nonKoBook).isEmpty())
    }

    @Test
    fun queryCurrentBook_usesSafLastModifiedFromSidecarWhenPlayFlavorReturnsNullDirectFile() = runTest {
        val historyLua = """
            return {
                [1] = {
                    ["time"] = 1796526000,
                    ["file"] = "/storage/emulated/0/Books/Dune.epub",
                },
            }
        """.trimIndent()
        val sidecarLua = """
            return {
                ["doc_pages"] = 400,
                ["last_page"] = 120,
                ["percent_finished"] = 0.30,
            }
        """.trimIndent()
        val sidecarPath = "/storage/emulated/0/Books/Dune.sdr/metadata.epub.lua"
        val resumedMillis = 1796529999_000L
        val storage = MemoryStorageAccessor(
            flavorName = "play",
            filesByPath = mapOf(
                "/storage/emulated/0/koreader/history.lua" to historyLua,
                sidecarPath to sidecarLua
            ),
            coveredPaths = setOf(
                "/storage/emulated/0/koreader",
                "/storage/emulated/0/Books"
            ),
            fileMtimes = mapOf(sidecarPath to resumedMillis)
        )

        val result = KoReaderSource(context).queryCurrentBook(storage) as BookQueryResult.Success
        assertEquals(resumedMillis, result.book.lastAccessMillis)
    }

    @Test
    fun queryCurrentBook_prefersNewerSettingsLastFileAndBumpsTimestampOnPlaySaf() = runTest {
        val historyLua = """
            return {
                [1] = {
                    ["time"] = 1796526000,
                    ["file"] = "/storage/emulated/0/Books/Older.epub",
                },
            }
        """.trimIndent()
        val matchingSettingsLua = """
            return {
                ["lastfile"] = "/storage/emulated/0/Books/Older.epub",
            }
        """.trimIndent()
        val switchedSettingsLua = """
            return {
                ["lastfile"] = "/storage/emulated/0/Books/Newer.epub",
            }
        """.trimIndent()
        val settingsPath = "/storage/emulated/0/koreader/settings.reader.lua"
        val newerSettingsMillis = 1796529500_000L

        val bumpedResult = KoReaderSource(context).queryCurrentBook(
            MemoryStorageAccessor(
                flavorName = "play",
                filesByPath = mapOf(
                    "/storage/emulated/0/koreader/history.lua" to historyLua,
                    settingsPath to matchingSettingsLua
                ),
                coveredPaths = setOf("/storage/emulated/0/koreader"),
                fileMtimes = mapOf(settingsPath to newerSettingsMillis)
            )
        ) as BookQueryResult.Success
        assertEquals("/storage/emulated/0/Books/Older.epub", bumpedResult.book.nativeAbsolutePath)
        assertEquals(newerSettingsMillis, bumpedResult.book.lastAccessMillis)

        val switchedResult = KoReaderSource(context).queryCurrentBook(
            MemoryStorageAccessor(
                flavorName = "play",
                filesByPath = mapOf(
                    "/storage/emulated/0/koreader/history.lua" to historyLua,
                    settingsPath to switchedSettingsLua
                ),
                coveredPaths = setOf("/storage/emulated/0/koreader"),
                fileMtimes = mapOf(settingsPath to newerSettingsMillis)
            )
        ) as BookQueryResult.Success
        assertEquals("/storage/emulated/0/Books/Newer.epub", switchedResult.book.nativeAbsolutePath)
        assertEquals(newerSettingsMillis, switchedResult.book.lastAccessMillis)
    }

    @Test
    fun parseSidecarMetadata_honorsSummaryStatusCompleteAndReading() {
        val completeEarly = """
            return {
                ["doc_pages"] = 300,
                ["last_page"] = 285,
                ["percent_finished"] = 0.95,
                ["summary"] = {
                    ["status"] = "complete",
                },
            }
        """.trimIndent()
        val earlyMeta = requireNotNull(KoReaderSource.parseSidecarMetadata(completeEarly))
        val earlyProgress = requireNotNull(earlyMeta.progress)
        assertTrue(earlyProgress.isMarkedComplete)
        assertTrue(earlyProgress.isComplete)
        assertEquals(285, earlyProgress.currentPage)
        assertEquals(300, earlyProgress.totalPages)

        val completeNoPages = """
            return {
                ["summary"] = {
                    ["status"] = "COMPLETE",
                },
            }
        """.trimIndent()
        val noPagesProgress = requireNotNull(KoReaderSource.parseSidecarMetadata(completeNoPages)?.progress)
        assertTrue(noPagesProgress.isMarkedComplete)
        assertTrue(noPagesProgress.isComplete)
        assertEquals(100, noPagesProgress.percentage)

        val stillReading = """
            return {
                ["doc_pages"] = 300,
                ["last_page"] = 299,
                ["percent_finished"] = 0.9967,
                ["summary"] = {
                    ["status"] = "reading",
                },
            }
        """.trimIndent()
        val readingProgress = requireNotNull(KoReaderSource.parseSidecarMetadata(stillReading)?.progress)
        assertFalse(readingProgress.isMarkedComplete)
        assertFalse(readingProgress.isComplete)
    }
}
