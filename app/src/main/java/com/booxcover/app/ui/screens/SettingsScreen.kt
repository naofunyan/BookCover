package com.booxcover.app.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.booxcover.app.BuildConfig
import com.booxcover.app.R
import com.booxcover.app.data.BookQueryResult
import com.booxcover.app.preferences.SyncPreferences
import com.booxcover.app.ui.theme.AtkinsonHyperlegible
import com.booxcover.app.ui.theme.BrutalistActionButton
import com.booxcover.app.ui.theme.BrutalistSectionCard
import com.booxcover.app.ui.theme.EinkBlack
import com.booxcover.app.ui.theme.EinkWhite
import com.booxcover.app.updates.UpdateCheckState
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

private data class OpenSourceLibraryEntry(
    val name: String,
    val version: String,
    val author: String,
    val license: String,
    val summary: String,
    val sourceUrl: String,
    val websiteUrl: String,
    val licenseUrl: String,
    val licenseText: String
)

private const val APACHE_2_0_LICENSE_TEXT = """Apache License
Version 2.0, January 2004
http://www.apache.org/licenses/

TERMS AND CONDITIONS FOR USE, REPRODUCTION, AND DISTRIBUTION

1. Definitions.

"License" shall mean the terms and conditions for use, reproduction, and distribution as defined by Sections 1 through 9 of this document.

"Licensor" shall mean the copyright owner or entity authorized by the copyright owner that is granting the License.

"Legal Entity" shall mean the union of the acting entity and all other entities that control, are controlled by, or are under common control with that entity.

"You" (or "Your") shall mean an individual or Legal Entity exercising permissions granted by this License.

2. Grant of Copyright License. Subject to the terms and conditions of this License, each Contributor hereby grants to You a perpetual, worldwide, non-exclusive, no-charge, royalty-free, irrevocable copyright license to reproduce, prepare Derivative Works of, publicly display, publicly perform, sublicense, and distribute the Work and such Derivative Works in Source or Object form.

3. Grant of Patent License. Subject to the terms and conditions of this License, each Contributor hereby grants to You a perpetual, worldwide, non-exclusive, no-charge, royalty-free, irrevocable patent license to make, have made, use, offer to sell, sell, import, and otherwise transfer the Work.

4. Redistribution. You may reproduce and distribute copies of the Work or Derivative Works thereof in any medium, with or without modifications, and in Source or Object form, provided that You give any other recipients of the Work or Derivative Works a copy of this License, retain all copyright/patent/trademark notices, and state any prominent changes made to the files.

7. Disclaimer of Warranty. Unless required by applicable law or agreed to in writing, Licensor provides the Work on an "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.

8. Limitation of Liability. In no event and under no legal theory shall any Contributor be liable to You for damages, including any direct, indirect, special, incidental, or consequential damages arising out of this License or out of the use or inability to use the Work."""

private const val SIL_OFL_1_1_LICENSE_TEXT = """SIL OPEN FONT LICENSE
Version 1.1 - 26 February 2007
https://openfontlicense.org/

PREAMBLE
The goals of the Open Font License (OFL) are to stimulate worldwide development of collaborative font projects, to support the font creation efforts of academic and linguistic communities, and to provide a free and open framework in which fonts may be shared and improved in partnership with others.

PERMISSION & CONDITIONS
Permission is hereby granted, free of charge, to any person obtaining a copy of the Font Software, to use, study, copy, merge, embed, modify, redistribute, and sell modified and unmodified copies of the Font Software, subject to the following conditions:

1) Neither the Font Software nor any of its individual components, in Original or Modified Versions, may be sold by itself.
2) Original or Modified Versions of the Font Software may be bundled, redistributed and/or sold with any software, provided that each copy contains the above copyright notice and this license.
3) No Modified Version of the Font Software may use the Reserved Font Name(s) unless explicit written permission is granted by the corresponding Copyright Holder.
4) The name(s) of the Copyright Holder(s) or the Author(s) of the Font Software shall not be used to promote, endorse or advertise any Modified Version, except to acknowledge the contribution(s).

DISCLAIMER
THE FONT SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR IMPLIED."""

