package com.naofunyan.bookcover.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.naofunyan.bookcover.R
import com.naofunyan.bookcover.data.BookQueryResult
import com.naofunyan.bookcover.data.ReaderSourceIds
import com.naofunyan.bookcover.data.ReaderSourceStatus
import com.naofunyan.bookcover.ui.UiTestTags
import com.naofunyan.bookcover.ui.theme.BooxTextSizes
import com.naofunyan.bookcover.ui.theme.BrutalistSectionCard
import com.naofunyan.bookcover.ui.theme.EinkBlack
import com.naofunyan.bookcover.ui.theme.EinkMutedText
import com.naofunyan.bookcover.ui.theme.EinkThinDivider
import com.naofunyan.bookcover.ui.theme.EinkWhite
import com.naofunyan.bookcover.ui.theme.GoogleSansFlex

/**
 * Dedicated sub-screen grouping one-time BOOX power/screensaver hooks and 1-tap sync shortcuts.
 */
@Composable
internal fun SettingsBooxSetupView(
    state: BookCoverUiState,
    callbacks: BookCoverCallbacks,
    onBack: () -> Unit,
    sideButtonScrollEvent: SideButtonScrollEvent? = null
) {
    val scrollState = rememberScrollState()

    LaunchedEffect(sideButtonScrollEvent?.id) {
        val event = sideButtonScrollEvent ?: return@LaunchedEffect
        scrollState.jumpPage(event.direction)
    }

    Box(
        modifier = Modifier
            .testTag(UiTestTags.SETTINGS_BOOX_SETUP_VIEW)
            .fillMaxSize()
            .background(EinkWhite)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {}
                )
        )
        Column(modifier = Modifier.fillMaxSize()) {
            SettingsSubScreenHeader(
                title = stringResource(R.string.settings_boox_setup_title),
                onBack = onBack
            )

            @Suppress("UnusedBoxWithConstraintsScope")
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(scrollState),
                contentAlignment = Alignment.TopCenter
            ) {
                val stackRowActions = maxWidth < 460.dp
                val openLabel = stringResource(R.string.common_open)
                val batteryButtonText = stringResource(
                    if (state.isBatteryOptimizedWhitelisted) {
                        R.string.settings_battery_btn_allowed
                    } else {
                        R.string.settings_battery_btn_restricted
                    }
                )
                val naviBallGuideButtonText = stringResource(R.string.settings_naviball_btn)
                val tileButtonText = stringResource(
                    if (state.isQuickTileAdded) {
                        R.string.settings_tile_btn_added
                    } else {
                        R.string.settings_tile_btn_add
                    }
                )
                val privacyTileButtonText = stringResource(
                    if (state.isPrivacyTileAdded) {
                        R.string.settings_tile_btn_added
                    } else {
                        R.string.settings_tile_btn_add
                    }
                )
                val actionButtonWidth = rememberUnifiedSettingsButtonWidth(
                    buttons = buildList {
                        add(openLabel to true)
                        add(batteryButtonText to false)
                        if (state.isNaviBallSyncEnabled) {
                            add(naviBallGuideButtonText to true)
                        }
                        add(tileButtonText to false)
                        add(privacyTileButtonText to false)
                    }
                )

                Column(
                    modifier = Modifier
                        .widthIn(max = 860.dp)
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(18.dp)
                ) {
                    // Card 1: Power & Screensaver
                    BrutalistSectionCard(
                        title = stringResource(R.string.settings_boox_section_power),
                        iconRes = R.drawable.ic_bolt
                    ) {
                        SettingsActionRow(
                            title = stringResource(R.string.settings_standby_image_title),
                            description = stringResource(R.string.settings_standby_image_desc),
                            buttonText = openLabel,
                            buttonInverted = false,
                            buttonMinWidth = actionButtonWidth,
                            trailingIconRes = R.drawable.ic_open_in_new,
                            stackButtonAtBottom = stackRowActions,
                            onButtonClick = callbacks.onOpenBooxScreensaverSettings
                        )

                        HorizontalDivider(thickness = 2.dp, color = EinkBlack)

                        SettingsActionRow(
                            title = stringResource(R.string.settings_battery_title),
                            description = stringResource(
                                if (state.isBatteryOptimizedWhitelisted) {
                                    R.string.settings_battery_desc_allowed
                                } else {
                                    R.string.settings_battery_desc_restricted
                                }
                            ),
                            buttonText = batteryButtonText,
                            buttonInverted = state.isBatteryOptimizedWhitelisted,
                            buttonMinWidth = actionButtonWidth,
                            stackButtonAtBottom = stackRowActions,
                            onButtonClick = callbacks.onOpenBatteryWhitelist
                        )

                        HorizontalDivider(thickness = 2.dp, color = EinkBlack)

                        val freezeCopy: @Composable (Modifier) -> Unit = { copyModifier ->
                            Column(
                                modifier = copyModifier,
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
                        }

                        if (stackRowActions) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable(onClick = callbacks.onOpenBooxAppManagement)
                                    .padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                freezeCopy(Modifier.fillMaxWidth())
                                SettingsRowFixedButton(
                                    text = openLabel,
                                    isInverted = false,
                                    trailingIconRes = R.drawable.ic_open_in_new,
                                    fullWidth = true,
                                    onClick = callbacks.onOpenBooxAppManagement
                                )
                            }
                        } else {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable(onClick = callbacks.onOpenBooxAppManagement)
                                    .padding(14.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                freezeCopy(Modifier.weight(1f))
                                SettingsRowFixedButton(
                                    text = openLabel,
                                    isInverted = false,
                                    minWidth = actionButtonWidth,
                                    trailingIconRes = R.drawable.ic_open_in_new,
                                    onClick = callbacks.onOpenBooxAppManagement
                                )
                            }
                        }
                    }

                    // Card 2: Quick Shortcuts
                    BrutalistSectionCard(
                        title = stringResource(R.string.settings_boox_section_shortcuts),
                        iconRes = R.drawable.ic_terminal
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            SettingsToggleRow(
                                title = stringResource(R.string.settings_naviball_title),
                                description = stringResource(R.string.settings_naviball_desc),
                                checked = state.isNaviBallSyncEnabled,
                                onCheckedChange = callbacks.onToggleNaviBallSync,
                                buttonWidth = actionButtonWidth,
                                stackCompact = stackRowActions,
                                modifier = Modifier.testTag(UiTestTags.SETTINGS_NAVIBALL_ROW)
                            )

                            if (state.isNaviBallSyncEnabled) {
                                DashedDivider()
                                val naviBallGuideContent: @Composable (Modifier) -> Unit = { guideModifier ->
                                    Row(
                                        modifier = guideModifier.height(IntrinsicSize.Min),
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
                                }

                                if (stackRowActions) {
                                    Column(
                                        modifier = Modifier
                                            .testTag(UiTestTags.SETTINGS_NAVIBALL_GUIDE)
                                            .fillMaxWidth()
                                            .padding(start = 20.dp, end = 14.dp, top = 10.dp, bottom = 10.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        naviBallGuideContent(Modifier.fillMaxWidth())
                                        SettingsRowFixedButton(
                                            text = naviBallGuideButtonText,
                                            isInverted = false,
                                            trailingIconRes = R.drawable.ic_open_in_new,
                                            fullWidth = true,
                                            onClick = callbacks.onOpenNaviBallSettings
                                        )
                                    }
                                } else {
                                    Row(
                                        modifier = Modifier
                                            .testTag(UiTestTags.SETTINGS_NAVIBALL_GUIDE)
                                            .fillMaxWidth()
                                            .padding(start = 20.dp, end = 14.dp, top = 10.dp, bottom = 10.dp),
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        naviBallGuideContent(Modifier.weight(1f))
                                        SettingsRowFixedButton(
                                            text = naviBallGuideButtonText,
                                            isInverted = false,
                                            minWidth = actionButtonWidth,
                                            trailingIconRes = R.drawable.ic_open_in_new,
                                            onClick = callbacks.onOpenNaviBallSettings
                                        )
                                    }
                                }
                            }
                        }

                        HorizontalDivider(thickness = 2.dp, color = EinkBlack)

                        SettingsActionRow(
                            title = stringResource(R.string.settings_tile_title),
                            description = stringResource(R.string.settings_tile_desc),
                            buttonText = tileButtonText,
                            buttonInverted = state.isQuickTileAdded,
                            buttonMinWidth = actionButtonWidth,
                            stackButtonAtBottom = stackRowActions,
                            onButtonClick = callbacks.onAddQuickTile
                        )

                        HorizontalDivider(thickness = 2.dp, color = EinkBlack)

                        SettingsActionRow(
                            title = stringResource(R.string.settings_privacy_tile_title),
                            description = stringResource(R.string.settings_privacy_tile_desc),
                            buttonText = privacyTileButtonText,
                            buttonInverted = state.isPrivacyTileAdded,
                            buttonMinWidth = actionButtonWidth,
                            stackButtonAtBottom = stackRowActions,
                            modifier = Modifier.testTag(UiTestTags.SETTINGS_BOOX_PRIVACY_TILE_ROW),
                            onButtonClick = callbacks.onAddPrivacyQuickTile
                        )
                    }
                }
            }
        }
    }
}

