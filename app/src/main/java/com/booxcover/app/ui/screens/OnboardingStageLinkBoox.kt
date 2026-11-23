package com.booxcover.app.ui.screens

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.booxcover.app.R
import com.booxcover.app.ui.UiTestTags
import com.booxcover.app.ui.theme.AtkinsonHyperlegible
import com.booxcover.app.ui.theme.EinkBlack
import com.booxcover.app.ui.theme.EinkDarkGray
import com.booxcover.app.ui.theme.EinkLightGray
import com.booxcover.app.ui.theme.EinkWhite
import com.booxcover.app.writer.ScreensaverWriter

@Composable
internal fun OnboardingStageLinkBoox(
    hasStoragePermission: Boolean,
    isCoverReady: Boolean,
    isNotOwnerConflict: Boolean,
    isGeneratingStarter: Boolean,
    starterError: String?,
    starterSyncedFromBook: Boolean,
    starterThumbnail: Bitmap?,
    hasActiveBook: Boolean,
    fileSizeBytes: Long,
    hasOpenedBooxSettings: Boolean,
    wallpaperSignalState: WallpaperSignalState,
    onRetryGenerateStarter: () -> Unit,
    onClearConflictingCover: () -> Unit,
    onGoToStep1: () -> Unit,
    onOpenBooxSettings: () -> Unit,
    onConfirmSelected: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        BooxScreensaverMockupCard()
        LinkBooxInstructionsContent(
            hasStoragePermission = hasStoragePermission,
            isCoverReady = isCoverReady,
            isNotOwnerConflict = isNotOwnerConflict,
            isGeneratingStarter = isGeneratingStarter,
            starterError = starterError,
            starterSyncedFromBook = starterSyncedFromBook,
            starterThumbnail = starterThumbnail,
            hasActiveBook = hasActiveBook,
            fileSizeBytes = fileSizeBytes,
            hasOpenedBooxSettings = hasOpenedBooxSettings,
            wallpaperSignalState = wallpaperSignalState,
            onRetryGenerateStarter = onRetryGenerateStarter,
            onClearConflictingCover = onClearConflictingCover,
            onGoToStep1 = onGoToStep1,
            onOpenBooxSettings = onOpenBooxSettings,
            onConfirmSelected = onConfirmSelected
        )
    }
}

