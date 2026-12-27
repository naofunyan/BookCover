package com.naofunyan.bookcover.ui.components

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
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
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.naofunyan.bookcover.R
import com.naofunyan.bookcover.ui.UiTestTags
import com.naofunyan.bookcover.ui.theme.BooxTextSizes
import com.naofunyan.bookcover.ui.theme.GoogleSansFlex
import com.naofunyan.bookcover.ui.theme.EinkBlack
import com.naofunyan.bookcover.ui.theme.EinkDarkGray
import com.naofunyan.bookcover.ui.theme.EinkLightGray
import com.naofunyan.bookcover.ui.theme.EinkSecondaryGray
import com.naofunyan.bookcover.ui.theme.EinkWhite
import com.naofunyan.bookcover.ui.theme.LocalBooxUiProfile

enum class BookCoverTab(
    @param:StringRes val labelRes: Int,
    @param:DrawableRes val iconRes: Int
) {
    COVER(R.string.tab_cover, R.drawable.nav_cover),
    SETTINGS(R.string.tab_settings, R.drawable.nav_settings)
}

private const val TOP_BAR_CONTROL_MAX_USER_SCALE = 1.15f
private val TOP_BAR_CONTROL_VISUAL_HEIGHT = 38.dp
private val TOP_BAR_MIN_TOUCH_TARGET = 48.dp
private val POWER_SWITCH_THUMB_WIDTH = 20.dp

internal data class PrivacyButtonStyle(
    val backgroundColor: Color,
    val borderColor: Color,
    val contentColor: Color,
    val borderWidth: Dp
)

internal fun resolvePrivacyButtonStyle(
    isAppEnabled: Boolean,
    isPrivacyModeEnabled: Boolean
): PrivacyButtonStyle = when {
    !isAppEnabled -> PrivacyButtonStyle(
        backgroundColor = EinkLightGray,
        borderColor = EinkSecondaryGray,
        contentColor = EinkSecondaryGray,
        borderWidth = 1.5.dp
    )
    isPrivacyModeEnabled -> PrivacyButtonStyle(
        backgroundColor = EinkBlack,
        borderColor = EinkBlack,
        contentColor = EinkWhite,
        borderWidth = 2.dp
    )
    else -> PrivacyButtonStyle(
        backgroundColor = EinkWhite,
        borderColor = EinkBlack,
        contentColor = EinkBlack,
        borderWidth = 2.dp
    )
}

internal enum class TopBarLayoutTier {
    TIER_1_FULL,
    TIER_2_NO_ICON,
    TIER_3_TWO_ROW
}

