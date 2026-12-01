package com.naofunyan.bookcover.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.naofunyan.bookcover.R
import com.naofunyan.bookcover.ui.UiTestTags
import com.naofunyan.bookcover.ui.theme.BooxTextSizes
import com.naofunyan.bookcover.ui.theme.GoogleSansFlex
import com.naofunyan.bookcover.ui.theme.BrutalistShadowBox
import com.naofunyan.bookcover.ui.theme.EinkBlack
import com.naofunyan.bookcover.ui.theme.EinkDarkGray
import com.naofunyan.bookcover.ui.theme.EinkLightGray
import com.naofunyan.bookcover.ui.theme.EinkWhite

@Composable
internal fun OnboardingStageSync(
    state: BookCoverUiState,
    callbacks: BookCoverCallbacks,
    subtextMaxWidthDp: Float = 540f,
    onGoToStep2: () -> Unit,
    onFinishOnboarding: () -> Unit
) {
    val onLabel = stringResource(R.string.common_on)
    val offLabel = stringResource(R.string.common_off)
    val batteryCta = stringResource(R.string.onboarding_battery_cta)
    val openAppManagementCta = stringResource(R.string.common_open)
    val unrestrictedBadgeLabel = stringResource(R.string.onboarding_battery_allowed_badge)
    val doneBadgeLabel = stringResource(R.string.onboarding_boox_freeze_done_badge)

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        val density = LocalDensity.current
        val textMeasurer = rememberTextMeasurer()
        val stage3ActionWidth = remember(
            onLabel,
            offLabel,
            batteryCta,
            openAppManagementCta,
            unrestrictedBadgeLabel,
            doneBadgeLabel,
            density
        ) {
            val buttonTextStyle = TextStyle(
                fontFamily = GoogleSansFlex,
                fontWeight = FontWeight.Bold,
                fontSize = BooxTextSizes.Control,
                letterSpacing = 0.5.sp
            )
            val badgeTextStyle = TextStyle(
                fontFamily = GoogleSansFlex,
                fontWeight = FontWeight.Bold,
                fontSize = BooxTextSizes.Caption,
                letterSpacing = 0.5.sp
            )
            // Horizontal chrome: 2 * 14.dp padding + 2 * 2.dp border + 3.dp TactileBox shadow + 1.dp rounding slack
            val baseChromeDp = 36.dp
            val iconChromeDp = 21.dp // 6.dp spacer + 15.dp trailing arrow icon
            val badgeChromeDp = 19.dp // 2 * 7.dp padding + 2 * 1.5.dp border + 2.dp rounding slack
            val toggleMaxPx = maxOf(
                textMeasurer.measure(onLabel, buttonTextStyle).size.width,
                textMeasurer.measure(offLabel, buttonTextStyle).size.width
            )
            val ctaMaxPx = maxOf(
                textMeasurer.measure(batteryCta, buttonTextStyle).size.width,
                textMeasurer.measure(openAppManagementCta, buttonTextStyle).size.width
            )
            val badgeMaxPx = maxOf(
                textMeasurer.measure(unrestrictedBadgeLabel, badgeTextStyle).size.width,
                textMeasurer.measure(doneBadgeLabel, badgeTextStyle).size.width
            )
            with(density) {
                maxOf(
                    toggleMaxPx.toDp() + baseChromeDp,
                    ctaMaxPx.toDp() + baseChromeDp + iconChromeDp,
                    badgeMaxPx.toDp() + badgeChromeDp,
                    108.dp
                )
            }
        }

        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = stringResource(R.string.onboarding_step3_eyebrow),
                color = EinkDarkGray,
                fontFamily = GoogleSansFlex,
                fontWeight = FontWeight.Bold,
                fontSize = BooxTextSizes.Caption,
                letterSpacing = 1.2.sp,
                textAlign = TextAlign.Center
            )

            Text(
                text = stringResource(R.string.onboarding_step3_title),
                color = EinkBlack,
                fontFamily = GoogleSansFlex,
                fontWeight = FontWeight.ExtraBold,
                fontSize = BooxTextSizes.HeroHeader,
                lineHeight = 28.sp,
                textAlign = TextAlign.Center
            )

            Text(
                text = stringResource(R.string.onboarding_step3_body),
                color = EinkDarkGray,
                fontFamily = GoogleSansFlex,
                fontSize = BooxTextSizes.Title,
                lineHeight = 23.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.widthIn(max = subtextMaxWidthDp.dp)
            )
        }

        BrutalistShadowBox(modifier = Modifier.fillMaxWidth(), shadowOffset = 3.dp) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(EinkWhite, RectangleShape)
                    .border(2.dp, EinkBlack, RectangleShape)
                    .padding(16.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = stringResource(R.string.settings_autosync_title),
                        color = EinkBlack,
                        fontFamily = GoogleSansFlex,
                        fontWeight = FontWeight.Bold,
                        fontSize = BooxTextSizes.Title,
                        letterSpacing = 0.5.sp
                    )
                    Text(
                        text = stringResource(R.string.onboarding_auto_sync_body),
                        color = EinkDarkGray,
                        fontFamily = GoogleSansFlex,
                        fontSize = BooxTextSizes.Body,
                        lineHeight = 21.sp
                    )
                }

                TactileActionButton(
                    text = if (state.isAutoSyncEnabled) onLabel else offLabel,
                    onClick = { callbacks.onToggleAutoSync(!state.isAutoSyncEnabled) },
                    isInverted = state.isAutoSyncEnabled,
                    modifier = Modifier.width(stage3ActionWidth)
                )
            }
        }

        val batteryBodyText = stringResource(R.string.onboarding_battery_body)
        if (state.isBatteryOptimizedWhitelisted) {
            Stage3BadgeCard(
                title = stringResource(R.string.settings_battery_title),
                badgeText = stringResource(R.string.onboarding_battery_allowed_badge),
                badgeInverted = true,
                body = batteryBodyText,
                badgeWidth = stage3ActionWidth
            )
        } else {
            Stage3RecommendedActionCard(
                title = stringResource(R.string.settings_battery_title),
                badge = stringResource(R.string.onboarding_battery_recommended_badge),
                body = batteryBodyText,
                ctaText = batteryCta,
                ctaWidth = stage3ActionWidth,
                onClick = callbacks.onOpenBatteryWhitelist
            )
        }

        val booxFreezeBodyText = stringResource(R.string.onboarding_boox_freeze_body)
        when {
            state.isBooxFreezeConfirmed -> {
                Stage3BadgeCard(
                    title = stringResource(R.string.settings_boox_freeze_title),
                    badgeText = stringResource(R.string.onboarding_boox_freeze_done_badge),
                    badgeInverted = true,
                    body = booxFreezeBodyText,
                    badgeWidth = stage3ActionWidth,
                    badgeTestTag = UiTestTags.ONBOARDING_FREEZE_DONE_BADGE
                )
            }
            state.hasOpenedBooxFreeze -> {
                BrutalistShadowBox(modifier = Modifier.fillMaxWidth(), shadowOffset = 3.dp) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(EinkWhite, RectangleShape)
                            .border(2.dp, EinkBlack, RectangleShape)
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = stringResource(R.string.settings_boox_freeze_title),
                                    color = EinkBlack,
                                    fontFamily = GoogleSansFlex,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = BooxTextSizes.Title,
                                    letterSpacing = 0.5.sp,
                                    modifier = Modifier.weight(1f).padding(end = 8.dp)
                                )
                                Stage3Badge(
                                    text = stringResource(R.string.onboarding_battery_recommended_badge),
                                    isInverted = false,
                                    modifier = Modifier.widthIn(min = stage3ActionWidth)
                                )
                            }
                            Text(
                                text = booxFreezeBodyText,
                                color = EinkDarkGray,
                                fontFamily = GoogleSansFlex,
                                fontSize = BooxTextSizes.Body,
                                lineHeight = 21.sp
                            )
                            Text(
                                text = stringResource(R.string.onboarding_boox_freeze_note),
                                color = EinkDarkGray,
                                fontFamily = GoogleSansFlex,
                                fontSize = BooxTextSizes.BodySecondary,
                                lineHeight = 20.sp
                            )
                        }
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            TactileActionButton(
                                text = stringResource(R.string.onboarding_boox_freeze_confirm_cta),
                                onClick = callbacks.onConfirmBooxFreezeExcluded,
                                isInverted = true,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag(UiTestTags.ONBOARDING_FREEZE_CONFIRM_CTA)
                            )
                            TactileActionButton(
                                text = stringResource(R.string.onboarding_boox_freeze_open_again_cta),
                                onClick = callbacks.onOpenBooxAppManagement,
                                isInverted = false,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag(UiTestTags.ONBOARDING_FREEZE_OPEN_AGAIN_CTA)
                            )
                        }
                    }
                }
            }
            else -> {
                Stage3RecommendedActionCard(
                    title = stringResource(R.string.settings_boox_freeze_title),
                    badge = stringResource(R.string.onboarding_battery_recommended_badge),
                    body = booxFreezeBodyText,
                    note = stringResource(R.string.onboarding_boox_freeze_note),
                    ctaText = openAppManagementCta,
                    ctaWidth = stage3ActionWidth,
                    ctaTestTag = UiTestTags.ONBOARDING_FREEZE_OPEN_CTA,
                    onClick = callbacks.onOpenBooxAppManagement
                )
            }
        }

        BrutalistShadowBox(modifier = Modifier.fillMaxWidth(), shadowOffset = 3.dp) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(EinkWhite, RectangleShape)
                    .border(2.dp, EinkBlack, RectangleShape)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.settings_naviball_title),
                        color = EinkBlack,
                        fontFamily = GoogleSansFlex,
                        fontWeight = FontWeight.Bold,
                        fontSize = BooxTextSizes.Title,
                        letterSpacing = 0.5.sp,
                        modifier = Modifier.weight(1f).padding(end = 8.dp)
                    )
                    if (!state.isNaviBallSyncEnabled) {
                        Stage3Badge(
                            text = stringResource(R.string.onboarding_quick_tile_badge),
                            isInverted = false,
                            modifier = Modifier.widthIn(min = stage3ActionWidth)
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.onboarding_naviball_body),
                        color = EinkDarkGray,
                        fontFamily = GoogleSansFlex,
                        fontSize = BooxTextSizes.Body,
                        lineHeight = 21.sp,
                        modifier = Modifier.weight(1f)
                    )

                    TactileActionButton(
                        text = if (state.isNaviBallSyncEnabled) onLabel else offLabel,
                        onClick = { callbacks.onToggleNaviBallSync(!state.isNaviBallSyncEnabled) },
                        isInverted = state.isNaviBallSyncEnabled,
                        modifier = Modifier.width(stage3ActionWidth)
                    )
                }

                if (state.isNaviBallSyncEnabled) {
                    TactileActionButton(
                        text = stringResource(R.string.onboarding_open_naviball_cta),
                        onClick = callbacks.onOpenNaviBallSettings,
                        isInverted = false,
                        trailingIconRes = R.drawable.ic_arrow_forward,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        BrutalistShadowBox(modifier = Modifier.fillMaxWidth(), shadowOffset = 3.dp) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(EinkWhite, RectangleShape)
                    .border(2.dp, EinkBlack, RectangleShape)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(R.string.settings_tile_title),
                            color = EinkBlack,
                            fontFamily = GoogleSansFlex,
                            fontWeight = FontWeight.Bold,
                            fontSize = BooxTextSizes.Title,
                            letterSpacing = 0.5.sp,
                            modifier = Modifier.weight(1f).padding(end = 8.dp)
                        )
                        Stage3Badge(
                            text = stringResource(R.string.onboarding_quick_tile_badge),
                            isInverted = false,
                            modifier = Modifier.widthIn(min = stage3ActionWidth)
                        )
                    }

                    Text(
                        text = stringResource(R.string.onboarding_quick_tile_body),
                        color = EinkDarkGray,
                        fontFamily = GoogleSansFlex,
                        fontSize = BooxTextSizes.Body,
                        lineHeight = 21.sp
                    )
                }

                TactileActionButton(
                    text = stringResource(
                        if (state.isQuickTileAdded) {
                            R.string.settings_tile_btn_added
                        } else {
                            R.string.onboarding_add_tile_cta
                        }
                    ),
                    onClick = callbacks.onAddQuickTile,
                    isInverted = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        Stage3BadgeCard(
            title = stringResource(R.string.onboarding_zoom_style_title),
            badgeText = stringResource(R.string.onboarding_quick_tile_badge),
            badgeInverted = false,
            body = stringResource(R.string.onboarding_zoom_style_body),
            badgeWidth = stage3ActionWidth,
            badgeMinWidthOnly = true,
            spacingDp = 10
        )

        Spacer(modifier = Modifier.height(4.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TactileActionButton(
                text = stringResource(R.string.onboarding_back_cta),
                onClick = onGoToStep2,
                isInverted = false,
                modifier = Modifier
                    .widthIn(min = stage3ActionWidth)
                    .defaultMinSize(minHeight = 52.dp)
            )
            TactilePrimaryButton(
                text = stringResource(R.string.onboarding_finish_cta),
                onClick = onFinishOnboarding,
                inverted = false,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun Stage3BadgeCard(
    title: String,
    badgeText: String,
    badgeInverted: Boolean,
    body: String,
    badgeWidth: Dp,
    badgeMinWidthOnly: Boolean = false,
    badgeTestTag: String? = null,
    spacingDp: Int = 8
) {
    BrutalistShadowBox(modifier = Modifier.fillMaxWidth(), shadowOffset = 3.dp) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(EinkWhite, RectangleShape)
                .border(2.dp, EinkBlack, RectangleShape)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(spacingDp.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = title,
                    color = EinkBlack,
                    fontFamily = GoogleSansFlex,
                    fontWeight = FontWeight.Bold,
                    fontSize = BooxTextSizes.Title,
                    letterSpacing = 0.5.sp,
                    modifier = Modifier.weight(1f).padding(end = 8.dp)
                )
                val baseBadgeModifier = if (badgeMinWidthOnly) {
                    Modifier.widthIn(min = badgeWidth)
                } else {
                    Modifier.width(badgeWidth)
                }
                Stage3Badge(
                    text = badgeText,
                    isInverted = badgeInverted,
                    modifier = if (badgeTestTag != null) baseBadgeModifier.testTag(badgeTestTag) else baseBadgeModifier
                )
            }
            Text(
                text = body,
                color = EinkDarkGray,
                fontFamily = GoogleSansFlex,
                fontSize = BooxTextSizes.Body,
                lineHeight = 21.sp
            )
        }
    }
}

@Composable
private fun Stage3Badge(
    text: String,
    isInverted: Boolean,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .background(if (isInverted) EinkBlack else EinkLightGray, RectangleShape)
            .border(1.5.dp, EinkBlack, RectangleShape)
            .padding(horizontal = 7.dp, vertical = 2.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            color = if (isInverted) EinkWhite else EinkBlack,
            fontFamily = GoogleSansFlex,
            fontWeight = FontWeight.Bold,
            fontSize = BooxTextSizes.Caption,
            letterSpacing = 0.5.sp,
            maxLines = 1
        )
    }
}

