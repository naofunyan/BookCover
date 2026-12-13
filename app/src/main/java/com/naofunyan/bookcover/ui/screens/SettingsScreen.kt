package com.naofunyan.bookcover.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import com.naofunyan.bookcover.BuildConfig
import com.naofunyan.bookcover.DebugDiagnosticsLauncher
import com.naofunyan.bookcover.R
import com.naofunyan.bookcover.data.BookQueryResult
import com.naofunyan.bookcover.data.NeoReaderRepository
import com.naofunyan.bookcover.localization.AppLocalization
import com.naofunyan.bookcover.preferences.SideButtonAction
import com.naofunyan.bookcover.preferences.SyncPreferences
import com.naofunyan.bookcover.ui.UiTestTags
import com.naofunyan.bookcover.ui.components.ChevronUpDownIcon
import com.naofunyan.bookcover.ui.theme.BooxTextSizes
import com.naofunyan.bookcover.ui.theme.GoogleSansFlex
import com.naofunyan.bookcover.ui.theme.BrutalistSectionCard
import com.naofunyan.bookcover.ui.theme.BrutalistShadowBox
import com.naofunyan.bookcover.ui.theme.EinkBlack
import com.naofunyan.bookcover.ui.theme.EinkMutedText
import com.naofunyan.bookcover.ui.theme.EinkSurfaceTint
import com.naofunyan.bookcover.ui.theme.EinkThinDivider
import com.naofunyan.bookcover.ui.theme.EinkWhite
import com.naofunyan.bookcover.updates.UpdateCheckState
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

private sealed interface SettingsOverlay {
    data object None : SettingsOverlay
    data object Language : SettingsOverlay
    data object Faq : SettingsOverlay
    data object Feedback : SettingsOverlay
    data object Licenses : SettingsOverlay
    data object Privacy : SettingsOverlay
    data object ReadingApps : SettingsOverlay
}

@Composable
fun SettingsScreen(
    state: BookCoverUiState,
    callbacks: BookCoverCallbacks,
    modifier: Modifier = Modifier,
    sideButtonScrollEvent: SideButtonScrollEvent? = null,
    openReadingAppsSignal: Int = 0
) {
    val scrollState = rememberScrollState()
    var activeOverlay by remember { mutableStateOf<SettingsOverlay>(SettingsOverlay.None) }

    LaunchedEffect(openReadingAppsSignal) {
        if (openReadingAppsSignal > 0) {
            activeOverlay = SettingsOverlay.ReadingApps
        }
    }

    LaunchedEffect(sideButtonScrollEvent?.id) {
        val event = sideButtonScrollEvent ?: return@LaunchedEffect
        if (activeOverlay == SettingsOverlay.None) {
            scrollState.jumpPage(event.direction)
        }
    }

    BackHandler(enabled = activeOverlay != SettingsOverlay.None) {
        activeOverlay = SettingsOverlay.None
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
                BooxIntegrationCategory(
                    state = state,
                    callbacks = callbacks,
                    onOpenReadingApps = { activeOverlay = SettingsOverlay.ReadingApps }
                )

                // Category 3: Display & Device Info
                DisplayAndDeviceCategory(
                    state = state,
                    isWideGrid = isWideGrid,
                    callbacks = callbacks,
                    onOpenLanguageModal = { activeOverlay = SettingsOverlay.Language }
                )

                // Category 4: Help, Updates & About
                HelpUpdatesAndAboutCategory(
                    state = state,
                    isTwoColDocs = isTwoColDocs,
                    callbacks = callbacks,
                    onOpenFaq = { activeOverlay = SettingsOverlay.Faq },
                    onOpenLicenses = { activeOverlay = SettingsOverlay.Licenses },
                    onOpenPrivacy = { activeOverlay = SettingsOverlay.Privacy },
                    onOpenFeedback = { activeOverlay = SettingsOverlay.Feedback }
                )
            }
        }

        when (activeOverlay) {
            SettingsOverlay.None -> Unit
            SettingsOverlay.Language -> SettingsLanguageModal(
                selectedLanguageCode = state.selectedLanguageCode,
                onSelectLanguage = { code ->
                    callbacks.onSelectLanguage(code)
                    activeOverlay = SettingsOverlay.None
                },
                onDismiss = { activeOverlay = SettingsOverlay.None }
            )
            SettingsOverlay.Faq -> SettingsFaqModal(
                onDismiss = { activeOverlay = SettingsOverlay.None }
            )
            SettingsOverlay.Feedback -> SettingsFeedbackModal(
                state = state,
                onOpenUrl = callbacks.onOpenReleaseUrl,
                onDismiss = { activeOverlay = SettingsOverlay.None }
            )
            SettingsOverlay.Licenses -> OpenSourceLicensesView(
                includeSentry = state.isCrashReportingSupported,
                onOpenUrl = callbacks.onOpenReleaseUrl,
                onBack = { activeOverlay = SettingsOverlay.None },
                sideButtonScrollEvent = sideButtonScrollEvent
            )
            SettingsOverlay.Privacy -> PrivacyPolicyView(
                onBack = { activeOverlay = SettingsOverlay.None },
                sideButtonScrollEvent = sideButtonScrollEvent
            )
            SettingsOverlay.ReadingApps -> SettingsReadingAppsView(
                state = state,
                callbacks = callbacks,
                onBack = { activeOverlay = SettingsOverlay.None },
                sideButtonScrollEvent = sideButtonScrollEvent
            )
        }
    }
}