private val OPEN_SOURCE_LIBRARIES: List<OpenSourceLibraryEntry> = listOf(
    OpenSourceLibraryEntry(
        name = "Activity Compose",
        version = "1.9.3",
        author = "The Android Open Source Project",
        license = "Apache License 2.0",
        summary = "Compose integration with Android Activity, BackHandler, and ActivityResult launchers.",
        sourceUrl = "https://cs.android.com/androidx/platform/frameworks/support/+/androidx-main:activity/",
        websiteUrl = "https://developer.android.com/jetpack/androidx/releases/activity",
        licenseUrl = "https://www.apache.org/licenses/LICENSE-2.0",
        licenseText = APACHE_2_0_LICENSE_TEXT
    ),
    OpenSourceLibraryEntry(
        name = "Atkinson Hyperlegible",
        version = "1.0",
        author = "Braille Institute",
        license = "SIL Open Font License 1.1",
        summary = "High-legibility typeface designed for low-vision readers and high-contrast E-Ink panels.",
        sourceUrl = "https://github.com/googlefonts/atkinson-hyperlegible",
        websiteUrl = "https://brailleinstitute.org/freefont",
        licenseUrl = "https://openfontlicense.org/",
        licenseText = SIL_OFL_1_1_LICENSE_TEXT
    ),
    OpenSourceLibraryEntry(
        name = "Core KTX",
        version = "1.15.0",
        author = "The Android Open Source Project",
        license = "Apache License 2.0",
        summary = "Kotlin extensions for Android framework APIs, SharedPreferences, and Uri utilities.",
        sourceUrl = "https://cs.android.com/androidx/platform/frameworks/support/+/androidx-main:core/",
        websiteUrl = "https://developer.android.com/jetpack/androidx/releases/core",
        licenseUrl = "https://www.apache.org/licenses/LICENSE-2.0",
        licenseText = APACHE_2_0_LICENSE_TEXT
    ),
    OpenSourceLibraryEntry(
        name = "DocumentFile",
        version = "1.0.1",
        author = "The Android Open Source Project",
        license = "Apache License 2.0",
        summary = "Storage Access Framework tree document traversal for Play flavor book folders.",
        sourceUrl = "https://cs.android.com/androidx/platform/frameworks/support/+/androidx-main:documentfile/",
        websiteUrl = "https://developer.android.com/jetpack/androidx/releases/documentfile",
        licenseUrl = "https://www.apache.org/licenses/LICENSE-2.0",
        licenseText = APACHE_2_0_LICENSE_TEXT
    ),
    OpenSourceLibraryEntry(
        name = "Jetpack Compose BOM",
        version = "2024.10.01",
        author = "The Android Open Source Project",
        license = "Apache License 2.0",
        summary = "Aligned dependency bill of materials for Jetpack Compose UI libraries.",
        sourceUrl = "https://cs.android.com/androidx/platform/frameworks/support/+/androidx-main:compose/",
        websiteUrl = "https://developer.android.com/jetpack/compose",
        licenseUrl = "https://www.apache.org/licenses/LICENSE-2.0",
        licenseText = APACHE_2_0_LICENSE_TEXT
    ),
    OpenSourceLibraryEntry(
        name = "Jetpack Compose Material 3",
        version = "2024.10.01",
        author = "The Android Open Source Project",
        license = "Apache License 2.0",
        summary = "Material 3 layout primitives, Scaffold, dividers, and surface components.",
        sourceUrl = "https://cs.android.com/androidx/platform/frameworks/support/+/androidx-main:compose/material3/",
        websiteUrl = "https://developer.android.com/jetpack/androidx/releases/compose-material3",
        licenseUrl = "https://www.apache.org/licenses/LICENSE-2.0",
        licenseText = APACHE_2_0_LICENSE_TEXT
    ),
    OpenSourceLibraryEntry(
        name = "Jetpack Compose UI & Graphics",
        version = "2024.10.01",
        author = "The Android Open Source Project",
        license = "Apache License 2.0",
        summary = "Declarative UI toolkit, Canvas, and Bitmap rendering surfaces.",
        sourceUrl = "https://cs.android.com/androidx/platform/frameworks/support/+/androidx-main:compose/ui/",
        websiteUrl = "https://developer.android.com/jetpack/androidx/releases/compose-ui",
        licenseUrl = "https://www.apache.org/licenses/LICENSE-2.0",
        licenseText = APACHE_2_0_LICENSE_TEXT
    ),
    OpenSourceLibraryEntry(
        name = "Kotlin Standard Library",
        version = "2.2.10",
        author = "JetBrains s.r.o.",
        license = "Apache License 2.0",
        summary = "Kotlin language runtime and standard collection/string APIs.",
        sourceUrl = "https://github.com/JetBrains/kotlin",
        websiteUrl = "https://kotlinlang.org/",
        licenseUrl = "https://www.apache.org/licenses/LICENSE-2.0",
        licenseText = APACHE_2_0_LICENSE_TEXT
    ),
    OpenSourceLibraryEntry(
        name = "Kotlinx Coroutines Android",
        version = "1.9.0",
        author = "JetBrains s.r.o.",
        license = "Apache License 2.0",
        summary = "Structured concurrency and background IO dispatchers for cover extraction and sync.",
        sourceUrl = "https://github.com/Kotlin/kotlinx.coroutines",
        websiteUrl = "https://kotlinlang.org/docs/coroutines-overview.html",
        licenseUrl = "https://www.apache.org/licenses/LICENSE-2.0",
        licenseText = APACHE_2_0_LICENSE_TEXT
    ),
    OpenSourceLibraryEntry(
        name = "Lifecycle Runtime & Compose",
        version = "2.8.7",
        author = "The Android Open Source Project",
        license = "Apache License 2.0",
        summary = "Lifecycle-aware coroutine scopes and Compose state integration.",
        sourceUrl = "https://cs.android.com/androidx/platform/frameworks/support/+/androidx-main:lifecycle/",
        websiteUrl = "https://developer.android.com/jetpack/androidx/releases/lifecycle",
        licenseUrl = "https://www.apache.org/licenses/LICENSE-2.0",
        licenseText = APACHE_2_0_LICENSE_TEXT
    )
)

private val EinkMutedText = Color(0xFF404040)
private val EinkSurfaceTint = Color(0xFFF4F4F4)
private val EinkThinDivider = Color(0xFFD4D4D4)

@Composable
fun SettingsScreen(
    state: BooxCoverUiState,
    callbacks: BooxCoverCallbacks,
    modifier: Modifier = Modifier
) {
    val scrollState = rememberScrollState()
    var showLanguageModal by remember { mutableStateOf(false) }
    var showFaqModal by remember { mutableStateOf(false) }
    var showFeedbackModal by remember { mutableStateOf(false) }
    var showLicensesScreen by remember { mutableStateOf(false) }
    var showPrivacyScreen by remember { mutableStateOf(false) }

    BackHandler(enabled = showLanguageModal || showFaqModal || showFeedbackModal || showLicensesScreen || showPrivacyScreen) {
        showLanguageModal = false
        showFaqModal = false
        showFeedbackModal = false
        showLicensesScreen = false
        showPrivacyScreen = false
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(EinkWhite)
    ) {
        @Suppress("UnusedBoxWithConstraintsScope")
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scrollState),
            contentAlignment = Alignment.TopCenter
        ) {
            val isWideGrid = maxWidth >= 560.dp
            val isTwoColDocs = maxWidth >= 460.dp

            Column(
                modifier = Modifier
                    .widthIn(max = 860.dp)
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                // Category 1: Auto-Sync & Power Settings
                AutoSyncAndPowerCategory(state = state, callbacks = callbacks)

                // Category 2: Boox Integration & Shortcuts
                BooxIntegrationCategory(state = state, callbacks = callbacks)

                // Category 3: Display & Device Info
                DisplayAndDeviceCategory(
                    state = state,
                    isWideGrid = isWideGrid,
                    callbacks = callbacks,
                    onOpenLanguageModal = { showLanguageModal = true }
                )

                // Category 4: Help, Updates & About
                HelpUpdatesAndAboutCategory(
                    state = state,
                    isTwoColDocs = isTwoColDocs,
                    callbacks = callbacks,
                    onOpenFaq = { showFaqModal = true },
                    onOpenLicenses = { showLicensesScreen = true },
                    onOpenPrivacy = { showPrivacyScreen = true },
                    onOpenFeedback = { showFeedbackModal = true }
                )
            }
        }

        if (showLanguageModal) {
            SettingsLanguageModal(
                selectedLanguageCode = state.selectedLanguageCode,
                onSelectLanguage = { code ->
                    callbacks.onSelectLanguage(code)
                    showLanguageModal = false
                },
                onDismiss = { showLanguageModal = false }
            )
        }

        if (showFaqModal) {
            SettingsFaqModal(
                onDismiss = { showFaqModal = false }
            )
        }

        if (showFeedbackModal) {
            SettingsFeedbackModal(
                state = state,
                onOpenUrl = callbacks.onOpenReleaseUrl,
                onDismiss = { showFeedbackModal = false }
            )
        }

        if (showLicensesScreen) {
            OpenSourceLicensesView(
                onOpenUrl = callbacks.onOpenReleaseUrl,
                onBack = { showLicensesScreen = false }
            )
        }

        if (showPrivacyScreen) {
            PrivacyPolicyView(
                onBack = { showPrivacyScreen = false }
            )
        }
    }
}

