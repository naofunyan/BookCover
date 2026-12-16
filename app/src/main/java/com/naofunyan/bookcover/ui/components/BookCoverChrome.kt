package com.naofunyan.bookcover.ui.components

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.naofunyan.bookcover.R
import com.naofunyan.bookcover.ui.UiTestTags
import com.naofunyan.bookcover.ui.theme.BooxTextSizes
import com.naofunyan.bookcover.ui.theme.GoogleSansFlex
import com.naofunyan.bookcover.ui.theme.EinkBlack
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

@Composable
fun BookCoverTopBar(
    isAppEnabled: Boolean,
    onToggleAppEnabled: () -> Unit,
    modifier: Modifier = Modifier,
    hasAvailableUpdate: Boolean = false,
    updateBadgeProgressPercent: Int? = null,
    onOpenUpdateModal: () -> Unit = {}
) {
    val booxUiProfile = LocalBooxUiProfile.current
    val isCompactMobile = booxUiProfile.effectiveWidthDp < 420f
    val isCompactHeight = isCompactMobile || booxUiProfile.isLandscape
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(EinkWhite)
            .statusBarsPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(if (isCompactHeight) 60.dp else 70.dp)
                .padding(horizontal = if (isCompactMobile) 12.dp else 16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(R.string.app_name),
                color = EinkBlack,
                fontWeight = FontWeight.Bold,
                fontSize = if (isCompactMobile) 22.sp else BooxTextSizes.TopBar,
                letterSpacing = 0.3.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )

            Spacer(modifier = Modifier.width(8.dp))

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (hasAvailableUpdate) {
                    BookCoverUpdateBadge(
                        progressPercent = updateBadgeProgressPercent,
                        onClick = onOpenUpdateModal,
                        compact = isCompactHeight
                    )
                }

                BookCoverPowerSwitch(
                    isAppEnabled = isAppEnabled,
                    onToggle = onToggleAppEnabled,
                    compactWidth = isCompactMobile,
                    compactHeight = isCompactHeight
                )
            }
        }
        HorizontalDivider(thickness = 2.dp, color = EinkBlack)
    }
}

@Composable
private fun BookCoverUpdateBadge(
    progressPercent: Int?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false
) {
    val showExpandedLabel = LocalBooxUiProfile.current.effectiveWidthDp >= 420f
    val a11yDescription = stringResource(R.string.update_badge_a11y)
    val badgeLabel = when {
        progressPercent != null && progressPercent >= 0 -> "$progressPercent%"
        else -> stringResource(R.string.common_update)
    }

    Row(
        modifier = modifier
            .testTag(UiTestTags.TOP_BAR_UPDATE_BADGE)
            .height(if (compact) 40.dp else 44.dp)
            .then(if (showExpandedLabel) Modifier else Modifier.width(44.dp))
            .border(2.dp, EinkBlack, RectangleShape)
            .background(EinkBlack, RectangleShape)
            .semantics {
                contentDescription = a11yDescription
            }
            .clickable(
                role = Role.Button,
                onClick = onClick
            )
            .padding(horizontal = if (showExpandedLabel) 10.dp else 4.dp),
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
                maxLines = 1
            )
        } else {
            Icon(
                painter = painterResource(id = R.drawable.ic_update),
                contentDescription = null,
                tint = EinkWhite,
                modifier = Modifier.size(16.dp)
            )
            if (showExpandedLabel) {
                Spacer(modifier = Modifier.width(5.dp))
                Text(
                    text = badgeLabel,
                    color = EinkWhite,
                    fontFamily = GoogleSansFlex,
                    fontWeight = FontWeight.Bold,
                    fontSize = BooxTextSizes.Caption,
                    letterSpacing = 0.4.sp,
                    maxLines = 1
                )
            }
        }
    }
}

/**
 * Two-position E-Ink mechanical rocker switch for the master BookCover on/off state.
 */
@Composable
private fun BookCoverPowerSwitch(
    isAppEnabled: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    compactWidth: Boolean = false,
    compactHeight: Boolean = false
) {
    val stateLabel = stringResource(
        if (isAppEnabled) R.string.power_switch_state_on else R.string.power_switch_state_off
    )
    val a11yDescription = stringResource(R.string.power_switch_a11y, stateLabel)

    Row(
        modifier = modifier
            .width(if (compactWidth) 118.dp else 132.dp)
            .height(if (compactHeight) 40.dp else 44.dp)
            .border(2.dp, EinkBlack, RectangleShape)
            .background(EinkWhite, RectangleShape)
            .semantics {
                contentDescription = a11yDescription
            }
            .clickable(
                role = Role.Switch,
                onClick = onToggle
            )
            .padding(2.dp)
    ) {
        PowerRockerHalf(
            label = stringResource(R.string.common_off),
            iconRes = R.drawable.ic_power_off,
            isActive = !isAppEnabled,
            modifier = Modifier.weight(1f)
        )
        PowerRockerHalf(
            label = stringResource(R.string.common_on),
            iconRes = R.drawable.ic_power,
            isActive = isAppEnabled,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun PowerRockerHalf(
    label: String,
    @DrawableRes iconRes: Int,
    isActive: Boolean,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxHeight()
            .background(if (isActive) EinkBlack else EinkWhite, RectangleShape),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (isActive) {
            Icon(
                painter = painterResource(id = iconRes),
                contentDescription = null,
                tint = EinkWhite,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(4.dp))
        }
        Text(
            text = label,
            color = if (isActive) EinkWhite else EinkBlack,
            fontFamily = GoogleSansFlex,
            fontWeight = FontWeight.Bold,
            fontSize = BooxTextSizes.Control,
            letterSpacing = 0.2.sp,
            maxLines = 1
        )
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
