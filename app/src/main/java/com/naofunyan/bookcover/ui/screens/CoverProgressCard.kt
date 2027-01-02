package com.naofunyan.bookcover.ui.screens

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
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import com.naofunyan.bookcover.R
import com.naofunyan.bookcover.data.ReaderSourceIds
import com.naofunyan.bookcover.data.ReadingProgress
import com.naofunyan.bookcover.preferences.ProgressFormat
import com.naofunyan.bookcover.preferences.ProgressOverlayPosition
import com.naofunyan.bookcover.preferences.ProgressOverlayStyle
import com.naofunyan.bookcover.preferences.RenderConfig
import com.naofunyan.bookcover.ui.UiTestTags
import com.naofunyan.bookcover.ui.components.BrutalistInlineSwitch
import com.naofunyan.bookcover.ui.components.ChevronStepIcon
import com.naofunyan.bookcover.ui.components.ChevronUpDownIcon
import com.naofunyan.bookcover.ui.components.Grid2x2Icon
import com.naofunyan.bookcover.ui.components.rememberBrutalistInlineSwitchWidth
import com.naofunyan.bookcover.ui.theme.BooxTextSizes
import com.naofunyan.bookcover.ui.theme.GoogleSansFlex
import com.naofunyan.bookcover.ui.theme.BrutalistActionButton
import com.naofunyan.bookcover.ui.theme.BrutalistCloseButton
import com.naofunyan.bookcover.ui.theme.BrutalistShadowBox
import com.naofunyan.bookcover.ui.theme.EinkBlack
import com.naofunyan.bookcover.ui.theme.EinkDarkGray
import com.naofunyan.bookcover.ui.theme.EinkWhite
import com.naofunyan.bookcover.ui.theme.LocalBooxUiProfile

internal val SAMPLE_READING_PROGRESS = ReadingProgress(
    currentPage = 192,
    totalPages = 300,
    percentage = 64
)

