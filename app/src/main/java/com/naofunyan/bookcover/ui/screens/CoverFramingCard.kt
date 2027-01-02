package com.naofunyan.bookcover.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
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
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.naofunyan.bookcover.R
import com.naofunyan.bookcover.data.BookQueryResult
import com.naofunyan.bookcover.data.ReaderSourceIds
import com.naofunyan.bookcover.preferences.CanvasOrientation
import com.naofunyan.bookcover.preferences.FallbackMode
import com.naofunyan.bookcover.preferences.MarginColor
import com.naofunyan.bookcover.preferences.ScaleMode
import com.naofunyan.bookcover.preferences.SyncPreferences
import com.naofunyan.bookcover.preferences.TypographicStyle
import com.naofunyan.bookcover.ui.UiTestTags
import com.naofunyan.bookcover.ui.components.BrutalistInlineSwitch
import com.naofunyan.bookcover.ui.components.ChevronStepIcon
import com.naofunyan.bookcover.ui.components.Grid2x2Icon
import com.naofunyan.bookcover.ui.components.ResetStepIcon
import com.naofunyan.bookcover.ui.components.rememberBrutalistInlineSwitchWidth
import com.naofunyan.bookcover.ui.components.rememberReplaceImageIcon
import com.naofunyan.bookcover.ui.components.rememberTrashRemoveIcon
import com.naofunyan.bookcover.ui.theme.BooxTextSizes
import com.naofunyan.bookcover.ui.theme.BrutalistActionButton
import com.naofunyan.bookcover.ui.theme.BrutalistCloseButton
import com.naofunyan.bookcover.ui.theme.BrutalistShadowBox
import com.naofunyan.bookcover.ui.theme.GoogleSansFlex
import com.naofunyan.bookcover.ui.theme.EinkBlack
import com.naofunyan.bookcover.ui.theme.EinkDarkGray
import com.naofunyan.bookcover.ui.theme.EinkLightGray
import com.naofunyan.bookcover.ui.theme.EinkWhite
import com.naofunyan.bookcover.ui.theme.LocalBooxUiProfile

