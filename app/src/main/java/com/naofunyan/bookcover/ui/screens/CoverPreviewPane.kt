package com.naofunyan.bookcover.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import com.naofunyan.bookcover.R
import com.naofunyan.bookcover.data.BookQueryResult
import com.naofunyan.bookcover.data.ReadingProgress
import com.naofunyan.bookcover.preferences.CanvasOrientation
import com.naofunyan.bookcover.preferences.FallbackMode
import com.naofunyan.bookcover.preferences.MarginColor
import com.naofunyan.bookcover.preferences.OwnerInfoPosition
import com.naofunyan.bookcover.preferences.ProgressFormat
import com.naofunyan.bookcover.preferences.ProgressOverlayPosition
import com.naofunyan.bookcover.preferences.ProgressOverlayStyle
import com.naofunyan.bookcover.preferences.ScaleMode
import com.naofunyan.bookcover.renderer.EinkCanvasRenderer
import com.naofunyan.bookcover.renderer.EinkImageOptimizer
import com.naofunyan.bookcover.renderer.OwnerInfoStyle
import com.naofunyan.bookcover.renderer.PlacementRect
import com.naofunyan.bookcover.renderer.PreparedPreviewBitmaps
import com.naofunyan.bookcover.renderer.PreviewRenderCache
import com.naofunyan.bookcover.renderer.SmartMarginSpec
import com.naofunyan.bookcover.ui.UiTestTags
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.naofunyan.bookcover.ui.theme.BooxTextSizes
import com.naofunyan.bookcover.ui.theme.BooxUiGroup
import com.naofunyan.bookcover.ui.theme.BrutalistShadowBox
import com.naofunyan.bookcover.ui.theme.GoogleSansFlex
import com.naofunyan.bookcover.ui.theme.EinkBlack
import com.naofunyan.bookcover.ui.theme.EinkDarkGray
import com.naofunyan.bookcover.ui.theme.EinkLightGray
import com.naofunyan.bookcover.ui.theme.EinkSurfaceTint
import com.naofunyan.bookcover.ui.theme.EinkWhite
import com.naofunyan.bookcover.ui.theme.LocalBooxUiProfile
import kotlin.math.abs
import kotlin.math.roundToInt

internal data class PreviewAlignmentState(
    val isFallbackFraming: Boolean,
    val activeScaleMode: ScaleMode,
    val activeMarginColor: MarginColor,
    val activeCanvasOrientation: CanvasOrientation,
    val isVerticalAxis: Boolean,
    val isAlignAdjustable: Boolean,
    val isRotatable: Boolean
)

internal fun isRenderedResultStaleForPrivacy(state: BookCoverUiState): Boolean {
    val rendered = state.renderedResult ?: return false
    return if (state.isEffectivePrivacyCoverActive) {
        val expectCustomWallpaper = state.renderConfig.fallbackMode == FallbackMode.CUSTOM_WALLPAPER &&
            state.renderConfig.hasCustomWallpaper
        val expectedFormat = if (expectCustomWallpaper) "CUSTOM_WALLPAPER" else "PRIVACY_STANDBY"
        rendered.sourceFormat != expectedFormat
    } else {
        rendered.sourceFormat == "PRIVACY_STANDBY" ||
            (!state.forceFallbackPreview &&
                !state.isActiveBookCoverless &&
                state.isRenderingPreview &&
                rendered.sourceFormat == "CUSTOM_WALLPAPER")
    }
}

internal fun isCoverRotatable(state: BookCoverUiState): Boolean {
    if (state.isCoverArtLockedOut) return false
    val rendered = state.renderedResult ?: return false
    if (rendered.accessDeniedPath != null) return false
    if (state.isEffectivePrivacyCoverActive) {
        return state.renderConfig.fallbackMode == FallbackMode.CUSTOM_WALLPAPER &&
            state.renderConfig.hasCustomWallpaper &&
            rendered.sourceFormat == "CUSTOM_WALLPAPER"
    }
    if (rendered.sourceFormat == "PRIVACY_STANDBY") return false
    return !rendered.isFallback || rendered.sourceFormat == "CUSTOM_WALLPAPER"
}

internal fun isFallbackFramingActive(state: BookCoverUiState): Boolean =
    state.isEffectivePrivacyCoverActive ||
        state.forceFallbackPreview ||
        state.isActiveBookCoverless ||
        (!state.isRenderingPreview &&
            state.renderedResult?.isFallback == true &&
            state.renderedResult.sourceFormat != "PRIVACY_STANDBY")

internal fun isIllustrationChipAvailable(state: BookCoverUiState): Boolean {
    val rendered = state.renderedResult
    return !state.isActiveBookCoverless &&
        (rendered == null ||
            state.isRenderingPreview ||
            (rendered.accessDeniedPath == null && !rendered.isFallback) ||
            state.forceFallbackPreview)
}

internal fun isFallbackChipSelected(state: BookCoverUiState): Boolean {
    val rendered = state.renderedResult
    return state.forceFallbackPreview ||
        state.isActiveBookCoverless ||
        (!state.isRenderingPreview &&
            rendered?.isFallback == true &&
            rendered.accessDeniedPath == null &&
            rendered.sourceFormat != "PRIVACY_STANDBY")
}

internal fun resolvePreviewCanvasDimensions(state: BookCoverUiState): Pair<Int, Int> {
    val rendered = state.renderedResult
    val isFallbackFraming = isFallbackFramingActive(state)
    val activeOrientation = state.renderConfig.effectiveCanvasOrientation(isFallbackFraming)
    val isMinimalPrivacyStandby = state.isEffectivePrivacyCoverActive &&
        (rendered?.sourceFormat == "PRIVACY_STANDBY" ||
            !state.renderConfig.hasCustomWallpaper ||
            state.renderConfig.fallbackMode == FallbackMode.TYPOGRAPHIC_COVER)
    val isTypoFallback = isMinimalPrivacyStandby ||
        (isFallbackFraming && !state.isEffectivePrivacyCoverActive &&
            state.renderConfig.fallbackMode == FallbackMode.TYPOGRAPHIC_COVER)
    return if (rendered != null && !isRenderedResultStaleForPrivacy(state) && !isTypoFallback) {
        EinkCanvasRenderer.resolveCanvasDimensions(
            panelWidth = state.profile.panelWidth,
            panelHeight = state.profile.panelHeight,
            canvasOrientation = activeOrientation,
            srcWidth = rendered.originalWidth,
            srcHeight = rendered.originalHeight,
            rotationDegrees = state.rotationDegrees
        )
    } else {
        EinkCanvasRenderer.resolveCanvasDimensions(
            panelWidth = state.profile.panelWidth,
            panelHeight = state.profile.panelHeight,
            canvasOrientation = activeOrientation
        )
    }
}

private fun panelAspectRatio(state: BookCoverUiState): Float {
    val (canvasW, canvasH) = resolvePreviewCanvasDimensions(state)
    return canvasW.toFloat() / canvasH.toFloat().coerceAtLeast(1f)
}

internal fun computePreviewAlignmentState(state: BookCoverUiState): PreviewAlignmentState {
    val rendered = state.renderedResult
    val isFallbackFraming = isFallbackFramingActive(state)
    val activeScaleMode = state.renderConfig.effectiveScaleMode(isFallbackFraming)
    val activeMarginColor = state.renderConfig.effectiveMarginColor(isFallbackFraming)
    val activeCanvasOrientation = state.renderConfig.effectiveCanvasOrientation(isFallbackFraming)
    val (canvasW, canvasH) = resolvePreviewCanvasDimensions(state)
    val isRotatable = isCoverRotatable(state)
    val alignmentPlacement = rendered?.let {
        EinkCanvasRenderer.computeDestinationRect(
            srcWidth = it.originalWidth,
            srcHeight = it.originalHeight,
            dstWidth = canvasW,
            dstHeight = canvasH,
            scaleMode = activeScaleMode,
            rotationDegrees = state.rotationDegrees
        )
    }
    val slackX = alignmentPlacement?.let { abs(canvasW - it.width) } ?: 0f
    val slackY = alignmentPlacement?.let { abs(canvasH - it.height) } ?: 0f
    val isVerticalAxis = slackY >= slackX
    val hasAlignmentSlack = slackX >= 2f || slackY >= 2f
    val isAlignableMode = activeScaleMode == ScaleMode.FIT_CENTER ||
            activeScaleMode == ScaleMode.CENTER_CROP
    val isAlignAdjustable = !state.isCoverArtLockedOut &&
            isRotatable &&
            isAlignableMode &&
            hasAlignmentSlack
    return PreviewAlignmentState(
        isFallbackFraming = isFallbackFraming,
        activeScaleMode = activeScaleMode,
        activeMarginColor = activeMarginColor,
        activeCanvasOrientation = activeCanvasOrientation,
        isVerticalAxis = isVerticalAxis,
        isAlignAdjustable = isAlignAdjustable,
        isRotatable = isRotatable
    )
}

