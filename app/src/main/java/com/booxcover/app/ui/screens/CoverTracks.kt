package com.booxcover.app.ui.screens

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.booxcover.app.ui.theme.AtkinsonHyperlegible
import com.booxcover.app.ui.theme.EinkBlack
import com.booxcover.app.ui.theme.EinkDarkGray
import com.booxcover.app.ui.theme.EinkLightGray
import com.booxcover.app.ui.theme.EinkWhite

@Composable
internal fun BrutalistConnectedTrack(
    modifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit
) {
    Row(
        modifier = modifier
            .height(IntrinsicSize.Min)
            .border(2.dp, EinkBlack, RectangleShape)
            .background(EinkWhite),
        verticalAlignment = Alignment.CenterVertically,
        content = content
    )
}

@Composable
internal fun BrutalistTrackDivider() {
    Box(
        modifier = Modifier
            .width(2.dp)
            .fillMaxHeight()
            .background(EinkBlack)
    )
}

@Composable
internal fun BrutalistSegmentItem(
    text: String,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    @DrawableRes iconRes: Int? = null,
    enabled: Boolean = true
) {
    val containerColor = when {
        !enabled -> EinkLightGray
        isSelected -> EinkBlack
        else -> EinkWhite
    }
    val contentColor = when {
        !enabled -> EinkDarkGray
        isSelected -> EinkWhite
        else -> EinkBlack
    }

    Row(
        modifier = modifier
            .fillMaxHeight()
            .background(containerColor)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (iconRes != null) {
            Icon(
                painter = painterResource(id = iconRes),
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(14.dp)
            )
            Spacer(modifier = Modifier.width(5.dp))
        }
        Text(
            text = text,
            color = contentColor,
            fontFamily = AtkinsonHyperlegible,
            fontWeight = FontWeight.Bold,
            fontSize = 12.sp,
            letterSpacing = 0.4.sp,
            maxLines = 1
        )
    }
}

@Composable
internal fun CoverShadowButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    imageVector: ImageVector? = null,
    enabled: Boolean = true
) {
    val containerColor = if (enabled) EinkWhite else EinkLightGray
    val contentColor = if (enabled) EinkBlack else EinkDarkGray
    val borderColor = if (enabled) EinkBlack else EinkDarkGray

    Box(
        modifier = modifier
            .padding(end = 2.dp, bottom = 2.dp)
    ) {
        if (enabled) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .offset(x = 2.dp, y = 2.dp)
                    .background(EinkBlack)
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .border(2.dp, borderColor, RectangleShape)
                .background(containerColor)
                .clickable(enabled = enabled, onClick = onClick)
                .padding(horizontal = 10.dp, vertical = 9.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (imageVector != null) {
                Icon(
                    imageVector = imageVector,
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier.size(14.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
            }
            Text(
                text = text,
                color = contentColor,
                fontFamily = AtkinsonHyperlegible,
                fontWeight = FontWeight.Bold,
                fontSize = 12.sp,
                letterSpacing = 0.4.sp,
                maxLines = 1
            )
        }
    }
}
