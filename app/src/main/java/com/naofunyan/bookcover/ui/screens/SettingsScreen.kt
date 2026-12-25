package com.naofunyan.bookcover.ui.screens

import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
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
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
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
import com.naofunyan.bookcover.localization.AppLocalization
import com.naofunyan.bookcover.preferences.SideButtonAction
import com.naofunyan.bookcover.preferences.SyncPreferences
import com.naofunyan.bookcover.ui.UiTestTags
import com.naofunyan.bookcover.ui.components.BrutalistInlineSwitch
import com.naofunyan.bookcover.ui.components.ChevronUpDownIcon
import com.naofunyan.bookcover.ui.components.rememberBrutalistInlineSwitchWidth
import com.naofunyan.bookcover.ui.theme.BooxTextSizes
import com.naofunyan.bookcover.ui.theme.GoogleSansFlex
import com.naofunyan.bookcover.ui.theme.BrutalistSectionCard
import com.naofunyan.bookcover.ui.theme.BrutalistShadowBox
import com.naofunyan.bookcover.ui.theme.EinkBlack
import com.naofunyan.bookcover.ui.theme.EinkMutedText
import com.naofunyan.bookcover.ui.theme.EinkSurfaceTint
import com.naofunyan.bookcover.ui.theme.EinkWhite
import com.naofunyan.bookcover.updates.UpdateCheckState
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

private sealed interface SettingsOverlay {
    data object None : SettingsOverlay
    data object Language : SettingsOverlay
    data object OwnerInfo : SettingsOverlay
    data object Faq : SettingsOverlay
    data object Feedback : SettingsOverlay
    data object Licenses : SettingsOverlay
    data object Privacy : SettingsOverlay
    data object ReadingApps : SettingsOverlay
    data object PrivacyExclusions : SettingsOverlay
    data object BooxSetup : SettingsOverlay
    data object Diagnostics : SettingsOverlay
}

