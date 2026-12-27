package com.naofunyan.bookcover.ui.screens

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.naofunyan.bookcover.R
import com.naofunyan.bookcover.data.BookQueryResult
import com.naofunyan.bookcover.data.ReaderSourceIds
import com.naofunyan.bookcover.data.ReaderSourceStatus
import com.naofunyan.bookcover.preferences.BookExclusionMatch
import com.naofunyan.bookcover.preferences.HiddenBookBehavior
import com.naofunyan.bookcover.ui.UiTestTags
import com.naofunyan.bookcover.ui.theme.BooxTextSizes
import com.naofunyan.bookcover.ui.theme.GoogleSansFlex
import com.naofunyan.bookcover.ui.theme.EinkBlack
import com.naofunyan.bookcover.ui.theme.EinkDarkGray
import com.naofunyan.bookcover.ui.theme.EinkLightGray
import com.naofunyan.bookcover.ui.theme.EinkWhite
import com.naofunyan.bookcover.ui.theme.LocalBooxUiProfile
import java.util.Locale
import kotlin.math.roundToInt

internal fun resolveSingleEnabledReaderName(statuses: List<ReaderSourceStatus>): String? {
    val enabled = statuses.filter { it.isEnabled }
    return if (enabled.size == 1) enabled.first().displayName else null
}

@Composable
internal fun CoverStatusBanners(
    state: BookCoverUiState,
    callbacks: BookCoverCallbacks,
    alignToWideSplit: Boolean = false
) {
    if (!state.isAppEnabled) {
        AppDisabledCard()
    }
    if (state.isEffectivePrivacyCoverActive) {
        if (state.isAppEnabled) {
            if (state.renderConfig.privacyModeEnabled) {
                PrivacyModeBannerCard()
            } else {
                state.activeBookExclusion?.let { match ->
                    ExclusionBannerCard(
                        match = match,
                        behavior = HiddenBookBehavior.PRIVACY_COVER
                    )
                }
            }
        }
        if (state.storageFlavor != "play" && !state.hasPermission) {
            PermissionOnboardingCard(
                storageFlavor = state.storageFlavor,
                permissionSummary = state.permissionSummary,
                alignToWideSplit = alignToWideSplit,
                onRequestPermission = callbacks.onRequestStoragePermission
            )
        } else if (state.isNotOwnerConflict) {
            NotOwnerConflictCard(
                isSyncing = state.isSyncing,
                alignToWideSplit = alignToWideSplit,
                onClearConflictingCover = callbacks.onClearConflictingCover,
                onRetrySync = callbacks.onSyncNow
            )
        }
        return
    }
    if (state.isAppEnabled && state.activeBookExclusion != null) {
        ExclusionBannerCard(
            match = state.activeBookExclusion,
            behavior = HiddenBookBehavior.KEEP_PREVIOUS_COVER
        )
    }
    if (!state.hasPermission) {
        PermissionOnboardingCard(
            storageFlavor = state.storageFlavor,
            permissionSummary = state.permissionSummary,
            alignToWideSplit = alignToWideSplit,
            onRequestPermission = callbacks.onRequestStoragePermission
        )
    } else if (!state.missingBookFolderPath.isNullOrBlank()) {
        MissingFolderAccessCard(
            folderPath = state.missingBookFolderPath,
            alignToWideSplit = alignToWideSplit,
            onGrantAccess = { callbacks.onGrantMissingFolder(state.missingBookFolderPath) }
        )
    } else if (state.isNotOwnerConflict) {
        NotOwnerConflictCard(
            isSyncing = state.isSyncing,
            alignToWideSplit = alignToWideSplit,
            onClearConflictingCover = callbacks.onClearConflictingCover,
            onRetrySync = callbacks.onSyncNow
        )
    } else if (state.bookResult is BookQueryResult.EmptyLibrary || state.bookResult is BookQueryResult.Error) {
        BookNoticeCard(
            bookResult = state.bookResult,
            isRefreshing = state.isRefreshing,
            readerSourceStatuses = state.readerSourceStatuses,
            alignToWideSplit = alignToWideSplit,
            onRefresh = callbacks.onRefresh,
            onOpenReadingApps = callbacks.onOpenReadingApps
        )
    }
}