@Suppress("UnusedBoxWithConstraintsScope")
@Composable
internal fun FramingPositionContent(
    state: BookCoverUiState,
    isFallbackFraming: Boolean,
    activeScaleMode: ScaleMode,
    activeMarginColor: MarginColor,
    activeCanvasOrientation: CanvasOrientation,
    callbacks: BookCoverCallbacks
) {
    val isPrivacyMode = state.isEffectivePrivacyCoverActive
    val activeBook = (state.bookResult as? BookQueryResult.Success)?.book
    val rendered = state.renderedResult
    val isLockedOut = !isFallbackFraming && !isPrivacyMode && state.isCoverArtLockedOut
    val showForceFallbackRow = isFallbackFraming &&
        !isPrivacyMode &&
        !state.isExcludedKeepPreviousActive &&
        !state.isActiveBookCoverless &&
        activeBook != null &&
        activeBook.sourceId != ReaderSourceIds.READEST &&
        rendered?.accessDeniedPath == null
    val showCoverPageStepper = !isFallbackFraming &&
        !isPrivacyMode &&
        !isLockedOut &&
        activeBook?.sourceId != ReaderSourceIds.READEST &&
        rendered != null &&
        rendered.accessDeniedPath == null &&
        rendered.sidecarCoverPath.isBlank() &&
        (rendered.sourceFormat == "PDF" || rendered.sourceFormat == "CBZ") &&
        rendered.totalCoverPages > 1
    val sectionTitle = stringResource(
        if (isFallbackFraming && !isPrivacyMode) {
            R.string.framing_title_fallback
        } else {
            R.string.framing_title_cover
        }
    )
    Text(
        text = sectionTitle,
        color = EinkBlack,
        fontFamily = GoogleSansFlex,
        fontWeight = FontWeight.Bold,
        fontSize = BooxTextSizes.CoverCardHeader,
        letterSpacing = 0.8.sp,
        modifier = Modifier.padding(bottom = 12.dp)
    )

    val isMinimalPrivacyStandby = isPrivacyMode &&
        (!state.renderConfig.hasCustomWallpaper || state.renderConfig.fallbackMode == FallbackMode.TYPOGRAPHIC_COVER)
    val isBookTypographicFallback = isFallbackFraming &&
        !isPrivacyMode &&
        state.renderConfig.fallbackMode == FallbackMode.TYPOGRAPHIC_COVER
    val isTypoFallback = isMinimalPrivacyStandby || isBookTypographicFallback
    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val cardMaxWidth = maxWidth
        val density = LocalDensity.current

        val scaleLabels = listOf(
            stringResource(R.string.framing_scale_fit),
            stringResource(R.string.framing_scale_fill),
            stringResource(R.string.framing_scale_stretch),
            stringResource(R.string.framing_scale_framed)
        )
        val scaleNormalCellPx = with(density) {
            ((cardMaxWidth - 6.dp) / 2f - 12.dp).toPx().toInt().coerceAtLeast(0)
        }
        val scaleCompactCellPx = with(density) {
            ((cardMaxWidth - 6.dp) / 2f - 8.dp).toPx().toInt().coerceAtLeast(0)
        }
        val scaleNormalFits = rememberTextsFit(
            texts = scaleLabels,
            maxWidthPx = scaleNormalCellPx,
            style = TextStyle(
                fontFamily = GoogleSansFlex,
                fontWeight = FontWeight.Bold,
                fontSize = BooxTextSizes.Control,
                letterSpacing = 0.4.sp
            )
        )
        val scaleCompact = !scaleNormalFits
        val scaleFontSize = if (scaleNormalFits) {
            BooxTextSizes.Control
        } else {
            rememberFittingFontSize(
                texts = scaleLabels,
                maxWidthPx = scaleCompactCellPx,
                baseStyle = TextStyle(
                    fontFamily = GoogleSansFlex,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.sp
                ),
                maxFontSize = BooxTextSizes.Control,
                minFontSize = 10.sp
            )
        }

        val orientationLabels = listOf(
            stringResource(R.string.framing_auto),
            stringResource(R.string.framing_orientation_portrait),
            stringResource(R.string.framing_orientation_landscape)
        )
        val orientNormalCellPx = with(density) {
            ((cardMaxWidth - 8.dp) / 3f - 12.dp).toPx().toInt().coerceAtLeast(0)
        }
        val orientCompactCellPx = with(density) {
            ((cardMaxWidth - 8.dp) / 3f - 8.dp).toPx().toInt().coerceAtLeast(0)
        }
        val orientNormalFits = rememberTextsFit(
            texts = orientationLabels,
            maxWidthPx = orientNormalCellPx,
            style = TextStyle(
                fontFamily = GoogleSansFlex,
                fontWeight = FontWeight.Bold,
                fontSize = BooxTextSizes.Control,
                letterSpacing = 0.4.sp
            )
        )
        val orientCompact = !orientNormalFits
        val orientationFontSize = if (orientNormalFits) {
            BooxTextSizes.Control
        } else {
            rememberFittingFontSize(
                texts = orientationLabels,
                maxWidthPx = orientCompactCellPx,
                baseStyle = TextStyle(
                    fontFamily = GoogleSansFlex,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.sp
                ),
                maxFontSize = BooxTextSizes.Control,
                minFontSize = 10.sp
            )
        }

        val fallbackLabels = listOf(
            stringResource(
                if (isPrivacyMode) R.string.framing_fallback_minimal_standby else R.string.framing_fallback_typographic
            ),
            stringResource(R.string.framing_fallback_custom)
        )
        val fallbackNormalCellPx = with(density) {
            ((cardMaxWidth - 6.dp) / 2f - 12.dp).toPx().toInt().coerceAtLeast(0)
        }
        val fallbackCompactCellPx = with(density) {
            ((cardMaxWidth - 6.dp) / 2f - 8.dp).toPx().toInt().coerceAtLeast(0)
        }
        val fallbackNormalFits = rememberTextsFit(
            texts = fallbackLabels,
            maxWidthPx = fallbackNormalCellPx,
            style = TextStyle(
                fontFamily = GoogleSansFlex,
                fontWeight = FontWeight.Bold,
                fontSize = BooxTextSizes.Control,
                letterSpacing = 0.4.sp
            )
        )
        val fallbackCompact = !fallbackNormalFits
        val fallbackFontSize = if (fallbackNormalFits) {
            BooxTextSizes.Control
        } else {
            rememberFittingFontSize(
                texts = fallbackLabels,
                maxWidthPx = fallbackCompactCellPx,
                baseStyle = TextStyle(
                    fontFamily = GoogleSansFlex,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.sp
                ),
                maxFontSize = BooxTextSizes.Control,
                minFontSize = 10.5.sp
            )
        }

        Column(modifier = Modifier.fillMaxWidth()) {
            if (showForceFallbackRow) {
                UseFallbackForBookRow(
                    checked = state.isActiveBookForceFallback,
                    isAppEnabled = state.isAppEnabled,
                    onCheckedChange = callbacks.onToggleForceFallbackForBook,
                    modifier = Modifier.padding(bottom = 14.dp)
                )
            }

            if (isFallbackFraming) {
                FramingSectionLabel(
                    text = stringResource(
                        if (isPrivacyMode) R.string.framing_privacy_style_label else R.string.framing_fallback_label
                    )
                )
                BrutalistConnectedTrack(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 12.dp)
                ) {
                    BrutalistSegmentItem(
                        text = fallbackLabels[0],
                        isSelected = state.renderConfig.fallbackMode == FallbackMode.TYPOGRAPHIC_COVER,
                        onClick = { callbacks.onFallbackModeChange(FallbackMode.TYPOGRAPHIC_COVER) },
                        compact = fallbackCompact,
                        fontSize = fallbackFontSize,
                        modifier = Modifier.weight(1f)
                    )
                    BrutalistTrackDivider()
                    BrutalistSegmentItem(
                        text = fallbackLabels[1],
                        isSelected = state.renderConfig.fallbackMode == FallbackMode.CUSTOM_WALLPAPER,
                        onClick = { callbacks.onFallbackModeChange(FallbackMode.CUSTOM_WALLPAPER) },
                        compact = fallbackCompact,
                        fontSize = fallbackFontSize,
                        modifier = Modifier.weight(1f)
                    )
                }
                if (state.renderConfig.fallbackMode == FallbackMode.CUSTOM_WALLPAPER) {
                    CustomWallpaperInlinePanel(
                        hasCustomWallpaper = state.renderConfig.hasCustomWallpaper,
                        thumbnail = state.customWallpaperThumbnail,
                        dimensions = state.customWallpaperDimensions,
                        sizeKb = state.customWallpaperSizeKb,
                        emptyMessageRes = if (isPrivacyMode) {
                            R.string.framing_privacy_custom_empty
                        } else {
                            R.string.framing_custom_empty
                        },
                        onPickImage = callbacks.onPickWallpaper,
                        onRemoveImage = callbacks.onRemoveWallpaper
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                }
            }

            val stepperRendered = rendered?.takeIf { showCoverPageStepper }
            if (stepperRendered != null) {
                CoverPageStepperSection(
                    activeBookCoverPageIndex = state.activeBookCoverPageIndex,
                    renderedCoverPageIndex = stepperRendered.coverPageIndex,
                    totalCoverPages = stepperRendered.totalCoverPages,
                    autoDefaultCoverPageIndex = stepperRendered.autoDefaultCoverPageIndex,
                    isSmartFrontCoverDefault = stepperRendered.isSmartFrontCoverDefault,
                    cardMaxWidth = cardMaxWidth,
                    onCoverPageChange = callbacks.onCoverPageChange,
                    onResetCoverPage = callbacks.onResetCoverPage,
                    modifier = Modifier.padding(bottom = 12.dp)
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .alpha(if (isLockedOut) 0.45f else 1f)
            ) {
                val controlsEnabled = !isLockedOut
                if (!isTypoFallback) {
                    FramingSectionLabel(
                        text = stringResource(R.string.framing_scale_label)
                    )
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 12.dp)
                            .border(2.dp, EinkBlack, RectangleShape)
                            .background(EinkWhite)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(IntrinsicSize.Min),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            BrutalistSegmentItem(
                                text = scaleLabels[0],
                                isSelected = activeScaleMode == ScaleMode.FIT_CENTER,
                                enabled = controlsEnabled,
                                onClick = { callbacks.onScaleModeChange(ScaleMode.FIT_CENTER, isFallbackFraming) },
                                compact = scaleCompact,
                                fontSize = scaleFontSize,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag(UiTestTags.COVER_FIT_MODE)
                            )
                            BrutalistTrackDivider()
                            BrutalistSegmentItem(
                                text = scaleLabels[1],
                                isSelected = activeScaleMode == ScaleMode.CENTER_CROP,
                                enabled = controlsEnabled,
                                onClick = { callbacks.onScaleModeChange(ScaleMode.CENTER_CROP, isFallbackFraming) },
                                compact = scaleCompact,
                                fontSize = scaleFontSize,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag(UiTestTags.COVER_FILL_MODE)
                            )
                        }
                        HorizontalDivider(thickness = 2.dp, color = EinkBlack)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(IntrinsicSize.Min),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            BrutalistSegmentItem(
                                text = scaleLabels[2],
                                isSelected = activeScaleMode == ScaleMode.STRETCH,
                                enabled = controlsEnabled,
                                onClick = { callbacks.onScaleModeChange(ScaleMode.STRETCH, isFallbackFraming) },
                                compact = scaleCompact,
                                fontSize = scaleFontSize,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag(UiTestTags.COVER_STRETCH_MODE)
                            )
                            BrutalistTrackDivider()
                            BrutalistSegmentItem(
                                text = scaleLabels[3],
                                isSelected = activeScaleMode == ScaleMode.FRAMED,
                                enabled = controlsEnabled,
                                onClick = { callbacks.onScaleModeChange(ScaleMode.FRAMED, isFallbackFraming) },
                                compact = scaleCompact,
                                fontSize = scaleFontSize,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag(UiTestTags.COVER_FRAMED_MODE)
                            )
                        }
                    }
                } else if (isBookTypographicFallback) {
                    TypographicStyleStepperSection(
                        activeStyle = state.renderConfig.typographicStyle,
                        cardMaxWidth = cardMaxWidth,
                        onStyleChange = callbacks.onTypographicStyleChange,
                        modifier = Modifier.padding(bottom = 12.dp)
                    )
                }

                val showMarginOption = activeScaleMode == ScaleMode.FIT_CENTER ||
                        activeScaleMode == ScaleMode.FRAMED ||
                        isTypoFallback
                if (showMarginOption) {
                    FramingSectionLabel(
                        text = stringResource(
                            if (isTypoFallback) {
                                R.string.framing_margin_label_typo
                            } else {
                                R.string.framing_margin_label_cover
                            }
                        )
                    )
                    if (isTypoFallback) {
                        val effectiveTypoMargin = state.renderConfig.effectiveTypographicMarginColor()
                        BrutalistConnectedTrack(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 12.dp)
                        ) {
                            BrutalistSegmentItem(
                                text = stringResource(R.string.framing_margin_white),
                                isSelected = effectiveTypoMargin == MarginColor.WHITE,
                                enabled = controlsEnabled,
                                onClick = { callbacks.onMarginColorChange(MarginColor.WHITE, isFallbackFraming) },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag(UiTestTags.COVER_MARGIN_WHITE)
                            )
                            BrutalistTrackDivider()
                            BrutalistSegmentItem(
                                text = stringResource(R.string.framing_margin_black),
                                isSelected = effectiveTypoMargin == MarginColor.BLACK,
                                enabled = controlsEnabled,
                                onClick = { callbacks.onMarginColorChange(MarginColor.BLACK, isFallbackFraming) },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag(UiTestTags.COVER_MARGIN_BLACK)
                            )
                        }
                    } else {
                        val marginLabels = listOf(
                            stringResource(R.string.framing_auto),
                            stringResource(R.string.framing_margin_white),
                            stringResource(R.string.framing_margin_black)
                        )
                        val marginNormalCellPx = with(density) {
                            ((cardMaxWidth - 8.dp) / 3f - 12.dp).toPx().toInt().coerceAtLeast(0)
                        }
                        val marginCompactCellPx = with(density) {
                            ((cardMaxWidth - 8.dp) / 3f - 8.dp).toPx().toInt().coerceAtLeast(0)
                        }
                        val marginNormalFits = rememberTextsFit(
                            texts = marginLabels,
                            maxWidthPx = marginNormalCellPx,
                            style = TextStyle(
                                fontFamily = GoogleSansFlex,
                                fontWeight = FontWeight.Bold,
                                fontSize = BooxTextSizes.Control,
                                letterSpacing = 0.4.sp
                            )
                        )
                        val marginCompact = !marginNormalFits
                        val marginFontSize = if (marginNormalFits) {
                            BooxTextSizes.Control
                        } else {
                            rememberFittingFontSize(
                                texts = marginLabels,
                                maxWidthPx = marginCompactCellPx,
                                baseStyle = TextStyle(
                                    fontFamily = GoogleSansFlex,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 0.sp
                                ),
                                maxFontSize = BooxTextSizes.Control,
                                minFontSize = 10.sp
                            )
                        }
                        BrutalistConnectedTrack(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 12.dp)
                        ) {
                            BrutalistSegmentItem(
                                text = marginLabels[0],
                                isSelected = activeMarginColor == MarginColor.AUTO,
                                enabled = controlsEnabled,
                                onClick = { callbacks.onMarginColorChange(MarginColor.AUTO, isFallbackFraming) },
                                compact = marginCompact,
                                fontSize = marginFontSize,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag(UiTestTags.COVER_MARGIN_AUTO)
                            )
                            BrutalistTrackDivider()
                            BrutalistSegmentItem(
                                text = marginLabels[1],
                                isSelected = activeMarginColor == MarginColor.WHITE,
                                enabled = controlsEnabled,
                                onClick = { callbacks.onMarginColorChange(MarginColor.WHITE, isFallbackFraming) },
                                compact = marginCompact,
                                fontSize = marginFontSize,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag(UiTestTags.COVER_MARGIN_WHITE)
                            )
                            BrutalistTrackDivider()
                            BrutalistSegmentItem(
                                text = marginLabels[2],
                                isSelected = activeMarginColor == MarginColor.BLACK,
                                enabled = controlsEnabled,
                                onClick = { callbacks.onMarginColorChange(MarginColor.BLACK, isFallbackFraming) },
                                compact = marginCompact,
                                fontSize = marginFontSize,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag(UiTestTags.COVER_MARGIN_BLACK)
                            )
                        }
                    }
                }

                FramingSectionLabel(text = stringResource(R.string.framing_orientation_label))
                BrutalistConnectedTrack(modifier = Modifier.fillMaxWidth()) {
                    BrutalistSegmentItem(
                        text = orientationLabels[0],
                        isSelected = activeCanvasOrientation == CanvasOrientation.AUTO,
                        enabled = controlsEnabled,
                        onClick = { callbacks.onCanvasOrientationChange(CanvasOrientation.AUTO, isFallbackFraming) },
                        compact = orientCompact,
                        fontSize = orientationFontSize,
                        modifier = Modifier
                            .weight(1f)
                            .testTag(UiTestTags.COVER_ORIENTATION_AUTO)
                    )
                    BrutalistTrackDivider()
                    BrutalistSegmentItem(
                        text = orientationLabels[1],
                        isSelected = activeCanvasOrientation == CanvasOrientation.PORTRAIT,
                        enabled = controlsEnabled,
                        onClick = { callbacks.onCanvasOrientationChange(CanvasOrientation.PORTRAIT, isFallbackFraming) },
                        compact = orientCompact,
                        fontSize = orientationFontSize,
                        modifier = Modifier
                            .weight(1f)
                            .testTag(UiTestTags.COVER_ORIENTATION_PORTRAIT)
                    )
                    BrutalistTrackDivider()
                    BrutalistSegmentItem(
                        text = orientationLabels[2],
                        isSelected = activeCanvasOrientation == CanvasOrientation.LANDSCAPE,
                        enabled = controlsEnabled,
                        onClick = { callbacks.onCanvasOrientationChange(CanvasOrientation.LANDSCAPE, isFallbackFraming) },
                        compact = orientCompact,
                        fontSize = orientationFontSize,
                        modifier = Modifier
                            .weight(1f)
                            .testTag(UiTestTags.COVER_ORIENTATION_LANDSCAPE)
                    )
                }
            }
        }
    }
}

