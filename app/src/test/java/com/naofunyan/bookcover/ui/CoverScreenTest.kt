package com.naofunyan.bookcover.ui

import android.app.Application
import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import androidx.test.core.app.ApplicationProvider
import com.naofunyan.bookcover.R
import com.naofunyan.bookcover.data.BookQueryResult
import com.naofunyan.bookcover.data.ReaderSourceAvailability
import com.naofunyan.bookcover.data.ReaderSourceIds
import com.naofunyan.bookcover.data.ReaderSourceStatus
import com.naofunyan.bookcover.data.ReadingProgress
import com.naofunyan.bookcover.preferences.BookExclusionMatch
import com.naofunyan.bookcover.preferences.CanvasOrientation
import com.naofunyan.bookcover.preferences.FallbackMode
import com.naofunyan.bookcover.preferences.HiddenBookBehavior
import com.naofunyan.bookcover.preferences.HiddenBookEntry
import com.naofunyan.bookcover.preferences.IgnoredFormatGroup
import com.naofunyan.bookcover.preferences.MarginColor
import com.naofunyan.bookcover.preferences.OwnerInfoPosition
import com.naofunyan.bookcover.preferences.PrivacyExclusionsConfig
import com.naofunyan.bookcover.preferences.ProgressOverlayPosition
import com.naofunyan.bookcover.preferences.ProgressOverlayStyle
import com.naofunyan.bookcover.preferences.RenderConfig
import com.naofunyan.bookcover.preferences.ScaleMode
import com.naofunyan.bookcover.preferences.TypographicStyle
import com.naofunyan.bookcover.ui.components.BookCoverBottomBar
import com.naofunyan.bookcover.ui.components.BookCoverTab
import com.naofunyan.bookcover.ui.components.BookCoverTopBar
import com.naofunyan.bookcover.ui.screens.CoverScreen
import com.naofunyan.bookcover.ui.screens.FullscreenPreviewOverlay
import com.naofunyan.bookcover.ui.screens.isCoverRotatable
import com.naofunyan.bookcover.ui.theme.EinkTheme
import com.naofunyan.bookcover.ui.theme.EinkWhite
import com.naofunyan.bookcover.ui.theme.LocalBooxUiProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w450dp-h1000dp-xxhdpi")
class CoverScreenTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    private fun updateStateAndWait(block: () -> Unit) {
        composeRule.runOnIdle {
            block()
            Snapshot.sendApplyNotifications()
        }
        composeRule.waitForIdle()
    }

    @Test
    fun primaryCta_reflectsAppOff_syncing_applied_andUnsyncedStates() {
        var isAppEnabled by mutableStateOf(false)
        var isSyncing by mutableStateOf(false)
        var isInSync by mutableStateOf(false)
        var syncClicks = 0

        composeRule.setContent {
            EinkTheme {
                CoverScreen(
                    state = UiTestFixtures.sampleUiState(
                        isAppEnabled = isAppEnabled,
                        isSyncing = isSyncing,
                        isInSync = isInSync,
                        renderedResult = UiTestFixtures.sampleRenderedResult()
                    ),
                    callbacks = UiTestFixtures.noopCallbacks(
                        onSyncNow = { syncClicks++ }
                    )
                )
            }
        }

        // 1. App Off => disabled
        composeRule.onNodeWithTag(UiTestTags.COVER_SYNC_CTA)
            .performScrollTo()
            .assertIsNotEnabled()
            .assertTextContains(context.getString(R.string.banner_app_off_title))

        // 2. Syncing => Saving & disabled (never flashes Save & Apply or Unsaved footer)
        updateStateAndWait {
            isAppEnabled = true
            isSyncing = true
        }
        composeRule.onNodeWithTag(UiTestTags.COVER_SYNC_CTA)
            .performScrollTo()
            .assertIsNotEnabled()
            .assertTextContains(context.getString(R.string.cover_cta_saving))
        composeRule.onAllNodes(hasText(context.getString(R.string.cover_cta_save_apply)))
            .assertCountEquals(0)
        val unsavedPrefix = context.getString(R.string.cover_footer_unsaved, "").trim()
        if (unsavedPrefix.isNotEmpty()) {
            composeRule.onAllNodes(hasText(unsavedPrefix, substring = true))
                .assertCountEquals(0)
        }

        // 3. In sync => Applied & enabled
        updateStateAndWait {
            isSyncing = false
            isInSync = true
        }
        composeRule.onNodeWithTag(UiTestTags.COVER_SYNC_CTA)
            .performScrollTo()
            .assertIsEnabled()
            .assertTextContains(context.getString(R.string.cover_cta_applied))

        // 4. Unsynced => Save & Apply, clicking fires onSyncNow
        updateStateAndWait {
            isInSync = false
        }
        composeRule.onNodeWithTag(UiTestTags.COVER_SYNC_CTA)
            .performScrollTo()
            .assertIsEnabled()
            .assertTextContains(context.getString(R.string.cover_cta_save_apply))
            .performClick()
        composeRule.waitForIdle()

        assertEquals(1, syncClicks)
    }

    @Test
    fun progressOverlayStyle_updatesFormatEnablementAndPositionOptions() {
        var style by mutableStateOf(ProgressOverlayStyle.EDGE_BAR)

        composeRule.setContent {
            EinkTheme {
                CoverScreen(
                    state = UiTestFixtures.sampleUiState(
                        renderConfig = RenderConfig(
                            showProgressOverlay = true,
                            progressOverlayStyle = style
                        ),
                        renderedResult = UiTestFixtures.sampleRenderedResult()
                    ),
                    callbacks = UiTestFixtures.noopCallbacks()
                )
            }
        }

        // EDGE_BAR disables Percent/Page format chips and exposes 4 positions (TOP, BOTTOM, LEFT, RIGHT)
        composeRule.onNodeWithTag(UiTestTags.COVER_PROGRESS_FORMAT_PERCENT)
            .performScrollTo()
            .assertIsNotEnabled()
        composeRule.onNodeWithTag(UiTestTags.COVER_PROGRESS_FORMAT_PAGE)
            .assertIsNotEnabled()

        composeRule.onNodeWithTag(UiTestTags.COVER_PROGRESS_POSITION_TRIGGER)
            .performScrollTo()
            .performClick()
        composeRule.waitForIdle()
        for (pos in ProgressOverlayPosition.optionsFor(ProgressOverlayStyle.EDGE_BAR)) {
            composeRule.onNodeWithTag(UiTestTags.coverProgressPositionOption(pos.name)).assertExists()
        }
        composeRule.onNodeWithTag(UiTestTags.coverProgressPositionOption(ProgressOverlayPosition.MID_LEFT.name))
            .assertDoesNotExist()
        // Close dropdown by selecting TOP
        composeRule.onNodeWithTag(UiTestTags.coverProgressPositionOption(ProgressOverlayPosition.TOP.name))
            .performClick()

        // CORNER_PILL enables Percent/Page chips and exposes all 6 corner/mid positions
        style = ProgressOverlayStyle.CORNER_PILL
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(UiTestTags.COVER_PROGRESS_FORMAT_PERCENT)
            .performScrollTo()
            .assertIsEnabled()
        composeRule.onNodeWithTag(UiTestTags.COVER_PROGRESS_FORMAT_PAGE)
            .assertIsEnabled()

        composeRule.onNodeWithTag(UiTestTags.COVER_PROGRESS_POSITION_TRIGGER)
            .performScrollTo()
            .performClick()
        composeRule.waitForIdle()
        for (pos in ProgressOverlayPosition.optionsFor(ProgressOverlayStyle.CORNER_PILL)) {
            composeRule.onNodeWithTag(UiTestTags.coverProgressPositionOption(pos.name)).assertExists()
        }
        composeRule.onNodeWithTag(UiTestTags.coverProgressPositionOption(ProgressOverlayPosition.TOP.name))
            .assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = "w800dp-h1000dp-xxhdpi")
    fun compactVsWideWidth_switchesBetweenSingleColumnAndTwoColumnLayout() {
        var widthDp by mutableStateOf(390.dp)

        composeRule.setContent {
            EinkTheme {
                Box(modifier = Modifier.size(width = widthDp, height = 800.dp)) {
                    CoverScreen(
                        state = UiTestFixtures.sampleUiState(
                            renderedResult = UiTestFixtures.sampleRenderedResult()
                        ),
                        callbacks = UiTestFixtures.noopCallbacks()
                    )
                }
            }
        }

        composeRule.onNodeWithTag(UiTestTags.COVER_LAYOUT_COMPACT).assertIsDisplayed()
        composeRule.onNodeWithTag(UiTestTags.COVER_LAYOUT_WIDE).assertDoesNotExist()

        widthDp = 720.dp
        composeRule.waitForIdle()

        composeRule.onNodeWithTag(UiTestTags.COVER_LAYOUT_WIDE).assertIsDisplayed()
        composeRule.onNodeWithTag(UiTestTags.COVER_LAYOUT_COMPACT).assertDoesNotExist()
    }

    @Test
    fun scalingModeGrid_supportsAllFourModes_andTogglesMarginColorVisibility() {
        var scaleMode by mutableStateOf(ScaleMode.FIT_CENTER)

        composeRule.setContent {
            EinkTheme {
                CoverScreen(
                    state = UiTestFixtures.sampleUiState(
                        renderConfig = RenderConfig(scaleMode = scaleMode),
                        renderedResult = UiTestFixtures.sampleRenderedResult()
                    ),
                    callbacks = UiTestFixtures.noopCallbacks(
                        onScaleModeChange = { mode, _ -> scaleMode = mode }
                    )
                )
            }
        }

        val marginLabel = context.getString(R.string.framing_margin_label_cover)

        // FIT_CENTER shows Margin Color
        composeRule.onNodeWithTag(UiTestTags.COVER_FIT_MODE).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(marginLabel).assertExists()

        // FILL SCREEN (CENTER_CROP) hides Margin Color
        composeRule.onNodeWithTag(UiTestTags.COVER_FILL_MODE).performScrollTo().performClick()
        composeRule.waitForIdle()
        assertEquals(ScaleMode.CENTER_CROP, scaleMode)
        composeRule.onNodeWithText(marginLabel).assertDoesNotExist()

        // STRETCH hides Margin Color
        composeRule.onNodeWithTag(UiTestTags.COVER_STRETCH_MODE).performScrollTo().performClick()
        composeRule.waitForIdle()
        assertEquals(ScaleMode.STRETCH, scaleMode)
        composeRule.onNodeWithText(marginLabel).assertDoesNotExist()

        // FRAMED shows Margin Color with 3 segments (Auto | White | Black)
        composeRule.onNodeWithTag(UiTestTags.COVER_FRAMED_MODE).performScrollTo().performClick()
        composeRule.waitForIdle()
        assertEquals(ScaleMode.FRAMED, scaleMode)
        composeRule.onNodeWithText(marginLabel).assertExists()
        composeRule.onNodeWithTag(UiTestTags.COVER_MARGIN_AUTO).assertExists()
        composeRule.onNodeWithTag(UiTestTags.COVER_MARGIN_WHITE).assertExists()
        composeRule.onNodeWithTag(UiTestTags.COVER_MARGIN_BLACK).assertExists()
    }

    @Test
    fun marginTrack_showsThreeSegmentsForCover_andTwoSegmentsForTypographicFallback() {
        var isFallback by mutableStateOf(false)
        var marginColor by mutableStateOf(MarginColor.AUTO)

        composeRule.setContent {
            EinkTheme {
                CoverScreen(
                    state = UiTestFixtures.sampleUiState(
                        renderConfig = RenderConfig(
                            scaleMode = ScaleMode.FIT_CENTER,
                            marginColor = marginColor,
                            fallbackMarginColor = marginColor
                        ),
                        renderedResult = UiTestFixtures.sampleRenderedResult().copy(isFallback = isFallback)
                    ).copy(forceFallbackPreview = isFallback),
                    callbacks = UiTestFixtures.noopCallbacks(
                        onMarginColorChange = { c, _ -> marginColor = c }
                    )
                )
            }
        }

        composeRule.onNodeWithTag(UiTestTags.COVER_MARGIN_AUTO).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag(UiTestTags.COVER_MARGIN_WHITE).assertIsDisplayed()
        composeRule.onNodeWithTag(UiTestTags.COVER_MARGIN_BLACK).assertIsDisplayed()

        // Typographic fallback hides AUTO and keeps WHITE | BLACK (WHITE highlighted when AUTO)
        isFallback = true
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(UiTestTags.COVER_MARGIN_AUTO).assertDoesNotExist()
        composeRule.onNodeWithTag(UiTestTags.COVER_MARGIN_WHITE).assertIsDisplayed()
        composeRule.onNodeWithTag(UiTestTags.COVER_MARGIN_BLACK).assertIsDisplayed()
    }

    @Test
    fun rotateControls_inlineRotatesRight_andFullscreenSupportsLeftAndRight() {
        var rotation by mutableStateOf(0)
        var showFullscreen by mutableStateOf(false)

        composeRule.setContent {
            EinkTheme {
                val state = UiTestFixtures.sampleUiState(
                    rotationDegrees = rotation,
                    renderedResult = UiTestFixtures.sampleRenderedResult()
                )
                val callbacks = UiTestFixtures.noopCallbacks(
                    onRotateCover = { delta ->
                        rotation = ((rotation + delta) % 360 + 360) % 360
                    }
                )
                if (showFullscreen) {
                    FullscreenPreviewOverlay(
                        state = state,
                        callbacks = callbacks,
                        onDismiss = { showFullscreen = false }
                    )
                } else {
                    CoverScreen(
                        state = state,
                        callbacks = callbacks,
                        onOpenFullscreen = { showFullscreen = true }
                    )
                }
            }
        }

        // Inline rotate right button above fullscreen rotates +90
        composeRule.onNodeWithTag(UiTestTags.COVER_ROTATE_RIGHT).performClick()
        composeRule.waitForIdle()
        assertEquals(90, rotation)

        // Open fullscreen preview and use Rotate Left / Rotate Right in footer
        composeRule.onNodeWithTag(UiTestTags.COVER_FULLSCREEN_TRIGGER).performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag(UiTestTags.FULLSCREEN_ROTATE_RIGHT).assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        assertEquals(180, rotation)

        composeRule.onNodeWithTag(UiTestTags.FULLSCREEN_ROTATE_LEFT).assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        assertEquals(90, rotation)
    }

    @Test
    @Config(qualifiers = "w840dp-h460dp-xxhdpi")
    fun shortLandscape_usesSideBySidePreviewCardWithWorkingActionBar() {
        var rotation by mutableStateOf(0)
        var fullscreenOpened = false

        composeRule.setContent {
            EinkTheme {
                Box(modifier = Modifier.size(width = 840.dp, height = 460.dp)) {
                    CoverScreen(
                        state = UiTestFixtures.sampleUiState(
                            renderConfig = RenderConfig(scaleMode = ScaleMode.CENTER_CROP),
                            rotationDegrees = rotation,
                            renderedResult = UiTestFixtures.sampleRenderedResult()
                        ),
                        callbacks = UiTestFixtures.noopCallbacks(
                            onRotateCover = { delta -> rotation = (rotation + delta) % 360 }
                        ),
                        onOpenFullscreen = { fullscreenOpened = true }
                    )
                }
            }
        }

        composeRule.onNodeWithTag(UiTestTags.COVER_LAYOUT_WIDE).assertIsDisplayed()
        composeRule.onNodeWithTag(UiTestTags.COVER_ROTATE_RIGHT).assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        assertEquals(90, rotation)

        composeRule.onNodeWithTag(UiTestTags.COVER_FULLSCREEN_TRIGGER).assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        assertEquals(true, fullscreenOpened)
    }

    @Test
    fun orientationControl_switchesPreviewCanvasBetweenLandscapeAndPortrait() {
        var orientation by mutableStateOf(CanvasOrientation.AUTO)
        val landscapeBmp = UiTestFixtures.samplePreviewBitmap(width = 320, height = 200)

        composeRule.setContent {
            EinkTheme {
                CoverScreen(
                    state = UiTestFixtures.sampleUiState(
                        renderConfig = RenderConfig(canvasOrientation = orientation),
                        renderedResult = UiTestFixtures.sampleRenderedResult(landscapeBmp)
                    ),
                    callbacks = UiTestFixtures.noopCallbacks(
                        onCanvasOrientationChange = { next, _ -> orientation = next }
                    )
                )
            }
        }

        // AUTO with landscape cover renders a landscape (width > height) preview canvas
        val autoBounds = composeRule.onNodeWithTag(UiTestTags.COVER_PREVIEW_CANVAS)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        assertTrue(
            "Expected landscape preview canvas in AUTO mode, got ${autoBounds.width}x${autoBounds.height}",
            autoBounds.width > autoBounds.height
        )

        // Switching to PORTRAIT flips preview canvas back to portrait (height > width)
        composeRule.onNodeWithTag(UiTestTags.COVER_ORIENTATION_PORTRAIT)
            .performScrollTo()
            .performClick()
        composeRule.waitForIdle()
        assertEquals(CanvasOrientation.PORTRAIT, orientation)

        val portraitBounds = composeRule.onNodeWithTag(UiTestTags.COVER_PREVIEW_CANVAS)
            .performScrollTo()
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        assertTrue(
            "Expected portrait preview canvas in PORTRAIT mode, got ${portraitBounds.width}x${portraitBounds.height}",
            portraitBounds.height > portraitBounds.width
        )

        // Switching to LANDSCAPE flips preview canvas to landscape again
        composeRule.onNodeWithTag(UiTestTags.COVER_ORIENTATION_LANDSCAPE)
            .performScrollTo()
            .performClick()
        composeRule.waitForIdle()
        assertEquals(CanvasOrientation.LANDSCAPE, orientation)

        val landscapeBounds = composeRule.onNodeWithTag(UiTestTags.COVER_PREVIEW_CANVAS)
            .performScrollTo()
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        assertTrue(
            "Expected landscape preview canvas in LANDSCAPE mode, got ${landscapeBounds.width}x${landscapeBounds.height}",
            landscapeBounds.width > landscapeBounds.height
        )
    }

    @Test
    @Config(qualifiers = "w412dp-h824dp-xhdpi")
    fun mobileEmptyState_showsReaderAwareTickerAndUnclippedNoticeButtons() {
        var refreshClicks = 0
        var readingAppsClicks = 0
        var scaledViewportWidthDp = 0.dp

        val koReaderOnly = listOf(
            ReaderSourceStatus(
                sourceId = "koreader",
                displayName = "KOReader",
                availability = ReaderSourceAvailability.READY,
                isEnabled = true
            )
        )
        val state = UiTestFixtures.sampleUiState(
            profile = UiTestFixtures.sampleProfile(
                model = "Palma",
                panelWidth = 824,
                panelHeight = 1648
            ),
            bookResult = BookQueryResult.EmptyLibrary(
                providerResolved = false,
                neoReaderInstalled = false,
                diagnosticNote = "No recently opened books found in KOReader."
            ),
            renderedResult = null,
            appUiScale = 1.25f
        ).copy(readerSourceStatuses = koReaderOnly)

        val callbacks = UiTestFixtures.noopCallbacks().copy(
            onRefresh = { refreshClicks++ },
            onOpenReadingApps = { readingAppsClicks++ }
        )

        composeRule.setContent {
            EinkTheme(userUiScale = 1.25f) {
                scaledViewportWidthDp = LocalBooxUiProfile.current.effectiveWidthDp.dp
                CoverScreen(
                    state = state,
                    callbacks = callbacks
                )
            }
        }
        composeRule.waitForIdle()

        // Ticker should show exact reader-aware copy without middle truncation
        composeRule.onNodeWithText("Open a book in KOReader").assertIsDisplayed()

        // CHECK AGAIN primary button should be displayed, enabled, and trigger onRefresh
        composeRule.onNodeWithText(context.getString(R.string.banner_notice_refresh))
            .assertIsDisplayed()
            .assertIsEnabled()
            .performClick()
        assertEquals(1, refreshClicks)

        // CHANGE READING APPS button should fit inside scaled viewport and trigger onOpenReadingApps
        val readingAppsBox = composeRule.onNodeWithTag(UiTestTags.BANNER_CHOOSE_READING_APPS)
            .assertIsDisplayed()
        val readingAppsBounds = readingAppsBox.getUnclippedBoundsInRoot()
        assertTrue(
            "Reading apps CTA (${readingAppsBounds.right}) overflows scaled viewport ($scaledViewportWidthDp)",
            readingAppsBounds.right <= scaledViewportWidthDp + 1.dp
        )
        composeRule.onNodeWithText(context.getString(R.string.banner_choose_reading_apps_cta))
            .assertIsDisplayed()
            .performClick()
        assertEquals(1, readingAppsClicks)

        // Compact empty preview should render as a wide horizontal card (not a skinny slit) with reader-aware copy
        val emptyPreviewBounds = composeRule.onNodeWithTag(UiTestTags.COVER_PREVIEW_CANVAS)
            .performScrollTo()
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        assertTrue(
            "Compact empty preview (${emptyPreviewBounds.width}) should not be crushed into a narrow slit",
            emptyPreviewBounds.width >= 200.dp
        )
        assertTrue(
            "Compact empty preview (${emptyPreviewBounds.right}) overflows scaled viewport ($scaledViewportWidthDp)",
            emptyPreviewBounds.right <= scaledViewportWidthDp + 1.dp
        )
        composeRule.onNodeWithText(context.getString(R.string.preview_empty_no_book_title)).assertIsDisplayed()
        composeRule.onNodeWithText("Open a book in KOReader to preview its cover here.").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w632dp-h840dp-xhdpi")
    fun tablet7Portrait_bookNoticeBanner_alignsButtonsToPreviewAndCoverLayoutColumns() {
        var refreshClicks = 0
        var readingAppsClicks = 0
        val disabledReaders = listOf(
            ReaderSourceStatus(
                sourceId = "neoreader",
                displayName = "NeoReader",
                availability = ReaderSourceAvailability.READY,
                isEnabled = false
            ),
            ReaderSourceStatus(
                sourceId = "koreader",
                displayName = "KOReader",
                availability = ReaderSourceAvailability.READY,
                isEnabled = false
            )
        )
        val state = UiTestFixtures.sampleUiState(
            profile = UiTestFixtures.sampleProfile(
                model = "GoColor7",
                panelWidth = 1264,
                panelHeight = 1680
            ),
            bookResult = BookQueryResult.EmptyLibrary(
                providerResolved = false,
                neoReaderInstalled = false,
                diagnosticNote = context.getString(R.string.reading_apps_none_enabled)
            ),
            renderedResult = null
        ).copy(readerSourceStatuses = disabledReaders)

        composeRule.setContent {
            EinkTheme {
                CoverScreen(
                    state = state,
                    callbacks = UiTestFixtures.noopCallbacks().copy(
                        onRefresh = { refreshClicks++ },
                        onOpenReadingApps = { readingAppsClicks++ }
                    )
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithText(context.getString(R.string.settings_reading_apps_none_enabled_title))
            .assertIsDisplayed()

        val readingAppsNode = composeRule.onNodeWithTag(UiTestTags.BANNER_CHOOSE_READING_APPS)
            .assertIsDisplayed()
        val checkAgainNode = composeRule.onNodeWithText(context.getString(R.string.banner_notice_refresh))
            .assertIsDisplayed()

        val readingAppsBounds = readingAppsNode.getUnclippedBoundsInRoot()
        val checkAgainBounds = checkAgainNode.getUnclippedBoundsInRoot()

        val expectedPreviewRightDp = 16f + (600f - 14f) * 0.55f
        val expectedCoverLayoutLeftDp = expectedPreviewRightDp + 14f

        assertTrue(
            "Expected side-by-side aligned tops (readingApps=${readingAppsBounds.top}, checkAgain=${checkAgainBounds.top})",
            kotlin.math.abs(readingAppsBounds.top.value - checkAgainBounds.top.value) <= 1f
        )
        assertTrue(
            "Expected side-by-side aligned bottoms (readingApps=${readingAppsBounds.bottom}, checkAgain=${checkAgainBounds.bottom})",
            kotlin.math.abs(readingAppsBounds.bottom.value - checkAgainBounds.bottom.value) <= 1f
        )
        assertTrue(
            "Expected 55/45 split widths (readingApps=${readingAppsBounds.width}, checkAgain=${checkAgainBounds.width})",
            readingAppsBounds.width > checkAgainBounds.width
        )
        assertTrue(
            "Expected CHANGE READING APPS right edge (${readingAppsBounds.right}) aligned to Preview column ($expectedPreviewRightDp)",
            kotlin.math.abs(readingAppsBounds.right.value - expectedPreviewRightDp) <= 1.5f
        )
        assertTrue(
            "Expected CHECK AGAIN left edge (${checkAgainBounds.left}) aligned to Cover Layout column ($expectedCoverLayoutLeftDp)",
            kotlin.math.abs(checkAgainBounds.left.value - expectedCoverLayoutLeftDp) <= 1.5f
        )
        assertTrue(
            "Expected 14.dp gutter between buttons (actual=${checkAgainBounds.left - readingAppsBounds.right})",
            kotlin.math.abs((checkAgainBounds.left - readingAppsBounds.right).value - 14f) <= 1.5f
        )

        readingAppsNode.performClick()
        checkAgainNode.performClick()
        assertEquals(1, readingAppsClicks)
        assertEquals(1, refreshClicks)

        // Empty 7" preview should display the wireframe placeholder title and reader copy
        composeRule.onNodeWithText(context.getString(R.string.preview_empty_no_book_title)).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.preview_empty_no_book_body)).assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w840dp-h560dp-xhdpi")
    fun tablet7Landscape_bookNoticeBanner_rendersCompactHorizontalStripWithEqualButtons() {
        val koReaderOnly = listOf(
            ReaderSourceStatus(
                sourceId = "koreader",
                displayName = "KOReader",
                availability = ReaderSourceAvailability.READY,
                isEnabled = true
            )
        )
        val state = UiTestFixtures.sampleUiState(
            profile = UiTestFixtures.sampleProfile(
                model = "GoColor7",
                panelWidth = 1264,
                panelHeight = 1680
            ),
            bookResult = BookQueryResult.EmptyLibrary(
                providerResolved = false,
                neoReaderInstalled = false,
                diagnosticNote = "No recently opened books found in KOReader."
            ),
            renderedResult = null
        ).copy(readerSourceStatuses = koReaderOnly)

        composeRule.setContent {
            EinkTheme {
                CoverScreen(
                    state = state,
                    callbacks = UiTestFixtures.noopCallbacks()
                )
            }
        }
        composeRule.waitForIdle()

        val titleBounds = composeRule.onNodeWithText(context.getString(R.string.banner_notice_empty_title))
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        val checkAgainBounds = composeRule.onNodeWithText(context.getString(R.string.banner_notice_refresh))
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        val readingAppsBounds = composeRule.onNodeWithTag(UiTestTags.BANNER_CHOOSE_READING_APPS)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()

        assertTrue(
            "Expected compact horizontal strip with CHECK AGAIN to the right of title (${titleBounds.right} <= ${checkAgainBounds.left})",
            titleBounds.right < checkAgainBounds.left
        )
        assertTrue(
            "Expected equal-width 50/50 buttons (checkAgain=${checkAgainBounds.width}, readingApps=${readingAppsBounds.width})",
            kotlin.math.abs(checkAgainBounds.width.value - readingAppsBounds.width.value) <= 2f
        )
        assertTrue(
            "Expected aligned button tops (${checkAgainBounds.top} vs ${readingAppsBounds.top})",
            kotlin.math.abs(checkAgainBounds.top.value - readingAppsBounds.top.value) <= 1f
        )
        assertTrue(
            "Expected aligned button bottoms (${checkAgainBounds.bottom} vs ${readingAppsBounds.bottom})",
            kotlin.math.abs(checkAgainBounds.bottom.value - readingAppsBounds.bottom.value) <= 1f
        )
    }

    @Test
    @Config(qualifiers = "w1100dp-h620dp-xhdpi")
    fun tablet10Landscape_emptyPreview_movesCopyToRightRailWithoutClipping() {
        val neoReaderOnly = listOf(
            ReaderSourceStatus(
                sourceId = "neoreader",
                displayName = "NeoReader",
                availability = ReaderSourceAvailability.READY,
                isEnabled = true
            )
        )
        val state = UiTestFixtures.sampleUiState(
            profile = UiTestFixtures.sampleProfile(
                model = "NoteAir",
                panelWidth = 1860,
                panelHeight = 2480
            ),
            bookResult = BookQueryResult.EmptyLibrary(
                providerResolved = true,
                neoReaderInstalled = true,
                diagnosticNote = "No open book found in NeoReader. Open a book or document in NeoReader first."
            ),
            renderedResult = null
        ).copy(readerSourceStatuses = neoReaderOnly)

        composeRule.setContent {
            EinkTheme {
                CoverScreen(
                    state = state,
                    callbacks = UiTestFixtures.noopCallbacks()
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag(UiTestTags.COVER_LANDSCAPE_SIDE_BY_SIDE).assertIsDisplayed()

        val canvasBounds = composeRule.onNodeWithTag(UiTestTags.COVER_PREVIEW_CANVAS)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        val titleBounds = composeRule.onNodeWithText(context.getString(R.string.preview_empty_no_book_title))
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        val bodyBounds = composeRule.onNodeWithText("Open a book in NeoReader to preview its cover here.")
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()

        assertTrue(
            "Expected NO COVER YET title to render in right rail (${titleBounds.left} > ${canvasBounds.right})",
            titleBounds.left > canvasBounds.right
        )
        assertTrue(
            "Expected empty preview body to render in right rail (${bodyBounds.left} > ${canvasBounds.right})",
            bodyBounds.left > canvasBounds.right
        )
    }

    @Test
    @Config(qualifiers = "w930dp-h1240dp-xhdpi")
    fun tablet10Portrait_keeps5545SplitAndDocksActionsBelowCoverWithoutOverlap() {
        val previewBmp = UiTestFixtures.samplePreviewBitmap(width = 300, height = 420)
        val state = UiTestFixtures.sampleUiState(
            profile = UiTestFixtures.sampleProfile(
                model = "NoteAir",
                panelWidth = 1860,
                panelHeight = 2480
            ),
            renderConfig = RenderConfig(
                scaleMode = ScaleMode.STRETCH,
                showProgressOverlay = true,
                progressOverlayStyle = ProgressOverlayStyle.CORNER_PILL
            ),
            renderedResult = UiTestFixtures.sampleRenderedResult(previewBmp)
        )

        composeRule.setContent {
            EinkTheme {
                CoverScreen(
                    state = state,
                    callbacks = UiTestFixtures.noopCallbacks()
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag(UiTestTags.COVER_LAYOUT_WIDE).assertIsDisplayed()

        val canvasBounds = composeRule.onNodeWithTag(UiTestTags.COVER_PREVIEW_CANVAS)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        val rotateBounds = composeRule.onNodeWithTag(UiTestTags.COVER_ROTATE_RIGHT)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        val fullscreenBounds = composeRule.onNodeWithTag(UiTestTags.COVER_FULLSCREEN_TRIGGER)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()

        assertTrue(
            "Expected rotate button docked below cover canvas (${rotateBounds.top} >= ${canvasBounds.bottom})",
            rotateBounds.top >= canvasBounds.bottom
        )
        assertTrue(
            "Expected fullscreen button docked below cover canvas (${fullscreenBounds.top} >= ${canvasBounds.bottom})",
            fullscreenBounds.top >= canvasBounds.bottom
        )

        composeRule.onNodeWithText(context.getString(R.string.framing_orientation_portrait)).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.framing_orientation_landscape)).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.framing_fallback_custom)).assertDoesNotExist()
        composeRule.onNodeWithText(context.getString(R.string.progress_card_title)).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.progress_style_corner_pill_name)).assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w632dp-h840dp-xhdpi")
    fun tablet7Portrait_readingProgressHeader_hasInlineSwitchAndProminentTitle() {
        var toggledOverlayTo: Boolean? = null
        var showProgress by mutableStateOf(true)
        val previewBmp = UiTestFixtures.samplePreviewBitmap(width = 300, height = 420)
        val profile = UiTestFixtures.sampleProfile(
            model = "GoColor7",
            panelWidth = 1264,
            panelHeight = 1680
        )
        val renderedResult = UiTestFixtures.sampleRenderedResult(previewBmp)

        composeRule.setContent {
            EinkTheme {
                CoverScreen(
                    state = UiTestFixtures.sampleUiState(
                        profile = profile,
                        renderConfig = RenderConfig(
                            scaleMode = ScaleMode.STRETCH,
                            showProgressOverlay = showProgress,
                            progressOverlayStyle = ProgressOverlayStyle.CORNER_PILL
                        ),
                        renderedResult = renderedResult
                    ),
                    callbacks = UiTestFixtures.noopCallbacks().copy(
                        onToggleProgressOverlay = {
                            toggledOverlayTo = it
                            showProgress = it
                        }
                    )
                )
            }
        }
        composeRule.waitForIdle()

        val styleNode = composeRule.onNodeWithText(context.getString(R.string.progress_style_label))
        styleNode.performScrollTo()
        val headerNode = composeRule.onNodeWithTag(UiTestTags.COVER_PROGRESS_HEADER)
        val toggleNode = composeRule.onNodeWithTag(UiTestTags.COVER_PROGRESS_TOGGLE)
        val thumbNode = composeRule.onNodeWithTag(UiTestTags.COVER_PROGRESS_TOGGLE_THUMB, useUnmergedTree = true)
        val gripNode = composeRule.onNodeWithTag(UiTestTags.COVER_PROGRESS_TOGGLE_THUMB_GRIP, useUnmergedTree = true)

        headerNode.performScrollTo()
        headerNode.assertIsDisplayed()
        toggleNode.assertIsDisplayed()
        thumbNode.assertIsDisplayed()
        gripNode.assertIsDisplayed()
        styleNode.assertIsDisplayed()

        val headerBounds = headerNode.getUnclippedBoundsInRoot()
        val onToggleBounds = toggleNode.getUnclippedBoundsInRoot()
        val onLabelBounds = composeRule.onNodeWithText(context.getString(R.string.common_on), useUnmergedTree = true)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        val onThumbBounds = thumbNode.getUnclippedBoundsInRoot()
        val onGripBounds = gripNode.getUnclippedBoundsInRoot()
        val styleBounds = styleNode.getUnclippedBoundsInRoot()

        composeRule.onNodeWithText(context.getString(R.string.common_off), useUnmergedTree = true).assertDoesNotExist()
        assertTrue(
            "Expected READING PROGRESS header not to overlap toggle (${headerBounds.right} < ${onToggleBounds.left})",
            headerBounds.right < onToggleBounds.left
        )
        assertTrue(
            "Expected READING PROGRESS header height (${headerBounds.height}) >= STYLE label height (${styleBounds.height})",
            headerBounds.height.value >= styleBounds.height.value
        )
        assertTrue("ON thumb must be right of ON label", onThumbBounds.left >= onLabelBounds.right)
        assertTrue("ON thumb must be vertical rectangle (${onThumbBounds.width}x${onThumbBounds.height})", onThumbBounds.height > onThumbBounds.width)
        assertTrue("ON grip bars must sit inside thumb", onGripBounds.left >= onThumbBounds.left && onGripBounds.right <= onThumbBounds.right)

        toggleNode.performClick()
        composeRule.waitForIdle()
        assertEquals(false, toggledOverlayTo)

        val offToggleBounds = toggleNode.assertIsDisplayed().getUnclippedBoundsInRoot()
        val offLabelBounds = composeRule.onNodeWithText(context.getString(R.string.common_off), useUnmergedTree = true)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        val offThumbBounds = thumbNode.assertIsDisplayed().getUnclippedBoundsInRoot()
        val offGripBounds = gripNode.assertIsDisplayed().getUnclippedBoundsInRoot()
        composeRule.onNodeWithText(context.getString(R.string.common_on), useUnmergedTree = true).assertDoesNotExist()
        assertTrue("OFF thumb must be left of OFF label", offThumbBounds.right <= offLabelBounds.left)
        assertTrue("OFF thumb must be vertical rectangle (${offThumbBounds.width}x${offThumbBounds.height})", offThumbBounds.height > offThumbBounds.width)
        assertTrue("OFF grip bars must sit inside thumb", offGripBounds.left >= offThumbBounds.left && offGripBounds.right <= offThumbBounds.right)
        assertTrue(
            "Switch width must stay constant across ON/OFF (${onToggleBounds.width} vs ${offToggleBounds.width})",
            kotlin.math.abs(onToggleBounds.width.value - offToggleBounds.width.value) <= 1f
        )

        toggleNode.performClick()
        composeRule.waitForIdle()
        assertEquals(true, toggledOverlayTo)
    }

    @Test
    @Config(qualifiers = "w412dp-h824dp-xhdpi")
    fun mobile125Scale_previewHeaderChips_staySingleLineWithoutClipping() {
        var toggledFallbackTo: Boolean? = null
        val previewBmp = UiTestFixtures.samplePreviewBitmap(width = 300, height = 600)
        val state = UiTestFixtures.sampleUiState(
            profile = UiTestFixtures.sampleProfile(
                model = "Palma",
                panelWidth = 824,
                panelHeight = 1648
            ),
            renderedResult = UiTestFixtures.sampleRenderedResult(previewBmp),
            appUiScale = 1.25f
        )

        composeRule.setContent {
            EinkTheme(userUiScale = 1.25f) {
                CoverScreen(
                    state = state,
                    callbacks = UiTestFixtures.noopCallbacks().copy(
                        onToggleFallbackPreview = { toggledFallbackTo = it }
                    )
                )
            }
        }
        composeRule.waitForIdle()

        val previewNode = composeRule.onNodeWithText(context.getString(R.string.preview_header_title))
            .assertIsDisplayed()
        val artNode = composeRule.onNodeWithTag(UiTestTags.COVER_PREVIEW_CHIP_ART)
            .assertIsDisplayed()
        val fallbackNode = composeRule.onNodeWithTag(UiTestTags.COVER_PREVIEW_CHIP_FALLBACK)
            .assertIsDisplayed()

        val previewBounds = previewNode.getUnclippedBoundsInRoot()
        val artBounds = artNode.getUnclippedBoundsInRoot()
        val fallbackBounds = fallbackNode.getUnclippedBoundsInRoot()

        assertTrue(
            "Expected aligned COVER ART / FALLBACK tops (${artBounds.top} vs ${fallbackBounds.top})",
            kotlin.math.abs(artBounds.top.value - fallbackBounds.top.value) <= 1f
        )
        assertTrue(
            "Expected aligned COVER ART / FALLBACK bottoms (${artBounds.bottom} vs ${fallbackBounds.bottom})",
            kotlin.math.abs(artBounds.bottom.value - fallbackBounds.bottom.value) <= 1f
        )
        assertTrue(
            "Expected PREVIEW to vertically overlap same row as chips (preview=${previewBounds.top}..${previewBounds.bottom}, art=${artBounds.top}..${artBounds.bottom})",
            previewBounds.bottom > artBounds.top && previewBounds.top < artBounds.bottom
        )
        assertTrue(
            "Expected PREVIEW to the left of COVER ART (${previewBounds.right} < ${artBounds.left})",
            previewBounds.right < artBounds.left
        )
        assertTrue(
            "Expected COVER ART to the left of FALLBACK (${artBounds.right} <= ${fallbackBounds.left})",
            artBounds.right <= fallbackBounds.left
        )
        assertTrue(
            "Expected FALLBACK chip not crushed (${fallbackBounds.width} >= 56.dp)",
            fallbackBounds.width.value >= 56f
        )

        fallbackNode.performClick()
        assertEquals(true, toggledFallbackTo)
    }

    @Test
    @Config(qualifiers = "w412dp-h824dp-xhdpi")
    fun stylePickerDialog_activeBadgeMatchesWireframeIconHeight() {
        val previewBmp = UiTestFixtures.samplePreviewBitmap(width = 300, height = 600)
        val state = UiTestFixtures.sampleUiState(
            profile = UiTestFixtures.sampleProfile(
                model = "Palma",
                panelWidth = 824,
                panelHeight = 1648
            ),
            renderConfig = RenderConfig(
                scaleMode = ScaleMode.STRETCH,
                showProgressOverlay = true,
                progressOverlayStyle = ProgressOverlayStyle.BOOKMARK
            ),
            renderedResult = UiTestFixtures.sampleRenderedResult(previewBmp),
            appUiScale = 1.25f
        )

        composeRule.setContent {
            EinkTheme(userUiScale = 1.25f) {
                CoverScreen(
                    state = state,
                    callbacks = UiTestFixtures.noopCallbacks()
                )
            }
        }
        composeRule.waitForIdle()

        val styleTrigger = composeRule.onNodeWithTag(UiTestTags.COVER_PROGRESS_STYLE_TRIGGER)
        styleTrigger.performScrollTo()
        styleTrigger.assertIsDisplayed()
        styleTrigger.performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText(context.getString(R.string.progress_style_active_badge))
            .performScrollTo()
        val iconNode = composeRule.onNodeWithTag(
            UiTestTags.COVER_PROGRESS_STYLE_ACTIVE_ICON,
            useUnmergedTree = true
        ).assertIsDisplayed()
        val badgeNode = composeRule.onNodeWithTag(
            UiTestTags.COVER_PROGRESS_STYLE_ACTIVE_BADGE,
            useUnmergedTree = true
        ).assertIsDisplayed()

        val iconBounds = iconNode.getUnclippedBoundsInRoot()
        val badgeBounds = badgeNode.getUnclippedBoundsInRoot()

        assertTrue(
            "Expected icon height (${iconBounds.height}) and active badge height (${badgeBounds.height}) to match",
            kotlin.math.abs(iconBounds.height.value - badgeBounds.height.value) <= 1f
        )
        assertTrue(
            "Expected icon top (${iconBounds.top}) and active badge top (${badgeBounds.top}) to align",
            kotlin.math.abs(iconBounds.top.value - badgeBounds.top.value) <= 1f
        )
        assertTrue(
            "Expected icon bottom (${iconBounds.bottom}) and active badge bottom (${badgeBounds.bottom}) to align",
            kotlin.math.abs(iconBounds.bottom.value - badgeBounds.bottom.value) <= 1f
        )
        assertTrue(
            "Expected gap between icon (${iconBounds.right}) and active badge (${badgeBounds.left})",
            iconBounds.right < badgeBounds.left
        )
    }

    @Test
    @Config(qualifiers = "w632dp-h840dp-xhdpi")
    fun tablet7Portrait125Scale_stylePickerDialog_usesAvailableWidth() {
        val previewBmp = UiTestFixtures.samplePreviewBitmap(width = 300, height = 420)
        val state = UiTestFixtures.sampleUiState(
            profile = UiTestFixtures.sampleProfile(
                model = "GoColor7",
                panelWidth = 1264,
                panelHeight = 1680
            ),
            renderConfig = RenderConfig(
                scaleMode = ScaleMode.STRETCH,
                showProgressOverlay = true,
                progressOverlayStyle = ProgressOverlayStyle.CORNER_PILL
            ),
            renderedResult = UiTestFixtures.sampleRenderedResult(previewBmp),
            appUiScale = 1.25f
        )

        composeRule.setContent {
            EinkTheme(userUiScale = 1.25f) {
                CoverScreen(
                    state = state,
                    callbacks = UiTestFixtures.noopCallbacks()
                )
            }
        }
        composeRule.waitForIdle()

        val styleTrigger = composeRule.onNodeWithTag(UiTestTags.COVER_PROGRESS_STYLE_TRIGGER)
        styleTrigger.performScrollTo()
        styleTrigger.assertIsDisplayed()
        styleTrigger.performClick()
        composeRule.waitForIdle()

        val dialogBounds = composeRule.onNodeWithTag(UiTestTags.COVER_PROGRESS_STYLE_DIALOG)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()

        assertTrue(
            "Expected style dialog to use available 7\" 125% width (>= 450.dp, actual=${dialogBounds.width})",
            dialogBounds.width.value >= 450f
        )
    }

    @Test
    @Config(qualifiers = "vi-rVN-w1024dp-h1365dp-xhdpi")
    fun tablet10Portrait115ScaleVi_docksActionsBelowCoverAndFitsScalingButtons() {
        val previewBmp = UiTestFixtures.samplePreviewBitmap(width = 300, height = 420)
        val thumbBmp = UiTestFixtures.samplePreviewBitmap(width = 160, height = 100)
        val state = UiTestFixtures.sampleUiState(
            profile = UiTestFixtures.sampleProfile(
                model = "NoteAir",
                panelWidth = 1860,
                panelHeight = 2480
            ),
            renderConfig = RenderConfig(
                scaleMode = ScaleMode.CENTER_CROP,
                fallbackMode = FallbackMode.CUSTOM_WALLPAPER,
                hasCustomWallpaper = true,
                showProgressOverlay = true,
                progressOverlayStyle = ProgressOverlayStyle.CORNER_PILL
            ),
            renderedResult = UiTestFixtures.sampleRenderedResult(previewBmp),
            appUiScale = 1.15f
        ).copy(
            customWallpaperThumbnail = thumbBmp,
            customWallpaperDimensions = "2560 × 1600 px",
            customWallpaperSizeKb = 1291L,
            forceFallbackPreview = true
        )

        composeRule.setContent {
            EinkTheme(userUiScale = 1.15f) {
                CoverScreen(
                    state = state,
                    callbacks = UiTestFixtures.noopCallbacks()
                )
            }
        }
        composeRule.waitForIdle()

        val canvasBounds = composeRule.onNodeWithTag(UiTestTags.COVER_PREVIEW_CANVAS)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        val rotateBounds = composeRule.onNodeWithTag(UiTestTags.COVER_ROTATE_RIGHT)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        val fullscreenBounds = composeRule.onNodeWithTag(UiTestTags.COVER_FULLSCREEN_TRIGGER)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()

        assertTrue(
            "Expected rotate button docked below cover canvas (${rotateBounds.top} >= ${canvasBounds.bottom})",
            rotateBounds.top >= canvasBounds.bottom
        )
        assertTrue(
            "Expected fullscreen button docked below cover canvas (${fullscreenBounds.top} >= ${canvasBounds.bottom})",
            fullscreenBounds.top >= canvasBounds.bottom
        )

        composeRule.onNodeWithTag(UiTestTags.COVER_FIT_MODE).assertIsDisplayed()
        composeRule.onNodeWithTag(UiTestTags.COVER_FILL_MODE).assertIsDisplayed()
        composeRule.onNodeWithTag(UiTestTags.COVER_STRETCH_MODE).assertIsDisplayed()
        composeRule.onNodeWithTag(UiTestTags.COVER_FRAMED_MODE).assertIsDisplayed()
        composeRule.onNodeWithTag(UiTestTags.COVER_ORIENTATION_AUTO).assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "vi-rVN-w1240dp-h930dp-xhdpi")
    fun tablet10Landscape115ScaleVi_sourceChipsFitProportionalWithoutStacking() {
        val previewBmp = UiTestFixtures.samplePreviewBitmap(width = 300, height = 420)
        val state = UiTestFixtures.sampleUiState(
            profile = UiTestFixtures.sampleProfile(
                model = "NoteAir",
                panelWidth = 1860,
                panelHeight = 2480
            ),
            renderConfig = RenderConfig(
                scaleMode = ScaleMode.CENTER_CROP,
                showProgressOverlay = true,
                progressOverlayStyle = ProgressOverlayStyle.CORNER_PILL
            ),
            renderedResult = UiTestFixtures.sampleRenderedResult(previewBmp),
            appUiScale = 1.15f
        ).copy(forceFallbackPreview = true)

        composeRule.setContent {
            EinkTheme(userUiScale = 1.15f) {
                CoverScreen(
                    state = state,
                    callbacks = UiTestFixtures.noopCallbacks()
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag(UiTestTags.COVER_LANDSCAPE_SIDE_BY_SIDE).assertIsDisplayed()
        val artBounds = composeRule.onNodeWithTag(UiTestTags.COVER_PREVIEW_CHIP_ART)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        val fallbackBounds = composeRule.onNodeWithTag(UiTestTags.COVER_PREVIEW_CHIP_FALLBACK)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()

        assertTrue(
            "Expected proportional horizontal chips on same row (${artBounds.top} vs ${fallbackBounds.top})",
            kotlin.math.abs(artBounds.top.value - fallbackBounds.top.value) <= 1f
        )
        assertTrue(
            "Expected art chip left of fallback chip (${artBounds.right} <= ${fallbackBounds.left})",
            artBounds.right <= fallbackBounds.left
        )
        assertTrue(
            "Expected longer Vietnamese BÌA THAY THẾ chip (${fallbackBounds.width}) >= ẢNH BÌA (${artBounds.width})",
            fallbackBounds.width >= artBounds.width
        )
    }

    @Test
    @Config(qualifiers = "vi-rVN-w840dp-h632dp-xhdpi")
    fun tablet7Landscape115ScaleVi_sourceChipsFitProportionalWithoutClipping() {
        val previewBmp = UiTestFixtures.samplePreviewBitmap(width = 300, height = 420)
        val state = UiTestFixtures.sampleUiState(
            profile = UiTestFixtures.sampleProfile(
                model = "GoColor7",
                panelWidth = 1264,
                panelHeight = 1680
            ),
            renderConfig = RenderConfig(
                scaleMode = ScaleMode.CENTER_CROP,
                showProgressOverlay = true,
                progressOverlayStyle = ProgressOverlayStyle.CORNER_PILL
            ),
            renderedResult = UiTestFixtures.sampleRenderedResult(previewBmp),
            appUiScale = 1.15f
        )

        composeRule.setContent {
            EinkTheme(userUiScale = 1.15f) {
                CoverScreen(
                    state = state,
                    callbacks = UiTestFixtures.noopCallbacks()
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag(UiTestTags.COVER_LANDSCAPE_SIDE_BY_SIDE).assertIsDisplayed()
        val artBounds = composeRule.onNodeWithTag(UiTestTags.COVER_PREVIEW_CHIP_ART)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        val fallbackBounds = composeRule.onNodeWithTag(UiTestTags.COVER_PREVIEW_CHIP_FALLBACK)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()

        assertTrue(
            "Expected proportional horizontal chips on same row (${artBounds.top} vs ${fallbackBounds.top})",
            kotlin.math.abs(artBounds.top.value - fallbackBounds.top.value) <= 1f
        )
        assertTrue(
            "Expected art chip left of fallback chip (${artBounds.right} <= ${fallbackBounds.left})",
            artBounds.right <= fallbackBounds.left
        )
        assertTrue(
            "Expected longer Vietnamese BÌA THAY THẾ chip (${fallbackBounds.width}) > ẢNH BÌA (${artBounds.width})",
            fallbackBounds.width > artBounds.width
        )
    }

    @Test
    @Config(qualifiers = "w412dp-h824dp-xhdpi")
    fun mobilePortrait_appOffBannerOmitsTurnOnButtonAndDocksActionsBelowCover() {
        val previewBmp = UiTestFixtures.samplePreviewBitmap(width = 300, height = 600)
        val state = UiTestFixtures.sampleUiState(
            profile = UiTestFixtures.sampleProfile(
                model = "Palma",
                panelWidth = 824,
                panelHeight = 1648
            ),
            isAppEnabled = false,
            renderedResult = UiTestFixtures.sampleRenderedResult(previewBmp)
        )

        composeRule.setContent {
            EinkTheme {
                CoverScreen(
                    state = state,
                    callbacks = UiTestFixtures.noopCallbacks()
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithText(context.getString(R.string.banner_app_off_body)).assertIsDisplayed()
        composeRule.onNodeWithText("TURN ON", ignoreCase = true).assertDoesNotExist()

        val canvasNode = composeRule.onNodeWithTag(UiTestTags.COVER_PREVIEW_CANVAS)
        canvasNode.performScrollTo()
        val canvasBounds = canvasNode.assertIsDisplayed().getUnclippedBoundsInRoot()

        val rotateNode = composeRule.onNodeWithTag(UiTestTags.COVER_ROTATE_RIGHT)
        rotateNode.performScrollTo()
        val rotateBounds = rotateNode.assertIsDisplayed().getUnclippedBoundsInRoot()

        val fullscreenNode = composeRule.onNodeWithTag(UiTestTags.COVER_FULLSCREEN_TRIGGER)
        fullscreenNode.performScrollTo()
        val fullscreenBounds = fullscreenNode.assertIsDisplayed().getUnclippedBoundsInRoot()

        assertTrue(
            "Expected rotate button docked below cover canvas (${rotateBounds.top} >= ${canvasBounds.bottom})",
            rotateBounds.top >= canvasBounds.bottom
        )
        assertTrue(
            "Expected fullscreen button docked below cover canvas (${fullscreenBounds.top} >= ${canvasBounds.bottom})",
            fullscreenBounds.top >= canvasBounds.bottom
        )
        assertTrue(
            "Expected rotate & fullscreen in single horizontal row (${rotateBounds.top} vs ${fullscreenBounds.top})",
            kotlin.math.abs(rotateBounds.top.value - fullscreenBounds.top.value) <= 1f
        )
        assertTrue(
            "Expected rotate button left of fullscreen button (${rotateBounds.right} <= ${fullscreenBounds.left})",
            rotateBounds.right <= fullscreenBounds.left
        )
        assertTrue(
            "Expected mobile action bar (${fullscreenBounds.right - rotateBounds.left}) wider than cover canvas (${canvasBounds.width})",
            (fullscreenBounds.right - rotateBounds.left) > canvasBounds.width + 20.dp
        )
    }

    private fun assertPositionDropdownMatchesTriggerPixelWidth(
        model: String,
        panelWidth: Int,
        panelHeight: Int,
        userUiScale: Float
    ) {
        val previewBmp = UiTestFixtures.samplePreviewBitmap(width = 300, height = 420)
        val state = UiTestFixtures.sampleUiState(
            profile = UiTestFixtures.sampleProfile(
                model = model,
                panelWidth = panelWidth,
                panelHeight = panelHeight
            ),
            renderConfig = RenderConfig(
                scaleMode = ScaleMode.STRETCH,
                showProgressOverlay = true,
                progressOverlayStyle = ProgressOverlayStyle.CORNER_PILL
            ),
            renderedResult = UiTestFixtures.sampleRenderedResult(previewBmp),
            appUiScale = userUiScale
        )

        composeRule.setContent {
            EinkTheme(userUiScale = userUiScale) {
                CoverScreen(
                    state = state,
                    callbacks = UiTestFixtures.noopCallbacks()
                )
            }
        }
        composeRule.waitForIdle()

        val triggerNode = composeRule.onNodeWithTag(UiTestTags.COVER_PROGRESS_POSITION_TRIGGER)
        triggerNode.performScrollTo()
        triggerNode.assertIsDisplayed()
        val triggerWidthPx = triggerNode.fetchSemanticsNode().boundsInRoot.width

        triggerNode.performClick()
        composeRule.waitForIdle()

        val optionNode = composeRule.onNodeWithTag(
            UiTestTags.coverProgressPositionOption(ProgressOverlayPosition.BOTTOM_RIGHT.name)
        ).assertIsDisplayed()
        val optionWidthPx = optionNode.fetchSemanticsNode().boundsInRoot.width

        assertTrue(
            "Expected dropdown option px width ($optionWidthPx) to match trigger px width ($triggerWidthPx) on $model at ${userUiScale}x",
            kotlin.math.abs(optionWidthPx - triggerWidthPx) <= 6f
        )
    }

    @Test
    @Config(qualifiers = "w412dp-h824dp-xhdpi")
    fun mobile125Scale_positionDropdown_matchesTriggerPixelWidth() =
        assertPositionDropdownMatchesTriggerPixelWidth(
            model = "Palma",
            panelWidth = 824,
            panelHeight = 1648,
            userUiScale = 1.25f
        )

    @Test
    @Config(qualifiers = "w632dp-h840dp-xhdpi")
    fun tablet7_125Scale_positionDropdown_matchesTriggerPixelWidth() =
        assertPositionDropdownMatchesTriggerPixelWidth(
            model = "GoColor7",
            panelWidth = 1264,
            panelHeight = 1680,
            userUiScale = 1.25f
        )

    @Test
    @Config(qualifiers = "w930dp-h1240dp-xhdpi")
    fun tablet10_positionDropdown_matchesTriggerPixelWidth() =
        assertPositionDropdownMatchesTriggerPixelWidth(
            model = "NoteAir",
            panelWidth = 1860,
            panelHeight = 2480,
            userUiScale = 1.0f
        )

    @Test
    @Config(qualifiers = "w632dp-h840dp-xhdpi")
    fun fallbackModeSelector_hiddenOnCoverArt_andPositionedAtTopOfFallbackLayout() {
        var forceFallbackPreview by mutableStateOf(false)
        val previewBmp = UiTestFixtures.samplePreviewBitmap(width = 300, height = 420)
        val profile = UiTestFixtures.sampleProfile(
            model = "GoColor7",
            panelWidth = 1264,
            panelHeight = 1680
        )

        composeRule.setContent {
            EinkTheme {
                CoverScreen(
                    state = UiTestFixtures.sampleUiState(
                        profile = profile,
                        renderConfig = RenderConfig(
                            scaleMode = ScaleMode.CENTER_CROP,
                            fallbackMode = FallbackMode.CUSTOM_WALLPAPER
                        ),
                        renderedResult = UiTestFixtures.sampleRenderedResult(previewBmp)
                    ).copy(forceFallbackPreview = forceFallbackPreview),
                    callbacks = UiTestFixtures.noopCallbacks()
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithText(context.getString(R.string.framing_fallback_label)).assertDoesNotExist()
        composeRule.onNodeWithText(context.getString(R.string.framing_fallback_custom)).assertDoesNotExist()

        forceFallbackPreview = true
        composeRule.waitForIdle()

        val fallbackLabelBounds = composeRule.onNodeWithText(context.getString(R.string.framing_fallback_label))
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        composeRule.onNodeWithText(context.getString(R.string.framing_fallback_typographic)).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.framing_fallback_custom)).assertIsDisplayed()
        val scaleLabelBounds = composeRule.onNodeWithText(context.getString(R.string.framing_scale_label))
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()

        assertTrue(
            "Expected WHEN COVER IS MISSING (${fallbackLabelBounds.bottom}) above SCALING (${scaleLabelBounds.top})",
            fallbackLabelBounds.bottom < scaleLabelBounds.top
        )
    }

    @Test
    @Config(qualifiers = "w632dp-h840dp-xhdpi")
    fun coverlessFallbackSwitch_keepsFallbackLayoutAndNoCoverChipStableWhileRendering() {
        var isActiveBookCoverless by mutableStateOf(true)
        val previewBmp = UiTestFixtures.samplePreviewBitmap(width = 300, height = 420)
        val profile = UiTestFixtures.sampleProfile(
            model = "GoColor7",
            panelWidth = 1264,
            panelHeight = 1680
        )

        composeRule.setContent {
            EinkTheme {
                CoverScreen(
                    state = UiTestFixtures.sampleUiState(
                        profile = profile,
                        renderConfig = RenderConfig(
                            fallbackMode = FallbackMode.CUSTOM_WALLPAPER
                        ),
                        renderedResult = UiTestFixtures.sampleRenderedResult(previewBmp).copy(isFallback = true)
                    ).copy(
                        forceFallbackPreview = false,
                        isActiveBookCoverless = isActiveBookCoverless,
                        isRenderingPreview = true
                    ),
                    callbacks = UiTestFixtures.noopCallbacks()
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithText(context.getString(R.string.framing_title_fallback)).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.framing_fallback_label)).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.framing_fallback_typographic)).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.framing_fallback_custom)).assertIsDisplayed()
        composeRule.onNodeWithTag(UiTestTags.COVER_PREVIEW_CHIP_ART)
            .assertIsNotEnabled()
            .assertTextContains(context.getString(R.string.preview_chip_no_cover))
        composeRule.onNodeWithText(context.getString(R.string.preview_rendering_canvas)).assertDoesNotExist()

        // Non-coverless book switching from Fallback back to Illustration should still show cover framing & rendering state
        isActiveBookCoverless = false
        composeRule.waitForIdle()

        composeRule.onNodeWithText(context.getString(R.string.framing_title_cover)).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.preview_rendering_canvas)).assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w632dp-h840dp-xhdpi")
    fun privacyModeOn_showsBannerHidesProgressRelabelsFramingAndBlocksStandbyRotation() {
        val previewBmp = UiTestFixtures.samplePreviewBitmap(width = 300, height = 420)
        val activeBook = UiTestFixtures.sampleBook(title = "Visible In Ticker Only")
        val state = UiTestFixtures.sampleUiState(
            profile = UiTestFixtures.sampleProfile(
                model = "GoColor7",
                panelWidth = 1264,
                panelHeight = 1680
            ),
            bookResult = BookQueryResult.Success(activeBook),
            renderConfig = RenderConfig(
                privacyModeEnabled = true,
                fallbackMode = FallbackMode.CUSTOM_WALLPAPER,
                hasCustomWallpaper = false,
                showProgressOverlay = true
            ),
            renderedResult = UiTestFixtures.sampleRenderedResult(previewBmp).copy(
                sourceFormat = "PRIVACY_STANDBY",
                isFallback = true,
                sourcePreviewBitmap = null
            )
        )

        composeRule.setContent {
            EinkTheme {
                CoverScreen(
                    state = state,
                    callbacks = UiTestFixtures.noopCallbacks()
                )
            }
        }
        composeRule.waitForIdle()

        // Privacy banner shown in top banner row, compact, and with no TURN OFF button
        val canvasBounds = composeRule.onNodeWithTag(UiTestTags.COVER_PREVIEW_CANVAS)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        val bannerBounds = composeRule.onNodeWithTag(UiTestTags.COVER_PRIVACY_BANNER)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        assertTrue(
            "Expected privacy banner above preview canvas (${bannerBounds.bottom} <= ${canvasBounds.top})",
            bannerBounds.bottom <= canvasBounds.top
        )
        assertTrue(
            "Expected compact privacy banner height (${bannerBounds.height} <= 84.dp)",
            bannerBounds.height <= 84.dp
        )
        composeRule.onNodeWithText("TURN OFF", ignoreCase = true).assertDoesNotExist()

        // Ticker still shows active book title so user knows what will restore
        composeRule.onNodeWithText("Visible In Ticker Only").assertIsDisplayed()

        // Progress card hidden, interactive chips replaced by PRIVACY COVER pill
        composeRule.onNodeWithTag(UiTestTags.COVER_PROGRESS_HEADER).assertDoesNotExist()
        composeRule.onNodeWithTag(UiTestTags.COVER_PREVIEW_CHIP_ART).assertDoesNotExist()
        composeRule.onNodeWithTag(UiTestTags.COVER_PREVIEW_CHIP_FALLBACK).assertDoesNotExist()
        // PreviewStatusPill shows preview_chip_privacy and CoverFramingCard shows framing_title_cover
        val chipLabel = context.getString(R.string.preview_chip_privacy)
        val framingLabel = context.getString(R.string.framing_title_cover)
        if (chipLabel == framingLabel) {
            val privacyLabels = composeRule.onAllNodes(
                hasText(framingLabel)
            ).fetchSemanticsNodes()
            assertEquals(2, privacyLabels.size)
        } else {
            composeRule.onNodeWithText(chipLabel).assertIsDisplayed()
            composeRule.onNodeWithText(framingLabel).assertIsDisplayed()
        }
        composeRule.onNodeWithText(context.getString(R.string.framing_privacy_style_label)).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.framing_fallback_minimal_standby)).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.framing_privacy_custom_empty)).assertIsDisplayed()

        // PRIVACY_STANDBY is never rotatable even when fallbackMode == CUSTOM_WALLPAPER has no image
        assertFalse(isCoverRotatable(state))
        composeRule.onNodeWithTag(UiTestTags.COVER_ROTATE_RIGHT).assertDoesNotExist()
    }

    private fun assertPrivacyToggleKeepsPreviewCanvasBoundsStable() {
        val model = "GoColor7"
        val panelWidth = 1264
        val panelHeight = 1680
        val portraitBookBmp = UiTestFixtures.samplePreviewBitmap(width = 300, height = 480)
        val bookRendered = UiTestFixtures.sampleRenderedResult(portraitBookBmp).copy(
            originalWidth = 600,
            originalHeight = 960,
            isFallback = false,
            sourceFormat = "JPEG"
        )
        val privacyRendered = UiTestFixtures.sampleRenderedResult(portraitBookBmp).copy(
            sourceFormat = "PRIVACY_STANDBY",
            isFallback = true,
            sourcePreviewBitmap = null
        )
        val profile = UiTestFixtures.sampleProfile(
            model = model,
            panelWidth = panelWidth,
            panelHeight = panelHeight
        )

        var privacyEnabled by mutableStateOf(false)
        var isRenderingPreview by mutableStateOf(false)
        var currentRendered by mutableStateOf(bookRendered)

        composeRule.setContent {
            EinkTheme {
                Scaffold(
                    containerColor = EinkWhite,
                    topBar = {
                        BookCoverTopBar(
                            isAppEnabled = true,
                            onToggleAppEnabled = {},
                            isPrivacyModeEnabled = privacyEnabled,
                            onTogglePrivacyMode = {}
                        )
                    },
                    bottomBar = {
                        BookCoverBottomBar(
                            selectedTab = BookCoverTab.COVER,
                            onTabSelected = {}
                        )
                    }
                ) { innerPadding ->
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                    ) {
                        CoverScreen(
                            state = UiTestFixtures.sampleUiState(
                                profile = profile,
                                renderConfig = RenderConfig(
                                    scaleMode = ScaleMode.FIT_CENTER,
                                    privacyModeEnabled = privacyEnabled,
                                    showProgressOverlay = true
                                ),
                                renderedResult = currentRendered
                            ).copy(isRenderingPreview = isRenderingPreview),
                            callbacks = UiTestFixtures.noopCallbacks()
                        )
                    }
                }
            }
        }
        composeRule.waitForIdle()

        val initial = composeRule.onNodeWithTag(UiTestTags.COVER_PREVIEW_CANVAS)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()

        fun assertSameBounds(stage: String) {
            val actual = composeRule.onNodeWithTag(UiTestTags.COVER_PREVIEW_CANVAS)
                .assertIsDisplayed()
                .getUnclippedBoundsInRoot()
            assertTrue(
                "$model [$stage]: width shifted (${initial.width} -> ${actual.width})",
                kotlin.math.abs(actual.width.value - initial.width.value) <= 3f
            )
            assertTrue(
                "$model [$stage]: height shifted (${initial.height} -> ${actual.height})",
                kotlin.math.abs(actual.height.value - initial.height.value) <= 3f
            )
        }

        // Intermediate Privacy ON frame with stale book renderedResult
        privacyEnabled = true
        isRenderingPreview = true
        composeRule.waitForIdle()
        assertSameBounds("privacy_on_loading")

        // Settled Privacy ON
        currentRendered = privacyRendered
        isRenderingPreview = false
        composeRule.waitForIdle()
        assertSameBounds("privacy_on_settled")
        composeRule.onNodeWithTag(UiTestTags.COVER_PRIVACY_BANNER).assertIsDisplayed()
        composeRule.onNodeWithText("TURN OFF", ignoreCase = true).assertDoesNotExist()

        // Intermediate Privacy OFF frame with stale PRIVACY_STANDBY renderedResult
        privacyEnabled = false
        isRenderingPreview = true
        composeRule.waitForIdle()
        assertSameBounds("privacy_off_loading")

        // Settled Privacy OFF
        currentRendered = bookRendered
        isRenderingPreview = false
        composeRule.waitForIdle()
        assertSameBounds("privacy_off_settled")
    }

    @Test
    @Config(qualifiers = "w632dp-h840dp-xhdpi")
    fun privacyModeToggle_keepsPreviewCanvasBoundsStableOnGoColor7Portrait() {
        assertPrivacyToggleKeepsPreviewCanvasBoundsStable()
    }

    @Test
    @Config(qualifiers = "w632dp-h840dp-xhdpi")
    fun privacyModeToggle_portraitCoverToLandscapeCustomWallpaper_switchesCleanlyWithoutStaleRatio() {
        val portraitCoverSrc = UiTestFixtures.samplePreviewBitmap(width = 300, height = 400)
        val landscapeWpSrc = UiTestFixtures.samplePreviewBitmap(width = 480, height = 270)
        val bookRendered = UiTestFixtures.sampleRenderedResult(portraitCoverSrc).copy(
            originalWidth = 600,
            originalHeight = 800,
            isFallback = false,
            sourceFormat = "JPEG",
            sourcePreviewBitmap = portraitCoverSrc
        )
        val wpRendered = UiTestFixtures.sampleRenderedResult(landscapeWpSrc).copy(
            originalWidth = 1600,
            originalHeight = 900,
            isFallback = true,
            sourceFormat = "CUSTOM_WALLPAPER",
            sourcePreviewBitmap = landscapeWpSrc
        )
        val profile = UiTestFixtures.sampleProfile(
            model = "GoColor7",
            panelWidth = 1264,
            panelHeight = 1680
        )

        var privacyEnabled by mutableStateOf(false)
        var isRenderingPreview by mutableStateOf(false)
        var currentRendered by mutableStateOf(bookRendered)

        composeRule.setContent {
            EinkTheme {
                CoverScreen(
                    state = UiTestFixtures.sampleUiState(
                        profile = profile,
                        renderConfig = RenderConfig(
                            scaleMode = ScaleMode.FIT_CENTER,
                            fallbackMode = FallbackMode.CUSTOM_WALLPAPER,
                            hasCustomWallpaper = true,
                            privacyModeEnabled = privacyEnabled
                        ),
                        renderedResult = currentRendered
                    ).copy(isRenderingPreview = isRenderingPreview),
                    callbacks = UiTestFixtures.noopCallbacks()
                )
            }
        }
        composeRule.waitForIdle()

        // 1. Settled portrait book cover -> portrait canvas
        val portraitBounds = composeRule.onNodeWithTag(UiTestTags.COVER_PREVIEW_CANVAS)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        assertTrue(
            "Expected portrait canvas for 3:4 cover, got ${portraitBounds.width}x${portraitBounds.height}",
            portraitBounds.height > portraitBounds.width
        )

        // 2. Rapid Privacy ON with stale portrait book cover -> shows updating placeholder, never stale cover
        privacyEnabled = true
        isRenderingPreview = true
        composeRule.waitForIdle()
        composeRule.onNodeWithText(context.getString(R.string.preview_rendering_canvas)).assertIsDisplayed()

        // 3. Settled Privacy ON with 16:9 landscape custom wallpaper -> landscape canvas
        currentRendered = wpRendered
        isRenderingPreview = false
        composeRule.waitForIdle()
        val landscapeBounds = composeRule.onNodeWithTag(UiTestTags.COVER_PREVIEW_CANVAS)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        assertTrue(
            "Expected landscape canvas for 16:9 custom wallpaper, got ${landscapeBounds.width}x${landscapeBounds.height}",
            landscapeBounds.width > landscapeBounds.height
        )
        composeRule.onNodeWithText(context.getString(R.string.preview_rendering_canvas)).assertDoesNotExist()

        // 4. Rapid Privacy OFF with stale 16:9 landscape custom wallpaper -> shows updating placeholder
        privacyEnabled = false
        isRenderingPreview = true
        composeRule.waitForIdle()
        composeRule.onNodeWithText(context.getString(R.string.preview_rendering_canvas)).assertIsDisplayed()

        // 5. Settled Privacy OFF back to 3:4 portrait cover -> portrait canvas again
        currentRendered = bookRendered
        isRenderingPreview = false
        composeRule.waitForIdle()
        val restoredBounds = composeRule.onNodeWithTag(UiTestTags.COVER_PREVIEW_CANVAS)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        assertTrue(
            "Expected portrait canvas restored for 3:4 cover, got ${restoredBounds.width}x${restoredBounds.height}",
            restoredBounds.height > restoredBounds.width
        )
        composeRule.onNodeWithText(context.getString(R.string.preview_rendering_canvas)).assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = "w412dp-h824dp-xhdpi")
    fun privacyModeOn_compactPortrait_hidesProgressCard() {
        val previewBmp = UiTestFixtures.samplePreviewBitmap(width = 300, height = 600)
        val state = UiTestFixtures.sampleUiState(
            profile = UiTestFixtures.sampleProfile(
                model = "Palma",
                panelWidth = 824,
                panelHeight = 1648
            ),
            renderConfig = RenderConfig(
                privacyModeEnabled = true,
                showProgressOverlay = true
            ),
            renderedResult = UiTestFixtures.sampleRenderedResult(previewBmp).copy(
                sourceFormat = "PRIVACY_STANDBY",
                isFallback = true,
                sourcePreviewBitmap = null
            )
        )

        composeRule.setContent {
            EinkTheme {
                CoverScreen(
                    state = state,
                    callbacks = UiTestFixtures.noopCallbacks()
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag(UiTestTags.COVER_LAYOUT_COMPACT).assertIsDisplayed()
        composeRule.onNodeWithTag(UiTestTags.COVER_PRIVACY_BANNER).assertIsDisplayed()
        composeRule.onNodeWithTag(UiTestTags.COVER_PROGRESS_HEADER).assertDoesNotExist()
    }

    @Test
    fun excludedBookKeepPrevious_showsBannerAndDisablesSyncCta() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val state = UiTestFixtures.sampleUiState(
            renderConfig = RenderConfig(
                privacyModeEnabled = false,
                privacyExclusions = PrivacyExclusionsConfig(
                    hiddenBookBehavior = HiddenBookBehavior.KEEP_PREVIOUS_COVER,
                    ignoredFormats = setOf(IgnoredFormatGroup.PDF)
                )
            ),
            renderedResult = UiTestFixtures.sampleRenderedResult()
        ).copy(
            activeBookExclusion = BookExclusionMatch.IgnoredFormat(
                group = IgnoredFormatGroup.PDF,
                extension = "PDF"
            )
        )

        composeRule.setContent {
            EinkTheme {
                CoverScreen(
                    state = state,
                    callbacks = UiTestFixtures.noopCallbacks()
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag(UiTestTags.COVER_EXCLUSION_BANNER).assertIsDisplayed()
        composeRule.onNodeWithTag(UiTestTags.COVER_SYNC_CTA)
            .performScrollTo()
            .assertIsNotEnabled()
            .assertTextContains(context.getString(R.string.cover_cta_excluded_keep_previous))
    }

    @Test
    fun readingTicker_hiddenOnlyWhenPrivacyModeAndHideSettingAreBothOn() {
        var privacyModeEnabled by mutableStateOf(true)
        var hideReadingBanner by mutableStateOf(false)

        composeRule.setContent {
            EinkTheme {
                CoverScreen(
                    state = UiTestFixtures.sampleUiState(
                        renderConfig = RenderConfig(privacyModeEnabled = privacyModeEnabled),
                        renderedResult = UiTestFixtures.sampleRenderedResult().copy(
                            sourceFormat = "PRIVACY_STANDBY",
                            isFallback = true,
                            sourcePreviewBitmap = null
                        ),
                        hideReadingBannerInPrivacyMode = hideReadingBanner
                    ),
                    callbacks = UiTestFixtures.noopCallbacks()
                )
            }
        }
        composeRule.waitForIdle()

        // Privacy ON + setting OFF -> ticker visible
        composeRule.onNodeWithTag(UiTestTags.COVER_READING_TICKER).assertIsDisplayed()

        // Privacy ON + setting ON -> ticker hidden
        hideReadingBanner = true
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(UiTestTags.COVER_READING_TICKER).assertDoesNotExist()

        // Privacy OFF + setting ON -> ticker visible again
        privacyModeEnabled = false
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(UiTestTags.COVER_READING_TICKER).assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w632dp-h840dp-xhdpi")
    fun completeProgressBadge_andOwnerInfoOverlay_renderInPreviewAndProgressCard() {
        val completeBook = UiTestFixtures.sampleBook().copy(
            readingProgress = ReadingProgress(
                currentPage = 285,
                totalPages = 300,
                percentage = 95,
                isMarkedComplete = true
            )
        )
        var ownerText by mutableStateOf("If found: alex@example.com")
        var privacyEnabled by mutableStateOf(false)
        var sourceFormat by mutableStateOf("JPEG")
        var progressStyle by mutableStateOf(ProgressOverlayStyle.CORNER_PILL)

        composeRule.setContent {
            EinkTheme {
                CoverScreen(
                    state = UiTestFixtures.sampleUiState(
                        bookResult = BookQueryResult.Success(completeBook),
                        renderConfig = RenderConfig(
                            showProgressOverlay = true,
                            progressOverlayStyle = progressStyle,
                            ownerInfoText = ownerText,
                            ownerInfoPosition = OwnerInfoPosition.BOTTOM,
                            privacyModeEnabled = privacyEnabled
                        ),
                        renderedResult = UiTestFixtures.sampleRenderedResult().copy(
                            sourceFormat = sourceFormat,
                            isFallback = sourceFormat != "JPEG",
                            sourcePreviewBitmap = if (sourceFormat == "JPEG") UiTestFixtures.samplePreviewBitmap() else null
                        )
                    ),
                    callbacks = UiTestFixtures.noopCallbacks()
                )
            }
        }
        composeRule.waitForIdle()

        // Complete badge & SHOWS AS text on normal cover
        composeRule.onNodeWithTag(UiTestTags.COVER_PREVIEW_PROGRESS_COMPLETE, useUnmergedTree = true)
            .assertIsDisplayed()
        composeRule.onNodeWithText("COMPLETE", substring = false, useUnmergedTree = true)
            .assertIsDisplayed()
        composeRule.onNodeWithTag(UiTestTags.COVER_PREVIEW_OWNER_INFO, useUnmergedTree = true)
            .assertIsDisplayed()
        composeRule.onNodeWithText("SHOWS AS COMPLETE", substring = false, useUnmergedTree = true)
            .performScrollTo()
            .assertIsDisplayed()

        // Same-edge FOOTER embeds Owner Info into a single COVER_PREVIEW_OWNER_INFO node
        progressStyle = ProgressOverlayStyle.FOOTER
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(UiTestTags.COVER_PREVIEW_OWNER_INFO, useUnmergedTree = true)
            .assertIsDisplayed()
        composeRule.onNodeWithText("If found: alex@example.com", substring = false, useUnmergedTree = true)
            .assertIsDisplayed()
        progressStyle = ProgressOverlayStyle.CORNER_PILL
        composeRule.waitForIdle()

        // Typographic cover keeps Owner Info overlay
        sourceFormat = "TYPOGRAPHIC_COVER"
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(UiTestTags.COVER_PREVIEW_OWNER_INFO, useUnmergedTree = true)
            .assertIsDisplayed()

        // Privacy Standby keeps Owner Info overlay
        privacyEnabled = true
        sourceFormat = "PRIVACY_STANDBY"
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(UiTestTags.COVER_PREVIEW_OWNER_INFO, useUnmergedTree = true)
            .assertIsDisplayed()

        // Blank text hides Owner Info overlay
        ownerText = ""
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(UiTestTags.COVER_PREVIEW_OWNER_INFO, useUnmergedTree = true)
            .assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = "w1240dp-h930dp-xhdpi")
    fun tablet10Landscape100Scale_dragHintSharesRowWithPositionAndActionBarFitsUnclipped() {
        val coverBmp = UiTestFixtures.samplePreviewBitmap(width = 400, height = 420)
        val state = UiTestFixtures.sampleUiState(
            profile = UiTestFixtures.sampleProfile(
                model = "NoteAir",
                panelWidth = 1860,
                panelHeight = 2480
            ),
            renderConfig = RenderConfig(scaleMode = ScaleMode.FIT_CENTER),
            renderedResult = UiTestFixtures.sampleRenderedResult(coverBmp).copy(
                originalWidth = 400,
                originalHeight = 420
            ),
            appUiScale = 1.0f
        )

        composeRule.setContent {
            EinkTheme(userUiScale = 1.0f) {
                Box(modifier = Modifier.size(width = 855.dp, height = 365.dp)) {
                    CoverScreen(
                        state = state,
                        callbacks = UiTestFixtures.noopCallbacks()
                    )
                }
            }
        }
        composeRule.waitForIdle()

        val sideBySideBounds = composeRule.onNodeWithTag(UiTestTags.COVER_LANDSCAPE_SIDE_BY_SIDE)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()

        val posBounds = composeRule.onNodeWithText(context.getString(R.string.preview_quick_alignment))
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        val dragBounds = composeRule.onNodeWithText(context.getString(R.string.preview_drag_vertical))
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()

        assertTrue(
            "Expected POSITION and DRAG UP/DOWN on same row (pos=${posBounds.top}, drag=${dragBounds.top})",
            kotlin.math.abs(posBounds.top.value - dragBounds.top.value) <= 4f
        )
        assertTrue(
            "Expected POSITION left of DRAG UP/DOWN (${posBounds.right} < ${dragBounds.left})",
            posBounds.right < dragBounds.left
        )

        val topBounds = composeRule.onNodeWithText(context.getString(R.string.preview_align_top_short))
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        val centerBounds = composeRule.onNodeWithText(context.getString(R.string.preview_align_center))
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        val bottomBounds = composeRule.onNodeWithText(context.getString(R.string.preview_align_bottom_short))
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()

        assertTrue("Expected TOP above CENTER (${topBounds.bottom} <= ${centerBounds.top})", topBounds.bottom <= centerBounds.top)
        assertTrue("Expected CENTER above BOTTOM (${centerBounds.bottom} <= ${bottomBounds.top})", centerBounds.bottom <= bottomBounds.top)

        val topTileBounds = composeRule.onNodeWithText(context.getString(R.string.preview_align_top_short))
            .getUnclippedBoundsInRoot()
        val rotateBounds = composeRule.onNodeWithTag(UiTestTags.COVER_ROTATE_RIGHT)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        val fullscreenBounds = composeRule.onNodeWithTag(UiTestTags.COVER_FULLSCREEN_TRIGGER)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()

        assertTrue(
            "Expected vertical alignment rows to retain readable height (label=${topTileBounds.height}, bottom=${bottomBounds.bottom}, rotate=${rotateBounds.top})",
            rotateBounds.top >= bottomBounds.bottom
        )
        assertTrue(
            "Expected rotate button unclipped inside side-by-side card (${rotateBounds.bottom} <= ${sideBySideBounds.bottom + 1.dp})",
            rotateBounds.bottom <= sideBySideBounds.bottom + 1.dp
        )
        assertTrue(
            "Expected fullscreen button unclipped inside side-by-side card (${fullscreenBounds.bottom} <= ${sideBySideBounds.bottom + 1.dp})",
            fullscreenBounds.bottom <= sideBySideBounds.bottom + 1.dp
        )
    }

    @Test
    @Config(qualifiers = "w1240dp-h930dp-xhdpi")
    fun tablet10Landscape125Scale_alignmentSwitchesToHorizontalTrackWithoutSqueezing() {
        val coverBmp = UiTestFixtures.samplePreviewBitmap(width = 400, height = 420)
        val committedOffsets = mutableListOf<Float>()
        var cropY by mutableStateOf(0.5f)

        composeRule.setContent {
            EinkTheme(userUiScale = 1.25f) {
                Box(modifier = Modifier.size(width = 684.dp, height = 310.dp)) {
                    CoverScreen(
                        state = UiTestFixtures.sampleUiState(
                            profile = UiTestFixtures.sampleProfile(
                                model = "NoteAir",
                                panelWidth = 1860,
                                panelHeight = 2480
                            ),
                            renderConfig = RenderConfig(scaleMode = ScaleMode.FIT_CENTER),
                            renderedResult = UiTestFixtures.sampleRenderedResult(coverBmp).copy(
                                originalWidth = 400,
                                originalHeight = 420
                            ),
                            appUiScale = 1.25f
                        ).copy(cropOffsetY = cropY),
                        callbacks = UiTestFixtures.noopCallbacks().copy(
                            onCropOffsetChange = { _, nextY -> cropY = nextY },
                            onCropOffsetCommit = { _, nextY -> committedOffsets.add(nextY) }
                        )
                    )
                }
            }
        }
        composeRule.waitForIdle()

        val sideBySideBounds = composeRule.onNodeWithTag(UiTestTags.COVER_LANDSCAPE_SIDE_BY_SIDE)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()

        val topNode = composeRule.onNodeWithText(context.getString(R.string.preview_align_top_short))
            .assertIsDisplayed()
        val centerNode = composeRule.onNodeWithText(context.getString(R.string.preview_align_center))
            .assertIsDisplayed()
        val bottomNode = composeRule.onNodeWithText(context.getString(R.string.preview_align_bottom_short))
            .assertIsDisplayed()

        val topBounds = topNode.getUnclippedBoundsInRoot()
        val centerBounds = centerNode.getUnclippedBoundsInRoot()
        val bottomBounds = bottomNode.getUnclippedBoundsInRoot()

        assertTrue(
            "Expected TOP, CENTER, BOTTOM on same horizontal row (top=${topBounds.top}, center=${centerBounds.top}, bottom=${bottomBounds.top})",
            kotlin.math.abs(topBounds.top.value - centerBounds.top.value) <= 1f &&
                kotlin.math.abs(centerBounds.top.value - bottomBounds.top.value) <= 1f
        )
        assertTrue("Expected TOP left of CENTER (${topBounds.right} <= ${centerBounds.left})", topBounds.right <= centerBounds.left)
        assertTrue("Expected CENTER left of BOTTOM (${centerBounds.right} <= ${bottomBounds.left})", centerBounds.right <= bottomBounds.left)

        val rotateBounds = composeRule.onNodeWithTag(UiTestTags.COVER_ROTATE_RIGHT)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        val fullscreenBounds = composeRule.onNodeWithTag(UiTestTags.COVER_FULLSCREEN_TRIGGER)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()

        assertTrue(
            "Expected rotate button unclipped inside side-by-side card (${rotateBounds.bottom} <= ${sideBySideBounds.bottom + 1.dp})",
            rotateBounds.bottom <= sideBySideBounds.bottom + 1.dp
        )
        assertTrue(
            "Expected fullscreen button unclipped inside side-by-side card (${fullscreenBounds.bottom} <= ${sideBySideBounds.bottom + 1.dp})",
            fullscreenBounds.bottom <= sideBySideBounds.bottom + 1.dp
        )

        topNode.performClick()
        centerNode.performClick()
        bottomNode.performClick()
        composeRule.waitForIdle()
        assertEquals(listOf(0f, 0.5f, 1f), committedOffsets)
    }

    @Test
    fun readestBook_showsReadestCoverBannerAndDisablesProgressWithoutSampleOverlay() {
        var toggleCalled = false
        val readestBook = UiTestFixtures.sampleBook(
            title = "Readest",
            authors = "",
            progress = null
        ).copy(
            sourceId = ReaderSourceIds.READEST,
            extension = "",
            coverImagePath = "/storage/emulated/0/Pictures/last-book-cover.png"
        )

        composeRule.setContent {
            EinkTheme {
                CoverScreen(
                    state = UiTestFixtures.sampleUiState(
                        bookResult = BookQueryResult.Success(readestBook),
                        renderConfig = RenderConfig(
                            showProgressOverlay = true,
                            progressOverlayStyle = ProgressOverlayStyle.CORNER_PILL
                        ),
                        renderedResult = UiTestFixtures.sampleRenderedResult()
                    ),
                    callbacks = UiTestFixtures.noopCallbacks().copy(
                        onToggleProgressOverlay = { toggleCalled = true }
                    )
                )
            }
        }
        composeRule.waitForIdle()

        // Top ticker shows [READING] Current book cover in Readest
        composeRule.onNodeWithText("READING").assertIsDisplayed()
        composeRule.onNodeWithText("Current book cover from Readest").assertIsDisplayed()
        composeRule.onNodeWithText("READEST").assertDoesNotExist()

        // Reading Progress card stays visually OFF & disabled, with no 64% sample preview or style controls
        composeRule.onNodeWithText("Unavailable for Readest (Cover only).")
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText("64%", substring = true).assertDoesNotExist()
        composeRule.onNodeWithText(context.getString(R.string.progress_style_label)).assertDoesNotExist()
        composeRule.onNodeWithTag(UiTestTags.COVER_PROGRESS_TOGGLE).performClick()
        composeRule.waitForIdle()
        assertFalse("Disabled progress switch should not invoke callback", toggleCalled)
    }

    @Test
    fun typographicStyleStepperAndDialog_stepAndPickAndHideOutsideBookTypographicFallback() {
        var selectedStyle by mutableStateOf(TypographicStyle.CLASSIC)
        var fallbackMode by mutableStateOf(FallbackMode.TYPOGRAPHIC_COVER)
        var privacyEnabled by mutableStateOf(false)
        var isCoverless by mutableStateOf(true)
        var sourceFormat by mutableStateOf("TYPOGRAPHIC_COVER")
        var isFallbackResult by mutableStateOf(true)

        composeRule.setContent {
            EinkTheme {
                val bmp = UiTestFixtures.samplePreviewBitmap(width = 180, height = 240)
                CoverScreen(
                    state = UiTestFixtures.sampleUiState(
                        renderConfig = RenderConfig(
                            fallbackMode = fallbackMode,
                            typographicStyle = selectedStyle,
                            privacyModeEnabled = privacyEnabled
                        ),
                        renderedResult = UiTestFixtures.sampleRenderedResult(bmp).copy(
                            sourceFormat = sourceFormat,
                            isFallback = isFallbackResult
                        )
                    ).copy(isActiveBookCoverless = isCoverless),
                    callbacks = UiTestFixtures.noopCallbacks(
                        onTypographicStyleChange = { selectedStyle = it }
                    )
                )
            }
        }
        composeRule.waitForIdle()

        // 1. Visible with 1 / 7 counter on book Typographic Fallback
        composeRule.onNodeWithTag(UiTestTags.COVER_TYPO_STYLE_TRIGGER)
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText("1 / 7").assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.framing_typo_style_classic)).assertIsDisplayed()

        // 2. Next/Previous stepper buttons cycle CLASSIC -> SWISS_GRID -> CLASSIC
        composeRule.onNodeWithTag(UiTestTags.COVER_TYPO_STYLE_NEXT).performClick()
        composeRule.waitForIdle()
        assertEquals(TypographicStyle.SWISS_GRID, selectedStyle)
        composeRule.onNodeWithText("2 / 7").assertIsDisplayed()

        composeRule.onNodeWithTag(UiTestTags.COVER_TYPO_STYLE_PREV).performClick()
        composeRule.waitForIdle()
        assertEquals(TypographicStyle.CLASSIC, selectedStyle)

        // 3. Clicking trigger opens paginated picker dialog on page 1 (styles #1-#4)
        composeRule.onNodeWithTag(UiTestTags.COVER_TYPO_STYLE_TRIGGER).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(UiTestTags.COVER_TYPO_STYLE_DIALOG).assertIsDisplayed()
        composeRule.onNodeWithTag(UiTestTags.COVER_TYPO_STYLE_PAGE_PREV).assertIsNotEnabled()
        composeRule.onNodeWithTag(UiTestTags.COVER_TYPO_STYLE_PAGE_NEXT).assertIsEnabled()
        composeRule.onNodeWithTag(UiTestTags.COVER_TYPO_STYLE_PAGE_INDICATOR).assertIsDisplayed()
        composeRule.onNodeWithTag(UiTestTags.coverTypoStyleOption(TypographicStyle.LITERARY.name)).assertDoesNotExist()
        val activeIconBounds = composeRule.onNodeWithTag(
            UiTestTags.COVER_TYPO_STYLE_ACTIVE_ICON,
            useUnmergedTree = true
        ).assertIsDisplayed().getUnclippedBoundsInRoot()
        val activeBadgeBounds = composeRule.onNodeWithTag(
            UiTestTags.COVER_TYPO_STYLE_ACTIVE_BADGE,
            useUnmergedTree = true
        ).assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue(activeIconBounds.right < activeBadgeBounds.left)

        composeRule.onNodeWithTag(UiTestTags.coverTypoStyleOption(TypographicStyle.SPINE.name)).performClick()
        composeRule.waitForIdle()
        assertEquals(TypographicStyle.SPINE, selectedStyle)
        composeRule.onNodeWithTag(UiTestTags.COVER_TYPO_STYLE_DIALOG).assertDoesNotExist()
        composeRule.onNodeWithText("3 / 7").assertIsDisplayed()

        // 3b. Open dialog again (page 1) and pick POSTER (4 / 7)
        composeRule.onNodeWithTag(UiTestTags.COVER_TYPO_STYLE_TRIGGER).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(UiTestTags.coverTypoStyleOption(TypographicStyle.POSTER.name)).performClick()
        composeRule.waitForIdle()
        assertEquals(TypographicStyle.POSTER, selectedStyle)
        composeRule.onNodeWithTag(UiTestTags.COVER_TYPO_STYLE_DIALOG).assertDoesNotExist()
        composeRule.onNodeWithText("4 / 7").assertIsDisplayed()

        // 3c. Open dialog on page 1, page forward to page 2 (styles #5-#7), and pick LITERARY (5 / 7)
        composeRule.onNodeWithTag(UiTestTags.COVER_TYPO_STYLE_TRIGGER).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(UiTestTags.COVER_TYPO_STYLE_PAGE_NEXT).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(UiTestTags.COVER_TYPO_STYLE_PAGE_PREV).assertIsEnabled()
        composeRule.onNodeWithTag(UiTestTags.COVER_TYPO_STYLE_PAGE_NEXT).assertIsNotEnabled()
        composeRule.onNodeWithTag(UiTestTags.coverTypoStyleOption(TypographicStyle.CLASSIC.name)).assertDoesNotExist()
        composeRule.onNodeWithTag(UiTestTags.coverTypoStyleOption(TypographicStyle.LITERARY.name))
            .assertIsDisplayed()
            .performClick()
        composeRule.waitForIdle()
        assertEquals(TypographicStyle.LITERARY, selectedStyle)
        composeRule.onNodeWithTag(UiTestTags.COVER_TYPO_STYLE_DIALOG).assertDoesNotExist()
        composeRule.onNodeWithText("5 / 7").assertIsDisplayed()

        // 3d. Re-opening dialog with LITERARY selected starts directly on page 2; verify PREV/NEXT round-trip then pick ART_DECO (6 / 7)
        composeRule.onNodeWithTag(UiTestTags.COVER_TYPO_STYLE_TRIGGER).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(UiTestTags.COVER_TYPO_STYLE_ACTIVE_BADGE, useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag(UiTestTags.COVER_TYPO_STYLE_PAGE_PREV).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(UiTestTags.coverTypoStyleOption(TypographicStyle.CLASSIC.name)).assertIsDisplayed()
        composeRule.onNodeWithTag(UiTestTags.COVER_TYPO_STYLE_PAGE_NEXT).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(UiTestTags.coverTypoStyleOption(TypographicStyle.ART_DECO.name))
            .assertIsDisplayed()
            .performClick()
        composeRule.waitForIdle()
        assertEquals(TypographicStyle.ART_DECO, selectedStyle)
        composeRule.onNodeWithTag(UiTestTags.COVER_TYPO_STYLE_DIALOG).assertDoesNotExist()
        composeRule.onNodeWithText("6 / 7").assertIsDisplayed()

        // 3e. Open dialog directly on page 2 and pick OBI (7 / 7)
        composeRule.onNodeWithTag(UiTestTags.COVER_TYPO_STYLE_TRIGGER).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(UiTestTags.coverTypoStyleOption(TypographicStyle.OBI.name))
            .assertIsDisplayed()
            .performClick()
        composeRule.waitForIdle()
        assertEquals(TypographicStyle.OBI, selectedStyle)
        composeRule.onNodeWithTag(UiTestTags.COVER_TYPO_STYLE_DIALOG).assertDoesNotExist()
        composeRule.onNodeWithText("7 / 7").assertIsDisplayed()

        // 4. Hidden for Custom Image fallback
        updateStateAndWait { fallbackMode = FallbackMode.CUSTOM_WALLPAPER }
        composeRule.onNodeWithTag(UiTestTags.COVER_TYPO_STYLE_TRIGGER).assertDoesNotExist()

        // 5. Hidden for Privacy Mode Minimal Standby
        updateStateAndWait {
            fallbackMode = FallbackMode.TYPOGRAPHIC_COVER
            privacyEnabled = true
            sourceFormat = "PRIVACY_STANDBY"
        }
        composeRule.onNodeWithTag(UiTestTags.COVER_TYPO_STYLE_TRIGGER).assertDoesNotExist()

        // 6. Hidden for normal photo covers
        updateStateAndWait {
            privacyEnabled = false
            isCoverless = false
            sourceFormat = "EPUB"
            isFallbackResult = false
        }
        composeRule.onNodeWithTag(UiTestTags.COVER_TYPO_STYLE_TRIGGER).assertDoesNotExist()
    }

    @Test
    fun coverPageStepper_stepsClampsResetsAndEnforcesVisibilityMatrix() {
        var activePageIndex by mutableStateOf<Int?>(null)
        var renderedPageIndex by mutableStateOf(1)
        var totalPages by mutableStateOf(10)
        var autoDefaultIndex by mutableStateOf(1)
        var isSmartFront by mutableStateOf(true)
        var sourceFormat by mutableStateOf("CBZ")
        var sidecarPath by mutableStateOf("")
        var sourceId by mutableStateOf(ReaderSourceIds.NEOREADER)
        var privacyEnabled by mutableStateOf(false)
        var forceFallbackPreview by mutableStateOf(false)
        var resetClicks = 0
        val bmp = UiTestFixtures.samplePreviewBitmap(width = 180, height = 240)

        composeRule.setContent {
            EinkTheme {
                CoverScreen(
                    state = UiTestFixtures.sampleUiState(
                        bookResult = BookQueryResult.Success(
                            UiTestFixtures.sampleBook().copy(sourceId = sourceId, extension = sourceFormat.lowercase())
                        ),
                        renderConfig = RenderConfig(privacyModeEnabled = privacyEnabled),
                        renderedResult = UiTestFixtures.sampleRenderedResult(
                            bitmap = bmp,
                            sourceFormat = sourceFormat,
                            sidecarCoverPath = sidecarPath,
                            coverPageIndex = renderedPageIndex,
                            totalCoverPages = totalPages,
                            autoDefaultCoverPageIndex = autoDefaultIndex,
                            isSmartFrontCoverDefault = isSmartFront
                        ),
                        forceFallbackPreview = forceFallbackPreview,
                        activeBookCoverPageIndex = activePageIndex
                    ),
                    callbacks = UiTestFixtures.noopCallbacks(
                        onCoverPageChange = { nextIdx ->
                            activePageIndex = if (nextIdx == autoDefaultIndex) null else nextIdx
                            renderedPageIndex = nextIdx
                        },
                        onResetCoverPage = {
                            resetClicks++
                            activePageIndex = null
                            renderedPageIndex = autoDefaultIndex
                        }
                    )
                )
            }
        }
        composeRule.waitForIdle()

        // 1. Multi-page CBZ with smart FrontCover default at index 1 shows plain FRONT text and PAGE 2 / 6
        val autoStepperBounds = composeRule.onNodeWithTag(UiTestTags.COVER_PAGE_STEPPER)
            .performScrollTo()
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        val autoHintBounds = composeRule.onNodeWithTag(UiTestTags.COVER_PAGE_AUTO)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        composeRule.onNodeWithText(context.getString(R.string.framing_cover_page_auto_front)).assertIsDisplayed()
        composeRule.onNodeWithText("PAGE 2 / 6").assertIsDisplayed()
        composeRule.onNodeWithTag(UiTestTags.COVER_PAGE_RESET).assertDoesNotExist()

        // 2. Stepping next moves to PAGE 3 / 6 and swaps FRONT -> plain RESET with matching height & zero vertical jump
        composeRule.onNodeWithTag(UiTestTags.COVER_PAGE_NEXT).performClick()
        composeRule.waitForIdle()
        assertEquals(2, activePageIndex)
        composeRule.onNodeWithText("PAGE 3 / 6").assertIsDisplayed()
        val resetActionBounds = composeRule.onNodeWithTag(UiTestTags.COVER_PAGE_RESET)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        val resetStepperBounds = composeRule.onNodeWithTag(UiTestTags.COVER_PAGE_STEPPER)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        composeRule.onNodeWithTag(UiTestTags.COVER_PAGE_AUTO).assertDoesNotExist()
        assertEquals(
            "FRONT and RESET header actions must share identical height ($autoHintBounds vs $resetActionBounds)",
            autoHintBounds.height.value,
            resetActionBounds.height.value,
            0.5f
        )
        assertEquals(
            "Stepper top Y must not shift when switching FRONT -> RESET ($autoStepperBounds vs $resetStepperBounds)",
            autoStepperBounds.top.value,
            resetStepperBounds.top.value,
            0.5f
        )

        // 3. Stepping back onto autoDefaultIndex auto-clears to null and restores FRONT
        composeRule.onNodeWithTag(UiTestTags.COVER_PAGE_PREV).performClick()
        composeRule.waitForIdle()
        assertEquals(null, activePageIndex)
        composeRule.onNodeWithText(context.getString(R.string.framing_cover_page_auto_front)).assertIsDisplayed()
        composeRule.onNodeWithTag(UiTestTags.COVER_PAGE_RESET).assertDoesNotExist()

        // 3b. Standard default page 1 (not smart front cover) omits right header text cleanly with zero vertical jump
        updateStateAndWait { isSmartFront = false; autoDefaultIndex = 0; renderedPageIndex = 0; activePageIndex = null }
        composeRule.onNodeWithTag(UiTestTags.COVER_PAGE_AUTO).assertDoesNotExist()
        composeRule.onNodeWithTag(UiTestTags.COVER_PAGE_RESET).assertDoesNotExist()
        val plainStepperBounds = composeRule.onNodeWithTag(UiTestTags.COVER_PAGE_STEPPER)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        assertEquals(
            "Stepper top Y must stay identical when right header text is hidden ($autoStepperBounds vs $plainStepperBounds)",
            autoStepperBounds.top.value,
            plainStepperBounds.top.value,
            0.5f
        )
        updateStateAndWait { isSmartFront = true; autoDefaultIndex = 1; renderedPageIndex = 1 }

        // 4. Right arrow on last page (PAGE 6 / 6) wraps back to PAGE 1 / 6; left arrow on PAGE 1 / 6 wraps to PAGE 6 / 6; RESET restores default
        updateStateAndWait { activePageIndex = 5; renderedPageIndex = 5 }
        composeRule.onNodeWithText("PAGE 6 / 6").assertIsDisplayed()
        composeRule.onNodeWithTag(UiTestTags.COVER_PAGE_NEXT).assertIsEnabled().performClick()
        composeRule.waitForIdle()
        assertEquals(0, activePageIndex)
        composeRule.onNodeWithText("PAGE 1 / 6").assertIsDisplayed()

        composeRule.onNodeWithTag(UiTestTags.COVER_PAGE_PREV).assertIsEnabled().performClick()
        composeRule.waitForIdle()
        assertEquals(5, activePageIndex)
        composeRule.onNodeWithText("PAGE 6 / 6").assertIsDisplayed()

        composeRule.onNodeWithTag(UiTestTags.COVER_PAGE_RESET).performClick()
        composeRule.waitForIdle()
        assertEquals(1, resetClicks)
        assertEquals(null, activePageIndex)

        // 5. Expands cap when ComicInfo FrontCover is past page 6 (e.g., index 7 -> PAGE 8 / 8)
        updateStateAndWait { totalPages = 12; autoDefaultIndex = 7; renderedPageIndex = 7; activePageIndex = null }
        composeRule.onNodeWithText("PAGE 8 / 8").assertIsDisplayed()

        // 6. Hidden for EPUB, 1-page PDF, sidecar override, Readest, Fallback view, and Privacy Mode
        updateStateAndWait { sourceFormat = "EPUB"; totalPages = 10; autoDefaultIndex = 0; renderedPageIndex = 0 }
        composeRule.onNodeWithTag(UiTestTags.COVER_PAGE_STEPPER).assertDoesNotExist()

        updateStateAndWait { sourceFormat = "PDF"; totalPages = 1 }
        composeRule.onNodeWithTag(UiTestTags.COVER_PAGE_STEPPER).assertDoesNotExist()

        updateStateAndWait { sourceFormat = "PDF"; totalPages = 5; sidecarPath = "/Books/test.jpg" }
        composeRule.onNodeWithTag(UiTestTags.COVER_PAGE_STEPPER).assertDoesNotExist()

        updateStateAndWait { sidecarPath = ""; sourceId = ReaderSourceIds.READEST }
        composeRule.onNodeWithTag(UiTestTags.COVER_PAGE_STEPPER).assertDoesNotExist()

        updateStateAndWait { sourceId = ReaderSourceIds.NEOREADER; forceFallbackPreview = true }
        composeRule.onNodeWithTag(UiTestTags.COVER_PAGE_STEPPER).assertDoesNotExist()

        updateStateAndWait { forceFallbackPreview = false; privacyEnabled = true }
        composeRule.onNodeWithTag(UiTestTags.COVER_PAGE_STEPPER).assertDoesNotExist()
    }

    @Test
    fun forceFallbackSwitchAndLockedOverlay_enforceStaticChipsPowerGuardAndDisabledControls() {
        var isAppEnabled by mutableStateOf(true)
        var forceFallbackPreview by mutableStateOf(true)
        var isActiveBookForceFallback by mutableStateOf(false)
        var isActiveBookCoverless by mutableStateOf(false)
        var sourceId by mutableStateOf(ReaderSourceIds.NEOREADER)
        var fallbackMode by mutableStateOf(FallbackMode.TYPOGRAPHIC_COVER)
        var accessDeniedPath by mutableStateOf<String?>(null)
        var privacyEnabled by mutableStateOf(false)
        var exclusionMatch by mutableStateOf<BookExclusionMatch?>(null)
        var hiddenBehavior by mutableStateOf(HiddenBookBehavior.PRIVACY_COVER)
        var isRenderedFallback by mutableStateOf(true)
        var renderedFormat by mutableStateOf("TYPOGRAPHIC_COVER")

        var toggledForceFallbackTo: Boolean? = null
        var restoreClicks = 0
        var scaleClicks = 0
        var progressToggleClicks = 0
        val bmp = UiTestFixtures.samplePreviewBitmap(width = 180, height = 240)

        composeRule.setContent {
            EinkTheme {
                CoverScreen(
                    state = UiTestFixtures.sampleUiState(
                        isAppEnabled = isAppEnabled,
                        bookResult = BookQueryResult.Success(
                            UiTestFixtures.sampleBook().copy(sourceId = sourceId)
                        ),
                        renderConfig = RenderConfig(
                            fallbackMode = fallbackMode,
                            hasCustomWallpaper = false,
                            showProgressOverlay = true,
                            progressOverlayStyle = ProgressOverlayStyle.CORNER_PILL,
                            ownerInfoText = "reader@example.com",
                            privacyModeEnabled = privacyEnabled,
                            privacyExclusions = PrivacyExclusionsConfig(hiddenBookBehavior = hiddenBehavior)
                        ),
                        renderedResult = UiTestFixtures.sampleRenderedResult(
                            bitmap = bmp,
                            sourceFormat = renderedFormat,
                            isFallback = isRenderedFallback,
                            accessDeniedPath = accessDeniedPath
                        ),
                        forceFallbackPreview = forceFallbackPreview,
                        isActiveBookCoverless = isActiveBookCoverless,
                        isActiveBookForceFallback = isActiveBookForceFallback
                    ).copy(activeBookExclusion = exclusionMatch),
                    callbacks = UiTestFixtures.noopCallbacks(
                        onScaleModeChange = { _, _ -> scaleClicks++ },
                        onToggleProgressOverlay = { progressToggleClicks++ },
                        onToggleForceFallbackForBook = { toggledForceFallbackTo = it },
                        onRestoreBookCover = { restoreClicks++ }
                    )
                )
            }
        }
        composeRule.waitForIdle()

        // 1. Static preview header chips keep identical labels on FALLBACK tab
        composeRule.onNodeWithTag(UiTestTags.COVER_PREVIEW_CHIP_ART)
            .assertTextContains(context.getString(R.string.preview_chip_illustration))
        composeRule.onNodeWithTag(UiTestTags.COVER_PREVIEW_CHIP_FALLBACK)
            .assertTextContains(context.getString(R.string.preview_chip_fallback))

        // 2. USE FOR THIS BOOK appears inside FALLBACK LAYOUT, updates OFF/ON copy without height jump, and supports switch + full-row taps
        val offRowBounds = composeRule.onNodeWithTag(UiTestTags.COVER_FORCE_FALLBACK_ROW)
            .performScrollTo()
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        val fallbackHeaderBounds = composeRule.onNodeWithText(
            context.getString(R.string.framing_title_fallback)
        ).assertIsDisplayed().getUnclippedBoundsInRoot()
        val useTitleBounds = composeRule.onNodeWithText(
            context.getString(R.string.framing_use_fallback_title),
            useUnmergedTree = true
        ).assertIsDisplayed().getUnclippedBoundsInRoot()
        composeRule.onNodeWithText(
            context.getString(R.string.framing_fallback_label)
        ).assertIsDisplayed()
        assertTrue(
            "Expected FALLBACK LAYOUT header (${fallbackHeaderBounds.height}) taller than USE FOR THIS BOOK (${useTitleBounds.height})",
            fallbackHeaderBounds.height > useTitleBounds.height + 1.dp
        )
        composeRule.onNodeWithText(
            context.getString(R.string.framing_use_fallback_desc_off),
            useUnmergedTree = true
        ).assertIsDisplayed()
        composeRule.onNodeWithTag(UiTestTags.COVER_FORCE_FALLBACK_SWITCH).performClick()
        composeRule.waitForIdle()
        assertEquals(true, toggledForceFallbackTo)

        toggledForceFallbackTo = null
        updateStateAndWait { isActiveBookForceFallback = true }
        val onRowBounds = composeRule.onNodeWithTag(UiTestTags.COVER_FORCE_FALLBACK_ROW)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        composeRule.onNodeWithText(
            context.getString(R.string.framing_use_fallback_desc_on),
            useUnmergedTree = true
        ).assertIsDisplayed()
        assertEquals(
            "USE FOR THIS BOOK row height must stay stable across OFF/ON ($offRowBounds vs $onRowBounds)",
            offRowBounds.height.value,
            onRowBounds.height.value,
            0.5f
        )
        composeRule.onNodeWithTag(UiTestTags.COVER_FORCE_FALLBACK_ROW).performClick()
        composeRule.waitForIdle()
        assertEquals(false, toggledForceFallbackTo)
        updateStateAndWait { isActiveBookForceFallback = false }

        // Remains visible/enabled when CUSTOM_WALLPAPER has no custom image picked yet
        updateStateAndWait { fallbackMode = FallbackMode.CUSTOM_WALLPAPER }
        composeRule.onNodeWithTag(UiTestTags.COVER_FORCE_FALLBACK_ROW).assertIsDisplayed()

        // Still delegates tap when BookCover is OFF (so BookCoverApp displays toast_book_fallback_requires_power)
        toggledForceFallbackTo = null
        updateStateAndWait { isAppEnabled = false }
        composeRule.onNodeWithTag(UiTestTags.COVER_FORCE_FALLBACK_SWITCH).performClick()
        composeRule.waitForIdle()
        assertEquals(true, toggledForceFallbackTo)

        // 3. Hidden for coverless books, Readest, accessDeniedPath != null, Privacy Mode, and Keep Previous exclusion
        updateStateAndWait { isAppEnabled = true; fallbackMode = FallbackMode.TYPOGRAPHIC_COVER; isActiveBookCoverless = true }
        composeRule.onNodeWithTag(UiTestTags.COVER_FORCE_FALLBACK_ROW).assertDoesNotExist()

        updateStateAndWait { isActiveBookCoverless = false; sourceId = ReaderSourceIds.READEST }
        composeRule.onNodeWithTag(UiTestTags.COVER_FORCE_FALLBACK_ROW).assertDoesNotExist()

        updateStateAndWait { sourceId = ReaderSourceIds.NEOREADER; accessDeniedPath = "/Books/Dune.epub" }
        composeRule.onNodeWithTag(UiTestTags.COVER_FORCE_FALLBACK_ROW).assertDoesNotExist()

        updateStateAndWait { accessDeniedPath = null; privacyEnabled = true }
        composeRule.onNodeWithTag(UiTestTags.COVER_FORCE_FALLBACK_ROW).assertDoesNotExist()

        updateStateAndWait {
            privacyEnabled = false
            hiddenBehavior = HiddenBookBehavior.KEEP_PREVIOUS_COVER
            exclusionMatch = BookExclusionMatch.HiddenBook(HiddenBookEntry(uuid = "book-uuid-1", title = "Dune"))
        }
        composeRule.onNodeWithTag(UiTestTags.COVER_FORCE_FALLBACK_ROW).assertDoesNotExist()

        // 4. Locked-out COVER ART overlay hides rotate/fullscreen/ownerInfo/progress overlay, disables COVER LAYOUT,
        //    keeps Reading Progress interactive, preserves static chips, and invokes onRestoreBookCover
        updateStateAndWait {
            exclusionMatch = null
            forceFallbackPreview = false
            isActiveBookForceFallback = true
            isRenderedFallback = false
            renderedFormat = "EPUB"
        }
        composeRule.onNodeWithTag(UiTestTags.COVER_PREVIEW_CHIP_ART)
            .assertTextContains(context.getString(R.string.preview_chip_illustration))
        composeRule.onNodeWithTag(UiTestTags.COVER_PREVIEW_CHIP_FALLBACK)
            .assertTextContains(context.getString(R.string.preview_chip_fallback))
        composeRule.onNodeWithTag(UiTestTags.COVER_LOCKED_OVERLAY).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.preview_locked_fallback_title)).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.preview_locked_fallback_desc)).assertIsDisplayed()
        composeRule.onNodeWithTag(UiTestTags.COVER_ROTATE_RIGHT).assertDoesNotExist()
        composeRule.onNodeWithTag(UiTestTags.COVER_FULLSCREEN_TRIGGER).assertDoesNotExist()
        composeRule.onNodeWithTag(UiTestTags.COVER_PREVIEW_OWNER_INFO).assertDoesNotExist()
        composeRule.onNodeWithText("64%").assertDoesNotExist()

        // COVER LAYOUT scaling buttons are disabled
        composeRule.onNodeWithTag(UiTestTags.COVER_FILL_MODE).performScrollTo().assertIsNotEnabled()
        composeRule.onNodeWithTag(UiTestTags.COVER_FILL_MODE).performClick()
        assertEquals(0, scaleClicks)

        // READING PROGRESS toggle remains enabled & interactive
        composeRule.onNodeWithTag(UiTestTags.COVER_PROGRESS_TOGGLE)
            .performScrollTo()
            .assertIsEnabled()
            .performClick()
        assertEquals(1, progressToggleClicks)

        // RESTORE COVER CTA triggers onRestoreBookCover
        composeRule.onNodeWithTag(UiTestTags.COVER_LOCKED_RESTORE_CTA)
            .performScrollTo()
            .assertIsDisplayed()
            .performClick()
        assertEquals(1, restoreClicks)

        // Verify isCoverRotatable returns false while locked out
        assertFalse(
            isCoverRotatable(
                UiTestFixtures.sampleUiState(
                    renderedResult = UiTestFixtures.sampleRenderedResult(bmp),
                    forceFallbackPreview = false,
                    isActiveBookForceFallback = true
                )
            )
        )

        // Keep-Previous exclusion suppresses COVER_LOCKED_OVERLAY as well
        updateStateAndWait {
            hiddenBehavior = HiddenBookBehavior.KEEP_PREVIOUS_COVER
            exclusionMatch = BookExclusionMatch.HiddenBook(HiddenBookEntry(uuid = "book-uuid-1", title = "Dune"))
        }
        composeRule.onNodeWithTag(UiTestTags.COVER_LOCKED_OVERLAY).assertDoesNotExist()
    }

    @Test
    fun coverPageStepper_hidesWhenLockedOut_clampsShrunkenPdfAndVerifiesLockedOutMatrix() {
        var activePageIndex by mutableStateOf<Int?>(5)
        var renderedPageIndex by mutableStateOf(1)
        var totalPages by mutableStateOf(2)
        var isForceFallback by mutableStateOf(false)
        val bmp = UiTestFixtures.samplePreviewBitmap(width = 180, height = 240)

        composeRule.setContent {
            EinkTheme {
                CoverScreen(
                    state = UiTestFixtures.sampleUiState(
                        bookResult = BookQueryResult.Success(
                            UiTestFixtures.sampleBook().copy(extension = "pdf")
                        ),
                        renderedResult = UiTestFixtures.sampleRenderedResult(
                            bitmap = bmp,
                            sourceFormat = "PDF",
                            coverPageIndex = renderedPageIndex,
                            totalCoverPages = totalPages,
                            autoDefaultCoverPageIndex = 0,
                            isSmartFrontCoverDefault = false
                        ),
                        forceFallbackPreview = false,
                        activeBookCoverPageIndex = activePageIndex,
                        isActiveBookForceFallback = isForceFallback
                    ),
                    callbacks = UiTestFixtures.noopCallbacks(
                        onCoverPageChange = { nextIdx ->
                            activePageIndex = if (nextIdx == 0) null else nextIdx
                            renderedPageIndex = nextIdx
                        }
                    )
                )
            }
        }
        composeRule.waitForIdle()

        // 1. Saved cover_page = 5 after PDF shrank to 2 pages clamps cleanly to PAGE 2 / 2 and wraps
        composeRule.onNodeWithTag(UiTestTags.COVER_PAGE_STEPPER).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("PAGE 2 / 2").assertIsDisplayed()
        composeRule.onNodeWithTag(UiTestTags.COVER_PAGE_RESET).assertIsDisplayed()

        composeRule.onNodeWithTag(UiTestTags.COVER_PAGE_NEXT).performClick()
        composeRule.waitForIdle()
        assertEquals(null, activePageIndex)
        composeRule.onNodeWithText("PAGE 1 / 2").assertIsDisplayed()
        composeRule.onNodeWithTag(UiTestTags.COVER_PAGE_RESET).assertDoesNotExist()

        composeRule.onNodeWithTag(UiTestTags.COVER_PAGE_PREV).performClick()
        composeRule.waitForIdle()
        assertEquals(1, activePageIndex)
        composeRule.onNodeWithText("PAGE 2 / 2").assertIsDisplayed()

        // 2. Enabling force_fallback on a multi-page PDF hides COVER_PAGE_STEPPER on locked COVER ART tab
        updateStateAndWait { isForceFallback = true }
        composeRule.onNodeWithTag(UiTestTags.COVER_LOCKED_OVERLAY).assertIsDisplayed()
        composeRule.onNodeWithTag(UiTestTags.COVER_PAGE_STEPPER).assertDoesNotExist()

        // 3. Exhaustive BookCoverUiState.isCoverArtLockedOut guard matrix
        val baseLocked = UiTestFixtures.sampleUiState(
            renderedResult = UiTestFixtures.sampleRenderedResult(bmp, sourceFormat = "PDF"),
            forceFallbackPreview = false,
            isActiveBookForceFallback = true
        )
        assertTrue(baseLocked.isCoverArtLockedOut)
        assertFalse(baseLocked.copy(forceFallbackPreview = true).isCoverArtLockedOut)
        assertFalse(baseLocked.copy(isActiveBookCoverless = true).isCoverArtLockedOut)
        assertFalse(
            baseLocked.copy(
                bookResult = BookQueryResult.Success(
                    UiTestFixtures.sampleBook().copy(sourceId = ReaderSourceIds.READEST)
                )
            ).isCoverArtLockedOut
        )
        assertFalse(
            baseLocked.copy(
                renderedResult = UiTestFixtures.sampleRenderedResult(bmp, accessDeniedPath = "/Books/test.pdf")
            ).isCoverArtLockedOut
        )
        assertFalse(
            baseLocked.copy(
                renderConfig = RenderConfig(privacyModeEnabled = true)
            ).isCoverArtLockedOut
        )
        assertFalse(
            baseLocked.copy(
                renderConfig = RenderConfig(
                    privacyExclusions = PrivacyExclusionsConfig(
                        hiddenBookBehavior = HiddenBookBehavior.KEEP_PREVIOUS_COVER
                    )
                ),
                activeBookExclusion = BookExclusionMatch.HiddenBook(HiddenBookEntry(uuid = "book-uuid-1", title = "Dune"))
            ).isCoverArtLockedOut
        )
    }
}
