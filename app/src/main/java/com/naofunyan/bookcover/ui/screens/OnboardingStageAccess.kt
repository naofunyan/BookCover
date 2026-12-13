package com.naofunyan.bookcover.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.naofunyan.bookcover.R
import com.naofunyan.bookcover.storage.SafGrantedFolder
import com.naofunyan.bookcover.ui.UiTestTags
import com.naofunyan.bookcover.ui.theme.BooxTextSizes
import com.naofunyan.bookcover.ui.theme.GoogleSansFlex
import com.naofunyan.bookcover.ui.theme.BrutalistShadowBox
import com.naofunyan.bookcover.ui.theme.EinkBlack
import com.naofunyan.bookcover.ui.theme.EinkDarkGray
import com.naofunyan.bookcover.ui.theme.EinkWhite
import com.naofunyan.bookcover.writer.ScreensaverWriter

@Composable
internal fun OnboardingStageAccess(
    isTwoColumn: Boolean,
    isPlayFlavor: Boolean,
    grantedFolders: List<SafGrantedFolder>,
    onRequestPermission: () -> Unit,
    onRemoveFolder: (SafGrantedFolder) -> Unit,
    isCompactMobile: Boolean = false
) {
    if (isTwoColumn) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(28.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(modifier = Modifier.weight(1.05f)) {
                BookToLockscreenDiagram()
            }
            Box(modifier = Modifier.weight(0.95f)) {
                AccessActionColumn(
                    isPlayFlavor = isPlayFlavor,
                    grantedFolders = grantedFolders,
                    onRequestPermission = onRequestPermission,
                    onRemoveFolder = onRemoveFolder,
                    isCompactMobile = isCompactMobile,
                    isTwoColumn = true
                )
            }
        }
    } else {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(if (isCompactMobile) 18.dp else 22.dp)
        ) {
            BookToLockscreenDiagram()
            AccessActionColumn(
                isPlayFlavor = isPlayFlavor,
                grantedFolders = grantedFolders,
                onRequestPermission = onRequestPermission,
                onRemoveFolder = onRemoveFolder,
                isCompactMobile = isCompactMobile,
                isTwoColumn = false
            )
        }
    }
}

@Composable
private fun BookToLockscreenDiagram() {
    BrutalistShadowBox(modifier = Modifier.fillMaxWidth(), shadowOffset = 3.dp) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(EinkWhite, RectangleShape)
                .border(2.dp, EinkBlack, RectangleShape)
        ) {
            Image(
                painter = painterResource(id = R.drawable.onboarding_book_diagram),
                contentDescription = "${stringResource(R.string.onboarding_step1_tab)} (${ScreensaverWriter.DISPLAY_RELATIVE_PATH})",
                contentScale = ContentScale.FillWidth,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(EinkWhite)
            )
        }
    }
}

