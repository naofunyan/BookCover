package com.naofunyan.bookcover.renderer

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color
import com.naofunyan.bookcover.data.ReadingProgress
import com.naofunyan.bookcover.preferences.MarginColor
import com.naofunyan.bookcover.preferences.OwnerInfoPosition
import com.naofunyan.bookcover.preferences.ProgressFormat
import com.naofunyan.bookcover.preferences.ProgressOverlayPosition
import com.naofunyan.bookcover.preferences.ProgressOverlayStyle
import com.naofunyan.bookcover.preferences.SyncPreferences
import com.naofunyan.bookcover.preferences.TypographicStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class)
class StandbyOverlaysRendererTest {

    private fun rectsIntersect(a: PlacementRect, b: PlacementRect): Boolean =
        a.left < b.right && a.right > b.left && a.top < b.bottom && a.bottom > b.top

    @Test
    fun computeOwnerInfoPlacement_zeroIntersectionAcrossAllProgressCombinations() {
        val canvasW = 1264f
        val canvasH = 1680f
        val sampleProgress = ReadingProgress(currentPage = 192, totalPages = 300, percentage = 64)
        val texts = listOf(
            "alex@example.com",
            "x".repeat(SyncPreferences.MAX_OWNER_INFO_LENGTH)
        )

        for (text in texts) {
            for (ownerPos in OwnerInfoPosition.entries) {
                for (progStyle in ProgressOverlayStyle.entries) {
                    for (progPos in ProgressOverlayPosition.optionsFor(progStyle)) {
                        val progBounds = EinkCanvasRenderer.computeProgressOverlayBounds(
                            canvasWidth = canvasW,
                            canvasHeight = canvasH,
                            progress = sampleProgress,
                            style = progStyle,
                            format = ProgressFormat.PERCENT,
                            position = progPos,
                            measureTextSize = { label, size -> label.length * size * 0.6f to size }
                        )
                        assertNotNull(progBounds)
                        val layout = EinkCanvasRenderer.computeOwnerInfoPlacement(
                            canvasWidth = canvasW,
                            canvasHeight = canvasH,
                            text = text,
                            position = ownerPos,
                            style = OwnerInfoStyle.PILL,
                            progressStyle = progStyle,
                            progressPosition = progPos,
                            progressBounds = progBounds,
                            measureTextWidth = { str, size -> str.length * size * 0.6f }
                        )
                        assertNotNull("Expected layout for $text / $ownerPos / $progStyle / $progPos", layout)
                        assertFalse(
                            "Overlap for len=${text.length} owner=$ownerPos prog=$progStyle($progPos): ${layout!!.rect} vs $progBounds",
                            rectsIntersect(layout.rect, progBounds!!)
                        )
                        assertTrue(layout.rect.left >= 0f && layout.rect.right <= canvasW)
                        assertTrue(layout.rect.top >= 0f && layout.rect.bottom <= canvasH)
                    }
                }
            }
        }
    }

    @Test
    fun computeOwnerInfoPlacement_docksSideBySideWithCornerPillAndBookmark() {
        val canvasW = 1264f
        val canvasH = 1680f
        val unit = minOf(canvasW, canvasH)
        val gap = (unit * 0.018f).coerceAtLeast(10f)
        val progress = ReadingProgress(currentPage = 168, totalPages = 300, percentage = 56)

        val bottomRightBounds = EinkCanvasRenderer.computeProgressOverlayBounds(
            canvasWidth = canvasW,
            canvasHeight = canvasH,
            progress = progress,
            style = ProgressOverlayStyle.CORNER_PILL,
            format = ProgressFormat.PERCENT,
            position = ProgressOverlayPosition.BOTTOM_RIGHT,
            measureTextSize = { label, size -> label.length * size * 0.6f to size }
        )!!
        val shadowOffset = (unit * 0.0045f).coerceAtLeast(3f)
        val dockedLeft = EinkCanvasRenderer.computeOwnerInfoPlacement(
            canvasWidth = canvasW,
            canvasHeight = canvasH,
            text = "x".repeat(SyncPreferences.MAX_OWNER_INFO_LENGTH),
            position = OwnerInfoPosition.BOTTOM,
            style = OwnerInfoStyle.PILL,
            progressStyle = ProgressOverlayStyle.CORNER_PILL,
            progressPosition = ProgressOverlayPosition.BOTTOM_RIGHT,
            progressBounds = bottomRightBounds,
            progressCardBottomInset = shadowOffset,
            measureTextWidth = { str, size -> str.length * size * 0.6f }
        )!!
        assertTrue("Expected left-aligned dock beside BOTTOM_RIGHT pill", dockedLeft.rect.right <= bottomRightBounds.left - gap + 0.5f)
        assertTrue("Expected shared vertical band with BOTTOM_RIGHT pill", dockedLeft.rect.bottom > bottomRightBounds.top && dockedLeft.rect.top < bottomRightBounds.bottom)
        assertTrue(dockedLeft.rect.left < bottomRightBounds.left)
        assertEquals(bottomRightBounds.top, dockedLeft.rect.top, 0.5f)
        assertEquals(bottomRightBounds.bottom - shadowOffset, dockedLeft.rect.bottom, 0.5f)

        val bottomLeftBounds = EinkCanvasRenderer.computeProgressOverlayBounds(
            canvasWidth = canvasW,
            canvasHeight = canvasH,
            progress = progress,
            style = ProgressOverlayStyle.CORNER_PILL,
            format = ProgressFormat.PERCENT,
            position = ProgressOverlayPosition.BOTTOM_LEFT,
            measureTextSize = { label, size -> label.length * size * 0.6f to size }
        )!!
        val dockedRight = EinkCanvasRenderer.computeOwnerInfoPlacement(
            canvasWidth = canvasW,
            canvasHeight = canvasH,
            text = "alex@example.com",
            position = OwnerInfoPosition.BOTTOM,
            style = OwnerInfoStyle.PILL,
            progressStyle = ProgressOverlayStyle.CORNER_PILL,
            progressPosition = ProgressOverlayPosition.BOTTOM_LEFT,
            progressBounds = bottomLeftBounds,
            progressCardBottomInset = shadowOffset,
            measureTextWidth = { str, size -> str.length * size * 0.6f }
        )!!
        assertTrue("Expected right-aligned dock beside BOTTOM_LEFT pill", dockedRight.rect.left >= bottomLeftBounds.right + gap - 0.5f)
        assertTrue("Expected shared vertical band with BOTTOM_LEFT pill", dockedRight.rect.bottom > bottomLeftBounds.top && dockedRight.rect.top < bottomLeftBounds.bottom)
        assertEquals(bottomLeftBounds.top, dockedRight.rect.top, 0.5f)
        assertEquals(bottomLeftBounds.bottom - shadowOffset, dockedRight.rect.bottom, 0.5f)

        val completeProgress = progress.copy(isMarkedComplete = true)
        val completeBounds = EinkCanvasRenderer.computeProgressOverlayBounds(
            canvasWidth = canvasW,
            canvasHeight = canvasH,
            progress = completeProgress,
            style = ProgressOverlayStyle.CORNER_PILL,
            format = ProgressFormat.PERCENT,
            position = ProgressOverlayPosition.BOTTOM_RIGHT,
            completeLabel = "COMPLETE",
            measureTextSize = { label, size -> label.length * size * 0.6f to size }
        )!!
        val dockedComplete = EinkCanvasRenderer.computeOwnerInfoPlacement(
            canvasWidth = canvasW,
            canvasHeight = canvasH,
            text = "alex@example.com",
            position = OwnerInfoPosition.BOTTOM,
            style = OwnerInfoStyle.PILL,
            progressStyle = ProgressOverlayStyle.CORNER_PILL,
            progressPosition = ProgressOverlayPosition.BOTTOM_RIGHT,
            progressBounds = completeBounds,
            progressCardBottomInset = shadowOffset,
            measureTextWidth = { str, size -> str.length * size * 0.6f }
        )!!
        assertEquals(completeBounds.top, dockedComplete.rect.top, 0.5f)
        assertEquals(completeBounds.bottom - shadowOffset, dockedComplete.rect.bottom, 0.5f)

        val bookmarkBounds = EinkCanvasRenderer.computeProgressOverlayBounds(
            canvasWidth = canvasW,
            canvasHeight = canvasH,
            progress = progress,
            style = ProgressOverlayStyle.BOOKMARK,
            format = ProgressFormat.PERCENT,
            position = ProgressOverlayPosition.TOP_RIGHT,
            measureTextSize = { label, size -> label.length * size * 0.6f to size }
        )!!
        val dockedBookmark = EinkCanvasRenderer.computeOwnerInfoPlacement(
            canvasWidth = canvasW,
            canvasHeight = canvasH,
            text = "alex@example.com",
            position = OwnerInfoPosition.TOP,
            style = OwnerInfoStyle.PILL,
            progressStyle = ProgressOverlayStyle.BOOKMARK,
            progressPosition = ProgressOverlayPosition.TOP_RIGHT,
            progressBounds = bookmarkBounds,
            measureTextWidth = { str, size -> str.length * size * 0.6f }
        )!!
        assertTrue("Expected left-aligned dock beside TOP_RIGHT bookmark", dockedBookmark.rect.right <= bookmarkBounds.left - gap + 0.5f)
        assertTrue("Expected top-flush hanging tab style beside bookmark", dockedBookmark.isTopFlushTab)
        assertEquals(0f, dockedBookmark.rect.top, 0.5f)
        assertEquals(unit * 0.055f, dockedBookmark.rect.left, 0.5f)
        assertTrue("Expected slimmer height than bookmark", dockedBookmark.rect.bottom < bookmarkBounds.bottom)

        val bookmarkLeftBounds = EinkCanvasRenderer.computeProgressOverlayBounds(
            canvasWidth = canvasW,
            canvasHeight = canvasH,
            progress = progress,
            style = ProgressOverlayStyle.BOOKMARK,
            format = ProgressFormat.PERCENT,
            position = ProgressOverlayPosition.TOP_LEFT,
            measureTextSize = { label, size -> label.length * size * 0.6f to size }
        )!!
        val dockedBookmarkLeft = EinkCanvasRenderer.computeOwnerInfoPlacement(
            canvasWidth = canvasW,
            canvasHeight = canvasH,
            text = "alex@example.com",
            position = OwnerInfoPosition.TOP,
            style = OwnerInfoStyle.PILL,
            progressStyle = ProgressOverlayStyle.BOOKMARK,
            progressPosition = ProgressOverlayPosition.TOP_LEFT,
            progressBounds = bookmarkLeftBounds,
            measureTextWidth = { str, size -> str.length * size * 0.6f }
        )!!
        assertTrue("Expected right-aligned dock beside TOP_LEFT bookmark", dockedBookmarkLeft.rect.left >= bookmarkLeftBounds.right + gap - 0.5f)
        assertTrue("Expected top-flush hanging tab style beside TOP_LEFT bookmark", dockedBookmarkLeft.isTopFlushTab)
        assertEquals(0f, dockedBookmarkLeft.rect.top, 0.5f)
        assertEquals(canvasW - unit * 0.055f, dockedBookmarkLeft.rect.right, 0.5f)
    }