@Composable
private fun UseFallbackForBookRow(
    checked: Boolean,
    isAppEnabled: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val titleText = stringResource(R.string.framing_use_fallback_title)
    val descText = stringResource(
        if (checked) R.string.framing_use_fallback_desc_on else R.string.framing_use_fallback_desc_off
    )
    val switchWidth = rememberBrutalistInlineSwitchWidth()
    val stateDesc = stringResource(if (checked) R.string.common_on else R.string.common_off)

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .alpha(if (isAppEnabled) 1f else 0.45f)
                .defaultMinSize(minHeight = 48.dp)
                .testTag(UiTestTags.COVER_FORCE_FALLBACK_ROW)
                .clickable(
                    role = Role.Switch,
                    onClick = { onCheckedChange(!checked) }
                )
                .padding(top = 2.dp, bottom = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = titleText,
                    color = EinkBlack,
                    fontFamily = GoogleSansFlex,
                    fontWeight = FontWeight.Bold,
                    fontSize = BooxTextSizes.FieldLabel,
                    letterSpacing = 0.5.sp,
                    lineHeight = 18.sp,
                    maxLines = 2
                )
                Text(
                    text = descText,
                    color = EinkBlack,
                    fontFamily = GoogleSansFlex,
                    fontWeight = FontWeight.Medium,
                    fontSize = 13.5.sp,
                    lineHeight = 18.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            BrutalistInlineSwitch(
                checked = checked,
                onCheckedChange = onCheckedChange,
                switchWidth = switchWidth,
                visualHeight = 38.dp,
                minTouchHeight = 38.dp,
                contentDescriptionText = titleText,
                stateDescriptionText = stateDesc,
                modifier = Modifier.testTag(UiTestTags.COVER_FORCE_FALLBACK_SWITCH)
            )
        }
        HorizontalDivider(
            thickness = 2.dp,
            color = EinkBlack,
            modifier = Modifier.layout { measurable, constraints ->
                val bleedPx = 14.dp.roundToPx()
                val extendedWidth = (constraints.maxWidth + bleedPx * 2).coerceAtLeast(0)
                val placeable = measurable.measure(
                    constraints.copy(
                        minWidth = extendedWidth,
                        maxWidth = extendedWidth
                    )
                )
                layout(constraints.maxWidth, placeable.height) {
                    placeable.placeRelative(-bleedPx, 0)
                }
            }
        )
    }
}