@Suppress("UnusedBoxWithConstraintsScope")
@Composable
internal fun ColumnScope.PreviewSectionContent(
    state: BookCoverUiState,
    callbacks: BookCoverCallbacks,
    activeScaleMode: ScaleMode,
    isAlignAdjustable: Boolean,
    isVerticalAxis: Boolean,
    maxPreviewHeight: Dp,
    maxPreviewWidthFraction: Float,
    fillAvailableHeight: Boolean = false,
    onOpenFullscreen: () -> Unit
) {
    val rendered = state.renderedResult
    val illustrationAvailable = isIllustrationChipAvailable(state)
    val showingFallbackChip = isFallbackChipSelected(state)

    // Header: single horizontal row on medium/wide cards, exact measured compact fit on narrow/scaled phones
    if (state.isEffectivePrivacyCoverActive) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            CanvasPreviewHeaderTitle()
            Spacer(modifier = Modifier.width(8.dp))
            PrivacyCoverStatusPill()
        }
    } else {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 10.dp)
        ) {
        val density = LocalDensity.current
        val maxWidthPx = with(density) { maxWidth.toPx().toInt() }
        val headerTitle = stringResource(R.string.preview_header_title)
        val leftChipLabel = stringResource(
            if (illustrationAvailable) R.string.preview_chip_illustration else R.string.preview_chip_no_cover
        )
        val rightChipLabel = stringResource(R.string.preview_chip_fallback)
        val chipLabels = listOf(leftChipLabel, rightChipLabel)

        val titleNormalPx = rememberTextWidthPx(
            text = headerTitle,
            style = TextStyle(
                fontFamily = GoogleSansFlex,
                fontWeight = FontWeight.Bold,
                fontSize = BooxTextSizes.CoverCardHeader,
                letterSpacing = 0.8.sp
            )
        )
        val titleMediumPx = rememberTextWidthPx(
            text = headerTitle,
            style = TextStyle(
                fontFamily = GoogleSansFlex,
                fontWeight = FontWeight.Bold,
                fontSize = BooxTextSizes.CoverCardHeader,
                letterSpacing = 0.4.sp
            )
        )
        val titleCompactPx = rememberTextWidthPx(
            text = headerTitle,
            style = TextStyle(
                fontFamily = GoogleSansFlex,
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp,
                letterSpacing = 0.2.sp
            )
        )

        val normalChromePx = with(density) { (8.dp + 10.dp * 4 + 2.dp + 4.dp).toPx().toInt() }
        val normalBudgetPx = (maxWidthPx - titleNormalPx - normalChromePx).coerceAtLeast(0)
        val fitsNormalRow = rememberCombinedTextFittingFontSize(
            texts = chipLabels,
            maxCombinedWidthPx = normalBudgetPx,
            baseStyle = TextStyle(
                fontFamily = GoogleSansFlex,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.2.sp
            ),
            maxFontSize = BooxTextSizes.Caption,
            minFontSize = BooxTextSizes.Caption
        ) != null

        val mediumChromePx = with(density) { (6.dp + 7.dp * 4 + 2.dp + 4.dp).toPx().toInt() }
        val mediumBudgetPx = (maxWidthPx - titleMediumPx - mediumChromePx).coerceAtLeast(0)
        val mediumChipFontSize = rememberCombinedTextFittingFontSize(
            texts = chipLabels,
            maxCombinedWidthPx = mediumBudgetPx,
            baseStyle = TextStyle(
                fontFamily = GoogleSansFlex,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.sp
            ),
            maxFontSize = BooxTextSizes.Caption,
            minFontSize = 11.5.sp
        )

        val tightChromePx = with(density) { (6.dp + 6.dp * 4 + 2.dp + 4.dp).toPx().toInt() }
        val tightBudgetPx = (maxWidthPx - titleCompactPx - tightChromePx).coerceAtLeast(0)
        val tightChipFontSize = rememberCombinedTextFittingFontSize(
            texts = chipLabels,
            maxCombinedWidthPx = tightBudgetPx,
            baseStyle = TextStyle(
                fontFamily = GoogleSansFlex,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.sp
            ),
            maxFontSize = BooxTextSizes.Caption,
            minFontSize = 10.5.sp
        )

        val stackedCellPx = with(density) {
            ((maxWidth - 6.dp) / 2f - 12.dp).toPx().toInt().coerceAtLeast(0)
        }
        val stackedChipFontSize = rememberFittingFontSize(
            texts = chipLabels,
            maxWidthPx = stackedCellPx,
            baseStyle = TextStyle(
                fontFamily = GoogleSansFlex,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.sp
            ),
            maxFontSize = BooxTextSizes.Caption,
            minFontSize = 10.5.sp
        )

        when {
            fitsNormalRow -> {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CanvasPreviewHeaderTitle()
                    Spacer(modifier = Modifier.width(8.dp))
                    PreviewSourceChips(
                        showingFallback = showingFallbackChip,
                        illustrationAvailable = illustrationAvailable,
                        onToggleFallbackPreview = callbacks.onToggleFallbackPreview,
                        equalWidth = false,
                        horizontalPadding = 10.dp,
                        verticalPadding = 9.dp,
                        fontSize = BooxTextSizes.Caption,
                        letterSpacing = 0.2.sp
                    )
                }
            }
            mediumChipFontSize != null -> {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CanvasPreviewHeaderTitle(
                        fontSize = BooxTextSizes.CoverCardHeader,
                        letterSpacing = 0.4.sp
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    PreviewSourceChips(
                        showingFallback = showingFallbackChip,
                        illustrationAvailable = illustrationAvailable,
                        onToggleFallbackPreview = callbacks.onToggleFallbackPreview,
                        equalWidth = false,
                        horizontalPadding = 7.dp,
                        verticalPadding = 6.dp,
                        fontSize = mediumChipFontSize,
                        letterSpacing = 0.sp
                    )
                }
            }
            tightChipFontSize != null -> {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CanvasPreviewHeaderTitle(
                        fontSize = 14.sp,
                        letterSpacing = 0.2.sp
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    PreviewSourceChips(
                        showingFallback = showingFallbackChip,
                        illustrationAvailable = illustrationAvailable,
                        onToggleFallbackPreview = callbacks.onToggleFallbackPreview,
                        equalWidth = false,
                        horizontalPadding = 6.dp,
                        verticalPadding = 6.dp,
                        fontSize = tightChipFontSize,
                        letterSpacing = 0.sp
                    )
                }
            }
            else -> {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CanvasPreviewHeaderTitle()
                    PreviewSourceChips(
                        showingFallback = showingFallbackChip,
                        illustrationAvailable = illustrationAvailable,
                        onToggleFallbackPreview = callbacks.onToggleFallbackPreview,
                        equalWidth = true,
                        horizontalPadding = 6.dp,
                        verticalPadding = 7.dp,
                        fontSize = stackedChipFontSize,
                        letterSpacing = 0.sp,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
    }

    // Strict aspect-ratio-exact responsive preview frame (true 3:4 match to device panel)
    val panelAspect = panelAspectRatio(state)
    val showRotateAction = isCoverRotatable(state)

    val previewContainerModifier = if (fillAvailableHeight) {
        Modifier
            .fillMaxWidth()
            .weight(1f)
            .padding(vertical = 4.dp)
    } else {
        Modifier
            .fillMaxWidth()
            .padding(bottom = 8.dp)
    }

    BoxWithConstraints(
        modifier = previewContainerModifier,
        contentAlignment = if (fillAvailableHeight) Alignment.TopCenter else Alignment.Center
    ) {
        val isLandscapeCanvas = panelAspect > 1f
        val hasRenderablePreview = rendered != null && rendered.accessDeniedPath == null
        val reservePreviewActions = hasRenderablePreview
        val showPreviewActions = hasRenderablePreview && !state.isCoverArtLockedOut
        val showCompactEmptyState = !fillAvailableHeight && !hasRenderablePreview && !state.isRenderingPreview
        val unreservedAvailableHeight = if (fillAvailableHeight) {
            min(maxHeight.coerceAtLeast(100.dp), maxPreviewHeight)
        } else {
            maxPreviewHeight
        }
        val candidateWidth = min(maxWidth * maxPreviewWidthFraction, 420.dp)
        val cappedWidth = min(candidateWidth, maxWidth)
        val widthLimitedHeight = cappedWidth / panelAspect
        val unreservedBaseHeight = min(widthLimitedHeight, unreservedAvailableHeight)
            .coerceAtLeast(min(100.dp, widthLimitedHeight))
        val unreservedBaseWidth = unreservedBaseHeight * panelAspect
        val unreservedSideSlack = maxWidth - unreservedBaseWidth
        // At 115%/125% UI scale, use both blank side spaces (Rotate bottom-left, Fullscreen bottom-right)
        // so the cover stays centered with zero extra row. At 90%/100%, keep the original layout untouched.
        val booxUiProfile = LocalBooxUiProfile.current
        val isMobilePreview = booxUiProfile.group == BooxUiGroup.G1 || panelAspect < 0.65f
        val isLargeUiScale = state.appUiScale >= 1.15f
        val dockActionsOutside = !isLandscapeCanvas && !isMobilePreview && reservePreviewActions && !isLargeUiScale && unreservedSideSlack >= 58.dp
        val dockBarBelowCover = reservePreviewActions &&
            (isLandscapeCanvas || isMobilePreview || (fillAvailableHeight && !dockActionsOutside && maxHeight >= 220.dp))
        val splitSideButtons = !isLandscapeCanvas && !isMobilePreview && reservePreviewActions && isLargeUiScale && !dockBarBelowCover && maxWidth >= 236.dp
        val barReserve = if (dockBarBelowCover) 46.dp else 0.dp
        val baseAvailableHeight = if (fillAvailableHeight) {
            min((maxHeight - barReserve).coerceAtLeast(100.dp), maxPreviewHeight)
        } else {
            maxPreviewHeight
        }
        val baseFinalHeight = min(widthLimitedHeight, baseAvailableHeight)
            .coerceAtLeast(min(100.dp, widthLimitedHeight))
        val baseFinalWidth = baseFinalHeight * panelAspect
        val actionBarWidth = if (isMobilePreview) maxWidth else maxOf(baseFinalWidth, 160.dp).coerceAtMost(maxWidth)
        val sideSlack = maxWidth - baseFinalWidth
        val keepCoverCentered = dockActionsOutside && sideSlack >= 116.dp

        if (showCompactEmptyState) {
            CompactEmptyPreviewCard(
                state = state,
                panelAspect = panelAspect
            )
        } else if (dockBarBelowCover) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                PreviewCanvasBox(
                    state = state,
                    callbacks = callbacks,
                    isAlignAdjustable = isAlignAdjustable,
                    isVerticalAxis = isVerticalAxis,
                    width = baseFinalWidth,
                    height = baseFinalHeight,
                    onOpenFullscreen = null
                )
                if (showPreviewActions) {
                    PreviewQuickActionBar(
                        showRotateAction = showRotateAction,
                        onRotateRight = { callbacks.onRotateCover(90) },
                        onOpenFullscreen = onOpenFullscreen,
                        barHeight = 38.dp,
                        modifier = Modifier.width(actionBarWidth)
                    )
                } else if (fillAvailableHeight) {
                    Spacer(modifier = Modifier.height(40.dp))
                }
            }
        } else if (splitSideButtons) {
            val sideGap = 8.dp
            val perSideFreeWidth = ((maxWidth - baseFinalWidth) / 2f) - sideGap - 2.dp
            val desiredLabeledWidth = perSideFreeWidth.coerceIn(76.dp, 96.dp)
            val showSideLabels = perSideFreeWidth >= 52.dp &&
                (maxWidth - (desiredLabeledWidth + 2.dp + sideGap) * 2) >= 180.dp
            val sideBtnWidth = if (showSideLabels) desiredLabeledWidth else 38.dp
            val sideTotalReserve = (sideBtnWidth + 2.dp + sideGap) * 2
            val maxCoverWidthForSplit = (maxWidth - sideTotalReserve).coerceAtLeast(120.dp)
            val splitCandidateWidth = min(candidateWidth, maxCoverWidthForSplit)
            val splitHeight = min(splitCandidateWidth / panelAspect, baseAvailableHeight).coerceAtLeast(100.dp)
            val splitWidth = splitHeight * panelAspect

            Row(
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(sideGap)
            ) {
                if (showPreviewActions && showRotateAction) {
                    PreviewSideIconButton(
                        iconRes = R.drawable.ic_rotate_right,
                        contentDescription = stringResource(R.string.preview_rotate_right_cd),
                        testTag = UiTestTags.COVER_ROTATE_RIGHT,
                        buttonWidth = sideBtnWidth,
                        label = if (showSideLabels) stringResource(R.string.preview_action_rotate) else null,
                        onClick = { callbacks.onRotateCover(90) }
                    )
                } else {
                    Spacer(modifier = Modifier.width(sideBtnWidth + 2.dp))
                }
                PreviewCanvasBox(
                    state = state,
                    callbacks = callbacks,
                    isAlignAdjustable = isAlignAdjustable,
                    isVerticalAxis = isVerticalAxis,
                    width = splitWidth,
                    height = splitHeight,
                    onOpenFullscreen = null
                )
                if (showPreviewActions) {
                    PreviewSideIconButton(
                        iconRes = R.drawable.ic_fullscreen,
                        contentDescription = stringResource(R.string.preview_fullscreen_cd),
                        testTag = UiTestTags.COVER_FULLSCREEN_TRIGGER,
                        buttonWidth = sideBtnWidth,
                        label = if (showSideLabels) stringResource(R.string.preview_action_fullscreen) else null,
                        onClick = onOpenFullscreen
                    )
                } else {
                    Spacer(modifier = Modifier.width(sideBtnWidth + 2.dp))
                }
            }
        } else if (dockActionsOutside) {
            Row(
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (keepCoverCentered) {
                    Spacer(modifier = Modifier.width(52.dp))
                }
                PreviewCanvasBox(
                    state = state,
                    callbacks = callbacks,
                    isAlignAdjustable = isAlignAdjustable,
                    isVerticalAxis = isVerticalAxis,
                    width = baseFinalWidth,
                    height = baseFinalHeight,
                    onOpenFullscreen = null
                )
                if (showPreviewActions) {
                    PreviewQuickActionRail(
                        showRotateAction = showRotateAction,
                        onRotateRight = { callbacks.onRotateCover(90) },
                        onOpenFullscreen = onOpenFullscreen
                    )
                } else {
                    Spacer(modifier = Modifier.width(42.dp))
                }
            }
        } else {
            PreviewCanvasBox(
                state = state,
                callbacks = callbacks,
                isAlignAdjustable = isAlignAdjustable,
                isVerticalAxis = isVerticalAxis,
                width = baseFinalWidth,
                height = baseFinalHeight,
                onOpenFullscreen = if (showPreviewActions) onOpenFullscreen else null
            )
        }
    }

    val reserveAlignmentSlot = fillAvailableHeight && !state.isEffectivePrivacyCoverActive
    if (isAlignAdjustable || reserveAlignmentSlot) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 6.dp)
                .then(if (reserveAlignmentSlot) Modifier.height(72.dp) else Modifier),
            verticalArrangement = Arrangement.Bottom
        ) {
            if (isAlignAdjustable) {
                QuickAlignmentSection(
                    state = state,
                    callbacks = callbacks,
                    activeScaleMode = activeScaleMode,
                    isVerticalAxis = isVerticalAxis
                )
            }
        }
    }
}

/**
 * Side-by-side Preview card tailored for short-height landscape screens (e.g. 7"-10.3" E-Ink
 * tablets in landscape): gives the 3:4 portrait cover full vertical height on the left and
 * places source toggle, vertical alignment controls, and Rotate/Fullscreen actions cleanly
 * beside it on the right with zero overlap on the cover artwork.
 */
