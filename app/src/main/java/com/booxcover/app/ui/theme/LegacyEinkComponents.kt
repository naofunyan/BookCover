package com.booxcover.app.ui.theme

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Legacy rounded-corner E-Ink card retained solely for [com.booxcover.app.LegacyUiActivity].
 */
@Composable
fun EinkCard(
    modifier: Modifier = Modifier,
    title: String? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .border(2.dp, EinkBlack, RoundedCornerShape(2.dp))
            .background(EinkWhite, RoundedCornerShape(2.dp))
            .padding(12.dp)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            if (!title.isNullOrBlank()) {
                Text(
                    text = title,
                    color = EinkBlack,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(bottom = 6.dp)
                )
            }
            content()
        }
    }
}

/**
 * Legacy rounded-corner E-Ink button retained solely for [com.booxcover.app.LegacyUiActivity].
 */
@Composable
fun EinkButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(2.dp),
        border = BorderStroke(2.dp, if (enabled) EinkBlack else EinkDarkGray),
        colors = ButtonDefaults.buttonColors(
            containerColor = EinkWhite,
            contentColor = EinkBlack,
            disabledContainerColor = EinkLightGray,
            disabledContentColor = EinkDarkGray
        ),
        elevation = null,
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
        modifier = modifier.fillMaxWidth()
    ) {
        Text(
            text = text,
            fontWeight = FontWeight.Bold,
            fontSize = 14.sp
        )
    }
}

/**
 * Legacy monospace container retained solely for [com.booxcover.app.LegacyUiActivity].
 */
@Composable
fun EinkMonospaceBox(
    text: String,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .border(1.dp, EinkBlack, RoundedCornerShape(2.dp))
            .background(EinkWhite)
            .padding(8.dp)
    ) {
        Text(
            text = text,
            fontFamily = AtkinsonHyperlegible,
            fontSize = 12.sp,
            color = EinkBlack,
            lineHeight = 16.sp
        )
    }
}

/**
 * Legacy badge pill retained solely for [com.booxcover.app.LegacyUiActivity].
 */
@Composable
fun EinkBadge(
    text: String,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .border(1.dp, EinkBlack, RoundedCornerShape(2.dp))
            .background(EinkWhite)
            .padding(horizontal = 6.dp, vertical = 2.dp)
    ) {
        Text(
            text = text,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            color = EinkBlack
        )
    }
}

/**
 * Legacy toggle button retained solely for [com.booxcover.app.LegacyUiActivity].
 */
@Composable
fun EinkToggleOptionButton(
    text: String,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Button(
        onClick = onClick,
        shape = RoundedCornerShape(2.dp),
        border = BorderStroke(if (isSelected) 2.dp else 1.dp, EinkBlack),
        colors = ButtonDefaults.buttonColors(
            containerColor = if (isSelected) EinkBlack else EinkWhite,
            contentColor = if (isSelected) EinkWhite else EinkBlack
        ),
        elevation = null,
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
        modifier = modifier
    ) {
        Text(
            text = text,
            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
            fontSize = 13.sp
        )
    }
}
