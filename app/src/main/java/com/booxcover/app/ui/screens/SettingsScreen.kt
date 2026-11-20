package com.booxcover.app.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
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
import androidx.compose.foundation.layout.offset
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.booxcover.app.BuildConfig
import com.booxcover.app.R
import com.booxcover.app.data.BookQueryResult
import com.booxcover.app.localization.AppLocalization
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
    @param:StringRes val summaryRes: Int,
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

private const val MIT_LICENSE_TEXT = """MIT License

Permission is hereby granted, free of charge, to any person obtaining a copy of this software and associated documentation files (the "Software"), to deal in the Software without restriction, including without limitation the rights to use, copy, modify, merge, publish, distribute, sublicense, and/or sell copies of the Software, and to permit persons to whom the Software is furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY, FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT."""

private val OPEN_SOURCE_LIBRARIES: List<OpenSourceLibraryEntry> = listOf(
    OpenSourceLibraryEntry(
        name = "Activity Compose",
        version = "1.9.3",
        author = "The Android Open Source Project",
        license = "Apache License 2.0",
        summaryRes = R.string.settings_license_summary_activity_compose,
        sourceUrl = "https://cs.android.com/androidx/platform/frameworks/support/+/androidx-main:activity/",
        websiteUrl = "https://developer.android.com/jetpack/androidx/releases/activity",
        licenseUrl = "https://www.apache.org/licenses/LICENSE-2.0",
        licenseText = APACHE_2_0_LICENSE_TEXT
    ),
    OpenSourceLibraryEntry(
        name = "Google Sans Flex",
        version = "Variable",
        author = "Google LLC",
        license = "SIL Open Font License 1.1",
        summaryRes = R.string.settings_license_summary_google_sans_flex,
        sourceUrl = "https://github.com/google/fonts/tree/main/ofl/googlesansflex",
        websiteUrl = "https://fonts.google.com/specimen/Google+Sans+Flex",
        licenseUrl = "https://openfontlicense.org/",
        licenseText = SIL_OFL_1_1_LICENSE_TEXT
    ),
    OpenSourceLibraryEntry(
        name = "Sentry Android SDK",
        version = "8.65.0",
        author = "Functional Software, Inc. (Sentry)",
        license = "MIT License",
        summaryRes = R.string.settings_license_summary_sentry,
        sourceUrl = "https://github.com/getsentry/sentry-java",
        websiteUrl = "https://sentry.io/",
        licenseUrl = "https://opensource.org/license/mit",
        licenseText = MIT_LICENSE_TEXT
    ),
    OpenSourceLibraryEntry(
        name = "Core KTX",
        version = "1.15.0",
        author = "The Android Open Source Project",
        license = "Apache License 2.0",
        summaryRes = R.string.settings_license_summary_core_ktx,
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
        summaryRes = R.string.settings_license_summary_documentfile,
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
        summaryRes = R.string.settings_license_summary_compose_bom,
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
        summaryRes = R.string.settings_license_summary_compose_material3,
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
        summaryRes = R.string.settings_license_summary_compose_ui,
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
        summaryRes = R.string.settings_license_summary_kotlin_stdlib,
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
        summaryRes = R.string.settings_license_summary_coroutines,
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
        summaryRes = R.string.settings_license_summary_lifecycle,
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
        title = stringResource(R.string.settings_cat_autosync_power),
        iconRes = R.drawable.ic_bolt
    ) {
        // Row 1: Background Auto-Sync
        SettingsActionRow(
            title = stringResource(R.string.settings_autosync_title),
            description = stringResource(
                if (state.isAutoSyncSupported && state.isAutoSyncEnabled) {
                    R.string.settings_autosync_desc_on
                } else {
                    R.string.settings_autosync_desc_off
                }
            ),
            buttonText = stringResource(
                when {
                    !state.isAutoSyncSupported -> R.string.settings_autosync_btn_tile
                    state.isAutoSyncEnabled -> R.string.common_on
                    else -> R.string.common_off
                }
            ),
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
            title = stringResource(R.string.settings_battery_title),
            description = stringResource(
                if (state.isBatteryOptimizedWhitelisted) {
                    R.string.settings_battery_desc_allowed
                } else {
                    R.string.settings_battery_desc_restricted
                }
            ),
            buttonText = stringResource(
                if (state.isBatteryOptimizedWhitelisted) {
                    R.string.settings_battery_btn_allowed
                } else {
                    R.string.settings_battery_btn_restricted
                }
            ),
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
                    text = stringResource(R.string.settings_boox_freeze_title),
                    color = EinkBlack,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp
                )
                Text(
                    text = stringResource(R.string.settings_boox_freeze_desc),
                    color = EinkBlack,
                    fontSize = 14.sp,
                    lineHeight = 20.sp
                )
                val notePrefix = stringResource(R.string.settings_boox_freeze_note_prefix)
                val noteBody = stringResource(R.string.settings_boox_freeze_note_body)
                Text(
                    text = buildAnnotatedString {
                        withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
                            append(notePrefix)
                        }
                        append(" ")
                        append(noteBody)
                    },
                    color = EinkBlack,
                    fontFamily = AtkinsonHyperlegible,
                    fontSize = 13.sp,
                    lineHeight = 18.sp
                )
            }
            SettingsRowFixedButton(
                text = stringResource(R.string.common_open),
                isInverted = false,
                showArrow = true,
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
        title = stringResource(R.string.settings_cat_integration),
        iconRes = R.drawable.ic_terminal
    ) {
        // Row 1: System Standby Image
        SettingsActionRow(
            title = stringResource(R.string.settings_standby_image_title),
            description = stringResource(R.string.settings_standby_image_desc),
            buttonText = stringResource(R.string.common_open),
            buttonInverted = false,
            showArrow = true,
            onButtonClick = callbacks.onOpenBooxScreensaverSettings
        )

        HorizontalDivider(thickness = 2.dp, color = EinkBlack)

        // Row 2: NaviBall 1-Tap Sync + Collapsible Setup Sub-Bar
        Column(modifier = Modifier.fillMaxWidth()) {
            SettingsActionRow(
                title = stringResource(R.string.settings_naviball_title),
                description = stringResource(R.string.settings_naviball_desc),
                buttonText = stringResource(if (state.isNaviBallSyncEnabled) R.string.common_on else R.string.common_off),
                buttonInverted = state.isNaviBallSyncEnabled,
                onButtonClick = { callbacks.onToggleNaviBallSync(!state.isNaviBallSyncEnabled) }
            )

            if (state.isNaviBallSyncEnabled) {
                DashedDivider()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(EinkSurfaceTint)
                        .padding(start = 20.dp, end = 14.dp, top = 10.dp, bottom = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .height(IntrinsicSize.Min),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .width(3.dp)
                                .fillMaxHeight()
                                .background(EinkBlack)
                        )
                        val openAppLabel = stringResource(R.string.settings_naviball_open_app)
                        val fullGuide = stringResource(R.string.settings_naviball_guide, openAppLabel)
                        val boldStart = fullGuide.indexOf(openAppLabel)
                        Text(
                            text = buildAnnotatedString {
                                append(fullGuide)
                                if (boldStart >= 0) {
                                    addStyle(
                                        style = SpanStyle(fontWeight = FontWeight.Bold),
                                        start = boldStart,
                                        end = boldStart + openAppLabel.length
                                    )
                                }
                            },
                            color = EinkBlack,
                            fontSize = 14.sp,
                            lineHeight = 20.sp,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    SettingsRowFixedButton(
                        text = stringResource(R.string.settings_naviball_btn),
                        isInverted = false,
                        showArrow = true,
                        onClick = callbacks.onOpenNaviBallSettings
                    )
                }
            }
        }

        HorizontalDivider(thickness = 2.dp, color = EinkBlack)

        // Row 3: Control Center Tile
        SettingsActionRow(
            title = stringResource(R.string.settings_tile_title),
            description = stringResource(R.string.settings_tile_desc),
            buttonText = stringResource(
                if (state.isQuickTileAdded) R.string.settings_tile_btn_added else R.string.settings_tile_btn_add
            ),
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
        modifier = Modifier.fillMaxWidth()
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
                    text = stringResource(R.string.settings_saf_folders_title),
                    color = EinkBlack,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp
                )
                Text(
                    text = stringResource(R.string.settings_saf_folders_desc),
                    color = EinkBlack,
                    fontSize = 14.sp,
                    lineHeight = 20.sp
                )
            }
            SettingsRowFixedButton(
                text = stringResource(
                    if (state.grantedBookFolders.isEmpty()) {
                        R.string.settings_saf_btn_add_first
                    } else {
                        R.string.settings_saf_btn_add_more
                    }
                ),
                isInverted = state.grantedBookFolders.isEmpty(),
                onClick = callbacks.onRequestStoragePermission
            )
        }

        if (state.grantedBookFolders.isEmpty()) {
            DashedDivider()
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(EinkSurfaceTint)
                    .padding(start = 20.dp, end = 14.dp, top = 10.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Min),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .width(3.dp)
                            .fillMaxHeight()
                            .background(EinkBlack)
                    )
                    Text(
                        text = stringResource(R.string.settings_saf_empty_notice),
                        color = EinkBlack,
                        fontFamily = AtkinsonHyperlegible,
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.sp
                    )
                }
            }
        } else {
            state.grantedBookFolders.forEach { folder ->
                DashedDivider()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(EinkSurfaceTint)
                        .padding(start = 20.dp, end = 14.dp, top = 10.dp, bottom = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .height(IntrinsicSize.Min),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .width(3.dp)
                                .fillMaxHeight()
                                .background(EinkBlack)
                        )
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
                                text = stringResource(R.string.settings_saf_read_only_access),
                                color = EinkMutedText,
                                fontFamily = AtkinsonHyperlegible,
                                fontWeight = FontWeight.Bold,
                                fontSize = 10.sp
                            )
                        }
                    }
                    SettingsRowFixedButton(
                        text = stringResource(R.string.common_remove),
                        isInverted = false,
                        onClick = { callbacks.onRemoveSafFolder(folder.uri) }
                    )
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
        title = stringResource(R.string.settings_cat_display_device),
        iconRes = R.drawable.ic_smartphone
    ) {
        // Row 1: App Language
        val currentLang = AppLocalization.optionForCode(state.selectedLanguageCode)
        val langButtonLabel = currentLang.buttonLabelRes?.let { stringResource(it) }
            ?: currentLang.fallbackButtonLabel
        SettingsActionRow(
            title = stringResource(R.string.settings_language_title),
            description = stringResource(R.string.settings_language_desc),
            buttonText = langButtonLabel,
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
                        text = stringResource(R.string.settings_ui_scale_title),
                        color = EinkBlack,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp
                    )
                    Text(
                        text = stringResource(R.string.settings_ui_scale_desc),
                        color = EinkBlack,
                        fontSize = 14.sp,
                        lineHeight = 20.sp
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
                        text = if (scalePercent == 100) {
                            stringResource(R.string.settings_ui_scale_default)
                        } else {
                            stringResource(R.string.settings_ui_scale_custom, scalePercent)
                        },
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
                            text = stringResource(R.string.settings_ui_scale_percent, optionPct),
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
    val ramText = profile.ramLabel.ifBlank { stringResource(R.string.settings_diag_ram_unknown) }

    val readerStatus = stringResource(
        when (state.bookResult) {
            is BookQueryResult.Success -> R.string.settings_diag_reader_loaded
            is BookQueryResult.EmptyLibrary -> R.string.settings_diag_reader_none
            is BookQueryResult.Error -> R.string.settings_diag_reader_error
            null -> R.string.settings_diag_reader_checking
        }
    )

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
            text = stringResource(R.string.settings_diag_hardware_target),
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
    val dpiText = if (densityDpi > 0) stringResource(R.string.common_dpi, densityDpi) else "—"
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 12.dp)
    ) {
        Text(
            text = stringResource(R.string.settings_diag_display_canvas),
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
                    text = stringResource(R.string.settings_diag_bw),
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
                text = stringResource(R.string.common_dimensions_px, profileWidth, profileHeight),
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
                    text = stringResource(R.string.settings_diag_color),
                    color = EinkMutedText,
                    fontFamily = AtkinsonHyperlegible,
                    fontWeight = FontWeight.Bold,
                    fontSize = 10.sp
                )
                val colorDpiText = if (densityDpi > 0) {
                    stringResource(R.string.common_dpi, (densityDpi / 2).coerceAtLeast(75))
                } else {
                    "—"
                }
                Text(
                    text = colorDpiText,
                    color = EinkMutedText,
                    fontFamily = AtkinsonHyperlegible,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.sp
                )
            }
            Text(
                text = stringResource(R.string.common_dimensions_px, profileWidth / 2, profileHeight / 2),
                color = EinkBlack,
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp
            )
        } else {
            Text(
                text = stringResource(R.string.common_dimensions_px, profileWidth, profileHeight),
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
            text = stringResource(R.string.settings_diag_reader_pipeline),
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
        title = stringResource(R.string.settings_cat_help_about),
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
                    val distributionLabel = if (BuildConfig.FLAVOR_DISTRIBUTION.equals("play", ignoreCase = true)) {
                        stringResource(R.string.settings_dist_play)
                    } else {
                        stringResource(
                            R.string.settings_dist_other,
                            BuildConfig.FLAVOR_DISTRIBUTION.uppercase(Locale.US)
                        )
                    }
                    Text(
                        text = stringResource(
                            R.string.settings_version_header,
                            BuildConfig.VERSION_NAME.uppercase(Locale.US),
                            distributionLabel
                        ),
                        color = EinkBlack,
                        fontFamily = AtkinsonHyperlegible,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
                        letterSpacing = 0.5.sp
                    )
                    val statusSubtitle = if (!isGithubFlavor) {
                        stringResource(
                            if (state.storageFlavor == "play") {
                                R.string.settings_updates_play
                            } else {
                                R.string.settings_updates_fdroid
                            }
                        )
                    } else {
                        when (val update = state.updateCheckState) {
                            UpdateCheckState.Idle -> stringResource(R.string.settings_updates_github_idle)
                            UpdateCheckState.Checking -> stringResource(R.string.settings_updates_github_checking)
                            is UpdateCheckState.UpToDate -> stringResource(
                                R.string.settings_updates_github_uptodate,
                                update.currentVersion.uppercase(Locale.US)
                            )
                            is UpdateCheckState.UpdateAvailable -> stringResource(
                                R.string.settings_updates_github_available,
                                update.latestTag.uppercase(Locale.US)
                            )
                            is UpdateCheckState.Error -> stringResource(
                                R.string.settings_updates_github_error,
                                update.message.uppercase(Locale.US)
                            )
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
                val btnText = stringResource(
                    when (updateState) {
                        UpdateCheckState.Checking -> R.string.common_checking
                        is UpdateCheckState.UpdateAvailable -> R.string.common_view
                        else -> R.string.settings_btn_check_update
                    }
                )
                BrutalistActionButton(
                    text = btnText,
                    isInverted = updateState is UpdateCheckState.UpdateAvailable,
                    trailingIconRes = if (updateState is UpdateCheckState.UpdateAvailable) R.drawable.ic_arrow_forward else null,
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

        if (state.isCrashReportingSupported) {
            SettingsActionRow(
                title = stringResource(R.string.settings_crash_reporting_title),
                description = stringResource(
                    if (state.isCrashReportingEnabled) {
                        R.string.settings_crash_reporting_desc_on
                    } else {
                        R.string.settings_crash_reporting_desc_off
                    }
                ),
                buttonText = stringResource(
                    if (state.isCrashReportingEnabled) R.string.common_on else R.string.common_off
                ),
                buttonInverted = state.isCrashReportingEnabled,
                onButtonClick = {
                    callbacks.onToggleCrashReporting(!state.isCrashReportingEnabled)
                }
            )
            HorizontalDivider(thickness = 2.dp, color = EinkBlack)
        }

        // 2x2 Documentation & Legal Grid
        val openActionLabel = stringResource(R.string.common_open)
        val viewActionLabel = stringResource(R.string.common_view)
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
                        title = stringResource(R.string.settings_doc_setup_guide),
                        actionLabel = openActionLabel,
                        showArrow = true,
                        onClick = callbacks.onOpenOnboarding,
                        modifier = Modifier.weight(1f)
                    )
                    DocGridButton(
                        title = stringResource(R.string.settings_doc_faq),
                        actionLabel = openActionLabel,
                        showArrow = true,
                        onClick = onOpenFaq,
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    DocGridButton(
                        title = stringResource(R.string.settings_doc_licenses),
                        actionLabel = viewActionLabel,
                        showArrow = true,
                        onClick = onOpenLicenses,
                        modifier = Modifier.weight(1f)
                    )
                    DocGridButton(
                        title = stringResource(R.string.settings_doc_privacy),
                        actionLabel = viewActionLabel,
                        showArrow = true,
                        onClick = onOpenPrivacy,
                        modifier = Modifier.weight(1f)
                    )
                }
            } else {
                DocGridButton(
                    title = stringResource(R.string.settings_doc_setup_guide),
                    actionLabel = openActionLabel,
                    showArrow = true,
                    onClick = callbacks.onOpenOnboarding
                )
                DocGridButton(
                    title = stringResource(R.string.settings_doc_faq),
                    actionLabel = openActionLabel,
                    showArrow = true,
                    onClick = onOpenFaq
                )
                DocGridButton(
                    title = stringResource(R.string.settings_doc_licenses),
                    actionLabel = viewActionLabel,
                    showArrow = true,
                    onClick = onOpenLicenses
                )
                DocGridButton(
                    title = stringResource(R.string.settings_doc_privacy),
                    actionLabel = viewActionLabel,
                    showArrow = true,
                    onClick = onOpenPrivacy
                )
            }

            DocGridButton(
                title = stringResource(R.string.settings_doc_feedback),
                actionLabel = openActionLabel,
                showArrow = true,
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
    showArrow: Boolean = false,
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
                fontSize = 14.sp,
                lineHeight = 20.sp
            )
        }
        SettingsRowFixedButton(
            text = buttonText,
            isInverted = buttonInverted,
            showArrow = showArrow,
            onClick = onButtonClick
        )
    }
}

