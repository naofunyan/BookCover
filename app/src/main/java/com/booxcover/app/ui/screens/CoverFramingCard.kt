package com.booxcover.app.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.booxcover.app.R
import com.booxcover.app.preferences.FallbackMode
import com.booxcover.app.preferences.MarginColor
import com.booxcover.app.preferences.ScaleMode
import com.booxcover.app.ui.theme.AtkinsonHyperlegible
import com.booxcover.app.ui.theme.EinkBlack
import com.booxcover.app.ui.theme.EinkWhite

@Composable
internal fun FramingPositionContent(
    state: BooxCoverUiState,
    isFallbackFraming: Boolean,
    activeScaleMode: ScaleMode,
    activeMarginColor: MarginColor,
    callbacks: BooxCoverCallbacks
) {
    val sectionTitle = stringResource(
        if (isFallbackFraming) R.string.framing_title_fallback else R.string.framing_title_cover
    )
    Text(
        text = sectionTitle,
        color = EinkBlack,
        fontFamily = AtkinsonHyperlegible,
        fontWeight = FontWeight.Bold,
        fontSize = 14.sp,
        letterSpacing = 0.8.sp,
        modifier = Modifier.padding(bottom = 12.dp)
    )

    val isTypoFallback = isFallbackFraming &&
            state.renderConfig.fallbackMode == FallbackMode.TYPOGRAPHIC_COVER
    if (!isTypoFallback) {
        FramingSectionLabel(
            text = stringResource(
                if (isFallbackFraming) {
                    R.string.framing_scale_label_fallback
                } else {
                    R.string.framing_scale_label_cover
                }
            )
        )
        BrutalistConnectedTrack(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 12.dp)
        ) {
            BrutalistSegmentItem(
                text = stringResource(R.string.framing_scale_fit),
                isSelected = activeScaleMode == ScaleMode.FIT_CENTER,
                onClick = { callbacks.onScaleModeChange(ScaleMode.FIT_CENTER, isFallbackFraming) },
                modifier = Modifier.weight(1f)
            )
            BrutalistTrackDivider()
            BrutalistSegmentItem(
                text = stringResource(R.string.framing_scale_fill),
                isSelected = activeScaleMode == ScaleMode.CENTER_CROP,
                onClick = { callbacks.onScaleModeChange(ScaleMode.CENTER_CROP, isFallbackFraming) },
                modifier = Modifier.weight(1f)
            )
        }
    }

    val showMarginOption = activeScaleMode == ScaleMode.FIT_CENTER || isTypoFallback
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
        fontFamily = AtkinsonHyperlegible,
        fontWeight = FontWeight.Bold,
        fontSize = 12.sp,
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
                    Image(
                        bitmap = thumbnail.asImageBitmap(),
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
                        fontFamily = AtkinsonHyperlegible,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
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
                        fontFamily = AtkinsonHyperlegible,
                        fontSize = 12.sp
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
                fontSize = 13.sp,
                lineHeight = 18.sp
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
private fun rememberReplaceImageIcon(): ImageVector = remember {
    ImageVector.Builder(
        name = "ReplaceImage",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f
    ).apply {
        path(fill = SolidColor(Color.Black)) {
            moveTo(20f, 6f)
            horizontalLineToRelative(-8f)
            lineToRelative(-2f, -2f)
            horizontalLineTo(4f)
            curveTo(2.9f, 4f, 2f, 4.9f, 2f, 6f)
            verticalLineToRelative(12f)
            curveToRelative(0f, 1.1f, 0.9f, 2f, 2f, 2f)
            horizontalLineToRelative(16f)
            curveToRelative(1.1f, 0f, 2f, -0.9f, 2f, -2f)
            verticalLineTo(8f)
            curveToRelative(0f, -1.1f, -0.9f, -2f, -2f, -2f)
            close()
            moveTo(20f, 18f)
            horizontalLineTo(4f)
            verticalLineTo(6f)
            horizontalLineToRelative(5.17f)
            lineToRelative(2f, 2f)
            horizontalLineTo(20f)
            verticalLineToRelative(10f)
            close()
            moveTo(14.5f, 11f)
            lineTo(11f, 15.51f)
            lineTo(8.5f, 12.5f)
            lineTo(5f, 17f)
            horizontalLineToRelative(14f)
            lineToRelative(-4.5f, -6f)
            close()
        }
    }.build()
}

@Composable
private fun rememberTrashRemoveIcon(): ImageVector = remember {
    ImageVector.Builder(
        name = "TrashRemove",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f
    ).apply {
        path(fill = SolidColor(Color.Black)) {
            moveTo(6f, 19f)
            curveToRelative(0f, 1.1f, 0.9f, 2f, 2f, 2f)
            horizontalLineToRelative(8f)
            curveToRelative(1.1f, 0f, 2f, -0.9f, 2f, -2f)
            verticalLineTo(7f)
            horizontalLineTo(6f)
            verticalLineToRelative(12f)
            close()
            moveTo(8f, 9f)
            horizontalLineToRelative(8f)
            verticalLineToRelative(10f)
            horizontalLineTo(8f)
            verticalLineTo(9f)
            close()
            moveTo(15.5f, 4f)
            lineToRelative(-1f, -1f)
            horizontalLineToRelative(-5f)
            lineToRelative(-1f, 1f)
            horizontalLineTo(5f)
            verticalLineToRelative(2f)
            horizontalLineToRelative(14f)
            verticalLineTo(4f)
            horizontalLineToRelative(-3.5f)
            close()
        }
    }.build()
}
