package com.naofunyan.bookcover.ui

import android.app.Application
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.core.net.toUri
import com.naofunyan.bookcover.storage.SafGrantedFolder
import com.naofunyan.bookcover.ui.screens.OnboardingScreen
import com.naofunyan.bookcover.ui.screens.WallpaperSignalState
import com.naofunyan.bookcover.ui.theme.EinkTheme
import org.junit.Assert.assertEquals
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
class OnboardingScreenTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun step2AndStep3_stayLockedUntilPermissionAndLinkConfirmed() {
        var hasPermission by mutableStateOf(false)
        var signalState by mutableStateOf(WallpaperSignalState.IDLE)

        composeRule.setContent {
            EinkTheme {
                OnboardingScreen(
                    state = UiTestFixtures.sampleUiState(
                        hasPermission = hasPermission,
                        storageFlavor = "github",
                        fileExists = true
                    ),
                    callbacks = UiTestFixtures.noopCallbacks(),
                    isInitialCoverReady = true,
                    isGeneratingStarter = false,
                    starterError = null,
                    wallpaperSignalState = signalState,
                    onRetryGenerateStarter = {},
                    onCloseOnboarding = {}
                )
            }
        }

        // Before permission: Step 2 and Step 3 tabs are locked (disabled)
        composeRule.onNodeWithTag(UiTestTags.ONBOARDING_STEP_LINK).assertIsNotEnabled()
        composeRule.onNodeWithTag(UiTestTags.ONBOARDING_STEP_SYNC).assertIsNotEnabled()
        composeRule.onNodeWithTag(UiTestTags.ONBOARDING_GITHUB_PERMISSION_CTA).assertIsDisplayed()

        // Grant permission: auto-advances to Step 2 (LINK_BOOX), Step 3 still locked until link confirmed
        hasPermission = true
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(UiTestTags.ONBOARDING_STEP_ACCESS).assertIsEnabled()
        composeRule.onNodeWithTag(UiTestTags.ONBOARDING_STEP_SYNC).assertIsNotEnabled()