@Suppress("UnusedBoxWithConstraintsScope")
@Composable
internal fun ReadingProgressControlsCard(
    renderConfig: RenderConfig,
    bookProgress: ReadingProgress?,
    hasActiveBook: Boolean,
    activeSourceId: String? = null,
    onToggleOverlay: (Boolean) -> Unit,
    onStyleChange: (ProgressOverlayStyle) -> Unit,
    onFormatChange: (ProgressFormat) -> Unit,
    onPositionChange: (ProgressOverlayStyle, ProgressOverlayPosition) -> Unit
) {
    var showStyleModal by remember { mutableStateOf(false) }
    val styles = ProgressOverlayStyle.entries
    val activeStyle = renderConfig.progressOverlayStyle
    val activeIdx = styles.indexOf(activeStyle).coerceAtLeast(0)
    val previewProgress = bookProgress ?: SAMPLE_READING_PROGRESS
    val isProgressUnavailable = hasActiveBook && bookProgress == null
    val effectiveShowProgress = renderConfig.showProgressOverlay && !isProgressUnavailable

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .background(EinkWhite)
            .border(2.dp, EinkBlack, RectangleShape)
            .padding(14.dp)
    ) {
        val cardMaxWidth = maxWidth
        val density = LocalDensity.current

        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            val headerTitleText = stringResource(R.string.progress_card_title)
            val toggleTrackWidth = rememberBrutalistInlineSwitchWidth()
            val headerGap = 8.dp
            val titleMaxWidthPx = with(density) {
                (cardMaxWidth - toggleTrackWidth - headerGap).toPx().toInt().coerceAtLeast(0)
            }
            val titleFitsNormal = rememberTextsFit(
                texts = listOf(headerTitleText),
                maxWidthPx = titleMaxWidthPx,
                style = TextStyle(
                    fontFamily = GoogleSansFlex,
                    fontWeight = FontWeight.Bold,
                    fontSize = BooxTextSizes.CoverCardHeader,
                    letterSpacing = 0.6.sp
                )
            )
            val titleFitsTight = rememberTextsFit(
                texts = listOf(headerTitleText),
                maxWidthPx = titleMaxWidthPx,
                style = TextStyle(
                    fontFamily = GoogleSansFlex,
                    fontWeight = FontWeight.Bold,
                    fontSize = BooxTextSizes.CoverCardHeader,
                    letterSpacing = 0.2.sp
                )
            )
            val titleFitsCompactSingleLine = rememberTextsFit(
                texts = listOf(headerTitleText),
                maxWidthPx = titleMaxWidthPx,
                style = TextStyle(
                    fontFamily = GoogleSansFlex,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    letterSpacing = 0.2.sp
                )
            )
            val titleFontSize = when {
                titleFitsNormal -> BooxTextSizes.CoverCardHeader
                titleFitsTight -> BooxTextSizes.CoverCardHeader
                titleFitsCompactSingleLine -> 14.sp
                else -> BooxTextSizes.CoverCardHeader
            }
            val titleLetterSpacing = when {
                titleFitsNormal -> 0.6.sp
                titleFitsTight -> 0.2.sp
                titleFitsCompactSingleLine -> 0.2.sp
                else -> 0.4.sp
            }
            val titleMaxLines = if (titleFitsNormal || titleFitsTight || titleFitsCompactSingleLine) 1 else 2
            Box(
                modifier = Modifier.weight(1f),
                contentAlignment = Alignment.CenterStart
            ) {
                Text(
                    text = headerTitleText,
                    color = EinkBlack,
                    fontFamily = GoogleSansFlex,
                    fontWeight = FontWeight.Bold,
                    fontSize = titleFontSize,
                    letterSpacing = titleLetterSpacing,
                    lineHeight = if (titleMaxLines == 1) TextUnit.Unspecified else 18.sp,
                    maxLines = titleMaxLines,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.testTag(UiTestTags.COVER_PROGRESS_HEADER)
                )
            }
            Spacer(modifier = Modifier.width(headerGap))
            val progressToggleStateLabel = stringResource(
                if (effectiveShowProgress) R.string.common_on else R.string.common_off
            )
            BrutalistInlineSwitch(
                checked = effectiveShowProgress,
                onCheckedChange = onToggleOverlay,
                switchWidth = toggleTrackWidth,
                minTouchHeight = 44.dp,
                modifier = Modifier.testTag(UiTestTags.COVER_PROGRESS_TOGGLE),
                thumbTestTag = UiTestTags.COVER_PROGRESS_TOGGLE_THUMB,
                gripTestTag = UiTestTags.COVER_PROGRESS_TOGGLE_THUMB_GRIP,
                contentDescriptionText = "$headerTitleText: $progressToggleStateLabel",
                stateDescriptionText = progressToggleStateLabel,
                enabled = !isProgressUnavailable
            )
        }

        if (isProgressUnavailable) {
            Text(
                text = stringResource(
                    if (activeSourceId == ReaderSourceIds.READEST) {
                        R.string.progress_unavailable_readest
                    } else {
                        R.string.progress_unavailable_book
                    }
                ),
                color = EinkDarkGray,
                fontFamily = GoogleSansFlex,
                fontWeight = FontWeight.Medium,
                fontSize = BooxTextSizes.Body,
                lineHeight = 20.sp
            )
        } else if (effectiveShowProgress) {

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.progress_style_label),
                        color = EinkBlack,
                        fontFamily = GoogleSansFlex,
                        fontWeight = FontWeight.Bold,
                        fontSize = BooxTextSizes.FieldLabel,
                        letterSpacing = 0.5.sp
                    )
                    Text(
                        text = stringResource(R.string.progress_index_of_total, activeIdx + 1, styles.size),
                        color = EinkBlack,
                        fontFamily = GoogleSansFlex,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = BooxTextSizes.Caption
                    )
                }

                val prevStyleDesc = stringResource(R.string.a11y_previous_style)
                val nextStyleDesc = stringResource(R.string.a11y_next_style)
                val isCompactStepper = cardMaxWidth < 260.dp
                BrutalistConnectedTrack(modifier = Modifier.fillMaxWidth()) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .background(EinkWhite)
                            .semantics {
                                contentDescription = prevStyleDesc
                                role = Role.Button
                            }
                            .clickable(role = Role.Button) {
                                val prevIdx = (activeIdx - 1 + styles.size) % styles.size
                                onStyleChange(styles[prevIdx])
                            }
                            .padding(
                                horizontal = if (isCompactStepper) 10.dp else 14.dp,
                                vertical = 10.dp
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        ChevronStepIcon(directionLeft = true, tint = EinkBlack)
                    }
                    BrutalistTrackDivider()
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .background(EinkWhite)
                            .testTag(UiTestTags.COVER_PROGRESS_STYLE_TRIGGER)
                            .clickable { showStyleModal = true }
                            .padding(
                                horizontal = if (isCompactStepper) 8.dp else 12.dp,
                                vertical = 9.dp
                            ),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        val styleLabel = stringResource(activeStyle.displayNameRes)
                        val arrowHPad = if (isCompactStepper) 10.dp else 14.dp
                        val centerHPad = if (isCompactStepper) 8.dp else 12.dp
                        val nonLabelWidth = (14.dp + arrowHPad * 2) * 2 + 8.dp + centerHPad * 2 + 20.dp + 24.dp
                        val availableStyleLabelPx = with(density) {
                            (cardMaxWidth - nonLabelWidth).toPx().toInt().coerceAtLeast(0)
                        }
                        val styleFitsNormal = rememberTextsFit(
                            texts = listOf(styleLabel),
                            maxWidthPx = availableStyleLabelPx,
                            style = TextStyle(
                                fontFamily = GoogleSansFlex,
                                fontWeight = FontWeight.Bold,
                                fontSize = BooxTextSizes.Control,
                                letterSpacing = 0.4.sp
                            )
                        )
                        val styleFontSize = if (styleFitsNormal) {
                            BooxTextSizes.Control
                        } else {
                            rememberFittingFontSize(
                                texts = listOf(styleLabel),
                                maxWidthPx = availableStyleLabelPx,
                                baseStyle = TextStyle(
                                    fontFamily = GoogleSansFlex,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 0.1.sp
                                ),
                                maxFontSize = BooxTextSizes.Control,
                                minFontSize = 10.5.sp
                            )
                        }
                        Box(
                            modifier = Modifier.weight(1f),
                            contentAlignment = Alignment.Center
                        ) {
                            Row(
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                ProgressStyleWireframeIcon(
                                    style = activeStyle,
                                    tint = EinkBlack,
                                    modifier = Modifier.size(width = 16.dp, height = 20.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = styleLabel,
                                    color = EinkBlack,
                                    fontFamily = GoogleSansFlex,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = styleFontSize,
                                    letterSpacing = if (styleFitsNormal) 0.4.sp else 0.1.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                        Grid2x2Icon(tint = EinkBlack)
                    }
                    BrutalistTrackDivider()
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .background(EinkWhite)
                            .semantics {
                                contentDescription = nextStyleDesc
                                role = Role.Button
                            }
                            .clickable(role = Role.Button) {
                                val nextIdx = (activeIdx + 1) % styles.size
                                onStyleChange(styles[nextIdx])
                            }
                            .padding(
                                horizontal = if (isCompactStepper) 10.dp else 14.dp,
                                vertical = 10.dp
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        ChevronStepIcon(directionLeft = false, tint = EinkBlack)
                    }
                }
            }

            val showsText = activeStyle.showsText
            val formatLabelColor = if (showsText) EinkBlack else EinkDarkGray
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.progress_value_format_label),
                        color = formatLabelColor,
                        fontFamily = GoogleSansFlex,
                        fontWeight = FontWeight.Bold,
                        fontSize = BooxTextSizes.FieldLabel,
                        letterSpacing = 0.5.sp
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (showsText) {
                            val displayValue = if (previewProgress.isComplete) {
                                stringResource(R.string.progress_complete_label)
                            } else {
                                previewProgress.formatted(renderConfig.progressFormat)
                            }
                            stringResource(R.string.progress_shows_as, displayValue)
                        } else {
                            stringResource(R.string.progress_na_edge_bar)
                        },
                        color = formatLabelColor,
                        fontFamily = GoogleSansFlex,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = BooxTextSizes.Caption,
                        textAlign = TextAlign.End,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                }

                val formatLabels = listOf(
                    stringResource(R.string.progress_format_percent),
                    stringResource(R.string.progress_format_page)
                )
                val formatNormalCellPx = with(density) {
                    ((cardMaxWidth - 6.dp) / 2f - 12.dp).toPx().toInt().coerceAtLeast(0)
                }
                val formatCompactCellPx = with(density) {
                    ((cardMaxWidth - 6.dp) / 2f - 8.dp).toPx().toInt().coerceAtLeast(0)
                }
                val formatNormalFits = rememberTextsFit(
                    texts = formatLabels,
                    maxWidthPx = formatNormalCellPx,
                    style = TextStyle(
                        fontFamily = GoogleSansFlex,
                        fontWeight = FontWeight.Bold,
                        fontSize = BooxTextSizes.Control,
                        letterSpacing = 0.4.sp
                    )
                )
                val formatCompact = !formatNormalFits
                val formatFontSize = if (formatNormalFits) {
                    BooxTextSizes.Control
                } else {
                    rememberFittingFontSize(
                        texts = formatLabels,
                        maxWidthPx = formatCompactCellPx,
                        baseStyle = TextStyle(
                            fontFamily = GoogleSansFlex,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.sp
                        ),
                        maxFontSize = BooxTextSizes.Control,
                        minFontSize = 10.5.sp
                    )
                }
                BrutalistConnectedTrack(modifier = Modifier.fillMaxWidth()) {
                    BrutalistSegmentItem(
                        text = formatLabels[0],
                        isSelected = renderConfig.progressFormat == ProgressFormat.PERCENT,
                        enabled = showsText,
                        compact = formatCompact,
                        fontSize = formatFontSize,
                        onClick = { onFormatChange(ProgressFormat.PERCENT) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag(UiTestTags.COVER_PROGRESS_FORMAT_PERCENT)
                    )
                    BrutalistTrackDivider()
                    BrutalistSegmentItem(
                        text = formatLabels[1],
                        isSelected = renderConfig.progressFormat == ProgressFormat.PAGE,
                        enabled = showsText,
                        compact = formatCompact,
                        fontSize = formatFontSize,
                        onClick = { onFormatChange(ProgressFormat.PAGE) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag(UiTestTags.COVER_PROGRESS_FORMAT_PAGE)
                    )
                }
            }

            ProgressPositionDropdownSection(
                activeStyle = activeStyle,
                activePosition = renderConfig.effectiveProgressPosition(activeStyle),
                onSelectPosition = { pos -> onPositionChange(activeStyle, pos) }
            )
        }
        }
    }

    if (showStyleModal) {
        ProgressStylePickerDialog(
            selectedStyle = activeStyle,
            onSelectStyle = { style ->
                onStyleChange(style)
                showStyleModal = false
            },
            onDismiss = { showStyleModal = false }
        )
    }
}