@Composable
private fun CoverPageStepperSection(
    activeBookCoverPageIndex: Int?,
    renderedCoverPageIndex: Int,
    totalCoverPages: Int,
    autoDefaultCoverPageIndex: Int,
    isSmartFrontCoverDefault: Boolean,
    cardMaxWidth: Dp,
    onCoverPageChange: (Int) -> Unit,
    onResetCoverPage: () -> Unit,
    modifier: Modifier = Modifier
) {
    val maxPickable = minOf(
        totalCoverPages,
        maxOf(SyncPreferences.MAX_PICKABLE_COVER_PAGES, autoDefaultCoverPageIndex + 1)
    ).coerceAtLeast(1)
    val currentIndex = (activeBookCoverPageIndex ?: renderedCoverPageIndex).coerceIn(0, maxPickable - 1)
    val canStep = maxPickable > 1
    val isCustomPage = activeBookCoverPageIndex != null
    val isCompactStepper = cardMaxWidth < 260.dp
    val density = LocalDensity.current

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(R.string.framing_cover_page_label),
                color = EinkBlack,
                fontFamily = GoogleSansFlex,
                fontWeight = FontWeight.Bold,
                fontSize = BooxTextSizes.FieldLabel,
                letterSpacing = 0.5.sp,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )
            if (isCustomPage) {
                Spacer(modifier = Modifier.width(8.dp))
                Row(
                    modifier = Modifier
                        .testTag(UiTestTags.COVER_PAGE_RESET)
                        .clickable(role = Role.Button, onClick = onResetCoverPage),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ResetStepIcon(tint = EinkBlack)
                    Text(
                        text = stringResource(R.string.framing_cover_page_reset),
                        color = EinkBlack,
                        fontFamily = GoogleSansFlex,
                        fontWeight = FontWeight.Bold,
                        fontSize = BooxTextSizes.Caption,
                        letterSpacing = 0.4.sp,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            } else if (isSmartFrontCoverDefault) {
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.framing_cover_page_auto_front),
                    color = EinkDarkGray,
                    fontFamily = GoogleSansFlex,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = BooxTextSizes.Caption,
                    letterSpacing = 0.4.sp,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.testTag(UiTestTags.COVER_PAGE_AUTO)
                )
            }
        }

        val prevPageDesc = stringResource(R.string.a11y_previous_page)
        val nextPageDesc = stringResource(R.string.a11y_next_page)
        val pageLabel = stringResource(R.string.framing_cover_page_value, currentIndex + 1, maxPickable)
        val arrowHPad = if (isCompactStepper) 10.dp else 14.dp
        val nonLabelWidth = (14.dp + arrowHPad * 2) * 2 + 8.dp + 16.dp
        val availableCenterPx = with(density) {
            (cardMaxWidth - nonLabelWidth).toPx().toInt().coerceAtLeast(0)
        }
        val pageFontSize = rememberFittingFontSize(
            texts = listOf(pageLabel),
            maxWidthPx = availableCenterPx,
            baseStyle = TextStyle(
                fontFamily = GoogleSansFlex,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.3.sp
            ),
            maxFontSize = BooxTextSizes.Control,
            minFontSize = 10.5.sp
        )

        BrutalistConnectedTrack(
            modifier = Modifier
                .fillMaxWidth()
                .testTag(UiTestTags.COVER_PAGE_STEPPER)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .background(if (canStep) EinkWhite else EinkLightGray)
                    .testTag(UiTestTags.COVER_PAGE_PREV)
                    .semantics {
                        contentDescription = prevPageDesc
                        role = Role.Button
                    }
                    .clickable(enabled = canStep, role = Role.Button) {
                        onCoverPageChange((currentIndex - 1 + maxPickable) % maxPickable)
                    }
                    .padding(horizontal = arrowHPad, vertical = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                ChevronStepIcon(
                    directionLeft = true,
                    tint = if (canStep) EinkBlack else EinkDarkGray
                )
            }
            BrutalistTrackDivider()
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .background(EinkWhite)
                    .padding(horizontal = 8.dp, vertical = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = pageLabel,
                    color = EinkBlack,
                    fontFamily = GoogleSansFlex,
                    fontWeight = FontWeight.Bold,
                    fontSize = pageFontSize,
                    letterSpacing = 0.3.sp,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
            }
            BrutalistTrackDivider()
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .background(if (canStep) EinkWhite else EinkLightGray)
                    .testTag(UiTestTags.COVER_PAGE_NEXT)
                    .semantics {
                        contentDescription = nextPageDesc
                        role = Role.Button
                    }
                    .clickable(enabled = canStep, role = Role.Button) {
                        onCoverPageChange((currentIndex + 1) % maxPickable)
                    }
                    .padding(horizontal = arrowHPad, vertical = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                ChevronStepIcon(
                    directionLeft = false,
                    tint = if (canStep) EinkBlack else EinkDarkGray
                )
            }
        }
    }
}