    @Test
    fun computeOwnerInfoPlacement_clampsInsideVerticalEdgeBarsAndEditorialFrames() {
        val canvasW = 1264f
        val canvasH = 1680f
        val longText = "If found please call +1-555-0100 or email very.long@example.com"

        val leftBarBounds = PlacementRect(0f, 0f, 24f, canvasH)
        val leftLayout = EinkCanvasRenderer.computeOwnerInfoPlacement(
            canvasWidth = canvasW,
            canvasHeight = canvasH,
            text = longText,
            position = OwnerInfoPosition.BOTTOM,
            style = OwnerInfoStyle.PILL,
            progressStyle = ProgressOverlayStyle.EDGE_BAR,
            progressPosition = ProgressOverlayPosition.LEFT,
            progressBounds = leftBarBounds,
            measureTextWidth = { str, size -> str.length * size * 0.65f }
        )!!
        assertTrue(leftLayout.rect.left > leftBarBounds.right)

        val rightBarBounds = PlacementRect(canvasW - 24f, 0f, canvasW, canvasH)
        val rightLayout = EinkCanvasRenderer.computeOwnerInfoPlacement(
            canvasWidth = canvasW,
            canvasHeight = canvasH,
            text = longText,
            position = OwnerInfoPosition.TOP,
            style = OwnerInfoStyle.PILL,
            progressStyle = ProgressOverlayStyle.EDGE_BAR,
            progressPosition = ProgressOverlayPosition.RIGHT,
            progressBounds = rightBarBounds,
            measureTextWidth = { str, size -> str.length * size * 0.65f }
        )!!
        assertTrue(rightLayout.rect.right < rightBarBounds.left)

        val unit = minOf(canvasW, canvasH)
        val flyleafInset = unit * EinkCanvasRenderer.FLYLEAF_INNER_MARGIN_FRACTION
        val flyleafLayout = EinkCanvasRenderer.computeOwnerInfoPlacement(
            canvasWidth = canvasW,
            canvasHeight = canvasH,
            text = "alex@example.com",
            position = OwnerInfoPosition.BOTTOM,
            style = OwnerInfoStyle.EDITORIAL_BORDERLESS,
            frameInsetFraction = EinkCanvasRenderer.FLYLEAF_INNER_MARGIN_FRACTION,
            measureTextWidth = { str, size -> str.length * size * 0.6f }
        )!!
        assertTrue(flyleafLayout.rect.left > flyleafInset)
        assertTrue(flyleafLayout.rect.right < canvasW - flyleafInset)
        assertTrue(flyleafLayout.rect.bottom < canvasH - flyleafInset)

        val typoInset = unit * EinkCanvasRenderer.TYPOGRAPHIC_INNER_MARGIN_FRACTION
        val typoLayout = EinkCanvasRenderer.computeOwnerInfoPlacement(
            canvasWidth = canvasW,
            canvasHeight = canvasH,
            text = "alex@example.com",
            position = OwnerInfoPosition.TOP,
            style = OwnerInfoStyle.EDITORIAL_BORDERLESS,
            frameInsetFraction = EinkCanvasRenderer.TYPOGRAPHIC_INNER_MARGIN_FRACTION,
            measureTextWidth = { str, size -> str.length * size * 0.6f }
        )!!
        assertTrue(typoLayout.rect.left > typoInset)
        assertTrue(typoLayout.rect.right < canvasW - typoInset)
        assertTrue(typoLayout.rect.top > typoInset)

        assertNull(
            EinkCanvasRenderer.computeOwnerInfoPlacement(
                canvasWidth = canvasW,
                canvasHeight = canvasH,
                text = "   \n\t  ",
                position = OwnerInfoPosition.BOTTOM,
                measureTextWidth = { str, size -> str.length * size * 0.6f }
            )
        )
    }

    @Test
    fun renderProgressOverlay_completeStatesFillBarsAndKeepStandardCornerPill() {
        val w = 600
        val h = 800
        val earlyComplete = ReadingProgress(currentPage = 285, totalPages = 300, percentage = 95, isMarkedComplete = true)

        // EDGE_BAR fills 100% when isMarkedComplete = true
        val edgeBmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        edgeBmp.eraseColor(Color.WHITE)
        val edgeBounds = EinkCanvasRenderer.renderProgressOverlay(
            bitmap = edgeBmp,
            progress = earlyComplete,
            style = ProgressOverlayStyle.EDGE_BAR,
            format = ProgressFormat.PERCENT,
            position = ProgressOverlayPosition.BOTTOM
        )
        assertNotNull(edgeBounds)
        assertEquals(Color.BLACK, edgeBmp.getPixel(w - 4, h - 4))
        edgeBmp.recycle()

        // CORNER_PILL keeps standard white background, black border, and drop shadow
        val pillBmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        pillBmp.eraseColor(Color.WHITE)
        val pillBounds = EinkCanvasRenderer.renderProgressOverlay(
            bitmap = pillBmp,
            progress = earlyComplete,
            style = ProgressOverlayStyle.CORNER_PILL,
            format = ProgressFormat.PERCENT,
            position = ProgressOverlayPosition.BOTTOM_RIGHT,
            completeLabel = "COMPLETE"
        )!!
        assertEquals(Color.BLACK, pillBmp.getPixel(pillBounds.left.toInt() + 1, pillBounds.top.toInt() + 1))
        assertEquals(Color.WHITE, pillBmp.getPixel(pillBounds.left.toInt() + 6, pillBounds.top.toInt() + 6))
        assertEquals(Color.BLACK, pillBmp.getPixel(pillBounds.right.toInt() - 1, pillBounds.bottom.toInt() - 1))
        pillBmp.recycle()

        // FOOTER fills full track width when marked complete
        val footerBmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        footerBmp.eraseColor(Color.WHITE)
        val footerLayout = EinkCanvasRenderer.computeFooterOverlayLayout(w.toFloat(), h.toFloat(), isTop = false)
        EinkCanvasRenderer.renderProgressOverlay(
            bitmap = footerBmp,
            progress = earlyComplete,
            style = ProgressOverlayStyle.FOOTER,
            format = ProgressFormat.PERCENT,
            position = ProgressOverlayPosition.BOTTOM,
            completeLabel = "COMPLETE"
        )
        val trackMidY = ((footerLayout.trackTop + footerLayout.trackBottom) / 2f).toInt()
        assertEquals(Color.BLACK, footerBmp.getPixel(w - 5, trackMidY))
        footerBmp.recycle()

        // BOOKMARK stays compact (~17-25% on small 600px test width, no clipping) in EN and VI
        for (label in listOf("COMPLETE", "HOÀN THÀNH")) {
            val bmBmp = Bitmap.createBitmap(1264, 1680, Bitmap.Config.ARGB_8888)
            bmBmp.eraseColor(Color.WHITE)
            val bmBounds = EinkCanvasRenderer.renderProgressOverlay(
                bitmap = bmBmp,
                progress = earlyComplete,
                style = ProgressOverlayStyle.BOOKMARK,
                format = ProgressFormat.PERCENT,
                position = ProgressOverlayPosition.TOP_RIGHT,
                completeLabel = label
            )!!
            assertTrue("Bookmark width too wide for $label: ${bmBounds.width / 1264f}", bmBounds.width / 1264f <= 0.30f)
            assertTrue(bmBounds.left >= 0f && bmBounds.right <= 1264f)
            bmBmp.recycle()
        }
    }

    @Test
    fun renderOwnerInfoOverlay_rendersPillAndEditorialBorderlessStyles() {
        val w = 600
        val h = 800

        // PILL draws white interior + thin crisp black border with NO drop shadow
        val pillBmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        pillBmp.eraseColor(Color.GRAY)
        val pillRect = EinkCanvasRenderer.renderOwnerInfoOverlay(
            bitmap = pillBmp,
            text = "alex@example.com",
            position = OwnerInfoPosition.BOTTOM,
            style = OwnerInfoStyle.PILL
        )!!
        assertEquals(Color.BLACK, pillBmp.getPixel(pillRect.left.toInt() + 1, pillRect.top.toInt() + 1))
        assertEquals(Color.GRAY, pillBmp.getPixel((pillRect.right + 2).toInt().coerceAtMost(w - 1), (pillRect.bottom + 2).toInt().coerceAtMost(h - 1)))
        pillBmp.recycle()

        // BOOKMARK (TOP_RIGHT) + TOP Owner Info draws flush top hanging tab (left/bottom/right borders only)
        val tabBmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        tabBmp.eraseColor(Color.GRAY)
        val bmBounds = EinkCanvasRenderer.computeProgressOverlayBounds(
            canvasWidth = w.toFloat(),
            canvasHeight = h.toFloat(),
            progress = ReadingProgress(currentPage = 56, totalPages = 100, percentage = 56),
            style = ProgressOverlayStyle.BOOKMARK,
            format = ProgressFormat.PERCENT,
            position = ProgressOverlayPosition.TOP_RIGHT,
            measureTextSize = { label, size -> label.length * size * 0.6f to size }
        )!!
        val tabRect = EinkCanvasRenderer.renderOwnerInfoOverlay(
            bitmap = tabBmp,
            text = "alex@example.com",
            position = OwnerInfoPosition.TOP,
            style = OwnerInfoStyle.PILL,
            progressStyle = ProgressOverlayStyle.BOOKMARK,
            progressPosition = ProgressOverlayPosition.TOP_RIGHT,
            progressBounds = bmBounds
        )!!
        assertEquals(0f, tabRect.top, 0.5f)
        val tabCenterX = ((tabRect.left + tabRect.right) / 2f).toInt()
        val tabMidY = ((tabRect.top + tabRect.bottom) / 2f).toInt()
        assertEquals(Color.WHITE, tabBmp.getPixel(tabCenterX, 0))
        assertEquals(Color.BLACK, tabBmp.getPixel(tabRect.left.toInt(), tabMidY))
        assertEquals(Color.BLACK, tabBmp.getPixel(tabCenterX, (tabRect.bottom - 1f).toInt()))
        tabBmp.recycle()

        // Dark typographic cover + bottom FOOTER keeps Owner Info cleanly stacked above the footer bar
        val darkTypo = EinkCanvasRenderer.renderTypographicCover(
            title = "Sample",
            author = "Author",
            formatBadge = "EPUB",
            panelWidth = w,
            panelHeight = h,
            marginColor = MarginColor.BLACK,
            footerLabel = ""
        )
        val progress = ReadingProgress(currentPage = 56, totalPages = 100, percentage = 56)
        val footerBounds = EinkCanvasRenderer.renderProgressOverlay(
            bitmap = darkTypo,
            progress = progress,
            style = ProgressOverlayStyle.FOOTER,
            format = ProgressFormat.PERCENT,
            position = ProgressOverlayPosition.BOTTOM
        )!!
        val stackedRect = EinkCanvasRenderer.renderOwnerInfoOverlay(
            bitmap = darkTypo,
            text = "alex@example.com",
            position = OwnerInfoPosition.BOTTOM,
            style = OwnerInfoStyle.EDITORIAL_BORDERLESS,
            isDarkBackground = true,
            progressStyle = ProgressOverlayStyle.FOOTER,
            progressPosition = ProgressOverlayPosition.BOTTOM,
            progressBounds = footerBounds,
            frameInsetFraction = EinkCanvasRenderer.TYPOGRAPHIC_INNER_MARGIN_FRACTION
        )!!
        assertTrue(
            "Expected Owner Info above bottom FOOTER ($stackedRect vs $footerBounds)",
            stackedRect.bottom < footerBounds.top
        )
        darkTypo.recycle()

        // EDITORIAL_BORDERLESS has no solid box/shadow around text on dark standby cover
        val darkStandby = EinkCanvasRenderer.renderPrivacyStandbyCover(
            panelWidth = w,
            panelHeight = h,
            marginColor = MarginColor.BLACK
        )
        val bgPixelBefore = darkStandby.getPixel(w / 2, (h * 0.85f).toInt())
        val edRect = EinkCanvasRenderer.renderOwnerInfoOverlay(
            bitmap = darkStandby,
            text = "alex@example.com",
            position = OwnerInfoPosition.BOTTOM,
            style = OwnerInfoStyle.EDITORIAL_BORDERLESS,
            isDarkBackground = true,
            frameInsetFraction = EinkCanvasRenderer.FLYLEAF_INNER_MARGIN_FRACTION
        )!!
        // Top-left corner pixel of editorial borderless region stays dark background (no white fill/border)
        assertEquals(bgPixelBefore, darkStandby.getPixel(edRect.left.toInt(), edRect.top.toInt()))
        assertTrue(
            "Expected crisp WHITE ink pixels inside dark EDITORIAL_BORDERLESS region",
            countExactColorPixels(darkStandby, Color.WHITE, edRect.left.toInt(), edRect.top.toInt(), edRect.right.toInt(), edRect.bottom.toInt()) > 0
        )
        darkStandby.recycle()

        // Crisp BLACK ink pixels on light typographic cover for EDITORIAL_BORDERLESS
        val lightTypo = EinkCanvasRenderer.renderTypographicCover(
            title = "Sample",
            author = "Author",
            formatBadge = "EPUB",
            panelWidth = w,
            panelHeight = h,
            marginColor = MarginColor.WHITE,
            footerLabel = ""
        )
        val lightEdRect = EinkCanvasRenderer.renderOwnerInfoOverlay(
            bitmap = lightTypo,
            text = "alex@example.com",
            position = OwnerInfoPosition.BOTTOM,
            style = OwnerInfoStyle.EDITORIAL_BORDERLESS,
            isDarkBackground = false,
            frameInsetFraction = EinkCanvasRenderer.TYPOGRAPHIC_INNER_MARGIN_FRACTION
        )!!
        assertEquals(Color.WHITE, lightTypo.getPixel(lightEdRect.left.toInt(), lightEdRect.top.toInt()))
        assertTrue(
            "Expected crisp BLACK ink pixels inside light EDITORIAL_BORDERLESS region",
            countExactColorPixels(lightTypo, Color.BLACK, lightEdRect.left.toInt(), lightEdRect.top.toInt(), lightEdRect.right.toInt(), lightEdRect.bottom.toInt()) > 0
        )
        lightTypo.recycle()

        // Typographic cover suppresses bottom footer text when footerLabel is blank
        val unit = minOf(w, h).toFloat()
        val innerMargin = unit * EinkCanvasRenderer.TYPOGRAPHIC_INNER_MARGIN_FRACTION
        val footerY = (h - innerMargin - h * 0.04f).toInt()
        val scanTop = (footerY - 22).coerceAtLeast(0)
        val scanBottom = (footerY + 6).coerceAtMost(h - 1)
        val scanLeft = (w * 0.25f).toInt()
        val scanRight = (w * 0.75f).toInt()

        val typoWithFooter = EinkCanvasRenderer.renderTypographicCover(
            title = "Sample",
            author = "Author",
            formatBadge = "EPUB",
            panelWidth = w,
            panelHeight = h,
            marginColor = MarginColor.WHITE,
            footerLabel = "NEOREADER ACTIVE DOCUMENT"
        )
        val typoNoFooter = EinkCanvasRenderer.renderTypographicCover(
            title = "Sample",
            author = "Author",
            formatBadge = "EPUB",
            panelWidth = w,
            panelHeight = h,
            marginColor = MarginColor.WHITE,
            footerLabel = ""
        )
        var hasDarkWithFooter = false
        var hasDarkNoFooter = false
        for (y in scanTop..scanBottom) {
            for (x in scanLeft..scanRight) {
                if (typoWithFooter.getPixel(x, y) != Color.WHITE) hasDarkWithFooter = true
                if (typoNoFooter.getPixel(x, y) != Color.WHITE) hasDarkNoFooter = true
            }
        }
        assertTrue("Expected footer text pixels when footerLabel is non-empty", hasDarkWithFooter)
        assertFalse("Expected blank footer band when footerLabel is empty", hasDarkNoFooter)
        typoWithFooter.recycle()
        typoNoFooter.recycle()
    }

