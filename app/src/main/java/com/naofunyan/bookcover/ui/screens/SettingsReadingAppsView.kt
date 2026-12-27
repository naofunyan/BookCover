package com.naofunyan.bookcover.ui.screens

import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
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
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.naofunyan.bookcover.R
import com.naofunyan.bookcover.data.ReaderSourceAvailability
import com.naofunyan.bookcover.data.ReaderSourceIds
import com.naofunyan.bookcover.data.ReaderSourceStatus
import com.naofunyan.bookcover.ui.UiTestTags
import com.naofunyan.bookcover.ui.components.BrutalistInlineSwitch
import com.naofunyan.bookcover.ui.components.rememberBrutalistInlineSwitchWidth
import com.naofunyan.bookcover.ui.theme.BooxTextSizes
import com.naofunyan.bookcover.ui.theme.BrutalistActionButton
import com.naofunyan.bookcover.ui.theme.BrutalistCloseButton
import com.naofunyan.bookcover.ui.theme.BrutalistPrimaryButton
import com.naofunyan.bookcover.ui.theme.BrutalistShadowBox
import com.naofunyan.bookcover.ui.theme.EinkBlack
import com.naofunyan.bookcover.ui.theme.EinkDarkGray
import com.naofunyan.bookcover.ui.theme.EinkMutedText
import com.naofunyan.bookcover.ui.theme.EinkWhite
import com.naofunyan.bookcover.ui.theme.GoogleSansFlex
import java.util.Locale

