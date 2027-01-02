package com.naofunyan.bookcover.renderer

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Rect
import com.naofunyan.bookcover.preferences.ScaleMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class)
class EinkImageOptimizerTest {

    private fun solidBitmap(width: Int, height: Int, argb: Int): Bitmap =
        Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply {
            eraseColor(argb)
        }

    @Test
    fun minimalistHighContrastCover_returnsNoOpPlan() {
        val bmp = solidBitmap(100, 100, Color.WHITE)
        // Make bottom 25% pure black (high-contrast minimalist cover)
        val blackRow = IntArray(100) { Color.BLACK }
        for (y in 75 until 100) {
            bmp.setPixels(blackRow, 0, 100, 0, y, 100, 1)
        }

        val analysis = EinkImageOptimizer.analyzeCover(bmp)
        assertTrue(analysis.nearExtremeRatio >= 0.70f)
        assertTrue((analysis.p95Luma - analysis.p5Luma) >= 200f)
        assertFalse(analysis.hasTrueTransparency)

        val colorPlan = EinkImageOptimizer.planEnhancement(analysis, isColorEink = true)
        val bwPlan = EinkImageOptimizer.planEnhancement(analysis, isColorEink = false)
        assertTrue(colorPlan.isNoOp)
        assertTrue(bwPlan.isNoOp)
    }

    @Test
    fun darkMutedCoverOnColorEink_liftsShadowsBoostsVibranceAndPreservesWhiteAndNeutrals() {
        val bmp = solidBitmap(120, 120, Color.rgb(40, 58, 72))
        // Add a modest muted color band so p90Saturation >= 0.08
        val accentRow = IntArray(120) { Color.rgb(65, 95, 115) }
        for (y in 20 until 60) {
            bmp.setPixels(accentRow, 0, 120, 0, y, 120, 1)
        }

        val analysis = EinkImageOptimizer.analyzeCover(bmp)
        val plan = EinkImageOptimizer.planEnhancement(analysis, isColorEink = true)
        assertFalse(plan.isNoOp)
        assertTrue("Expected shadow-lift gamma < 1.0, got ${plan.gamma}", plan.gamma < 1.0f)
        assertTrue("Expected contrast gain > 1.0, got ${plan.contrastGain}", plan.contrastGain > 1.0f)
        assertTrue("Expected vibrance boost > 0, got ${plan.vibranceBoost}", plan.vibranceBoost > 0f)
        assertFalse(plan.convertToGrayscale)

        val lut = EinkImageOptimizer.buildToneLut(plan)
        // Pure white stays exact 255
        assertEquals(Color.WHITE, EinkImageOptimizer.transformPixel(Color.WHITE, plan, lut))

        // Near-neutral yellowed paper pixel (sat < 0.08) receives ZERO chroma boost
        val paper = Color.rgb(220, 216, 206) // sat = 14/220 = 0.0636 < 0.08
        val paperNoGamma = plan.copy(gamma = 1.0f, contrastGain = 1.0f, shadowLift = 0.0f, vibranceBoost = 0.45f)
        val paperLut = EinkImageOptimizer.buildToneLut(paperNoGamma)
        assertEquals(paper, EinkImageOptimizer.transformPixel(paper, paperNoGamma, paperLut))

        // Dark muted blue pixel becomes brighter after shadow-safe gamma + contrast
        val darkBlue = Color.rgb(40, 58, 72)
        val lifted = EinkImageOptimizer.transformPixel(darkBlue, plan, lut)
        assertTrue(EinkImageOptimizer.relativeLuma(lifted) > EinkImageOptimizer.relativeLuma(darkBlue))
    }

    @Test
    fun darkLowContrastCoverOnNonColorProfile_preservesColorWithLiftAndZeroVibrance() {
        val original = Color.rgb(45, 70, 55)
        val bmp = solidBitmap(100, 100, original)
        val analysis = EinkImageOptimizer.analyzeCover(bmp)
        val plan = EinkImageOptimizer.planEnhancement(analysis, isColorEink = false)

        assertFalse(plan.isNoOp)
        assertFalse(plan.convertToGrayscale)
        assertEquals(0.0f, plan.vibranceBoost, 0.0001f)
        assertTrue(plan.gamma < 1.0f)

        val lut = EinkImageOptimizer.buildToneLut(plan)
        val transformed = EinkImageOptimizer.transformPixel(original, plan, lut)
        val r = Color.red(transformed)
        val g = Color.green(transformed)
        val b = Color.blue(transformed)
        assertTrue("Expected green chroma to remain dominant (r=$r, g=$g, b=$b)", g > r && g > b)
        assertTrue(EinkImageOptimizer.relativeLuma(transformed) > EinkImageOptimizer.relativeLuma(original))
    }

