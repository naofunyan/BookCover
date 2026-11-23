package com.booxcover.app.ui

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
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.booxcover.app.R
import com.booxcover.app.preferences.ProgressOverlayPosition
import com.booxcover.app.preferences.ProgressOverlayStyle
import com.booxcover.app.preferences.RenderConfig
import com.booxcover.app.ui.screens.CoverScreen
import com.booxcover.app.ui.theme.EinkTheme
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
            .assertTextContains(context.getString(R.string.cover_cta_app_off))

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
}
