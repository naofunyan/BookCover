package com.naofunyan.bookcover.ui

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import com.naofunyan.bookcover.data.BookQueryResult
import com.naofunyan.bookcover.data.ReaderSourceAvailability
import com.naofunyan.bookcover.data.ReaderSourceIds
import com.naofunyan.bookcover.data.ReaderSourceStatus
import com.naofunyan.bookcover.preferences.SideButtonAction
import com.naofunyan.bookcover.ui.screens.SettingsReadingAppsView
import com.naofunyan.bookcover.ui.screens.SettingsScreen
import com.naofunyan.bookcover.ui.screens.UpdateReleaseModal
import com.naofunyan.bookcover.ui.theme.EinkTheme
import com.naofunyan.bookcover.updates.GithubReleaseInfo
import com.naofunyan.bookcover.updates.UpdateCheckState
import com.naofunyan.bookcover.updates.UpdateInstallState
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

        composeRule.onNodeWithTag(UiTestTags.SETTINGS_BOOX_SETUP_ROW)
            .performScrollTo()
            .performClick()
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_BOOX_SETUP_VIEW).assertIsDisplayed()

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
    fun einkEnhancementRow_displaysAndTogglesEnabledState() {
        var enabled by mutableStateOf(true)

        composeRule.setContent {
            EinkTheme {
                SettingsScreen(
                    state = UiTestFixtures.sampleUiState(
                        renderConfig = com.naofunyan.bookcover.preferences.RenderConfig(
                            einkEnhancementEnabled = enabled
                        )
                    ),
                    callbacks = UiTestFixtures.noopCallbacks(
                        onToggleEinkEnhancement = { enabled = it }
                    )
                )
            }
        }

        composeRule.onNodeWithTag(UiTestTags.SETTINGS_EINK_ENHANCEMENT_ROW)
            .performScrollTo()
            .assertIsDisplayed()
            .performClick()
        composeRule.waitForIdle()
        assertEquals(false, enabled)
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

    @Test
    fun githubUpdateRow_opensWhatsNewModal_andModalRendersInstallStates() {
        var openedModal by mutableStateOf(false)
        var downloadClicked = false
        var allowClicked = false
        var githubFallbackClicked = false
        var installState by mutableStateOf<UpdateInstallState>(UpdateInstallState.Idle)

        val release = GithubReleaseInfo(
            tagName = "v1.1.0",
            releaseUrl = "https://github.com/naofunyan/BookCover/releases/tag/v1.1.0",
            releaseNotes = "• In-app GitHub updater\n• E-Ink progress bar",
            apkAssetName = "BookCover-v1.1.0-github.apk",
            apkDownloadUrl = "https://github.com/naofunyan/BookCover/releases/download/v1.1.0/BookCover-v1.1.0-github.apk",
            apkSizeBytes = 4_200_000L,
            checksumUrl = "https://github.com/naofunyan/BookCover/releases/download/v1.1.0/checksums-sha256.txt"
        )

        composeRule.setContent {
            EinkTheme {
                if (!openedModal) {
                    SettingsScreen(
                        state = UiTestFixtures.sampleUiState(
                            storageFlavor = "github",
                            updateCheckState = UpdateCheckState.UpdateAvailable(release)
                        ),
                        callbacks = UiTestFixtures.noopCallbacks(
                            onOpenUpdateModal = { openedModal = true }
                        )
                    )
                } else {
                    UpdateReleaseModal(
                        currentVersion = "1.0.0",
                        release = release,
                        installState = installState,
                        inAppInstallSupported = true,
                        onDownloadAndInstall = { downloadClicked = true },
                        onGrantInstallPermission = { allowClicked = true },
                        onCancelInstall = {},
                        onOpenGithubRelease = { githubFallbackClicked = true },
                        onDismiss = { openedModal = false }
                    )
                }
            }
        }

        // Settings button opens What's New modal
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_UPDATE_ACTION_BTN)
            .performScrollTo()
            .assertIsDisplayed()
            .performClick()
        composeRule.waitForIdle()
        assertTrue(openedModal)

        // Modal shows release notes + Download & Install CTA
        composeRule.onNodeWithTag(UiTestTags.UPDATE_MODAL_FRAME).assertIsDisplayed()
        composeRule.onNodeWithTag(UiTestTags.UPDATE_MODAL_NOTES, useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("• In-app GitHub updater", substring = true).assertIsDisplayed()
        composeRule.onNodeWithTag(UiTestTags.UPDATE_MODAL_PRIMARY_CTA).performClick()
        assertTrue(downloadClicked)

        // NeedsInstallPermission state triggers Allow Installs CTA
        installState = UpdateInstallState.NeedsInstallPermission
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(UiTestTags.UPDATE_MODAL_PRIMARY_CTA).performClick()
        assertTrue(allowClicked)

        // Downloading state displays progress percentage
        installState = UpdateInstallState.Downloading(
            downloadedBytes = 2_100_000L,
            totalBytes = 4_200_000L,
            progressPercent = 50
        )
        composeRule.waitForIdle()
        composeRule.onNodeWithText("50%", substring = true).assertIsDisplayed()

        // Error state exposes View on GitHub fallback
        installState = UpdateInstallState.Error("Checksum mismatch")
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Checksum mismatch").assertIsDisplayed()
        composeRule.onNodeWithTag(UiTestTags.UPDATE_MODAL_GITHUB_CTA, useUnmergedTree = true).performClick()
        assertTrue(githubFallbackClicked)
    }

    @Test
    fun readingAppsView_rendersIconsPlayNoteAndAdaptiveFolderActions() {
        var pickedSourceId: String? = null
        var pickedSuggestedPath: String? = null

        val statuses = listOf(
            ReaderSourceStatus(
                sourceId = ReaderSourceIds.NEOREADER,
                displayName = "NeoReader",
                availability = ReaderSourceAvailability.READY,
                isEnabled = true,
                lastDetectedBook = UiTestFixtures.sampleBook(title = "Dune")
            ),
            ReaderSourceStatus(
                sourceId = ReaderSourceIds.KOREADER,
                displayName = "KOReader",
                availability = ReaderSourceAvailability.READY,
                isEnabled = true,
                defaultDataFolders = listOf("/storage/emulated/0/koreader")
            ),
            ReaderSourceStatus(
                sourceId = ReaderSourceIds.LIBRERA,
                displayName = "Librera",
                availability = ReaderSourceAvailability.FOLDER_ACCESS_MISSING,
                isEnabled = false,
                defaultDataFolders = listOf("/storage/emulated/0/Librera")
            )
        )

        composeRule.setContent {
            EinkTheme {
                SettingsReadingAppsView(
                    state = UiTestFixtures.sampleUiState(
                        storageFlavor = "play"
                    ).copy(
                        readerSourceStatuses = statuses
                    ),
                    callbacks = UiTestFixtures.noopCallbacks().copy(
                        onPickReaderFolder = { sourceId, suggestedPath ->
                            pickedSourceId = sourceId
                            pickedSuggestedPath = suggestedPath
                        }
                    ),
                    onBack = {}
                )
            }
        }

        composeRule.onNodeWithText("2 / 3 ACTIVE").assertIsDisplayed()
        composeRule.onNodeWithText("NeoReader").assertIsDisplayed()
        composeRule.onNodeWithText("Auto-syncs anytime you read in Onyx NeoReader.")
            .assertIsDisplayed()
        composeRule.onNodeWithText("Dune").assertIsDisplayed()
        composeRule.onNodeWithText("KOReader").assertIsDisplayed()
        composeRule.onNodeWithText("Auto-syncs on app switch and sleep/wake", substring = true)
            .assertIsDisplayed()
        composeRule.onNodeWithText("Librera").assertIsDisplayed()
        composeRule.onNodeWithText("CHANGE").assertIsDisplayed()
        composeRule.onNodeWithText("GRANT FOLDER")
            .assertIsDisplayed()
            .performClick()

        assertEquals(ReaderSourceIds.LIBRERA, pickedSourceId)
        assertEquals("/storage/emulated/0/Librera", pickedSuggestedPath)
    }

    @Test
    @Config(qualifiers = "w600dp-h1000dp-xxhdpi")
    fun readingAppsView_wideViewportPlacesThirdPartyCardsSideBySide() {
        val statuses = listOf(
            ReaderSourceStatus(
                sourceId = ReaderSourceIds.NEOREADER,
                displayName = "NeoReader",
                availability = ReaderSourceAvailability.READY,
                isEnabled = true
            ),
            ReaderSourceStatus(
                sourceId = ReaderSourceIds.KOREADER,
                displayName = "KOReader",
                availability = ReaderSourceAvailability.READY,
                isEnabled = true,
                defaultDataFolders = listOf("/storage/emulated/0/koreader")
            ),
            ReaderSourceStatus(
                sourceId = ReaderSourceIds.LIBRERA,
                displayName = "Librera",
                availability = ReaderSourceAvailability.READY,
                isEnabled = false,
                defaultDataFolders = listOf("/storage/emulated/0/Librera")
            )
        )

        composeRule.setContent {
            EinkTheme {
                SettingsReadingAppsView(
                    state = UiTestFixtures.sampleUiState(
                        storageFlavor = "play"
                    ).copy(
                        readerSourceStatuses = statuses
                    ),
                    callbacks = UiTestFixtures.noopCallbacks(),
                    onBack = {}
                )
            }
        }

        val neoBounds = composeRule.onNodeWithText("NeoReader", useUnmergedTree = true).getBoundsInRoot()
        val koBounds = composeRule.onNodeWithText("KOReader", useUnmergedTree = true).getBoundsInRoot()
        val libreraBounds = composeRule.onNodeWithText("Librera", useUnmergedTree = true).getBoundsInRoot()

        assertTrue(
            "KOReader should appear below NeoReader (neo=$neoBounds, ko=$koBounds, lib=$libreraBounds)",
            koBounds.top > neoBounds.bottom
        )
        assertTrue("Librera should sit to the right of KOReader", libreraBounds.left > koBounds.right)
        assertTrue(
            "KOReader and Librera should share the same row",
            abs((koBounds.top - libreraBounds.top).value) < 4f
        )
    }

    @Test
    fun readingAppsView_showsWarningBannerOnlyWhenAllReadersDisabled() {
        var neoEnabled by mutableStateOf(false)

        composeRule.setContent {
            val statuses = listOf(
                ReaderSourceStatus(
                    sourceId = ReaderSourceIds.NEOREADER,
                    displayName = "NeoReader",
                    availability = ReaderSourceAvailability.READY,
                    isEnabled = neoEnabled
                ),
                ReaderSourceStatus(
                    sourceId = ReaderSourceIds.KOREADER,
                    displayName = "KOReader",
                    availability = ReaderSourceAvailability.READY,
                    isEnabled = false,
                    defaultDataFolders = listOf("/storage/emulated/0/koreader")
                ),
                ReaderSourceStatus(
                    sourceId = ReaderSourceIds.LIBRERA,
                    displayName = "Librera",
                    availability = ReaderSourceAvailability.READY,
                    isEnabled = false,
                    defaultDataFolders = listOf("/storage/emulated/0/Librera")
                )
            )

            EinkTheme {
                SettingsReadingAppsView(
                    state = UiTestFixtures.sampleUiState(
                        storageFlavor = "play"
                    ).copy(
                        readerSourceStatuses = statuses
                    ),
                    callbacks = UiTestFixtures.noopCallbacks().copy(
                        onToggleReaderSource = { sourceId, enabled ->
                            if (sourceId == ReaderSourceIds.NEOREADER) {
                                neoEnabled = enabled
                            }
                        }
                    ),
                    onBack = {}
                )
            }
        }

        composeRule.onNodeWithText("0 / 3 ACTIVE").assertIsDisplayed()
        composeRule.onNodeWithText("NO READING APPS ENABLED").assertIsDisplayed()

        neoEnabled = true
        composeRule.waitForIdle()

        composeRule.onNodeWithText("1 / 3 ACTIVE").assertIsDisplayed()
        composeRule.onNodeWithText("NO READING APPS ENABLED").assertDoesNotExist()
    }

    @Test
    fun readingAppsView_usageAccessDialogDoesNotEnableToggleBeforePermissionGranted() {
        var toggleCalled = false
        var openedSettings = false
        var tieBreakerEnabled by mutableStateOf(false)

        composeRule.setContent {
            EinkTheme {
                SettingsReadingAppsView(
                    state = UiTestFixtures.sampleUiState(
                        storageFlavor = "github"
                    ).copy(
                        isUsageAccessSupported = true,
                        isUsageAccessGranted = false,
                        isUsageAccessTieBreakerEnabled = tieBreakerEnabled
                    ),
                    callbacks = UiTestFixtures.noopCallbacks().copy(
                        onToggleUsageAccessTieBreaker = { enabled ->
                            toggleCalled = true
                            tieBreakerEnabled = enabled
                        },
                        onOpenUsageAccessSettings = {
                            openedSettings = true
                        }
                    ),
                    onBack = {}
                )
            }
        }

        composeRule.onNodeWithText("OFF", useUnmergedTree = true).performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag(UiTestTags.SETTINGS_USAGE_ACCESS_DIALOG).assertIsDisplayed()
        composeRule.onNodeWithText("OPEN USAGE ACCESS SETTINGS").performClick()
        composeRule.waitForIdle()

        assertTrue(openedSettings)
        assertEquals(false, toggleCalled)
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_USAGE_ACCESS_DIALOG).assertDoesNotExist()
        composeRule.onNodeWithText("OFF", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun readingAppsView_usageAccessCardStacksFooterAndFullWidthDescriptionOnMobile() {
        composeRule.setContent {
            EinkTheme {
                Box(modifier = Modifier.width(360.dp).fillMaxHeight()) {
                    SettingsReadingAppsView(
                        state = UiTestFixtures.sampleUiState(
                            storageFlavor = "github"
                        ).copy(
                            isUsageAccessSupported = true,
                            isUsageAccessGranted = false,
                            isUsageAccessTieBreakerEnabled = false
                        ),
                        callbacks = UiTestFixtures.noopCallbacks(),
                        onBack = {}
                    )
                }
            }
        }

        val offBounds = composeRule.onNodeWithText("OFF")
            .performScrollTo()
            .getUnclippedBoundsInRoot()
        val descBounds = composeRule.onNodeWithText("Optional: Lets BookCover see", substring = true, useUnmergedTree = true)
            .performScrollTo()
            .getUnclippedBoundsInRoot()
        val statusBounds = composeRule.onNodeWithText("PERMISSION NOT GRANTED")
            .performScrollTo()
            .getUnclippedBoundsInRoot()
        val openBtnBounds = composeRule.onNodeWithText("OPEN SETTINGS")
            .performScrollTo()
            .getUnclippedBoundsInRoot()

        assertTrue(descBounds.top >= offBounds.bottom)
        assertTrue(descBounds.width >= 240.dp)
        assertTrue(statusBounds.bottom <= openBtnBounds.top)
        assertTrue(openBtnBounds.width >= 240.dp)
        assertTrue(abs(statusBounds.width.value - openBtnBounds.width.value) <= 2f)
    }

    @Test
    @Config(qualifiers = "w600dp-h1000dp-xxhdpi")
    fun readingAppsView_usageAccessCardKeepsAlignedSideBySideButtonsOnWideWidth() {
        composeRule.setContent {
            EinkTheme {
                SettingsReadingAppsView(
                    state = UiTestFixtures.sampleUiState(
                        storageFlavor = "github"
                    ).copy(
                        isUsageAccessSupported = true,
                        isUsageAccessGranted = false,
                        isUsageAccessTieBreakerEnabled = false
                    ),
                    callbacks = UiTestFixtures.noopCallbacks(),
                    onBack = {}
                )
            }
        }

        val offBounds = composeRule.onNodeWithText("OFF")
            .getUnclippedBoundsInRoot()
        val statusBounds = composeRule.onNodeWithText("PERMISSION NOT GRANTED", useUnmergedTree = true)
            .getUnclippedBoundsInRoot()
        val openBtnBounds = composeRule.onNodeWithText("OPEN SETTINGS")
            .getUnclippedBoundsInRoot()

        assertTrue(statusBounds.right <= openBtnBounds.left)
        assertTrue(abs(offBounds.width.value - 140f) <= 2f)
        assertTrue(abs(openBtnBounds.width.value - 140f) <= 2f)
    }

    @Test
    @Config(qualifiers = "w1280dp-h800dp-xxhdpi")
    fun readingAppsView_usageAccessCardWidensAlignedActionsOnTablet() {
        composeRule.setContent {
            EinkTheme {
                SettingsReadingAppsView(
                    state = UiTestFixtures.sampleUiState(
                        storageFlavor = "github"
                    ).copy(
                        isUsageAccessSupported = true,
                        isUsageAccessGranted = false,
                        isUsageAccessTieBreakerEnabled = false
                    ),
                    callbacks = UiTestFixtures.noopCallbacks(),
                    onBack = {}
                )
            }
        }

        val offBounds = composeRule.onNodeWithText("OFF")
            .performScrollTo()
            .getUnclippedBoundsInRoot()
        val statusBounds = composeRule.onNodeWithText("PERMISSION NOT GRANTED", useUnmergedTree = true)
            .performScrollTo()
            .getUnclippedBoundsInRoot()
        val openBtnBounds = composeRule.onNodeWithText("OPEN SETTINGS")
            .performScrollTo()
            .getUnclippedBoundsInRoot()

        assertTrue(abs(offBounds.width.value - openBtnBounds.width.value) <= 2f)
        assertTrue(openBtnBounds.width.value > 150f)
        assertTrue(statusBounds.right <= openBtnBounds.left)
    }

    @Test
    @Config(qualifiers = "vi-w360dp-h800dp-xxhdpi")
    fun readingAppsView_sectionHeaderAndCountBadgeDoNotCollideOnNarrowVietnameseMobile() {
        val statuses = listOf(
            ReaderSourceStatus(
                sourceId = ReaderSourceIds.NEOREADER,
                displayName = "NeoReader",
                availability = ReaderSourceAvailability.READY,
                isEnabled = false
            ),
            ReaderSourceStatus(
                sourceId = ReaderSourceIds.KOREADER,
                displayName = "KOReader",
                availability = ReaderSourceAvailability.READY,
                isEnabled = false,
                defaultDataFolders = listOf("/storage/emulated/0/koreader")
            ),
            ReaderSourceStatus(
                sourceId = ReaderSourceIds.LIBRERA,
                displayName = "Librera",
                availability = ReaderSourceAvailability.READY,
                isEnabled = false,
                defaultDataFolders = listOf("/storage/emulated/0/Librera")
            )
        )

        composeRule.setContent {
            EinkTheme {
                Box(modifier = Modifier.width(360.dp).fillMaxHeight()) {
                    SettingsReadingAppsView(
                        state = UiTestFixtures.sampleUiState(
                            storageFlavor = "github"
                        ).copy(
                            readerSourceStatuses = statuses
                        ),
                        callbacks = UiTestFixtures.noopCallbacks(),
                        onBack = {}
                    )
                }
            }
        }

        val titleBounds = composeRule.onNodeWithText("TRÌNH ĐỌC ĐƯỢC HỖ TRỢ", useUnmergedTree = true)
            .getUnclippedBoundsInRoot()
        val badgeBounds = composeRule.onNodeWithText("0 / 3 ĐANG BẬT", useUnmergedTree = true)
            .getUnclippedBoundsInRoot()

        assertTrue(badgeBounds.left - titleBounds.right >= 16.dp)
        assertTrue(badgeBounds.bottom - badgeBounds.top <= 28.dp)
    }

    @Test
    fun booxSetupSubScreen_showsStatusSummaryOpensPowerAndShortcutsAndNavigatesBack() {
        composeRule.setContent {
            EinkTheme {
                SettingsScreen(
                    state = UiTestFixtures.sampleUiState(
                        isBatteryOptimizedWhitelisted = false,
                        isNaviBallSyncEnabled = false,
                        isQuickTileAdded = false
                    ),
                    callbacks = UiTestFixtures.noopCallbacks()
                )
            }
        }

        composeRule.onNodeWithText("Configure screensaver, power, and 1-tap sync shortcuts.")
            .performScrollTo()
            .assertIsDisplayed()

        composeRule.onNodeWithTag(UiTestTags.SETTINGS_BOOX_SETUP_ROW)
            .performScrollTo()
            .performClick()
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_BOOX_SETUP_VIEW).assertIsDisplayed()

        composeRule.onNodeWithText("POWER & SCREENSAVER").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("SCREENSAVER").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("BATTERY OPTIMIZATION").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("BOOX APP FREEZE").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("QUICK SHORTCUTS").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("CONTROL CENTER TILE").performScrollTo().assertIsDisplayed()

        composeRule.onNodeWithTag(UiTestTags.SETTINGS_SUBSCREEN_BACK).performClick()
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_BOOX_SETUP_VIEW).assertDoesNotExist()
    }

    @Test
    fun deviceDiagnosticsSubScreen_showsUpdatedActiveReaderStatusAndNavigatesBack() {
        var bookResult by mutableStateOf<BookQueryResult?>(
            BookQueryResult.Success(UiTestFixtures.sampleBook().copy(sourceId = ReaderSourceIds.KOREADER))
        )
        var statuses by mutableStateOf(
            listOf(
                ReaderSourceStatus(
                    sourceId = ReaderSourceIds.NEOREADER,
                    displayName = "NeoReader",
                    availability = ReaderSourceAvailability.READY,
                    isEnabled = true
                ),
                ReaderSourceStatus(
                    sourceId = ReaderSourceIds.KOREADER,
                    displayName = "KOReader",
                    availability = ReaderSourceAvailability.READY,
                    isEnabled = true
                )
            )
        )

        composeRule.setContent {
            EinkTheme {
                SettingsScreen(
                    state = UiTestFixtures.sampleUiState().copy(
                        bookResult = bookResult,
                        readerSourceStatuses = statuses
                    ),
                    callbacks = UiTestFixtures.noopCallbacks()
                )
            }
        }

        composeRule.onNodeWithTag(UiTestTags.SETTINGS_DIAGNOSTICS_ROW)
            .performScrollTo()
            .performClick()
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_DIAGNOSTICS_VIEW).assertIsDisplayed()

        composeRule.onNodeWithText("READER STATUS").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("KOReader").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("2 readers enabled").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("BOOK OPENED").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_DIAGNOSTICS_COPY_BTN)
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText("com.onyx.kreader").assertDoesNotExist()

        statuses = statuses.map { it.copy(isEnabled = false) }
        bookResult = BookQueryResult.EmptyLibrary(
            providerResolved = true,
            neoReaderInstalled = true,
            diagnosticNote = ""
        )
        composeRule.waitForIdle()

        composeRule.onNodeWithText("No readers enabled").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("DISABLED").performScrollTo().assertIsDisplayed()

        composeRule.onNodeWithTag(UiTestTags.SETTINGS_SUBSCREEN_BACK).performClick()
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_DIAGNOSTICS_VIEW).assertDoesNotExist()
    }

    @Test
    fun settingsHub_keepsBookFoldersInlineAndSideButtonsUnderAppearance() {
        composeRule.setContent {
            EinkTheme {
                SettingsScreen(
                    state = UiTestFixtures.sampleUiState(
                        storageFlavor = "play",
                        profile = UiTestFixtures.sampleProfile().copy(hasSideButtons = true)
                    ),
                    callbacks = UiTestFixtures.noopCallbacks()
                )
            }
        }

        composeRule.onNodeWithText("SYNC & READING").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_SAF_SECTION).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("BOOX INTEGRATION").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_BOOX_SETUP_ROW).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("APPEARANCE & CONTROLS").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_SIDE_BUTTONS_ROW).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("ABOUT & SUPPORT").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_DIAGNOSTICS_ROW).performScrollTo().assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w360dp-h780dp-xhdpi")
    fun mobileRatio_stacksSettingsActionButtonsAtBottomFullWidth() {
        composeRule.setContent {
            EinkTheme {
                SettingsScreen(
                    state = UiTestFixtures.sampleUiState(isAutoSyncEnabled = false),
                    callbacks = UiTestFixtures.noopCallbacks()
                )
            }
        }

        val rowBounds = composeRule.onNodeWithTag(UiTestTags.SETTINGS_AUTOSYNC_ROW)
            .getUnclippedBoundsInRoot()
        val descBounds = composeRule.onNodeWithText(
            "Auto-sync is off",
            substring = true,
            useUnmergedTree = true
        ).getUnclippedBoundsInRoot()
        val buttonBounds = composeRule.onNodeWithText("OFF")
            .getUnclippedBoundsInRoot()

        assertTrue(
            "Expected mobile OFF button ($buttonBounds) below description ($descBounds)",
            buttonBounds.top >= descBounds.bottom
        )
        assertTrue(
            "Expected mobile OFF button width (${buttonBounds.width}) to span row width (${rowBounds.width})",
            buttonBounds.width >= rowBounds.width - 36.dp
        )
    }

    @Test
    @Config(qualifiers = "w632dp-h840dp-xhdpi")
    fun wideRatio_keepsSettingsActionButtonsSideBySide() {
        composeRule.setContent {
            EinkTheme {
                SettingsScreen(
                    state = UiTestFixtures.sampleUiState(isAutoSyncEnabled = false),
                    callbacks = UiTestFixtures.noopCallbacks()
                )
            }
        }

        val titleBounds = composeRule.onNodeWithText("BACKGROUND AUTO-SYNC", useUnmergedTree = true)
            .getUnclippedBoundsInRoot()
        val buttonBounds = composeRule.onNodeWithText("OFF")
            .getUnclippedBoundsInRoot()

        assertTrue(
            "Expected wide OFF button ($buttonBounds) to the right of title ($titleBounds)",
            buttonBounds.left >= titleBounds.right
        )
    }

    @Test
    @Config(qualifiers = "w360dp-h780dp-xhdpi")
    fun mobileRatio_interfaceScaleBadgeFitsWithoutClipping() {
        var scale by mutableStateOf(1.0f)

        composeRule.setContent {
            EinkTheme(userUiScale = scale) {
                SettingsScreen(
                    state = UiTestFixtures.sampleUiState(appUiScale = scale),
                    callbacks = UiTestFixtures.noopCallbacks()
                )
            }
        }

        val defaultBadge = composeRule.onNodeWithText("DEFAULT")
            .performScrollTo()
        defaultBadge.assertIsDisplayed()
        val titleBounds = composeRule.onNodeWithText("INTERFACE SCALE")
            .getUnclippedBoundsInRoot()
        val badgeBounds = defaultBadge.getUnclippedBoundsInRoot()
        assertTrue(
            "Expected DEFAULT badge ($badgeBounds) not to overlap INTERFACE SCALE ($titleBounds)",
            badgeBounds.left >= titleBounds.right || badgeBounds.top >= titleBounds.bottom
        )

        scale = 0.9f
        composeRule.waitForIdle()
        composeRule.onNodeWithText("DEFAULT").assertDoesNotExist()
        composeRule.onNodeWithText("CUSTOM", substring = true).assertDoesNotExist()

        scale = 1.25f
        composeRule.waitForIdle()
        composeRule.onNodeWithText("DEFAULT").assertDoesNotExist()
        composeRule.onNodeWithText("CUSTOM", substring = true).assertDoesNotExist()
    }

    @Test
    fun resetToRootSignal_closesOpenSubScreenAndReturnsToMainSettings() {
        var resetSignal by mutableStateOf(0)

        composeRule.setContent {
            EinkTheme {
                SettingsScreen(
                    state = UiTestFixtures.sampleUiState(),
                    callbacks = UiTestFixtures.noopCallbacks(),
                    resetToRootSignal = resetSignal
                )
            }
        }

        // Open Boox Setup sub-screen, then reset via navbar signal
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_BOOX_SETUP_ROW)
            .performScrollTo()
            .performClick()
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_BOOX_SETUP_VIEW).assertIsDisplayed()

        resetSignal++
        composeRule.waitForIdle()

        composeRule.onNodeWithTag(UiTestTags.SETTINGS_BOOX_SETUP_VIEW).assertDoesNotExist()
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_AUTOSYNC_ROW).assertIsDisplayed()

        // Open Reading Apps sub-screen, then reset again
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_READING_APPS_ROW)
            .performScrollTo()
            .performClick()
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_READING_APPS_VIEW).assertIsDisplayed()

        resetSignal++
        composeRule.waitForIdle()

        composeRule.onNodeWithTag(UiTestTags.SETTINGS_READING_APPS_VIEW).assertDoesNotExist()
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_AUTOSYNC_ROW).assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w360dp-h780dp-xhdpi")
    fun feedbackModal_placesCopyButtonBelowDiagnosticsText() {
        composeRule.setContent {
            EinkTheme {
                SettingsScreen(
                    state = UiTestFixtures.sampleUiState(),
                    callbacks = UiTestFixtures.noopCallbacks()
                )
            }
        }

        composeRule.onNodeWithTag(UiTestTags.SETTINGS_DOC_FEEDBACK)
            .performScrollTo()
            .performClick()
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_MODAL_FRAME).assertIsDisplayed()

        val diagBounds = composeRule.onNodeWithText("App:", substring = true, useUnmergedTree = true)
            .getUnclippedBoundsInRoot()
        val copyBounds = composeRule.onNodeWithText("COPY")
            .getUnclippedBoundsInRoot()

        assertTrue(
            "Expected COPY button ($copyBounds) below diagnostics text ($diagBounds)",
            copyBounds.top >= diagBounds.bottom
        )
        assertTrue(
            "Expected COPY button width (${copyBounds.width}) to span card width",
            copyBounds.width > 180.dp
        )
    }

    @Test
    @Config(qualifiers = "vi-w632dp-h840dp-xhdpi")
    fun sideButtonsDropdown_wideVietnameseFitsLongestOptionWithoutTruncation() {
        composeRule.setContent {
            EinkTheme {
                SettingsScreen(
                    state = UiTestFixtures.sampleUiState(
                        profile = UiTestFixtures.sampleProfile().copy(hasSideButtons = true),
                        sideButtonAction = SideButtonAction.SYSTEM_VOLUME
                    ),
                    callbacks = UiTestFixtures.noopCallbacks()
                )
            }
        }

        composeRule.onNodeWithTag(UiTestTags.SETTINGS_SIDE_BUTTONS_TRIGGER)
            .performScrollTo()
            .performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText("ÂM LƯỢNG HỆ THỐNG").assertIsDisplayed()

        val volumeBounds = composeRule
            .onNodeWithTag(UiTestTags.settingsSideButtonsOption(SideButtonAction.SYSTEM_VOLUME.name))
            .getUnclippedBoundsInRoot()
        val scrollBounds = composeRule
            .onNodeWithTag(UiTestTags.settingsSideButtonsOption(SideButtonAction.SCROLL_PAGE.name))
            .getUnclippedBoundsInRoot()

        assertTrue(
            "Expected dropdown option width (${volumeBounds.width}) >= 196.dp",
            volumeBounds.width >= 196.dp
        )
        assertTrue(
            "Expected uniform dropdown option height >= 44.dp (got ${volumeBounds.height})",
            volumeBounds.height >= 44.dp
        )
        assertTrue(
            "Expected equal height between selected (${volumeBounds.height}) and unselected (${scrollBounds.height}) rows",
            abs(volumeBounds.height.value - scrollBounds.height.value) <= 1f
        )
    }

    @Test
    @Config(qualifiers = "vi-w632dp-h840dp-xhdpi")
    fun booxSetupSubScreen_wideVietnameseTileButtonFitsWithoutTruncation() {
        var tileAdded by mutableStateOf(false)

        composeRule.setContent {
            EinkTheme {
                SettingsScreen(
                    state = UiTestFixtures.sampleUiState(
                        isQuickTileAdded = tileAdded,
                        isNaviBallSyncEnabled = false
                    ),
                    callbacks = UiTestFixtures.noopCallbacks()
                )
            }
        }

        composeRule.onNodeWithTag(UiTestTags.SETTINGS_BOOX_SETUP_ROW)
            .performScrollTo()
            .performClick()
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_BOOX_SETUP_VIEW).assertIsDisplayed()

        val naviBallOffMatcher = hasText("TẮT") and hasAnyAncestor(hasTestTag(UiTestTags.SETTINGS_NAVIBALL_ROW))

        val addTileNode = composeRule.onNodeWithText("THÊM LỐI TẮT")
            .performScrollTo()
        addTileNode.assertIsDisplayed()
        val addTileBounds = addTileNode.getUnclippedBoundsInRoot()
        val offBounds = composeRule.onNode(naviBallOffMatcher)
            .performScrollTo()
            .getUnclippedBoundsInRoot()
        assertTrue(
            "Expected THÊM LỐI TẮT button (${addTileBounds.width}) > 116.dp",
            addTileBounds.width > 116.dp
        )
        assertTrue(
            "Expected TẮT button width (${offBounds.width}) to match THÊM LỐI TẮT (${addTileBounds.width})",
            abs(offBounds.width.value - addTileBounds.width.value) <= 1f
        )

        tileAdded = true
        composeRule.waitForIdle()

        val addedTileNode = composeRule.onNodeWithText("ĐÃ THÊM LỐI TẮT")
            .performScrollTo()
        addedTileNode.assertIsDisplayed()
        val addedTileBounds = addedTileNode.getUnclippedBoundsInRoot()
        val offBoundsAfter = composeRule.onNode(naviBallOffMatcher)
            .performScrollTo()
            .getUnclippedBoundsInRoot()
        assertTrue(
            "Expected ĐÃ THÊM LỐI TẮT button (${addedTileBounds.width}) > THÊM LỐI TẮT (${addTileBounds.width})",
            addedTileBounds.width > addTileBounds.width
        )
        assertTrue(
            "Expected ĐÃ THÊM LỐI TẮT button (${addedTileBounds.width}) <= 200.dp",
            addedTileBounds.width <= 200.dp
        )
        assertTrue(
            "Expected TẮT button width (${offBoundsAfter.width}) to match ĐÃ THÊM LỐI TẮT (${addedTileBounds.width})",
            abs(offBoundsAfter.width.value - addedTileBounds.width.value) <= 1f
        )
    }
}
