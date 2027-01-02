package com.naofunyan.bookcover.ui

import android.app.Application
import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import androidx.test.core.app.ApplicationProvider
import com.naofunyan.bookcover.R
import com.naofunyan.bookcover.preferences.FallbackMode
import com.naofunyan.bookcover.preferences.ProgressOverlayStyle
import com.naofunyan.bookcover.preferences.RenderConfig
import com.naofunyan.bookcover.preferences.ScaleMode
import com.naofunyan.bookcover.preferences.TypographicStyle
import com.naofunyan.bookcover.ui.components.BookCoverBottomBar
import com.naofunyan.bookcover.ui.components.BookCoverTab
import com.naofunyan.bookcover.ui.components.BookCoverTopBar
import com.naofunyan.bookcover.ui.components.resolvePrivacyButtonStyle
import com.naofunyan.bookcover.ui.screens.CoverScreen
import com.naofunyan.bookcover.ui.screens.OnboardingScreen
import com.naofunyan.bookcover.ui.screens.SettingsScreen
import com.naofunyan.bookcover.ui.theme.EinkBlack
import com.naofunyan.bookcover.ui.theme.EinkLightGray
import com.naofunyan.bookcover.ui.theme.EinkSecondaryGray
import com.naofunyan.bookcover.ui.theme.EinkTheme
import com.naofunyan.bookcover.ui.theme.EinkWhite
import com.naofunyan.bookcover.ui.theme.LocalBooxUiProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Automated geometry & layout regression suite across all 6 Onyx Boox form factors
 * (Portrait & Landscape, 3-button & gesture nav heights, 100% & 125% UI scale) using
 * true per-device Robolectric configurations (so [EinkTheme] + [com.naofunyan.bookcover.ui.theme.BooxUiScale]
 * execute identically to physical hardware) and Compose bounding-box invariants with zero PNGs.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class)
class MultiDeviceLayoutTest {

    @get:Rule
    val composeRule = createComposeRule()

    private data class BooxViewportSpec(
        val name: String,
        val panelWidthPx: Int,
        val panelHeightPx: Int,
        val expectWideTwoColumn: Boolean,
        val expectSideBySideLandscape: Boolean,
        val userUiScale: Float = 1.0f,
        val allowScrollToActions: Boolean = false
    )

    private fun rectsOverlap(a: DpRect, b: DpRect): Boolean {
        return a.left < b.right && a.right > b.left && a.top < b.bottom && a.bottom > b.top
    }

    private fun assertCoverScreenGeometry(spec: BooxViewportSpec) {
        val profile = UiTestFixtures.sampleProfile(
            model = spec.name,
            panelWidth = spec.panelWidthPx,
            panelHeight = spec.panelHeightPx
        )
        val previewBmp = UiTestFixtures.samplePreviewBitmap(width = 300, height = 480)
        val state = UiTestFixtures.sampleUiState(
            profile = profile,
            renderConfig = RenderConfig(
                scaleMode = ScaleMode.CENTER_CROP,
                showProgressOverlay = true,
                progressOverlayStyle = ProgressOverlayStyle.CORNER_PILL
            ),
            renderedResult = UiTestFixtures.sampleRenderedResult(previewBmp),
            appUiScale = spec.userUiScale
        )

        var rawViewportWidthDp = 0.dp
        var scaledViewportWidthDp = 0.dp
        var uiScale = 1f

        composeRule.setContent {
            val config = LocalConfiguration.current
            rawViewportWidthDp = config.screenWidthDp.dp
            EinkTheme(userUiScale = spec.userUiScale) {
                val booxProfile = LocalBooxUiProfile.current
                uiScale = booxProfile.uiScale
                scaledViewportWidthDp = booxProfile.effectiveWidthDp.dp
                Scaffold(
                    containerColor = EinkWhite,
                    topBar = { BookCoverTopBar(isAppEnabled = true, onToggleAppEnabled = {}) },
                    bottomBar = { BookCoverBottomBar(selectedTab = BookCoverTab.COVER, onTabSelected = {}) }
                ) { innerPadding ->
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                    ) {
                        CoverScreen(
                            state = state,
                            callbacks = UiTestFixtures.noopCallbacks()
                        )
                    }
                }
            }
        }
        composeRule.waitForIdle()

        // 1. Verify expected compact vs 2-column wide layout
        if (spec.expectWideTwoColumn) {
            composeRule.onNodeWithTag(UiTestTags.COVER_LAYOUT_WIDE).assertIsDisplayed()
        } else {
            composeRule.onNodeWithTag(UiTestTags.COVER_LAYOUT_COMPACT).assertIsDisplayed()
        }

        // 2. Verify side-by-side landscape card triggers on short-height landscape screens
        if (spec.expectSideBySideLandscape) {
            composeRule.onNodeWithTag(UiTestTags.COVER_LANDSCAPE_SIDE_BY_SIDE).assertIsDisplayed()
        } else {
            composeRule.onNodeWithTag(UiTestTags.COVER_LANDSCAPE_SIDE_BY_SIDE).assertDoesNotExist()
        }

        // getUnclippedBoundsInRoot() already converts px using the node's scaled LocalDensity (effective dp).
        val panelAspect = spec.panelWidthPx.toFloat() / spec.panelHeightPx.toFloat()

        // 3. Verify cover preview is never crushed into a tiny stamp, preserves panel aspect, and stays inside viewport
        val canvasBounds = composeRule.onNodeWithTag(UiTestTags.COVER_PREVIEW_CANVAS)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        assertTrue(
            "${spec.name}: preview width too small (${canvasBounds.width}; scale=$uiScale)",
            canvasBounds.width >= 75.dp
        )
        assertTrue(
            "${spec.name}: preview height too small (${canvasBounds.height}; scale=$uiScale)",
            canvasBounds.height >= 155.dp
        )
        val renderedAspect = canvasBounds.width.value / canvasBounds.height.value
        assertTrue(
            "${spec.name}: preview aspect ratio distorted (actual=$renderedAspect vs panel=$panelAspect)",
            kotlin.math.abs(renderedAspect - panelAspect) <= 0.05f
        )
        assertTrue(
            "${spec.name}: preview overflows right viewport edge (${canvasBounds.right} > $scaledViewportWidthDp)",
            canvasBounds.right <= scaledViewportWidthDp + 2.dp
        )
        assertTrue(
            "${spec.name}: raw viewport width sanity ($rawViewportWidthDp)",
            rawViewportWidthDp > 300.dp
        )

        // 4. Verify Rotate & Fullscreen controls are reachable, tappable, and NEVER overlap cover in side-by-side mode
        val rotateNode = composeRule.onNodeWithTag(UiTestTags.COVER_ROTATE_RIGHT)
        val fullscreenNode = composeRule.onNodeWithTag(UiTestTags.COVER_FULLSCREEN_TRIGGER)
        if (spec.allowScrollToActions) {
            rotateNode.performScrollTo()
            fullscreenNode.performScrollTo()
        }
        val rotateBounds = rotateNode.assertIsDisplayed().getUnclippedBoundsInRoot()
        val fullscreenBounds = fullscreenNode.assertIsDisplayed().getUnclippedBoundsInRoot()

        assertTrue(
            "${spec.name}: rotate button too small (${rotateBounds.width}x${rotateBounds.height})",
            rotateBounds.width >= 32.dp && rotateBounds.height >= 32.dp
        )
        assertTrue(
            "${spec.name}: fullscreen button too small (${fullscreenBounds.width}x${fullscreenBounds.height})",
            fullscreenBounds.width >= 32.dp && fullscreenBounds.height >= 32.dp
        )

        if (spec.expectSideBySideLandscape) {
            assertTrue(
                "${spec.name}: rotate button ($rotateBounds) must NOT overlap cover canvas ($canvasBounds)",
                !rectsOverlap(canvasBounds, rotateBounds)
            )
            assertTrue(
                "${spec.name}: fullscreen button ($fullscreenBounds) must NOT overlap cover canvas ($canvasBounds)",
                !rectsOverlap(canvasBounds, fullscreenBounds)
            )
        }

        // 5. Verify primary Save & Apply CTA is reachable via scroll
        composeRule.onNodeWithTag(UiTestTags.COVER_SYNC_CTA)
            .performScrollTo()
            .assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w412dp-h824dp-xhdpi")
    fun palma_portrait_coverGeometry() = assertCoverScreenGeometry(
        BooxViewportSpec("Palma 6.13\" Portrait", 824, 1648, expectWideTwoColumn = false, expectSideBySideLandscape = false)
    )

    @Test
    @Config(qualifiers = "w824dp-h412dp-xhdpi")
    fun palma_forcedLandscape_staysInCompactPortraitLayout() = assertCoverScreenGeometry(
        BooxViewportSpec("Palma 6.13\" Forced Landscape Guard", 824, 1648, expectWideTwoColumn = false, expectSideBySideLandscape = false, allowScrollToActions = true)
    )

    @Test
    @Config(qualifiers = "w536dp-h724dp-xhdpi")
    fun go6_portrait_coverGeometry() = assertCoverScreenGeometry(
        BooxViewportSpec("Go 6 6.0\" Portrait", 1072, 1448, expectWideTwoColumn = false, expectSideBySideLandscape = false)
    )

    @Test
    @Config(qualifiers = "w724dp-h536dp-xhdpi")
    fun go6_landscape_coverGeometry() = assertCoverScreenGeometry(
        BooxViewportSpec("Go 6 6.0\" Landscape", 1072, 1448, expectWideTwoColumn = true, expectSideBySideLandscape = true, allowScrollToActions = true)
    )

    @Test
    @Config(qualifiers = "w632dp-h840dp-xhdpi")
    fun goColor7_portrait_coverGeometry() = assertCoverScreenGeometry(
        BooxViewportSpec("Go Color 7 7.0\" Portrait", 1264, 1680, expectWideTwoColumn = true, expectSideBySideLandscape = false)
    )

    @Test
    @Config(qualifiers = "w840dp-h560dp-xhdpi")
    fun goColor7_landscape_navBar_coverGeometry() = assertCoverScreenGeometry(
        BooxViewportSpec("Go Color 7 7.0\" Landscape (3-button nav)", 1264, 1680, expectWideTwoColumn = true, expectSideBySideLandscape = true)
    )