@Composable
private fun FramingSectionLabel(text: String) {
    Text(
        text = text,
        color = EinkBlack,
        fontFamily = GoogleSansFlex,
        fontWeight = FontWeight.Bold,
        fontSize = BooxTextSizes.FieldLabel,
        letterSpacing = 0.5.sp,
        modifier = Modifier.padding(bottom = 6.dp)
    )
}

@Composable
private fun CustomWallpaperInlinePanel(
    hasCustomWallpaper: Boolean,
    thumbnail: android.graphics.Bitmap?,
    dimensions: String?,
    sizeKb: Long,
    emptyMessageRes: Int,
    onPickImage: () -> Unit,
    onRemoveImage: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .border(2.dp, EinkBlack, RectangleShape)
            .background(EinkWhite)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (hasCustomWallpaper) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (thumbnail != null) {
                    val thumbnailImage = remember(thumbnail) { thumbnail.asImageBitmap() }
                    Image(
                        bitmap = thumbnailImage,
                        contentDescription = stringResource(R.string.framing_custom_thumbnail_desc),
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .width(64.dp)
                            .height(84.dp)
                            .border(2.dp, EinkBlack, RectangleShape)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.framing_custom_active_title),
                        color = EinkBlack,
                        fontFamily = GoogleSansFlex,
                        fontWeight = FontWeight.Bold,
                        fontSize = BooxTextSizes.BodySecondary,
                        letterSpacing = 0.3.sp
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    val dimLabel = dimensions ?: stringResource(R.string.common_ready)
                    val metaText = stringResource(
                        R.string.framing_custom_meta,
                        dimLabel,
                        sizeKb
                    )
                    @Suppress("UnusedBoxWithConstraintsScope")
                    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                        val density = LocalDensity.current
                        val metaMaxWidthPx = with(density) { maxWidth.toPx().toInt().coerceAtLeast(0) }
                        val metaFitsOneLine = rememberTextsFit(
                            texts = listOf(metaText),
                            maxWidthPx = metaMaxWidthPx,
                            style = TextStyle(
                                fontFamily = GoogleSansFlex,
                                fontSize = BooxTextSizes.Caption
                            )
                        )
                        if (metaFitsOneLine) {
                            Text(
                                text = metaText,
                                color = EinkBlack,
                                fontFamily = GoogleSansFlex,
                                fontSize = BooxTextSizes.Caption,
                                maxLines = 1
                            )
                        } else {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                Text(
                                    text = dimLabel,
                                    color = EinkBlack,
                                    fontFamily = GoogleSansFlex,
                                    fontSize = BooxTextSizes.Caption,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = stringResource(R.string.common_size_kb, sizeKb),
                                    color = EinkBlack,
                                    fontFamily = GoogleSansFlex,
                                    fontSize = BooxTextSizes.Caption,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                CoverShadowButton(
                    text = stringResource(R.string.common_replace),
                    imageVector = rememberReplaceImageIcon(),
                    onClick = onPickImage,
                    modifier = Modifier.weight(1f)
                )
                CoverShadowButton(
                    text = stringResource(R.string.common_remove),
                    imageVector = rememberTrashRemoveIcon(),
                    onClick = onRemoveImage,
                    modifier = Modifier.weight(1f)
                )
            }
        } else {
            Text(
                text = stringResource(emptyMessageRes),
                color = EinkBlack,
                fontSize = BooxTextSizes.BodySecondary,
                lineHeight = 20.sp
            )
            CoverShadowButton(
                text = stringResource(R.string.framing_custom_pick),
                imageVector = rememberReplaceImageIcon(),
                onClick = onPickImage,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
private fun TypographicStyleStepperSection(
    activeStyle: TypographicStyle,
    cardMaxWidth: Dp,
    onStyleChange: (TypographicStyle) -> Unit,
    modifier: Modifier = Modifier
) {
    var showStyleModal by remember { mutableStateOf(false) }
    val styles = TypographicStyle.entries
    val activeIdx = styles.indexOf(activeStyle).coerceAtLeast(0)
    val density = LocalDensity.current

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(R.string.framing_typo_style_label),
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

        val prevStyleDesc = stringResource(R.string.a11y_previous_typo_style)
        val nextStyleDesc = stringResource(R.string.a11y_next_typo_style)
        val isCompactStepper = cardMaxWidth < 260.dp
        BrutalistConnectedTrack(modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .background(EinkWhite)
                    .testTag(UiTestTags.COVER_TYPO_STYLE_PREV)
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
                    .testTag(UiTestTags.COVER_TYPO_STYLE_TRIGGER)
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
                        TypographicStyleWireframeIcon(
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
                    .testTag(UiTestTags.COVER_TYPO_STYLE_NEXT)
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

    if (showStyleModal) {
        TypographicStylePickerDialog(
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
private fun TypographicStyleWireframeIcon(
    style: TypographicStyle,
    tint: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val outerStroke = 1.6.dp.toPx()
        val thinStroke = 1.dp.toPx()
        val inset = outerStroke / 2f

        // Outer page outline
        drawRect(
            color = tint,
            topLeft = Offset(inset, inset),
            size = Size(w - outerStroke, h - outerStroke),
            style = Stroke(width = outerStroke)
        )

        when (style) {
            TypographicStyle.CLASSIC -> {
                val innerPad = w * 0.18f
                drawRect(
                    color = tint,
                    topLeft = Offset(innerPad, innerPad),
                    size = Size(w - innerPad * 2f, h - innerPad * 2f),
                    style = Stroke(width = thinStroke)
                )
                drawLine(
                    color = tint,
                    start = Offset(w * 0.28f, h * 0.42f),
                    end = Offset(w * 0.72f, h * 0.42f),
                    strokeWidth = outerStroke
                )
                drawLine(
                    color = tint,
                    start = Offset(w * 0.34f, h * 0.58f),
                    end = Offset(w * 0.66f, h * 0.58f),
                    strokeWidth = thinStroke
                )
            }
            TypographicStyle.SWISS_GRID -> {
                val left = w * 0.15f
                val right = w * 0.85f
                val bandTop = h * 0.17f
                val bandBottom = h * 0.32f
                drawLine(
                    color = tint,
                    start = Offset(left, bandTop),
                    end = Offset(right, bandTop),
                    strokeWidth = thinStroke
                )
                drawLine(
                    color = tint,
                    start = Offset(left, bandBottom),
                    end = Offset(right, bandBottom),
                    strokeWidth = thinStroke
                )
                drawLine(
                    color = tint,
                    start = Offset(w * 0.39f, bandTop),
                    end = Offset(w * 0.39f, bandBottom),
                    strokeWidth = thinStroke
                )
                val gridRuleY = h * 0.52f
                drawLine(
                    color = tint,
                    start = Offset(left, gridRuleY),
                    end = Offset(right, gridRuleY),
                    strokeWidth = thinStroke
                )
                drawLine(
                    color = tint,
                    start = Offset(left, h * 0.65f),
                    end = Offset(w * 0.79f, h * 0.65f),
                    strokeWidth = outerStroke
                )
                drawLine(
                    color = tint,
                    start = Offset(left, h * 0.78f),
                    end = Offset(w * 0.59f, h * 0.78f),
                    strokeWidth = outerStroke
                )
            }
            TypographicStyle.SPINE -> {
                val spineW = w * 0.26f
                drawRect(
                    color = tint,
                    topLeft = Offset(0f, 0f),
                    size = Size(spineW, h)
                )
                val grooveX = spineW + w * 0.08f
                drawLine(
                    color = tint,
                    start = Offset(grooveX, 0f),
                    end = Offset(grooveX, h),
                    strokeWidth = thinStroke
                )
                val plateX = grooveX + w * 0.12f
                drawRect(
                    color = tint,
                    topLeft = Offset(plateX, h * 0.22f),
                    size = Size(w * 0.22f, h * 0.11f),
                    style = Stroke(width = thinStroke)
                )
                drawLine(
                    color = tint,
                    start = Offset(plateX, h * 0.48f),
                    end = Offset(w * 0.84f, h * 0.48f),
                    strokeWidth = outerStroke
                )
                drawLine(
                    color = tint,
                    start = Offset(plateX, h * 0.62f),
                    end = Offset(w * 0.70f, h * 0.62f),
                    strokeWidth = thinStroke
                )
            }
            TypographicStyle.POSTER -> {
                val left = w * 0.12f
                val right = w * 0.88f
                val barStroke = 2.2.dp.toPx()
                drawLine(
                    color = tint,
                    start = Offset(left, h * 0.17f),
                    end = Offset(right, h * 0.17f),
                    strokeWidth = outerStroke
                )
                drawRect(
                    color = tint,
                    topLeft = Offset(left, h * 0.21f),
                    size = Size(w * 0.18f, h * 0.06f)
                )
                drawLine(
                    color = tint,
                    start = Offset(left, h * 0.30f),
                    end = Offset(right, h * 0.30f),
                    strokeWidth = thinStroke
                )
                drawLine(
                    color = tint,
                    start = Offset(left, h * 0.44f),
                    end = Offset(right, h * 0.44f),
                    strokeWidth = barStroke
                )
                drawLine(
                    color = tint,
                    start = Offset(left, h * 0.58f),
                    end = Offset(right, h * 0.58f),
                    strokeWidth = barStroke
                )
                drawLine(
                    color = tint,
                    start = Offset(left, h * 0.72f),
                    end = Offset(w * 0.66f, h * 0.72f),
                    strokeWidth = barStroke
                )
                drawLine(
                    color = tint,
                    start = Offset(left, h * 0.84f),
                    end = Offset(right, h * 0.84f),
                    strokeWidth = thinStroke
                )
            }
            TypographicStyle.LITERARY -> {
                val left = w * 0.15f
                val right = w * 0.85f
                drawLine(
                    color = tint,
                    start = Offset(left, h * 0.17f),
                    end = Offset(right, h * 0.17f),
                    strokeWidth = thinStroke
                )
                val boxSize = w * 0.25f
                val boxTop = h * 0.30f
                drawRect(
                    color = tint,
                    topLeft = Offset(left, boxTop),
                    size = Size(boxSize, boxSize),
                    style = Stroke(width = thinStroke)
                )
                val colX = left + boxSize + w * 0.08f
                drawLine(
                    color = tint,
                    start = Offset(colX, h * 0.34f),
                    end = Offset(right, h * 0.34f),
                    strokeWidth = outerStroke
                )
                drawLine(
                    color = tint,
                    start = Offset(colX, h * 0.46f),
                    end = Offset(right, h * 0.46f),
                    strokeWidth = outerStroke
                )
                drawLine(
                    color = tint,
                    start = Offset(colX, h * 0.58f),
                    end = Offset(w * 0.74f, h * 0.58f),
                    strokeWidth = outerStroke
                )
                drawLine(
                    color = tint,
                    start = Offset(left, h * 0.72f),
                    end = Offset(w * 0.56f, h * 0.72f),
                    strokeWidth = thinStroke
                )
                drawLine(
                    color = tint,
                    start = Offset(left, h * 0.84f),
                    end = Offset(right, h * 0.84f),
                    strokeWidth = thinStroke
                )
            }
            TypographicStyle.ART_DECO -> {
                val left = w * 0.16f
                val right = w * 0.84f
                val top = h * 0.14f
                val bottom = h * 0.84f
                val step = w * 0.12f
                val framePath = Path().apply {
                    moveTo(left + step, top)
                    lineTo(right - step, top)
                    lineTo(right - step, top + step)
                    lineTo(right, top + step)
                    lineTo(right, bottom - step)
                    lineTo(right - step, bottom - step)
                    lineTo(right - step, bottom)
                    lineTo(left + step, bottom)
                    lineTo(left + step, bottom - step)
                    lineTo(left, bottom - step)
                    lineTo(left, top + step)
                    lineTo(left + step, top + step)
                    close()
                }
                drawPath(path = framePath, color = tint, style = Stroke(width = thinStroke))
                drawLine(
                    color = tint,
                    start = Offset(w * 0.34f, h * 0.27f),
                    end = Offset(w * 0.66f, h * 0.27f),
                    strokeWidth = thinStroke
                )
                drawLine(
                    color = tint,
                    start = Offset(w * 0.28f, h * 0.44f),
                    end = Offset(w * 0.72f, h * 0.44f),
                    strokeWidth = outerStroke
                )
                val diamondR = w * 0.08f
                val cy = h * 0.57f
                val cx = w * 0.50f
                val diamondPath = Path().apply {
                    moveTo(cx, cy - diamondR)
                    lineTo(cx + diamondR, cy)
                    lineTo(cx, cy + diamondR)
                    lineTo(cx - diamondR, cy)
                    close()
                }
                drawPath(path = diamondPath, color = tint)
                drawLine(
                    color = tint,
                    start = Offset(w * 0.34f, h * 0.71f),
                    end = Offset(w * 0.66f, h * 0.71f),
                    strokeWidth = thinStroke
                )
            }
            TypographicStyle.OBI -> {
                val left = w * 0.16f
                val right = w * 0.84f
                // Top-left minimal mark & top-right square hanko seal
                drawLine(
                    color = tint,
                    start = Offset(left, h * 0.20f),
                    end = Offset(w * 0.34f, h * 0.20f),
                    strokeWidth = thinStroke
                )
                val sealSize = w * 0.22f
                drawRect(
                    color = tint,
                    topLeft = Offset(right - sealSize, h * 0.15f),
                    size = Size(sealSize, sealSize)
                )
                // Edge-to-edge obi belly-band lines
                val obiTop = h * 0.50f
                val obiBottom = h * 0.84f
                drawLine(
                    color = tint,
                    start = Offset(inset, obiTop),
                    end = Offset(w - inset, obiTop),
                    strokeWidth = outerStroke
                )
                drawLine(
                    color = tint,
                    start = Offset(inset, obiBottom),
                    end = Offset(w - inset, obiBottom),
                    strokeWidth = thinStroke
                )
                // Left vertical editorial rail + straight title/author bars inside obi
                val railX = left
                drawRect(
                    color = tint,
                    topLeft = Offset(railX, h * 0.58f),
                    size = Size(outerStroke, h * 0.19f)
                )
                val textX = railX + outerStroke + w * 0.08f
                drawLine(
                    color = tint,
                    start = Offset(textX, h * 0.62f),
                    end = Offset(right, h * 0.62f),
                    strokeWidth = outerStroke
                )
                drawLine(
                    color = tint,
                    start = Offset(textX, h * 0.73f),
                    end = Offset(w * 0.68f, h * 0.73f),
                    strokeWidth = thinStroke
                )
            }
        }
    }
}

@Composable
internal fun TypographicStylePickerDialog(
    selectedStyle: TypographicStyle,
    onSelectStyle: (TypographicStyle) -> Unit,
    onDismiss: () -> Unit
) {
    val localizedContext = LocalContext.current
    val localizedConfig = LocalConfiguration.current
    val density = LocalDensity.current
    val booxUiProfile = LocalBooxUiProfile.current
    val isWideDialog = booxUiProfile.effectiveWidthDp >= 600f
    val isTabletDialog = booxUiProfile.effectiveWidthDp >= 480f || booxUiProfile.rawPortraitWidthDp >= 600f
    val isCompactPager = booxUiProfile.effectiveWidthDp < 380f
    val maxDialogWidth = when {
        booxUiProfile.effectiveWidthDp >= 780f -> 560.dp
        isTabletDialog -> 520.dp
        else -> 420.dp
    }
    val styles = TypographicStyle.entries
    val pageSize = 4
    val totalPages = ((styles.size + pageSize - 1) / pageSize).coerceAtLeast(1)
    val initialPage = (styles.indexOf(selectedStyle).coerceAtLeast(0) / pageSize)
        .coerceIn(0, totalPages - 1)
    var currentPage by remember { mutableStateOf(initialPage) }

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
                        .testTag(UiTestTags.COVER_TYPO_STYLE_DIALOG)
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
                                text = stringResource(R.string.framing_typo_style_label),
                                color = EinkBlack,
                                fontFamily = GoogleSansFlex,
                                fontWeight = FontWeight.Bold,
                                fontSize = BooxTextSizes.Title,
                                letterSpacing = 0.6.sp
                            )
                            Text(
                                text = stringResource(R.string.framing_typo_style_modal_subtitle),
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

                    val pageStart = currentPage * pageSize
                    val pageStyles = styles.drop(pageStart).take(pageSize)
                    val rows = pageStyles.chunked(2)
                    val rowsPerPage = (pageSize + 1) / 2
                    val gridGap = if (isTabletDialog) 12.dp else 10.dp
                    val bodyPad = if (isTabletDialog) 16.dp else 14.dp
                    val cardPad = if (isTabletDialog) 14.dp else 12.dp
                    val cardHeaderHeight = 24.dp
                    val cardShadow = 2.dp
                    val baseTextStyle = LocalTextStyle.current
                    val cardTitleStyle = baseTextStyle.copy(
                        color = EinkBlack,
                        fontFamily = GoogleSansFlex,
                        fontWeight = FontWeight.Bold,
                        fontSize = BooxTextSizes.Body,
                        letterSpacing = 0.4.sp
                    )
                    val cardDescStyle = baseTextStyle.copy(
                        color = EinkBlack,
                        fontFamily = GoogleSansFlex,
                        fontWeight = FontWeight.Medium,
                        fontSize = BooxTextSizes.BodySecondary,
                        lineHeight = 19.sp
                    )
                    val allStyleTexts = styles.map {
                        stringResource(it.displayNameRes) to stringResource(it.descriptionRes)
                    }
                    val textMeasurer = rememberTextMeasurer()

                    @Suppress("UnusedBoxWithConstraintsScope")
                    BoxWithConstraints(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false)
                            .verticalScroll(rememberScrollState())
                    ) {
                        val slotWidthDp = ((maxWidth - bodyPad * 2 - gridGap) / 2f).coerceAtLeast(1.dp)
                        val cardTextWidthPx = with(density) {
                            (slotWidthDp - cardShadow - cardPad * 2).toPx().toInt().coerceAtLeast(1)
                        }
                        val uniformCardHeightDp = remember(
                            allStyleTexts,
                            cardTextWidthPx,
                            density,
                            isTabletDialog,
                            cardTitleStyle,
                            cardDescStyle
                        ) {
                            val maxTextHeightPx = allStyleTexts.maxOfOrNull { (titleText, descText) ->
                                val titleH = textMeasurer.measure(
                                    text = titleText,
                                    style = cardTitleStyle,
                                    constraints = Constraints(maxWidth = cardTextWidthPx)
                                ).size.height
                                val descH = textMeasurer.measure(
                                    text = descText,
                                    style = cardDescStyle,
                                    constraints = Constraints(maxWidth = cardTextWidthPx)
                                ).size.height
                                titleH + descH
                            } ?: 0
                            val maxTextHeightDp = with(density) { maxTextHeightPx.toDp() }
                            cardPad * 2 + cardHeaderHeight + 8.dp + 3.dp + maxTextHeightDp + cardShadow + 2.dp
                        }

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bodyPad),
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
                                        val idx = styles.indexOf(style)
                                        val isActive = style == selectedStyle

                                        BrutalistShadowBox(
                                            modifier = Modifier
                                                .weight(1f)
                                                .heightIn(min = uniformCardHeightDp)
                                                .fillMaxHeight(),
                                            shadowOffset = cardShadow
                                        ) {
                                            Column(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .fillMaxHeight()
                                                    .testTag(UiTestTags.coverTypoStyleOption(style.name))
                                                    .border(2.dp, EinkBlack, RectangleShape)
                                                    .background(EinkWhite)
                                                    .clickable { onSelectStyle(style) }
                                                    .padding(cardPad),
                                                verticalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                val activeBadgeText = stringResource(R.string.progress_style_active_badge)
                                                val compactActiveBadge = !isTabletDialog && activeBadgeText.length > 7
                                                Row(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .height(cardHeaderHeight),
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    TypographicStyleWireframeIcon(
                                                        style = style,
                                                        tint = EinkBlack,
                                                        modifier = Modifier
                                                            .size(width = 20.dp, height = cardHeaderHeight)
                                                            .then(
                                                                if (isActive) {
                                                                    Modifier.testTag(UiTestTags.COVER_TYPO_STYLE_ACTIVE_ICON)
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
                                                                .testTag(UiTestTags.COVER_TYPO_STYLE_ACTIVE_BADGE),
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
                                                        style = cardTitleStyle
                                                    )
                                                    Text(
                                                        text = stringResource(style.descriptionRes),
                                                        style = cardDescStyle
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
                            repeat((rowsPerPage - rows.size).coerceAtLeast(0)) {
                                Spacer(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(uniformCardHeightDp)
                                )
                            }
                        }
                    }

                    HorizontalDivider(thickness = 2.dp, color = EinkBlack)

                    if (totalPages > 1) {
                        val prevEnabled = currentPage > 0
                        val nextEnabled = currentPage < totalPages - 1
                        val indicatorText = if (isCompactPager) {
                            stringResource(
                                R.string.settings_privacy_books_page_indicator_compact,
                                currentPage + 1,
                                totalPages
                            )
                        } else {
                            stringResource(
                                R.string.settings_privacy_books_page_indicator,
                                currentPage + 1,
                                totalPages
                            )
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(EinkWhite)
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TypoPickerPageStepButton(
                                text = stringResource(R.string.settings_privacy_books_page_prev),
                                directionLeft = true,
                                enabled = prevEnabled,
                                compact = isCompactPager,
                                modifier = Modifier.testTag(UiTestTags.COVER_TYPO_STYLE_PAGE_PREV),
                                onClick = { currentPage = (currentPage - 1).coerceAtLeast(0) }
                            )
                            Text(
                                text = indicatorText,
                                color = EinkBlack,
                                fontFamily = GoogleSansFlex,
                                fontWeight = FontWeight.Bold,
                                fontSize = BooxTextSizes.BodySecondary,
                                letterSpacing = 0.5.sp,
                                maxLines = 1,
                                modifier = Modifier
                                    .padding(horizontal = 8.dp)
                                    .testTag(UiTestTags.COVER_TYPO_STYLE_PAGE_INDICATOR)
                            )
                            TypoPickerPageStepButton(
                                text = stringResource(R.string.settings_privacy_books_page_next),
                                directionLeft = false,
                                enabled = nextEnabled,
                                compact = isCompactPager,
                                modifier = Modifier.testTag(UiTestTags.COVER_TYPO_STYLE_PAGE_NEXT),
                                onClick = { currentPage = (currentPage + 1).coerceAtMost(totalPages - 1) }
                            )
                        }
                    } else {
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
}

@Composable
private fun TypoPickerPageStepButton(
    text: String,
    directionLeft: Boolean,
    enabled: Boolean,
    compact: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val containerColor = if (enabled) EinkWhite else EinkLightGray
    val contentColor = if (enabled) EinkBlack else EinkDarkGray
    val borderColor = if (enabled) EinkBlack else EinkDarkGray

    val buttonContent: @Composable () -> Unit = {
        Row(
            modifier = modifier
                .defaultMinSize(minWidth = if (compact) 76.dp else 88.dp, minHeight = 44.dp)
                .background(containerColor, RectangleShape)
                .border(2.dp, borderColor, RectangleShape)
                .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
                .padding(horizontal = if (compact) 10.dp else 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (directionLeft) {
                ChevronStepIcon(directionLeft = true, tint = contentColor)
                Spacer(modifier = Modifier.width(if (compact) 4.dp else 6.dp))
            }
            Text(
                text = text,
                color = contentColor,
                fontFamily = GoogleSansFlex,
                fontWeight = FontWeight.Bold,
                fontSize = BooxTextSizes.Control,
                letterSpacing = 0.4.sp,
                maxLines = 1
            )
            if (!directionLeft) {
                Spacer(modifier = Modifier.width(if (compact) 4.dp else 6.dp))
                ChevronStepIcon(directionLeft = false, tint = contentColor)
            }
        }
    }

    if (enabled) {
        BrutalistShadowBox(shadowOffset = 2.dp) {
            buttonContent()
        }
    } else {
        Box(modifier = Modifier.padding(end = 2.dp, bottom = 2.dp)) {
            buttonContent()
        }
    }
}