@Composable
internal fun ReadingSubHeaderTicker(
    hasPermission: Boolean,
    bookResult: BookQueryResult?,
    readerSourceStatuses: List<ReaderSourceStatus> = emptyList()
) {
    val singleReaderName = remember(readerSourceStatuses) {
        resolveSingleEnabledReaderName(readerSourceStatuses)
    }
    val useMiddleTruncation = hasPermission &&
        bookResult is BookQueryResult.Success &&
        bookResult.book.sourceId != ReaderSourceIds.READEST
    val booxUiProfile = LocalBooxUiProfile.current
    val isCompactMobile = booxUiProfile.effectiveWidthDp < 420f
    val isLandscape = booxUiProfile.isLandscape
    val badgeText: String
    val mainText: String
    val authorText: String?
    val extBadge: String?

    when {
        !hasPermission -> {
            badgeText = stringResource(R.string.ticker_badge_setup)
            mainText = stringResource(R.string.ticker_msg_setup)
            authorText = null
            extBadge = null
        }
        bookResult is BookQueryResult.Success && bookResult.book.sourceId == ReaderSourceIds.READEST -> {
            badgeText = stringResource(R.string.ticker_badge_reading)
            mainText = stringResource(R.string.ticker_msg_readest_cover)
            authorText = null
            extBadge = null
        }
        bookResult is BookQueryResult.Success -> {
            badgeText = stringResource(R.string.ticker_badge_reading)
            mainText = bookResult.book.title
            authorText = bookResult.book.authors.takeIf { it.isNotBlank() }
            extBadge = bookResult.book.extension.takeIf { it.isNotBlank() }?.let {
                ".${it.uppercase(Locale.US)}"
            }
        }
        bookResult is BookQueryResult.EmptyLibrary || bookResult is BookQueryResult.Error -> {
            badgeText = stringResource(R.string.ticker_badge_waiting)
            mainText = if (singleReaderName != null) {
                stringResource(R.string.ticker_msg_waiting_reader, singleReaderName)
            } else {
                stringResource(R.string.ticker_msg_waiting)
            }
            authorText = null
            extBadge = null
        }
        else -> {
            badgeText = stringResource(R.string.ticker_badge_syncing)
            mainText = if (singleReaderName != null) {
                stringResource(R.string.ticker_msg_syncing_reader, singleReaderName)
            } else {
                stringResource(R.string.ticker_msg_syncing)
            }
            authorText = null
            extBadge = null
        }
    }

    val density = LocalDensity.current
    val textMeasurer = rememberTextMeasurer()
    val showHeuristicBadge = bookResult is BookQueryResult.Success && bookResult.book.isHeuristic
    val heuristicLabel = if (showHeuristicBadge) {
        stringResource(R.string.ticker_badge_best_guess)
    } else {
        null
    }
    val rowHPad = if (isCompactMobile) 12.dp else 16.dp
    val leadingBadgeHPad = if (isCompactMobile) 8.dp else 10.dp
    val leadingSpacer = if (isCompactMobile) 10.dp else 14.dp
    val controlTextStyle = TextStyle(
        fontFamily = GoogleSansFlex,
        fontWeight = FontWeight.Bold,
        fontSize = BooxTextSizes.Control
    )
    val badgeTextWidthPx = remember(textMeasurer, badgeText, controlTextStyle) {
        textMeasurer.measure(
            text = badgeText,
            style = controlTextStyle,
            softWrap = false,
            maxLines = 1
        ).size.width
    }
    val heuristicTextWidthPx = remember(textMeasurer, heuristicLabel, controlTextStyle) {
        if (heuristicLabel == null) {
            0
        } else {
            textMeasurer.measure(
                text = heuristicLabel,
                style = controlTextStyle,
                softWrap = false,
                maxLines = 1
            ).size.width
        }
    }
    val extTextWidthPx = remember(textMeasurer, extBadge, controlTextStyle) {
        if (extBadge == null) {
            0
        } else {
            textMeasurer.measure(
                text = extBadge,
                style = controlTextStyle,
                softWrap = false,
                maxLines = 1
            ).size.width
        }
    }

    Column(
        modifier = Modifier
            .testTag(UiTestTags.COVER_READING_TICKER)
            .fillMaxWidth()
            .background(EinkWhite)
    ) {
        @Suppress("UnusedBoxWithConstraintsScope")
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val totalRowWidthPx = with(density) { maxWidth.toPx().toInt().coerceAtLeast(0) }
            val staticChromePx = with(density) {
                (rowHPad * 2 +
                    leadingBadgeHPad * 2 +
                    leadingSpacer +
                    (if (showHeuristicBadge) 8.dp + 16.dp + 3.dp else 0.dp) +
                    (if (extBadge != null) 10.dp + 20.dp + 3.dp else 0.dp)
                ).toPx().toInt()
            }
            val maxTitleWidthPx = (totalRowWidthPx - staticChromePx - badgeTextWidthPx - heuristicTextWidthPx - extTextWidthPx)
                .coerceAtLeast(0)

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        horizontal = rowHPad,
                        vertical = if (isCompactMobile || isLandscape) 9.dp else 12.dp
                    )
                    .height(IntrinsicSize.Min),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .background(EinkBlack)
                        .padding(
                            horizontal = leadingBadgeHPad,
                            vertical = 4.dp
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = badgeText,
                        color = EinkWhite,
                        fontFamily = GoogleSansFlex,
                        fontWeight = FontWeight.Bold,
                        fontSize = BooxTextSizes.Control
                    )
                }
                Spacer(modifier = Modifier.width(leadingSpacer))
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.Center
                ) {
                    val titleStyle = TextStyle(
                        color = EinkBlack,
                        fontFamily = GoogleSansFlex,
                        fontWeight = FontWeight.Bold,
                        fontSize = BooxTextSizes.Title
                    )
                    if (useMiddleTruncation) {
                        val displayTitle = remember(mainText, maxTitleWidthPx, titleStyle, textMeasurer) {
                            if (maxTitleWidthPx <= 0) {
                                mainText
                            } else {
                                middleTruncateText(
                                    text = mainText,
                                    style = titleStyle,
                                    maxWidthPx = maxTitleWidthPx,
                                    textMeasurer = textMeasurer
                                )
                            }
                        }
                        Text(
                            text = displayTitle,
                            style = titleStyle,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    } else {
                        Text(
                            text = mainText,
                            style = titleStyle,
                            lineHeight = 20.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (authorText != null) {
                        Text(
                            text = authorText,
                            color = EinkBlack,
                            fontFamily = GoogleSansFlex,
                            fontSize = BooxTextSizes.BodySecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                if (showHeuristicBadge && heuristicLabel != null) {
                    Spacer(modifier = Modifier.width(8.dp))
                    Box(
                        modifier = Modifier
                            .testTag(UiTestTags.TICKER_HEURISTIC_BADGE)
                            .fillMaxHeight()
                            .border(1.5.dp, EinkBlack, RectangleShape)
                            .background(EinkWhite)
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = heuristicLabel,
                            color = EinkBlack,
                            fontFamily = GoogleSansFlex,
                            fontWeight = FontWeight.Bold,
                            fontSize = BooxTextSizes.Control
                        )
                    }
                }

                if (extBadge != null) {
                    Spacer(modifier = Modifier.width(10.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .border(1.5.dp, EinkBlack, RectangleShape)
                            .background(EinkWhite)
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = extBadge,
                            color = EinkBlack,
                            fontFamily = GoogleSansFlex,
                            fontWeight = FontWeight.Bold,
                            fontSize = BooxTextSizes.Control
                        )
                    }
                }
            }
        }
        HorizontalDivider(thickness = 2.dp, color = EinkBlack)
    }
}

private fun middleTruncateText(
    text: String,
    style: TextStyle,
    maxWidthPx: Int,
    textMeasurer: TextMeasurer
): String {
    if (text.isEmpty() || maxWidthPx <= 0) return text
    val fullWidth = textMeasurer.measure(
        text = text,
        style = style,
        softWrap = false,
        maxLines = 1
    ).size.width
    if (fullWidth <= maxWidthPx) return text

    val ellipsis = "…"
    var low = 2
    var high = text.length - 1
    var best = ellipsis
    while (low <= high) {
        val mid = (low + high) / 2
        val tailLen = (mid * 0.4f).roundToInt().coerceAtLeast(1)
        val headLen = (mid - tailLen).coerceAtLeast(1)
        if (headLen + tailLen >= text.length) {
            high = mid - 1
            continue
        }
        var safeHeadLen = headLen
        while (safeHeadLen > 1 && Character.isHighSurrogate(text[safeHeadLen - 1])) {
            safeHeadLen--
        }
        var tailStart = text.length - tailLen
        while (tailStart < text.length - 1 && Character.isLowSurrogate(text[tailStart])) {
            tailStart++
        }
        val head = text.substring(0, safeHeadLen).trimEnd()
        val tail = text.substring(tailStart).trimStart()
        val candidate = "$head$ellipsis$tail"
        val candidateWidth = textMeasurer.measure(
            text = candidate,
            style = style,
            softWrap = false,
            maxLines = 1
        ).size.width
        if (candidateWidth <= maxWidthPx) {
            best = candidate
            low = mid + 1
        } else {
            high = mid - 1
        }
    }
    return best
}

private data class BannerActionSpec(
    val text: String,
    val onClick: () -> Unit,
    val enabled: Boolean = true,
    val testTag: String? = null
)

@Composable
private fun BannerButton(
    spec: BannerActionSpec,
    primary: Boolean,
    modifier: Modifier = Modifier,
    compactHorizontal: Boolean = false
) {
    val containerColor = when {
        !spec.enabled -> EinkLightGray
        primary -> EinkBlack
        else -> EinkWhite
    }
    val contentColor = when {
        !spec.enabled -> EinkDarkGray
        primary -> EinkWhite
        else -> EinkBlack
    }
    val borderColor = if (spec.enabled) EinkBlack else EinkDarkGray

    Row(
        modifier = modifier
            .then(spec.testTag?.let { Modifier.testTag(it) } ?: Modifier)
            .defaultMinSize(minHeight = if (compactHorizontal) 42.dp else 46.dp)
            .background(containerColor, RectangleShape)
            .border(2.dp, borderColor, RectangleShape)
            .clickable(enabled = spec.enabled, role = Role.Button, onClick = spec.onClick)
            .padding(
                horizontal = if (compactHorizontal) 8.dp else 14.dp,
                vertical = if (compactHorizontal) 8.dp else 10.dp
            ),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = spec.text,
            color = contentColor,
            fontFamily = GoogleSansFlex,
            fontWeight = FontWeight.Bold,
            fontSize = BooxTextSizes.Control,
            letterSpacing = if (compactHorizontal) 0.25.sp else 0.5.sp,
            textAlign = TextAlign.Center,
            lineHeight = if (compactHorizontal) 16.sp else 17.sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Suppress("UnusedBoxWithConstraintsScope")
@Composable
private fun BrutalistBannerCard(
    title: String,
    message: String,
    modifier: Modifier = Modifier,
    primaryAction: BannerActionSpec? = null,
    secondaryAction: BannerActionSpec? = null,
    alignToWideSplit: Boolean = false,
    titleLetterSpacingSp: Float = 0f,
    spacingDp: Int = 10
) {
    val isLandscape = LocalBooxUiProfile.current.isLandscape
    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .border(2.dp, EinkBlack, RectangleShape)
            .background(EinkWhite)
            .padding(horizontal = 14.dp, vertical = if (isLandscape) 10.dp else 14.dp)
    ) {
        val splitGap = 14.dp
        val outerRowWidth = maxWidth + 28.dp
        val wideLeftSlotWidth = ((outerRowWidth - splitGap) * 0.55f - 14.dp).coerceAtLeast(120.dp)
        val wideRightSlotWidth = (maxWidth - wideLeftSlotWidth - splitGap).coerceAtLeast(120.dp)

        val titleLetterSpacing = if (titleLetterSpacingSp > 0f) {
            titleLetterSpacingSp.sp
        } else {
            androidx.compose.ui.unit.TextUnit.Unspecified
        }
        val renderCopy: @Composable (Modifier) -> Unit = { copyModifier ->
            Column(
                modifier = copyModifier,
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = title,
                    color = EinkBlack,
                    fontFamily = GoogleSansFlex,
                    fontWeight = FontWeight.Bold,
                    fontSize = BooxTextSizes.Title,
                    letterSpacing = titleLetterSpacing
                )
                Text(
                    text = message,
                    color = EinkBlack,
                    fontSize = BooxTextSizes.Body,
                    lineHeight = 21.sp
                )
            }
        }

        if (primaryAction == null) {
            renderCopy(Modifier.fillMaxWidth())
        } else if (secondaryAction == null) {
            if (maxWidth >= 520.dp) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    renderCopy(Modifier.weight(1f))
                    BannerButton(
                        spec = primaryAction,
                        primary = true,
                        modifier = Modifier.widthIn(min = 160.dp, max = 260.dp)
                    )
                }
            } else {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(spacingDp.dp)
                ) {
                    renderCopy(Modifier.fillMaxWidth())
                    BannerButton(
                        spec = primaryAction,
                        primary = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        } else {
            when {
                maxWidth >= 760.dp -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(if (alignToWideSplit) splitGap else 16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        renderCopy(
                            if (alignToWideSplit) Modifier.width(wideLeftSlotWidth) else Modifier.weight(1f)
                        )
                        Row(
                            modifier = Modifier
                                .width(if (alignToWideSplit) wideRightSlotWidth else 340.dp)
                                .height(IntrinsicSize.Min),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            BannerButton(
                                spec = primaryAction,
                                primary = true,
                                compactHorizontal = true,
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                            )
                            BannerButton(
                                spec = secondaryAction,
                                primary = false,
                                compactHorizontal = true,
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                            )
                        }
                    }
                }
                maxWidth >= 480.dp -> {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(spacingDp.dp)
                    ) {
                        renderCopy(Modifier.fillMaxWidth())
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(IntrinsicSize.Min),
                            horizontalArrangement = Arrangement.spacedBy(if (alignToWideSplit) splitGap else 10.dp)
                        ) {
                            BannerButton(
                                spec = primaryAction,
                                primary = true,
                                modifier = Modifier
                                    .then(if (alignToWideSplit) Modifier.width(wideLeftSlotWidth) else Modifier.weight(1f))
                                    .fillMaxHeight()
                            )
                            BannerButton(
                                spec = secondaryAction,
                                primary = false,
                                modifier = Modifier
                                    .then(if (alignToWideSplit) Modifier.width(wideRightSlotWidth) else Modifier.weight(1f))
                                    .fillMaxHeight()
                            )
                        }
                    }
                }
                else -> {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(spacingDp.dp)
                    ) {
                        renderCopy(Modifier.fillMaxWidth())
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            BannerButton(
                                spec = primaryAction,
                                primary = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            BannerButton(
                                spec = secondaryAction,
                                primary = false,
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
private fun PermissionOnboardingCard(
    storageFlavor: String,
    permissionSummary: String,
    alignToWideSplit: Boolean = false,
    onRequestPermission: () -> Unit
) {
    BrutalistBannerCard(
        title = stringResource(R.string.banner_perm_title),
        message = if (storageFlavor == "play") {
            stringResource(R.string.banner_perm_play_body)
        } else {
            permissionSummary
        },
        primaryAction = BannerActionSpec(
            text = if (storageFlavor == "play") {
                stringResource(R.string.banner_perm_play_cta)
            } else {
                stringResource(R.string.banner_perm_direct_cta)
            },
            onClick = onRequestPermission
        ),
        alignToWideSplit = alignToWideSplit,
        titleLetterSpacingSp = 0.6f,
        spacingDp = 10
    )
}

@Suppress("UnusedBoxWithConstraintsScope")
@Composable
private fun CompactStatusBannerCard(
    title: String,
    message: String,
    modifier: Modifier = Modifier
) {
    val isLandscape = LocalBooxUiProfile.current.isLandscape
    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .border(2.dp, EinkBlack, RectangleShape)
            .background(EinkWhite)
            .padding(horizontal = 14.dp, vertical = if (isLandscape) 10.dp else 12.dp)
    ) {
        val titleBadge: @Composable () -> Unit = {
            Box(
                modifier = Modifier
                    .background(EinkBlack)
                    .padding(horizontal = 9.dp, vertical = 4.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = title,
                    color = EinkWhite,
                    fontFamily = GoogleSansFlex,
                    fontWeight = FontWeight.Bold,
                    fontSize = BooxTextSizes.SectionHeader,
                    letterSpacing = 0.5.sp,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
        val bodyText: @Composable (Modifier) -> Unit = { textModifier ->
            Text(
                text = message,
                color = EinkBlack,
                fontFamily = GoogleSansFlex,
                fontWeight = FontWeight.Medium,
                fontSize = BooxTextSizes.Body,
                lineHeight = 20.sp,
                modifier = textModifier
            )
        }
        if (maxWidth >= 480.dp) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                titleBadge()
                bodyText(Modifier.weight(1f))
            }
        } else {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                titleBadge()
                bodyText(Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable
private fun AppDisabledCard() {
    CompactStatusBannerCard(
        title = stringResource(R.string.banner_app_off_title),
        message = stringResource(R.string.banner_app_off_body)
    )
}

@Composable
private fun PrivacyModeBannerCard() {
    CompactStatusBannerCard(
        title = stringResource(R.string.banner_privacy_title),
        message = stringResource(R.string.banner_privacy_body),
        modifier = Modifier.testTag(UiTestTags.COVER_PRIVACY_BANNER)
    )
}

@Composable
private fun ExclusionBannerCard(
    match: BookExclusionMatch,
    behavior: HiddenBookBehavior
) {
    val title = when (match) {
        is BookExclusionMatch.HiddenBook -> stringResource(R.string.banner_excluded_book_title)
        is BookExclusionMatch.IgnoredFolder -> stringResource(R.string.banner_excluded_folder_title)
        is BookExclusionMatch.IgnoredFormat -> stringResource(R.string.banner_excluded_format_title, match.extension)
    }
    val message = stringResource(
        if (behavior == HiddenBookBehavior.PRIVACY_COVER) {
            R.string.banner_excluded_body_privacy_cover
        } else {
            R.string.banner_excluded_body_keep_previous
        }
    )
    CompactStatusBannerCard(
        title = title,
        message = message,
        modifier = Modifier.testTag(UiTestTags.COVER_EXCLUSION_BANNER)
    )
}

@Composable
private fun NotOwnerConflictCard(
    isSyncing: Boolean,
    alignToWideSplit: Boolean = false,
    onClearConflictingCover: () -> Unit,
    onRetrySync: () -> Unit
) {
    BrutalistBannerCard(
        title = stringResource(R.string.banner_conflict_title),
        message = stringResource(R.string.banner_conflict_body),
        primaryAction = BannerActionSpec(
            text = stringResource(R.string.banner_conflict_cta),
            enabled = !isSyncing,
            onClick = onClearConflictingCover
        ),
        secondaryAction = BannerActionSpec(
            text = if (isSyncing) {
                stringResource(R.string.banner_conflict_retrying)
            } else {
                stringResource(R.string.banner_conflict_retry_now)
            },
            enabled = !isSyncing,
            onClick = onRetrySync
        ),
        alignToWideSplit = alignToWideSplit
    )
}

@Composable
private fun MissingFolderAccessCard(
    folderPath: String,
    alignToWideSplit: Boolean = false,
    onGrantAccess: () -> Unit
) {
    BrutalistBannerCard(
        title = stringResource(R.string.banner_missing_folder_title),
        message = stringResource(R.string.banner_missing_folder_body, folderPath),
        primaryAction = BannerActionSpec(
            text = stringResource(R.string.banner_missing_folder_cta),
            onClick = onGrantAccess,
            testTag = UiTestTags.BANNER_MISSING_FOLDER
        ),
        alignToWideSplit = alignToWideSplit,
        titleLetterSpacingSp = 0.6f,
        spacingDp = 10
    )
}

@Composable
private fun BookNoticeCard(
    bookResult: BookQueryResult,
    isRefreshing: Boolean,
    readerSourceStatuses: List<ReaderSourceStatus> = emptyList(),
    alignToWideSplit: Boolean = false,
    onRefresh: () -> Unit,
    onOpenReadingApps: () -> Unit
) {
    val singleReaderName = remember(readerSourceStatuses) {
        resolveSingleEnabledReaderName(readerSourceStatuses)
    }
    val noReadersEnabled = remember(readerSourceStatuses) {
        readerSourceStatuses.isNotEmpty() && readerSourceStatuses.none { it.isEnabled }
    }
    val (title, message) = when (bookResult) {
        is BookQueryResult.EmptyLibrary -> {
            val emptyTitle = if (noReadersEnabled) {
                stringResource(R.string.settings_reading_apps_none_enabled_title)
            } else {
                stringResource(R.string.banner_notice_empty_title)
            }
            emptyTitle to bookResult.diagnosticNote
        }
        is BookQueryResult.Error -> {
            val errorTitle = if (singleReaderName != null) {
                stringResource(R.string.banner_notice_error_title_reader, singleReaderName.uppercase(Locale.US))
            } else {
                stringResource(R.string.banner_notice_error_title)
            }
            errorTitle to bookResult.reason
        }
        is BookQueryResult.Success -> return
    }

    val refreshAction = BannerActionSpec(
        text = if (isRefreshing) {
            stringResource(R.string.common_checking)
        } else {
            stringResource(R.string.banner_notice_refresh)
        },
        enabled = !isRefreshing,
        onClick = onRefresh
    )
    val readingAppsAction = BannerActionSpec(
        text = stringResource(R.string.banner_choose_reading_apps_cta),
        onClick = onOpenReadingApps,
        testTag = UiTestTags.BANNER_CHOOSE_READING_APPS
    )

    val (primaryAction, secondaryAction) = if (bookResult is BookQueryResult.EmptyLibrary && noReadersEnabled) {
        readingAppsAction to refreshAction
    } else {
        refreshAction to readingAppsAction
    }

    BrutalistBannerCard(
        title = title,
        message = message,
        primaryAction = primaryAction,
        secondaryAction = secondaryAction,
        alignToWideSplit = alignToWideSplit,
        spacingDp = 10
    )
}
