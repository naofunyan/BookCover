package com.booxcover.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.booxcover.app.R
import com.booxcover.app.data.BookQueryResult
import com.booxcover.app.ui.theme.AtkinsonHyperlegible
import com.booxcover.app.ui.theme.BrutalistActionButton
import com.booxcover.app.ui.theme.BrutalistPrimaryButton
import com.booxcover.app.ui.theme.EinkBlack
import com.booxcover.app.ui.theme.EinkWhite
import java.util.Locale
import kotlin.math.roundToInt

@Composable
internal fun CoverStatusBanners(
    state: BooxCoverUiState,
    callbacks: BooxCoverCallbacks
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
            onRefresh = callbacks.onRefresh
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
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .background(EinkBlack)
                        .padding(horizontal = 9.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = badgeText,
                        color = EinkWhite,
                        fontFamily = AtkinsonHyperlegible,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp
                    )
                }
                Spacer(modifier = Modifier.width(14.dp))
                Column(
                    modifier = Modifier.weight(1f)
                ) {
                    val titleStyle = TextStyle(
                        color = EinkBlack,
                        fontFamily = AtkinsonHyperlegible,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp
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
                            fontFamily = AtkinsonHyperlegible,
                            fontSize = 13.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            if (extBadge != null) {
                Spacer(modifier = Modifier.width(10.dp))
                Box(
                    modifier = Modifier
                        .border(1.5.dp, EinkBlack, RectangleShape)
                        .background(EinkWhite)
                        .padding(horizontal = 9.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = extBadge,
                        color = EinkBlack,
                        fontFamily = AtkinsonHyperlegible,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp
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
private fun PermissionOnboardingCard(
    storageFlavor: String,
    permissionSummary: String,
    onRequestPermission: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .border(2.dp, EinkBlack, RectangleShape)
            .background(EinkWhite)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = stringResource(R.string.banner_perm_title),
            color = EinkBlack,
            fontFamily = AtkinsonHyperlegible,
            fontWeight = FontWeight.Bold,
            fontSize = 12.sp,
            letterSpacing = 0.6.sp
        )
        Text(
            text = if (storageFlavor == "play") {
                stringResource(R.string.banner_perm_play_body)
            } else {
                permissionSummary
            },
            color = EinkBlack,
            fontSize = 13.sp,
            lineHeight = 18.sp
        )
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
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .border(2.dp, EinkBlack, RectangleShape)
            .background(EinkWhite)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = stringResource(R.string.banner_app_off_title),
            color = EinkBlack,
            fontFamily = AtkinsonHyperlegible,
            fontWeight = FontWeight.Bold,
            fontSize = 12.sp
        )
        Text(
            text = stringResource(R.string.banner_app_off_body),
            color = EinkBlack,
            fontSize = 13.sp,
            lineHeight = 18.sp
        )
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
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .border(2.dp, EinkBlack, RectangleShape)
            .background(EinkWhite)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = stringResource(R.string.banner_conflict_title),
            color = EinkBlack,
            fontFamily = AtkinsonHyperlegible,
            fontWeight = FontWeight.Bold,
            fontSize = 12.sp
        )
        Text(
            text = stringResource(R.string.banner_conflict_body),
            color = EinkBlack,
            fontSize = 13.sp,
            lineHeight = 18.sp
        )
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
            isInverted = false,
            onClick = { if (!isSyncing) onRetrySync() },
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun BookNoticeCard(
    bookResult: BookQueryResult,
    isRefreshing: Boolean,
    onRefresh: () -> Unit
) {
    val title = if (bookResult is BookQueryResult.EmptyLibrary) {
        stringResource(R.string.banner_notice_empty_title)
    } else {
        stringResource(R.string.banner_notice_error_title)
    }
    val message = when (bookResult) {
        is BookQueryResult.EmptyLibrary -> bookResult.diagnosticNote
        is BookQueryResult.Error -> bookResult.reason
        else -> ""
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .border(2.dp, EinkBlack, RectangleShape)
            .background(EinkWhite)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = title,
            color = EinkBlack,
            fontFamily = AtkinsonHyperlegible,
            fontWeight = FontWeight.Bold,
            fontSize = 12.sp
        )
        Text(
            text = message,
            color = EinkBlack,
            fontSize = 13.sp,
            lineHeight = 18.sp
        )
        BrutalistActionButton(
            text = if (isRefreshing) {
                stringResource(R.string.common_checking)
            } else {
                stringResource(R.string.banner_notice_refresh)
            },
            isInverted = false,
            onClick = { if (!isRefreshing) onRefresh() },
            modifier = Modifier.fillMaxWidth()
        )
    }
}