@Composable
private fun AutoSyncAndPowerCategory(
    state: BooxCoverUiState,
    callbacks: BooxCoverCallbacks
) {
    BrutalistSectionCard(
        title = "AUTO-SYNC & POWER SETTINGS",
        iconRes = R.drawable.ic_bolt
    ) {
        // Row 1: Background Auto-Sync
        SettingsActionRow(
            title = "BACKGROUND AUTO-SYNC",
            description = when {
                !state.isAutoSyncSupported ->
                    "Excluded from the Google Play flavor. Use Control Center Tile or NaviBall below for 1-tap sync."
                state.isAutoSyncEnabled ->
                    "Update lockscreen automatically when NeoReader opens or closes a book."
                else ->
                    "Paused · Use the Cover tab or Control Center tile to sync manually."
            },
            buttonText = when {
                !state.isAutoSyncSupported -> "TILE"
                state.isAutoSyncEnabled -> "ON"
                else -> "OFF"
            },
            buttonInverted = state.isAutoSyncSupported && state.isAutoSyncEnabled,
            onButtonClick = {
                if (state.isAutoSyncSupported) {
                    callbacks.onToggleAutoSync(!state.isAutoSyncEnabled)
                } else {
                    callbacks.onAddQuickTile()
                }
            }
        )

        HorizontalDivider(thickness = 2.dp, color = EinkBlack)

        // Row 2: Battery Optimization
        SettingsActionRow(
            title = "BATTERY OPTIMIZATION",
            description = if (state.isBatteryOptimizedWhitelisted) {
                "Allow Unrestricted battery usage so Android doesn't pause background sync."
            } else {
                "Battery optimization active · Allow Unrestricted battery usage so Android doesn't pause background sync."
            },
            buttonText = if (state.isBatteryOptimizedWhitelisted) "ALLOWED" else "RESTRICTED",
            buttonInverted = state.isBatteryOptimizedWhitelisted,
            onButtonClick = callbacks.onOpenBatteryWhitelist
        )

        HorizontalDivider(thickness = 2.dp, color = EinkBlack)

        // Row 3: Boox App Freeze
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = callbacks.onOpenBooxAppManagement)
                .padding(14.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = "BOOX APP FREEZE",
                    color = EinkBlack,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp
                )
                Text(
                    text = "Exclude BooxCover in App Management so BOOX Firmware doesn't suspend it.",
                    color = EinkBlack,
                    fontSize = 13.sp,
                    lineHeight = 18.sp
                )
                Text(
                    text = "Note: BOOX Firmware may close the app once the first time you turn freeze off - Just reopen BooxCover to resume.",
                    color = EinkMutedText,
                    fontFamily = AtkinsonHyperlegible,
                    fontStyle = FontStyle.Italic,
                    fontSize = 11.sp,
                    lineHeight = 15.sp
                )
            }
            SettingsRowFixedButton(
                text = "OPEN →",
                isInverted = false,
                onClick = callbacks.onOpenBooxAppManagement
            )
        }
    }
}

@Composable
private fun BooxIntegrationCategory(
    state: BooxCoverUiState,
    callbacks: BooxCoverCallbacks
) {
    BrutalistSectionCard(
        title = "BOOX INTEGRATION & SHORTCUTS",
        iconRes = R.drawable.ic_terminal
    ) {
        // Row 1: System Standby Image
        SettingsActionRow(
            title = "SYSTEM STANDBY IMAGE",
            description = "Re-select Pictures/cover.png as your standby image if your screensaver resets or misconfigures.",
            buttonText = "OPEN →",
            buttonInverted = false,
            onButtonClick = callbacks.onOpenBooxScreensaverSettings
        )

        HorizontalDivider(thickness = 2.dp, color = EinkBlack)

        // Row 2: NaviBall 1-Tap Sync + Collapsible Setup Sub-Bar
        Column(modifier = Modifier.fillMaxWidth()) {
            SettingsActionRow(
                title = "NAVIBALL 1-TAP SYNC",
                description = "Sync the cover silently in the background when triggered from NaviBall.",
                buttonText = if (state.isNaviBallSyncEnabled) "ON" else "OFF",
                buttonInverted = state.isNaviBallSyncEnabled,
                onButtonClick = { callbacks.onToggleNaviBallSync(!state.isNaviBallSyncEnabled) }
            )

            if (state.isNaviBallSyncEnabled) {
                DashedDivider()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(EinkSurfaceTint)
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = buildAnnotatedString {
                            append("Open NaviBall settings, select ")
                            withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
                                append("Open App")
                            }
                            append(" and assign \"BooxCover\".")
                        },
                        color = EinkBlack,
                        fontSize = 13.sp,
                        lineHeight = 18.sp,
                        modifier = Modifier.weight(1f)
                    )
                    SettingsRowFixedButton(
                        text = "NAVIBALL →",
                        isInverted = false,
                        onClick = callbacks.onOpenNaviBallSettings
                    )
                }
            }
        }

        HorizontalDivider(thickness = 2.dp, color = EinkBlack)

        // Row 3: Control Center Tile
        SettingsActionRow(
            title = "CONTROL CENTER TILE",
            description = "Add a Sync Cover button to the Control Center for instant manual sync.",
            buttonText = if (state.isQuickTileAdded) "TILE ADDED" else "ADD TILE",
            buttonInverted = state.isQuickTileAdded,
            onButtonClick = callbacks.onAddQuickTile
        )

        // Row 4 (Play flavor only): Book Library Folders (SAF)
        if (state.storageFlavor == "play") {
            HorizontalDivider(thickness = 2.dp, color = EinkBlack)
            PlaySafFoldersRow(state = state, callbacks = callbacks)
        }
    }
}

@Composable
private fun PlaySafFoldersRow(
    state: BooxCoverUiState,
    callbacks: BooxCoverCallbacks
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = "BOOK LIBRARY FOLDERS",
                    color = EinkBlack,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp
                )
                Text(
                    text = "Grant read access to folders holding your EPUB/PDF/CBZ books on this device.",
                    color = EinkBlack,
                    fontSize = 13.sp,
                    lineHeight = 18.sp
                )
            }
            SettingsRowFixedButton(
                text = if (state.grantedBookFolders.isEmpty()) "ADD FOLDER" else "+ FOLDER",
                isInverted = state.grantedBookFolders.isEmpty(),
                onClick = callbacks.onRequestStoragePermission
            )
        }

        if (state.grantedBookFolders.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .border(2.dp, EinkBlack, RectangleShape)
                    .background(EinkSurfaceTint)
                    .padding(horizontal = 12.dp, vertical = 10.dp)
            ) {
                Text(
                    text = "NO BOOK FOLDERS ADDED YET · TAP ADD FOLDER TO GRANT ACCESS",
                    color = EinkBlack,
                    fontFamily = AtkinsonHyperlegible,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.sp
                )
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .border(2.dp, EinkBlack, RectangleShape)
            ) {
                state.grantedBookFolders.forEachIndexed { index, folder ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(EinkSurfaceTint)
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = folder.displayLabel,
                                color = EinkBlack,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "READ-ONLY SAF ACCESS",
                                color = EinkMutedText,
                                fontFamily = AtkinsonHyperlegible,
                                fontWeight = FontWeight.Bold,
                                fontSize = 10.sp
                            )
                        }
                        Box(
                            modifier = Modifier
                                .border(2.dp, EinkBlack, RectangleShape)
                                .background(EinkWhite)
                                .clickable { callbacks.onRemoveSafFolder(folder.uri) }
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "REMOVE",
                                color = EinkBlack,
                                fontFamily = AtkinsonHyperlegible,
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.sp
                            )
                        }
                    }
                    if (index < state.grantedBookFolders.lastIndex) {
                        HorizontalDivider(thickness = 1.dp, color = EinkBlack)
                    }
                }
            }
        }
    }
}

