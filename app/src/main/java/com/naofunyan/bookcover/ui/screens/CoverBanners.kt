package com.naofunyan.bookcover.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.naofunyan.bookcover.R
import com.naofunyan.bookcover.data.BookQueryResult
import com.naofunyan.bookcover.ui.UiTestTags
import com.naofunyan.bookcover.ui.theme.BooxTextSizes
import com.naofunyan.bookcover.ui.theme.GoogleSansFlex
import com.naofunyan.bookcover.ui.theme.BrutalistActionButton
import com.naofunyan.bookcover.ui.theme.BrutalistPrimaryButton
import com.naofunyan.bookcover.ui.theme.EinkBlack
import com.naofunyan.bookcover.ui.theme.EinkWhite
import java.util.Locale
import kotlin.math.roundToInt

@Composable
internal fun CoverStatusBanners(
    state: BookCoverUiState,
    callbacks: BookCoverCallbacks
) {
    if (!state.isAppEnabled) {
        AppDisabledCard(
            onTurnOn = { callbacks.onToggleAppEnabled(true) }
        )
    }
    if (!state.hasPermission) {
        PermissionOnboardingCard(
            storageFlavor = state.storageFlavor,
            permissionSummary = state.permissionSummary,
            onRequestPermission = callbacks.onRequestStoragePermission
        )
    } else if (!state.missingBookFolderPath.isNullOrBlank()) {
        MissingFolderAccessCard(
            folderPath = state.missingBookFolderPath,
            onGrantAccess = { callbacks.onGrantMissingFolder(state.missingBookFolderPath) }
        )
    } else if (state.isNotOwnerConflict) {
        NotOwnerConflictCard(
            isSyncing = state.isSyncing,
            onClearConflictingCover = callbacks.onClearConflictingCover,
            onRetrySync = callbacks.onSyncNow
        )
    } else if (state.bookResult is BookQueryResult.EmptyLibrary || state.bookResult is BookQueryResult.Error) {
        BookNoticeCard(
            bookResult = state.bookResult,
            isRefreshing = state.isRefreshing,
            onRefresh = callbacks.onRefresh,
            onOpenReadingApps = callbacks.onOpenReadingApps
        )
    }
}