    @Test
    @Config(qualifiers = "w840dp-h632dp-xhdpi")
    fun goColor7_landscape_gestureNav_coverGeometry() = assertCoverScreenGeometry(
        BooxViewportSpec("Go Color 7 7.0\" Landscape (gesture nav)", 1264, 1680, expectWideTwoColumn = true, expectSideBySideLandscape = true)
    )

    @Test
    @Config(qualifiers = "w840dp-h560dp-xhdpi")
    fun goColor7_landscape_scale125_coverGeometry() = assertCoverScreenGeometry(
        BooxViewportSpec("Go Color 7 Landscape 125%", 1264, 1680, expectWideTwoColumn = true, expectSideBySideLandscape = true, userUiScale = 1.25f, allowScrollToActions = false)
    )

    @Test
    @Config(qualifiers = "w702dp-h936dp-xhdpi")
    fun tabMiniC_portrait_coverGeometry() = assertCoverScreenGeometry(
        BooxViewportSpec("Tab Mini C 7.8\" Portrait", 1404, 1872, expectWideTwoColumn = true, expectSideBySideLandscape = false)
    )

    @Test
    @Config(qualifiers = "w936dp-h702dp-xhdpi")
    fun tabMiniC_landscape_coverGeometry() = assertCoverScreenGeometry(
        BooxViewportSpec("Tab Mini C 7.8\" Landscape", 1404, 1872, expectWideTwoColumn = true, expectSideBySideLandscape = true)
    )

    @Test
    @Config(qualifiers = "w930dp-h1240dp-xhdpi")
    fun noteAir_portrait_coverGeometry() = assertCoverScreenGeometry(
        BooxViewportSpec("Note Air 10.3\" Portrait", 1860, 2480, expectWideTwoColumn = true, expectSideBySideLandscape = false)
    )

    @Test
    @Config(qualifiers = "w1240dp-h930dp-xhdpi")
    fun noteAir_landscape_coverGeometry() = assertCoverScreenGeometry(
        BooxViewportSpec("Note Air 10.3\" Landscape", 1860, 2480, expectWideTwoColumn = true, expectSideBySideLandscape = true)
    )

    @Test
    @Config(qualifiers = "w1200dp-h1600dp-xhdpi")
    fun tabX_portrait_coverGeometry() = assertCoverScreenGeometry(
        BooxViewportSpec("Tab X 13.3\" Portrait", 2400, 3200, expectWideTwoColumn = true, expectSideBySideLandscape = false)
    )

    @Test
    @Config(qualifiers = "w1600dp-h1200dp-xhdpi")
    fun tabX_landscape_coverGeometry() = assertCoverScreenGeometry(
        BooxViewportSpec("Tab X 13.3\" Landscape", 2400, 3200, expectWideTwoColumn = true, expectSideBySideLandscape = true)
    )