    @Test
    fun analyzeCover_detectsTrueTransparencySeparatelyFromOpaqueArgb8888() {
        val opaque = solidBitmap(40, 40, Color.rgb(100, 100, 100))
        assertFalse(EinkImageOptimizer.analyzeCover(opaque).hasTrueTransparency)

        val transparent = solidBitmap(40, 40, Color.argb(0, 0, 0, 0))
        assertTrue(EinkImageOptimizer.analyzeCover(transparent).hasTrueTransparency)
    }

    @Test
    fun sampleSmartMargin_mapsBorderThroughPlanAndIgnoresThinOuterWhiteTrimLine() {
        val darkEdge = Color.rgb(35, 50, 70)
        val bmp = solidBitmap(200, 200, darkEdge)
        // Paint a 1px white scanner trim strip around the outer border
        val whiteRow = IntArray(200) { Color.WHITE }
        bmp.setPixels(whiteRow, 0, 200, 0, 0, 200, 1)
        bmp.setPixels(whiteRow, 0, 200, 0, 199, 200, 1)
        for (y in 0 until 200) {
            bmp.setPixel(0, y, Color.WHITE)
            bmp.setPixel(199, y, Color.WHITE)
        }

        val analysis = EinkImageOptimizer.analyzeCover(bmp)
        val plan = EinkImageOptimizer.planEnhancement(analysis, isColorEink = true)
        val marginSpec = EinkImageOptimizer.sampleSmartMargin(bmp, plan, ScaleMode.FIT_CENTER)

        assertTrue("Expected solid margin matching dark interior border", marginSpec is SmartMarginSpec.SolidColor)
        val expectedEnhanced = EinkImageOptimizer.transformPixel(darkEdge, plan)
        assertEquals(expectedEnhanced, (marginSpec as SmartMarginSpec.SolidColor).argb)
    }

    @Test
    fun sampleSmartMargin_returnsBlurredBackdropForBusyBorderInFitCenter_andSolidInFramed() {
        val bmp = Bitmap.createBitmap(120, 120, Bitmap.Config.ARGB_8888)
        for (y in 0 until 120) {
            for (x in 0 until 120) {
                val c = when (((x / 10) + (y / 10)) % 3) {
                    0 -> Color.rgb(220, 40, 40)
                    1 -> Color.rgb(30, 190, 60)
                    else -> Color.rgb(20, 50, 220)
                }
                bmp.setPixel(x, y, c)
            }
        }

        val fitSpec = EinkImageOptimizer.sampleSmartMargin(bmp, plan = null, scaleMode = ScaleMode.FIT_CENTER)
        assertTrue("Busy border in FIT_CENTER must use BlurredBackdrop", fitSpec is SmartMarginSpec.BlurredBackdrop)
        val blurred = fitSpec as SmartMarginSpec.BlurredBackdrop
        assertTrue("Option A scrim must stay light and vivid, got alpha=${Color.alpha(blurred.scrimArgb)}", Color.alpha(blurred.scrimArgb) <= 0x40)

        val framedSpec = EinkImageOptimizer.sampleSmartMargin(bmp, plan = null, scaleMode = ScaleMode.FRAMED)
        assertTrue("FRAMED mode must always use SolidColor mat", framedSpec is SmartMarginSpec.SolidColor)
    }