@Composable
internal fun ReadingSubHeaderTicker(
    hasPermission: Boolean,
    bookResult: BookQueryResult?
) {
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
            mainText = stringResource(R.string.ticker_msg_waiting)
            authorText = null
            extBadge = null
        }
        else -> {
            badgeText = stringResource(R.string.ticker_badge_syncing)
            mainText = stringResource(R.string.ticker_msg_syncing)
            authorText = null
            extBadge = null
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(EinkWhite)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .height(IntrinsicSize.Min),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .background(EinkBlack)
                    .padding(horizontal = 10.dp, vertical = 4.dp),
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
            Spacer(modifier = Modifier.width(14.dp))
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
                val textMeasurer = rememberTextMeasurer()
                var maxWidthPx by remember { mutableIntStateOf(0) }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .onSizeChanged { size -> maxWidthPx = size.width }
                ) {
                    val displayTitle = remember(mainText, maxWidthPx, titleStyle) {
                        if (maxWidthPx <= 0) {
                            mainText
                        } else {
                            middleTruncateText(
                                text = mainText,
                                style = titleStyle,
                                maxWidthPx = maxWidthPx,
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

            if (bookResult is BookQueryResult.Success && bookResult.book.isHeuristic) {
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
                        text = stringResource(R.string.ticker_badge_best_guess),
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

@Composable
private fun BrutalistBannerCard(
    title: String,
    message: String,
    titleLetterSpacingSp: Float = 0f,
    spacingDp: Int = 8,
    actions: @Composable () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .border(2.dp, EinkBlack, RectangleShape)
            .background(EinkWhite)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(spacingDp.dp)
    ) {
        Text(
            text = title,
            color = EinkBlack,
            fontFamily = GoogleSansFlex,
            fontWeight = FontWeight.Bold,
            fontSize = BooxTextSizes.Title,
            letterSpacing = if (titleLetterSpacingSp > 0f) titleLetterSpacingSp.sp else androidx.compose.ui.unit.TextUnit.Unspecified
        )
        Text(
            text = message,
            color = EinkBlack,
            fontSize = BooxTextSizes.Body,
            lineHeight = 21.sp
        )
        actions()
    }
}

@Composable
private fun PermissionOnboardingCard(
    storageFlavor: String,
    permissionSummary: String,
    onRequestPermission: () -> Unit
) {
    BrutalistBannerCard(
        title = stringResource(R.string.banner_perm_title),
        message = if (storageFlavor == "play") {
            stringResource(R.string.banner_perm_play_body)
        } else {
            permissionSummary
        },
        titleLetterSpacingSp = 0.6f,
        spacingDp = 10
    ) {
        BrutalistPrimaryButton(
            text = if (storageFlavor == "play") {
                stringResource(R.string.banner_perm_play_cta)
            } else {
                stringResource(R.string.banner_perm_direct_cta)
            },
            onClick = onRequestPermission
        )
    }
}

@Composable
private fun AppDisabledCard(
    onTurnOn: () -> Unit
) {
    BrutalistBannerCard(
        title = stringResource(R.string.banner_app_off_title),
        message = stringResource(R.string.banner_app_off_body)
    ) {
        BrutalistPrimaryButton(
            text = stringResource(R.string.banner_app_off_cta),
            onClick = onTurnOn
        )
    }
}

@Composable
private fun NotOwnerConflictCard(
    isSyncing: Boolean,
    onClearConflictingCover: () -> Unit,
    onRetrySync: () -> Unit
) {
    BrutalistBannerCard(
        title = stringResource(R.string.banner_conflict_title),
        message = stringResource(R.string.banner_conflict_body)
    ) {
        BrutalistPrimaryButton(
            text = stringResource(R.string.banner_conflict_cta),
            enabled = !isSyncing,
            onClick = onClearConflictingCover
        )
        BrutalistActionButton(
            text = if (isSyncing) {
                stringResource(R.string.banner_conflict_retrying)
            } else {
                stringResource(R.string.banner_conflict_retry_now)
            },
            onClick = { if (!isSyncing) onRetrySync() },
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun MissingFolderAccessCard(
    folderPath: String,
    onGrantAccess: () -> Unit
) {
    BrutalistBannerCard(
        title = stringResource(R.string.banner_missing_folder_title),
        message = stringResource(R.string.banner_missing_folder_body, folderPath),
        titleLetterSpacingSp = 0.6f,
        spacingDp = 10
    ) {
        BrutalistPrimaryButton(
            text = stringResource(R.string.banner_missing_folder_cta),
            onClick = onGrantAccess,
            modifier = Modifier.testTag(UiTestTags.BANNER_MISSING_FOLDER)
        )
    }
}

@Composable
private fun BookNoticeCard(
    bookResult: BookQueryResult,
    isRefreshing: Boolean,
    onRefresh: () -> Unit,
    onOpenReadingApps: () -> Unit
) {
    val (title, message) = when (bookResult) {
        is BookQueryResult.EmptyLibrary ->
            stringResource(R.string.banner_notice_empty_title) to bookResult.diagnosticNote
        is BookQueryResult.Error ->
            stringResource(R.string.banner_notice_error_title) to bookResult.reason
        is BookQueryResult.Success -> return
    }

    BrutalistBannerCard(
        title = title,
        message = message
    ) {
        BrutalistActionButton(
            text = if (isRefreshing) {
                stringResource(R.string.common_checking)
            } else {
                stringResource(R.string.banner_notice_refresh)
            },
            onClick = { if (!isRefreshing) onRefresh() },
            modifier = Modifier.fillMaxWidth()
        )
        BrutalistActionButton(
            text = stringResource(R.string.banner_choose_reading_apps_cta),
            onClick = onOpenReadingApps,
            modifier = Modifier
                .fillMaxWidth()
                .testTag(UiTestTags.BANNER_CHOOSE_READING_APPS)
        )
    }
}
