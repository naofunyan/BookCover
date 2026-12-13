package com.naofunyan.bookcover.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.naofunyan.bookcover.R
import com.naofunyan.bookcover.ui.UiTestTags
import com.naofunyan.bookcover.ui.components.ChevronUpDownIcon
import com.naofunyan.bookcover.ui.theme.BooxTextSizes
import com.naofunyan.bookcover.ui.theme.GoogleSansFlex
import com.naofunyan.bookcover.ui.theme.BrutalistShadowBox
import com.naofunyan.bookcover.ui.theme.EinkBlack
import com.naofunyan.bookcover.ui.theme.EinkDarkGray
import com.naofunyan.bookcover.ui.theme.EinkWhite

@Composable
internal fun OnboardingStageSync(
    state: BookCoverUiState,
    callbacks: BookCoverCallbacks,
    subtextMaxWidthDp: Float = 540f,
    onOpenReadingApps: () -> Unit = {},
    isCompactMobile: Boolean = false,
    isTwoColumnGrid: Boolean = false
) {
    val onLabel = stringResource(R.string.common_on)
    val offLabel = stringResource(R.string.common_off)
    val batteryCta = stringResource(R.string.onboarding_battery_cta)
    val openAppManagementCta = stringResource(R.string.common_open)
    val unrestrictedBadgeLabel = stringResource(R.string.onboarding_battery_allowed_badge)
    val doneBadgeLabel = stringResource(R.string.onboarding_boox_freeze_done_badge)
    val recommendedBadgeLabel = stringResource(R.string.onboarding_battery_recommended_badge)
    val optionalBadgeLabel = stringResource(R.string.onboarding_quick_tile_badge)
    var isOptionalShortcutsExpanded by rememberSaveable { mutableStateOf(false) }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(if (isCompactMobile) 16.dp else 14.dp)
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
            recommendedBadgeLabel,
            optionalBadgeLabel,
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
            val badgeChromeDp = 24.dp // 2 * 7.dp padding + 2 * 1.5.dp border + 3.dp shadow offset + 4.dp slack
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
                textMeasurer.measure(doneBadgeLabel, badgeTextStyle).size.width,
                textMeasurer.measure(recommendedBadgeLabel, badgeTextStyle).size.width,
                textMeasurer.measure(optionalBadgeLabel, badgeTextStyle).size.width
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
                lineHeight = if (isCompactMobile || isTwoColumnGrid) 18.sp else 32.sp,
                letterSpacing = 1.2.sp,
                textAlign = TextAlign.Center
            )

            Text(
                text = stringResource(R.string.onboarding_step3_title),
                color = EinkBlack,
                fontFamily = GoogleSansFlex,
                fontWeight = FontWeight.ExtraBold,
                fontSize = if (isCompactMobile) 21.sp else BooxTextSizes.HeroHeader,
                lineHeight = if (isCompactMobile) 26.sp else 28.sp,
                textAlign = TextAlign.Center,
                style = if (isCompactMobile) TextStyle(lineBreak = LineBreak.Heading) else TextStyle.Default
            )

            Text(
                text = stringResource(R.string.onboarding_step3_body),
                color = EinkBlack,
                fontFamily = GoogleSansFlex,
                fontSize = if (isCompactMobile) 15.sp else BooxTextSizes.Title,
                fontWeight = FontWeight.Medium,
                lineHeight = if (isCompactMobile) 22.sp else 26.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.widthIn(max = subtextMaxWidthDp.dp)
            )
        }

        val batteryBodyText = stringResource(R.string.onboarding_battery_body)
        val booxFreezeBodyText = stringResource(R.string.onboarding_boox_freeze_body)
        val booxFreezeNoteText = stringResource(R.string.onboarding_boox_freeze_note)
        val recommendedBadgeText = recommendedBadgeLabel
        val activeReaderNames = remember(state.readerSourceStatuses) {
            state.readerSourceStatuses.filter { it.isEnabled }.map { it.displayName }
        }

        if (isTwoColumnGrid) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Stage3AutoSyncCard(
                    isEnabled = state.isAutoSyncEnabled,
                    onLabel = onLabel,
                    offLabel = offLabel,
                    actionWidth = stage3ActionWidth,
                    isCompactMobile = isCompactMobile,
                    stackActionAtBottom = true,
                    fillHeight = true,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    onToggle = { callbacks.onToggleAutoSync(!state.isAutoSyncEnabled) }
                )

                if (state.isBatteryOptimizedWhitelisted) {
                    Stage3BadgeCard(
                        title = stringResource(R.string.settings_battery_title),
                        badgeText = stringResource(R.string.onboarding_battery_allowed_badge),
                        badgeInverted = true,
                        body = batteryBodyText,
                        badgeWidth = stage3ActionWidth,
                        badgeMinWidthOnly = true,
                        isCompactMobile = isCompactMobile,
                        fillHeight = true,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                    )
                } else {
                    Stage3RecommendedActionCard(
                        title = stringResource(R.string.settings_battery_title),
                        badge = recommendedBadgeText,
                        body = batteryBodyText,
                        ctaText = batteryCta,
                        ctaWidth = stage3ActionWidth,
                        isCompactMobile = isCompactMobile,
                        stackActionAtBottom = true,
                        fillHeight = true,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                        onClick = callbacks.onOpenBatteryWhitelist
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                val freezeModifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                when {
                    state.isBooxFreezeConfirmed -> {
                        Stage3BadgeCard(
                            title = stringResource(R.string.settings_boox_freeze_title),
                            badgeText = stringResource(R.string.onboarding_boox_freeze_done_badge),
                            badgeInverted = true,
                            body = booxFreezeBodyText,
                            badgeWidth = stage3ActionWidth,
                            badgeMinWidthOnly = true,
                            badgeTestTag = UiTestTags.ONBOARDING_FREEZE_DONE_BADGE,
                            isCompactMobile = isCompactMobile,
                            fillHeight = true,
                            modifier = freezeModifier
                        )
                    }
                    state.hasOpenedBooxFreeze -> {
                        Stage3BooxFreezeVisitedCard(
                            body = booxFreezeBodyText,
                            note = booxFreezeNoteText,
                            recommendedBadge = recommendedBadgeText,
                            badgeMinWidth = stage3ActionWidth,
                            isCompactMobile = isCompactMobile,
                            isTwoColumnGrid = true,
                            fillHeight = true,
                            modifier = freezeModifier,
                            onConfirmExcluded = callbacks.onConfirmBooxFreezeExcluded,
                            onOpenAgain = callbacks.onOpenBooxAppManagement
                        )
                    }
                    else -> {
                        Stage3RecommendedActionCard(
                            title = stringResource(R.string.settings_boox_freeze_title),
                            badge = recommendedBadgeText,
                            body = booxFreezeBodyText,
                            note = booxFreezeNoteText,
                            ctaText = openAppManagementCta,
                            ctaWidth = stage3ActionWidth,
                            ctaTestTag = UiTestTags.ONBOARDING_FREEZE_OPEN_CTA,
                            isCompactMobile = isCompactMobile,
                            stackActionAtBottom = true,
                            fillHeight = true,
                            modifier = freezeModifier,
                            onClick = callbacks.onOpenBooxAppManagement
                        )
                    }
                }

                Stage3ReadingAppsCard(
                    activeReaderNames = activeReaderNames,
                    ctaText = openAppManagementCta,
                    ctaWidth = stage3ActionWidth,
                    isCompactMobile = isCompactMobile,
                    stackActionAtBottom = true,
                    fillHeight = true,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    onClick = onOpenReadingApps
                )
            }
        } else {
            Stage3AutoSyncCard(
                isEnabled = state.isAutoSyncEnabled,
                onLabel = onLabel,
                offLabel = offLabel,
                actionWidth = stage3ActionWidth,
                isCompactMobile = isCompactMobile,
                onToggle = { callbacks.onToggleAutoSync(!state.isAutoSyncEnabled) }
            )

            if (state.isBatteryOptimizedWhitelisted) {
                Stage3BadgeCard(
                    title = stringResource(R.string.settings_battery_title),
                    badgeText = stringResource(R.string.onboarding_battery_allowed_badge),
                    badgeInverted = true,
                    body = batteryBodyText,
                    badgeWidth = stage3ActionWidth,
                    isCompactMobile = isCompactMobile
                )
            } else {
                Stage3RecommendedActionCard(
                    title = stringResource(R.string.settings_battery_title),
                    badge = recommendedBadgeText,
                    body = batteryBodyText,
                    ctaText = batteryCta,
                    ctaWidth = stage3ActionWidth,
                    isCompactMobile = isCompactMobile,
                    onClick = callbacks.onOpenBatteryWhitelist
                )
            }

            when {
                state.isBooxFreezeConfirmed -> {
                    Stage3BadgeCard(
                        title = stringResource(R.string.settings_boox_freeze_title),
                        badgeText = stringResource(R.string.onboarding_boox_freeze_done_badge),
                        badgeInverted = true,
                        body = booxFreezeBodyText,
                        badgeWidth = stage3ActionWidth,
                        badgeTestTag = UiTestTags.ONBOARDING_FREEZE_DONE_BADGE,
                        isCompactMobile = isCompactMobile
                    )
                }
                state.hasOpenedBooxFreeze -> {
                    Stage3BooxFreezeVisitedCard(
                        body = booxFreezeBodyText,
                        note = booxFreezeNoteText,
                        recommendedBadge = recommendedBadgeText,
                        badgeMinWidth = stage3ActionWidth,
                        isCompactMobile = isCompactMobile,
                        isTwoColumnGrid = false,
                        fillHeight = false,
                        onConfirmExcluded = callbacks.onConfirmBooxFreezeExcluded,
                        onOpenAgain = callbacks.onOpenBooxAppManagement
                    )
                }
                else -> {
                    Stage3RecommendedActionCard(
                        title = stringResource(R.string.settings_boox_freeze_title),
                        badge = recommendedBadgeText,
                        body = booxFreezeBodyText,
                        note = booxFreezeNoteText,
                        ctaText = openAppManagementCta,
                        ctaWidth = stage3ActionWidth,
                        ctaTestTag = UiTestTags.ONBOARDING_FREEZE_OPEN_CTA,
                        isCompactMobile = isCompactMobile,
                        onClick = callbacks.onOpenBooxAppManagement
                    )
                }
            }

            Stage3ReadingAppsCard(
                activeReaderNames = activeReaderNames,
                ctaText = openAppManagementCta,
                ctaWidth = stage3ActionWidth,
                isCompactMobile = isCompactMobile,
                onClick = onOpenReadingApps
            )
        }

        BrutalistShadowBox(modifier = Modifier.fillMaxWidth(), shadowOffset = 2.dp) {
            Row(
                modifier = Modifier
                    .testTag(UiTestTags.ONBOARDING_OPTIONAL_SHORTCUTS_TOGGLE)
                    .fillMaxWidth()
                    .background(EinkWhite, RectangleShape)
                    .border(2.dp, EinkBlack, RectangleShape)
                    .clickable(role = Role.Button) {
                        isOptionalShortcutsExpanded = !isOptionalShortcutsExpanded
                    }
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = stringResource(R.string.onboarding_optional_shortcuts_title),
                        color = EinkBlack,
                        fontFamily = GoogleSansFlex,
                        fontWeight = FontWeight.Bold,
                        fontSize = BooxTextSizes.Title,
                        letterSpacing = 0.5.sp
                    )
                    Text(
                        text = stringResource(R.string.onboarding_optional_shortcuts_subtitle),
                        color = EinkBlack,
                        fontFamily = GoogleSansFlex,
                        fontWeight = FontWeight.Medium,
                        fontSize = BooxTextSizes.BodySecondary,
                        lineHeight = 20.sp
                    )
                }
                ChevronUpDownIcon(
                    pointingDown = !isOptionalShortcutsExpanded,
                    tint = EinkBlack,
                    size = 16.dp
                )
            }
        }

        if (isOptionalShortcutsExpanded) {
            @Suppress("UnusedBoxWithConstraintsScope")
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(UiTestTags.ONBOARDING_OPTIONAL_SHORTCUTS_CONTENT)
            ) {
                val useSideBySide = maxWidth >= 460.dp
                if (useSideBySide) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(IntrinsicSize.Min),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Stage3NaviBallCard(
                            isEnabled = state.isNaviBallSyncEnabled,
                            onLabel = onLabel,
                            offLabel = offLabel,
                            onToggle = { callbacks.onToggleNaviBallSync(!state.isNaviBallSyncEnabled) },
                            onOpenSettings = callbacks.onOpenNaviBallSettings,
                            fillHeight = true,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                        )
                        Stage3QuickTileCard(
                            isAdded = state.isQuickTileAdded,
                            onAddTile = callbacks.onAddQuickTile,
                            fillHeight = true,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                        )
                    }
                } else {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Stage3NaviBallCard(
                            isEnabled = state.isNaviBallSyncEnabled,
                            onLabel = onLabel,
                            offLabel = offLabel,
                            onToggle = { callbacks.onToggleNaviBallSync(!state.isNaviBallSyncEnabled) },
                            onOpenSettings = callbacks.onOpenNaviBallSettings,
                            fillHeight = false,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Stage3QuickTileCard(
                            isAdded = state.isQuickTileAdded,
                            onAddTile = callbacks.onAddQuickTile,
                            fillHeight = false,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }
    }
}