@Suppress("UnusedBoxWithConstraintsScope")
@Composable
internal fun LandscapeSideBySidePreviewContent(
    state: BookCoverUiState,
    callbacks: BookCoverCallbacks,
    activeScaleMode: ScaleMode,
    isAlignAdjustable: Boolean,
    isVerticalAxis: Boolean,
    onOpenFullscreen: () -> Unit
) {
    val rendered = state.renderedResult
    val hasRenderablePreview = rendered != null && rendered.accessDeniedPath == null
    val showPreviewActions = hasRenderablePreview && !state.isCoverArtLockedOut
    val isEmptyState = !hasRenderablePreview && !state.isRenderingPreview
    val illustrationAvailable = isIllustrationChipAvailable(state)
    val showingFallbackChip = isFallbackChipSelected(state)
    val showRotateAction = isCoverRotatable(state)
    val panelAspect = panelAspectRatio(state)
    val railScrollState = rememberScrollState()

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .testTag(UiTestTags.COVER_LANDSCAPE_SIDE_BY_SIDE)
    ) {
        val gap = 12.dp
        val maxLeftWidth = ((maxWidth - gap) * 0.54f).coerceAtLeast(100.dp)
        val widthLimitedHeight = maxLeftWidth / panelAspect
        val coverHeight = min(widthLimitedHeight, maxHeight)
            .coerceAtLeast(min(120.dp, widthLimitedHeight))
        val coverWidth = coverHeight * panelAspect
        val leftSlotWidth = (coverWidth + 8.dp).coerceAtMost(maxLeftWidth)

        Row(
            modifier = Modifier.fillMaxSize(),
            horizontalArrangement = Arrangement.spacedBy(gap),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Left: Full-height unobstructed hero cover preview
            Box(
                modifier = Modifier
                    .width(leftSlotWidth)
                    .fillMaxHeight(),
                contentAlignment = Alignment.Center
            ) {
                PreviewCanvasBox(
                    state = state,
                    callbacks = callbacks,
                    isAlignAdjustable = isAlignAdjustable,
                    isVerticalAxis = isVerticalAxis,
                    width = coverWidth,
                    height = coverHeight,
                    onOpenFullscreen = null,
                    showEmptyCopy = !isEmptyState
                )
            }

            // Right: Stacked controls rail (Source Toggle + Vertical/Horizontal Alignment + Rotate/Fullscreen Bar)
            BoxWithConstraints(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
            ) {
                val density = LocalDensity.current
                val railWidth = maxWidth
                val railWidthPx = with(density) { railWidth.toPx().toInt() }
                val leftChipLabel = stringResource(
                    if (illustrationAvailable) R.string.preview_chip_illustration else R.string.preview_chip_no_cover
                )
                val rightChipLabel = stringResource(R.string.preview_chip_fallback)
                val chipLabels = listOf(leftChipLabel, rightChipLabel)

                val equalNormalCellPx = with(density) {
                    ((maxWidth - 6.dp) / 2f - 12.dp).toPx().toInt().coerceAtLeast(0)
                }
                val fitsEqualNormal = rememberTextsFit(
                    texts = chipLabels,
                    maxWidthPx = equalNormalCellPx,
                    style = TextStyle(
                        fontFamily = GoogleSansFlex,
                        fontWeight = FontWeight.Bold,
                        fontSize = BooxTextSizes.Caption,
                        letterSpacing = 0.2.sp
                    )
                )
                val proportionalHorizontalPadding = if (railWidth < 170.dp) 4.dp else 6.dp
                val proportionalChromePx = with(density) { (proportionalHorizontalPadding * 4 + 6.dp).toPx().toInt() }
                val proportionalBudgetPx = (railWidthPx - proportionalChromePx).coerceAtLeast(0)
                val proportionalFontSize = rememberCombinedTextFittingFontSize(
                    texts = chipLabels,
                    maxCombinedWidthPx = proportionalBudgetPx,
                    baseStyle = TextStyle(
                        fontFamily = GoogleSansFlex,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.sp
                    ),
                    maxFontSize = BooxTextSizes.Caption,
                    minFontSize = 10.5.sp
                )
                val measuredFontSize = proportionalFontSize ?: 10.5.sp
                val chipMeasureStyle = TextStyle(
                    fontFamily = GoogleSansFlex,
                    fontWeight = FontWeight.Bold,
                    fontSize = measuredFontSize,
                    letterSpacing = 0.sp
                )
                val leftMeasuredPx = rememberTextWidthPx(leftChipLabel, chipMeasureStyle)
                val rightMeasuredPx = rememberTextWidthPx(rightChipLabel, chipMeasureStyle)
                val chipPadPx = with(density) { (proportionalHorizontalPadding * 2).toPx() }
                val propLeftWeight = (leftMeasuredPx + chipPadPx).coerceAtLeast(1f)
                val propRightWeight = (rightMeasuredPx + chipPadPx).coerceAtLeast(1f)

                val useHorizontalAlignment = maxHeight < 252.dp
                val allowStackedDragHint = !useHorizontalAlignment && maxHeight >= 285.dp
                val compactHeader = maxHeight < 220.dp
                val tightSourceChips = maxHeight < 280.dp
                val alignRowHeight = 34.dp
                val horizontalAlignHeight = if (maxHeight < 185.dp) 44.dp else 48.dp
                val actionBarHeight = when {
                    maxHeight < 185.dp -> 34.dp
                    useHorizontalAlignment -> 38.dp
                    else -> 40.dp
                }

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(railScrollState),
                    verticalArrangement = if (isEmptyState) {
                        Arrangement.spacedBy(if (compactHeader) 8.dp else 14.dp)
                    } else {
                        Arrangement.SpaceBetween
                    }
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(if (compactHeader) 4.dp else 6.dp)
                    ) {
                        CanvasPreviewHeaderTitle(compact = compactHeader)
                        if (state.isEffectivePrivacyCoverActive) {
                            PrivacyCoverStatusPill(
                                compact = compactHeader,
                                modifier = Modifier.fillMaxWidth()
                            )
                        } else when {
                            fitsEqualNormal -> {
                                PreviewSourceChips(
                                    showingFallback = showingFallbackChip,
                                    illustrationAvailable = illustrationAvailable,
                                    onToggleFallbackPreview = callbacks.onToggleFallbackPreview,
                                    equalWidth = true,
                                    horizontalPadding = 6.dp,
                                    tightVertical = tightSourceChips,
                                    fontSize = BooxTextSizes.Caption,
                                    letterSpacing = 0.2.sp,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                            proportionalFontSize != null && railWidth >= 120.dp -> {
                                PreviewSourceChips(
                                    showingFallback = showingFallbackChip,
                                    illustrationAvailable = illustrationAvailable,
                                    onToggleFallbackPreview = callbacks.onToggleFallbackPreview,
                                    equalWidth = true,
                                    leftWeight = propLeftWeight,
                                    rightWeight = propRightWeight,
                                    horizontalPadding = proportionalHorizontalPadding,
                                    tightVertical = tightSourceChips,
                                    fontSize = proportionalFontSize,
                                    letterSpacing = 0.sp,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                            else -> {
                                StackedPreviewSourceChips(
                                    showingFallback = showingFallbackChip,
                                    illustrationAvailable = illustrationAvailable,
                                    onToggleFallbackPreview = callbacks.onToggleFallbackPreview,
                                    rowHeight = if (compactHeader) 24.dp else 30.dp,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }

                    if (isEmptyState) {
                        val (emptyTitle, emptyBody) = resolveEmptyPreviewCopy(state)
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = if (compactHeader) 2.dp else 4.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = emptyTitle,
                                color = EinkBlack,
                                fontFamily = GoogleSansFlex,
                                fontWeight = FontWeight.Bold,
                                fontSize = BooxTextSizes.Control,
                                letterSpacing = 0.5.sp
                            )
                            Text(
                                text = emptyBody,
                                color = EinkDarkGray,
                                fontFamily = GoogleSansFlex,
                                fontSize = if (compactHeader) 13.sp else 14.sp,
                                lineHeight = if (compactHeader) 17.sp else 19.sp
                            )
                        }
                    } else {
                        if (isAlignAdjustable) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 2.dp),
                                verticalArrangement = Arrangement.spacedBy(if (useHorizontalAlignment) 4.dp else 5.dp)
                            ) {
                                LandscapeQuickAlignmentSection(
                                    state = state,
                                    callbacks = callbacks,
                                    activeScaleMode = activeScaleMode,
                                    isVerticalAxis = isVerticalAxis,
                                    railWidthPx = railWidthPx,
                                    useHorizontalLayout = useHorizontalAlignment,
                                    allowStackedDragHint = allowStackedDragHint,
                                    rowHeight = alignRowHeight,
                                    horizontalBarHeight = horizontalAlignHeight
                                )
                            }
                        } else {
                            Spacer(modifier = Modifier.height(if (compactHeader) 4.dp else 8.dp))
                        }

                        if (showPreviewActions) {
                            PreviewQuickActionBar(
                                showRotateAction = showRotateAction,
                                onRotateRight = { callbacks.onRotateCover(90) },
                                onOpenFullscreen = onOpenFullscreen,
                                barHeight = actionBarHeight,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PreviewQuickActionBar(
    showRotateAction: Boolean,
    onRotateRight: () -> Unit,
    onOpenFullscreen: () -> Unit,
    modifier: Modifier = Modifier,
    barHeight: Dp = 40.dp
) {
    BrutalistShadowBox(
        modifier = modifier,
        shadowOffset = 2.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(barHeight)
                .border(2.dp, EinkBlack, RectangleShape)
                .background(EinkWhite),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (showRotateAction) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clickable(role = Role.Button, onClick = onRotateRight)
                        .testTag(UiTestTags.COVER_ROTATE_RIGHT),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_rotate_right),
                        contentDescription = stringResource(R.string.preview_rotate_right_cd),
                        tint = EinkBlack,
                        modifier = Modifier.size(if (barHeight < 38.dp) 19.dp else 21.dp)
                    )
                }
                Box(
                    modifier = Modifier
                        .width(2.dp)
                        .fillMaxHeight()
                        .background(EinkBlack)
                )
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clickable(role = Role.Button, onClick = onOpenFullscreen)
                    .testTag(UiTestTags.COVER_FULLSCREEN_TRIGGER),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painter = painterResource(id = R.drawable.ic_fullscreen),
                    contentDescription = stringResource(R.string.preview_fullscreen_cd),
                    tint = EinkBlack,
                    modifier = Modifier.size(if (barHeight < 38.dp) 19.dp else 21.dp)
                )
            }
        }
    }
}

@Composable
private fun LandscapeQuickAlignmentSection(
    state: BookCoverUiState,
    callbacks: BookCoverCallbacks,
    activeScaleMode: ScaleMode,
    isVerticalAxis: Boolean,
    railWidthPx: Int,
    useHorizontalLayout: Boolean,
    allowStackedDragHint: Boolean,
    rowHeight: Dp = 34.dp,
    horizontalBarHeight: Dp = 48.dp
) {
    val activeVal = if (isVerticalAxis) state.cropOffsetY else state.cropOffsetX
    val density = LocalDensity.current
    val titleText = stringResource(
        if (activeScaleMode == ScaleMode.CENTER_CROP) {
            R.string.preview_quick_crop_alignment
        } else {
            R.string.preview_quick_alignment
        }
    )
    val dragHintText = stringResource(
        if (isVerticalAxis) R.string.preview_drag_vertical else R.string.preview_drag_horizontal
    )
    val dragIconRes = if (isVerticalAxis) R.drawable.ic_drag_vertical else R.drawable.ic_drag_horizontal

    val headerChromePx = with(density) { (6.dp + 12.dp + 3.dp).toPx().toInt() }
    val titleNormalPx = rememberTextWidthPx(
        text = titleText,
        style = TextStyle(
            fontFamily = GoogleSansFlex,
            fontWeight = FontWeight.Bold,
            fontSize = BooxTextSizes.Caption,
            letterSpacing = 0.5.sp
        )
    )
    val dragHintInlineFontSize = rememberCombinedTextFittingFontSize(
        texts = listOf(dragHintText),
        maxCombinedWidthPx = (railWidthPx - titleNormalPx - headerChromePx).coerceAtLeast(0),
        baseStyle = TextStyle(
            fontFamily = GoogleSansFlex,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.2.sp
        ),
        maxFontSize = BooxTextSizes.Caption,
        minFontSize = 10.5.sp
    )
    val combinedHeaderFontSize = rememberCombinedTextFittingFontSize(
        texts = listOf(titleText, dragHintText),
        maxCombinedWidthPx = (railWidthPx - headerChromePx).coerceAtLeast(0),
        baseStyle = TextStyle(
            fontFamily = GoogleSansFlex,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.1.sp
        ),
        maxFontSize = 12.sp,
        minFontSize = 10.sp
    )

    val showInlineDragHint = dragHintInlineFontSize != null || combinedHeaderFontSize != null
    if (showInlineDragHint) {
        val titleFontSize = if (dragHintInlineFontSize != null) {
            BooxTextSizes.Caption
        } else {
            combinedHeaderFontSize ?: BooxTextSizes.Caption
        }
        val titleLetterSpacing = if (dragHintInlineFontSize != null) 0.5.sp else 0.1.sp
        val hintFontSize = dragHintInlineFontSize ?: (combinedHeaderFontSize ?: BooxTextSizes.Caption)
        val hintLetterSpacing = if (dragHintInlineFontSize != null) 0.2.sp else 0.1.sp

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = titleText,
                color = EinkBlack,
                fontFamily = GoogleSansFlex,
                fontWeight = FontWeight.Bold,
                fontSize = titleFontSize,
                letterSpacing = titleLetterSpacing,
                maxLines = 1,
                softWrap = false
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    painter = painterResource(id = dragIconRes),
                    contentDescription = null,
                    tint = EinkDarkGray,
                    modifier = Modifier.size(12.dp)
                )
                Spacer(modifier = Modifier.width(3.dp))
                Text(
                    text = dragHintText,
                    color = EinkDarkGray,
                    fontFamily = GoogleSansFlex,
                    fontWeight = FontWeight.Bold,
                    fontSize = hintFontSize,
                    letterSpacing = hintLetterSpacing,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
    } else {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = titleText,
                color = EinkBlack,
                fontFamily = GoogleSansFlex,
                fontWeight = FontWeight.Bold,
                fontSize = BooxTextSizes.Caption,
                letterSpacing = 0.5.sp,
                maxLines = 1,
                softWrap = false
            )
            if (allowStackedDragHint) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        painter = painterResource(id = dragIconRes),
                        contentDescription = null,
                        tint = EinkDarkGray,
                        modifier = Modifier.size(12.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = dragHintText,
                        color = EinkDarkGray,
                        fontFamily = GoogleSansFlex,
                        fontWeight = FontWeight.Bold,
                        fontSize = BooxTextSizes.Caption,
                        letterSpacing = 0.3.sp,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
    }

    val firstLabel = stringResource(
        if (isVerticalAxis) R.string.preview_align_top_short else R.string.preview_align_left_short
    )
    val centerLabel = stringResource(R.string.preview_align_center)
    val lastLabel = stringResource(
        if (isVerticalAxis) R.string.preview_align_bottom_short else R.string.preview_align_right_short
    )
    val firstIconRes = if (isVerticalAxis) R.drawable.ic_align_top else R.drawable.ic_align_left
    val centerIconRes = if (isVerticalAxis) R.drawable.ic_align_center else R.drawable.ic_align_center_horizontal
    val lastIconRes = if (isVerticalAxis) R.drawable.ic_align_bottom else R.drawable.ic_align_right
    val isFirstSelected = activeVal <= 0.05f
    val isCenterSelected = activeVal in 0.45f..0.55f
    val isLastSelected = activeVal >= 0.95f
    val onFirstClick = {
        val nextX = if (isVerticalAxis) state.cropOffsetX else 0f
        val nextY = if (isVerticalAxis) 0f else state.cropOffsetY
        callbacks.onCropOffsetChange(nextX, nextY)
        callbacks.onCropOffsetCommit(nextX, nextY)
    }
    val onCenterClick = {
        callbacks.onCropOffsetChange(0.5f, 0.5f)
        callbacks.onCropOffsetCommit(0.5f, 0.5f)
    }
    val onLastClick = {
        val nextX = if (isVerticalAxis) state.cropOffsetX else 1f
        val nextY = if (isVerticalAxis) 1f else state.cropOffsetY
        callbacks.onCropOffsetChange(nextX, nextY)
        callbacks.onCropOffsetCommit(nextX, nextY)
    }

    if (useHorizontalLayout) {
        val cellLabels = listOf(firstLabel, centerLabel, lastLabel)
        val innerWidthPx = (railWidthPx - with(density) { 7.dp.toPx().toInt() }).coerceAtLeast(0)
        val equalCellBudgetPx = ((innerWidthPx / 3) - with(density) { 8.dp.toPx().toInt() }).coerceAtLeast(0)
        val fitsEqual = rememberTextsFit(
            texts = cellLabels,
            maxWidthPx = equalCellBudgetPx,
            style = TextStyle(
                fontFamily = GoogleSansFlex,
                fontWeight = FontWeight.Bold,
                fontSize = BooxTextSizes.Caption,
                letterSpacing = 0.2.sp
            )
        )
        val tileFontSize = rememberCombinedTextFittingFontSize(
            texts = cellLabels,
            maxCombinedWidthPx = (innerWidthPx - with(density) { 24.dp.toPx().toInt() }).coerceAtLeast(0),
            baseStyle = TextStyle(
                fontFamily = GoogleSansFlex,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.sp
            ),
            maxFontSize = BooxTextSizes.Caption,
            minFontSize = 10.sp
        ) ?: 10.sp
        val measureStyle = TextStyle(
            fontFamily = GoogleSansFlex,
            fontWeight = FontWeight.Bold,
            fontSize = tileFontSize,
            letterSpacing = 0.sp
        )
        val padPx = with(density) { 8.dp.toPx() }
        val minCellPx = with(density) { 40.dp.toPx() }
        val firstMeasuredPx = rememberTextWidthPx(firstLabel, measureStyle)
        val centerMeasuredPx = rememberTextWidthPx(centerLabel, measureStyle)
        val lastMeasuredPx = rememberTextWidthPx(lastLabel, measureStyle)

        val firstWeight = if (fitsEqual) 1f else (firstMeasuredPx + padPx).coerceAtLeast(minCellPx)
        val centerWeight = if (fitsEqual) 1f else (centerMeasuredPx + padPx).coerceAtLeast(minCellPx)
        val lastWeight = if (fitsEqual) 1f else (lastMeasuredPx + padPx).coerceAtLeast(minCellPx)
        val resolvedFontSize = if (fitsEqual) BooxTextSizes.Caption else tileFontSize
        val resolvedLetterSpacing = if (fitsEqual) 0.2.sp else 0.sp

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(horizontalBarHeight)
                .border(2.dp, EinkBlack, RectangleShape)
                .background(EinkWhite),
            verticalAlignment = Alignment.CenterVertically
        ) {
            LandscapeAlignTileItem(
                text = firstLabel,
                iconRes = firstIconRes,
                isSelected = isFirstSelected,
                fontSize = resolvedFontSize,
                letterSpacing = resolvedLetterSpacing,
                onClick = onFirstClick,
                modifier = Modifier
                    .weight(firstWeight)
                    .fillMaxHeight()
            )
            Box(
                modifier = Modifier
                    .width(1.5.dp)
                    .fillMaxHeight()
                    .background(EinkBlack)
            )
            LandscapeAlignTileItem(
                text = centerLabel,
                iconRes = centerIconRes,
                isSelected = isCenterSelected,
                fontSize = resolvedFontSize,
                letterSpacing = resolvedLetterSpacing,
                onClick = onCenterClick,
                modifier = Modifier
                    .weight(centerWeight)
                    .fillMaxHeight()
            )
            Box(
                modifier = Modifier
                    .width(1.5.dp)
                    .fillMaxHeight()
                    .background(EinkBlack)
            )
            LandscapeAlignTileItem(
                text = lastLabel,
                iconRes = lastIconRes,
                isSelected = isLastSelected,
                fontSize = resolvedFontSize,
                letterSpacing = resolvedLetterSpacing,
                onClick = onLastClick,
                modifier = Modifier
                    .weight(lastWeight)
                    .fillMaxHeight()
            )
        }
    } else {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .border(2.dp, EinkBlack, RectangleShape)
                .background(EinkWhite)
        ) {
            LandscapeAlignRowItem(
                text = firstLabel,
                iconRes = firstIconRes,
                isSelected = isFirstSelected,
                rowHeight = rowHeight,
                onClick = onFirstClick
            )
            HorizontalDivider(thickness = 1.5.dp, color = EinkBlack)
            LandscapeAlignRowItem(
                text = centerLabel,
                iconRes = centerIconRes,
                isSelected = isCenterSelected,
                rowHeight = rowHeight,
                onClick = onCenterClick
            )
            HorizontalDivider(thickness = 1.5.dp, color = EinkBlack)
            LandscapeAlignRowItem(
                text = lastLabel,
                iconRes = lastIconRes,
                isSelected = isLastSelected,
                rowHeight = rowHeight,
                onClick = onLastClick
            )
        }
    }
}

