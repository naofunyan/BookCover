package com.naofunyan.bookcover.ui

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import com.naofunyan.bookcover.preferences.ProgressOverlayStyle
import com.naofunyan.bookcover.preferences.RenderConfig
import com.naofunyan.bookcover.preferences.ScaleMode
import com.naofunyan.bookcover.ui.components.BookCoverBottomBar
import com.naofunyan.bookcover.ui.components.BookCoverTab
import com.naofunyan.bookcover.ui.components.BookCoverTopBar
import com.naofunyan.bookcover.ui.screens.CoverScreen
import com.naofunyan.bookcover.ui.screens.OnboardingScreen
import com.naofunyan.bookcover.ui.screens.SettingsScreen
import com.naofunyan.bookcover.ui.theme.EinkTheme
import com.naofunyan.bookcover.ui.theme.EinkWhite
import com.naofunyan.bookcover.ui.theme.LocalBooxUiProfile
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
}