    @Test
    fun computeOverlayUnit_boostsTallMobilePortraitWithoutChangingTabletsOrLandscape() {
        assertEquals(1264f, EinkCanvasRenderer.computeOverlayUnit(1264f, 1680f), 0.5f)
        assertEquals(1264f, EinkCanvasRenderer.computeOverlayUnit(1680f, 1264f), 0.5f)
        assertEquals(824f, EinkCanvasRenderer.computeOverlayUnit(1648f, 824f), 0.5f)

        val palmaUnit = EinkCanvasRenderer.computeOverlayUnit(824f, 1648f)
        assertTrue(
            "Expected Palma portrait unit ($palmaUnit) in 1.20x..1.25x of short side",
            palmaUnit in (824f * 1.20f)..(824f * 1.25f)
        )
        assertEquals(1080f * 1.25f, EinkCanvasRenderer.computeOverlayUnit(1080f, 2400f), 0.5f)

        // Verify 9:20 phone ratio docks CORNER_PILL and BOOKMARK cleanly with boosted unit
        val phoneW = 1080f
        val phoneH = 2400f
        val phoneUnit = EinkCanvasRenderer.computeOverlayUnit(phoneW, phoneH)
        val phoneShadow = (phoneUnit * 0.0045f).coerceAtLeast(3f)
        val progress = ReadingProgress(currentPage = 0, totalPages = 300, percentage = 0)

        val pillBounds = EinkCanvasRenderer.computeProgressOverlayBounds(
            canvasWidth = phoneW,
            canvasHeight = phoneH,
            progress = progress,
            style = ProgressOverlayStyle.CORNER_PILL,
            format = ProgressFormat.PERCENT,
            position = ProgressOverlayPosition.BOTTOM_RIGHT,
            measureTextSize = { label, size -> label.length * size * 0.6f to size }
        )!!
        val ownerBesidePill = EinkCanvasRenderer.computeOwnerInfoPlacement(
            canvasWidth = phoneW,
            canvasHeight = phoneH,
            text = "alex@example.com",
            position = OwnerInfoPosition.BOTTOM,
            style = OwnerInfoStyle.PILL,
            progressStyle = ProgressOverlayStyle.CORNER_PILL,
            progressPosition = ProgressOverlayPosition.BOTTOM_RIGHT,
            progressBounds = pillBounds,
            progressCardBottomInset = phoneShadow,
            measureTextWidth = { str, size -> str.length * size * 0.6f }
        )!!
        assertFalse(rectsIntersect(ownerBesidePill.rect, pillBounds))
        assertEquals(pillBounds.top, ownerBesidePill.rect.top, 0.5f)
        assertEquals(pillBounds.bottom - phoneShadow, ownerBesidePill.rect.bottom, 0.5f)

        val bookmarkBounds = EinkCanvasRenderer.computeProgressOverlayBounds(
            canvasWidth = phoneW,
            canvasHeight = phoneH,
            progress = progress,
            style = ProgressOverlayStyle.BOOKMARK,
            format = ProgressFormat.PERCENT,
            position = ProgressOverlayPosition.TOP_RIGHT,
            measureTextSize = { label, size -> label.length * size * 0.6f to size }
        )!!
        val ownerBesideBookmark = EinkCanvasRenderer.computeOwnerInfoPlacement(
            canvasWidth = phoneW,
            canvasHeight = phoneH,
            text = "alex@example.com",
            position = OwnerInfoPosition.TOP,
            style = OwnerInfoStyle.PILL,
            progressStyle = ProgressOverlayStyle.BOOKMARK,
            progressPosition = ProgressOverlayPosition.TOP_RIGHT,
            progressBounds = bookmarkBounds,
            measureTextWidth = { str, size -> str.length * size * 0.6f }
        )!!
        assertFalse(rectsIntersect(ownerBesideBookmark.rect, bookmarkBounds))
        assertTrue(ownerBesideBookmark.isTopFlushTab)
        assertEquals(0f, ownerBesideBookmark.rect.top, 0.5f)
    }

    private fun countExactColorPixels(bmp: Bitmap, targetColor: Int, left: Int, top: Int, right: Int, bottom: Int): Int {
        var count = 0
        val l = left.coerceIn(0, bmp.width - 1)
        val r = right.coerceIn(l, bmp.width - 1)
        val t = top.coerceIn(0, bmp.height - 1)
        val b = bottom.coerceIn(t, bmp.height - 1)
        for (y in t..b) {
            for (x in l..r) {
                if (bmp.getPixel(x, y) == targetColor) count++
            }
        }
        return count
    }

    private fun countNonColorPixels(bmp: Bitmap, bgColor: Int, left: Int, top: Int, right: Int, bottom: Int): Int {
        var count = 0
        val l = left.coerceIn(0, bmp.width - 1)
        val r = right.coerceIn(l, bmp.width - 1)
        val t = top.coerceIn(0, bmp.height - 1)
        val b = bottom.coerceIn(t, bmp.height - 1)
        for (y in t..b) {
            for (x in l..r) {
                if (bmp.getPixel(x, y) != bgColor) count++
            }
        }
        return count
    }

    private fun sampleSignature(bmp: Bitmap): List<Int> {
        val pts = mutableListOf<Int>()
        val stepX = (bmp.width / 16).coerceAtLeast(1)
        val stepY = (bmp.height / 16).coerceAtLeast(1)
        var y = stepY / 2
        while (y < bmp.height) {
            var x = stepX / 2
            while (x < bmp.width) {
                pts.add(bmp.getPixel(x, y))
                x += stepX
            }
            y += stepY
        }
        return pts
    }

