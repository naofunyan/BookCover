package com.naofunyan.bookcover.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.naofunyan.bookcover.R
import com.naofunyan.bookcover.hardware.DeviceProfileResolver
import com.naofunyan.bookcover.localization.AppLocalization
import com.naofunyan.bookcover.ui.UiTestTags
import com.naofunyan.bookcover.ui.components.ChevronUpDownIcon
import com.naofunyan.bookcover.ui.components.GlobeVectorIcon
import com.naofunyan.bookcover.ui.theme.BrutalistShadowBox
import com.naofunyan.bookcover.ui.theme.EinkBlack
import com.naofunyan.bookcover.ui.theme.EinkWhite
import com.naofunyan.bookcover.ui.theme.GoogleSansFlex

private val WELCOME_READER_NAMES = listOf("NeoReader", "KOReader", "Librera", "Readest")
private val WELCOME_FILE_FORMATS = listOf("EPUB", "PDF", "CBZ", "MOBI", "AZW3")

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WelcomeScreen(
    state: BookCoverUiState,
    callbacks: BookCoverCallbacks,
    onStartSetup: () -> Unit,
    onSkip: () -> Unit,
    allowBackToCaller: Boolean = false
) {
    val isBooxDevice = DeviceProfileResolver.isOnyxBooxDevice(
        manufacturer = state.profile.manufacturer,
        model = state.profile.model,
        device = state.profile.device
    )
    val deviceLabel = formatWelcomeDeviceLabel(
        manufacturer = state.profile.manufacturer,
        model = state.profile.model
    )
    var isLanguageMenuOpen by remember { mutableStateOf(false) }

    BackHandler(enabled = isLanguageMenuOpen || allowBackToCaller) {
        if (isLanguageMenuOpen) {
            isLanguageMenuOpen = false
        } else if (allowBackToCaller) {
            onSkip()
        }
    }

    Box(
        modifier = Modifier
            .testTag(UiTestTags.WELCOME_SCREEN)
            .fillMaxSize()
            .background(EinkWhite)
    ) {
        Scaffold(
            containerColor = EinkWhite,
            topBar = {
                WelcomeTopActions(
                    selectedLanguageCode = state.selectedLanguageCode,
                    isLanguageMenuOpen = isLanguageMenuOpen,
                    onToggleLanguageMenu = { isLanguageMenuOpen = !isLanguageMenuOpen },
                    onSkip = onSkip
                )
            },
            bottomBar = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(EinkWhite)
                        .navigationBarsPadding(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 640.dp)
                            .padding(horizontal = 24.dp, vertical = 16.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        TactilePrimaryButton(
                            text = stringResource(
                                if (isBooxDevice) {
                                    R.string.welcome_start_setup_cta
                                } else {
                                    R.string.welcome_continue_non_boox_cta
                                }
                            ),
                            onClick = onStartSetup,
                            trailingIconRes = R.drawable.ic_arrow_forward,
                            modifier = Modifier.testTag(UiTestTags.WELCOME_START_CTA)
                        )
                    }
                }
            }
        ) { innerPadding ->
            val scrollState = rememberScrollState()
            @Suppress("UnusedBoxWithConstraintsScope")
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .background(EinkWhite)
                    .padding(innerPadding)
            ) {
                val useTwoColumnSpec = maxWidth >= 500.dp
                val readersIndex = if (isBooxDevice) "02" else "01"
                val formatsIndex = if (isBooxDevice) "03" else "02"
                val featuresIndex = if (isBooxDevice) "04" else "03"
                val privacyIndex = if (isBooxDevice) "05" else "04"

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(scrollState)
                        .padding(start = 24.dp, end = 24.dp, top = 8.dp, bottom = 24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 640.dp),
                        verticalArrangement = Arrangement.spacedBy(20.dp)
                    ) {
                        // Masthead with "Welcome to BookCover" title and app logo
                        if (useTwoColumnSpec) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 4.dp),
                                horizontalArrangement = Arrangement.spacedBy(20.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Text(
                                        text = stringResource(R.string.welcome_title),
                                        color = EinkBlack,
                                        fontFamily = GoogleSansFlex,
                                        fontWeight = FontWeight.ExtraBold,
                                        fontSize = 38.sp,
                                        lineHeight = 44.sp,
                                        letterSpacing = (-0.8).sp,
                                        style = TextStyle(lineBreak = LineBreak.Heading)
                                    )
                                    Text(
                                        text = stringResource(R.string.welcome_subtitle),
                                        color = EinkBlack,
                                        fontFamily = GoogleSansFlex,
                                        fontWeight = FontWeight.Medium,
                                        fontSize = 18.sp,
                                        lineHeight = 26.sp,
                                        style = TextStyle(lineBreak = LineBreak.Heading)
                                    )
                                }
                                Image(
                                    painter = painterResource(id = R.drawable.welcome_app_logo),
                                    contentDescription = null,
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier.height(92.dp)
                                )
                            }
                        } else {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 4.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Image(
                                    painter = painterResource(id = R.drawable.welcome_app_logo),
                                    contentDescription = null,
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier.height(76.dp)
                                )
                                Text(
                                    text = stringResource(R.string.welcome_title),
                                    color = EinkBlack,
                                    fontFamily = GoogleSansFlex,
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 34.sp,
                                    lineHeight = 40.sp,
                                    letterSpacing = (-0.6).sp,
                                    style = TextStyle(lineBreak = LineBreak.Heading)
                                )
                                Text(
                                    text = stringResource(R.string.welcome_subtitle),
                                    color = EinkBlack,
                                    fontFamily = GoogleSansFlex,
                                    fontWeight = FontWeight.Medium,
                                    fontSize = 17.sp,
                                    lineHeight = 25.sp,
                                    style = TextStyle(lineBreak = LineBreak.Heading)
                                )
                            }
                        }

                        if (!isBooxDevice) {
                            WelcomeNonBooxCallout(deviceLabel = deviceLabel)
                        }

                        // High-contrast E-Ink spec table
                        Column(modifier = Modifier.fillMaxWidth()) {
                            HorizontalDivider(thickness = 2.dp, color = EinkBlack)

                            if (isBooxDevice) {
                                WelcomeSpecRow(
                                    index = "01",
                                    label = stringResource(R.string.welcome_spec_device_label),
                                    useTwoColumn = useTwoColumnSpec,
                                    valueContent = {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.Start),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = deviceLabel,
                                                color = EinkBlack,
                                                fontFamily = GoogleSansFlex,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 18.sp,
                                                lineHeight = 24.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f)
                                            )
                                            Box(
                                                modifier = Modifier
                                                    .testTag(UiTestTags.WELCOME_DEVICE_BOOX_BADGE)
                                                    .border(1.5.dp, EinkBlack, RectangleShape)
                                                    .padding(horizontal = 9.dp, vertical = 4.dp)
                                            ) {
                                                Row(
                                                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Icon(
                                                        painter = painterResource(R.drawable.ic_check),
                                                        contentDescription = null,
                                                        tint = EinkBlack,
                                                        modifier = Modifier.size(13.dp)
                                                    )
                                                    Text(
                                                        text = stringResource(R.string.welcome_device_boox_badge),
                                                        color = EinkBlack,
                                                        fontFamily = GoogleSansFlex,
                                                        fontWeight = FontWeight.Bold,
                                                        fontSize = 13.sp,
                                                        letterSpacing = 0.5.sp,
                                                        maxLines = 1
                                                    )
                                                }
                                            }
                                        }
                                    }
                                )
                                SpecHairlineDivider()
                            }

                            WelcomeSpecRow(
                                index = readersIndex,
                                label = stringResource(R.string.welcome_spec_readers_label),
                                useTwoColumn = useTwoColumnSpec,
                                valueContent = {
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        WELCOME_READER_NAMES.forEach { readerName ->
                                            WelcomeBadgeChip(label = readerName)
                                        }
                                    }
                                }
                            )
                            SpecHairlineDivider()

                            WelcomeSpecRow(
                                index = formatsIndex,
                                label = stringResource(R.string.welcome_spec_formats_label),
                                useTwoColumn = useTwoColumnSpec,
                                valueContent = {
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        WELCOME_FILE_FORMATS.forEach { formatName ->
                                            WelcomeBadgeChip(label = formatName)
                                        }
                                    }
                                }
                            )
                            SpecHairlineDivider()

                            WelcomeSpecRow(
                                index = featuresIndex,
                                label = stringResource(R.string.welcome_spec_features_label),
                                useTwoColumn = useTwoColumnSpec,
                                twoColumnAlignment = Alignment.Top,
                                valueContent = {
                                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                        WelcomeFeatureBullet(
                                            title = stringResource(R.string.welcome_spec_feature_sync_title),
                                            description = stringResource(R.string.welcome_spec_feature_sync_desc)
                                        )
                                        WelcomeFeatureBullet(
                                            title = stringResource(R.string.welcome_spec_feature_progress_title),
                                            description = stringResource(R.string.welcome_spec_feature_progress_desc)
                                        )
                                        WelcomeFeatureBullet(
                                            title = stringResource(R.string.welcome_spec_feature_style_title),
                                            description = stringResource(R.string.welcome_spec_feature_style_desc)
                                        )
                                    }
                                }
                            )
                            SpecHairlineDivider()

                            val privacyValue = stringResource(R.string.welcome_spec_privacy_value)
                            val privacySub = stringResource(R.string.welcome_spec_privacy_sub)
                            WelcomeSpecRow(
                                index = privacyIndex,
                                label = stringResource(R.string.welcome_spec_privacy_label),
                                useTwoColumn = useTwoColumnSpec,
                                valueContent = {
                                    Text(
                                        text = buildAnnotatedString {
                                            withStyle(
                                                SpanStyle(
                                                    color = EinkBlack,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            ) {
                                                append(privacyValue)
                                            }
                                            withStyle(
                                                SpanStyle(
                                                    color = EinkBlack,
                                                    fontWeight = FontWeight.Medium
                                                )
                                            ) {
                                                append(" - ")
                                                append(privacySub)
                                            }
                                        },
                                        fontFamily = GoogleSansFlex,
                                        fontSize = 18.sp,
                                        lineHeight = 24.sp
                                    )
                                }
                            )

                            HorizontalDivider(thickness = 2.dp, color = EinkBlack)
                        }
                    }
                }
            }
        }

        if (isLanguageMenuOpen) {
            OnboardingLanguageOverlay(
                title = stringResource(R.string.settings_language_title),
                selectedCode = state.selectedLanguageCode,
                onDismiss = { isLanguageMenuOpen = false },
                onSelectLanguage = { code ->
                    callbacks.onSelectLanguage(code)
                    isLanguageMenuOpen = false
                }
            )
        }
    }
}