@Composable
internal fun SettingsReadingAppsView(
    state: BookCoverUiState,
    callbacks: BookCoverCallbacks,
    onBack: () -> Unit,
    sideButtonScrollEvent: SideButtonScrollEvent? = null
) {
    val scrollState = rememberScrollState()
    var showUsageAccessDialog by remember { mutableStateOf(false) }

    LaunchedEffect(sideButtonScrollEvent?.id) {
        val event = sideButtonScrollEvent ?: return@LaunchedEffect
        if (!showUsageAccessDialog) {
            scrollState.jumpPage(event.direction)
        }
    }

    BackHandler(enabled = showUsageAccessDialog) {
        showUsageAccessDialog = false
    }

    Box(
        modifier = Modifier
            .testTag(UiTestTags.SETTINGS_READING_APPS_VIEW)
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
                title = stringResource(R.string.settings_reading_apps_title),
                onBack = onBack
            )

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(scrollState),
                contentAlignment = Alignment.TopCenter
            ) {
                Column(
                    modifier = Modifier
                        .widthIn(max = 860.dp)
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    val enabledCount = state.readerSourceStatuses.count { it.isEnabled }
                    val totalCount = state.readerSourceStatuses.size
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 2.dp),
                        horizontalArrangement = Arrangement.spacedBy(20.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(R.string.settings_reading_apps_section_readers),
                            color = EinkBlack,
                            fontFamily = GoogleSansFlex,
                            fontWeight = FontWeight.Bold,
                            fontSize = 17.sp,
                            lineHeight = 26.sp,
                            letterSpacing = 0.8.sp,
                            style = TextStyle(lineBreak = LineBreak.Heading),
                            modifier = Modifier.weight(1f)
                        )
                        Box(
                            modifier = Modifier
                                .border(1.5.dp, EinkBlack, RectangleShape)
                                .background(if (enabledCount > 0) EinkBlack else EinkWhite)
                                .padding(horizontal = 8.dp, vertical = 3.dp)
                        ) {
                            Text(
                                text = stringResource(
                                    R.string.settings_reading_apps_active_count,
                                    enabledCount,
                                    totalCount
                                ),
                                color = if (enabledCount > 0) EinkWhite else EinkBlack,
                                fontFamily = GoogleSansFlex,
                                fontWeight = FontWeight.Bold,
                                fontSize = BooxTextSizes.Caption,
                                letterSpacing = 0.5.sp,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }

                    if (enabledCount == 0 && totalCount > 0) {
                        ReadingAppsNoticeCard(
                            title = stringResource(R.string.settings_reading_apps_none_enabled_title),
                            body = stringResource(R.string.settings_reading_apps_none_enabled_body)
                        )
                    }

                    @Suppress("UnusedBoxWithConstraintsScope")
                    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                        val useSideBySide = maxWidth >= 460.dp && state.readerSourceStatuses.size >= 2
                        val isCompactSingleColumn = maxWidth < 400.dp
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            if (useSideBySide) {
                                val leadingCard = if (state.readerSourceStatuses.size % 2 == 1) {
                                    state.readerSourceStatuses.first()
                                } else {
                                    null
                                }
                                val gridCards = if (leadingCard != null) {
                                    state.readerSourceStatuses.drop(1)
                                } else {
                                    state.readerSourceStatuses
                                }

                                if (leadingCard != null) {
                                    ReaderSourceStatusCard(
                                        status = leadingCard,
                                        storageFlavor = state.storageFlavor,
                                        onToggleEnabled = { enabled ->
                                            callbacks.onToggleReaderSource(leadingCard.sourceId, enabled)
                                        },
                                        onPickFolder = {
                                            val suggested = leadingCard.customFolderPath
                                                ?: leadingCard.detectedFolderPath
                                                ?: leadingCard.defaultDataFolders.firstOrNull()
                                            callbacks.onPickReaderFolder(leadingCard.sourceId, suggested)
                                        },
                                        onClearCustomFolder = {
                                            callbacks.onClearReaderCustomFolder(leadingCard.sourceId)
                                        }
                                    )
                                }

                                gridCards.chunked(2).forEach { pair ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(IntrinsicSize.Min),
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        pair.forEach { status ->
                                            ReaderSourceStatusCard(
                                                status = status,
                                                storageFlavor = state.storageFlavor,
                                                onToggleEnabled = { enabled ->
                                                    callbacks.onToggleReaderSource(status.sourceId, enabled)
                                                },
                                                onPickFolder = {
                                                    val suggested = status.customFolderPath
                                                        ?: status.detectedFolderPath
                                                        ?: status.defaultDataFolders.firstOrNull()
                                                    callbacks.onPickReaderFolder(status.sourceId, suggested)
                                                },
                                                onClearCustomFolder = {
                                                    callbacks.onClearReaderCustomFolder(status.sourceId)
                                                },
                                                fillHeight = true,
                                                isCompactColumn = true,
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .fillMaxHeight()
                                            )
                                        }
                                    }
                                }
                            } else {
                                state.readerSourceStatuses.forEach { status ->
                                    ReaderSourceStatusCard(
                                        status = status,
                                        storageFlavor = state.storageFlavor,
                                        onToggleEnabled = { enabled ->
                                            callbacks.onToggleReaderSource(status.sourceId, enabled)
                                        },
                                        onPickFolder = {
                                            val suggested = status.customFolderPath
                                                ?: status.detectedFolderPath
                                                ?: status.defaultDataFolders.firstOrNull()
                                            callbacks.onPickReaderFolder(status.sourceId, suggested)
                                        },
                                        onClearCustomFolder = {
                                            callbacks.onClearReaderCustomFolder(status.sourceId)
                                        },
                                        isCompactColumn = isCompactSingleColumn
                                    )
                                }
                            }
                        }
                    }

                    if (state.isUsageAccessSupported) {
                        Text(
                            text = stringResource(R.string.settings_reading_apps_section_advanced),
                            color = EinkBlack,
                            fontFamily = GoogleSansFlex,
                            fontWeight = FontWeight.Bold,
                            fontSize = 17.sp,
                            letterSpacing = 0.8.sp,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                        UsageAccessTieBreakerCard(
                            isEnabled = state.isUsageAccessTieBreakerEnabled && state.isUsageAccessGranted,
                            isGranted = state.isUsageAccessGranted,
                            onToggle = { enable ->
                                if (enable && !state.isUsageAccessGranted) {
                                    showUsageAccessDialog = true
                                } else {
                                    callbacks.onToggleUsageAccessTieBreaker(enable)
                                }
                            },
                            onOpenDisclosure = { showUsageAccessDialog = true }
                        )
                    }
                }
            }
        }

        if (showUsageAccessDialog) {
            UsageAccessDisclosureDialog(
                onDismiss = { showUsageAccessDialog = false },
                onConfirmOpenSettings = {
                    showUsageAccessDialog = false
                    callbacks.onOpenUsageAccessSettings()
                }
            )
        }
    }
}