    @Test
    fun renderTypographicStyles_distinctAcrossSizesAndModes_withSpineBandAndBlankAuthorRules() {
        val sizes = listOf(
            1264 to 1680,
            824 to 1648,
            1680 to 1264,
            1648 to 824
        )
        for ((w, h) in sizes) {
            for (margin in listOf(MarginColor.WHITE, MarginColor.BLACK)) {
                val bg = if (margin == MarginColor.WHITE) Color.WHITE else Color.BLACK
                val fg = if (margin == MarginColor.WHITE) Color.BLACK else Color.WHITE
                val unit = minOf(w, h).toFloat()

                val classic = EinkCanvasRenderer.renderTypographicCover(
                    title = "The Architecture of E-Ink",
                    author = "Elena Vance",
                    formatBadge = "EPUB",
                    panelWidth = w,
                    panelHeight = h,
                    marginColor = margin,
                    style = TypographicStyle.CLASSIC,
                    footerLabel = "OPEN IN NEOREADER"
                )
                val swissGrid = EinkCanvasRenderer.renderTypographicCover(
                    title = "The Architecture of E-Ink",
                    author = "Elena Vance",
                    formatBadge = "EPUB",
                    panelWidth = w,
                    panelHeight = h,
                    marginColor = margin,
                    style = TypographicStyle.SWISS_GRID,
                    footerLabel = "OPEN IN NEOREADER"
                )
                val spine = EinkCanvasRenderer.renderTypographicCover(
                    title = "The Architecture of E-Ink",
                    author = "Elena Vance",
                    formatBadge = "EPUB",
                    panelWidth = w,
                    panelHeight = h,
                    marginColor = margin,
                    style = TypographicStyle.SPINE,
                    footerLabel = "OPEN IN NEOREADER"
                )
                val poster = EinkCanvasRenderer.renderTypographicCover(
                    title = "The Architecture of E-Ink",
                    author = "Elena Vance",
                    formatBadge = "EPUB",
                    panelWidth = w,
                    panelHeight = h,
                    marginColor = margin,
                    style = TypographicStyle.POSTER,
                    footerLabel = "OPEN IN NEOREADER"
                )
                val literary = EinkCanvasRenderer.renderTypographicCover(
                    title = "The Architecture of E-Ink",
                    author = "Elena Vance",
                    formatBadge = "EPUB",
                    panelWidth = w,
                    panelHeight = h,
                    marginColor = margin,
                    style = TypographicStyle.LITERARY,
                    footerLabel = "OPEN IN NEOREADER"
                )
                val artDeco = EinkCanvasRenderer.renderTypographicCover(
                    title = "The Architecture of E-Ink",
                    author = "Elena Vance",
                    formatBadge = "EPUB",
                    panelWidth = w,
                    panelHeight = h,
                    marginColor = margin,
                    style = TypographicStyle.ART_DECO,
                    footerLabel = "OPEN IN NEOREADER"
                )
                val obi = EinkCanvasRenderer.renderTypographicCover(
                    title = "The Architecture of E-Ink",
                    author = "Elena Vance",
                    formatBadge = "EPUB",
                    panelWidth = w,
                    panelHeight = h,
                    marginColor = margin,
                    style = TypographicStyle.OBI,
                    footerLabel = "OPEN IN NEOREADER"
                )

                val signatures = mapOf(
                    TypographicStyle.CLASSIC to sampleSignature(classic),
                    TypographicStyle.SWISS_GRID to sampleSignature(swissGrid),
                    TypographicStyle.SPINE to sampleSignature(spine),
                    TypographicStyle.POSTER to sampleSignature(poster),
                    TypographicStyle.LITERARY to sampleSignature(literary),
                    TypographicStyle.ART_DECO to sampleSignature(artDeco),
                    TypographicStyle.OBI to sampleSignature(obi)
                )
                assertEquals(
                    "Expected all 7 typographic styles to produce distinct renders on ${w}x${h} $margin",
                    TypographicStyle.entries.size,
                    signatures.values.toSet().size
                )

                // SPINE left binding band is solid contrasting fgColor (not bgColor)
                val spineCenterX = (unit * EinkCanvasRenderer.TYPOGRAPHIC_SPINE_WIDTH_FRACTION * 0.4f).toInt()
                assertEquals(fg, spine.getPixel(spineCenterX, h / 2))
                assertEquals(fg, spine.getPixel(spineCenterX, h / 6))
                assertEquals(fg, spine.getPixel(spineCenterX, (h * 5) / 6))
                // Spine inner hairline accent is bgColor
                val accentX = (unit * EinkCanvasRenderer.TYPOGRAPHIC_SPINE_WIDTH_FRACTION - unit * 0.022f).toInt()
                assertEquals(bg, spine.getPixel(accentX, h / 2))

                classic.recycle()
                swissGrid.recycle()
                spine.recycle()
                poster.recycle()
                literary.recycle()
                artDeco.recycle()
                obi.recycle()
            }
        }

        // Blank author omits thin divider rule on CLASSIC & SPINE, while MODERN keeps its structural accent bar
        val w = 600
        val h = 800
        val classicWithAuthor = EinkCanvasRenderer.renderTypographicCover(
            title = "Lecture Notes",
            author = "Dr. Lin",
            formatBadge = "PDF",
            panelWidth = w,
            panelHeight = h,
            marginColor = MarginColor.WHITE,
            style = TypographicStyle.CLASSIC,
            footerLabel = ""
        )
        val classicNoAuthor = EinkCanvasRenderer.renderTypographicCover(
            title = "Lecture Notes",
            author = "",
            formatBadge = "PDF",
            panelWidth = w,
            panelHeight = h,
            marginColor = MarginColor.WHITE,
            style = TypographicStyle.CLASSIC,
            footerLabel = ""
        )
        val classicDiffPixels = countNonColorPixels(classicWithAuthor, Color.WHITE, 120, 265, 480, 700)
        val classicNoAuthorPixels = countNonColorPixels(classicNoAuthor, Color.WHITE, 120, 265, 480, 700)
        assertTrue("Expected CLASSIC with author to draw divider+author pixels", classicDiffPixels > classicNoAuthorPixels)
        assertEquals("Expected CLASSIC without author to omit divider rule below title", 0, countNonColorPixels(classicNoAuthor, Color.WHITE, 150, 265, 450, 700))

        val spineWithAuthor = EinkCanvasRenderer.renderTypographicCover(
            title = "Lecture Notes",
            author = "Dr. Lin",
            formatBadge = "PDF",
            panelWidth = w,
            panelHeight = h,
            marginColor = MarginColor.WHITE,
            style = TypographicStyle.SPINE,
            footerLabel = ""
        )
        val spineNoAuthor = EinkCanvasRenderer.renderTypographicCover(
            title = "Lecture Notes",
            author = "",
            formatBadge = "PDF",
            panelWidth = w,
            panelHeight = h,
            marginColor = MarginColor.WHITE,
            style = TypographicStyle.SPINE,
            footerLabel = ""
        )
        val spineWithAuthorPixels = countNonColorPixels(spineWithAuthor, Color.WHITE, 140, 190, 520, 720)
        val spineNoAuthorPixels = countNonColorPixels(spineNoAuthor, Color.WHITE, 140, 190, 520, 720)
        assertTrue("Expected SPINE with author to draw divider+author pixels", spineWithAuthorPixels > spineNoAuthorPixels)
        assertEquals("Expected SPINE without author to omit divider rule below title", 0, spineNoAuthorPixels)

        val swissWithAuthor = EinkCanvasRenderer.renderTypographicCover(
            title = "Lecture Notes",
            author = "Dr. Lin",
            formatBadge = "PDF",
            panelWidth = w,
            panelHeight = h,
            marginColor = MarginColor.WHITE,
            style = TypographicStyle.SWISS_GRID,
            footerLabel = ""
        )
        val swissNoAuthor = EinkCanvasRenderer.renderTypographicCover(
            title = "Lecture Notes",
            author = "",
            formatBadge = "PDF",
            panelWidth = w,
            panelHeight = h,
            marginColor = MarginColor.WHITE,
            style = TypographicStyle.SWISS_GRID,
            footerLabel = ""
        )
        // Upper-middle negative space remains completely blank
        assertEquals(
            "Expected SWISS_GRID upper-middle field to stay pure negative space",
            0,
            countNonColorPixels(swissNoAuthor, Color.WHITE, 0, 128, w - 1, 380)
        )
        // Horizontal grid rule at 50% (y=400) and top metadata frame remain intact even without author
        assertTrue(
            "Expected SWISS_GRID to keep 2-column top hairline metadata frame when author is blank",
            countNonColorPixels(swissNoAuthor, Color.WHITE, 215, 55, 225, 112) > 40
        )
        assertTrue(
            "Expected SWISS_GRID to keep horizontal grid rule at 50% height",
            countNonColorPixels(swissNoAuthor, Color.WHITE, 48, 396, 552, 404) > 200
        )
        // Right metadata cell is empty when author is blank and populated when author is present
        assertEquals(
            "Expected SWISS_GRID right metadata cell to stay empty when author is blank",
            0,
            countNonColorPixels(swissNoAuthor, Color.WHITE, 236, 66, 540, 102)
        )
        assertTrue(
            "Expected SWISS_GRID right metadata cell to draw author text",
            countNonColorPixels(swissWithAuthor, Color.WHITE, 236, 66, 540, 102) > 20
        )
        assertTrue(
            "Expected SWISS_GRID right metadata cell to draw crisp BLACK fgColor author pixels",
            countExactColorPixels(swissWithAuthor, Color.BLACK, 236, 66, 540, 102) > 5
        )
        assertTrue(
            "Expected SWISS_GRID display title below 50% rule",
            countNonColorPixels(swissNoAuthor, Color.WHITE, 48, 420, 552, 700) > 200
        )

        val posterWithAuthor = EinkCanvasRenderer.renderTypographicCover(
            title = "Lecture Notes",
            author = "Dr. Lin",
            formatBadge = "PDF",
            panelWidth = w,
            panelHeight = h,
            marginColor = MarginColor.WHITE,
            style = TypographicStyle.POSTER,
            footerLabel = ""
        )
        val posterNoAuthor = EinkCanvasRenderer.renderTypographicCover(
            title = "Lecture Notes",
            author = "",
            formatBadge = "PDF",
            panelWidth = w,
            panelHeight = h,
            marginColor = MarginColor.WHITE,
            style = TypographicStyle.POSTER,
            footerLabel = ""
        )
        // Heavy top rule (y~54..60) + bottom hairline (y~684 on 600x800) remain intact without author
        assertTrue(
            "Expected POSTER to keep heavy top rule when author is blank",
            countExactColorPixels(posterNoAuthor, Color.BLACK, 27, 54, 573, 61) > 1000
        )
        assertTrue(
            "Expected POSTER to keep bottom hairline when author is blank",
            countNonColorPixels(posterNoAuthor, Color.WHITE, 27, 680, 573, 688) > 200
        )
        // Right header area (past inverted PDF badge, starting around x~103) stays blank without author and draws crisp BLACK ink with author
        assertEquals(
            "Expected POSTER right header area to stay empty when author is blank",
            0,
            countNonColorPixels(posterNoAuthor, Color.WHITE, 102, 66, 565, 102)
        )
        assertTrue(
            "Expected POSTER right header area to draw crisp BLACK fgColor author pixels",
            countExactColorPixels(posterWithAuthor, Color.BLACK, 102, 66, 565, 102) > 5
        )
        assertTrue(
            "Expected POSTER monumental display title pixels in hero zone",
            countExactColorPixels(posterNoAuthor, Color.BLACK, 27, 140, 573, 660) > 2000
        )

        val literaryWithAuthor = EinkCanvasRenderer.renderTypographicCover(
            title = "Rascal Does Not Dream of His Student, Vol. 12",
            author = "Hajime Kamoshida",
            formatBadge = "EPUB",
            panelWidth = w,
            panelHeight = h,
            marginColor = MarginColor.WHITE,
            style = TypographicStyle.LITERARY,
            footerLabel = ""
        )
        val literaryNoAuthor = EinkCanvasRenderer.renderTypographicCover(
            title = "Rascal Does Not Dream of His Student, Vol. 12",
            author = "",
            formatBadge = "EPUB",
            panelWidth = w,
            panelHeight = h,
            marginColor = MarginColor.WHITE,
            style = TypographicStyle.LITERARY,
            footerLabel = ""
        )
        val literaryShortWord = EinkCanvasRenderer.renderTypographicCover(
            title = "Dune",
            author = "Frank Herbert",
            formatBadge = "EPUB",
            panelWidth = w,
            panelHeight = h,
            marginColor = MarginColor.WHITE,
            style = TypographicStyle.LITERARY,
            footerLabel = ""
        )
        val literaryLeadingSpace = EinkCanvasRenderer.renderTypographicCover(
            title = "A Tale of Two Cities",
            author = "Charles Dickens",
            formatBadge = "EPUB",
            panelWidth = w,
            panelHeight = h,
            marginColor = MarginColor.WHITE,
            style = TypographicStyle.LITERARY,
            footerLabel = ""
        )
        // LITERARY keeps top hairline (y~62), framed drop-cap box (x~57..152, y~216..311), and bottom hairline (y~684)
        assertTrue(
            "Expected LITERARY top hairline intact",
            countNonColorPixels(literaryNoAuthor, Color.WHITE, 57, 58, 543, 68) > 200
        )
        assertTrue(
            "Expected LITERARY bottom hairline intact",
            countNonColorPixels(literaryNoAuthor, Color.WHITE, 57, 680, 543, 688) > 200
        )
        // Straight gutter: region directly below the drop-cap box (y~216..303) stays clean white while line 3 stays in right column
        assertEquals(
            "Expected LITERARY straight gutter to keep area below drop-cap box clean (no wrap jump)",
            0,
            countNonColorPixels(literaryNoAuthor, Color.WHITE, 57, 312, 145, 360)
        )
        // Right gutter draws the multi-line title cleanly; blank author leaves lower region empty, while author draws divider+italic text
        assertTrue(
            "Expected LITERARY title pixels in straight right gutter",
            countNonColorPixels(literaryNoAuthor, Color.WHITE, 165, 212, 543, 360) > 400
        )
        assertEquals(
            "Expected LITERARY blank author to omit divider+diamond+author below title",
            0,
            countNonColorPixels(literaryNoAuthor, Color.WHITE, 57, 365, 543, 665)
        )
        assertTrue(
            "Expected LITERARY with author to draw divider+diamond+italic author pixels",
            countNonColorPixels(literaryWithAuthor, Color.WHITE, 57, 365, 543, 665) > 200
        )
        assertTrue(
            "Expected LITERARY 1-word title ('Dune') to draw drop cap + rest in right column",
            countNonColorPixels(literaryShortWord, Color.WHITE, 190, 210, 543, 340) > 200
        )
        assertTrue(
            "Expected LITERARY leading-space title ('A Tale of Two Cities') to draw straight column cleanly",
            countNonColorPixels(literaryLeadingSpace, Color.WHITE, 168, 210, 543, 420) > 200
        )

        val artDecoWithAuthor = EinkCanvasRenderer.renderTypographicCover(
            title = "The Great Gatsby",
            author = "F. Scott Fitzgerald",
            formatBadge = "EPUB",
            panelWidth = w,
            panelHeight = h,
            marginColor = MarginColor.WHITE,
            style = TypographicStyle.ART_DECO,
            footerLabel = ""
        )
        val artDecoNoAuthor = EinkCanvasRenderer.renderTypographicCover(
            title = "The Great Gatsby",
            author = "",
            formatBadge = "EPUB",
            panelWidth = w,
            panelHeight = h,
            marginColor = MarginColor.WHITE,
            style = TypographicStyle.ART_DECO,
            footerLabel = ""
        )
        // ART_DECO keeps top stepped frame + ziggurat crest and bottom stepped frame + plinth even without author
        assertTrue(
            "Expected ART_DECO top frame edge and ziggurat crest intact",
            countNonColorPixels(artDecoNoAuthor, Color.WHITE, 70, 48, 530, 118) > 800
        )
        assertTrue(
            "Expected ART_DECO bottom stepped frame edge and mirror plinth intact",
            countNonColorPixels(artDecoNoAuthor, Color.WHITE, 70, 620, 530, 686) > 800
        )
        assertTrue(
            "Expected ART_DECO with author to draw divider wings + nested diamond + author pixels",
            countNonColorPixels(artDecoWithAuthor, Color.WHITE, 90, 160, 510, 605) >
                countNonColorPixels(artDecoNoAuthor, Color.WHITE, 90, 160, 510, 605)
        )

        val obiWithAuthor = EinkCanvasRenderer.renderTypographicCover(
            title = "Rascal Does Not Dream of His Student, Vol. 12",
            author = "Hajime Kamoshida",
            formatBadge = "EPUB",
            panelWidth = w,
            panelHeight = h,
            marginColor = MarginColor.WHITE,
            style = TypographicStyle.OBI,
            footerLabel = ""
        )
        val obiNoAuthor = EinkCanvasRenderer.renderTypographicCover(
            title = "Rascal Does Not Dream of His Student, Vol. 12",
            author = "",
            formatBadge = "EPUB",
            panelWidth = w,
            panelHeight = h,
            marginColor = MarginColor.WHITE,
            style = TypographicStyle.OBI,
            footerLabel = ""
        )
        // OBI renders top-right solid square hanko seal, open serene upper space, and full-width obi edges
        assertTrue(
            "Expected OBI top-right hanko monogram seal pixels",
            countExactColorPixels(obiNoAuthor, Color.BLACK, 480, 56, 554, 130) > 1500
        )
        assertEquals(
            "Expected OBI upper negative space between seal and belly-band to stay pure white",
            0,
            countNonColorPixels(obiNoAuthor, Color.WHITE, 120, 145, 560, 350)
        )
        assertTrue(
            "Expected OBI full-width top lip reaching left canvas edge",
            countExactColorPixels(obiNoAuthor, Color.BLACK, 2, 362, 40, 378) > 80
        )
        assertTrue(
            "Expected OBI full-width top lip reaching right canvas edge",
            countExactColorPixels(obiNoAuthor, Color.BLACK, 560, 362, 597, 378) > 80
        )
        assertTrue(
            "Expected OBI vertical editorial rail inside belly-band",
            countExactColorPixels(obiNoAuthor, Color.BLACK, 48, 390, 59, 665) > 200
        )
        assertTrue(
            "Expected OBI with author to draw divider + uppercase author pixels inside belly-band",
            countNonColorPixels(obiWithAuthor, Color.WHITE, 80, 390, 550, 665) >
                countNonColorPixels(obiNoAuthor, Color.WHITE, 80, 390, 550, 665)
        )

        classicWithAuthor.recycle()
        classicNoAuthor.recycle()
        spineWithAuthor.recycle()
        spineNoAuthor.recycle()
        swissWithAuthor.recycle()
        swissNoAuthor.recycle()
        posterWithAuthor.recycle()
        posterNoAuthor.recycle()
        literaryWithAuthor.recycle()
        literaryNoAuthor.recycle()
        literaryShortWord.recycle()
        literaryLeadingSpace.recycle()
        artDecoWithAuthor.recycle()
        artDecoNoAuthor.recycle()
        obiWithAuthor.recycle()
        obiNoAuthor.recycle()
    }

