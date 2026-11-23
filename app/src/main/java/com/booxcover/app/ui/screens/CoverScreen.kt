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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import com.booxcover.app.R
import com.booxcover.app.data.BookQueryResult
import com.booxcover.app.ui.UiTestTags
import com.booxcover.app.ui.theme.AtkinsonHyperlegible
import com.booxcover.app.ui.theme.BrutalistPrimaryButton
import com.booxcover.app.ui.theme.EinkBlack
import com.booxcover.app.ui.theme.EinkWhite
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Suppress("UnusedBoxWithConstraintsScope")
@Composable
fun CoverScreen(
    state: BooxCoverUiState,
    callbacks: BooxCoverCallbacks,
    modifier: Modifier = Modifier,
    onOpenFullscreen: () -> Unit = {}
) {
    val portraitScrollState = rememberScrollState()
    val leftPaneScrollState = rememberScrollState()
    val rightPaneScrollState = rememberScrollState()
    val activeBook = (state.bookResult as? BookQueryResult.Success)?.book
    val isInSync = state.isInSync

    val alignment = computePreviewAlignmentState(state)
    val isFallbackFraming = alignment.isFallbackFraming
    val activeScaleMode = alignment.activeScaleMode
    val activeMarginColor = alignment.activeMarginColor
    val isVerticalAxis = alignment.isVerticalAxis
    val isAlignAdjustable = alignment.isAlignAdjustable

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
                        .testTag(UiTestTags.COVER_LAYOUT_WIDE)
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
                                (maxHeight - 244.dp).coerceAtLeast(140.dp)
                            )
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .verticalScroll(leftPaneScrollState)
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
                                    maxPreviewWidthFraction = 1.0f,
                                    onOpenFullscreen = onOpenFullscreen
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
                                onFormatChange = callbacks.onProgressFormatChange,
                                onPositionChange = callbacks.onProgressPositionChange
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
                        .testTag(UiTestTags.COVER_LAYOUT_COMPACT)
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
                                maxPreviewWidthFraction = 0.92f,
                                onOpenFullscreen = onOpenFullscreen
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
                            onFormatChange = callbacks.onProgressFormatChange,
                            onPositionChange = callbacks.onProgressPositionChange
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
                !isAppEnabled -> stringResource(R.string.cover_cta_app_off)
                isSyncing -> stringResource(R.string.cover_cta_saving)
                showAppliedState -> stringResource(R.string.cover_cta_applied)
                else -> stringResource(R.string.cover_cta_save_apply)
            },
            modifier = Modifier.testTag(UiTestTags.COVER_SYNC_CTA),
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

@Composable
private fun formatSyncFooterText(
    isAppEnabled: Boolean,
    lastSyncMillis: Long,
    isInSync: Boolean,
    hasBook: Boolean
): String {
    if (!isAppEnabled) {
        return stringResource(R.string.cover_footer_paused)
    }
    if (lastSyncMillis <= 0L) {
        return stringResource(R.string.cover_footer_last_sync_never)
    }
    val activeLocale = LocalConfiguration.current.locales.get(0) ?: Locale.getDefault()
    val isToday = DateUtils.isToday(lastSyncMillis)
    val formattedTimestamp = remember(lastSyncMillis, activeLocale, isToday) {
        val pattern = if (isToday) "HH:mm" else "MMM d, HH:mm"
        val formatted = SimpleDateFormat(pattern, activeLocale).format(Date(lastSyncMillis))
        if (isToday) formatted else formatted.uppercase(activeLocale)
    }
    val dayStr = if (isToday) {
        stringResource(R.string.cover_footer_today, formattedTimestamp)
    } else {
        formattedTimestamp
    }
    return when {
        !hasBook -> stringResource(R.string.cover_footer_last_sync, dayStr)
        isInSync -> stringResource(R.string.cover_footer_in_sync, dayStr)
        else -> stringResource(R.string.cover_footer_unsaved, dayStr)
    }
}