private val Stage3ShortcutHeaderMinHeight = 32.dp

@Composable
private fun Stage3NaviBallCard(
    isEnabled: Boolean,
    onLabel: String,
    offLabel: String,
    onToggle: () -> Unit,
    onOpenSettings: () -> Unit,
    fillHeight: Boolean,
    modifier: Modifier = Modifier
) {
    BrutalistShadowBox(modifier = modifier, shadowOffset = 3.dp) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .let { if (fillHeight) it.fillMaxHeight() else it }
                .background(EinkWhite, RectangleShape)
                .border(2.dp, EinkBlack, RectangleShape)
                .padding(14.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = Stage3ShortcutHeaderMinHeight),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.settings_naviball_title),
                        color = EinkBlack,
                        fontFamily = GoogleSansFlex,
                        fontWeight = FontWeight.Bold,
                        fontSize = BooxTextSizes.Title,
                        letterSpacing = 0.4.sp,
                        modifier = Modifier.weight(1f)
                    )
                    Box(
                        modifier = Modifier
                            .heightIn(min = Stage3ShortcutHeaderMinHeight)
                            .background(
                                if (isEnabled) EinkBlack else EinkWhite,
                                RectangleShape
                            )
                            .border(1.5.dp, EinkBlack, RectangleShape)
                            .clickable(role = Role.Button, onClick = onToggle)
                            .padding(horizontal = 9.dp, vertical = 4.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (isEnabled) onLabel else offLabel,
                            color = if (isEnabled) EinkWhite else EinkBlack,
                            fontFamily = GoogleSansFlex,
                            fontWeight = FontWeight.Bold,
                            fontSize = BooxTextSizes.Caption,
                            lineHeight = 16.sp,
                            letterSpacing = 0.5.sp,
                            maxLines = 1
                        )
                    }
                }
                Text(
                    text = stringResource(R.string.onboarding_naviball_body),
                    color = EinkBlack,
                    fontFamily = GoogleSansFlex,
                    fontWeight = FontWeight.Medium,
                    fontSize = BooxTextSizes.Body,
                    lineHeight = 20.sp
                )
            }

            if (isEnabled) {
                TactileActionButton(
                    text = stringResource(R.string.onboarding_open_naviball_cta),
                    onClick = onOpenSettings,
                    isInverted = false,
                    trailingIconRes = R.drawable.ic_arrow_forward,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 14.dp)
                )
            } else {
                TactileActionButton(
                    text = stringResource(R.string.onboarding_naviball_enable_cta),
                    onClick = onToggle,
                    isInverted = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 14.dp)
                )
            }
        }
    }
}