    @Test
    fun brightPastelCoverWithWhiteBgOnColorEink_enhancesColorsAndMidtonesWhileKeepingWhiteClean() {
        val w = 120
        val h = 160
        val bmp = solidBitmap(w, h, Color.WHITE)
        // Add a pastel illustration block covering ~25% of the cover (bright white-bg cover like light novels)
        val pastelPink = Color.rgb(198, 148, 138) // sat ~ 0.30
        val pastelBlue = Color.rgb(100, 128, 168) // sat ~ 0.40
        for (y in 20 until 85) {
            for (x in 55 until 110) {
                bmp.setPixel(x, y, if (y < 55) pastelPink else pastelBlue)
            }
        }
        // Small dark title strokes for full dynamic range (p5=0, p95=255)
        for (y in 20 until 35) {
            for (x in 10 until 20) {
                bmp.setPixel(x, y, Color.BLACK)
            }
        }

        val analysis = EinkImageOptimizer.analyzeCover(bmp)
        val plan = EinkImageOptimizer.planEnhancement(analysis, isColorEink = true)
        assertFalse("Bright white-bg color illustration must NOT be no-op on Kaleido 3", plan.isNoOp)
        assertTrue("Expected strong Kaleido 3 vibrance >= 0.40, got ${plan.vibranceBoost}", plan.vibranceBoost >= 0.40f)
        assertTrue("Expected gentle midtone deepening gamma > 1.0, got ${plan.gamma}", plan.gamma > 1.0f)

        val lut = EinkImageOptimizer.buildToneLut(plan)
        assertEquals("Pure white must remain exact white", Color.WHITE, EinkImageOptimizer.transformPixel(Color.WHITE, plan, lut))

        val enhancedBlue = EinkImageOptimizer.transformPixel(pastelBlue, plan, lut)
        val origSpread = Color.blue(pastelBlue) - Color.red(pastelBlue)
        val newSpread = Color.blue(enhancedBlue) - Color.red(enhancedBlue)
        assertTrue("Pastel blue chroma spread should visibly increase ($origSpread -> $newSpread)", newSpread > origSpread + 10)
    }

    @Test
    fun sampleSmartMargin_usesTouchingEdgesAndDominantClusterForCleanSidedCoverWithBusyBottom() {
        val cleanEdge = Color.rgb(225, 224, 220)
        val bmp = solidBitmap(120, 180, cleanEdge)
        // Paint a busy colorful bottom strip (like clouds/shoes/illustration)
        for (y in 140 until 180) {
            for (x in 0 until 120) {
                val c = when ((x / 8) % 3) {
                    0 -> Color.rgb(210, 40, 45)
                    1 -> Color.rgb(35, 160, 75)
                    else -> Color.rgb(25, 55, 200)
                }
                bmp.setPixel(x, y, c)
            }
        }
        // Add a small cloud accent along 15% of the left edge (dominant clean edge still >= 65%)
        for (y in 90 until 115) {
            for (x in 0 until 10) {
                bmp.setPixel(x, y, Color.rgb(180, 150, 130))
            }
        }

        val pillarboxPlacement = PlacementRect(left = 20f, top = 0f, right = 180f, bottom = 240f)
        val normalEdges = EinkImageOptimizer.resolveTouchingSourceEdges(
            placement = pillarboxPlacement,
            canvasWidth = 200,
            canvasHeight = 240,
            scaleMode = ScaleMode.FIT_CENTER,
            rotationDegrees = 0
        )
        assertEquals(MarginSamplingEdges.LEFT_RIGHT, normalEdges)

        val rotatedEdges = EinkImageOptimizer.resolveTouchingSourceEdges(
            placement = pillarboxPlacement,
            canvasWidth = 200,
            canvasHeight = 240,
            scaleMode = ScaleMode.FIT_CENTER,
            rotationDegrees = 90
        )
        assertEquals(MarginSamplingEdges.TOP_BOTTOM, rotatedEdges)

        val spec = EinkImageOptimizer.sampleSmartMargin(
            sourceBitmap = bmp,
            plan = null,
            scaleMode = ScaleMode.FIT_CENTER,
            samplingEdges = normalEdges
        )
        assertTrue("Clean-sided cover with busy bottom must use SolidColor, got $spec", spec is SmartMarginSpec.SolidColor)
        assertEquals(cleanEdge, (spec as SmartMarginSpec.SolidColor).argb)
    }

    @Test
    fun midDarkEngravingCover_keepsShadowsOpenWithoutCrushing() {
        val w = 120
        val h = 120
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        for (y in 0 until h) {
            for (x in 0 until w) {
                val c = when {
                    y < 30 -> Color.rgb(45, 45, 45)
                    y < 60 -> Color.rgb(80, 80, 80)
                    y < 90 -> Color.rgb(110, 110, 110)
                    else -> Color.rgb(235, 235, 235)
                }
                bmp.setPixel(x, y, c)
            }
        }

        val analysis = EinkImageOptimizer.analyzeCover(bmp)
        val plan = EinkImageOptimizer.planEnhancement(analysis, isColorEink = true)
        assertFalse(plan.isNoOp)
        assertTrue("Expected shadowLift > 0 for mid-dark engraving cover, got ${plan.shadowLift}", plan.shadowLift > 0f)

        val lut = EinkImageOptimizer.buildToneLut(plan)
        val origShadow = Color.rgb(45, 45, 45)
        val liftedShadow = EinkImageOptimizer.transformPixel(origShadow, plan, lut)
        assertTrue(
            "Dark shadow must not be crushed darker (${EinkImageOptimizer.relativeLuma(origShadow)} -> ${EinkImageOptimizer.relativeLuma(liftedShadow)})",
            EinkImageOptimizer.relativeLuma(liftedShadow) >= EinkImageOptimizer.relativeLuma(origShadow)
        )
        assertEquals(Color.WHITE, EinkImageOptimizer.transformPixel(Color.WHITE, plan, lut))
    }