@Composable
private fun SettingsActionLabel(
    text: String,
    color: Color,
    showArrow: Boolean = false
) {
    Row(
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = text,
            color = color,
            fontFamily = AtkinsonHyperlegible,
            fontWeight = FontWeight.Bold,
            fontSize = 12.sp,
            letterSpacing = 0.5.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (showArrow) {
            Spacer(modifier = Modifier.width(6.dp))
            Canvas(modifier = Modifier.size(width = 12.dp, height = 10.dp)) {
                val strokePx = 1.8.dp.toPx()
                val midY = size.height / 2f
                val tipX = size.width
                val headSize = size.height * 0.42f
                drawLine(
                    color = color,
                    start = Offset(0f, midY),
                    end = Offset(tipX - strokePx * 0.4f, midY),
                    strokeWidth = strokePx
                )
                drawLine(
                    color = color,
                    start = Offset(tipX - headSize, midY - headSize),
                    end = Offset(tipX, midY),
                    strokeWidth = strokePx
                )
                drawLine(
                    color = color,
                    start = Offset(tipX - headSize, midY + headSize),
                    end = Offset(tipX, midY),
                    strokeWidth = strokePx
                )
            }
        }
    }
}

@Composable
private fun SettingsRowFixedButton(
    text: String,
    isInverted: Boolean,
    showArrow: Boolean = false,
    onClick: () -> Unit
) {
    val bg = if (isInverted) EinkBlack else EinkWhite
    val fg = if (isInverted) EinkWhite else EinkBlack
    Box(
        modifier = Modifier.padding(end = 2.dp, bottom = 2.dp)
    ) {
        Box(
            modifier = Modifier
                .matchParentSize()
                .offset(x = 2.dp, y = 2.dp)
                .background(EinkBlack, RectangleShape)
        )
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
            SettingsActionLabel(
                text = text,
                color = fg,
                showArrow = showArrow
            )
        }
    }
}