@Composable
private fun LandscapeAlignTileItem(
    text: String,
    iconRes: Int,
    isSelected: Boolean,
    fontSize: TextUnit,
    letterSpacing: TextUnit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .background(if (isSelected) EinkBlack else EinkWhite)
            .selectable(
                selected = isSelected,
                role = Role.RadioButton,
                onClick = onClick
            )
            .padding(horizontal = 3.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically)
    ) {
        Icon(
            painter = painterResource(id = iconRes),
            contentDescription = null,
            tint = if (isSelected) EinkWhite else EinkBlack,
            modifier = Modifier.size(14.dp)
        )
        Text(
            text = text,
            color = if (isSelected) EinkWhite else EinkBlack,
            fontFamily = GoogleSansFlex,
            fontWeight = FontWeight.Bold,
            fontSize = fontSize,
            letterSpacing = letterSpacing,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun LandscapeAlignRowItem(
    text: String,
    iconRes: Int,
    isSelected: Boolean,
    rowHeight: Dp = 34.dp,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(rowHeight)
            .background(if (isSelected) EinkBlack else EinkWhite)
            .selectable(
                selected = isSelected,
                role = Role.RadioButton,
                onClick = onClick
            )
            .padding(horizontal = 8.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            painter = painterResource(id = iconRes),
            contentDescription = null,
            tint = if (isSelected) EinkWhite else EinkBlack,
            modifier = Modifier.size(if (rowHeight < 32.dp) 13.dp else 14.dp)
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = text,
            color = if (isSelected) EinkWhite else EinkBlack,
            fontFamily = GoogleSansFlex,
            fontWeight = FontWeight.Bold,
            fontSize = BooxTextSizes.Caption,
            letterSpacing = 0.4.sp,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Suppress("UnusedBoxWithConstraintsScope")
@Composable
internal fun FullscreenPreviewOverlay(
    state: BookCoverUiState,
    callbacks: BookCoverCallbacks,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val alignment = computePreviewAlignmentState(state)
    BackHandler(onBack = onDismiss)

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(EinkWhite)
            .clickable(
                indication = null,
                interactionSource = remember { MutableInteractionSource() },
                onClick = {}
            )
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(EinkWhite)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(EinkWhite)
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.preview_fullscreen_title),
                    color = EinkBlack,
                    fontFamily = GoogleSansFlex,
                    fontWeight = FontWeight.Bold,
                    fontSize = BooxTextSizes.SectionHeader,
                    letterSpacing = 0.8.sp,
                    maxLines = 1
                )

                // Compact brutalist DONE button with tactile offset shadow
                BrutalistShadowBox(shadowOffset = 2.dp) {
                    Box(
                        modifier = Modifier
                            .border(2.dp, EinkBlack, RectangleShape)
                            .background(EinkWhite)
                            .clickable(role = Role.Button, onClick = onDismiss)
                            .padding(horizontal = 16.dp, vertical = 7.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = stringResource(R.string.common_done),
                            color = EinkBlack,
                            fontFamily = GoogleSansFlex,
                            fontWeight = FontWeight.Bold,
                            fontSize = BooxTextSizes.BodySecondary,
                            letterSpacing = 0.6.sp,
                            maxLines = 1
                        )
                    }
                }
            }

            HorizontalDivider(thickness = 2.dp, color = EinkBlack)

            val panelAspect = panelAspectRatio(state)

            BoxWithConstraints(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .background(EinkWhite)
                    .padding(10.dp),
                contentAlignment = Alignment.Center
            ) {
                val widthLimitedHeight = maxWidth / panelAspect
                val finalHeight = min(widthLimitedHeight, maxHeight)
                val finalWidth = finalHeight * panelAspect

                PreviewCanvasBox(
                    state = state,
                    callbacks = callbacks,
                    isAlignAdjustable = alignment.isAlignAdjustable,
                    isVerticalAxis = alignment.isVerticalAxis,
                    width = finalWidth,
                    height = finalHeight,
                    onOpenFullscreen = null
                )
            }

            if (alignment.isAlignAdjustable || alignment.isRotatable) {
                HorizontalDivider(thickness = 2.dp, color = EinkBlack)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(EinkWhite)
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (alignment.isAlignAdjustable) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            QuickAlignmentSection(
                                state = state,
                                callbacks = callbacks,
                                activeScaleMode = alignment.activeScaleMode,
                                isVerticalAxis = alignment.isVerticalAxis
                            )
                        }
                    }
                    if (alignment.isRotatable) {
                        FullscreenRotationSection(
                            rotationDegrees = state.rotationDegrees,
                            onRotateCover = callbacks.onRotateCover
                        )
                    }
                }
            }
        }
    }
}

private data class PreparedPreviewRender(
    val displayBitmap: ImageBitmap,
    val smartMarginSpec: SmartMarginSpec?,
    val blurredBackdrop: ImageBitmap?
)

private fun PreparedPreviewBitmaps.toPreparedPreviewRender(): PreparedPreviewRender =
    PreparedPreviewRender(
        displayBitmap = displayBitmap.asImageBitmap(),
        smartMarginSpec = smartMarginSpec,
        blurredBackdrop = blurredBackdrop?.asImageBitmap()
    )