@Composable
fun BookCoverTopBar(
    isAppEnabled: Boolean,
    onToggleAppEnabled: () -> Unit,
    modifier: Modifier = Modifier,
    isPrivacyModeEnabled: Boolean = false,
    onTogglePrivacyMode: () -> Unit = {},
    hasAvailableUpdate: Boolean = false,
    updateBadgeProgressPercent: Int? = null,
    onOpenUpdateModal: () -> Unit = {}
) {
    val booxUiProfile = LocalBooxUiProfile.current
    val currentDensity = LocalDensity.current
    val userScale = booxUiProfile.userUiScale.coerceAtLeast(0.75f)
    val cappedUserScale = userScale.coerceAtMost(TOP_BAR_CONTROL_MAX_USER_SCALE)
    val densityRatio = cappedUserScale / userScale
    val topBarDensity = remember(currentDensity.density, currentDensity.fontScale, densityRatio) {
        Density(
            density = currentDensity.density * densityRatio,
            fontScale = currentDensity.fontScale
        )
    }

    CompositionLocalProvider(LocalDensity provides topBarDensity) {
        val wordmarkDivisor = cappedUserScale.coerceAtLeast(1.0f) * topBarDensity.fontScale.coerceAtLeast(1.0f)
        val wordmarkTightSize = (18f / wordmarkDivisor).sp

        val appName = stringResource(R.string.app_name)
        val privacyLabel = stringResource(R.string.privacy_button_label)
        val onLabel = stringResource(R.string.common_on)
        val offLabel = stringResource(R.string.common_off)
        val updateBadgeLabel = when {
            updateBadgeProgressPercent != null && updateBadgeProgressPercent >= 0 -> "$updateBadgeProgressPercent%"
            else -> stringResource(R.string.common_update)
        }
        val textMeasurer = rememberTextMeasurer()

        Column(
            modifier = modifier
                .fillMaxWidth()
                .background(EinkWhite)
                .statusBarsPadding()
        ) {
            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                val density = LocalDensity.current
                val availableWidth = if (constraints.hasBoundedWidth) {
                    with(density) { constraints.maxWidth.toDp() }
                } else {
                    maxWidth
                }
                val isSpacious = availableWidth >= 480.dp
                val rowMinHeight = if (isSpacious) 70.dp else 60.dp
                val controlVisualHeight = if (isSpacious) 44.dp else TOP_BAR_CONTROL_VISUAL_HEIGHT
                val switchThumbWidth = if (isSpacious) 24.dp else POWER_SWITCH_THUMB_WIDTH
                val switchGripBarWidth = if (isSpacious) 2.5.dp else 2.dp
                val switchGripBarHeight = if (isSpacious) 16.dp else 13.dp
                val switchGripGap = if (isSpacious) 4.dp else 3.dp
                val controlFontSize = if (isSpacious) 14.sp else BooxTextSizes.Control
                val iconSize = if (isSpacious) 18.dp else 16.dp
                val iconTextGap = if (isSpacious) 6.dp else 5.dp
                val tier1ButtonHPad = if (isSpacious) 12.dp else 10.dp
                val tier1ControlGap = if (isSpacious) 10.dp else 8.dp
                val wordmarkSize = ((if (isSpacious) 25f else 22f) / wordmarkDivisor).sp

                val wordmarkWidthDp = remember(textMeasurer, density, appName, wordmarkSize) {
                    with(density) {
                        textMeasurer.measure(
                            text = appName,
                            style = TextStyle(
                                fontFamily = GoogleSansFlex,
                                fontWeight = FontWeight.Bold,
                                fontSize = wordmarkSize,
                                letterSpacing = 0.3.sp
                            ),
                            maxLines = 1,
                            softWrap = false
                        ).size.width.toDp()
                    }
                }
                val privacyLabelWidthDp = remember(textMeasurer, density, privacyLabel, controlFontSize) {
                    with(density) {
                        textMeasurer.measure(
                            text = privacyLabel,
                            style = TextStyle(
                                fontFamily = GoogleSansFlex,
                                fontWeight = FontWeight.Bold,
                                fontSize = controlFontSize,
                                letterSpacing = 0.2.sp
                            ),
                            maxLines = 1,
                            softWrap = false
                        ).size.width.toDp()
                    }
                }
                val onLabelWidthDp = remember(textMeasurer, density, onLabel, controlFontSize) {
                    with(density) {
                        textMeasurer.measure(
                            text = onLabel,
                            style = TextStyle(
                                fontFamily = GoogleSansFlex,
                                fontWeight = FontWeight.Bold,
                                fontSize = controlFontSize,
                                letterSpacing = 0.2.sp
                            ),
                            maxLines = 1,
                            softWrap = false
                        ).size.width.toDp()
                    }
                }
                val offLabelWidthDp = remember(textMeasurer, density, offLabel, controlFontSize) {
                    with(density) {
                        textMeasurer.measure(
                            text = offLabel,
                            style = TextStyle(
                                fontFamily = GoogleSansFlex,
                                fontWeight = FontWeight.Bold,
                                fontSize = controlFontSize,
                                letterSpacing = 0.2.sp
                            ),
                            maxLines = 1,
                            softWrap = false
                        ).size.width.toDp()
                    }
                }
                val updateBadgeLabelWidthDp = remember(textMeasurer, density, hasAvailableUpdate, updateBadgeLabel) {
                    if (hasAvailableUpdate) {
                        with(density) {
                            textMeasurer.measure(
                                text = updateBadgeLabel,
                                style = TextStyle(
                                    fontFamily = GoogleSansFlex,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = BooxTextSizes.Caption,
                                    letterSpacing = 0.4.sp
                                ),
                                maxLines = 1,
                                softWrap = false
                            ).size.width.toDp()
                        }
                    } else {
                        0.dp
                    }
                }

                val maxSwitchLabelWidthDp = maxOf(onLabelWidthDp, offLabelWidthDp)
                val switchHorizontalAllowance = if (isSpacious) 62.dp else 54.dp
                val privacyTier1Extra = if (isSpacious) 52.dp else 45.dp
                val badgeExpandedExtra = if (isSpacious) 52.dp else 45.dp
                val powerSwitchWidthDp = maxSwitchLabelWidthDp + switchHorizontalAllowance
                val privacyTier1WidthDp = privacyLabelWidthDp + privacyTier1Extra
                val privacyTier2WidthDp = privacyLabelWidthDp + 20.dp
                val badgeCompactWidthDp = if (isSpacious) 48.dp else 44.dp
                val badgeExpandedWidthDp = updateBadgeLabelWidthDp + badgeExpandedExtra
                val safetyBufferDp = 4.dp

                val tier1ExpandedFits = if (hasAvailableUpdate) {
                    32.dp + wordmarkWidthDp + 10.dp + badgeExpandedWidthDp + tier1ControlGap +
                        privacyTier1WidthDp + tier1ControlGap + powerSwitchWidthDp + safetyBufferDp <= availableWidth
                } else {
                    false
                }
                val tier1CompactFits = 32.dp + wordmarkWidthDp + 10.dp +
                    (if (hasAvailableUpdate) badgeCompactWidthDp + tier1ControlGap else 0.dp) +
                    privacyTier1WidthDp + tier1ControlGap + powerSwitchWidthDp + safetyBufferDp <= availableWidth
                val tier2Fits = 24.dp + wordmarkWidthDp + 8.dp +
                    (if (hasAvailableUpdate) badgeCompactWidthDp + 6.dp else 0.dp) +
                    privacyTier2WidthDp + 6.dp + powerSwitchWidthDp + safetyBufferDp <= availableWidth

                val tier = when {
                    tier1ExpandedFits || tier1CompactFits -> TopBarLayoutTier.TIER_1_FULL
                    tier2Fits -> TopBarLayoutTier.TIER_2_NO_ICON
                    else -> TopBarLayoutTier.TIER_3_TWO_ROW
                }
                val showExpandedUpdateBadge = tier == TopBarLayoutTier.TIER_1_FULL && tier1ExpandedFits

                when (tier) {
                    TopBarLayoutTier.TIER_1_FULL,
                    TopBarLayoutTier.TIER_2_NO_ICON -> {
                        val isTier1 = tier == TopBarLayoutTier.TIER_1_FULL
                        val horizontalPadding = if (isTier1) 16.dp else 12.dp
                        val controlGap = if (isTier1) tier1ControlGap else 6.dp
                        val minLogoGap = if (isTier1) 10.dp else 8.dp

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = rowMinHeight)
                                .padding(horizontal = horizontalPadding, vertical = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = appName,
                                color = EinkBlack,
                                fontFamily = GoogleSansFlex,
                                fontWeight = FontWeight.Bold,
                                fontSize = wordmarkSize,
                                letterSpacing = 0.3.sp,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .testTag(UiTestTags.TOP_BAR_WORDMARK)
                                    .weight(1f, fill = false)
                            )

                            Spacer(modifier = Modifier.width(minLogoGap))

                            Row(
                                horizontalArrangement = Arrangement.spacedBy(controlGap),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (hasAvailableUpdate) {
                                    BookCoverUpdateBadge(
                                        progressPercent = updateBadgeProgressPercent,
                                        onClick = onOpenUpdateModal,
                                        showExpandedLabel = showExpandedUpdateBadge,
                                        compactWidth = badgeCompactWidthDp,
                                        visualHeight = controlVisualHeight,
                                        iconSize = iconSize,
                                        iconTextGap = iconTextGap,
                                        expandedHorizontalPadding = tier1ButtonHPad
                                    )
                                }

                                BookCoverPrivacyButton(
                                    isAppEnabled = isAppEnabled,
                                    isPrivacyModeEnabled = isPrivacyModeEnabled,
                                    onToggle = onTogglePrivacyMode,
                                    showIcon = isTier1,
                                    tightPadding = !isTier1,
                                    visualHeight = controlVisualHeight,
                                    controlFontSize = controlFontSize,
                                    iconSize = iconSize,
                                    iconTextGap = iconTextGap,
                                    horizontalPadding = if (isTier1) tier1ButtonHPad else 8.dp
                                )

                                BookCoverPowerSwitch(
                                    isAppEnabled = isAppEnabled,
                                    onToggle = onToggleAppEnabled,
                                    switchWidth = powerSwitchWidthDp,
                                    visualHeight = controlVisualHeight,
                                    thumbWidth = switchThumbWidth,
                                    gripBarWidth = switchGripBarWidth,
                                    gripBarHeight = switchGripBarHeight,
                                    gripGap = switchGripGap,
                                    controlFontSize = controlFontSize
                                )
                            }
                        }
                    }

                    TopBarLayoutTier.TIER_3_TWO_ROW -> {
                        val row1NeedsTightWordmark = 24.dp + wordmarkWidthDp + 8.dp +
                            (if (hasAvailableUpdate) badgeCompactWidthDp + 6.dp else 0.dp) +
                            powerSwitchWidthDp + safetyBufferDp > availableWidth
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp)
                                .padding(top = 6.dp, bottom = 4.dp),
                            verticalArrangement = Arrangement.spacedBy(0.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = TOP_BAR_MIN_TOUCH_TARGET),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = appName,
                                    color = EinkBlack,
                                    fontFamily = GoogleSansFlex,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = if (row1NeedsTightWordmark) wordmarkTightSize else wordmarkSize,
                                    letterSpacing = 0.3.sp,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier
                                        .testTag(UiTestTags.TOP_BAR_WORDMARK)
                                        .weight(1f, fill = false)
                                )

                                Spacer(modifier = Modifier.width(8.dp))

                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    if (hasAvailableUpdate) {
                                        BookCoverUpdateBadge(
                                            progressPercent = updateBadgeProgressPercent,
                                            onClick = onOpenUpdateModal,
                                            showExpandedLabel = false,
                                            compactWidth = badgeCompactWidthDp,
                                            visualHeight = controlVisualHeight,
                                            iconSize = iconSize,
                                            iconTextGap = iconTextGap,
                                            expandedHorizontalPadding = tier1ButtonHPad
                                        )
                                    }

                                    BookCoverPowerSwitch(
                                        isAppEnabled = isAppEnabled,
                                        onToggle = onToggleAppEnabled,
                                        switchWidth = powerSwitchWidthDp,
                                        visualHeight = controlVisualHeight,
                                        thumbWidth = switchThumbWidth,
                                        gripBarWidth = switchGripBarWidth,
                                        gripBarHeight = switchGripBarHeight,
                                        gripGap = switchGripGap,
                                        controlFontSize = controlFontSize
                                    )
                                }
                            }

                            BookCoverPrivacyButton(
                                isAppEnabled = isAppEnabled,
                                isPrivacyModeEnabled = isPrivacyModeEnabled,
                                onToggle = onTogglePrivacyMode,
                                showIcon = true,
                                tightPadding = false,
                                fullWidth = true,
                                visualHeight = controlVisualHeight,
                                controlFontSize = controlFontSize,
                                iconSize = iconSize,
                                iconTextGap = iconTextGap,
                                horizontalPadding = tier1ButtonHPad
                            )
                        }
                    }
                }
            }
            HorizontalDivider(thickness = 2.dp, color = EinkBlack)
        }
    }
}

