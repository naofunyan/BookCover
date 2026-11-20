package com.booxcover.app.ui.screens

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.booxcover.app.R
import com.booxcover.app.ui.theme.AtkinsonHyperlegible
import com.booxcover.app.ui.theme.BrutalistCloseButton
import com.booxcover.app.ui.theme.BrutalistShadowBox
import com.booxcover.app.ui.theme.EinkBlack
import com.booxcover.app.ui.theme.EinkMutedText
import com.booxcover.app.ui.theme.EinkSurfaceTint
import com.booxcover.app.ui.theme.EinkThinDivider
import com.booxcover.app.ui.theme.EinkWhite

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
internal fun OpenSourceLicensesView(
    includeSentry: Boolean,
    onOpenUrl: (String) -> Unit,
    onBack: () -> Unit
) {
    val visibleLibraries = remember(includeSentry) {
        if (includeSentry) {
            OPEN_SOURCE_LIBRARIES
        } else {
            OPEN_SOURCE_LIBRARIES.filterNot { it.name == "Sentry Android SDK" }
        }
    }
    var selectedLibrary by remember { mutableStateOf<OpenSourceLibraryEntry?>(null) }

    BackHandler(enabled = selectedLibrary != null) {
        selectedLibrary = null
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(EinkWhite)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {}
            )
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
                    visibleLibraries.forEachIndexed { index, lib ->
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
                        if (index < visibleLibraries.lastIndex) {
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

@OptIn(ExperimentalLayoutApi::class)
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
                BrutalistCloseButton(onClick = onDismiss)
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
            FlowRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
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
    BrutalistShadowBox(shadowOffset = 2.dp) {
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
internal fun PrivacyPolicyView(
    onBack: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(EinkWhite)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {}
            )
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

