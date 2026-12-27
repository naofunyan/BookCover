package com.naofunyan.bookcover.service

import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Looper
import android.os.ParcelFileDescriptor
import androidx.core.content.edit
import androidx.test.core.app.ApplicationProvider
import com.naofunyan.bookcover.data.ActiveBook
import com.naofunyan.bookcover.data.ActiveBookResolver
import com.naofunyan.bookcover.data.BookQueryResult
import com.naofunyan.bookcover.data.ReaderSource
import com.naofunyan.bookcover.data.ReaderSourceAvailability
import com.naofunyan.bookcover.data.ReaderSourceIds
import com.naofunyan.bookcover.preferences.SyncPreferences
import com.naofunyan.bookcover.storage.FileProbeResult
import com.naofunyan.bookcover.storage.FileStamp
import com.naofunyan.bookcover.storage.StorageAccessor
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.io.File
import java.io.InputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class ForegroundReaderTrackerTest {

    private lateinit var app: Application
    private lateinit var context: Context
    private lateinit var prefs: SyncPreferences

    private class StubReaderSource(
        override val id: String,
        override val displayName: String,
        override val candidatePackages: List<String>,
        private val book: ActiveBook
    ) : ReaderSource {
        override val defaultDataFolders: List<String> = emptyList()
        override val supportsAutoTriggerOnPlay: Boolean = true
        override suspend fun inspectAvailability(
            storageAccessor: StorageAccessor,
            customFolderPath: String?
        ): ReaderSourceAvailability = ReaderSourceAvailability.READY

        override suspend fun queryCurrentBook(
            storageAccessor: StorageAccessor,
            customFolderPath: String?
        ): BookQueryResult = BookQueryResult.Success(book)
    }

    private val dummyStorage = object : StorageAccessor {
        override val flavorName: String = "play"
        override fun hasStoragePermission(): Boolean = true
        override fun isPathCoveredByGrant(path: String): Boolean = true
        override fun getPermissionSummary(): String = "Test"
        override fun openParcelFileDescriptor(path: String): ParcelFileDescriptor? = null
        override fun openInputStream(path: String): InputStream? = null
        override fun resolveDirectFile(path: String): File? = null
        override fun getLastModifiedMillis(path: String): Long = 0L
        override fun getFileStamp(path: String): FileStamp = FileStamp()
        override fun getDirectFileStamp(path: String): FileStamp? = null
        override fun probeFileAccess(path: String) = FileProbeResult(true, 1L, false, "OK")
    }

    private val noOpDetector = object : ForegroundReaderDetector {
        override val isSupportedOnFlavor: Boolean = false
        override fun hasUsageAccessPermission(): Boolean = false
        override suspend fun getLastForegroundReader(
            candidatePackages: Set<String>,
            lookbackWindowMillis: Long
        ): ForegroundReaderEvent? = null
    }

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        context = app
        context.getSharedPreferences(SyncPreferences.PREFS_NAME, Context.MODE_PRIVATE)
            .edit(commit = true) { clear() }
        prefs = SyncPreferences(context)
        ForegroundReaderTracker.stop(context, clearObserved = true)
    }

    @After
    fun tearDown() {
        ForegroundReaderTracker.stop(context, clearObserved = true)
    }

    private fun sendTopComponent(pkg: String, cls: String = "$pkg.MainActivity") {
        app.sendBroadcast(
            Intent(AutoSyncRuntime.ACTION_ONYX_TOP_COMPONENT_CHANGE).apply {
                putExtra("args_component", ComponentName(pkg, cls))
            }
        )
        Shadows.shadowOf(Looper.getMainLooper()).idle()
    }

    @Test
    fun tracker_recordsKnownReadersWithAutoSyncOff_ignoresNonReaders_andClearsWhenAppDisabled() {
        prefs.isAppEnabled = true
        prefs.isAutoSyncEnabled = false

        ForegroundReaderTracker.syncState(context)
        assertTrue(ForegroundReaderTracker.isActive)

        for (readerPkg in listOf(
            "com.bilingify.readest",
            "com.onyx.kreader",
            "org.koreader.launcher",
            "com.foobnix.pdf.reader"
        )) {
            sendTopComponent(readerPkg)
            assertEquals(readerPkg, prefs.loadObservedForegroundReader()?.packageName)
        }

        // Non-reader packages must NOT overwrite the last known reader
        sendTopComponent("com.onyx", "com.onyx.StartupActivity")
        sendTopComponent("com.naofunyan.bookcover", "com.naofunyan.bookcover.MainActivity")
        assertEquals("com.foobnix.pdf.reader", prefs.loadObservedForegroundReader()?.packageName)

        // Disabling the app stops tracking and clears the observed reader
        prefs.isAppEnabled = false
        ForegroundReaderTracker.syncState(context)
        assertFalse(ForegroundReaderTracker.isActive)
        assertNull(prefs.loadObservedForegroundReader())

        sendTopComponent("com.bilingify.readest")
        assertNull(prefs.loadObservedForegroundReader())
    }

    @Test
    fun tracker_withAutoSyncOff_enablesActiveBookResolverToPickReadestOverNewerLibrera() = runTest {
        prefs.isAppEnabled = true
        prefs.isAutoSyncEnabled = false
        prefs.setReaderSourceEnabled(ReaderSourceIds.LIBRERA, true)
        prefs.setReaderSourceEnabled(ReaderSourceIds.READEST, true)

        val now = System.currentTimeMillis()
        val readestBook = ActiveBook(
            uuid = "readest:abc",
            title = "Readest",
            authors = "",
            nativeAbsolutePath = "/storage/emulated/0/Pictures/last-book-cover.png",
            lastAccessMillis = now - 120_000L,
            extension = "",
            querySyntaxUsed = "ReadestCoverFile",
            sourceId = ReaderSourceIds.READEST,
            coverImagePath = "/storage/emulated/0/Pictures/last-book-cover.png"
        )
        val libreraBook = ActiveBook(
            uuid = "librera:xyz",
            title = "Librera Book",
            authors = "",
            nativeAbsolutePath = "/storage/emulated/0/Books/other.epub",
            lastAccessMillis = now - 20_000L,
            extension = "EPUB",
            querySyntaxUsed = "LibreraProfile",
            sourceId = ReaderSourceIds.LIBRERA
        )

        val resolver = ActiveBookResolver(
            sources = listOf(
                StubReaderSource(ReaderSourceIds.LIBRERA, "Librera", listOf("com.foobnix.pdf.reader"), libreraBook),
                StubReaderSource(ReaderSourceIds.READEST, "Readest", listOf("com.bilingify.readest"), readestBook)
            ),
            syncPreferences = prefs,
            foregroundDetector = noOpDetector
        )

        // Without tracker, newer Librera mtime wins
        assertEquals(
            ReaderSourceIds.LIBRERA,
            (resolver.resolveActiveBook(dummyStorage) as BookQueryResult.Success).book.sourceId
        )

        // With tracker active (even with Auto-Sync OFF), switching to Readest picks Readest
        ForegroundReaderTracker.syncState(context)
        sendTopComponent("com.bilingify.readest")
        val resolved = resolver.resolveActiveBook(dummyStorage) as BookQueryResult.Success
        assertEquals(ReaderSourceIds.READEST, resolved.book.sourceId)
    }
}