    @Test
    fun applyPlanToRegionInPlace_boostsLuminanceClarityWithoutColorFringingOrStripSeams() {
        val w = 120
        val h = 160
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val leftGray = Color.rgb(100, 100, 100)
        val rightGray = Color.rgb(140, 140, 140)
        for (y in 0 until h) {
            for (x in 0 until w) {
                bmp.setPixel(x, y, if (x < 60) leftGray else rightGray)
            }
        }

        val clarityOnlyPlan = EinkEnhancementPlan(
            isNoOp = false,
            contrastGain = 1.0f,
            gamma = 1.0f,
            vibranceBoost = 0.0f,
            convertToGrayscale = false,
            shadowLift = 0.0f,
            clarityAmount = 0.55f
        )

        EinkImageOptimizer.applyPlanToRegionInPlace(bmp, Rect(0, 0, w, h), clarityOnlyPlan)

        val rightEdge63 = bmp.getPixel(60, 63)
        val rightEdge64 = bmp.getPixel(60, 64)
        val rightFlat = bmp.getPixel(100, 63)
        val leftEdge63 = bmp.getPixel(59, 63)
        val leftEdge64 = bmp.getPixel(59, 64)
        val leftFlat = bmp.getPixel(20, 63)

        assertTrue("Right edge must brighten above flat interior ($rightEdge63 vs $rightFlat)", Color.red(rightEdge63) > Color.red(rightFlat))
        assertTrue("Left edge must darken below flat interior ($leftEdge63 vs $leftFlat)", Color.red(leftEdge63) < Color.red(leftFlat))

        // Zero color fringing on neutral gray edge
        assertEquals(Color.red(rightEdge63), Color.green(rightEdge63))
        assertEquals(Color.green(rightEdge63), Color.blue(rightEdge63))
        assertEquals(Color.red(leftEdge63), Color.green(leftEdge63))
        assertEquals(Color.green(leftEdge63), Color.blue(leftEdge63))

        // Zero seam across the 64-row strip boundary (y = 63 vs y = 64)
        assertEquals("Strip boundary seam on right edge", rightEdge63, rightEdge64)
        assertEquals("Strip boundary seam on left edge", leftEdge63, leftEdge64)
    }

    @Test
    fun renderBlurredBackdropBitmap_preservesColorOnAllPanels() {
        val bmp = solidBitmap(120, 160, Color.rgb(200, 60, 40))

        val colorBlur = EinkImageOptimizer.renderBlurredBackdropBitmap(bmp, plan = null, isColorEink = true)
        assertTrue(maxOf(colorBlur.width, colorBlur.height) <= 48)
        val cp = colorBlur.getPixel(colorBlur.width / 2, colorBlur.height / 2)
        assertTrue("Color backdrop should retain chroma", abs(Color.red(cp) - Color.blue(cp)) > 80)

        val nonColorBlur = EinkImageOptimizer.renderBlurredBackdropBitmap(bmp, plan = null, isColorEink = false)
        assertTrue(maxOf(nonColorBlur.width, nonColorBlur.height) <= 48)
        val bp = nonColorBlur.getPixel(nonColorBlur.width / 2, nonColorBlur.height / 2)
        assertTrue("Non-color profile backdrop should still retain chroma", abs(Color.red(bp) - Color.blue(bp)) > 80)
    }