@Composable
private fun AccessActionColumn(
    isPlayFlavor: Boolean,
    grantedFolders: List<SafGrantedFolder>,
    onRequestPermission: () -> Unit,
    onRemoveFolder: (SafGrantedFolder) -> Unit,
    isCompactMobile: Boolean = false,
    isTwoColumn: Boolean = false
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (isPlayFlavor) {
            PlayAccessActionColumn(
                grantedFolders = grantedFolders,
                onRequestPermission = onRequestPermission,
                onRemoveFolder = onRemoveFolder,
                isCompactMobile = isCompactMobile
            )
        } else {
            val contentAlignment = if (isTwoColumn) Alignment.Start else Alignment.CenterHorizontally
            val textAlign = if (isTwoColumn) TextAlign.Start else TextAlign.Center
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(
                    when {
                        isCompactMobile -> 10.dp
                        isTwoColumn -> 12.dp
                        else -> 14.dp
                    }
                ),
                horizontalAlignment = contentAlignment
            ) {
                Text(
                    text = stringResource(R.string.onboarding_step1_github_eyebrow),
                    color = EinkDarkGray,
                    fontFamily = GoogleSansFlex,
                    fontWeight = FontWeight.Bold,
                    fontSize = BooxTextSizes.Caption,
                    letterSpacing = 1.2.sp,
                    lineHeight = if (isCompactMobile || isTwoColumn) 18.sp else 32.sp,
                    textAlign = textAlign,
                    modifier = Modifier.fillMaxWidth()
                )

                Text(
                    text = stringResource(R.string.onboarding_step1_github_title),
                    color = EinkBlack,
                    fontFamily = GoogleSansFlex,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = if (isCompactMobile) 21.sp else BooxTextSizes.HeroHeader,
                    lineHeight = if (isCompactMobile) 26.sp else 28.sp,
                    textAlign = textAlign,
                    style = if (isCompactMobile || isTwoColumn) TextStyle(lineBreak = LineBreak.Heading) else TextStyle.Default,
                    modifier = Modifier.fillMaxWidth()
                )

                Text(
                    text = stringResource(R.string.onboarding_step1_github_body),
                    color = EinkBlack,
                    fontFamily = GoogleSansFlex,
                    fontWeight = FontWeight.Medium,
                    fontSize = if (isCompactMobile) 15.sp else BooxTextSizes.Title,
                    lineHeight = if (isCompactMobile) 22.sp else 26.sp,
                    textAlign = textAlign,
                    style = TextStyle(lineBreak = LineBreak.Heading),
                    modifier = if (isCompactMobile) {
                        Modifier.fillMaxWidth().padding(horizontal = 4.dp)
                    } else {
                        Modifier.fillMaxWidth()
                    }
                )
            }
        }
    }
}