@Composable
private fun Stage3QuickTileCard(
    isAdded: Boolean,
    onAddTile: () -> Unit,
    fillHeight: Boolean,
    modifier: Modifier = Modifier
) {
    BrutalistShadowBox(modifier = modifier, shadowOffset = 3.dp) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .let { if (fillHeight) it.fillMaxHeight() else it }
                .background(EinkWhite, RectangleShape)
                .border(2.dp, EinkBlack, RectangleShape)
                .padding(14.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = Stage3ShortcutHeaderMinHeight),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.settings_tile_title),
                        color = EinkBlack,
                        fontFamily = GoogleSansFlex,
                        fontWeight = FontWeight.Bold,
                        fontSize = BooxTextSizes.Title,
                        letterSpacing = 0.4.sp
                    )
                }
                Text(
                    text = stringResource(R.string.onboarding_quick_tile_body),
                    color = EinkBlack,
                    fontFamily = GoogleSansFlex,
                    fontWeight = FontWeight.Medium,
                    fontSize = BooxTextSizes.Body,
                    lineHeight = 20.sp
                )
            }

            TactileActionButton(
                text = stringResource(
                    if (isAdded) {
                        R.string.settings_tile_btn_added
                    } else {
                        R.string.onboarding_add_tile_cta
                    }
                ),
                onClick = onAddTile,
                isInverted = !isAdded,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 14.dp)
            )
        }
    }
}

