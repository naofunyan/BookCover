package com.naofunyan.bookcover.ui

import android.app.Application
import android.content.Context
import androidx.compose.material3.Text
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ApplicationProvider
import com.naofunyan.bookcover.R
import com.naofunyan.bookcover.ui.components.BookCoverBottomBar
import com.naofunyan.bookcover.ui.components.BookCoverTab
import com.naofunyan.bookcover.ui.screens.CoverScreen
import com.naofunyan.bookcover.ui.screens.OnboardingScreen
import com.naofunyan.bookcover.ui.theme.BrutalistSectionCard
import com.naofunyan.bookcover.ui.theme.EinkTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w450dp-h1000dp-xxhdpi")
class AccessibilitySemanticsTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    private fun hasRole(role: Role): SemanticsMatcher =
        SemanticsMatcher.expectValue(SemanticsProperties.Role, role)

    private fun hasNonBlankContentDescription(): SemanticsMatcher =
        SemanticsMatcher("has non-blank contentDescription") { node ->
            SemanticsProperties.ContentDescription in node.config &&
                node.config[SemanticsProperties.ContentDescription].any { it.isNotBlank() }
        }

    @Test
    fun bottomBarTabs_exposeTabRoleAndSelectionState() {
        composeRule.setContent {
            EinkTheme {
                BookCoverBottomBar(
                    selectedTab = BookCoverTab.COVER,
                    onTabSelected = {}
                )
            }
        }

        val coverLabel = context.getString(R.string.tab_cover)
        val settingsLabel = context.getString(R.string.tab_settings)

        composeRule.onNodeWithText(coverLabel)
            .assert(hasRole(Role.Tab))
            .assertIsSelected()

        composeRule.onNodeWithText(settingsLabel)
            .assert(hasRole(Role.Tab))
            .assertIsNotSelected()
    }

    @Test
    fun brutalistSectionCard_exposesHeadingSemantics() {
        composeRule.setContent {
            EinkTheme {
                BrutalistSectionCard(
                    title = "SECTION HEADER",
                    iconRes = R.drawable.nav_settings
                ) {
                    Text("Body")
                }
            }
        }

        composeRule.onNode(
            SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading),
            useUnmergedTree = true
        ).assertExists()
    }

    @Test
    fun coverQuickActionButtons_exposeButtonRoleAndContentDescription() {
        composeRule.setContent {
            EinkTheme {
                CoverScreen(
                    state = UiTestFixtures.sampleUiState(
                        renderedResult = UiTestFixtures.sampleRenderedResult()
                    ),
                    callbacks = UiTestFixtures.noopCallbacks()
                )
            }
        }

        composeRule.onNodeWithTag(UiTestTags.COVER_ROTATE_RIGHT)
            .assert(hasRole(Role.Button))
            .assert(hasNonBlankContentDescription())

        composeRule.onNodeWithTag(UiTestTags.COVER_FULLSCREEN_TRIGGER)
            .assert(hasRole(Role.Button))
            .assert(hasNonBlankContentDescription())

        composeRule.onNodeWithContentDescription(context.getString(R.string.preview_rotate_right_cd))
            .assertExists()
        composeRule.onNodeWithContentDescription(context.getString(R.string.preview_fullscreen_cd))
            .assertExists()
    }

    @Test
    fun onboardingHeaderAndStepper_exposeButtonAndTabSemantics() {
        composeRule.setContent {
            EinkTheme {
                OnboardingScreen(
                    state = UiTestFixtures.sampleUiState(
                        hasPermission = false,
                        storageFlavor = "github",
                        selectedLanguageCode = "EN"
                    ),
                    callbacks = UiTestFixtures.noopCallbacks(),
                    isInitialCoverReady = false,
                    isGeneratingStarter = false,
                    starterError = null,
                    onRetryGenerateStarter = {},
                    onCloseOnboarding = {}
                )
            }
        }

        composeRule.onNodeWithTag(UiTestTags.ONBOARDING_LANG_CHIP)
            .assert(hasRole(Role.Button))
            .assert(
                SemanticsMatcher("contentDescription contains language title") { node ->
                    val title = context.getString(R.string.settings_language_title)
                    SemanticsProperties.ContentDescription in node.config &&
                        node.config[SemanticsProperties.ContentDescription].any { it.contains(title) }
                }
            )

        composeRule.onNodeWithTag(UiTestTags.ONBOARDING_STEP_ACCESS)
            .assert(hasRole(Role.Tab))
            .assertIsSelected()
    }
}
