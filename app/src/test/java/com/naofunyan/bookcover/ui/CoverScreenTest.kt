package com.naofunyan.bookcover.ui

import android.app.Application
import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.getUnclippedBoundsInRoot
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
import com.naofunyan.bookcover.preferences.CanvasOrientation
import com.naofunyan.bookcover.preferences.ProgressOverlayPosition
import com.naofunyan.bookcover.preferences.ProgressOverlayStyle
import com.naofunyan.bookcover.preferences.RenderConfig
import com.naofunyan.bookcover.preferences.ScaleMode
import com.naofunyan.bookcover.ui.screens.CoverScreen
import com.naofunyan.bookcover.ui.screens.FullscreenPreviewOverlay
import com.naofunyan.bookcover.ui.theme.EinkTheme
import org.junit.Assert.assertEquals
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

        // 2. Syncing => Saving & disabled
        isAppEnabled = true
        isSyncing = true
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(UiTestTags.COVER_SYNC_CTA)
            .performScrollTo()
            .assertIsNotEnabled()
            .assertTextContains(context.getString(R.string.cover_cta_saving))

        // 3. In sync => Applied & enabled
        isSyncing = false
        isInSync = true
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(UiTestTags.COVER_SYNC_CTA)
            .performScrollTo()
            .assertIsEnabled()
            .assertTextContains(context.getString(R.string.cover_cta_applied))

        // 4. Unsynced => Save & Apply, clicking fires onSyncNow
        isInSync = false
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(UiTestTags.COVER_SYNC_CTA)
            .performScrollTo()
            .assertIsEnabled()
            .assertTextContains(context.getString(R.string.cover_cta_save_apply))
            .performClick()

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

        // FRAMED shows Margin Color
        composeRule.onNodeWithTag(UiTestTags.COVER_FRAMED_MODE).performScrollTo().performClick()
        composeRule.waitForIdle()
        assertEquals(ScaleMode.FRAMED, scaleMode)
        composeRule.onNodeWithText(marginLabel).assertExists()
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
        org.junit.Assert.assertTrue(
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
        org.junit.Assert.assertTrue(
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
        org.junit.Assert.assertTrue(
            "Expected landscape preview canvas in LANDSCAPE mode, got ${landscapeBounds.width}x${landscapeBounds.height}",
            landscapeBounds.width > landscapeBounds.height
        )
    }
}