    @Test
    fun renderLockedPreviewBlurBitmap_downsamplesAndReducesEdgeContrast() {
        val w = 300
        val h = 400
        val sharp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        for (y in 0 until h) {
            for (x in 0 until w) {
                val color = if (((x / 6) + (y / 6)) % 2 == 0) Color.BLACK else Color.WHITE
                sharp.setPixel(x, y, color)
            }
        }

        val blurred = EinkImageOptimizer.renderLockedPreviewBlurBitmap(sharp)
        assertTrue(blurred.isMutable)
        assertEquals(Bitmap.Config.ARGB_8888, blurred.config)
        assertEquals(90, blurred.width)
        assertEquals(120, blurred.height)
        assertFalse(sharp.isRecycled)

        // Compare mean horizontal luminance gradient against a crisp 90x120 alternating pattern
        var blurredDiffSum = 0L
        var blurredPairs = 0L
        for (y in 4 until blurred.height - 4) {
            for (x in 4 until blurred.width - 5) {
                val p1 = Color.red(blurred.getPixel(x, y))
                val p2 = Color.red(blurred.getPixel(x + 1, y))
                blurredDiffSum += abs(p1 - p2)
                blurredPairs++
            }
        }
        val meanBlurredEdge = blurredDiffSum.toFloat() / blurredPairs.coerceAtLeast(1L)
        assertTrue(
            "Expected locked preview blur to soften high-frequency edges (< 35 luma/px), got $meanBlurredEdge",
            meanBlurredEdge < 35f
        )
        blurred.recycle()
        sharp.recycle()
    }

    @Test
    fun renderLockedPreviewBlurBitmap_handlesDegenerateAndSmallGeometriesWithoutCrashOrUpscale() {
        val cases = listOf(
            Triple(1, 1, 1 to 1),
            Triple(1000, 2, 120 to 1),
            Triple(2, 1000, 1 to 120),
            Triple(40, 60, 40 to 60)
        )
        for ((srcW, srcH, expectedDims) in cases) {
            val src = solidBitmap(srcW, srcH, Color.rgb(120, 140, 160))
            val out = EinkImageOptimizer.renderLockedPreviewBlurBitmap(src)
            assertTrue("Output must be mutable for ${srcW}x$srcH", out.isMutable)
            assertEquals(Bitmap.Config.ARGB_8888, out.config)
            assertEquals("Width mismatch for ${srcW}x$srcH", expectedDims.first, out.width)
            assertEquals("Height mismatch for ${srcW}x$srcH", expectedDims.second, out.height)
            assertFalse("Source must remain unrecycled for ${srcW}x$srcH", src.isRecycled)
            out.recycle()
            src.recycle()
        }
    }

    @Test
    fun previewRenderCache_reusesStage1AcrossMarginChanges_andHitsStage2OnRepeatedLookups() {
        PreviewRenderCache.clear()
        val src = solidBitmap(80, 120, Color.rgb(60, 85, 115))

        val first = PreviewRenderCache.getOrPrepare(
            sourceBitmap = src,
            isColorEink = true,
            applyEnhancement = true,
            marginColor = com.naofunyan.bookcover.preferences.MarginColor.WHITE,
            scaleMode = ScaleMode.FIT_CENTER,
            samplingEdges = MarginSamplingEdges.LEFT_RIGHT
        )
        val stage2Hit = PreviewRenderCache.peek(
            sourceBitmap = src,
            isColorEink = true,
            applyEnhancement = true,
            marginColor = com.naofunyan.bookcover.preferences.MarginColor.WHITE,
            scaleMode = ScaleMode.FIT_CENTER,
            samplingEdges = MarginSamplingEdges.LEFT_RIGHT
        )
        assertNotNull(stage2Hit)
        assertSame(first, stage2Hit)

        // Switching margin color must reuse Stage 1 enhanced displayBitmap without re-enhancing
        val autoPrepared = PreviewRenderCache.getOrPrepare(
            sourceBitmap = src,
            isColorEink = true,
            applyEnhancement = true,
            marginColor = com.naofunyan.bookcover.preferences.MarginColor.AUTO,
            scaleMode = ScaleMode.FIT_CENTER,
            samplingEdges = MarginSamplingEdges.LEFT_RIGHT
        )
        assertSame("Expected Stage 1 displayBitmap reuse across margin changes", first.displayBitmap, autoPrepared.displayBitmap)
        assertNotNull(autoPrepared.smartMarginSpec)

        // Toggling applyEnhancement invalidates Stage 1
        val unenhanced = PreviewRenderCache.getOrPrepare(
            sourceBitmap = src,
            isColorEink = true,
            applyEnhancement = false,
            marginColor = com.naofunyan.bookcover.preferences.MarginColor.AUTO,
            scaleMode = ScaleMode.FIT_CENTER,
            samplingEdges = MarginSamplingEdges.LEFT_RIGHT
        )
        assertNotSame(first.displayBitmap, unenhanced.displayBitmap)
        assertSame(src, unenhanced.displayBitmap)

        PreviewRenderCache.clear()
        assertNull(
            PreviewRenderCache.peek(
                sourceBitmap = src,
                isColorEink = true,
                applyEnhancement = false,
                marginColor = com.naofunyan.bookcover.preferences.MarginColor.AUTO,
                scaleMode = ScaleMode.FIT_CENTER,
                samplingEdges = MarginSamplingEdges.LEFT_RIGHT
            )
        )
    }