/**
 * Full-screen hardware, display, and active reader diagnostics sub-screen.
 */
@Composable
internal fun SettingsDeviceDiagnosticsView(
    state: BookCoverUiState,
    onBack: () -> Unit,
    sideButtonScrollEvent: SideButtonScrollEvent? = null
) {
    val context = LocalContext.current
    val scrollState = rememberScrollState()
    val diagnosticsText = remember(state.profile, state.selectedLanguageCode) {
        FeedbackLinks.buildClipboardDiagnosticsText(context, state.profile)
    }
    val clipboardLabel = stringResource(R.string.feedback_clipboard_label)
    val copiedClipboardMsg = stringResource(R.string.feedback_toast_copied_clipboard)

    LaunchedEffect(sideButtonScrollEvent?.id) {
        val event = sideButtonScrollEvent ?: return@LaunchedEffect
        scrollState.jumpPage(event.direction)
    }

    Box(
        modifier = Modifier
            .testTag(UiTestTags.SETTINGS_DIAGNOSTICS_VIEW)
            .fillMaxSize()
            .background(EinkWhite)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {}
                )
        )
        Column(modifier = Modifier.fillMaxSize()) {
            SettingsSubScreenHeader(
                title = stringResource(R.string.settings_diagnostics_title),
                onBack = onBack
            )

            @Suppress("UnusedBoxWithConstraintsScope")
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(scrollState),
                contentAlignment = Alignment.TopCenter
            ) {
                val isWideGrid = maxWidth >= 560.dp
                val stackRowActions = maxWidth < 460.dp

                Column(
                    modifier = Modifier
                        .widthIn(max = 860.dp)
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(18.dp)
                ) {
                    BrutalistSectionCard(
                        title = stringResource(R.string.settings_diagnostics_title),
                        iconRes = R.drawable.ic_smartphone
                    ) {
                        DeviceDiagnosticsGrid(state = state, isWideGrid = isWideGrid)

                        HorizontalDivider(thickness = 2.dp, color = EinkBlack)

                        SettingsActionRow(
                            title = stringResource(R.string.settings_diagnostics_copy_title),
                            description = stringResource(R.string.settings_diagnostics_copy_desc),
                            buttonText = stringResource(R.string.common_copy),
                            buttonInverted = false,
                            stackButtonAtBottom = stackRowActions,
                            modifier = Modifier.testTag(UiTestTags.SETTINGS_DIAGNOSTICS_COPY_BTN),
                            onButtonClick = {
                                val clipboard =
                                    context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                clipboard?.setPrimaryClip(
                                    ClipData.newPlainText(clipboardLabel, diagnosticsText)
                                )
                                Toast.makeText(context, copiedClipboardMsg, Toast.LENGTH_SHORT).show()
                            }
                        )
                    }
                }
            }
        }
    }
}