    @Test
    fun renderTypographicStyles_suppressFooterAndReserveTopInsetWithoutOverlapAndVietnameseDiacritics() {
        val w = 1648
        val h = 824
        val unit = minOf(w, h).toFloat()
        val progress = ReadingProgress(currentPage = 120, totalPages = 300, percentage = 40)

        // FOOTER(TOP) + OwnerInfo(TOP) on Palma landscape (1648x824) must clear MODERN & SPINE headers
        for (style in TypographicStyle.entries) {
            val insets = EinkCanvasRenderer.typographicOwnerInfoInsets(style)
            val bmp = EinkCanvasRenderer.renderTypographicCover(
                title = "Nghệ Thuật Thiết Kế Bìa Sách Điện Tử — Ệ Ắ Ỡ Ứ",
                author = "Nguyễn Văn Ánh",
                formatBadge = "EPUB",
                panelWidth = w,
                panelHeight = h,
                marginColor = MarginColor.WHITE,
                style = style,
                footerLabel = "",
                reserveTopInset = true
            )
            // Verify footer band is completely blank on all 3 styles when footerLabel = ""
            val footerTopScan = (h - maxOf(unit * 0.115f, h * 0.095f)).toInt()
            val footerLeftScan = if (style == TypographicStyle.SPINE) (unit * 0.20f).toInt() else (unit * 0.09f).toInt()
            val footerRightScan = if (style == TypographicStyle.CLASSIC) (w - unit * 0.09f).toInt() else (w * 0.6f).toInt()
            assertEquals(
                "Expected blank footer band for $style when footerLabel is empty",
                0,
                countNonColorPixels(bmp, Color.WHITE, footerLeftScan, footerTopScan, footerRightScan, h - (unit * 0.085f).toInt())
            )

            // Verify reserveTopInset keeps top badge/tag strictly below OwnerInfo(TOP) when stacked under FOOTER(TOP)
            val footerBounds = EinkCanvasRenderer.computeProgressOverlayBounds(
                canvasWidth = w.toFloat(),
                canvasHeight = h.toFloat(),
                progress = progress,
                style = ProgressOverlayStyle.FOOTER,
                format = ProgressFormat.PERCENT,
                position = ProgressOverlayPosition.TOP,
                safeLeftInsetFraction = insets.safeLeftInsetFraction,
                measureTextSize = { label, size -> label.length * size * 0.6f to size }
            )!!
            val ownerLayout = EinkCanvasRenderer.computeOwnerInfoPlacement(
                canvasWidth = w.toFloat(),
                canvasHeight = h.toFloat(),
                text = "alex@example.com",
                position = OwnerInfoPosition.TOP,
                style = OwnerInfoStyle.EDITORIAL_BORDERLESS,
                progressStyle = ProgressOverlayStyle.FOOTER,
                progressPosition = ProgressOverlayPosition.TOP,
                progressBounds = footerBounds,
                frameInsetFraction = insets.frameInsetFraction,
                safeLeftInsetFraction = insets.safeLeftInsetFraction,
                horizontalInsetFraction = insets.horizontalInsetFraction,
                preferStartAlign = insets.preferStartAlign,
                measureTextWidth = { str, size -> str.length * size * 0.6f }
            )!!
            if (style != TypographicStyle.CLASSIC) {
                val expectedHeaderVisualTop = maxOf(unit * 0.155f, h * 0.115f)
                assertTrue(
                    "Expected $style header visual top ($expectedHeaderVisualTop) strictly below OwnerInfo bottom (${ownerLayout.rect.bottom})",
                    expectedHeaderVisualTop > ownerLayout.rect.bottom + 2f
                )
            }
            bmp.recycle()
        }

        // Vietnamese stacked diacritics on portrait styles render cleanly with ink pixels
        val viTitle = "Nghệ Thuật Thiết Kế Bìa Sách Điện Tử Đậm Chất Cổ Điển — Ệ Ắ Ỡ Ứ"
        for (style in listOf(
            TypographicStyle.SWISS_GRID,
            TypographicStyle.SPINE,
            TypographicStyle.POSTER,
            TypographicStyle.LITERARY,
            TypographicStyle.ART_DECO,
            TypographicStyle.OBI
        )) {
            val bmp = EinkCanvasRenderer.renderTypographicCover(
                title = viTitle,
                author = "Trần Thị Minh Nguyệt",
                formatBadge = "PDF",
                panelWidth = 824,
                panelHeight = 1648,
                marginColor = MarginColor.WHITE,
                style = style,
                footerLabel = "OPEN IN NEOREADER"
            )
            val scanTop = when (style) {
                TypographicStyle.SWISS_GRID -> 820
                TypographicStyle.SPINE -> 180
                TypographicStyle.POSTER -> 220
                TypographicStyle.LITERARY -> 400
                TypographicStyle.ART_DECO -> 260
                TypographicStyle.OBI -> 770
                TypographicStyle.CLASSIC -> 220
            }
            val scanBottom = when (style) {
                TypographicStyle.SWISS_GRID -> 1400
                TypographicStyle.SPINE -> 900
                TypographicStyle.POSTER -> 1400
                TypographicStyle.LITERARY -> 1300
                TypographicStyle.ART_DECO -> 1320
                TypographicStyle.OBI -> 1390
                TypographicStyle.CLASSIC -> 1400
            }
            assertTrue("Expected Vietnamese title ink pixels on $style", countNonColorPixels(bmp, Color.WHITE, 60, scanTop, 760, scanBottom) > 500)
            bmp.recycle()
        }
    }

    @Test
    fun spineSafeLeftInset_keepsOwnerInfoAndLeftOverlaysInRightCoverPlateAcrossAllProgressCombinations() {
        val canvasW = 1264f
        val canvasH = 1680f
        val shortSide = minOf(canvasW, canvasH)
        val spinePlateStart = shortSide * EinkCanvasRenderer.TYPOGRAPHIC_SPINE_PLATE_START_FRACTION
        val progress = ReadingProgress(currentPage = 192, totalPages = 300, percentage = 64)
        val texts = listOf(
            "alex@example.com",
            "x".repeat(SyncPreferences.MAX_OWNER_INFO_LENGTH)
        )

        for (progStyle in ProgressOverlayStyle.entries) {
            for (progPos in ProgressOverlayPosition.optionsFor(progStyle)) {
                val progBounds = EinkCanvasRenderer.computeProgressOverlayBounds(
                    canvasWidth = canvasW,
                    canvasHeight = canvasH,
                    progress = progress,
                    style = progStyle,
                    format = ProgressFormat.PERCENT,
                    position = progPos,
                    safeLeftInsetFraction = EinkCanvasRenderer.TYPOGRAPHIC_SPINE_PLATE_START_FRACTION,
                    measureTextSize = { label, size -> label.length * size * 0.6f to size }
                )!!

                when {
                    progStyle == ProgressOverlayStyle.CORNER_PILL &&
                        (progPos == ProgressOverlayPosition.TOP_LEFT ||
                            progPos == ProgressOverlayPosition.MID_LEFT ||
                            progPos == ProgressOverlayPosition.BOTTOM_LEFT) -> {
                        assertTrue(
                            "Left CORNER_PILL($progPos) should clear spine band: ${progBounds.left} vs $spinePlateStart",
                            progBounds.left >= spinePlateStart
                        )
                    }
                    progStyle == ProgressOverlayStyle.BOOKMARK && progPos == ProgressOverlayPosition.TOP_LEFT -> {
                        assertTrue(
                            "BOOKMARK(TOP_LEFT) should clear spine band: ${progBounds.left} vs $spinePlateStart",
                            progBounds.left >= spinePlateStart
                        )
                    }
                    progStyle == ProgressOverlayStyle.EDGE_BAR && progPos == ProgressOverlayPosition.LEFT -> {
                        assertEquals("EDGE_BAR(LEFT) stays at screen edge", 0f, progBounds.left, 0.01f)
                    }
                    progStyle == ProgressOverlayStyle.FOOTER -> {
                        assertEquals("FOOTER stays full width", 0f, progBounds.left, 0.01f)
                        assertEquals("FOOTER stays full width", canvasW, progBounds.right, 0.01f)
                    }
                }

                for (text in texts) {
                    for (ownerPos in OwnerInfoPosition.entries) {
                        val ownerLayout = EinkCanvasRenderer.computeOwnerInfoPlacement(
                            canvasWidth = canvasW,
                            canvasHeight = canvasH,
                            text = text,
                            position = ownerPos,
                            style = OwnerInfoStyle.EDITORIAL_BORDERLESS,
                            progressStyle = progStyle,
                            progressPosition = progPos,
                            progressBounds = progBounds,
                            frameInsetFraction = 0f,
                            safeLeftInsetFraction = EinkCanvasRenderer.TYPOGRAPHIC_SPINE_PLATE_START_FRACTION,
                            measureTextWidth = { str, size -> str.length * size * 0.6f }
                        )!!
                        assertTrue(
                            "OwnerInfo must clear SPINE band for len=${text.length} $ownerPos $progStyle($progPos): ${ownerLayout.rect.left} vs $spinePlateStart",
                            ownerLayout.rect.left >= spinePlateStart
                        )
                        assertFalse(
                            "OwnerInfo must not overlap $progStyle($progPos): ${ownerLayout.rect} vs $progBounds",
                            rectsIntersect(ownerLayout.rect, progBounds)
                        )
                    }
                }
            }
        }
    }