@Composable
private fun Stage3AutoSyncCard(
    isEnabled: Boolean,
    onLabel: String,
    offLabel: String,
    actionWidth: Dp,
    isCompactMobile: Boolean,
    stackActionAtBottom: Boolean = false,
    fillHeight: Boolean = false,
    modifier: Modifier = Modifier.fillMaxWidth(),
    onToggle: () -> Unit
) {
    BrutalistShadowBox(modifier = modifier, shadowOffset = 3.dp) {
        if (stackActionAtBottom || isCompactMobile) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .let { if (fillHeight) it.fillMaxHeight() else it }
                    .background(EinkWhite, RectangleShape)
                    .border(2.dp, EinkBlack, RectangleShape)
                    .padding(16.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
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
                        color = EinkBlack,
                        fontFamily = GoogleSansFlex,
                        fontWeight = FontWeight.Medium,
                        fontSize = BooxTextSizes.Body,
                        lineHeight = if (isCompactMobile) 22.sp else 21.sp
                    )
                }

                TactileActionButton(
                    text = if (isEnabled) onLabel else offLabel,
                    onClick = onToggle,
                    isInverted = isEnabled,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 14.dp)
                )
            }
        } else {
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
                        color = EinkBlack,
                        fontFamily = GoogleSansFlex,
                        fontWeight = FontWeight.Medium,
                        fontSize = BooxTextSizes.Body,
                        lineHeight = 21.sp
                    )
                }

                TactileActionButton(
                    text = if (isEnabled) onLabel else offLabel,
                    onClick = onToggle,
                    isInverted = isEnabled,
                    modifier = Modifier.width(actionWidth)
                )
            }
        }
    }
}

