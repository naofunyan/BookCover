package com.naofunyan.bookcover.pipeline

import com.naofunyan.bookcover.data.ReadingProgress
import com.naofunyan.bookcover.preferences.CanvasOrientation
import com.naofunyan.bookcover.preferences.FallbackMode
import com.naofunyan.bookcover.preferences.MarginColor
import com.naofunyan.bookcover.preferences.OwnerInfoPosition
import com.naofunyan.bookcover.preferences.ProgressFormat
import com.naofunyan.bookcover.preferences.ProgressOverlayPosition
import com.naofunyan.bookcover.preferences.ProgressOverlayStyle
import com.naofunyan.bookcover.preferences.RenderConfig
import com.naofunyan.bookcover.preferences.ScaleMode
import com.naofunyan.bookcover.preferences.TypographicStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ScreensaverPipelineCacheKeyTest {

    @Test
    fun testCacheKeyConsistencyAndSensitivity() {
        val key1 = ScreensaverPipeline.computeCacheKey(
            uuid = "uuid-1234",
            filePath = "/storage/emulated/0/Books/novel.epub",
            fileLastModified = 1700000000000L,
            fileSize = 1048576L,
            scaleMode = ScaleMode.FIT_CENTER,
            marginColor = MarginColor.WHITE,
            fallbackMode = FallbackMode.TYPOGRAPHIC_COVER,
            customWallpaperModified = 0L,
            panelWidth = 1264,
            panelHeight = 1680,
            forceFallback = false
        )

        val key2 = ScreensaverPipeline.computeCacheKey(
            uuid = "uuid-1234",
            filePath = "/storage/emulated/0/Books/novel.epub",
            fileLastModified = 1700000000000L,
            fileSize = 1048576L,
            scaleMode = ScaleMode.FIT_CENTER,
            marginColor = MarginColor.WHITE,
            fallbackMode = FallbackMode.TYPOGRAPHIC_COVER,
            customWallpaperModified = 0L,
            panelWidth = 1264,
            panelHeight = 1680,
            forceFallback = false
        )

        // Idempotent and 64-character SHA-256
        assertEquals(key1, key2)
        assertEquals(64, key1.length)

        // Sensitive to scale mode
        val keyScaleCrop = ScreensaverPipeline.computeCacheKey(
            uuid = "uuid-1234",
            filePath = "/storage/emulated/0/Books/novel.epub",
            fileLastModified = 1700000000000L,
            fileSize = 1048576L,
            scaleMode = ScaleMode.CENTER_CROP,
            marginColor = MarginColor.WHITE,
            fallbackMode = FallbackMode.TYPOGRAPHIC_COVER,
            customWallpaperModified = 0L,
            panelWidth = 1264,
            panelHeight = 1680,
            forceFallback = false
        )
        assertNotEquals(key1, keyScaleCrop)

        // Sensitive to margin color
        val keyBlackMargin = ScreensaverPipeline.computeCacheKey(
            uuid = "uuid-1234",
            filePath = "/storage/emulated/0/Books/novel.epub",
            fileLastModified = 1700000000000L,
            fileSize = 1048576L,
            scaleMode = ScaleMode.FIT_CENTER,
            marginColor = MarginColor.BLACK,
            fallbackMode = FallbackMode.TYPOGRAPHIC_COVER,
            customWallpaperModified = 0L,
            panelWidth = 1264,
            panelHeight = 1680,
            forceFallback = false
        )
        assertNotEquals(key1, keyBlackMargin)

        // Sensitive to forceFallback
        val keyForceFallback = ScreensaverPipeline.computeCacheKey(
            uuid = "uuid-1234",
            filePath = "/storage/emulated/0/Books/novel.epub",
            fileLastModified = 1700000000000L,
            fileSize = 1048576L,
            scaleMode = ScaleMode.FIT_CENTER,
            marginColor = MarginColor.WHITE,
            fallbackMode = FallbackMode.TYPOGRAPHIC_COVER,
            customWallpaperModified = 0L,
            panelWidth = 1264,
            panelHeight = 1680,
            forceFallback = true
        )
        assertNotEquals(key1, keyForceFallback)

        // Sensitive to cropOffset
        val keyCropTop = ScreensaverPipeline.computeCacheKey(
            uuid = "uuid-1234",
            filePath = "/storage/emulated/0/Books/novel.epub",
            fileLastModified = 1700000000000L,
            fileSize = 1048576L,
            scaleMode = ScaleMode.CENTER_CROP,
            marginColor = MarginColor.WHITE,
            fallbackMode = FallbackMode.TYPOGRAPHIC_COVER,
            customWallpaperModified = 0L,
            panelWidth = 1264,
            panelHeight = 1680,
            forceFallback = false,
            cropOffsetX = 0.5f,
            cropOffsetY = 0.0f
        )
        val keyCropBottom = ScreensaverPipeline.computeCacheKey(
            uuid = "uuid-1234",
            filePath = "/storage/emulated/0/Books/novel.epub",
            fileLastModified = 1700000000000L,
            fileSize = 1048576L,
            scaleMode = ScaleMode.CENTER_CROP,
            marginColor = MarginColor.WHITE,
            fallbackMode = FallbackMode.TYPOGRAPHIC_COVER,
            customWallpaperModified = 0L,
            panelWidth = 1264,
            panelHeight = 1680,
            forceFallback = false,
            cropOffsetX = 0.5f,
            cropOffsetY = 1.0f
        )
        assertNotEquals(keyCropTop, keyCropBottom)

        // Sensitive to independent fallback framing (fallbackScaleMode & fallbackMarginColor)
        val keyFallbackFill = ScreensaverPipeline.computeCacheKey(
            uuid = "uuid-1234",
            filePath = "/storage/emulated/0/Books/novel.epub",
            fileLastModified = 1700000000000L,
            fileSize = 1048576L,
            scaleMode = ScaleMode.FIT_CENTER,
            marginColor = MarginColor.WHITE,
            fallbackMode = FallbackMode.CUSTOM_WALLPAPER,
            customWallpaperModified = 5000L,
            panelWidth = 1264,
            panelHeight = 1680,
            forceFallback = true,
            fallbackScaleMode = ScaleMode.CENTER_CROP,
            fallbackMarginColor = MarginColor.WHITE
        )
        val keyFallbackFit = ScreensaverPipeline.computeCacheKey(
            uuid = "uuid-1234",
            filePath = "/storage/emulated/0/Books/novel.epub",
            fileLastModified = 1700000000000L,
            fileSize = 1048576L,
            scaleMode = ScaleMode.FIT_CENTER,
            marginColor = MarginColor.WHITE,
            fallbackMode = FallbackMode.CUSTOM_WALLPAPER,
            customWallpaperModified = 5000L,
            panelWidth = 1264,
            panelHeight = 1680,
            forceFallback = true,
            fallbackScaleMode = ScaleMode.FIT_CENTER,
            fallbackMarginColor = MarginColor.WHITE
        )
        val keyFallbackBlack = ScreensaverPipeline.computeCacheKey(
            uuid = "uuid-1234",
            filePath = "/storage/emulated/0/Books/novel.epub",
            fileLastModified = 1700000000000L,
            fileSize = 1048576L,
            scaleMode = ScaleMode.FIT_CENTER,
            marginColor = MarginColor.WHITE,
            fallbackMode = FallbackMode.CUSTOM_WALLPAPER,
            customWallpaperModified = 5000L,
            panelWidth = 1264,
            panelHeight = 1680,
            forceFallback = true,
            fallbackScaleMode = ScaleMode.FIT_CENTER,
            fallbackMarginColor = MarginColor.BLACK
        )
        assertNotEquals(keyFallbackFill, keyFallbackFit)
        assertNotEquals(keyFallbackFit, keyFallbackBlack)

        // Sensitive to reading progress overlay toggle, style, format, and value
        val progress = ReadingProgress(currentPage = 93, totalPages = 539, percentage = 17)
        val sigPercent = ScreensaverPipeline.computeProgressSignature(
            progress,
            RenderConfig(
                showProgressOverlay = true,
                progressOverlayStyle = ProgressOverlayStyle.CORNER_PILL,
                progressFormat = ProgressFormat.PERCENT
            )
        )
        val sigPage = ScreensaverPipeline.computeProgressSignature(
            progress,
            RenderConfig(
                showProgressOverlay = true,
                progressOverlayStyle = ProgressOverlayStyle.CORNER_PILL,
                progressFormat = ProgressFormat.PAGE
            )
        )
        val keyOverlayPercent = ScreensaverPipeline.computeCacheKey(
            uuid = "uuid-1234",
            filePath = "/storage/emulated/0/Books/novel.epub",
            fileLastModified = 1700000000000L,
            fileSize = 1048576L,
            scaleMode = ScaleMode.FIT_CENTER,
            marginColor = MarginColor.WHITE,
            fallbackMode = FallbackMode.TYPOGRAPHIC_COVER,
            customWallpaperModified = 0L,
            panelWidth = 1264,
            panelHeight = 1680,
            forceFallback = false,
            progressSignature = sigPercent
        )
        val keyOverlayPage = ScreensaverPipeline.computeCacheKey(
            uuid = "uuid-1234",
            filePath = "/storage/emulated/0/Books/novel.epub",
            fileLastModified = 1700000000000L,
            fileSize = 1048576L,
            scaleMode = ScaleMode.FIT_CENTER,
            marginColor = MarginColor.WHITE,
            fallbackMode = FallbackMode.TYPOGRAPHIC_COVER,
            customWallpaperModified = 0L,
            panelWidth = 1264,
            panelHeight = 1680,
            forceFallback = false,
            progressSignature = sigPage
        )
        assertNotEquals(key1, keyOverlayPercent)
        assertNotEquals(keyOverlayPercent, keyOverlayPage)
    }

    @Test
    fun testProgressPositionOptionsAndSignatureSensitivity() {
        val progress = ReadingProgress(currentPage = 93, totalPages = 539, percentage = 17)

        val sigBarBottom = ScreensaverPipeline.computeProgressSignature(
            progress,
            RenderConfig(
                showProgressOverlay = true,
                progressOverlayStyle = ProgressOverlayStyle.EDGE_BAR,
                progressPositions = mapOf(ProgressOverlayStyle.EDGE_BAR to ProgressOverlayPosition.BOTTOM)
            )
        )
        val sigBarTop = ScreensaverPipeline.computeProgressSignature(
            progress,
            RenderConfig(
                showProgressOverlay = true,
                progressOverlayStyle = ProgressOverlayStyle.EDGE_BAR,
                progressPositions = mapOf(ProgressOverlayStyle.EDGE_BAR to ProgressOverlayPosition.TOP)
            )
        )
        assertNotEquals(sigBarBottom, sigBarTop)

        val sigPillBotRight = ScreensaverPipeline.computeProgressSignature(
            progress,
            RenderConfig(
                showProgressOverlay = true,
                progressOverlayStyle = ProgressOverlayStyle.CORNER_PILL,
                progressPositions = mapOf(ProgressOverlayStyle.CORNER_PILL to ProgressOverlayPosition.BOTTOM_RIGHT)
            )
        )
        val sigPillMidLeft = ScreensaverPipeline.computeProgressSignature(
            progress,
            RenderConfig(
                showProgressOverlay = true,
                progressOverlayStyle = ProgressOverlayStyle.CORNER_PILL,
                progressPositions = mapOf(ProgressOverlayStyle.CORNER_PILL to ProgressOverlayPosition.MID_LEFT)
            )
        )
        assertNotEquals(sigPillBotRight, sigPillMidLeft)

        // Invalid position for style falls back cleanly to that style's default
        val invalidConfig = RenderConfig(
            showProgressOverlay = true,
            progressOverlayStyle = ProgressOverlayStyle.EDGE_BAR,
            progressPositions = mapOf(ProgressOverlayStyle.EDGE_BAR to ProgressOverlayPosition.BOTTOM_LEFT)
        )
        assertEquals(ProgressOverlayPosition.BOTTOM, invalidConfig.effectiveProgressPosition())
        assertEquals(6, ProgressOverlayPosition.optionsFor(ProgressOverlayStyle.CORNER_PILL).size)
    }

    @Test
    fun testCacheKeySensitivityToCustomWallpaperRevision() {
        val rev1 = ScreensaverPipeline.computeCacheKey(
            uuid = "uuid-wp",
            filePath = "/storage/emulated/0/Books/no_cover.epub",
            fileLastModified = 0L,
            fileSize = 0L,
            scaleMode = ScaleMode.FIT_CENTER,
            marginColor = MarginColor.WHITE,
            fallbackMode = FallbackMode.CUSTOM_WALLPAPER,
            customWallpaperModified = 1700000000000L,
            panelWidth = 1264,
            panelHeight = 1680,
            forceFallback = false,
            customWallpaperRevision = 1L
        )
        val rev2 = ScreensaverPipeline.computeCacheKey(
            uuid = "uuid-wp",
            filePath = "/storage/emulated/0/Books/no_cover.epub",
            fileLastModified = 0L,
            fileSize = 0L,
            scaleMode = ScaleMode.FIT_CENTER,
            marginColor = MarginColor.WHITE,
            fallbackMode = FallbackMode.CUSTOM_WALLPAPER,
            customWallpaperModified = 1700000000000L,
            panelWidth = 1264,
            panelHeight = 1680,
            forceFallback = false,
            customWallpaperRevision = 2L
        )
        assertNotEquals("Replacing custom wallpaper with identical mtime must bust cache via revision", rev1, rev2)
    }

    @Test
    fun testCacheKeySensitivityToRotationDegrees() {
        val rot0 = ScreensaverPipeline.computeCacheKey(
            uuid = "uuid-rot",
            filePath = "/storage/emulated/0/Books/artbook.pdf",
            fileLastModified = 1000L,
            fileSize = 2000L,
            scaleMode = ScaleMode.FIT_CENTER,
            marginColor = MarginColor.WHITE,
            fallbackMode = FallbackMode.TYPOGRAPHIC_COVER,
            customWallpaperModified = 0L,
            panelWidth = 1264,
            panelHeight = 1680,
            forceFallback = false,
            rotationDegrees = 0
        )
        val rot90 = ScreensaverPipeline.computeCacheKey(
            uuid = "uuid-rot",
            filePath = "/storage/emulated/0/Books/artbook.pdf",
            fileLastModified = 1000L,
            fileSize = 2000L,
            scaleMode = ScaleMode.FIT_CENTER,
            marginColor = MarginColor.WHITE,
            fallbackMode = FallbackMode.TYPOGRAPHIC_COVER,
            customWallpaperModified = 0L,
            panelWidth = 1264,
            panelHeight = 1680,
            forceFallback = false,
            rotationDegrees = 90
        )
        val rot360 = ScreensaverPipeline.computeCacheKey(
            uuid = "uuid-rot",
            filePath = "/storage/emulated/0/Books/artbook.pdf",
            fileLastModified = 1000L,
            fileSize = 2000L,
            scaleMode = ScaleMode.FIT_CENTER,
            marginColor = MarginColor.WHITE,
            fallbackMode = FallbackMode.TYPOGRAPHIC_COVER,
            customWallpaperModified = 0L,
            panelWidth = 1264,
            panelHeight = 1680,
            forceFallback = false,
            rotationDegrees = 360
        )
        assertNotEquals("90-degree rotation must produce a distinct cache key", rot0, rot90)
        assertEquals("360-degree rotation must normalize to 0-degree cache key", rot0, rot360)
    }

    @Test
    fun testCacheKeySensitivityToCanvasOrientation() {
        val autoKey = ScreensaverPipeline.computeCacheKey(
            uuid = "uuid-orient",
            filePath = "/storage/emulated/0/Books/artbook.pdf",
            fileLastModified = 1000L,
            fileSize = 2000L,
            scaleMode = ScaleMode.FIT_CENTER,
            marginColor = MarginColor.WHITE,
            fallbackMode = FallbackMode.TYPOGRAPHIC_COVER,
            customWallpaperModified = 0L,
            panelWidth = 1264,
            panelHeight = 1680,
            forceFallback = false,
            canvasOrientation = CanvasOrientation.AUTO
        )
        val portraitKey = ScreensaverPipeline.computeCacheKey(
            uuid = "uuid-orient",
            filePath = "/storage/emulated/0/Books/artbook.pdf",
            fileLastModified = 1000L,
            fileSize = 2000L,
            scaleMode = ScaleMode.FIT_CENTER,
            marginColor = MarginColor.WHITE,
            fallbackMode = FallbackMode.TYPOGRAPHIC_COVER,
            customWallpaperModified = 0L,
            panelWidth = 1264,
            panelHeight = 1680,
            forceFallback = false,
            canvasOrientation = CanvasOrientation.PORTRAIT
        )
        val landscapeKey = ScreensaverPipeline.computeCacheKey(
            uuid = "uuid-orient",
            filePath = "/storage/emulated/0/Books/artbook.pdf",
            fileLastModified = 1000L,
            fileSize = 2000L,
            scaleMode = ScaleMode.FIT_CENTER,
            marginColor = MarginColor.WHITE,
            fallbackMode = FallbackMode.TYPOGRAPHIC_COVER,
            customWallpaperModified = 0L,
            panelWidth = 1264,
            panelHeight = 1680,
            forceFallback = false,
            canvasOrientation = CanvasOrientation.LANDSCAPE
        )
        val fallbackLandscapeKey = ScreensaverPipeline.computeCacheKey(
            uuid = "uuid-orient",
            filePath = "/storage/emulated/0/Books/artbook.pdf",
            fileLastModified = 1000L,
            fileSize = 2000L,
            scaleMode = ScaleMode.FIT_CENTER,
            marginColor = MarginColor.WHITE,
            fallbackMode = FallbackMode.TYPOGRAPHIC_COVER,
            customWallpaperModified = 0L,
            panelWidth = 1264,
            panelHeight = 1680,
            forceFallback = false,
            canvasOrientation = CanvasOrientation.AUTO,
            fallbackCanvasOrientation = CanvasOrientation.LANDSCAPE
        )
        assertNotEquals(autoKey, portraitKey)
        assertNotEquals(autoKey, landscapeKey)
        assertNotEquals(portraitKey, landscapeKey)
        assertNotEquals(autoKey, fallbackLandscapeKey)
    }

    @Test
    fun testComputeProgressSignatureIgnoresUnrenderedFields() {
        val staleMetadataPercent = ReadingProgress(currentPage = 310, totalPages = 539, percentage = 56)
        val flushedMetadataPercent = ReadingProgress(currentPage = 310, totalPages = 539, percentage = 57)
        val nextPage = ReadingProgress(currentPage = 311, totalPages = 539, percentage = 57)

        for (style in listOf(
            ProgressOverlayStyle.CORNER_PILL,
            ProgressOverlayStyle.FOOTER,
            ProgressOverlayStyle.BOOKMARK
        )) {
            val pageConfig = RenderConfig(
                showProgressOverlay = true,
                progressOverlayStyle = style,
                progressFormat = ProgressFormat.PAGE
            )
            assertEquals(
                "PAGE signature for $style must ignore percentage changes when page is unchanged",
                ScreensaverPipeline.computeProgressSignature(staleMetadataPercent, pageConfig),
                ScreensaverPipeline.computeProgressSignature(flushedMetadataPercent, pageConfig)
            )
            assertNotEquals(
                "PAGE signature for $style must change when currentPage changes",
                ScreensaverPipeline.computeProgressSignature(flushedMetadataPercent, pageConfig),
                ScreensaverPipeline.computeProgressSignature(nextPage, pageConfig)
            )

            val percentConfig = pageConfig.copy(progressFormat = ProgressFormat.PERCENT)
            assertNotEquals(
                "PERCENT signature for $style must change when percentage changes",
                ScreensaverPipeline.computeProgressSignature(staleMetadataPercent, percentConfig),
                ScreensaverPipeline.computeProgressSignature(flushedMetadataPercent, percentConfig)
            )
        }

        val edgeBarConfig = RenderConfig(
            showProgressOverlay = true,
            progressOverlayStyle = ProgressOverlayStyle.EDGE_BAR
        )
        assertEquals(
            "EDGE_BAR signature must ignore percentage changes when page fraction is unchanged",
            ScreensaverPipeline.computeProgressSignature(staleMetadataPercent, edgeBarConfig),
            ScreensaverPipeline.computeProgressSignature(flushedMetadataPercent, edgeBarConfig)
        )
        assertNotEquals(
            "EDGE_BAR signature must change when currentPage changes",
            ScreensaverPipeline.computeProgressSignature(flushedMetadataPercent, edgeBarConfig),
            ScreensaverPipeline.computeProgressSignature(nextPage, edgeBarConfig)
        )
    }

    @Test
    fun testComputeCacheKey_includesCoverImagePathWithoutBreakingLegacyEmptyDefault() {
        val baseKey = ScreensaverPipeline.computeCacheKey(
            uuid = "uuid-cover",
            filePath = "/storage/emulated/0/Books/Series/ch1.cbz",
            fileLastModified = 1000L,
            fileSize = 2000L,
            scaleMode = ScaleMode.FIT_CENTER,
            marginColor = MarginColor.WHITE,
            fallbackMode = FallbackMode.TYPOGRAPHIC_COVER,
            customWallpaperModified = 0L,
            panelWidth = 1264,
            panelHeight = 1680,
            forceFallback = false
        )
        val explicitEmptyKey = ScreensaverPipeline.computeCacheKey(
            uuid = "uuid-cover",
            filePath = "/storage/emulated/0/Books/Series/ch1.cbz",
            fileLastModified = 1000L,
            fileSize = 2000L,
            scaleMode = ScaleMode.FIT_CENTER,
            marginColor = MarginColor.WHITE,
            fallbackMode = FallbackMode.TYPOGRAPHIC_COVER,
            customWallpaperModified = 0L,
            panelWidth = 1264,
            panelHeight = 1680,
            forceFallback = false,
            coverImagePath = ""
        )
        val withCoverKey = ScreensaverPipeline.computeCacheKey(
            uuid = "uuid-cover",
            filePath = "/storage/emulated/0/Books/Series/ch1.cbz",
            fileLastModified = 1000L,
            fileSize = 2000L,
            scaleMode = ScaleMode.FIT_CENTER,
            marginColor = MarginColor.WHITE,
            fallbackMode = FallbackMode.TYPOGRAPHIC_COVER,
            customWallpaperModified = 0L,
            panelWidth = 1264,
            panelHeight = 1680,
            forceFallback = false,
            coverImagePath = "/storage/emulated/0/Books/Series/cover.jpg"
        )
        assertEquals(baseKey, explicitEmptyKey)
        assertNotEquals(baseKey, withCoverKey)
    }

    @Test
    fun testComputeCacheKey_sensitiveToEinkEnhancementPanelAndSidecarStamp() {
        val base = ScreensaverPipeline.computeCacheKey(
            uuid = "uuid-v12",
            filePath = "/storage/emulated/0/Books/Dune.epub",
            fileLastModified = 1000L,
            fileSize = 2000L,
            scaleMode = ScaleMode.FIT_CENTER,
            marginColor = MarginColor.AUTO,
            fallbackMode = FallbackMode.TYPOGRAPHIC_COVER,
            customWallpaperModified = 0L,
            panelWidth = 1264,
            panelHeight = 1680,
            forceFallback = false,
            einkEnhancementEnabled = true,
            isColorEink = true
        )
        val bwPanel = ScreensaverPipeline.computeCacheKey(
            uuid = "uuid-v12",
            filePath = "/storage/emulated/0/Books/Dune.epub",
            fileLastModified = 1000L,
            fileSize = 2000L,
            scaleMode = ScaleMode.FIT_CENTER,
            marginColor = MarginColor.AUTO,
            fallbackMode = FallbackMode.TYPOGRAPHIC_COVER,
            customWallpaperModified = 0L,
            panelWidth = 1264,
            panelHeight = 1680,
            forceFallback = false,
            einkEnhancementEnabled = true,
            isColorEink = false
        )
        val disabled = ScreensaverPipeline.computeCacheKey(
            uuid = "uuid-v12",
            filePath = "/storage/emulated/0/Books/Dune.epub",
            fileLastModified = 1000L,
            fileSize = 2000L,
            scaleMode = ScaleMode.FIT_CENTER,
            marginColor = MarginColor.AUTO,
            fallbackMode = FallbackMode.TYPOGRAPHIC_COVER,
            customWallpaperModified = 0L,
            panelWidth = 1264,
            panelHeight = 1680,
            forceFallback = false,
            einkEnhancementEnabled = false,
            isColorEink = true
        )
        val withSidecar = ScreensaverPipeline.computeCacheKey(
            uuid = "uuid-v12",
            filePath = "/storage/emulated/0/Books/Dune.epub",
            fileLastModified = 1000L,
            fileSize = 2000L,
            scaleMode = ScaleMode.FIT_CENTER,
            marginColor = MarginColor.AUTO,
            fallbackMode = FallbackMode.TYPOGRAPHIC_COVER,
            customWallpaperModified = 0L,
            panelWidth = 1264,
            panelHeight = 1680,
            forceFallback = false,
            einkEnhancementEnabled = true,
            isColorEink = true,
            sidecarCoverPath = "/storage/emulated/0/Books/Dune.jpg",
            sidecarLastModified = 5000L,
            sidecarSize = 12345L
        )
        val editedSidecar = ScreensaverPipeline.computeCacheKey(
            uuid = "uuid-v12",
            filePath = "/storage/emulated/0/Books/Dune.epub",
            fileLastModified = 1000L,
            fileSize = 2000L,
            scaleMode = ScaleMode.FIT_CENTER,
            marginColor = MarginColor.AUTO,
            fallbackMode = FallbackMode.TYPOGRAPHIC_COVER,
            customWallpaperModified = 0L,
            panelWidth = 1264,
            panelHeight = 1680,
            forceFallback = false,
            einkEnhancementEnabled = true,
            isColorEink = true,
            sidecarCoverPath = "/storage/emulated/0/Books/Dune.jpg",
            sidecarLastModified = 6000L,
            sidecarSize = 12345L
        )

        assertNotEquals(base, bwPanel)
        assertNotEquals(base, disabled)
        assertNotEquals(base, withSidecar)
        assertNotEquals(withSidecar, editedSidecar)
    }

    @Test
    fun testPrivacyConfigFingerprintAndPrivacyCacheKey() {
        val offConfig = RenderConfig(privacyModeEnabled = false)
        val onConfig = RenderConfig(privacyModeEnabled = true)
        assertNotEquals(
            ScreensaverPipeline.computeRenderConfigFingerprint(offConfig, isColorEink = false),
            ScreensaverPipeline.computeRenderConfigFingerprint(onConfig, isColorEink = false)
        )

        val profile = com.naofunyan.bookcover.hardware.DeviceProfile(
            manufacturer = "ONYX",
            model = "GoColor7",
            device = "GoColor7",
            sdkInt = 33,
            androidRelease = "13",
            panelWidth = 1264,
            panelHeight = 1680,
            aspectRatio = "3:4",
            formFactorLabel = "7.0\" E-Ink",
            densityDpi = 300,
            isColorEink = true
        )
        val baseKey = ScreensaverPipeline.computePrivacyCacheKey(
            config = onConfig.copy(
                fallbackMode = FallbackMode.TYPOGRAPHIC_COVER,
                fallbackMarginColor = MarginColor.WHITE,
                fallbackCanvasOrientation = CanvasOrientation.AUTO
            ),
            customWallpaperModified = 0L,
            profile = profile
        )
        val einkToggledKey = ScreensaverPipeline.computePrivacyCacheKey(
            config = onConfig.copy(
                fallbackMode = FallbackMode.TYPOGRAPHIC_COVER,
                fallbackMarginColor = MarginColor.WHITE,
                fallbackCanvasOrientation = CanvasOrientation.AUTO,
                einkEnhancementEnabled = false
            ),
            customWallpaperModified = 0L,
            profile = profile
        )
        val darkKey = ScreensaverPipeline.computePrivacyCacheKey(
            config = onConfig.copy(
                fallbackMode = FallbackMode.TYPOGRAPHIC_COVER,
                fallbackMarginColor = MarginColor.BLACK,
                fallbackCanvasOrientation = CanvasOrientation.AUTO
            ),
            customWallpaperModified = 0L,
            profile = profile
        )
        val landscapeKey = ScreensaverPipeline.computePrivacyCacheKey(
            config = onConfig.copy(
                fallbackMode = FallbackMode.TYPOGRAPHIC_COVER,
                fallbackMarginColor = MarginColor.WHITE,
                fallbackCanvasOrientation = CanvasOrientation.LANDSCAPE
            ),
            customWallpaperModified = 0L,
            profile = profile
        )
        val wpConfig = onConfig.copy(
            fallbackMode = FallbackMode.CUSTOM_WALLPAPER,
            hasCustomWallpaper = true,
            customWallpaperRevision = 2L
        )
        val wpKeyBase = ScreensaverPipeline.computePrivacyCacheKey(
            config = wpConfig,
            customWallpaperModified = 1000L,
            profile = profile,
            cropOffsetX = 0.5f,
            cropOffsetY = 0.5f,
            rotationDegrees = 0
        )
        val wpKeyCropped = ScreensaverPipeline.computePrivacyCacheKey(
            config = wpConfig,
            customWallpaperModified = 1000L,
            profile = profile,
            cropOffsetX = 0.2f,
            cropOffsetY = 0.8f,
            rotationDegrees = 0
        )
        val wpKeyRotated = ScreensaverPipeline.computePrivacyCacheKey(
            config = wpConfig,
            customWallpaperModified = 1000L,
            profile = profile,
            cropOffsetX = 0.5f,
            cropOffsetY = 0.5f,
            rotationDegrees = 90
        )

        assertEquals(baseKey, einkToggledKey)
        assertNotEquals(baseKey, darkKey)
        assertNotEquals(baseKey, landscapeKey)
        assertNotEquals(baseKey, wpKeyBase)
        assertNotEquals(wpKeyBase, wpKeyCropped)
        assertNotEquals(wpKeyBase, wpKeyRotated)
    }

    @Test
    fun completeProgressSignature_distinguishesCompletionAndLocaleWithoutAffectingEdgeBar() {
        val almostDone = ReadingProgress(currentPage = 299, totalPages = 300, percentage = 100)
        val done = ReadingProgress(currentPage = 300, totalPages = 300, percentage = 100)

        val pillPercentCfg = RenderConfig(
            showProgressOverlay = true,
            progressOverlayStyle = ProgressOverlayStyle.CORNER_PILL,
            progressFormat = ProgressFormat.PERCENT
        )
        val pillPageCfg = pillPercentCfg.copy(progressFormat = ProgressFormat.PAGE)
        val edgeBarCfg = pillPercentCfg.copy(progressOverlayStyle = ProgressOverlayStyle.EDGE_BAR)

        val sigAlmost = ScreensaverPipeline.computeProgressSignature(almostDone, pillPercentCfg, "EN")
        val sigDoneEn = ScreensaverPipeline.computeProgressSignature(done, pillPercentCfg, "EN")
        val sigDoneVi = ScreensaverPipeline.computeProgressSignature(done, pillPercentCfg, "VI")
        val sigDonePageEn = ScreensaverPipeline.computeProgressSignature(done, pillPageCfg, "EN")

        assertNotEquals(sigAlmost, sigDoneEn)
        assertNotEquals(sigDoneEn, sigDoneVi)
        assertEquals(sigDoneEn, sigDonePageEn)
        assertTrue(sigDoneEn.contains("COMPLETE:EN"))
        assertTrue(sigDoneVi.contains("COMPLETE:VI"))

        val edgeEn = ScreensaverPipeline.computeProgressSignature(done, edgeBarCfg, "EN")
        val edgeVi = ScreensaverPipeline.computeProgressSignature(done, edgeBarCfg, "VI")
        assertEquals(edgeEn, edgeVi)
        assertFalse(edgeEn.contains("COMPLETE"))
    }

    @Test
    fun ownerInfo_hashesIntoFingerprintAndCacheKeysWithoutLeakingRawPii() {
        val rawContact = "If found: private.user@example.com"
        val profile = com.naofunyan.bookcover.hardware.DeviceProfile(
            manufacturer = "ONYX",
            model = "GoColor7",
            device = "GoColor7",
            sdkInt = 33,
            androidRelease = "13",
            panelWidth = 1264,
            panelHeight = 1680,
            aspectRatio = "3:4",
            formFactorLabel = "7.0\" E-Ink",
            densityDpi = 300,
            isColorEink = true
        )
        val baseCfg = RenderConfig(ownerInfoText = "", ownerInfoPosition = OwnerInfoPosition.BOTTOM)
        val ownerBottomCfg = RenderConfig(ownerInfoText = rawContact, ownerInfoPosition = OwnerInfoPosition.BOTTOM)
        val ownerTopCfg = RenderConfig(ownerInfoText = rawContact, ownerInfoPosition = OwnerInfoPosition.TOP)
        val ownerOtherCfg = RenderConfig(ownerInfoText = "Call 555-0199", ownerInfoPosition = OwnerInfoPosition.BOTTOM)

        val hash1 = ScreensaverPipeline.hashOwnerInfo(rawContact)
        assertEquals(8, hash1.length)
        assertEquals("", ScreensaverPipeline.hashOwnerInfo("   "))

        val fpBase = ScreensaverPipeline.computeRenderConfigFingerprint(baseCfg, true)
        val fpBottom = ScreensaverPipeline.computeRenderConfigFingerprint(ownerBottomCfg, true)
        val fpTop = ScreensaverPipeline.computeRenderConfigFingerprint(ownerTopCfg, true)
        val fpOther = ScreensaverPipeline.computeRenderConfigFingerprint(ownerOtherCfg, true)

        assertFalse(fpBase.contains("|own="))
        assertTrue(fpBottom.contains("|own=$hash1:BOTTOM"))
        assertFalse(fpBottom.contains(rawContact))
        assertFalse(fpBottom.contains("private.user"))
        assertNotEquals(fpBase, fpBottom)
        assertNotEquals(fpBottom, fpTop)
        assertNotEquals(fpBottom, fpOther)

        val privBase = ScreensaverPipeline.computePrivacyCacheKey(baseCfg, 0L, profile)
        val privBottom = ScreensaverPipeline.computePrivacyCacheKey(ownerBottomCfg, 0L, profile)
        val privTop = ScreensaverPipeline.computePrivacyCacheKey(ownerTopCfg, 0L, profile)
        assertNotEquals(privBase, privBottom)
        assertNotEquals(privBottom, privTop)
        assertFalse(privBottom.contains("example.com"))

        val keyBase = ScreensaverPipeline.computeCacheKey(
            uuid = "u",
            filePath = "/Books/a.epub",
            fileLastModified = 10L,
            fileSize = 100L,
            scaleMode = ScaleMode.FIT_CENTER,
            marginColor = MarginColor.WHITE,
            fallbackMode = FallbackMode.TYPOGRAPHIC_COVER,
            customWallpaperModified = 0L,
            panelWidth = 1264,
            panelHeight = 1680,
            forceFallback = false
        )
        val keyWithOwner = ScreensaverPipeline.computeCacheKey(
            uuid = "u",
            filePath = "/Books/a.epub",
            fileLastModified = 10L,
            fileSize = 100L,
            scaleMode = ScaleMode.FIT_CENTER,
            marginColor = MarginColor.WHITE,
            fallbackMode = FallbackMode.TYPOGRAPHIC_COVER,
            customWallpaperModified = 0L,
            panelWidth = 1264,
            panelHeight = 1680,
            forceFallback = false,
            ownerInfoHash = hash1,
            ownerInfoPosition = OwnerInfoPosition.BOTTOM
        )
        assertNotEquals(keyBase, keyWithOwner)
        assertFalse(keyWithOwner.contains("example.com"))
    }

    @Test
    fun typographicStyle_updatesFingerprintAndCacheKeyWhileKeepingClassicCompatibleAndPrivacyInvariant() {
        val profile = com.naofunyan.bookcover.hardware.DeviceProfile(
            manufacturer = "ONYX",
            model = "GoColor7",
            device = "GoColor7",
            sdkInt = 33,
            androidRelease = "13",
            panelWidth = 1264,
            panelHeight = 1680,
            aspectRatio = "3:4",
            formFactorLabel = "7.0\" E-Ink",
            densityDpi = 300,
            isColorEink = true
        )
        val classicCfg = RenderConfig(typographicStyle = TypographicStyle.CLASSIC)
        val swissCfg = RenderConfig(typographicStyle = TypographicStyle.SWISS_GRID)
        val spineCfg = RenderConfig(typographicStyle = TypographicStyle.SPINE)
        val posterCfg = RenderConfig(typographicStyle = TypographicStyle.POSTER)
        val literaryCfg = RenderConfig(typographicStyle = TypographicStyle.LITERARY)
        val artDecoCfg = RenderConfig(typographicStyle = TypographicStyle.ART_DECO)
        val obiCfg = RenderConfig(typographicStyle = TypographicStyle.OBI)

        val fpClassic = ScreensaverPipeline.computeRenderConfigFingerprint(classicCfg, true)
        val fpSwiss = ScreensaverPipeline.computeRenderConfigFingerprint(swissCfg, true)
        val fpSpine = ScreensaverPipeline.computeRenderConfigFingerprint(spineCfg, true)
        val fpPoster = ScreensaverPipeline.computeRenderConfigFingerprint(posterCfg, true)
        val fpLiterary = ScreensaverPipeline.computeRenderConfigFingerprint(literaryCfg, true)
        val fpArtDeco = ScreensaverPipeline.computeRenderConfigFingerprint(artDecoCfg, true)
        val fpObi = ScreensaverPipeline.computeRenderConfigFingerprint(obiCfg, true)
        assertFalse(fpClassic.contains("|typo="))
        assertTrue(fpSwiss.contains("|typo=SWISS_GRID"))
        assertTrue(fpSpine.contains("|typo=SPINE"))
        assertTrue(fpPoster.contains("|typo=POSTER"))
        assertTrue(fpLiterary.contains("|typo=LITERARY"))
        assertTrue(fpArtDeco.contains("|typo=ART_DECO"))
        assertTrue(fpObi.contains("|typo=OBI"))
        assertEquals(
            7,
            setOf(fpClassic, fpSwiss, fpSpine, fpPoster, fpLiterary, fpArtDeco, fpObi).size
        )

        val keyDefault = ScreensaverPipeline.computeCacheKey(
            uuid = "u",
            filePath = "/Books/a.pdf",
            fileLastModified = 10L,
            fileSize = 100L,
            scaleMode = ScaleMode.FIT_CENTER,
            marginColor = MarginColor.WHITE,
            fallbackMode = FallbackMode.TYPOGRAPHIC_COVER,
            customWallpaperModified = 0L,
            panelWidth = 1264,
            panelHeight = 1680,
            forceFallback = true
        )
        val keysByStyle = TypographicStyle.entries.associateWith { style ->
            ScreensaverPipeline.computeCacheKey(
                uuid = "u",
                filePath = "/Books/a.pdf",
                fileLastModified = 10L,
                fileSize = 100L,
                scaleMode = ScaleMode.FIT_CENTER,
                marginColor = MarginColor.WHITE,
                fallbackMode = FallbackMode.TYPOGRAPHIC_COVER,
                customWallpaperModified = 0L,
                panelWidth = 1264,
                panelHeight = 1680,
                forceFallback = true,
                typographicStyle = style
            )
        }
        assertEquals(keyDefault, keysByStyle[TypographicStyle.CLASSIC])
        assertEquals(TypographicStyle.entries.size, keysByStyle.values.toSet().size)

        val privClassic = ScreensaverPipeline.computePrivacyCacheKey(classicCfg, 0L, profile)
        for (style in TypographicStyle.entries) {
            assertEquals(
                "Privacy cache key must not depend on $style",
                privClassic,
                ScreensaverPipeline.computePrivacyCacheKey(
                    RenderConfig(typographicStyle = style),
                    0L,
                    profile
                )
            )
        }
    }

    @Test
    fun perBookCoverPageAndForceFallback_keysAndFingerprintsStayBackwardCompatibleAndDistinct() {
        val baseKey = ScreensaverPipeline.computeCacheKey(
            uuid = "uuid-cbz",
            filePath = "/Books/Vol01.cbz",
            fileLastModified = 100L,
            fileSize = 200L,
            scaleMode = ScaleMode.FIT_CENTER,
            marginColor = MarginColor.WHITE,
            fallbackMode = FallbackMode.TYPOGRAPHIC_COVER,
            customWallpaperModified = 0L,
            panelWidth = 1264,
            panelHeight = 1680,
            forceFallback = false
        )
        val explicitNullPageKey = ScreensaverPipeline.computeCacheKey(
            uuid = "uuid-cbz",
            filePath = "/Books/Vol01.cbz",
            fileLastModified = 100L,
            fileSize = 200L,
            scaleMode = ScaleMode.FIT_CENTER,
            marginColor = MarginColor.WHITE,
            fallbackMode = FallbackMode.TYPOGRAPHIC_COVER,
            customWallpaperModified = 0L,
            panelWidth = 1264,
            panelHeight = 1680,
            forceFallback = false,
            coverPageIndex = null
        )
        val page0Key = ScreensaverPipeline.computeCacheKey(
            uuid = "uuid-cbz",
            filePath = "/Books/Vol01.cbz",
            fileLastModified = 100L,
            fileSize = 200L,
            scaleMode = ScaleMode.FIT_CENTER,
            marginColor = MarginColor.WHITE,
            fallbackMode = FallbackMode.TYPOGRAPHIC_COVER,
            customWallpaperModified = 0L,
            panelWidth = 1264,
            panelHeight = 1680,
            forceFallback = false,
            coverPageIndex = 0
        )
        val page2Key = ScreensaverPipeline.computeCacheKey(
            uuid = "uuid-cbz",
            filePath = "/Books/Vol01.cbz",
            fileLastModified = 100L,
            fileSize = 200L,
            scaleMode = ScaleMode.FIT_CENTER,
            marginColor = MarginColor.WHITE,
            fallbackMode = FallbackMode.TYPOGRAPHIC_COVER,
            customWallpaperModified = 0L,
            panelWidth = 1264,
            panelHeight = 1680,
            forceFallback = false,
            coverPageIndex = 2
        )
        assertEquals(baseKey, explicitNullPageKey)
        assertNotEquals(baseKey, page0Key)
        assertNotEquals(page0Key, page2Key)

        // When forceFallback == true, coverPageIndex is ignored so targetSyncedCacheKey stays 1:1
        val forcedNullPageKey = ScreensaverPipeline.computeCacheKey(
            uuid = "uuid-cbz",
            filePath = "/Books/Vol01.cbz",
            fileLastModified = 100L,
            fileSize = 200L,
            scaleMode = ScaleMode.FIT_CENTER,
            marginColor = MarginColor.WHITE,
            fallbackMode = FallbackMode.TYPOGRAPHIC_COVER,
            customWallpaperModified = 0L,
            panelWidth = 1264,
            panelHeight = 1680,
            forceFallback = true,
            coverPageIndex = null
        )
        val forcedWithPageKey = ScreensaverPipeline.computeCacheKey(
            uuid = "uuid-cbz",
            filePath = "/Books/Vol01.cbz",
            fileLastModified = 100L,
            fileSize = 200L,
            scaleMode = ScaleMode.FIT_CENTER,
            marginColor = MarginColor.WHITE,
            fallbackMode = FallbackMode.TYPOGRAPHIC_COVER,
            customWallpaperModified = 0L,
            panelWidth = 1264,
            panelHeight = 1680,
            forceFallback = true,
            coverPageIndex = 2
        )
        assertEquals(forcedNullPageKey, forcedWithPageKey)
        assertNotEquals(baseKey, forcedNullPageKey)

        // computeBookConfigFingerprint stays backward-compatible when default, and distinguishes page / forceFb
        val cfg = RenderConfig()
        val baseFp = ScreensaverPipeline.computeRenderConfigFingerprint(cfg, isColorEink = true)
        val defaultBookFp = ScreensaverPipeline.computeBookConfigFingerprint(cfg, isColorEink = true)
        val page2BookFp = ScreensaverPipeline.computeBookConfigFingerprint(cfg, isColorEink = true, coverPageIndex = 2)
        val forceFbBookFp = ScreensaverPipeline.computeBookConfigFingerprint(
            cfg,
            isColorEink = true,
            coverPageIndex = 2,
            forceFallbackForBook = true
        )
        assertEquals(baseFp, defaultBookFp)
        assertTrue(page2BookFp.endsWith("|page=2"))
        assertTrue(forceFbBookFp.endsWith("|forceFb=1"))
        assertFalse(forceFbBookFp.contains("|page="))
        assertEquals(3, setOf(defaultBookFp, page2BookFp, forceFbBookFp).size)
    }
}