@Composable
private fun PreviewCanvasBox(
    state: BookCoverUiState,
    callbacks: BookCoverCallbacks,
    isAlignAdjustable: Boolean,
    isVerticalAxis: Boolean,
    width: Dp,
    height: Dp,
    onOpenFullscreen: (() -> Unit)?,
    showEmptyCopy: Boolean = true
) {
    val rendered = state.renderedResult
    val isEmptyPlaceholder = !state.isRenderingPreview && (rendered == null || rendered.accessDeniedPath != null)
    Box(
        modifier = Modifier
            .size(width = width, height = height)
            .testTag(UiTestTags.COVER_PREVIEW_CANVAS)
            .border(2.dp, EinkBlack, RectangleShape)
            .background(if (isEmptyPlaceholder) EinkSurfaceTint else EinkWhite),
        contentAlignment = Alignment.Center
    ) {
        when {
            (state.isRenderingPreview && (
                rendered == null ||
                    isFallbackFramingActive(state) != rendered.isFallback ||
                    isRenderedResultStaleForPrivacy(state)
                )) || isRenderedResultStaleForPrivacy(state) -> {
                Text(
                    text = stringResource(R.string.preview_rendering_canvas),
                    color = EinkBlack,
                    fontFamily = GoogleSansFlex,
                    fontWeight = FontWeight.Bold,
                    fontSize = BooxTextSizes.Caption,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(
                        horizontal = if (width < 160.dp) 8.dp else 16.dp,
                        vertical = 12.dp
                    )
                )
            }
            rendered != null && rendered.accessDeniedPath != null -> {
                if (showEmptyCopy) {
                    CenteredEmptyPreviewContent(
                        state = state,
                        panelAspect = panelAspectRatio(state),
                        canvasWidth = width,
                        canvasHeight = height
                    )
                } else {
                    EmptyPreviewDeviceWireframe(
                        panelAspect = panelAspectRatio(state),
                        compact = height < 220.dp
                    )
                }
            }
            rendered != null -> {
                val effectiveScaleMode = state.renderConfig.effectiveScaleMode(rendered.isFallback)
                val latestCropX by rememberUpdatedState(state.cropOffsetX)
                val latestCropY by rememberUpdatedState(state.cropOffsetY)
                val latestScaleMode by rememberUpdatedState(effectiveScaleMode)
                val latestRotationDegrees by rememberUpdatedState(state.rotationDegrees)
                val latestIsVerticalAxis by rememberUpdatedState(isVerticalAxis)
                val latestSrcWidth by rememberUpdatedState(rendered.originalWidth)
                val latestSrcHeight by rememberUpdatedState(rendered.originalHeight)
                val latestOnCropChange by rememberUpdatedState(callbacks.onCropOffsetChange)
                val latestOnCropCommit by rememberUpdatedState(callbacks.onCropOffsetCommit)
                var isDragging by remember(isAlignAdjustable) { mutableStateOf(false) }
                var localDragX by remember(isAlignAdjustable) { mutableFloatStateOf(state.cropOffsetX) }
                var localDragY by remember(isAlignAdjustable) { mutableFloatStateOf(state.cropOffsetY) }

                val dragModifier = Modifier.pointerInput(isAlignAdjustable) {
                    if (!isAlignAdjustable) return@pointerInput
                    var curX = latestCropX
                    var curY = latestCropY
                    detectDragGestures(
                        onDragStart = {
                            curX = latestCropX
                            curY = latestCropY
                            localDragX = curX
                            localDragY = curY
                            isDragging = true
                        },
                        onDragEnd = {
                            isDragging = false
                            latestOnCropChange(curX, curY)
                            latestOnCropCommit(curX, curY)
                        },
                        onDragCancel = {
                            isDragging = false
                            latestOnCropChange(curX, curY)
                            latestOnCropCommit(curX, curY)
                        }
                    ) { change, dragAmount ->
                        change.consume()
                        val dstW = size.width.toFloat().coerceAtLeast(1f)
                        val dstH = size.height.toFloat().coerceAtLeast(1f)
                        val boxPlacement = EinkCanvasRenderer.computeDestinationRect(
                            srcWidth = latestSrcWidth.coerceAtLeast(1),
                            srcHeight = latestSrcHeight.coerceAtLeast(1),
                            dstWidth = dstW.roundToInt(),
                            dstHeight = dstH.roundToInt(),
                            scaleMode = latestScaleMode,
                            rotationDegrees = latestRotationDegrees
                        )
                        if (latestIsVerticalAxis) {
                            val slackY = dstH - boxPlacement.height
                            val denomY = if (slackY >= 0f) maxOf(slackY, 24f) else minOf(slackY, -24f)
                            curY = (curY + dragAmount.y / denomY).coerceIn(0f, 1f)
                        } else {
                            val slackX = dstW - boxPlacement.width
                            val denomX = if (slackX >= 0f) maxOf(slackX, 24f) else minOf(slackX, -24f)
                            curX = (curX + dragAmount.x / denomX).coerceIn(0f, 1f)
                        }
                        localDragX = curX
                        localDragY = curY
                    }
                }

                val sourcePreview = rendered.sourcePreviewBitmap
                val effectiveMarginColor = state.renderConfig.effectiveMarginColor(rendered.isFallback)
                val isLockedOutOverlay = state.isCoverArtLockedOut && !rendered.isFallback
                if (sourcePreview != null) {
                    val applyEnhancement = state.renderConfig.einkEnhancementEnabled && !rendered.isFallback
                    val isColorEink = state.profile.isColorEink
                    val needsPrepare = applyEnhancement || effectiveMarginColor == MarginColor.AUTO
                    val (previewCanvasW, previewCanvasH) = resolvePreviewCanvasDimensions(state)
                    val normalizedRotForMargin = EinkCanvasRenderer.normalizeRotationDegrees(state.rotationDegrees)
                    val previewPlacement = EinkCanvasRenderer.computeDestinationRect(
                        srcWidth = sourcePreview.width,
                        srcHeight = sourcePreview.height,
                        dstWidth = previewCanvasW,
                        dstHeight = previewCanvasH,
                        scaleMode = effectiveScaleMode,
                        rotationDegrees = normalizedRotForMargin
                    )
                    val samplingEdges = EinkImageOptimizer.resolveTouchingSourceEdges(
                        placement = previewPlacement,
                        canvasWidth = previewCanvasW,
                        canvasHeight = previewCanvasH,
                        scaleMode = effectiveScaleMode,
                        rotationDegrees = normalizedRotForMargin
                    )
                    val sourceImageBitmap = remember(sourcePreview) {
                        sourcePreview.asImageBitmap()
                    }
                    var lockedBlurredImage by remember(sourcePreview, isLockedOutOverlay) {
                        mutableStateOf<ImageBitmap?>(null)
                    }
                    LaunchedEffect(sourcePreview, isLockedOutOverlay) {
                        if (isLockedOutOverlay && !sourcePreview.isRecycled) {
                            lockedBlurredImage = withContext(Dispatchers.Default) {
                                EinkImageOptimizer.renderLockedPreviewBlurBitmap(sourcePreview).asImageBitmap()
                            }
                        } else {
                            lockedBlurredImage = null
                        }
                    }
                    val lastAutoMarginForSource = remember(sourcePreview) {
                        arrayOfNulls<Pair<SmartMarginSpec?, ImageBitmap?>>(1)
                    }
                    val cachedBitmaps = if (needsPrepare) {
                        PreviewRenderCache.peek(
                            sourceBitmap = sourcePreview,
                            isColorEink = isColorEink,
                            applyEnhancement = applyEnhancement,
                            marginColor = effectiveMarginColor,
                            scaleMode = effectiveScaleMode,
                            samplingEdges = samplingEdges
                        )
                    } else {
                        null
                    }
                    val preparedPreview: PreparedPreviewRender = if (!needsPrepare) {
                        remember(sourceImageBitmap) {
                            PreparedPreviewRender(
                                displayBitmap = sourceImageBitmap,
                                smartMarginSpec = null,
                                blurredBackdrop = null
                            )
                        }
                    } else if (cachedBitmaps != null) {
                        remember(cachedBitmaps) {
                            cachedBitmaps.toPreparedPreviewRender().also { prepared ->
                                if (effectiveMarginColor == MarginColor.AUTO) {
                                    lastAutoMarginForSource[0] = prepared.smartMarginSpec to prepared.blurredBackdrop
                                }
                            }
                        }
                    } else {
                        val stage1Bitmap = remember(sourcePreview, isColorEink, applyEnhancement) {
                            PreviewRenderCache.peekStage1Display(
                                sourceBitmap = sourcePreview,
                                isColorEink = isColorEink,
                                applyEnhancement = applyEnhancement
                            )
                        }
                        val fallbackMargin = if (effectiveMarginColor == MarginColor.AUTO) {
                            lastAutoMarginForSource[0]
                        } else {
                            null
                        }
                        val initialPrepared = remember(sourceImageBitmap, stage1Bitmap, fallbackMargin) {
                            PreparedPreviewRender(
                                displayBitmap = stage1Bitmap?.asImageBitmap() ?: sourceImageBitmap,
                                smartMarginSpec = fallbackMargin?.first,
                                blurredBackdrop = fallbackMargin?.second
                            )
                        }
                        var asyncPrepared by remember(
                            sourcePreview,
                            isColorEink,
                            applyEnhancement,
                            effectiveMarginColor,
                            effectiveScaleMode,
                            samplingEdges
                        ) {
                            mutableStateOf<PreparedPreviewRender?>(null)
                        }
                        LaunchedEffect(
                            sourcePreview,
                            isColorEink,
                            applyEnhancement,
                            effectiveMarginColor,
                            effectiveScaleMode,
                            samplingEdges
                        ) {
                            val prepared = withContext(Dispatchers.Default) {
                                PreviewRenderCache.getOrPrepare(
                                    sourceBitmap = sourcePreview,
                                    isColorEink = isColorEink,
                                    applyEnhancement = applyEnhancement,
                                    marginColor = effectiveMarginColor,
                                    scaleMode = effectiveScaleMode,
                                    samplingEdges = samplingEdges
                                ).toPreparedPreviewRender()
                            }
                            if (effectiveMarginColor == MarginColor.AUTO) {
                                lastAutoMarginForSource[0] = prepared.smartMarginSpec to prepared.blurredBackdrop
                            }
                            asyncPrepared = prepared
                        }
                        asyncPrepared ?: initialPrepared
                    }
                    val previewContentDesc = stringResource(R.string.preview_image_cd)
                    val resolvedMarginBgArgb = when (effectiveMarginColor) {
                        MarginColor.WHITE -> android.graphics.Color.WHITE
                        MarginColor.BLACK -> android.graphics.Color.BLACK
                        MarginColor.AUTO -> when (val spec = preparedPreview.smartMarginSpec) {
                            is SmartMarginSpec.SolidColor -> spec.argb
                            is SmartMarginSpec.BlurredBackdrop -> spec.fallbackArgb
                            null -> android.graphics.Color.WHITE
                        }
                    }
                    val canvasBgColor = Color(resolvedMarginBgArgb)
                    Canvas(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(canvasBgColor)
                            .clipToBounds()
                            .semantics { contentDescription = previewContentDesc }
                            .then(dragModifier)
                    ) {
                        val drawCropX = if (isDragging) localDragX else state.cropOffsetX
                        val drawCropY = if (isDragging) localDragY else state.cropOffsetY
                        val normalizedRot = EinkCanvasRenderer.normalizeRotationDegrees(state.rotationDegrees)
                        val displayImage = preparedPreview.displayBitmap
                        val smartSpec = preparedPreview.smartMarginSpec
                        val blurredBackdrop = preparedPreview.blurredBackdrop

                        if (smartSpec is SmartMarginSpec.BlurredBackdrop && blurredBackdrop != null) {
                            val backdropPlacement = EinkCanvasRenderer.computeDestinationRect(
                                srcWidth = blurredBackdrop.width,
                                srcHeight = blurredBackdrop.height,
                                dstWidth = size.width.roundToInt().coerceAtLeast(1),
                                dstHeight = size.height.roundToInt().coerceAtLeast(1),
                                scaleMode = ScaleMode.CENTER_CROP,
                                cropOffsetX = 0.5f,
                                cropOffsetY = 0.5f,
                                rotationDegrees = normalizedRot
                            )
                            if (normalizedRot == 0) {
                                drawImage(
                                    image = blurredBackdrop,
                                    dstOffset = IntOffset(
                                        backdropPlacement.left.roundToInt(),
                                        backdropPlacement.top.roundToInt()
                                    ),
                                    dstSize = IntSize(
                                        backdropPlacement.width.roundToInt().coerceAtLeast(1),
                                        backdropPlacement.height.roundToInt().coerceAtLeast(1)
                                    ),
                                    filterQuality = FilterQuality.Low
                                )
                            } else {
                                val bcx = (backdropPlacement.left + backdropPlacement.right) / 2f
                                val bcy = (backdropPlacement.top + backdropPlacement.bottom) / 2f
                                val isSideways = normalizedRot == 90 || normalizedRot == 270
                                val bPreW = if (isSideways) backdropPlacement.height else backdropPlacement.width
                                val bPreH = if (isSideways) backdropPlacement.width else backdropPlacement.height
                                withTransform({
                                    rotate(degrees = normalizedRot.toFloat(), pivot = Offset(bcx, bcy))
                                }) {
                                    drawImage(
                                        image = blurredBackdrop,
                                        dstOffset = IntOffset(
                                            (bcx - bPreW / 2f).roundToInt(),
                                            (bcy - bPreH / 2f).roundToInt()
                                        ),
                                        dstSize = IntSize(
                                            bPreW.roundToInt().coerceAtLeast(1),
                                            bPreH.roundToInt().coerceAtLeast(1)
                                        ),
                                        filterQuality = FilterQuality.Low
                                    )
                                }
                            }
                            drawRect(color = Color(smartSpec.scrimArgb), size = size)
                        }

                        val placement = EinkCanvasRenderer.computeDestinationRect(
                            srcWidth = displayImage.width,
                            srcHeight = displayImage.height,
                            dstWidth = size.width.roundToInt().coerceAtLeast(1),
                            dstHeight = size.height.roundToInt().coerceAtLeast(1),
                            scaleMode = effectiveScaleMode,
                            cropOffsetX = drawCropX,
                            cropOffsetY = drawCropY,
                            rotationDegrees = normalizedRot
                        )
                        val imageToDraw = if (isLockedOutOverlay && lockedBlurredImage != null) {
                            lockedBlurredImage!!
                        } else {
                            displayImage
                        }
                        if (normalizedRot == 0) {
                            drawImage(
                                image = imageToDraw,
                                dstOffset = IntOffset(
                                    placement.left.roundToInt(),
                                    placement.top.roundToInt()
                                ),
                                dstSize = IntSize(
                                    placement.width.roundToInt().coerceAtLeast(1),
                                    placement.height.roundToInt().coerceAtLeast(1)
                                ),
                                filterQuality = FilterQuality.Medium
                            )
                        } else {
                            val cx = (placement.left + placement.right) / 2f
                            val cy = (placement.top + placement.bottom) / 2f
                            val isSideways = normalizedRot == 90 || normalizedRot == 270
                            val preW = if (isSideways) placement.height else placement.width
                            val preH = if (isSideways) placement.width else placement.height
                            withTransform({
                                rotate(degrees = normalizedRot.toFloat(), pivot = Offset(cx, cy))
                            }) {
                                drawImage(
                                    image = imageToDraw,
                                    dstOffset = IntOffset(
                                        (cx - preW / 2f).roundToInt(),
                                        (cy - preH / 2f).roundToInt()
                                    ),
                                    dstSize = IntSize(
                                        preW.roundToInt().coerceAtLeast(1),
                                        preH.roundToInt().coerceAtLeast(1)
                                    ),
                                    filterQuality = FilterQuality.Medium
                                )
                            }
                        }

                        if (smartSpec is SmartMarginSpec.BlurredBackdrop && effectiveScaleMode == ScaleMode.FIT_CENTER) {
                            val hairlinePx = 2f
                            val half = hairlinePx / 2f
                            val hairlineColor = Color(smartSpec.hairlineArgb)
                            if (placement.left > 1f) {
                                drawLine(
                                    color = hairlineColor,
                                    start = Offset(placement.left - half, placement.top),
                                    end = Offset(placement.left - half, placement.bottom),
                                    strokeWidth = hairlinePx
                                )
                            }
                            if (placement.right < size.width - 1f) {
                                drawLine(
                                    color = hairlineColor,
                                    start = Offset(placement.right + half, placement.top),
                                    end = Offset(placement.right + half, placement.bottom),
                                    strokeWidth = hairlinePx
                                )
                            }
                            if (placement.top > 1f) {
                                drawLine(
                                    color = hairlineColor,
                                    start = Offset(placement.left, placement.top - half),
                                    end = Offset(placement.right, placement.top - half),
                                    strokeWidth = hairlinePx
                                )
                            }
                            if (placement.bottom < size.height - 1f) {
                                drawLine(
                                    color = hairlineColor,
                                    start = Offset(placement.left, placement.bottom + half),
                                    end = Offset(placement.right, placement.bottom + half),
                                    strokeWidth = hairlinePx
                                )
                            }
                        }

                        if (effectiveScaleMode == ScaleMode.FRAMED) {
                            val unit = minOf(size.width, size.height)
                            val strokePx = (unit * 0.003f).coerceAtLeast(2.dp.toPx())
                            val offset = strokePx * 1.5f
                            val frameColor = Color(EinkImageOptimizer.contrastStrokeColor(resolvedMarginBgArgb))
                            drawRect(
                                color = frameColor,
                                topLeft = Offset(
                                    placement.left - offset,
                                    placement.top - offset
                                ),
                                size = Size(
                                    placement.width + offset * 2f,
                                    placement.height + offset * 2f
                                ),
                                style = Stroke(width = strokePx)
                            )
                        }
                    }
                } else {
                    val previewImageBitmap = remember(rendered.previewBitmap) {
                        rendered.previewBitmap.asImageBitmap()
                    }
                    var lockedBlurredPreview by remember(rendered.previewBitmap, isLockedOutOverlay) {
                        mutableStateOf<ImageBitmap?>(null)
                    }
                    LaunchedEffect(rendered.previewBitmap, isLockedOutOverlay) {
                        if (isLockedOutOverlay && !rendered.previewBitmap.isRecycled) {
                            lockedBlurredPreview = withContext(Dispatchers.Default) {
                                EinkImageOptimizer.renderLockedPreviewBlurBitmap(rendered.previewBitmap).asImageBitmap()
                            }
                        } else {
                            lockedBlurredPreview = null
                        }
                    }
                    Image(
                        bitmap = if (isLockedOutOverlay && lockedBlurredPreview != null) {
                            lockedBlurredPreview!!
                        } else {
                            previewImageBitmap
                        },
                        contentDescription = stringResource(R.string.preview_image_cd),
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxSize()
                            .then(dragModifier)
                    )
                }
            }
            else -> {
                if (showEmptyCopy) {
                    CenteredEmptyPreviewContent(
                        state = state,
                        panelAspect = panelAspectRatio(state),
                        canvasWidth = width,
                        canvasHeight = height
                    )
                } else {
                    EmptyPreviewDeviceWireframe(
                        panelAspect = panelAspectRatio(state),
                        compact = height < 220.dp
                    )
                }
            }
        }

        val typoInsets = if (rendered?.sourceFormat == "TYPOGRAPHIC_COVER") {
            EinkCanvasRenderer.typographicOwnerInfoInsets(state.renderConfig.typographicStyle)
        } else {
            null
        }
        val frameInsetFraction = when (rendered?.sourceFormat) {
            "PRIVACY_STANDBY" -> EinkCanvasRenderer.FLYLEAF_INNER_MARGIN_FRACTION
            "TYPOGRAPHIC_COVER" -> typoInsets?.frameInsetFraction ?: EinkCanvasRenderer.TYPOGRAPHIC_INNER_MARGIN_FRACTION
            else -> 0f
        }
        val safeLeftInsetFraction = typoInsets?.safeLeftInsetFraction ?: 0f
        val horizontalInsetFraction = typoInsets?.horizontalInsetFraction ?: 0f
        val preferStartAlign = typoInsets?.preferStartAlign ?: false

        val activeBookProgress = (state.bookResult as? BookQueryResult.Success)?.book?.readingProgress
        val showProgressOverlay = state.renderConfig.showProgressOverlay &&
            !state.isEffectivePrivacyCoverActive &&
            activeBookProgress != null
        val activeProgressPos = state.renderConfig.effectiveProgressPosition()
        var measuredProgressBounds by remember(
            showProgressOverlay,
            state.renderConfig.progressOverlayStyle,
            activeProgressPos,
            state.renderConfig.progressFormat,
            safeLeftInsetFraction,
            width,
            height
        ) {
            mutableStateOf<PlacementRect?>(null)
        }
        val canShowOverlays = rendered != null &&
            rendered.accessDeniedPath == null &&
            !state.isCoverArtLockedOut
        val (virtualCanvasW, virtualCanvasH) = resolvePreviewCanvasDimensions(state)
        if (canShowOverlays && showProgressOverlay) {
            ReadingProgressPreviewOverlay(
                progress = activeBookProgress,
                style = state.renderConfig.progressOverlayStyle,
                format = state.renderConfig.progressFormat,
                position = activeProgressPos,
                virtualCanvasWidth = virtualCanvasW,
                virtualCanvasHeight = virtualCanvasH,
                safeLeftInsetFraction = safeLeftInsetFraction,
                modifier = Modifier.matchParentSize(),
                onOverlayBoundsChanged = { nextRect ->
                    val prev = measuredProgressBounds
                    val changed = prev == null || nextRect == null ||
                        abs(prev.left - nextRect.left) > 0.5f ||
                        abs(prev.top - nextRect.top) > 0.5f ||
                        abs(prev.right - nextRect.right) > 0.5f ||
                        abs(prev.bottom - nextRect.bottom) > 0.5f
                    if (changed) {
                        measuredProgressBounds = nextRect
                    }
                }
            )
        }

        if (canShowOverlays && state.renderConfig.hasOwnerInfo) {
            val ownerStyle = when (rendered.sourceFormat) {
                "PRIVACY_STANDBY", "TYPOGRAPHIC_COVER" -> OwnerInfoStyle.EDITORIAL_BORDERLESS
                else -> OwnerInfoStyle.PILL
            }
            OwnerInfoPreviewOverlay(
                text = state.renderConfig.ownerInfoText,
                position = state.renderConfig.ownerInfoPosition,
                style = ownerStyle,
                isDarkBackground = state.renderConfig.effectiveTypographicMarginColor() == MarginColor.BLACK,
                frameInsetFraction = frameInsetFraction,
                safeLeftInsetFraction = safeLeftInsetFraction,
                horizontalInsetFraction = horizontalInsetFraction,
                preferStartAlign = preferStartAlign,
                virtualCanvasWidth = virtualCanvasW,
                virtualCanvasHeight = virtualCanvasH,
                progress = if (showProgressOverlay) activeBookProgress else null,
                progressStyle = if (showProgressOverlay) state.renderConfig.progressOverlayStyle else null,
                progressFormat = state.renderConfig.progressFormat,
                progressPosition = if (showProgressOverlay) activeProgressPos else null,
                measuredProgressBoundsPx = if (showProgressOverlay) measuredProgressBounds else null,
                modifier = Modifier.matchParentSize()
            )
        }

        if (state.isCoverArtLockedOut && rendered != null && !rendered.isFallback && rendered.accessDeniedPath == null) {
            LockedCoverArtOverlay(
                canvasWidth = width,
                canvasHeight = height,
                isAppEnabled = state.isAppEnabled,
                onRestoreCover = callbacks.onRestoreBookCover,
                modifier = Modifier.matchParentSize()
            )
        }

        if (onOpenFullscreen != null && !state.isCoverArtLockedOut) {
            val baseBottomOffset = when {
                showProgressOverlay &&
                        state.renderConfig.progressOverlayStyle == ProgressOverlayStyle.FOOTER &&
                        activeProgressPos == ProgressOverlayPosition.BOTTOM -> 48.dp
                showProgressOverlay &&
                        state.renderConfig.progressOverlayStyle == ProgressOverlayStyle.CORNER_PILL &&
                        activeProgressPos == ProgressOverlayPosition.BOTTOM_LEFT -> 58.dp
                showProgressOverlay &&
                        state.renderConfig.progressOverlayStyle == ProgressOverlayStyle.EDGE_BAR &&
                        activeProgressPos == ProgressOverlayPosition.BOTTOM -> 18.dp
                else -> 10.dp
            }
            val bottomOffset = if (
                canShowOverlays &&
                state.renderConfig.hasOwnerInfo &&
                state.renderConfig.ownerInfoPosition == OwnerInfoPosition.BOTTOM
            ) {
                when {
                    showProgressOverlay &&
                        state.renderConfig.progressOverlayStyle == ProgressOverlayStyle.FOOTER &&
                        activeProgressPos == ProgressOverlayPosition.BOTTOM -> baseBottomOffset + 32.dp
                    showProgressOverlay &&
                        state.renderConfig.progressOverlayStyle == ProgressOverlayStyle.CORNER_PILL &&
                        activeProgressPos == ProgressOverlayPosition.BOTTOM_LEFT -> baseBottomOffset
                    else -> maxOf(baseBottomOffset, 50.dp)
                }
            } else {
                baseBottomOffset
            }
            val startOffset = if (
                showProgressOverlay &&
                state.renderConfig.progressOverlayStyle == ProgressOverlayStyle.EDGE_BAR &&
                activeProgressPos == ProgressOverlayPosition.LEFT
            ) {
                18.dp
            } else {
                10.dp
            }
            val showRotateAction = isCoverRotatable(state)
            PreviewQuickActionRail(
                showRotateAction = showRotateAction,
                onRotateRight = { callbacks.onRotateCover(90) },
                onOpenFullscreen = onOpenFullscreen,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = startOffset, bottom = bottomOffset)
            )
        }
    }
}