@Composable
private fun BookCoverPrivacyButton(
    isAppEnabled: Boolean,
    isPrivacyModeEnabled: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    showIcon: Boolean = true,
    tightPadding: Boolean = false,
    fullWidth: Boolean = false,
    visualHeight: Dp = TOP_BAR_CONTROL_VISUAL_HEIGHT,
    controlFontSize: androidx.compose.ui.unit.TextUnit = BooxTextSizes.Control,
    iconSize: Dp = 16.dp,
    iconTextGap: Dp = 5.dp,
    horizontalPadding: Dp = if (tightPadding) 8.dp else 10.dp
) {
    val active = isAppEnabled && isPrivacyModeEnabled
    val style = resolvePrivacyButtonStyle(
        isAppEnabled = isAppEnabled,
        isPrivacyModeEnabled = isPrivacyModeEnabled
    )
    val stateLabel = stringResource(
        if (active) R.string.power_switch_state_on else R.string.power_switch_state_off
    )
    val a11yDescription = stringResource(R.string.privacy_button_a11y, stateLabel)

    Box(
        modifier = modifier
            .testTag(UiTestTags.TOP_BAR_PRIVACY_BUTTON)
            .then(if (fullWidth) Modifier.fillMaxWidth() else Modifier)
            .defaultMinSize(minHeight = TOP_BAR_MIN_TOUCH_TARGET)
            .semantics {
                contentDescription = a11yDescription
                stateDescription = stateLabel
            }
            .clickable(
                role = Role.Switch,
                onClick = onToggle
            ),
        contentAlignment = Alignment.Center
    ) {
        Row(
            modifier = Modifier
                .then(if (fullWidth) Modifier.fillMaxWidth() else Modifier)
                .height(visualHeight)
                .border(style.borderWidth, style.borderColor, RectangleShape)
                .background(style.backgroundColor, RectangleShape)
                .padding(horizontal = horizontalPadding),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (showIcon) {
                Icon(
                    painter = painterResource(
                        id = if (active) R.drawable.ic_visibility_off else R.drawable.ic_visibility_on
                    ),
                    contentDescription = null,
                    tint = style.contentColor,
                    modifier = Modifier
                        .testTag(UiTestTags.TOP_BAR_PRIVACY_ICON)
                        .size(iconSize)
                )
                Spacer(modifier = Modifier.width(iconTextGap))
            }
            Text(
                text = stringResource(R.string.privacy_button_label),
                color = style.contentColor,
                fontFamily = GoogleSansFlex,
                fontWeight = FontWeight.Bold,
                fontSize = controlFontSize,
                letterSpacing = if (tightPadding) 0.sp else 0.2.sp,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

@Composable
private fun BookCoverUpdateBadge(
    progressPercent: Int?,
    onClick: () -> Unit,
    showExpandedLabel: Boolean,
    compactWidth: Dp,
    modifier: Modifier = Modifier,
    visualHeight: Dp = TOP_BAR_CONTROL_VISUAL_HEIGHT,
    iconSize: Dp = 16.dp,
    iconTextGap: Dp = 5.dp,
    expandedHorizontalPadding: Dp = 10.dp
) {
    val a11yDescription = stringResource(R.string.update_badge_a11y)
    val badgeLabel = when {
        progressPercent != null && progressPercent >= 0 -> "$progressPercent%"
        else -> stringResource(R.string.common_update)
    }

    Box(
        modifier = modifier
            .testTag(UiTestTags.TOP_BAR_UPDATE_BADGE)
            .defaultMinSize(minHeight = TOP_BAR_MIN_TOUCH_TARGET)
            .semantics {
                contentDescription = a11yDescription
            }
            .clickable(
                role = Role.Button,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Row(
            modifier = Modifier
                .height(visualHeight)
                .then(
                    if (showExpandedLabel) {
                        Modifier
                    } else {
                        Modifier.width(compactWidth)
                    }
                )
                .border(2.dp, EinkBlack, RectangleShape)
                .background(EinkBlack, RectangleShape)
                .padding(horizontal = if (showExpandedLabel) expandedHorizontalPadding else 4.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (!showExpandedLabel && progressPercent != null && progressPercent >= 0) {
                Text(
                    text = "$progressPercent%",
                    color = EinkWhite,
                    fontFamily = GoogleSansFlex,
                    fontWeight = FontWeight.Bold,
                    fontSize = BooxTextSizes.Caption,
                    maxLines = 1,
                    softWrap = false
                )
            } else {
                Icon(
                    painter = painterResource(id = R.drawable.ic_update),
                    contentDescription = null,
                    tint = EinkWhite,
                    modifier = Modifier.size(iconSize)
                )
                if (showExpandedLabel) {
                    Spacer(modifier = Modifier.width(iconTextGap))
                    Text(
                        text = badgeLabel,
                        color = EinkWhite,
                        fontFamily = GoogleSansFlex,
                        fontWeight = FontWeight.Bold,
                        fontSize = BooxTextSizes.Caption,
                        letterSpacing = 0.4.sp,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
    }
}

/**
 * Compact squared E-Ink inline toggle for the master BookCover on/off state.
 */
@Composable
private fun BookCoverPowerSwitch(
    isAppEnabled: Boolean,
    onToggle: () -> Unit,
    switchWidth: Dp,
    modifier: Modifier = Modifier,
    visualHeight: Dp = TOP_BAR_CONTROL_VISUAL_HEIGHT,
    thumbWidth: Dp = POWER_SWITCH_THUMB_WIDTH,
    gripBarWidth: Dp = 2.dp,
    gripBarHeight: Dp = 13.dp,
    gripGap: Dp = 3.dp,
    controlFontSize: androidx.compose.ui.unit.TextUnit = BooxTextSizes.Control
) {
    val stateLabel = stringResource(
        if (isAppEnabled) R.string.power_switch_state_on else R.string.power_switch_state_off
    )
    val a11yDescription = stringResource(R.string.power_switch_a11y, stateLabel)

    BrutalistInlineSwitch(
        checked = isAppEnabled,
        onCheckedChange = { onToggle() },
        switchWidth = switchWidth,
        modifier = modifier.testTag(UiTestTags.TOP_BAR_POWER_SWITCH),
        visualHeight = visualHeight,
        minTouchHeight = TOP_BAR_MIN_TOUCH_TARGET,
        thumbWidth = thumbWidth,
        gripBarWidth = gripBarWidth,
        gripBarHeight = gripBarHeight,
        gripGap = gripGap,
        controlFontSize = controlFontSize,
        thumbTestTag = UiTestTags.TOP_BAR_POWER_THUMB,
        gripTestTag = UiTestTags.TOP_BAR_POWER_THUMB_GRIP,
        contentDescriptionText = a11yDescription,
        stateDescriptionText = stateLabel
    )
}

@Composable
fun rememberBrutalistInlineSwitchWidth(
    controlFontSize: androidx.compose.ui.unit.TextUnit = BooxTextSizes.Control,
    horizontalAllowance: Dp = 54.dp
): Dp {
    val density = LocalDensity.current
    val textMeasurer = rememberTextMeasurer()
    val onLabel = stringResource(R.string.common_on)
    val offLabel = stringResource(R.string.common_off)
    return remember(textMeasurer, density, onLabel, offLabel, controlFontSize, horizontalAllowance) {
        val style = TextStyle(
            fontFamily = GoogleSansFlex,
            fontWeight = FontWeight.Bold,
            fontSize = controlFontSize,
            letterSpacing = 0.2.sp
        )
        val onWidth = with(density) {
            textMeasurer.measure(text = onLabel, style = style, maxLines = 1, softWrap = false).size.width.toDp()
        }
        val offWidth = with(density) {
            textMeasurer.measure(text = offLabel, style = style, maxLines = 1, softWrap = false).size.width.toDp()
        }
        maxOf(onWidth, offWidth) + horizontalAllowance
    }
}

/**
 * Reusable squared E-Ink inline switch matching the header power switch design.
 */
@Composable
fun BrutalistInlineSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    switchWidth: Dp,
    modifier: Modifier = Modifier,
    visualHeight: Dp = TOP_BAR_CONTROL_VISUAL_HEIGHT,
    minTouchHeight: Dp = TOP_BAR_MIN_TOUCH_TARGET,
    thumbWidth: Dp = POWER_SWITCH_THUMB_WIDTH,
    gripBarWidth: Dp = 2.dp,
    gripBarHeight: Dp = 13.dp,
    gripGap: Dp = 3.dp,
    controlFontSize: androidx.compose.ui.unit.TextUnit = BooxTextSizes.Control,
    thumbTestTag: String? = null,
    gripTestTag: String? = null,
    contentDescriptionText: String? = null,
    stateDescriptionText: String? = null,
    enabled: Boolean = true
) {
    val isDisabledOff = !enabled && !checked
    val borderColor = if (isDisabledOff) EinkDarkGray else EinkBlack
    val offContentColor = if (isDisabledOff) EinkDarkGray else EinkBlack
    Box(
        modifier = modifier
            .defaultMinSize(minHeight = minTouchHeight)
            .semantics {
                if (contentDescriptionText != null) {
                    contentDescription = contentDescriptionText
                }
                if (stateDescriptionText != null) {
                    stateDescription = stateDescriptionText
                }
            }
            .clickable(
                enabled = enabled,
                role = Role.Switch,
                onClick = { onCheckedChange(!checked) }
            ),
        contentAlignment = Alignment.Center
    ) {
        Row(
            modifier = Modifier
                .width(switchWidth)
                .height(visualHeight)
                .border(2.dp, borderColor, RectangleShape)
                .background(if (checked) EinkBlack else EinkWhite, RectangleShape)
                .padding(5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (checked) {
                // ON: white label on left, vertical white grip thumb on right
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = stringResource(R.string.common_on),
                        color = EinkWhite,
                        fontFamily = GoogleSansFlex,
                        fontWeight = FontWeight.Bold,
                        fontSize = controlFontSize,
                        letterSpacing = 0.2.sp,
                        maxLines = 1,
                        softWrap = false
                    )
                }
                PowerSwitchThumb(
                    checked = true,
                    thumbWidth = thumbWidth,
                    gripBarWidth = gripBarWidth,
                    gripBarHeight = gripBarHeight,
                    gripGap = gripGap,
                    thumbTestTag = thumbTestTag,
                    gripTestTag = gripTestTag
                )
            } else {
                // OFF: vertical black grip thumb on left, black label on right
                PowerSwitchThumb(
                    checked = false,
                    thumbWidth = thumbWidth,
                    gripBarWidth = gripBarWidth,
                    gripBarHeight = gripBarHeight,
                    gripGap = gripGap,
                    thumbTestTag = thumbTestTag,
                    gripTestTag = gripTestTag,
                    inactiveThumbColor = offContentColor
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = stringResource(R.string.common_off),
                        color = offContentColor,
                        fontFamily = GoogleSansFlex,
                        fontWeight = FontWeight.Bold,
                        fontSize = controlFontSize,
                        letterSpacing = 0.2.sp,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
    }
}

@Composable
private fun PowerSwitchThumb(
    checked: Boolean,
    thumbWidth: Dp,
    gripBarWidth: Dp,
    gripBarHeight: Dp,
    gripGap: Dp,
    thumbTestTag: String? = null,
    gripTestTag: String? = null,
    inactiveThumbColor: Color = EinkBlack
) {
    val thumbColor = if (checked) EinkWhite else inactiveThumbColor
    val gripColor = if (checked) EinkBlack else EinkWhite
    Box(
        modifier = Modifier
            .then(thumbTestTag?.let { Modifier.testTag(it) } ?: Modifier)
            .width(thumbWidth)
            .fillMaxHeight()
            .background(thumbColor, RectangleShape),
        contentAlignment = Alignment.Center
    ) {
        Row(
            modifier = Modifier.then(gripTestTag?.let { Modifier.testTag(it) } ?: Modifier),
            horizontalArrangement = Arrangement.spacedBy(gripGap),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .width(gripBarWidth)
                    .height(gripBarHeight)
                    .background(gripColor, RectangleShape)
            )
            Box(
                modifier = Modifier
                    .width(gripBarWidth)
                    .height(gripBarHeight)
                    .background(gripColor, RectangleShape)
            )
        }
    }
}

@Composable
fun BookCoverBottomBar(
    selectedTab: BookCoverTab,
    onTabSelected: (BookCoverTab) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(EinkWhite)
            .navigationBarsPadding()
    ) {
        HorizontalDivider(thickness = 2.dp, color = EinkBlack)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(58.dp)
                .background(EinkWhite)
                .padding(horizontal = 16.dp, vertical = 7.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            BookCoverTab.entries.forEach { tab ->
                val isSelected = tab == selectedTab
                val fg = if (isSelected) EinkBlack else EinkSecondaryGray

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .then(
                            if (isSelected) {
                                Modifier.border(2.dp, EinkBlack, RectangleShape)
                            } else {
                                Modifier
                            }
                        )
                        .background(EinkWhite)
                        .selectable(
                            selected = isSelected,
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            role = Role.Tab,
                            onClick = { onTabSelected(tab) }
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val tabLabel = stringResource(tab.labelRes)
                        Icon(
                            painter = painterResource(id = tab.iconRes),
                            contentDescription = null,
                            tint = fg,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(7.dp))
                        Text(
                            text = tabLabel,
                            color = fg,
                            fontFamily = GoogleSansFlex,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                            fontSize = BooxTextSizes.Control,
                            letterSpacing = 0.8.sp
                        )
                    }
                }
            }
        }
    }
}