@Composable
private fun DisplayAndDeviceCategory(
    state: BooxCoverUiState,
    isWideGrid: Boolean,
    callbacks: BooxCoverCallbacks,
    onOpenLanguageModal: () -> Unit
) {
    BrutalistSectionCard(
        title = "DISPLAY & DEVICE INFO",
        iconRes = R.drawable.ic_smartphone
    ) {
        // Row 1: App Language
        val currentLang = OnboardingLocalization.optionForCode(state.selectedLanguageCode)
        SettingsActionRow(
            title = "APP LANGUAGE",
            description = "Choose the display language for BooxCover.",
            buttonText = currentLang.buttonLabel,
            buttonInverted = false,
            onButtonClick = onOpenLanguageModal
        )

        HorizontalDivider(thickness = 2.dp, color = EinkBlack)

        // Row 2: App Interface Scale (4-Stop Segmented Track)
        val scalePercent = (state.appUiScale * 100f).roundToInt()
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = "APP INTERFACE SCALE",
                        color = EinkBlack,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp
                    )
                    Text(
                        text = "Adjust text & button sizing across BooxCover.",
                        color = EinkBlack,
                        fontSize = 13.sp,
                        lineHeight = 18.sp
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Box(
                    modifier = Modifier
                        .border(2.dp, EinkBlack, RectangleShape)
                        .background(EinkSurfaceTint)
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = if (scalePercent == 100) "DEFAULT (100%)" else "CUSTOM ($scalePercent%)",
                        color = EinkBlack,
                        fontFamily = AtkinsonHyperlegible,
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.sp
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Min)
                    .border(2.dp, EinkBlack, RectangleShape)
            ) {
                SyncPreferences.APP_UI_SCALE_OPTIONS.forEachIndexed { index, scaleOption ->
                    val optionPct = (scaleOption * 100f).roundToInt()
                    val isSelected = abs(state.appUiScale - scaleOption) < 0.01f
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .background(if (isSelected) EinkBlack else EinkWhite)
                            .clickable { callbacks.onAppUiScaleChange(scaleOption) }
                            .padding(vertical = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "$optionPct%",
                            color = if (isSelected) EinkWhite else EinkBlack,
                            fontFamily = AtkinsonHyperlegible,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp
                        )
                    }
                    if (index < SyncPreferences.APP_UI_SCALE_OPTIONS.lastIndex) {
                        VerticalDivider(
                            thickness = 2.dp,
                            color = EinkBlack,
                            modifier = Modifier.fillMaxHeight()
                        )
                    }
                }
            }
        }

        HorizontalDivider(thickness = 2.dp, color = EinkBlack)

        // Row 3: 3-Column Flush Hardware Diagnostics Grid
        DeviceDiagnosticsGrid(state = state, isWideGrid = isWideGrid)
    }
}

@Composable
private fun DeviceDiagnosticsGrid(
    state: BooxCoverUiState,
    isWideGrid: Boolean
) {
    val profile = state.profile
    val manufacturerLabel = profile.manufacturer.replaceFirstChar {
        if (it.isLowerCase()) it.titlecase(Locale.US) else it.toString()
    }
    val modelLabel = "$manufacturerLabel ${profile.model}".trim()
    val cpuText = profile.cpuLabel.ifBlank { "—" }
    val ramText = profile.ramLabel.ifBlank { "— RAM" }

    val readerStatus = when (state.bookResult) {
        is BookQueryResult.Success -> "• BOOK LOADED"
        is BookQueryResult.EmptyLibrary -> "• NO BOOK OPEN"
        is BookQueryResult.Error -> "• QUERY ERROR"
        null -> "• CHECKING..."
    }

    if (isWideGrid) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min)
        ) {
            HardwareTargetCell(
                modelLabel = modelLabel,
                cpuText = cpuText,
                ramText = ramText,
                modifier = Modifier.weight(1f)
            )
            VerticalDivider(
                thickness = 2.dp,
                color = EinkBlack,
                modifier = Modifier.fillMaxHeight()
            )
            DisplayCanvasCell(
                profileWidth = profile.panelWidth,
                profileHeight = profile.panelHeight,
                densityDpi = profile.densityDpi,
                densityBucket = profile.densityBucket,
                isColorEink = profile.isColorEink,
                modifier = Modifier.weight(1f)
            )
            VerticalDivider(
                thickness = 2.dp,
                color = EinkBlack,
                modifier = Modifier.fillMaxHeight()
            )
            ReaderPipelineCell(
                readerStatus = readerStatus,
                modifier = Modifier.weight(1f)
            )
        }
    } else {
        Column(modifier = Modifier.fillMaxWidth()) {
            HardwareTargetCell(
                modelLabel = modelLabel,
                cpuText = cpuText,
                ramText = ramText
            )
            HorizontalDivider(thickness = 2.dp, color = EinkBlack)
            DisplayCanvasCell(
                profileWidth = profile.panelWidth,
                profileHeight = profile.panelHeight,
                densityDpi = profile.densityDpi,
                densityBucket = profile.densityBucket,
                isColorEink = profile.isColorEink
            )
            HorizontalDivider(thickness = 2.dp, color = EinkBlack)
            ReaderPipelineCell(readerStatus = readerStatus)
        }
    }
}

@Composable
private fun HardwareTargetCell(
    modelLabel: String,
    cpuText: String,
    ramText: String,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 12.dp)
    ) {
        Text(
            text = "HARDWARE TARGET",
            color = EinkMutedText,
            fontFamily = AtkinsonHyperlegible,
            fontWeight = FontWeight.Bold,
            fontSize = 11.sp,
            letterSpacing = 0.5.sp
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = modelLabel,
            color = EinkBlack,
            fontWeight = FontWeight.Bold,
            fontSize = 15.sp,
            lineHeight = 20.sp
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = cpuText,
            color = EinkMutedText,
            fontFamily = AtkinsonHyperlegible,
            fontSize = 12.sp,
            lineHeight = 16.sp
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = ramText,
            color = EinkBlack,
            fontFamily = AtkinsonHyperlegible,
            fontWeight = FontWeight.Bold,
            fontSize = 12.sp
        )
    }
}