@Composable
private fun LockedCoverArtOverlay(
    canvasWidth: Dp,
    canvasHeight: Dp,
    isAppEnabled: Boolean,
    onRestoreCover: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isTightFrame = canvasWidth < 195.dp || canvasHeight < 220.dp
    val isUltraTightFrame = canvasWidth < 155.dp || canvasHeight < 180.dp
    val outerPad = if (isUltraTightFrame) 5.dp else if (isTightFrame) 6.dp else 12.dp
    val cardHPad = if (isUltraTightFrame) 8.dp else if (isTightFrame) 10.dp else 14.dp
    val cardVPad = if (isUltraTightFrame) 7.dp else if (isTightFrame) 9.dp else 14.dp
    val lockSize = if (isUltraTightFrame) 14.dp else if (isTightFrame) 16.dp else 18.dp
    val shadowOffset = if (isUltraTightFrame) 2.dp else 3.dp
    val maxCardWidth = (canvasWidth - outerPad * 2).coerceIn(108.dp, 236.dp)
    val density = LocalDensity.current

    val titleText = stringResource(R.string.preview_locked_fallback_title)
    val descText = stringResource(R.string.preview_locked_fallback_desc)
    val ctaText = stringResource(R.string.preview_locked_restore_cta)
    val ctaMaxWidthPx = with(density) {
        (maxCardWidth - cardHPad * 2 - 4.dp - 12.dp).toPx().toInt().coerceAtLeast(0)
    }
    val ctaFontSize = rememberFittingFontSize(
        texts = listOf(ctaText),
        maxWidthPx = ctaMaxWidthPx,
        baseStyle = TextStyle(
            fontFamily = GoogleSansFlex,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.3.sp
        ),
        maxFontSize = if (isUltraTightFrame) 10.5.sp else if (isTightFrame) 11.5.sp else BooxTextSizes.Control,
        minFontSize = 9.sp
    )
    val titleFontSize = if (isUltraTightFrame) 11.sp else if (isTightFrame) 12.sp else 13.5.sp
    val descFontSize = if (isUltraTightFrame) 10.sp else if (isTightFrame) 11.sp else 12.sp

    Box(
        modifier = modifier
            .background(Color.White.copy(alpha = 0.10f))
            .padding(outerPad),
        contentAlignment = Alignment.Center
    ) {
        BrutalistShadowBox(
            shadowOffset = shadowOffset,
            modifier = Modifier.widthIn(max = maxCardWidth)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(UiTestTags.COVER_LOCKED_OVERLAY)
                    .border(2.dp, EinkBlack, RectangleShape)
                    .background(EinkWhite)
                    .padding(horizontal = cardHPad, vertical = cardVPad),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(
                    if (isUltraTightFrame) 4.dp else if (isTightFrame) 5.dp else 7.dp
                )
            ) {
                Canvas(modifier = Modifier.size(lockSize)) {
                    val stroke = (size.width * 0.12f).coerceAtLeast(1.6.dp.toPx())
                    val shackleLeft = size.width * 0.25f
                    val shackleRight = size.width * 0.75f
                    val shackleTop = stroke / 2f
                    val bodyTop = size.height * 0.44f
                    val shackleRadius = (shackleRight - shackleLeft) / 2f
                    drawArc(
                        color = EinkBlack,
                        startAngle = 180f,
                        sweepAngle = 180f,
                        useCenter = false,
                        topLeft = Offset(shackleLeft, shackleTop),
                        size = Size(shackleRadius * 2f, shackleRadius * 2f),
                        style = Stroke(width = stroke)
                    )
                    drawLine(
                        color = EinkBlack,
                        start = Offset(shackleLeft, shackleTop + shackleRadius),
                        end = Offset(shackleLeft, bodyTop),
                        strokeWidth = stroke
                    )
                    drawLine(
                        color = EinkBlack,
                        start = Offset(shackleRight, shackleTop + shackleRadius),
                        end = Offset(shackleRight, bodyTop),
                        strokeWidth = stroke
                    )
                    drawRect(
                        color = EinkBlack,
                        topLeft = Offset(size.width * 0.12f, bodyTop),
                        size = Size(size.width * 0.76f, size.height - bodyTop)
                    )
                    drawCircle(
                        color = EinkWhite,
                        radius = size.width * 0.08f,
                        center = Offset(size.width * 0.5f, bodyTop + (size.height - bodyTop) * 0.48f)
                    )
                }

                Text(
                    text = titleText,
                    color = EinkBlack,
                    fontFamily = GoogleSansFlex,
                    fontWeight = FontWeight.Bold,
                    fontSize = titleFontSize,
                    lineHeight = titleFontSize * 1.15f,
                    letterSpacing = 0.4.sp,
                    textAlign = TextAlign.Center,
                    maxLines = 2
                )

                Text(
                    text = descText,
                    color = EinkDarkGray,
                    fontFamily = GoogleSansFlex,
                    fontSize = descFontSize,
                    lineHeight = descFontSize * 1.18f,
                    textAlign = TextAlign.Center,
                    maxLines = 3
                )

                Spacer(modifier = Modifier.height(if (isUltraTightFrame) 1.dp else 2.dp))

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(
                            minHeight = if (isUltraTightFrame) 30.dp else if (isTightFrame) 34.dp else 38.dp
                        )
                        .alpha(if (isAppEnabled) 1f else 0.45f)
                        .testTag(UiTestTags.COVER_LOCKED_RESTORE_CTA)
                        .background(EinkBlack, RectangleShape)
                        .clickable(role = Role.Button, onClick = onRestoreCover)
                        .padding(
                            horizontal = 6.dp,
                            vertical = if (isUltraTightFrame) 5.dp else 7.dp
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = ctaText,
                        color = EinkWhite,
                        fontFamily = GoogleSansFlex,
                        fontWeight = FontWeight.Bold,
                        fontSize = ctaFontSize,
                        letterSpacing = 0.3.sp,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun resolveEmptyPreviewCopy(state: BookCoverUiState): Pair<String, String> {
    val needsPermission = !state.hasPermission || state.renderedResult?.accessDeniedPath != null
    val singleReaderName = remember(state.readerSourceStatuses) {
        resolveSingleEnabledReaderName(state.readerSourceStatuses)
    }
    val titleText = stringResource(
        if (needsPermission) R.string.preview_empty_permission_title else R.string.preview_empty_no_book_title
    )
    val bodyText = when {
        needsPermission -> stringResource(R.string.preview_empty_permission_body)
        singleReaderName != null -> stringResource(R.string.preview_empty_no_book_body_reader, singleReaderName)
        else -> stringResource(R.string.preview_empty_no_book_body)
    }
    return titleText to bodyText
}

@Composable
private fun CenteredEmptyPreviewContent(
    state: BookCoverUiState,
    panelAspect: Float,
    canvasWidth: Dp,
    canvasHeight: Dp
) {
    val (titleText, bodyText) = resolveEmptyPreviewCopy(state)
    val isCompact = canvasHeight < 290.dp || canvasWidth < 200.dp
    val showWireframe = canvasHeight >= 165.dp
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(
                horizontal = if (isCompact) 12.dp else 20.dp,
                vertical = if (isCompact) 10.dp else 16.dp
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(
            space = if (isCompact) 6.dp else 12.dp,
            alignment = Alignment.CenterVertically
        )
    ) {
        if (showWireframe) {
            EmptyPreviewDeviceWireframe(
                panelAspect = panelAspect,
                compact = isCompact
            )
        }
        Text(
            text = titleText,
            color = EinkBlack,
            fontFamily = GoogleSansFlex,
            fontWeight = FontWeight.Bold,
            fontSize = BooxTextSizes.Control,
            letterSpacing = 0.6.sp,
            textAlign = TextAlign.Center
        )
        Text(
            text = bodyText,
            color = EinkDarkGray,
            fontFamily = GoogleSansFlex,
            fontSize = if (isCompact) 13.sp else 14.sp,
            lineHeight = if (isCompact) 17.sp else 19.sp,
            textAlign = TextAlign.Center,
            maxLines = 4,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(max = 220.dp)
        )
    }
}

@Composable
private fun CompactEmptyPreviewCard(
    state: BookCoverUiState,
    panelAspect: Float
) {
    val (titleText, bodyText) = resolveEmptyPreviewCopy(state)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(UiTestTags.COVER_PREVIEW_CANVAS)
            .border(2.dp, EinkBlack, RectangleShape)
            .background(EinkSurfaceTint)
            .padding(horizontal = 14.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        EmptyPreviewDeviceWireframe(panelAspect = panelAspect)

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = titleText,
                color = EinkBlack,
                fontFamily = GoogleSansFlex,
                fontWeight = FontWeight.Bold,
                fontSize = BooxTextSizes.Control,
                letterSpacing = 0.5.sp
            )
            Text(
                text = bodyText,
                color = EinkDarkGray,
                fontFamily = GoogleSansFlex,
                fontSize = 14.sp,
                lineHeight = 19.sp
            )
        }
    }
}

@Composable
private fun EmptyPreviewDeviceWireframe(
    panelAspect: Float,
    compact: Boolean = false
) {
    val wireframeHeight = when {
        compact -> 52.dp
        panelAspect > 1f -> 58.dp
        else -> 78.dp
    }
    val wireframeWidth = (wireframeHeight * panelAspect).coerceIn(32.dp, 84.dp)

    Canvas(
        modifier = Modifier
            .size(width = wireframeWidth, height = wireframeHeight)
            .border(2.dp, EinkBlack, RectangleShape)
            .background(EinkWhite)
    ) {
        val innerPadX = size.width * 0.16f
        val innerPadY = size.height * 0.16f
        val innerW = (size.width - innerPadX * 2f).coerceAtLeast(8f)
        val innerH = (size.height - innerPadY * 2f).coerceAtLeast(10f)
        drawRect(
            color = EinkDarkGray,
            topLeft = Offset(innerPadX, innerPadY),
            size = Size(innerW, innerH),
            style = Stroke(width = 1.5.dp.toPx())
        )
        val lineStroke = 1.5.dp.toPx()
        val lineStart = innerPadX + innerW * 0.22f
        val line1End = innerPadX + innerW * 0.78f
        val line2End = innerPadX + innerW * 0.62f
        val line1Y = innerPadY + innerH * 0.34f
        val line2Y = innerPadY + innerH * 0.48f
        drawLine(
            color = EinkDarkGray,
            start = Offset(lineStart, line1Y),
            end = Offset(line1End, line1Y),
            strokeWidth = lineStroke
        )
        drawLine(
            color = EinkDarkGray,
            start = Offset(lineStart, line2Y),
            end = Offset(line2End, line2Y),
            strokeWidth = lineStroke
        )
    }
}

@Composable
private fun PreviewSideIconButton(
    iconRes: Int,
    contentDescription: String,
    testTag: String,
    buttonWidth: Dp,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    label: String? = null
) {
    BrutalistShadowBox(
        modifier = modifier,
        shadowOffset = 2.dp
    ) {
        if (label != null) {
            Column(
                modifier = Modifier
                    .width(buttonWidth)
                    .defaultMinSize(minHeight = 52.dp)
                    .border(2.dp, EinkBlack, RectangleShape)
                    .background(EinkWhite)
                    .clickable(role = Role.Button, onClick = onClick)
                    .testTag(testTag)
                    .padding(horizontal = 4.dp, vertical = 7.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically)
            ) {
                Icon(
                    painter = painterResource(id = iconRes),
                    contentDescription = contentDescription,
                    tint = EinkBlack,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = label,
                    color = EinkBlack,
                    fontFamily = GoogleSansFlex,
                    fontWeight = FontWeight.Bold,
                    fontSize = if (buttonWidth >= 86.dp) 11.5.sp else 10.sp,
                    letterSpacing = if (buttonWidth >= 86.dp) 0.3.sp else 0.1.sp,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
            }
        } else {
            Box(
                modifier = Modifier
                    .size(buttonWidth)
                    .border(2.dp, EinkBlack, RectangleShape)
                    .background(EinkWhite)
                    .clickable(role = Role.Button, onClick = onClick)
                    .testTag(testTag),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painter = painterResource(id = iconRes),
                    contentDescription = contentDescription,
                    tint = EinkBlack,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@Composable
private fun PreviewQuickActionRail(
    showRotateAction: Boolean,
    onRotateRight: () -> Unit,
    onOpenFullscreen: () -> Unit,
    modifier: Modifier = Modifier
) {
    BrutalistShadowBox(
        modifier = modifier,
        shadowOffset = 2.dp
    ) {
        Column(
            modifier = Modifier
                .border(2.dp, EinkBlack, RectangleShape)
                .background(EinkWhite)
        ) {
            if (showRotateAction) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clickable(role = Role.Button, onClick = onRotateRight)
                        .testTag(UiTestTags.COVER_ROTATE_RIGHT),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_rotate_right),
                        contentDescription = stringResource(R.string.preview_rotate_right_cd),
                        tint = EinkBlack,
                        modifier = Modifier.size(22.dp)
                    )
                }
                HorizontalDivider(
                    modifier = Modifier.width(40.dp),
                    thickness = 2.dp,
                    color = EinkBlack
                )
            }
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clickable(role = Role.Button, onClick = onOpenFullscreen)
                    .testTag(UiTestTags.COVER_FULLSCREEN_TRIGGER),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painter = painterResource(id = R.drawable.ic_fullscreen),
                    contentDescription = stringResource(R.string.preview_fullscreen_cd),
                    tint = EinkBlack,
                    modifier = Modifier.size(22.dp)
                )
            }
        }
    }
}

@Suppress("UnusedBoxWithConstraintsScope")
@Composable
private fun QuickAlignmentSection(
    state: BookCoverUiState,
    callbacks: BookCoverCallbacks,
    activeScaleMode: ScaleMode,
    isVerticalAxis: Boolean
) {
    val activeVal = if (isVerticalAxis) state.cropOffsetY else state.cropOffsetX
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = stringResource(
                if (activeScaleMode == ScaleMode.CENTER_CROP) {
                    R.string.preview_quick_crop_alignment
                } else {
                    R.string.preview_quick_alignment
                }
            ),
            color = EinkBlack,
            fontFamily = GoogleSansFlex,
            fontWeight = FontWeight.Bold,
            fontSize = BooxTextSizes.Caption,
            letterSpacing = 0.5.sp
        )
        Row(
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                painter = painterResource(
                    id = if (isVerticalAxis) R.drawable.ic_drag_vertical else R.drawable.ic_drag_horizontal
                ),
                contentDescription = null,
                tint = EinkBlack,
                modifier = Modifier.size(14.dp)
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = stringResource(
                    if (isVerticalAxis) R.string.preview_drag_vertical else R.string.preview_drag_horizontal
                ),
                color = EinkBlack,
                fontFamily = GoogleSansFlex,
                fontWeight = FontWeight.Bold,
                fontSize = BooxTextSizes.Caption,
                letterSpacing = 0.3.sp,
                maxLines = 1
            )
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val isVeryNarrow = maxWidth < 390.dp
        val firstLabel = stringResource(
            when {
                isVerticalAxis && isVeryNarrow -> R.string.preview_align_top_short
                isVerticalAxis -> R.string.preview_align_top
                isVeryNarrow -> R.string.preview_align_left_short
                else -> R.string.preview_align_left
            }
        )
        val lastLabel = stringResource(
            when {
                isVerticalAxis && isVeryNarrow -> R.string.preview_align_bottom_short
                isVerticalAxis -> R.string.preview_align_bottom
                isVeryNarrow -> R.string.preview_align_right_short
                else -> R.string.preview_align_right
            }
        )

        BrutalistConnectedTrack(modifier = Modifier.fillMaxWidth()) {
            BrutalistSegmentItem(
                text = firstLabel,
                iconRes = if (isVerticalAxis) R.drawable.ic_align_top else R.drawable.ic_align_left,
                isSelected = activeVal <= 0.05f,
                onClick = {
                    val nextX = if (isVerticalAxis) state.cropOffsetX else 0f
                    val nextY = if (isVerticalAxis) 0f else state.cropOffsetY
                    callbacks.onCropOffsetChange(nextX, nextY)
                    callbacks.onCropOffsetCommit(nextX, nextY)
                },
                modifier = Modifier.weight(1f)
            )
            BrutalistTrackDivider()
            BrutalistSegmentItem(
                text = stringResource(R.string.preview_align_center),
                iconRes = if (isVerticalAxis) R.drawable.ic_align_center else R.drawable.ic_align_center_horizontal,
                isSelected = activeVal in 0.45f..0.55f,
                onClick = {
                    callbacks.onCropOffsetChange(0.5f, 0.5f)
                    callbacks.onCropOffsetCommit(0.5f, 0.5f)
                },
                modifier = Modifier.weight(1f)
            )
            BrutalistTrackDivider()
            BrutalistSegmentItem(
                text = lastLabel,
                iconRes = if (isVerticalAxis) R.drawable.ic_align_bottom else R.drawable.ic_align_right,
                isSelected = activeVal >= 0.95f,
                onClick = {
                    val nextX = if (isVerticalAxis) state.cropOffsetX else 1f
                    val nextY = if (isVerticalAxis) 1f else state.cropOffsetY
                    callbacks.onCropOffsetChange(nextX, nextY)
                    callbacks.onCropOffsetCommit(nextX, nextY)
                },
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun FullscreenRotationSection(
    rotationDegrees: Int,
    onRotateCover: (Int) -> Unit
) {
    val normalized = EinkCanvasRenderer.normalizeRotationDegrees(rotationDegrees)
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(R.string.preview_rotation_label),
                color = EinkBlack,
                fontFamily = GoogleSansFlex,
                fontWeight = FontWeight.Bold,
                fontSize = BooxTextSizes.Caption,
                letterSpacing = 0.5.sp
            )
            Text(
                text = stringResource(R.string.preview_rotation_degrees, normalized),
                color = EinkBlack,
                fontFamily = GoogleSansFlex,
                fontWeight = FontWeight.Bold,
                fontSize = BooxTextSizes.Caption,
                letterSpacing = 0.3.sp
            )
        }
        BrutalistConnectedTrack(modifier = Modifier.fillMaxWidth()) {
            BrutalistSegmentItem(
                text = stringResource(R.string.preview_rotate_left),
                iconRes = R.drawable.ic_rotate_left,
                isSelected = false,
                onClick = { onRotateCover(-90) },
                modifier = Modifier
                    .weight(1f)
                    .testTag(UiTestTags.FULLSCREEN_ROTATE_LEFT)
            )
            BrutalistTrackDivider()
            BrutalistSegmentItem(
                text = stringResource(R.string.preview_rotate_right),
                iconRes = R.drawable.ic_rotate_right,
                isSelected = false,
                onClick = { onRotateCover(90) },
                modifier = Modifier
                    .weight(1f)
                    .testTag(UiTestTags.FULLSCREEN_ROTATE_RIGHT)
            )
        }
    }
}