@Composable
private fun PlayAccessActionColumn(
    grantedFolders: List<SafGrantedFolder>,
    onRequestPermission: () -> Unit,
    onRemoveFolder: (SafGrantedFolder) -> Unit,
    isCompactMobile: Boolean = false
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(if (isCompactMobile) 10.dp else 14.dp)
    ) {
        Text(
            text = stringResource(R.string.onboarding_step1_play_eyebrow),
            color = EinkDarkGray,
            fontFamily = GoogleSansFlex,
            fontWeight = FontWeight.Bold,
            fontSize = BooxTextSizes.Caption,
            letterSpacing = 1.2.sp
        )

        Text(
            text = stringResource(R.string.onboarding_step1_play_title),
            color = EinkBlack,
            fontFamily = GoogleSansFlex,
            fontWeight = FontWeight.ExtraBold,
            fontSize = if (isCompactMobile) 21.sp else BooxTextSizes.HeroHeader,
            lineHeight = if (isCompactMobile) 26.sp else 28.sp,
            style = if (isCompactMobile) TextStyle(lineBreak = LineBreak.Heading) else TextStyle.Default
        )

        Text(
            text = stringResource(R.string.onboarding_step1_play_body, ScreensaverWriter.DISPLAY_RELATIVE_PATH),
            color = EinkBlack,
            fontFamily = GoogleSansFlex,
            fontWeight = FontWeight.Medium,
            fontSize = if (isCompactMobile) 15.sp else BooxTextSizes.Title,
            lineHeight = if (isCompactMobile) 22.sp else 24.sp
        )

        if (grantedFolders.isNotEmpty()) {
            BrutalistShadowBox(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(UiTestTags.ONBOARDING_PLAY_FOLDERS_CARD),
                shadowOffset = 3.dp
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(EinkWhite, RectangleShape)
                        .border(2.dp, EinkBlack, RectangleShape)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(EinkWhite)
                            .padding(horizontal = 12.dp, vertical = 7.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(R.string.onboarding_granted_folders_header, grantedFolders.size),
                            color = EinkBlack,
                            fontFamily = GoogleSansFlex,
                            fontWeight = FontWeight.Bold,
                            fontSize = BooxTextSizes.Caption,
                            letterSpacing = 0.6.sp
                        )
                        Text(
                            text = stringResource(R.string.onboarding_read_only_tag),
                            color = EinkDarkGray,
                            fontFamily = GoogleSansFlex,
                            fontWeight = FontWeight.Bold,
                            fontSize = BooxTextSizes.Caption
                        )
                    }
                    HorizontalDivider(thickness = 1.5.dp, color = EinkBlack)

                    grantedFolders.forEachIndexed { index, folder ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 9.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                modifier = Modifier.weight(1f).padding(end = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    painter = painterResource(id = R.drawable.ic_check),
                                    contentDescription = null,
                                    tint = EinkBlack,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = folder.displayLabel,
                                    color = EinkBlack,
                                    fontFamily = GoogleSansFlex,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = BooxTextSizes.BodySecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .testTag(UiTestTags.onboardingPlayRemoveFolder(folder.treeDocId))
                                    .border(1.dp, EinkBlack, RectangleShape)
                                    .background(EinkWhite, RectangleShape)
                                    .clickable { onRemoveFolder(folder) }
                                    .padding(horizontal = 7.dp, vertical = 3.dp)
                            ) {
                                Text(
                                    text = stringResource(R.string.common_remove),
                                    color = EinkBlack,
                                    fontFamily = GoogleSansFlex,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = BooxTextSizes.Caption
                                )
                            }
                        }
                        if (index < grantedFolders.lastIndex) {
                            HorizontalDivider(thickness = 1.dp, color = EinkBlack)
                        }
                    }
                }
            }

            TactilePrimaryButton(
                text = stringResource(R.string.onboarding_add_another_folder_cta),
                onClick = onRequestPermission,
                inverted = true
            )
        } else {
            BrutalistShadowBox(modifier = Modifier.fillMaxWidth(), shadowOffset = 3.dp) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(2.dp, EinkBlack, RectangleShape)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(EinkWhite, RectangleShape)
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = stringResource(R.string.onboarding_step1_play_allowed_title),
                                color = EinkBlack,
                                fontFamily = GoogleSansFlex,
                                fontWeight = FontWeight.Bold,
                                fontSize = BooxTextSizes.BodySecondary,
                                letterSpacing = 0.6.sp,
                                modifier = Modifier.weight(1f).padding(end = 8.dp)
                            )
                            Box(
                                modifier = Modifier
                                    .background(EinkBlack, RectangleShape)
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    text = stringResource(R.string.onboarding_step1_play_allowed_badge),
                                    color = EinkWhite,
                                    fontFamily = GoogleSansFlex,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = BooxTextSizes.Caption,
                                    letterSpacing = 0.8.sp
                                )
                            }
                        }
                        Text(
                            text = stringResource(R.string.onboarding_step1_play_allowed_list),
                            color = EinkDarkGray,
                            fontFamily = GoogleSansFlex,
                            fontSize = BooxTextSizes.BodySecondary,
                            lineHeight = 20.sp
                        )
                    }

                    HorizontalDivider(thickness = 1.5.dp, color = EinkBlack)

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(EinkWhite, RectangleShape)
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = stringResource(R.string.onboarding_step1_play_download_title),
                                color = EinkBlack,
                                fontFamily = GoogleSansFlex,
                                fontWeight = FontWeight.Bold,
                                fontSize = BooxTextSizes.BodySecondary,
                                letterSpacing = 0.6.sp,
                                modifier = Modifier.weight(1f).padding(end = 8.dp)
                            )
                            Box(
                                modifier = Modifier
                                    .background(EinkWhite, RectangleShape)
                                    .border(1.dp, EinkBlack, RectangleShape)
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    text = stringResource(R.string.onboarding_step1_play_download_badge),
                                    color = EinkBlack,
                                    fontFamily = GoogleSansFlex,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = BooxTextSizes.Caption,
                                    letterSpacing = 0.8.sp
                                )
                            }
                        }
                        Text(
                            text = stringResource(R.string.onboarding_step1_play_download_body),
                            color = EinkDarkGray,
                            fontFamily = GoogleSansFlex,
                            fontSize = BooxTextSizes.BodySecondary,
                            lineHeight = 20.sp
                        )
                    }
                }
            }
        }
    }
}