@Composable
private fun ProgressStylePickerDialog(
    selectedStyle: ProgressOverlayStyle,
    onSelectStyle: (ProgressOverlayStyle) -> Unit,
    onDismiss: () -> Unit
) {
    val localizedContext = LocalContext.current
    val localizedConfig = LocalConfiguration.current
    val density = LocalDensity.current
    val booxUiProfile = LocalBooxUiProfile.current
    val isWideDialog = booxUiProfile.effectiveWidthDp >= 600f
    val isTabletDialog = booxUiProfile.effectiveWidthDp >= 480f || booxUiProfile.rawPortraitWidthDp >= 600f
    val maxDialogWidth = when {
        booxUiProfile.effectiveWidthDp >= 780f -> 560.dp
        isTabletDialog -> 520.dp
        else -> 420.dp
    }
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        CompositionLocalProvider(
            LocalDensity provides density,
            LocalContext provides localizedContext,
            LocalConfiguration provides localizedConfig
        ) {
        BrutalistShadowBox(
            modifier = Modifier
                .padding(horizontal = if (isWideDialog) 24.dp else 16.dp, vertical = 16.dp)
                .widthIn(max = maxDialogWidth)
                .fillMaxWidth(),
            shadowOffset = 4.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(UiTestTags.COVER_PROGRESS_STYLE_DIALOG)
                    .border(2.dp, EinkBlack, RectangleShape)
                    .background(EinkWhite)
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
                            text = stringResource(R.string.progress_style_label),
                            color = EinkBlack,
                            fontFamily = GoogleSansFlex,
                            fontWeight = FontWeight.Bold,
                            fontSize = BooxTextSizes.Title,
                            letterSpacing = 0.6.sp
                        )
                        Text(
                            text = stringResource(R.string.progress_style_modal_subtitle),
                            color = EinkBlack,
                            fontFamily = GoogleSansFlex,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = BooxTextSizes.Caption,
                            letterSpacing = 0.3.sp
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    BrutalistCloseButton(onClick = onDismiss)
                }

                HorizontalDivider(thickness = 2.dp, color = EinkBlack)

                val rows = ProgressOverlayStyle.entries.chunked(2)
                val gridGap = if (isTabletDialog) 12.dp else 10.dp
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp)
                        .verticalScroll(rememberScrollState())
                        .padding(if (isTabletDialog) 16.dp else 14.dp),
                    verticalArrangement = Arrangement.spacedBy(gridGap)
                ) {
                    rows.forEach { rowItems ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(IntrinsicSize.Max),
                            horizontalArrangement = Arrangement.spacedBy(gridGap)
                        ) {
                            rowItems.forEach { style ->
                                val idx = ProgressOverlayStyle.entries.indexOf(style)
                                val isActive = style == selectedStyle

                                BrutalistShadowBox(
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxHeight(),
                                    shadowOffset = 2.dp
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .fillMaxHeight()
                                            .border(2.dp, EinkBlack, RectangleShape)
                                            .background(EinkWhite)
                                            .clickable { onSelectStyle(style) }
                                            .padding(if (isTabletDialog) 14.dp else 12.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        val cardHeaderHeight = 24.dp
                                        val activeBadgeText = stringResource(R.string.progress_style_active_badge)
                                        val compactActiveBadge = !isTabletDialog && activeBadgeText.length > 7
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(cardHeaderHeight),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            ProgressStyleWireframeIcon(
                                                style = style,
                                                tint = EinkBlack,
                                                modifier = Modifier
                                                    .size(width = 20.dp, height = cardHeaderHeight)
                                                    .then(
                                                        if (isActive) {
                                                            Modifier.testTag(UiTestTags.COVER_PROGRESS_STYLE_ACTIVE_ICON)
                                                        } else {
                                                            Modifier
                                                        }
                                                    )
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            if (isActive) {
                                                Box(
                                                    modifier = Modifier
                                                        .height(cardHeaderHeight)
                                                        .background(EinkBlack, RectangleShape)
                                                        .padding(horizontal = if (compactActiveBadge) 5.dp else 6.dp)
                                                        .testTag(UiTestTags.COVER_PROGRESS_STYLE_ACTIVE_BADGE),
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    Text(
                                                        text = activeBadgeText,
                                                        color = EinkWhite,
                                                        fontFamily = GoogleSansFlex,
                                                        fontWeight = FontWeight.Bold,
                                                        fontSize = if (compactActiveBadge) 11.5.sp else BooxTextSizes.Control,
                                                        lineHeight = if (compactActiveBadge) 13.sp else 15.sp,
                                                        letterSpacing = if (compactActiveBadge) 0.2.sp else 0.4.sp,
                                                        maxLines = 1,
                                                        softWrap = false,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                            } else {
                                                Text(
                                                    text = stringResource(R.string.progress_style_index_badge, idx + 1),
                                                    color = EinkDarkGray,
                                                    fontFamily = GoogleSansFlex,
                                                    fontWeight = FontWeight.Bold,
                                                    fontSize = BooxTextSizes.BodySecondary,
                                                    letterSpacing = 0.4.sp,
                                                    maxLines = 1
                                                )
                                            }
                                        }
                                        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                            Text(
                                                text = stringResource(style.displayNameRes),
                                                color = EinkBlack,
                                                fontFamily = GoogleSansFlex,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = BooxTextSizes.Body,
                                                letterSpacing = 0.4.sp
                                            )
                                            Text(
                                                text = stringResource(style.descriptionRes),
                                                color = EinkBlack,
                                                fontFamily = GoogleSansFlex,
                                                fontWeight = FontWeight.Medium,
                                                fontSize = BooxTextSizes.BodySecondary,
                                                lineHeight = 19.sp
                                            )
                                        }
                                    }
                                }
                            }
                            if (rowItems.size == 1) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }

                HorizontalDivider(thickness = 2.dp, color = EinkBlack)

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(EinkWhite)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.progress_style_modal_hint),
                        color = EinkBlack,
                        fontFamily = GoogleSansFlex,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = BooxTextSizes.BodySecondary,
                        letterSpacing = 0.3.sp,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    BrutalistActionButton(
                        text = stringResource(R.string.common_close),
                        onClick = onDismiss
                    )
                }
            }
        }
        }
    }
}

