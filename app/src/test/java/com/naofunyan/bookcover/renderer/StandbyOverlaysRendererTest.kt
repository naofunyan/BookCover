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
        darkStandby.recycle()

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
}
