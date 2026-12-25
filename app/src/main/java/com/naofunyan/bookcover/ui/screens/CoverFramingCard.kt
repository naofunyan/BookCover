package com.naofunyan.bookcover.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.naofunyan.bookcover.R
import com.naofunyan.bookcover.preferences.CanvasOrientation
import com.naofunyan.bookcover.preferences.FallbackMode
import com.naofunyan.bookcover.preferences.MarginColor
import com.naofunyan.bookcover.preferences.ScaleMode
import com.naofunyan.bookcover.ui.UiTestTags
import com.naofunyan.bookcover.ui.components.rememberReplaceImageIcon
import com.naofunyan.bookcover.ui.components.rememberTrashRemoveIcon
import com.naofunyan.bookcover.ui.theme.BooxTextSizes
import com.naofunyan.bookcover.ui.theme.GoogleSansFlex
import com.naofunyan.bookcover.ui.theme.EinkBlack
import com.naofunyan.bookcover.ui.theme.EinkWhite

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
        fontSize = BooxTextSizes.SectionHeader,
        letterSpacing = 0.8.sp,
        modifier = Modifier.padding(bottom = 12.dp)
    )

    val isMinimalPrivacyStandby = isPrivacyMode &&
        (!state.renderConfig.hasCustomWallpaper || state.renderConfig.fallbackMode == FallbackMode.TYPOGRAPHIC_COVER)
    val isTypoFallback = isMinimalPrivacyStandby ||
        (isFallbackFraming && !isPrivacyMode && state.renderConfig.fallbackMode == FallbackMode.TYPOGRAPHIC_COVER)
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
                            onClick = { callbacks.onScaleModeChange(ScaleMode.FRAMED, isFallbackFraming) },
                            compact = scaleCompact,
                            fontSize = scaleFontSize,
                            modifier = Modifier
                                .weight(1f)
                                .testTag(UiTestTags.COVER_FRAMED_MODE)
                        )
                    }
                }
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
                            onClick = { callbacks.onMarginColorChange(MarginColor.WHITE, isFallbackFraming) },
                            modifier = Modifier
                                .weight(1f)
                                .testTag(UiTestTags.COVER_MARGIN_WHITE)
                        )
                        BrutalistTrackDivider()
                        BrutalistSegmentItem(
                            text = stringResource(R.string.framing_margin_black),
                            isSelected = effectiveTypoMargin == MarginColor.BLACK,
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

@Composable
private fun FramingSectionLabel(text: String) {
    Text(
        text = text,
        color = EinkBlack,
        fontFamily = GoogleSansFlex,
        fontWeight = FontWeight.Bold,
        fontSize = BooxTextSizes.Control,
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