@Composable
private fun DisplayCanvasCell(
    profileWidth: Int,
    profileHeight: Int,
    densityDpi: Int,
    densityBucket: String,
    isColorEink: Boolean,
    modifier: Modifier = Modifier
) {
    val dpiText = if (densityDpi > 0) "$densityDpi DPI" else "—"
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 12.dp)
    ) {
        Text(
            text = "DISPLAY CANVAS",
            color = EinkMutedText,
            fontFamily = AtkinsonHyperlegible,
            fontWeight = FontWeight.Bold,
            fontSize = 11.sp,
            letterSpacing = 0.5.sp
        )
        Spacer(modifier = Modifier.height(6.dp))
        if (isColorEink) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "B&W",
                    color = EinkMutedText,
                    fontFamily = AtkinsonHyperlegible,
                    fontWeight = FontWeight.Bold,
                    fontSize = 10.sp
                )
                Text(
                    text = dpiText,
                    color = EinkMutedText,
                    fontFamily = AtkinsonHyperlegible,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.sp
                )
            }
            Text(
                text = "$profileWidth × $profileHeight px",
                color = EinkBlack,
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp
            )
            Spacer(modifier = Modifier.height(8.dp))
            HorizontalDivider(thickness = 1.dp, color = EinkThinDivider)
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "COLOR",
                    color = EinkMutedText,
                    fontFamily = AtkinsonHyperlegible,
                    fontWeight = FontWeight.Bold,
                    fontSize = 10.sp
                )
                val colorDpiText = if (densityDpi > 0) "${(densityDpi / 2).coerceAtLeast(75)} DPI" else "—"
                Text(
                    text = colorDpiText,
                    color = EinkMutedText,
                    fontFamily = AtkinsonHyperlegible,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.sp
                )
            }
            Text(
                text = "${profileWidth / 2} × ${profileHeight / 2} px",
                color = EinkBlack,
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp
            )
        } else {
            Text(
                text = "$profileWidth × $profileHeight px",
                color = EinkBlack,
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp
            )
            Spacer(modifier = Modifier.height(4.dp))
            val bucketSuffix = if (densityBucket.isNotBlank()) " · $densityBucket" else ""
            Text(
                text = "$dpiText$bucketSuffix",
                color = EinkMutedText,
                fontFamily = AtkinsonHyperlegible,
                fontSize = 12.sp
            )
        }
    }
}

@Composable
private fun ReaderPipelineCell(
    readerStatus: String,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 12.dp)
    ) {
        Text(
            text = "READER PIPELINE",
            color = EinkMutedText,
            fontFamily = AtkinsonHyperlegible,
            fontWeight = FontWeight.Bold,
            fontSize = 11.sp,
            letterSpacing = 0.5.sp
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "com.onyx.kreader",
            color = EinkBlack,
            fontWeight = FontWeight.Bold,
            fontSize = 15.sp
        )
        Spacer(modifier = Modifier.height(8.dp))
        Box(
            modifier = Modifier
                .border(2.dp, EinkBlack, RectangleShape)
                .background(EinkSurfaceTint)
                .padding(horizontal = 8.dp, vertical = 3.dp)
        ) {
            Text(
                text = readerStatus,
                color = EinkBlack,
                fontFamily = AtkinsonHyperlegible,
                fontWeight = FontWeight.Bold,
                fontSize = 11.sp
            )
        }
    }
}

@Composable
private fun HelpUpdatesAndAboutCategory(
    state: BooxCoverUiState,
    isTwoColDocs: Boolean,
    callbacks: BooxCoverCallbacks,
    onOpenFaq: () -> Unit,
    onOpenLicenses: () -> Unit,
    onOpenPrivacy: () -> Unit,
    onOpenFeedback: () -> Unit
) {
    val isGithubFlavor = state.storageFlavor == "github"

    BrutalistSectionCard(
        title = "HELP, UPDATES & ABOUT",
        iconRes = R.drawable.ic_info
    ) {
        // Version & Update Check Row (5-tap hidden gesture opens Legacy UI & Diagnostics)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .clickable(onClick = callbacks.onVersionBadgeTap),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    painter = painterResource(id = R.drawable.ic_verified),
                    contentDescription = null,
                    tint = EinkBlack,
                    modifier = Modifier.size(20.dp)
                )
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "BOOXCOVER V${BuildConfig.VERSION_NAME.uppercase(Locale.US)} (${BuildConfig.FLAVOR_DISTRIBUTION.uppercase(Locale.US)} DISTRIBUTION)",
                        color = EinkBlack,
                        fontFamily = AtkinsonHyperlegible,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
                        letterSpacing = 0.5.sp
                    )
                    val statusSubtitle = if (!isGithubFlavor) {
                        if (state.storageFlavor == "play") {
                            "UPDATES MANAGED BY GOOGLE PLAY"
                        } else {
                            "UPDATES MANAGED BY F-DROID"
                        }
                    } else {
                        when (val update = state.updateCheckState) {
                            UpdateCheckState.Idle -> "CHECK GITHUB RELEASES FOR UPDATES"
                            UpdateCheckState.Checking -> "CHECKING GITHUB RELEASES..."
                            is UpdateCheckState.UpToDate ->
                                "UP TO DATE · V${update.currentVersion.uppercase(Locale.US)} IS LATEST"
                            is UpdateCheckState.UpdateAvailable ->
                                "UPDATE AVAILABLE · ${update.latestTag.uppercase(Locale.US)}"
                            is UpdateCheckState.Error ->
                                "CHECK FAILED · ${update.message.uppercase(Locale.US)}"
                        }
                    }
                    Text(
                        text = statusSubtitle,
                        color = EinkMutedText,
                        fontFamily = AtkinsonHyperlegible,
                        fontSize = 11.sp
                    )
                }
            }

            if (isGithubFlavor) {
                val updateState = state.updateCheckState
                val btnText = when (updateState) {
                    UpdateCheckState.Checking -> "CHECKING..."
                    is UpdateCheckState.UpdateAvailable -> "VIEW →"
                    else -> "CHECK UPDATE"
                }
                BrutalistActionButton(
                    text = btnText,
                    isInverted = updateState is UpdateCheckState.UpdateAvailable,
                    onClick = {
                        when (updateState) {
                            is UpdateCheckState.UpdateAvailable -> callbacks.onOpenReleaseUrl(updateState.releaseUrl)
                            UpdateCheckState.Checking -> Unit
                            else -> callbacks.onCheckUpdate()
                        }
                    }
                )
            }
        }

        HorizontalDivider(thickness = 2.dp, color = EinkBlack)

        // 2x2 Documentation & Legal Grid
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (isTwoColDocs) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    DocGridButton(
                        title = "SETUP GUIDE",
                        actionLabel = "OPEN →",
                        onClick = callbacks.onOpenOnboarding,
                        modifier = Modifier.weight(1f)
                    )
                    DocGridButton(
                        title = "FAQ & TROUBLESHOOTING",
                        actionLabel = "OPEN →",
                        onClick = onOpenFaq,
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    DocGridButton(
                        title = "OPEN-SOURCE LICENSE",
                        actionLabel = "VIEW →",
                        onClick = onOpenLicenses,
                        modifier = Modifier.weight(1f)
                    )
                    DocGridButton(
                        title = "PRIVACY POLICY",
                        actionLabel = "VIEW →",
                        onClick = onOpenPrivacy,
                        modifier = Modifier.weight(1f)
                    )
                }
            } else {
                DocGridButton(
                    title = "SETUP GUIDE",
                    actionLabel = "OPEN →",
                    onClick = callbacks.onOpenOnboarding
                )
                DocGridButton(
                    title = "FAQ & TROUBLESHOOTING",
                    actionLabel = "OPEN →",
                    onClick = onOpenFaq
                )
                DocGridButton(
                    title = "OPEN-SOURCE LICENSE",
                    actionLabel = "VIEW →",
                    onClick = onOpenLicenses
                )
                DocGridButton(
                    title = "PRIVACY POLICY",
                    actionLabel = "VIEW →",
                    onClick = onOpenPrivacy
                )
            }

            DocGridButton(
                title = "REPORT BUG / SUGGESTION",
                actionLabel = "OPEN →",
                onClick = onOpenFeedback
            )
        }
    }
}