@Composable
private fun WelcomeBadgeChip(label: String) {
    Box(
        modifier = Modifier
            .background(EinkWhite, RectangleShape)
            .border(2.dp, EinkBlack, RectangleShape)
            .padding(horizontal = 12.dp, vertical = 6.dp)
    ) {
        Text(
            text = label,
            color = EinkBlack,
            fontFamily = GoogleSansFlex,
            fontWeight = FontWeight.Bold,
            fontSize = 16.sp
        )
    }
}

@Composable
private fun WelcomeTopActions(
    selectedLanguageCode: String,
    isLanguageMenuOpen: Boolean,
    onToggleLanguageMenu: () -> Unit,
    onSkip: () -> Unit
) {
    val langBg = if (isLanguageMenuOpen) EinkBlack else EinkWhite
    val langFg = if (isLanguageMenuOpen) EinkWhite else EinkBlack
    val activeLang = AppLocalization.optionForCode(selectedLanguageCode)
    val langChipText = if (activeLang.code == "SYSTEM") {
        stringResource(R.string.language_system_chip)
    } else {
        activeLang.code
    }
    val langA11y = "${stringResource(R.string.settings_language_title)}: $langChipText"

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(EinkWhite)
            .statusBarsPadding()
            .padding(horizontal = 24.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
        verticalAlignment = Alignment.CenterVertically
    ) {
        BrutalistShadowBox(shadowOffset = 2.dp) {
            Row(
                modifier = Modifier
                    .testTag(UiTestTags.ONBOARDING_LANG_CHIP)
                    .defaultMinSize(minHeight = 38.dp)
                    .background(langBg, RectangleShape)
                    .border(1.5.dp, EinkBlack, RectangleShape)
                    .semantics(mergeDescendants = true) {
                        contentDescription = langA11y
                    }
                    .clickable(role = Role.Button, onClick = onToggleLanguageMenu)
                    .padding(horizontal = 10.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                GlobeVectorIcon(tint = langFg, size = 15.dp)
                Text(
                    text = langChipText,
                    color = langFg,
                    fontFamily = GoogleSansFlex,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    letterSpacing = 0.6.sp
                )
                ChevronUpDownIcon(pointingDown = true, tint = langFg, size = 12.dp)
            }
        }

        BrutalistShadowBox(shadowOffset = 2.dp) {
            Box(
                modifier = Modifier
                    .defaultMinSize(minHeight = 38.dp)
                    .background(EinkWhite, RectangleShape)
                    .border(1.5.dp, EinkBlack, RectangleShape)
                    .clickable(role = Role.Button, onClick = onSkip)
                    .padding(horizontal = 12.dp, vertical = 7.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = stringResource(R.string.onboarding_skip),
                    color = EinkBlack,
                    fontFamily = GoogleSansFlex,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    letterSpacing = 0.8.sp,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun WelcomeFeatureBullet(title: String, description: String) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.Top
    ) {
        Box(
            modifier = Modifier
                .padding(top = 9.dp)
                .size(6.dp)
                .background(EinkBlack, RectangleShape)
        )
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                color = EinkBlack,
                fontFamily = GoogleSansFlex,
                fontWeight = FontWeight.Bold,
                fontSize = 18.sp,
                lineHeight = 24.sp
            )
            Text(
                text = description,
                color = EinkBlack,
                fontFamily = GoogleSansFlex,
                fontWeight = FontWeight.Medium,
                fontSize = 16.sp,
                lineHeight = 22.sp
            )
        }
    }
}

@Composable
private fun WelcomeNonBooxBadge() {
    Box(
        modifier = Modifier
            .background(EinkBlack, RectangleShape)
            .padding(horizontal = 8.dp, vertical = 4.dp)
    ) {
        Text(
            text = stringResource(R.string.welcome_device_non_boox_badge),
            color = EinkWhite,
            fontFamily = GoogleSansFlex,
            fontWeight = FontWeight.Bold,
            fontSize = 13.sp,
            letterSpacing = 0.7.sp,
            maxLines = 1
        )
    }
}

@Composable
private fun WelcomeNonBooxCallout(deviceLabel: String) {
    BrutalistShadowBox(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(UiTestTags.WELCOME_DEVICE_NON_BOOX_BANNER),
        shadowOffset = 3.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(EinkWhite, RectangleShape)
                .border(2.dp, EinkBlack, RectangleShape)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            @Suppress("UnusedBoxWithConstraintsScope")
            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                val stackHeader = maxWidth < 460.dp
                if (stackHeader) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        WelcomeNonBooxBadge()
                        Text(
                            text = stringResource(R.string.welcome_device_non_boox_title),
                            color = EinkBlack,
                            fontFamily = GoogleSansFlex,
                            fontWeight = FontWeight.Bold,
                            fontSize = 17.sp,
                            lineHeight = 22.sp,
                            letterSpacing = 0.5.sp
                        )
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(R.string.welcome_device_non_boox_title),
                            color = EinkBlack,
                            fontFamily = GoogleSansFlex,
                            fontWeight = FontWeight.Bold,
                            fontSize = 17.sp,
                            lineHeight = 22.sp,
                            letterSpacing = 0.5.sp,
                            modifier = Modifier.weight(1f)
                        )
                        WelcomeNonBooxBadge()
                    }
                }
            }
            HorizontalDivider(thickness = 1.dp, color = EinkBlack)
            Text(
                text = stringResource(
                    R.string.welcome_device_non_boox_body,
                    deviceLabel
                ),
                color = EinkBlack,
                fontFamily = GoogleSansFlex,
                fontWeight = FontWeight.Medium,
                fontSize = 16.sp,
                lineHeight = 23.sp
            )
        }
    }
}