    @Test
    fun previewRenderCache_keepsPortraitCoverAndLandscapeWallpaperCachedSimultaneously() {
        PreviewRenderCache.clear()
        val portraitCover = solidBitmap(60, 80, Color.rgb(50, 90, 140))
        val landscapeWallpaper = solidBitmap(128, 72, Color.rgb(140, 80, 60))

        val coverPrepared = PreviewRenderCache.getOrPrepare(
            sourceBitmap = portraitCover,
            isColorEink = true,
            applyEnhancement = true,
            marginColor = com.naofunyan.bookcover.preferences.MarginColor.WHITE,
            scaleMode = ScaleMode.FIT_CENTER,
            samplingEdges = MarginSamplingEdges.LEFT_RIGHT
        )
        val wallpaperPrepared = PreviewRenderCache.getOrPrepare(
            sourceBitmap = landscapeWallpaper,
            isColorEink = true,
            applyEnhancement = false,
            marginColor = com.naofunyan.bookcover.preferences.MarginColor.BLACK,
            scaleMode = ScaleMode.FIT_CENTER,
            samplingEdges = MarginSamplingEdges.TOP_BOTTOM
        )

        // Alternating peeks must both hit without evicting each other
        assertSame(
            coverPrepared,
            PreviewRenderCache.peek(
                sourceBitmap = portraitCover,
                isColorEink = true,
                applyEnhancement = true,
                marginColor = com.naofunyan.bookcover.preferences.MarginColor.WHITE,
                scaleMode = ScaleMode.FIT_CENTER,
                samplingEdges = MarginSamplingEdges.LEFT_RIGHT
            )
        )
        assertSame(
            wallpaperPrepared,
            PreviewRenderCache.peek(
                sourceBitmap = landscapeWallpaper,
                isColorEink = true,
                applyEnhancement = false,
                marginColor = com.naofunyan.bookcover.preferences.MarginColor.BLACK,
                scaleMode = ScaleMode.FIT_CENTER,
                samplingEdges = MarginSamplingEdges.TOP_BOTTOM
            )
        )

        PreviewRenderCache.clear()
    }

    @Test
    fun previewRenderCache_peekStage1DisplayAndExpandedLruCapacity() {
        PreviewRenderCache.clear()
        val bitmaps = (0 until 8).map { i -> solidBitmap(40, 60, Color.rgb(30 + i * 20, 80, 120)) }
        val results = bitmaps.map { bmp ->
            PreviewRenderCache.getOrPrepare(
                sourceBitmap = bmp,
                isColorEink = true,
                applyEnhancement = true,
                marginColor = com.naofunyan.bookcover.preferences.MarginColor.AUTO,
                scaleMode = ScaleMode.FIT_CENTER,
                samplingEdges = MarginSamplingEdges.LEFT_RIGHT
            )
        }

        // All 8 entries must remain cached (capacity raised from 4 to 12)
        bitmaps.forEachIndexed { idx, bmp ->
            assertSame(
                results[idx],
                PreviewRenderCache.peek(
                    sourceBitmap = bmp,
                    isColorEink = true,
                    applyEnhancement = true,
                    marginColor = com.naofunyan.bookcover.preferences.MarginColor.AUTO,
                    scaleMode = ScaleMode.FIT_CENTER,
                    samplingEdges = MarginSamplingEdges.LEFT_RIGHT
                )
            )
            assertSame(
                results[idx].displayBitmap,
                PreviewRenderCache.peekStage1Display(
                    sourceBitmap = bmp,
                    isColorEink = true,
                    applyEnhancement = true
                )
            )
            assertNull(
                PreviewRenderCache.peekStage1Display(
                    sourceBitmap = bmp,
                    isColorEink = true,
                    applyEnhancement = false
                )
            )
        }

        PreviewRenderCache.clear()
        assertNull(
            PreviewRenderCache.peekStage1Display(
                sourceBitmap = bitmaps.first(),
                isColorEink = true,
                applyEnhancement = true
            )
        )
    }
}
