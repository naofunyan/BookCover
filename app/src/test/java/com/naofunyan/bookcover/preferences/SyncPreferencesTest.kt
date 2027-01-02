package com.naofunyan.bookcover.preferences

import android.app.Application
import android.content.Context
import androidx.core.content.edit
import androidx.test.core.app.ApplicationProvider
import com.naofunyan.bookcover.data.ReaderSourceIds
import com.naofunyan.bookcover.telemetry.BatterySessionMonitor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class SyncPreferencesTest {

    private lateinit var context: Context
    private lateinit var prefs: SyncPreferences

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences(SyncPreferences.PREFS_NAME, Context.MODE_PRIVATE)
            .edit(commit = true) { clear() }
        prefs = SyncPreferences(context)
        prefs.getWallpaperFile().delete()
    }

    @Test
    fun freshInstall_hasExpectedDefaults() {
        assertTrue(prefs.isAppEnabled)
        assertFalse(prefs.isAutoSyncEnabled)
        assertFalse(prefs.isNaviBallQuickSyncEnabled)
        assertFalse(prefs.hasCompletedOnboarding)
        assertFalse(prefs.isBatteryMonitorEnabled)
        assertFalse(prefs.isCrashReportingEnabled)
        assertEquals(1.0f, prefs.appUiScale, 0.0001f)
        assertEquals("EN", prefs.selectedLanguageCode)
        assertNull(prefs.getCachedPanelDimensions())

        val config = prefs.loadConfig()
        assertEquals(ScaleMode.FIT_CENTER, config.scaleMode)
        assertEquals(MarginColor.AUTO, config.marginColor)
        assertEquals(CanvasOrientation.AUTO, config.canvasOrientation)
        assertEquals(ScaleMode.FIT_CENTER, config.fallbackScaleMode)
        assertEquals(MarginColor.AUTO, config.fallbackMarginColor)
        assertEquals(MarginColor.WHITE, config.effectiveTypographicMarginColor())
        assertEquals(CanvasOrientation.AUTO, config.fallbackCanvasOrientation)
        assertEquals(FallbackMode.TYPOGRAPHIC_COVER, config.fallbackMode)
        assertEquals(TypographicStyle.CLASSIC, config.typographicStyle)
        assertTrue(config.einkEnhancementEnabled)
        assertFalse(config.hasCustomWallpaper)
        assertEquals(0L, config.customWallpaperRevision)
        assertFalse(config.showProgressOverlay)
        assertEquals(ProgressOverlayStyle.EDGE_BAR, config.progressOverlayStyle)
        assertEquals(ProgressFormat.PERCENT, config.progressFormat)
    }

    @Test
    fun freshInstallMarginAuto_persistsAcrossOnboardingInitialSync_andExistingUpgraderDefaultsToWhite() {
        // Fresh install resolves AUTO and persists KEY_MARGIN_COLOR immediately
        val initial = prefs.loadConfig()
        assertEquals(MarginColor.AUTO, initial.marginColor)
        assertEquals(MarginColor.WHITE, initial.effectiveTypographicMarginColor())

        // Simulate Onboarding Step 2 initial sync writing lastSyncedTimestampMillis > 0
        prefs.recordSuccessfulSync(
            uuid = "onboarding-book",
            title = "Welcome",
            cacheKey = "key-1",
            timestampMillis = 1_700_000_000_000L,
            writeMethod = "MediaStore",
            mediaUri = null
        )
        assertEquals(MarginColor.AUTO, prefs.loadConfig().marginColor)

        // Simulate v1.1.0 upgrader: completed onboarding OR synced previously without KEY_MARGIN_COLOR
        val raw = context.getSharedPreferences(SyncPreferences.PREFS_NAME, Context.MODE_PRIVATE)
        raw.edit(commit = true) {
            clear()
            putBoolean("has_completed_onboarding", true)
        }
        assertEquals(MarginColor.WHITE, prefs.loadConfig().marginColor)

        raw.edit(commit = true) {
            clear()
            putLong("last_synced_timestamp", 1_700_000_000_000L)
        }
        assertEquals(MarginColor.WHITE, prefs.loadConfig().marginColor)
    }

    @Test
    fun corruptEnumStringsInSharedPreferences_fallbackSafelyWithoutThrowing() {
        val raw = context.getSharedPreferences(SyncPreferences.PREFS_NAME, Context.MODE_PRIVATE)
        raw.edit(commit = true) {
            putString(SyncPreferences.KEY_SCALE_MODE, "BOGUS_SCALE")
            putString(SyncPreferences.KEY_MARGIN_COLOR, "PURPLE_HAZE")
            putString(SyncPreferences.KEY_CANVAS_ORIENTATION, "DIAGONAL")
            putString(SyncPreferences.KEY_FALLBACK_SCALE_MODE, "INVALID")
            putString(SyncPreferences.KEY_FALLBACK_MARGIN_COLOR, "NEON")
            putString(SyncPreferences.KEY_FALLBACK_CANVAS_ORIENTATION, "SIDEWAYS")
            putString(SyncPreferences.KEY_FALLBACK_MODE, "UNKNOWN_FALLBACK")
            putString(SyncPreferences.KEY_TYPOGRAPHIC_STYLE, "NON_EXISTENT_TYPO")
            putString(SyncPreferences.KEY_PROGRESS_OVERLAY_STYLE, "NON_EXISTENT_STYLE")
            putString(SyncPreferences.KEY_PROGRESS_FORMAT, "ROMAN_NUMERALS")
            // Valid enum constant, but disallowed for EDGE_BAR (only TOP/BOTTOM/LEFT/RIGHT allowed)
            putString("${SyncPreferences.KEY_PROGRESS_POS_PREFIX}EDGE_BAR", ProgressOverlayPosition.MID_LEFT.name)
            putString("${SyncPreferences.KEY_PROGRESS_POS_PREFIX}BOOKMARK", "CORRUPT_POS")
        }

        val config = prefs.loadConfig()
        assertEquals(ScaleMode.FIT_CENTER, config.scaleMode)
        assertEquals(MarginColor.AUTO, config.marginColor)
        assertEquals(CanvasOrientation.AUTO, config.canvasOrientation)
        assertEquals(ScaleMode.FIT_CENTER, config.fallbackScaleMode)
        assertEquals(MarginColor.AUTO, config.fallbackMarginColor)
        assertEquals(MarginColor.WHITE, config.effectiveTypographicMarginColor())
        assertEquals(CanvasOrientation.AUTO, config.fallbackCanvasOrientation)
        assertEquals(FallbackMode.TYPOGRAPHIC_COVER, config.fallbackMode)
        assertEquals(TypographicStyle.CLASSIC, config.typographicStyle)
        assertEquals(ProgressOverlayStyle.EDGE_BAR, config.progressOverlayStyle)
        assertEquals(ProgressFormat.PERCENT, config.progressFormat)
        assertEquals(ProgressOverlayPosition.BOTTOM, config.effectiveProgressPosition(ProgressOverlayStyle.EDGE_BAR))
        assertEquals(ProgressOverlayPosition.TOP_RIGHT, config.effectiveProgressPosition(ProgressOverlayStyle.BOOKMARK))
    }

    @Test
    fun fallbackFraming_defaultsScaleToFitCenterAndInheritsMarginColorUntilExplicitlySet() {
        prefs.setScaleMode(ScaleMode.CENTER_CROP)
        prefs.setMarginColor(MarginColor.BLACK)
        prefs.setCanvasOrientation(CanvasOrientation.LANDSCAPE)

        val inherited = prefs.loadConfig()
        assertEquals(ScaleMode.CENTER_CROP, inherited.scaleMode)
        assertEquals(MarginColor.BLACK, inherited.marginColor)
        assertEquals(CanvasOrientation.LANDSCAPE, inherited.canvasOrientation)
        assertEquals(ScaleMode.FIT_CENTER, inherited.fallbackScaleMode)
        assertEquals(MarginColor.BLACK, inherited.fallbackMarginColor)
        assertEquals(CanvasOrientation.LANDSCAPE, inherited.fallbackCanvasOrientation)

        // Once explicitly configured, fallback framing stays independent from cover framing
        prefs.setFallbackScaleMode(ScaleMode.CENTER_CROP)
        prefs.setFallbackMarginColor(MarginColor.WHITE)
        prefs.setFallbackCanvasOrientation(CanvasOrientation.PORTRAIT)
        prefs.setScaleMode(ScaleMode.FIT_CENTER)
        prefs.setMarginColor(MarginColor.BLACK)
        prefs.setCanvasOrientation(CanvasOrientation.AUTO)

        val independent = prefs.loadConfig()
        assertEquals(ScaleMode.FIT_CENTER, independent.scaleMode)
        assertEquals(MarginColor.BLACK, independent.marginColor)
        assertEquals(CanvasOrientation.AUTO, independent.canvasOrientation)
        assertEquals(ScaleMode.CENTER_CROP, independent.fallbackScaleMode)
        assertEquals(MarginColor.WHITE, independent.fallbackMarginColor)
        assertEquals(CanvasOrientation.PORTRAIT, independent.fallbackCanvasOrientation)
    }

    @Test
    fun cropOffsets_handlePerBookGlobalDefaultWallpaperAndClamping() {
        assertEquals(0.5f to 0.5f, prefs.getDefaultCropOffset())
        assertEquals(0.5f to 0.5f, prefs.getCropOffset("book-1"))

        // Global default clamping
        prefs.setDefaultCropOffset(-0.4f, 1.8f)
        assertEquals(0f to 1f, prefs.getDefaultCropOffset())
        assertEquals(0f to 1f, prefs.getCropOffset("unseen-book"))

        // Per-book update with updateDefault = true
        prefs.setCropOffset("book-1", 0.25f, 0.75f, updateDefault = true)
        assertEquals(0.25f to 0.75f, prefs.getCropOffset("book-1"))
        assertEquals(0.25f to 0.75f, prefs.getDefaultCropOffset())
        assertEquals(0.25f to 0.75f, prefs.getCropOffset("book-2"))

        // Per-book update with updateDefault = false does not disturb default or other books
        prefs.setCropOffset("book-2", 0.9f, -0.2f, updateDefault = false)
        assertEquals(0.9f to 0f, prefs.getCropOffset("book-2"))
        assertEquals(0.25f to 0.75f, prefs.getDefaultCropOffset())
        assertEquals(0.25f to 0.75f, prefs.getCropOffset("book-1"))

        // Wallpaper crop offset stays completely separate
        assertEquals(0.5f to 0.5f, prefs.getWallpaperCropOffset())
        prefs.setWallpaperCropOffset(1.5f, 0.2f)
        assertEquals(1f to 0.2f, prefs.getWallpaperCropOffset())
        assertEquals(0.25f to 0.75f, prefs.getDefaultCropOffset())
    }

    @Test
    fun rotationDegrees_isIndependentPerBookAndWallpaperAndNormalized() {
        assertEquals(0, prefs.getRotationDegrees("book-1"))
        assertEquals(0, prefs.getWallpaperRotationDegrees())

        prefs.setRotationDegrees("book-1", 90)
        assertEquals(90, prefs.getRotationDegrees("book-1"))
        assertEquals(0, prefs.getRotationDegrees("book-2"))

        prefs.setRotationDegrees("book-1", -90)
        assertEquals(270, prefs.getRotationDegrees("book-1"))

        prefs.setWallpaperRotationDegrees(180)
        assertEquals(180, prefs.getWallpaperRotationDegrees())
        assertEquals(270, prefs.getRotationDegrees("book-1"))

        // Saving a new custom wallpaper resets wallpaper rotation to 0
        assertTrue(prefs.saveCustomWallpaper(ByteArrayInputStream(byteArrayOf(1, 2, 3))))
        assertEquals(0, prefs.getWallpaperRotationDegrees())
    }

    @Test
    fun sideButtonAction_defaultsToScrollPageAndPersistsAllOptions() {
        assertEquals(SideButtonAction.SCROLL_PAGE, prefs.sideButtonAction)

        for (action in SideButtonAction.entries) {
            prefs.sideButtonAction = action
            assertEquals(action, prefs.sideButtonAction)
        }
    }

    @Test
    fun customWallpaper_atomicSaveIncrementsRevisionResetsCropAndRemovesCleanly() {
        prefs.setWallpaperCropOffset(0.1f, 0.9f)

        // Empty stream fails without enabling custom wallpaper
        assertFalse(prefs.saveCustomWallpaper(ByteArrayInputStream(ByteArray(0))))
        assertFalse(prefs.loadConfig().hasCustomWallpaper)

        // First valid save
        val payload1 = byteArrayOf(1, 2, 3, 4, 5)
        assertTrue(prefs.saveCustomWallpaper(ByteArrayInputStream(payload1)))
        val config1 = prefs.loadConfig()
        assertTrue(config1.hasCustomWallpaper)
        assertEquals(1L, config1.customWallpaperRevision)
        assertEquals(0.5f to 0.5f, prefs.getWallpaperCropOffset())
        assertTrue(prefs.getWallpaperFile().exists())
        assertEquals(payload1.size.toLong(), prefs.getWallpaperFile().length())

        // Second valid save increments revision and resets wallpaper crop again
        prefs.setWallpaperCropOffset(0.8f, 0.3f)
        val payload2 = byteArrayOf(9, 8, 7, 6, 5, 4, 3)
        assertTrue(prefs.saveCustomWallpaper(ByteArrayInputStream(payload2)))
        val config2 = prefs.loadConfig()
        assertEquals(2L, config2.customWallpaperRevision)
        assertEquals(0.5f to 0.5f, prefs.getWallpaperCropOffset())
        assertEquals(payload2.size.toLong(), prefs.getWallpaperFile().length())

        // Removal deletes file and clears flag
        assertTrue(prefs.removeCustomWallpaper())
        assertFalse(prefs.getWallpaperFile().exists())
        val config3 = prefs.loadConfig()
        assertFalse(config3.hasCustomWallpaper)
        assertEquals(0L, config3.customWallpaperRevision)
    }

    @Test
    fun consumeResumeSettingsOnLaunch_isOneShot() {
        assertFalse(prefs.consumeResumeSettingsOnLaunch())
        prefs.resumeSettingsOnLaunch = true
        assertTrue(prefs.consumeResumeSettingsOnLaunch())
        assertFalse(prefs.consumeResumeSettingsOnLaunch())
    }

    @Test
    fun recordSuccessfulSync_andLoadSyncHistory_roundTripsIncludingNullableProgressSignature() {
        prefs.recordSuccessfulSync(
            uuid = "uuid-alpha",
            title = "Dune",
            cacheKey = "sha256-key-1",
            timestampMillis = 1_700_000_000_000L,
            writeMethod = "MediaStore",
            mediaUri = "content://media/external/images/media/42",
            progressSignature = "CORNER_PILL:BOTTOM_RIGHT:PERCENT:42%:42",
            configFingerprint = "fp-1",
            sidecarCoverPath = "/storage/emulated/0/Books/Dune.jpg",
            sidecarFileLastModified = 123456L,
            sidecarFileSize = 98765L
        )

        val record1 = prefs.loadSyncHistory()
        assertEquals("uuid-alpha", record1.lastSyncedBookUuid)
        assertEquals("Dune", record1.lastSyncedBookTitle)
        assertEquals("sha256-key-1", record1.lastSyncedCacheKey)
        assertEquals(1_700_000_000_000L, record1.lastSyncedTimestampMillis)
        assertEquals("MediaStore", record1.lastSyncedWriteMethod)
        assertEquals("content://media/external/images/media/42", record1.lastSyncedMediaUri)
        assertEquals("CORNER_PILL:BOTTOM_RIGHT:PERCENT:42%:42", record1.lastSyncedProgressSignature)
        assertEquals("fp-1", record1.lastSyncedConfigFingerprint)
        assertEquals("/storage/emulated/0/Books/Dune.jpg", record1.lastSyncedSidecarPath)
        assertEquals(123456L, record1.lastSyncedSidecarLastModified)
        assertEquals(98765L, record1.lastSyncedSidecarSize)

        // Recording a subsequent sync with null progressSignature/sidecar removes stale fields
        prefs.recordSuccessfulSync(
            uuid = "uuid-beta",
            title = "Foundation",
            cacheKey = "sha256-key-2",
            timestampMillis = 1_700_000_005_000L,
            writeMethod = "Direct",
            mediaUri = null,
            progressSignature = null,
            configFingerprint = null,
            sidecarCoverPath = null
        )

        val record2 = prefs.loadSyncHistory()
        assertEquals("uuid-beta", record2.lastSyncedBookUuid)
        assertEquals("Foundation", record2.lastSyncedBookTitle)
        assertNull(record2.lastSyncedMediaUri)
        assertNull(record2.lastSyncedProgressSignature)
        assertNull(record2.lastSyncedConfigFingerprint)
        assertNull(record2.lastSyncedSidecarPath)
        assertEquals(0L, record2.lastSyncedSidecarLastModified)
        assertEquals(0L, record2.lastSyncedSidecarSize)

        prefs.isEinkEnhancementEnabled = false
        assertFalse(prefs.isEinkEnhancementEnabled)
        assertFalse(prefs.loadConfig().einkEnhancementEnabled)
    }

    @Test
    fun progressPositionAndPanelDimensions_enforceValidationRules() {
        prefs.setProgressOverlayPosition(ProgressOverlayStyle.BOOKMARK, ProgressOverlayPosition.BOTTOM_LEFT)
        assertEquals(
            ProgressOverlayPosition.TOP_RIGHT,
            prefs.loadConfig().effectiveProgressPosition(ProgressOverlayStyle.BOOKMARK)
        )

        prefs.setProgressOverlayPosition(ProgressOverlayStyle.BOOKMARK, ProgressOverlayPosition.TOP_LEFT)
        assertEquals(
            ProgressOverlayPosition.TOP_LEFT,
            prefs.loadConfig().effectiveProgressPosition(ProgressOverlayStyle.BOOKMARK)
        )

        prefs.setCachedPanelDimensions(0, 1680)
        assertNull(prefs.getCachedPanelDimensions())
        prefs.setCachedPanelDimensions(1264, 1680)
        assertEquals(1264 to 1680, prefs.getCachedPanelDimensions())

        prefs.appUiScale = 1.21f
        assertEquals(1.25f, prefs.appUiScale, 0.0001f)
    }

    @Test
    fun batteryMonitor_shortCircuitsWhenDisabledAndRecordsWhenEnabled() {
        val stateFile = File(context.filesDir, "battery_monitor_state.txt")
        stateFile.delete()
        assertFalse(prefs.isBatteryMonitorEnabled)

        // Default OFF => zero disk writes / zero file locking
        BatterySessionMonitor.syncPowerState(context)
        BatterySessionMonitor.recordSyncExecution(
            context = context,
            elapsedMs = 42L,
            cpuDeltaMs = 5L,
            isSkipped = false
        )
        assertFalse(
            "BatterySessionMonitor must not write state when monitoring is OFF",
            stateFile.exists()
        )

        // Opt-in ON => persists monitor state cleanly
        prefs.isBatteryMonitorEnabled = true
        BatterySessionMonitor.syncPowerState(context)
        assertTrue(
            "BatterySessionMonitor should write state once opted in",
            stateFile.exists()
        )
        BatterySessionMonitor.resetAll(context)
    }

    @Test
    fun updateCheckCacheAndThrottle_roundTripsAndRespects24HourWindow() {
        val t0 = 1_700_000_000_000L
        assertTrue(prefs.shouldAutoCheckForUpdates(nowMillis = t0))
        assertNull(prefs.loadCachedUpdateRelease())

        val release = com.naofunyan.bookcover.updates.GithubReleaseInfo(
            tagName = "v1.2.0",
            releaseUrl = "https://github.com/naofunyan/BookCover/releases/tag/v1.2.0",
            releaseNotes = "• Added updater",
            apkAssetName = "BookCover-v1.2.0-github.apk",
            apkDownloadUrl = "https://github.com/naofunyan/BookCover/releases/download/v1.2.0/BookCover-v1.2.0-github.apk",
            apkSizeBytes = 4_500_000L,
            checksumUrl = "https://github.com/naofunyan/BookCover/releases/download/v1.2.0/checksums-sha256.txt"
        )
        prefs.lastUpdateCheckMillis = t0
        prefs.lastUpdateCheckEtag = "W/\"etag-123\""
        prefs.saveCachedUpdateRelease(release)

        assertFalse(prefs.shouldAutoCheckForUpdates(nowMillis = t0 + 1_000L))
        assertTrue(
            prefs.shouldAutoCheckForUpdates(
                nowMillis = t0 + SyncPreferences.AUTO_UPDATE_CHECK_INTERVAL_MS
            )
        )
        assertEquals("W/\"etag-123\"", prefs.lastUpdateCheckEtag)
        assertEquals(release, prefs.loadCachedUpdateRelease())

        prefs.clearCachedUpdateRelease()
        assertNull(prefs.loadCachedUpdateRelease())
    }

    @Test
    fun readerSourcePreferences_defaultsAndCustomFolderPersistence() {
        assertTrue(prefs.isReaderSourceEnabled(ReaderSourceIds.NEOREADER))
        assertFalse(prefs.isReaderSourceEnabled(ReaderSourceIds.KOREADER))
        assertFalse(prefs.isReaderSourceEnabled(ReaderSourceIds.LIBRERA))
        assertFalse(prefs.isReaderSourceEnabled(ReaderSourceIds.READEST))
        assertFalse(prefs.isUsageAccessTieBreakerEnabled)

        prefs.setReaderSourceEnabled(ReaderSourceIds.READEST, true)
        assertTrue(prefs.isReaderSourceEnabled(ReaderSourceIds.READEST))
        prefs.setReaderCustomFolderPath(ReaderSourceIds.READEST, "/storage/emulated/0/Pictures/Readest")
        assertEquals(
            "/storage/emulated/0/Pictures/Readest",
            prefs.getReaderCustomFolderPath(ReaderSourceIds.READEST)
        )
        prefs.setReaderCustomFolderPath(ReaderSourceIds.READEST, null)
        assertNull(prefs.getReaderCustomFolderPath(ReaderSourceIds.READEST))

        prefs.setReaderSourceEnabled(ReaderSourceIds.KOREADER, true)
        prefs.setReaderSourceEnabled(ReaderSourceIds.NEOREADER, false)
        assertTrue(prefs.isReaderSourceEnabled(ReaderSourceIds.KOREADER))
        assertFalse(prefs.isReaderSourceEnabled(ReaderSourceIds.NEOREADER))

        assertNull(prefs.getReaderCustomFolderPath(ReaderSourceIds.KOREADER))
        prefs.setReaderCustomFolderPath(ReaderSourceIds.KOREADER, "/sdcard/custom/koreader")
        assertEquals("/sdcard/custom/koreader", prefs.getReaderCustomFolderPath(ReaderSourceIds.KOREADER))
        prefs.setReaderCustomFolderPath(ReaderSourceIds.KOREADER, "")
        assertNull(prefs.getReaderCustomFolderPath(ReaderSourceIds.KOREADER))

        prefs.isUsageAccessTieBreakerEnabled = true
        assertTrue(prefs.isUsageAccessTieBreakerEnabled)
    }

    @Test
    fun privacyModePreferences_persistAndHydrateInLoadConfig() {
        assertFalse(prefs.isPrivacyModeEnabled)
        assertFalse(prefs.isPrivacyTileAdded)
        assertFalse(prefs.loadConfig().privacyModeEnabled)

        prefs.isPrivacyModeEnabled = true
        prefs.isPrivacyTileAdded = true

        assertTrue(prefs.isPrivacyModeEnabled)
        assertTrue(prefs.isPrivacyTileAdded)
        assertTrue(prefs.loadConfig().privacyModeEnabled)

        prefs.isPrivacyModeEnabled = false
        assertFalse(prefs.loadConfig().privacyModeEnabled)
    }

    @Test
    fun ownerInfo_sanitizesAndRoundTripsWithCommit() {
        val defaultConfig = prefs.loadConfig()
        assertEquals("", defaultConfig.ownerInfoText)
        assertEquals(OwnerInfoPosition.BOTTOM, defaultConfig.ownerInfoPosition)
        assertFalse(defaultConfig.hasOwnerInfo)

        assertEquals(
            "If found: a@b.com",
            SyncPreferences.sanitizeOwnerInfoText("  If found:\n\t  a@b.com   ")
        )
        val overLimit = "x".repeat(SyncPreferences.MAX_OWNER_INFO_LENGTH + 20)
        assertEquals(SyncPreferences.MAX_OWNER_INFO_LENGTH, SyncPreferences.sanitizeOwnerInfoText(overLimit).length)
        val boundarySpace = "a".repeat(SyncPreferences.MAX_OWNER_INFO_LENGTH - 1) + "  b"
        assertEquals(
            "a".repeat(SyncPreferences.MAX_OWNER_INFO_LENGTH - 1),
            SyncPreferences.sanitizeOwnerInfoText(boundarySpace)
        )

        prefs.setOwnerInfo("If found:\n  alex@example.com", OwnerInfoPosition.TOP)
        val saved = prefs.loadConfig()
        assertTrue(saved.hasOwnerInfo)
        assertEquals("If found: alex@example.com", saved.ownerInfoText)
        assertEquals(OwnerInfoPosition.TOP, saved.ownerInfoPosition)

        prefs.setOwnerInfo("   \n\t  ", OwnerInfoPosition.BOTTOM)
        val cleared = prefs.loadConfig()
        assertFalse(cleared.hasOwnerInfo)
        assertEquals("", cleared.ownerInfoText)
        assertEquals(OwnerInfoPosition.BOTTOM, cleared.ownerInfoPosition)
    }

    @Test
    fun observedForegroundReader_roundTripsGuardsInvalidAndClears() {
        assertNull(prefs.loadObservedForegroundReader())

        prefs.recordObservedForegroundReader("", 1_000L, synchronous = true)
        assertNull(prefs.loadObservedForegroundReader())

        prefs.recordObservedForegroundReader("com.bilingify.readest", 0L, synchronous = true)
        assertNull(prefs.loadObservedForegroundReader())

        prefs.recordObservedForegroundReader("  com.bilingify.readest  ", 1_700_000_000_000L, synchronous = true)
        val loaded = prefs.loadObservedForegroundReader()
        assertEquals("com.bilingify.readest", loaded?.packageName)
        assertEquals(1_700_000_000_000L, loaded?.timestampMillis)

        prefs.clearObservedForegroundReader(synchronous = true)
        assertNull(prefs.loadObservedForegroundReader())
    }

    @Test
    fun typographicStyle_persistsAllValuesAndDefaultsToClassic() {
        assertEquals(TypographicStyle.CLASSIC, prefs.loadConfig().typographicStyle)

        for (style in listOf(
            TypographicStyle.SWISS_GRID,
            TypographicStyle.SPINE,
            TypographicStyle.POSTER,
            TypographicStyle.LITERARY,
            TypographicStyle.ART_DECO,
            TypographicStyle.OBI,
            TypographicStyle.CLASSIC
        )) {
            prefs.setTypographicStyle(style)
            assertEquals(style, prefs.loadConfig().typographicStyle)
        }

        // Invalid or future unknown enum value gracefully falls back to CLASSIC
        context.getSharedPreferences(SyncPreferences.PREFS_NAME, Context.MODE_PRIVATE)
            .edit(commit = true) { putString(SyncPreferences.KEY_TYPOGRAPHIC_STYLE, "UNKNOWN_FUTURE_STYLE") }
        assertEquals(TypographicStyle.CLASSIC, prefs.loadConfig().typographicStyle)
    }

    @Test
    fun coverPageIndexAndForceFallbackCover_defaultCleanPersistAndClearPerUuid() {
        assertNull(prefs.getCoverPageIndex("book-a"))
        assertFalse(prefs.isForceFallbackCover("book-a"))
        assertNull(prefs.getCoverPageIndex("book-b"))
        assertFalse(prefs.isForceFallbackCover("book-b"))

        // Round-trip 0..5 for book-a without affecting book-b
        for (page in 0 until SyncPreferences.MAX_PICKABLE_COVER_PAGES) {
            prefs.setCoverPageIndex("book-a", page)
            assertEquals(page, prefs.getCoverPageIndex("book-a"))
            assertNull(prefs.getCoverPageIndex("book-b"))
        }

        // Toggle forceFallback for book-a; preserves coverPageIndex and leaves book-b untouched
        prefs.setForceFallbackCover("book-a", true)
        assertTrue(prefs.isForceFallbackCover("book-a"))
        assertFalse(prefs.isForceFallbackCover("book-b"))
        assertEquals(SyncPreferences.MAX_PICKABLE_COVER_PAGES - 1, prefs.getCoverPageIndex("book-a"))

        // Clearing forceFallback removes key cleanly and still preserves coverPageIndex
        prefs.setForceFallbackCover("book-a", false)
        assertFalse(prefs.isForceFallbackCover("book-a"))
        assertEquals(SyncPreferences.MAX_PICKABLE_COVER_PAGES - 1, prefs.getCoverPageIndex("book-a"))

        // Null and negative values remove coverPageIndex key cleanly
        prefs.setCoverPageIndex("book-a", null)
        assertNull(prefs.getCoverPageIndex("book-a"))
        prefs.setCoverPageIndex("book-a", 3)
        assertEquals(3, prefs.getCoverPageIndex("book-a"))
        prefs.setCoverPageIndex("book-a", -1)
        assertNull(prefs.getCoverPageIndex("book-a"))
    }
}