    @Test
    @Config(qualifiers = "w412dp-h824dp-xhdpi")
    fun onboardingStep3_rendersCleanlyOnPalmaAt125Scale() {
        val state = UiTestFixtures.sampleUiState(
            hasPermission = true,
            hasOpenedBooxFreeze = true,
            isBooxFreezeConfirmed = false
        )

        composeRule.setContent {
            EinkTheme(userUiScale = 1.25f) {
                OnboardingScreen(
                    state = state,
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
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(UiTestTags.ONBOARDING_FREEZE_CONFIRM_CTA)
            .performScrollTo()
            .assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w840dp-h560dp-xhdpi")
    fun settingsScreen_rendersCleanlyOnGoColor7Landscape() {
        val state = UiTestFixtures.sampleUiState(storageFlavor = "play")
        composeRule.setContent {
            EinkTheme {
                SettingsScreen(
                    state = state,
                    callbacks = UiTestFixtures.noopCallbacks()
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_AUTOSYNC_ROW).assertIsDisplayed()
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_SAF_SECTION).performScrollTo().assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w412dp-h824dp-xhdpi")
    fun topBarUpdateBadge_fitsCleanlyOnPalmaAt125Scale() {
        var scaledViewportWidthDp = 0.dp
        composeRule.setContent {
            EinkTheme(userUiScale = 1.25f) {
                scaledViewportWidthDp = LocalBooxUiProfile.current.effectiveWidthDp.dp
                BookCoverTopBar(
                    isAppEnabled = true,
                    onToggleAppEnabled = {},
                    hasAvailableUpdate = true,
                    onOpenUpdateModal = {}
                )
            }
        }
        composeRule.waitForIdle()
        val badgeBounds = composeRule.onNodeWithTag(UiTestTags.TOP_BAR_UPDATE_BADGE)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        assertTrue("Badge width too small (${badgeBounds.width})", badgeBounds.width >= 40.dp)
        assertTrue("Badge clipped outside right edge (${badgeBounds.right} > $scaledViewportWidthDp)", badgeBounds.right <= scaledViewportWidthDp)
    }

    @Test
    @Config(qualifiers = "w632dp-h840dp-xhdpi")
    fun landscapeCover_autoCanvas_rendersWidePreviewWithNonOverlappingActionsInPortraitTablet() {
        val profile = UiTestFixtures.sampleProfile(model = "GoColor7", panelWidth = 1264, panelHeight = 1680)
        val landscapeBmp = UiTestFixtures.samplePreviewBitmap(width = 480, height = 300)
        val state = UiTestFixtures.sampleUiState(
            profile = profile,
            renderConfig = RenderConfig(
                scaleMode = ScaleMode.FIT_CENTER,
                showProgressOverlay = true,
                progressOverlayStyle = ProgressOverlayStyle.CORNER_PILL
            ),
            renderedResult = UiTestFixtures.sampleRenderedResult(landscapeBmp)
        )

        composeRule.setContent {
            EinkTheme {
                CoverScreen(state = state, callbacks = UiTestFixtures.noopCallbacks())
            }
        }
        composeRule.waitForIdle()

        val canvasBounds = composeRule.onNodeWithTag(UiTestTags.COVER_PREVIEW_CANVAS)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        val expectedAspect = 1680f / 1264f
        val actualAspect = canvasBounds.width.value / canvasBounds.height.value
        assertTrue(
            "Expected 4:3 landscape canvas aspect ($expectedAspect), got $actualAspect",
            kotlin.math.abs(actualAspect - expectedAspect) <= 0.05f
        )

        val rotateBounds = composeRule.onNodeWithTag(UiTestTags.COVER_ROTATE_RIGHT)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        val fullscreenBounds = composeRule.onNodeWithTag(UiTestTags.COVER_FULLSCREEN_TRIGGER)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        assertTrue("Rotate button must not overlap landscape preview canvas", !rectsOverlap(canvasBounds, rotateBounds))
        assertTrue("Fullscreen button must not overlap landscape preview canvas", !rectsOverlap(canvasBounds, fullscreenBounds))
    }

    @Test
    @Config(qualifiers = "w840dp-h560dp-xhdpi")
    fun landscapeCover_autoCanvas_rendersCleanlyInLandscapeTabletAt125Scale() {
        val profile = UiTestFixtures.sampleProfile(model = "GoColor7", panelWidth = 1264, panelHeight = 1680)
        val landscapeBmp = UiTestFixtures.samplePreviewBitmap(width = 480, height = 300)
        val state = UiTestFixtures.sampleUiState(
            profile = profile,
            renderConfig = RenderConfig(
                scaleMode = ScaleMode.FIT_CENTER,
                showProgressOverlay = true,
                progressOverlayStyle = ProgressOverlayStyle.CORNER_PILL
            ),
            renderedResult = UiTestFixtures.sampleRenderedResult(landscapeBmp),
            appUiScale = 1.25f
        )

        composeRule.setContent {
            EinkTheme(userUiScale = 1.25f) {
                CoverScreen(state = state, callbacks = UiTestFixtures.noopCallbacks())
            }
        }
        composeRule.waitForIdle()

        val canvasBounds = composeRule.onNodeWithTag(UiTestTags.COVER_PREVIEW_CANVAS)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        val expectedAspect = 1680f / 1264f
        val actualAspect = canvasBounds.width.value / canvasBounds.height.value
        assertTrue(
            "Expected 4:3 landscape canvas aspect ($expectedAspect), got $actualAspect",
            kotlin.math.abs(actualAspect - expectedAspect) <= 0.05f
        )

        val rotateBounds = composeRule.onNodeWithTag(UiTestTags.COVER_ROTATE_RIGHT)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        val fullscreenBounds = composeRule.onNodeWithTag(UiTestTags.COVER_FULLSCREEN_TRIGGER)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        assertTrue("Rotate button must not overlap landscape preview canvas", !rectsOverlap(canvasBounds, rotateBounds))
        assertTrue("Fullscreen button must not overlap landscape preview canvas", !rectsOverlap(canvasBounds, fullscreenBounds))
    }

    @Test
    @Config(qualifiers = "w412dp-h824dp-xhdpi")
    fun topBarPrivacyButtonAndUpdateBadge_fitCleanlyOnPalmaAt125Scale() {
        var scaledViewportWidthDp = 0.dp
        var privacyClicks = 0
        composeRule.setContent {
            EinkTheme(userUiScale = 1.25f) {
                scaledViewportWidthDp = LocalBooxUiProfile.current.effectiveWidthDp.dp
                BookCoverTopBar(
                    isAppEnabled = true,
                    onToggleAppEnabled = {},
                    isPrivacyModeEnabled = false,
                    onTogglePrivacyMode = { privacyClicks++ },
                    hasAvailableUpdate = true,
                    onOpenUpdateModal = {}
                )
            }
        }
        composeRule.waitForIdle()

        val badgeBounds = composeRule.onNodeWithTag(UiTestTags.TOP_BAR_UPDATE_BADGE)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        val privacyBounds = composeRule.onNodeWithTag(UiTestTags.TOP_BAR_PRIVACY_BUTTON)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        assertTrue("Badge width too small (${badgeBounds.width})", badgeBounds.width >= 40.dp)
        assertTrue("Privacy button must sit to the right of update badge", privacyBounds.left >= badgeBounds.right)
        assertTrue(
            "Privacy button clipped outside right edge (${privacyBounds.right} > $scaledViewportWidthDp)",
            privacyBounds.right <= scaledViewportWidthDp
        )
        composeRule.onNodeWithTag(UiTestTags.TOP_BAR_PRIVACY_BUTTON).performClick()
        assertTrue(privacyClicks == 1)
    }

    @Test
    @Config(qualifiers = "w632dp-h840dp-xhdpi")
    fun topBarPowerSwitch_squaredToggleGeometryAndSemantics_forOnAndOffStates() {
        var enabled by mutableStateOf(true)
        var toggleCount = 0
        composeRule.setContent {
            EinkTheme {
                BookCoverTopBar(
                    isAppEnabled = enabled,
                    onToggleAppEnabled = {
                        toggleCount++
                        enabled = !enabled
                    },
                    isPrivacyModeEnabled = false,
                    onTogglePrivacyMode = {}
                )
            }
        }
        composeRule.waitForIdle()

        val onSwitchBounds = composeRule.onNodeWithTag(UiTestTags.TOP_BAR_POWER_SWITCH)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        val privacyBounds = composeRule.onNodeWithTag(UiTestTags.TOP_BAR_PRIVACY_BUTTON)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        val onLabelBounds = composeRule.onNodeWithText("ON", useUnmergedTree = true)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        val onThumbBounds = composeRule.onNodeWithTag(UiTestTags.TOP_BAR_POWER_THUMB, useUnmergedTree = true)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        val onGripBounds = composeRule.onNodeWithTag(UiTestTags.TOP_BAR_POWER_THUMB_GRIP, useUnmergedTree = true)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        composeRule.onNodeWithText("OFF", useUnmergedTree = true).assertDoesNotExist()
        assertTrue("ON thumb must be right of ON label", onThumbBounds.left >= onLabelBounds.right)
        assertTrue("ON thumb must be vertical rectangle (${onThumbBounds.width}x${onThumbBounds.height})", onThumbBounds.height > onThumbBounds.width)
        assertTrue("ON grip bars must sit inside thumb", onGripBounds.left >= onThumbBounds.left && onGripBounds.right <= onThumbBounds.right)
        assertTrue("Switch touch target must be >= 48dp (${onSwitchBounds.height})", onSwitchBounds.height >= 48.dp)
        assertTrue("Privacy touch target must be >= 48dp (${privacyBounds.height})", privacyBounds.height >= 48.dp)
        assertTrue(
            "Switch and Privacy heights must align (${onSwitchBounds.height} vs ${privacyBounds.height})",
            kotlin.math.abs(onSwitchBounds.height.value - privacyBounds.height.value) <= 1f
        )

        composeRule.onNodeWithTag(UiTestTags.TOP_BAR_POWER_SWITCH).performClick()
        composeRule.waitForIdle()
        assertTrue(toggleCount == 1)

        val offSwitchBounds = composeRule.onNodeWithTag(UiTestTags.TOP_BAR_POWER_SWITCH)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        val offLabelBounds = composeRule.onNodeWithText("OFF", useUnmergedTree = true)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        val offThumbBounds = composeRule.onNodeWithTag(UiTestTags.TOP_BAR_POWER_THUMB, useUnmergedTree = true)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        val offGripBounds = composeRule.onNodeWithTag(UiTestTags.TOP_BAR_POWER_THUMB_GRIP, useUnmergedTree = true)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        composeRule.onNodeWithText("ON", useUnmergedTree = true).assertDoesNotExist()
        assertTrue("OFF thumb must be left of OFF label", offThumbBounds.right <= offLabelBounds.left)
        assertTrue("OFF thumb must be vertical rectangle (${offThumbBounds.width}x${offThumbBounds.height})", offThumbBounds.height > offThumbBounds.width)
        assertTrue("OFF grip bars must sit inside thumb", offGripBounds.left >= offThumbBounds.left && offGripBounds.right <= offThumbBounds.right)
        assertTrue(
            "Switch width must stay constant across ON/OFF (${onSwitchBounds.width} vs ${offSwitchBounds.width})",
            kotlin.math.abs(onSwitchBounds.width.value - offSwitchBounds.width.value) <= 1f
        )
    }

    @Test
    @Config(qualifiers = "w632dp-h840dp-xhdpi")
    fun topBar_tablet632dpAt100Scale_staysInTier1English() {
        assertTier1SingleRow(userUiScale = 1.0f, expectedPrivacyText = "PRIVACY", expectedOnText = "ON")
    }

    @Test
    @Config(qualifiers = "w632dp-h840dp-xhdpi")
    fun topBar_tablet632dpAt125Scale_staysInTier1English() {
        assertTier1SingleRow(userUiScale = 1.25f, expectedPrivacyText = "PRIVACY", expectedOnText = "ON")
    }

    @Test
    @Config(qualifiers = "vi-rVN-w632dp-h840dp-xhdpi")
    fun topBar_tablet632dpAt100Scale_staysInTier1Vietnamese() {
        assertTier1SingleRow(userUiScale = 1.0f, expectedPrivacyText = "RIÊNG TƯ", expectedOnText = "BẬT")
    }

    @Test
    @Config(qualifiers = "vi-rVN-w632dp-h840dp-xhdpi")
    fun topBar_tablet632dpAt125Scale_staysInTier1Vietnamese() {
        assertTier1SingleRow(userUiScale = 1.25f, expectedPrivacyText = "RIÊNG TƯ", expectedOnText = "BẬT")
    }

    @Test
    @Config(qualifiers = "w360dp-h780dp-xhdpi")
    fun topBar_phone360dpAt100Scale_preservesFullPrivacyLabelEnglish() {
        assertSingleRowNoClip(userUiScale = 1.0f, expectedPrivacyText = "PRIVACY", expectedOnText = "ON")
    }

    @Test
    @Config(qualifiers = "w360dp-h780dp-xhdpi")
    fun topBar_phone360dpAt115Scale_preservesFullPrivacyLabelEnglish() {
        assertSingleRowNoClip(userUiScale = 1.15f, expectedPrivacyText = "PRIVACY", expectedOnText = "ON")
    }

    @Test
    @Config(qualifiers = "w360dp-h780dp-xhdpi")
    fun topBar_phone360dpAt125Scale_preservesFullPrivacyLabelEnglish() {
        assertSingleRowNoClip(userUiScale = 1.25f, expectedPrivacyText = "PRIVACY", expectedOnText = "ON")
    }

    @Test
    @Config(qualifiers = "vi-rVN-w360dp-h780dp-xhdpi")
    fun topBar_phone360dpAt100Scale_preservesFullPrivacyLabelVietnamese() {
        assertSingleRowNoClip(userUiScale = 1.0f, expectedPrivacyText = "RIÊNG TƯ", expectedOnText = "BẬT")
    }

    @Test
    @Config(qualifiers = "vi-rVN-w360dp-h780dp-xhdpi")
    fun topBar_phone360dpAt115Scale_preservesFullPrivacyLabelVietnamese() {
        assertSingleRowNoClip(userUiScale = 1.15f, expectedPrivacyText = "RIÊNG TƯ", expectedOnText = "BẬT")
    }

    @Test
    @Config(qualifiers = "vi-rVN-w360dp-h780dp-xhdpi")
    fun topBar_phone360dpAt125Scale_preservesFullPrivacyLabelVietnamese() {
        assertSingleRowNoClip(userUiScale = 1.25f, expectedPrivacyText = "RIÊNG TƯ", expectedOnText = "BẬT")
    }

    @Test
    @Config(qualifiers = "w320dp-h640dp-xhdpi")
    fun topBar_extremeOverflow320dpAt125ScaleAnd130FontScale_triggersTier3English() {
        assertTier3TwoRow(
            expectedPrivacyText = "PRIVACY",
            expectedOnText = "ON"
        )
    }

    @Test
    @Config(qualifiers = "vi-rVN-w320dp-h640dp-xhdpi")
    fun topBar_extremeOverflow320dpAt125ScaleAnd130FontScale_triggersTier3Vietnamese() {
        assertTier3TwoRow(
            expectedPrivacyText = "RIÊNG TƯ",
            expectedOnText = "BẬT"
        )
    }

    @Test
    @Config(qualifiers = "vi-rVN-w360dp-h780dp-xhdpi")
    fun topBar_extremeOverflow360dpAt125ScaleAnd130FontScale_triggersTier3Vietnamese() {
        assertTier3TwoRow(
            expectedPrivacyText = "RIÊNG TƯ",
            expectedOnText = "BẬT"
        )
    }

    private fun assertTier1SingleRow(
        userUiScale: Float,
        expectedPrivacyText: String,
        expectedOnText: String
    ) {
        var viewportWidthDp = 0.dp
        composeRule.setContent {
            EinkTheme(userUiScale = userUiScale) {
                val profile = LocalBooxUiProfile.current
                val cappedUserScale = profile.userUiScale.coerceAtMost(1.15f)
                viewportWidthDp = (profile.rawPortraitWidthDp / (profile.baseUiScale * cappedUserScale)).dp
                BookCoverTopBar(
                    isAppEnabled = true,
                    onToggleAppEnabled = {},
                    isPrivacyModeEnabled = false,
                    onTogglePrivacyMode = {}
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag(UiTestTags.TOP_BAR_PRIVACY_ICON, useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText(expectedPrivacyText, useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText(expectedOnText, useUnmergedTree = true).assertIsDisplayed()

        val wordmarkBounds = composeRule.onNodeWithTag(UiTestTags.TOP_BAR_WORDMARK).assertIsDisplayed().getUnclippedBoundsInRoot()
        val privacyBounds = composeRule.onNodeWithTag(UiTestTags.TOP_BAR_PRIVACY_BUTTON).assertIsDisplayed().getUnclippedBoundsInRoot()
        val switchBounds = composeRule.onNodeWithTag(UiTestTags.TOP_BAR_POWER_SWITCH).assertIsDisplayed().getUnclippedBoundsInRoot()
        val thumbBounds = composeRule.onNodeWithTag(UiTestTags.TOP_BAR_POWER_THUMB, useUnmergedTree = true).assertIsDisplayed().getUnclippedBoundsInRoot()
        composeRule.onNodeWithTag(UiTestTags.TOP_BAR_POWER_THUMB_GRIP, useUnmergedTree = true).assertIsDisplayed()
        assertTrue("Spacious 7\" header should use 34dp thumb height (${thumbBounds.height})", thumbBounds.height >= 33.dp)
        assertTrue("Spacious 7\" header should use 24dp thumb width (${thumbBounds.width})", thumbBounds.width in 23.dp..25.dp)
        assertTrue("Spacious 7\" thumb must be vertical rectangle (${thumbBounds.width}x${thumbBounds.height})", thumbBounds.height > thumbBounds.width)
        assertTrue("Spacious 7\" header should use 70dp row height (switch top=${switchBounds.top})", switchBounds.top >= 10.dp)
        assertTrue("Wordmark overlaps privacy at $userUiScale", wordmarkBounds.right <= privacyBounds.left)
        assertTrue("Privacy overlaps switch at $userUiScale", privacyBounds.right <= switchBounds.left)
        assertTrue("Switch clipped at $userUiScale (${switchBounds.right} > $viewportWidthDp)", switchBounds.right <= viewportWidthDp + 0.5.dp)
        assertTrue("Privacy and switch must share single row at $userUiScale", kotlin.math.abs(privacyBounds.top.value - switchBounds.top.value) <= 2f)
    }

    private fun assertSingleRowNoClip(
        userUiScale: Float,
        expectedPrivacyText: String,
        expectedOnText: String
    ) {
        var viewportWidthDp = 0.dp
        composeRule.setContent {
            EinkTheme(userUiScale = userUiScale) {
                val profile = LocalBooxUiProfile.current
                val cappedUserScale = profile.userUiScale.coerceAtMost(1.15f)
                viewportWidthDp = (profile.rawPortraitWidthDp / (profile.baseUiScale * cappedUserScale)).dp
                BookCoverTopBar(
                    isAppEnabled = true,
                    onToggleAppEnabled = {},
                    isPrivacyModeEnabled = false,
                    onTogglePrivacyMode = {}
                )
            }
        }
        composeRule.waitForIdle()

        val wordmarkBounds = composeRule.onNodeWithTag(UiTestTags.TOP_BAR_WORDMARK).assertIsDisplayed().getUnclippedBoundsInRoot()
        val privacyBounds = composeRule.onNodeWithTag(UiTestTags.TOP_BAR_PRIVACY_BUTTON).assertIsDisplayed().getUnclippedBoundsInRoot()
        val switchBounds = composeRule.onNodeWithTag(UiTestTags.TOP_BAR_POWER_SWITCH).assertIsDisplayed().getUnclippedBoundsInRoot()
        composeRule.onNodeWithText(expectedPrivacyText, useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText(expectedOnText, useUnmergedTree = true).assertIsDisplayed()

        assertTrue("Wordmark overlaps privacy at $userUiScale (${wordmarkBounds.right} > ${privacyBounds.left})", wordmarkBounds.right <= privacyBounds.left + 0.5.dp)
        assertTrue("Privacy overlaps switch at $userUiScale (${privacyBounds.right} > ${switchBounds.left})", privacyBounds.right <= switchBounds.left + 0.5.dp)
        assertTrue("Switch clipped at $userUiScale (${switchBounds.right} > $viewportWidthDp)", switchBounds.right <= viewportWidthDp + 0.5.dp)
        assertTrue("Expected single row at $userUiScale (${privacyBounds.top} vs ${switchBounds.top})", kotlin.math.abs(privacyBounds.top.value - switchBounds.top.value) <= 2f)
    }

    private fun assertTier3TwoRow(
        expectedPrivacyText: String,
        expectedOnText: String
    ) {
        val userUiScale = 1.25f
        val systemFontScale = 1.3f
        var viewportWidthDp = 0.dp
        composeRule.setContent {
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(density = baseDensity.density, fontScale = systemFontScale)
            ) {
                EinkTheme(userUiScale = userUiScale) {
                    val profile = LocalBooxUiProfile.current
                    val cappedUserScale = profile.userUiScale.coerceAtMost(1.15f)
                    viewportWidthDp = (profile.rawPortraitWidthDp / (profile.baseUiScale * cappedUserScale)).dp
                    BookCoverTopBar(
                        isAppEnabled = true,
                        onToggleAppEnabled = {},
                        isPrivacyModeEnabled = false,
                        onTogglePrivacyMode = {}
                    )
                }
            }
        }
        composeRule.waitForIdle()

        val wordmarkBounds = composeRule.onNodeWithTag(UiTestTags.TOP_BAR_WORDMARK).assertIsDisplayed().getUnclippedBoundsInRoot()
        val switchBounds = composeRule.onNodeWithTag(UiTestTags.TOP_BAR_POWER_SWITCH).assertIsDisplayed().getUnclippedBoundsInRoot()
        val privacyBounds = composeRule.onNodeWithTag(UiTestTags.TOP_BAR_PRIVACY_BUTTON).assertIsDisplayed().getUnclippedBoundsInRoot()
        composeRule.onNodeWithTag(UiTestTags.TOP_BAR_PRIVACY_ICON, useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText(expectedPrivacyText, useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText(expectedOnText, useUnmergedTree = true).assertIsDisplayed()

        assertTrue("Row 1 wordmark overlaps switch (${wordmarkBounds.right} > ${switchBounds.left})", wordmarkBounds.right <= switchBounds.left + 0.5.dp)
        assertTrue("Row 1 switch clipped (${switchBounds.right} > $viewportWidthDp)", switchBounds.right <= viewportWidthDp + 0.5.dp)
        assertTrue(
            "Tier 3 privacy button must wrap onto Row 2 (${privacyBounds.top} < ${switchBounds.bottom})",
            privacyBounds.top >= switchBounds.bottom - 2.dp
        )
        assertTrue(
            "Tier 3 privacy button must span near full width (${privacyBounds.width} of $viewportWidthDp)",
            privacyBounds.width >= viewportWidthDp * 0.85f
        )
        assertTrue("Row 2 privacy clipped (${privacyBounds.right} > $viewportWidthDp)", privacyBounds.right <= viewportWidthDp + 0.5.dp)
    }

    @Test
    @Config(qualifiers = "w360dp-h780dp-xhdpi")
    fun topBar_phone360dp_dynamicScaleSwitchFrom100To115And125_adaptsImmediatelyOnFirstPress() {
        var userScale by mutableFloatStateOf(1.0f)
        var viewportWidthDp = 0.dp
        composeRule.setContent {
            EinkTheme(userUiScale = userScale) {
                val profile = LocalBooxUiProfile.current
                val cappedUserScale = profile.userUiScale.coerceAtMost(1.15f)
                viewportWidthDp = (profile.rawPortraitWidthDp / (profile.baseUiScale * cappedUserScale)).dp
                BookCoverTopBar(
                    isAppEnabled = true,
                    onToggleAppEnabled = {},
                    isPrivacyModeEnabled = false,
                    onTogglePrivacyMode = {}
                )
            }
        }
        composeRule.waitForIdle()

        // Initial 100% state -> Tier 1 with privacy icon
        composeRule.onNodeWithTag(UiTestTags.TOP_BAR_PRIVACY_ICON, useUnmergedTree = true).assertIsDisplayed()
        val initialWordmark = composeRule.onNodeWithTag(UiTestTags.TOP_BAR_WORDMARK).assertIsDisplayed().getUnclippedBoundsInRoot()
        val initialPrivacy = composeRule.onNodeWithTag(UiTestTags.TOP_BAR_PRIVACY_BUTTON).assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue("100% wordmark overlaps privacy", initialWordmark.right <= initialPrivacy.left + 0.5.dp)

        // Switch 100% -> 115% -> must adapt immediately on first press (Tier 2, no icon, no squeezed wordmark)
        userScale = 1.15f
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(UiTestTags.TOP_BAR_PRIVACY_ICON, useUnmergedTree = true).assertDoesNotExist()
        composeRule.onNodeWithText("PRIVACY", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("ON", useUnmergedTree = true).assertIsDisplayed()
        val w115 = composeRule.onNodeWithTag(UiTestTags.TOP_BAR_WORDMARK).assertIsDisplayed().getUnclippedBoundsInRoot()
        val p115 = composeRule.onNodeWithTag(UiTestTags.TOP_BAR_PRIVACY_BUTTON).assertIsDisplayed().getUnclippedBoundsInRoot()
        val s115 = composeRule.onNodeWithTag(UiTestTags.TOP_BAR_POWER_SWITCH).assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue("115% wordmark squeezed/truncated (${w115.width})", w115.width >= 75.dp)
        assertTrue("115% wordmark overlaps privacy", w115.right <= p115.left + 0.5.dp)
        assertTrue("115% privacy overlaps switch", p115.right <= s115.left + 0.5.dp)
        assertTrue("115% switch clipped (${s115.right} > $viewportWidthDp)", s115.right <= viewportWidthDp + 0.5.dp)
        assertTrue("115% expected single row", kotlin.math.abs(p115.top.value - s115.top.value) <= 2f)

        // Switch 115% -> 125% -> same clean Tier 2 layout
        userScale = 1.25f
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(UiTestTags.TOP_BAR_PRIVACY_ICON, useUnmergedTree = true).assertDoesNotExist()
        composeRule.onNodeWithText("PRIVACY", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("ON", useUnmergedTree = true).assertIsDisplayed()
        val w125 = composeRule.onNodeWithTag(UiTestTags.TOP_BAR_WORDMARK).assertIsDisplayed().getUnclippedBoundsInRoot()
        val p125 = composeRule.onNodeWithTag(UiTestTags.TOP_BAR_PRIVACY_BUTTON).assertIsDisplayed().getUnclippedBoundsInRoot()
        val s125 = composeRule.onNodeWithTag(UiTestTags.TOP_BAR_POWER_SWITCH).assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue("125% wordmark squeezed/truncated (${w125.width})", w125.width >= 75.dp)
        assertTrue("125% wordmark overlaps privacy", w125.right <= p125.left + 0.5.dp)
        assertTrue("125% privacy overlaps switch", p125.right <= s125.left + 0.5.dp)
        assertTrue("125% switch clipped (${s125.right} > $viewportWidthDp)", s125.right <= viewportWidthDp + 0.5.dp)
        assertTrue("125% expected single row", kotlin.math.abs(p125.top.value - s125.top.value) <= 2f)

        // Switch back 125% -> 100% -> restores Tier 1 icon
        userScale = 1.0f
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(UiTestTags.TOP_BAR_PRIVACY_ICON, useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w632dp-h840dp-xhdpi")
    fun topBarPrivacyButton_dimsWhenAppIsOffAndRemainsClickable() {
        val offPrivacyOff = resolvePrivacyButtonStyle(isAppEnabled = false, isPrivacyModeEnabled = false)
        assertEquals(EinkLightGray, offPrivacyOff.backgroundColor)
        assertEquals(EinkSecondaryGray, offPrivacyOff.borderColor)
        assertEquals(EinkSecondaryGray, offPrivacyOff.contentColor)
        assertEquals(1.5.dp, offPrivacyOff.borderWidth)

        val offPrivacyOn = resolvePrivacyButtonStyle(isAppEnabled = false, isPrivacyModeEnabled = true)
        assertEquals(EinkLightGray, offPrivacyOn.backgroundColor)
        assertEquals(EinkSecondaryGray, offPrivacyOn.borderColor)
        assertEquals(EinkSecondaryGray, offPrivacyOn.contentColor)
        assertEquals(1.5.dp, offPrivacyOn.borderWidth)

        val onPrivacyOff = resolvePrivacyButtonStyle(isAppEnabled = true, isPrivacyModeEnabled = false)
        assertEquals(EinkWhite, onPrivacyOff.backgroundColor)
        assertEquals(EinkBlack, onPrivacyOff.borderColor)
        assertEquals(EinkBlack, onPrivacyOff.contentColor)
        assertEquals(2.dp, onPrivacyOff.borderWidth)

        val onPrivacyOn = resolvePrivacyButtonStyle(isAppEnabled = true, isPrivacyModeEnabled = true)
        assertEquals(EinkBlack, onPrivacyOn.backgroundColor)
        assertEquals(EinkBlack, onPrivacyOn.borderColor)
        assertEquals(EinkWhite, onPrivacyOn.contentColor)
        assertEquals(2.dp, onPrivacyOn.borderWidth)

        var clicks = 0
        composeRule.setContent {
            EinkTheme {
                BookCoverTopBar(
                    isAppEnabled = false,
                    onToggleAppEnabled = {},
                    isPrivacyModeEnabled = true,
                    onTogglePrivacyMode = { clicks++ }
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag(UiTestTags.TOP_BAR_PRIVACY_BUTTON)
            .assertIsDisplayed()
            .performClick()
        assertEquals(1, clicks)
    }

    @Test
    @Config(qualifiers = "w412dp-h824dp-xxhdpi")
    fun ownerInfoModal_palmaAt125Percent_fitsFooterClearAndSaveWithoutClipping() {
        var viewportWidthDp = 0.dp
        composeRule.setContent {
            EinkTheme(userUiScale = 1.25f) {
                val profile = LocalBooxUiProfile.current
                viewportWidthDp = profile.effectiveWidthDp.dp
                com.naofunyan.bookcover.ui.screens.SettingsOwnerInfoModal(
                    initialText = "If found: alex@example.com",
                    initialPosition = com.naofunyan.bookcover.preferences.OwnerInfoPosition.BOTTOM,
                    onSave = { _, _ -> },
                    onDismiss = {}
                )
            }
        }
        composeRule.waitForIdle()

        val clearBounds = composeRule.onNodeWithTag(UiTestTags.SETTINGS_OWNER_INFO_CLEAR_BTN)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        val saveBounds = composeRule.onNodeWithTag(UiTestTags.SETTINGS_OWNER_INFO_SAVE_BTN)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        assertTrue("CLEAR overlaps SAVE ($clearBounds vs $saveBounds)", clearBounds.right <= saveBounds.left)
        assertTrue("SAVE clipped past viewport ($saveBounds vs $viewportWidthDp)", saveBounds.right <= viewportWidthDp + 0.5.dp)
    }

    @Test
    @Config(qualifiers = "w412dp-h824dp-xxhdpi")
    fun typographicStyleStepperAndDialog_palmaAt125PercentEn_fitsWithoutClipping() {
        var viewportWidthDp = 0.dp
        val bmp = UiTestFixtures.samplePreviewBitmap(width = 180, height = 240)
        composeRule.setContent {
            EinkTheme(userUiScale = 1.25f) {
                val profile = LocalBooxUiProfile.current
                viewportWidthDp = profile.effectiveWidthDp.dp
                CoverScreen(
                    state = UiTestFixtures.sampleUiState(
                        profile = UiTestFixtures.sampleProfile(
                            model = "Palma",
                            panelWidth = 824,
                            panelHeight = 1648
                        ),
                        renderConfig = RenderConfig(
                            fallbackMode = FallbackMode.TYPOGRAPHIC_COVER,
                            typographicStyle = TypographicStyle.SWISS_GRID
                        ),
                        renderedResult = UiTestFixtures.sampleRenderedResult(bmp).copy(
                            sourceFormat = "TYPOGRAPHIC_COVER",
                            isFallback = true
                        ),
                        appUiScale = 1.25f
                    ).copy(isActiveBookCoverless = true),
                    callbacks = UiTestFixtures.noopCallbacks()
                )
            }
        }
        composeRule.waitForIdle()

        val prevBounds = composeRule.onNodeWithTag(UiTestTags.COVER_TYPO_STYLE_PREV)
            .performScrollTo()
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        val triggerBounds = composeRule.onNodeWithTag(UiTestTags.COVER_TYPO_STYLE_TRIGGER)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        val nextBounds = composeRule.onNodeWithTag(UiTestTags.COVER_TYPO_STYLE_NEXT)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()

        assertTrue("prev overlaps trigger ($prevBounds vs $triggerBounds)", prevBounds.right <= triggerBounds.left + 2.dp)
        assertTrue("trigger overlaps next ($triggerBounds vs $nextBounds)", triggerBounds.right <= nextBounds.left + 2.dp)
        assertTrue("next clipped past viewport ($nextBounds vs $viewportWidthDp)", nextBounds.right <= viewportWidthDp + 0.5.dp)

        composeRule.onNodeWithTag(UiTestTags.COVER_TYPO_STYLE_TRIGGER).performClick()
        composeRule.waitForIdle()
        val dialogBounds = composeRule.onNodeWithTag(UiTestTags.COVER_TYPO_STYLE_DIALOG)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        assertTrue("dialog clipped past viewport ($dialogBounds vs $viewportWidthDp)", dialogBounds.right <= viewportWidthDp + 0.5.dp)
        val classicOptionBounds = composeRule.onNodeWithTag(UiTestTags.coverTypoStyleOption(TypographicStyle.CLASSIC.name))
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        val posterOptionBounds = composeRule.onNodeWithTag(UiTestTags.coverTypoStyleOption(TypographicStyle.POSTER.name))
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        assertTrue("POSTER option clipped past viewport ($posterOptionBounds vs $viewportWidthDp)", posterOptionBounds.right <= viewportWidthDp + 0.5.dp)
        assertEquals(
            "Page 1 row 1 and row 2 cards must share uniform height",
            classicOptionBounds.height.value,
            posterOptionBounds.height.value,
            0.5f
        )

        // Verify pagination bar fits cleanly without overlap on Palma @ 125%
        val pagePrevBounds = composeRule.onNodeWithTag(UiTestTags.COVER_TYPO_STYLE_PAGE_PREV)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        val pageIndBounds = composeRule.onNodeWithTag(UiTestTags.COVER_TYPO_STYLE_PAGE_INDICATOR)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        val pageNextBounds = composeRule.onNodeWithTag(UiTestTags.COVER_TYPO_STYLE_PAGE_NEXT)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        assertTrue("page prev overlaps indicator ($pagePrevBounds vs $pageIndBounds)", pagePrevBounds.right <= pageIndBounds.left + 1.dp)
        assertTrue("page indicator overlaps next ($pageIndBounds vs $pageNextBounds)", pageIndBounds.right <= pageNextBounds.left + 1.dp)
        assertTrue("page next clipped past dialog ($pageNextBounds vs $dialogBounds)", pageNextBounds.right <= dialogBounds.right + 0.5.dp)

        // Flip to page 2 without scrolling and verify dialog height & pagination bar Y remain locked
        composeRule.onNodeWithTag(UiTestTags.COVER_TYPO_STYLE_PAGE_NEXT).performClick()
        composeRule.waitForIdle()
        val page2DialogBounds = composeRule.onNodeWithTag(UiTestTags.COVER_TYPO_STYLE_DIALOG)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        val page2NextBounds = composeRule.onNodeWithTag(UiTestTags.COVER_TYPO_STYLE_PAGE_NEXT)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        assertEquals(
            "Dialog height must stay identical when switching pages ($dialogBounds vs $page2DialogBounds)",
            dialogBounds.height.value,
            page2DialogBounds.height.value,
            0.5f
        )
        assertEquals(
            "Pagination button top Y must stay locked when switching pages ($pageNextBounds vs $page2NextBounds)",
            pageNextBounds.top.value,
            page2NextBounds.top.value,
            0.5f
        )
        val literaryOptionBounds = composeRule.onNodeWithTag(UiTestTags.coverTypoStyleOption(TypographicStyle.LITERARY.name))
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        assertTrue("LITERARY option clipped past viewport ($literaryOptionBounds vs $viewportWidthDp)", literaryOptionBounds.right <= viewportWidthDp + 0.5.dp)
        val artDecoOptionBounds = composeRule.onNodeWithTag(UiTestTags.coverTypoStyleOption(TypographicStyle.ART_DECO.name))
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        assertTrue("ART_DECO option clipped past viewport ($artDecoOptionBounds vs $viewportWidthDp)", artDecoOptionBounds.right <= viewportWidthDp + 0.5.dp)
        val obiOptionBounds = composeRule.onNodeWithTag(UiTestTags.coverTypoStyleOption(TypographicStyle.OBI.name))
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        assertTrue("OBI option clipped past viewport ($obiOptionBounds vs $viewportWidthDp)", obiOptionBounds.right <= viewportWidthDp + 0.5.dp)
        assertEquals(
            "Page 1 and Page 2 cards must share identical height",
            classicOptionBounds.height.value,
            obiOptionBounds.height.value,
            0.5f
        )
    }

    @Test
    @Config(qualifiers = "vi-rVN-w412dp-h824dp-xxhdpi")
    fun typographicStyleStepperAndDialog_palmaAt125PercentVi_fitsWithoutClipping() {
        var viewportWidthDp = 0.dp
        val bmp = UiTestFixtures.samplePreviewBitmap(width = 180, height = 240)
        composeRule.setContent {
            EinkTheme(userUiScale = 1.25f) {
                val profile = LocalBooxUiProfile.current
                viewportWidthDp = profile.effectiveWidthDp.dp
                CoverScreen(
                    state = UiTestFixtures.sampleUiState(
                        profile = UiTestFixtures.sampleProfile(
                            model = "Palma",
                            panelWidth = 824,
                            panelHeight = 1648
                        ),
                        renderConfig = RenderConfig(
                            fallbackMode = FallbackMode.TYPOGRAPHIC_COVER,
                            typographicStyle = TypographicStyle.SWISS_GRID
                        ),
                        renderedResult = UiTestFixtures.sampleRenderedResult(bmp).copy(
                            sourceFormat = "TYPOGRAPHIC_COVER",
                            isFallback = true
                        ),
                        selectedLanguageCode = "VI",
                        appUiScale = 1.25f
                    ).copy(isActiveBookCoverless = true),
                    callbacks = UiTestFixtures.noopCallbacks()
                )
            }
        }
        composeRule.waitForIdle()

        val prevBounds = composeRule.onNodeWithTag(UiTestTags.COVER_TYPO_STYLE_PREV)
            .performScrollTo()
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        val triggerBounds = composeRule.onNodeWithTag(UiTestTags.COVER_TYPO_STYLE_TRIGGER)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        val nextBounds = composeRule.onNodeWithTag(UiTestTags.COVER_TYPO_STYLE_NEXT)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()

        assertTrue("VI prev overlaps trigger ($prevBounds vs $triggerBounds)", prevBounds.right <= triggerBounds.left + 2.dp)
        assertTrue("VI trigger overlaps next ($triggerBounds vs $nextBounds)", triggerBounds.right <= nextBounds.left + 2.dp)
        assertTrue("VI next clipped past viewport ($nextBounds vs $viewportWidthDp)", nextBounds.right <= viewportWidthDp + 0.5.dp)

        composeRule.onNodeWithTag(UiTestTags.COVER_TYPO_STYLE_TRIGGER).performClick()
        composeRule.waitForIdle()
        val dialogBounds = composeRule.onNodeWithTag(UiTestTags.COVER_TYPO_STYLE_DIALOG)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        assertTrue("VI dialog clipped past viewport ($dialogBounds vs $viewportWidthDp)", dialogBounds.right <= viewportWidthDp + 0.5.dp)
        val posterOptionBounds = composeRule.onNodeWithTag(UiTestTags.coverTypoStyleOption(TypographicStyle.POSTER.name))
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        assertTrue("VI POSTER option clipped past viewport ($posterOptionBounds vs $viewportWidthDp)", posterOptionBounds.right <= viewportWidthDp + 0.5.dp)

        val pagePrevBounds = composeRule.onNodeWithTag(UiTestTags.COVER_TYPO_STYLE_PAGE_PREV)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        val pageIndBounds = composeRule.onNodeWithTag(UiTestTags.COVER_TYPO_STYLE_PAGE_INDICATOR)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        val pageNextBounds = composeRule.onNodeWithTag(UiTestTags.COVER_TYPO_STYLE_PAGE_NEXT)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        assertTrue("VI page prev overlaps indicator ($pagePrevBounds vs $pageIndBounds)", pagePrevBounds.right <= pageIndBounds.left + 1.dp)
        assertTrue("VI page indicator overlaps next ($pageIndBounds vs $pageNextBounds)", pageIndBounds.right <= pageNextBounds.left + 1.dp)
        assertTrue("VI page next clipped past dialog ($pageNextBounds vs $dialogBounds)", pageNextBounds.right <= dialogBounds.right + 0.5.dp)

        composeRule.onNodeWithTag(UiTestTags.COVER_TYPO_STYLE_PAGE_NEXT).performClick()
        composeRule.waitForIdle()
        val page2DialogBounds = composeRule.onNodeWithTag(UiTestTags.COVER_TYPO_STYLE_DIALOG)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        val page2NextBounds = composeRule.onNodeWithTag(UiTestTags.COVER_TYPO_STYLE_PAGE_NEXT)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        assertEquals(
            "VI dialog height must stay identical when switching pages ($dialogBounds vs $page2DialogBounds)",
            dialogBounds.height.value,
            page2DialogBounds.height.value,
            0.5f
        )
        assertEquals(
            "VI pagination button top Y must stay locked when switching pages ($pageNextBounds vs $page2NextBounds)",
            pageNextBounds.top.value,
            page2NextBounds.top.value,
            0.5f
        )
        val literaryOptionBounds = composeRule.onNodeWithTag(UiTestTags.coverTypoStyleOption(TypographicStyle.LITERARY.name))
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        assertTrue("VI LITERARY option clipped past viewport ($literaryOptionBounds vs $viewportWidthDp)", literaryOptionBounds.right <= viewportWidthDp + 0.5.dp)
        val artDecoOptionBounds = composeRule.onNodeWithTag(UiTestTags.coverTypoStyleOption(TypographicStyle.ART_DECO.name))
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        assertTrue("VI ART_DECO option clipped past viewport ($artDecoOptionBounds vs $viewportWidthDp)", artDecoOptionBounds.right <= viewportWidthDp + 0.5.dp)
        val obiOptionBounds = composeRule.onNodeWithTag(UiTestTags.coverTypoStyleOption(TypographicStyle.OBI.name))
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        assertTrue("VI OBI option clipped past viewport ($obiOptionBounds vs $viewportWidthDp)", obiOptionBounds.right <= viewportWidthDp + 0.5.dp)
        assertEquals(
            "VI Page 1 and Page 2 cards must share identical height",
            posterOptionBounds.height.value,
            obiOptionBounds.height.value,
            0.5f
        )
    }

    @Test
    @Config(qualifiers = "w824dp-h412dp-xxhdpi")
    fun typographicStylePickerDialog_palmaLandscape_staysWithinViewportAndPagesCleanly() {
        var viewportWidthDp = 0.dp
        val bmp = UiTestFixtures.samplePreviewBitmap(width = 180, height = 240)
        composeRule.setContent {
            EinkTheme {
                val profile = LocalBooxUiProfile.current
                viewportWidthDp = profile.effectiveWidthDp.dp
                CoverScreen(
                    state = UiTestFixtures.sampleUiState(
                        profile = UiTestFixtures.sampleProfile(
                            model = "Palma",
                            panelWidth = 824,
                            panelHeight = 1648
                        ),
                        renderConfig = RenderConfig(
                            fallbackMode = FallbackMode.TYPOGRAPHIC_COVER,
                            typographicStyle = TypographicStyle.CLASSIC
                        ),
                        renderedResult = UiTestFixtures.sampleRenderedResult(bmp).copy(
                            sourceFormat = "TYPOGRAPHIC_COVER",
                            isFallback = true
                        )
                    ).copy(isActiveBookCoverless = true),
                    callbacks = UiTestFixtures.noopCallbacks()
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag(UiTestTags.COVER_TYPO_STYLE_TRIGGER)
            .performScrollTo()
            .performClick()
        composeRule.waitForIdle()

        val dialogBounds = composeRule.onNodeWithTag(UiTestTags.COVER_TYPO_STYLE_DIALOG)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        assertTrue(
            "Landscape dialog clipped horizontally ($dialogBounds vs $viewportWidthDp)",
            dialogBounds.right <= viewportWidthDp + 0.5.dp
        )
        assertTrue(
            "Landscape dialog clipped vertically ($dialogBounds vs 412.dp)",
            dialogBounds.bottom <= 412.dp + 0.5.dp
        )

        // Pagination footer stays pinned and visible inside the short 412dp landscape height
        val pagePrevBounds = composeRule.onNodeWithTag(UiTestTags.COVER_TYPO_STYLE_PAGE_PREV)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        val pageIndBounds = composeRule.onNodeWithTag(UiTestTags.COVER_TYPO_STYLE_PAGE_INDICATOR)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        val pageNextBounds = composeRule.onNodeWithTag(UiTestTags.COVER_TYPO_STYLE_PAGE_NEXT)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        assertTrue("Landscape prev overlaps indicator", pagePrevBounds.right <= pageIndBounds.left + 1.dp)
        assertTrue("Landscape indicator overlaps next", pageIndBounds.right <= pageNextBounds.left + 1.dp)
        assertTrue("Landscape next clipped below viewport ($pageNextBounds)", pageNextBounds.bottom <= 412.dp + 0.5.dp)

        // Flip to page 2 cleanly in landscape and verify page 2 items & locked height
        composeRule.onNodeWithTag(UiTestTags.COVER_TYPO_STYLE_PAGE_NEXT).performClick()
        composeRule.waitForIdle()
        val page2DialogBounds = composeRule.onNodeWithTag(UiTestTags.COVER_TYPO_STYLE_DIALOG)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        assertEquals(
            "Landscape dialog height must stay identical across pages",
            dialogBounds.height.value,
            page2DialogBounds.height.value,
            0.5f
        )
        composeRule.onNodeWithTag(UiTestTags.coverTypoStyleOption(TypographicStyle.LITERARY.name))
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithTag(UiTestTags.coverTypoStyleOption(TypographicStyle.OBI.name))
            .performScrollTo()
            .assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w840dp-h560dp-xhdpi")
    fun lockedOverlay_tablet7LandscapeSideBySide_keepsAllThreeElementsUnclippedInsideCanvas() {
        val bmp = UiTestFixtures.samplePreviewBitmap(width = 300, height = 420)
        composeRule.setContent {
            EinkTheme {
                CoverScreen(
                    state = UiTestFixtures.sampleUiState(
                        profile = UiTestFixtures.sampleProfile(
                            model = "GoColor7",
                            panelWidth = 1264,
                            panelHeight = 1680
                        ),
                        renderedResult = UiTestFixtures.sampleRenderedResult(bmp),
                        forceFallbackPreview = false,
                        isActiveBookForceFallback = true
                    ),
                    callbacks = UiTestFixtures.noopCallbacks()
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag(UiTestTags.COVER_LANDSCAPE_SIDE_BY_SIDE).assertIsDisplayed()
        val canvasBounds = composeRule.onNodeWithTag(UiTestTags.COVER_PREVIEW_CANVAS)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        val overlayBounds = composeRule.onNodeWithTag(UiTestTags.COVER_LOCKED_OVERLAY)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        val ctaBounds = composeRule.onNodeWithTag(UiTestTags.COVER_LOCKED_RESTORE_CTA)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()

        composeRule.onNodeWithText("USING FALLBACK").assertIsDisplayed()
        composeRule.onNodeWithText(
            ApplicationProvider.getApplicationContext<Context>().getString(R.string.preview_locked_fallback_desc)
        ).assertIsDisplayed()
        composeRule.onNodeWithText("RESTORE COVER").assertIsDisplayed()

        assertTrue("Overlay left clipped ($overlayBounds vs $canvasBounds)", overlayBounds.left >= canvasBounds.left - 0.5.dp)
        assertTrue("Overlay right clipped ($overlayBounds vs $canvasBounds)", overlayBounds.right <= canvasBounds.right + 0.5.dp)
        assertTrue("Overlay top clipped ($overlayBounds vs $canvasBounds)", overlayBounds.top >= canvasBounds.top - 0.5.dp)
        assertTrue("Overlay bottom clipped ($overlayBounds vs $canvasBounds)", overlayBounds.bottom <= canvasBounds.bottom + 0.5.dp)
        assertTrue("Restore CTA clipped below overlay ($ctaBounds vs $overlayBounds)", ctaBounds.bottom <= overlayBounds.bottom + 0.5.dp)
        composeRule.onNodeWithTag(UiTestTags.COVER_ROTATE_RIGHT).assertDoesNotExist()
        composeRule.onNodeWithTag(UiTestTags.COVER_FULLSCREEN_TRIGGER).assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = "w412dp-h824dp-xxhdpi")
    fun perBookControlsAndLockedOverlay_palmaAt125PercentEn_fitWithoutClipping() {
        var viewportWidthDp = 0.dp
        var forceFallbackPreview by mutableStateOf(false)
        var isActiveBookForceFallback by mutableStateOf(false)
        var isRenderedFallback by mutableStateOf(false)
        var sourceFormat by mutableStateOf("CBZ")
        var activeBookCoverPageIndex by mutableStateOf<Int?>(null)
        val bmp = UiTestFixtures.samplePreviewBitmap(width = 300, height = 420)

        composeRule.setContent {
            EinkTheme(userUiScale = 1.25f) {
                viewportWidthDp = LocalBooxUiProfile.current.effectiveWidthDp.dp
                CoverScreen(
                    state = UiTestFixtures.sampleUiState(
                        profile = UiTestFixtures.sampleProfile(
                            model = "Palma",
                            panelWidth = 824,
                            panelHeight = 1648
                        ),
                        renderedResult = UiTestFixtures.sampleRenderedResult(
                            bitmap = bmp,
                            sourceFormat = sourceFormat,
                            isFallback = isRenderedFallback,
                            coverPageIndex = 1,
                            totalCoverPages = 10,
                            autoDefaultCoverPageIndex = 1,
                            isSmartFrontCoverDefault = true
                        ),
                        forceFallbackPreview = forceFallbackPreview,
                        isActiveBookForceFallback = isActiveBookForceFallback,
                        activeBookCoverPageIndex = activeBookCoverPageIndex,
                        appUiScale = 1.25f
                    ),
                    callbacks = UiTestFixtures.noopCallbacks()
                )
            }
        }
        composeRule.waitForIdle()

        // 1. COVER PAGE stepper fits without overlap or viewport clipping, and FRONT/RESET keep locked vertical height
        val prevBounds = composeRule.onNodeWithTag(UiTestTags.COVER_PAGE_PREV)
            .performScrollTo()
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        val nextBounds = composeRule.onNodeWithTag(UiTestTags.COVER_PAGE_NEXT)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        val autoHintBounds = composeRule.onNodeWithTag(UiTestTags.COVER_PAGE_AUTO)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        val autoStepperBounds = composeRule.onNodeWithTag(UiTestTags.COVER_PAGE_STEPPER)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        assertTrue("Page prev overlaps next ($prevBounds vs $nextBounds)", prevBounds.right < nextBounds.left)
        assertTrue("Page next clipped ($nextBounds vs $viewportWidthDp)", nextBounds.right <= viewportWidthDp + 0.5.dp)
        assertTrue("FRONT label clipped ($autoHintBounds vs $viewportWidthDp)", autoHintBounds.right <= viewportWidthDp + 0.5.dp)

        composeRule.runOnUiThread { activeBookCoverPageIndex = 2 }
        composeRule.waitForIdle()
        val resetActionBounds = composeRule.onNodeWithTag(UiTestTags.COVER_PAGE_RESET)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        val resetStepperBounds = composeRule.onNodeWithTag(UiTestTags.COVER_PAGE_STEPPER)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        assertTrue("RESET action clipped ($resetActionBounds vs $viewportWidthDp)", resetActionBounds.right <= viewportWidthDp + 0.5.dp)
        assertEquals("EN FRONT/RESET height must match", autoHintBounds.height.value, resetActionBounds.height.value, 0.5f)
        assertEquals("EN stepper top Y must stay locked", autoStepperBounds.top.value, resetStepperBounds.top.value, 0.5f)

        // 2. USE FOR THIS BOOK row inside FALLBACK tab fits cleanly
        composeRule.runOnUiThread {
            forceFallbackPreview = true
            isRenderedFallback = true
            sourceFormat = "TYPOGRAPHIC_COVER"
        }
        composeRule.waitForIdle()
        val rowBounds = composeRule.onNodeWithTag(UiTestTags.COVER_FORCE_FALLBACK_ROW)
            .performScrollTo()
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        val switchBounds = composeRule.onNodeWithTag(UiTestTags.COVER_FORCE_FALLBACK_SWITCH)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        assertTrue("Fallback switch clipped ($switchBounds vs $viewportWidthDp)", switchBounds.right <= viewportWidthDp + 0.5.dp)
        assertTrue("Fallback row clipped ($rowBounds vs $viewportWidthDp)", rowBounds.right <= viewportWidthDp + 0.5.dp)
        composeRule.runOnUiThread { isActiveBookForceFallback = true }
        composeRule.waitForIdle()
        val onRowBounds = composeRule.onNodeWithTag(UiTestTags.COVER_FORCE_FALLBACK_ROW)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        assertEquals("EN fallback row height must stay locked across OFF/ON ($rowBounds vs $onRowBounds)", rowBounds.height.value, onRowBounds.height.value, 0.5f)
        composeRule.runOnUiThread { isActiveBookForceFallback = false }
        composeRule.waitForIdle()

        // 3. Locked COVER ART overlay keeps all 3 elements unclipped inside canvas
        composeRule.runOnUiThread {
            forceFallbackPreview = false
            isActiveBookForceFallback = true
            isRenderedFallback = false
            sourceFormat = "CBZ"
        }
        composeRule.waitForIdle()
        val canvasBounds = composeRule.onNodeWithTag(UiTestTags.COVER_PREVIEW_CANVAS)
            .performScrollTo()
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        val overlayBounds = composeRule.onNodeWithTag(UiTestTags.COVER_LOCKED_OVERLAY)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        composeRule.onNodeWithText("USING FALLBACK").assertIsDisplayed()
        composeRule.onNodeWithText(
            ApplicationProvider.getApplicationContext<Context>().getString(R.string.preview_locked_fallback_desc)
        ).assertIsDisplayed()
        val ctaBounds = composeRule.onNodeWithTag(UiTestTags.COVER_LOCKED_RESTORE_CTA)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        assertTrue("EN overlay exceeds canvas horizontally ($overlayBounds vs $canvasBounds)", overlayBounds.right <= canvasBounds.right + 0.5.dp)
        assertTrue("EN overlay exceeds canvas vertically ($overlayBounds vs $canvasBounds)", overlayBounds.bottom <= canvasBounds.bottom + 0.5.dp)
        assertTrue("EN CTA exceeds overlay ($ctaBounds vs $overlayBounds)", ctaBounds.bottom <= overlayBounds.bottom + 0.5.dp)
    }

    @Test
    @Config(qualifiers = "vi-rVN-w412dp-h824dp-xxhdpi")
    fun perBookControlsAndLockedOverlay_palmaAt125PercentVi_fitWithoutClipping() {
        var viewportWidthDp = 0.dp
        var forceFallbackPreview by mutableStateOf(false)
        var isActiveBookForceFallback by mutableStateOf(false)
        var isRenderedFallback by mutableStateOf(false)
        var sourceFormat by mutableStateOf("CBZ")
        var activeBookCoverPageIndex by mutableStateOf<Int?>(null)
        val bmp = UiTestFixtures.samplePreviewBitmap(width = 300, height = 420)

        composeRule.setContent {
            EinkTheme(userUiScale = 1.25f) {
                viewportWidthDp = LocalBooxUiProfile.current.effectiveWidthDp.dp
                CoverScreen(
                    state = UiTestFixtures.sampleUiState(
                        profile = UiTestFixtures.sampleProfile(
                            model = "Palma",
                            panelWidth = 824,
                            panelHeight = 1648
                        ),
                        renderedResult = UiTestFixtures.sampleRenderedResult(
                            bitmap = bmp,
                            sourceFormat = sourceFormat,
                            isFallback = isRenderedFallback,
                            coverPageIndex = 1,
                            totalCoverPages = 10,
                            autoDefaultCoverPageIndex = 1,
                            isSmartFrontCoverDefault = true
                        ),
                        selectedLanguageCode = "VI",
                        forceFallbackPreview = forceFallbackPreview,
                        isActiveBookForceFallback = isActiveBookForceFallback,
                        activeBookCoverPageIndex = activeBookCoverPageIndex,
                        appUiScale = 1.25f
                    ),
                    callbacks = UiTestFixtures.noopCallbacks()
                )
            }
        }
        composeRule.waitForIdle()

        // 1. Vietnamese COVER PAGE stepper with BÌA TRƯỚC fits cleanly and stays vertically locked across FRONT/RESET
        val stepperBounds = composeRule.onNodeWithTag(UiTestTags.COVER_PAGE_STEPPER)
            .performScrollTo()
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        val autoHintBounds = composeRule.onNodeWithTag(UiTestTags.COVER_PAGE_AUTO)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        assertTrue("VI stepper clipped ($stepperBounds vs $viewportWidthDp)", stepperBounds.right <= viewportWidthDp + 0.5.dp)
        assertTrue("VI FRONT label clipped ($autoHintBounds vs $viewportWidthDp)", autoHintBounds.right <= viewportWidthDp + 0.5.dp)
        composeRule.onNodeWithText(
            ApplicationProvider.getApplicationContext<Context>().getString(R.string.framing_cover_page_auto_front)
        ).assertIsDisplayed()

        composeRule.runOnUiThread { activeBookCoverPageIndex = 2 }
        composeRule.waitForIdle()
        val resetActionBounds = composeRule.onNodeWithTag(UiTestTags.COVER_PAGE_RESET)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        val resetStepperBounds = composeRule.onNodeWithTag(UiTestTags.COVER_PAGE_STEPPER)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        assertTrue("VI RESET action clipped ($resetActionBounds vs $viewportWidthDp)", resetActionBounds.right <= viewportWidthDp + 0.5.dp)
        assertEquals("VI FRONT/RESET height must match", autoHintBounds.height.value, resetActionBounds.height.value, 0.5f)
        assertEquals("VI stepper top Y must stay locked", stepperBounds.top.value, resetStepperBounds.top.value, 0.5f)

        // 2. Vietnamese USE FOR THIS BOOK switch fits cleanly
        composeRule.runOnUiThread {
            forceFallbackPreview = true
            isRenderedFallback = true
            sourceFormat = "TYPOGRAPHIC_COVER"
        }
        composeRule.waitForIdle()
        val viOffRowBounds = composeRule.onNodeWithTag(UiTestTags.COVER_FORCE_FALLBACK_ROW)
            .performScrollTo()
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        val switchBounds = composeRule.onNodeWithTag(UiTestTags.COVER_FORCE_FALLBACK_SWITCH)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        assertTrue("VI fallback switch clipped ($switchBounds vs $viewportWidthDp)", switchBounds.right <= viewportWidthDp + 0.5.dp)
        composeRule.runOnUiThread { isActiveBookForceFallback = true }
        composeRule.waitForIdle()
        val viOnRowBounds = composeRule.onNodeWithTag(UiTestTags.COVER_FORCE_FALLBACK_ROW)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        assertEquals("VI fallback row height must stay locked across OFF/ON ($viOffRowBounds vs $viOnRowBounds)", viOffRowBounds.height.value, viOnRowBounds.height.value, 0.5f)
        composeRule.runOnUiThread { isActiveBookForceFallback = false }
        composeRule.waitForIdle()

        // 3. Vietnamese Locked COVER ART overlay keeps all 3 elements unclipped inside canvas
        composeRule.runOnUiThread {
            forceFallbackPreview = false
            isActiveBookForceFallback = true
            isRenderedFallback = false
            sourceFormat = "CBZ"
        }
        composeRule.waitForIdle()
        val canvasBounds = composeRule.onNodeWithTag(UiTestTags.COVER_PREVIEW_CANVAS)
            .performScrollTo()
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        val overlayBounds = composeRule.onNodeWithTag(UiTestTags.COVER_LOCKED_OVERLAY)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        composeRule.onNodeWithText("ĐANG DÙNG BÌA THAY THẾ").assertIsDisplayed()
        composeRule.onNodeWithText(
            ApplicationProvider.getApplicationContext<Context>().getString(R.string.preview_locked_fallback_desc)
        ).assertIsDisplayed()
        val ctaBounds = composeRule.onNodeWithTag(UiTestTags.COVER_LOCKED_RESTORE_CTA)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        assertTrue("VI overlay exceeds canvas horizontally ($overlayBounds vs $canvasBounds)", overlayBounds.right <= canvasBounds.right + 0.5.dp)
        assertTrue("VI overlay exceeds canvas vertically ($overlayBounds vs $canvasBounds)", overlayBounds.bottom <= canvasBounds.bottom + 0.5.dp)
        assertTrue("VI CTA exceeds overlay ($ctaBounds vs $overlayBounds)", ctaBounds.bottom <= overlayBounds.bottom + 0.5.dp)
    }

    private fun assertPreviewFrameStableAcrossTabs(
        label: String,
        model: String,
        panelWidth: Int,
        panelHeight: Int,
        userUiScale: Float
    ) {
        var forceFallbackPreview by mutableStateOf(false)
        var isActiveBookForceFallback by mutableStateOf(false)
        var isRenderedFallback by mutableStateOf(false)
        var sourceFormat by mutableStateOf("CBZ")
        val bmp = UiTestFixtures.samplePreviewBitmap(width = 300, height = 440)

        composeRule.setContent {
            EinkTheme(userUiScale = userUiScale) {
                CoverScreen(
                    state = UiTestFixtures.sampleUiState(
                        profile = UiTestFixtures.sampleProfile(
                            model = model,
                            panelWidth = panelWidth,
                            panelHeight = panelHeight
                        ),
                        renderConfig = RenderConfig(
                            scaleMode = ScaleMode.CENTER_CROP,
                            fallbackMode = FallbackMode.TYPOGRAPHIC_COVER
                        ),
                        renderedResult = UiTestFixtures.sampleRenderedResult(
                            bitmap = bmp,
                            sourceFormat = sourceFormat,
                            isFallback = isRenderedFallback
                        ),
                        forceFallbackPreview = forceFallbackPreview,
                        isActiveBookForceFallback = isActiveBookForceFallback,
                        appUiScale = userUiScale
                    ),
                    callbacks = UiTestFixtures.noopCallbacks()
                )
            }
        }
        composeRule.waitForIdle()

        val artCanvasBounds = composeRule.onNodeWithTag(UiTestTags.COVER_PREVIEW_CANVAS)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()

        // Switch to FALLBACK (TYPOGRAPHIC_COVER: isAlignAdjustable = false)
        composeRule.runOnUiThread {
            forceFallbackPreview = true
            isRenderedFallback = true
            sourceFormat = "TYPOGRAPHIC_COVER"
        }
        composeRule.waitForIdle()
        val fallbackCanvasBounds = composeRule.onNodeWithTag(UiTestTags.COVER_PREVIEW_CANVAS)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()

        assertEquals("$label: width jumped on FALLBACK ($artCanvasBounds vs $fallbackCanvasBounds)", artCanvasBounds.width.value, fallbackCanvasBounds.width.value, 0.5f)
        assertEquals("$label: height jumped on FALLBACK ($artCanvasBounds vs $fallbackCanvasBounds)", artCanvasBounds.height.value, fallbackCanvasBounds.height.value, 0.5f)
        assertEquals("$label: left jumped on FALLBACK ($artCanvasBounds vs $fallbackCanvasBounds)", artCanvasBounds.left.value, fallbackCanvasBounds.left.value, 0.5f)
        assertEquals("$label: top jumped on FALLBACK ($artCanvasBounds vs $fallbackCanvasBounds)", artCanvasBounds.top.value, fallbackCanvasBounds.top.value, 0.5f)

        // Switch to locked-out COVER ART (showPreviewActions = false, isAlignAdjustable = false)
        composeRule.runOnUiThread {
            isActiveBookForceFallback = true
            forceFallbackPreview = false
            isRenderedFallback = false
            sourceFormat = "CBZ"
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(UiTestTags.COVER_ROTATE_RIGHT).assertDoesNotExist()
        composeRule.onNodeWithTag(UiTestTags.COVER_FULLSCREEN_TRIGGER).assertDoesNotExist()
        val lockedCanvasBounds = composeRule.onNodeWithTag(UiTestTags.COVER_PREVIEW_CANVAS)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()

        assertEquals("$label: width jumped on locked COVER ART ($artCanvasBounds vs $lockedCanvasBounds)", artCanvasBounds.width.value, lockedCanvasBounds.width.value, 0.5f)
        assertEquals("$label: height jumped on locked COVER ART ($artCanvasBounds vs $lockedCanvasBounds)", artCanvasBounds.height.value, lockedCanvasBounds.height.value, 0.5f)
        assertEquals("$label: left jumped on locked COVER ART ($artCanvasBounds vs $lockedCanvasBounds)", artCanvasBounds.left.value, lockedCanvasBounds.left.value, 0.5f)
    }

    @Test
    @Config(qualifiers = "w632dp-h840dp-xhdpi")
    fun previewCanvasFrame_wideTabletPortrait_locksWidthAcrossCoverArtFallbackAndLockedStates() =
        assertPreviewFrameStableAcrossTabs(
            label = "Go Color 7 Portrait",
            model = "GoColor7",
            panelWidth = 1264,
            panelHeight = 1680,
            userUiScale = 1.0f
        )

    @Test
    @Config(qualifiers = "w536dp-h724dp-xhdpi")
    fun previewCanvasFrame_scaledCompact_locksWidthAcrossCoverArtFallbackAndLockedStates() =
        assertPreviewFrameStableAcrossTabs(
            label = "Go 6 Portrait 125%",
            model = "Go6",
            panelWidth = 1072,
            panelHeight = 1448,
            userUiScale = 1.25f
        )
}