@Composable
private fun Stage3BooxFreezeVisitedCard(
    body: String,
    note: String,
    recommendedBadge: String,
    badgeMinWidth: Dp,
    isCompactMobile: Boolean,
    isTwoColumnGrid: Boolean,
    fillHeight: Boolean = false,
    modifier: Modifier = Modifier.fillMaxWidth(),
    onConfirmExcluded: () -> Unit,
    onOpenAgain: () -> Unit
) {
    BrutalistShadowBox(modifier = modifier, shadowOffset = 3.dp) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .let { if (fillHeight) it.fillMaxHeight() else it }
                .background(EinkWhite, RectangleShape)
                .border(2.dp, EinkBlack, RectangleShape)
                .padding(16.dp),
            verticalArrangement = if (fillHeight) {
                Arrangement.SpaceBetween
            } else {
                Arrangement.spacedBy(if (isCompactMobile) 14.dp else 12.dp)
            }
        ) {
            if (isCompactMobile) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Stage3Badge(
                            text = recommendedBadge,
                            isInverted = false
                        )
                        Text(
                            text = stringResource(R.string.settings_boox_freeze_title),
                            color = EinkBlack,
                            fontFamily = GoogleSansFlex,
                            fontWeight = FontWeight.Bold,
                            fontSize = BooxTextSizes.Title,
                            letterSpacing = 0.5.sp
                        )
                    }
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = body,
                            color = EinkBlack,
                            fontFamily = GoogleSansFlex,
                            fontWeight = FontWeight.Medium,
                            fontSize = BooxTextSizes.Body,
                            lineHeight = 22.sp
                        )
                        Text(
                            text = note,
                            color = EinkBlack,
                            fontFamily = GoogleSansFlex,
                            fontWeight = FontWeight.Medium,
                            fontSize = BooxTextSizes.BodySecondary,
                            lineHeight = 21.sp
                        )
                    }
                }
            } else {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(if (isTwoColumnGrid) 6.dp else 4.dp)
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
                            text = recommendedBadge,
                            isInverted = false,
                            modifier = if (isTwoColumnGrid) Modifier else Modifier.widthIn(min = badgeMinWidth)
                        )
                    }
                    Text(
                        text = body,
                        color = EinkBlack,
                        fontFamily = GoogleSansFlex,
                        fontWeight = FontWeight.Medium,
                        fontSize = BooxTextSizes.Body,
                        lineHeight = 21.sp
                    )
                    Text(
                        text = note,
                        color = EinkBlack,
                        fontFamily = GoogleSansFlex,
                        fontWeight = FontWeight.Medium,
                        fontSize = BooxTextSizes.BodySecondary,
                        lineHeight = 20.sp
                    )
                }
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .let { if (fillHeight) it.padding(top = 12.dp) else it },
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                TactileActionButton(
                    text = stringResource(R.string.onboarding_boox_freeze_confirm_cta),
                    onClick = onConfirmExcluded,
                    isInverted = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag(UiTestTags.ONBOARDING_FREEZE_CONFIRM_CTA)
                )
                TactileActionButton(
                    text = stringResource(R.string.onboarding_boox_freeze_open_again_cta),
                    onClick = onOpenAgain,
                    isInverted = false,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag(UiTestTags.ONBOARDING_FREEZE_OPEN_AGAIN_CTA)
                )
            }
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
    spacingDp: Int = 8,
    isCompactMobile: Boolean = false,
    fillHeight: Boolean = false,
    modifier: Modifier = Modifier.fillMaxWidth()
) {
    BrutalistShadowBox(modifier = modifier, shadowOffset = 3.dp) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .let { if (fillHeight) it.fillMaxHeight() else it }
                .background(EinkWhite, RectangleShape)
                .border(2.dp, EinkBlack, RectangleShape)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(if (isCompactMobile) 10.dp else spacingDp.dp)
        ) {
            val baseBadgeModifier = when {
                isCompactMobile -> Modifier.widthIn(min = 76.dp)
                badgeMinWidthOnly -> Modifier.widthIn(min = 84.dp)
                else -> Modifier.widthIn(min = badgeWidth)
            }
            val resolvedBadgeModifier = if (badgeTestTag != null) {
                baseBadgeModifier.testTag(badgeTestTag)
            } else {
                baseBadgeModifier
            }
            if (isCompactMobile) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Stage3Badge(
                        text = badgeText,
                        isInverted = badgeInverted,
                        modifier = resolvedBadgeModifier
                    )
                    Text(
                        text = title,
                        color = EinkBlack,
                        fontFamily = GoogleSansFlex,
                        fontWeight = FontWeight.Bold,
                        fontSize = BooxTextSizes.Title,
                        letterSpacing = 0.5.sp
                    )
                }
            } else {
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
                        text = badgeText,
                        isInverted = badgeInverted,
                        modifier = resolvedBadgeModifier
                    )
                }
            }
            Text(
                text = body,
                color = EinkBlack,
                fontFamily = GoogleSansFlex,
                fontWeight = FontWeight.Medium,
                fontSize = BooxTextSizes.Body,
                lineHeight = if (isCompactMobile) 22.sp else 21.sp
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
            .background(if (isInverted) EinkBlack else EinkWhite, RectangleShape)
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
    isCompactMobile: Boolean = false,
    stackActionAtBottom: Boolean = false,
    fillHeight: Boolean = false,
    modifier: Modifier = Modifier.fillMaxWidth(),
    onClick: () -> Unit
) {
    BrutalistShadowBox(modifier = modifier, shadowOffset = 3.dp) {
        if (isCompactMobile) {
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
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Stage3Badge(
                        text = badge,
                        isInverted = false
                    )
                    Text(
                        text = title,
                        color = EinkBlack,
                        fontFamily = GoogleSansFlex,
                        fontWeight = FontWeight.Bold,
                        fontSize = BooxTextSizes.Title,
                        letterSpacing = 0.5.sp
                    )
                }
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = body,
                        color = EinkBlack,
                        fontFamily = GoogleSansFlex,
                        fontWeight = FontWeight.Medium,
                        fontSize = BooxTextSizes.Body,
                        lineHeight = 22.sp
                    )
                    if (!note.isNullOrBlank()) {
                        Text(
                            text = note,
                            color = EinkBlack,
                            fontFamily = GoogleSansFlex,
                            fontWeight = FontWeight.Medium,
                            fontSize = BooxTextSizes.BodySecondary,
                            lineHeight = 21.sp
                        )
                    }
                }
                TactileActionButton(
                    text = ctaText,
                    onClick = onClick,
                    isInverted = false,
                    trailingIconRes = R.drawable.ic_arrow_forward,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 2.dp)
                        .let { if (ctaTestTag != null) it.testTag(ctaTestTag) else it }
                )
            }
        } else if (stackActionAtBottom) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .let { if (fillHeight) it.fillMaxHeight() else it }
                    .background(EinkWhite, RectangleShape)
                    .border(2.dp, EinkBlack, RectangleShape)
                    .padding(16.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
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
                            isInverted = false
                        )
                    }
                    Text(
                        text = body,
                        color = EinkBlack,
                        fontFamily = GoogleSansFlex,
                        fontWeight = FontWeight.Medium,
                        fontSize = BooxTextSizes.Body,
                        lineHeight = 21.sp
                    )
                    if (!note.isNullOrBlank()) {
                        Text(
                            text = note,
                            color = EinkBlack,
                            fontFamily = GoogleSansFlex,
                            fontWeight = FontWeight.Medium,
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
                        .fillMaxWidth()
                        .padding(top = 14.dp)
                        .let { if (ctaTestTag != null) it.testTag(ctaTestTag) else it }
                )
            }
        } else {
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
                        modifier = Modifier
                            .padding(end = 3.dp)
                            .widthIn(min = (ctaWidth - 3.dp).coerceAtLeast(0.dp))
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
                            color = EinkBlack,
                            fontFamily = GoogleSansFlex,
                            fontWeight = FontWeight.Medium,
                            fontSize = BooxTextSizes.Body,
                            lineHeight = 21.sp
                        )
                        if (!note.isNullOrBlank()) {
                            Text(
                                text = note,
                                color = EinkBlack,
                                fontFamily = GoogleSansFlex,
                                fontWeight = FontWeight.Medium,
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
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Stage3ReadingAppsCard(
    activeReaderNames: List<String>,
    ctaText: String,
    ctaWidth: Dp,
    isCompactMobile: Boolean = false,
    stackActionAtBottom: Boolean = false,
    fillHeight: Boolean = false,
    modifier: Modifier = Modifier.fillMaxWidth(),
    onClick: () -> Unit
) {
    BrutalistShadowBox(modifier = modifier, shadowOffset = 3.dp) {
        if (isCompactMobile) {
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
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Stage3Badge(
                        text = stringResource(R.string.onboarding_quick_tile_badge),
                        isInverted = false
                    )
                    Text(
                        text = stringResource(R.string.settings_reading_apps_screen_title),
                        color = EinkBlack,
                        fontFamily = GoogleSansFlex,
                        fontWeight = FontWeight.Bold,
                        fontSize = BooxTextSizes.Title,
                        letterSpacing = 0.5.sp
                    )
                }
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = stringResource(R.string.onboarding_reading_apps_body),
                        color = EinkBlack,
                        fontFamily = GoogleSansFlex,
                        fontWeight = FontWeight.Medium,
                        fontSize = BooxTextSizes.Body,
                        lineHeight = 22.sp
                    )
                    if (activeReaderNames.isNotEmpty()) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            activeReaderNames.forEach { readerName ->
                                Box(
                                    modifier = Modifier
                                        .background(EinkWhite, RectangleShape)
                                        .border(1.5.dp, EinkBlack, RectangleShape)
                                        .padding(horizontal = 8.dp, vertical = 3.dp)
                                ) {
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            painter = painterResource(id = R.drawable.ic_check),
                                            contentDescription = null,
                                            tint = EinkBlack,
                                            modifier = Modifier.size(12.dp)
                                        )
                                        Text(
                                            text = readerName,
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
                TactileActionButton(
                    text = ctaText,
                    onClick = onClick,
                    isInverted = false,
                    trailingIconRes = R.drawable.ic_arrow_forward,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 2.dp)
                        .testTag(UiTestTags.ONBOARDING_READING_APPS_SHORTCUT)
                )
            }
        } else if (stackActionAtBottom) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .let { if (fillHeight) it.fillMaxHeight() else it }
                    .background(EinkWhite, RectangleShape)
                    .border(2.dp, EinkBlack, RectangleShape)
                    .padding(16.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(R.string.settings_reading_apps_screen_title),
                            color = EinkBlack,
                            fontFamily = GoogleSansFlex,
                            fontWeight = FontWeight.Bold,
                            fontSize = BooxTextSizes.Title,
                            letterSpacing = 0.5.sp,
                            modifier = Modifier.weight(1f).padding(end = 8.dp)
                        )
                        Stage3Badge(
                            text = stringResource(R.string.onboarding_quick_tile_badge),
                            isInverted = false
                        )
                    }
                    Text(
                        text = stringResource(R.string.onboarding_reading_apps_body),
                        color = EinkBlack,
                        fontFamily = GoogleSansFlex,
                        fontWeight = FontWeight.Medium,
                        fontSize = BooxTextSizes.Body,
                        lineHeight = 21.sp
                    )
                    if (activeReaderNames.isNotEmpty()) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            activeReaderNames.forEach { readerName ->
                                Box(
                                    modifier = Modifier
                                        .background(EinkWhite, RectangleShape)
                                        .border(1.5.dp, EinkBlack, RectangleShape)
                                        .padding(horizontal = 8.dp, vertical = 3.dp)
                                ) {
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            painter = painterResource(id = R.drawable.ic_check),
                                            contentDescription = null,
                                            tint = EinkBlack,
                                            modifier = Modifier.size(12.dp)
                                        )
                                        Text(
                                            text = readerName,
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
                TactileActionButton(
                    text = ctaText,
                    onClick = onClick,
                    isInverted = false,
                    trailingIconRes = R.drawable.ic_arrow_forward,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 14.dp)
                        .testTag(UiTestTags.ONBOARDING_READING_APPS_SHORTCUT)
                )
            }
        } else {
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
                        text = stringResource(R.string.settings_reading_apps_screen_title),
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
                        modifier = Modifier
                            .padding(end = 3.dp)
                            .widthIn(min = (ctaWidth - 3.dp).coerceAtLeast(0.dp))
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.onboarding_reading_apps_body),
                            color = EinkBlack,
                            fontFamily = GoogleSansFlex,
                            fontWeight = FontWeight.Medium,
                            fontSize = BooxTextSizes.Body,
                            lineHeight = 21.sp
                        )
                        if (activeReaderNames.isNotEmpty()) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                activeReaderNames.forEach { readerName ->
                                    Box(
                                        modifier = Modifier
                                            .background(EinkWhite, RectangleShape)
                                            .border(1.5.dp, EinkBlack, RectangleShape)
                                            .padding(horizontal = 8.dp, vertical = 3.dp)
                                    ) {
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Icon(
                                                painter = painterResource(id = R.drawable.ic_check),
                                                contentDescription = null,
                                                tint = EinkBlack,
                                                modifier = Modifier.size(12.dp)
                                            )
                                            Text(
                                                text = readerName,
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
                    TactileActionButton(
                        text = ctaText,
                        onClick = onClick,
                        isInverted = false,
                        trailingIconRes = R.drawable.ic_arrow_forward,
                        modifier = Modifier
                            .width(ctaWidth)
                            .testTag(UiTestTags.ONBOARDING_READING_APPS_SHORTCUT)
                    )
                }
            }
        }
    }
}
