package com.naofunyan.bookcover.ui.screens

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.naofunyan.bookcover.R
import com.naofunyan.bookcover.ui.UiTestTags
import com.naofunyan.bookcover.ui.theme.BooxTextSizes
import com.naofunyan.bookcover.ui.theme.GoogleSansFlex
import com.naofunyan.bookcover.ui.theme.BrutalistShadowBox
import com.naofunyan.bookcover.ui.theme.EinkBlack
import com.naofunyan.bookcover.ui.theme.EinkDarkGray
import com.naofunyan.bookcover.ui.theme.EinkWhite
import com.naofunyan.bookcover.writer.ScreensaverWriter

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
    isLinkConfirmed: Boolean = false,
    wallpaperSignalState: WallpaperSignalState,
    onRetryGenerateStarter: () -> Unit,
    onClearConflictingCover: () -> Unit,
    onGoToStep1: () -> Unit,
    onOpenBooxSettings: () -> Unit,
    onConfirmSelected: () -> Unit,
    isCompactMobile: Boolean = false,
    isTwoColumn: Boolean = false
) {
    val needsAccessFirst = !isCoverReady && !isNotOwnerConflict && !hasStoragePermission && !isGeneratingStarter && starterError == null

    if (isTwoColumn) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(24.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier.weight(1.0f),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                BooxScreensaverMockupCard()
                InitialCoverStatusStrip(
                    isCoverReady = isCoverReady,
                    isNotOwnerConflict = isNotOwnerConflict,
                    isGeneratingStarter = isGeneratingStarter,
                    needsAccessFirst = needsAccessFirst,
                    starterError = starterError,
                    starterSyncedFromBook = starterSyncedFromBook,
                    starterThumbnail = starterThumbnail,
                    hasActiveBook = hasActiveBook,
                    fileSizeBytes = fileSizeBytes,
                    wallpaperSignalState = wallpaperSignalState,
                    onRetryGenerateStarter = onRetryGenerateStarter,
                    onClearConflictingCover = onClearConflictingCover,
                    onGoToStep1 = onGoToStep1,
                    isCompactMobile = isCompactMobile
                )
            }
            Box(modifier = Modifier.weight(1.0f)) {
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
                    isLinkConfirmed = isLinkConfirmed,
                    wallpaperSignalState = wallpaperSignalState,
                    onRetryGenerateStarter = onRetryGenerateStarter,
                    onClearConflictingCover = onClearConflictingCover,
                    onGoToStep1 = onGoToStep1,
                    onOpenBooxSettings = onOpenBooxSettings,
                    onConfirmSelected = onConfirmSelected,
                    isCompactMobile = isCompactMobile,
                    isTwoColumn = true,
                    includeStatusStrip = false
                )
            }
        }
    } else {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(if (isCompactMobile) 16.dp else 22.dp)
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
                isLinkConfirmed = isLinkConfirmed,
                wallpaperSignalState = wallpaperSignalState,
                onRetryGenerateStarter = onRetryGenerateStarter,
                onClearConflictingCover = onClearConflictingCover,
                onGoToStep1 = onGoToStep1,
                onOpenBooxSettings = onOpenBooxSettings,
                onConfirmSelected = onConfirmSelected,
                isCompactMobile = isCompactMobile,
                isTwoColumn = false,
                includeStatusStrip = true
            )
        }
    }
}

