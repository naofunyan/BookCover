package com.naofunyan.bookcover.ui

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.width
import com.naofunyan.bookcover.hardware.DeviceProfileResolver
import com.naofunyan.bookcover.ui.screens.WelcomeScreen
import com.naofunyan.bookcover.ui.theme.EinkTheme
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
@Config(sdk = [34], application = Application::class, qualifiers = "w450dp-h900dp-xxhdpi")
class WelcomeScreenTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun isOnyxBooxDevice_recognizesBooxModelsAndRejectsPhones() {
        assertTrue(DeviceProfileResolver.isOnyxBooxDevice("ONYX", "GoColor7_2", "GoColor7_2"))
        assertTrue(DeviceProfileResolver.isOnyxBooxDevice("BOOX", "Palma2", "Palma2"))
        assertTrue(DeviceProfileResolver.isOnyxBooxDevice("QUALCOMM", "NoteAir3C", "NoteAir3C"))

        assertFalse(DeviceProfileResolver.isOnyxBooxDevice("Google", "Pixel 8", "shiba"))
        assertFalse(DeviceProfileResolver.isOnyxBooxDevice("samsung", "SM-S918B", "dm3q"))
        assertFalse(DeviceProfileResolver.isOnyxBooxDevice("Xiaomi", "23043RP34G", "pipa"))
    }

    @Test
    fun booxDevice_displaysBooxReadyBadgeAndTriggersStartSetup() {
        var started = false

        composeRule.setContent {
            EinkTheme {
                WelcomeScreen(
                    state = UiTestFixtures.sampleUiState(
                        profile = UiTestFixtures.sampleProfile(model = "GoColor7_2")
                    ),
                    callbacks = UiTestFixtures.noopCallbacks(),
                    onStartSetup = { started = true },
                    onSkip = {}
                )
            }
        }

        composeRule.onNodeWithTag(UiTestTags.WELCOME_SCREEN).assertIsDisplayed()
        composeRule.onNodeWithTag(UiTestTags.WELCOME_DEVICE_BOOX_BADGE)
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithTag(UiTestTags.WELCOME_DEVICE_NON_BOOX_BANNER).assertDoesNotExist()

        composeRule.onNodeWithTag(UiTestTags.WELCOME_START_CTA)
            .assertIsDisplayed()
            .performClick()

        assertTrue(started)
    }

    @Test
    fun nonBooxDevice_displaysNonBooxBannerAndTriggersStartSetup() {
        var started = false
        val phoneProfile = UiTestFixtures.sampleProfile(model = "Pixel 8").copy(
            manufacturer = "Google",
            device = "shiba"
        )

        composeRule.setContent {
            EinkTheme {
                WelcomeScreen(
                    state = UiTestFixtures.sampleUiState(
                        profile = phoneProfile,
                        storageFlavor = "play"
                    ),
                    callbacks = UiTestFixtures.noopCallbacks(),
                    onStartSetup = { started = true },
                    onSkip = {}
                )
            }
        }

        composeRule.onNodeWithTag(UiTestTags.WELCOME_DEVICE_NON_BOOX_BANNER)
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithTag(UiTestTags.WELCOME_DEVICE_BOOX_BADGE).assertDoesNotExist()

        composeRule.onNodeWithTag(UiTestTags.WELCOME_START_CTA)
            .assertIsDisplayed()
            .performClick()

        assertTrue(started)
    }

    @Test
    fun languageChip_opensLanguageOverlay() {
        composeRule.setContent {
            EinkTheme {
                WelcomeScreen(
                    state = UiTestFixtures.sampleUiState(),
                    callbacks = UiTestFixtures.noopCallbacks(),
                    onStartSetup = {},
                    onSkip = {}
                )
            }
        }

        composeRule.onNodeWithTag(UiTestTags.ONBOARDING_LANG_CHIP).performClick()
        composeRule.onNodeWithTag(UiTestTags.ONBOARDING_LANG_OVERLAY).assertIsDisplayed()
    }

    @Test
    fun nonBooxBanner_stacksBadgeAboveTitleOnMobileWidth() {
        val phoneProfile = UiTestFixtures.sampleProfile(model = "SM-S918U1").copy(
            manufacturer = "samsung",
            device = "dm3q"
        )

        composeRule.setContent {
            EinkTheme {
                Box(modifier = Modifier.width(360.dp).fillMaxHeight()) {
                    WelcomeScreen(
                        state = UiTestFixtures.sampleUiState(
                            profile = phoneProfile,
                            storageFlavor = "play"
                        ),
                        callbacks = UiTestFixtures.noopCallbacks(),
                        onStartSetup = {},
                        onSkip = {}
                    )
                }
            }
        }

        composeRule.onNodeWithTag(UiTestTags.WELCOME_DEVICE_NON_BOOX_BANNER).assertIsDisplayed()
        val badgeBounds = composeRule.onNodeWithText("UNSUPPORTED DEVICE", useUnmergedTree = true)
            .getUnclippedBoundsInRoot()
        val titleBounds = composeRule.onNodeWithText("BUILT FOR ONYX BOOX", useUnmergedTree = true)
            .getUnclippedBoundsInRoot()

        assertTrue(badgeBounds.bottom <= titleBounds.top)
        assertTrue(titleBounds.width >= badgeBounds.width * 0.7f)
    }

    @Test
    @Config(qualifiers = "w640dp-h900dp-xxhdpi")
    fun nonBooxBanner_placesTitleAndBadgeSideBySideOnWideWidth() {
        val phoneProfile = UiTestFixtures.sampleProfile(model = "SM-S918U1").copy(
            manufacturer = "samsung",
            device = "dm3q"
        )

        composeRule.setContent {
            EinkTheme {
                Box(modifier = Modifier.width(600.dp).fillMaxHeight()) {
                    WelcomeScreen(
                        state = UiTestFixtures.sampleUiState(
                            profile = phoneProfile,
                            storageFlavor = "play"
                        ),
                        callbacks = UiTestFixtures.noopCallbacks(),
                        onStartSetup = {},
                        onSkip = {}
                    )
                }
            }
        }

        composeRule.onNodeWithTag(UiTestTags.WELCOME_DEVICE_NON_BOOX_BANNER).assertIsDisplayed()
        val titleBounds = composeRule.onNodeWithText("BUILT FOR ONYX BOOX", useUnmergedTree = true)
            .getUnclippedBoundsInRoot()
        val badgeBounds = composeRule.onNodeWithText("UNSUPPORTED DEVICE", useUnmergedTree = true)
            .getUnclippedBoundsInRoot()

        assertTrue(titleBounds.right <= badgeBounds.left)
    }
}