@Composable
private fun ReadingAppsNoticeCard(
    title: String,
    body: String
) {
    BrutalistShadowBox(
        modifier = Modifier.fillMaxWidth(),
        shadowOffset = 3.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .border(2.dp, EinkBlack, RectangleShape)
                .background(EinkWhite)
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .background(EinkBlack, RectangleShape)
                        .border(1.5.dp, EinkBlack, RectangleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_info),
                        contentDescription = null,
                        tint = EinkWhite,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Text(
                    text = title,
                    color = EinkBlack,
                    fontFamily = GoogleSansFlex,
                    fontWeight = FontWeight.Bold,
                    fontSize = BooxTextSizes.SectionHeader,
                    letterSpacing = 0.6.sp
                )
            }

            HorizontalDivider(thickness = 1.dp, color = EinkBlack)

            Text(
                text = body,
                color = EinkBlack,
                fontFamily = GoogleSansFlex,
                fontWeight = FontWeight.Medium,
                fontSize = BooxTextSizes.Body,
                lineHeight = 21.sp
            )
        }
    }
}

@Composable
private fun ReaderSourceStatusCard(
    status: ReaderSourceStatus,
    storageFlavor: String,
    onToggleEnabled: (Boolean) -> Unit,
    onPickFolder: () -> Unit,
    onClearCustomFolder: () -> Unit,
    modifier: Modifier = Modifier,
    fillHeight: Boolean = false,
    isCompactColumn: Boolean = false
) {
    val isNotInstalled = status.availability == ReaderSourceAvailability.NOT_INSTALLED
    val customFolder = status.customFolderPath?.takeIf { it.isNotBlank() }
    val hasCustomFolder = customFolder != null
    val detectedFolder = status.detectedFolderPath?.takeIf { it.isNotBlank() }
    val needsFolderGrant = storageFlavor == "play" &&
        status.availability == ReaderSourceAvailability.FOLDER_ACCESS_MISSING
    val folderPathText = when {
        customFolder != null -> customFolder
        detectedFolder != null -> detectedFolder
        status.sourceId == ReaderSourceIds.READEST -> stringResource(
            when {
                storageFlavor == "play" && needsFolderGrant ->
                    R.string.reading_app_readest_folder_not_granted_play
                storageFlavor == "play" ->
                    R.string.reading_app_readest_auto_folder_play
                else ->
                    R.string.reading_app_readest_auto_folder_direct
            }
        )
        else -> status.defaultDataFolders.joinToString(", ")
    }
    val needsReadestSetup = status.sourceId == ReaderSourceIds.READEST &&
        status.availability == ReaderSourceAvailability.SETUP_REQUIRED
    val sourceNoteRes = when {
        status.sourceId == ReaderSourceIds.READEST && needsFolderGrant ->
            R.string.reading_app_readest_folder_missing_note_play
        needsReadestSetup ->
            if (storageFlavor == "play") {
                R.string.reading_app_readest_setup_note_play
            } else {
                R.string.reading_app_readest_setup_note
            }
        !status.isEnabled -> null
        status.sourceId == ReaderSourceIds.READEST -> if (storageFlavor == "play") {
            R.string.reading_app_readest_play_note
        } else {
            R.string.reading_app_readest_ready_note
        }
        status.sourceId == ReaderSourceIds.KOREADER -> if (storageFlavor == "play") {
            R.string.reading_app_koreader_play_progress_note
        } else {
            R.string.reading_app_koreader_patch_note
        }
        status.sourceId != ReaderSourceIds.NEOREADER && storageFlavor == "play" ->
            R.string.reading_app_third_party_play_sync_note
        else -> null
    }
    val hasFootnotes = !status.detailMessage.isNullOrBlank() || sourceNoteRes != null

    val cardContent: @Composable (Modifier) -> Unit = { containerModifier ->
        Column(
            modifier = containerModifier
                .fillMaxWidth()
                .let { if (fillHeight) it.fillMaxHeight() else it }
                .border(
                    width = when {
                        isNotInstalled -> 1.5.dp
                        status.isEnabled -> 2.dp
                        else -> 1.5.dp
                    },
                    color = if (isNotInstalled) EinkDarkGray else EinkBlack,
                    shape = RectangleShape
                )
                .background(EinkWhite)
                .padding(14.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                // Zone 1: Icon + App Name + Status Badge + Compact ON/OFF Toggle
                if (isCompactColumn) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            ReaderAppIconTile(
                                sourceId = status.sourceId,
                                tileSize = 34.dp,
                                imageSize = 24.dp,
                                neoIconSize = 19.dp
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = status.displayName,
                                color = if (isNotInstalled) EinkMutedText else EinkBlack,
                                fontFamily = GoogleSansFlex,
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            ReaderTogglePill(
                                isEnabled = status.isEnabled,
                                onToggle = { onToggleEnabled(!status.isEnabled) }
                            )
                        }
                        ReaderAvailabilityBadge(availability = status.availability)
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        ReaderAppIconTile(sourceId = status.sourceId)

                        Spacer(modifier = Modifier.width(12.dp))

                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = status.displayName,
                                color = if (isNotInstalled) EinkMutedText else EinkBlack,
                                fontFamily = GoogleSansFlex,
                                fontWeight = FontWeight.Bold,
                                fontSize = 17.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            ReaderAvailabilityBadge(availability = status.availability)
                        }

                        Spacer(modifier = Modifier.width(10.dp))

                        ReaderTogglePill(
                            isEnabled = status.isEnabled,
                            onToggle = { onToggleEnabled(!status.isEnabled) }
                        )
                    }
                }

                HorizontalDivider(thickness = 1.dp, color = EinkBlack)

                // Zone 2: Live Book Readout + Description / Folder Path & Action
                status.lastDetectedBook?.let { detected ->
                    val extLabel = detected.extension
                        .trim()
                        .takeIf { it.isNotEmpty() }
                        ?.uppercase(Locale.US)
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = stringResource(R.string.reading_app_last_book_label),
                                color = EinkDarkGray,
                                fontFamily = GoogleSansFlex,
                                fontWeight = FontWeight.Bold,
                                fontSize = BooxTextSizes.Caption,
                                letterSpacing = 0.6.sp
                            )
                            if (extLabel != null) {
                                Box(
                                    modifier = Modifier
                                        .border(1.dp, EinkBlack, RectangleShape)
                                        .background(EinkWhite)
                                        .padding(horizontal = 6.dp, vertical = 1.dp)
                                ) {
                                    Text(
                                        text = extLabel,
                                        color = EinkBlack,
                                        fontFamily = GoogleSansFlex,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 11.sp,
                                        letterSpacing = 0.5.sp
                                    )
                                }
                            }
                        }
                        Text(
                            text = detected.title,
                            color = EinkBlack,
                            fontFamily = GoogleSansFlex,
                            fontWeight = FontWeight.Bold,
                            fontSize = BooxTextSizes.Title,
                            lineHeight = 22.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    if (status.sourceId == ReaderSourceIds.NEOREADER || folderPathText.isNotBlank()) {
                        HorizontalDivider(thickness = 1.dp, color = EinkBlack)
                    }
                }

                if (status.sourceId == ReaderSourceIds.NEOREADER) {
                    Text(
                        text = stringResource(R.string.reading_app_neoreader_desc),
                        color = EinkBlack,
                        fontFamily = GoogleSansFlex,
                        fontWeight = FontWeight.Medium,
                        fontSize = BooxTextSizes.Body,
                        lineHeight = 21.sp
                    )
                } else if (folderPathText.isNotBlank()) {
                    val folderLabelRes = if (hasCustomFolder) {
                        R.string.reading_app_custom_folder_label
                    } else {
                        R.string.reading_app_data_folder_label
                    }
                    val showFolderButtons = !needsFolderGrant &&
                        (storageFlavor == "play" || status.sourceId == ReaderSourceIds.READEST || hasCustomFolder)
                    val folderPathBlock: @Composable (Modifier) -> Unit = { blockModifier ->
                        Column(
                            modifier = blockModifier,
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = stringResource(folderLabelRes),
                                color = EinkDarkGray,
                                fontFamily = GoogleSansFlex,
                                fontWeight = FontWeight.Bold,
                                fontSize = BooxTextSizes.Caption,
                                letterSpacing = 0.6.sp
                            )
                            Text(
                                text = folderPathText,
                                color = EinkBlack,
                                fontFamily = GoogleSansFlex,
                                fontWeight = FontWeight.Medium,
                                fontSize = BooxTextSizes.Body,
                                lineHeight = 21.sp,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    val folderButtonsRow: @Composable () -> Unit = {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (storageFlavor == "play" || status.sourceId == ReaderSourceIds.READEST) {
                                CompactOutlineButton(
                                    text = stringResource(R.string.reading_app_change_folder),
                                    onClick = onPickFolder,
                                    horizontalPadding = if (isCompactColumn) 10.dp else 12.dp
                                )
                            }
                            if (hasCustomFolder) {
                                CompactOutlineButton(
                                    text = stringResource(R.string.reading_app_clear_folder),
                                    onClick = onClearCustomFolder,
                                    horizontalPadding = if (isCompactColumn) 10.dp else 12.dp
                                )
                            }
                        }
                    }
                    if (isCompactColumn && showFolderButtons) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            folderPathBlock(Modifier.fillMaxWidth())
                            folderButtonsRow()
                        }
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            folderPathBlock(Modifier.weight(1f))
                            if (showFolderButtons) {
                                folderButtonsRow()
                            }
                        }
                    }
                }

                if (hasFootnotes) {
                    HorizontalDivider(thickness = 1.dp, color = EinkBlack)
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        status.detailMessage?.takeIf { it.isNotBlank() }?.let { message ->
                            Text(
                                text = message,
                                color = EinkDarkGray,
                                fontFamily = GoogleSansFlex,
                                fontWeight = FontWeight.Medium,
                                fontSize = BooxTextSizes.Body,
                                lineHeight = 21.sp
                            )
                        }
                        sourceNoteRes?.let { noteRes ->
                            Text(
                                text = stringResource(noteRes),
                                color = EinkDarkGray,
                                fontFamily = GoogleSansFlex,
                                fontWeight = FontWeight.Medium,
                                fontSize = BooxTextSizes.Body,
                                lineHeight = 21.sp
                            )
                        }
                    }
                }
            }

            // Zone 3: Missing folder CTA anchored at bottom when action is required
            if (needsFolderGrant) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    BrutalistPrimaryButton(
                        text = stringResource(R.string.reading_app_pick_folder),
                        onClick = onPickFolder,
                        modifier = Modifier.weight(1f)
                    )
                    if (hasCustomFolder) {
                        BrutalistActionButton(
                            text = stringResource(R.string.reading_app_clear_folder),
                            onClick = onClearCustomFolder
                        )
                    }
                }
            }
        }
    }

    if (isNotInstalled) {
        cardContent(modifier)
    } else {
        BrutalistShadowBox(
            modifier = modifier.fillMaxWidth(),
            shadowOffset = if (status.isEnabled) 3.dp else 2.dp
        ) {
            cardContent(Modifier)
        }
    }
}

