package com.naofunyan.bookcover.renderer

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color
import com.naofunyan.bookcover.data.ReadingProgress
import com.naofunyan.bookcover.preferences.MarginColor
import com.naofunyan.bookcover.preferences.ProgressFormat
import com.naofunyan.bookcover.preferences.ProgressOverlayPosition
import com.naofunyan.bookcover.preferences.ProgressOverlayStyle
import com.naofunyan.bookcover.preferences.ScaleMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class)
class EinkCanvasRendererSmartTest {

    private fun solidCover(w: Int, h: Int, color: Int): Bitmap =
        Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply { eraseColor(color) }

    private fun busyCover(): Bitmap {
        val size = 120
        return Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888).apply {
            for (y in 0 until size) {
                for (x in 0 until size) {
                    val c = when (((x / 10) + (y / 10)) % 3) {
                        0 -> Color.rgb(220, 40, 40)
                        1 -> Color.rgb(30, 190, 60)
                        else -> Color.rgb(20, 50, 220)
                    }
                    setPixel(x, y, c)
                }
            }
        }
    }

    @Test
    fun autoMarginSolidCover_matchesEnhancedCoverEdgeWithZeroSeam() {
        val darkColor = Color.rgb(35, 55, 75)
        val source = solidCover(100, 100, darkColor)
        val rendered = EinkCanvasRenderer.renderCover(
            sourceBitmap = source,
            panelWidth = 200,
            panelHeight = 300,
            scaleMode = ScaleMode.FIT_CENTER,
            marginColor = MarginColor.AUTO,
            isColorEink = true,
            einkEnhancementEnabled = true
        )
        try {
            val marginPixel = rendered.getPixel(100, 10)
            val coverEdgePixel = rendered.getPixel(100, 105)
            assertEquals("Solid Auto margin must match enhanced cover edge with zero seam", coverEdgePixel, marginPixel)
        } finally {
            rendered.recycle()
            source.recycle()
        }
    }

    @Test
    fun autoMarginBusyCover_usesBlurredBackdropInFitCenter_including90DegreeRotation() {
        val source = busyCover()
        val rendered = EinkCanvasRenderer.renderCover(
            sourceBitmap = source,
            panelWidth = 200,
            panelHeight = 300,
            scaleMode = ScaleMode.FIT_CENTER,
            marginColor = MarginColor.AUTO,
            rotationDegrees = 90,
            isColorEink = true,
            einkEnhancementEnabled = true
        )
        try {
            // Top margin should be filled with blurred backdrop (not solid white/black)
            val marginSampleA = rendered.getPixel(30, 15)
            val marginSampleB = rendered.getPixel(170, 285)
            assertNotEquals(Color.WHITE, marginSampleA)
            assertNotEquals(Color.BLACK, marginSampleA)
            assertNotEquals(Color.WHITE, marginSampleB)
            assertNotEquals(Color.BLACK, marginSampleB)
        } finally {
            rendered.recycle()
            source.recycle()
        }
    }

    @Test
    fun autoMarginFramed_usesSolidGalleryMatAndContrastFlippedBorder() {
        val lightSource = solidCover(100, 150, Color.rgb(225, 220, 210))
        val lightRendered = EinkCanvasRenderer.renderCover(
            sourceBitmap = lightSource,
            panelWidth = 200,
            panelHeight = 300,
            scaleMode = ScaleMode.FRAMED,
            marginColor = MarginColor.AUTO,
            isColorEink = true,
            einkEnhancementEnabled = false
        )
        val darkSource = solidCover(100, 150, Color.rgb(25, 30, 40))
        val darkRendered = EinkCanvasRenderer.renderCover(
            sourceBitmap = darkSource,
            panelWidth = 200,
            panelHeight = 300,
            scaleMode = ScaleMode.FRAMED,
            marginColor = MarginColor.AUTO,
            isColorEink = true,
            einkEnhancementEnabled = false
        )
        try {
            assertEquals(Color.BLACK, EinkImageOptimizer.contrastStrokeColor(lightRendered.getPixel(5, 5)))
            assertEquals(Color.WHITE, EinkImageOptimizer.contrastStrokeColor(darkRendered.getPixel(5, 5)))
        } finally {
            lightRendered.recycle()
            darkRendered.recycle()
            lightSource.recycle()
            darkSource.recycle()
        }
    }

    @Test
    fun autoMarginCleanSidedCoverWithBusyBottom_rendersSeamlessSolidSideMarginsWithoutHairline() {
        val edgeColor = Color.rgb(225, 224, 220)
        val source = solidCover(120, 200, edgeColor)
        // Busy colorful bottom edge (must be ignored for pillarboxed FIT_CENTER)
        for (y in 160 until 200) {
            for (x in 0 until 120) {
                val c = when ((x / 8) % 3) {
                    0 -> Color.rgb(210, 40, 45)
                    1 -> Color.rgb(35, 160, 75)
                    else -> Color.rgb(25, 55, 200)
                }
                source.setPixel(x, y, c)
            }
        }
        val rendered = EinkCanvasRenderer.renderCover(
            sourceBitmap = source,
            panelWidth = 240,
            panelHeight = 240,
            scaleMode = ScaleMode.FIT_CENTER,
            marginColor = MarginColor.AUTO,
            isColorEink = true,
            einkEnhancementEnabled = false
        )
        try {
            // Placement is x=[48..192], y=[0..240]; check left margin and hairline slot (x=47)
            assertEquals(edgeColor, rendered.getPixel(10, 120))
            assertEquals("No vertical hairline should be drawn on solid side margin", edgeColor, rendered.getPixel(47, 120))
            assertEquals(edgeColor, rendered.getPixel(192, 120))
            assertEquals(edgeColor, rendered.getPixel(230, 120))
        } finally {
            rendered.recycle()
            source.recycle()
        }
    }

    @Test
    fun postScaleOptimization_clampsCenterCrop_preservesTransparentMargins_andLeavesOverlayUntouched() {
        val tallSource = solidCover(100, 260, Color.rgb(45, 65, 85))
        val cropped = EinkCanvasRenderer.renderCover(
            sourceBitmap = tallSource,
            panelWidth = 180,
            panelHeight = 240,
            scaleMode = ScaleMode.CENTER_CROP,
            marginColor = MarginColor.WHITE,
            isColorEink = true,
            einkEnhancementEnabled = true
        )
        assertEquals(180, cropped.width)
        assertEquals(240, cropped.height)
        cropped.recycle()
        tallSource.recycle()

        // Truly transparent PNG preserves white margin outside transparent areas without double enhancement
        val transparent = Bitmap.createBitmap(100, 100, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.TRANSPARENT)
            for (y in 25 until 75) {
                for (x in 25 until 75) {
                    setPixel(x, y, Color.rgb(40, 60, 80))
                }
            }
        }
        val renderedTrans = EinkCanvasRenderer.renderCover(
            sourceBitmap = transparent,
            panelWidth = 200,
            panelHeight = 200,
            scaleMode = ScaleMode.FIT_CENTER,
            marginColor = MarginColor.WHITE,
            isColorEink = false,
            einkEnhancementEnabled = true
        )
        try {
            assertEquals(Color.WHITE, renderedTrans.getPixel(10, 10))
            // Apply progress overlay afterward and confirm pure 1-bit white/black strip remains untouched
            EinkCanvasRenderer.renderProgressOverlay(
                bitmap = renderedTrans,
                progress = ReadingProgress(50, 100, 50),
                style = ProgressOverlayStyle.EDGE_BAR,
                format = ProgressFormat.PERCENT,
                position = ProgressOverlayPosition.BOTTOM
            )
            assertEquals(Color.BLACK, renderedTrans.getPixel(5, 198))
            assertEquals(Color.WHITE, renderedTrans.getPixel(195, 198))
            val center = renderedTrans.getPixel(100, 100)
            assertTrue("Center opaque pixel should be grayscale", Color.red(center) == Color.green(center))
        } finally {
            renderedTrans.recycle()
            transparent.recycle()
        }
    }
}