@Composable
private fun CanvasPreviewHeaderTitle(
    compact: Boolean = false,
    fontSize: TextUnit? = null,
    letterSpacing: TextUnit = 0.8.sp
) {
    Text(
        text = stringResource(R.string.preview_header_title),
        color = EinkBlack,
        fontFamily = GoogleSansFlex,
        fontWeight = FontWeight.Bold,
        fontSize = fontSize ?: if (compact) BooxTextSizes.Control else BooxTextSizes.CoverCardHeader,
        letterSpacing = letterSpacing,
        maxLines = 1
    )
}

@Composable
private fun PrivacyCoverStatusPill(
    modifier: Modifier = Modifier,
    compact: Boolean = false
) {
    Box(
        modifier = modifier
            .border(2.dp, EinkBlack, RectangleShape)
            .background(EinkBlack, RectangleShape)
            .padding(
                horizontal = if (compact) 8.dp else 10.dp,
                vertical = if (compact) 5.dp else 9.dp
            ),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = stringResource(R.string.preview_chip_privacy),
            color = EinkWhite,
            fontFamily = GoogleSansFlex,
            fontWeight = FontWeight.Bold,
            fontSize = BooxTextSizes.Caption,
            letterSpacing = 0.4.sp,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun PreviewSourceChips(
    showingFallback: Boolean,
    illustrationAvailable: Boolean,
    onToggleFallbackPreview: (Boolean) -> Unit,
    equalWidth: Boolean,
    modifier: Modifier = Modifier,
    leftWeight: Float = 1f,
    rightWeight: Float = 1f,
    compact: Boolean = false,
    tightVertical: Boolean = false,
    horizontalPadding: Dp? = null,
    verticalPadding: Dp? = null,
    fontSize: TextUnit = BooxTextSizes.Caption,
    letterSpacing: TextUnit? = null
) {
    BrutalistConnectedTrack(modifier = modifier) {
        val leftModifier = if (equalWidth) Modifier.weight(leftWeight) else Modifier
        val rightModifier = if (equalWidth) Modifier.weight(rightWeight) else Modifier
        PreviewSourceChip(
            label = stringResource(
                if (illustrationAvailable) R.string.preview_chip_illustration else R.string.preview_chip_no_cover
            ),
            isSelected = !showingFallback && illustrationAvailable,
            enabled = illustrationAvailable,
            compact = compact,
            tightVertical = tightVertical,
            horizontalPadding = horizontalPadding,
            verticalPadding = verticalPadding,
            fontSize = fontSize,
            letterSpacing = letterSpacing,
            onClick = { onToggleFallbackPreview(false) },
            modifier = leftModifier.testTag(UiTestTags.COVER_PREVIEW_CHIP_ART)
        )
        BrutalistTrackDivider()
        PreviewSourceChip(
            label = stringResource(R.string.preview_chip_fallback),
            isSelected = showingFallback,
            enabled = true,
            compact = compact,
            tightVertical = tightVertical,
            horizontalPadding = horizontalPadding,
            verticalPadding = verticalPadding,
            fontSize = fontSize,
            letterSpacing = letterSpacing,
            onClick = { onToggleFallbackPreview(true) },
            modifier = rightModifier.testTag(UiTestTags.COVER_PREVIEW_CHIP_FALLBACK)
        )
    }
}

@Composable
private fun StackedPreviewSourceChips(
    showingFallback: Boolean,
    illustrationAvailable: Boolean,
    onToggleFallbackPreview: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    rowHeight: Dp = 28.dp
) {
    Column(
        modifier = modifier
            .border(2.dp, EinkBlack, RectangleShape)
            .background(EinkWhite)
    ) {
        PreviewSourceChip(
            label = stringResource(
                if (illustrationAvailable) R.string.preview_chip_illustration else R.string.preview_chip_no_cover
            ),
            isSelected = !showingFallback && illustrationAvailable,
            enabled = illustrationAvailable,
            compact = true,
            onClick = { onToggleFallbackPreview(false) },
            modifier = Modifier
                .fillMaxWidth()
                .height(rowHeight)
        )
        HorizontalDivider(thickness = 1.5.dp, color = EinkBlack)
        PreviewSourceChip(
            label = stringResource(R.string.preview_chip_fallback),
            isSelected = showingFallback,
            enabled = true,
            compact = true,
            onClick = { onToggleFallbackPreview(true) },
            modifier = Modifier
                .fillMaxWidth()
                .height(rowHeight)
        )
    }
}

@Composable
private fun PreviewSourceChip(
    label: String,
    isSelected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    tightVertical: Boolean = false,
    horizontalPadding: Dp? = null,
    verticalPadding: Dp? = null,
    fontSize: TextUnit = BooxTextSizes.Caption,
    letterSpacing: TextUnit? = null
) {
    val bg = when {
        !enabled -> EinkLightGray
        isSelected -> EinkBlack
        else -> EinkWhite
    }
    val fg = when {
        !enabled -> EinkDarkGray
        isSelected -> EinkWhite
        else -> EinkBlack
    }
    Box(
        modifier = modifier
            .fillMaxHeight()
            .background(bg)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(
                horizontal = horizontalPadding ?: if (compact) 3.dp else 10.dp,
                vertical = verticalPadding ?: when {
                    tightVertical -> 5.dp
                    compact -> 7.dp
                    else -> 9.dp
                }
            ),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = fg,
            fontFamily = GoogleSansFlex,
            fontWeight = FontWeight.Bold,
            fontSize = fontSize,
            letterSpacing = letterSpacing ?: if (compact) 0.sp else 0.2.sp,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Suppress("UnusedBoxWithConstraintsScope")
@Composable
private fun ReadingProgressPreviewOverlay(
    progress: ReadingProgress,
    style: ProgressOverlayStyle,
    format: ProgressFormat,
    position: ProgressOverlayPosition,
    virtualCanvasWidth: Int,
    virtualCanvasHeight: Int,
    modifier: Modifier = Modifier,
    safeLeftInsetFraction: Float = 0f,
    onOverlayBoundsChanged: (PlacementRect?) -> Unit = {}
) {
    val isComplete = progress.isComplete
    val label = if (isComplete) {
        stringResource(R.string.progress_complete_label)
    } else {
        progress.formatted(format)
    }
    val effectiveFraction = if (isComplete) 1f else progress.fraction
    val completeTagModifier = if (isComplete) {
        Modifier.testTag(UiTestTags.COVER_PREVIEW_PROGRESS_COMPLETE)
    } else {
        Modifier
    }
    val density = LocalDensity.current

    BoxWithConstraints(modifier = modifier) {
        val previewW = constraints.maxWidth.toFloat()
        val previewH = constraints.maxHeight.toFloat()
        if (previewW <= 0f || previewH <= 0f || virtualCanvasWidth <= 0 || virtualCanvasHeight <= 0) {
            return@BoxWithConstraints
        }
        val canvasW = virtualCanvasWidth.toFloat()
        val canvasH = virtualCanvasHeight.toFloat()
        val scaleX = previewW / canvasW
        val scaleY = previewH / canvasH
        val scale = minOf(scaleX, scaleY).coerceAtLeast(0.01f)
        val shortSide = minOf(canvasW, canvasH)
        val overlayUnit = EinkCanvasRenderer.computeOverlayUnit(canvasW, canvasH)

        when (style) {
            ProgressOverlayStyle.EDGE_BAR -> {
                val padPx = with(density) { 2.dp.toPx() }
                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(2.dp)
                ) {
                    val barThickness = with(density) {
                        ((overlayUnit * 0.018f).coerceAtLeast(16f) * scale)
                            .coerceAtLeast(3.dp.toPx())
                            .toDp()
                    }
                    val dividerThickness = with(density) {
                        ((overlayUnit * 0.003f).coerceAtLeast(2f) * scale)
                            .coerceAtLeast(1f)
                            .toDp()
                    }
                    if (position == ProgressOverlayPosition.LEFT || position == ProgressOverlayPosition.RIGHT) {
                        val isLeft = position == ProgressOverlayPosition.LEFT
                        val fillHeight = (maxHeight * effectiveFraction).coerceAtLeast(4.dp).coerceAtMost(maxHeight)
                        Box(
                            modifier = Modifier
                                .align(if (isLeft) Alignment.CenterStart else Alignment.CenterEnd)
                                .fillMaxHeight()
                                .width(barThickness)
                                .background(EinkLightGray)
                                .onGloballyPositioned { coords ->
                                    val pos = coords.positionInParent()
                                    onOverlayBoundsChanged(
                                        PlacementRect(
                                            left = pos.x + padPx,
                                            top = pos.y + padPx,
                                            right = pos.x + padPx + coords.size.width,
                                            bottom = pos.y + padPx + coords.size.height
                                        )
                                    )
                                }
                                .then(completeTagModifier)
                        ) {
                            if (effectiveFraction > 0f) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.BottomCenter)
                                        .fillMaxWidth()
                                        .height(fillHeight)
                                        .background(EinkBlack)
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .align(if (isLeft) Alignment.CenterEnd else Alignment.CenterStart)
                                    .fillMaxHeight()
                                    .width(dividerThickness)
                                    .background(EinkBlack)
                            )
                        }
                    } else {
                        val isTop = position == ProgressOverlayPosition.TOP
                        val fillWidth = (maxWidth * effectiveFraction).coerceAtLeast(4.dp).coerceAtMost(maxWidth)
                        Box(
                            modifier = Modifier
                                .align(if (isTop) Alignment.TopCenter else Alignment.BottomCenter)
                                .fillMaxWidth()
                                .height(barThickness)
                                .background(EinkLightGray)
                                .onGloballyPositioned { coords ->
                                    val pos = coords.positionInParent()
                                    onOverlayBoundsChanged(
                                        PlacementRect(
                                            left = pos.x + padPx,
                                            top = pos.y + padPx,
                                            right = pos.x + padPx + coords.size.width,
                                            bottom = pos.y + padPx + coords.size.height
                                        )
                                    )
                                }
                                .then(completeTagModifier)
                        ) {
                            if (effectiveFraction > 0f) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.CenterStart)
                                        .fillMaxHeight()
                                        .width(fillWidth)
                                        .background(EinkBlack)
                                )
                            }
                            HorizontalDivider(
                                thickness = dividerThickness,
                                color = EinkBlack,
                                modifier = Modifier.align(if (isTop) Alignment.BottomCenter else Alignment.TopCenter)
                            )
                        }
                    }
                }
            }
            ProgressOverlayStyle.CORNER_PILL -> {
                val pillAlignment = when (position) {
                    ProgressOverlayPosition.TOP_LEFT -> Alignment.TopStart
                    ProgressOverlayPosition.TOP_RIGHT -> Alignment.TopEnd
                    ProgressOverlayPosition.MID_LEFT -> Alignment.CenterStart
                    ProgressOverlayPosition.MID_RIGHT -> Alignment.CenterEnd
                    ProgressOverlayPosition.BOTTOM_LEFT -> Alignment.BottomStart
                    else -> Alignment.BottomEnd
                }
                val isLeft = position == ProgressOverlayPosition.TOP_LEFT ||
                    position == ProgressOverlayPosition.MID_LEFT ||
                    position == ProgressOverlayPosition.BOTTOM_LEFT
                val safeLeftDp = with(density) { (shortSide * safeLeftInsetFraction * scaleX).toDp() }
                val textSizeSp = with(density) { (overlayUnit * 0.038f * scale).toSp() }
                val padXDp = with(density) { (overlayUnit * 0.028f * scaleX).toDp() }
                val padYDp = with(density) { (overlayUnit * 0.016f * scaleY).toDp() }
                val marginXDp = with(density) { (shortSide * 0.035f * scaleX).toDp() }
                val topMarginDp = with(density) { (shortSide * 0.035f * scaleY).toDp() }
                val bottomMarginDp = with(density) { (maxOf(shortSide * 0.035f, canvasH * 0.052f) * scaleY).toDp() }
                val strokeDp = with(density) { ((overlayUnit * 0.003f).coerceAtLeast(2f) * scale).coerceAtLeast(1f).toDp() }
                val shadowDp = with(density) { ((overlayUnit * 0.0045f).coerceAtLeast(3f) * scale).coerceAtLeast(1f).toDp() }
                val topPad = when (position) {
                    ProgressOverlayPosition.TOP_LEFT,
                    ProgressOverlayPosition.TOP_RIGHT -> topMarginDp
                    else -> 0.dp
                }
                val bottomPad = when (position) {
                    ProgressOverlayPosition.BOTTOM_LEFT,
                    ProgressOverlayPosition.BOTTOM_RIGHT -> bottomMarginDp
                    else -> 0.dp
                }
                Box(
                    modifier = Modifier
                        .align(pillAlignment)
                        .padding(
                            start = if (isLeft) safeLeftDp + marginXDp else marginXDp,
                            end = marginXDp,
                            top = topPad,
                            bottom = bottomPad
                        )
                        .onGloballyPositioned { coords ->
                            val pos = coords.positionInParent()
                            onOverlayBoundsChanged(
                                PlacementRect(
                                    left = pos.x,
                                    top = pos.y,
                                    right = pos.x + coords.size.width,
                                    bottom = pos.y + coords.size.height
                                )
                            )
                        }
                        .then(completeTagModifier)
                ) {
                    Box(
                        modifier = Modifier
                            .matchParentSize()
                            .offset(x = shadowDp, y = shadowDp)
                            .background(EinkBlack)
                    )
                    Box(
                        modifier = Modifier
                            .border(strokeDp, EinkBlack, RectangleShape)
                            .background(EinkWhite)
                            .padding(horizontal = padXDp, vertical = padYDp)
                    ) {
                        Text(
                            text = label,
                            color = EinkBlack,
                            fontFamily = GoogleSansFlex,
                            fontWeight = FontWeight.Bold,
                            fontSize = textSizeSp,
                            lineHeight = textSizeSp * 1.05f,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
            ProgressOverlayStyle.FOOTER -> {
                val isTop = position == ProgressOverlayPosition.TOP
                val footerLayout = EinkCanvasRenderer.computeFooterOverlayLayout(canvasW, canvasH, isTop)
                val outerStrokeDp = with(density) { (footerLayout.outerStroke * scale).coerceAtLeast(1f).toDp() }
                val innerStrokeDp = with(density) { (footerLayout.dividerStroke * scale).coerceAtLeast(0.75f).toDp() }
                val trackHeightDp = with(density) { (footerLayout.trackHeight * scaleY).coerceAtLeast(2.dp.toPx()).toDp() }
                val labelBandHeightDp = with(density) { (footerLayout.labelBandHeight * scaleY).toDp() }
                val padXDp = with(density) { (shortSide * 0.035f * scaleX).toDp() }
                val textSizeSp = with(density) { (overlayUnit * 0.033f * scale).toSp() }
                val drawOuterDivider: @Composable () -> Unit = {
                    HorizontalDivider(thickness = outerStrokeDp, color = EinkBlack)
                }
                val drawTrackBand: @Composable () -> Unit = {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(trackHeightDp)
                            .background(EinkWhite)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxHeight()
                                .fillMaxWidth(effectiveFraction)
                                .background(EinkBlack)
                        )
                    }
                }
                val drawInnerDivider: @Composable () -> Unit = {
                    HorizontalDivider(thickness = innerStrokeDp, color = EinkBlack)
                }
                val drawLabelStrip: @Composable () -> Unit = {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(labelBandHeightDp)
                            .padding(horizontal = padXDp),
                        contentAlignment = Alignment.CenterEnd
                    ) {
                        Text(
                            text = label,
                            color = EinkBlack,
                            fontFamily = GoogleSansFlex,
                            fontWeight = FontWeight.Bold,
                            fontSize = textSizeSp,
                            lineHeight = textSizeSp * 1.05f,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
                Column(
                    modifier = Modifier
                        .align(if (isTop) Alignment.TopCenter else Alignment.BottomCenter)
                        .fillMaxWidth()
                        .background(EinkWhite)
                        .onGloballyPositioned { coords ->
                            val pos = coords.positionInParent()
                            onOverlayBoundsChanged(
                                PlacementRect(
                                    left = pos.x,
                                    top = pos.y,
                                    right = pos.x + coords.size.width,
                                    bottom = pos.y + coords.size.height
                                )
                            )
                        }
                        .then(completeTagModifier)
                ) {
                    if (isTop) {
                        drawLabelStrip()
                        drawInnerDivider()
                        drawTrackBand()
                        drawOuterDivider()
                    } else {
                        drawOuterDivider()
                        drawTrackBand()
                        drawInnerDivider()
                        drawLabelStrip()
                    }
                }
            }
            ProgressOverlayStyle.BOOKMARK -> {
                val isLeft = position == ProgressOverlayPosition.TOP_LEFT
                val sideMarginDp = with(density) { (shortSide * 0.055f * scaleX).toDp() }
                val safeLeftDp = with(density) { (shortSide * safeLeftInsetFraction * scaleX).toDp() }
                val margin035Dp = with(density) { (shortSide * 0.035f * scaleX).toDp() }
                val leftPadDp = if (safeLeftInsetFraction > 0f) safeLeftDp + margin035Dp else sideMarginDp
                val textSizeSp = with(density) {
                    ((if (isComplete) overlayUnit * 0.025f else overlayUnit * 0.033f) * scale).toSp()
                }
                val padXDp = with(density) { (overlayUnit * 0.026f * scaleX).toDp() }
                val padTopDp = with(density) { (overlayUnit * 0.028f * scaleY).toDp() }
                val padBottomDp = with(density) { (overlayUnit * 0.022f * scaleY).toDp() }
                val gapDp = with(density) { (overlayUnit * 0.015f * scaleY).toDp() }
                val miniBarHDp = with(density) { ((overlayUnit * 0.008f).coerceAtLeast(6f) * scaleY).coerceAtLeast(2f).toDp() }
                val minWidthDp = with(density) { (overlayUnit * 0.108f * scaleX).toDp() }
                val strokeDp = with(density) { ((overlayUnit * 0.003f).coerceAtLeast(2f) * scale).coerceAtLeast(1f).toDp() }
                val miniStrokeDp = with(density) { ((overlayUnit * 0.003f).coerceAtLeast(2f) * 0.7f * scale).coerceAtLeast(0.75f).toDp() }
                val shadowDp = with(density) { ((overlayUnit * 0.0045f).coerceAtLeast(3f) * scale).coerceAtLeast(1f).toDp() }
                val strokePx = with(density) { strokeDp.toPx() }
                Box(
                    modifier = Modifier
                        .align(if (isLeft) Alignment.TopStart else Alignment.TopEnd)
                        .padding(start = if (isLeft) leftPadDp else 0.dp, end = if (isLeft) 0.dp else sideMarginDp)
                        .onGloballyPositioned { coords ->
                            val pos = coords.positionInParent()
                            onOverlayBoundsChanged(
                                PlacementRect(
                                    left = pos.x,
                                    top = pos.y,
                                    right = pos.x + coords.size.width,
                                    bottom = pos.y + coords.size.height
                                )
                            )
                        }
                        .then(completeTagModifier)
                ) {
                    Box(
                        modifier = Modifier
                            .matchParentSize()
                            .offset(x = shadowDp, y = shadowDp)
                            .background(EinkBlack)
                    )
                    Box(
                        modifier = Modifier
                            .width(IntrinsicSize.Max)
                            .widthIn(min = minWidthDp)
                            .background(EinkWhite)
                    ) {
                        Canvas(modifier = Modifier.matchParentSize()) {
                            val half = strokePx / 2f
                            drawLine(
                                color = EinkBlack,
                                start = Offset(half, 0f),
                                end = Offset(half, size.height),
                                strokeWidth = strokePx
                            )
                            drawLine(
                                color = EinkBlack,
                                start = Offset(size.width - half, 0f),
                                end = Offset(size.width - half, size.height),
                                strokeWidth = strokePx
                            )
                            drawLine(
                                color = EinkBlack,
                                start = Offset(0f, size.height - half),
                                end = Offset(size.width, size.height - half),
                                strokeWidth = strokePx
                            )
                        }
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(
                                    start = padXDp,
                                    end = padXDp,
                                    top = padTopDp,
                                    bottom = padBottomDp
                                ),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(gapDp)
                        ) {
                            Text(
                                text = label,
                                color = EinkBlack,
                                fontFamily = GoogleSansFlex,
                                fontWeight = FontWeight.Bold,
                                fontSize = textSizeSp,
                                lineHeight = textSizeSp * 1.05f,
                                maxLines = 1,
                                softWrap = false
                            )
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(miniBarHDp)
                                    .border(miniStrokeDp, EinkBlack, RectangleShape)
                                    .background(EinkWhite)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxHeight()
                                        .fillMaxWidth(effectiveFraction)
                                        .background(EinkBlack)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Suppress("UnusedBoxWithConstraintsScope")
@Composable
private fun OwnerInfoPreviewOverlay(
    text: String,
    position: OwnerInfoPosition,
    style: OwnerInfoStyle,
    isDarkBackground: Boolean,
    frameInsetFraction: Float,
    virtualCanvasWidth: Int,
    virtualCanvasHeight: Int,
    progress: ReadingProgress?,
    progressStyle: ProgressOverlayStyle?,
    progressFormat: ProgressFormat,
    progressPosition: ProgressOverlayPosition?,
    measuredProgressBoundsPx: PlacementRect?,
    modifier: Modifier = Modifier,
    safeLeftInsetFraction: Float = 0f,
    horizontalInsetFraction: Float = 0f,
    preferStartAlign: Boolean = false
) {
    val textMeasurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val completeLabel = stringResource(R.string.progress_complete_label)

    BoxWithConstraints(modifier = modifier) {
        val previewW = constraints.maxWidth.toFloat()
        val previewH = constraints.maxHeight.toFloat()
        if (previewW <= 0f || previewH <= 0f || virtualCanvasWidth <= 0 || virtualCanvasHeight <= 0) {
            return@BoxWithConstraints
        }

        val canvasW = virtualCanvasWidth.toFloat()
        val canvasH = virtualCanvasHeight.toFloat()
        val scaleX = previewW / canvasW
        val scaleY = previewH / canvasH
        val scale = minOf(scaleX, scaleY).coerceAtLeast(0.01f)

        val ownerTextStyleBase = TextStyle(
            fontFamily = GoogleSansFlex,
            fontWeight = if (style == OwnerInfoStyle.EDITORIAL_BORDERLESS) {
                FontWeight.SemiBold
            } else {
                FontWeight.Medium
            },
            letterSpacing = if (style == OwnerInfoStyle.EDITORIAL_BORDERLESS) 0.04.em else 0.015.em
        )
        val progressTextStyleBase = TextStyle(
            fontFamily = GoogleSansFlex,
            fontWeight = FontWeight.Bold
        )

        val computedProgressBounds = if (progress != null && progressStyle != null && progressPosition != null) {
            EinkCanvasRenderer.computeProgressOverlayBounds(
                canvasWidth = canvasW,
                canvasHeight = canvasH,
                progress = progress,
                style = progressStyle,
                format = progressFormat,
                position = progressPosition,
                completeLabel = completeLabel,
                safeLeftInsetFraction = safeLeftInsetFraction,
                measureTextSize = { lbl, virtualSize ->
                    val measured = textMeasurer.measure(
                        text = lbl,
                        style = progressTextStyleBase.copy(
                            fontSize = with(density) { (virtualSize * scale).toSp() }
                        ),
                        maxLines = 1,
                        softWrap = false
                    )
                    (measured.size.width / scale) to (measured.size.height / scale)
                }
            )
        } else {
            null
        }

        val measuredVirtualBounds = measuredProgressBoundsPx?.let { r ->
            PlacementRect(
                left = r.left / scaleX,
                top = r.top / scaleY,
                right = r.right / scaleX,
                bottom = r.bottom / scaleY
            )
        }

        val effectiveProgressBounds = when {
            computedProgressBounds != null && measuredVirtualBounds != null -> PlacementRect(
                left = minOf(computedProgressBounds.left, measuredVirtualBounds.left),
                top = measuredVirtualBounds.top,
                right = maxOf(computedProgressBounds.right, measuredVirtualBounds.right),
                bottom = measuredVirtualBounds.bottom
            )
            else -> computedProgressBounds ?: measuredVirtualBounds
        }

        val overlayUnit = EinkCanvasRenderer.computeOverlayUnit(canvasW, canvasH)
        val progressCardBottomInset = if (
            measuredVirtualBounds == null &&
            progressStyle == ProgressOverlayStyle.CORNER_PILL
        ) {
            (overlayUnit * 0.0045f).coerceAtLeast(3f)
        } else {
            0f
        }

        val layout = EinkCanvasRenderer.computeOwnerInfoPlacement(
            canvasWidth = canvasW,
            canvasHeight = canvasH,
            text = text,
            position = position,
            style = style,
            progressStyle = progressStyle,
            progressPosition = progressPosition,
            progressBounds = effectiveProgressBounds,
            progressCardBottomInset = progressCardBottomInset,
            frameInsetFraction = frameInsetFraction,
            safeLeftInsetFraction = safeLeftInsetFraction,
            horizontalInsetFraction = horizontalInsetFraction,
            preferStartAlign = preferStartAlign,
            measureTextWidth = { str, virtualSize ->
                val measured = textMeasurer.measure(
                    text = str,
                    style = ownerTextStyleBase.copy(
                        fontSize = with(density) { (virtualSize * scale).toSp() }
                    ),
                    maxLines = 1,
                    softWrap = false
                )
                measured.size.width / scale
            }
        ) ?: return@BoxWithConstraints

        val boxLeftDp = with(density) { (layout.rect.left * scaleX).toDp() }
        val boxTopDp = with(density) { (layout.rect.top * scaleY).toDp() }
        val boxWidthDp = with(density) { (layout.rect.width * scaleX).toDp() }
        val boxHeightDp = with(density) { (layout.rect.height * scaleY).toDp() }
        val textFontSizeSp = with(density) { (layout.textSize * scale).toSp() }

        when (style) {
            OwnerInfoStyle.PILL -> {
                val strokePx = (layout.stroke * scale).coerceAtLeast(1f)
                if (layout.isTopFlushTab) {
                    Box(
                        modifier = Modifier
                            .offset(x = boxLeftDp, y = boxTopDp)
                            .size(width = boxWidthDp, height = boxHeightDp)
                            .background(EinkWhite, RectangleShape)
                            .testTag(UiTestTags.COVER_PREVIEW_OWNER_INFO),
                        contentAlignment = Alignment.Center
                    ) {
                        Canvas(modifier = Modifier.matchParentSize()) {
                            val half = strokePx / 2f
                            drawLine(
                                color = EinkBlack,
                                start = Offset(half, 0f),
                                end = Offset(half, size.height),
                                strokeWidth = strokePx
                            )
                            drawLine(
                                color = EinkBlack,
                                start = Offset(size.width - half, 0f),
                                end = Offset(size.width - half, size.height),
                                strokeWidth = strokePx
                            )
                            drawLine(
                                color = EinkBlack,
                                start = Offset(0f, size.height - half),
                                end = Offset(size.width, size.height - half),
                                strokeWidth = strokePx
                            )
                        }
                        Text(
                            text = layout.displayText,
                            color = EinkBlack,
                            style = ownerTextStyleBase.copy(fontSize = textFontSizeSp),
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                } else {
                    val strokeDp = with(density) { strokePx.toDp() }
                    Box(
                        modifier = Modifier
                            .offset(x = boxLeftDp, y = boxTopDp)
                            .size(width = boxWidthDp, height = boxHeightDp)
                            .border(strokeDp, EinkBlack, RectangleShape)
                            .background(EinkWhite, RectangleShape)
                            .testTag(UiTestTags.COVER_PREVIEW_OWNER_INFO),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = layout.displayText,
                            color = EinkBlack,
                            style = ownerTextStyleBase.copy(fontSize = textFontSizeSp),
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
            OwnerInfoStyle.EDITORIAL_BORDERLESS -> {
                val fgColor = if (isDarkBackground) EinkWhite else EinkBlack
                val boxAlignment = when {
                    layout.horizontalAlign < 0 -> Alignment.CenterStart
                    layout.horizontalAlign > 0 -> Alignment.CenterEnd
                    else -> Alignment.Center
                }
                Box(
                    modifier = Modifier
                        .offset(x = boxLeftDp, y = boxTopDp)
                        .size(width = boxWidthDp, height = boxHeightDp)
                        .testTag(UiTestTags.COVER_PREVIEW_OWNER_INFO),
                    contentAlignment = boxAlignment
                ) {
                    Text(
                        text = layout.displayText,
                        color = fgColor,
                        style = ownerTextStyleBase.copy(fontSize = textFontSizeSp),
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}