@Composable
private fun InitialCoverStatusStrip(
    hasStoragePermission: Boolean,
    isCoverReady: Boolean,
    isNotOwnerConflict: Boolean,
    isGeneratingStarter: Boolean,
    starterError: String?,
    starterSyncedFromBook: Boolean,
    starterThumbnail: Bitmap?,
    hasActiveBook: Boolean,
    fileSizeBytes: Long,
    wallpaperSignalState: WallpaperSignalState,
    onRetryGenerateStarter: () -> Unit,
    onClearConflictingCover: () -> Unit,
    onGoToStep1: () -> Unit
) {
    val needsAccessFirst = !isCoverReady && !isNotOwnerConflict && !hasStoragePermission && !isGeneratingStarter && starterError == null
    when {
        isGeneratingStarter -> {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(EinkBlack, RectangleShape)
                    .border(2.dp, EinkBlack, RectangleShape)
                    .padding(horizontal = 14.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    painter = painterResource(id = R.drawable.ic_bolt),
                    contentDescription = null,
                    tint = EinkWhite,
                    modifier = Modifier.size(18.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.onboarding_creating_title),
                        color = EinkWhite,
                        fontFamily = AtkinsonHyperlegible,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        letterSpacing = 0.6.sp
                    )
                    Text(
                        text = stringResource(R.string.onboarding_creating_subtitle, ScreensaverWriter.DISPLAY_RELATIVE_PATH),
                        color = EinkLightGray,
                        fontFamily = AtkinsonHyperlegible,
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        needsAccessFirst -> {
            TactileBox(modifier = Modifier.fillMaxWidth(), shadowOffset = 3.dp) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(EinkLightGray, RectangleShape)
                        .border(2.dp, EinkBlack, RectangleShape)
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = stringResource(R.string.onboarding_need_step1_notice),
                        color = EinkBlack,
                        fontFamily = AtkinsonHyperlegible,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        lineHeight = 20.sp
                    )
                    TactileActionButton(
                        text = stringResource(R.string.onboarding_go_step1_cta),
                        onClick = onGoToStep1,
                        isInverted = false,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        (isNotOwnerConflict || starterError != null) && !isCoverReady -> {
            TactileBox(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(UiTestTags.ONBOARDING_CONFLICT_BANNER),
                shadowOffset = 3.dp
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(EinkLightGray, RectangleShape)
                        .border(2.dp, EinkBlack, RectangleShape)
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = stringResource(
                            if (isNotOwnerConflict) {
                                R.string.onboarding_conflict_error_title
                            } else {
                                R.string.onboarding_create_error_title
                            }
                        ),
                        color = EinkBlack,
                        fontFamily = AtkinsonHyperlegible,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        letterSpacing = 0.5.sp
                    )
                    Text(
                        text = if (isNotOwnerConflict) {
                            stringResource(R.string.onboarding_conflict_error_body)
                        } else {
                            starterError.orEmpty()
                        },
                        color = EinkDarkGray,
                        fontFamily = AtkinsonHyperlegible,
                        fontSize = 14.sp,
                        lineHeight = 20.sp
                    )
                    if (isNotOwnerConflict) {
                        TactileActionButton(
                            text = stringResource(R.string.onboarding_clear_conflict_cta),
                            onClick = onClearConflictingCover,
                            isInverted = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag(UiTestTags.ONBOARDING_CLEAR_CONFLICT_CTA)
                        )
                    }
                    TactileActionButton(
                        text = stringResource(R.string.onboarding_retry_create_cta),
                        onClick = onRetryGenerateStarter,
                        isInverted = !isNotOwnerConflict,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        isCoverReady -> {
            val kbLabel = if (fileSizeBytes > 0L) {
                stringResource(R.string.common_size_kb, (fileSizeBytes / 1024L).coerceAtLeast(1L))
            } else {
                stringResource(R.string.onboarding_ready_badge)
            }
            val isSyncedFromBook = hasActiveBook || starterSyncedFromBook
            val isDetected = wallpaperSignalState == WallpaperSignalState.DETECTED
            val isNotDetected = wallpaperSignalState == WallpaperSignalState.NOT_DETECTED

            TactileBox(modifier = Modifier.fillMaxWidth(), shadowOffset = 3.dp) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Min)
                        .background(EinkWhite, RectangleShape)
                        .border(2.dp, EinkBlack, RectangleShape)
                ) {
                    Box(
                        modifier = Modifier
                            .width(80.dp)
                            .fillMaxHeight()
                            .defaultMinSize(minHeight = 104.dp)
                            .background(if (starterThumbnail != null) EinkLightGray else EinkBlack)
                    ) {
                        if (starterThumbnail != null) {
                            val starterImage = remember(starterThumbnail) { starterThumbnail.asImageBitmap() }
                            Image(
                                bitmap = starterImage,
                                contentDescription = ScreensaverWriter.DISPLAY_RELATIVE_PATH,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Icon(
                                painter = painterResource(id = R.drawable.ic_check),
                                contentDescription = null,
                                tint = EinkWhite,
                                modifier = Modifier
                                    .size(18.dp)
                                    .align(Alignment.Center)
                            )
                        }
                    }

                    Box(
                        modifier = Modifier
                            .width(2.dp)
                            .fillMaxHeight()
                            .background(EinkBlack)
                    )

                    when {
                        isDetected -> {
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .background(EinkBlack)
                                    .padding(horizontal = 12.dp, vertical = 9.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Icon(
                                            painter = painterResource(id = R.drawable.ic_check),
                                            contentDescription = null,
                                            tint = EinkWhite,
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Text(
                                            text = stringResource(R.string.onboarding_wallpaper_detected_title),
                                            color = EinkWhite,
                                            fontFamily = AtkinsonHyperlegible,
                                            fontWeight = FontWeight.ExtraBold,
                                            fontSize = 13.sp,
                                            letterSpacing = 0.5.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Text(
                                        text = stringResource(R.string.onboarding_wallpaper_detected_body),
                                        color = EinkLightGray,
                                        fontFamily = AtkinsonHyperlegible,
                                        fontSize = 13.sp,
                                        lineHeight = 18.sp
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .border(1.dp, EinkWhite, RectangleShape)
                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                ) {
                                    Text(
                                        text = kbLabel,
                                        color = EinkWhite,
                                        fontFamily = AtkinsonHyperlegible,
                                        fontSize = 11.sp
                                    )
                                }
                            }
                        }

                        isNotDetected -> {
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .background(EinkLightGray)
                                    .padding(horizontal = 12.dp, vertical = 9.dp),
                                verticalArrangement = Arrangement.Center
                            ) {
                                Text(
                                    text = stringResource(R.string.onboarding_wallpaper_not_detected_title),
                                    color = EinkBlack,
                                    fontFamily = AtkinsonHyperlegible,
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 13.sp,
                                    letterSpacing = 0.5.sp
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = stringResource(R.string.onboarding_wallpaper_not_detected_body),
                                    color = EinkDarkGray,
                                    fontFamily = AtkinsonHyperlegible,
                                    fontSize = 13.sp,
                                    lineHeight = 18.sp
                                )
                            }
                        }

                        else -> {
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .background(EinkWhite)
                                    .padding(horizontal = 12.dp, vertical = 9.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(
                                    modifier = Modifier.weight(1f).padding(end = 8.dp),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text(
                                        text = stringResource(
                                            R.string.onboarding_cover_ready_line,
                                            ScreensaverWriter.DISPLAY_RELATIVE_PATH,
                                            stringResource(R.string.common_ready)
                                        ),
                                        color = EinkBlack,
                                        fontFamily = AtkinsonHyperlegible,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 14.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (isSyncedFromBook) {
                                        Text(
                                            text = stringResource(R.string.onboarding_synced_book_subtitle),
                                            color = EinkDarkGray,
                                            fontFamily = AtkinsonHyperlegible,
                                            fontSize = 13.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                Text(
                                    text = kbLabel,
                                    color = EinkDarkGray,
                                    fontFamily = AtkinsonHyperlegible,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LinkBooxInstructionsContent(
    hasStoragePermission: Boolean,
    isCoverReady: Boolean,
    isNotOwnerConflict: Boolean,
    isGeneratingStarter: Boolean,
    starterError: String?,
    starterSyncedFromBook: Boolean,
    starterThumbnail: Bitmap?,
    hasActiveBook: Boolean,
    fileSizeBytes: Long,
    hasOpenedBooxSettings: Boolean,
    wallpaperSignalState: WallpaperSignalState,
    onRetryGenerateStarter: () -> Unit,
    onClearConflictingCover: () -> Unit,
    onGoToStep1: () -> Unit,
    onOpenBooxSettings: () -> Unit,
    onConfirmSelected: () -> Unit
) {
    val needsAccessFirst = !isCoverReady && !isNotOwnerConflict && !hasStoragePermission && !isGeneratingStarter && starterError == null
    val canOpenBooxWallpaper = isCoverReady && !isGeneratingStarter
    val isSignalDetected = wallpaperSignalState == WallpaperSignalState.DETECTED
    val isNoSignal = wallpaperSignalState == WallpaperSignalState.NOT_DETECTED

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(13.dp)
    ) {
        Text(
            text = stringResource(R.string.onboarding_step2_eyebrow),
            color = EinkDarkGray,
            fontFamily = AtkinsonHyperlegible,
            fontWeight = FontWeight.Bold,
            fontSize = 12.sp,
            letterSpacing = 1.2.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )

        Text(
            text = stringResource(R.string.onboarding_step2_title),
            color = EinkBlack,
            fontFamily = AtkinsonHyperlegible,
            fontWeight = FontWeight.ExtraBold,
            fontSize = 22.sp,
            lineHeight = 27.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            NumberedInstructionRow(number = "1", text = stringResource(R.string.onboarding_step2_rule1))
            NumberedInstructionRow(number = "2", text = stringResource(R.string.onboarding_step2_rule2))
            NumberedInstructionRow(number = "3", text = stringResource(R.string.onboarding_step2_rule3))
        }

        InitialCoverStatusStrip(
            hasStoragePermission = hasStoragePermission,
            isCoverReady = isCoverReady,
            isNotOwnerConflict = isNotOwnerConflict,
            isGeneratingStarter = isGeneratingStarter,
            starterError = starterError,
            starterSyncedFromBook = starterSyncedFromBook,
            starterThumbnail = starterThumbnail,
            hasActiveBook = hasActiveBook,
            fileSizeBytes = fileSizeBytes,
            wallpaperSignalState = wallpaperSignalState,
            onRetryGenerateStarter = onRetryGenerateStarter,
            onClearConflictingCover = onClearConflictingCover,
            onGoToStep1 = onGoToStep1
        )

        TactilePrimaryButton(
            text = stringResource(
                when {
                    !canOpenBooxWallpaper && !needsAccessFirst && !isNotOwnerConflict && starterError == null -> R.string.onboarding_wait_creating_cta
                    isNoSignal -> R.string.onboarding_open_boox_again_cta
                    else -> R.string.onboarding_open_boox_wallpaper_cta
                }
            ),
            onClick = onOpenBooxSettings,
            enabled = canOpenBooxWallpaper,
            trailingIconRes = if (canOpenBooxWallpaper) R.drawable.ic_arrow_forward else null,
            inverted = isSignalDetected
        )

        TactilePrimaryButton(
            text = stringResource(
                when {
                    isSignalDetected -> R.string.onboarding_continue_step3_cta
                    hasOpenedBooxSettings -> R.string.onboarding_selected_done_cta
                    else -> R.string.onboarding_already_selected_cta
                }
            ),
            onClick = onConfirmSelected,
            modifier = Modifier.testTag(UiTestTags.ONBOARDING_CONFIRM_STEP2),
            enabled = canOpenBooxWallpaper,
            leadingIconRes = null,
            inverted = !isSignalDetected
        )
    }
}

@Composable
private fun NumberedInstructionRow(number: String, text: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(24.dp)
                .background(EinkBlack, RectangleShape),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = number,
                color = EinkWhite,
                fontFamily = AtkinsonHyperlegible,
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp
            )
        }
        Text(
            text = text,
            color = EinkBlack,
            fontFamily = AtkinsonHyperlegible,
            fontSize = 15.sp,
            lineHeight = 21.sp,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun BooxScreensaverMockupCard() {
    TactileBox(modifier = Modifier.fillMaxWidth(), shadowOffset = 3.dp) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(EinkWhite, RectangleShape)
                .border(2.dp, EinkBlack, RectangleShape)
        ) {
            Image(
                painter = painterResource(id = R.drawable.onboarding_boox_link_diagram),
                contentDescription = stringResource(R.string.onboarding_step2_title),
                contentScale = ContentScale.FillWidth,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(EinkLightGray)
            )
        }
    }
}