private fun resolveReaderDisplayName(
    sourceId: String,
    statuses: List<ReaderSourceStatus>
): String {
    statuses.firstOrNull { it.sourceId == sourceId }?.let { return it.displayName }
    return when (sourceId) {
        ReaderSourceIds.NEOREADER -> "NeoReader"
        ReaderSourceIds.KOREADER -> "KOReader"
        ReaderSourceIds.LIBRERA -> "Librera"
        ReaderSourceIds.READEST -> "Readest"
        else -> sourceId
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

    val enabledReaders = state.readerSourceStatuses.filter { it.isEnabled }
    val readerHeadline = when {
        state.bookResult is BookQueryResult.Success ->
            resolveReaderDisplayName(state.bookResult.book.sourceId, state.readerSourceStatuses)
        enabledReaders.isNotEmpty() ->
            enabledReaders.joinToString(", ") { it.displayName }
        state.readerSourceStatuses.isNotEmpty() ->
            stringResource(R.string.settings_diag_reader_none_enabled)
        else -> "NeoReader"
    }
    val readerSubline = if (state.bookResult is BookQueryResult.Success && enabledReaders.size > 1) {
        stringResource(R.string.settings_diag_readers_enabled_count, enabledReaders.size)
    } else {
        null
    }
    val readerStatus = if (state.readerSourceStatuses.isNotEmpty() && enabledReaders.isEmpty()) {
        stringResource(R.string.settings_diag_reader_disabled)
    } else {
        stringResource(
            when (state.bookResult) {
                is BookQueryResult.Success -> R.string.settings_diag_reader_loaded
                is BookQueryResult.EmptyLibrary -> R.string.settings_diag_reader_none
                is BookQueryResult.Error -> R.string.settings_diag_reader_error
                null -> R.string.common_checking
            }
        )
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
                readerHeadline = readerHeadline,
                readerSubline = readerSubline,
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
            ReaderPipelineCell(
                readerHeadline = readerHeadline,
                readerSubline = readerSubline,
                readerStatus = readerStatus
            )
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
    readerHeadline: String,
    readerSubline: String?,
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
            text = readerHeadline,
            color = EinkBlack,
            fontWeight = FontWeight.Bold,
            fontSize = BooxTextSizes.Title,
            lineHeight = 21.sp
        )
        if (readerSubline != null) {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = readerSubline,
                color = EinkMutedText,
                fontFamily = GoogleSansFlex,
                fontSize = BooxTextSizes.Caption
            )
        }
        Spacer(modifier = Modifier.height(8.dp))
        Box(
            modifier = Modifier
                .border(2.dp, EinkBlack, RectangleShape)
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