    @Test
    fun swissGridOwnerInfo_alignsTo8PercentGridAxisAndClearsAllProgressOverlays() {
        val sizes = listOf(
            1264f to 1680f,
            824f to 1648f,
            1680f to 1264f
        )
        val insets = EinkCanvasRenderer.typographicOwnerInfoInsets(TypographicStyle.SWISS_GRID)
        val progress = ReadingProgress(currentPage = 168, totalPages = 300, percentage = 56)
        val shortText = "name@gmail.com"
        val longText = "x".repeat(SyncPreferences.MAX_OWNER_INFO_LENGTH)

        for ((canvasW, canvasH) in sizes) {
            val shortSide = minOf(canvasW, canvasH)
            val unit = EinkCanvasRenderer.computeOverlayUnit(canvasW, canvasH)
            val gridInset = shortSide * EinkCanvasRenderer.TYPOGRAPHIC_SWISS_GRID_MARGIN_FRACTION

            // Without progress overlay: TOP/BOTTOM align to 8% grid axis with full 0.023f base text size
            for (ownerPos in OwnerInfoPosition.entries) {
                val layout = EinkCanvasRenderer.computeOwnerInfoPlacement(
                    canvasWidth = canvasW,
                    canvasHeight = canvasH,
                    text = shortText,
                    position = ownerPos,
                    style = OwnerInfoStyle.EDITORIAL_BORDERLESS,
                    frameInsetFraction = insets.frameInsetFraction,
                    safeLeftInsetFraction = insets.safeLeftInsetFraction,
                    horizontalInsetFraction = insets.horizontalInsetFraction,
                    preferStartAlign = insets.preferStartAlign,
                    measureTextWidth = { str, size -> str.length * size * 0.6f }
                )!!
                assertEquals("Expected 8% grid left on ${canvasW}x${canvasH} $ownerPos", gridInset, layout.rect.left, 0.5f)
                assertEquals(-1, layout.horizontalAlign)
                assertEquals(unit * 0.023f, layout.textSize, 0.01f)
            }

            // CORNER_PILL(BOTTOM_RIGHT): docks left at 8% grid axis, zero overlap
            val pillRight = EinkCanvasRenderer.computeProgressOverlayBounds(
                canvasWidth = canvasW,
                canvasHeight = canvasH,
                progress = progress,
                style = ProgressOverlayStyle.CORNER_PILL,
                format = ProgressFormat.PERCENT,
                position = ProgressOverlayPosition.BOTTOM_RIGHT,
                safeLeftInsetFraction = insets.safeLeftInsetFraction,
                measureTextSize = { label, size -> label.length * size * 0.6f to size }
            )!!
            val dockedLeft = EinkCanvasRenderer.computeOwnerInfoPlacement(
                canvasWidth = canvasW,
                canvasHeight = canvasH,
                text = shortText,
                position = OwnerInfoPosition.BOTTOM,
                style = OwnerInfoStyle.EDITORIAL_BORDERLESS,
                progressStyle = ProgressOverlayStyle.CORNER_PILL,
                progressPosition = ProgressOverlayPosition.BOTTOM_RIGHT,
                progressBounds = pillRight,
                frameInsetFraction = insets.frameInsetFraction,
                safeLeftInsetFraction = insets.safeLeftInsetFraction,
                horizontalInsetFraction = insets.horizontalInsetFraction,
                preferStartAlign = insets.preferStartAlign,
                measureTextWidth = { str, size -> str.length * size * 0.6f }
            )!!
            assertEquals(gridInset, dockedLeft.rect.left, 0.5f)
            assertEquals(-1, dockedLeft.horizontalAlign)
            assertFalse(rectsIntersect(dockedLeft.rect, pillRight))

            // CORNER_PILL(BOTTOM_LEFT): docks right at canvasW - 8% grid axis, zero overlap
            val pillLeft = EinkCanvasRenderer.computeProgressOverlayBounds(
                canvasWidth = canvasW,
                canvasHeight = canvasH,
                progress = progress,
                style = ProgressOverlayStyle.CORNER_PILL,
                format = ProgressFormat.PERCENT,
                position = ProgressOverlayPosition.BOTTOM_LEFT,
                safeLeftInsetFraction = insets.safeLeftInsetFraction,
                measureTextSize = { label, size -> label.length * size * 0.6f to size }
            )!!
            val dockedRight = EinkCanvasRenderer.computeOwnerInfoPlacement(
                canvasWidth = canvasW,
                canvasHeight = canvasH,
                text = shortText,
                position = OwnerInfoPosition.BOTTOM,
                style = OwnerInfoStyle.EDITORIAL_BORDERLESS,
                progressStyle = ProgressOverlayStyle.CORNER_PILL,
                progressPosition = ProgressOverlayPosition.BOTTOM_LEFT,
                progressBounds = pillLeft,
                frameInsetFraction = insets.frameInsetFraction,
                safeLeftInsetFraction = insets.safeLeftInsetFraction,
                horizontalInsetFraction = insets.horizontalInsetFraction,
                preferStartAlign = insets.preferStartAlign,
                measureTextWidth = { str, size -> str.length * size * 0.6f }
            )!!
            assertEquals(canvasW - gridInset, dockedRight.rect.right, 0.5f)
            assertEquals(1, dockedRight.horizontalAlign)
            assertFalse(rectsIntersect(dockedRight.rect, pillLeft))

            // Exhaustive check across all progress styles, positions, short/long text, TOP/BOTTOM
            for (progStyle in ProgressOverlayStyle.entries) {
                for (progPos in ProgressOverlayPosition.optionsFor(progStyle)) {
                    val progBounds = EinkCanvasRenderer.computeProgressOverlayBounds(
                        canvasWidth = canvasW,
                        canvasHeight = canvasH,
                        progress = progress,
                        style = progStyle,
                        format = ProgressFormat.PERCENT,
                        position = progPos,
                        safeLeftInsetFraction = insets.safeLeftInsetFraction,
                        measureTextSize = { label, size -> label.length * size * 0.6f to size }
                    )!!
                    for (text in listOf(shortText, longText)) {
                        for (ownerPos in OwnerInfoPosition.entries) {
                            val layout = EinkCanvasRenderer.computeOwnerInfoPlacement(
                                canvasWidth = canvasW,
                                canvasHeight = canvasH,
                                text = text,
                                position = ownerPos,
                                style = OwnerInfoStyle.EDITORIAL_BORDERLESS,
                                progressStyle = progStyle,
                                progressPosition = progPos,
                                progressBounds = progBounds,
                                frameInsetFraction = insets.frameInsetFraction,
                                safeLeftInsetFraction = insets.safeLeftInsetFraction,
                                horizontalInsetFraction = insets.horizontalInsetFraction,
                                preferStartAlign = insets.preferStartAlign,
                                measureTextWidth = { str, size -> str.length * size * 0.6f }
                            )!!
                            assertFalse(
                                "SWISS_GRID overlap on ${canvasW}x${canvasH} len=${text.length} $ownerPos $progStyle($progPos)",
                                rectsIntersect(layout.rect, progBounds)
                            )
                            assertTrue(layout.rect.left >= 0f && layout.rect.right <= canvasW)
                            assertTrue(layout.rect.top >= 0f && layout.rect.bottom <= canvasH)
                        }
                    }
                }
            }
        }

        // Full bitmap render check on light and dark SWISS_GRID covers: crisp fg ink at 8% margin, no border box
        for (margin in listOf(MarginColor.WHITE, MarginColor.BLACK)) {
            val isDark = margin == MarginColor.BLACK
            val bg = if (isDark) Color.BLACK else Color.WHITE
            val fg = if (isDark) Color.WHITE else Color.BLACK
            val bmp = EinkCanvasRenderer.renderTypographicCover(
                title = "Rascal Does Not Dream of His Student, Vol. 12",
                author = "Hajime Kamoshida and Keji Mizoguchi",
                formatBadge = "EPUB",
                panelWidth = 600,
                panelHeight = 800,
                marginColor = margin,
                style = TypographicStyle.SWISS_GRID,
                footerLabel = ""
            )
            val rect = EinkCanvasRenderer.renderOwnerInfoOverlay(
                bitmap = bmp,
                text = shortText,
                position = OwnerInfoPosition.BOTTOM,
                style = OwnerInfoStyle.EDITORIAL_BORDERLESS,
                isDarkBackground = isDark,
                frameInsetFraction = insets.frameInsetFraction,
                safeLeftInsetFraction = insets.safeLeftInsetFraction,
                horizontalInsetFraction = insets.horizontalInsetFraction,
                preferStartAlign = insets.preferStartAlign
            )!!
            assertEquals(600f * EinkCanvasRenderer.TYPOGRAPHIC_SWISS_GRID_MARGIN_FRACTION, rect.left, 0.5f)
            assertEquals("Expected borderless top-left pixel to stay bg", bg, bmp.getPixel(rect.left.toInt(), rect.top.toInt()))
            assertTrue(
                "Expected crisp fg ink pixels for SWISS_GRID OwnerInfo ($margin)",
                countExactColorPixels(bmp, fg, rect.left.toInt(), rect.top.toInt(), rect.right.toInt(), rect.bottom.toInt()) > 5
            )
            bmp.recycle()
        }
    }

