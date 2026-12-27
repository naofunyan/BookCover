package com.naofunyan.bookcover.ui

import android.app.Application
import android.net.Uri
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.width
import androidx.core.net.toUri
import com.naofunyan.bookcover.storage.SafGrantedFolder
import com.naofunyan.bookcover.ui.screens.OnboardingScreen
import com.naofunyan.bookcover.ui.screens.WallpaperSignalState
import com.naofunyan.bookcover.ui.theme.EinkTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import kotlin.math.abs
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

    @Test
    fun step3_optionalShortcutsStartCollapsedAndExpandOnTap() {
        composeRule.setContent {
            EinkTheme {
                OnboardingScreen(
                    state = UiTestFixtures.sampleUiState(
                        hasPermission = true,
                        storageFlavor = "github"
                    ),
                    callbacks = UiTestFixtures.noopCallbacks(),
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

        composeRule.onNodeWithTag(UiTestTags.ONBOARDING_OPTIONAL_SHORTCUTS_TOGGLE)
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithTag(UiTestTags.ONBOARDING_OPTIONAL_SHORTCUTS_CONTENT).assertDoesNotExist()

        composeRule.onNodeWithTag(UiTestTags.ONBOARDING_OPTIONAL_SHORTCUTS_TOGGLE).performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag(UiTestTags.ONBOARDING_OPTIONAL_SHORTCUTS_CONTENT)
            .performScrollTo()
            .assertIsDisplayed()
    }

    @Test
    fun mobileWidth_headerAndStepperFitWithoutSqueezing() {
        composeRule.setContent {
            EinkTheme {
                Box(modifier = Modifier.width(360.dp).fillMaxHeight()) {
                    OnboardingScreen(
                        state = UiTestFixtures.sampleUiState(
                            hasPermission = true,
                            storageFlavor = "github",
                            fileExists = true
                        ),
                        callbacks = UiTestFixtures.noopCallbacks(),
                        isInitialCoverReady = true,
                        isGeneratingStarter = false,
                        starterError = null,
                        initialStageName = "ACCESS",
                        initialLinkConfirmed = true,
                        onRetryGenerateStarter = {},
                        onCloseOnboarding = {}
                    )
                }
            }
        }

        val step2Bounds = composeRule.onNodeWithTag(UiTestTags.ONBOARDING_STEP_LINK)
            .getUnclippedBoundsInRoot()
        val step3Bounds = composeRule.onNodeWithTag(UiTestTags.ONBOARDING_STEP_SYNC)
            .getUnclippedBoundsInRoot()
        assertTrue(step2Bounds.width > step3Bounds.width)

        val appNameBounds = composeRule.onNodeWithText("BookCover", useUnmergedTree = true)
            .getUnclippedBoundsInRoot()
        val editionBounds = composeRule.onNodeWithText("GITHUB SETUP GUIDE", useUnmergedTree = true)
            .getUnclippedBoundsInRoot()
        val langChipBounds = composeRule.onNodeWithTag(UiTestTags.ONBOARDING_LANG_CHIP)
            .getUnclippedBoundsInRoot()
        assertTrue(appNameBounds.right <= langChipBounds.left)
        assertTrue(editionBounds.right <= langChipBounds.left)
    }

    @Test
    fun mobileWidth_step3ActionButtonsSpanFullWidth() {
        composeRule.setContent {
            EinkTheme {
                Box(modifier = Modifier.width(360.dp).fillMaxHeight()) {
                    OnboardingScreen(
                        state = UiTestFixtures.sampleUiState(
                            hasPermission = true,
                            storageFlavor = "github"
                        ),
                        callbacks = UiTestFixtures.noopCallbacks(),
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
        }

        val autoSyncDescBounds = composeRule.onNodeWithText("Automatically updates your cover", substring = true, useUnmergedTree = true)
            .performScrollTo()
            .getUnclippedBoundsInRoot()
        val autoSyncButtonBounds = composeRule.onNodeWithText("OFF")
            .performScrollTo()
            .getUnclippedBoundsInRoot()
        val freezeButtonBounds = composeRule.onNodeWithTag(UiTestTags.ONBOARDING_FREEZE_OPEN_CTA)
            .performScrollTo()
            .getUnclippedBoundsInRoot()
        val readersButtonBounds = composeRule.onNodeWithTag(UiTestTags.ONBOARDING_READING_APPS_SHORTCUT)
            .performScrollTo()
            .getUnclippedBoundsInRoot()

        assertTrue(autoSyncButtonBounds.top >= autoSyncDescBounds.bottom)
        assertTrue(autoSyncButtonBounds.width >= 240.dp)
        assertTrue(freezeButtonBounds.width >= 240.dp)
        assertTrue(readersButtonBounds.width >= 240.dp)
    }

    @Test
    @Config(qualifiers = "w640dp-h900dp-xxhdpi")
    fun wideWidth_preservesEqualStepperTabsAndSideBySideStep3() {
        composeRule.setContent {
            EinkTheme {
                Box(modifier = Modifier.width(600.dp).fillMaxHeight()) {
                    OnboardingScreen(
                        state = UiTestFixtures.sampleUiState(
                            hasPermission = true,
                            storageFlavor = "github"
                        ),
                        callbacks = UiTestFixtures.noopCallbacks(),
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
        }

        val step1Bounds = composeRule.onNodeWithTag(UiTestTags.ONBOARDING_STEP_ACCESS)
            .getUnclippedBoundsInRoot()
        val step2Bounds = composeRule.onNodeWithTag(UiTestTags.ONBOARDING_STEP_LINK)
            .getUnclippedBoundsInRoot()
        val step3Bounds = composeRule.onNodeWithTag(UiTestTags.ONBOARDING_STEP_SYNC)
            .getUnclippedBoundsInRoot()
        assertTrue(abs(step2Bounds.width.value - step3Bounds.width.value) <= 2f)
        assertTrue(abs(step1Bounds.width.value - step2Bounds.width.value) <= 2f)

        val autoSyncButtonBounds = composeRule.onNodeWithText("OFF")
            .performScrollTo()
            .getUnclippedBoundsInRoot()
        assertTrue(autoSyncButtonBounds.width < 200.dp)

        val readersButtonBounds = composeRule.onNodeWithTag(UiTestTags.ONBOARDING_READING_APPS_SHORTCUT)
            .performScrollTo()
            .getUnclippedBoundsInRoot()
        assertTrue(readersButtonBounds.width < 200.dp)
    }

    @Test
    @Config(qualifiers = "w1280dp-h800dp-xxhdpi")
    fun tabletLandscape_step1UsesTwoColumnSideBySideForGithubFlavor() {
        composeRule.setContent {
            EinkTheme {
                OnboardingScreen(
                    state = UiTestFixtures.sampleUiState(
                        hasPermission = false,
                        storageFlavor = "github"
                    ),
                    callbacks = UiTestFixtures.noopCallbacks(),
                    isInitialCoverReady = false,
                    isGeneratingStarter = false,
                    starterError = null,
                    initialStageName = "ACCESS",
                    onRetryGenerateStarter = {},
                    onCloseOnboarding = {}
                )
            }
        }

        val diagramBounds = composeRule.onNodeWithContentDescription("1 - ACCESS", substring = true)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        val titleBounds = composeRule.onNodeWithText("READ COVERS FROM YOUR LIBRARY", useUnmergedTree = true)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()

        assertTrue(diagramBounds.right <= titleBounds.left)
    }

    @Test
    @Config(qualifiers = "w1280dp-h800dp-xxhdpi")
    fun tabletLandscape_step2UsesTwoColumnSideBySide() {
        composeRule.setContent {
            EinkTheme {
                OnboardingScreen(
                    state = UiTestFixtures.sampleUiState(
                        hasPermission = true,
                        storageFlavor = "github"
                    ),
                    callbacks = UiTestFixtures.noopCallbacks(),
                    isInitialCoverReady = true,
                    isGeneratingStarter = false,
                    starterError = null,
                    initialStageName = "LINK_BOOX",
                    onRetryGenerateStarter = {},
                    onCloseOnboarding = {}
                )
            }
        }

        val mockupBounds = composeRule.onNodeWithContentDescription("SET COVER AS LOCK SCREEN")
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        val titleBounds = composeRule.onNodeWithText("SET COVER AS LOCK SCREEN", useUnmergedTree = true)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()

        assertTrue(mockupBounds.right <= titleBounds.left)
    }

    @Test
    @Config(qualifiers = "w1280dp-h800dp-xxhdpi")
    fun tabletLandscape_step3UsesTwoColumnCardGrid() {
        composeRule.setContent {
            EinkTheme {
                OnboardingScreen(
                    state = UiTestFixtures.sampleUiState(
                        hasPermission = true,
                        storageFlavor = "github"
                    ),
                    callbacks = UiTestFixtures.noopCallbacks(),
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

        val autoSyncBounds = composeRule.onNodeWithText("BACKGROUND AUTO-SYNC", useUnmergedTree = true)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        val batteryBounds = composeRule.onNodeWithText("BATTERY OPTIMIZATION", useUnmergedTree = true)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        val freezeBounds = composeRule.onNodeWithText("BOOX APP FREEZE", useUnmergedTree = true)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        val readersBounds = composeRule.onNodeWithText("READING APPS", useUnmergedTree = true)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()

        assertTrue(autoSyncBounds.right <= batteryBounds.left)
        assertTrue(freezeBounds.right <= readersBounds.left)
    }

    @Test
    @Config(qualifiers = "w674dp-h896dp-xxhdpi")
    fun boox7InchPortrait_staysSingleColumnOnStep1() {
        composeRule.setContent {
            EinkTheme {
                OnboardingScreen(
                    state = UiTestFixtures.sampleUiState(
                        hasPermission = false,
                        storageFlavor = "github"
                    ),
                    callbacks = UiTestFixtures.noopCallbacks(),
                    isInitialCoverReady = false,
                    isGeneratingStarter = false,
                    starterError = null,
                    initialStageName = "ACCESS",
                    onRetryGenerateStarter = {},
                    onCloseOnboarding = {}
                )
            }
        }

        val diagramBounds = composeRule.onNodeWithContentDescription("1 - ACCESS", substring = true)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        val titleBounds = composeRule.onNodeWithText("READ COVERS FROM YOUR LIBRARY", useUnmergedTree = true)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()

        assertTrue(diagramBounds.bottom <= titleBounds.top)
    }

    @Test
    @Config(qualifiers = "w674dp-h896dp-xxhdpi")
    fun boox7InchPortrait_step3StaysSingleColumn() {
        composeRule.setContent {
            EinkTheme {
                OnboardingScreen(
                    state = UiTestFixtures.sampleUiState(
                        hasPermission = true,
                        storageFlavor = "github"
                    ),
                    callbacks = UiTestFixtures.noopCallbacks(),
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

        val autoSyncBounds = composeRule.onNodeWithText("BACKGROUND AUTO-SYNC", useUnmergedTree = true)
            .performScrollTo()
            .getUnclippedBoundsInRoot()
        val batteryBounds = composeRule.onNodeWithText("BATTERY OPTIMIZATION", useUnmergedTree = true)
            .performScrollTo()
            .getUnclippedBoundsInRoot()

        assertTrue(autoSyncBounds.bottom <= batteryBounds.top)
    }

    @Test
    @Config(qualifiers = "w896dp-h674dp-xxhdpi")
    fun boox7InchLandscape_usesTwoColumnLayoutOnStep1() {
        composeRule.setContent {
            EinkTheme {
                OnboardingScreen(
                    state = UiTestFixtures.sampleUiState(
                        hasPermission = false,
                        storageFlavor = "github"
                    ),
                    callbacks = UiTestFixtures.noopCallbacks(),
                    isInitialCoverReady = false,
                    isGeneratingStarter = false,
                    starterError = null,
                    initialStageName = "ACCESS",
                    onRetryGenerateStarter = {},
                    onCloseOnboarding = {}
                )
            }
        }

        val diagramBounds = composeRule.onNodeWithContentDescription("1 - ACCESS", substring = true)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        val titleBounds = composeRule.onNodeWithText("READ COVERS FROM YOUR LIBRARY", useUnmergedTree = true)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()

        assertTrue(diagramBounds.right <= titleBounds.left)
    }

    @Test
    @Config(qualifiers = "w992dp-h1322dp-xxhdpi")
    fun tablet10InchPortrait_step3RecommendedBadgeFitsWithoutClipping() {
        composeRule.setContent {
            EinkTheme {
                OnboardingScreen(
                    state = UiTestFixtures.sampleUiState(
                        hasPermission = true,
                        storageFlavor = "github"
                    ),
                    callbacks = UiTestFixtures.noopCallbacks(),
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

        composeRule.onAllNodesWithText("RECOMMENDED", useUnmergedTree = true)[0]
            .performScrollTo()
            .assertIsDisplayed()

        val offBounds = composeRule.onNodeWithText("OFF")
            .performScrollTo()
            .getUnclippedBoundsInRoot()
        assertTrue(offBounds.width >= 115.dp)
    }

    @Test
    fun step2_defersContinueButtonUntilReturnFromBooxWallpaper_thenShowsContinueToStep3() {
        var openWallpaperCalls = 0
        var lastStage = ""
        var lastLinkConfirmed = false
        var signalState by mutableStateOf(WallpaperSignalState.IDLE)

        composeRule.setContent {
            EinkTheme {
                OnboardingScreen(
                    state = UiTestFixtures.sampleUiState(
                        hasPermission = true,
                        storageFlavor = "github",
                        fileExists = true
                    ),
                    callbacks = UiTestFixtures.noopCallbacks().copy(
                        onOpenBooxScreensaverSettings = { openWallpaperCalls++ }
                    ),
                    isInitialCoverReady = true,
                    isGeneratingStarter = false,
                    starterError = null,
                    wallpaperSignalState = signalState,
                    initialStageName = "LINK_BOOX",
                    onOnboardingProgressChanged = { stage, linkConfirmed ->
                        lastStage = stage
                        lastLinkConfirmed = linkConfirmed
                    },
                    onRetryGenerateStarter = {},
                    onCloseOnboarding = {}
                )
            }
        }

        composeRule.onNodeWithTag(UiTestTags.ONBOARDING_STEP2_OPEN_WALLPAPER_CTA)
            .performScrollTo()
            .assertIsDisplayed()
            .assertIsEnabled()
        composeRule.onNodeWithTag(UiTestTags.ONBOARDING_STEP2_CONTINUE_CTA).assertDoesNotExist()
        composeRule.onNodeWithTag(UiTestTags.ONBOARDING_STEP2_SKIP_LINK)
            .performScrollTo()
            .assertIsDisplayed()

        // Tapping Open Boox Wallpaper must not immediately flash Continue to Step 3 while IDLE
        composeRule.onNodeWithTag(UiTestTags.ONBOARDING_STEP2_OPEN_WALLPAPER_CTA)
            .performScrollTo()
            .performClick()
        composeRule.waitForIdle()

        assertEquals(1, openWallpaperCalls)
        composeRule.onNodeWithTag(UiTestTags.ONBOARDING_STEP2_CONTINUE_CTA).assertDoesNotExist()
        composeRule.onNodeWithTag(UiTestTags.ONBOARDING_STEP2_SKIP_LINK).assertIsDisplayed()

        // Returning to BookCover (onResume updates wallpaperSignalState) swaps skip link for Continue CTA
        signalState = WallpaperSignalState.NOT_DETECTED
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(UiTestTags.ONBOARDING_STEP2_SKIP_LINK).assertDoesNotExist()
        composeRule.onNodeWithText("CONTINUE TO STEP 3").assertIsDisplayed()
        composeRule.onNodeWithTag(UiTestTags.ONBOARDING_STEP2_CONTINUE_CTA)
            .performScrollTo()
            .assertIsDisplayed()
            .performClick()
        composeRule.waitForIdle()

        assertEquals("SYNC", lastStage)
        assertTrue(lastLinkConfirmed)
        composeRule.onNodeWithTag(UiTestTags.ONBOARDING_STEP_SYNC).assertIsSelected()
        composeRule.onNodeWithTag(UiTestTags.ONBOARDING_STEP_LINK).assertIsEnabled()
    }

    @Test
    fun step2_skipLinkAllowsReturningUsersToAdvanceToStep3() {
        var lastStage = ""
        var lastLinkConfirmed = false

        composeRule.setContent {
            EinkTheme {
                OnboardingScreen(
                    state = UiTestFixtures.sampleUiState(
                        hasPermission = true,
                        storageFlavor = "github",
                        fileExists = true
                    ),
                    callbacks = UiTestFixtures.noopCallbacks(),
                    isInitialCoverReady = true,
                    isGeneratingStarter = false,
                    starterError = null,
                    wallpaperSignalState = WallpaperSignalState.IDLE,
                    initialStageName = "LINK_BOOX",
                    onOnboardingProgressChanged = { stage, linkConfirmed ->
                        lastStage = stage
                        lastLinkConfirmed = linkConfirmed
                    },
                    onRetryGenerateStarter = {},
                    onCloseOnboarding = {}
                )
            }
        }

        composeRule.onNodeWithTag(UiTestTags.ONBOARDING_STEP2_SKIP_LINK)
            .performScrollTo()
            .performClick()
        composeRule.waitForIdle()

        assertEquals("SYNC", lastStage)
        assertTrue(lastLinkConfirmed)
        composeRule.onNodeWithTag(UiTestTags.ONBOARDING_STEP_SYNC).assertIsSelected()
        composeRule.onNodeWithTag(UiTestTags.ONBOARDING_STEP_LINK).assertIsEnabled()
    }

    @Test
    fun step2_errorWithMissingFileNeverShowsReadyEvenWhenInitialCoverFlagIsTrue() {
        composeRule.setContent {
            EinkTheme {
                OnboardingScreen(
                    state = UiTestFixtures.sampleUiState(
                        hasPermission = true,
                        storageFlavor = "play",
                        fileExists = false,
                        fileSizeBytes = 0L
                    ),
                    callbacks = UiTestFixtures.noopCallbacks(),
                    isInitialCoverReady = true,
                    isGeneratingStarter = false,
                    starterError = "Outside granted storage folders",
                    starterSyncedFromBook = false,
                    initialStageName = "LINK_BOOX",
                    onRetryGenerateStarter = {},
                    onCloseOnboarding = {}
                )
            }
        }

        composeRule.onNodeWithTag(UiTestTags.ONBOARDING_CONFLICT_BANNER)
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText("COULD NOT CREATE COVER.PNG")
            .assertIsDisplayed()
        composeRule.onNodeWithText("Pictures/cover.png - Ready")
            .assertDoesNotExist()
    }

    @Test
    fun step2_syncedBookSubtitleReflectsActualSyncFlagNotActiveBookPresence() {
        var syncedFromBook by mutableStateOf(false)

        composeRule.setContent {
            EinkTheme {
                OnboardingScreen(
                    state = UiTestFixtures.sampleUiState(
                        hasPermission = true,
                        storageFlavor = "play",
                        fileExists = true,
                        fileSizeBytes = 120_000L
                    ),
                    callbacks = UiTestFixtures.noopCallbacks(),
                    isInitialCoverReady = true,
                    isGeneratingStarter = false,
                    starterError = null,
                    starterSyncedFromBook = syncedFromBook,
                    initialStageName = "LINK_BOOX",
                    onRetryGenerateStarter = {},
                    onCloseOnboarding = {}
                )
            }
        }

        composeRule.onNodeWithText("Pictures/cover.png - Ready")
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText("Synced book cover").assertDoesNotExist()

        syncedFromBook = true
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Synced book cover")
            .performScrollTo()
            .assertIsDisplayed()
    }
}
