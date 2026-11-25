package com.booxcover.app.ui

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.booxcover.app.preferences.SideButtonAction
import com.booxcover.app.ui.screens.SettingsScreen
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
class SettingsScreenTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun playFlavorShowsSafSection_andFdroidHidesSafAndCrashReportingAndSentryLicense() {
        var flavor by mutableStateOf("play")
        var crashSupported by mutableStateOf(true)

        composeRule.setContent {
            EinkTheme {
                SettingsScreen(
                    state = UiTestFixtures.sampleUiState(
                        storageFlavor = flavor,
                        isCrashReportingSupported = crashSupported
                    ),
                    callbacks = UiTestFixtures.noopCallbacks()
                )
            }
        }

        // Play flavor shows SAF section and Crash Reporting row
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_SAF_SECTION)
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_CRASH_REPORTING_ROW)
            .performScrollTo()
            .assertIsDisplayed()

        // Open Licenses => Sentry Android SDK is listed when crashSupported == true
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_DOC_LICENSES)
            .performScrollTo()
            .performClick()
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_LICENSES_VIEW).assertIsDisplayed()
        composeRule.onNodeWithText("Sentry Android SDK").assertExists()
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_SUBSCREEN_BACK).performClick()
        composeRule.waitForIdle()

        // Switch to F-Droid (storageFlavor = "fdroid", isCrashReportingSupported = false)
        flavor = "fdroid"
        crashSupported = false
        composeRule.waitForIdle()

        composeRule.onNodeWithTag(UiTestTags.SETTINGS_SAF_SECTION).assertDoesNotExist()
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_CRASH_REPORTING_ROW).assertDoesNotExist()

        // Open Licenses => Sentry Android SDK must be omitted on F-Droid
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_DOC_LICENSES)
            .performScrollTo()
            .performClick()
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_LICENSES_VIEW).assertIsDisplayed()
        composeRule.onNodeWithText("Sentry Android SDK").assertDoesNotExist()
    }

    @Test
    fun naviBallToggle_expandsAndCollapsesSetupGuideSubBar() {
        var naviBallEnabled by mutableStateOf(false)

        composeRule.setContent {
            EinkTheme {
                SettingsScreen(
                    state = UiTestFixtures.sampleUiState(
                        isNaviBallSyncEnabled = naviBallEnabled
                    ),
                    callbacks = UiTestFixtures.noopCallbacks(
                        onToggleNaviBallSync = { naviBallEnabled = it }
                    )
                )
            }
        }

        composeRule.onNodeWithTag(UiTestTags.SETTINGS_NAVIBALL_GUIDE).assertDoesNotExist()
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_NAVIBALL_ROW)
            .performScrollTo()
            .performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag(UiTestTags.SETTINGS_NAVIBALL_GUIDE)
            .performScrollTo()
            .assertIsDisplayed()
    }

    @Test
    fun uiScaleSegments_fireExactFloatValues() {
        val reportedScales = mutableListOf<Float>()

        composeRule.setContent {
            EinkTheme {
                SettingsScreen(
                    state = UiTestFixtures.sampleUiState(appUiScale = 1.0f),
                    callbacks = UiTestFixtures.noopCallbacks(
                        onAppUiScaleChange = { reportedScales.add(it) }
                    )
                )
            }
        }

        for (pct in listOf(90, 100, 115, 125)) {
            composeRule.onNodeWithTag(UiTestTags.settingsUiScaleOption(pct))
                .performScrollTo()
                .performClick()
        }

        assertEquals(listOf(0.9f, 1.0f, 1.15f, 1.25f), reportedScales)
    }

    @Test
    fun settingsModalsAndLegalViews_openAndDismissCleanly() {
        composeRule.setContent {
            EinkTheme {
                SettingsScreen(
                    state = UiTestFixtures.sampleUiState(),
                    callbacks = UiTestFixtures.noopCallbacks()
                )
            }
        }

        // Language modal
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_LANGUAGE_ROW).performScrollTo().performClick()
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_MODAL_FRAME).assertIsDisplayed()
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_MODAL_DONE, useUnmergedTree = true).performClick()
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_MODAL_FRAME).assertDoesNotExist()

        // FAQ modal
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_DOC_FAQ).performScrollTo().performClick()
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_MODAL_FRAME).assertIsDisplayed()
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_MODAL_DONE, useUnmergedTree = true).performClick()
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_MODAL_FRAME).assertDoesNotExist()

        // Feedback modal
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_DOC_FEEDBACK).performScrollTo().performClick()
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_MODAL_FRAME).assertIsDisplayed()
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_MODAL_DONE, useUnmergedTree = true).performClick()
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_MODAL_FRAME).assertDoesNotExist()

        // Privacy Policy full-screen view
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_DOC_PRIVACY).performScrollTo().performClick()
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_PRIVACY_VIEW).assertIsDisplayed()
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_SUBSCREEN_BACK).performClick()
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_PRIVACY_VIEW).assertDoesNotExist()
    }

    @Test
    fun sideButtonsRow_hiddenWhenUnsupported_andDropdownSelectsAllOptionsWhenSupported() {
        var hasSideButtons by mutableStateOf(false)
        var action by mutableStateOf(SideButtonAction.SYSTEM_VOLUME)

        composeRule.setContent {
            EinkTheme {
                SettingsScreen(
                    state = UiTestFixtures.sampleUiState(
                        profile = UiTestFixtures.sampleProfile().copy(hasSideButtons = hasSideButtons),
                        sideButtonAction = action
                    ),
                    callbacks = UiTestFixtures.noopCallbacks(
                        onSideButtonActionChange = { action = it }
                    )
                )
            }
        }

        // Hidden on devices without 2 physical side buttons
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_SIDE_BUTTONS_ROW).assertDoesNotExist()

        // Shown on 2-side-button devices and allows choosing each mode
        hasSideButtons = true
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_SIDE_BUTTONS_ROW).performScrollTo().assertIsDisplayed()

        composeRule.onNodeWithTag(UiTestTags.SETTINGS_SIDE_BUTTONS_TRIGGER).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(UiTestTags.settingsSideButtonsOption(SideButtonAction.SWITCH_TABS.name))
            .assertIsDisplayed()
            .performClick()
        composeRule.waitForIdle()
        assertEquals(SideButtonAction.SWITCH_TABS, action)

        composeRule.onNodeWithTag(UiTestTags.SETTINGS_SIDE_BUTTONS_TRIGGER).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(UiTestTags.settingsSideButtonsOption(SideButtonAction.ROTATE_COVER.name))
            .assertIsDisplayed()
            .performClick()
        composeRule.waitForIdle()
        assertEquals(SideButtonAction.ROTATE_COVER, action)
    }
}