    @Test
    fun posterOwnerInfo_alignsTo4Point5PercentMarginAndClearsAllProgressOverlays() {
        val sizes = listOf(
            1264f to 1680f,
            824f to 1648f,
            1680f to 1264f,
            1648f to 824f
        )
        val insets = EinkCanvasRenderer.typographicOwnerInfoInsets(TypographicStyle.POSTER)
        val progress = ReadingProgress(currentPage = 168, totalPages = 300, percentage = 56)
        val shortText = "name@gmail.com"
        val longText = "x".repeat(SyncPreferences.MAX_OWNER_INFO_LENGTH)

        for ((canvasW, canvasH) in sizes) {
            val shortSide = minOf(canvasW, canvasH)
            val posterInset = shortSide * EinkCanvasRenderer.TYPOGRAPHIC_POSTER_MARGIN_FRACTION
            val bottomRuleY = EinkCanvasRenderer.computePosterBottomRuleY(canvasW.toInt(), canvasH.toInt())

            // Bottom hairline must stay cleanly above CORNER_PILL(BOTTOM_RIGHT) in both Canvas & Compose worst-case height
            val pillCanvas = EinkCanvasRenderer.computeProgressOverlayBounds(
                canvasWidth = canvasW,
                canvasHeight = canvasH,
                progress = progress,
                style = ProgressOverlayStyle.CORNER_PILL,
                format = ProgressFormat.PERCENT,
                position = ProgressOverlayPosition.BOTTOM_RIGHT,
                safeLeftInsetFraction = insets.safeLeftInsetFraction,
                measureTextSize = { label, size -> label.length * size * 0.6f to size }
            )!!
            val pillComposeWorst = EinkCanvasRenderer.computeProgressOverlayBounds(
                canvasWidth = canvasW,
                canvasHeight = canvasH,
                progress = progress,
                style = ProgressOverlayStyle.CORNER_PILL,
                format = ProgressFormat.PERCENT,
                position = ProgressOverlayPosition.BOTTOM_RIGHT,
                safeLeftInsetFraction = insets.safeLeftInsetFraction,
                measureTextSize = { label, size -> label.length * size * 0.6f to size * 1.45f }
            )!!
            assertTrue(
                "Expected POSTER bottomRuleY ($bottomRuleY) cleanly above Canvas pill top (${pillCanvas.top}) on ${canvasW}x${canvasH}",
                pillCanvas.top - bottomRuleY >= 18f
            )
            assertTrue(
                "Expected POSTER bottomRuleY ($bottomRuleY) cleanly above Compose worst-case pill top (${pillComposeWorst.top}) on ${canvasW}x${canvasH}",
                pillComposeWorst.top - bottomRuleY >= 18f
            )

            // Bottom hairline must stay cleanly above OwnerInfo(BOTTOM) stacked over FOOTER(BOTTOM)
            val footerBounds = EinkCanvasRenderer.computeProgressOverlayBounds(
                canvasWidth = canvasW,
                canvasHeight = canvasH,
                progress = progress,
                style = ProgressOverlayStyle.FOOTER,
                format = ProgressFormat.PERCENT,
                position = ProgressOverlayPosition.BOTTOM,
                safeLeftInsetFraction = insets.safeLeftInsetFraction,
                measureTextSize = { label, size -> label.length * size * 0.6f to size }
            )!!
            val ownerOverFooter = EinkCanvasRenderer.computeOwnerInfoPlacement(
                canvasWidth = canvasW,
                canvasHeight = canvasH,
                text = shortText,
                position = OwnerInfoPosition.BOTTOM,
                style = OwnerInfoStyle.EDITORIAL_BORDERLESS,
                progressStyle = ProgressOverlayStyle.FOOTER,
                progressPosition = ProgressOverlayPosition.BOTTOM,
                progressBounds = footerBounds,
                frameInsetFraction = insets.frameInsetFraction,
                safeLeftInsetFraction = insets.safeLeftInsetFraction,
                horizontalInsetFraction = insets.horizontalInsetFraction,
                preferStartAlign = insets.preferStartAlign,
                measureTextWidth = { str, size -> str.length * size * 0.6f }
            )!!
            assertTrue(
                "Expected POSTER bottomRuleY ($bottomRuleY) cleanly above OwnerInfo over FOOTER (${ownerOverFooter.rect.top}) on ${canvasW}x${canvasH}",
                ownerOverFooter.rect.top - bottomRuleY >= 18f
            )

            for (ownerPos in OwnerInfoPosition.entries) {
                val layout = EinkCanvasRenderer.computeOwnerInfoPlacement(
                    canvasWidth = canvasW,
                    canvasHeight = canvasH,
                    text = shortText,
                    position = ownerPos,
                    style = OwnerInfoStyle.EDITORIAL_BORDERLESS,
                    frameInsetFraction = insets.frameInsetFraction,
                    safeLeftInsetFraction = insets.safeLeftInsetFraction,
                    horizontalInsetFraction = insets.horizontalInsetFraction,
                    preferStartAlign = insets.preferStartAlign,
                    measureTextWidth = { str, size -> str.length * size * 0.6f }
                )!!
                assertEquals("Expected 4.5% POSTER margin left on ${canvasW}x${canvasH} $ownerPos", posterInset, layout.rect.left, 0.5f)
                assertEquals(-1, layout.horizontalAlign)
            }

            // Exhaustive check across all progress styles, positions, short/long text, TOP/BOTTOM
            for (progStyle in ProgressOverlayStyle.entries) {
                for (progPos in ProgressOverlayPosition.optionsFor(progStyle)) {
                    val progBounds = EinkCanvasRenderer.computeProgressOverlayBounds(
                        canvasWidth = canvasW,
                        canvasHeight = canvasH,
                        progress = progress,
                        style = progStyle,
                        format = ProgressFormat.PERCENT,
                        position = progPos,
                        safeLeftInsetFraction = insets.safeLeftInsetFraction,
                        measureTextSize = { label, size -> label.length * size * 0.6f to size }
                    )!!
                    for (text in listOf(shortText, longText)) {
                        for (ownerPos in OwnerInfoPosition.entries) {
                            val layout = EinkCanvasRenderer.computeOwnerInfoPlacement(
                                canvasWidth = canvasW,
                                canvasHeight = canvasH,
                                text = text,
                                position = ownerPos,
                                style = OwnerInfoStyle.EDITORIAL_BORDERLESS,
                                progressStyle = progStyle,
                                progressPosition = progPos,
                                progressBounds = progBounds,
                                frameInsetFraction = insets.frameInsetFraction,
                                safeLeftInsetFraction = insets.safeLeftInsetFraction,
                                horizontalInsetFraction = insets.horizontalInsetFraction,
                                preferStartAlign = insets.preferStartAlign,
                                measureTextWidth = { str, size -> str.length * size * 0.6f }
                            )!!
                            assertFalse(
                                "POSTER overlap on ${canvasW}x${canvasH} len=${text.length} $ownerPos $progStyle($progPos)",
                                rectsIntersect(layout.rect, progBounds)
                            )
                            assertTrue(layout.rect.left >= 0f && layout.rect.right <= canvasW)
                            assertTrue(layout.rect.top >= 0f && layout.rect.bottom <= canvasH)
                        }
                    }
                }
            }

            val pillLeft = EinkCanvasRenderer.computeProgressOverlayBounds(
                canvasWidth = canvasW,
                canvasHeight = canvasH,
                progress = progress,
                style = ProgressOverlayStyle.CORNER_PILL,
                format = ProgressFormat.PERCENT,
                position = ProgressOverlayPosition.BOTTOM_LEFT,
                safeLeftInsetFraction = insets.safeLeftInsetFraction,
                measureTextSize = { label, size -> label.length * size * 0.6f to size }
            )!!
            val dockedRight = EinkCanvasRenderer.computeOwnerInfoPlacement(
                canvasWidth = canvasW,
                canvasHeight = canvasH,
                text = shortText,
                position = OwnerInfoPosition.BOTTOM,
                style = OwnerInfoStyle.EDITORIAL_BORDERLESS,
                progressStyle = ProgressOverlayStyle.CORNER_PILL,
                progressPosition = ProgressOverlayPosition.BOTTOM_LEFT,
                progressBounds = pillLeft,
                frameInsetFraction = insets.frameInsetFraction,
                safeLeftInsetFraction = insets.safeLeftInsetFraction,
                horizontalInsetFraction = insets.horizontalInsetFraction,
                preferStartAlign = insets.preferStartAlign,
                measureTextWidth = { str, size -> str.length * size * 0.6f }
            )!!
            assertEquals(canvasW - posterInset, dockedRight.rect.right, 0.5f)
            assertEquals(1, dockedRight.horizontalAlign)
            assertFalse(rectsIntersect(dockedRight.rect, pillLeft))
        }

        // Full bitmap render check on light and dark POSTER covers
        for (margin in listOf(MarginColor.WHITE, MarginColor.BLACK)) {
            val isDark = margin == MarginColor.BLACK
            val bg = if (isDark) Color.BLACK else Color.WHITE
            val fg = if (isDark) Color.WHITE else Color.BLACK
            val bmp = EinkCanvasRenderer.renderTypographicCover(
                title = "Rascal Does Not Dream of His Student, Vol. 12",
                author = "Hajime Kamoshida and Keji Mizoguchi",
                formatBadge = "EPUB",
                panelWidth = 600,
                panelHeight = 800,
                marginColor = margin,
                style = TypographicStyle.POSTER,
                footerLabel = ""
            )
            val pillBounds = EinkCanvasRenderer.renderProgressOverlay(
                bitmap = bmp,
                progress = progress,
                style = ProgressOverlayStyle.CORNER_PILL,
                format = ProgressFormat.PERCENT,
                position = ProgressOverlayPosition.BOTTOM_RIGHT,
                safeLeftInsetFraction = insets.safeLeftInsetFraction
            )!!
            val bottomRuleY = EinkCanvasRenderer.computePosterBottomRuleY(600, 800)
            val gapTop = (bottomRuleY + 3f).toInt()
            val gapBottom = (pillBounds.top - 2f).toInt()
            assertTrue("Expected positive vertical gap between POSTER hairline and CORNER_PILL ($gapTop..$gapBottom)", gapBottom >= gapTop)
            assertEquals(
                "Expected clean background gap between POSTER bottom hairline and CORNER_PILL ($margin)",
                0,
                countNonColorPixels(bmp, bg, 0, gapTop, 599, gapBottom)
            )
            val rect = EinkCanvasRenderer.renderOwnerInfoOverlay(
                bitmap = bmp,
                text = shortText,
                position = OwnerInfoPosition.BOTTOM,
                style = OwnerInfoStyle.EDITORIAL_BORDERLESS,
                isDarkBackground = isDark,
                progressStyle = ProgressOverlayStyle.CORNER_PILL,
                progressPosition = ProgressOverlayPosition.BOTTOM_RIGHT,
                progressBounds = pillBounds,
                frameInsetFraction = insets.frameInsetFraction,
                safeLeftInsetFraction = insets.safeLeftInsetFraction,
                horizontalInsetFraction = insets.horizontalInsetFraction,
                preferStartAlign = insets.preferStartAlign
            )!!
            assertEquals(600f * EinkCanvasRenderer.TYPOGRAPHIC_POSTER_MARGIN_FRACTION, rect.left, 0.5f)
            assertEquals("Expected borderless top-left pixel to stay bg", bg, bmp.getPixel(rect.left.toInt(), rect.top.toInt()))
            assertTrue(
                "Expected crisp fg ink pixels for POSTER OwnerInfo ($margin)",
                countExactColorPixels(bmp, fg, rect.left.toInt(), rect.top.toInt(), rect.right.toInt(), rect.bottom.toInt()) > 5
            )
            bmp.recycle()
        }
    }

    @Test
    fun literaryOwnerInfo_alignsTo9Point5PercentMarginAndClearsAllProgressOverlays() {
        val sizes = listOf(
            1264f to 1680f,
            824f to 1648f,
            1680f to 1264f,
            1648f to 824f
        )
        val insets = EinkCanvasRenderer.typographicOwnerInfoInsets(TypographicStyle.LITERARY)
        val progress = ReadingProgress(currentPage = 168, totalPages = 300, percentage = 56)
        val shortText = "name@gmail.com"
        val longText = "x".repeat(SyncPreferences.MAX_OWNER_INFO_LENGTH)

        for ((canvasW, canvasH) in sizes) {
            val shortSide = minOf(canvasW, canvasH)
            val literaryInset = shortSide * EinkCanvasRenderer.TYPOGRAPHIC_LITERARY_MARGIN_FRACTION
            val bottomRuleY = EinkCanvasRenderer.computeLiteraryBottomRuleY(canvasW.toInt(), canvasH.toInt())

            val pillComposeWorst = EinkCanvasRenderer.computeProgressOverlayBounds(
                canvasWidth = canvasW,
                canvasHeight = canvasH,
                progress = progress,
                style = ProgressOverlayStyle.CORNER_PILL,
                format = ProgressFormat.PERCENT,
                position = ProgressOverlayPosition.BOTTOM_RIGHT,
                safeLeftInsetFraction = insets.safeLeftInsetFraction,
                measureTextSize = { label, size -> label.length * size * 0.6f to size * 1.45f }
            )!!
            assertTrue(
                "Expected LITERARY bottomRuleY ($bottomRuleY) cleanly above Compose pill top (${pillComposeWorst.top}) on ${canvasW}x${canvasH}",
                pillComposeWorst.top - bottomRuleY >= 18f
            )

            for (ownerPos in OwnerInfoPosition.entries) {
                val layout = EinkCanvasRenderer.computeOwnerInfoPlacement(
                    canvasWidth = canvasW,
                    canvasHeight = canvasH,
                    text = shortText,
                    position = ownerPos,
                    style = OwnerInfoStyle.EDITORIAL_BORDERLESS,
                    frameInsetFraction = insets.frameInsetFraction,
                    safeLeftInsetFraction = insets.safeLeftInsetFraction,
                    horizontalInsetFraction = insets.horizontalInsetFraction,
                    preferStartAlign = insets.preferStartAlign,
                    measureTextWidth = { str, size -> str.length * size * 0.6f }
                )!!
                assertEquals("Expected 9.5% LITERARY margin left on ${canvasW}x${canvasH} $ownerPos", literaryInset, layout.rect.left, 0.5f)
                assertEquals(-1, layout.horizontalAlign)
            }

            for (progStyle in ProgressOverlayStyle.entries) {
                for (progPos in ProgressOverlayPosition.optionsFor(progStyle)) {
                    val progBounds = EinkCanvasRenderer.computeProgressOverlayBounds(
                        canvasWidth = canvasW,
                        canvasHeight = canvasH,
                        progress = progress,
                        style = progStyle,
                        format = ProgressFormat.PERCENT,
                        position = progPos,
                        safeLeftInsetFraction = insets.safeLeftInsetFraction,
                        measureTextSize = { label, size -> label.length * size * 0.6f to size }
                    )!!
                    for (text in listOf(shortText, longText)) {
                        for (ownerPos in OwnerInfoPosition.entries) {
                            val layout = EinkCanvasRenderer.computeOwnerInfoPlacement(
                                canvasWidth = canvasW,
                                canvasHeight = canvasH,
                                text = text,
                                position = ownerPos,
                                style = OwnerInfoStyle.EDITORIAL_BORDERLESS,
                                progressStyle = progStyle,
                                progressPosition = progPos,
                                progressBounds = progBounds,
                                frameInsetFraction = insets.frameInsetFraction,
                                safeLeftInsetFraction = insets.safeLeftInsetFraction,
                                horizontalInsetFraction = insets.horizontalInsetFraction,
                                preferStartAlign = insets.preferStartAlign,
                                measureTextWidth = { str, size -> str.length * size * 0.6f }
                            )!!
                            assertFalse(
                                "LITERARY overlap on ${canvasW}x${canvasH} len=${text.length} $ownerPos $progStyle($progPos)",
                                rectsIntersect(layout.rect, progBounds)
                            )
                            assertTrue(layout.rect.left >= 0f && layout.rect.right <= canvasW)
                            assertTrue(layout.rect.top >= 0f && layout.rect.bottom <= canvasH)
                        }
                    }
                }
            }
        }

        // Full bitmap render check on light and dark LITERARY covers
        for (margin in listOf(MarginColor.WHITE, MarginColor.BLACK)) {
            val isDark = margin == MarginColor.BLACK
            val bg = if (isDark) Color.BLACK else Color.WHITE
            val fg = if (isDark) Color.WHITE else Color.BLACK
            val bmp = EinkCanvasRenderer.renderTypographicCover(
                title = "Rascal Does Not Dream of His Student, Vol. 12",
                author = "Hajime Kamoshida and Keji Mizoguchi",
                formatBadge = "EPUB",
                panelWidth = 600,
                panelHeight = 800,
                marginColor = margin,
                style = TypographicStyle.LITERARY,
                footerLabel = ""
            )
            val pillBounds = EinkCanvasRenderer.renderProgressOverlay(
                bitmap = bmp,
                progress = progress,
                style = ProgressOverlayStyle.CORNER_PILL,
                format = ProgressFormat.PERCENT,
                position = ProgressOverlayPosition.BOTTOM_RIGHT,
                safeLeftInsetFraction = insets.safeLeftInsetFraction
            )!!
            val bottomRuleY = EinkCanvasRenderer.computeLiteraryBottomRuleY(600, 800)
            val gapTop = (bottomRuleY + 3f).toInt()
            val gapBottom = (pillBounds.top - 2f).toInt()
            assertTrue("Expected positive vertical gap between LITERARY hairline and CORNER_PILL", gapBottom >= gapTop)
            assertEquals(
                "Expected clean background gap between LITERARY bottom hairline and CORNER_PILL ($margin)",
                0,
                countNonColorPixels(bmp, bg, 0, gapTop, 599, gapBottom)
            )
            val rect = EinkCanvasRenderer.renderOwnerInfoOverlay(
                bitmap = bmp,
                text = shortText,
                position = OwnerInfoPosition.BOTTOM,
                style = OwnerInfoStyle.EDITORIAL_BORDERLESS,
                isDarkBackground = isDark,
                progressStyle = ProgressOverlayStyle.CORNER_PILL,
                progressPosition = ProgressOverlayPosition.BOTTOM_RIGHT,
                progressBounds = pillBounds,
                frameInsetFraction = insets.frameInsetFraction,
                safeLeftInsetFraction = insets.safeLeftInsetFraction,
                horizontalInsetFraction = insets.horizontalInsetFraction,
                preferStartAlign = insets.preferStartAlign
            )!!
            assertEquals(600f * EinkCanvasRenderer.TYPOGRAPHIC_LITERARY_MARGIN_FRACTION, rect.left, 0.5f)
            assertEquals("Expected borderless top-left pixel to stay bg", bg, bmp.getPixel(rect.left.toInt(), rect.top.toInt()))
            assertTrue(
                "Expected crisp fg ink pixels for LITERARY OwnerInfo ($margin)",
                countExactColorPixels(bmp, fg, rect.left.toInt(), rect.top.toInt(), rect.right.toInt(), rect.bottom.toInt()) > 5
            )
            bmp.recycle()
        }
    }

