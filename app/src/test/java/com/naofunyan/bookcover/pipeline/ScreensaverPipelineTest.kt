package com.naofunyan.bookcover.pipeline

import android.app.Application
import android.content.Context
import android.graphics.Color
import android.os.ParcelFileDescriptor
import androidx.core.content.edit
import androidx.test.core.app.ApplicationProvider
import com.naofunyan.bookcover.data.ActiveBook
import com.naofunyan.bookcover.data.NeoReaderRepository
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
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
}
