package com.naofunyan.bookcover.ui.screens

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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.naofunyan.bookcover.ui.theme.BooxTextSizes
import com.naofunyan.bookcover.ui.theme.BrutalistShadowBox
import com.naofunyan.bookcover.ui.theme.GoogleSansFlex
import com.naofunyan.bookcover.ui.theme.EinkBlack
import com.naofunyan.bookcover.ui.theme.EinkDarkGray
import com.naofunyan.bookcover.ui.theme.EinkLightGray
import com.naofunyan.bookcover.ui.theme.EinkWhite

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
internal fun rememberTextsFit(
    texts: List<String>,
    maxWidthPx: Int,
    style: TextStyle
): Boolean {
    val textMeasurer = rememberTextMeasurer()
    return remember(textMeasurer, texts, maxWidthPx, style) {
        if (maxWidthPx <= 0 || texts.isEmpty()) return@remember true
        texts.all { label ->
            textMeasurer.measure(
                text = label,
                style = style,
                softWrap = false,
                maxLines = 1
            ).size.width <= maxWidthPx
        }
    }
}

@Composable
internal fun rememberFittingFontSize(
    texts: List<String>,
    maxWidthPx: Int,
    baseStyle: TextStyle,
    maxFontSize: TextUnit,
    minFontSize: TextUnit = 10.5.sp,
    stepSp: Float = 0.5f
): TextUnit {
    val textMeasurer = rememberTextMeasurer()
    return remember(textMeasurer, texts, maxWidthPx, baseStyle, maxFontSize, minFontSize, stepSp) {
        if (maxWidthPx <= 0 || texts.isEmpty()) return@remember maxFontSize
        var candidateSp = maxFontSize.value
        val floorSp = minFontSize.value
        while (candidateSp > floorSp) {
            val style = baseStyle.copy(fontSize = candidateSp.sp)
            val fitsAll = texts.all { label ->
                textMeasurer.measure(
                    text = label,
                    style = style,
                    softWrap = false,
                    maxLines = 1
                ).size.width <= maxWidthPx
            }
            if (fitsAll) return@remember candidateSp.sp
            candidateSp = (candidateSp - stepSp).coerceAtLeast(floorSp)
        }
        floorSp.sp
    }
}

@Composable
internal fun rememberTextWidthPx(
    text: String,
    style: TextStyle
): Int {
    val textMeasurer = rememberTextMeasurer()
    return remember(textMeasurer, text, style) {
        if (text.isEmpty()) {
            0
        } else {
            textMeasurer.measure(
                text = text,
                style = style,
                softWrap = false,
                maxLines = 1
            ).size.width
        }
    }
}

@Composable
internal fun rememberCombinedTextFittingFontSize(
    texts: List<String>,
    maxCombinedWidthPx: Int,
    baseStyle: TextStyle,
    maxFontSize: TextUnit,
    minFontSize: TextUnit = 10.5.sp,
    stepSp: Float = 0.5f
): TextUnit? {
    val textMeasurer = rememberTextMeasurer()
    return remember(textMeasurer, texts, maxCombinedWidthPx, baseStyle, maxFontSize, minFontSize, stepSp) {
        if (texts.isEmpty()) return@remember maxFontSize
        if (maxCombinedWidthPx <= 0) return@remember null
        var candidateSp = maxFontSize.value
        val floorSp = minFontSize.value
        while (true) {
            val style = baseStyle.copy(fontSize = candidateSp.sp)
            val totalWidth = texts.sumOf { label ->
                textMeasurer.measure(
                    text = label,
                    style = style,
                    softWrap = false,
                    maxLines = 1
                ).size.width
            }
            if (totalWidth <= maxCombinedWidthPx) return@remember candidateSp.sp
            if (candidateSp <= floorSp) break
            candidateSp = (candidateSp - stepSp).coerceAtLeast(floorSp)
        }
        null
    }
}

@Composable
internal fun BrutalistSegmentItem(
    text: String,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    @DrawableRes iconRes: Int? = null,
    enabled: Boolean = true,
    compact: Boolean = false,
    fontSize: TextUnit = BooxTextSizes.Control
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
            .padding(horizontal = if (compact) 4.dp else 6.dp, vertical = 10.dp),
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
            fontFamily = GoogleSansFlex,
            fontWeight = FontWeight.Bold,
            fontSize = fontSize,
            letterSpacing = if (compact) 0.sp else 0.4.sp,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
internal fun CoverShadowButton(
    text: String,
    onClick: () -> Unit,
    imageVector: ImageVector,
    modifier: Modifier = Modifier
) {
    BrutalistShadowBox(
        modifier = modifier,
        shadowOffset = 2.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .border(2.dp, EinkBlack, RectangleShape)
                .background(EinkWhite)
                .clickable(onClick = onClick)
                .padding(horizontal = 10.dp, vertical = 9.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = imageVector,
                contentDescription = null,
                tint = EinkBlack,
                modifier = Modifier.size(14.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = text,
                color = EinkBlack,
                fontFamily = GoogleSansFlex,
                fontWeight = FontWeight.Bold,
                fontSize = BooxTextSizes.Control,
                letterSpacing = 0.4.sp,
                maxLines = 1
            )
        }
    }
}