@Composable
private fun AutoSyncAndPowerCategory(
    state: BookCoverUiState,
    callbacks: BookCoverCallbacks
) {
    BrutalistSectionCard(
        title = stringResource(R.string.settings_cat_autosync_power),
        iconRes = R.drawable.ic_bolt
    ) {
        // Row 1: Background Auto-Sync
        SettingsActionRow(
            title = stringResource(R.string.settings_autosync_title),
            description = stringResource(
                if (state.isAutoSyncEnabled) {
                    R.string.settings_autosync_desc_on
                } else {
                    R.string.settings_autosync_desc_off
                }
            ),
            buttonText = stringResource(
                if (state.isAutoSyncEnabled) R.string.common_on else R.string.common_off
            ),
            buttonInverted = state.isAutoSyncEnabled,
            modifier = Modifier.testTag(UiTestTags.SETTINGS_AUTOSYNC_ROW),
            onButtonClick = {
                callbacks.onToggleAutoSync(!state.isAutoSyncEnabled)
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
                    fontSize = BooxTextSizes.Title
                )
                Text(
                    text = stringResource(R.string.settings_boox_freeze_desc),
                    color = EinkBlack,
                    fontSize = BooxTextSizes.Body,
                    lineHeight = 21.sp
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
                    fontFamily = GoogleSansFlex,
                    fontSize = BooxTextSizes.BodySecondary,
                    lineHeight = 20.sp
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
    state: BookCoverUiState,
    callbacks: BookCoverCallbacks,
    onOpenReadingApps: () -> Unit
) {
    BrutalistSectionCard(
        title = stringResource(R.string.settings_cat_integration),
        iconRes = R.drawable.ic_terminal
    ) {
        val enabledReaderCount = state.readerSourceStatuses.count { it.isEnabled }.let { count ->
            if (count > 0 || state.readerSourceStatuses.isNotEmpty()) count else 1
        }
        SettingsActionRow(
            title = stringResource(R.string.settings_reading_apps_title),
            description = stringResource(R.string.settings_reading_apps_desc, enabledReaderCount),
            buttonText = stringResource(R.string.common_open),
            buttonInverted = false,
            showArrow = true,
            modifier = Modifier.testTag(UiTestTags.SETTINGS_READING_APPS_ROW),
            onButtonClick = onOpenReadingApps
        )

        HorizontalDivider(thickness = 2.dp, color = EinkBlack)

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
                modifier = Modifier.testTag(UiTestTags.SETTINGS_NAVIBALL_ROW),
                onButtonClick = { callbacks.onToggleNaviBallSync(!state.isNaviBallSyncEnabled) }
            )

            if (state.isNaviBallSyncEnabled) {
                DashedDivider()
                Row(
                    modifier = Modifier
                        .testTag(UiTestTags.SETTINGS_NAVIBALL_GUIDE)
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
                            fontSize = BooxTextSizes.Body,
                            lineHeight = 21.sp,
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

        // Row 4 (Devices with 2 physical side buttons only): Side Buttons
        if (state.profile.hasSideButtons) {
            HorizontalDivider(thickness = 2.dp, color = EinkBlack)
            SideButtonsDropdownRow(
                selectedAction = state.sideButtonAction,
                onSelectAction = callbacks.onSideButtonActionChange
            )
        }

        // Row 5 (Play flavor only): Book Library Folders (SAF)
        if (state.storageFlavor == "play") {
            HorizontalDivider(thickness = 2.dp, color = EinkBlack)
            PlaySafFoldersRow(state = state, callbacks = callbacks)
        }
    }
}

@Composable
private fun SideButtonsDropdownRow(
    selectedAction: SideButtonAction,
    onSelectAction: (SideButtonAction) -> Unit
) {
    var showMenu by remember { mutableStateOf(false) }
    val density = LocalDensity.current
    val gapPx = with(density) { 4.dp.roundToPx() }
    val localizedContext = LocalContext.current
    val localizedConfig = LocalConfiguration.current

    val dropdownPositionProvider = remember(gapPx) {
        object : PopupPositionProvider {
            override fun calculatePosition(
                anchorBounds: IntRect,
                windowSize: IntSize,
                layoutDirection: LayoutDirection,
                popupContentSize: IntSize
            ): IntOffset {
                val spaceBelow = windowSize.height - anchorBounds.bottom - gapPx
                val y = if (spaceBelow >= popupContentSize.height || spaceBelow >= anchorBounds.top) {
                    anchorBounds.bottom + gapPx
                } else {
                    (anchorBounds.top - popupContentSize.height - gapPx).coerceAtLeast(0)
                }
                val x = (anchorBounds.right - popupContentSize.width)
                    .coerceIn(0, (windowSize.width - popupContentSize.width).coerceAtLeast(0))
                return IntOffset(x, y)
            }
        }
    }

    Row(
        modifier = Modifier
            .testTag(UiTestTags.SETTINGS_SIDE_BUTTONS_ROW)
            .fillMaxWidth()
            .clickable { showMenu = !showMenu }
            .padding(14.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = stringResource(R.string.settings_side_buttons_title),
                color = EinkBlack,
                fontWeight = FontWeight.Bold,
                fontSize = BooxTextSizes.Title
            )
            Text(
                text = stringResource(selectedAction.descriptionRes),
                color = EinkBlack,
                fontSize = BooxTextSizes.Body,
                lineHeight = 21.sp
            )
        }

        Box {
            BrutalistShadowBox(shadowOffset = 2.dp) {
                Row(
                    modifier = Modifier
                        .testTag(UiTestTags.SETTINGS_SIDE_BUTTONS_TRIGGER)
                        .width(116.dp)
                        .defaultMinSize(minHeight = 42.dp)
                        .background(EinkWhite, RectangleShape)
                        .border(2.dp, EinkBlack, RectangleShape)
                        .clickable { showMenu = !showMenu }
                        .padding(horizontal = 8.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(selectedAction.shortLabelRes),
                        color = EinkBlack,
                        fontFamily = GoogleSansFlex,
                        fontWeight = FontWeight.Bold,
                        fontSize = BooxTextSizes.Control,
                        letterSpacing = 0.4.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.width(5.dp))
                    ChevronUpDownIcon(
                        pointingDown = !showMenu,
                        tint = EinkBlack,
                        size = 11.dp
                    )
                }
            }

            if (showMenu) {
                Popup(
                    popupPositionProvider = dropdownPositionProvider,
                    onDismissRequest = { showMenu = false },
                    properties = PopupProperties(focusable = true)
                ) {
                    CompositionLocalProvider(
                        LocalContext provides localizedContext,
                        LocalConfiguration provides localizedConfig
                    ) {
                        BrutalistShadowBox(
                            modifier = Modifier.width(188.dp),
                            shadowOffset = 3.dp
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .border(2.dp, EinkBlack, RectangleShape)
                                    .background(EinkWhite)
                            ) {
                                SideButtonAction.entries.forEachIndexed { idx, action ->
                                    if (idx > 0) {
                                        HorizontalDivider(thickness = 2.dp, color = EinkBlack)
                                    }
                                    val isSelected = action == selectedAction
                                    Row(
                                        modifier = Modifier
                                            .testTag(UiTestTags.settingsSideButtonsOption(action.name))
                                            .fillMaxWidth()
                                            .background(EinkWhite)
                                            .clickable {
                                                onSelectAction(action)
                                                showMenu = false
                                            }
                                            .padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = stringResource(action.displayNameRes),
                                            color = EinkBlack,
                                            fontFamily = GoogleSansFlex,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = BooxTextSizes.BodySecondary,
                                            letterSpacing = 0.4.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        if (isSelected) {
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Icon(
                                                painter = painterResource(id = R.drawable.ic_check),
                                                contentDescription = null,
                                                tint = EinkBlack,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PlaySafFoldersRow(
    state: BookCoverUiState,
    callbacks: BookCoverCallbacks
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(UiTestTags.SETTINGS_SAF_SECTION)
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
                    fontSize = BooxTextSizes.Title
                )
                Text(
                    text = stringResource(R.string.settings_saf_folders_desc),
                    color = EinkBlack,
                    fontSize = BooxTextSizes.Body,
                    lineHeight = 21.sp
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
                        fontFamily = GoogleSansFlex,
                        fontWeight = FontWeight.Bold,
                        fontSize = BooxTextSizes.Caption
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
                                fontSize = BooxTextSizes.BodySecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = stringResource(R.string.settings_saf_read_only_access),
                                color = EinkMutedText,
                                fontFamily = GoogleSansFlex,
                                fontWeight = FontWeight.Bold,
                                fontSize = BooxTextSizes.Caption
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
    state: BookCoverUiState,
    isWideGrid: Boolean,
    callbacks: BookCoverCallbacks,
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
            modifier = Modifier.testTag(UiTestTags.SETTINGS_LANGUAGE_ROW),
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
                        fontSize = BooxTextSizes.Title
                    )
                    Text(
                        text = stringResource(R.string.settings_ui_scale_desc),
                        color = EinkBlack,
                        fontSize = BooxTextSizes.Body,
                        lineHeight = 21.sp
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Box(
                    modifier = Modifier
                        .width(118.dp)
                        .border(2.dp, EinkBlack, RectangleShape)
                        .background(EinkSurfaceTint)
                        .padding(horizontal = 6.dp, vertical = 5.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (scalePercent == 100) {
                            stringResource(R.string.settings_ui_scale_default)
                        } else {
                            stringResource(R.string.settings_ui_scale_custom, scalePercent)
                        },
                        color = EinkBlack,
                        fontFamily = GoogleSansFlex,
                        fontWeight = FontWeight.Bold,
                        fontSize = BooxTextSizes.Caption,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            BrutalistConnectedTrack(modifier = Modifier.fillMaxWidth()) {
                SyncPreferences.APP_UI_SCALE_OPTIONS.forEachIndexed { index, scaleOption ->
                    if (index > 0) {
                        BrutalistTrackDivider()
                    }
                    val optionPct = (scaleOption * 100f).roundToInt()
                    val isSelected = abs(state.appUiScale - scaleOption) < 0.01f
                    BrutalistSegmentItem(
                        text = stringResource(R.string.settings_ui_scale_percent, optionPct),
                        isSelected = isSelected,
                        onClick = { callbacks.onAppUiScaleChange(scaleOption) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag(UiTestTags.settingsUiScaleOption(optionPct))
                    )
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
    state: BookCoverUiState,
    isWideGrid: Boolean
) {
    val profile = state.profile
    val modelLabel = FeedbackLinks.formatDeviceName(profile)
    val cpuText = profile.cpuLabel.ifBlank { "—" }
    val ramText = profile.ramLabel.ifBlank { stringResource(R.string.settings_diag_ram_unknown) }

    val readerStatus = stringResource(
        when (state.bookResult) {
            is BookQueryResult.Success -> R.string.settings_diag_reader_loaded
            is BookQueryResult.EmptyLibrary -> R.string.settings_diag_reader_none
            is BookQueryResult.Error -> R.string.settings_diag_reader_error
            null -> R.string.common_checking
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
            fontFamily = GoogleSansFlex,
            fontWeight = FontWeight.Bold,
            fontSize = BooxTextSizes.Caption,
            letterSpacing = 0.5.sp
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = modelLabel,
            color = EinkBlack,
            fontWeight = FontWeight.Bold,
            fontSize = BooxTextSizes.Title,
            lineHeight = 21.sp
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = cpuText,
            color = EinkMutedText,
            fontFamily = GoogleSansFlex,
            fontSize = BooxTextSizes.Caption,
            lineHeight = 17.sp
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = ramText,
            color = EinkBlack,
            fontFamily = GoogleSansFlex,
            fontWeight = FontWeight.Bold,
            fontSize = BooxTextSizes.Caption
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
            fontFamily = GoogleSansFlex,
            fontWeight = FontWeight.Bold,
            fontSize = BooxTextSizes.Caption,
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
                    fontFamily = GoogleSansFlex,
                    fontWeight = FontWeight.Bold,
                    fontSize = BooxTextSizes.Caption
                )
                Text(
                    text = dpiText,
                    color = EinkMutedText,
                    fontFamily = GoogleSansFlex,
                    fontWeight = FontWeight.Bold,
                    fontSize = BooxTextSizes.Caption
                )
            }
            Text(
                text = stringResource(R.string.common_dimensions_px, profileWidth, profileHeight),
                color = EinkBlack,
                fontWeight = FontWeight.Bold,
                fontSize = BooxTextSizes.Title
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
                    fontFamily = GoogleSansFlex,
                    fontWeight = FontWeight.Bold,
                    fontSize = BooxTextSizes.Caption
                )
                val colorDpiText = if (densityDpi > 0) {
                    stringResource(R.string.common_dpi, (densityDpi / 2).coerceAtLeast(75))
                } else {
                    "—"
                }
                Text(
                    text = colorDpiText,
                    color = EinkMutedText,
                    fontFamily = GoogleSansFlex,
                    fontWeight = FontWeight.Bold,
                    fontSize = BooxTextSizes.Caption
                )
            }
            Text(
                text = stringResource(R.string.common_dimensions_px, profileWidth / 2, profileHeight / 2),
                color = EinkBlack,
                fontWeight = FontWeight.Bold,
                fontSize = BooxTextSizes.Title
            )
        } else {
            Text(
                text = stringResource(R.string.common_dimensions_px, profileWidth, profileHeight),
                color = EinkBlack,
                fontWeight = FontWeight.Bold,
                fontSize = BooxTextSizes.Title
            )
            Spacer(modifier = Modifier.height(4.dp))
            val bucketSuffix = if (densityBucket.isNotBlank()) " · $densityBucket" else ""
            Text(
                text = "$dpiText$bucketSuffix",
                color = EinkMutedText,
                fontFamily = GoogleSansFlex,
                fontSize = BooxTextSizes.Caption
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
            fontFamily = GoogleSansFlex,
            fontWeight = FontWeight.Bold,
            fontSize = BooxTextSizes.Caption,
            letterSpacing = 0.5.sp
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = NeoReaderRepository.NEO_READER_PACKAGE,
            color = EinkBlack,
            fontWeight = FontWeight.Bold,
            fontSize = BooxTextSizes.Title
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
                fontFamily = GoogleSansFlex,
                fontWeight = FontWeight.Bold,
                fontSize = BooxTextSizes.Caption
            )
        }
    }
}

@Composable
private fun HelpUpdatesAndAboutCategory(
    state: BookCoverUiState,
    isTwoColDocs: Boolean,
    callbacks: BookCoverCallbacks,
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
                    .let { base ->
                        if (DebugDiagnosticsLauncher.isAvailable) {
                            base.clickable(onClick = callbacks.onVersionBadgeTap)
                        } else {
                            base
                        }
                    },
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
                    val distributionLabel = when (BuildConfig.FLAVOR_DISTRIBUTION.lowercase(Locale.ROOT)) {
                        "play" -> stringResource(R.string.settings_dist_play)
                        "fdroid" -> stringResource(R.string.settings_dist_other, "F-DROID")
                        else -> stringResource(
                            R.string.settings_dist_other,
                            BuildConfig.FLAVOR_DISTRIBUTION.uppercase(Locale.ROOT)
                        )
                    }
                    Text(
                        text = stringResource(
                            R.string.settings_version_header,
                            BuildConfig.VERSION_NAME.uppercase(Locale.US),
                            distributionLabel
                        ),
                        color = EinkBlack,
                        fontFamily = GoogleSansFlex,
                        fontWeight = FontWeight.Bold,
                        fontSize = BooxTextSizes.BodySecondary,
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
                        color = EinkBlack,
                        fontFamily = GoogleSansFlex,
                        fontWeight = FontWeight.Medium,
                        fontSize = BooxTextSizes.BodySecondary
                    )
                }
            }

            if (isGithubFlavor) {
                val updateState = state.updateCheckState
                val btnText = stringResource(
                    when (updateState) {
                        UpdateCheckState.Checking -> R.string.common_checking
                        is UpdateCheckState.UpdateAvailable -> R.string.common_update
                        else -> R.string.settings_btn_check_update
                    }
                )
                SettingsRowFixedButton(
                    text = btnText,
                    isInverted = updateState is UpdateCheckState.UpdateAvailable,
                    showArrow = updateState is UpdateCheckState.UpdateAvailable,
                    modifier = Modifier.testTag(UiTestTags.SETTINGS_UPDATE_ACTION_BTN),
                    onClick = {
                        when (updateState) {
                            is UpdateCheckState.UpdateAvailable -> callbacks.onOpenUpdateModal()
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
                modifier = Modifier.testTag(UiTestTags.SETTINGS_CRASH_REPORTING_ROW),
                onButtonClick = {
                    callbacks.onToggleCrashReporting(!state.isCrashReportingEnabled)
                }
            )
            HorizontalDivider(thickness = 2.dp, color = EinkBlack)
        }

        // 2x2 Documentation & Legal Grid
        val openActionLabel = stringResource(R.string.common_open)
        val viewActionLabel = stringResource(R.string.common_view)
        val docItems = listOf(
            Triple(stringResource(R.string.settings_doc_setup_guide), openActionLabel, callbacks.onOpenOnboarding) to null,
            Triple(stringResource(R.string.settings_doc_faq), openActionLabel, onOpenFaq) to UiTestTags.SETTINGS_DOC_FAQ,
            Triple(stringResource(R.string.settings_doc_licenses), viewActionLabel, onOpenLicenses) to UiTestTags.SETTINGS_DOC_LICENSES,
            Triple(stringResource(R.string.settings_doc_privacy), viewActionLabel, onOpenPrivacy) to UiTestTags.SETTINGS_DOC_PRIVACY
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (isTwoColDocs) {
                docItems.chunked(2).forEach { rowItems ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        rowItems.forEach { (item, tag) ->
                            val (title, actionLabel, onClick) = item
                            DocGridButton(
                                title = title,
                                actionLabel = actionLabel,
                                onClick = onClick,
                                modifier = Modifier
                                    .weight(1f)
                                    .then(if (tag != null) Modifier.testTag(tag) else Modifier)
                            )
                        }
                    }
                }
            } else {
                docItems.forEach { (item, tag) ->
                    val (title, actionLabel, onClick) = item
                    DocGridButton(
                        title = title,
                        actionLabel = actionLabel,
                        onClick = onClick,
                        modifier = if (tag != null) Modifier.testTag(tag) else Modifier
                    )
                }
            }

            DocGridButton(
                title = stringResource(R.string.settings_doc_feedback),
                actionLabel = openActionLabel,
                onClick = onOpenFeedback,
                modifier = Modifier.testTag(UiTestTags.SETTINGS_DOC_FEEDBACK)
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
    modifier: Modifier = Modifier,
    showArrow: Boolean = false,
    onButtonClick: () -> Unit
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onButtonClick)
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
                fontSize = BooxTextSizes.Title
            )
            Text(
                text = description,
                color = EinkBlack,
                fontSize = BooxTextSizes.Body,
                lineHeight = 21.sp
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
internal fun SettingsActionLabel(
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
            fontFamily = GoogleSansFlex,
            fontWeight = FontWeight.Bold,
            fontSize = BooxTextSizes.Control,
            letterSpacing = 0.5.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (showArrow) {
            Spacer(modifier = Modifier.width(6.dp))
            Icon(
                painter = painterResource(id = R.drawable.ic_open_in_new),
                contentDescription = null,
                tint = color,
                modifier = Modifier.size(15.dp)
            )
        }
    }
}

@Composable
private fun SettingsRowFixedButton(
    text: String,
    isInverted: Boolean,
    modifier: Modifier = Modifier,
    showArrow: Boolean = false,
    onClick: () -> Unit
) {
    val bg = if (isInverted) EinkBlack else EinkWhite
    val fg = if (isInverted) EinkWhite else EinkBlack
    BrutalistShadowBox(shadowOffset = 2.dp) {
        Box(
            modifier = modifier
                .width(116.dp)
                .defaultMinSize(minHeight = 42.dp)
                .background(bg, RectangleShape)
                .border(2.dp, EinkBlack, RectangleShape)
                .clickable(role = Role.Button, onClick = onClick)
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
internal fun DocGridButton(
    title: String,
    actionLabel: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    BrutalistShadowBox(modifier = modifier, shadowOffset = 2.dp) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 46.dp)
                .border(2.dp, EinkBlack, RectangleShape)
                .background(EinkWhite)
                .clickable(role = Role.Button, onClick = onClick)
                .padding(horizontal = 14.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = title,
                color = EinkBlack,
                fontFamily = GoogleSansFlex,
                fontWeight = FontWeight.Bold,
                fontSize = BooxTextSizes.Control,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.width(8.dp))
            SettingsActionLabel(
                text = actionLabel,
                color = EinkBlack,
                showArrow = true
            )
        }
    }
}

@Composable
private fun DashedDivider() {
    val dashEffect = remember { PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f) }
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
            pathEffect = dashEffect
        )
    }
}