@Composable
private fun InitialCoverStatusStrip(
    isCoverReady: Boolean,
    isNotOwnerConflict: Boolean,
    isGeneratingStarter: Boolean,
    needsAccessFirst: Boolean,
    starterError: String?,
    starterSyncedFromBook: Boolean,
    starterThumbnail: Bitmap?,
    hasActiveBook: Boolean,
    fileSizeBytes: Long,
    wallpaperSignalState: WallpaperSignalState,
    onRetryGenerateStarter: () -> Unit,
    onClearConflictingCover: () -> Unit,
    onGoToStep1: () -> Unit,
    isCompactMobile: Boolean = false
) {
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
                        fontFamily = GoogleSansFlex,
                        fontWeight = FontWeight.Bold,
                        fontSize = BooxTextSizes.BodySecondary,
                        letterSpacing = 0.6.sp
                    )
                    Text(
                        text = stringResource(R.string.onboarding_creating_subtitle, ScreensaverWriter.DISPLAY_RELATIVE_PATH),
                        color = EinkWhite,
                        fontFamily = GoogleSansFlex,
                        fontSize = BooxTextSizes.BodySecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        needsAccessFirst -> {
            BrutalistShadowBox(modifier = Modifier.fillMaxWidth(), shadowOffset = 3.dp) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(EinkWhite, RectangleShape)
                        .border(2.dp, EinkBlack, RectangleShape)
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = stringResource(R.string.onboarding_need_step1_notice),
                        color = EinkBlack,
                        fontFamily = GoogleSansFlex,
                        fontWeight = FontWeight.Bold,
                        fontSize = BooxTextSizes.BodySecondary,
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
            BrutalistShadowBox(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(UiTestTags.ONBOARDING_CONFLICT_BANNER),
                shadowOffset = 3.dp
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(EinkWhite, RectangleShape)
                        .border(2.dp, EinkBlack, RectangleShape)
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = stringResource(
                            if (isNotOwnerConflict) {
                                R.string.banner_conflict_title
                            } else {
                                R.string.onboarding_create_error_title
                            }
                        ),
                        color = EinkBlack,
                        fontFamily = GoogleSansFlex,
                        fontWeight = FontWeight.Bold,
                        fontSize = BooxTextSizes.BodySecondary,
                        letterSpacing = 0.5.sp
                    )
                    Text(
                        text = if (isNotOwnerConflict) {
                            stringResource(R.string.onboarding_conflict_error_body)
                        } else {
                            starterError.orEmpty()
                        },
                        color = EinkDarkGray,
                        fontFamily = GoogleSansFlex,
                        fontSize = BooxTextSizes.BodySecondary,
                        lineHeight = 20.sp
                    )
                    if (isNotOwnerConflict) {
                        TactileActionButton(
                            text = stringResource(R.string.banner_conflict_cta),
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
            val contentHorizontalPad = if (isCompactMobile) 12.dp else 16.dp
            val contentVerticalPad = if (isCompactMobile) 12.dp else 14.dp

            BrutalistShadowBox(modifier = Modifier.fillMaxWidth(), shadowOffset = 3.dp) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Min)
                        .background(EinkWhite, RectangleShape)
                        .border(2.dp, EinkBlack, RectangleShape)
                ) {
                    Box(
                        modifier = Modifier
                            .width(if (isCompactMobile) 68.dp else 84.dp)
                            .fillMaxHeight()
                            .defaultMinSize(minHeight = if (isCompactMobile) 92.dp else 108.dp)
                            .background(if (starterThumbnail != null) EinkWhite else EinkBlack)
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
                        isDetected && isCompactMobile -> {
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .background(EinkWhite)
                                    .padding(horizontal = contentHorizontalPad, vertical = contentVerticalPad),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(
                                        modifier = Modifier.weight(1f).padding(end = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Icon(
                                            painter = painterResource(id = R.drawable.ic_check),
                                            contentDescription = null,
                                            tint = EinkBlack,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Text(
                                            text = stringResource(R.string.onboarding_wallpaper_detected_title),
                                            color = EinkBlack,
                                            fontFamily = GoogleSansFlex,
                                            fontWeight = FontWeight.ExtraBold,
                                            fontSize = 15.sp,
                                            lineHeight = 19.sp,
                                            letterSpacing = 0.4.sp,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Box(
                                        modifier = Modifier
                                            .background(EinkWhite, RectangleShape)
                                            .border(1.5.dp, EinkBlack, RectangleShape)
                                            .padding(horizontal = 7.dp, vertical = 2.dp)
                                    ) {
                                        Text(
                                            text = kbLabel,
                                            color = EinkBlack,
                                            fontFamily = GoogleSansFlex,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = BooxTextSizes.Caption,
                                            maxLines = 1
                                        )
                                    }
                                }
                                Text(
                                    text = stringResource(R.string.onboarding_wallpaper_detected_body),
                                    color = EinkBlack,
                                    fontFamily = GoogleSansFlex,
                                    fontWeight = FontWeight.Medium,
                                    fontSize = BooxTextSizes.BodySecondary,
                                    lineHeight = 20.sp
                                )
                            }
                        }

                        isDetected -> {
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .background(EinkWhite)
                                    .padding(horizontal = contentHorizontalPad, vertical = contentVerticalPad),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Icon(
                                            painter = painterResource(id = R.drawable.ic_check),
                                            contentDescription = null,
                                            tint = EinkBlack,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Text(
                                            text = stringResource(R.string.onboarding_wallpaper_detected_title),
                                            color = EinkBlack,
                                            fontFamily = GoogleSansFlex,
                                            fontWeight = FontWeight.ExtraBold,
                                            fontSize = BooxTextSizes.Title,
                                            letterSpacing = 0.5.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Text(
                                        text = stringResource(R.string.onboarding_wallpaper_detected_body),
                                        color = EinkBlack,
                                        fontFamily = GoogleSansFlex,
                                        fontWeight = FontWeight.Medium,
                                        fontSize = BooxTextSizes.BodySecondary,
                                        lineHeight = 20.sp
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .background(EinkWhite, RectangleShape)
                                        .border(1.5.dp, EinkBlack, RectangleShape)
                                        .padding(horizontal = 8.dp, vertical = 3.dp)
                                ) {
                                    Text(
                                        text = kbLabel,
                                        color = EinkBlack,
                                        fontFamily = GoogleSansFlex,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = BooxTextSizes.Caption
                                    )
                                }
                            }
                        }

                        isNotDetected -> {
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .background(EinkWhite)
                                    .padding(horizontal = contentHorizontalPad, vertical = contentVerticalPad),
                                verticalArrangement = Arrangement.Center
                            ) {
                                Text(
                                    text = stringResource(R.string.onboarding_wallpaper_not_detected_title),
                                    color = EinkBlack,
                                    fontFamily = GoogleSansFlex,
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = BooxTextSizes.BodySecondary,
                                    letterSpacing = 0.5.sp
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = stringResource(R.string.onboarding_wallpaper_not_detected_body),
                                    color = EinkDarkGray,
                                    fontFamily = GoogleSansFlex,
                                    fontSize = BooxTextSizes.BodySecondary,
                                    lineHeight = 19.sp
                                )
                            }
                        }

                        else -> {
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .background(EinkWhite)
                                    .padding(horizontal = contentHorizontalPad, vertical = contentVerticalPad),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(
                                    modifier = Modifier.weight(1f).padding(end = 8.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = stringResource(
                                            R.string.common_dash_pair,
                                            ScreensaverWriter.DISPLAY_RELATIVE_PATH,
                                            stringResource(R.string.common_ready)
                                        ),
                                        color = EinkBlack,
                                        fontFamily = GoogleSansFlex,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = BooxTextSizes.BodySecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (isSyncedFromBook) {
                                        Text(
                                            text = stringResource(R.string.onboarding_synced_book_subtitle),
                                            color = EinkBlack,
                                            fontFamily = GoogleSansFlex,
                                            fontWeight = FontWeight.Medium,
                                            fontSize = BooxTextSizes.BodySecondary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                Text(
                                    text = kbLabel,
                                    color = EinkBlack,
                                    fontFamily = GoogleSansFlex,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = BooxTextSizes.Caption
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
    isLinkConfirmed: Boolean,
    wallpaperSignalState: WallpaperSignalState,
    onRetryGenerateStarter: () -> Unit,
    onClearConflictingCover: () -> Unit,
    onGoToStep1: () -> Unit,
    onOpenBooxSettings: () -> Unit,
    onConfirmSelected: () -> Unit,
    isCompactMobile: Boolean = false,
    isTwoColumn: Boolean = false,
    includeStatusStrip: Boolean = true
) {
    val needsAccessFirst = !isCoverReady && !isNotOwnerConflict && !hasStoragePermission && !isGeneratingStarter && starterError == null
    val canOpenBooxWallpaper = isCoverReady && !isGeneratingStarter
    val isSignalDetected = wallpaperSignalState == WallpaperSignalState.DETECTED
    val isNoSignal = wallpaperSignalState == WallpaperSignalState.NOT_DETECTED
    val showContinueButton = hasOpenedBooxSettings || isSignalDetected || isLinkConfirmed

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(
            when {
                isCompactMobile -> 16.dp
                isTwoColumn -> 14.dp
                else -> 20.dp
            }
        )
    ) {
        val headerAlign = if (isTwoColumn) TextAlign.Start else TextAlign.Center
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = stringResource(R.string.onboarding_step2_eyebrow),
                color = EinkDarkGray,
                fontFamily = GoogleSansFlex,
                fontWeight = FontWeight.Bold,
                fontSize = BooxTextSizes.Caption,
                letterSpacing = 1.2.sp,
                lineHeight = if (isCompactMobile || isTwoColumn) 18.sp else 32.sp,
                textAlign = headerAlign,
                modifier = Modifier.fillMaxWidth()
            )

            Text(
                text = stringResource(R.string.onboarding_step2_title),
                color = EinkBlack,
                fontFamily = GoogleSansFlex,
                fontWeight = FontWeight.ExtraBold,
                fontSize = if (isCompactMobile) 21.sp else BooxTextSizes.HeroHeader,
                lineHeight = if (isCompactMobile) 26.sp else 28.sp,
                textAlign = headerAlign,
                style = if (isCompactMobile || isTwoColumn) TextStyle(lineBreak = LineBreak.Heading) else TextStyle.Default,
                modifier = Modifier.fillMaxWidth()
            )
        }

        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            NumberedInstructionRow(
                number = "1",
                text = stringResource(R.string.onboarding_step2_rule1),
                isCompactMobile = isCompactMobile
            )
            NumberedInstructionRow(
                number = "2",
                text = stringResource(R.string.onboarding_step2_rule2),
                isCompactMobile = isCompactMobile
            )
            NumberedInstructionRow(
                number = "3",
                text = stringResource(R.string.onboarding_step2_rule3),
                isCompactMobile = isCompactMobile
            )
        }

        if (includeStatusStrip) {
            InitialCoverStatusStrip(
                isCoverReady = isCoverReady,
                isNotOwnerConflict = isNotOwnerConflict,
                isGeneratingStarter = isGeneratingStarter,
                needsAccessFirst = needsAccessFirst,
                starterError = starterError,
                starterSyncedFromBook = starterSyncedFromBook,
                starterThumbnail = starterThumbnail,
                hasActiveBook = hasActiveBook,
                fileSizeBytes = fileSizeBytes,
                wallpaperSignalState = wallpaperSignalState,
                onRetryGenerateStarter = onRetryGenerateStarter,
                onClearConflictingCover = onClearConflictingCover,
                onGoToStep1 = onGoToStep1,
                isCompactMobile = isCompactMobile
            )
        }

        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            TactilePrimaryButton(
                text = stringResource(
                    when {
                        !canOpenBooxWallpaper && !needsAccessFirst && !isNotOwnerConflict && starterError == null -> R.string.onboarding_creating_title
                        isNoSignal -> R.string.onboarding_open_boox_again_cta
                        else -> R.string.onboarding_open_boox_wallpaper_cta
                    }
                ),
                onClick = onOpenBooxSettings,
                enabled = canOpenBooxWallpaper,
                trailingIconRes = if (canOpenBooxWallpaper) R.drawable.ic_arrow_forward else null,
                inverted = isSignalDetected,
                modifier = Modifier.testTag(UiTestTags.ONBOARDING_STEP2_OPEN_WALLPAPER_CTA)
            )

            if (showContinueButton) {
                TactilePrimaryButton(
                    text = stringResource(R.string.onboarding_continue_step3_cta),
                    onClick = onConfirmSelected,
                    enabled = canOpenBooxWallpaper,
                    trailingIconRes = if (canOpenBooxWallpaper) R.drawable.ic_arrow_forward else null,
                    inverted = !isSignalDetected,
                    modifier = Modifier.testTag(UiTestTags.ONBOARDING_STEP2_CONTINUE_CTA)
                )
            } else if (canOpenBooxWallpaper) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 44.dp)
                        .clickable(role = Role.Button, onClick = onConfirmSelected)
                        .testTag(UiTestTags.ONBOARDING_STEP2_SKIP_LINK)
                        .padding(horizontal = 8.dp, vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = stringResource(R.string.onboarding_already_selected_cta),
                        color = EinkDarkGray,
                        fontFamily = GoogleSansFlex,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = BooxTextSizes.BodySecondary,
                        textDecoration = TextDecoration.Underline,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
    }
}

@Composable
private fun NumberedInstructionRow(
    number: String,
    text: String,
    isCompactMobile: Boolean = false
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(if (isCompactMobile) 10.dp else 14.dp),
        verticalAlignment = if (isCompactMobile) Alignment.Top else Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .let { if (isCompactMobile) it.padding(top = 2.dp) else it }
                .size(if (isCompactMobile) 24.dp else 28.dp)
                .background(EinkBlack, RectangleShape),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = number,
                color = EinkWhite,
                fontFamily = GoogleSansFlex,
                fontWeight = FontWeight.Bold,
                fontSize = BooxTextSizes.BodySecondary
            )
        }
        Text(
            text = text,
            color = EinkBlack,
            fontFamily = GoogleSansFlex,
            fontSize = if (isCompactMobile) 15.sp else BooxTextSizes.Title,
            fontWeight = FontWeight.Medium,
            lineHeight = if (isCompactMobile) 21.sp else 26.sp,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun BooxScreensaverMockupCard() {
    BrutalistShadowBox(modifier = Modifier.fillMaxWidth(), shadowOffset = 3.dp) {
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
                    .background(EinkWhite)
            )
        }
    }
}