@Composable
private fun Stage3RecommendedActionCard(
    title: String,
    badge: String,
    body: String,
    ctaText: String,
    ctaWidth: Dp,
    note: String? = null,
    ctaTestTag: String? = null,
    onClick: () -> Unit
) {
    BrutalistShadowBox(modifier = Modifier.fillMaxWidth(), shadowOffset = 3.dp) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(EinkWhite, RectangleShape)
                .border(2.dp, EinkBlack, RectangleShape)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = title,
                    color = EinkBlack,
                    fontFamily = GoogleSansFlex,
                    fontWeight = FontWeight.Bold,
                    fontSize = BooxTextSizes.Title,
                    letterSpacing = 0.5.sp,
                    modifier = Modifier.weight(1f).padding(end = 8.dp)
                )
                Stage3Badge(
                    text = badge,
                    isInverted = false,
                    modifier = Modifier.widthIn(min = ctaWidth)
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = body,
                        color = EinkDarkGray,
                        fontFamily = GoogleSansFlex,
                        fontSize = BooxTextSizes.Body,
                        lineHeight = 21.sp
                    )
                    if (!note.isNullOrBlank()) {
                        Text(
                            text = note,
                            color = EinkDarkGray,
                            fontFamily = GoogleSansFlex,
                            fontSize = BooxTextSizes.BodySecondary,
                            lineHeight = 20.sp
                        )
                    }
                }
                TactileActionButton(
                    text = ctaText,
                    onClick = onClick,
                    isInverted = false,
                    trailingIconRes = R.drawable.ic_arrow_forward,
                    modifier = Modifier
                        .width(ctaWidth)
                        .let { if (ctaTestTag != null) it.testTag(ctaTestTag) else it }
                )
            }
        }
    }
}
