package com.naofunyan.bookcover.ui

import android.app.Application
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.naofunyan.bookcover.preferences.SideButtonAction
import com.naofunyan.bookcover.ui.components.KeepAliveTabSlot
import com.naofunyan.bookcover.ui.screens.BookCoverCallbacks
import com.naofunyan.bookcover.ui.screens.BookCoverUiState
import com.naofunyan.bookcover.ui.screens.SettingsScreen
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
class KeepAliveTabHostTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun keepAliveTabSlot_preservesRememberedStateAcrossTabSwitches() {
        var selected by mutableStateOf(true)

        composeRule.setContent {
            EinkTheme {
                KeepAliveTabSlot(isSelected = selected) {
                    var count by remember { mutableIntStateOf(0) }
                    Text(
                        text = "COUNT:$count",
                        modifier = Modifier
                            .testTag("slot_counter")
                            .clickable { count++ }
                    )
                }
            }
        }

        composeRule.onNodeWithTag("slot_counter").assertIsDisplayed().performClick()
        composeRule.onNodeWithText("COUNT:1").assertIsDisplayed()

        // Hide slot: semantics are cleared / node is not displayed
        selected = false
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("slot_counter").assertDoesNotExist()

        // Re-show slot: remembered counter state is preserved
        selected = true
        composeRule.waitForIdle()
        composeRule.onNodeWithText("COUNT:1").assertIsDisplayed()
    }

    @Test
    fun keepAliveTabSlot_inactiveSlotDoesNotInterceptClicks() {
        var activeTab by mutableIntStateOf(0)
        var tab0Clicks = 0
        var tab1Clicks = 0

        composeRule.setContent {
            EinkTheme {
                Box(modifier = Modifier.fillMaxSize()) {
                    KeepAliveTabSlot(isSelected = activeTab == 0) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .testTag("tab_0_surface")
                                .clickable { tab0Clicks++ }
                        )
                    }
                    KeepAliveTabSlot(isSelected = activeTab == 1) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .testTag("tab_1_surface")
                                .clickable { tab1Clicks++ }
                        )
                    }
                }
            }
        }

        composeRule.onNodeWithTag("tab_0_surface").performClick()
        assertEquals(1, tab0Clicks)
        assertEquals(0, tab1Clicks)

        activeTab = 1
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("tab_1_surface").performClick()
        assertEquals(1, tab0Clicks)
        assertEquals(1, tab1Clicks)

        activeTab = 0
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("tab_0_surface").performClick()
        assertEquals(2, tab0Clicks)
        assertEquals(1, tab1Clicks)
    }

    @Test
    fun settingsScreen_clearsOpenOverlayWhenBecomingInactive() {
        var isActive by mutableStateOf(true)

        composeRule.setContent {
            EinkTheme {
                SettingsScreen(
                    state = UiTestFixtures.sampleUiState(),
                    callbacks = UiTestFixtures.noopCallbacks(),
                    isActive = isActive
                )
            }
        }

        // Open the Licenses sub-screen overlay
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_DOC_LICENSES)
            .performScrollTo()
            .performClick()
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_LICENSES_VIEW).assertIsDisplayed()

        // Switch tab away and back
        isActive = false
        composeRule.waitForIdle()
        isActive = true
        composeRule.waitForIdle()

        // Overlay must have been dismissed cleanly when Settings became inactive
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_LICENSES_VIEW).assertDoesNotExist()
    }

    @Test
    fun keepAliveTabSlot_skipsCoverRecompositionWhenOnlySelectedTabChanges() {
        var selectedTab by mutableIntStateOf(0)
        val coverCompositions = IntArray(1)
        val sampleState = UiTestFixtures.sampleUiState()
        val sampleCallbacks = UiTestFixtures.noopCallbacks()

        composeRule.setContent {
            EinkTheme {
                Box(modifier = Modifier.fillMaxSize()) {
                    KeepAliveTabSlot(isSelected = selectedTab == 0) {
                        StableCoverProbe(
                            state = sampleState,
                            callbacks = sampleCallbacks,
                            onComposed = coverCompositions
                        )
                    }
                    KeepAliveTabSlot(isSelected = selectedTab == 1) {
                        Text(text = "TAB1")
                    }
                }
            }
        }

        composeRule.waitForIdle()
        assertEquals(1, coverCompositions[0])

        selectedTab = 1
        composeRule.waitForIdle()
        selectedTab = 0
        composeRule.waitForIdle()
        selectedTab = 1
        composeRule.waitForIdle()
        selectedTab = 0
        composeRule.waitForIdle()

        assertEquals(1, coverCompositions[0])
    }

    @Test
    fun settingsScreen_sideButtonsDropdownOpensAndSelectsAction() {
        var selectedAction: SideButtonAction? = null
        val baseState = UiTestFixtures.sampleUiState()
        val stateWithButtons = baseState.copy(
            profile = baseState.profile.copy(hasSideButtons = true),
            sideButtonAction = SideButtonAction.SCROLL_PAGE
        )

        composeRule.setContent {
            EinkTheme {
                SettingsScreen(
                    state = stateWithButtons,
                    callbacks = UiTestFixtures.noopCallbacks().copy(
                        onSideButtonActionChange = { selectedAction = it }
                    )
                )
            }
        }

        composeRule.onNodeWithTag(UiTestTags.SETTINGS_SIDE_BUTTONS_TRIGGER)
            .performScrollTo()
            .performClick()
        composeRule.onNodeWithTag(UiTestTags.settingsSideButtonsOption(SideButtonAction.SWITCH_TABS.name))
            .assertIsDisplayed()
            .performClick()

        assertEquals(SideButtonAction.SWITCH_TABS, selectedAction)
    }
}

@Composable
private fun StableCoverProbe(
    state: BookCoverUiState,
    callbacks: BookCoverCallbacks,
    onComposed: IntArray
) {
    SideEffect { onComposed[0]++ }
    Text(text = "TAB0:${state.isAppEnabled}:${callbacks.hashCode() != 0}")
}
