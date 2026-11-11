package com.booxcover.app.ui.theme

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// Pure monochrome high-contrast palette optimized for E-Ink Carta / Kaleido screens
val EinkWhite = Color(0xFFFFFFFF)
val EinkBlack = Color(0xFF000000)
val EinkLightGray = Color(0xFFE8E8E8)
val EinkDarkGray = Color(0xFF333333)

private val EinkColorScheme = lightColorScheme(
    primary = EinkBlack,
    onPrimary = EinkWhite,
    primaryContainer = EinkWhite,
    onPrimaryContainer = EinkBlack,
    secondary = EinkBlack,
    onSecondary = EinkWhite,
    background = EinkWhite,
    onBackground = EinkBlack,
    surface = EinkWhite,
    onSurface = EinkBlack,
    surfaceVariant = EinkWhite,
    onSurfaceVariant = EinkBlack,
    outline = EinkBlack,
    outlineVariant = EinkBlack
)

/**
 * A zero-draw indication node factory that completely eliminates press/touch highlight
 * animations, preventing E-Ink ghosting artifacts.
 */
object NoIndication : IndicationNodeFactory {
    override fun create(interactionSource: InteractionSource): DelegatableNode {
        return object : Modifier.Node(), DrawModifierNode {
            override fun ContentDrawScope.draw() {
                drawContent()
            }
        }
    }

    override fun equals(other: Any?): Boolean = other === this
    override fun hashCode(): Int = System.identityHashCode(this)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EinkTheme(content: @Composable () -> Unit) {
    CompositionLocalProvider(
        LocalRippleConfiguration provides null,
        LocalIndication provides NoIndication
    ) {
        MaterialTheme(
            colorScheme = EinkColorScheme,
            content = content
        )
    }
}

/**
 * High-contrast card with crisp 2dp solid black border and pure white fill.
 * Zero elevation shadows to prevent E-Ink waveform blurring.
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
 * E-Ink button with solid 2dp black border, zero elevation, and crisp black text.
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
 * Crisp monospace text container for file paths, UUIDs, and technical diagnostics.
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
            fontFamily = FontFamily.Monospace,
            fontSize = 12.sp,
            color = EinkBlack,
            lineHeight = 16.sp
        )
    }
}

/**
 * Compact pill/badge for status, format, and flavor indications.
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
 * High-contrast toggle button for E-Ink settings selectors.
 * Selected: solid black background with white text.
 * Unselected: pure white background with black border and black text.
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