@Composable
private fun ReaderAppIconTile(
    sourceId: String,
    tileSize: Dp = 44.dp,
    imageSize: Dp = 34.dp,
    neoIconSize: Dp = 24.dp
) {
    when (sourceId) {
        ReaderSourceIds.NEOREADER -> {
            Box(
                modifier = Modifier
                    .size(tileSize)
                    .background(EinkBlack, RectangleShape)
                    .border(1.5.dp, EinkBlack, RectangleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painter = painterResource(id = R.drawable.nav_cover),
                    contentDescription = null,
                    tint = EinkWhite,
                    modifier = Modifier.size(neoIconSize)
                )
            }
        }

        ReaderSourceIds.KOREADER -> {
            Box(
                modifier = Modifier
                    .size(tileSize)
                    .background(EinkWhite, RectangleShape)
                    .border(1.5.dp, EinkBlack, RectangleShape),
                contentAlignment = Alignment.Center
            ) {
                Image(
                    painter = painterResource(id = R.drawable.ic_reader_koreader),
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.size(imageSize)
                )
            }
        }

        ReaderSourceIds.LIBRERA -> {
            Box(
                modifier = Modifier
                    .size(tileSize)
                    .background(EinkWhite, RectangleShape)
                    .border(1.5.dp, EinkBlack, RectangleShape),
                contentAlignment = Alignment.Center
            ) {
                Image(
                    painter = painterResource(id = R.drawable.ic_reader_librera),
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.size(imageSize)
                )
            }
        }

        ReaderSourceIds.READEST -> {
            Box(
                modifier = Modifier
                    .size(tileSize)
                    .background(EinkWhite, RectangleShape)
                    .border(1.5.dp, EinkBlack, RectangleShape),
                contentAlignment = Alignment.Center
            ) {
                Image(
                    painter = painterResource(id = R.drawable.ic_reader_readest),
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.size(imageSize)
                )
            }
        }

        else -> {
            Box(
                modifier = Modifier
                    .size(tileSize)
                    .background(EinkWhite, RectangleShape)
                    .border(1.5.dp, EinkBlack, RectangleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painter = painterResource(id = R.drawable.nav_cover),
                    contentDescription = null,
                    tint = EinkBlack,
                    modifier = Modifier.size(neoIconSize)
                )
            }
        }
    }
}