@Composable
private fun WelcomeSpecRow(
    index: String,
    label: String,
    useTwoColumn: Boolean,
    twoColumnAlignment: Alignment.Vertical = Alignment.CenterVertically,
    valueContent: @Composable () -> Unit
) {
    if (useTwoColumn) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 13.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = twoColumnAlignment
        ) {
            Row(
                modifier = Modifier.width(192.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                WelcomeIndexBadge(index = index)
                Text(
                    text = label,
                    color = EinkBlack,
                    fontFamily = GoogleSansFlex,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                    letterSpacing = 0.7.sp
                )
            }
            Box(
                modifier = Modifier.weight(1f),
                contentAlignment = if (twoColumnAlignment == Alignment.CenterVertically) {
                    Alignment.CenterStart
                } else {
                    Alignment.TopStart
                }
            ) {
                valueContent()
            }
        }
    } else {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                WelcomeIndexBadge(index = index)
                Text(
                    text = label,
                    color = EinkBlack,
                    fontFamily = GoogleSansFlex,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                    letterSpacing = 0.7.sp
                )
            }
            valueContent()
        }
    }
}

@Composable
private fun WelcomeIndexBadge(index: String) {
    Box(
        modifier = Modifier
            .size(32.dp)
            .background(EinkWhite, RectangleShape)
            .border(2.dp, EinkBlack, RectangleShape),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = index,
            color = EinkBlack,
            fontFamily = GoogleSansFlex,
            fontWeight = FontWeight.Bold,
            fontSize = 16.sp
        )
    }
}

@Composable
private fun SpecHairlineDivider() {
    HorizontalDivider(
        thickness = 1.5.dp,
        color = EinkBlack.copy(alpha = 0.45f)
    )
}

private fun formatWelcomeDeviceLabel(manufacturer: String, model: String): String {
    val cleanMfg = manufacturer.trim()
    val cleanModel = model.trim()
    return when {
        cleanModel.isBlank() && cleanMfg.isBlank() -> "Android"
        cleanModel.isBlank() -> cleanMfg
        cleanMfg.isBlank() -> cleanModel
        cleanModel.contains(cleanMfg, ignoreCase = true) -> cleanModel
        else -> "$cleanMfg $cleanModel"
    }
}
