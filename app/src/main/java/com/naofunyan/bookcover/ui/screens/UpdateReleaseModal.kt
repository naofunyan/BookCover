package com.naofunyan.bookcover.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.naofunyan.bookcover.R
import com.naofunyan.bookcover.ui.UiTestTags
import com.naofunyan.bookcover.ui.theme.BooxTextSizes
import com.naofunyan.bookcover.ui.theme.BrutalistActionButton
import com.naofunyan.bookcover.ui.theme.BrutalistCloseButton
import com.naofunyan.bookcover.ui.theme.BrutalistPrimaryButton
import com.naofunyan.bookcover.ui.theme.EinkBlack
import com.naofunyan.bookcover.ui.theme.EinkMutedText
import com.naofunyan.bookcover.ui.theme.EinkSurfaceTint
import com.naofunyan.bookcover.ui.theme.EinkWhite
import com.naofunyan.bookcover.ui.theme.GoogleSansFlex
import com.naofunyan.bookcover.updates.GithubReleaseInfo
import com.naofunyan.bookcover.updates.UpdateInstallState
import java.util.Locale

@Suppress("UnusedBoxWithConstraintsScope")
@Composable
internal fun UpdateReleaseModal(
    currentVersion: String,
    release: GithubReleaseInfo,
    installState: UpdateInstallState,
    inAppInstallSupported: Boolean,
    onDownloadAndInstall: () -> Unit,
    onGrantInstallPermission: () -> Unit,
    onCancelInstall: () -> Unit,
    onOpenGithubRelease: () -> Unit,
    onDismiss: () -> Unit
) {
    BackHandler(onBack = onDismiss)

    val canUseInAppInstaller = inAppInstallSupported && release.supportsInAppUpdate
    val currentTagFormatted = if (currentVersion.startsWith("v", ignoreCase = true)) {
        currentVersion.uppercase(Locale.US)
    } else {
        "V${currentVersion.uppercase(Locale.US)}"
    }
    val latestTagFormatted = release.tagName.uppercase(Locale.US)
    val apkSizeLabel = formatSizeMb(release.apkSizeBytes)

    BoxWithConstraints(
        modifier = Modifier
            .testTag(UiTestTags.UPDATE_MODAL_FRAME)
            .fillMaxSize()
            .background(EinkBlack.copy(alpha = 0.35f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss
            )
            .padding(horizontal = 16.dp, vertical = 20.dp),
        contentAlignment = Alignment.Center
    ) {
        val maxCardHeight = (maxHeight * 0.85f).coerceAtLeast(320.dp)

        Column(
            modifier = Modifier
                .widthIn(max = 500.dp)
                .fillMaxWidth()
                .heightIn(max = maxCardHeight)
                .background(EinkWhite)
                .border(2.dp, EinkBlack, RectangleShape)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {}
                )
        ) {
            // Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(EinkWhite)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = stringResource(R.string.update_modal_title),
                        color = EinkBlack,
                        fontFamily = GoogleSansFlex,
                        fontWeight = FontWeight.Bold,
                        fontSize = BooxTextSizes.SectionHeader,
                        letterSpacing = 0.8.sp
                    )
                    val versionLine = if (apkSizeLabel != null) {
                        stringResource(
                            R.string.update_modal_subtitle_with_size,
                            currentTagFormatted,
                            latestTagFormatted,
                            apkSizeLabel
                        )
                    } else {
                        stringResource(
                            R.string.update_modal_subtitle,
                            currentTagFormatted,
                            latestTagFormatted
                        )
                    }
                    Text(
                        text = versionLine,
                        color = EinkMutedText,
                        fontFamily = GoogleSansFlex,
                        fontSize = BooxTextSizes.Caption
                    )
                }
                Spacer(modifier = Modifier.width(10.dp))
                BrutalistCloseButton(onClick = onDismiss)
            }

            HorizontalDivider(thickness = 2.dp, color = EinkBlack)

            // Body: What's New + Install status (single weight level for deterministic Compose layout)
            Text(
                text = stringResource(R.string.update_modal_whats_new_header),
                color = EinkBlack,
                fontFamily = GoogleSansFlex,
                fontWeight = FontWeight.Bold,
                fontSize = BooxTextSizes.Caption,
                letterSpacing = 0.7.sp,
                modifier = Modifier.padding(start = 14.dp, end = 14.dp, top = 14.dp, bottom = 8.dp)
            )

            val notesText = release.releaseNotes.ifBlank {
                stringResource(R.string.update_modal_no_notes)
            }
            Column(
                modifier = Modifier
                    .testTag(UiTestTags.UPDATE_MODAL_NOTES)
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .padding(horizontal = 14.dp)
                    .heightIn(min = 96.dp, max = 260.dp)
                    .border(2.dp, EinkBlack, RectangleShape)
                    .background(EinkSurfaceTint)
                    .verticalScroll(rememberScrollState())
                    .padding(12.dp)
            ) {
                Text(
                    text = notesText,
                    color = EinkBlack,
                    fontSize = BooxTextSizes.BodySecondary,
                    lineHeight = 20.sp
                )
            }

            if (installState != UpdateInstallState.Idle) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 14.dp, end = 14.dp, top = 12.dp)
                ) {
                    UpdateInstallStatusSection(installState = installState)
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            HorizontalDivider(thickness = 2.dp, color = EinkBlack)

            // Footer Actions
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(EinkSurfaceTint)
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                when (installState) {
                    UpdateInstallState.Idle -> {
                        if (canUseInAppInstaller) {
                            BrutalistPrimaryButton(
                                text = stringResource(R.string.update_modal_btn_download_install),
                                onClick = onDownloadAndInstall,
                                modifier = Modifier.testTag(UiTestTags.UPDATE_MODAL_PRIMARY_CTA)
                            )
                            BrutalistActionButton(
                                text = stringResource(R.string.update_modal_btn_view_github),
                                onClick = onOpenGithubRelease,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag(UiTestTags.UPDATE_MODAL_GITHUB_CTA)
                            )
                        } else {
                            BrutalistPrimaryButton(
                                text = stringResource(R.string.update_modal_btn_view_github),
                                onClick = onOpenGithubRelease,
                                modifier = Modifier.testTag(UiTestTags.UPDATE_MODAL_GITHUB_CTA)
                            )
                        }
                    }

                    UpdateInstallState.NeedsInstallPermission -> {
                        BrutalistPrimaryButton(
                            text = stringResource(R.string.update_modal_btn_allow_installs),
                            onClick = onGrantInstallPermission,
                            modifier = Modifier.testTag(UiTestTags.UPDATE_MODAL_PRIMARY_CTA)
                        )
                        BrutalistActionButton(
                            text = stringResource(R.string.update_modal_btn_view_github),
                            onClick = onOpenGithubRelease,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag(UiTestTags.UPDATE_MODAL_GITHUB_CTA)
                        )
                    }

                    is UpdateInstallState.Downloading -> {
                        BrutalistActionButton(
                            text = stringResource(R.string.update_modal_btn_cancel),
                            onClick = onCancelInstall,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag(UiTestTags.UPDATE_MODAL_PRIMARY_CTA)
                        )
                    }

                    UpdateInstallState.Verifying,
                    UpdateInstallState.StagingInstall,
                    UpdateInstallState.WaitingForUserConfirmation -> {
                        val busyLabel = when (installState) {
                            UpdateInstallState.Verifying -> stringResource(R.string.update_status_verifying)
                            UpdateInstallState.StagingInstall -> stringResource(R.string.update_status_staging)
                            else -> stringResource(R.string.update_status_confirming)
                        }
                        BrutalistPrimaryButton(
                            text = busyLabel,
                            enabled = false,
                            onClick = {},
                            modifier = Modifier.testTag(UiTestTags.UPDATE_MODAL_PRIMARY_CTA)
                        )
                    }

                    is UpdateInstallState.Error -> {
                        if (canUseInAppInstaller) {
                            BrutalistPrimaryButton(
                                text = stringResource(R.string.update_modal_btn_retry),
                                onClick = onDownloadAndInstall,
                                modifier = Modifier.testTag(UiTestTags.UPDATE_MODAL_PRIMARY_CTA)
                            )
                        }
                        BrutalistActionButton(
                            text = stringResource(R.string.update_modal_btn_view_github),
                            onClick = onOpenGithubRelease,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag(UiTestTags.UPDATE_MODAL_GITHUB_CTA)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun UpdateInstallStatusSection(installState: UpdateInstallState) {
    when (installState) {
        UpdateInstallState.Idle -> Unit

        UpdateInstallState.NeedsInstallPermission -> {
            StatusBox(
                title = stringResource(R.string.update_perm_title),
                body = stringResource(R.string.update_perm_body)
            )
        }

        is UpdateInstallState.Downloading -> {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .border(2.dp, EinkBlack, RectangleShape)
                    .background(EinkWhite)
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val progressText = if (installState.progressPercent >= 0 && installState.totalBytes > 0L) {
                    stringResource(
                        R.string.update_status_downloading_pct,
                        installState.progressPercent,
                        formatSizeMb(installState.downloadedBytes) ?: "0.0 MB",
                        formatSizeMb(installState.totalBytes) ?: "0.0 MB"
                    )
                } else {
                    stringResource(
                        R.string.update_status_downloading_bytes,
                        formatSizeMb(installState.downloadedBytes) ?: "0.0 MB"
                    )
                }
                Text(
                    text = progressText,
                    color = EinkBlack,
                    fontFamily = GoogleSansFlex,
                    fontWeight = FontWeight.Bold,
                    fontSize = BooxTextSizes.Caption
                )
                // Stepped brutalist progress bar (no smooth animation to keep E-Ink crisp)
                val fraction = if (installState.progressPercent >= 0) {
                    (installState.progressPercent / 100f).coerceIn(0f, 1f)
                } else {
                    0.25f
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(14.dp)
                        .border(2.dp, EinkBlack, RectangleShape)
                        .background(EinkWhite)
                        .padding(2.dp)
                ) {
                    if (fraction > 0f) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(fraction)
                                .fillMaxHeight()
                                .background(EinkBlack)
                        )
                    }
                }
            }
        }

        UpdateInstallState.Verifying -> {
            StatusBox(
                title = stringResource(R.string.update_status_verifying),
                body = stringResource(R.string.update_status_verifying_desc)
            )
        }

        UpdateInstallState.StagingInstall -> {
            StatusBox(
                title = stringResource(R.string.update_status_staging),
                body = stringResource(R.string.update_status_staging_desc)
            )
        }

        UpdateInstallState.WaitingForUserConfirmation -> {
            StatusBox(
                title = stringResource(R.string.update_status_confirming),
                body = stringResource(R.string.update_status_confirming_desc)
            )
        }

        is UpdateInstallState.Error -> {
            StatusBox(
                title = stringResource(R.string.update_status_error_title),
                body = installState.message
            )
        }
    }
}

@Composable
private fun StatusBox(title: String, body: String) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .border(2.dp, EinkBlack, RectangleShape)
            .background(EinkWhite)
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(
            text = title,
            color = EinkBlack,
            fontFamily = GoogleSansFlex,
            fontWeight = FontWeight.Bold,
            fontSize = BooxTextSizes.Caption,
            letterSpacing = 0.5.sp
        )
        Text(
            text = body,
            color = EinkMutedText,
            fontSize = BooxTextSizes.BodySecondary,
            lineHeight = 20.sp
        )
    }
}

private fun formatSizeMb(bytes: Long): String? {
    if (bytes <= 0L) return null
    val mb = bytes / (1024.0 * 1024.0)
    return String.format(Locale.US, "%.1f MB", mb)
}