@Composable
private fun ReaderAvailabilityBadge(availability: ReaderSourceAvailability) {
    val labelText = stringResource(
        when (availability) {
            ReaderSourceAvailability.READY -> R.string.reading_app_status_ready
            ReaderSourceAvailability.NOT_INSTALLED -> R.string.reading_app_status_not_installed
            ReaderSourceAvailability.FOLDER_ACCESS_MISSING -> R.string.reading_app_status_folder_missing
            ReaderSourceAvailability.SETUP_REQUIRED -> R.string.reading_app_status_setup_required
            ReaderSourceAvailability.UNSUPPORTED_ON_FLAVOR -> R.string.reading_app_status_unsupported
            ReaderSourceAvailability.ERROR -> R.string.reading_app_status_error
        }
    )

    when (availability) {
        ReaderSourceAvailability.READY -> {
            Row(
                modifier = Modifier
                    .border(1.dp, EinkBlack, RectangleShape)
                    .background(EinkWhite)
                    .padding(horizontal = 7.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = labelText,
                    color = EinkBlack,
                    fontFamily = GoogleSansFlex,
                    fontWeight = FontWeight.Bold,
                    fontSize = BooxTextSizes.Caption,
                    letterSpacing = 0.5.sp,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        ReaderSourceAvailability.FOLDER_ACCESS_MISSING,
        ReaderSourceAvailability.SETUP_REQUIRED -> {
            Box(
                modifier = Modifier
                    .border(1.dp, EinkBlack, RectangleShape)
                    .background(EinkBlack)
                    .padding(horizontal = 7.dp, vertical = 2.dp)
            ) {
                Text(
                    text = labelText,
                    color = EinkWhite,
                    fontFamily = GoogleSansFlex,
                    fontWeight = FontWeight.Bold,
                    fontSize = BooxTextSizes.Caption,
                    letterSpacing = 0.5.sp,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        ReaderSourceAvailability.NOT_INSTALLED -> {
            Box(
                modifier = Modifier
                    .border(1.dp, EinkDarkGray, RectangleShape)
                    .background(EinkWhite)
                    .padding(horizontal = 7.dp, vertical = 2.dp)
            ) {
                Text(
                    text = labelText,
                    color = EinkMutedText,
                    fontFamily = GoogleSansFlex,
                    fontWeight = FontWeight.Bold,
                    fontSize = BooxTextSizes.Caption,
                    letterSpacing = 0.5.sp,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        ReaderSourceAvailability.UNSUPPORTED_ON_FLAVOR,
        ReaderSourceAvailability.ERROR -> {
            Box(
                modifier = Modifier
                    .border(1.5.dp, EinkBlack, RectangleShape)
                    .background(EinkWhite)
                    .padding(horizontal = 7.dp, vertical = 2.dp)
            ) {
                Text(
                    text = labelText,
                    color = EinkBlack,
                    fontFamily = GoogleSansFlex,
                    fontWeight = FontWeight.Bold,
                    fontSize = BooxTextSizes.Caption,
                    letterSpacing = 0.5.sp,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun ReaderTogglePill(
    isEnabled: Boolean,
    onToggle: () -> Unit,
    width: Dp? = null
) {
    val intrinsicWidth = rememberBrutalistInlineSwitchWidth()
    val resolvedWidth = if (width != null) maxOf(intrinsicWidth, width) else intrinsicWidth
    val stateLabel = stringResource(if (isEnabled) R.string.common_on else R.string.common_off)
    if (width != null) {
        BrutalistShadowBox(shadowOffset = 2.dp) {
            BrutalistInlineSwitch(
                checked = isEnabled,
                onCheckedChange = { onToggle() },
                switchWidth = resolvedWidth,
                visualHeight = 40.dp,
                minTouchHeight = 40.dp,
                thumbWidth = 22.dp,
                gripBarHeight = 14.dp,
                modifier = Modifier.testTag(UiTestTags.SETTINGS_INLINE_SWITCH),
                thumbTestTag = UiTestTags.SETTINGS_INLINE_SWITCH_THUMB,
                gripTestTag = UiTestTags.SETTINGS_INLINE_SWITCH_THUMB_GRIP,
                stateDescriptionText = stateLabel
            )
        }
    } else {
        BrutalistInlineSwitch(
            checked = isEnabled,
            onCheckedChange = { onToggle() },
            switchWidth = resolvedWidth,
            minTouchHeight = 44.dp,
            modifier = Modifier.testTag(UiTestTags.SETTINGS_INLINE_SWITCH),
            thumbTestTag = UiTestTags.SETTINGS_INLINE_SWITCH_THUMB,
            gripTestTag = UiTestTags.SETTINGS_INLINE_SWITCH_THUMB_GRIP,
            stateDescriptionText = stateLabel
        )
    }
}

@Composable
private fun CompactOutlineButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    horizontalPadding: Dp = 12.dp,
    minHeight: Dp = 36.dp,
    borderWidth: Dp = 1.5.dp,
    @DrawableRes trailingIconRes: Int? = null
) {
    Row(
        modifier = modifier
            .defaultMinSize(minHeight = minHeight)
            .background(EinkWhite, RectangleShape)
            .border(borderWidth, EinkBlack, RectangleShape)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = horizontalPadding, vertical = 6.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = text,
            color = EinkBlack,
            fontFamily = GoogleSansFlex,
            fontWeight = FontWeight.Bold,
            fontSize = BooxTextSizes.Caption,
            letterSpacing = 0.5.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (trailingIconRes != null) {
            Spacer(modifier = Modifier.width(6.dp))
            Icon(
                painter = painterResource(id = trailingIconRes),
                contentDescription = null,
                tint = EinkBlack,
                modifier = Modifier.size(14.dp)
            )
        }
    }
}

@Composable
private fun UsageAccessPermissionBadge(
    isGranted: Boolean,
    modifier: Modifier = Modifier,
    fullWidth: Boolean = false
) {
    val widthModifier = if (fullWidth) modifier.fillMaxWidth() else modifier
    val verticalPadding = if (fullWidth) 0.dp else 4.dp

    Row(
        modifier = widthModifier
            .semantics(mergeDescendants = true) {}
            .padding(vertical = verticalPadding),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.Start)
    ) {
        Icon(
            painter = painterResource(
                id = if (isGranted) R.drawable.ic_check else R.drawable.ic_close
            ),
            contentDescription = null,
            tint = EinkBlack,
            modifier = Modifier.size(16.dp)
        )
        Text(
            text = stringResource(
                if (isGranted) {
                    R.string.settings_usage_access_granted
                } else {
                    R.string.settings_usage_access_not_granted
                }
            ),
            color = EinkBlack,
            fontFamily = GoogleSansFlex,
            fontWeight = FontWeight.Bold,
            fontSize = BooxTextSizes.Caption,
            letterSpacing = 0.5.sp
        )
    }
}

@Composable
private fun UsageAccessTieBreakerCard(
    isEnabled: Boolean,
    isGranted: Boolean,
    onToggle: (Boolean) -> Unit,
    onOpenDisclosure: () -> Unit
) {
    val descriptionText = stringResource(
        if (isEnabled && isGranted) {
            R.string.settings_usage_access_desc_on
        } else {
            R.string.settings_usage_access_desc_off
        }
    )

    BrutalistShadowBox(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(UiTestTags.SETTINGS_USAGE_ACCESS_ROW),
        shadowOffset = 3.dp
    ) {
        @Suppress("UnusedBoxWithConstraintsScope")
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .border(2.dp, EinkBlack, RectangleShape)
                .background(EinkWhite)
                .padding(14.dp)
        ) {
            val isCompactMobile = maxWidth < 400.dp
            val openSettingsLabel = stringResource(R.string.settings_usage_access_open_btn)
            val actionButtonWidth = rememberUnifiedSettingsButtonWidth(
                buttons = listOf(openSettingsLabel to true),
                minWidth = 116.dp,
                maxWidth = 160.dp
            )

            if (isCompactMobile) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.settings_usage_access_title),
                                color = EinkBlack,
                                fontFamily = GoogleSansFlex,
                                fontWeight = FontWeight.Bold,
                                fontSize = 16.sp,
                                lineHeight = 22.sp,
                                modifier = Modifier.weight(1f)
                            )
                            ReaderTogglePill(
                                isEnabled = isEnabled,
                                onToggle = { onToggle(!isEnabled) }
                            )
                        }
                        Text(
                            text = descriptionText,
                            color = EinkBlack,
                            fontFamily = GoogleSansFlex,
                            fontWeight = FontWeight.Medium,
                            fontSize = BooxTextSizes.Body,
                            lineHeight = 21.sp
                        )
                        UsageAccessPermissionBadge(
                            isGranted = isGranted,
                            fullWidth = true
                        )
                    }

                    HorizontalDivider(thickness = 1.dp, color = EinkBlack)

                    BrutalistShadowBox(
                        modifier = Modifier.fillMaxWidth(),
                        shadowOffset = 2.dp
                    ) {
                        CompactOutlineButton(
                            text = openSettingsLabel,
                            onClick = onOpenDisclosure,
                            modifier = Modifier.fillMaxWidth(),
                            horizontalPadding = 10.dp,
                            minHeight = 40.dp,
                            borderWidth = 2.dp,
                            trailingIconRes = R.drawable.ic_open_in_new
                        )
                    }
                }
            } else {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.settings_usage_access_title),
                                color = EinkBlack,
                                fontFamily = GoogleSansFlex,
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp,
                                lineHeight = 20.sp
                            )
                            Text(
                                text = descriptionText,
                                color = EinkBlack,
                                fontFamily = GoogleSansFlex,
                                fontWeight = FontWeight.Medium,
                                fontSize = BooxTextSizes.Body,
                                lineHeight = 21.sp
                            )
                        }

                        Spacer(modifier = Modifier.width(12.dp))

                        ReaderTogglePill(
                            isEnabled = isEnabled,
                            onToggle = { onToggle(!isEnabled) },
                            width = actionButtonWidth
                        )
                    }

                    HorizontalDivider(thickness = 1.dp, color = EinkBlack)

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(IntrinsicSize.Min),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        UsageAccessPermissionBadge(
                            isGranted = isGranted,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .defaultMinSize(minHeight = 38.dp),
                            fullWidth = false
                        )

                        BrutalistShadowBox(shadowOffset = 2.dp) {
                            CompactOutlineButton(
                                text = openSettingsLabel,
                                onClick = onOpenDisclosure,
                                modifier = Modifier
                                    .width(actionButtonWidth)
                                    .fillMaxHeight(),
                                horizontalPadding = 10.dp,
                                minHeight = 38.dp,
                                borderWidth = 2.dp,
                                trailingIconRes = R.drawable.ic_open_in_new
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun UsageAccessDisclosureDialog(
    onDismiss: () -> Unit,
    onConfirmOpenSettings: () -> Unit
) {
    Box(
        modifier = Modifier
            .testTag(UiTestTags.SETTINGS_USAGE_ACCESS_DIALOG)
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
                .widthIn(max = 500.dp)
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
                Text(
                    text = stringResource(R.string.usage_access_dialog_title),
                    color = EinkBlack,
                    fontFamily = GoogleSansFlex,
                    fontWeight = FontWeight.Bold,
                    fontSize = 17.sp,
                    letterSpacing = 0.8.sp,
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(10.dp))
                BrutalistCloseButton(onClick = onDismiss)
            }

            HorizontalDivider(thickness = 2.dp, color = EinkBlack)

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text(
                    text = stringResource(R.string.usage_access_dialog_body),
                    color = EinkBlack,
                    fontFamily = GoogleSansFlex,
                    fontWeight = FontWeight.Medium,
                    fontSize = 17.sp,
                    lineHeight = 25.sp
                )
                BrutalistPrimaryButton(
                    text = stringResource(R.string.usage_access_dialog_confirm),
                    onClick = onConfirmOpenSettings
                )
                BrutalistActionButton(
                    text = stringResource(R.string.common_cancel),
                    onClick = onDismiss,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}
