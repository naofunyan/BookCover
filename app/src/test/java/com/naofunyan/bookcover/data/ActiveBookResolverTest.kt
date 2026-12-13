package com.naofunyan.bookcover.data

import android.app.Application
import android.content.Context
import androidx.core.content.edit
import androidx.test.core.app.ApplicationProvider
import com.naofunyan.bookcover.preferences.SyncPreferences
import com.naofunyan.bookcover.service.ForegroundReaderDetector
import com.naofunyan.bookcover.service.ForegroundReaderEvent
import com.naofunyan.bookcover.storage.FileProbeResult
import com.naofunyan.bookcover.storage.StorageAccessor
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.InputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class ActiveBookResolverTest {

    private lateinit var context: Context
    private lateinit var prefs: SyncPreferences

    private val dummyStorage = object : StorageAccessor {
        override val flavorName: String = "test"
        override fun hasStoragePermission(): Boolean = true
        override fun getPermissionSummary(): String = "Granted"
        override fun openParcelFileDescriptor(path: String) = null
        override fun openInputStream(path: String): InputStream? = null
        override fun resolveDirectFile(path: String): File? = null
        override fun probeFileAccess(path: String) = FileProbeResult(true, 100L, true, "OK")
    }

    private class FakeReaderSource(
        override val id: String,
        override val displayName: String,
        override val candidatePackages: List<String>,
        private val availability: ReaderSourceAvailability = ReaderSourceAvailability.READY,
        private val result: BookQueryResult
    ) : ReaderSource {
        override val defaultDataFolders: List<String> = emptyList()
        override val supportsAutoTriggerOnPlay: Boolean = id == ReaderSourceIds.NEOREADER
        override suspend fun inspectAvailability(storageAccessor: StorageAccessor, customFolderPath: String?) = availability
        override suspend fun queryCurrentBook(storageAccessor: StorageAccessor, customFolderPath: String?) = result
    }

    private class FakeForegroundDetector(
        override val isSupportedOnFlavor: Boolean = true,
        private val permitted: Boolean = true,
        private val event: ForegroundReaderEvent? = null
    ) : ForegroundReaderDetector {
        override fun hasUsageAccessPermission(): Boolean = permitted
        override suspend fun getLastForegroundReader(
            candidatePackages: Set<String>,
            lookbackWindowMillis: Long
        ): ForegroundReaderEvent? = event?.takeIf { it.packageName in candidatePackages }
    }

    private fun sampleBook(id: String, title: String, lastAccessMillis: Long): ActiveBook =
        ActiveBook(
            uuid = "uuid-$id",
            title = title,
            authors = "Author",
            nativeAbsolutePath = "/storage/emulated/0/Books/$id.epub",
            lastAccessMillis = lastAccessMillis,
            extension = "epub",
            querySyntaxUsed = "Test",
            sourceId = id
        )

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences(SyncPreferences.PREFS_NAME, Context.MODE_PRIVATE)
            .edit(commit = true) { clear() }
        prefs = SyncPreferences(context)
    }

    @Test
    fun computeThirdPartyBookUuid_isStableAndNamespaced() {
        val hash1 = computeThirdPartyBookUuid(ReaderSourceIds.KOREADER, "/storage/emulated/0/Books/Dune.epub")
        val hash2 = computeThirdPartyBookUuid(ReaderSourceIds.KOREADER, "/storage/emulated/0/Books/Dune.epub")
        val hashOtherSource = computeThirdPartyBookUuid(ReaderSourceIds.LIBRERA, "/storage/emulated/0/Books/Dune.epub")
        val hashOtherPath = computeThirdPartyBookUuid(ReaderSourceIds.KOREADER, "/storage/emulated/0/Books/Other.epub")

        assertTrue(hash1.startsWith("koreader:"))
        assertEquals(hash1, hash2)
        assertNotEquals(hash1, hashOtherSource)
        assertNotEquals(hash1, hashOtherPath)
    }

    @Test
    fun resolveActiveBook_picksHighestTimestampWhenTieBreakerDisabled() = runTest {
        prefs.setReaderSourceEnabled(ReaderSourceIds.NEOREADER, true)
        prefs.setReaderSourceEnabled(ReaderSourceIds.KOREADER, true)
        prefs.isUsageAccessTieBreakerEnabled = false

        val neoBook = sampleBook(ReaderSourceIds.NEOREADER, "Neo Book", 1_000L)
        val koBook = sampleBook(ReaderSourceIds.KOREADER, "KO Book", 2_000L)

        val resolver = ActiveBookResolver(
            sources = listOf(
                FakeReaderSource(ReaderSourceIds.NEOREADER, "NeoReader", listOf("com.onyx.kreader"), result = BookQueryResult.Success(neoBook)),
                FakeReaderSource(ReaderSourceIds.KOREADER, "KOReader", listOf("org.koreader.launcher"), result = BookQueryResult.Success(koBook))
            ),
            syncPreferences = prefs,
            foregroundDetector = FakeForegroundDetector(
                event = ForegroundReaderEvent("com.onyx.kreader", 9_999L)
            ),
            clockMillis = { 10_000L }
        )

        val res = resolver.resolveActiveBook(dummyStorage) as BookQueryResult.Success
        assertEquals("KO Book", res.book.title)
    }

    @Test
    fun resolveActiveBook_prefersRecentForegroundReaderAndIgnoresStaleForeground() = runTest {
        prefs.setReaderSourceEnabled(ReaderSourceIds.NEOREADER, true)
        prefs.setReaderSourceEnabled(ReaderSourceIds.KOREADER, true)
        prefs.isUsageAccessTieBreakerEnabled = true

        val neoBook = sampleBook(ReaderSourceIds.NEOREADER, "Neo Book", 1_000L)
        val koBook = sampleBook(ReaderSourceIds.KOREADER, "KO Book", 5_000L)
        val now = 10_000_000L

        val recentResolver = ActiveBookResolver(
            sources = listOf(
                FakeReaderSource(ReaderSourceIds.NEOREADER, "NeoReader", listOf("com.onyx.kreader"), result = BookQueryResult.Success(neoBook)),
                FakeReaderSource(ReaderSourceIds.KOREADER, "KOReader", listOf("org.koreader.launcher"), result = BookQueryResult.Success(koBook))
            ),
            syncPreferences = prefs,
            foregroundDetector = FakeForegroundDetector(
                event = ForegroundReaderEvent("com.onyx.kreader", now - 60_000L)
            ),
            clockMillis = { now }
        )
        val recentRes = recentResolver.resolveActiveBook(dummyStorage) as BookQueryResult.Success
        assertEquals("Neo Book", recentRes.book.title)

        // Stale foreground (>30 min) falls back to highest lastAccessMillis (koBook)
        val staleResolver = ActiveBookResolver(
            sources = listOf(
                FakeReaderSource(ReaderSourceIds.NEOREADER, "NeoReader", listOf("com.onyx.kreader"), result = BookQueryResult.Success(neoBook)),
                FakeReaderSource(ReaderSourceIds.KOREADER, "KOReader", listOf("org.koreader.launcher"), result = BookQueryResult.Success(koBook))
            ),
            syncPreferences = prefs,
            foregroundDetector = FakeForegroundDetector(
                event = ForegroundReaderEvent("com.onyx.kreader", now - 45L * 60L * 1000L)
            ),
            clockMillis = { now }
        )
        val staleRes = staleResolver.resolveActiveBook(dummyStorage) as BookQueryResult.Success
        assertEquals("KO Book", staleRes.book.title)
    }

    @Test
    fun resolveActiveBook_ignoresDisabledSourcesAndReturnsDiagnosticWhenAllEmpty() = runTest {
        prefs.setReaderSourceEnabled(ReaderSourceIds.NEOREADER, true)
        prefs.setReaderSourceEnabled(ReaderSourceIds.KOREADER, false)

        val neoEmpty = BookQueryResult.EmptyLibrary(true, true, "Neo empty")
        val koBook = sampleBook(ReaderSourceIds.KOREADER, "Disabled KO", 99_999L)

        val resolver = ActiveBookResolver(
            sources = listOf(
                FakeReaderSource(ReaderSourceIds.NEOREADER, "NeoReader", listOf("com.onyx.kreader"), result = neoEmpty),
                FakeReaderSource(ReaderSourceIds.KOREADER, "KOReader", listOf("org.koreader.launcher"), result = BookQueryResult.Success(koBook))
            ),
            syncPreferences = prefs,
            foregroundDetector = FakeForegroundDetector()
        )

        val res = resolver.resolveActiveBook(dummyStorage)
        assertTrue(res is BookQueryResult.EmptyLibrary)
        assertEquals("Neo empty", (res as BookQueryResult.EmptyLibrary).diagnosticNote)

        // All sources disabled
        prefs.setReaderSourceEnabled(ReaderSourceIds.NEOREADER, false)
        val noneEnabled = resolver.resolveActiveBook(dummyStorage)
        assertTrue(noneEnabled is BookQueryResult.EmptyLibrary)
    }

    @Test
    fun inspectAllSources_returnsAvailabilityAndDetectedBook() = runTest {
        prefs.setReaderSourceEnabled(ReaderSourceIds.NEOREADER, true)
        val neoBook = sampleBook(ReaderSourceIds.NEOREADER, "Inspect Book", 1_000L)

        val resolver = ActiveBookResolver(
            sources = listOf(
                FakeReaderSource(
                    id = ReaderSourceIds.NEOREADER,
                    displayName = "NeoReader",
                    candidatePackages = listOf("com.onyx.kreader"),
                    availability = ReaderSourceAvailability.READY,
                    result = BookQueryResult.Success(neoBook)
                ),
                FakeReaderSource(
                    id = ReaderSourceIds.KOREADER,
                    displayName = "KOReader",
                    candidatePackages = listOf("org.koreader.launcher"),
                    availability = ReaderSourceAvailability.NOT_INSTALLED,
                    result = BookQueryResult.EmptyLibrary(false, false, "Not installed")
                )
            ),
            syncPreferences = prefs,
            foregroundDetector = FakeForegroundDetector()
        )

        val statuses = resolver.inspectAllSources(dummyStorage)
        assertEquals(2, statuses.size)
        assertEquals(ReaderSourceAvailability.READY, statuses[0].availability)
        assertEquals("Inspect Book", statuses[0].lastDetectedBook?.title)
        assertTrue(statuses[0].isEnabled)
        assertEquals(ReaderSourceAvailability.NOT_INSTALLED, statuses[1].availability)
        assertEquals(null, statuses[1].lastDetectedBook)
    }
}