        // WallpaperSignalState.DETECTED unlocks Step 3 automatically
        signalState = WallpaperSignalState.DETECTED
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(UiTestTags.ONBOARDING_STEP_SYNC).assertIsEnabled()
    }

    @Test
    fun playFlavor_showsSafFoldersAndInvokesRemoveCallback() {
        val booksUri = "content://com.android.externalstorage.documents/tree/primary%3ABooks".toUri()
        val folder = SafGrantedFolder(
            uri = booksUri,
            treeDocId = "primary:Books",
            displayLabel = "Internal / Books"
        )
        var removedUri: Uri? = null

        composeRule.setContent {
            EinkTheme {
                OnboardingScreen(
                    state = UiTestFixtures.sampleUiState(
                        hasPermission = true,
                        storageFlavor = "play",
                        grantedBookFolders = listOf(folder)
                    ),
                    callbacks = UiTestFixtures.noopCallbacks(
                        onRemoveSafFolder = { removedUri = it }
                    ),
                    isInitialCoverReady = true,
                    isGeneratingStarter = false,
                    starterError = null,
                    onRetryGenerateStarter = {},
                    onCloseOnboarding = {}
                )
            }
        }

        composeRule.onNodeWithTag(UiTestTags.ONBOARDING_PLAY_FOLDERS_CARD).assertIsDisplayed()
        composeRule.onNodeWithTag(UiTestTags.onboardingPlayRemoveFolder("primary:Books"))
            .performScrollTo()
            .performClick()

        assertEquals(booksUri, removedUri)
    }

    @Test
    fun ownershipConflict_showsConflictBannerAndInvokesClearCallback() {
        var clearClicked = false
        var retryGenerateCount = 0

        composeRule.setContent {
            EinkTheme {
                OnboardingScreen(
                    state = UiTestFixtures.sampleUiState(
                        hasPermission = true,
                        storageFlavor = "play",
                        fileExists = true,
                        isNotOwnerConflict = true
                    ),
                    callbacks = UiTestFixtures.noopCallbacks(
                        onClearConflictingCover = { clearClicked = true }
                    ),
                    isInitialCoverReady = false,
                    isGeneratingStarter = false,
                    starterError = null,
                    initialStageName = "LINK_BOOX",
                    onRetryGenerateStarter = { retryGenerateCount++ },
                    onCloseOnboarding = {}
                )
            }
        }

        composeRule.waitForIdle()
        assertEquals(
            "Step 2 must not auto-trigger starter generation while an ownership conflict is active",
            0,
            retryGenerateCount
        )

        composeRule.onNodeWithTag(UiTestTags.ONBOARDING_CONFLICT_BANNER)
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithTag(UiTestTags.ONBOARDING_CLEAR_CONFLICT_CTA)
            .performScrollTo()
            .performClick()

        assertTrue(clearClicked)
    }

    @Test
    fun languageMenu_opensSelectsVietnameseAndCloses() {
        var selectedLanguage: String? = null

        composeRule.setContent {
            EinkTheme {
                OnboardingScreen(
                    state = UiTestFixtures.sampleUiState(
                        hasPermission = false,
                        storageFlavor = "github",
                        selectedLanguageCode = "EN"
                    ),
                    callbacks = UiTestFixtures.noopCallbacks(
                        onSelectLanguage = { selectedLanguage = it }
                    ),
                    isInitialCoverReady = false,
                    isGeneratingStarter = false,
                    starterError = null,
                    onRetryGenerateStarter = {},
                    onCloseOnboarding = {}
                )
            }
        }

        composeRule.onNodeWithTag(UiTestTags.ONBOARDING_LANG_OVERLAY).assertDoesNotExist()
        composeRule.onNodeWithTag(UiTestTags.ONBOARDING_LANG_CHIP).performClick()
        composeRule.onNodeWithTag(UiTestTags.ONBOARDING_LANG_OVERLAY).assertIsDisplayed()

        composeRule.onNodeWithTag(UiTestTags.onboardingLangOption("VI")).performClick()
        composeRule.waitForIdle()

        assertEquals("VI", selectedLanguage)
        composeRule.onNodeWithTag(UiTestTags.ONBOARDING_LANG_OVERLAY).assertDoesNotExist()
    }

    @Test
    fun step2_doesNotAutoGenerateStarterWhileRefreshingOrBookResultNull() {
        var retryGenerateCount = 0

        composeRule.setContent {
            EinkTheme {
                OnboardingScreen(
                    state = UiTestFixtures.sampleUiState(
                        hasPermission = true,
                        storageFlavor = "github",
                        bookResult = null,
                        fileExists = false
                    ).copy(isRefreshing = true),
                    callbacks = UiTestFixtures.noopCallbacks(),
                    isInitialCoverReady = false,
                    isGeneratingStarter = false,
                    starterError = null,
                    initialStageName = "LINK_BOOX",
                    onRetryGenerateStarter = { retryGenerateCount++ },
                    onCloseOnboarding = {}
                )
            }
        }

        composeRule.waitForIdle()
        assertEquals(
            "Step 2 must wait for initial book query before auto-generating a starter cover",
            0,
            retryGenerateCount
        )
    }

    @Test
    fun step3_booxAppFreezeTransitionsFromInitialToVisitedToConfirmed() {
        var hasOpenedFreeze by mutableStateOf(false)
        var isFreezeConfirmed by mutableStateOf(false)

        composeRule.setContent {
            EinkTheme {
                OnboardingScreen(
                    state = UiTestFixtures.sampleUiState(
                        hasPermission = true,
                        storageFlavor = "github",
                        hasOpenedBooxFreeze = hasOpenedFreeze,
                        isBooxFreezeConfirmed = isFreezeConfirmed
                    ),
                    callbacks = UiTestFixtures.noopCallbacks(
                        onOpenBooxAppManagement = { hasOpenedFreeze = true },
                        onConfirmBooxFreezeExcluded = { isFreezeConfirmed = true }
                    ),
                    isInitialCoverReady = true,
                    isGeneratingStarter = false,
                    starterError = null,
                    initialStageName = "SYNC",
                    initialLinkConfirmed = true,
                    onRetryGenerateStarter = {},
                    onCloseOnboarding = {}
                )
            }
        }

        // State 1 (Initial): OPEN button shown
        composeRule.onNodeWithTag(UiTestTags.ONBOARDING_FREEZE_OPEN_CTA)
            .performScrollTo()
            .assertIsDisplayed()
            .performClick()
        composeRule.waitForIdle()

        // State 2 (Visited): OPEN AGAIN + I'VE EXCLUDED IT shown
        composeRule.onNodeWithTag(UiTestTags.ONBOARDING_FREEZE_OPEN_AGAIN_CTA)
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithTag(UiTestTags.ONBOARDING_FREEZE_CONFIRM_CTA)
            .performScrollTo()
            .assertIsDisplayed()
            .performClick()
        composeRule.waitForIdle()

        // State 3 (Confirmed): EXCLUDED badge shown and action buttons hidden
        composeRule.onNodeWithTag(UiTestTags.ONBOARDING_FREEZE_DONE_BADGE)
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithTag(UiTestTags.ONBOARDING_FREEZE_CONFIRM_CTA).assertDoesNotExist()
    }
}
