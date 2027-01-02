package com.naofunyan.bookcover.pipeline

import android.app.Application
import android.content.Context
import android.graphics.Color
import android.os.ParcelFileDescriptor
import androidx.core.content.edit
import androidx.test.core.app.ApplicationProvider
import com.naofunyan.bookcover.data.ActiveBook
import com.naofunyan.bookcover.data.NeoReaderRepository
import com.naofunyan.bookcover.data.ReaderSourceIds
import com.naofunyan.bookcover.data.ReadingProgress
import com.naofunyan.bookcover.hardware.DeviceProfile
import com.naofunyan.bookcover.preferences.CanvasOrientation
import com.naofunyan.bookcover.preferences.FallbackMode
import com.naofunyan.bookcover.preferences.MarginColor
import com.naofunyan.bookcover.preferences.ProgressFormat
import com.naofunyan.bookcover.preferences.ProgressOverlayPosition
import com.naofunyan.bookcover.preferences.ProgressOverlayStyle
import com.naofunyan.bookcover.preferences.RenderConfig
import com.naofunyan.bookcover.preferences.ScaleMode
import com.naofunyan.bookcover.preferences.SyncPreferences
import com.naofunyan.bookcover.storage.FileProbeResult
import com.naofunyan.bookcover.storage.StorageAccessor
import com.naofunyan.bookcover.storage.StorageEntry
import com.naofunyan.bookcover.writer.ScreensaverWriter
import com.naofunyan.bookcover.writer.ScreensaverWriterMediaStoreTest
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class ScreensaverPipelineTest {

    private lateinit var app: Application
    private lateinit var context: Context
    private lateinit var prefs: SyncPreferences
    private lateinit var writer: ScreensaverWriter
    private lateinit var pipeline: ScreensaverPipeline
    private lateinit var tempDir: File

    private val testProfile = DeviceProfile(
        manufacturer = "ONYX",
        model = "GoColor7",
        device = "GoColor7",
        sdkInt = 34,
        androidRelease = "14",
        panelWidth = 300,
        panelHeight = 400,
        aspectRatio = "3:4",
        formFactorLabel = "7.0\" E-Ink",
        densityDpi = 300,
        isColorEink = true
    )

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        context = app
        context.getSharedPreferences(SyncPreferences.PREFS_NAME, Context.MODE_PRIVATE)
            .edit(commit = true) { clear() }

        prefs = SyncPreferences(context)
        prefs.getWallpaperFile().delete()
        prefs.getLastBookCoverSnapshotFile().delete()
        prefs.getPrevBookCoverSnapshotFile().delete()
        writer = ScreensaverWriter(context, isPlayFlavor = false)
        pipeline = ScreensaverPipeline(
            context = context,
            syncPreferences = prefs,
            screensaverWriter = writer
        )
        pipeline.clearPreviewCache()

        tempDir = File(context.cacheDir, "pipeline_test_books").apply {
            deleteRecursively()
            mkdirs()
        }
        cleanupOutputFiles()
        Shadows.shadowOf(app).broadcastIntents.clear()
    }

    @After
    fun tearDown() {
        cleanupOutputFiles()
        tempDir.deleteRecursively()
        prefs.getWallpaperFile().delete()
        prefs.getLastBookCoverSnapshotFile().delete()
        prefs.getPrevBookCoverSnapshotFile().delete()
        pipeline.clearPreviewCache()
    }

    private fun cleanupOutputFiles() {
        ScreensaverWriter.getPrimaryOnyxScreensaverFile().delete()
        ScreensaverWriter.getDefaultScreensaverFile().delete()
    }

    private fun createValidPngBytes(width: Int = 120, height: Int = 160, color: Int = Color.rgb(30, 80, 140)): ByteArray {
        val baos = ByteArrayOutputStream()
        val ok = ScreensaverWriter.encodeRgbStripsToPng(width, height, baos) { _, rows, dest ->
            dest.fill(color, 0, width * rows)
        }
        assertTrue(ok)
        return baos.toByteArray()
    }

    private fun createSyntheticEpub(
        fileName: String,
        includeCover: Boolean,
        coverWidth: Int = 120,
        coverHeight: Int = 160
    ): File {
        val epubFile = File(tempDir, fileName)
        val containerXml = """
            <?xml version="1.0"?>
            <container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
              <rootfiles>
                <rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/>
              </rootfiles>
            </container>
        """.trimIndent()
        val manifestItem = if (includeCover) {
            """<item id="cover-img" href="images/cover.png" media-type="image/png" properties="cover-image"/>"""
        } else {
            ""
        }
        val opfXml = """
            <?xml version="1.0" encoding="utf-8"?>
            <package xmlns="http://www.idpf.org/2007/opf" version="3.0">
              <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
                <dc:title>Synthetic Novel</dc:title>
                <dc:creator>Jane Author</dc:creator>
              </metadata>
              <manifest>
                $manifestItem
                <item id="ch1" href="text/ch1.xhtml" media-type="application/xhtml+xml"/>
              </manifest>
              <spine><itemref idref="ch1"/></spine>
            </package>
        """.trimIndent()

        ZipOutputStream(FileOutputStream(epubFile)).use { zos ->
            zos.putNextEntry(ZipEntry("META-INF/container.xml"))
            zos.write(containerXml.toByteArray())
            zos.closeEntry()

            zos.putNextEntry(ZipEntry("OEBPS/content.opf"))
            zos.write(opfXml.toByteArray())
            zos.closeEntry()

            zos.putNextEntry(ZipEntry("OEBPS/text/ch1.xhtml"))
            zos.write("<html><body><p>Hello E-Ink</p></body></html>".toByteArray())
            zos.closeEntry()

            if (includeCover) {
                zos.putNextEntry(ZipEntry("OEBPS/images/cover.png"))
                zos.write(createValidPngBytes(width = coverWidth, height = coverHeight))
                zos.closeEntry()
            }
        }
        return epubFile
    }

    private fun bookFor(file: File, uuid: String = "uuid-${file.name}", progress: ReadingProgress? = null): ActiveBook =
        ActiveBook(
            uuid = uuid,
            title = "Synthetic Novel",
            authors = "Jane Author",
            nativeAbsolutePath = file.absolutePath,
            lastAccessMillis = file.lastModified(),
            extension = file.extension,
            querySyntaxUsed = "Test",
            readingProgress = progress
        )

    private class FakeStorageAccessor(
        private val permitted: Boolean = true,
        private val filesByPath: Map<String, File> = emptyMap(),
        private val coveredPaths: Set<String>? = null
    ) : StorageAccessor {
        override val flavorName: String = "test"
        override fun hasStoragePermission(): Boolean = permitted
        override fun isPathCoveredByGrant(path: String): Boolean =
            permitted && (coveredPaths == null || path in coveredPaths)
        override fun getPermissionSummary(): String = if (permitted) "Granted" else "Missing"
        override fun openParcelFileDescriptor(path: String): ParcelFileDescriptor? =
            filesByPath[path]?.let { ParcelFileDescriptor.open(it, ParcelFileDescriptor.MODE_READ_ONLY) }
        override fun openInputStream(path: String): InputStream? =
            filesByPath[path]?.let { FileInputStream(it) }
        override fun resolveDirectFile(path: String): File? = filesByPath[path]
        override fun probeFileAccess(path: String): FileProbeResult =
            FileProbeResult(permitted, filesByPath[path]?.length() ?: -1L, permitted, "Test probe")
    }

    @Test
    fun fallbackCascade_extractedCover_thenCustomWallpaper_thenTypographicCover() = runTest {
        val coverEpub = createSyntheticEpub("with_cover.epub", includeCover = true)
        val textOnlyEpub = createSyntheticEpub("text_only.epub", includeCover = false)
        val storage = FakeStorageAccessor(
            filesByPath = mapOf(
                coverEpub.absolutePath to coverEpub,
                textOnlyEpub.absolutePath to textOnlyEpub
            )
        )

        // 1. Extracted artwork from EPUB
        val extracted = pipeline.render(
            storageAccessor = storage,
            book = bookFor(coverEpub),
            config = RenderConfig(),
            profile = testProfile
        )
        assertFalse(extracted.isFallback)
        assertEquals("EPUB", extracted.sourceFormat)
        assertEquals(testProfile.panelWidth, extracted.fullBitmap.width)
        assertEquals(testProfile.panelHeight, extracted.fullBitmap.height)
        extracted.fullBitmap.recycle()

        // 2. Custom Wallpaper fallback when book has no cover and wallpaper is configured
        assertTrue(prefs.saveCustomWallpaper(ByteArrayInputStream(createValidPngBytes(200, 200, Color.GRAY))))
        prefs.setFallbackMode(FallbackMode.CUSTOM_WALLPAPER)
        val wallpaperResult = pipeline.render(
            storageAccessor = storage,
            book = bookFor(textOnlyEpub),
            config = prefs.loadConfig(),
            profile = testProfile
        )
        assertTrue(wallpaperResult.isFallback)
        assertEquals("CUSTOM_WALLPAPER", wallpaperResult.sourceFormat)
        wallpaperResult.fullBitmap.recycle()

        // 3. Typographic fallback when wallpaper is removed (even if FallbackMode == CUSTOM_WALLPAPER)
        assertTrue(prefs.removeCustomWallpaper())
        val typoResult = pipeline.render(
            storageAccessor = storage,
            book = bookFor(textOnlyEpub),
            config = prefs.loadConfig(),
            profile = testProfile
        )
        assertTrue(typoResult.isFallback)
        assertEquals("TYPOGRAPHIC_COVER", typoResult.sourceFormat)
        typoResult.fullBitmap.recycle()
    }

    @Test
    fun syncActiveBook_skipsWhenCacheKeyMatchesAndRerendersWhenProgressOrFramingChanges() = runTest {
        val epub = createSyntheticEpub("sync_skip.epub", includeCover = true)
        val storage = FakeStorageAccessor(filesByPath = mapOf(epub.absolutePath to epub))
        val book = bookFor(epub, progress = ReadingProgress(20, 100, 20))
        val baseConfig = RenderConfig(
            scaleMode = ScaleMode.FIT_CENTER,
            marginColor = MarginColor.WHITE,
            showProgressOverlay = true,
            progressOverlayStyle = ProgressOverlayStyle.CORNER_PILL,
            progressFormat = ProgressFormat.PERCENT,
            progressPositions = mapOf(ProgressOverlayStyle.CORNER_PILL to ProgressOverlayPosition.BOTTOM_RIGHT)
        )

        // First sync writes cover.png
        val first = pipeline.syncActiveBook(
            storageAccessor = storage,
            book = book,
            config = baseConfig,
            profile = testProfile,
            skipIfAlreadyInSync = true,
            triggerSource = "Manual In-App"
        )
        assertTrue(first is ScreensaverSyncOutcome.Success)
        assertFalse((first as ScreensaverSyncOutcome.Success).isSkipped)
        assertTrue(ScreensaverWriter.getPrimaryOnyxScreensaverFile().exists())

        // Second sync with identical inputs takes the pre-extraction skip path
        val skipped = pipeline.syncActiveBook(
            storageAccessor = storage,
            book = book,
            config = baseConfig,
            profile = testProfile,
            skipIfAlreadyInSync = true,
            triggerSource = "Manual In-App"
        )
        assertTrue(skipped is ScreensaverSyncOutcome.Success)
        val skippedSuccess = skipped as ScreensaverSyncOutcome.Success
        assertTrue(skippedSuccess.isSkipped)
        assertEquals("CACHED", skippedSuccess.renderedMetadata.sourceFormat)

        // Changing reading progress invalidates cache key and re-renders
        val advancedBook = book.copy(readingProgress = ReadingProgress(55, 100, 55))
        val reRenderedProgress = pipeline.syncActiveBook(
            storageAccessor = storage,
            book = advancedBook,
            config = baseConfig,
            profile = testProfile,
            skipIfAlreadyInSync = true,
            triggerSource = "Manual In-App"
        )
        assertTrue(reRenderedProgress is ScreensaverSyncOutcome.Success)
        assertFalse((reRenderedProgress as ScreensaverSyncOutcome.Success).isSkipped)

        // Changing scaleMode invalidates cache key and re-renders
        val croppedConfig = baseConfig.copy(scaleMode = ScaleMode.CENTER_CROP)
        val reRenderedScale = pipeline.syncActiveBook(
            storageAccessor = storage,
            book = advancedBook,
            config = croppedConfig,
            profile = testProfile,
            skipIfAlreadyInSync = true,
            triggerSource = "Manual In-App"
        )
        assertTrue(reRenderedScale is ScreensaverSyncOutcome.Success)
        assertFalse((reRenderedScale as ScreensaverSyncOutcome.Success).isSkipped)
    }

    @Test
    fun renderForPreview_cachesExtractedCoverAndClearsCacheOnFallbackSwitch() = runTest {
        val coverEpub = createSyntheticEpub("preview_cover.epub", includeCover = true)
        val textEpub = createSyntheticEpub("preview_text.epub", includeCover = false)
        val storage = FakeStorageAccessor(
            filesByPath = mapOf(
                coverEpub.absolutePath to coverEpub,
                textEpub.absolutePath to textEpub
            )
        )
        val coverBook = bookFor(coverEpub)

        val largeProfile = testProfile.copy(panelWidth = 1860, panelHeight = 2480)
        val miss = pipeline.renderForPreview(storage, coverBook, RenderConfig(), largeProfile)
        assertFalse(miss.isFallback)
        assertFalse(miss.strategyDescription.contains("(Cached)"))
        assertTrue(
            "renderForPreview must not retain a full-panel fullBitmap on cover miss",
            miss.fullBitmap === miss.previewBitmap && maxOf(miss.fullBitmap.width, miss.fullBitmap.height) <= 700
        )

        val hit = pipeline.renderForPreview(storage, coverBook, RenderConfig(), largeProfile)
        assertFalse(hit.isFallback)
        assertTrue("Expected cached preview hit, got: ${hit.strategyDescription}", hit.strategyDescription.contains("(Cached)"))
        assertTrue(hit.fullBitmap === hit.previewBitmap && maxOf(hit.fullBitmap.width, hit.fullBitmap.height) <= 700)

        // Switching to a text-only book triggers fallback and clears the preview cache
        val fallback = pipeline.renderForPreview(storage, bookFor(textEpub), RenderConfig(), largeProfile)
        assertTrue(fallback.isFallback)
        assertTrue(
            "renderForPreview must not retain a full-panel fullBitmap on typographic fallback",
            fallback.fullBitmap === fallback.previewBitmap && maxOf(fallback.fullBitmap.width, fallback.fullBitmap.height) <= 700
        )

        // Returning to the original cover book should now be a cache miss (cache was cleared)
        val afterClear = pipeline.renderForPreview(storage, coverBook, RenderConfig(), largeProfile)
        assertFalse(afterClear.strategyDescription.contains("(Cached)"))
    }

    @Test
    fun ensureInitialScreensaverFile_handlesStarter_alreadyExists_andGeneratedFromBook() = runTest {
        val emptyStorage = FakeStorageAccessor(permitted = true, filesByPath = emptyMap())

        // 1. No file + no active book => GeneratedStarter
        val starter = pipeline.ensureInitialScreensaverFile(emptyStorage, null, RenderConfig(), testProfile)
        assertTrue("Expected GeneratedStarter, got $starter", starter is InitialCoverResult.GeneratedStarter)
        assertTrue(ScreensaverWriter.getPrimaryOnyxScreensaverFile().exists())

        // 2. File already exists => AlreadyExists
        val exists = pipeline.ensureInitialScreensaverFile(emptyStorage, null, RenderConfig(), testProfile)
        assertTrue("Expected AlreadyExists, got $exists", exists is InitialCoverResult.AlreadyExists)

        // 3. Delete file + active book present => GeneratedFromBook
        cleanupOutputFiles()
        val epub = createSyntheticEpub("onboarding_book.epub", includeCover = true)
        val storageWithBook = FakeStorageAccessor(permitted = true, filesByPath = mapOf(epub.absolutePath to epub))
        val fromBook = pipeline.ensureInitialScreensaverFile(
            storageWithBook,
            bookFor(epub),
            RenderConfig(),
            testProfile
        )
        assertTrue("Expected GeneratedFromBook, got $fromBook", fromBook is InitialCoverResult.GeneratedFromBook)
        assertEquals("Synthetic Novel", (fromBook as InitialCoverResult.GeneratedFromBook).bookTitle)
    }

    @Test
    fun ensureInitialScreensaverFile_ungrantedBookFallsBackToStarter_thenUpgradesWhenGranted() = runTest {
        val epub = createSyntheticEpub("ungranted_onboarding_book.epub", includeCover = true)
        val book = bookFor(epub, uuid = "uuid-ungranted-onboarding")
        val ungrantedStorage = FakeStorageAccessor(
            permitted = true,
            filesByPath = mapOf(epub.absolutePath to epub),
            coveredPaths = emptySet()
        )

        // 1. Active book exists but its folder is not granted => falls back to starter cover
        val fallback = pipeline.ensureInitialScreensaverFile(
            storageAccessor = ungrantedStorage,
            book = book,
            config = RenderConfig(),
            profile = testProfile,
            preferActiveBookOverExisting = true
        )
        assertTrue("Expected GeneratedStarter fallback, got $fallback", fallback is InitialCoverResult.GeneratedStarter)
        val primaryFile = ScreensaverWriter.getPrimaryOnyxScreensaverFile()
        assertTrue(primaryFile.exists() && primaryFile.length() > 0L)

        // 2. Repeating while book is still ungranted keeps the valid starter file without failing
        val keepStarter = pipeline.ensureInitialScreensaverFile(
            storageAccessor = ungrantedStorage,
            book = book,
            config = RenderConfig(),
            profile = testProfile,
            preferActiveBookOverExisting = true
        )
        assertTrue("Expected AlreadyExists, got $keepStarter", keepStarter is InitialCoverResult.AlreadyExists)

        // 3. Once the book's folder is granted, preferActiveBookOverExisting upgrades starter -> real cover
        val grantedStorage = FakeStorageAccessor(
            permitted = true,
            filesByPath = mapOf(epub.absolutePath to epub),
            coveredPaths = setOf(epub.absolutePath)
        )
        val upgraded = pipeline.ensureInitialScreensaverFile(
            storageAccessor = grantedStorage,
            book = book,
            config = RenderConfig(),
            profile = testProfile,
            preferActiveBookOverExisting = true
        )
        assertTrue("Expected GeneratedFromBook upgrade, got $upgraded", upgraded is InitialCoverResult.GeneratedFromBook)
        assertEquals("Synthetic Novel", (upgraded as InitialCoverResult.GeneratedFromBook).bookTitle)

        // 4. Repeat call for the same synced book preserves AlreadyExists
        val unchanged = pipeline.ensureInitialScreensaverFile(
            storageAccessor = grantedStorage,
            book = book,
            config = RenderConfig(),
            profile = testProfile,
            preferActiveBookOverExisting = true
        )
        assertTrue("Expected AlreadyExists, got $unchanged", unchanged is InitialCoverResult.AlreadyExists)
    }

    @Test
    fun ensureInitialScreensaverFile_playOwnershipConflictReturnsNotOwnerError() = runTest {
        val providerInfo = android.content.pm.ProviderInfo().apply {
            authority = android.provider.MediaStore.AUTHORITY
        }
        val provider = org.robolectric.Robolectric
            .buildContentProvider(ScreensaverWriterMediaStoreTest.FakeMediaStoreProvider::class.java)
            .create(providerInfo)
            .get()
        provider.backingDir = tempDir

        val primaryFile = ScreensaverWriter.getPrimaryOnyxScreensaverFile()
        primaryFile.parentFile?.mkdirs()
        primaryFile.writeBytes(byteArrayOf(1, 2, 3, 4))

        val playPipeline = ScreensaverPipeline(
            context = context,
            syncPreferences = prefs,
            screensaverWriter = ScreensaverWriter(context, isPlayFlavor = true)
        )
        val result = playPipeline.ensureInitialScreensaverFile(
            storageAccessor = FakeStorageAccessor(permitted = true),
            book = null,
            config = RenderConfig(),
            profile = testProfile
        )
        assertTrue("Expected Error on ownership conflict, got $result", result is InitialCoverResult.Error)
        assertTrue((result as InitialCoverResult.Error).isNotOwnerError)
    }

    @Test
    fun executeHeadlessSync_enforcesAllGuardrails() = runTest {
        val epub = createSyntheticEpub("headless.epub", includeCover = true)
        val book = bookFor(epub, uuid = "uuid-headless")
        val storage = FakeStorageAccessor(permitted = true, filesByPath = mapOf(epub.absolutePath to epub))
        val unpermittedStorage = FakeStorageAccessor(permitted = false)

        // AppDisabled
        prefs.isAppEnabled = false
        assertTrue(
            pipeline.executeHeadlessSync(storageAccessor = storage, targetBook = book) is HeadlessSyncResult.AppDisabled
        )
        prefs.isAppEnabled = true

        // PermissionMissing
        assertTrue(
            pipeline.executeHeadlessSync(storageAccessor = unpermittedStorage, targetBook = book) is HeadlessSyncResult.PermissionMissing
        )

        // NoActiveBook (no ContentProvider registered => EmptyLibrary)
        assertTrue(
            pipeline.executeHeadlessSync(
                storageAccessor = storage,
                neoReaderRepository = NeoReaderRepository(context),
                targetBook = null
            ) is HeadlessSyncResult.NoActiveBook
        )

        // Synced
        val synced = pipeline.executeHeadlessSync(
            storageAccessor = storage,
            triggerSource = "Quick Settings Tile",
            targetBook = book
        )
        assertTrue("Expected Synced, got $synced", synced is HeadlessSyncResult.Synced)

        // UnchangedUuid when lastProcessedUuid matches and target file exists
        val unchanged = pipeline.executeHeadlessSync(
            storageAccessor = storage,
            triggerSource = "Auto-Sync (ContentObserver)",
            lastProcessedUuid = book.uuid,
            targetBook = book
        )
        assertTrue("Expected UnchangedUuid, got $unchanged", unchanged is HeadlessSyncResult.UnchangedUuid)
    }

    @Test
    fun syncActiveBook_dispatchesOnyxRegistrationOnlyForExplicitAndBootTriggers() = runTest {
        val epub = createSyntheticEpub("onyx_notify.epub", includeCover = true)
        val storage = FakeStorageAccessor(filesByPath = mapOf(epub.absolutePath to epub))
        val book = bookFor(epub)
        val shadowApp = Shadows.shadowOf(app)

        val registeringTriggers = listOf(
            "Manual In-App",
            "Quick Settings Tile",
            "NaviBall",
            "Onboarding Initial",
            "Auto-Sync (Boot)"
        )
        for (trigger in registeringTriggers) {
            shadowApp.broadcastIntents.clear()
            val outcome = pipeline.syncActiveBook(
                storageAccessor = storage,
                book = book,
                config = RenderConfig(),
                profile = testProfile,
                skipIfAlreadyInSync = false,
                triggerSource = trigger
            )
            assertTrue(outcome is ScreensaverSyncOutcome.Success)
            val actions = shadowApp.broadcastIntents.map { it.action }
            assertTrue("Expected onyx.action.SCREENSAVER for '$trigger', got $actions", "onyx.action.SCREENSAVER" in actions)
            assertTrue("Expected onyx_dream_refresh for '$trigger', got $actions", "onyx_dream_refresh" in actions)
            assertTrue("Expected update_standby_pic for '$trigger', got $actions", "update_standby_pic" in actions)
        }

        // Foreground ContentObserver AND Screen-Off auto-sync must NOT re-register onyx.action.SCREENSAVER
        // (avoids Onyx async FileCopyRequest racing and leaving the standby cover 1 book behind).
        val refreshOnlyTriggers = listOf(
            "Auto-Sync (ContentObserver)",
            "Auto-Sync (Screen Off)",
            "Auto-Sync (Play Live Observer)",
            "Auto-Sync (Play Screen Off)"
        )
        for (trigger in refreshOnlyTriggers) {
            shadowApp.broadcastIntents.clear()
            val outcome = pipeline.syncActiveBook(
                storageAccessor = storage,
                book = book,
                config = RenderConfig(),
                profile = testProfile,
                skipIfAlreadyInSync = false,
                triggerSource = trigger
            )
            assertTrue(outcome is ScreensaverSyncOutcome.Success)
            val actions = shadowApp.broadcastIntents.map { it.action }
            assertEquals("Expected ONLY onyx_dream_refresh for '$trigger'", listOf("onyx_dream_refresh"), actions)
        }
    }

    @Test
    fun safCacheKey_staysStableAcrossLastAccessChangesAndPreservesIsFallbackWhenCropsMatch() = runTest {
        val epub = createSyntheticEpub("saf_book.epub", includeCover = true)
        val safLikeStorage = object : StorageAccessor {
            override val flavorName: String = "play"
            override fun hasStoragePermission(): Boolean = true
            override fun getPermissionSummary(): String = "SAF Granted"
            override fun openInputStream(path: String) = epub.inputStream()
            override fun openParcelFileDescriptor(path: String) = null
            override fun resolveDirectFile(path: String) = null
            override fun probeFileAccess(path: String) = FileProbeResult(true, epub.length(), true, "SAF")
        }

        // Configure custom wallpaper with identical default crop (0.5, 0.5) as the book
        assertTrue(prefs.saveCustomWallpaper(ByteArrayInputStream(createValidPngBytes(200, 200, Color.GRAY))))
        prefs.setFallbackMode(FallbackMode.CUSTOM_WALLPAPER)
        val config = prefs.loadConfig()

        val bookAtT1 = bookFor(epub).copy(lastAccessMillis = 1_700_000_001_000L)
        val first = pipeline.syncActiveBook(
            storageAccessor = safLikeStorage,
            book = bookAtT1,
            config = config,
            profile = testProfile,
            skipIfAlreadyInSync = true,
            triggerSource = "Auto-Sync (Play Live Observer)"
        )
        assertTrue(first is ScreensaverSyncOutcome.Success)
        assertFalse((first as ScreensaverSyncOutcome.Success).isSkipped)
        assertFalse(first.renderedMetadata.isFallback)

        // Page turn bumps lastAccessMillis on SAF; cache key must NOT thrash, and isFallback must stay false
        val bookAtT2 = bookAtT1.copy(lastAccessMillis = 1_700_000_099_000L)
        val second = pipeline.syncActiveBook(
            storageAccessor = safLikeStorage,
            book = bookAtT2,
            config = config,
            profile = testProfile,
            skipIfAlreadyInSync = true,
            triggerSource = "Auto-Sync (Play Live Observer)"
        )
        assertTrue(second is ScreensaverSyncOutcome.Success)
        val secondSuccess = second as ScreensaverSyncOutcome.Success
        assertTrue("Play SAF cache key must stay stable when only lastAccessMillis changes", secondSuccess.isSkipped)
        assertFalse("Pre-extraction cache hit must not falsely report isFallback when bookCrop == wpCrop", secondSuccess.renderedMetadata.isFallback)

        // Zero-byte cover.png on disk must NOT count as in-sync (M12)
        val coverFile = ScreensaverWriter.getPrimaryOnyxScreensaverFile()
        coverFile.writeBytes(ByteArray(0))
        val afterZeroByte = pipeline.syncActiveBook(
            storageAccessor = safLikeStorage,
            book = bookAtT2,
            config = config,
            profile = testProfile,
            skipIfAlreadyInSync = true,
            triggerSource = "Auto-Sync (Play Live Observer)"
        )
        assertTrue(afterZeroByte is ScreensaverSyncOutcome.Success)
        assertFalse("Zero-byte cover.png must trigger a fresh write", (afterZeroByte as ScreensaverSyncOutcome.Success).isSkipped)
        assertTrue(coverFile.length() > 0L)
    }

    @Test
    fun render_resolvesLandscapeAndPortraitCanvasFromOrientationAndRotation() = runTest {
        val landscapeEpub = createSyntheticEpub(
            fileName = "artbook_landscape.epub",
            includeCover = true,
            coverWidth = 240,
            coverHeight = 150
        )
        val textOnlyEpub = createSyntheticEpub("text_only_orient.epub", includeCover = false)
        val storage = FakeStorageAccessor(
            filesByPath = mapOf(
                landscapeEpub.absolutePath to landscapeEpub,
                textOnlyEpub.absolutePath to textOnlyEpub
            )
        )
        val landscapeBook = bookFor(landscapeEpub)

        // 1. AUTO + landscape cover -> landscape canvas (400x300)
        val autoLandscape = pipeline.render(
            storageAccessor = storage,
            book = landscapeBook,
            config = RenderConfig(canvasOrientation = CanvasOrientation.AUTO),
            profile = testProfile
        )
        assertEquals(testProfile.panelHeight, autoLandscape.fullBitmap.width)
        assertEquals(testProfile.panelWidth, autoLandscape.fullBitmap.height)
        autoLandscape.fullBitmap.recycle()

        // 2. AUTO + landscape cover rotated 90° -> portrait canvas (300x400)
        val autoRotated = pipeline.render(
            storageAccessor = storage,
            book = landscapeBook,
            config = RenderConfig(canvasOrientation = CanvasOrientation.AUTO),
            profile = testProfile,
            rotationDegrees = 90
        )
        assertEquals(testProfile.panelWidth, autoRotated.fullBitmap.width)
        assertEquals(testProfile.panelHeight, autoRotated.fullBitmap.height)
        autoRotated.fullBitmap.recycle()

        // 3. Explicit PORTRAIT forces portrait canvas even for landscape cover
        val forcedPortrait = pipeline.render(
            storageAccessor = storage,
            book = landscapeBook,
            config = RenderConfig(canvasOrientation = CanvasOrientation.PORTRAIT),
            profile = testProfile
        )
        assertEquals(testProfile.panelWidth, forcedPortrait.fullBitmap.width)
        assertEquals(testProfile.panelHeight, forcedPortrait.fullBitmap.height)
        forcedPortrait.fullBitmap.recycle()

        // 4. Explicit LANDSCAPE works for typographic fallback covers as well
        val typoLandscape = pipeline.render(
            storageAccessor = storage,
            book = bookFor(textOnlyEpub),
            config = RenderConfig(fallbackCanvasOrientation = CanvasOrientation.LANDSCAPE),
            profile = testProfile
        )
        assertTrue(typoLandscape.isFallback)
        assertEquals(testProfile.panelHeight, typoLandscape.fullBitmap.width)
        assertEquals(testProfile.panelWidth, typoLandscape.fullBitmap.height)
        typoLandscape.fullBitmap.recycle()
    }

    @Test
    fun accessDenied_preservesExistingCoverFileAndReportsPermissionMissing() = runTest {
        val epub = createSyntheticEpub("granted_later.epub", includeCover = true)
        val existingCoverBytes = createValidPngBytes(50, 50, Color.MAGENTA)
        val coverFile = ScreensaverWriter.getPrimaryOnyxScreensaverFile().apply {
            parentFile?.mkdirs()
            writeBytes(existingCoverBytes)
        }

        val partialSafStorage = FakeStorageAccessor(
            permitted = true,
            filesByPath = mapOf(epub.absolutePath to epub),
            coveredPaths = emptySet()
        )
        val book = bookFor(epub)

        // 1. renderForPreview propagates accessDeniedPath and skips disk cache
        val preview = pipeline.renderForPreview(
            storageAccessor = partialSafStorage,
            book = book,
            config = RenderConfig(),
            profile = testProfile
        )
        assertEquals(epub.absolutePath, preview.accessDeniedPath)
        preview.fullBitmap.recycle()

        // 2. syncActiveBook returns permission error and does NOT overwrite existing cover.png with fallback
        val syncOutcome = pipeline.syncActiveBook(
            storageAccessor = partialSafStorage,
            book = book,
            config = RenderConfig(),
            profile = testProfile,
            skipIfAlreadyInSync = false
        )
        assertTrue(syncOutcome is ScreensaverSyncOutcome.Error)
        assertTrue((syncOutcome as ScreensaverSyncOutcome.Error).isPermissionError)
        assertEquals(epub.absolutePath, syncOutcome.missingPath)
        assertTrue(coverFile.readBytes().contentEquals(existingCoverBytes))

        // 3. executeHeadlessSync maps permission error to HeadlessSyncResult.PermissionMissing
        val headlessResult = pipeline.executeHeadlessSync(
            storageAccessor = partialSafStorage,
            targetBook = book
        )
        assertTrue(headlessResult is HeadlessSyncResult.PermissionMissing)
        assertTrue(coverFile.readBytes().contentEquals(existingCoverBytes))
    }

    @Test
    fun syncActiveBook_andRenderForPreview_trackSidecarStampAndInvalidateOnChangeOrDelete() = runTest {
        val epub = createSyntheticEpub("sidecar_book.epub", includeCover = true)
        val sidecarFile = File(tempDir, "sidecar_book.jpg").apply {
            writeBytes(createValidPngBytes(120, 160, Color.rgb(180, 40, 40)))
        }
        val storage = object : StorageAccessor {
            override val flavorName: String = "test"
            override fun hasStoragePermission(): Boolean = true
            override fun isPathCoveredByGrant(path: String): Boolean = true
            override fun listChildren(dirPath: String): List<StorageEntry> {
                val d = File(dirPath)
                if (!d.isDirectory) return emptyList()
                return d.listFiles().orEmpty().map { f ->
                    StorageEntry(
                        name = f.name,
                        absolutePath = f.absolutePath,
                        isDirectory = f.isDirectory,
                        sizeBytes = if (f.isFile) f.length() else 0L,
                        lastModifiedMillis = f.lastModified()
                    )
                }
            }
            override fun getPermissionSummary(): String = "Granted"
            override fun openParcelFileDescriptor(path: String): ParcelFileDescriptor? =
                File(path).takeIf { it.isFile }?.let { ParcelFileDescriptor.open(it, ParcelFileDescriptor.MODE_READ_ONLY) }
            override fun openInputStream(path: String): InputStream? =
                File(path).takeIf { it.isFile }?.let { FileInputStream(it) }
            override fun resolveDirectFile(path: String): File? = File(path).takeIf { it.isFile }
            override fun probeFileAccess(path: String): FileProbeResult = FileProbeResult(true, 0L, true, "ok")
        }
        val book = bookFor(epub)
        val config = RenderConfig(scaleMode = ScaleMode.FIT_CENTER, marginColor = MarginColor.AUTO)

        // 1. Preview miss discovers sidecar and caches metadata
        val miss = pipeline.renderForPreview(storage, book, config, testProfile)
        assertEquals(sidecarFile.absolutePath, miss.sidecarCoverPath)
        assertFalse(miss.strategyDescription.contains("(Cached)"))

        // 2. Preview hit keeps sidecar fields intact
        val hit = pipeline.renderForPreview(storage, book, config, testProfile)
        assertTrue(hit.strategyDescription.contains("(Cached)"))
        assertEquals(sidecarFile.absolutePath, hit.sidecarCoverPath)
        assertEquals(miss.cacheKey, hit.cacheKey)

        // 3. First sync writes cover.png and records sidecar stamp in SyncHistoryRecord
        val firstSync = pipeline.syncActiveBook(storage, book, config, testProfile, skipIfAlreadyInSync = true)
        assertTrue(firstSync is ScreensaverSyncOutcome.Success)
        assertFalse((firstSync as ScreensaverSyncOutcome.Success).isSkipped)
        assertEquals(sidecarFile.absolutePath, prefs.loadSyncHistory().lastSyncedSidecarPath)

        // 4. Unchanged sync skips via O(1) bound-sidecar check
        val skippedSync = pipeline.syncActiveBook(storage, book, config, testProfile, skipIfAlreadyInSync = true)
        assertTrue(skippedSync is ScreensaverSyncOutcome.Success)
        assertTrue((skippedSync as ScreensaverSyncOutcome.Success).isSkipped)

        // 5. Editing the sidecar invalidates both preview cache and skipIfAlreadyInSync
        sidecarFile.writeBytes(createValidPngBytes(120, 160, Color.rgb(30, 180, 60)))
        sidecarFile.setLastModified(sidecarFile.lastModified() + 5_000L)
        val previewAfterEdit = pipeline.renderForPreview(storage, book, config, testProfile)
        assertFalse(previewAfterEdit.strategyDescription.contains("(Cached)"))

        val syncAfterEdit = pipeline.syncActiveBook(storage, book, config, testProfile, skipIfAlreadyInSync = true)
        assertTrue(syncAfterEdit is ScreensaverSyncOutcome.Success)
        assertFalse((syncAfterEdit as ScreensaverSyncOutcome.Success).isSkipped)

        // 6. Deleting the sidecar invalidates skipIfAlreadyInSync and falls back to embedded cover
        assertTrue(sidecarFile.delete())
        val syncAfterDelete = pipeline.syncActiveBook(storage, book, config, testProfile, skipIfAlreadyInSync = true)
        assertTrue(syncAfterDelete is ScreensaverSyncOutcome.Success)
        assertFalse((syncAfterDelete as ScreensaverSyncOutcome.Success).isSkipped)
        assertEquals(null, prefs.loadSyncHistory().lastSyncedSidecarPath)
    }

    @Test
    fun renderForPreview_forceFallbackWithKnownAuthor_skipsCoverExtractionAndPreservesAuthor() = runTest {
        val textOnlyEpub = createSyntheticEpub("known_author_fallback.epub", includeCover = false)
        var openStreamCalls = 0
        var openPfdCalls = 0
        var listChildrenCalls = 0
        val countingStorage = object : StorageAccessor {
            override val flavorName: String = "test"
            override fun hasStoragePermission(): Boolean = true
            override fun isPathCoveredByGrant(path: String): Boolean = true
            override fun getPermissionSummary(): String = "Granted"
            override fun listChildren(dirPath: String): List<StorageEntry> {
                listChildrenCalls++
                return emptyList()
            }
            override fun openParcelFileDescriptor(path: String): ParcelFileDescriptor? {
                openPfdCalls++
                return ParcelFileDescriptor.open(textOnlyEpub, ParcelFileDescriptor.MODE_READ_ONLY)
            }
            override fun openInputStream(path: String): InputStream {
                openStreamCalls++
                return FileInputStream(textOnlyEpub)
            }
            override fun resolveDirectFile(path: String): File? =
                if (path == textOnlyEpub.absolutePath) textOnlyEpub else null
            override fun probeFileAccess(path: String): FileProbeResult =
                FileProbeResult(true, textOnlyEpub.length(), true, "Test probe")
        }

        val result = pipeline.renderForPreview(
            storageAccessor = countingStorage,
            book = bookFor(textOnlyEpub).copy(authors = ""),
            config = RenderConfig(fallbackMode = FallbackMode.TYPOGRAPHIC_COVER),
            profile = testProfile,
            forceFallback = true,
            knownFallbackAuthor = "OPF Sidecar Author"
        )

        assertEquals(0, openStreamCalls)
        assertEquals(0, openPfdCalls)
        assertEquals(0, listChildrenCalls)
        assertTrue(result.isFallback)
        assertEquals("TYPOGRAPHIC_COVER", result.sourceFormat)
        assertEquals("OPF Sidecar Author", result.extractedAuthor)
    }

    @Test
    fun renderPrivacyForPreview_andSyncPrivacyCover_coverStandbyAndWallpaperWithoutBook() = runTest {
        val standbyConfig = RenderConfig(
            privacyModeEnabled = true,
            fallbackMode = FallbackMode.TYPOGRAPHIC_COVER,
            showProgressOverlay = true
        )
        val standbyPreview = pipeline.renderPrivacyForPreview(standbyConfig, testProfile)
        assertEquals("PRIVACY_STANDBY", standbyPreview.sourceFormat)
        assertTrue(standbyPreview.isFallback)
        assertEquals(null, standbyPreview.sourcePreviewBitmap)

        val standbySync = pipeline.syncPrivacyCover(
            config = standbyConfig,
            profile = testProfile,
            skipIfAlreadyInSync = false,
            triggerSource = "Privacy Mode Tile"
        )
        assertTrue(standbySync is PrivacySyncOutcome.Success)
        assertFalse((standbySync as PrivacySyncOutcome.Success).isSkipped)
        assertEquals(ScreensaverPipeline.PRIVACY_MODE_SYNC_UUID, prefs.loadSyncHistory().lastSyncedBookUuid)
        assertEquals(null, prefs.loadSyncHistory().lastSyncedProgressSignature)

        // Second sync with skipIfAlreadyInSync = true skips write
        val skippedSync = pipeline.syncPrivacyCover(
            config = standbyConfig,
            profile = testProfile,
            skipIfAlreadyInSync = true,
            triggerSource = "Auto-Sync"
        )
        assertTrue(skippedSync is PrivacySyncOutcome.Success)
        assertTrue((skippedSync as PrivacySyncOutcome.Success).isSkipped)

        // Custom wallpaper mode yields non-null sourcePreviewBitmap
        assertTrue(prefs.saveCustomWallpaper(ByteArrayInputStream(createValidPngBytes(120, 160, Color.BLUE))))
        val wpConfig = prefs.loadConfig().copy(
            privacyModeEnabled = true,
            fallbackMode = FallbackMode.CUSTOM_WALLPAPER,
            showProgressOverlay = true
        )
        val wpPreview = pipeline.renderPrivacyForPreview(wpConfig, testProfile)
        assertEquals("CUSTOM_WALLPAPER", wpPreview.sourceFormat)
        assertTrue(wpPreview.isFallback)
        assertTrue(wpPreview.sourcePreviewBitmap != null)

        val wpSync = pipeline.syncPrivacyCover(
            config = wpConfig,
            profile = testProfile,
            skipIfAlreadyInSync = false,
            triggerSource = "Manual In-App"
        )
        assertTrue(wpSync is PrivacySyncOutcome.Success)
        assertEquals("CUSTOM_WALLPAPER", (wpSync as PrivacySyncOutcome.Success).renderedMetadata.sourceFormat)

        // executeHeadlessSync returns PrivacyActive even on Play without SAF book folder access
        prefs.isAppEnabled = true
        prefs.isPrivacyModeEnabled = true
        prefs.setFallbackMode(FallbackMode.TYPOGRAPHIC_COVER)
        val playStorageWithoutSaf = object : StorageAccessor {
            override val flavorName: String = "play"
            override fun hasStoragePermission(): Boolean = false
            override fun isPathCoveredByGrant(path: String): Boolean = false
            override fun getPermissionSummary(): String = "Unconfigured"
            override fun listChildren(dirPath: String): List<StorageEntry> = emptyList()
            override fun openParcelFileDescriptor(path: String): ParcelFileDescriptor? = null
            override fun openInputStream(path: String): InputStream? = null
            override fun resolveDirectFile(path: String): File? = null
            override fun probeFileAccess(path: String): FileProbeResult = FileProbeResult(false, 0L, false, "none")
        }
        val headlessResult = pipeline.executeHeadlessSync(
            storageAccessor = playStorageWithoutSaf,
            triggerSource = "Privacy Mode Tile",
            skipIfAlreadyInSync = false
        )
        assertTrue(headlessResult is HeadlessSyncResult.PrivacyActive)
        assertTrue((headlessResult as HeadlessSyncResult.PrivacyActive).wasUpdated)
        assertFalse(headlessResult.isExcludedBook)
    }

    @Test
    fun testExecuteHeadlessSyncRespectsPrivacyExclusions() = kotlinx.coroutines.runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = SyncPreferences(context)
        prefs.isAppEnabled = true
        prefs.isPrivacyModeEnabled = false
        prefs.setFallbackMode(FallbackMode.TYPOGRAPHIC_COVER)
        prefs.setIgnoredFormatEnabled(com.naofunyan.bookcover.preferences.IgnoredFormatGroup.PDF, true)

        val pdfBook = ActiveBook(
            uuid = "uuid-work-pdf",
            title = "Quarterly Report",
            authors = "Corp",
            nativeAbsolutePath = "/storage/emulated/0/Download/Quarterly.pdf",
            lastAccessMillis = 1_700_000_000_000L,
            extension = "pdf",
            querySyntaxUsed = "Test"
        )
        val storage = object : StorageAccessor {
            override val flavorName: String = "github"
            override fun hasStoragePermission(): Boolean = true
            override fun isPathCoveredByGrant(path: String): Boolean = true
            override fun getPermissionSummary(): String = "Granted"
            override fun listChildren(dirPath: String): List<StorageEntry> = emptyList()
            override fun openParcelFileDescriptor(path: String): ParcelFileDescriptor? = null
            override fun openInputStream(path: String): InputStream? = null
            override fun resolveDirectFile(path: String): File? = null
            override fun probeFileAccess(path: String): FileProbeResult = FileProbeResult(false, 0L, false, "none")
        }

        // Fingerprint changes with exclusion rules
        val baseFp = ScreensaverPipeline.computeRenderConfigFingerprint(RenderConfig(), isColorEink = false)
        val excludedFp = ScreensaverPipeline.computeRenderConfigFingerprint(prefs.loadConfig(), isColorEink = false)
        assertTrue(baseFp != excludedFp)

        val pipeline = ScreensaverPipeline(context)

        // 1. Default behavior: PRIVACY_COVER writes standby cover
        prefs.setHiddenBookBehavior(com.naofunyan.bookcover.preferences.HiddenBookBehavior.PRIVACY_COVER)
        val privacyResult = pipeline.executeHeadlessSync(
            storageAccessor = storage,
            targetBook = pdfBook,
            skipIfAlreadyInSync = false,
            triggerSource = "Auto-Sync"
        )
        assertTrue(privacyResult is HeadlessSyncResult.PrivacyActive)
        assertTrue((privacyResult as HeadlessSyncResult.PrivacyActive).isExcludedBook)
        assertEquals(ScreensaverPipeline.PRIVACY_MODE_SYNC_UUID, prefs.loadSyncHistory().lastSyncedBookUuid)

        // 2. KEEP_PREVIOUS_COVER returns ExcludedKeepPrevious without overwriting
        prefs.setHiddenBookBehavior(com.naofunyan.bookcover.preferences.HiddenBookBehavior.KEEP_PREVIOUS_COVER)
        val keptResult = pipeline.executeHeadlessSync(
            storageAccessor = storage,
            targetBook = pdfBook,
            skipIfAlreadyInSync = false,
            triggerSource = "Auto-Sync"
        )
        assertTrue(keptResult is HeadlessSyncResult.ExcludedKeepPrevious)
        assertEquals(pdfBook.uuid, (keptResult as HeadlessSyncResult.ExcludedKeepPrevious).book.uuid)
    }

    @Test
    fun keepPreviousCover_restoresPreviousBookAfterSwitchingThroughPrivacyCover() = runTest {
        prefs.isAppEnabled = true
        prefs.isPrivacyModeEnabled = false
        prefs.setFallbackMode(FallbackMode.TYPOGRAPHIC_COVER)
        prefs.setHiddenBookBehavior(com.naofunyan.bookcover.preferences.HiddenBookBehavior.KEEP_PREVIOUS_COVER)

        val bookAFile = createSyntheticEpub("book_a.epub", includeCover = true, coverWidth = 120, coverHeight = 160)
        val excludedDir = File(tempDir, "excluded_books").apply { mkdirs() }
        val bookBFile = File(excludedDir, "book_b.epub").apply { writeText("excluded") }
        prefs.addIgnoredFolder(excludedDir.absolutePath)

        val bookA = bookFor(bookAFile).copy(uuid = "uuid-book-a", title = "Book A")
        val bookB = bookFor(bookBFile).copy(uuid = "uuid-book-b", title = "Book B")

        val storage = object : StorageAccessor {
            override val flavorName: String = "github"
            override fun hasStoragePermission(): Boolean = true
            override fun isPathCoveredByGrant(path: String): Boolean = true
            override fun getPermissionSummary(): String = "Granted"
            override fun listChildren(dirPath: String): List<StorageEntry> = emptyList()
            override fun openParcelFileDescriptor(path: String): ParcelFileDescriptor? {
                val f = File(path)
                return if (f.exists()) ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY) else null
            }
            override fun openInputStream(path: String): InputStream = FileInputStream(File(path))
            override fun resolveDirectFile(path: String): File? = File(path).takeIf { it.exists() }
            override fun probeFileAccess(path: String): FileProbeResult {
                val f = File(path)
                return FileProbeResult(f.exists(), f.length(), f.canRead(), "Test probe")
            }
        }

        // 1. Sync Book A (non-excluded) and capture its on-disk cover bytes + snapshot metadata.
        val syncA = pipeline.syncActiveBook(
            storageAccessor = storage,
            book = bookA,
            config = prefs.loadConfig(),
            profile = testProfile,
            skipIfAlreadyInSync = false,
            triggerSource = "Auto-Sync"
        )
        assertTrue(syncA is ScreensaverSyncOutcome.Success)
        val coverFile = File((syncA as ScreensaverSyncOutcome.Success).writeResult.filePath)
        val bookACoverBytes = coverFile.readBytes()
        assertEquals(bookA.uuid, prefs.loadLastBookCoverSnapshot()?.uuid)

        // 2. Open Book B (excluded folder) with KEEP_PREVIOUS_COVER -> cover stays Book A.
        val step2 = pipeline.executeHeadlessSync(
            storageAccessor = storage,
            targetBook = bookB,
            skipIfAlreadyInSync = false,
            triggerSource = "Auto-Sync"
        )
        assertTrue(step2 is HeadlessSyncResult.ExcludedKeepPrevious)
        assertEquals(bookA.uuid, prefs.loadSyncHistory().lastSyncedBookUuid)
        assertTrue(bookACoverBytes.contentEquals(coverFile.readBytes()))

        // 3. Switch to PRIVACY_COVER -> writes Privacy Cover to disk.
        prefs.setHiddenBookBehavior(com.naofunyan.bookcover.preferences.HiddenBookBehavior.PRIVACY_COVER)
        val step3 = pipeline.executeHeadlessSync(
            storageAccessor = storage,
            targetBook = bookB,
            skipIfAlreadyInSync = false,
            triggerSource = "Settings Update"
        )
        assertTrue(step3 is HeadlessSyncResult.PrivacyActive)
        assertTrue((step3 as HeadlessSyncResult.PrivacyActive).isExcludedBook)
        assertEquals(ScreensaverPipeline.PRIVACY_MODE_SYNC_UUID, prefs.loadSyncHistory().lastSyncedBookUuid)
        assertFalse(bookACoverBytes.contentEquals(coverFile.readBytes()))

        // 4. Switch back to KEEP_PREVIOUS_COVER -> restores Book A's exact cover bytes + sync history.
        prefs.setHiddenBookBehavior(com.naofunyan.bookcover.preferences.HiddenBookBehavior.KEEP_PREVIOUS_COVER)
        val step4 = pipeline.executeHeadlessSync(
            storageAccessor = storage,
            targetBook = bookB,
            skipIfAlreadyInSync = false,
            triggerSource = "Settings Update"
        )
        assertTrue(step4 is HeadlessSyncResult.ExcludedKeepPrevious)
        assertEquals(bookA.uuid, prefs.loadSyncHistory().lastSyncedBookUuid)
        assertTrue(bookACoverBytes.contentEquals(coverFile.readBytes()))

        // 5. Safety guard: if Book A itself becomes excluded, do NOT restore Book A's cover.
        prefs.addHiddenBook(bookA.uuid, bookA.title)
        val privacyBytesBeforeGuard = coverFile.readBytes()
        val blockedRestore = pipeline.restorePreviousBookCover(
            config = prefs.loadConfig(),
            currentBook = bookB,
            triggerSource = "Settings Update"
        )
        assertTrue(blockedRestore is PreviousCoverRestoreOutcome.Unavailable)
        assertTrue(privacyBytesBeforeGuard.contentEquals(coverFile.readBytes()))
    }

    @Test
    fun settingsUpdateTrigger_writesWithoutBroadcastingDreamRefresh() = runTest {
        val shadowApp = Shadows.shadowOf(app)
        val bookAFile = createSyntheticEpub("quiet_book.epub", includeCover = true, coverWidth = 120, coverHeight = 160)
        val bookA = bookFor(bookAFile).copy(uuid = "uuid-quiet-a", title = "Quiet Book A")
        val bookB = bookFor(bookAFile).copy(uuid = "uuid-quiet-b", title = "Quiet Book B")
        val storage = object : StorageAccessor {
            override val flavorName: String = "github"
            override fun hasStoragePermission(): Boolean = true
            override fun isPathCoveredByGrant(path: String): Boolean = true
            override fun getPermissionSummary(): String = "Granted"
            override fun listChildren(dirPath: String): List<StorageEntry> = emptyList()
            override fun openParcelFileDescriptor(path: String): ParcelFileDescriptor? =
                ParcelFileDescriptor.open(bookAFile, ParcelFileDescriptor.MODE_READ_ONLY)
            override fun openInputStream(path: String): InputStream = FileInputStream(bookAFile)
            override fun resolveDirectFile(path: String): File = bookAFile
            override fun probeFileAccess(path: String): FileProbeResult =
                FileProbeResult(true, bookAFile.length(), true, "Test probe")
        }

        // 1. syncActiveBook with "Settings Update" skips onyx_dream_refresh
        shadowApp.broadcastIntents.clear()
        val activeRes = pipeline.syncActiveBook(
            storageAccessor = storage,
            book = bookA,
            config = prefs.loadConfig(),
            profile = testProfile,
            skipIfAlreadyInSync = false,
            triggerSource = "Settings Update"
        )
        assertTrue(activeRes is ScreensaverSyncOutcome.Success)
        assertTrue(shadowApp.broadcastIntents.isEmpty())
        assertEquals(bookA.uuid, prefs.loadSyncHistory().lastSyncedBookUuid)

        // 2. syncPrivacyCover with "Settings Update" skips onyx_dream_refresh
        shadowApp.broadcastIntents.clear()
        val privacyRes = pipeline.syncPrivacyCover(
            config = prefs.loadConfig(),
            profile = testProfile,
            skipIfAlreadyInSync = false,
            triggerSource = "Settings Update"
        )
        assertTrue(privacyRes is PrivacySyncOutcome.Success)
        assertTrue(shadowApp.broadcastIntents.isEmpty())
        assertEquals(ScreensaverPipeline.PRIVACY_MODE_SYNC_UUID, prefs.loadSyncHistory().lastSyncedBookUuid)

        // 3. restorePreviousBookCover with "Settings Update" skips onyx_dream_refresh
        shadowApp.broadcastIntents.clear()
        val restoreRes = pipeline.restorePreviousBookCover(
            config = prefs.loadConfig(),
            currentBook = bookB,
            triggerSource = "Settings Update"
        )
        assertTrue(restoreRes is PreviousCoverRestoreOutcome.Success)
        assertTrue(shadowApp.broadcastIntents.isEmpty())
        assertEquals(bookA.uuid, prefs.loadSyncHistory().lastSyncedBookUuid)

        // 4. Non-settings trigger still dispatches onyx_dream_refresh
        shadowApp.broadcastIntents.clear()
        val manualRestoreRes = pipeline.restorePreviousBookCover(
            config = prefs.loadConfig(),
            currentBook = bookB,
            triggerSource = "Manual In-App"
        )
        assertTrue(manualRestoreRes is PreviousCoverRestoreOutcome.Success)
        assertTrue(shadowApp.broadcastIntents.any { it.action == "onyx_dream_refresh" })
    }

    @Test
    fun excludingCurrentlySyncedBookUnderKeepPrevious_restoresPriorBookFromSlot1() = runTest {
        prefs.isAppEnabled = true
        prefs.isPrivacyModeEnabled = false
        prefs.setFallbackMode(FallbackMode.TYPOGRAPHIC_COVER)
        prefs.setHiddenBookBehavior(com.naofunyan.bookcover.preferences.HiddenBookBehavior.KEEP_PREVIOUS_COVER)

        val bookAFile = createSyntheticEpub("slot_book_a.epub", includeCover = true, coverWidth = 120, coverHeight = 160)
        val excludedDir = File(tempDir, "slot_excluded").apply { mkdirs() }
        val bookBFile = createSyntheticEpub("slot_book_b.epub", includeCover = false).let { src ->
            val dst = File(excludedDir, "slot_book_b.epub")
            src.copyTo(dst, overwrite = true)
            src.delete()
            dst
        }
        val bookA = bookFor(bookAFile).copy(uuid = "uuid-slot-a", title = "Slot Book A")
        val bookB = bookFor(bookBFile).copy(uuid = "uuid-slot-b", title = "Slot Book B")

        val storage = object : StorageAccessor {
            override val flavorName: String = "github"
            override fun hasStoragePermission(): Boolean = true
            override fun isPathCoveredByGrant(path: String): Boolean = true
            override fun getPermissionSummary(): String = "Granted"
            override fun listChildren(dirPath: String): List<StorageEntry> = emptyList()
            override fun openParcelFileDescriptor(path: String): ParcelFileDescriptor? {
                val f = File(path)
                return if (f.exists()) ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY) else null
            }
            override fun openInputStream(path: String): InputStream = FileInputStream(File(path))
            override fun resolveDirectFile(path: String): File? = File(path).takeIf { it.exists() }
            override fun probeFileAccess(path: String): FileProbeResult {
                val f = File(path)
                return FileProbeResult(f.exists(), f.length(), f.canRead(), "Test probe")
            }
        }

        // 1. Sync Book A -> slot0 = Book A
        val syncA = pipeline.syncActiveBook(
            storageAccessor = storage,
            book = bookA,
            config = prefs.loadConfig(),
            profile = testProfile,
            skipIfAlreadyInSync = false,
            triggerSource = "Auto-Sync"
        )
        assertTrue(syncA is ScreensaverSyncOutcome.Success)
        val coverFile = File((syncA as ScreensaverSyncOutcome.Success).writeResult.filePath)
        // Use distinct synthetic PNG bytes for slot0 (Robolectric stub Canvas produces identical pixels for Book A/B).
        val bookACoverBytes = createValidPngBytes(120, 160, Color.BLUE)
        prefs.getLastBookCoverSnapshotFile().writeBytes(bookACoverBytes)

        // 2. Open and sync Book B (NOT yet excluded) -> slot0 = Book B, slot1 = Book A
        val syncB = pipeline.syncActiveBook(
            storageAccessor = storage,
            book = bookB,
            config = prefs.loadConfig(),
            profile = testProfile,
            skipIfAlreadyInSync = false,
            triggerSource = "Auto-Sync"
        )
        assertTrue(syncB is ScreensaverSyncOutcome.Success)
        val bookBCoverBytes = coverFile.readBytes()
        assertFalse(bookACoverBytes.contentEquals(bookBCoverBytes))
        assertEquals(listOf(bookB.uuid, bookA.uuid), prefs.loadBookCoverSnapshots().map { it.first.uuid })
        assertTrue(bookACoverBytes.contentEquals(prefs.getPrevBookCoverSnapshotFile().readBytes()))

        // 3. Re-sync Book B with same UUID (progress update) -> slot1 MUST stay Book A!
        val resyncB = pipeline.syncActiveBook(
            storageAccessor = storage,
            book = bookB.copy(readingProgress = ReadingProgress(currentPage = 10, totalPages = 100, percentage = 10)),
            config = prefs.loadConfig(),
            profile = testProfile,
            skipIfAlreadyInSync = false,
            triggerSource = "Auto-Sync"
        )
        assertTrue(resyncB is ScreensaverSyncOutcome.Success)
        assertEquals(listOf(bookB.uuid, bookA.uuid), prefs.loadBookCoverSnapshots().map { it.first.uuid })
        assertTrue(bookACoverBytes.contentEquals(prefs.getPrevBookCoverSnapshotFile().readBytes()))

        // 4. Exclude Book B's folder while KEEP_PREVIOUS_COVER is active -> restores Book A from slot1!
        prefs.addIgnoredFolder(excludedDir.absolutePath)
        val afterExclude = pipeline.executeHeadlessSync(
            storageAccessor = storage,
            targetBook = bookB,
            skipIfAlreadyInSync = false,
            triggerSource = "Settings Update"
        )
        assertTrue(afterExclude is HeadlessSyncResult.ExcludedKeepPrevious)
        assertEquals(bookA.uuid, prefs.loadSyncHistory().lastSyncedBookUuid)
        assertTrue(bookACoverBytes.contentEquals(coverFile.readBytes()))

        // 5. Fallback when no safe previous book exists (Book A is also excluded) -> writes Privacy Cover
        prefs.addHiddenBook(bookA.uuid, bookA.title)
        prefs.recordSuccessfulSync(
            uuid = bookB.uuid,
            title = bookB.title,
            cacheKey = "b-key",
            timestampMillis = System.currentTimeMillis(),
            writeMethod = "Test",
            mediaUri = null
        )
        val fallbackExclude = pipeline.executeHeadlessSync(
            storageAccessor = storage,
            targetBook = bookB,
            skipIfAlreadyInSync = false,
            triggerSource = "Settings Update"
        )
        assertTrue(fallbackExclude is HeadlessSyncResult.ExcludedKeepPrevious)
        assertEquals(ScreensaverPipeline.PRIVACY_MODE_SYNC_UUID, prefs.loadSyncHistory().lastSyncedBookUuid)
        assertFalse(bookACoverBytes.contentEquals(coverFile.readBytes()))
        assertFalse(bookBCoverBytes.contentEquals(coverFile.readBytes()))
    }

    @Test
    fun startupCachedPreview_hydratesPromotesAndGuardsPrivacyAndSourceState() = runTest {
        val coverEpub = createSyntheticEpub("startup_cover.epub", includeCover = true)
        val otherEpub = createSyntheticEpub("startup_other.epub", includeCover = true)
        val storage = FakeStorageAccessor(
            filesByPath = mapOf(
                coverEpub.absolutePath to coverEpub,
                otherEpub.absolutePath to otherEpub
            )
        )
        val book = bookFor(coverEpub, uuid = "uuid-startup-1").copy(
            title = "Startup Novel",
            authors = "Startup Author",
            sourceId = ReaderSourceIds.NEOREADER
        )
        val config = RenderConfig()

        val rendered = pipeline.renderForPreview(storage, book, config, testProfile)
        pipeline.awaitPendingPreviewCacheWrites()
        assertFalse(rendered.isFallback)

        // Hydrates immediately from cache
        val startup = pipeline.loadLastCachedPreviewForStartup(storage, config, testProfile)
        assertNotNull(startup)
        assertTrue(startup!!.renderedResult.strategyDescription.contains("(Startup Cache)"))

        // Guard: Privacy Mode ON -> null
        assertNull(
            pipeline.loadLastCachedPreviewForStartup(
                storage,
                config.copy(privacyModeEnabled = true),
                testProfile
            )
        )

        // Guard: Reader source disabled -> null
        prefs.setReaderSourceEnabled(ReaderSourceIds.NEOREADER, false)
        assertNull(pipeline.loadLastCachedPreviewForStartup(storage, config, testProfile))
        prefs.setReaderSourceEnabled(ReaderSourceIds.NEOREADER, true)

        // Guard: Hidden/excluded book -> null
        prefs.addHiddenBook(uuid = book.uuid, title = book.title, rawPath = book.nativeAbsolutePath)
        assertNull(pipeline.loadLastCachedPreviewForStartup(storage, prefs.loadConfig(), testProfile))
        prefs.removeHiddenBook(uuid = book.uuid, rawPath = book.nativeAbsolutePath)

        // Guard: Missing storage grant -> null
        assertNull(
            pipeline.loadLastCachedPreviewForStartup(
                FakeStorageAccessor(permitted = false),
                config,
                testProfile
            )
        )

        // Promote succeeds for matching book/file and reuses the exact bitmap instance
        val promoted = pipeline.promoteStartupPreviewIfValid(
            storageAccessor = storage,
            book = book,
            config = config,
            profile = testProfile,
            startupPreview = startup
        )
        assertNotNull(promoted)
        assertTrue(promoted!!.sourcePreviewBitmap === startup.renderedResult.sourcePreviewBitmap)
        assertTrue(promoted.strategyDescription.contains("(Cached)"))
        assertEquals(rendered.cacheKey, promoted.cacheKey)

        // Promote returns null when active book switched
        assertNull(
            pipeline.promoteStartupPreviewIfValid(
                storageAccessor = storage,
                book = bookFor(otherEpub, uuid = "uuid-startup-2"),
                config = config,
                profile = testProfile,
                startupPreview = startup
            )
        )

        // Promote returns null when file mtime changed
        coverEpub.setLastModified(coverEpub.lastModified() + 5_000L)
        assertNull(
            pipeline.promoteStartupPreviewIfValid(
                storageAccessor = storage,
                book = book,
                config = config,
                profile = testProfile,
                startupPreview = startup
            )
        )
    }

    private fun createSyntheticCbz(fileName: String): File {
        val cbzFile = File(tempDir, fileName)
        val comicInfo = """
            <?xml version="1.0" encoding="utf-8"?>
            <ComicInfo>
              <Pages>
                <Page Image="0" Type="Advertisement" />
                <Page Image="1" Type="FrontCover DoublePage" />
                <Page Image="2" Type="Story" />
                <Page Image="3" Type="Story" />
              </Pages>
            </ComicInfo>
        """.trimIndent()
        ZipOutputStream(FileOutputStream(cbzFile)).use { zos ->
            zos.putNextEntry(ZipEntry("ComicInfo.xml"))
            zos.write(comicInfo.toByteArray(Charsets.UTF_8))
            zos.closeEntry()

            zos.putNextEntry(ZipEntry("000_ad.png"))
            zos.write(createValidPngBytes(100, 140, Color.RED))
            zos.closeEntry()

            zos.putNextEntry(ZipEntry("001_front.png"))
            zos.write(createValidPngBytes(120, 160, Color.GREEN))
            zos.closeEntry()

            zos.putNextEntry(ZipEntry("002_story.png"))
            zos.write(createValidPngBytes(140, 180, Color.BLUE))
            zos.closeEntry()

            zos.putNextEntry(ZipEntry("003_corrupt.png"))
            // Valid PNG signature + IHDR with unsafe dimensions (25000x25000 > MAX_SOURCE_IMAGE_DIMENSION)
            // so both native and legacy Robolectric BitmapFactory reject it during decodeBounds.
            val invalidDimsPng = byteArrayOf(
                0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
                0x00, 0x00, 0x00, 0x0D, 0x49, 0x48, 0x44, 0x52,
                0x00, 0x00, 0x61, 0xA8.toByte(),
                0x00, 0x00, 0x61, 0xA8.toByte(),
                0x08, 0x02, 0x00, 0x00, 0x00
            )
            zos.write(invalidDimsPng)
            zos.closeEntry()
        }
        return cbzFile
    }

    @Test
    fun perBookCbzCoverPage_smartDefaultExplicitOverrideCorruptSkipAndStartupCacheGuard() = runTest {
        val cbzFile = createSyntheticCbz("comic_pages.cbz")
        val storage = FakeStorageAccessor(filesByPath = mapOf(cbzFile.absolutePath to cbzFile))
        val book = bookFor(cbzFile, uuid = "uuid-cbz-pages").copy(extension = "cbz")
        val config = RenderConfig()

        // 1. Auto default picks ComicInfo FrontCover (index 1)
        val autoPreview = pipeline.renderForPreview(storage, book, config, testProfile)
        pipeline.awaitPendingPreviewCacheWrites()
        assertFalse(autoPreview.isFallback)
        assertEquals("CBZ", autoPreview.sourceFormat)
        assertEquals(1, autoPreview.coverPageIndex)
        assertEquals(4, autoPreview.totalCoverPages)
        assertEquals(1, autoPreview.autoDefaultCoverPageIndex)
        assertTrue(autoPreview.isSmartFrontCoverDefault)
        assertEquals(120, autoPreview.originalWidth)

        // 2. Explicit coverPageIndex = 2 misses preview cache from page 1 and persists requestedCoverPageIndex = 2
        val page2Miss = pipeline.renderForPreview(storage, book, config, testProfile, coverPageIndex = 2)
        pipeline.awaitPendingPreviewCacheWrites()
        assertFalse(page2Miss.strategyDescription.contains("(Cached)"))
        assertEquals(2, page2Miss.coverPageIndex)
        assertEquals(140, page2Miss.originalWidth)
        assertEquals(4, page2Miss.totalCoverPages)
        assertEquals(1, page2Miss.autoDefaultCoverPageIndex)
        assertTrue(page2Miss.isSmartFrontCoverDefault)

        // 3. Repeat renderForPreview with coverPageIndex = 2 hits cache and preserves all page metadata
        val page2Hit = pipeline.renderForPreview(storage, book, config, testProfile, coverPageIndex = 2)
        assertTrue(page2Hit.strategyDescription.contains("(Cached)"))
        assertEquals(2, page2Hit.coverPageIndex)
        assertEquals(4, page2Hit.totalCoverPages)
        assertEquals(1, page2Hit.autoDefaultCoverPageIndex)
        assertTrue(page2Hit.isSmartFrontCoverDefault)

        // 4. Startup preview guard rejects cached page 2 when persisted pref differs or forceFallback is ON
        prefs.setCoverPageIndex(book.uuid, null)
        assertNull(pipeline.loadLastCachedPreviewForStartup(storage, config, testProfile))
        prefs.setCoverPageIndex(book.uuid, 2)
        assertNotNull(pipeline.loadLastCachedPreviewForStartup(storage, config, testProfile))
        prefs.setForceFallbackCover(book.uuid, true)
        assertNull(pipeline.loadLastCachedPreviewForStartup(storage, config, testProfile))
        prefs.setForceFallbackCover(book.uuid, false)

        // 5. Stepping onto corrupt index 3 walks cyclically to index 0 cleanly
        val corruptWrap = pipeline.render(storage, book, config, testProfile, coverPageIndex = 3)
        assertFalse(corruptWrap.isFallback)
        assertEquals(0, corruptWrap.coverPageIndex)
        assertEquals(100, corruptWrap.originalWidth)
        corruptWrap.fullBitmap.recycle()

        // 6. Out-of-bounds pageIndex clamps safely to lastIndex (3 -> wraps to 0)
        val clamped = pipeline.render(storage, book, config, testProfile, coverPageIndex = 99)
        assertFalse(clamped.isFallback)
        assertEquals(0, clamped.coverPageIndex)
        clamped.fullBitmap.recycle()
    }

    @Test
    fun perBookForceFallback_preservesAuthorNormalizesTransformsAndAllowsPreviewArtPeek() = runTest {
        val epub = createSyntheticEpub("forced_fallback.epub", includeCover = true)
        val sidecar = File(tempDir, "forced_fallback.jpg").apply {
            writeBytes(createValidPngBytes(120, 160, Color.MAGENTA))
        }
        val storage = FakeStorageAccessor(
            filesByPath = mapOf(
                epub.absolutePath to epub,
                sidecar.absolutePath to sidecar
            )
        )
        // Intentionally blank book.authors so extractAuthorOnly must read <dc:creator> from EPUB OPF
        val book = bookFor(epub, uuid = "uuid-forced-fb").copy(
            authors = "",
            readingProgress = ReadingProgress(40, 100, 40)
        )
        prefs.setCropOffset(book.uuid, 0.2f, 0.8f, updateDefault = false)
        prefs.setRotationDegrees(book.uuid, 90)
        prefs.setForceFallbackCover(book.uuid, true)

        val config = RenderConfig(
            fallbackMode = FallbackMode.TYPOGRAPHIC_COVER,
            showProgressOverlay = true,
            ownerInfoText = "owner@example.com"
        )

        // 1. render(..., forceFallback = false) STILL extracts the book's cover (sidecar beats embedded)
        //    so the blurred COVER ART lock-out preview renders the actual artwork underneath.
        val artPeek = pipeline.render(
            storageAccessor = storage,
            book = book,
            config = config,
            profile = testProfile,
            forceFallback = false
        )
        assertFalse("Explicit forceFallback = false must still extract book cover", artPeek.isFallback)
        assertEquals("JPG", artPeek.sourceFormat)
        assertEquals(sidecar.absolutePath, artPeek.sidecarCoverPath)
        artPeek.fullBitmap.recycle()

        // 2. syncActiveBook honors isForceFallbackCover(uuid) == true:
        //    writes TYPOGRAPHIC_COVER, preserves EPUB OPF author via extractAuthorOnly,
        //    skips sidecar binding, and normalizes crop=0.5f / rot=0 so fast-path matches 1:1
        val synced = pipeline.syncActiveBook(
            storageAccessor = storage,
            book = book,
            config = config,
            profile = testProfile,
            skipIfAlreadyInSync = true,
            triggerSource = "Manual Cover Override"
        )
        assertTrue(synced is ScreensaverSyncOutcome.Success)
        val syncSuccess = synced as ScreensaverSyncOutcome.Success
        assertFalse(syncSuccess.isSkipped)
        assertTrue(syncSuccess.renderedMetadata.isFallback)
        assertEquals("TYPOGRAPHIC_COVER", syncSuccess.renderedMetadata.sourceFormat)
        assertNull(prefs.loadSyncHistory().lastSyncedSidecarPath)

        val expectedNormalizedKey = ScreensaverPipeline.computeCacheKey(
            book = book,
            fileLastModified = epub.lastModified(),
            fileSize = epub.length(),
            config = config,
            customWallpaperModified = prefs.getCustomWallpaperLastModified(),
            profile = testProfile,
            forceFallback = true,
            cropOffsetX = 0.5f,
            cropOffsetY = 0.5f,
            progressSignature = ScreensaverPipeline.computeProgressSignature(book.readingProgress, config, "EN"),
            rotationDegrees = 0,
            sidecarCoverPath = "",
            sidecarLastModified = 0L,
            sidecarSize = 0L,
            coverPageIndex = null
        )
        assertEquals(expectedNormalizedKey, prefs.loadSyncHistory().lastSyncedCacheKey)

        // Direct forced render also populates extractedAuthor = "Jane Author" from OPF without image decode
        val forcedTypo = pipeline.render(
            storageAccessor = storage,
            book = book,
            config = config,
            profile = testProfile,
            forceFallback = true
        )
        assertTrue(forcedTypo.isFallback)
        assertEquals("Jane Author", forcedTypo.extractedAuthor)
        assertEquals(expectedNormalizedKey, forcedTypo.cacheKey)
        forcedTypo.fullBitmap.recycle()

        // 3. Repeating syncActiveBook with skipIfAlreadyInSync = true hits fast-path skip
        val skipped = pipeline.syncActiveBook(
            storageAccessor = storage,
            book = book,
            config = config,
            profile = testProfile,
            skipIfAlreadyInSync = true,
            triggerSource = "Manual Cover Override"
        )
        assertTrue(skipped is ScreensaverSyncOutcome.Success)
        assertTrue((skipped as ScreensaverSyncOutcome.Success).isSkipped)
        assertTrue(skipped.renderedMetadata.isFallback)

        // 4. Switching FallbackMode to CUSTOM_WALLPAPER with wallpaper set syncs custom wallpaper for the forced book
        assertTrue(prefs.saveCustomWallpaper(ByteArrayInputStream(createValidPngBytes(160, 200, Color.DKGRAY))))
        prefs.setFallbackMode(FallbackMode.CUSTOM_WALLPAPER)
        val wpSynced = pipeline.syncActiveBook(
            storageAccessor = storage,
            book = book,
            config = prefs.loadConfig(),
            profile = testProfile,
            skipIfAlreadyInSync = true,
            triggerSource = "Manual In-App"
        )
        assertTrue(wpSynced is ScreensaverSyncOutcome.Success)
        assertFalse((wpSynced as ScreensaverSyncOutcome.Success).isSkipped)
        assertEquals("CUSTOM_WALLPAPER", wpSynced.renderedMetadata.sourceFormat)
        assertTrue(wpSynced.renderedMetadata.isFallback)
    }

    @Test
    fun perBookOverrides_preserveCoverPageAcrossForceFallbackPrivacyRoundTripAndIgnoreReadest() = runTest {
        val cbzFile = createSyntheticCbz("roundtrip_comic.cbz")
        val readestCover = File(tempDir, "readest_cover.png").apply {
            writeBytes(createValidPngBytes(110, 150, Color.CYAN))
        }
        val storage = FakeStorageAccessor(
            filesByPath = mapOf(
                cbzFile.absolutePath to cbzFile,
                readestCover.absolutePath to readestCover
            )
        )
        val cbzBook = bookFor(cbzFile, uuid = "uuid-roundtrip-cbz").copy(extension = "cbz")
        val config = RenderConfig(fallbackMode = FallbackMode.TYPOGRAPHIC_COVER)

        // 1. Pick Page 3 (index 2) and sync -> syncs CBZ page 2 (width=140)
        prefs.setCoverPageIndex(cbzBook.uuid, 2)
        val page2Sync = pipeline.syncActiveBook(
            storageAccessor = storage,
            book = cbzBook,
            config = config,
            profile = testProfile,
            skipIfAlreadyInSync = false,
            triggerSource = "Manual In-App"
        ) as ScreensaverSyncOutcome.Success
        assertFalse(page2Sync.renderedMetadata.isFallback)
        assertEquals(140, page2Sync.renderedMetadata.originalWidth)
        assertTrue(prefs.loadSyncHistory().lastSyncedConfigFingerprint.orEmpty().endsWith("|page=2"))

        // 2. Enable force_fallback -> syncs TYPOGRAPHIC_COVER while keeping cover_page_<uuid> intact
        prefs.setForceFallbackCover(cbzBook.uuid, true)
        val forcedSync = pipeline.syncActiveBook(
            storageAccessor = storage,
            book = cbzBook,
            config = config,
            profile = testProfile,
            skipIfAlreadyInSync = false,
            triggerSource = "Manual Cover Override"
        ) as ScreensaverSyncOutcome.Success
        assertTrue(forcedSync.renderedMetadata.isFallback)
        assertEquals("TYPOGRAPHIC_COVER", forcedSync.renderedMetadata.sourceFormat)
        assertTrue(prefs.loadSyncHistory().lastSyncedConfigFingerprint.orEmpty().endsWith("|forceFb=1"))
        assertEquals(2, prefs.getCoverPageIndex(cbzBook.uuid))

        // 3. Global Privacy Mode ON -> OFF while force_fallback is still ON must restore forced fallback (not artwork)
        prefs.isPrivacyModeEnabled = true
        val privacyOn = pipeline.executeHeadlessSync(
            storageAccessor = storage,
            triggerSource = "Privacy Mode Tile",
            skipIfAlreadyInSync = false,
            targetBook = cbzBook
        )
        assertTrue(privacyOn is HeadlessSyncResult.PrivacyActive)
        assertEquals(ScreensaverPipeline.PRIVACY_MODE_SYNC_UUID, prefs.loadSyncHistory().lastSyncedBookUuid)

        prefs.isPrivacyModeEnabled = false
        val privacyOff = pipeline.executeHeadlessSync(
            storageAccessor = storage,
            triggerSource = "Privacy Mode Tile",
            skipIfAlreadyInSync = false,
            targetBook = cbzBook
        )
        assertTrue(privacyOff is HeadlessSyncResult.Synced)
        assertEquals(cbzBook.uuid, prefs.loadSyncHistory().lastSyncedBookUuid)
        assertTrue(
            "Disabling global Privacy Mode must restore book's forced fallback cover",
            prefs.loadSyncHistory().lastSyncedConfigFingerprint.orEmpty().endsWith("|forceFb=1")
        )

        // 4. Clearing force_fallback restores preserved Page 3 (index 2, width=140), NOT page 0/1
        prefs.setForceFallbackCover(cbzBook.uuid, false)
        val restoredSync = pipeline.syncActiveBook(
            storageAccessor = storage,
            book = cbzBook,
            config = config,
            profile = testProfile,
            skipIfAlreadyInSync = false,
            triggerSource = "Manual Cover Override"
        ) as ScreensaverSyncOutcome.Success
        assertFalse(restoredSync.renderedMetadata.isFallback)
        assertEquals(140, restoredSync.renderedMetadata.originalWidth)
        assertTrue(prefs.loadSyncHistory().lastSyncedConfigFingerprint.orEmpty().endsWith("|page=2"))

        // 5. Readest safety guard: persisted force_fallback_<uuid> is ignored in sync and startup cache
        val readestBook = ActiveBook(
            uuid = "${ReaderSourceIds.READEST}:hash-1",
            title = "Readest Novel",
            authors = "Author",
            nativeAbsolutePath = "",
            lastAccessMillis = readestCover.lastModified(),
            extension = "epub",
            querySyntaxUsed = "Readest",
            sourceId = ReaderSourceIds.READEST,
            coverImagePath = readestCover.absolutePath
        )
        prefs.setReaderSourceEnabled(ReaderSourceIds.READEST, true)
        prefs.setForceFallbackCover(readestBook.uuid, true)

        val readestSync = pipeline.syncActiveBook(
            storageAccessor = storage,
            book = readestBook,
            config = config,
            profile = testProfile,
            skipIfAlreadyInSync = false,
            triggerSource = "Manual In-App"
        ) as ScreensaverSyncOutcome.Success
        assertFalse("Readest books must ignore force_fallback_<uuid>", readestSync.renderedMetadata.isFallback)
        assertEquals("PNG", readestSync.renderedMetadata.sourceFormat)
        assertFalse(prefs.loadSyncHistory().lastSyncedConfigFingerprint.orEmpty().contains("|forceFb=1"))

        val readestPreview = pipeline.renderForPreview(storage, readestBook, config, testProfile)
        pipeline.awaitPendingPreviewCacheWrites()
        assertFalse(readestPreview.isFallback)
        assertNotNull(
            "Readest startup cache must not be rejected by force_fallback_<uuid>",
            pipeline.loadLastCachedPreviewForStartup(storage, config, testProfile)
        )
    }
}
