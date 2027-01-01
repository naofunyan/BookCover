package com.naofunyan.bookcover.renderer

import com.naofunyan.bookcover.preferences.CanvasOrientation
import com.naofunyan.bookcover.preferences.OwnerInfoPosition
import com.naofunyan.bookcover.preferences.ProgressOverlayPosition
import com.naofunyan.bookcover.preferences.ProgressOverlayStyle
import com.naofunyan.bookcover.preferences.RenderConfig
import com.naofunyan.bookcover.preferences.ScaleMode
import com.naofunyan.bookcover.preferences.TypographicStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EinkCanvasRendererTest {

    private val hardwareMatrixResolutions = listOf(
        824 to 1648,   // Palma / Palma 2 (1:2)
        1072 to 1448,  // Go 6 / Poke 5 (3:4)
        1264 to 1680,  // Go Color 7 / Page (3:4)
        1404 to 1872,  // Tab Mini C / Nova Air2 (3:4)
        1860 to 2480,  // Go 10.3 / Note Air 3C (3:4)
        2400 to 3200   // Tab X / Max Lumi 2 (3:4)
    )

    @Test
    fun testFitCenterPreservesCoverAspectRatio() {
        val srcW = 1000
        val srcH = 1500 // 1:1.5 aspect ratio

        for ((panelW, panelH) in hardwareMatrixResolutions) {
            val placement = EinkCanvasRenderer.computeDestinationRect(
                srcWidth = srcW,
                srcHeight = srcH,
                dstWidth = panelW,
                dstHeight = panelH,
                scaleMode = ScaleMode.FIT_CENTER
            )

            // Placed rect must not exceed panel dimensions
            assertTrue("Width ${placement.width} exceeds panelW $panelW", placement.width <= panelW + 0.01f)
            assertTrue("Height ${placement.height} exceeds panelH $panelH", placement.height <= panelH + 0.01f)

            // Must touch at least one border
            val touchesWidth = Math.abs(placement.width - panelW) < 0.05f
            val touchesHeight = Math.abs(placement.height - panelH) < 0.05f
            assertTrue("Must touch at least one axis", touchesWidth || touchesHeight)

            // Centering check
            assertEquals(panelW.toFloat(), placement.left * 2f + placement.width, 0.05f)
            assertEquals(panelH.toFloat(), placement.top * 2f + placement.height, 0.05f)

            // Aspect ratio check
            val srcAspect = srcH.toDouble() / srcW.toDouble()
            val placementAspect = placement.height.toDouble() / placement.width.toDouble()
            assertEquals(srcAspect, placementAspect, 0.001)
        }
    }

    @Test
    fun testCenterCropFillsEntirePanel() {
        val srcW = 1000
        val srcH = 1500

        for ((panelW, panelH) in hardwareMatrixResolutions) {
            val placement = EinkCanvasRenderer.computeDestinationRect(
                srcWidth = srcW,
                srcHeight = srcH,
                dstWidth = panelW,
                dstHeight = panelH,
                scaleMode = ScaleMode.CENTER_CROP
            )

            // Must completely fill or exceed panel dimensions (no margins)
            assertTrue("Width ${placement.width} < panelW $panelW", placement.width >= panelW - 0.01f)
            assertTrue("Height ${placement.height} < panelH $panelH", placement.height >= panelH - 0.01f)

            // Centering check
            assertEquals(panelW.toFloat(), placement.left * 2f + placement.width, 0.05f)
            assertEquals(panelH.toFloat(), placement.top * 2f + placement.height, 0.05f)

            // Aspect ratio check
            val srcAspect = srcH.toDouble() / srcW.toDouble()
            val placementAspect = placement.height.toDouble() / placement.width.toDouble()
            assertEquals(srcAspect, placementAspect, 0.001)
        }
    }

    @Test
    fun testSquareCoverOnPalma1to2Ratio() {
        val placement = EinkCanvasRenderer.computeDestinationRect(
            srcWidth = 1000,
            srcHeight = 1000,
            dstWidth = 824,
            dstHeight = 1648,
            scaleMode = ScaleMode.FIT_CENTER
        )
        // For square image on 824x1648, width is limiting factor (824)
        assertEquals(824f, placement.width, 0.01f)
        assertEquals(824f, placement.height, 0.01f)
        assertEquals(0f, placement.left, 0.01f)
        assertEquals((1648f - 824f) / 2f, placement.top, 0.01f)
    }

    @Test
    fun testCropOffsetTopCenterBottomAlignment() {
        val srcW = 1000
        val srcH = 2000 // 1:2 aspect ratio (tall cover)
        val dstW = 1264
        val dstH = 1680 // 3:4 screen (Go Color 7)

        // Under CENTER_CROP, scale = maxOf(1264/1000, 1680/2000) = 1.264
        // renderW = 1264, renderH = 2528 -> Height overflows by 2528 - 1680 = 848 px

        // Top align (cropOffsetY = 0.0f)
        val topAlign = EinkCanvasRenderer.computeDestinationRect(
            srcWidth = srcW,
            srcHeight = srcH,
            dstWidth = dstW,
            dstHeight = dstH,
            scaleMode = ScaleMode.CENTER_CROP,
            cropOffsetX = 0.5f,
            cropOffsetY = 0.0f
        )
        assertEquals(0f, topAlign.top, 0.01f)
        assertEquals(2528f, topAlign.bottom, 0.01f)

        // Center align (cropOffsetY = 0.5f)
        val centerAlign = EinkCanvasRenderer.computeDestinationRect(
            srcWidth = srcW,
            srcHeight = srcH,
            dstWidth = dstW,
            dstHeight = dstH,
            scaleMode = ScaleMode.CENTER_CROP,
            cropOffsetX = 0.5f,
            cropOffsetY = 0.5f
        )
        assertEquals(-424f, centerAlign.top, 0.01f)
        assertEquals(1680f + 424f, centerAlign.bottom, 0.01f)

        // Bottom align (cropOffsetY = 1.0f)
        val bottomAlign = EinkCanvasRenderer.computeDestinationRect(
            srcWidth = srcW,
            srcHeight = srcH,
            dstWidth = dstW,
            dstHeight = dstH,
            scaleMode = ScaleMode.CENTER_CROP,
            cropOffsetX = 0.5f,
            cropOffsetY = 1.0f
        )
        assertEquals(-848f, bottomAlign.top, 0.01f)
        assertEquals(1680f, bottomAlign.bottom, 0.01f)
    }

    @Test
    fun testFitCenterHorizontalSingleSideMarginAlignment() {
        val srcW = 1000
        val srcH = 2000 // narrower than 3:4 screen -> horizontal slack in FIT_CENTER
        val dstW = 1264
        val dstH = 1680

        // Under FIT_CENTER, scale = 1680 / 2000 = 0.84 -> renderW = 840, slack = 424 px
        val leftAlign = EinkCanvasRenderer.computeDestinationRect(
            srcWidth = srcW,
            srcHeight = srcH,
            dstWidth = dstW,
            dstHeight = dstH,
            scaleMode = ScaleMode.FIT_CENTER,
            cropOffsetX = 0.0f,
            cropOffsetY = 0.5f
        )
        assertEquals(0f, leftAlign.left, 0.01f)
        assertEquals(840f, leftAlign.right, 0.01f)
        assertEquals(0f, leftAlign.top, 0.01f)

        val centerAlign = EinkCanvasRenderer.computeDestinationRect(
            srcWidth = srcW,
            srcHeight = srcH,
            dstWidth = dstW,
            dstHeight = dstH,
            scaleMode = ScaleMode.FIT_CENTER,
            cropOffsetX = 0.5f,
            cropOffsetY = 0.5f
        )
        assertEquals(212f, centerAlign.left, 0.01f)
        assertEquals(1052f, centerAlign.right, 0.01f)

        val rightAlign = EinkCanvasRenderer.computeDestinationRect(
            srcWidth = srcW,
            srcHeight = srcH,
            dstWidth = dstW,
            dstHeight = dstH,
            scaleMode = ScaleMode.FIT_CENTER,
            cropOffsetX = 1.0f,
            cropOffsetY = 0.5f
        )
        assertEquals(424f, rightAlign.left, 0.01f)
        assertEquals(1264f, rightAlign.right, 0.01f)
    }

    @Test
    fun testFitCenterVerticalSingleSideMarginAlignment() {
        val srcW = 1000
        val srcH = 1000 // square cover on 3:4 screen -> vertical slack in FIT_CENTER
        val dstW = 1264
        val dstH = 1680

        // Under FIT_CENTER, scale = 1.264 -> renderH = 1264, vertical slack = 416 px
        val topAlign = EinkCanvasRenderer.computeDestinationRect(
            srcWidth = srcW,
            srcHeight = srcH,
            dstWidth = dstW,
            dstHeight = dstH,
            scaleMode = ScaleMode.FIT_CENTER,
            cropOffsetX = 0.5f,
            cropOffsetY = 0.0f
        )
        assertEquals(0f, topAlign.top, 0.01f)
        assertEquals(1264f, topAlign.bottom, 0.01f)

        val bottomAlign = EinkCanvasRenderer.computeDestinationRect(
            srcWidth = srcW,
            srcHeight = srcH,
            dstWidth = dstW,
            dstHeight = dstH,
            scaleMode = ScaleMode.FIT_CENTER,
            cropOffsetX = 0.5f,
            cropOffsetY = 1.0f
        )
        assertEquals(416f, bottomAlign.top, 0.01f)
        assertEquals(1680f, bottomAlign.bottom, 0.01f)
    }

    @Test
    fun testStretchFillsEntirePanelAcrossAllAspectRatios() {
        val srcW = 1920
        val srcH = 1080 // landscape 16:9

        for ((panelW, panelH) in hardwareMatrixResolutions) {
            val placement = EinkCanvasRenderer.computeDestinationRect(
                srcWidth = srcW,
                srcHeight = srcH,
                dstWidth = panelW,
                dstHeight = panelH,
                scaleMode = ScaleMode.STRETCH
            )
            assertEquals(0f, placement.left, 0.01f)
            assertEquals(0f, placement.top, 0.01f)
            assertEquals(panelW.toFloat(), placement.right, 0.01f)
            assertEquals(panelH.toFloat(), placement.bottom, 0.01f)
            assertEquals(panelW.toFloat(), placement.width, 0.01f)
            assertEquals(panelH.toFloat(), placement.height, 0.01f)
        }
    }

    @Test
    fun testFramedScalesTo90PercentCentered() {
        val srcW = 1000
        val srcH = 1500 // 2:3 portrait cover

        for ((panelW, panelH) in hardwareMatrixResolutions) {
            val fitPlacement = EinkCanvasRenderer.computeDestinationRect(
                srcWidth = srcW,
                srcHeight = srcH,
                dstWidth = panelW,
                dstHeight = panelH,
                scaleMode = ScaleMode.FIT_CENTER
            )
            val framedPlacement = EinkCanvasRenderer.computeDestinationRect(
                srcWidth = srcW,
                srcHeight = srcH,
                dstWidth = panelW,
                dstHeight = panelH,
                scaleMode = ScaleMode.FRAMED,
                cropOffsetX = 0.0f,
                cropOffsetY = 1.0f
            )

            assertEquals(fitPlacement.width * 0.90f, framedPlacement.width, 0.05f)
            assertEquals(fitPlacement.height * 0.90f, framedPlacement.height, 0.05f)
            assertEquals((panelW - framedPlacement.width) / 2f, framedPlacement.left, 0.05f)
            assertEquals((panelH - framedPlacement.height) / 2f, framedPlacement.top, 0.05f)
        }
    }

    @Test
    fun testRotation90SwapsLandscapeCoverAspectRatioToFillPortraitPanel() {
        val srcW = 1680
        val srcH = 1264 // landscape 4:3 cover
        val dstW = 1264
        val dstH = 1680 // portrait 3:4 screen

        val rot90 = EinkCanvasRenderer.computeDestinationRect(
            srcWidth = srcW,
            srcHeight = srcH,
            dstWidth = dstW,
            dstHeight = dstH,
            scaleMode = ScaleMode.FIT_CENTER,
            rotationDegrees = 90
        )
        assertEquals(0f, rot90.left, 0.01f)
        assertEquals(0f, rot90.top, 0.01f)
        assertEquals(1264f, rot90.width, 0.01f)
        assertEquals(1680f, rot90.height, 0.01f)

        val rotMinus90 = EinkCanvasRenderer.computeDestinationRect(
            srcWidth = srcW,
            srcHeight = srcH,
            dstWidth = dstW,
            dstHeight = dstH,
            scaleMode = ScaleMode.FIT_CENTER,
            rotationDegrees = -90
        )
        assertEquals(1264f, rotMinus90.width, 0.01f)
        assertEquals(1680f, rotMinus90.height, 0.01f)
    }

    private fun assertCanvasSize(expectedWidth: Int, expectedHeight: Int, actual: Pair<Int, Int>) {
        assertEquals(expectedWidth, actual.first)
        assertEquals(expectedHeight, actual.second)
    }

    @Test
    fun testResolveCanvasDimensionsAutoPortraitAndLandscape() {
        // AUTO: portrait & square sources resolve to portrait canvas; landscape sources resolve to landscape canvas
        assertCanvasSize(
            1264,
            1680,
            EinkCanvasRenderer.resolveCanvasDimensions(1264, 1680, CanvasOrientation.AUTO, srcWidth = 1000, srcHeight = 1500)
        )
        assertCanvasSize(
            1264,
            1680,
            EinkCanvasRenderer.resolveCanvasDimensions(1264, 1680, CanvasOrientation.AUTO, srcWidth = 1000, srcHeight = 1000)
        )
        assertCanvasSize(
            1680,
            1264,
            EinkCanvasRenderer.resolveCanvasDimensions(1264, 1680, CanvasOrientation.AUTO, srcWidth = 1600, srcHeight = 1000)
        )
        // AUTO respects rotation: rotating a landscape cover 90° turns effective artwork portrait -> portrait canvas
        assertCanvasSize(
            1264,
            1680,
            EinkCanvasRenderer.resolveCanvasDimensions(1264, 1680, CanvasOrientation.AUTO, srcWidth = 1600, srcHeight = 1000, rotationDegrees = 90)
        )
        // Rotating a portrait cover 90° turns effective artwork landscape -> landscape canvas
        assertCanvasSize(
            1680,
            1264,
            EinkCanvasRenderer.resolveCanvasDimensions(1264, 1680, CanvasOrientation.AUTO, srcWidth = 1000, srcHeight = 1500, rotationDegrees = 270)
        )
        // AUTO with unknown/typographic source falls back to portrait
        assertCanvasSize(
            1264,
            1680,
            EinkCanvasRenderer.resolveCanvasDimensions(1264, 1680, CanvasOrientation.AUTO)
        )

        // Explicit PORTRAIT and LANDSCAPE override cover orientation
        assertCanvasSize(
            1264,
            1680,
            EinkCanvasRenderer.resolveCanvasDimensions(1264, 1680, CanvasOrientation.PORTRAIT, srcWidth = 1600, srcHeight = 1000)
        )
        assertCanvasSize(
            1680,
            1264,
            EinkCanvasRenderer.resolveCanvasDimensions(1264, 1680, CanvasOrientation.LANDSCAPE, srcWidth = 1000, srcHeight = 1500)
        )
    }

    @Test
    fun testLandscapeCoverOnLandscapeCanvasFillsWidthAndCropsCleanly() {
        val (dstW, dstH) = EinkCanvasRenderer.resolveCanvasDimensions(
            panelWidth = 1264,
            panelHeight = 1680,
            canvasOrientation = CanvasOrientation.AUTO,
            srcWidth = 1600,
            srcHeight = 1000
        )
        assertEquals(1680, dstW)
        assertEquals(1264, dstH)

        // Fit Cover fills full landscape width (1680x1050)
        val fit = EinkCanvasRenderer.computeDestinationRect(1600, 1000, dstW, dstH, ScaleMode.FIT_CENTER)
        assertEquals(1680f, fit.width, 0.05f)
        assertEquals(1050f, fit.height, 0.05f)
        assertEquals(0f, fit.left, 0.05f)

        // Fill Screen fills full landscape height (2022.4x1264) with horizontal crop slack
        val fillLeft = EinkCanvasRenderer.computeDestinationRect(1600, 1000, dstW, dstH, ScaleMode.CENTER_CROP, cropOffsetX = 0f)
        assertEquals(1264f, fillLeft.height, 0.05f)
        assertEquals(0f, fillLeft.left, 0.05f)
        assertTrue(fillLeft.width > dstW)
    }

    @Test
    fun testFooterOverlayLayoutBottomClearsStatusStripAcrossHardwareMatrix() {
        for ((panelW, panelH) in hardwareMatrixResolutions) {
            for ((w, h) in listOf(panelW to panelH, panelH to panelW)) {
                val wf = w.toFloat()
                val hf = h.toFloat()
                val layout = EinkCanvasRenderer.computeFooterOverlayLayout(wf, hf, isTop = false)

                assertEquals(layout.footerTop, layout.trackTop, 0.001f)
                assertEquals(layout.trackBottom, layout.labelTop, 0.001f)
                assertEquals(hf, layout.labelBottom, 0.001f)
                assertTrue(
                    "labelBandHeight ${layout.labelBandHeight} should clear Boox status strip on ${w}x${h}",
                    layout.labelBandHeight >= hf * 0.044f - 0.01f
                )
                assertTrue(
                    "trackHeight ${layout.trackHeight} must leave visible fill interior on ${w}x${h}",
                    layout.trackHeight > layout.outerStroke + layout.dividerStroke
                )
                assertTrue(
                    "totalHeight ${layout.totalHeight} should stay compact on ${w}x${h}",
                    layout.totalHeight <= hf * 0.08f
                )
                assertTrue(layout.outerBorderY < layout.dividerY)
            }
        }
    }

    @Test
    fun testFooterOverlayLayoutTopMirrorsBottomCleanly() {
        for ((w, h) in listOf(1264 to 1680, 1680 to 1264)) {
            val layout = EinkCanvasRenderer.computeFooterOverlayLayout(w.toFloat(), h.toFloat(), isTop = true)

            assertEquals(0f, layout.footerTop, 0.001f)
            assertEquals(0f, layout.labelTop, 0.001f)
            assertEquals(layout.labelBottom, layout.trackTop, 0.001f)
            assertEquals(layout.trackBottom, layout.footerBottom, 0.001f)
            assertTrue(layout.dividerY < layout.outerBorderY)
        }
    }

    @Test
    fun testTypographicOwnerInfoInsets() {
        val classic = EinkCanvasRenderer.typographicOwnerInfoInsets(TypographicStyle.CLASSIC)
        assertEquals(EinkCanvasRenderer.TYPOGRAPHIC_INNER_MARGIN_FRACTION, classic.frameInsetFraction, 0.0001f)
        assertEquals(0f, classic.safeLeftInsetFraction, 0.0001f)
        assertEquals(0f, classic.horizontalInsetFraction, 0.0001f)
        assertFalse(classic.preferStartAlign)

        val swiss = EinkCanvasRenderer.typographicOwnerInfoInsets(TypographicStyle.SWISS_GRID)
        assertEquals(0f, swiss.frameInsetFraction, 0.0001f)
        assertEquals(0f, swiss.safeLeftInsetFraction, 0.0001f)
        assertEquals(EinkCanvasRenderer.TYPOGRAPHIC_SWISS_GRID_MARGIN_FRACTION, swiss.horizontalInsetFraction, 0.0001f)
        assertTrue(swiss.preferStartAlign)

        val spine = EinkCanvasRenderer.typographicOwnerInfoInsets(TypographicStyle.SPINE)
        assertEquals(0f, spine.frameInsetFraction, 0.0001f)
        assertEquals(EinkCanvasRenderer.TYPOGRAPHIC_SPINE_PLATE_START_FRACTION, spine.safeLeftInsetFraction, 0.0001f)
        assertEquals(0f, spine.horizontalInsetFraction, 0.0001f)
        assertFalse(spine.preferStartAlign)

        val poster = EinkCanvasRenderer.typographicOwnerInfoInsets(TypographicStyle.POSTER)
        assertEquals(0f, poster.frameInsetFraction, 0.0001f)
        assertEquals(0f, poster.safeLeftInsetFraction, 0.0001f)
        assertEquals(EinkCanvasRenderer.TYPOGRAPHIC_POSTER_MARGIN_FRACTION, poster.horizontalInsetFraction, 0.0001f)
        assertTrue(poster.preferStartAlign)

        val literary = EinkCanvasRenderer.typographicOwnerInfoInsets(TypographicStyle.LITERARY)
        assertEquals(0f, literary.frameInsetFraction, 0.0001f)
        assertEquals(0f, literary.safeLeftInsetFraction, 0.0001f)
        assertEquals(EinkCanvasRenderer.TYPOGRAPHIC_LITERARY_MARGIN_FRACTION, literary.horizontalInsetFraction, 0.0001f)
        assertTrue(literary.preferStartAlign)
    }

    @Test
    fun testShouldReserveTopTypographicInsetMatrix() {
        for (style in TypographicStyle.entries) {
            assertTrue(
                EinkCanvasRenderer.shouldReserveTopTypographicInset(
                    RenderConfig(typographicStyle = style, ownerInfoText = "alex@example.com", ownerInfoPosition = OwnerInfoPosition.TOP),
                    hasReadingProgress = false
                )
            )
            assertFalse(
                EinkCanvasRenderer.shouldReserveTopTypographicInset(
                    RenderConfig(typographicStyle = style, ownerInfoText = "alex@example.com", ownerInfoPosition = OwnerInfoPosition.BOTTOM),
                    hasReadingProgress = false
                )
            )
            assertTrue(
                EinkCanvasRenderer.shouldReserveTopTypographicInset(
                    RenderConfig(
                        typographicStyle = style,
                        showProgressOverlay = true,
                        progressOverlayStyle = ProgressOverlayStyle.FOOTER,
                        progressPositions = mapOf(ProgressOverlayStyle.FOOTER to ProgressOverlayPosition.TOP)
                    ),
                    hasReadingProgress = true
                )
            )
            assertFalse(
                EinkCanvasRenderer.shouldReserveTopTypographicInset(
                    RenderConfig(
                        typographicStyle = style,
                        showProgressOverlay = true,
                        progressOverlayStyle = ProgressOverlayStyle.FOOTER,
                        progressPositions = mapOf(ProgressOverlayStyle.FOOTER to ProgressOverlayPosition.TOP)
                    ),
                    hasReadingProgress = false
                )
            )
            assertFalse(
                EinkCanvasRenderer.shouldReserveTopTypographicInset(
                    RenderConfig(
                        typographicStyle = style,
                        showProgressOverlay = true,
                        progressOverlayStyle = ProgressOverlayStyle.FOOTER,
                        progressPositions = mapOf(ProgressOverlayStyle.FOOTER to ProgressOverlayPosition.BOTTOM)
                    ),
                    hasReadingProgress = true
                )
            )
            assertFalse(
                EinkCanvasRenderer.shouldReserveTopTypographicInset(
                    RenderConfig(
                        typographicStyle = style,
                        showProgressOverlay = true,
                        progressOverlayStyle = ProgressOverlayStyle.EDGE_BAR,
                        progressPositions = mapOf(ProgressOverlayStyle.EDGE_BAR to ProgressOverlayPosition.TOP)
                    ),
                    hasReadingProgress = true
                )
            )

            val expectLeftTopOverlayReserve = style != TypographicStyle.CLASSIC
            val expectRightTopOverlayReserve =
                style == TypographicStyle.SWISS_GRID ||
                    style == TypographicStyle.POSTER ||
                    style == TypographicStyle.LITERARY ||
                    style == TypographicStyle.ART_DECO ||
                    style == TypographicStyle.OBI
            assertEquals(
                expectLeftTopOverlayReserve,
                EinkCanvasRenderer.shouldReserveTopTypographicInset(
                    RenderConfig(
                        typographicStyle = style,
                        showProgressOverlay = true,
                        progressOverlayStyle = ProgressOverlayStyle.BOOKMARK,
                        progressPositions = mapOf(ProgressOverlayStyle.BOOKMARK to ProgressOverlayPosition.TOP_LEFT)
                    ),
                    hasReadingProgress = true
                )
            )
            assertEquals(
                expectRightTopOverlayReserve,
                EinkCanvasRenderer.shouldReserveTopTypographicInset(
                    RenderConfig(
                        typographicStyle = style,
                        showProgressOverlay = true,
                        progressOverlayStyle = ProgressOverlayStyle.BOOKMARK,
                        progressPositions = mapOf(ProgressOverlayStyle.BOOKMARK to ProgressOverlayPosition.TOP_RIGHT)
                    ),
                    hasReadingProgress = true
                )
            )
            assertEquals(
                expectLeftTopOverlayReserve,
                EinkCanvasRenderer.shouldReserveTopTypographicInset(
                    RenderConfig(
                        typographicStyle = style,
                        showProgressOverlay = true,
                        progressOverlayStyle = ProgressOverlayStyle.CORNER_PILL,
                        progressPositions = mapOf(ProgressOverlayStyle.CORNER_PILL to ProgressOverlayPosition.TOP_LEFT)
                    ),
                    hasReadingProgress = true
                )
            )
            assertEquals(
                expectRightTopOverlayReserve,
                EinkCanvasRenderer.shouldReserveTopTypographicInset(
                    RenderConfig(
                        typographicStyle = style,
                        showProgressOverlay = true,
                        progressOverlayStyle = ProgressOverlayStyle.CORNER_PILL,
                        progressPositions = mapOf(ProgressOverlayStyle.CORNER_PILL to ProgressOverlayPosition.TOP_RIGHT)
                    ),
                    hasReadingProgress = true
                )
            )
        }
    }

    @Test
    fun testShouldHideTypographicFooterMatrix() {
        for (style in TypographicStyle.entries) {
            assertTrue(
                EinkCanvasRenderer.shouldHideTypographicFooter(
                    RenderConfig(typographicStyle = style, ownerInfoText = "owner@x.com", ownerInfoPosition = OwnerInfoPosition.BOTTOM),
                    hasReadingProgress = false
                )
            )
            assertFalse(
                EinkCanvasRenderer.shouldHideTypographicFooter(
                    RenderConfig(typographicStyle = style, ownerInfoText = "owner@x.com", ownerInfoPosition = OwnerInfoPosition.TOP),
                    hasReadingProgress = false
                )
            )
            val expectHideForBottomLeftPill = style != TypographicStyle.CLASSIC
            assertEquals(
                expectHideForBottomLeftPill,
                EinkCanvasRenderer.shouldHideTypographicFooter(
                    RenderConfig(
                        typographicStyle = style,
                        showProgressOverlay = true,
                        progressOverlayStyle = ProgressOverlayStyle.CORNER_PILL,
                        progressPositions = mapOf(ProgressOverlayStyle.CORNER_PILL to ProgressOverlayPosition.BOTTOM_LEFT)
                    ),
                    hasReadingProgress = true
                )
            )
            assertFalse(
                EinkCanvasRenderer.shouldHideTypographicFooter(
                    RenderConfig(
                        typographicStyle = style,
                        showProgressOverlay = true,
                        progressOverlayStyle = ProgressOverlayStyle.CORNER_PILL,
                        progressPositions = mapOf(ProgressOverlayStyle.CORNER_PILL to ProgressOverlayPosition.BOTTOM_LEFT)
                    ),
                    hasReadingProgress = false
                )
            )
            assertFalse(
                EinkCanvasRenderer.shouldHideTypographicFooter(
                    RenderConfig(
                        typographicStyle = style,
                        showProgressOverlay = true,
                        progressOverlayStyle = ProgressOverlayStyle.CORNER_PILL,
                        progressPositions = mapOf(ProgressOverlayStyle.CORNER_PILL to ProgressOverlayPosition.BOTTOM_RIGHT)
                    ),
                    hasReadingProgress = true
                )
            )
        }
    }
}