    @Test
    fun artDecoAndObiOwnerInfo_alignToStyleMarginAndClearAllProgressOverlays() {
        val sizes = listOf(
            1264f to 1680f,
            824f to 1648f,
            1680f to 1264f,
            1648f to 824f
        )
        val progress = ReadingProgress(currentPage = 168, totalPages = 300, percentage = 56)
        val shortText = "name@gmail.com"
        val longText = "x".repeat(SyncPreferences.MAX_OWNER_INFO_LENGTH)

        val cases = listOf(
            Triple(
                TypographicStyle.ART_DECO,
                EinkCanvasRenderer.TYPOGRAPHIC_ART_DECO_MARGIN_FRACTION,
                { w: Int, h: Int -> EinkCanvasRenderer.computeArtDecoBottomY(w, h) }
            ),
            Triple(
                TypographicStyle.OBI,
                EinkCanvasRenderer.TYPOGRAPHIC_OBI_MARGIN_FRACTION,
                { w: Int, h: Int -> EinkCanvasRenderer.computeObiBottomRuleY(w, h) }
            )
        )

        for ((style, marginFraction, bottomEdgeFn) in cases) {
            val insets = EinkCanvasRenderer.typographicOwnerInfoInsets(style)
            for ((canvasW, canvasH) in sizes) {
                val shortSide = minOf(canvasW, canvasH)
                val expectedLeft = shortSide * marginFraction
                val bottomEdgeY = bottomEdgeFn(canvasW.toInt(), canvasH.toInt())

                val pillComposeWorst = EinkCanvasRenderer.computeProgressOverlayBounds(
                    canvasWidth = canvasW,
                    canvasHeight = canvasH,
                    progress = progress,
                    style = ProgressOverlayStyle.CORNER_PILL,
                    format = ProgressFormat.PERCENT,
                    position = ProgressOverlayPosition.BOTTOM_RIGHT,
                    safeLeftInsetFraction = insets.safeLeftInsetFraction,
                    measureTextSize = { label, size -> label.length * size * 0.6f to size * 1.45f }
                )!!
                assertTrue(
                    "Expected $style bottom edge ($bottomEdgeY) cleanly above Compose pill top (${pillComposeWorst.top}) on ${canvasW}x${canvasH}",
                    pillComposeWorst.top - bottomEdgeY >= 18f
                )

                for (ownerPos in OwnerInfoPosition.entries) {
                    val layout = EinkCanvasRenderer.computeOwnerInfoPlacement(
                        canvasWidth = canvasW,
                        canvasHeight = canvasH,
                        text = shortText,
                        position = ownerPos,
                        style = OwnerInfoStyle.EDITORIAL_BORDERLESS,
                        frameInsetFraction = insets.frameInsetFraction,
                        safeLeftInsetFraction = insets.safeLeftInsetFraction,
                        horizontalInsetFraction = insets.horizontalInsetFraction,
                        preferStartAlign = insets.preferStartAlign,
                        measureTextWidth = { str, size -> str.length * size * 0.6f }
                    )!!
                    assertEquals("Expected $style margin left on ${canvasW}x${canvasH} $ownerPos", expectedLeft, layout.rect.left, 0.5f)
                    assertEquals(-1, layout.horizontalAlign)
                }

                for (progStyle in ProgressOverlayStyle.entries) {
                    for (progPos in ProgressOverlayPosition.optionsFor(progStyle)) {
                        val progBounds = EinkCanvasRenderer.computeProgressOverlayBounds(
                            canvasWidth = canvasW,
                            canvasHeight = canvasH,
                            progress = progress,
                            style = progStyle,
                            format = ProgressFormat.PERCENT,
                            position = progPos,
                            safeLeftInsetFraction = insets.safeLeftInsetFraction,
                            measureTextSize = { label, size -> label.length * size * 0.6f to size }
                        )!!
                        for (text in listOf(shortText, longText)) {
                            for (ownerPos in OwnerInfoPosition.entries) {
                                val layout = EinkCanvasRenderer.computeOwnerInfoPlacement(
                                    canvasWidth = canvasW,
                                    canvasHeight = canvasH,
                                    text = text,
                                    position = ownerPos,
                                    style = OwnerInfoStyle.EDITORIAL_BORDERLESS,
                                    progressStyle = progStyle,
                                    progressPosition = progPos,
                                    progressBounds = progBounds,
                                    frameInsetFraction = insets.frameInsetFraction,
                                    safeLeftInsetFraction = insets.safeLeftInsetFraction,
                                    horizontalInsetFraction = insets.horizontalInsetFraction,
                                    preferStartAlign = insets.preferStartAlign,
                                    measureTextWidth = { str, size -> str.length * size * 0.6f }
                                )!!
                                assertFalse(
                                    "$style overlap on ${canvasW}x${canvasH} len=${text.length} $ownerPos $progStyle($progPos)",
                                    rectsIntersect(layout.rect, progBounds)
                                )
                                assertTrue(layout.rect.left >= 0f && layout.rect.right <= canvasW)
                                assertTrue(layout.rect.top >= 0f && layout.rect.bottom <= canvasH)
                            }
                        }
                    }
                }
            }

            // Full bitmap render check in Light & Dark modes: clean pixel gap between bottom edge & CORNER_PILL
            for (margin in listOf(MarginColor.WHITE, MarginColor.BLACK)) {
                val isDark = margin == MarginColor.BLACK
                val bg = if (isDark) Color.BLACK else Color.WHITE
                val fg = if (isDark) Color.WHITE else Color.BLACK
                val bmp = EinkCanvasRenderer.renderTypographicCover(
                    title = "Rascal Does Not Dream of His Student, Vol. 12",
                    author = "Hajime Kamoshida and Keji Mizoguchi",
                    formatBadge = "EPUB",
                    panelWidth = 600,
                    panelHeight = 800,
                    marginColor = margin,
                    style = style,
                    footerLabel = ""
                )
                val pillBounds = EinkCanvasRenderer.renderProgressOverlay(
                    bitmap = bmp,
                    progress = progress,
                    style = ProgressOverlayStyle.CORNER_PILL,
                    format = ProgressFormat.PERCENT,
                    position = ProgressOverlayPosition.BOTTOM_RIGHT,
                    safeLeftInsetFraction = insets.safeLeftInsetFraction
                )!!
                val bottomEdgeY = bottomEdgeFn(600, 800)
                val gapTop = (bottomEdgeY + 3f).toInt()
                val gapBottom = (pillBounds.top - 2f).toInt()
                assertTrue("Expected positive vertical gap between $style bottom edge and CORNER_PILL", gapBottom >= gapTop)
                assertEquals(
                    "Expected clean background gap between $style bottom edge and CORNER_PILL ($margin)",
                    0,
                    countNonColorPixels(bmp, bg, 0, gapTop, 599, gapBottom)
                )
                val rect = EinkCanvasRenderer.renderOwnerInfoOverlay(
                    bitmap = bmp,
                    text = shortText,
                    position = OwnerInfoPosition.BOTTOM,
                    style = OwnerInfoStyle.EDITORIAL_BORDERLESS,
                    isDarkBackground = isDark,
                    progressStyle = ProgressOverlayStyle.CORNER_PILL,
                    progressPosition = ProgressOverlayPosition.BOTTOM_RIGHT,
                    progressBounds = pillBounds,
                    frameInsetFraction = insets.frameInsetFraction,
                    safeLeftInsetFraction = insets.safeLeftInsetFraction,
                    horizontalInsetFraction = insets.horizontalInsetFraction,
                    preferStartAlign = insets.preferStartAlign
                )!!
                assertEquals(600f * marginFraction, rect.left, 0.5f)
                assertEquals("Expected borderless top-left pixel to stay bg", bg, bmp.getPixel(rect.left.toInt(), rect.top.toInt()))
                assertTrue(
                    "Expected crisp fg ink pixels for $style OwnerInfo ($margin)",
                    countExactColorPixels(bmp, fg, rect.left.toInt(), rect.top.toInt(), rect.right.toInt(), rect.bottom.toInt()) > 5
                )
                bmp.recycle()
            }
        }
    }

    @Test
    fun renderTypographicStyles_handlesExtremeTitlesLeadingPunctuationAndLongSpineBadge() {
        // 1. Pure helper checks for LITERARY drop cap & OBI seal monogram extraction
        val quotedDune = EinkCanvasRenderer.extractLiteraryDropCap("\"Dune\"")
        assertEquals("D", quotedDune.initialGrapheme)
        assertEquals("une", quotedDune.remainingText)
        assertEquals("Dune", quotedDune.normalizedTitle)

        val guillemetTitle = EinkCanvasRenderer.extractLiteraryDropCap("«Les Misérables»")
        assertEquals("L", guillemetTitle.initialGrapheme)
        assertEquals("es Misérables", guillemetTitle.remainingText)

        val dashPrefixed = EinkCanvasRenderer.extractLiteraryDropCap("— The Essay")
        assertEquals("T", dashPrefixed.initialGrapheme)
        assertEquals("he Essay", dashPrefixed.remainingText)

        val singleChar = EinkCanvasRenderer.extractLiteraryDropCap("Q")
        assertEquals("Q", singleChar.initialGrapheme)
        assertEquals("", singleChar.remainingText)

        val spacedArticle = EinkCanvasRenderer.extractLiteraryDropCap("A Tale of Two Cities")
        assertEquals("A", spacedArticle.initialGrapheme)
        assertEquals("Tale of Two Cities", spacedArticle.remainingText)

        assertEquals("D", EinkCanvasRenderer.extractSealMonogram("(Draft) Architecture"))
        assertEquals("D", EinkCanvasRenderer.extractSealMonogram("\"Dune\""))
        assertEquals("三", EinkCanvasRenderer.extractSealMonogram("三体：黑暗森林"))
        assertEquals("*", EinkCanvasRenderer.extractSealMonogram("***"))

        // 2. Render extreme titles (1-char, quoted, CJK no-space, underscore PDF filename) across all 7 styles
        val extremeTitles = listOf(
            "Q",
            "\"Dune\"",
            "(Draft) Notes",
            "三体：黑暗森林",
            "2027_Q1_Architecture_Review_Final_v3_PRINT"
        )
        for (title in extremeTitles) {
            for (style in TypographicStyle.entries) {
                val bmp = EinkCanvasRenderer.renderTypographicCover(
                    title = title,
                    author = "",
                    formatBadge = "PDF",
                    panelWidth = 600,
                    panelHeight = 800,
                    marginColor = MarginColor.WHITE,
                    style = style,
                    footerLabel = ""
                )
                assertTrue(
                    "Expected visible ink pixels for style=$style title='$title'",
                    countNonColorPixels(bmp, Color.WHITE, 0, 0, 599, 799) > 200
                )
                bmp.recycle()
            }
        }

        // 3. Long formatBadge on SPINE must ellipsize cleanly inside plateRight (never spill into right margin)
        val spineLongBadge = EinkCanvasRenderer.renderTypographicCover(
            title = "System Spec",
            author = "",
            formatBadge = "SUPER_LONG_CUSTOM_FORMAT_EXTENSION_LABEL",
            panelWidth = 600,
            panelHeight = 800,
            marginColor = MarginColor.WHITE,
            style = TypographicStyle.SPINE,
            footerLabel = ""
        )
        // plateRight = 600 - 600 * 0.075 = 555; right margin x=562..599 in badge band y=50..120 must stay pure white
        assertEquals(
            "Expected long SPINE format badge to stay clipped/ellipsized inside plateRight",
            0,
            countNonColorPixels(spineLongBadge, Color.WHITE, 562, 50, 599, 120)
        )
        spineLongBadge.recycle()
    }
}