@Composable
private fun SettingsActionRow(
    title: String,
    description: String,
    buttonText: String,
    buttonInverted: Boolean,
    onButtonClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(14.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = title,
                color = EinkBlack,
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp
            )
            Text(
                text = description,
                color = EinkBlack,
                fontSize = 13.sp,
                lineHeight = 18.sp
            )
        }
        SettingsRowFixedButton(
            text = buttonText,
            isInverted = buttonInverted,
            onClick = onButtonClick
        )
    }
}

@Composable
private fun SettingsRowFixedButton(
    text: String,
    isInverted: Boolean,
    onClick: () -> Unit
) {
    val bg = if (isInverted) EinkBlack else EinkWhite
    val fg = if (isInverted) EinkWhite else EinkBlack
    Box(
        modifier = Modifier
            .width(116.dp)
            .defaultMinSize(minHeight = 42.dp)
            .background(bg, RectangleShape)
            .border(2.dp, EinkBlack, RectangleShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            color = fg,
            fontFamily = AtkinsonHyperlegible,
            fontWeight = FontWeight.Bold,
            fontSize = 12.sp,
            letterSpacing = 0.5.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun DocGridButton(
    title: String,
    actionLabel: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 46.dp)
            .border(2.dp, EinkBlack, RectangleShape)
            .background(EinkWhite)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            color = EinkBlack,
            fontFamily = AtkinsonHyperlegible,
            fontWeight = FontWeight.Bold,
            fontSize = 12.sp,
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = actionLabel,
            color = EinkBlack,
            fontFamily = AtkinsonHyperlegible,
            fontWeight = FontWeight.Bold,
            fontSize = 12.sp
        )
    }
}

@Composable
private fun DashedDivider() {
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(2.dp)
    ) {
        drawLine(
            color = EinkBlack,
            start = Offset(0f, size.height / 2f),
            end = Offset(size.width, size.height / 2f),
            strokeWidth = size.height,
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f)
        )
    }
}

@Composable
private fun SettingsLanguageModal(
    selectedLanguageCode: String,
    onSelectLanguage: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val activeCode = OnboardingLocalization.optionForCode(selectedLanguageCode).code

    SettingsModalFrame(
        title = "APP LANGUAGE",
        subtitle = "SELECT INTERFACE LOCALE",
        onDismiss = onDismiss,
        maxWidthDp = 420
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 360.dp)
                .verticalScroll(rememberScrollState())
        ) {
            OnboardingLocalization.languages.forEachIndexed { index, lang ->
                val isSelected = lang.code.equals(activeCode, ignoreCase = true)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(if (isSelected) EinkBlack else EinkWhite)
                        .clickable { onSelectLanguage(lang.code) }
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = lang.englishName,
                            color = if (isSelected) EinkWhite else EinkBlack,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp
                        )
                        Text(
                            text = lang.nativeLabel,
                            color = if (isSelected) EinkWhite else EinkMutedText,
                            fontFamily = AtkinsonHyperlegible,
                            fontSize = 12.sp
                        )
                    }
                    if (isSelected) {
                        Spacer(modifier = Modifier.width(8.dp))
                        Box(
                            modifier = Modifier
                                .border(1.dp, EinkWhite, RectangleShape)
                                .padding(horizontal = 8.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = "SELECTED",
                                color = EinkWhite,
                                fontFamily = AtkinsonHyperlegible,
                                fontWeight = FontWeight.Bold,
                                fontSize = 10.sp
                            )
                        }
                    }
                }
                if (index < OnboardingLocalization.languages.lastIndex) {
                    HorizontalDivider(thickness = 2.dp, color = EinkBlack)
                }
            }
        }
    }
}

@Composable
private fun SettingsSubScreenHeader(
    title: String,
    onBack: () -> Unit
) {
    // Full bar clickable for easy E-Ink tapping
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 56.dp)
            .background(EinkWhite)
            .clickable(onClick = onBack)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier.size(48.dp),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                painter = painterResource(id = R.drawable.ic_arrow_back),
                contentDescription = "Back",
                tint = EinkBlack,
                modifier = Modifier.size(22.dp)
            )
        }
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = title,
            color = EinkBlack,
            fontWeight = FontWeight.Bold,
            fontSize = 19.sp
        )
    }
    HorizontalDivider(thickness = 2.dp, color = EinkBlack)
}

@Composable
private fun OpenSourceLicensesView(
    onOpenUrl: (String) -> Unit,
    onBack: () -> Unit
) {
    var selectedLibrary by remember { mutableStateOf<OpenSourceLibraryEntry?>(null) }

    BackHandler(enabled = selectedLibrary != null) {
        selectedLibrary = null
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(EinkWhite)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            SettingsSubScreenHeader(
                title = "Open-source licenses",
                onBack = onBack
            )

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState()),
                contentAlignment = Alignment.TopCenter
            ) {
                Column(
                    modifier = Modifier
                        .widthIn(max = 860.dp)
                        .fillMaxWidth()
                ) {
                    OPEN_SOURCE_LIBRARIES.forEachIndexed { index, lib ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { selectedLibrary = lib }
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = lib.name,
                                    color = EinkBlack,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 15.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Text(
                                    text = lib.version,
                                    color = EinkMutedText,
                                    fontFamily = AtkinsonHyperlegible,
                                    fontSize = 13.sp
                                )
                            }
                            Text(
                                text = lib.author,
                                color = EinkMutedText,
                                fontFamily = AtkinsonHyperlegible,
                                fontSize = 13.sp
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Box(
                                modifier = Modifier
                                    .border(1.5.dp, EinkBlack, RectangleShape)
                                    .background(EinkSurfaceTint)
                                    .padding(horizontal = 10.dp, vertical = 3.dp)
                            ) {
                                Text(
                                    text = lib.license,
                                    color = EinkBlack,
                                    fontFamily = AtkinsonHyperlegible,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 11.sp
                                )
                            }
                        }
                        if (index < OPEN_SOURCE_LIBRARIES.lastIndex) {
                            HorizontalDivider(thickness = 1.5.dp, color = EinkBlack)
                        }
                    }
                }
            }
        }

        selectedLibrary?.let { lib ->
            OpenSourceLicenseDetailModal(
                library = lib,
                onOpenUrl = onOpenUrl,
                onDismiss = { selectedLibrary = null }
            )
        }
    }
}

