package com.naofunyan.bookcover.data

import android.app.Application
import android.content.Context
import android.os.ParcelFileDescriptor
import androidx.test.core.app.ApplicationProvider
import com.naofunyan.bookcover.storage.FileProbeResult
import com.naofunyan.bookcover.storage.StorageAccessor
import com.naofunyan.bookcover.storage.StorageEntry
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.File
import java.io.InputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class LibreraSourceTest {

    private lateinit var app: Application
    private lateinit var context: Context

    private class TreeMemoryStorageAccessor(
        override val flavorName: String = "github",
        private val filesByPath: Map<String, String>,
        private val dirsByPath: Map<String, List<StorageEntry>>,
        private val coveredRoots: Set<String> = setOf("/storage/emulated/0/Librera")
    ) : StorageAccessor {
        override fun hasStoragePermission(): Boolean = true
        override fun isPathCoveredByGrant(path: String): Boolean =
            coveredRoots.any { path == it || path.startsWith("$it/") }
        override fun listChildren(dirPath: String): List<StorageEntry> = dirsByPath[dirPath].orEmpty()
        override fun getPermissionSummary(): String = "Test"
        override fun openParcelFileDescriptor(path: String): ParcelFileDescriptor? = null
        override fun openInputStream(path: String): InputStream? =
            filesByPath[path]?.let { ByteArrayInputStream(it.toByteArray(Charsets.UTF_8)) }
        override fun resolveDirectFile(path: String): File? = null
        override fun probeFileAccess(path: String) = FileProbeResult(true, 100L, false, "OK")
    }

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        context = app
        Shadows.shadowOf(app.packageManager).apply {
            installPackage(
                android.content.pm.PackageInfo().apply {
                    packageName = "com.foobnix.pdf.reader"
                }
            )
        }
    }

    private fun readFixture(name: String): String =
        javaClass.classLoader!!.getResourceAsStream("fixtures/$name")!!.bufferedReader().use { it.readText() }

    @Test
    fun queryCurrentBook_selectsNewestDeviceFolderNormalizesPathAndCorrelatesProgress() = runTest {
        val recentJson = readFixture("librera_recent.json")
        val progressJson = readFixture("librera_progress.json")
        val oldRecent = """[{"path":"internal-storage:/Books/OldBook.epub","time":1000}]"""

        val oldDeviceDir = "/storage/emulated/0/Librera/profile.Librera/device.OldTablet"
        val newDeviceDir = "/storage/emulated/0/Librera/profile.Librera/device.GoColor7_2"

        val storage = TreeMemoryStorageAccessor(
            filesByPath = mapOf(
                "$oldDeviceDir/app-Recent.json" to oldRecent,
                "$newDeviceDir/app-Recent.json" to recentJson,
                "$newDeviceDir/app-Progress.json" to progressJson
            ),
            dirsByPath = mapOf(
                "/storage/emulated/0/Librera/profile.Librera" to listOf(
                    StorageEntry("device.OldTablet", oldDeviceDir, true, 0L, 1_000L),
                    StorageEntry("device.GoColor7_2", newDeviceDir, true, 0L, 2_000L)
                ),
                oldDeviceDir to listOf(
                    StorageEntry("app-Recent.json", "$oldDeviceDir/app-Recent.json", false, 50L, 1_000L)
                ),
                newDeviceDir to listOf(
                    StorageEntry("app-Recent.json", "$newDeviceDir/app-Recent.json", false, 80L, 5_000L),
                    StorageEntry("app-Progress.json", "$newDeviceDir/app-Progress.json", false, 150L, 6_000L)
                )
            )
        )

        val source = LibreraSource(context)
        assertEquals(ReaderSourceAvailability.READY, source.inspectAvailability(storage))

        val res = source.queryCurrentBook(storage)
        assertTrue(res is BookQueryResult.Success)
        val book = (res as BookQueryResult.Success).book
        assertEquals(ReaderSourceIds.LIBRERA, book.sourceId)
        assertTrue(book.uuid.startsWith("librera:"))
        assertEquals("/storage/emulated/0/Download/test/Heart of Darkness.epub", book.nativeAbsolutePath)
        assertEquals("Heart of Darkness", book.title)
        assertEquals("epub", book.extension)
        assertEquals(1796527099226L, book.lastAccessMillis)
        assertNotNull(book.readingProgress)
        assertEquals(ReadingProgress(37, 74, 50), book.readingProgress)
    }

    @Test
    fun malformedJsonAndPlayAndroidDataGuard_behaveSafely() = runTest {
        val deviceDir = "/storage/emulated/0/Librera/profile.Librera/device.GoColor7_2"
        val badStorage = TreeMemoryStorageAccessor(
            flavorName = "play",
            filesByPath = mapOf("$deviceDir/app-Recent.json" to "{not-valid-json"),
            dirsByPath = mapOf(
                "/storage/emulated/0/Librera/profile.Librera" to listOf(
                    StorageEntry("device.GoColor7_2", deviceDir, true, 0L, 1_000L)
                ),
                deviceDir to listOf(
                    StorageEntry("app-Recent.json", "$deviceDir/app-Recent.json", false, 20L, 1_000L)
                )
            )
        )

        val source = LibreraSource(context)
        assertEquals(
            ReaderSourceAvailability.UNSUPPORTED_ON_FLAVOR,
            source.inspectAvailability(
                badStorage,
                customFolderPath = "/storage/emulated/0/Android/data/com.foobnix.pdf.reader/files"
            )
        )

        val emptyRes = source.queryCurrentBook(badStorage)
        assertTrue(emptyRes is BookQueryResult.EmptyLibrary)
        assertNull(LibreraSource.parseLatestRecentEntry("{not-valid"))
    }
}
