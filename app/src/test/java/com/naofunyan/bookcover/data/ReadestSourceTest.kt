package com.naofunyan.bookcover.data

import android.Manifest
import android.app.Application
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.ProviderInfo
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import androidx.core.content.edit
import androidx.test.core.app.ApplicationProvider
import com.naofunyan.bookcover.storage.DirectFileStorageAccessor
import com.naofunyan.bookcover.storage.FileProbeResult
import com.naofunyan.bookcover.storage.FileStamp
import com.naofunyan.bookcover.storage.SafStorageAccessor
import com.naofunyan.bookcover.storage.SafStorageAccessorIntegrationTest
import com.naofunyan.bookcover.storage.StorageAccessor
import com.naofunyan.bookcover.storage.StorageEntry
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.File
import java.io.InputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class ReadestSourceTest {

    private lateinit var app: Application
    private lateinit var context: Context

    private class FakeStorageAccessor(
        override val flavorName: String = "play",
        private val coveredPaths: Set<String> = setOf("/storage/emulated/0/Pictures"),
        private val grantedRootPaths: List<String> = emptyList(),
        private val discoveredEntries: List<StorageEntry> = emptyList(),
        private val bytesProvider: (String) -> ByteArray? = { null },
        private val stampProvider: (String) -> FileStamp = { FileStamp() },
        private val directStampProvider: (String) -> FileStamp? = { null }
    ) : StorageAccessor {
        override fun hasStoragePermission(): Boolean = coveredPaths.isNotEmpty() || grantedRootPaths.isNotEmpty()
        override fun isPathCoveredByGrant(path: String): Boolean =
            path in coveredPaths || coveredPaths.any { path.startsWith("$it/") }
        override fun getGrantedRootPaths(): List<String> = grantedRootPaths
        override fun findFilesByName(fileName: String, maxDepth: Int): List<StorageEntry> =
            discoveredEntries.filter { it.name.equals(fileName, ignoreCase = true) }
        override fun getPermissionSummary(): String = "Test"
        override fun openParcelFileDescriptor(path: String): ParcelFileDescriptor? = null
        override fun openInputStream(path: String): InputStream? =
            bytesProvider(path)?.let(::ByteArrayInputStream)
        override fun resolveDirectFile(path: String): File? = null
        override fun getLastModifiedMillis(path: String): Long = stampProvider(path).lastModifiedMillis
        override fun getFileStamp(path: String): FileStamp = stampProvider(path)
        override fun getDirectFileStamp(path: String): FileStamp? = directStampProvider(path)
        override fun probeFileAccess(path: String) = FileProbeResult(true, 100L, false, "OK")
    }

    @Before
    fun setUp() {
        ReadestSource.clearDiscoveryCache()
        app = ApplicationProvider.getApplicationContext()
        context = app
        Shadows.shadowOf(app.packageManager).installPackage(
            PackageInfo().apply { packageName = "com.bilingify.readest" }
        )
    }

    @Test
    fun inspectAvailability_returnsSetupRequiredWhenFolderGrantedButFileMissing_andReadyWhenPresent() = runTest {
        val coverPath = "/storage/emulated/0/Pictures/last-book-cover.png"
        val source = ReadestSource(context, retryDelayMs = 0L)

        // Not granted
        val noGrant = FakeStorageAccessor(coveredPaths = emptySet())
        assertEquals(ReaderSourceAvailability.FOLDER_ACCESS_MISSING, source.inspectAvailability(noGrant))

        // Granted, file missing
        val missingFile = FakeStorageAccessor()
        assertEquals(ReaderSourceAvailability.SETUP_REQUIRED, source.inspectAvailability(missingFile))

        // Granted, file present via direct stamp
        val present = FakeStorageAccessor(
            directStampProvider = { path ->
                if (path == coverPath) FileStamp(lastModifiedMillis = 1_700_000_000_000L, sizeBytes = 4096L) else null
            }
        )
        assertEquals(ReaderSourceAvailability.READY, source.inspectAvailability(present))
    }

    @Test
    fun inspectAvailability_returnsNotInstalledWhenPackageAbsent() = runTest {
        val otherApp = ApplicationProvider.getApplicationContext<Application>()
        Shadows.shadowOf(otherApp.packageManager).removePackage("com.bilingify.readest")
        val source = ReadestSource(otherApp, retryDelayMs = 0L)
        assertEquals(
            ReaderSourceAvailability.NOT_INSTALLED,
            source.inspectAvailability(FakeStorageAccessor())
        )
    }

    @Test
    fun queryCurrentBook_returnsSuccessWithContentHashedUuidAndNoFormatBadge() = runTest {
        val coverPath = "/storage/emulated/0/Pictures/last-book-cover.png"
        // JPEG magic bytes inside .png filename matching real Readest behavior
        val jpegBookA = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 1, 2, 3)
        val jpegBookB = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 4, 5, 6)
        var currentBytes = jpegBookA
        var currentStamp = FileStamp(lastModifiedMillis = 1_700_000_100_000L, sizeBytes = currentBytes.size.toLong())

        val source = ReadestSource(
            context = context,
            retryDelayMs = 0L,
            imageBoundsValidator = { true }
        )
        val storage = FakeStorageAccessor(
            bytesProvider = { if (it == coverPath) currentBytes else null },
            stampProvider = { if (it == coverPath) currentStamp else FileStamp() }
        )

        val resA1 = source.queryCurrentBook(storage) as BookQueryResult.Success
        assertEquals(ReaderSourceIds.READEST, resA1.book.sourceId)
        assertTrue(resA1.book.uuid.startsWith("readest:"))
        assertEquals("Readest", resA1.book.title)
        assertEquals("", resA1.book.authors)
        assertEquals("", resA1.book.extension)
        assertNull(resA1.book.readingProgress)
        assertEquals(coverPath, resA1.book.coverImagePath)
        assertEquals(coverPath, resA1.book.nativeAbsolutePath)
        assertEquals(1_700_000_100_000L, resA1.book.lastAccessMillis)
        assertFalse(resA1.book.isHeuristic)

        // Identical bytes yield identical UUID even if timestamp updates
        currentStamp = FileStamp(lastModifiedMillis = 1_700_000_200_000L, sizeBytes = currentBytes.size.toLong())
        val resA2 = source.queryCurrentBook(storage) as BookQueryResult.Success
        assertEquals(resA1.book.uuid, resA2.book.uuid)

        // Different bytes yield a new UUID
        currentBytes = jpegBookB
        currentStamp = FileStamp(lastModifiedMillis = 1_700_000_300_000L, sizeBytes = currentBytes.size.toLong())
        val resB = source.queryCurrentBook(storage) as BookQueryResult.Success
        assertNotEquals(resA1.book.uuid, resB.book.uuid)
    }

    @Test
    fun queryCurrentBook_reusesVerifiedHashWithoutReopeningStreamWhenStampUnchanged() = runTest {
        val coverPath = "/storage/emulated/0/Pictures/last-book-cover.png"
        val bytesA = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 1, 2, 3)
        val bytesB = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 7, 8, 9, 10)
        var currentBytes = bytesA
        var currentStamp = FileStamp(lastModifiedMillis = 1_700_000_500_000L, sizeBytes = bytesA.size.toLong())
        var streamOpenCount = 0

        val storage = object : StorageAccessor {
            override val flavorName: String = "play"
            override fun hasStoragePermission(): Boolean = true
            override fun isPathCoveredByGrant(path: String): Boolean =
                path == "/storage/emulated/0/Pictures" || path.startsWith("/storage/emulated/0/Pictures/")
            override fun getPermissionSummary(): String = "Test"
            override fun openParcelFileDescriptor(path: String): ParcelFileDescriptor? = null
            override fun openInputStream(path: String): InputStream? {
                if (path != coverPath) return null
                streamOpenCount++
                return ByteArrayInputStream(currentBytes)
            }
            override fun resolveDirectFile(path: String): File? = null
            override fun getLastModifiedMillis(path: String): Long = getFileStamp(path).lastModifiedMillis
            override fun getFileStamp(path: String): FileStamp =
                if (path == coverPath) currentStamp else FileStamp()
            override fun getDirectFileStamp(path: String): FileStamp? =
                if (path == coverPath) currentStamp else null
            override fun probeFileAccess(path: String) = FileProbeResult(true, 100L, false, "OK")
        }

        val source = ReadestSource(context, retryDelayMs = 0L, imageBoundsValidator = { true })

        val first = source.queryCurrentBook(storage) as BookQueryResult.Success
        assertEquals(2, streamOpenCount)

        // Second call with identical FileStamp must hit cache with 0 openInputStream reads
        streamOpenCount = 0
        val second = source.queryCurrentBook(storage) as BookQueryResult.Success
        assertEquals(0, streamOpenCount)
        assertEquals(first.book.uuid, second.book.uuid)

        // Updating stamp and bytes invalidates cache and re-hashes
        currentBytes = bytesB
        currentStamp = FileStamp(lastModifiedMillis = 1_700_000_600_000L, sizeBytes = bytesB.size.toLong())
        streamOpenCount = 0
        val third = source.queryCurrentBook(storage) as BookQueryResult.Success
        assertEquals(2, streamOpenCount)
        assertNotEquals(first.book.uuid, third.book.uuid)
    }

    @Test
    fun queryCurrentBook_handlesMissingTruncatedOversizedAndCorruptFilesAsEmptyLibrary() = runTest {
        val coverPath = "/storage/emulated/0/Pictures/last-book-cover.png"
        val validSource = ReadestSource(context, retryDelayMs = 0L, imageBoundsValidator = { true })

        // Missing file
        val missing = validSource.queryCurrentBook(FakeStorageAccessor())
        assertTrue(missing is BookQueryResult.EmptyLibrary)

        // 0-byte truncated file
        val truncated = validSource.queryCurrentBook(
            FakeStorageAccessor(
                bytesProvider = { ByteArray(0) },
                stampProvider = { FileStamp(lastModifiedMillis = 1_700_000_000_000L, sizeBytes = 0L) }
            )
        )
        assertTrue(truncated is BookQueryResult.EmptyLibrary)

        // Oversized (>25 MB)
        val oversized = validSource.queryCurrentBook(
            FakeStorageAccessor(
                bytesProvider = { byteArrayOf(1, 2, 3) },
                stampProvider = {
                    FileStamp(
                        lastModifiedMillis = 1_700_000_000_000L,
                        sizeBytes = ReadestSource.MAX_COVER_BYTES + 1L
                    )
                }
            )
        )
        assertTrue(oversized is BookQueryResult.EmptyLibrary)

        // Corrupt image bytes fail bounds validator after 1 retry
        var validatorCalls = 0
        val corruptSource = ReadestSource(
            context = context,
            retryDelayMs = 0L,
            imageBoundsValidator = {
                validatorCalls++
                false
            }
        )
        val corrupt = corruptSource.queryCurrentBook(
            FakeStorageAccessor(
                bytesProvider = { if (it == coverPath) byteArrayOf(9, 9, 9) else null },
                stampProvider = {
                    if (it == coverPath) FileStamp(1_700_000_000_000L, 3L) else FileStamp()
                }
            )
        )
        assertTrue(corrupt is BookQueryResult.EmptyLibrary)
        assertEquals(2, validatorCalls)
    }

    @Test
    fun queryCurrentBook_retriesOnceWhenStampChangesMidWrite() = runTest {
        val coverPath = "/storage/emulated/0/Pictures/last-book-cover.png"
        val stamps = ArrayDeque(
            listOf(
                FileStamp(100L, 10L), // attempt 0 before
                FileStamp(150L, 20L), // attempt 0 after -> mismatch, retry
                FileStamp(200L, 20L), // attempt 1 before
                FileStamp(200L, 20L)  // attempt 1 after -> stable!
            )
        )
        val source = ReadestSource(context, retryDelayMs = 0L, imageBoundsValidator = { true })
        val storage = FakeStorageAccessor(
            bytesProvider = { if (it == coverPath) byteArrayOf(1, 2, 3, 4) else null },
            stampProvider = {
                if (it == coverPath && stamps.isNotEmpty()) stamps.removeFirst() else FileStamp(200L, 20L)
            }
        )
        val result = source.queryCurrentBook(storage)
        assertTrue(result is BookQueryResult.Success)
        assertEquals(200L, (result as BookQueryResult.Success).book.lastAccessMillis)

        // If still changing on attempt 1, returns EmptyLibrary cleanly
        val unstableStamps = ArrayDeque(
            listOf(
                FileStamp(100L, 10L),
                FileStamp(150L, 20L),
                FileStamp(200L, 20L),
                FileStamp(250L, 30L)
            )
        )
        val unstableStorage = FakeStorageAccessor(
            bytesProvider = { if (it == coverPath) byteArrayOf(1, 2, 3, 4) else null },
            stampProvider = {
                if (it == coverPath && unstableStamps.isNotEmpty()) unstableStamps.removeFirst() else FileStamp()
            }
        )
        assertTrue(source.queryCurrentBook(unstableStorage) is BookQueryResult.EmptyLibrary)
    }

    @Test
    fun watchedDirectories_filtersStrictlyToLastBookCoverAndNormalizesCustomPaths() {
        val source = ReadestSource(context, retryDelayMs = 0L)
        val specs = source.watchedDirectories("/sdcard/Pictures/Readest/")
        assertEquals(1, specs.size)
        val spec = specs.first()
        assertEquals("/storage/emulated/0/Pictures/Readest", spec.directoryPath)
        assertTrue(spec.fileNameFilter("last-book-cover.png"))
        assertTrue(spec.fileNameFilter("LAST-BOOK-COVER.PNG"))
        assertFalse("Must ignore BookCover's own cover.png output to prevent loop", spec.fileNameFilter("cover.png"))
        assertFalse(spec.fileNameFilter("other.jpg"))

        assertEquals(
            "/storage/emulated/0/Pictures/Custom",
            ReadestSource.resolveRootDir("/storage/self/primary/Pictures/Custom/")
        )

        val autoSpecs = source.watchedDirectories(null)
        assertEquals(
            listOf("/storage/emulated/0/Pictures", "/storage/emulated/0/Pictures/Readest"),
            autoSpecs.map { it.directoryPath }
        )
        for (autoSpec in autoSpecs) {
            assertTrue(autoSpec.fileNameFilter("last-book-cover.png"))
            assertTrue(autoSpec.fileNameFilter("LAST-BOOK-COVER.PNG"))
            assertFalse(autoSpec.fileNameFilter("cover.png"))
            assertFalse(autoSpec.fileNameFilter("other.jpg"))
        }
    }

    @Test
    fun autoDetect_findsCoverInGrantedBookFolderAndWatchesDetectedDirectory() = runTest {
        val booksRoot = "/storage/4A21-0000/Books"
        val coverPath = "$booksRoot/Manga/last-book-cover.png"
        val payload = byteArrayOf(1, 2, 3, 4)
        val stamp = FileStamp(lastModifiedMillis = 1_700_000_500_000L, sizeBytes = payload.size.toLong())
        val storage = FakeStorageAccessor(
            coveredPaths = setOf(booksRoot),
            grantedRootPaths = listOf(booksRoot),
            discoveredEntries = listOf(
                StorageEntry(
                    name = ReadestSource.COVER_FILE_NAME,
                    absolutePath = coverPath,
                    isDirectory = false,
                    sizeBytes = payload.size.toLong(),
                    lastModifiedMillis = stamp.lastModifiedMillis
                )
            ),
            bytesProvider = { if (it == coverPath) payload else null },
            stampProvider = { if (it == coverPath) stamp else FileStamp() }
        )
        val source = ReadestSource(context, retryDelayMs = 0L, imageBoundsValidator = { true })

        assertEquals(ReaderSourceAvailability.READY, source.inspectAvailability(storage))
        val success = source.queryCurrentBook(storage) as BookQueryResult.Success
        assertEquals(coverPath, success.book.coverImagePath)
        assertEquals(
            "$booksRoot/Manga",
            source.resolveDetectedFolderPath(storage, customFolderPath = null, lastDetectedBook = success.book)
        )

        val dynamicSpecs = source.activeBookWatchedDirectories(success.book, customFolderPath = null)
        assertEquals(1, dynamicSpecs.size)
        assertEquals("$booksRoot/Manga", dynamicSpecs.first().directoryPath)
        assertTrue(dynamicSpecs.first().fileNameFilter("last-book-cover.png"))
        assertFalse(dynamicSpecs.first().fileNameFilter("cover.png"))

        val defaultBook = success.book.copy(
            coverImagePath = "${ReadestSource.DEFAULT_DATA_FOLDER}/${ReadestSource.COVER_FILE_NAME}",
            nativeAbsolutePath = "${ReadestSource.DEFAULT_DATA_FOLDER}/${ReadestSource.COVER_FILE_NAME}"
        )
        assertTrue(source.activeBookWatchedDirectories(defaultBook, customFolderPath = null).isEmpty())

        val readestSubfolderBook = success.book.copy(
            coverImagePath = "${ReadestSource.DEFAULT_DATA_FOLDER}/Readest/${ReadestSource.COVER_FILE_NAME}",
            nativeAbsolutePath = "${ReadestSource.DEFAULT_DATA_FOLDER}/Readest/${ReadestSource.COVER_FILE_NAME}"
        )
        assertTrue(source.activeBookWatchedDirectories(readestSubfolderBook, customFolderPath = null).isEmpty())
    }

    @Test
    fun autoDetect_picksNewestCoverAndRespectsExplicitCustomFolderOverride() = runTest {
        val olderCover = "/storage/emulated/0/Pictures/last-book-cover.png"
        val newerCover = "/storage/emulated/0/Books/last-book-cover.png"
        val olderStamp = FileStamp(lastModifiedMillis = 1_700_000_100_000L, sizeBytes = 4L)
        val newerStamp = FileStamp(lastModifiedMillis = 1_700_000_900_000L, sizeBytes = 6L)

        val storage = FakeStorageAccessor(
            coveredPaths = setOf("/storage/emulated/0/Pictures", "/storage/emulated/0/Books"),
            grantedRootPaths = listOf("/storage/emulated/0/Pictures", "/storage/emulated/0/Books"),
            discoveredEntries = listOf(
                StorageEntry(ReadestSource.COVER_FILE_NAME, olderCover, false, 4L, olderStamp.lastModifiedMillis),
                StorageEntry(ReadestSource.COVER_FILE_NAME, newerCover, false, 6L, newerStamp.lastModifiedMillis)
            ),
            bytesProvider = {
                when (it) {
                    olderCover -> byteArrayOf(1, 2, 3, 4)
                    newerCover -> byteArrayOf(5, 6, 7, 8, 9, 10)
                    else -> null
                }
            },
            stampProvider = {
                when (it) {
                    olderCover -> olderStamp
                    newerCover -> newerStamp
                    else -> FileStamp()
                }
            },
            directStampProvider = {
                when (it) {
                    olderCover -> olderStamp
                    newerCover -> newerStamp
                    else -> null
                }
            }
        )
        val source = ReadestSource(context, retryDelayMs = 0L, imageBoundsValidator = { true })

        val autoResult = source.queryCurrentBook(storage, customFolderPath = null) as BookQueryResult.Success
        assertEquals(newerCover, autoResult.book.coverImagePath)
        assertEquals("/storage/emulated/0/Books", source.resolveDetectedFolderPath(storage, null, autoResult.book))

        val explicitResult = source.queryCurrentBook(
            storage,
            customFolderPath = ReadestSource.DEFAULT_DATA_FOLDER
        ) as BookQueryResult.Success
        assertEquals(olderCover, explicitResult.book.coverImagePath)
        assertEquals(
            ReadestSource.DEFAULT_DATA_FOLDER,
            source.resolveDetectedFolderPath(storage, ReadestSource.DEFAULT_DATA_FOLDER, explicitResult.book)
        )
    }

    @Test
    fun autoDetect_availabilityDistinguishesNoGrantsFromGrantedWithoutCover() = runTest {
        val source = ReadestSource(context, retryDelayMs = 0L)
        assertEquals(
            ReaderSourceAvailability.FOLDER_ACCESS_MISSING,
            source.inspectAvailability(FakeStorageAccessor(coveredPaths = emptySet()))
        )

        val booksOnlyStorage = FakeStorageAccessor(
            coveredPaths = setOf("/storage/emulated/0/Books"),
            grantedRootPaths = listOf("/storage/emulated/0/Books")
        )
        assertEquals(
            ReaderSourceAvailability.FOLDER_ACCESS_MISSING,
            source.inspectAvailability(booksOnlyStorage)
        )
        val missingQuery = source.queryCurrentBook(booksOnlyStorage) as BookQueryResult.EmptyLibrary
        assertFalse(missingQuery.providerResolved)
        assertEquals(
            "Missing access to the Readest folder (/storage/emulated/0/Pictures).",
            missingQuery.diagnosticNote
        )

        val booksCoverPath = "/storage/emulated/0/Books/last-book-cover.png"
        val booksWithCoverStorage = FakeStorageAccessor(
            coveredPaths = setOf("/storage/emulated/0/Books"),
            grantedRootPaths = listOf("/storage/emulated/0/Books"),
            directStampProvider = { path ->
                if (path == booksCoverPath) {
                    FileStamp(lastModifiedMillis = 1_700_000_000_000L, sizeBytes = 4096L)
                } else {
                    null
                }
            }
        )
        assertEquals(
            ReaderSourceAvailability.READY,
            source.inspectAvailability(booksWithCoverStorage)
        )

        assertEquals(
            ReaderSourceAvailability.SETUP_REQUIRED,
            source.inspectAvailability(
                FakeStorageAccessor(
                    coveredPaths = setOf("/storage/emulated/0/Pictures"),
                    grantedRootPaths = listOf("/storage/emulated/0/Pictures")
                )
            )
        )
    }

    @Test
    fun shouldPersistCustomFolderSelection_keepsAutoDetectOnInitialPlayDefaultGrantOnly() {
        assertFalse(
            ReadestSource.shouldPersistCustomFolderSelection(
                flavorName = "play",
                selectedFolderPath = "/storage/emulated/0/Pictures",
                existingCustomFolderPath = null,
                isDefaultFolderAlreadyGranted = false
            )
        )
        assertTrue(
            ReadestSource.shouldPersistCustomFolderSelection(
                flavorName = "play",
                selectedFolderPath = "/storage/emulated/0/Documents/Readest",
                existingCustomFolderPath = null,
                isDefaultFolderAlreadyGranted = false
            )
        )
        assertTrue(
            ReadestSource.shouldPersistCustomFolderSelection(
                flavorName = "play",
                selectedFolderPath = "/storage/emulated/0/Pictures",
                existingCustomFolderPath = null,
                isDefaultFolderAlreadyGranted = true
            )
        )
        assertTrue(
            ReadestSource.shouldPersistCustomFolderSelection(
                flavorName = "play",
                selectedFolderPath = "/storage/emulated/0/Pictures",
                existingCustomFolderPath = "/storage/emulated/0/Documents/Readest",
                isDefaultFolderAlreadyGranted = false
            )
        )
        assertTrue(
            ReadestSource.shouldPersistCustomFolderSelection(
                flavorName = "github",
                selectedFolderPath = "/storage/emulated/0/Pictures",
                existingCustomFolderPath = null,
                isDefaultFolderAlreadyGranted = false
            )
        )
    }

    @Test
    @Config(sdk = [29])
    fun directFileStorageAccessor_findFilesByNameFindsNestedCoversAndSkipsHiddenAndAndroidDirs() {
        val tempRoot = File(context.cacheDir, "readest_direct_scan_${System.nanoTime()}").apply { mkdirs() }
        try {
            Shadows.shadowOf(app).grantPermissions(
                Manifest.permission.READ_EXTERNAL_STORAGE,
                Manifest.permission.WRITE_EXTERNAL_STORAGE
            )
            val depth0 = File(tempRoot, ReadestSource.COVER_FILE_NAME).apply { writeBytes(byteArrayOf(1, 2)) }
            val depth1Dir = File(tempRoot, "Books").apply { mkdirs() }
            val depth1 = File(depth1Dir, ReadestSource.COVER_FILE_NAME).apply { writeBytes(byteArrayOf(1, 2, 3)) }
            val depth2Dir = File(depth1Dir, "SciFi").apply { mkdirs() }
            val depth2 = File(depth2Dir, ReadestSource.COVER_FILE_NAME).apply { writeBytes(byteArrayOf(1, 2, 3, 4)) }
            val hiddenDir = File(tempRoot, ".hidden").apply { mkdirs() }
            File(hiddenDir, ReadestSource.COVER_FILE_NAME).apply { writeBytes(byteArrayOf(9)) }
            val androidDir = File(tempRoot, "Android").apply { mkdirs() }
            File(androidDir, ReadestSource.COVER_FILE_NAME).apply { writeBytes(byteArrayOf(9)) }

            val accessor = DirectFileStorageAccessor(context, allowedReadRoots = listOf(tempRoot))
            val foundPaths = accessor.findFilesByName(ReadestSource.COVER_FILE_NAME, maxDepth = 2)
                .map { File(it.absolutePath).canonicalPath }
                .toSet()

            assertEquals(
                setOf(depth0.canonicalPath, depth1.canonicalPath, depth2.canonicalPath),
                foundPaths
            )
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun resolveCoverCandidate_onSaf_skipsExcludedRootsDuplicatePicturesAndDeepScanWhenFound() {
        context.getSharedPreferences(SafStorageAccessor.PREFS_NAME, Context.MODE_PRIVATE)
            .edit(commit = true) { clear() }
        val accessor = SafStorageAccessor(context)

        val provider = Robolectric.buildContentProvider(SafStorageAccessorIntegrationTest.FakeDocumentsProvider::class.java)
            .create(ProviderInfo().apply { authority = SafStorageAccessor.EXTERNAL_STORAGE_AUTHORITY })
            .get()

        val picturesUri = DocumentsContract.buildTreeDocumentUri(
            SafStorageAccessor.EXTERNAL_STORAGE_AUTHORITY,
            "primary:Pictures"
        )
        val booksUri = DocumentsContract.buildTreeDocumentUri(
            SafStorageAccessor.EXTERNAL_STORAGE_AUTHORITY,
            "primary:Books"
        )
        val koreaderUri = DocumentsContract.buildTreeDocumentUri(
            SafStorageAccessor.EXTERNAL_STORAGE_AUTHORITY,
            "primary:koreader"
        )
        val libreraUri = DocumentsContract.buildTreeDocumentUri(
            SafStorageAccessor.EXTERNAL_STORAGE_AUTHORITY,
            "primary:Librera"
        )

        val defaultCoverDoc = DocumentsContract.buildDocumentUriUsingTree(
            picturesUri,
            "primary:Pictures/last-book-cover.png"
        )
        provider.cursorsByUri[defaultCoverDoc] = MatrixCursor(
            arrayOf(
                DocumentsContract.Document.COLUMN_LAST_MODIFIED,
                DocumentsContract.Document.COLUMN_SIZE
            )
        ).apply { addRow(arrayOf<Any>(1_700_000_500_000L, 4_096L)) }

        listOf(picturesUri, booksUri, koreaderUri, libreraUri).forEach { uri ->
            context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            accessor.addTreeUri(uri)
        }

        val candidate = ReadestSource.resolveCoverCandidate(
            storageAccessor = accessor,
            customFolderPath = null,
            forceDeepScan = false
        )
        assertNotNull(candidate)
        assertEquals("/storage/emulated/0/Pictures/last-book-cover.png", candidate?.coverPath)

        val decodedQueries = provider.queriedUris.map { Uri.decode(it.toString()) }
        assertTrue(
            "Must NOT probe koreader root for Readest: $decodedQueries",
            decodedQueries.none { it.contains("primary:koreader") }
        )
        assertTrue(
            "Must NOT probe Librera root for Readest: $decodedQueries",
            decodedQueries.none { it.contains("primary:Librera") }
        )
        assertTrue(
            "Must NOT probe Pictures/Pictures*: $decodedQueries",
            decodedQueries.none { it.contains("Pictures/Pictures") }
        )
        assertTrue(
            "Must NOT trigger SAF deep BFS (/children) when Tier 1 found a cover and forceDeepScan=false: $decodedQueries",
            decodedQueries.none { it.contains("/children") }
        )
    }

    @Test
    fun inspectAvailability_skipsDeepScanWhenTier1FindsCover_andRunsOnceWhenMissing() = runTest {
        val coverPath = "/storage/emulated/0/Pictures/last-book-cover.png"
        val source = ReadestSource(context, retryDelayMs = 0L)

        var findCallsWhenFound = 0
        val foundStorage = object : StorageAccessor {
            override val flavorName: String = "play"
            override fun hasStoragePermission(): Boolean = true
            override fun isPathCoveredByGrant(path: String): Boolean =
                path == "/storage/emulated/0/Pictures" || path.startsWith("/storage/emulated/0/Pictures/")
            override fun getPermissionSummary(): String = "Test"
            override fun openParcelFileDescriptor(path: String): ParcelFileDescriptor? = null
            override fun openInputStream(path: String): InputStream? = null
            override fun resolveDirectFile(path: String): File? = null
            override fun getFileStamp(path: String): FileStamp =
                if (path == coverPath) FileStamp(1_700_000_000_000L, 4096L) else FileStamp()
            override fun getDirectFileStamp(path: String): FileStamp? =
                if (path == coverPath) FileStamp(1_700_000_000_000L, 4096L) else null
            override fun findFilesByName(fileName: String, maxDepth: Int): List<StorageEntry> {
                findCallsWhenFound++
                return emptyList()
            }
            override fun probeFileAccess(path: String) = FileProbeResult(true, 100L, false, "OK")
        }
        assertEquals(ReaderSourceAvailability.READY, source.inspectAvailability(foundStorage))
        assertEquals(0, findCallsWhenFound)

        var findCallsWhenMissing = 0
        val missingStorage = object : StorageAccessor {
            override val flavorName: String = "play"
            override fun hasStoragePermission(): Boolean = true
            override fun isPathCoveredByGrant(path: String): Boolean =
                path == "/storage/emulated/0/Pictures" || path.startsWith("/storage/emulated/0/Pictures/")
            override fun getPermissionSummary(): String = "Test"
            override fun openParcelFileDescriptor(path: String): ParcelFileDescriptor? = null
            override fun openInputStream(path: String): InputStream? = null
            override fun resolveDirectFile(path: String): File? = null
            override fun findFilesByName(fileName: String, maxDepth: Int): List<StorageEntry> {
                findCallsWhenMissing++
                return emptyList()
            }
            override fun probeFileAccess(path: String) = FileProbeResult(true, 100L, false, "OK")
        }
        assertEquals(ReaderSourceAvailability.SETUP_REQUIRED, source.inspectAvailability(missingStorage))
        assertEquals(1, findCallsWhenMissing)
    }
}
