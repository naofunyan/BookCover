package com.booxcover.app.ui.screens

import android.text.format.DateUtils
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import com.booxcover.app.R
import com.booxcover.app.data.BookQueryResult
import com.booxcover.app.preferences.FallbackMode
import com.booxcover.app.renderer.EinkCanvasRenderer
import com.booxcover.app.ui.theme.AtkinsonHyperlegible
import com.booxcover.app.ui.theme.BrutalistPrimaryButton
import com.booxcover.app.ui.theme.EinkBlack
import com.booxcover.app.ui.theme.EinkWhite
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

@Suppress("UnusedBoxWithConstraintsScope")
@Composable
fun CoverScreen(
    state: BooxCoverUiState,
    callbacks: BooxCoverCallbacks,
    modifier: Modifier = Modifier
) {
    val portraitScrollState = rememberScrollState()
    val rightPaneScrollState = rememberScrollState()
    val activeBook = (state.bookResult as? BookQueryResult.Success)?.book
    val isInSync = state.isInSync

    val rendered = state.renderedResult
    val isFallbackFraming = state.forceFallbackPreview || (rendered?.isFallback == true)
    val activeScaleMode = state.renderConfig.effectiveScaleMode(isFallbackFraming)
    val activeMarginColor = state.renderConfig.effectiveMarginColor(isFallbackFraming)
    val alignmentPlacement = rendered?.let {
        EinkCanvasRenderer.computeDestinationRect(
            srcWidth = it.originalWidth,
            srcHeight = it.originalHeight,
            dstWidth = state.profile.panelWidth,
            dstHeight = state.profile.panelHeight,
            scaleMode = activeScaleMode
        )
    }
    val slackX = alignmentPlacement?.let { abs(state.profile.panelWidth - it.width) } ?: 0f
    val slackY = alignmentPlacement?.let { abs(state.profile.panelHeight - it.height) } ?: 0f
    val isVerticalAxis = slackY >= slackX
    val hasAlignmentSlack = slackX >= 2f || slackY >= 2f
    val isAlignAdjustable = rendered != null &&
            hasAlignmentSlack &&
            (!rendered.isFallback || state.renderConfig.fallbackMode == FallbackMode.CUSTOM_WALLPAPER)

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(EinkWhite)
    ) {
        ReadingSubHeaderTicker(
            hasPermission = state.hasPermission,
            bookResult = state.bookResult
        )

        BoxWithConstraints(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.TopCenter
        ) {
            val isWideTablet = maxWidth >= 600.dp
            val containerMaxWidth = if (isWideTablet) 960.dp else 599.dp

            if (isWideTablet) {
                // Wide Tablet / Landscape: Locked Left Column (Preview + Quick Alignment) & Independently Scrollable Right Column
                Column(
                    modifier = Modifier
                        .widthIn(max = containerMaxWidth)
                        .fillMaxSize()
                        .padding(start = 16.dp, end = 16.dp, top = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    CoverStatusBanners(state = state, callbacks = callbacks)

                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        // Left Pane (55% width, Locked): Hero Preview + Quick Alignment
                        BoxWithConstraints(
                            modifier = Modifier
                                .weight(0.55f)
                                .fillMaxHeight()
                        ) {
                            val adaptiveMaxPreviewHeight = min(
                                500.dp,
                                (maxHeight - 210.dp).coerceAtLeast(160.dp)
                            )
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 16.dp)
                                    .background(EinkWhite)
                                    .border(2.dp, EinkBlack, RectangleShape)
                                    .padding(12.dp)
                            ) {
                                PreviewSectionContent(
                                    state = state,
                                    callbacks = callbacks,
                                    activeScaleMode = activeScaleMode,
                                    isAlignAdjustable = isAlignAdjustable,
                                    isVerticalAxis = isVerticalAxis,
                                    maxPreviewHeight = adaptiveMaxPreviewHeight,
                                    maxPreviewWidthFraction = 1.0f
                                )
                            }
                        }

                        // Right Pane (45% width, Independently Scrollable): Framing & Position + Reading Progress + Primary CTA
                        Column(
                            modifier = Modifier
                                .weight(0.45f)
                                .fillMaxHeight()
                                .verticalScroll(rightPaneScrollState)
                                .padding(bottom = 16.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(EinkWhite)
                                    .border(2.dp, EinkBlack, RectangleShape)
                                    .padding(14.dp)
                            ) {
                                FramingPositionContent(
                                    state = state,
                                    isFallbackFraming = isFallbackFraming,
                                    activeScaleMode = activeScaleMode,
                                    activeMarginColor = activeMarginColor,
                                    callbacks = callbacks
                                )
                            }

                            ReadingProgressControlsCard(
                                renderConfig = state.renderConfig,
                                bookProgress = activeBook?.readingProgress,
                                hasActiveBook = activeBook != null,
                                onToggleOverlay = callbacks.onToggleProgressOverlay,
                                onStyleChange = callbacks.onProgressStyleChange,
                                onFormatChange = callbacks.onProgressFormatChange
                            )

                            PrimarySyncCtaBlock(
                                isAppEnabled = state.isAppEnabled,
                                isSyncing = state.isSyncing,
                                canSync = activeBook != null && state.hasPermission && state.isAppEnabled,
                                lastSyncMillis = state.syncHistory.lastSyncedTimestampMillis,
                                isInSync = isInSync,
                                hasBook = activeBook != null,
                                onSyncNow = callbacks.onSyncNow
                            )
                        }
                    }
                }
            } else {
                // Compact / Portrait Layout: Whole Page Scrollable (Preview + Framing Card + Reading Progress + Bottom CTA)
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(portraitScrollState),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Column(
                        modifier = Modifier
                            .widthIn(max = containerMaxWidth)
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        CoverStatusBanners(state = state, callbacks = callbacks)

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(EinkWhite)
                                .border(2.dp, EinkBlack, RectangleShape)
                                .padding(14.dp)
                        ) {
                            PreviewSectionContent(
                                state = state,
                                callbacks = callbacks,
                                activeScaleMode = activeScaleMode,
                                isAlignAdjustable = isAlignAdjustable,
                                isVerticalAxis = isVerticalAxis,
                                maxPreviewHeight = 420.dp,
                                maxPreviewWidthFraction = 0.92f
                            )

                            HorizontalDivider(
                                thickness = 2.dp,
                                color = EinkBlack,
                                modifier = Modifier.padding(top = 12.dp, bottom = 14.dp)
                            )

                            FramingPositionContent(
                                state = state,
                                isFallbackFraming = isFallbackFraming,
                                activeScaleMode = activeScaleMode,
                                activeMarginColor = activeMarginColor,
                                callbacks = callbacks
                            )
                        }

                        ReadingProgressControlsCard(
                            renderConfig = state.renderConfig,
                            bookProgress = activeBook?.readingProgress,
                            hasActiveBook = activeBook != null,
                            onToggleOverlay = callbacks.onToggleProgressOverlay,
                            onStyleChange = callbacks.onProgressStyleChange,
                            onFormatChange = callbacks.onProgressFormatChange
                        )

                        PrimarySyncCtaBlock(
                            isAppEnabled = state.isAppEnabled,
                            isSyncing = state.isSyncing,
                            canSync = activeBook != null && state.hasPermission && state.isAppEnabled,
                            lastSyncMillis = state.syncHistory.lastSyncedTimestampMillis,
                            isInSync = isInSync,
                            hasBook = activeBook != null,
                            onSyncNow = callbacks.onSyncNow
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PrimarySyncCtaBlock(
    isAppEnabled: Boolean,
    isSyncing: Boolean,
    canSync: Boolean,
    lastSyncMillis: Long,
    isInSync: Boolean,
    hasBook: Boolean,
    onSyncNow: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 2.dp, bottom = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        val showAppliedState = isAppEnabled && !isSyncing && canSync && isInSync
        BrutalistPrimaryButton(
            text = when {
                !isAppEnabled -> "BOOXCOVER IS OFF"
                isSyncing -> "SAVING SCREENSAVER..."
                showAppliedState -> "APPLIED TO SCREENSAVER"
                else -> "SAVE & APPLY TO SCREENSAVER"
            },
            iconRes = if (showAppliedState) R.drawable.ic_check else null,
            inverted = showAppliedState,
            enabled = isAppEnabled && !isSyncing && canSync,
            onClick = onSyncNow
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = formatSyncFooterText(
                isAppEnabled = isAppEnabled,
                lastSyncMillis = lastSyncMillis,
                isInSync = isInSync,
                hasBook = hasBook
            ),
            color = EinkBlack,
            fontFamily = AtkinsonHyperlegible,
            fontSize = 12.sp,
            letterSpacing = 0.5.sp
        )
    }
}

private fun formatSyncFooterText(
    isAppEnabled: Boolean,
    lastSyncMillis: Long,
    isInSync: Boolean,
    hasBook: Boolean
): String {
    if (!isAppEnabled) {
        return "PAUSED · APP IS TURNED OFF"
    }
    if (lastSyncMillis <= 0L) {
        return "LAST SYNC: NEVER"
    }
    val timeStr = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(lastSyncMillis))
    val dayStr = if (DateUtils.isToday(lastSyncMillis)) {
        "TODAY, $timeStr"
    } else {
        SimpleDateFormat("MMM d, $timeStr", Locale.getDefault())
            .format(Date(lastSyncMillis))
            .uppercase(Locale.US)
    }
    return when {
        !hasBook -> "LAST SYNC: $dayStr"
        isInSync -> "IN SYNC · LAST SYNC: $dayStr"
        else -> "UNSAVED CHANGES · LAST SYNC: $dayStr"
    }
}
