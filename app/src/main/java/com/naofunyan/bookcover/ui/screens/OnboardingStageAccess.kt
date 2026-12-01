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
import androidx.compose.ui.text.font.FontWeight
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
import com.naofunyan.bookcover.ui.theme.EinkLightGray
import com.naofunyan.bookcover.ui.theme.EinkWhite
import com.naofunyan.bookcover.writer.ScreensaverWriter

@Composable
internal fun OnboardingStageAccess(
    isTwoColumn: Boolean,
    isPlayFlavor: Boolean,
    hasStoragePermission: Boolean,
    grantedFolders: List<SafGrantedFolder>,
    onRequestPermission: () -> Unit,
    onRemoveFolder: (SafGrantedFolder) -> Unit,
    onContinueStep2: () -> Unit
) {
    if (isTwoColumn) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(24.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(modifier = Modifier.weight(0.95f)) {
                BookToLockscreenDiagram()
            }
            Box(modifier = Modifier.weight(1.05f)) {
                AccessActionColumn(
                    isPlayFlavor = isPlayFlavor,
                    hasStoragePermission = hasStoragePermission,
                    grantedFolders = grantedFolders,
                    onRequestPermission = onRequestPermission,
                    onRemoveFolder = onRemoveFolder,
                    onContinueStep2 = onContinueStep2
                )
            }
        }
    } else {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            BookToLockscreenDiagram()
            AccessActionColumn(
                isPlayFlavor = isPlayFlavor,
                hasStoragePermission = hasStoragePermission,
                grantedFolders = grantedFolders,
                onRequestPermission = onRequestPermission,
                onRemoveFolder = onRemoveFolder,
                onContinueStep2 = onContinueStep2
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
                .background(EinkLightGray, RectangleShape)
                .border(2.dp, EinkBlack, RectangleShape)
        ) {
            Image(
                painter = painterResource(id = R.drawable.onboarding_book_diagram),
                contentDescription = "${stringResource(R.string.onboarding_step1_tab)} (${ScreensaverWriter.DISPLAY_RELATIVE_PATH})",
                contentScale = ContentScale.FillWidth,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(EinkLightGray)
            )
        }
    }
}

@Composable
private fun AccessActionColumn(
    isPlayFlavor: Boolean,
    hasStoragePermission: Boolean,
    grantedFolders: List<SafGrantedFolder>,
    onRequestPermission: () -> Unit,
    onRemoveFolder: (SafGrantedFolder) -> Unit,
    onContinueStep2: () -> Unit
) {
    if (isPlayFlavor) {
        PlayAccessActionColumn(
            grantedFolders = grantedFolders,
            onRequestPermission = onRequestPermission,
            onRemoveFolder = onRemoveFolder,
            onContinueStep2 = onContinueStep2
        )
    } else {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = stringResource(R.string.onboarding_step1_github_eyebrow),
                color = EinkDarkGray,
                fontFamily = GoogleSansFlex,
                fontWeight = FontWeight.Bold,
                fontSize = BooxTextSizes.Caption,
                letterSpacing = 1.2.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )

            Text(
                text = stringResource(R.string.onboarding_step1_github_title),
                color = EinkBlack,
                fontFamily = GoogleSansFlex,
                fontWeight = FontWeight.ExtraBold,
                fontSize = BooxTextSizes.HeroHeader,
                lineHeight = 28.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )

            Text(
                text = stringResource(R.string.onboarding_step1_github_body, ScreensaverWriter.DISPLAY_RELATIVE_PATH),
                color = EinkDarkGray,
                fontFamily = GoogleSansFlex,
                fontSize = BooxTextSizes.Title,
                lineHeight = 23.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )

            if (hasStoragePermission) {
                TactilePrimaryButton(
                    text = stringResource(R.string.onboarding_continue_step2_cta),
                    onClick = onContinueStep2,
                    trailingIconRes = R.drawable.ic_arrow_forward,
                    inverted = false
                )
            } else {
                TactilePrimaryButton(
                    text = stringResource(R.string.banner_perm_direct_cta),
                    onClick = onRequestPermission,
                    modifier = Modifier.testTag(UiTestTags.ONBOARDING_GITHUB_PERMISSION_CTA),
                    trailingIconRes = R.drawable.ic_arrow_forward,
                    inverted = false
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
    onContinueStep2: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(14.dp)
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
            fontSize = BooxTextSizes.HeroHeader,
            lineHeight = 28.sp
        )

        Text(
            text = stringResource(R.string.onboarding_step1_play_body, ScreensaverWriter.DISPLAY_RELATIVE_PATH),
            color = EinkDarkGray,
            fontFamily = GoogleSansFlex,
            fontSize = BooxTextSizes.Title,
            lineHeight = 23.sp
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
                            .background(EinkLightGray)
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

            TactilePrimaryButton(
                text = stringResource(R.string.onboarding_continue_step2_cta),
                onClick = onContinueStep2,
                trailingIconRes = R.drawable.ic_arrow_forward,
                inverted = false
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
                            .background(EinkLightGray, RectangleShape)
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

            TactilePrimaryButton(
                text = stringResource(R.string.onboarding_select_book_folder_cta),
                onClick = onRequestPermission,
                trailingIconRes = R.drawable.ic_arrow_forward,
                inverted = false
            )
        }
    }
}