@Composable
private fun DocGridButton(
    title: String,
    actionLabel: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    showArrow: Boolean = false
) {
    Box(
        modifier = modifier.padding(end = 2.dp, bottom = 2.dp)
    ) {
        Box(
            modifier = Modifier
                .matchParentSize()
                .offset(x = 2.dp, y = 2.dp)
                .background(EinkBlack, RectangleShape)
        )
        Row(
            modifier = Modifier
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
            SettingsActionLabel(
                text = actionLabel,
                color = EinkBlack,
                showArrow = showArrow
            )
        }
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
    val activeCode = AppLocalization.optionForCode(selectedLanguageCode).code

    SettingsModalFrame(
        title = stringResource(R.string.settings_language_title),
        subtitle = "",
        onDismiss = onDismiss,
        maxWidthDp = 420
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 360.dp)
                .verticalScroll(rememberScrollState())
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            AppLocalization.languages.forEach { lang ->
                val isSelected = lang.code.equals(activeCode, ignoreCase = true)
                val langName = lang.nameRes?.let { stringResource(it) } ?: lang.fallbackName
                val nativeLabel = lang.nativeLabelRes?.let { stringResource(it) } ?: lang.fallbackNativeLabel
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(end = 2.dp, bottom = 2.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .matchParentSize()
                            .offset(x = 2.dp, y = 2.dp)
                            .background(EinkBlack, RectangleShape)
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(2.dp, EinkBlack, RectangleShape)
                            .background(EinkWhite)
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
                                text = langName,
                                color = EinkBlack,
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp
                            )
                            Text(
                                text = nativeLabel,
                                color = EinkBlack,
                                fontFamily = AtkinsonHyperlegible,
                                fontSize = 13.sp
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        if (isSelected) {
                            Box(
                                modifier = Modifier
                                    .background(EinkBlack, RectangleShape)
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                            ) {
                                Text(
                                    text = stringResource(R.string.common_selected),
                                    color = EinkWhite,
                                    fontFamily = AtkinsonHyperlegible,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 10.sp,
                                    letterSpacing = 0.5.sp
                                )
                            }
                        } else {
                            Box(
                                modifier = Modifier
                                    .size(18.dp)
                                    .border(2.dp, EinkBlack, RectangleShape)
                                    .background(EinkWhite, RectangleShape)
                            )
                        }
                    }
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
                contentDescription = stringResource(R.string.common_back),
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
                title = stringResource(R.string.settings_licenses_screen_title),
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
                text = stringResource(R.string.settings_license_author_version, library.author, library.version),
                color = EinkMutedText,
                fontFamily = AtkinsonHyperlegible,
                fontSize = 13.sp
            )
            Text(
                text = stringResource(library.summaryRes),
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
                    text = stringResource(R.string.settings_license_source),
                    isInverted = false,
                    onClick = { onOpenUrl(library.sourceUrl) }
                )
                LicenseLinkButton(
                    text = stringResource(R.string.settings_license_website),
                    isInverted = false,
                    onClick = { onOpenUrl(library.websiteUrl) }
                )
                LicenseLinkButton(
                    text = stringResource(R.string.settings_license_view),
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
        modifier = Modifier.padding(end = 2.dp, bottom = 2.dp)
    ) {
        Box(
            modifier = Modifier
                .matchParentSize()
                .offset(x = 2.dp, y = 2.dp)
                .background(EinkBlack, RectangleShape)
        )
        Box(
            modifier = Modifier
                .defaultMinSize(minHeight = 38.dp)
                .border(2.dp, EinkBlack, RectangleShape)
                .background(if (isInverted) EinkBlack else EinkWhite)
                .clickable(onClick = onClick)
                .padding(horizontal = 12.dp, vertical = 8.dp),
            contentAlignment = Alignment.Center
        ) {
            SettingsActionLabel(
                text = text,
                color = if (isInverted) EinkWhite else EinkBlack
            )
        }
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
            title = stringResource(R.string.settings_privacy_screen_title),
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
                            text = stringResource(R.string.privacy_effective_date),
                            color = EinkMutedText,
                            fontFamily = AtkinsonHyperlegible,
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.sp,
                            letterSpacing = 0.5.sp
                        )
                        Text(
                            text = stringResource(R.string.privacy_intro),
                            color = EinkBlack,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp,
                            lineHeight = 20.sp
                        )
                    }
                }

                InfoFaqBlock(
                    question = stringResource(R.string.privacy_q1),
                    answer = stringResource(R.string.privacy_a1)
                )
                HorizontalDivider(thickness = 1.dp, color = EinkThinDivider)
                InfoFaqBlock(
                    question = stringResource(R.string.privacy_q2),
                    answer = stringResource(R.string.privacy_a2)
                )
                HorizontalDivider(thickness = 1.dp, color = EinkThinDivider)
                InfoFaqBlock(
                    question = stringResource(R.string.privacy_q3),
                    answer = stringResource(R.string.privacy_a3)
                )
                HorizontalDivider(thickness = 1.dp, color = EinkThinDivider)
                InfoFaqBlock(
                    question = stringResource(R.string.privacy_q4),
                    answer = stringResource(R.string.privacy_a4)
                )
                HorizontalDivider(thickness = 1.dp, color = EinkThinDivider)
                InfoFaqBlock(
                    question = stringResource(R.string.privacy_q5),
                    answer = stringResource(R.string.privacy_a5)
                )
                HorizontalDivider(thickness = 1.dp, color = EinkThinDivider)
                InfoFaqBlock(
                    question = stringResource(R.string.privacy_q6),
                    answer = stringResource(R.string.privacy_a6)
                )
                HorizontalDivider(thickness = 1.dp, color = EinkThinDivider)
                InfoFaqBlock(
                    question = stringResource(R.string.privacy_q7),
                    answer = stringResource(R.string.privacy_a7)
                )
                HorizontalDivider(thickness = 1.dp, color = EinkThinDivider)
                InfoFaqBlock(
                    question = stringResource(R.string.privacy_q8),
                    answer = stringResource(R.string.privacy_a8)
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
        title = stringResource(R.string.settings_doc_faq),
        subtitle = stringResource(R.string.faq_modal_subtitle),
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
                question = stringResource(R.string.faq_q1),
                answer = stringResource(R.string.faq_a1)
            )
            HorizontalDivider(thickness = 1.dp, color = EinkThinDivider)
            InfoFaqBlock(
                question = stringResource(R.string.faq_q2),
                answer = stringResource(R.string.faq_a2)
            )
            HorizontalDivider(thickness = 1.dp, color = EinkThinDivider)
            InfoFaqBlock(
                question = stringResource(R.string.faq_q3),
                answer = stringResource(R.string.faq_a3)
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
    val diagnosticsText = remember(state.profile, state.selectedLanguageCode) {
        FeedbackLinks.buildClipboardDiagnosticsText(context, state.profile)
    }
    val clipboardLabel = stringResource(R.string.feedback_clipboard_label)
    val copiedForFormMsg = stringResource(R.string.feedback_toast_copied_for_form)
    val copiedClipboardMsg = stringResource(R.string.feedback_toast_copied_clipboard)
    val formMissingMsg = stringResource(R.string.feedback_toast_form_missing, resolvedLocale)

    fun copyDiagnosticsToClipboard(toastMessage: String) {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        clipboard?.setPrimaryClip(ClipData.newPlainText(clipboardLabel, diagnosticsText))
        Toast.makeText(context, toastMessage, Toast.LENGTH_SHORT).show()
    }

    SettingsModalFrame(
        title = stringResource(R.string.settings_doc_feedback),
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
                                copyDiagnosticsToClipboard(copiedForFormMsg)
                                onDismiss()
                                onOpenUrl(googleFormUrl)
                            } else {
                                Toast.makeText(
                                    context,
                                    formMissingMsg,
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        }
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.feedback_google_form),
                        color = EinkBlack,
                        fontFamily = AtkinsonHyperlegible,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp
                    )
                    SettingsActionLabel(
                        text = stringResource(R.string.common_open),
                        color = EinkBlack,
                        showArrow = true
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
                            text = stringResource(R.string.feedback_device_info_header),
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
                                    copyDiagnosticsToClipboard(copiedClipboardMsg)
                                }
                                .padding(horizontal = 10.dp, vertical = 4.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = stringResource(R.string.common_copy),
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
                title = stringResource(R.string.feedback_github_issues),
                actionLabel = stringResource(R.string.common_open),
                showArrow = true,
                onClick = {
                    onDismiss()
                    onOpenUrl(FeedbackLinks.buildGithubIssueUrl(context, state.profile))
                }
            )
            DocGridButton(
                title = stringResource(R.string.feedback_email),
                actionLabel = stringResource(R.string.common_send),
                showArrow = true,
                onClick = {
                    onDismiss()
                    onOpenUrl(FeedbackLinks.buildSupportMailtoUrl(context, state.profile))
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
                    .background(EinkWhite)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        color = EinkBlack,
                        fontFamily = AtkinsonHyperlegible,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        letterSpacing = 0.8.sp
                    )
                    if (subtitle.isNotBlank()) {
                        Text(
                            text = subtitle,
                            color = EinkMutedText,
                            fontFamily = AtkinsonHyperlegible,
                            fontSize = 11.sp
                        )
                    }
                }
                Spacer(modifier = Modifier.width(10.dp))
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .background(EinkWhite, RectangleShape)
                        .border(2.dp, EinkBlack, RectangleShape)
                        .clickable(onClick = onDismiss),
                    contentAlignment = Alignment.Center
                ) {
                    Canvas(modifier = Modifier.size(12.dp)) {
                        val strokePx = 2.dp.toPx()
                        drawLine(
                            color = EinkBlack,
                            start = Offset(0f, 0f),
                            end = Offset(size.width, size.height),
                            strokeWidth = strokePx
                        )
                        drawLine(
                            color = EinkBlack,
                            start = Offset(size.width, 0f),
                            end = Offset(0f, size.height),
                            strokeWidth = strokePx
                        )
                    }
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
                    text = stringResource(R.string.common_done),
                    isInverted = false,
                    onClick = onDismiss
                )
            }
        }
    }
}
