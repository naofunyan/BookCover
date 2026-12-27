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
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import com.naofunyan.bookcover.data.BookQueryResult
import com.naofunyan.bookcover.data.ReaderSourceAvailability
import com.naofunyan.bookcover.data.ReaderSourceIds
import com.naofunyan.bookcover.data.ReaderSourceStatus
import com.naofunyan.bookcover.preferences.RenderConfig
import com.naofunyan.bookcover.preferences.SideButtonAction
import com.naofunyan.bookcover.storage.SafGrantedFolder
import com.naofunyan.bookcover.ui.screens.SettingsReadingAppsView
import com.naofunyan.bookcover.ui.screens.SettingsScreen
import com.naofunyan.bookcover.ui.screens.UpdateReleaseModal
import com.naofunyan.bookcover.ui.screens.classifySafGrantedFolders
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
                        renderConfig = RenderConfig(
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

        val offBounds = composeRule.onNode(
            hasTestTag(UiTestTags.SETTINGS_INLINE_SWITCH) and
                hasAnyAncestor(hasTestTag(UiTestTags.SETTINGS_USAGE_ACCESS_ROW)),
            useUnmergedTree = true
        ).getUnclippedBoundsInRoot()
        val thumbBounds = composeRule.onNode(
            hasTestTag(UiTestTags.SETTINGS_INLINE_SWITCH_THUMB) and
                hasAnyAncestor(hasTestTag(UiTestTags.SETTINGS_USAGE_ACCESS_ROW)),
            useUnmergedTree = true
        ).assertIsDisplayed().getUnclippedBoundsInRoot()
        composeRule.onNode(
            hasTestTag(UiTestTags.SETTINGS_INLINE_SWITCH_THUMB_GRIP) and
                hasAnyAncestor(hasTestTag(UiTestTags.SETTINGS_USAGE_ACCESS_ROW)),
            useUnmergedTree = true
        ).assertIsDisplayed()
        val statusBounds = composeRule.onNodeWithText("PERMISSION NOT GRANTED", useUnmergedTree = true)
            .getUnclippedBoundsInRoot()
        val openBtnBounds = composeRule.onNodeWithText("OPEN SETTINGS")
            .getUnclippedBoundsInRoot()

        assertTrue(statusBounds.right <= openBtnBounds.left)
        assertTrue("Expected switch width (${offBounds.width}) in 116dp..160dp", offBounds.width in 116.dp..160.dp)
        assertTrue("Expected OPEN SETTINGS width (${openBtnBounds.width}) in 116dp..160dp", openBtnBounds.width in 116.dp..160.dp)
        assertTrue(
            "Expected switch width (${offBounds.width}) to match OPEN SETTINGS (${openBtnBounds.width})",
            abs(offBounds.width.value - openBtnBounds.width.value) <= 2f
        )
        assertTrue("Expected vertical grip thumb (${thumbBounds.width}x${thumbBounds.height})", thumbBounds.height > thumbBounds.width)
        assertTrue(
            "Expected switch right (${offBounds.right}) aligned with OPEN SETTINGS right (${openBtnBounds.right})",
            abs(offBounds.right.value - openBtnBounds.right.value) <= 2f
        )
    }

    @Test
    @Config(qualifiers = "w1280dp-h800dp-xxhdpi")
    fun readingAppsView_usageAccessCardKeepsCompactAlignedActionsOnTablet() {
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

        val offBounds = composeRule.onNode(
            hasTestTag(UiTestTags.SETTINGS_INLINE_SWITCH) and
                hasAnyAncestor(hasTestTag(UiTestTags.SETTINGS_USAGE_ACCESS_ROW)),
            useUnmergedTree = true
        ).performScrollTo().getUnclippedBoundsInRoot()
        val statusBounds = composeRule.onNodeWithText("PERMISSION NOT GRANTED", useUnmergedTree = true)
            .performScrollTo()
            .getUnclippedBoundsInRoot()
        val openBtnBounds = composeRule.onNodeWithText("OPEN SETTINGS")
            .performScrollTo()
            .getUnclippedBoundsInRoot()

        assertTrue("Expected switch width (${offBounds.width}) in 116dp..160dp", offBounds.width in 116.dp..160.dp)
        assertTrue("Expected OPEN SETTINGS width (${openBtnBounds.width}) in 116dp..160dp", openBtnBounds.width in 116.dp..160.dp)
        assertTrue(
            "Expected switch width (${offBounds.width}) to match OPEN SETTINGS width (${openBtnBounds.width})",
            abs(offBounds.width.value - openBtnBounds.width.value) <= 2f
        )
        assertTrue(
            "Expected switch right (${offBounds.right}) aligned with OPEN SETTINGS right (${openBtnBounds.right})",
            abs(offBounds.right.value - openBtnBounds.right.value) <= 2f
        )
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
    @Config(qualifiers = "w360dp-h800dp-xxhdpi")
    fun readingAppsView_narrowMobileAt125Percent_keepsReaderNamesAndNotInstalledBadgeSingleLine() {
        val statuses = listOf(
            ReaderSourceStatus(
                sourceId = ReaderSourceIds.NEOREADER,
                displayName = "NeoReader",
                availability = ReaderSourceAvailability.NOT_INSTALLED,
                isEnabled = true
            ),
            ReaderSourceStatus(
                sourceId = ReaderSourceIds.KOREADER,
                displayName = "KOReader",
                availability = ReaderSourceAvailability.NOT_INSTALLED,
                isEnabled = false,
                defaultDataFolders = listOf("/storage/emulated/0/koreader")
            )
        )

        composeRule.setContent {
            Box(modifier = Modifier.width(360.dp).fillMaxHeight()) {
                EinkTheme(userUiScale = 1.25f) {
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
        composeRule.waitForIdle()

        val neoBounds = composeRule.onNodeWithText("NeoReader", useUnmergedTree = true)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        val koBounds = composeRule.onNodeWithText("KOReader", useUnmergedTree = true)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        val badges = composeRule.onAllNodesWithText("NOT INSTALLED", useUnmergedTree = true)
            .fetchSemanticsNodes()
        assertEquals(2, badges.size)
        val badge0Bounds = composeRule.onAllNodesWithText("NOT INSTALLED", useUnmergedTree = true)[0]
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        val badge1Bounds = composeRule.onAllNodesWithText("NOT INSTALLED", useUnmergedTree = true)[1]
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()

        val switch0Bounds = composeRule.onAllNodesWithTag(UiTestTags.SETTINGS_INLINE_SWITCH, useUnmergedTree = true)[0]
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        val switch1Bounds = composeRule.onAllNodesWithTag(UiTestTags.SETTINGS_INLINE_SWITCH, useUnmergedTree = true)[1]
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()

        assertTrue("NeoReader should stay single-line ($neoBounds)", neoBounds.height <= 28.dp)
        assertTrue("KOReader should stay single-line ($koBounds)", koBounds.height <= 28.dp)
        assertTrue("NeoReader overlaps switch ($neoBounds vs $switch0Bounds)", neoBounds.right <= switch0Bounds.left)
        assertTrue("KOReader overlaps switch ($koBounds vs $switch1Bounds)", koBounds.right <= switch1Bounds.left)
        assertTrue("First NOT INSTALLED badge wrapped ($badge0Bounds)", badge0Bounds.height <= 28.dp)
        assertTrue("Second NOT INSTALLED badge wrapped ($badge1Bounds)", badge1Bounds.height <= 28.dp)
        assertTrue("First badge should sit below NeoReader ($badge0Bounds vs $neoBounds)", badge0Bounds.top >= neoBounds.bottom)
        assertTrue("Second badge should sit below KOReader ($badge1Bounds vs $koBounds)", badge1Bounds.top >= koBounds.bottom)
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
    fun readingAppsView_readestSetupRequiredShowsBadgeNoteAndChangeWithoutOpenButton() {
        var pickedSourceId: String? = null
        val statuses = listOf(
            ReaderSourceStatus(
                sourceId = ReaderSourceIds.NEOREADER,
                displayName = "NeoReader",
                availability = ReaderSourceAvailability.READY,
                isEnabled = true
            ),
            ReaderSourceStatus(
                sourceId = ReaderSourceIds.READEST,
                displayName = "Readest",
                availability = ReaderSourceAvailability.SETUP_REQUIRED,
                isEnabled = false,
                defaultDataFolders = listOf("/storage/emulated/0/Pictures")
            )
        )

        composeRule.setContent {
            EinkTheme {
                SettingsReadingAppsView(
                    state = UiTestFixtures.sampleUiState(storageFlavor = "github").copy(
                        readerSourceStatuses = statuses
                    ),
                    callbacks = UiTestFixtures.noopCallbacks().copy(
                        onPickReaderFolder = { id, _ -> pickedSourceId = id }
                    ),
                    onBack = {}
                )
            }
        }

        composeRule.onNodeWithText("SETUP NEEDED").assertIsDisplayed()
        composeRule.onNodeWithText(
            "In Readest: Main Menu → Advanced Settings → Save Book Cover, then open a book. BookCover detects it automatically (or tap CHANGE). Cover only, no reading progress."
        ).assertIsDisplayed()
        composeRule.onNodeWithText("CHANGE").performClick()
        assertEquals(ReaderSourceIds.READEST, pickedSourceId)
        composeRule.onNodeWithText("OPEN READEST").assertDoesNotExist()
    }

    @Test
    fun readingAppsView_readestShowsDetectedFolderPathAndSuggestsItOnChange() {
        var suggestedPath: String? = null
        val statuses = listOf(
            ReaderSourceStatus(
                sourceId = ReaderSourceIds.READEST,
                displayName = "Readest",
                availability = ReaderSourceAvailability.READY,
                isEnabled = true,
                defaultDataFolders = listOf("/storage/emulated/0/Pictures"),
                detectedFolderPath = "/storage/4A21-0000/Books/Manga"
            )
        )

        composeRule.setContent {
            EinkTheme {
                SettingsReadingAppsView(
                    state = UiTestFixtures.sampleUiState(storageFlavor = "play").copy(
                        readerSourceStatuses = statuses
                    ),
                    callbacks = UiTestFixtures.noopCallbacks().copy(
                        onPickReaderFolder = { _, path -> suggestedPath = path }
                    ),
                    onBack = {}
                )
            }
        }

        composeRule.onNodeWithText("DATA FOLDER").assertIsDisplayed()
        composeRule.onNodeWithText("/storage/4A21-0000/Books/Manga").assertIsDisplayed()
        composeRule.onNodeWithText("CHANGE").performClick()
        assertEquals("/storage/4A21-0000/Books/Manga", suggestedPath)
    }

    @Test
    fun readingAppsView_playReadestSetupRequiredShowsAutoDetectLabelAndPlayCopy() {
        val statuses = listOf(
            ReaderSourceStatus(
                sourceId = ReaderSourceIds.READEST,
                displayName = "Readest",
                availability = ReaderSourceAvailability.SETUP_REQUIRED,
                isEnabled = false,
                defaultDataFolders = listOf("/storage/emulated/0/Pictures")
            )
        )

        composeRule.setContent {
            EinkTheme {
                SettingsReadingAppsView(
                    state = UiTestFixtures.sampleUiState(storageFlavor = "play").copy(
                        readerSourceStatuses = statuses
                    ),
                    callbacks = UiTestFixtures.noopCallbacks(),
                    onBack = {}
                )
            }
        }

        composeRule.onNodeWithText("Auto-detect (Granted folders)").assertIsDisplayed()
        composeRule.onNodeWithText(
            "In Readest: Main Menu → Advanced Settings → Save Book Cover, then open a book. Save covers in an allowed folder to auto-detect, or tap CHANGE to pick another. Cover only, no reading progress."
        ).assertIsDisplayed()
    }

    @Test
    fun readingAppsView_playReadestFolderMissingShowsGrantFolderButtonAndNotGrantedCopy() {
        var pickedSourceId: String? = null
        var pickedSuggestedPath: String? = null
        val statuses = listOf(
            ReaderSourceStatus(
                sourceId = ReaderSourceIds.READEST,
                displayName = "Readest",
                availability = ReaderSourceAvailability.FOLDER_ACCESS_MISSING,
                isEnabled = false,
                defaultDataFolders = listOf("/storage/emulated/0/Pictures")
            )
        )

        composeRule.setContent {
            EinkTheme {
                SettingsReadingAppsView(
                    state = UiTestFixtures.sampleUiState(storageFlavor = "play").copy(
                        readerSourceStatuses = statuses
                    ),
                    callbacks = UiTestFixtures.noopCallbacks().copy(
                        onPickReaderFolder = { id, path ->
                            pickedSourceId = id
                            pickedSuggestedPath = path
                        }
                    ),
                    onBack = {}
                )
            }
        }

        composeRule.onNodeWithText("FOLDER NEEDED").assertIsDisplayed()
        composeRule.onNodeWithText("Not granted yet").assertIsDisplayed()
        composeRule.onNodeWithText(
            "In Readest: Main Menu → Advanced Settings → Save Book Cover, then open a book. Tap GRANT FOLDER to select where Readest saves covers (e.g., Pictures), or save them in an allowed book folder. Cover only, no reading progress."
        ).assertIsDisplayed()
        composeRule.onNodeWithText("CHANGE").assertDoesNotExist()
        composeRule.onNodeWithText("GRANT FOLDER").performClick()
        assertEquals(ReaderSourceIds.READEST, pickedSourceId)
        assertEquals("/storage/emulated/0/Pictures", pickedSuggestedPath)
    }

    @Test
    @Config(qualifiers = "w600dp-h1000dp-xxhdpi")
    fun readingAppsView_fourReadersRenderBalancedTwoByTwoGridOnWideScreen() {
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
                isEnabled = false,
                defaultDataFolders = listOf("/storage/emulated/0/koreader")
            ),
            ReaderSourceStatus(
                sourceId = ReaderSourceIds.LIBRERA,
                displayName = "Librera",
                availability = ReaderSourceAvailability.READY,
                isEnabled = false,
                defaultDataFolders = listOf("/storage/emulated/0/Librera")
            ),
            ReaderSourceStatus(
                sourceId = ReaderSourceIds.READEST,
                displayName = "Readest",
                availability = ReaderSourceAvailability.READY,
                isEnabled = false,
                defaultDataFolders = listOf("/storage/emulated/0/Pictures")
            )
        )

        composeRule.setContent {
            EinkTheme {
                SettingsReadingAppsView(
                    state = UiTestFixtures.sampleUiState(storageFlavor = "play").copy(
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
        val readestBounds = composeRule.onNodeWithText("Readest", useUnmergedTree = true).getBoundsInRoot()

        assertTrue("KOReader should sit to the right of NeoReader", koBounds.left > neoBounds.right)
        assertTrue("NeoReader and KOReader should share row 1", abs((neoBounds.top - koBounds.top).value) < 4f)
        assertTrue("Readest should sit to the right of Librera", readestBounds.left > libreraBounds.right)
        assertTrue("Librera and Readest should share row 2", abs((libreraBounds.top - readestBounds.top).value) < 4f)
    }

    @Test
    fun readingAppsView_readestReadyEnabledOmitsSetupInstructions() {
        val statuses = listOf(
            ReaderSourceStatus(
                sourceId = ReaderSourceIds.READEST,
                displayName = "Readest",
                availability = ReaderSourceAvailability.READY,
                isEnabled = true,
                defaultDataFolders = listOf("/storage/emulated/0/Pictures")
            )
        )

        composeRule.setContent {
            EinkTheme {
                SettingsReadingAppsView(
                    state = UiTestFixtures.sampleUiState(storageFlavor = "github").copy(
                        readerSourceStatuses = statuses
                    ),
                    callbacks = UiTestFixtures.noopCallbacks(),
                    onBack = {}
                )
            }
        }

        composeRule.onNodeWithText("Cover only - Readest doesn't export titles or reading progress.").assertIsDisplayed()
        composeRule.onNodeWithText("In Readest:", substring = true).assertDoesNotExist()
    }

    @Test
    fun settingsHub_showsFolderAccessEntryAndSideButtonsUnderAppearance() {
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

        val titleBounds = composeRule.onNodeWithText("BACKGROUND AUTO-SYNC", useUnmergedTree = true)
            .getUnclippedBoundsInRoot()
        val descBounds = composeRule.onNodeWithText(
            "Auto-sync is off",
            substring = true,
            useUnmergedTree = true
        ).getUnclippedBoundsInRoot()
        val offSwitchBounds = composeRule.onNode(
            hasTestTag(UiTestTags.SETTINGS_INLINE_SWITCH_THUMB) and
                hasAnyAncestor(hasTestTag(UiTestTags.SETTINGS_AUTOSYNC_ROW)),
            useUnmergedTree = true
        ).assertIsDisplayed().getUnclippedBoundsInRoot()
        val offLabelBounds = composeRule.onNode(
            hasText("OFF") and hasAnyAncestor(hasTestTag(UiTestTags.SETTINGS_AUTOSYNC_ROW)),
            useUnmergedTree = true
        ).assertIsDisplayed().getUnclippedBoundsInRoot()
        composeRule.onNode(
            hasTestTag(UiTestTags.SETTINGS_INLINE_SWITCH_THUMB_GRIP) and
                hasAnyAncestor(hasTestTag(UiTestTags.SETTINGS_AUTOSYNC_ROW)),
            useUnmergedTree = true
        ).assertIsDisplayed()

        assertTrue(
            "Expected compact inline switch beside title (thumb=${offSwitchBounds.left}, titleRight=${titleBounds.right})",
            offSwitchBounds.left >= titleBounds.right
        )
        assertTrue(
            "Expected compact inline switch above description (labelBottom=${offLabelBounds.bottom}, descTop=${descBounds.top})",
            offLabelBounds.bottom <= descBounds.top + 4.dp
        )
        assertTrue(
            "Expected vertical grip thumb (${offSwitchBounds.width}x${offSwitchBounds.height})",
            offSwitchBounds.height > offSwitchBounds.width
        )

        val readingRowBounds = composeRule.onNodeWithTag(UiTestTags.SETTINGS_READING_APPS_ROW)
            .performScrollTo()
            .getUnclippedBoundsInRoot()
        val readingDescBounds = composeRule.onNodeWithText(
            "Choose which reading apps",
            substring = true,
            useUnmergedTree = true
        ).getUnclippedBoundsInRoot()
        val openButtonBounds = composeRule.onNode(
            hasText("OPEN") and hasAnyAncestor(hasTestTag(UiTestTags.SETTINGS_READING_APPS_ROW))
        ).getUnclippedBoundsInRoot()

        assertTrue(
            "Expected mobile OPEN button ($openButtonBounds) below description ($readingDescBounds)",
            openButtonBounds.top >= readingDescBounds.bottom
        )
        assertTrue(
            "Expected mobile OPEN button width (${openButtonBounds.width}) to span row width (${readingRowBounds.width})",
            openButtonBounds.width >= readingRowBounds.width - 36.dp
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
        val switchBounds = composeRule.onNode(
            hasTestTag(UiTestTags.SETTINGS_INLINE_SWITCH) and
                hasAnyAncestor(hasTestTag(UiTestTags.SETTINGS_AUTOSYNC_ROW)),
            useUnmergedTree = true
        ).getUnclippedBoundsInRoot()
        val openBounds = composeRule.onNode(
            hasText("OPEN") and hasAnyAncestor(hasTestTag(UiTestTags.SETTINGS_READING_APPS_ROW))
        ).getUnclippedBoundsInRoot()

        assertTrue(
            "Expected wide OFF switch ($switchBounds) to the right of title ($titleBounds)",
            switchBounds.left >= titleBounds.right
        )
        assertTrue(
            "Expected wide OFF switch width (${switchBounds.width}) to match OPEN button width (${openBounds.width})",
            abs(switchBounds.width.value - openBounds.width.value) <= 1f
        )
        assertTrue(
            "Expected wide OFF switch right (${switchBounds.right}) aligned with OPEN button right (${openBounds.right})",
            abs(switchBounds.right.value - openBounds.right.value) <= 1f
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

        // Open nested Excluded Folders sub-screen inside Privacy & Exclusions, then reset to root
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_PRIVACY_EXCLUSIONS_ROW)
            .performScrollTo()
            .performClick()
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_PRIVACY_EXCLUSIONS_VIEW).assertIsDisplayed()
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_PRIVACY_FOLDERS_ROW)
            .performScrollTo()
            .performClick()
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_PRIVACY_FOLDERS_VIEW).assertIsDisplayed()

        resetSignal++
        composeRule.waitForIdle()

        composeRule.onNodeWithTag(UiTestTags.SETTINGS_PRIVACY_FOLDERS_VIEW).assertDoesNotExist()
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_PRIVACY_EXCLUSIONS_VIEW).assertDoesNotExist()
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
        val naviBallSwitchMatcher = hasTestTag(UiTestTags.SETTINGS_INLINE_SWITCH) and
            hasAnyAncestor(hasTestTag(UiTestTags.SETTINGS_NAVIBALL_ROW))

        val addTileNode = composeRule.onAllNodes(hasText("THÊM LỐI TẮT"))[0]
            .performScrollTo()
        addTileNode.assertIsDisplayed()
        val addTileBounds = addTileNode.getUnclippedBoundsInRoot()
        val privacyTileBounds = composeRule.onAllNodes(hasText("THÊM LỐI TẮT"))[1]
            .performScrollTo()
            .getUnclippedBoundsInRoot()
        composeRule.onNode(naviBallOffMatcher, useUnmergedTree = true)
            .performScrollTo()
            .assertIsDisplayed()
        val offBounds = composeRule.onNode(naviBallSwitchMatcher, useUnmergedTree = true)
            .performScrollTo()
            .getUnclippedBoundsInRoot()
        val naviThumbBounds = composeRule.onNode(
            hasTestTag(UiTestTags.SETTINGS_INLINE_SWITCH_THUMB) and
                hasAnyAncestor(hasTestTag(UiTestTags.SETTINGS_NAVIBALL_ROW)),
            useUnmergedTree = true
        ).assertIsDisplayed().getUnclippedBoundsInRoot()
        composeRule.onNode(
            hasTestTag(UiTestTags.SETTINGS_INLINE_SWITCH_THUMB_GRIP) and
                hasAnyAncestor(hasTestTag(UiTestTags.SETTINGS_NAVIBALL_ROW)),
            useUnmergedTree = true
        ).assertIsDisplayed()
        assertTrue(
            "Expected THÊM LỐI TẮT button (${addTileBounds.width}) > 116.dp",
            addTileBounds.width > 116.dp
        )
        assertTrue(
            "Expected Privacy Tile button width (${privacyTileBounds.width}) to match Quick Tile (${addTileBounds.width})",
            abs(privacyTileBounds.width.value - addTileBounds.width.value) <= 1f
        )
        assertTrue(
            "Expected TẮT inline switch width (${offBounds.width}) to match THÊM LỐI TẮT (${addTileBounds.width})",
            abs(offBounds.width.value - addTileBounds.width.value) <= 1f
        )
        assertTrue(
            "Expected vertical grip thumb (${naviThumbBounds.width}x${naviThumbBounds.height})",
            naviThumbBounds.height > naviThumbBounds.width
        )

        tileAdded = true
        composeRule.waitForIdle()

        val addedTileNode = composeRule.onNodeWithText("ĐÃ THÊM LỐI TẮT")
            .performScrollTo()
        addedTileNode.assertIsDisplayed()
        val addedTileBounds = addedTileNode.getUnclippedBoundsInRoot()
        val offBoundsAfter = composeRule.onNode(naviBallSwitchMatcher, useUnmergedTree = true)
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
            "Expected TẮT inline switch width (${offBoundsAfter.width}) to match ĐÃ THÊM LỐI TẮT (${addedTileBounds.width})",
            abs(offBoundsAfter.width.value - addedTileBounds.width.value) <= 1f
        )
    }

    @Test
    fun privacyExclusionsRow_opensSubScreenAndFiresRuleCallbacks() {
        var hideBannerToggled: Boolean? = null
        var selectedBehavior: com.naofunyan.bookcover.preferences.HiddenBookBehavior? = null
        var toggledFormat: com.naofunyan.bookcover.preferences.IgnoredFormatGroup? = null
        var pickFolderClicked = false
        var addedFolder: String? = null
        var removedFolder: String? = null
        var pickBookClicked = false
        var pruneMissingBooksCalled = false
        var hiddenBookTriple: Triple<String, String, String>? = null
        var unhiddenPair: Pair<String, String>? = null

        val exclusions = com.naofunyan.bookcover.preferences.PrivacyExclusionsConfig(
            hiddenBookBehavior = com.naofunyan.bookcover.preferences.HiddenBookBehavior.PRIVACY_COVER,
            ignoredFormats = setOf(com.naofunyan.bookcover.preferences.IgnoredFormatGroup.PDF),
            ignoredFolders = listOf("/storage/emulated/0/Work"),
            hiddenBooks = listOf(
                com.naofunyan.bookcover.preferences.HiddenBookEntry(
                    uuid = "hidden-uuid-1",
                    title = "Private Diary",
                    normalizedPath = "/storage/emulated/0/Books/Private Diary.epub"
                )
            )
        )

        composeRule.setContent {
            EinkTheme {
                SettingsScreen(
                    state = UiTestFixtures.sampleUiState(
                        renderConfig = RenderConfig(privacyExclusions = exclusions)
                    ),
                    callbacks = UiTestFixtures.noopCallbacks().copy(
                        onToggleHideReadingBannerInPrivacyMode = { hideBannerToggled = it },
                        onHiddenBookBehaviorChange = { selectedBehavior = it },
                        onToggleIgnoredFormat = { toggledFormat = it },
                        onPickIgnoredFolder = { pickFolderClicked = true },
                        onAddIgnoredFolder = { addedFolder = it },
                        onRemoveIgnoredFolder = { removedFolder = it },
                        onPickHiddenBook = { pickBookClicked = true },
                        onHideBook = { uuid, title, path -> hiddenBookTriple = Triple(uuid, title, path) },
                        onUnhideBook = { uuid, path -> unhiddenPair = uuid to path },
                        onPruneMissingHiddenBooks = { pruneMissingBooksCalled = true }
                    )
                )
            }
        }

        // Open Privacy & Exclusions sub-screen from Sync & Reading
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_PRIVACY_EXCLUSIONS_ROW)
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_PRIVACY_EXCLUSIONS_ROW)
            .performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag(UiTestTags.SETTINGS_PRIVACY_EXCLUSIONS_VIEW).assertIsDisplayed()

        // Privacy Mode reading banner toggle
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_PRIVACY_HIDE_READING_BANNER_ROW)
            .performScrollTo()
            .assertIsDisplayed()
            .performClick()
        assertEquals(true, hideBannerToggled)

        // Renamed exclusion behavior header
        composeRule.onNodeWithText("WHEN A BOOK IS EXCLUDED")
            .performScrollTo()
            .assertIsDisplayed()

        // Behavior dropdown toggle
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_PRIVACY_BEHAVIOR_TRIGGER)
            .performScrollTo()
            .performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_PRIVACY_BEHAVIOR_KEEP_PREVIOUS)
            .assertIsDisplayed()
            .performClick()
        assertEquals(
            com.naofunyan.bookcover.preferences.HiddenBookBehavior.KEEP_PREVIOUS_COVER,
            selectedBehavior
        )

        // Synchronized "exclude" headers
        composeRule.onNodeWithText("EXCLUDE BY FORMAT")
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText("EXCLUDED FOLDERS")
            .performScrollTo()
            .assertIsDisplayed()

        // Format chip toggles (including split MOBI and AZW)
        composeRule.onNodeWithTag("${UiTestTags.SETTINGS_PRIVACY_FORMAT_PREFIX}CBZ_ZIP")
            .performScrollTo()
            .performClick()
        assertEquals(com.naofunyan.bookcover.preferences.IgnoredFormatGroup.CBZ_ZIP, toggledFormat)

        composeRule.onNodeWithTag("${UiTestTags.SETTINGS_PRIVACY_FORMAT_PREFIX}MOBI")
            .performScrollTo()
            .performClick()
        assertEquals(com.naofunyan.bookcover.preferences.IgnoredFormatGroup.MOBI, toggledFormat)

        composeRule.onNodeWithTag("${UiTestTags.SETTINGS_PRIVACY_FORMAT_PREFIX}AZW")
            .performScrollTo()
            .performClick()
        assertEquals(com.naofunyan.bookcover.preferences.IgnoredFormatGroup.AZW, toggledFormat)

        // Navigation rows are shown instead of inline folder/book items
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_PRIVACY_ADD_FOLDER_BUTTON).assertDoesNotExist()
        composeRule.onNodeWithText("Private Diary").assertDoesNotExist()
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_PRIVACY_FOLDERS_ROW)
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText("Excluded folders: 1 (includes subfolders).")
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_PRIVACY_BOOKS_ROW)
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText("Hidden books: 1")
            .performScrollTo()
            .assertIsDisplayed()

        // Open Excluded Folders sub-screen
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_PRIVACY_FOLDERS_ROW)
            .performScrollTo()
            .performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_PRIVACY_FOLDERS_VIEW).assertIsDisplayed()
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_PRIVACY_EXCLUSIONS_VIEW).assertDoesNotExist()
        composeRule.onNodeWithText("EXCLUDED LIST (1)")
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText("Current book: Dune", useUnmergedTree = true)
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onAllNodes(hasText("Root folder - Includes all subfolders"))[0]
            .performScrollTo()
            .assertIsDisplayed()

        // Add folder & exclude current book's folder
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_PRIVACY_ADD_FOLDER_BUTTON)
            .performScrollTo()
            .performClick()
        assertTrue(pickFolderClicked)

        composeRule.onNodeWithTag(UiTestTags.SETTINGS_PRIVACY_IGNORE_CURRENT_FOLDER_BUTTON)
            .performScrollTo()
            .performClick()
        assertEquals("/storage/emulated/0/Books", addedFolder)

        // Remove saved folder
        composeRule.onNodeWithText("REMOVE")
            .performScrollTo()
            .performClick()
        assertEquals("/storage/emulated/0/Work", removedFolder)

        // Back to Privacy & Exclusions
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_SUBSCREEN_BACK).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_PRIVACY_FOLDERS_VIEW).assertDoesNotExist()
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_PRIVACY_EXCLUSIONS_VIEW).assertIsDisplayed()

        // Open Hidden Books sub-screen
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_PRIVACY_BOOKS_ROW)
            .performScrollTo()
            .performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_PRIVACY_BOOKS_VIEW).assertIsDisplayed()
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_PRIVACY_EXCLUSIONS_VIEW).assertDoesNotExist()
        composeRule.onNodeWithText("HIDDEN LIST (1)")
            .performScrollTo()
            .assertIsDisplayed()
        assertTrue(pruneMissingBooksCalled)

        // Manual + ADD BOOK button matches Excluded Folders
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_PRIVACY_ADD_BOOK_BUTTON)
            .performScrollTo()
            .assertIsDisplayed()
            .performClick()
        assertTrue(pickBookClicked)

        // Hide current book & unhide saved book
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_PRIVACY_HIDE_CURRENT_BOOK_BUTTON)
            .performScrollTo()
            .performClick()
        assertEquals(
            Triple("book-uuid-1", "Dune", "/storage/emulated/0/Books/Dune.epub"),
            hiddenBookTriple
        )

        composeRule.onNodeWithText("Private Diary")
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText("UNHIDE")
            .performScrollTo()
            .performClick()
        assertEquals(
            "hidden-uuid-1" to "/storage/emulated/0/Books/Private Diary.epub",
            unhiddenPair
        )

        // Back to Privacy & Exclusions, then back to root SettingsScreen
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_SUBSCREEN_BACK).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_PRIVACY_BOOKS_VIEW).assertDoesNotExist()
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_PRIVACY_EXCLUSIONS_VIEW).assertIsDisplayed()

        composeRule.onNodeWithTag(UiTestTags.SETTINGS_SUBSCREEN_BACK).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_PRIVACY_EXCLUSIONS_VIEW).assertDoesNotExist()
    }

    @Test
    fun privacySubScreens_showDashedEmptyStatesWhenNoTargetsSaved() {
        composeRule.setContent {
            EinkTheme {
                SettingsScreen(
                    state = UiTestFixtures.sampleUiState(
                        renderConfig = RenderConfig(
                            privacyExclusions = com.naofunyan.bookcover.preferences.PrivacyExclusionsConfig()
                        )
                    ),
                    callbacks = UiTestFixtures.noopCallbacks()
                )
            }
        }

        composeRule.onNodeWithTag(UiTestTags.SETTINGS_PRIVACY_EXCLUSIONS_ROW)
            .performScrollTo()
            .performClick()
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_PRIVACY_EXCLUSIONS_VIEW).assertIsDisplayed()

        composeRule.onNodeWithTag(UiTestTags.SETTINGS_PRIVACY_FOLDERS_ROW)
            .performScrollTo()
            .performClick()
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_PRIVACY_FOLDERS_VIEW).assertIsDisplayed()
        composeRule.onNodeWithText("EXCLUDED LIST (0)")
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText("No excluded folders yet")
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText("Add a folder to hide its book covers from your screensaver.")
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_PRIVACY_FOLDERS_SEARCH_INPUT)
            .assertDoesNotExist()
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_PRIVACY_FOLDERS_SORT_TRIGGER)
            .assertDoesNotExist()
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_PRIVACY_FOLDERS_REMOVE_ALL_BUTTON)
            .assertDoesNotExist()
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_PRIVACY_FOLDERS_PAGE_NEXT)
            .assertDoesNotExist()

        composeRule.onNodeWithTag(UiTestTags.SETTINGS_SUBSCREEN_BACK).performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag(UiTestTags.SETTINGS_PRIVACY_BOOKS_ROW)
            .performScrollTo()
            .performClick()
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_PRIVACY_BOOKS_VIEW).assertIsDisplayed()
        composeRule.onNodeWithText("HIDDEN LIST (0)")
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText("No hidden books yet")
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText("Hide the current book or add a file to keep its cover off your screensaver.")
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_PRIVACY_PRUNED_BOOKS_BANNER)
            .assertDoesNotExist()
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_PRIVACY_BOOKS_SEARCH_INPUT)
            .assertDoesNotExist()
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_PRIVACY_BOOKS_SORT_TRIGGER)
            .assertDoesNotExist()
    }

    @Test
    fun hiddenBooksSubScreen_searchAndSortFiltersAndReordersList() {
        val selectedOrders = mutableListOf<com.naofunyan.bookcover.preferences.HiddenBooksSortOrder>()
        val hiddenBooks = listOf(
            com.naofunyan.bookcover.preferences.HiddenBookEntry(
                uuid = "book-3",
                title = "Zebra Tale",
                addedAtMillis = 3_000L
            ),
            com.naofunyan.bookcover.preferences.HiddenBookEntry(
                uuid = "book-1",
                title = "Alpha Guide",
                addedAtMillis = 1_000L
            ),
            com.naofunyan.bookcover.preferences.HiddenBookEntry(
                uuid = "book-2",
                title = "Middle Story",
                addedAtMillis = 2_000L
            )
        )
        composeRule.setContent {
            EinkTheme {
                SettingsScreen(
                    state = UiTestFixtures.sampleUiState(
                        renderConfig = RenderConfig(
                            privacyExclusions = com.naofunyan.bookcover.preferences.PrivacyExclusionsConfig(
                                hiddenBooks = hiddenBooks
                            )
                        )
                    ),
                    callbacks = UiTestFixtures.noopCallbacks().copy(
                        onHiddenBooksSortOrderChange = { selectedOrders.add(it) }
                    )
                )
            }
        }

        composeRule.onNodeWithTag(UiTestTags.SETTINGS_PRIVACY_EXCLUSIONS_ROW)
            .performScrollTo()
            .performClick()
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_PRIVACY_BOOKS_ROW)
            .performScrollTo()
            .performClick()
        composeRule.waitForIdle()

        // Default NEWEST order: Zebra (3000) < Middle (2000) < Alpha (1000)
        fun assertOrder(first: String, second: String, third: String) {
            val top1 = composeRule.onNodeWithText(first).performScrollTo().getBoundsInRoot().top
            val top2 = composeRule.onNodeWithText(second).performScrollTo().getBoundsInRoot().top
            val top3 = composeRule.onNodeWithText(third).performScrollTo().getBoundsInRoot().top
            assertTrue("Expected $first ($top1) above $second ($top2)", top1 < top2)
            assertTrue("Expected $second ($top2) above $third ($top3)", top2 < top3)
        }
        assertOrder("Zebra Tale", "Middle Story", "Alpha Guide")
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_PRIVACY_BOOKS_PAGE_NEXT)
            .assertDoesNotExist()
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_PRIVACY_BOOKS_UNHIDE_ALL_BUTTON)
            .performScrollTo()
            .assertIsDisplayed()

        // Switch to OLDEST
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_PRIVACY_BOOKS_SORT_TRIGGER)
            .performScrollTo()
            .performClick()
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_PRIVACY_BOOKS_SORT_OLDEST)
            .assertIsDisplayed()
            .performClick()
        composeRule.waitForIdle()
        assertEquals(
            com.naofunyan.bookcover.preferences.HiddenBooksSortOrder.OLDEST,
            selectedOrders.last()
        )
        assertOrder("Alpha Guide", "Middle Story", "Zebra Tale")

        // Switch to TITLE_ASC (A-Z)
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_PRIVACY_BOOKS_SORT_TRIGGER)
            .performScrollTo()
            .performClick()
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_PRIVACY_BOOKS_SORT_TITLE_ASC)
            .assertIsDisplayed()
            .performClick()
        composeRule.waitForIdle()
        assertEquals(
            com.naofunyan.bookcover.preferences.HiddenBooksSortOrder.TITLE_ASC,
            selectedOrders.last()
        )
        assertOrder("Alpha Guide", "Middle Story", "Zebra Tale")

        // Switch to TITLE_DESC (Z-A)
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_PRIVACY_BOOKS_SORT_TRIGGER)
            .performScrollTo()
            .performClick()
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_PRIVACY_BOOKS_SORT_TITLE_DESC)
            .assertIsDisplayed()
            .performClick()
        composeRule.waitForIdle()
        assertEquals(
            com.naofunyan.bookcover.preferences.HiddenBooksSortOrder.TITLE_DESC,
            selectedOrders.last()
        )
        assertOrder("Zebra Tale", "Middle Story", "Alpha Guide")
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_PRIVACY_BOOKS_PAGE_NEXT)
            .assertDoesNotExist()
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_PRIVACY_BOOKS_UNHIDE_ALL_BUTTON)
            .performScrollTo()
            .assertIsDisplayed()

        // Filter by substring "middle"
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_PRIVACY_BOOKS_SEARCH_INPUT)
            .performScrollTo()
            .performTextInput("middle")
        composeRule.waitForIdle()
        composeRule.onNodeWithText("HIDDEN LIST (1)")
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText("Middle Story").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Alpha Guide").assertDoesNotExist()
        composeRule.onNodeWithText("Zebra Tale").assertDoesNotExist()
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_PRIVACY_BOOKS_UNHIDE_ALL_BUTTON)
            .assertDoesNotExist()

        // Clear via inline X button
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_PRIVACY_BOOKS_SEARCH_CLEAR)
            .performScrollTo()
            .performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("HIDDEN LIST (3)")
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText("Alpha Guide").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Zebra Tale").performScrollTo().assertIsDisplayed()

        // Non-matching search shows empty state & clear CTA
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_PRIVACY_BOOKS_SEARCH_INPUT)
            .performScrollTo()
            .performTextInput("nonexistent")
        composeRule.waitForIdle()
        composeRule.onNodeWithText("HIDDEN LIST (0)")
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText("No matching books")
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_PRIVACY_BOOKS_CLEAR_SEARCH_BUTTON)
            .performScrollTo()
            .performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("HIDDEN LIST (3)")
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText("Middle Story").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun hiddenBooksSubScreen_paginatesLongListAndConfirmsUnhideAll() {
        var unhideAllCalled = false
        val hiddenBooks = (1..6).map { i ->
            com.naofunyan.bookcover.preferences.HiddenBookEntry(
                uuid = "book-$i",
                title = "Book %02d".format(i),
                addedAtMillis = (7 - i) * 1_000L
            )
        }
        composeRule.setContent {
            EinkTheme {
                SettingsScreen(
                    state = UiTestFixtures.sampleUiState(
                        renderConfig = RenderConfig(
                            privacyExclusions = com.naofunyan.bookcover.preferences.PrivacyExclusionsConfig(
                                hiddenBooks = hiddenBooks
                            )
                        )
                    ),
                    callbacks = UiTestFixtures.noopCallbacks().copy(
                        onUnhideAllBooks = { unhideAllCalled = true }
                    )
                )
            }
        }

        composeRule.onNodeWithTag(UiTestTags.SETTINGS_PRIVACY_EXCLUSIONS_ROW)
            .performScrollTo()
            .performClick()
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_PRIVACY_BOOKS_ROW)
            .performScrollTo()
            .performClick()
        composeRule.waitForIdle()

        // Page 1 shows Book 01..Book 05
        composeRule.onNodeWithText("Book 01").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Book 05").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Book 06").assertDoesNotExist()
        val pagerTopPage1 = composeRule.onNodeWithTag(UiTestTags.SETTINGS_PRIVACY_BOOKS_PAGE_NEXT)
            .performScrollTo()
            .assertIsDisplayed()
            .getBoundsInRoot()
            .top
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_PRIVACY_BOOKS_PAGE_INDICATOR)
            .assertIsDisplayed()
        composeRule.onNodeWithText("1 / 2", substring = true)
            .assertIsDisplayed()

        // Next page -> Book 06, pagination bar stays vertically locked
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_PRIVACY_BOOKS_PAGE_NEXT)
            .performClick()
        composeRule.waitForIdle()
        val pagerTopPage2 = composeRule.onNodeWithTag(UiTestTags.SETTINGS_PRIVACY_BOOKS_PAGE_NEXT)
            .assertIsDisplayed()
            .getBoundsInRoot()
            .top
        assertTrue(
            "Expected pagination bar top to stay stable (page1=$pagerTopPage1, page2=$pagerTopPage2)",
            abs((pagerTopPage1 - pagerTopPage2).value) < 1f
        )
        composeRule.onNodeWithText("2 / 2", substring = true)
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText("Book 06").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Book 01").assertDoesNotExist()

        // Prev page -> back to Book 01
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_PRIVACY_BOOKS_PAGE_PREV)
            .performScrollTo()
            .performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Book 01").performScrollTo().assertIsDisplayed()

        // Unhide All confirmation dialog: cancel does nothing
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_PRIVACY_BOOKS_UNHIDE_ALL_BUTTON)
            .performScrollTo()
            .performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_PRIVACY_BOOKS_UNHIDE_ALL_DIALOG)
            .assertIsDisplayed()
        composeRule.onNodeWithTag(
            UiTestTags.SETTINGS_PRIVACY_BOOKS_UNHIDE_ALL_CANCEL,
            useUnmergedTree = true
        )
            .performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_PRIVACY_BOOKS_UNHIDE_ALL_DIALOG)
            .assertDoesNotExist()
        assertEquals(false, unhideAllCalled)

        // Unhide All confirmation dialog: confirm triggers callback
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_PRIVACY_BOOKS_UNHIDE_ALL_BUTTON)
            .performScrollTo()
            .performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_PRIVACY_BOOKS_UNHIDE_ALL_CONFIRM)
            .performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_PRIVACY_BOOKS_UNHIDE_ALL_DIALOG)
            .assertDoesNotExist()
        assertTrue(unhideAllCalled)
    }

    @Test
    fun hiddenBooksSubScreen_showsOneTimePrunedNoticeBannerAndDismisses() {
        var dismissed = false
        composeRule.setContent {
            EinkTheme {
                SettingsScreen(
                    state = UiTestFixtures.sampleUiState(
                        renderConfig = RenderConfig(
                            privacyExclusions = com.naofunyan.bookcover.preferences.PrivacyExclusionsConfig()
                        )
                    ).copy(prunedHiddenBookTitles = listOf("Moved Novel")),
                    callbacks = UiTestFixtures.noopCallbacks().copy(
                        onDismissPrunedHiddenBooksNotice = { dismissed = true }
                    )
                )
            }
        }

        composeRule.onNodeWithTag(UiTestTags.SETTINGS_PRIVACY_EXCLUSIONS_ROW)
            .performScrollTo()
            .performClick()
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_PRIVACY_BOOKS_ROW)
            .performScrollTo()
            .performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag(UiTestTags.SETTINGS_PRIVACY_PRUNED_BOOKS_BANNER)
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText("UNAVAILABLE BOOK REMOVED")
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText("Moved Novel", substring = true)
            .performScrollTo()
            .assertIsDisplayed()

        composeRule.onNodeWithTag(UiTestTags.SETTINGS_PRIVACY_PRUNED_BOOKS_DISMISS_BUTTON)
            .performScrollTo()
            .performClick()
        assertTrue(dismissed)
    }

    @Test
    fun excludedFoldersSubScreen_hidesSearchAndSortUpToFiveAndConfirmsRemoveAll() {
        var removeAllCalled = false
        val folders = listOf(
            "/storage/emulated/0/Books/Work",
            "/storage/emulated/0/Books/Manga",
            "/storage/emulated/0/Books/Private"
        )
        composeRule.setContent {
            EinkTheme {
                SettingsScreen(
                    state = UiTestFixtures.sampleUiState(
                        renderConfig = RenderConfig(
                            privacyExclusions = com.naofunyan.bookcover.preferences.PrivacyExclusionsConfig(
                                ignoredFolders = folders
                            )
                        )
                    ),
                    callbacks = UiTestFixtures.noopCallbacks().copy(
                        onRemoveAllIgnoredFolders = { removeAllCalled = true }
                    )
                )
            }
        }

        composeRule.onNodeWithTag(UiTestTags.SETTINGS_PRIVACY_EXCLUSIONS_ROW)
            .performScrollTo()
            .performClick()
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_PRIVACY_FOLDERS_ROW)
            .performScrollTo()
            .performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag(UiTestTags.SETTINGS_PRIVACY_FOLDERS_SEARCH_INPUT)
            .assertDoesNotExist()
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_PRIVACY_FOLDERS_SORT_TRIGGER)
            .assertDoesNotExist()
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_PRIVACY_FOLDERS_PAGE_NEXT)
            .assertDoesNotExist()

        composeRule.onNodeWithTag(UiTestTags.SETTINGS_PRIVACY_FOLDERS_REMOVE_ALL_BUTTON)
            .performScrollTo()
            .assertIsDisplayed()
            .performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_PRIVACY_FOLDERS_REMOVE_ALL_DIALOG)
            .assertIsDisplayed()
        composeRule.onNodeWithTag(
            UiTestTags.SETTINGS_PRIVACY_FOLDERS_REMOVE_ALL_CANCEL,
            useUnmergedTree = true
        )
            .performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_PRIVACY_FOLDERS_REMOVE_ALL_DIALOG)
            .assertDoesNotExist()
        assertEquals(false, removeAllCalled)

        composeRule.onNodeWithTag(UiTestTags.SETTINGS_PRIVACY_FOLDERS_REMOVE_ALL_BUTTON)
            .performScrollTo()
            .performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_PRIVACY_FOLDERS_REMOVE_ALL_CONFIRM)
            .performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_PRIVACY_FOLDERS_REMOVE_ALL_DIALOG)
            .assertDoesNotExist()
        assertTrue(removeAllCalled)
    }

    @Test
    fun excludedFoldersSubScreen_showsSearchSortPaginationAndStableHeightAboveFive() {
        val selectedOrders = mutableListOf<com.naofunyan.bookcover.preferences.HiddenBooksSortOrder>()
        val folders = listOf(
            "/storage/emulated/0/Books/Alpha",
            "/storage/emulated/0/Books/Beta",
            "/storage/emulated/0/Books/Delta",
            "/storage/emulated/0/Books/Gamma",
            "/storage/emulated/0/Books/Omega",
            "/storage/emulated/0/Books/Zeta"
        )
        composeRule.setContent {
            EinkTheme {
                SettingsScreen(
                    state = UiTestFixtures.sampleUiState(
                        renderConfig = RenderConfig(
                            privacyExclusions = com.naofunyan.bookcover.preferences.PrivacyExclusionsConfig(
                                ignoredFolders = folders
                            )
                        )
                    ),
                    callbacks = UiTestFixtures.noopCallbacks().copy(
                        onExcludedFoldersSortOrderChange = { selectedOrders.add(it) }
                    )
                )
            }
        }

        composeRule.onNodeWithTag(UiTestTags.SETTINGS_PRIVACY_EXCLUSIONS_ROW)
            .performScrollTo()
            .performClick()
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_PRIVACY_FOLDERS_ROW)
            .performScrollTo()
            .performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag(UiTestTags.SETTINGS_PRIVACY_FOLDERS_SEARCH_INPUT)
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_PRIVACY_FOLDERS_SORT_TRIGGER)
            .performScrollTo()
            .assertIsDisplayed()

        // Default NEWEST reverses append order: Zeta first, Alpha on page 2
        composeRule.onNodeWithText("Internal / Books / Zeta").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Internal / Books / Alpha").assertDoesNotExist()
        val pagerTopPage1 = composeRule.onNodeWithTag(UiTestTags.SETTINGS_PRIVACY_FOLDERS_PAGE_NEXT)
            .performScrollTo()
            .assertIsDisplayed()
            .getBoundsInRoot()
            .top
        composeRule.onNodeWithText("1 / 2", substring = true).assertIsDisplayed()

        // Page 2 stays vertically locked
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_PRIVACY_FOLDERS_PAGE_NEXT)
            .performClick()
        composeRule.waitForIdle()
        val pagerTopPage2 = composeRule.onNodeWithTag(UiTestTags.SETTINGS_PRIVACY_FOLDERS_PAGE_NEXT)
            .assertIsDisplayed()
            .getBoundsInRoot()
            .top
        assertTrue(
            "Expected pagination bar top to stay stable (page1=$pagerTopPage1, page2=$pagerTopPage2)",
            abs((pagerTopPage1 - pagerTopPage2).value) < 1f
        )
        composeRule.onNodeWithText("2 / 2", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("Internal / Books / Alpha").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Internal / Books / Zeta").assertDoesNotExist()

        // Prev returns to page 1
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_PRIVACY_FOLDERS_PAGE_PREV)
            .performScrollTo()
            .performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Internal / Books / Zeta").performScrollTo().assertIsDisplayed()

        // Sort OLDEST -> Alpha first
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_PRIVACY_FOLDERS_SORT_TRIGGER)
            .performScrollTo()
            .performClick()
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_PRIVACY_FOLDERS_SORT_OLDEST)
            .assertIsDisplayed()
            .performClick()
        composeRule.waitForIdle()
        assertEquals(
            com.naofunyan.bookcover.preferences.HiddenBooksSortOrder.OLDEST,
            selectedOrders.last()
        )
        composeRule.onNodeWithText("Internal / Books / Alpha").performScrollTo().assertIsDisplayed()

        // Sort TITLE_ASC -> Alpha first
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_PRIVACY_FOLDERS_SORT_TRIGGER)
            .performScrollTo()
            .performClick()
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_PRIVACY_FOLDERS_SORT_TITLE_ASC)
            .assertIsDisplayed()
            .performClick()
        composeRule.waitForIdle()
        assertEquals(
            com.naofunyan.bookcover.preferences.HiddenBooksSortOrder.TITLE_ASC,
            selectedOrders.last()
        )
        composeRule.onNodeWithText("Internal / Books / Alpha").performScrollTo().assertIsDisplayed()

        // Sort TITLE_DESC -> Zeta first
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_PRIVACY_FOLDERS_SORT_TRIGGER)
            .performScrollTo()
            .performClick()
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_PRIVACY_FOLDERS_SORT_TITLE_DESC)
            .assertIsDisplayed()
            .performClick()
        composeRule.waitForIdle()
        assertEquals(
            com.naofunyan.bookcover.preferences.HiddenBooksSortOrder.TITLE_DESC,
            selectedOrders.last()
        )
        composeRule.onNodeWithText("Internal / Books / Zeta").performScrollTo().assertIsDisplayed()

        // Search filters & hides REMOVE ALL
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_PRIVACY_FOLDERS_SEARCH_INPUT)
            .performScrollTo()
            .performTextInput("gamma")
        composeRule.waitForIdle()
        composeRule.onNodeWithText("EXCLUDED LIST (1)")
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText("Internal / Books / Gamma").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Internal / Books / Zeta").assertDoesNotExist()
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_PRIVACY_FOLDERS_REMOVE_ALL_BUTTON)
            .assertDoesNotExist()

        // Inline clear X
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_PRIVACY_FOLDERS_SEARCH_CLEAR)
            .performScrollTo()
            .performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("EXCLUDED LIST (6)")
            .performScrollTo()
            .assertIsDisplayed()

        // Non-matching search shows empty state + clear CTA
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_PRIVACY_FOLDERS_SEARCH_INPUT)
            .performScrollTo()
            .performTextInput("nonexistent")
        composeRule.waitForIdle()
        composeRule.onNodeWithText("EXCLUDED LIST (0)")
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText("No matching folders")
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_PRIVACY_FOLDERS_CLEAR_SEARCH_BUTTON)
            .performScrollTo()
            .performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("EXCLUDED LIST (6)")
            .performScrollTo()
            .assertIsDisplayed()
    }

    @Test
    fun settingsToggleRow_autoSyncFlipsVerticalGripThumbBetweenOffAndOn() {
        var autoSyncEnabled by mutableStateOf(false)

        composeRule.setContent {
            EinkTheme {
                SettingsScreen(
                    state = UiTestFixtures.sampleUiState(isAutoSyncEnabled = autoSyncEnabled),
                    callbacks = UiTestFixtures.noopCallbacks(
                        onToggleAutoSync = { autoSyncEnabled = it }
                    )
                )
            }
        }
        composeRule.waitForIdle()

        val thumbMatcher = hasTestTag(UiTestTags.SETTINGS_INLINE_SWITCH_THUMB) and
            hasAnyAncestor(hasTestTag(UiTestTags.SETTINGS_AUTOSYNC_ROW))
        val gripMatcher = hasTestTag(UiTestTags.SETTINGS_INLINE_SWITCH_THUMB_GRIP) and
            hasAnyAncestor(hasTestTag(UiTestTags.SETTINGS_AUTOSYNC_ROW))

        val offThumbBounds = composeRule.onNode(thumbMatcher, useUnmergedTree = true)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        val offGripBounds = composeRule.onNode(gripMatcher, useUnmergedTree = true)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        val offLabelBounds = composeRule.onNode(
            hasText("OFF") and hasAnyAncestor(hasTestTag(UiTestTags.SETTINGS_AUTOSYNC_ROW)),
            useUnmergedTree = true
        ).assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue("OFF thumb must be left of OFF label", offThumbBounds.right <= offLabelBounds.left)
        assertTrue("OFF thumb must be vertical rectangle", offThumbBounds.height > offThumbBounds.width)
        assertTrue("OFF grip must sit inside thumb", offGripBounds.left >= offThumbBounds.left && offGripBounds.right <= offThumbBounds.right)

        composeRule.onNodeWithTag(UiTestTags.SETTINGS_AUTOSYNC_ROW).performClick()
        composeRule.waitForIdle()
        assertEquals(true, autoSyncEnabled)

        val onThumbBounds = composeRule.onNode(thumbMatcher, useUnmergedTree = true)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        val onGripBounds = composeRule.onNode(gripMatcher, useUnmergedTree = true)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        val onLabelBounds = composeRule.onNode(
            hasText("ON") and hasAnyAncestor(hasTestTag(UiTestTags.SETTINGS_AUTOSYNC_ROW)),
            useUnmergedTree = true
        ).assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue("ON thumb must be right of ON label", onThumbBounds.left >= onLabelBounds.right)
        assertTrue("ON thumb must be vertical rectangle", onThumbBounds.height > onThumbBounds.width)
        assertTrue("ON grip must sit inside thumb", onGripBounds.left >= onThumbBounds.left && onGripBounds.right <= onThumbBounds.right)
    }

    @Test
    fun ownerInfoRow_opensModalEnforcesCapSavesAndClears() {
        var savedText: String? = null
        var savedPos: com.naofunyan.bookcover.preferences.OwnerInfoPosition? = null
        var configState by mutableStateOf(RenderConfig())

        composeRule.setContent {
            EinkTheme {
                SettingsScreen(
                    state = UiTestFixtures.sampleUiState(renderConfig = configState),
                    callbacks = UiTestFixtures.noopCallbacks().copy(
                        onSaveOwnerInfo = { text, pos ->
                            savedText = text
                            savedPos = pos
                            configState = configState.copy(
                                ownerInfoText = text,
                                ownerInfoPosition = pos
                            )
                        }
                    )
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag(UiTestTags.SETTINGS_OWNER_INFO_ROW)
            .performScrollTo()
            .assertIsDisplayed()
            .performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag(UiTestTags.SETTINGS_OWNER_INFO_MODAL).assertIsDisplayed()
        composeRule.onNodeWithText("Saved locally on your device only. Leave empty to hide.").assertDoesNotExist()
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_MODAL_DONE).assertIsDisplayed()
        composeRule.onNodeWithText("CLOSE", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_OWNER_INFO_SAVE_BTN).assertDoesNotExist()

        val overLimit = "a".repeat(com.naofunyan.bookcover.preferences.SyncPreferences.MAX_OWNER_INFO_LENGTH + 10)
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_OWNER_INFO_INPUT)
            .performTextInput(overLimit)
        composeRule.waitForIdle()
        composeRule.onNodeWithText("60/60", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_OWNER_INFO_SAVE_BTN).assertIsDisplayed()
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_MODAL_DONE).assertDoesNotExist()

        composeRule.onNodeWithTag(UiTestTags.SETTINGS_OWNER_INFO_CLEAR_TEXT).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_MODAL_DONE).assertIsDisplayed()
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_OWNER_INFO_SAVE_BTN).assertDoesNotExist()

        composeRule.onNodeWithTag(UiTestTags.SETTINGS_OWNER_INFO_INPUT)
            .performTextInput("If found: alex@example.com")
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_OWNER_INFO_POS_TOP).performClick()
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_OWNER_INFO_SAVE_BTN).performClick()
        composeRule.waitForIdle()

        assertEquals("If found: alex@example.com", savedText)
        assertEquals(com.naofunyan.bookcover.preferences.OwnerInfoPosition.TOP, savedPos)
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_OWNER_INFO_MODAL).assertDoesNotExist()
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_OWNER_INFO_ROW)
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNode(
            hasText("If found: alex@example.com") and hasAnyAncestor(hasTestTag(UiTestTags.SETTINGS_OWNER_INFO_ROW)),
            useUnmergedTree = true
        ).assertIsDisplayed()
        composeRule.onNode(
            hasText("EDIT") and hasAnyAncestor(hasTestTag(UiTestTags.SETTINGS_OWNER_INFO_ROW)),
            useUnmergedTree = true
        ).assertIsDisplayed()
        composeRule.onNode(
            hasText("TOP") and hasAnyAncestor(hasTestTag(UiTestTags.SETTINGS_OWNER_INFO_ROW)),
            useUnmergedTree = true
        ).assertDoesNotExist()

        val einkRowBounds = composeRule.onNodeWithTag(UiTestTags.SETTINGS_EINK_ENHANCEMENT_ROW)
            .performScrollTo()
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        val ownerRowBounds = composeRule.onNodeWithTag(UiTestTags.SETTINGS_OWNER_INFO_ROW)
            .getUnclippedBoundsInRoot()
        assertTrue(
            "OWNER INFO row must appear above E-INK COVER ENHANCEMENT ($ownerRowBounds vs $einkRowBounds)",
            ownerRowBounds.bottom <= einkRowBounds.top + 4.dp
        )

        // Verify a 60-char unbroken string wraps cleanly without overlapping the EDIT button
        configState = configState.copy(
            ownerInfoText = "a".repeat(com.naofunyan.bookcover.preferences.SyncPreferences.MAX_OWNER_INFO_LENGTH),
            ownerInfoPosition = com.naofunyan.bookcover.preferences.OwnerInfoPosition.BOTTOM
        )
        composeRule.waitForIdle()
        val longRowBounds = composeRule.onNodeWithTag(UiTestTags.SETTINGS_OWNER_INFO_ROW)
            .performScrollTo()
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        val longValueBounds = composeRule.onNode(
            hasText("a".repeat(com.naofunyan.bookcover.preferences.SyncPreferences.MAX_OWNER_INFO_LENGTH)) and
                hasAnyAncestor(hasTestTag(UiTestTags.SETTINGS_OWNER_INFO_ROW)),
            useUnmergedTree = true
        ).assertIsDisplayed().getUnclippedBoundsInRoot()
        val editBtnBounds = composeRule.onNode(
            hasText("EDIT") and hasAnyAncestor(hasTestTag(UiTestTags.SETTINGS_OWNER_INFO_ROW)),
            useUnmergedTree = true
        ).assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue(
            "Long value must not overlap EDIT button ($longValueBounds vs $editBtnBounds)",
            longValueBounds.right <= editBtnBounds.left || longValueBounds.bottom <= editBtnBounds.top
        )
        assertTrue("Long value must render inside row ($longValueBounds vs $longRowBounds)", longValueBounds.height > 0.dp && longValueBounds.bottom <= longRowBounds.bottom)

        // Reopen and clear via footer CLEAR button
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_OWNER_INFO_ROW).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_OWNER_INFO_CLEAR_BTN).performClick()
        composeRule.waitForIdle()
        assertEquals("", savedText)
    }

    private fun testSafFolder(treeDocId: String, displayLabel: String): SafGrantedFolder =
        SafGrantedFolder(
            uri = Uri.parse("content://com.android.externalstorage.documents/tree/${Uri.encode(treeDocId)}"),
            treeDocId = treeDocId,
            displayLabel = displayLabel
        )

    private fun testReaderStatuses(
        readestCustomFolder: String? = null
    ): List<ReaderSourceStatus> = listOf(
        ReaderSourceStatus(
            sourceId = ReaderSourceIds.NEOREADER,
            displayName = "NeoReader",
            isEnabled = true,
            availability = ReaderSourceAvailability.READY
        ),
        ReaderSourceStatus(
            sourceId = ReaderSourceIds.KOREADER,
            displayName = "KOReader",
            isEnabled = true,
            availability = ReaderSourceAvailability.READY,
            defaultDataFolders = listOf("/storage/emulated/0/koreader")
        ),
        ReaderSourceStatus(
            sourceId = ReaderSourceIds.LIBRERA,
            displayName = "Librera",
            isEnabled = true,
            availability = ReaderSourceAvailability.READY,
            defaultDataFolders = listOf("/storage/emulated/0/Librera")
        ),
        ReaderSourceStatus(
            sourceId = ReaderSourceIds.READEST,
            displayName = "Readest",
            isEnabled = true,
            availability = ReaderSourceAvailability.READY,
            defaultDataFolders = listOf("/storage/emulated/0/Pictures"),
            customFolderPath = readestCustomFolder
        )
    )

    @Test
    fun classifySafGrantedFolders_splitsBookAndReaderFoldersAndHandlesCustomAndFallback() {
        val sdBooks = testSafFolder("4A21-0000:Books", "SD (4A21-0000) / Books")
        val downloadTest = testSafFolder("primary:Download/test", "Internal / Download/test")
        val koReader = testSafFolder("primary:koreader", "Internal / koreader")
        val librera = testSafFolder("primary:Librera", "Internal / Librera")
        val pictures = testSafFolder("primary:Pictures", "Internal / Pictures")
        val customReadest = testSafFolder("primary:Pictures/Readest", "Internal / Pictures/Readest")

        // Standard defaults
        val standard = classifySafGrantedFolders(
            grantedFolders = listOf(sdBooks, downloadTest, koReader, librera, pictures),
            readerSourceStatuses = testReaderStatuses()
        )
        assertEquals(listOf(sdBooks, downloadTest), standard.bookFolders.map { it.folder })
        assertTrue(standard.bookFolders.all { it.coveredAppNames.isEmpty() })
        assertEquals(listOf(koReader, librera, pictures), standard.readingAppFolders.map { it.folder })
        assertEquals(listOf("KOReader"), standard.readingAppFolders[0].appNames)
        assertEquals(listOf("Librera"), standard.readingAppFolders[1].appNames)
        assertEquals(listOf("Readest"), standard.readingAppFolders[2].appNames)

        // Custom Readest folder inside Pictures marks Pictures as book folder covering Readest
        val withCustom = classifySafGrantedFolders(
            grantedFolders = listOf(pictures, customReadest),
            readerSourceStatuses = testReaderStatuses(readestCustomFolder = "/storage/emulated/0/Pictures/Readest")
        )
        assertEquals(1, withCustom.bookFolders.size)
        assertEquals(pictures, withCustom.bookFolders[0].folder)
        assertEquals(listOf("Readest"), withCustom.bookFolders[0].coveredAppNames)
        assertEquals(listOf(customReadest), withCustom.readingAppFolders.map { it.folder })
        assertEquals(listOf("Readest"), withCustom.readingAppFolders[0].appNames)

        // Fallback defaults when readerSourceStatuses is empty
        val fallback = classifySafGrantedFolders(
            grantedFolders = listOf(sdBooks, koReader, librera, pictures),
            readerSourceStatuses = emptyList()
        )
        assertEquals(listOf(sdBooks), fallback.bookFolders.map { it.folder })
        assertEquals(listOf("KOReader", "Librera", "Readest"), fallback.readingAppFolders.flatMap { it.appNames })

        // Auto-detected Readest inside Book Folder keeps it under BOOK FOLDERS with Readest label
        val autoAtRootStatuses = testReaderStatuses().map { status ->
            if (status.sourceId == ReaderSourceIds.READEST) {
                status.copy(detectedFolderPath = "/storage/4A21-0000/Books")
            } else {
                status
            }
        }
        val autoAtRoot = classifySafGrantedFolders(
            grantedFolders = listOf(sdBooks),
            readerSourceStatuses = autoAtRootStatuses
        )
        assertEquals(listOf(sdBooks), autoAtRoot.bookFolders.map { it.folder })
        assertEquals(listOf("Readest"), autoAtRoot.bookFolders[0].coveredAppNames)
        assertTrue(autoAtRoot.readingAppFolders.isEmpty())

        val autoInSubdirStatuses = testReaderStatuses().map { status ->
            if (status.sourceId == ReaderSourceIds.READEST) {
                status.copy(detectedFolderPath = "/storage/4A21-0000/Books/Manga")
            } else {
                status
            }
        }
        val autoInSubdir = classifySafGrantedFolders(
            grantedFolders = listOf(sdBooks),
            readerSourceStatuses = autoInSubdirStatuses
        )
        assertEquals(listOf(sdBooks), autoInSubdir.bookFolders.map { it.folder })
        assertEquals(listOf("Readest"), autoInSubdir.bookFolders[0].coveredAppNames)
        assertTrue(autoInSubdir.readingAppFolders.isEmpty())
    }

    @Test
    fun folderAccess_emptyStateShowsSummaryOpensSubScreenAndInvokesAddAndBack() {
        var requestStorageCalls = 0
        composeRule.setContent {
            EinkTheme {
                SettingsScreen(
                    state = UiTestFixtures.sampleUiState(
                        storageFlavor = "play",
                        grantedBookFolders = emptyList()
                    ),
                    callbacks = UiTestFixtures.noopCallbacks(
                        onRequestStoragePermission = { requestStorageCalls++ }
                    )
                )
            }
        }

        composeRule.onNodeWithTag(UiTestTags.SETTINGS_SAF_SECTION)
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText("FOLDER ACCESS").assertIsDisplayed()
        composeRule.onNodeWithText(
            "Manage allowed folders for your books and reading apps."
        ).assertIsDisplayed()

        composeRule.onNodeWithTag(UiTestTags.SETTINGS_SAF_SECTION).performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag(UiTestTags.SETTINGS_FOLDER_ACCESS_VIEW).assertIsDisplayed()
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_FOLDER_ACCESS_BOOK_CARD).assertIsDisplayed()
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_FOLDER_ACCESS_APP_CARD).assertDoesNotExist()
        composeRule.onNodeWithText("NO FOLDERS ADDED YET - TAP ADD FOLDER TO CHOOSE ONE").assertIsDisplayed()
        composeRule.onNodeWithText("ADD FOLDER").performClick()
        assertEquals(1, requestStorageCalls)

        composeRule.onNodeWithTag(UiTestTags.SETTINGS_SUBSCREEN_BACK).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_FOLDER_ACCESS_VIEW).assertDoesNotExist()
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_SAF_SECTION).assertIsDisplayed()
    }

    @Test
    fun folderAccess_separatesBookAndReadingAppFoldersAndRemovesTargetedFolder() {
        var removedUri: Uri? = null
        val sdBooks = testSafFolder("4A21-0000:Books", "SD (4A21-0000) / Books")
        val downloadTest = testSafFolder("primary:Download/test", "Internal / Download/test")
        val koReader = testSafFolder("primary:koreader", "Internal / koreader")
        val librera = testSafFolder("primary:Librera", "Internal / Librera")
        val pictures = testSafFolder("primary:Pictures", "Internal / Pictures")

        composeRule.setContent {
            EinkTheme {
                SettingsScreen(
                    state = UiTestFixtures.sampleUiState(
                        storageFlavor = "play",
                        grantedBookFolders = listOf(sdBooks, downloadTest, koReader, librera, pictures)
                    ).copy(
                        readerSourceStatuses = testReaderStatuses()
                    ),
                    callbacks = UiTestFixtures.noopCallbacks(
                        onRemoveSafFolder = { removedUri = it }
                    )
                )
            }
        }

        // Main Settings hub stays compact with summary and no inline REMOVE buttons
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_SAF_SECTION)
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText("Manage allowed folders for your books and reading apps.")
            .assertIsDisplayed()
        composeRule.onAllNodesWithText("REMOVE").assertCountEquals(0)

        // Open dedicated Folder Access sub-screen
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_SAF_SECTION).performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag(UiTestTags.SETTINGS_FOLDER_ACCESS_BOOK_CARD).assertIsDisplayed()
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_FOLDER_ACCESS_APP_CARD).assertIsDisplayed()
        composeRule.onNodeWithText("+ FOLDER").assertIsDisplayed()
        composeRule.onAllNodesWithText("READ-ONLY ACCESS").assertCountEquals(2)
        composeRule.onNodeWithText("USED BY KOREADER").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("USED BY LIBRERA").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("USED BY READEST").performScrollTo().assertIsDisplayed()

        composeRule.onNodeWithTag(UiTestTags.settingsSafRemoveFolder("primary:koreader"))
            .performScrollTo()
            .performClick()
        assertEquals(koReader.uri, removedUri)
    }

    @Test
    fun folderAccess_parentFolderCoveringCustomReaderShowsAlsoUsedBySubtitle() {
        val pictures = testSafFolder("primary:Pictures", "Internal / Pictures")
        val customReadest = testSafFolder("primary:Pictures/Readest", "Internal / Pictures/Readest")

        composeRule.setContent {
            EinkTheme {
                SettingsScreen(
                    state = UiTestFixtures.sampleUiState(
                        storageFlavor = "play",
                        grantedBookFolders = listOf(pictures, customReadest)
                    ).copy(
                        readerSourceStatuses = testReaderStatuses(
                            readestCustomFolder = "/storage/emulated/0/Pictures/Readest"
                        )
                    ),
                    callbacks = UiTestFixtures.noopCallbacks()
                )
            }
        }

        composeRule.onNodeWithTag(UiTestTags.SETTINGS_SAF_SECTION).performScrollTo().performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag(UiTestTags.SETTINGS_FOLDER_ACCESS_BOOK_CARD).assertIsDisplayed()
        composeRule.onNodeWithText("READ-ONLY. ALSO USED BY READEST").assertIsDisplayed()
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_FOLDER_ACCESS_APP_CARD).assertIsDisplayed()
        composeRule.onNodeWithText("USED BY READEST").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun folderAccess_onlyAppFoldersShowsOneAppSummaryAndBooksEmptyNotice() {
        val koReader = testSafFolder("primary:koreader", "Internal / koreader")

        composeRule.setContent {
            EinkTheme {
                SettingsScreen(
                    state = UiTestFixtures.sampleUiState(
                        storageFlavor = "play",
                        grantedBookFolders = listOf(koReader)
                    ).copy(
                        readerSourceStatuses = testReaderStatuses()
                    ),
                    callbacks = UiTestFixtures.noopCallbacks()
                )
            }
        }

        composeRule.onNodeWithTag(UiTestTags.SETTINGS_SAF_SECTION).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Manage allowed folders for your books and reading apps.")
            .assertIsDisplayed()

        composeRule.onNodeWithTag(UiTestTags.SETTINGS_SAF_SECTION).performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText("ADD FOLDER").assertIsDisplayed()
        composeRule.onNodeWithText(
            "NO BOOK FOLDERS YET. TAP ADD FOLDER TO ALLOW ACCESS TO YOUR BOOKS."
        ).assertIsDisplayed()
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_FOLDER_ACCESS_APP_CARD).assertIsDisplayed()
        composeRule.onNodeWithText("USED BY KOREADER").performScrollTo().assertIsDisplayed()
    }
}
