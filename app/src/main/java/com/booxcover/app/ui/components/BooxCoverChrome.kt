package com.booxcover.app.ui.components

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
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.booxcover.app.R
import com.booxcover.app.ui.theme.AtkinsonHyperlegible
import com.booxcover.app.ui.theme.EinkBlack
import com.booxcover.app.ui.theme.EinkWhite

enum class BooxCoverTab(
    @param:StringRes val labelRes: Int,
    @param:DrawableRes val iconRes: Int
) {
    COVER(R.string.tab_cover, R.drawable.ic_auto_stories),
    SETTINGS(R.string.tab_settings, R.drawable.ic_tune)
}

@Composable
fun BooxCoverTopBar(
    isAppEnabled: Boolean,
    onToggleAppEnabled: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(EinkWhite)
            .statusBarsPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(70.dp)
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    painter = painterResource(id = R.drawable.ic_auto_stories),
                    contentDescription = null,
                    tint = EinkBlack,
                    modifier = Modifier.size(28.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = stringResource(R.string.app_name),
                    color = EinkBlack,
                    fontWeight = FontWeight.Bold,
                    fontSize = 25.sp,
                    letterSpacing = 0.3.sp
                )
            }

            BooxCoverPowerSwitch(
                isAppEnabled = isAppEnabled,
                onToggle = onToggleAppEnabled
            )
        }
        HorizontalDivider(thickness = 2.dp, color = EinkBlack)
    }
}

/**
 * Two-position E-Ink mechanical rocker switch for the master BooxCover on/off state.
 */
@Composable
private fun BooxCoverPowerSwitch(
    isAppEnabled: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier
) {
    val stateLabel = stringResource(
        if (isAppEnabled) R.string.power_switch_state_on else R.string.power_switch_state_off
    )
    val a11yDescription = stringResource(R.string.power_switch_a11y, stateLabel)

    Row(
        modifier = modifier
            .width(132.dp)
            .height(44.dp)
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
            fontFamily = AtkinsonHyperlegible,
            fontWeight = FontWeight.Bold,
            fontSize = 13.sp,
            letterSpacing = 0.2.sp,
            maxLines = 1
        )
    }
}

@Composable
fun BooxCoverBottomBar(
    selectedTab: BooxCoverTab,
    onTabSelected: (BooxCoverTab) -> Unit,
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
                .height(54.dp)
                .background(EinkWhite)
                .padding(horizontal = 16.dp, vertical = 7.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            BooxCoverTab.entries.forEach { tab ->
                val isSelected = tab == selectedTab
                val fg = if (isSelected) EinkBlack else Color(0xFF666666)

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
                        .clickable { onTabSelected(tab) },
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val tabLabel = stringResource(tab.labelRes)
                        Icon(
                            painter = painterResource(id = tab.iconRes),
                            contentDescription = tabLabel,
                            tint = fg,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(7.dp))
                        Text(
                            text = tabLabel,
                            color = fg,
                            fontFamily = AtkinsonHyperlegible,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                            fontSize = 13.sp,
                            letterSpacing = 0.8.sp
                        )
                    }
                }
            }
        }
    }
}
