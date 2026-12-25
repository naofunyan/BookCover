package com.naofunyan.bookcover.ui

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import com.naofunyan.bookcover.data.BookQueryResult
import com.naofunyan.bookcover.preferences.HiddenBookEntry
import com.naofunyan.bookcover.preferences.PrivacyExclusionsConfig
import com.naofunyan.bookcover.preferences.RenderConfig
import com.naofunyan.bookcover.ui.screens.SettingsPrivacyView
import com.naofunyan.bookcover.ui.theme.EinkTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w390dp-h844dp-xxhdpi")
class PrivacySearchImeTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun hiddenBooks_focusingSearchInMobileImeViewportScrollsSearchAndResultIntoView() {
        var imeShrunkHeight by mutableStateOf(700.dp)
        val activeBook = UiTestFixtures.sampleBook(
            title = "The Hound of the Baskervilles",
            authors = "Arthur Conan Doyle"
        )
        val hiddenEntry = HiddenBookEntry(
            uuid = "hidden-uuid-1",
            title = "20260214_094844",
            addedAtMillis = 1_700_000_000_000L,
            normalizedPath = "/storage/emulated/0/Books/20260214_094844.epub"
        )
        val uiState = UiTestFixtures.sampleUiState(
            bookResult = BookQueryResult.Success(activeBook),
            renderConfig = RenderConfig(
                privacyExclusions = PrivacyExclusionsConfig(
                    hiddenBooks = listOf(hiddenEntry)
                )
            )
        )

        composeRule.setContent {
            EinkTheme {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(imeShrunkHeight)
                ) {
                    SettingsPrivacyView(
                        state = uiState,
                        callbacks = UiTestFixtures.noopCallbacks(),
                        onBack = {}
                    )
                }
            }
        }

        // Navigate to Hidden Books sub-screen
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_PRIVACY_BOOKS_ROW)
            .performScrollTo()
            .performClick()
        composeRule.waitForIdle()

        // Focus search input and simulate mobile keyboard shrinking viewport to 380dp
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_PRIVACY_BOOKS_SEARCH_INPUT)
            .performScrollTo()
            .performClick()
        imeShrunkHeight = 380.dp
        composeRule.waitForIdle()

        composeRule.onNodeWithTag(UiTestTags.SETTINGS_PRIVACY_BOOKS_SEARCH_INPUT)
            .performTextInput("44")
        composeRule.waitForIdle()

        // Both the search input and matching result must be visible inside the 380dp viewport
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_PRIVACY_BOOKS_SEARCH_INPUT)
            .assertIsDisplayed()
        composeRule.onNodeWithText("20260214_094844")
            .assertIsDisplayed()
    }

    @Test
    fun excludedFolders_focusingSearchInMobileImeViewportScrollsSearchAndResultIntoView() {
        var imeShrunkHeight by mutableStateOf(700.dp)
        val activeBook = UiTestFixtures.sampleBook(
            title = "The Hound of the Baskervilles",
            authors = "Arthur Conan Doyle"
        )
        val folders = listOf(
            "/storage/emulated/0/Books/Alpha",
            "/storage/emulated/0/Books/Beta",
            "/storage/emulated/0/Books/Gamma",
            "/storage/emulated/0/Books/Delta",
            "/storage/emulated/0/Books/Epsilon",
            "/storage/emulated/0/Books/ZetaSpecial"
        )
        val uiState = UiTestFixtures.sampleUiState(
            bookResult = BookQueryResult.Success(activeBook),
            renderConfig = RenderConfig(
                privacyExclusions = PrivacyExclusionsConfig(
                    ignoredFolders = folders
                )
            )
        )

        composeRule.setContent {
            EinkTheme {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(imeShrunkHeight)
                ) {
                    SettingsPrivacyView(
                        state = uiState,
                        callbacks = UiTestFixtures.noopCallbacks(),
                        onBack = {}
                    )
                }
            }
        }

        // Navigate to Excluded Folders sub-screen
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_PRIVACY_FOLDERS_ROW)
            .performScrollTo()
            .performClick()
        composeRule.waitForIdle()

        // Focus search input and simulate mobile keyboard shrinking viewport to 380dp
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_PRIVACY_FOLDERS_SEARCH_INPUT)
            .performScrollTo()
            .performClick()
        imeShrunkHeight = 380.dp
        composeRule.waitForIdle()

        composeRule.onNodeWithTag(UiTestTags.SETTINGS_PRIVACY_FOLDERS_SEARCH_INPUT)
            .performTextInput("ZetaSpecial")
        composeRule.waitForIdle()

        // Both the search input and matching folder row must be visible inside the 380dp viewport
        composeRule.onNodeWithTag(UiTestTags.SETTINGS_PRIVACY_FOLDERS_SEARCH_INPUT)
            .assertIsDisplayed()
        composeRule.onNodeWithText("Internal / Books / ZetaSpecial", substring = true)
            .assertIsDisplayed()
    }
}
