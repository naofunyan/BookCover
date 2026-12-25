package com.naofunyan.bookcover.preferences

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.naofunyan.bookcover.data.ActiveBook
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class PrivacyExclusionMatcherTest {

    private fun book(
        uuid: String = "uuid-1",
        title: String = "Test Book",
        path: String = "/storage/emulated/0/Books/Work/Report.pdf",
        ext: String = "pdf"
    ): ActiveBook = ActiveBook(
        uuid = uuid,
        title = title,
        authors = "Author",
        nativeAbsolutePath = path,
        lastAccessMillis = 1_700_000_000_000L,
        extension = ext,
        querySyntaxUsed = "Test"
    )

    @Test
    fun normalizeAndFolderBoundaryMatching() {
        assertEquals(
            "/storage/emulated/0/Books/Work",
            PrivacyExclusionMatcher.normalizeCanonicalPath("/sdcard/Books\\Work/")
        )
        assertEquals(
            "/storage/emulated/0/Books/Work",
            PrivacyExclusionMatcher.normalizeCanonicalPath("/storage/self/primary/Books//Work/")
        )
        assertTrue(
            PrivacyExclusionMatcher.isPathInsideFolder(
                "/sdcard/Books/Work/Sub/Doc.pdf",
                "/storage/emulated/0/Books/Work"
            )
        )
        assertFalse(
            PrivacyExclusionMatcher.isPathInsideFolder(
                "/storage/emulated/0/Books/Workshop/Doc.pdf",
                "/storage/emulated/0/Books/Work"
            )
        )
        assertEquals(
            "/storage/emulated/0/Books/Work",
            PrivacyExclusionMatcher.extractParentFolderPath("/sdcard/Books/Work/Doc.pdf")
        )
    }

    @Test
    fun treeDocIdConversionAndDisplayFormatting() {
        assertEquals(
            "/storage/emulated/0/Books/Private",
            PrivacyExclusionMatcher.treeDocIdToCanonicalPath("primary:Books/Private")
        )
        assertEquals(
            "/storage/emulated/0",
            PrivacyExclusionMatcher.treeDocIdToCanonicalPath("primary:")
        )
        assertEquals(
            "/storage/4A21-0000/Manga/Series",
            PrivacyExclusionMatcher.treeDocIdToCanonicalPath("4A21-0000:Manga/Series")
        )
        assertNull(PrivacyExclusionMatcher.treeDocIdToCanonicalPath("invalid-no-colon"))

        assertEquals(
            "Internal / Books / Private",
            PrivacyExclusionMatcher.formatFolderDisplayLabel("/storage/emulated/0/Books/Private")
        )
        assertEquals(
            "SD (4A21-0000) / Manga",
            PrivacyExclusionMatcher.formatFolderDisplayLabel("/storage/4A21-0000/Manga")
        )
        assertEquals(
            "Internal Storage",
            PrivacyExclusionMatcher.formatFolderDisplayLabel("/storage/emulated/0")
        )
    }

    @Test
    fun formatGroupsAndPrecedence() {
        assertTrue(IgnoredFormatGroup.PDF.matchesExtension(".PDF"))
        assertTrue(IgnoredFormatGroup.CBZ_ZIP.matchesExtension("zip"))
        assertTrue(IgnoredFormatGroup.CBZ_ZIP.matchesExtension("cbr"))
        assertTrue(IgnoredFormatGroup.EPUB.matchesExtension("epub"))
        assertTrue(IgnoredFormatGroup.MOBI.matchesExtension("mobi"))
        assertTrue(IgnoredFormatGroup.MOBI.matchesExtension("prc"))
        assertFalse(IgnoredFormatGroup.MOBI.matchesExtension("azw3"))
        assertTrue(IgnoredFormatGroup.AZW.matchesExtension("azw"))
        assertTrue(IgnoredFormatGroup.AZW.matchesExtension("azw3"))
        assertTrue(IgnoredFormatGroup.AZW.matchesExtension("kf8"))
        assertFalse(IgnoredFormatGroup.AZW.matchesExtension("mobi"))
        assertFalse(IgnoredFormatGroup.PDF.matchesExtension("epub"))

        val target = book(uuid = "b1", path = "/sdcard/Books/Work/Doc.pdf", ext = "pdf")

        // All three match -> HiddenBook wins
        val allConfig = PrivacyExclusionsConfig(
            ignoredFormats = setOf(IgnoredFormatGroup.PDF),
            ignoredFolders = listOf("/storage/emulated/0/Books/Work"),
            hiddenBooks = listOf(HiddenBookEntry("b1", "Secret Doc"))
        )
        assertTrue(PrivacyExclusionMatcher.match(target, allConfig) is BookExclusionMatch.HiddenBook)

        // Folder + Format -> IgnoredFolder wins
        val folderAndFormat = allConfig.copy(hiddenBooks = emptyList())
        assertTrue(PrivacyExclusionMatcher.match(target, folderAndFormat) is BookExclusionMatch.IgnoredFolder)

        // Format only -> IgnoredFormat
        val formatOnly = folderAndFormat.copy(ignoredFolders = emptyList())
        val formatMatch = PrivacyExclusionMatcher.match(target, formatOnly)
        assertTrue(formatMatch is BookExclusionMatch.IgnoredFormat)
        assertEquals("PDF", (formatMatch as BookExclusionMatch.IgnoredFormat).extension)

        // Empty extension falls back to filename extension
        val noExtBook = book(uuid = "b2", path = "/storage/emulated/0/Books/Novel.azw3", ext = "")
        val azwConfig = PrivacyExclusionsConfig(ignoredFormats = setOf(IgnoredFormatGroup.AZW))
        val azwMatch = PrivacyExclusionMatcher.match(noExtBook, azwConfig)
        assertTrue(azwMatch is BookExclusionMatch.IgnoredFormat)
        assertEquals("AZW3", (azwMatch as BookExclusionMatch.IgnoredFormat).extension)
    }

    @Test
    fun syncPreferencesRoundTripsExclusions() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = SyncPreferences(context)

        prefs.setHiddenBookBehavior(HiddenBookBehavior.KEEP_PREVIOUS_COVER)
        prefs.setIgnoredFormatEnabled(IgnoredFormatGroup.PDF, true)
        prefs.setIgnoredFormatEnabled(IgnoredFormatGroup.CBZ_ZIP, true)
        assertTrue(prefs.addIgnoredFolder("/sdcard/Download/Work/"))
        assertFalse(prefs.addIgnoredFolder("/storage/emulated/0/Download/Work"))
        prefs.addHiddenBook("uuid-1", "First Title", addedAtMillis = 100L)
        prefs.addHiddenBook("uuid-2", "Second Title", addedAtMillis = 200L)

        var loaded = prefs.loadConfig().privacyExclusions
        assertEquals(HiddenBookBehavior.KEEP_PREVIOUS_COVER, loaded.hiddenBookBehavior)
        assertEquals(setOf(IgnoredFormatGroup.PDF, IgnoredFormatGroup.CBZ_ZIP), loaded.ignoredFormats)
        assertEquals(listOf("/storage/emulated/0/Download/Work"), loaded.ignoredFolders)
        assertEquals(listOf("uuid-2", "uuid-1"), loaded.hiddenBooks.map { it.uuid })
        assertEquals(5, loaded.activeRuleCount)

        prefs.setIgnoredFormatEnabled(IgnoredFormatGroup.PDF, false)
        prefs.removeIgnoredFolder("/sdcard/Download/Work")
        prefs.removeHiddenBook("uuid-2")

        loaded = prefs.loadConfig().privacyExclusions
        assertEquals(setOf(IgnoredFormatGroup.CBZ_ZIP), loaded.ignoredFormats)
        assertTrue(loaded.ignoredFolders.isEmpty())
        assertEquals(listOf("uuid-1"), loaded.hiddenBooks.map { it.uuid })

        // Legacy MOBI_AZW migrates to both MOBI and AZW
        context.getSharedPreferences(SyncPreferences.PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(SyncPreferences.KEY_IGNORED_FORMATS, """["MOBI_AZW"]""")
            .commit()
        loaded = prefs.loadConfig().privacyExclusions
        assertEquals(setOf(IgnoredFormatGroup.MOBI, IgnoredFormatGroup.AZW), loaded.ignoredFormats)
    }

    @Test
    fun isTopLevelOrRootFolder_distinguishesRootsFromNestedSubfolders() {
        assertTrue(PrivacyExclusionMatcher.isTopLevelOrRootFolder("/storage/emulated/0"))
        assertTrue(PrivacyExclusionMatcher.isTopLevelOrRootFolder("/storage/4A21-0000"))
        assertTrue(PrivacyExclusionMatcher.isTopLevelOrRootFolder("/storage/emulated/0/Books"))
        assertTrue(PrivacyExclusionMatcher.isTopLevelOrRootFolder("/sdcard/Books"))
        assertTrue(PrivacyExclusionMatcher.isTopLevelOrRootFolder("/storage/4A21-0000/Books"))

        assertFalse(PrivacyExclusionMatcher.isTopLevelOrRootFolder("/storage/emulated/0/Books/Work"))
        assertFalse(PrivacyExclusionMatcher.isTopLevelOrRootFolder("/storage/4A21-0000/Books/Manga"))
        assertFalse(PrivacyExclusionMatcher.isTopLevelOrRootFolder(""))
    }

    @Test
    fun documentIdToCanonicalPath_parsesSupportedProvidersAndRejectsOpaqueIds() {
        assertEquals(
            "/storage/emulated/0/Books/Secret.epub",
            PrivacyExclusionMatcher.documentIdToCanonicalPath(
                "com.android.externalstorage.documents",
                "primary:Books/Secret.epub"
            )
        )
        assertEquals(
            "/storage/4A21-0000/Manga/Vol1.cbz",
            PrivacyExclusionMatcher.documentIdToCanonicalPath(
                "com.android.externalstorage.documents",
                "4A21-0000:Manga/Vol1.cbz"
            )
        )
        assertNull(
            PrivacyExclusionMatcher.documentIdToCanonicalPath(
                "com.android.externalstorage.documents",
                "primary:"
            )
        )
        assertNull(
            PrivacyExclusionMatcher.documentIdToCanonicalPath(
                "com.android.externalstorage.documents",
                "4A21-0000:"
            )
        )
        assertEquals(
            "/storage/emulated/0/Download/Book.pdf",
            PrivacyExclusionMatcher.documentIdToCanonicalPath(
                "com.android.providers.downloads.documents",
                "raw:/sdcard/Download/Book.pdf"
            )
        )
        assertNull(
            PrivacyExclusionMatcher.documentIdToCanonicalPath(
                "com.android.providers.downloads.documents",
                "msf:12345"
            )
        )
        assertNull(
            PrivacyExclusionMatcher.documentIdToCanonicalPath(
                "com.google.android.apps.docs.storage",
                "primary:Books/Cloud.epub"
            )
        )
    }

    @Test
    fun storageVolumeRootAndBookTitleExtraction() {
        assertEquals(
            "/storage/emulated/0",
            PrivacyExclusionMatcher.extractStorageVolumeRoot("/sdcard/Books/Dune.epub")
        )
        assertEquals(
            "/storage/4A21-0000",
            PrivacyExclusionMatcher.extractStorageVolumeRoot("/storage/4A21-0000/Manga/Vol1.cbz")
        )
        assertEquals(
            "/storage/emulated/0",
            PrivacyExclusionMatcher.extractStorageVolumeRoot("/storage/self/primary")
        )
        assertNull(PrivacyExclusionMatcher.extractStorageVolumeRoot("/storage/self"))
        assertNull(PrivacyExclusionMatcher.extractStorageVolumeRoot("/data/local/tmp/book.epub"))
        assertEquals(
            "My Secret Novel",
            PrivacyExclusionMatcher.extractBookTitleFromPath("/sdcard/Books/My Secret Novel.epub")
        )
    }

    @Test
    fun hiddenBookPathMatchingAndPreferencesPruneRoundTrip() {
        val pathOnlyEntry = HiddenBookEntry(
            uuid = "",
            title = "Secret",
            normalizedPath = "/storage/emulated/0/Books/Secret.epub"
        )
        val matchingBook = book(
            uuid = "neoreader-99",
            title = "Secret Real Title",
            path = "/sdcard/Books/secret.epub",
            ext = "epub"
        )
        val otherBook = book(
            uuid = "neoreader-100",
            title = "Public Book",
            path = "/storage/emulated/0/Books/Public.epub",
            ext = "epub"
        )

        val config = PrivacyExclusionsConfig(hiddenBooks = listOf(pathOnlyEntry))
        assertTrue(PrivacyExclusionMatcher.match(matchingBook, config) is BookExclusionMatch.HiddenBook)
        assertNull(PrivacyExclusionMatcher.match(otherBook, config))

        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = SyncPreferences(context)
        assertTrue(
            prefs.addHiddenBook(
                uuid = "",
                title = "Secret",
                addedAtMillis = 100L,
                rawPath = "/sdcard/Books/Secret.epub"
            )
        )
        // Duplicate by path (case-insensitive) returns false and enriches UUID
        assertFalse(
            prefs.addHiddenBook(
                uuid = "neoreader-99",
                title = "Secret Real Title",
                addedAtMillis = 200L,
                rawPath = "/storage/emulated/0/Books/secret.epub"
            )
        )
        assertTrue(
            prefs.addHiddenBook(
                uuid = "",
                title = "Another",
                addedAtMillis = 300L,
                rawPath = "/storage/emulated/0/Books/Another.pdf"
            )
        )

        var loaded = prefs.loadConfig().privacyExclusions.hiddenBooks
        assertEquals(2, loaded.size)
        val merged = loaded.first { it.normalizedPath.equals("/storage/emulated/0/Books/Secret.epub", ignoreCase = true) }
        assertEquals("neoreader-99", merged.uuid)
        assertEquals("Secret Real Title", merged.title)

        // Batch prune by path removes only matching entries
        val pruned = prefs.removeHiddenBooksByPaths(setOf("/sdcard/Books/ANOTHER.pdf"))
        assertEquals(1, pruned)
        loaded = prefs.loadConfig().privacyExclusions.hiddenBooks
        assertEquals(1, loaded.size)
        assertEquals("neoreader-99", loaded.first().uuid)

        // Remove by rawPath
        prefs.removeHiddenBook(rawPath = "/sdcard/Books/Secret.epub")
        assertTrue(prefs.loadConfig().privacyExclusions.hiddenBooks.isEmpty())
    }

    @Test
    fun hiddenBooksQuery_filtersDiacriticInsensitivelyAndSortsAllOrders() {
        val entries = listOf(
            HiddenBookEntry(uuid = "u3", title = "Zebra Tale", addedAtMillis = 3_000L),
            HiddenBookEntry(uuid = "u2", title = "Đắc Nhân Tâm", addedAtMillis = 2_000L),
            HiddenBookEntry(uuid = "u1", title = "alpha Guide", addedAtMillis = 1_000L)
        )

        assertEquals(
            listOf("Zebra Tale", "Đắc Nhân Tâm", "alpha Guide"),
            HiddenBooksQuery.filterAndSort(entries, "", HiddenBooksSortOrder.NEWEST).map { it.title }
        )
        assertEquals(
            listOf("alpha Guide", "Đắc Nhân Tâm", "Zebra Tale"),
            HiddenBooksQuery.filterAndSort(entries, "", HiddenBooksSortOrder.OLDEST).map { it.title }
        )
        assertEquals(
            listOf("alpha Guide", "Đắc Nhân Tâm", "Zebra Tale"),
            HiddenBooksQuery.filterAndSort(entries, "", HiddenBooksSortOrder.TITLE_ASC).map { it.title }
        )
        assertEquals(
            listOf("Zebra Tale", "Đắc Nhân Tâm", "alpha Guide"),
            HiddenBooksQuery.filterAndSort(entries, "", HiddenBooksSortOrder.TITLE_DESC).map { it.title }
        )

        // Legacy entries with 0L timestamps preserve stored order on NEWEST and reverse on OLDEST
        val legacyEntries = listOf(
            HiddenBookEntry(uuid = "l3", title = "Newest Legacy", addedAtMillis = 0L),
            HiddenBookEntry(uuid = "l2", title = "Middle Legacy", addedAtMillis = 0L),
            HiddenBookEntry(uuid = "l1", title = "Oldest Legacy", addedAtMillis = 0L)
        )
        assertEquals(
            listOf("Newest Legacy", "Middle Legacy", "Oldest Legacy"),
            HiddenBooksQuery.filterAndSort(legacyEntries, "", HiddenBooksSortOrder.NEWEST).map { it.title }
        )
        assertEquals(
            listOf("Oldest Legacy", "Middle Legacy", "Newest Legacy"),
            HiddenBooksQuery.filterAndSort(legacyEntries, "", HiddenBooksSortOrder.OLDEST).map { it.title }
        )

        // Search filtering: case-insensitive, trimmed, diacritic-insensitive, blank, non-matching
        assertEquals(
            listOf("Đắc Nhân Tâm"),
            HiddenBooksQuery.filterAndSort(entries, "  dac nhan  ", HiddenBooksSortOrder.NEWEST).map { it.title }
        )
        assertEquals(
            listOf("alpha Guide"),
            HiddenBooksQuery.filterAndSort(entries, "ALPHA", HiddenBooksSortOrder.NEWEST).map { it.title }
        )
        assertEquals(
            3,
            HiddenBooksQuery.filterAndSort(entries, "   ", HiddenBooksSortOrder.NEWEST).size
        )
        assertTrue(
            HiddenBooksQuery.filterAndSort(entries, "no-such-book", HiddenBooksSortOrder.NEWEST).isEmpty()
        )
    }

    @Test
    fun syncPreferences_persistsHiddenBooksSortOrder() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = SyncPreferences(context)
        assertEquals(HiddenBooksSortOrder.NEWEST, prefs.hiddenBooksSortOrder)

        HiddenBooksSortOrder.entries.forEach { order ->
            prefs.hiddenBooksSortOrder = order
            assertEquals(order, prefs.hiddenBooksSortOrder)
        }
    }

    @Test
    fun hiddenBooksQuery_paginatesAndClampsPages() {
        val emptyPage = HiddenBooksQuery.paginate(emptyList(), requestedPage = 0)
        assertTrue(emptyPage.pageItems.isEmpty())
        assertEquals(0, emptyPage.currentPage)
        assertEquals(1, emptyPage.totalPages)
        assertEquals(0, emptyPage.totalItems)

        val entries = (1..11).map { i ->
            HiddenBookEntry(uuid = "u$i", title = "Book %02d".format(i), addedAtMillis = i.toLong())
        }
        val singlePage = HiddenBooksQuery.paginate(entries.take(5), requestedPage = 0)
        assertEquals(5, singlePage.pageItems.size)
        assertEquals(1, singlePage.totalPages)

        val page0 = HiddenBooksQuery.paginate(entries, requestedPage = 0)
        assertEquals(5, page0.pageItems.size)
        assertEquals(0, page0.currentPage)
        assertEquals(3, page0.totalPages)
        assertEquals("Book 01", page0.pageItems.first().title)
        assertEquals("Book 05", page0.pageItems.last().title)

        val page1 = HiddenBooksQuery.paginate(entries, requestedPage = 1)
        assertEquals(5, page1.pageItems.size)
        assertEquals("Book 06", page1.pageItems.first().title)
        assertEquals("Book 10", page1.pageItems.last().title)

        val page2 = HiddenBooksQuery.paginate(entries, requestedPage = 2)
        assertEquals(1, page2.pageItems.size)
        assertEquals("Book 11", page2.pageItems.single().title)

        assertEquals(0, HiddenBooksQuery.paginate(entries, requestedPage = -5).currentPage)
        assertEquals(2, HiddenBooksQuery.paginate(entries, requestedPage = 99).currentPage)
    }

    @Test
    fun syncPreferences_clearHiddenBooksRemovesAllEntries() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = SyncPreferences(context)
        assertTrue(prefs.addHiddenBook(uuid = "a", title = "Alpha", addedAtMillis = 100L))
        assertTrue(prefs.addHiddenBook(uuid = "b", title = "Beta", addedAtMillis = 200L))
        assertEquals(2, prefs.loadConfig().privacyExclusions.hiddenBooks.size)

        assertEquals(2, prefs.clearHiddenBooks())
        assertTrue(prefs.loadConfig().privacyExclusions.hiddenBooks.isEmpty())
        assertEquals(0, prefs.clearHiddenBooks())
    }

    @Test
    fun excludedFoldersQuery_filtersDiacriticInsensitivelySortsAndPaginates() {
        val folders = listOf(
            "/storage/emulated/0/Books/Alpha",
            "/storage/emulated/0/Books/Đời Sống",
            "/storage/emulated/0/Books/Zeta"
        )

        // Stored list is append-order, so NEWEST reverses stored order and OLDEST keeps it
        assertEquals(
            listOf(
                "/storage/emulated/0/Books/Zeta",
                "/storage/emulated/0/Books/Đời Sống",
                "/storage/emulated/0/Books/Alpha"
            ),
            ExcludedFoldersQuery.filterAndSort(folders, "", HiddenBooksSortOrder.NEWEST)
        )
        assertEquals(
            folders,
            ExcludedFoldersQuery.filterAndSort(folders, "", HiddenBooksSortOrder.OLDEST)
        )
        assertEquals(
            listOf(
                "/storage/emulated/0/Books/Alpha",
                "/storage/emulated/0/Books/Đời Sống",
                "/storage/emulated/0/Books/Zeta"
            ),
            ExcludedFoldersQuery.filterAndSort(folders, "", HiddenBooksSortOrder.TITLE_ASC)
        )
        assertEquals(
            listOf(
                "/storage/emulated/0/Books/Zeta",
                "/storage/emulated/0/Books/Đời Sống",
                "/storage/emulated/0/Books/Alpha"
            ),
            ExcludedFoldersQuery.filterAndSort(folders, "", HiddenBooksSortOrder.TITLE_DESC)
        )

        // Diacritic-insensitive search on formatted label & raw path
        assertEquals(
            listOf("/storage/emulated/0/Books/Đời Sống"),
            ExcludedFoldersQuery.filterAndSort(folders, "  doi song ", HiddenBooksSortOrder.NEWEST)
        )
        assertEquals(
            listOf("/storage/emulated/0/Books/Alpha"),
            ExcludedFoldersQuery.filterAndSort(folders, "internal / books / alpha", HiddenBooksSortOrder.NEWEST)
        )
        assertTrue(
            ExcludedFoldersQuery.filterAndSort(folders, "no-such-folder", HiddenBooksSortOrder.NEWEST).isEmpty()
        )

        // Pagination (DEFAULT_PAGE_SIZE = 5)
        val many = (1..11).map { "/storage/emulated/0/Books/Folder%02d".format(it) }
        val p0 = ExcludedFoldersQuery.paginate(many, 0)
        assertEquals(5, p0.pageItems.size)
        assertEquals(3, p0.totalPages)
        assertEquals(many[0], p0.pageItems.first())
        assertEquals(many[4], p0.pageItems.last())

        val p2 = ExcludedFoldersQuery.paginate(many, 99)
        assertEquals(2, p2.currentPage)
        assertEquals(listOf(many[10]), p2.pageItems)
        assertEquals(0, ExcludedFoldersQuery.paginate(many, -3).currentPage)
    }

    @Test
    fun syncPreferences_persistsExcludedFoldersSortOrderAndClearIgnoredFolders() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = SyncPreferences(context)
        assertEquals(HiddenBooksSortOrder.NEWEST, prefs.excludedFoldersSortOrder)

        HiddenBooksSortOrder.entries.forEach { order ->
            prefs.excludedFoldersSortOrder = order
            assertEquals(order, prefs.excludedFoldersSortOrder)
        }

        assertTrue(prefs.addIgnoredFolder("/storage/emulated/0/Books/Work"))
        assertTrue(prefs.addIgnoredFolder("/storage/emulated/0/Books/Manga"))
        assertEquals(2, prefs.loadConfig().privacyExclusions.ignoredFolders.size)

        assertEquals(2, prefs.clearIgnoredFolders())
        assertTrue(prefs.loadConfig().privacyExclusions.ignoredFolders.isEmpty())
        assertEquals(0, prefs.clearIgnoredFolders())
    }
}