@Composable
fun SettingsScreen(
    state: BookCoverUiState,
    callbacks: BookCoverCallbacks,
    modifier: Modifier = Modifier,
    sideButtonScrollEvent: SideButtonScrollEvent? = null,
    openReadingAppsSignal: Int = 0,
    resetToRootSignal: Int = 0,
    isActive: Boolean = true
) {
    val scrollState = rememberScrollState()
    var activeOverlay by remember { mutableStateOf<SettingsOverlay>(SettingsOverlay.None) }

    LaunchedEffect(isActive) {
        if (!isActive && activeOverlay != SettingsOverlay.None) {
            activeOverlay = SettingsOverlay.None
        }
    }

    LaunchedEffect(openReadingAppsSignal) {
        if (openReadingAppsSignal > 0) {
            activeOverlay = SettingsOverlay.ReadingApps
        }
    }

    LaunchedEffect(resetToRootSignal) {
        if (resetToRootSignal > 0) {
            activeOverlay = SettingsOverlay.None
            scrollState.scrollTo(0)
        }
    }

    LaunchedEffect(sideButtonScrollEvent?.id) {
        val event = sideButtonScrollEvent ?: return@LaunchedEffect
        if (activeOverlay == SettingsOverlay.None) {
            scrollState.jumpPage(event.direction)
        }
    }

    BackHandler(enabled = isActive && activeOverlay != SettingsOverlay.None) {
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
            val isTwoColDocs = maxWidth >= 460.dp
            val stackRowActions = maxWidth < 460.dp
            val cardInnerWidthDp = (maxWidth.coerceAtMost(860.dp) - 64.dp).coerceAtLeast(160.dp)

            Column(
                modifier = Modifier
                    .widthIn(max = 860.dp)
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                // Category 1: Sync & Reading
                SyncAndReadingCategory(
                    state = state,
                    stackButtonAtBottom = stackRowActions,
                    callbacks = callbacks,
                    onOpenReadingApps = { activeOverlay = SettingsOverlay.ReadingApps },
                    onOpenPrivacyExclusions = { activeOverlay = SettingsOverlay.PrivacyExclusions }
                )

                // Category 2: Boox Integration
                BooxIntegrationHubCategory(
                    stackButtonAtBottom = stackRowActions,
                    onOpenBooxSetup = { activeOverlay = SettingsOverlay.BooxSetup }
                )

                // Category 3: Appearance & Controls
                AppearanceAndControlsCategory(
                    state = state,
                    stackButtonAtBottom = stackRowActions,
                    cardInnerWidthDp = cardInnerWidthDp,
                    callbacks = callbacks,
                    onOpenLanguageModal = { activeOverlay = SettingsOverlay.Language },
                    onOpenOwnerInfoModal = { activeOverlay = SettingsOverlay.OwnerInfo }
                )

                // Category 4: About & Support
                AboutAndSupportCategory(
                    state = state,
                    isTwoColDocs = isTwoColDocs,
                    stackButtonAtBottom = stackRowActions,
                    callbacks = callbacks,
                    onOpenDiagnostics = { activeOverlay = SettingsOverlay.Diagnostics },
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
            SettingsOverlay.OwnerInfo -> SettingsOwnerInfoModal(
                initialText = state.renderConfig.ownerInfoText,
                initialPosition = state.renderConfig.ownerInfoPosition,
                onSave = callbacks.onSaveOwnerInfo,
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
            SettingsOverlay.PrivacyExclusions -> SettingsPrivacyView(
                state = state,
                callbacks = callbacks,
                onBack = { activeOverlay = SettingsOverlay.None },
                sideButtonScrollEvent = sideButtonScrollEvent
            )
            SettingsOverlay.BooxSetup -> SettingsBooxSetupView(
                state = state,
                callbacks = callbacks,
                onBack = { activeOverlay = SettingsOverlay.None },
                sideButtonScrollEvent = sideButtonScrollEvent
            )
            SettingsOverlay.Diagnostics -> SettingsDeviceDiagnosticsView(
                state = state,
                onBack = { activeOverlay = SettingsOverlay.None },
                sideButtonScrollEvent = sideButtonScrollEvent
            )
        }
    }
}

@Composable
private fun SyncAndReadingCategory(
    state: BookCoverUiState,
    stackButtonAtBottom: Boolean,
    callbacks: BookCoverCallbacks,
    onOpenReadingApps: () -> Unit,
    onOpenPrivacyExclusions: () -> Unit
) {
    val openButtonText = stringResource(R.string.common_open)
    val addFolderButtonText = stringResource(
        if (state.grantedBookFolders.isEmpty()) {
            R.string.settings_saf_btn_add_first
        } else {
            R.string.settings_saf_btn_add_more
        }
    )
    val removeButtonText = stringResource(R.string.common_remove)
    val categoryButtonWidth = rememberUnifiedSettingsButtonWidth(
        buttons = buildList {
            add(openButtonText to true)
            if (state.storageFlavor == "play") {
                add(addFolderButtonText to false)
                if (state.grantedBookFolders.isNotEmpty()) {
                    add(removeButtonText to false)
                }
            }
        }
    )

    BrutalistSectionCard(
        title = stringResource(R.string.settings_cat_sync_reading),
        iconRes = R.drawable.ic_sync
    ) {
        SettingsToggleRow(
            title = stringResource(R.string.settings_autosync_title),
            description = stringResource(
                if (state.isAutoSyncEnabled) {
                    R.string.settings_autosync_desc_on
                } else {
                    R.string.settings_autosync_desc_off
                }
            ),
            checked = state.isAutoSyncEnabled,
            onCheckedChange = callbacks.onToggleAutoSync,
            buttonWidth = categoryButtonWidth,
            stackCompact = stackButtonAtBottom,
            modifier = Modifier.testTag(UiTestTags.SETTINGS_AUTOSYNC_ROW)
        )

        HorizontalDivider(thickness = 2.dp, color = EinkBlack)

        SettingsActionRow(
            title = stringResource(R.string.settings_reading_apps_title),
            description = stringResource(R.string.settings_reading_apps_desc),
            buttonText = openButtonText,
            buttonInverted = false,
            buttonMinWidth = categoryButtonWidth,
            trailingIconRes = R.drawable.ic_arrow_forward,
            stackButtonAtBottom = stackButtonAtBottom,
            modifier = Modifier.testTag(UiTestTags.SETTINGS_READING_APPS_ROW),
            onButtonClick = onOpenReadingApps
        )

        HorizontalDivider(thickness = 2.dp, color = EinkBlack)

        val exclusionsDesc = stringResource(R.string.settings_privacy_exclusions_desc_empty)
        SettingsActionRow(
            title = stringResource(R.string.settings_privacy_exclusions_title),
            description = exclusionsDesc,
            buttonText = openButtonText,
            buttonInverted = false,
            buttonMinWidth = categoryButtonWidth,
            trailingIconRes = R.drawable.ic_arrow_forward,
            stackButtonAtBottom = stackButtonAtBottom,
            modifier = Modifier.testTag(UiTestTags.SETTINGS_PRIVACY_EXCLUSIONS_ROW),
            onButtonClick = onOpenPrivacyExclusions
        )

        if (state.storageFlavor == "play") {
            HorizontalDivider(thickness = 2.dp, color = EinkBlack)
            PlaySafFoldersRow(
                state = state,
                stackButtonAtBottom = stackButtonAtBottom,
                buttonMinWidth = categoryButtonWidth,
                callbacks = callbacks
            )
        }
    }
}

@Composable
private fun BooxIntegrationHubCategory(
    stackButtonAtBottom: Boolean,
    onOpenBooxSetup: () -> Unit
) {
    BrutalistSectionCard(
        title = stringResource(R.string.settings_cat_boox_integration),
        iconRes = R.drawable.ic_track_changes
    ) {
        SettingsActionRow(
            title = stringResource(R.string.settings_boox_setup_title),
            description = stringResource(R.string.settings_boox_setup_desc),
            buttonText = stringResource(R.string.common_open),
            buttonInverted = false,
            trailingIconRes = R.drawable.ic_arrow_forward,
            stackButtonAtBottom = stackButtonAtBottom,
            modifier = Modifier.testTag(UiTestTags.SETTINGS_BOOX_SETUP_ROW),
            onButtonClick = onOpenBooxSetup
        )
    }
}

@Composable
private fun SideButtonsDropdownRow(
    selectedAction: SideButtonAction,
    stackButtonAtBottom: Boolean,
    maxMenuWidthDp: Dp,
    onSelectAction: (SideButtonAction) -> Unit
) {
    var showMenu by remember { mutableStateOf(false) }

    val rowModifier = Modifier
        .testTag(UiTestTags.SETTINGS_SIDE_BUTTONS_ROW)
        .fillMaxWidth()
        .clickable { showMenu = !showMenu }
        .padding(14.dp)

    if (stackButtonAtBottom) {
        Column(
            modifier = rowModifier,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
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
            SideButtonsTriggerWithPopup(
                selectedAction = selectedAction,
                showMenu = showMenu,
                fullWidth = true,
                maxMenuWidthDp = maxMenuWidthDp,
                onToggleMenu = { showMenu = !showMenu },
                onDismissMenu = { showMenu = false },
                onSelectAction = onSelectAction
            )
        }
    } else {
        Row(
            modifier = rowModifier,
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
            SideButtonsTriggerWithPopup(
                selectedAction = selectedAction,
                showMenu = showMenu,
                fullWidth = false,
                maxMenuWidthDp = maxMenuWidthDp,
                onToggleMenu = { showMenu = !showMenu },
                onDismissMenu = { showMenu = false },
                onSelectAction = onSelectAction
            )
        }
    }
}

@Composable
private fun SideButtonsTriggerWithPopup(
    selectedAction: SideButtonAction,
    showMenu: Boolean,
    fullWidth: Boolean,
    maxMenuWidthDp: Dp,
    onToggleMenu: () -> Unit,
    onDismissMenu: () -> Unit,
    onSelectAction: (SideButtonAction) -> Unit
) {
    val triggerWidthPxRef = remember { IntArray(1) }
    val density = LocalDensity.current
    val gapPx = with(density) { 4.dp.roundToPx() }
    val marginPx = with(density) { 8.dp.roundToPx() }
    val localizedContext = LocalContext.current
    val localizedConfig = LocalConfiguration.current
    val optionTextStyle = remember {
        TextStyle(
            fontFamily = GoogleSansFlex,
            fontWeight = FontWeight.Bold,
            fontSize = BooxTextSizes.BodySecondary,
            letterSpacing = 0.4.sp
        )
    }
    val optionLabels = SideButtonAction.entries.map { stringResource(it.displayNameRes) }
    val widestLabelPx = optionLabels
        .map { rememberTextWidthPx(text = it, style = optionTextStyle) }
        .maxOrNull() ?: 0
    val widestLabelDp = with(density) { widestLabelPx.toDp() }
    val requiredInnerWidthDp = (widestLabelDp + 72.dp).coerceAtLeast(196.dp)

    val dropdownPositionProvider = remember(gapPx, marginPx) {
        object : PopupPositionProvider {
            override fun calculatePosition(
                anchorBounds: IntRect,
                windowSize: IntSize,
                layoutDirection: LayoutDirection,
                popupContentSize: IntSize
            ): IntOffset {
                val spaceBelow = windowSize.height - anchorBounds.bottom - gapPx - marginPx
                val spaceAbove = anchorBounds.top - gapPx - marginPx
                val y = if (spaceBelow >= popupContentSize.height || spaceBelow >= spaceAbove) {
                    (anchorBounds.bottom + gapPx)
                        .coerceAtMost((windowSize.height - popupContentSize.height - marginPx).coerceAtLeast(marginPx))
                } else {
                    (anchorBounds.top - popupContentSize.height - gapPx).coerceAtLeast(marginPx)
                }
                val x = (anchorBounds.right - popupContentSize.width)
                    .coerceIn(marginPx, (windowSize.width - popupContentSize.width - marginPx).coerceAtLeast(marginPx))
                return IntOffset(x, y)
            }
        }
    }

    Box(modifier = if (fullWidth) Modifier.fillMaxWidth() else Modifier) {
        BrutalistShadowBox(
            modifier = if (fullWidth) Modifier.fillMaxWidth() else Modifier,
            shadowOffset = 2.dp
        ) {
            Row(
                modifier = Modifier
                    .testTag(UiTestTags.SETTINGS_SIDE_BUTTONS_TRIGGER)
                    .then(if (fullWidth) Modifier.fillMaxWidth() else Modifier.widthIn(min = 116.dp))
                    .defaultMinSize(minHeight = 42.dp)
                    .onSizeChanged { triggerWidthPxRef[0] = it.width }
                    .background(EinkWhite, RectangleShape)
                    .border(2.dp, EinkBlack, RectangleShape)
                    .clickable(onClick = onToggleMenu)
                    .padding(horizontal = 10.dp, vertical = 8.dp),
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
                Spacer(modifier = Modifier.width(6.dp))
                ChevronUpDownIcon(
                    pointingDown = !showMenu,
                    tint = EinkBlack,
                    size = 11.dp
                )
            }
        }

        if (showMenu) {
            val measuredTriggerWidthPx = triggerWidthPxRef[0]
            val menuInnerWidthDp = if (fullWidth && measuredTriggerWidthPx > 0) {
                with(density) { measuredTriggerWidthPx.toDp() }
            } else {
                requiredInnerWidthDp.coerceAtMost(maxMenuWidthDp)
            }
            Popup(
                popupPositionProvider = dropdownPositionProvider,
                onDismissRequest = onDismissMenu,
                properties = PopupProperties(focusable = true)
            ) {
                CompositionLocalProvider(
                    LocalDensity provides density,
                    LocalContext provides localizedContext,
                    LocalConfiguration provides localizedConfig
                ) {
                    BrutalistShadowBox(
                        modifier = Modifier.width(menuInnerWidthDp + 2.dp),
                        shadowOffset = 2.dp
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 320.dp)
                                .verticalScroll(rememberScrollState())
                                .border(2.dp, EinkBlack, RectangleShape)
                                .background(EinkWhite)
                        ) {
                            SideButtonAction.entries.forEachIndexed { idx, action ->
                                if (idx > 0) {
                                    HorizontalDivider(thickness = 2.dp, color = EinkBlack)
                                }
                                val isSelected = action == selectedAction
                                val rowBg = if (isSelected) EinkBlack else EinkWhite
                                val rowFg = if (isSelected) EinkWhite else EinkBlack
                                Row(
                                    modifier = Modifier
                                        .testTag(UiTestTags.settingsSideButtonsOption(action.name))
                                        .fillMaxWidth()
                                        .defaultMinSize(minHeight = 44.dp)
                                        .background(rowBg)
                                        .clickable {
                                            onSelectAction(action)
                                            onDismissMenu()
                                        }
                                        .padding(horizontal = 14.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = optionLabels[idx],
                                        color = rowFg,
                                        style = optionTextStyle,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    if (isSelected) {
                                        Spacer(modifier = Modifier.width(12.dp))
                                        Icon(
                                            painter = painterResource(id = R.drawable.ic_check),
                                            contentDescription = null,
                                            tint = rowFg,
                                            modifier = Modifier.size(18.dp)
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

@Composable
private fun PlaySafFoldersRow(
    state: BookCoverUiState,
    stackButtonAtBottom: Boolean,
    buttonMinWidth: Dp,
    callbacks: BookCoverCallbacks
) {
    val addButtonText = stringResource(
        if (state.grantedBookFolders.isEmpty()) {
            R.string.settings_saf_btn_add_first
        } else {
            R.string.settings_saf_btn_add_more
        }
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(UiTestTags.SETTINGS_SAF_SECTION)
    ) {
        if (stackButtonAtBottom) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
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
                    text = addButtonText,
                    isInverted = state.grantedBookFolders.isEmpty(),
                    fullWidth = true,
                    onClick = callbacks.onRequestStoragePermission
                )
            }
        } else {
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
                    text = addButtonText,
                    isInverted = state.grantedBookFolders.isEmpty(),
                    minWidth = buttonMinWidth,
                    onClick = callbacks.onRequestStoragePermission
                )
            }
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
                if (stackButtonAtBottom) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(EinkSurfaceTint)
                            .padding(start = 20.dp, end = 14.dp, top = 10.dp, bottom = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        SafFolderLabelRow(
                            displayLabel = folder.displayLabel,
                            modifier = Modifier.fillMaxWidth()
                        )
                        SettingsRowFixedButton(
                            text = stringResource(R.string.common_remove),
                            isInverted = false,
                            fullWidth = true,
                            onClick = { callbacks.onRemoveSafFolder(folder.uri) }
                        )
                    }
                } else {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(EinkSurfaceTint)
                            .padding(start = 20.dp, end = 14.dp, top = 10.dp, bottom = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        SafFolderLabelRow(
                            displayLabel = folder.displayLabel,
                            modifier = Modifier.weight(1f)
                        )
                        SettingsRowFixedButton(
                            text = stringResource(R.string.common_remove),
                            isInverted = false,
                            minWidth = buttonMinWidth,
                            onClick = { callbacks.onRemoveSafFolder(folder.uri) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SafFolderLabelRow(
    displayLabel: String,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.height(IntrinsicSize.Min),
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
                text = displayLabel,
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
}

@Composable
private fun AppearanceAndControlsCategory(
    state: BookCoverUiState,
    stackButtonAtBottom: Boolean,
    cardInnerWidthDp: Dp,
    callbacks: BookCoverCallbacks,
    onOpenLanguageModal: () -> Unit,
    onOpenOwnerInfoModal: () -> Unit
) {
    BrutalistSectionCard(
        title = stringResource(R.string.settings_cat_appearance_controls),
        iconRes = R.drawable.ic_tune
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
            stackButtonAtBottom = stackButtonAtBottom,
            modifier = Modifier.testTag(UiTestTags.SETTINGS_LANGUAGE_ROW),
            onButtonClick = onOpenLanguageModal
        )

        HorizontalDivider(thickness = 2.dp, color = EinkBlack)

        // Row 2: App Interface Scale (4-Stop Segmented Track)
        val density = LocalDensity.current
        val scalePercent = (state.appUiScale * 100f).roundToInt()
        val isDefaultScale = scalePercent == 100
        val scaleTitle = stringResource(R.string.settings_ui_scale_title)
        val scaleBadgeText = stringResource(R.string.settings_ui_scale_default)
        val titleStyle = TextStyle(
            fontWeight = FontWeight.Bold,
            fontSize = BooxTextSizes.Title
        )
        val badgeTextStyle = TextStyle(
            fontFamily = GoogleSansFlex,
            fontWeight = FontWeight.Bold,
            fontSize = if (stackButtonAtBottom) 11.sp else BooxTextSizes.Caption,
            letterSpacing = 0.4.sp
        )
        val titleWidthPx = rememberTextWidthPx(text = scaleTitle, style = titleStyle)
        val badgeTextWidthPx = rememberTextWidthPx(text = scaleBadgeText, style = badgeTextStyle)
        val cardInnerWidthPx = with(density) { cardInnerWidthDp.roundToPx() }
        val chromeAndGapPx = with(density) { 29.dp.roundToPx() }
        val badgeFitsInline = !isDefaultScale || !stackButtonAtBottom ||
            (titleWidthPx + badgeTextWidthPx + chromeAndGapPx) <= cardInnerWidthPx

        val scaleBadge: @Composable () -> Unit = {
            Box(
                modifier = Modifier
                    .border(1.5.dp, EinkBlack, RectangleShape)
                    .padding(horizontal = 8.dp, vertical = 3.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = scaleBadgeText,
                    color = EinkBlack,
                    style = badgeTextStyle,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (stackButtonAtBottom) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(if (badgeFitsInline) 4.dp else 6.dp)
                ) {
                    if (isDefaultScale && badgeFitsInline) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = scaleTitle,
                                color = EinkBlack,
                                fontWeight = FontWeight.Bold,
                                fontSize = BooxTextSizes.Title
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            scaleBadge()
                        }
                    } else {
                        Text(
                            text = scaleTitle,
                            color = EinkBlack,
                            fontWeight = FontWeight.Bold,
                            fontSize = BooxTextSizes.Title
                        )
                        if (isDefaultScale) {
                            scaleBadge()
                        }
                    }
                    Text(
                        text = stringResource(R.string.settings_ui_scale_desc),
                        color = EinkBlack,
                        fontSize = BooxTextSizes.Body,
                        lineHeight = 21.sp
                    )
                }
            } else {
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
                            text = scaleTitle,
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
                    if (isDefaultScale) {
                        Spacer(modifier = Modifier.width(12.dp))
                        scaleBadge()
                    }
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

        // Row 3: Owner Info
        val hasOwnerInfo = state.renderConfig.hasOwnerInfo
        SettingsActionRow(
            title = stringResource(R.string.settings_owner_info_title),
            description = if (hasOwnerInfo) {
                state.renderConfig.ownerInfoText
            } else {
                stringResource(R.string.settings_owner_info_desc_empty)
            },
            buttonText = stringResource(if (hasOwnerInfo) R.string.common_edit else R.string.common_add),
            buttonInverted = false,
            stackButtonAtBottom = stackButtonAtBottom,
            modifier = Modifier.testTag(UiTestTags.SETTINGS_OWNER_INFO_ROW),
            onButtonClick = onOpenOwnerInfoModal
        )

        HorizontalDivider(thickness = 2.dp, color = EinkBlack)

        // Row 4: E-Ink Cover Enhancement
        SettingsToggleRow(
            title = stringResource(R.string.settings_eink_enhancement_title),
            description = stringResource(
                if (state.renderConfig.einkEnhancementEnabled) {
                    R.string.settings_eink_enhancement_desc_on
                } else {
                    R.string.settings_eink_enhancement_desc_off
                }
            ),
            checked = state.renderConfig.einkEnhancementEnabled,
            onCheckedChange = callbacks.onToggleEinkEnhancement,
            stackCompact = stackButtonAtBottom,
            modifier = Modifier.testTag(UiTestTags.SETTINGS_EINK_ENHANCEMENT_ROW)
        )

        if (state.profile.hasSideButtons) {
            HorizontalDivider(thickness = 2.dp, color = EinkBlack)
            SideButtonsDropdownRow(
                selectedAction = state.sideButtonAction,
                stackButtonAtBottom = stackButtonAtBottom,
                maxMenuWidthDp = cardInnerWidthDp,
                onSelectAction = callbacks.onSideButtonActionChange
            )
        }
    }
}

@Composable
private fun AboutAndSupportCategory(
    state: BookCoverUiState,
    isTwoColDocs: Boolean,
    stackButtonAtBottom: Boolean,
    callbacks: BookCoverCallbacks,
    onOpenDiagnostics: () -> Unit,
    onOpenFaq: () -> Unit,
    onOpenLicenses: () -> Unit,
    onOpenPrivacy: () -> Unit,
    onOpenFeedback: () -> Unit
) {
    val isGithubFlavor = state.storageFlavor == "github"
    val updateState = state.updateCheckState
    val updateBtnText = stringResource(
        when (updateState) {
            UpdateCheckState.Checking -> R.string.common_checking
            is UpdateCheckState.UpdateAvailable -> R.string.common_update
            else -> R.string.settings_btn_check_update
        }
    )
    val viewActionLabel = stringResource(R.string.common_view)
    val categoryButtonWidth = rememberUnifiedSettingsButtonWidth(
        buttons = buildList {
            if (isGithubFlavor) {
                add(updateBtnText to (updateState is UpdateCheckState.UpdateAvailable))
            }
            add(viewActionLabel to true)
        }
    )

    BrutalistSectionCard(
        title = stringResource(R.string.settings_cat_help_about),
        iconRes = R.drawable.ic_info
    ) {
        // Version & Update Check Row (5-tap hidden gesture opens Legacy UI & Diagnostics)
        val versionSummaryContent: @Composable (Modifier) -> Unit = { summaryModifier ->
            Row(
                modifier = summaryModifier.let { base ->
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
        }

        val githubUpdateButton: @Composable (Boolean) -> Unit = { fullWidth ->
            SettingsRowFixedButton(
                text = updateBtnText,
                isInverted = updateState is UpdateCheckState.UpdateAvailable,
                trailingIconRes = if (updateState is UpdateCheckState.UpdateAvailable) {
                    R.drawable.ic_arrow_forward
                } else {
                    null
                },
                minWidth = categoryButtonWidth,
                fullWidth = fullWidth,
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

        if (stackButtonAtBottom && isGithubFlavor) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                versionSummaryContent(Modifier.fillMaxWidth())
                githubUpdateButton(true)
            }
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                versionSummaryContent(Modifier.weight(1f))
                if (isGithubFlavor) {
                    githubUpdateButton(false)
                }
            }
        }

        HorizontalDivider(thickness = 2.dp, color = EinkBlack)

        SettingsActionRow(
            title = stringResource(R.string.settings_diagnostics_title),
            description = stringResource(
                R.string.settings_diagnostics_summary,
                FeedbackLinks.formatDeviceName(state.profile),
                state.profile.panelWidth,
                state.profile.panelHeight
            ),
            buttonText = viewActionLabel,
            buttonInverted = false,
            buttonMinWidth = categoryButtonWidth,
            trailingIconRes = R.drawable.ic_arrow_forward,
            stackButtonAtBottom = stackButtonAtBottom,
            modifier = Modifier.testTag(UiTestTags.SETTINGS_DIAGNOSTICS_ROW),
            onButtonClick = onOpenDiagnostics
        )

        HorizontalDivider(thickness = 2.dp, color = EinkBlack)

        if (state.isCrashReportingSupported) {
            SettingsToggleRow(
                title = stringResource(R.string.settings_crash_reporting_title),
                description = stringResource(
                    if (state.isCrashReportingEnabled) {
                        R.string.settings_crash_reporting_desc_on
                    } else {
                        R.string.settings_crash_reporting_desc_off
                    }
                ),
                checked = state.isCrashReportingEnabled,
                onCheckedChange = callbacks.onToggleCrashReporting,
                buttonWidth = categoryButtonWidth,
                stackCompact = stackButtonAtBottom,
                modifier = Modifier.testTag(UiTestTags.SETTINGS_CRASH_REPORTING_ROW)
            )
            HorizontalDivider(thickness = 2.dp, color = EinkBlack)
        }

        // 2x2 Documentation & Legal Grid
        val openActionLabel = stringResource(R.string.common_open)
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
internal fun rememberUnifiedSettingsButtonWidth(
    buttons: List<Pair<String, Boolean>>,
    minWidth: Dp = 116.dp,
    maxWidth: Dp = 200.dp
): Dp {
    val density = LocalDensity.current
    val textMeasurer = rememberTextMeasurer()
    val labelStyle = remember {
        TextStyle(
            fontFamily = GoogleSansFlex,
            fontWeight = FontWeight.Bold,
            fontSize = BooxTextSizes.Control,
            letterSpacing = 0.5.sp
        )
    }
    return remember(textMeasurer, buttons, labelStyle, density, minWidth, maxWidth) {
        val measuredMax = buttons.map { (text, hasIcon) ->
            val textWidthPx = if (text.isEmpty()) {
                0
            } else {
                textMeasurer.measure(
                    text = text,
                    style = labelStyle,
                    softWrap = false,
                    maxLines = 1
                ).size.width
            }
            val textWidthDp = with(density) { textWidthPx.toDp() }
            textWidthDp + (if (hasIcon) 21.dp else 0.dp) + 30.dp
        }.maxOrNull() ?: minWidth
        measuredMax.coerceIn(minWidth, maxWidth)
    }
}

@Composable
internal fun SettingsToggleRow(
    title: String,
    description: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    buttonWidth: Dp = 116.dp,
    stackCompact: Boolean = false
) {
    val intrinsicSwitchWidth = rememberBrutalistInlineSwitchWidth()
    val resolvedSwitchWidth = if (stackCompact) intrinsicSwitchWidth else maxOf(intrinsicSwitchWidth, buttonWidth)
    val switchVisualHeight = if (stackCompact) 38.dp else 42.dp
    val thumbWidth = if (stackCompact) 20.dp else 22.dp
    val gripBarHeight = if (stackCompact) 13.dp else 15.dp
    val stateLabel = stringResource(if (checked) R.string.common_on else R.string.common_off)
    val switchControl: @Composable () -> Unit = {
        BrutalistShadowBox(shadowOffset = 2.dp) {
            BrutalistInlineSwitch(
                checked = checked,
                onCheckedChange = onCheckedChange,
                switchWidth = resolvedSwitchWidth,
                visualHeight = switchVisualHeight,
                minTouchHeight = switchVisualHeight,
                thumbWidth = thumbWidth,
                gripBarHeight = gripBarHeight,
                modifier = Modifier.testTag(UiTestTags.SETTINGS_INLINE_SWITCH),
                thumbTestTag = UiTestTags.SETTINGS_INLINE_SWITCH_THUMB,
                gripTestTag = UiTestTags.SETTINGS_INLINE_SWITCH_THUMB_GRIP,
                contentDescriptionText = "$title: $stateLabel",
                stateDescriptionText = stateLabel
            )
        }
    }

    if (stackCompact) {
        Column(
            modifier = modifier
                .fillMaxWidth()
                .clickable(role = Role.Switch, onClick = { onCheckedChange(!checked) })
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = title,
                    color = EinkBlack,
                    fontWeight = FontWeight.Bold,
                    fontSize = BooxTextSizes.Title,
                    modifier = Modifier.weight(1f)
                )
                switchControl()
            }
            Text(
                text = description,
                color = EinkBlack,
                fontSize = BooxTextSizes.Body,
                lineHeight = 21.sp
            )
        }
    } else {
        Row(
            modifier = modifier
                .fillMaxWidth()
                .clickable(role = Role.Switch, onClick = { onCheckedChange(!checked) })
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
            switchControl()
        }
    }
}

@Composable
internal fun SettingsActionRow(
    title: String,
    description: String,
    buttonText: String,
    buttonInverted: Boolean,
    modifier: Modifier = Modifier,
    @DrawableRes trailingIconRes: Int? = null,
    buttonMinWidth: Dp = 116.dp,
    stackButtonAtBottom: Boolean = false,
    onButtonClick: () -> Unit
) {
    val copyBlock: @Composable (Modifier) -> Unit = { copyModifier ->
        Column(
            modifier = copyModifier,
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
    }

    if (stackButtonAtBottom) {
        Column(
            modifier = modifier
                .fillMaxWidth()
                .clickable(role = Role.Button, onClick = onButtonClick)
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            copyBlock(Modifier.fillMaxWidth())
            SettingsRowFixedButton(
                text = buttonText,
                isInverted = buttonInverted,
                trailingIconRes = trailingIconRes,
                fullWidth = true,
                onClick = onButtonClick
            )
        }
    } else {
        Row(
            modifier = modifier
                .fillMaxWidth()
                .clickable(role = Role.Button, onClick = onButtonClick)
                .padding(14.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            copyBlock(Modifier.weight(1f))
            SettingsRowFixedButton(
                text = buttonText,
                isInverted = buttonInverted,
                trailingIconRes = trailingIconRes,
                minWidth = buttonMinWidth,
                onClick = onButtonClick
            )
        }
    }
}

@Composable
internal fun SettingsActionLabel(
    text: String,
    color: Color,
    @DrawableRes trailingIconRes: Int? = null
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
        if (trailingIconRes != null) {
            Spacer(modifier = Modifier.width(6.dp))
            Icon(
                painter = painterResource(id = trailingIconRes),
                contentDescription = null,
                tint = color,
                modifier = Modifier.size(15.dp)
            )
        }
    }
}

@Composable
internal fun SettingsRowFixedButton(
    text: String,
    isInverted: Boolean,
    modifier: Modifier = Modifier,
    @DrawableRes trailingIconRes: Int? = null,
    minWidth: Dp = 116.dp,
    fullWidth: Boolean = false,
    onClick: () -> Unit
) {
    val bg = if (isInverted) EinkBlack else EinkWhite
    val fg = if (isInverted) EinkWhite else EinkBlack
    BrutalistShadowBox(
        modifier = if (fullWidth) Modifier.fillMaxWidth() else Modifier,
        shadowOffset = 2.dp
    ) {
        Box(
            modifier = modifier
                .then(if (fullWidth) Modifier.fillMaxWidth() else Modifier.widthIn(min = minWidth, max = 200.dp))
                .defaultMinSize(minHeight = 42.dp)
                .background(bg, RectangleShape)
                .border(2.dp, EinkBlack, RectangleShape)
                .clickable(role = Role.Button, onClick = onClick)
                .padding(horizontal = 12.dp, vertical = 8.dp),
            contentAlignment = Alignment.Center
        ) {
            SettingsActionLabel(
                text = text,
                color = fg,
                trailingIconRes = trailingIconRes
            )
        }
    }
}

@Composable
internal fun DocGridButton(
    title: String,
    actionLabel: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    @DrawableRes trailingIconRes: Int? = R.drawable.ic_arrow_forward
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
                trailingIconRes = trailingIconRes
            )
        }
    }
}

@Composable
internal fun DashedDivider() {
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