@Suppress("UnusedBoxWithConstraintsScope")
@Composable
private fun OpenSourceLicenseDetailModal(
    library: OpenSourceLibraryEntry,
    onOpenUrl: (String) -> Unit,
    onDismiss: () -> Unit
) {
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(EinkBlack.copy(alpha = 0.35f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss
            )
            .padding(horizontal = 16.dp, vertical = 16.dp),
        contentAlignment = Alignment.Center
    ) {
        val maxCardHeight = (maxHeight * 0.85f).coerceAtLeast(360.dp)

        Column(
            modifier = Modifier
                .widthIn(max = 560.dp)
                .fillMaxWidth()
                .heightIn(max = maxCardHeight)
                .background(EinkWhite)
                .border(2.dp, EinkBlack, RectangleShape)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {}
                )
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Text(
                    text = library.name,
                    color = EinkBlack,
                    fontWeight = FontWeight.Bold,
                    fontSize = 20.sp,
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(12.dp))
                Box(
                    modifier = Modifier
                        .border(1.5.dp, EinkBlack, RectangleShape)
                        .background(EinkWhite)
                        .clickable(onClick = onDismiss)
                        .padding(horizontal = 8.dp, vertical = 2.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "×",
                        color = EinkBlack,
                        fontFamily = AtkinsonHyperlegible,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp
                    )
                }
            }

            Text(
                text = "${library.author} · ${library.version}",
                color = EinkMutedText,
                fontFamily = AtkinsonHyperlegible,
                fontSize = 13.sp
            )
            Text(
                text = library.summary,
                color = EinkBlack,
                fontSize = 13.sp,
                lineHeight = 18.sp
            )

            // Source / Website / View license buttons
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                LicenseLinkButton(
                    text = "Source",
                    isInverted = false,
                    onClick = { onOpenUrl(library.sourceUrl) }
                )
                LicenseLinkButton(
                    text = "Website",
                    isInverted = false,
                    onClick = { onOpenUrl(library.websiteUrl) }
                )
                LicenseLinkButton(
                    text = "View license",
                    isInverted = true,
                    onClick = { onOpenUrl(library.licenseUrl) }
                )
            }

            // Scrollable license body card
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .border(2.dp, EinkBlack, RectangleShape)
                    .background(EinkSurfaceTint)
                    .verticalScroll(rememberScrollState())
                    .padding(14.dp)
            ) {
                Text(
                    text = library.licenseText,
                    color = EinkBlack,
                    fontFamily = AtkinsonHyperlegible,
                    fontSize = 12.sp,
                    lineHeight = 18.sp
                )
            }
        }
    }
}

@Composable
private fun LicenseLinkButton(
    text: String,
    isInverted: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .defaultMinSize(minHeight = 38.dp)
            .border(2.dp, EinkBlack, RectangleShape)
            .background(if (isInverted) EinkBlack else EinkWhite)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            color = if (isInverted) EinkWhite else EinkBlack,
            fontFamily = AtkinsonHyperlegible,
            fontWeight = FontWeight.Bold,
            fontSize = 12.sp
        )
    }
}

@Composable
private fun PrivacyPolicyView(
    onBack: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(EinkWhite)
    ) {
        SettingsSubScreenHeader(
            title = "Privacy policy",
            onBack = onBack
        )

        Box(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState()),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 860.dp)
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(2.dp, EinkBlack, RectangleShape)
                        .background(EinkSurfaceTint)
                        .padding(14.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "EFFECTIVE DATE · NOVEMBER 18, 2026 · 100% OFFLINE",
                            color = EinkMutedText,
                            fontFamily = AtkinsonHyperlegible,
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.sp,
                            letterSpacing = 0.5.sp
                        )
                        Text(
                            text = "BooxCover is built with a strict local-first privacy architecture. We do not collect, store, transmit, sell, or share any personal data, reading history, or device analytics on any external servers controlled by us.",
                            color = EinkBlack,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp,
                            lineHeight = 20.sp
                        )
                    }
                }

                InfoFaqBlock(
                    question = "1. LOCAL READING METADATA & BACKGROUND SYNC",
                    answer = "BooxCover queries the on-device Onyx NeoReader ContentProvider (com.onyx.content.database.ContentProvider and com.onyx.kreader.statistics.provider) solely to identify your currently active book's file path, title, author, and reading progress. All manual and automated background sync processes execute strictly on your device; this metadata never leaves your device."
                )
                HorizontalDivider(thickness = 1.dp, color = EinkThinDivider)
                InfoFaqBlock(
                    question = "2. STORAGE & BOOK FILE PERMISSIONS",
                    answer = "On Google Play builds, read access is restricted to the specific book folder(s) you explicitly grant via Android's Storage Access Framework (SAF), and cover output is written via MediaStore to Pictures/cover.png. On GitHub and F-Droid builds, All Files Access (MANAGE_EXTERNAL_STORAGE) is used strictly on-device to extract the cover from your active book file and write Pictures/cover.png."
                )
                HorizontalDivider(thickness = 1.dp, color = EinkThinDivider)
                InfoFaqBlock(
                    question = "3. ON-DEVICE IMAGE PROCESSING",
                    answer = "All cover extraction (EPUB, PDF, CBZ), E-Ink canvas scaling, dithering, and reading progress overlays are processed 100% locally in device memory. Your books, reading logs, and custom fallback wallpapers are never uploaded or transmitted externally."
                )
                HorizontalDivider(thickness = 1.dp, color = EinkThinDivider)
                InfoFaqBlock(
                    question = "4. NETWORK ACCESS BY DISTRIBUTION",
                    answer = "Google Play and F-Droid distributions do not request the android.permission.INTERNET permission and are technically incapable of making network connections. The GitHub distribution requests android.permission.INTERNET exclusively for the manual CHECK UPDATE action in Settings. Tapping this button queries the public GitHub Releases API (api.github.com/repos/naofunyan/BooxCover/releases). While BooxCover collects no data from this request, standard network metadata (such as your IP address and User-Agent) is transmitted directly to GitHub, Inc. under the GitHub Privacy Statement."
                )
                HorizontalDivider(thickness = 1.dp, color = EinkThinDivider)
                InfoFaqBlock(
                    question = "5. ZERO THIRD-PARTY TRACKING OR ANALYTICS",
                    answer = "BooxCover contains no advertising SDKs, no telemetry services, no crash-reporting trackers, and no user profiling identifiers."
                )
                HorizontalDivider(thickness = 1.dp, color = EinkThinDivider)
                InfoFaqBlock(
                    question = "6. DATA RETENTION & DELETION",
                    answer = "Internal App Data: App settings, granted SAF URI permissions, per-book crop offsets, and cached cover previews are stored solely in local Android SharedPreferences and app-private cache storage. Clearing app data or uninstalling BooxCover permanently deletes these records.\n\nExported Standby Image: The generated Pictures/cover.png file is saved to your device's shared storage so the Onyx system standby screen can read it. This file remains in your Pictures directory after uninstallation until you manually delete or overwrite it."
                )
                HorizontalDivider(thickness = 1.dp, color = EinkThinDivider)
                InfoFaqBlock(
                    question = "7. CHILDREN'S PRIVACY",
                    answer = "BooxCover does not knowingly collect, solicit, or process personal information from anyone, including children under the age of 13 (or the applicable age of digital consent in your jurisdiction)."
                )
                HorizontalDivider(thickness = 1.dp, color = EinkThinDivider)
                InfoFaqBlock(
                    question = "8. CHANGES TO THIS POLICY & CONTACT",
                    answer = "Any updates to this Privacy Policy will be published in the project repository with an updated effective date.\n\nQuestions or privacy inquiries can be submitted via GitHub Issues at github.com/naofunyan/BooxCover/issues or by email at naofunyan@gmail.com."
                )
            }
        }
    }
}