@Composable
private fun ProgressStyleWireframeIcon(
    style: ProgressOverlayStyle,
    tint: Color,
    modifier: Modifier = Modifier
) {
    ProgressPositionWireframeIcon(
        style = style,
        position = ProgressOverlayPosition.defaultFor(style),
        tint = tint,
        modifier = modifier
    )
}

@Composable
private fun ProgressPositionDropdownSection(
    activeStyle: ProgressOverlayStyle,
    activePosition: ProgressOverlayPosition,
    onSelectPosition: (ProgressOverlayPosition) -> Unit
) {
    val options = remember(activeStyle) { ProgressOverlayPosition.optionsFor(activeStyle) }
    val activeIdx = options.indexOf(activePosition).coerceAtLeast(0)
    var showMenu by remember(activeStyle) { mutableStateOf(false) }
    val triggerWidthPxHolder = remember { IntArray(1) }
    val density = LocalDensity.current
    val localizedContext = LocalContext.current
    val localizedConfig = LocalConfiguration.current
    val gapPx = with(density) { 4.dp.roundToPx() }
    val dropdownPositionProvider = remember(gapPx) {
        object : PopupPositionProvider {
            override fun calculatePosition(
                anchorBounds: IntRect,
                windowSize: IntSize,
                layoutDirection: LayoutDirection,
                popupContentSize: IntSize
            ): IntOffset {
                val maxX = (windowSize.width - popupContentSize.width).coerceAtLeast(0)
                val x = anchorBounds.left.coerceIn(0, maxX)
                val aboveY = anchorBounds.top - popupContentSize.height - gapPx
                val belowY = anchorBounds.bottom + gapPx
                val spaceAbove = anchorBounds.top - gapPx
                val spaceBelow = windowSize.height - anchorBounds.bottom - gapPx
                val preferredY = if (aboveY >= gapPx || spaceAbove >= spaceBelow) {
                    aboveY
                } else {
                    belowY
                }
                val maxY = (windowSize.height - popupContentSize.height - gapPx).coerceAtLeast(gapPx)
                val y = preferredY.coerceIn(gapPx, maxY)
                return IntOffset(x, y)
            }
        }
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(R.string.preview_quick_alignment),
                color = EinkBlack,
                fontFamily = GoogleSansFlex,
                fontWeight = FontWeight.Bold,
                fontSize = BooxTextSizes.FieldLabel,
                letterSpacing = 0.5.sp
            )
            Text(
                text = stringResource(R.string.progress_index_of_total, activeIdx + 1, options.size),
                color = EinkBlack,
                fontFamily = GoogleSansFlex,
                fontWeight = FontWeight.SemiBold,
                fontSize = BooxTextSizes.Caption
            )
        }

        Box(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .testTag(UiTestTags.COVER_PROGRESS_POSITION_TRIGGER)
                    .fillMaxWidth()
                    .onSizeChanged { size ->
                        triggerWidthPxHolder[0] = size.width
                    }
                    .border(2.dp, EinkBlack, RectangleShape)
                    .background(EinkWhite)
                    .clickable { showMenu = !showMenu }
                    .padding(horizontal = 12.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    ProgressPositionWireframeIcon(
                        style = activeStyle,
                        position = activePosition,
                        tint = EinkBlack,
                        modifier = Modifier.size(width = 16.dp, height = 20.dp)
                    )
                    Text(
                        text = stringResource(activePosition.displayNameRes),
                        color = EinkBlack,
                        fontFamily = GoogleSansFlex,
                        fontWeight = FontWeight.Bold,
                        fontSize = BooxTextSizes.BodySecondary,
                        letterSpacing = 0.4.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                ChevronUpDownIcon(pointingDown = showMenu, tint = EinkBlack)
            }

            if (showMenu) {
                val triggerWidthPx = triggerWidthPxHolder[0]
                val menuWidthDp = with(density) { triggerWidthPx.toDp() }
                val optionLabels = options.map { stringResource(it.displayNameRes) }
                Popup(
                    popupPositionProvider = dropdownPositionProvider,
                    onDismissRequest = { showMenu = false },
                    properties = PopupProperties(focusable = true)
                ) {
                    CompositionLocalProvider(
                        LocalDensity provides density,
                        LocalContext provides localizedContext,
                        LocalConfiguration provides localizedConfig
                    ) {
                        BrutalistShadowBox(
                            modifier = Modifier.then(
                                if (triggerWidthPx > 0) Modifier.width(menuWidthDp + 3.dp)
                                else Modifier.fillMaxWidth()
                            ),
                            shadowOffset = 3.dp
                        ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 320.dp)
                                .verticalScroll(rememberScrollState())
                                .border(2.dp, EinkBlack, RectangleShape)
                                .background(EinkWhite)
                        ) {
                            options.forEachIndexed { idx, opt ->
                                if (idx > 0) {
                                    HorizontalDivider(thickness = 2.dp, color = EinkBlack)
                                }
                                val isSelected = opt == activePosition
                                Row(
                                    modifier = Modifier
                                        .testTag(UiTestTags.coverProgressPositionOption(opt.name))
                                        .fillMaxWidth()
                                        .background(EinkWhite)
                                        .clickable {
                                            onSelectPosition(opt)
                                            showMenu = false
                                        }
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(
                                        modifier = Modifier.weight(1f),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        ProgressPositionWireframeIcon(
                                            style = activeStyle,
                                            position = opt,
                                            tint = EinkBlack,
                                            modifier = Modifier.size(width = 16.dp, height = 20.dp)
                                        )
                                        Text(
                                            text = optionLabels[idx],
                                            color = EinkBlack,
                                            fontFamily = GoogleSansFlex,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = BooxTextSizes.BodySecondary,
                                            letterSpacing = 0.4.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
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
private fun ProgressPositionWireframeIcon(
    style: ProgressOverlayStyle,
    position: ProgressOverlayPosition,
    tint: Color,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val strokeWidthPx = remember(density) { (with(density) { 16.dp.toPx() } * 0.11f).coerceAtLeast(1.5f) }
    val borderStroke = remember(strokeWidthPx) { Stroke(width = strokeWidthPx) }
    Canvas(modifier = modifier) {
        val stroke = strokeWidthPx
        val half = stroke / 2f
        drawRect(
            color = tint,
            topLeft = Offset(half, half),
            size = Size(size.width - stroke, size.height - stroke),
            style = borderStroke
        )
        when (style) {
            ProgressOverlayStyle.EDGE_BAR -> {
                if (position == ProgressOverlayPosition.LEFT || position == ProgressOverlayPosition.RIGHT) {
                    val x = if (position == ProgressOverlayPosition.LEFT) size.width * 0.12f else size.width * 0.77f
                    drawRect(
                        color = tint,
                        topLeft = Offset(x, size.height * 0.15f),
                        size = Size(size.width * 0.11f, size.height * 0.70f)
                    )
                } else {
                    val y = if (position == ProgressOverlayPosition.TOP) size.height * 0.12f else size.height * 0.77f
                    drawRect(
                        color = tint,
                        topLeft = Offset(size.width * 0.15f, y),
                        size = Size(size.width * 0.70f, size.height * 0.11f)
                    )
                }
            }
            ProgressOverlayStyle.FOOTER -> {
                val y = if (position == ProgressOverlayPosition.TOP) half else size.height * 0.72f
                drawRect(
                    color = tint,
                    topLeft = Offset(half, y),
                    size = Size(size.width - stroke, size.height * 0.26f)
                )
            }
            ProgressOverlayStyle.BOOKMARK -> {
                val x = if (position == ProgressOverlayPosition.TOP_LEFT) size.width * 0.18f else size.width * 0.56f
                drawRect(
                    color = tint,
                    topLeft = Offset(x, half),
                    size = Size(size.width * 0.25f, size.height * 0.36f)
                )
            }
            ProgressOverlayStyle.CORNER_PILL -> {
                val isLeft = position == ProgressOverlayPosition.TOP_LEFT ||
                    position == ProgressOverlayPosition.MID_LEFT ||
                    position == ProgressOverlayPosition.BOTTOM_LEFT
                val x = if (isLeft) size.width * 0.16f else size.width * 0.46f
                val y = when (position) {
                    ProgressOverlayPosition.TOP_LEFT,
                    ProgressOverlayPosition.TOP_RIGHT -> size.height * 0.14f
                    ProgressOverlayPosition.MID_LEFT,
                    ProgressOverlayPosition.MID_RIGHT -> size.height * 0.41f
                    else -> size.height * 0.67f
                }
                drawRect(
                    color = tint,
                    topLeft = Offset(x, y),
                    size = Size(size.width * 0.38f, size.height * 0.19f)
                )
            }
        }
    }
}
