package com.naofunyan.bookcover.ui.screens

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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.naofunyan.bookcover.R
import com.naofunyan.bookcover.data.BookQueryResult
import com.naofunyan.bookcover.hardware.DeviceProfileResolver
import com.naofunyan.bookcover.ui.UiTestTags
import com.naofunyan.bookcover.ui.theme.BooxTextSizes
import com.naofunyan.bookcover.ui.theme.GoogleSansFlex
import com.naofunyan.bookcover.ui.theme.BrutalistPrimaryButton
import com.naofunyan.bookcover.ui.theme.EinkBlack
import com.naofunyan.bookcover.ui.theme.EinkWhite
import com.naofunyan.bookcover.ui.theme.LocalBooxUiProfile
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Suppress("UnusedBoxWithConstraintsScope")
@Composable
fun CoverScreen(
    state: BookCoverUiState,
    callbacks: BookCoverCallbacks,
    modifier: Modifier = Modifier,
    sideButtonScrollEvent: SideButtonScrollEvent? = null,
    onOpenFullscreen: () -> Unit = {}
) {
    val portraitScrollState = rememberScrollState()
    val leftPaneScrollState = rememberScrollState()
    val rightPaneScrollState = rememberScrollState()
    val activeBook = (state.bookResult as? BookQueryResult.Success)?.book
    val isInSync = state.isInSync
    val canSyncPrivacy = state.isEffectivePrivacyCoverActive &&
        (state.hasPermission || state.storageFlavor == "play")
    val isExcludedKeepPrevious = state.isExcludedKeepPreviousActive
    val canSync = state.isAppEnabled && !isExcludedKeepPrevious &&
        (canSyncPrivacy || (activeBook != null && state.hasPermission))
    val hasSyncTarget = activeBook != null || state.isEffectivePrivacyCoverActive

    val alignment = computePreviewAlignmentState(state)
    val isFallbackFraming = alignment.isFallbackFraming
    val activeScaleMode = alignment.activeScaleMode
    val activeMarginColor = alignment.activeMarginColor
    val activeCanvasOrientation = alignment.activeCanvasOrientation
    val isVerticalAxis = alignment.isVerticalAxis
    val isAlignAdjustable = alignment.isAlignAdjustable

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(EinkWhite)
    ) {
        val showReadingTicker = !(state.renderConfig.privacyModeEnabled && state.hideReadingBannerInPrivacyMode)
        if (showReadingTicker) {
            ReadingSubHeaderTicker(
                hasPermission = state.hasPermission,
                bookResult = state.bookResult,
                readerSourceStatuses = state.readerSourceStatuses
            )
        }

        BoxWithConstraints(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.TopCenter
        ) {
            val booxUiProfile = LocalBooxUiProfile.current
            val allowsLandscapeLayout = DeviceProfileResolver.supportsLandscapeLayout(
                panelWidthPx = state.profile.panelWidth,
                panelHeightPx = state.profile.panelHeight,
                smallestScreenWidthDp = booxUiProfile.rawPortraitWidthDp.toInt(),
                model = state.profile.model,
                device = state.profile.device
            )
            val isWideTablet = maxWidth >= 600.dp && allowsLandscapeLayout
            val isLandscapeViewport = booxUiProfile.isLandscape
            val containerMaxWidth = when {
                isWideTablet && isLandscapeViewport -> 1180.dp
                isWideTablet -> 960.dp
                else -> 599.dp
            }

            LaunchedEffect(sideButtonScrollEvent?.id) {
                val event = sideButtonScrollEvent ?: return@LaunchedEffect
                val targetScroll = if (isWideTablet) rightPaneScrollState else portraitScrollState
                targetScroll.jumpPage(event.direction)
            }

            if (isWideTablet) {
                // Wide Tablet / Landscape: Locked Full-Height Left Preview Column & Independently Scrollable Right Controls Column
                Column(
                    modifier = Modifier
                        .testTag(UiTestTags.COVER_LAYOUT_WIDE)
                        .widthIn(max = containerMaxWidth)
                        .fillMaxSize()
                        .padding(start = 16.dp, end = 16.dp, top = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    CoverStatusBanners(
                        state = state,
                        callbacks = callbacks,
                        alignToWideSplit = true
                    )

                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        // Left Pane (55% width, Full-Height Card): Hero Preview + Quick Alignment
                        BoxWithConstraints(
                            modifier = Modifier
                                .weight(0.55f)
                                .fillMaxHeight()
                        ) {
                            val useSideBySideLandscapePreview =
                                isLandscapeViewport && maxHeight < 520.dp && maxWidth >= 340.dp

                            if (useSideBySideLandscapePreview) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(bottom = 12.dp)
                                        .background(EinkWhite)
                                        .border(2.dp, EinkBlack, RectangleShape)
                                        .padding(12.dp)
                                ) {
                                    LandscapeSideBySidePreviewContent(
                                        state = state,
                                        callbacks = callbacks,
                                        activeScaleMode = activeScaleMode,
                                        isAlignAdjustable = isAlignAdjustable,
                                        isVerticalAxis = isVerticalAxis,
                                        onOpenFullscreen = onOpenFullscreen
                                    )
                                }
                            } else {
                                val minHeightForLockedCard = if (isAlignAdjustable) 310.dp else 230.dp
                                val fitsWithoutScroll = maxHeight >= minHeightForLockedCard

                                val cardModifier = if (fitsWithoutScroll) {
                                    Modifier
                                        .fillMaxSize()
                                        .padding(bottom = 12.dp)
                                        .background(EinkWhite)
                                        .border(2.dp, EinkBlack, RectangleShape)
                                        .padding(12.dp)
                                } else {
                                    Modifier
                                        .fillMaxWidth()
                                        .verticalScroll(leftPaneScrollState)
                                        .padding(bottom = 12.dp)
                                        .background(EinkWhite)
                                        .border(2.dp, EinkBlack, RectangleShape)
                                        .padding(12.dp)
                                }

                                Column(modifier = cardModifier) {
                                    PreviewSectionContent(
                                        state = state,
                                        callbacks = callbacks,
                                        activeScaleMode = activeScaleMode,
                                        isAlignAdjustable = isAlignAdjustable,
                                        isVerticalAxis = isVerticalAxis,
                                        maxPreviewHeight = if (fitsWithoutScroll) 500.dp else 180.dp,
                                        maxPreviewWidthFraction = 1.0f,
                                        fillAvailableHeight = fitsWithoutScroll,
                                        onOpenFullscreen = onOpenFullscreen
                                    )
                                }
                            }
                        }

                        // Right Pane (45% width, Independently Scrollable): Framing & Position + Reading Progress + Primary CTA
                        Column(
                            modifier = Modifier
                                .weight(0.45f)
                                .fillMaxHeight()
                                .verticalScroll(rightPaneScrollState)
                                .padding(bottom = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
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
                                    activeCanvasOrientation = activeCanvasOrientation,
                                    callbacks = callbacks
                                )
                            }

                            if (!state.isEffectivePrivacyCoverActive) {
                                ReadingProgressControlsCard(
                                    renderConfig = state.renderConfig,
                                    bookProgress = activeBook?.readingProgress,
                                    hasActiveBook = activeBook != null,
                                    activeSourceId = activeBook?.sourceId,
                                    onToggleOverlay = callbacks.onToggleProgressOverlay,
                                    onStyleChange = callbacks.onProgressStyleChange,
                                    onFormatChange = callbacks.onProgressFormatChange,
                                    onPositionChange = callbacks.onProgressPositionChange
                                )
                            }

                            PrimarySyncCtaBlock(
                                isAppEnabled = state.isAppEnabled,
                                isSyncing = state.isSyncing,
                                isExcludedKeepPrevious = isExcludedKeepPrevious,
                                canSync = canSync,
                                lastSyncMillis = state.syncHistory.lastSyncedTimestampMillis,
                                isInSync = isInSync,
                                hasBook = hasSyncTarget,
                                onSyncNow = callbacks.onSyncNow
                            )
                        }
                    }
                }
            } else {
                // Compact / Portrait Layout: Whole Page Scrollable (Preview + Framing Card + Reading Progress + Bottom CTA)
                val isCompactMobile = maxWidth < 420.dp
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
                            .padding(
                                horizontal = if (isCompactMobile) 12.dp else 16.dp,
                                vertical = if (isCompactMobile) 12.dp else 16.dp
                            ),
                        verticalArrangement = Arrangement.spacedBy(if (isCompactMobile) 12.dp else 14.dp)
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
                                activeCanvasOrientation = activeCanvasOrientation,
                                callbacks = callbacks
                            )
                        }

                        if (!state.isEffectivePrivacyCoverActive) {
                            ReadingProgressControlsCard(
                                renderConfig = state.renderConfig,
                                bookProgress = activeBook?.readingProgress,
                                hasActiveBook = activeBook != null,
                                activeSourceId = activeBook?.sourceId,
                                onToggleOverlay = callbacks.onToggleProgressOverlay,
                                onStyleChange = callbacks.onProgressStyleChange,
                                onFormatChange = callbacks.onProgressFormatChange,
                                onPositionChange = callbacks.onProgressPositionChange
                            )
                        }

                        PrimarySyncCtaBlock(
                            isAppEnabled = state.isAppEnabled,
                            isSyncing = state.isSyncing,
                            isExcludedKeepPrevious = isExcludedKeepPrevious,
                            canSync = canSync,
                            lastSyncMillis = state.syncHistory.lastSyncedTimestampMillis,
                            isInSync = isInSync,
                            hasBook = hasSyncTarget,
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
    isExcludedKeepPrevious: Boolean,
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
        val showAppliedState = isAppEnabled && !isSyncing && !isExcludedKeepPrevious && canSync && isInSync
        BrutalistPrimaryButton(
            text = when {
                !isAppEnabled -> stringResource(R.string.banner_app_off_title)
                isSyncing -> stringResource(R.string.cover_cta_saving)
                isExcludedKeepPrevious -> stringResource(R.string.cover_cta_excluded_keep_previous)
                showAppliedState -> stringResource(R.string.cover_cta_applied)
                else -> stringResource(R.string.cover_cta_save_apply)
            },
            modifier = Modifier.testTag(UiTestTags.COVER_SYNC_CTA),
            iconRes = if (showAppliedState) R.drawable.ic_check else null,
            inverted = showAppliedState,
            enabled = isAppEnabled && !isSyncing && !isExcludedKeepPrevious && canSync,
            onClick = onSyncNow
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = formatSyncFooterText(
                isAppEnabled = isAppEnabled,
                isSyncing = isSyncing,
                lastSyncMillis = lastSyncMillis,
                isInSync = isInSync,
                hasBook = hasBook
            ),
            color = EinkBlack,
            fontFamily = GoogleSansFlex,
            fontWeight = FontWeight.SemiBold,
            fontSize = BooxTextSizes.Caption,
            letterSpacing = 0.5.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun formatSyncFooterText(
    isAppEnabled: Boolean,
    isSyncing: Boolean,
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
        !hasBook || isSyncing -> stringResource(R.string.cover_footer_last_sync, dayStr)
        isInSync -> stringResource(R.string.cover_footer_in_sync, dayStr)
        else -> stringResource(R.string.cover_footer_unsaved, dayStr)
    }
}
