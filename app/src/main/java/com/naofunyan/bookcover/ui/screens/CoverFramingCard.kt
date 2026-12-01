package com.naofunyan.bookcover.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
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

@Composable
internal fun FramingPositionContent(
    state: BookCoverUiState,
    isFallbackFraming: Boolean,
    activeScaleMode: ScaleMode,
    activeMarginColor: MarginColor,
    activeCanvasOrientation: CanvasOrientation,
    callbacks: BookCoverCallbacks
) {
    val sectionTitle = stringResource(
        if (isFallbackFraming) R.string.framing_title_fallback else R.string.framing_title_cover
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

    val isTypoFallback = isFallbackFraming &&
            state.renderConfig.fallbackMode == FallbackMode.TYPOGRAPHIC_COVER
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
                    text = stringResource(R.string.framing_scale_fit),
                    isSelected = activeScaleMode == ScaleMode.FIT_CENTER,
                    onClick = { callbacks.onScaleModeChange(ScaleMode.FIT_CENTER, isFallbackFraming) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag(UiTestTags.COVER_FIT_MODE)
                )
                BrutalistTrackDivider()
                BrutalistSegmentItem(
                    text = stringResource(R.string.framing_scale_fill),
                    isSelected = activeScaleMode == ScaleMode.CENTER_CROP,
                    onClick = { callbacks.onScaleModeChange(ScaleMode.CENTER_CROP, isFallbackFraming) },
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
                    text = stringResource(R.string.framing_scale_stretch),
                    isSelected = activeScaleMode == ScaleMode.STRETCH,
                    onClick = { callbacks.onScaleModeChange(ScaleMode.STRETCH, isFallbackFraming) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag(UiTestTags.COVER_STRETCH_MODE)
                )
                BrutalistTrackDivider()
                BrutalistSegmentItem(
                    text = stringResource(R.string.framing_scale_framed),
                    isSelected = activeScaleMode == ScaleMode.FRAMED,
                    onClick = { callbacks.onScaleModeChange(ScaleMode.FRAMED, isFallbackFraming) },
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
        BrutalistConnectedTrack(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 12.dp)
        ) {
            BrutalistSegmentItem(
                text = stringResource(R.string.framing_margin_white),
                isSelected = activeMarginColor == MarginColor.WHITE,
                onClick = { callbacks.onMarginColorChange(MarginColor.WHITE, isFallbackFraming) },
                modifier = Modifier.weight(1f)
            )
            BrutalistTrackDivider()
            BrutalistSegmentItem(
                text = stringResource(R.string.framing_margin_black),
                isSelected = activeMarginColor == MarginColor.BLACK,
                onClick = { callbacks.onMarginColorChange(MarginColor.BLACK, isFallbackFraming) },
                modifier = Modifier.weight(1f)
            )
        }
    }

    FramingSectionLabel(text = stringResource(R.string.framing_orientation_label))
    BrutalistConnectedTrack(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 12.dp)
    ) {
        BrutalistSegmentItem(
            text = stringResource(R.string.framing_orientation_auto),
            isSelected = activeCanvasOrientation == CanvasOrientation.AUTO,
            onClick = { callbacks.onCanvasOrientationChange(CanvasOrientation.AUTO, isFallbackFraming) },
            modifier = Modifier
                .weight(1f)
                .testTag(UiTestTags.COVER_ORIENTATION_AUTO)
        )
        BrutalistTrackDivider()
        BrutalistSegmentItem(
            text = stringResource(R.string.framing_orientation_portrait),
            isSelected = activeCanvasOrientation == CanvasOrientation.PORTRAIT,
            onClick = { callbacks.onCanvasOrientationChange(CanvasOrientation.PORTRAIT, isFallbackFraming) },
            modifier = Modifier
                .weight(1f)
                .testTag(UiTestTags.COVER_ORIENTATION_PORTRAIT)
        )
        BrutalistTrackDivider()
        BrutalistSegmentItem(
            text = stringResource(R.string.framing_orientation_landscape),
            isSelected = activeCanvasOrientation == CanvasOrientation.LANDSCAPE,
            onClick = { callbacks.onCanvasOrientationChange(CanvasOrientation.LANDSCAPE, isFallbackFraming) },
            modifier = Modifier
                .weight(1f)
                .testTag(UiTestTags.COVER_ORIENTATION_LANDSCAPE)
        )
    }

    FramingSectionLabel(text = stringResource(R.string.framing_fallback_label))
    BrutalistConnectedTrack(modifier = Modifier.fillMaxWidth()) {
        BrutalistSegmentItem(
            text = stringResource(R.string.framing_fallback_typographic),
            isSelected = state.renderConfig.fallbackMode == FallbackMode.TYPOGRAPHIC_COVER,
            onClick = { callbacks.onFallbackModeChange(FallbackMode.TYPOGRAPHIC_COVER) },
            modifier = Modifier.weight(1f)
        )
        BrutalistTrackDivider()
        BrutalistSegmentItem(
            text = stringResource(R.string.framing_fallback_custom),
            isSelected = state.renderConfig.fallbackMode == FallbackMode.CUSTOM_WALLPAPER,
            onClick = { callbacks.onFallbackModeChange(FallbackMode.CUSTOM_WALLPAPER) },
            modifier = Modifier.weight(1f)
        )
    }

    if (isFallbackFraming && state.renderConfig.fallbackMode == FallbackMode.CUSTOM_WALLPAPER) {
        Spacer(modifier = Modifier.height(12.dp))
        CustomWallpaperInlinePanel(
            hasCustomWallpaper = state.renderConfig.hasCustomWallpaper,
            thumbnail = state.customWallpaperThumbnail,
            dimensions = state.customWallpaperDimensions,
            sizeKb = state.customWallpaperSizeKb,
            onPickImage = callbacks.onPickWallpaper,
            onRemoveImage = callbacks.onRemoveWallpaper
        )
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
                    Text(
                        text = stringResource(
                            R.string.framing_custom_meta,
                            dimensions ?: stringResource(R.string.common_ready),
                            sizeKb
                        ),
                        color = EinkBlack,
                        fontFamily = GoogleSansFlex,
                        fontSize = BooxTextSizes.Caption
                    )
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
                text = stringResource(R.string.framing_custom_empty),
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