@Composable
private fun SettingsFaqModal(
    onDismiss: () -> Unit
) {
    SettingsModalFrame(
        title = "FAQ & TROUBLESHOOTING",
        subtitle = "COMMON BOOX FIRMWARE QUESTIONS",
        onDismiss = onDismiss,
        maxWidthDp = 480
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 380.dp)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            InfoFaqBlock(
                question = "WHY DID AUTO-SYNC STOP AFTER SLEEP?",
                answer = "BOOX Firmware freezes background apps by default. Open BOOX App Freeze in Settings and exclude BooxCover."
            )
            HorizontalDivider(thickness = 1.dp, color = EinkThinDivider)
            InfoFaqBlock(
                question = "WHICH FILE FORMATS ARE SUPPORTED?",
                answer = "EPUB, PDF, MOBI, AZW3, FB2, and CBZ/CBR opened in NeoReader are automatically detected."
            )
            HorizontalDivider(thickness = 1.dp, color = EinkThinDivider)
            InfoFaqBlock(
                question = "WHAT IF A BOOK HAS NO EMBEDDED COVER?",
                answer = "BooxCover generates a crisp typographic title card or displays your chosen custom fallback image."
            )
        }
    }
}

@Composable
private fun SettingsFeedbackModal(
    state: BooxCoverUiState,
    onOpenUrl: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val resolvedLocale = FeedbackLinks.resolveLocaleKey(state.selectedLanguageCode)
    val googleFormUrl = FeedbackLinks.resolveGoogleFormUrl(state.selectedLanguageCode)
    val diagnosticsText = remember(state.profile) {
        FeedbackLinks.buildClipboardDiagnosticsText(state.profile)
    }

    fun copyDiagnosticsToClipboard(toastMessage: String) {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        clipboard?.setPrimaryClip(ClipData.newPlainText("BooxCover Device Info", diagnosticsText))
        Toast.makeText(context, toastMessage, Toast.LENGTH_SHORT).show()
    }

    SettingsModalFrame(
        title = "REPORT BUG / SUGGESTION",
        subtitle = "",
        onDismiss = onDismiss,
        maxWidthDp = 460
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Unified Google Form section (Open button + Copyable Device Info)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .border(2.dp, EinkBlack, RectangleShape)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 46.dp)
                        .background(EinkWhite)
                        .clickable {
                            if (googleFormUrl != null) {
                                copyDiagnosticsToClipboard("Device info copied — paste into the form")
                                onDismiss()
                                onOpenUrl(googleFormUrl)
                            } else {
                                Toast.makeText(
                                    context,
                                    "Google Form URL not configured yet for $resolvedLocale.",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        }
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "GOOGLE FORM",
                        color = EinkBlack,
                        fontFamily = AtkinsonHyperlegible,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp
                    )
                    Text(
                        text = "OPEN →",
                        color = EinkBlack,
                        fontFamily = AtkinsonHyperlegible,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp
                    )
                }

                HorizontalDivider(thickness = 1.5.dp, color = EinkBlack)

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(EinkSurfaceTint)
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "DEVICE INFO FOR GOOGLE FORM",
                            color = EinkMutedText,
                            fontFamily = AtkinsonHyperlegible,
                            fontWeight = FontWeight.Bold,
                            fontSize = 10.sp,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Box(
                            modifier = Modifier
                                .border(1.5.dp, EinkBlack, RectangleShape)
                                .background(EinkWhite)
                                .clickable {
                                    copyDiagnosticsToClipboard("Device info copied to clipboard")
                                }
                                .padding(horizontal = 10.dp, vertical = 4.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "COPY",
                                color = EinkBlack,
                                fontFamily = AtkinsonHyperlegible,
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.sp
                            )
                        }
                    }
                    Text(
                        text = diagnosticsText,
                        color = EinkBlack,
                        fontFamily = AtkinsonHyperlegible,
                        fontSize = 11.sp,
                        lineHeight = 16.sp
                    )
                }
            }

            DocGridButton(
                title = "GITHUB ISSUES",
                actionLabel = "OPEN →",
                onClick = {
                    onDismiss()
                    onOpenUrl(FeedbackLinks.buildGithubIssueUrl(state.profile))
                }
            )
            DocGridButton(
                title = "EMAIL",
                actionLabel = "SEND →",
                onClick = {
                    onDismiss()
                    onOpenUrl(FeedbackLinks.buildSupportMailtoUrl(state.profile))
                }
            )
        }
    }
}

@Composable
private fun InfoFaqBlock(
    question: String,
    answer: String
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = question,
            color = EinkBlack,
            fontFamily = AtkinsonHyperlegible,
            fontWeight = FontWeight.Bold,
            fontSize = 12.sp
        )
        Text(
            text = answer,
            color = EinkMutedText,
            fontSize = 12.sp,
            lineHeight = 17.sp
        )
    }
}

@Composable
private fun SettingsModalFrame(
    title: String,
    subtitle: String,
    onDismiss: () -> Unit,
    maxWidthDp: Int,
    content: @Composable () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(EinkBlack.copy(alpha = 0.35f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss
            )
            .padding(20.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = maxWidthDp.dp)
                .fillMaxWidth()
                .background(EinkWhite)
                .border(2.dp, EinkBlack, RectangleShape)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {}
                )
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(EinkBlack)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        color = EinkWhite,
                        fontFamily = AtkinsonHyperlegible,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
                        letterSpacing = 0.8.sp
                    )
                    if (subtitle.isNotBlank()) {
                        Text(
                            text = subtitle,
                            color = Color(0xFFD4D4D4),
                            fontFamily = AtkinsonHyperlegible,
                            fontSize = 10.sp
                        )
                    }
                }
                Spacer(modifier = Modifier.width(10.dp))
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .border(1.dp, EinkWhite.copy(alpha = 0.65f), RectangleShape)
                        .clickable(onClick = onDismiss),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "×",
                        color = EinkWhite,
                        fontFamily = AtkinsonHyperlegible,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp
                    )
                }
            }

            HorizontalDivider(thickness = 2.dp, color = EinkBlack)

            content()

            HorizontalDivider(thickness = 2.dp, color = EinkBlack)

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(EinkSurfaceTint)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                BrutalistActionButton(
                    text = "DONE",
                    isInverted = false,
                    onClick = onDismiss
                )
            }
        }
    }
}
