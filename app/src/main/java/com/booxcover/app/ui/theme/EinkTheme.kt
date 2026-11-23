package com.booxcover.app.ui.theme

import androidx.annotation.DrawableRes
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.booxcover.app.R

@OptIn(ExperimentalTextApi::class)
val GoogleSansFlex = FontFamily(
    Font(
        resId = R.font.google_sans_flex,
        weight = FontWeight.Normal,
        style = FontStyle.Normal,
        variationSettings = FontVariation.Settings(
            FontVariation.weight(400),
            FontVariation.Setting("slnt", 0f)
        )
    ),
    Font(
        resId = R.font.google_sans_flex,
        weight = FontWeight.Normal,
        style = FontStyle.Italic,
        variationSettings = FontVariation.Settings(
            FontVariation.weight(400),
            FontVariation.Setting("slnt", -10f)
        )
    ),
    Font(
        resId = R.font.google_sans_flex,
        weight = FontWeight.Bold,
        style = FontStyle.Normal,
        variationSettings = FontVariation.Settings(
            FontVariation.weight(700),
            FontVariation.Setting("slnt", 0f)
        )
    ),
    Font(
        resId = R.font.google_sans_flex,
        weight = FontWeight.Bold,
        style = FontStyle.Italic,
        variationSettings = FontVariation.Settings(
            FontVariation.weight(700),
            FontVariation.Setting("slnt", -10f)
        )
    )
)

val AtkinsonHyperlegible = GoogleSansFlex

private val DefaultTypography = Typography()
private val EinkTypography = Typography(
    displayLarge = DefaultTypography.displayLarge.copy(fontFamily = AtkinsonHyperlegible),
    displayMedium = DefaultTypography.displayMedium.copy(fontFamily = AtkinsonHyperlegible),
    displaySmall = DefaultTypography.displaySmall.copy(fontFamily = AtkinsonHyperlegible),
    headlineLarge = DefaultTypography.headlineLarge.copy(fontFamily = AtkinsonHyperlegible),
    headlineMedium = DefaultTypography.headlineMedium.copy(fontFamily = AtkinsonHyperlegible),
    headlineSmall = DefaultTypography.headlineSmall.copy(fontFamily = AtkinsonHyperlegible),
    titleLarge = DefaultTypography.titleLarge.copy(fontFamily = AtkinsonHyperlegible),
    titleMedium = DefaultTypography.titleMedium.copy(fontFamily = AtkinsonHyperlegible),
    titleSmall = DefaultTypography.titleSmall.copy(fontFamily = AtkinsonHyperlegible),
    bodyLarge = DefaultTypography.bodyLarge.copy(fontFamily = AtkinsonHyperlegible),
    bodyMedium = DefaultTypography.bodyMedium.copy(fontFamily = AtkinsonHyperlegible),
    bodySmall = DefaultTypography.bodySmall.copy(fontFamily = AtkinsonHyperlegible),
    labelLarge = DefaultTypography.labelLarge.copy(fontFamily = AtkinsonHyperlegible),
    labelMedium = DefaultTypography.labelMedium.copy(fontFamily = AtkinsonHyperlegible),
    labelSmall = DefaultTypography.labelSmall.copy(fontFamily = AtkinsonHyperlegible)
)

// Pure monochrome high-contrast palette optimized for E-Ink Carta / Kaleido screens
val EinkWhite = Color(0xFFFFFFFF)
val EinkBlack = Color(0xFF000000)
val EinkLightGray = Color(0xFFE8E8E8)
val EinkDarkGray = Color(0xFF333333)
val EinkMutedText = Color(0xFF404040)
val EinkSecondaryGray = Color(0xFF666666)
val EinkSurfaceTint = Color(0xFFF4F4F4)
val EinkThinDivider = Color(0xFFD4D4D4)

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
fun EinkTheme(
    userUiScale: Float = 1.0f,
    content: @Composable () -> Unit
) {
    val configuration = LocalConfiguration.current
    val baseDensity = LocalDensity.current
    val rawWidthDp = configuration.screenWidthDp.toFloat().coerceAtLeast(1f)
    val rawHeightDp = configuration.screenHeightDp.toFloat().coerceAtLeast(1f)
    val booxUiProfile = remember(rawWidthDp, rawHeightDp, userUiScale) {
        BooxUiScale.resolveLayoutRules(
            rawWidthDp = rawWidthDp,
            rawHeightDp = rawHeightDp,
            userScale = userUiScale
        )
    }
    val scaledDensity = remember(baseDensity.density, baseDensity.fontScale, booxUiProfile.uiScale) {
        Density(
            density = baseDensity.density * booxUiProfile.uiScale,
            // Slight 8% font boost improves legibility on high-DPI E-Ink panels without altering dp layout
            fontScale = baseDensity.fontScale * 1.08f
        )
    }
    CompositionLocalProvider(
        LocalRippleConfiguration provides null,
        LocalIndication provides NoIndication,
        LocalDensity provides scaledDensity,
        LocalBooxUiProfile provides booxUiProfile
    ) {
        MaterialTheme(
            colorScheme = EinkColorScheme,
            typography = EinkTypography,
            content = content
        )
    }
}

/**
 * Brutalist E-Ink section card with a solid black inverted header bar and crisp 2dp border.
 * Matches the Settings & Preferences design system (0dp sharp corners, zero elevation).
 */
@Composable
fun BrutalistSectionCard(
    title: String,
    @DrawableRes iconRes: Int,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(EinkBlack)
                .border(2.dp, EinkBlack, RectangleShape)
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                painter = painterResource(id = iconRes),
                contentDescription = null,
                tint = EinkWhite,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = title,
                color = EinkWhite,
                fontFamily = AtkinsonHyperlegible,
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp,
                letterSpacing = 0.8.sp
            )
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(EinkWhite)
                .border(2.dp, EinkBlack, RectangleShape)
        ) {
            content()
        }
    }
}

/**
 * Full-width primary CTA button with sharp 0dp corners and >=48dp tap height.
 * Default (`inverted = false`): solid black fill with white text.
 * Inverted (`inverted = true`): white fill with solid black border and black text.
 */
@Composable
fun BrutalistPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    inverted: Boolean = false,
    @DrawableRes iconRes: Int? = null
) {
    val containerColor = when {
        !enabled -> EinkLightGray
        inverted -> EinkWhite
        else -> EinkBlack
    }
    val contentColor = when {
        !enabled -> EinkDarkGray
        inverted -> EinkBlack
        else -> EinkWhite
    }
    val borderColor = if (enabled) EinkBlack else EinkDarkGray

    Row(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 54.dp)
            .background(containerColor, RectangleShape)
            .border(2.dp, borderColor, RectangleShape)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (iconRes != null) {
            Icon(
                painter = painterResource(id = iconRes),
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(19.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
        }
        Text(
            text = text,
            color = contentColor,
            fontFamily = AtkinsonHyperlegible,
            fontWeight = FontWeight.Bold,
            fontSize = 13.sp,
            letterSpacing = 0.4.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * Reusable brutalist container with a sharp solid-black offset shadow (zero elevation/blur).
 */
@Composable
fun BrutalistShadowBox(
    modifier: Modifier = Modifier,
    shadowOffset: Dp = 3.dp,
    propagateMinConstraints: Boolean = true,
    content: @Composable BoxScope.() -> Unit
) {
    Box(
        modifier = modifier.padding(end = shadowOffset, bottom = shadowOffset),
        propagateMinConstraints = propagateMinConstraints
    ) {
        Box(
            modifier = Modifier
                .matchParentSize()
                .offset(x = shadowOffset, y = shadowOffset)
                .background(EinkBlack, RectangleShape)
        )
        content()
    }
}

/**
 * Reusable brutalist square close (`×`) button for dialogs, sheets, and popovers.
 */
@Composable
fun BrutalistCloseButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    buttonSize: Dp = 32.dp,
    iconSize: Dp = 18.dp,
    borderWidth: Dp = 2.dp,
    inverted: Boolean = false,
    contentDescription: String = stringResource(R.string.common_close)
) {
    val bg = if (inverted) EinkBlack else EinkWhite
    val fg = if (inverted) EinkWhite else EinkBlack
    val borderColor = if (inverted) EinkWhite else EinkBlack
    Box(
        modifier = modifier
            .size(buttonSize)
            .border(borderWidth, borderColor, RectangleShape)
            .background(bg, RectangleShape)
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            painter = painterResource(id = R.drawable.ic_close),
            contentDescription = contentDescription,
            tint = fg,
            modifier = Modifier.size(iconSize)
        )
    }
}

/**
 * Compact brutalist action badge/button (e.g. [ ON ], OPEN ->, CHECK ->, [+ ADD TILE]).
 */
@Composable
fun BrutalistActionButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isInverted: Boolean = true,
    @DrawableRes trailingIconRes: Int? = null
) {
    val bg = if (isInverted) EinkBlack else EinkWhite
    val fg = if (isInverted) EinkWhite else EinkBlack

    BrutalistShadowBox(
        modifier = modifier,
        shadowOffset = 2.dp,
        propagateMinConstraints = true
    ) {
        Row(
            modifier = Modifier
                .defaultMinSize(minHeight = 46.dp)
                .background(bg, RectangleShape)
                .border(2.dp, EinkBlack, RectangleShape)
                .clickable(onClick = onClick)
                .padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = text,
                color = fg,
                fontFamily = AtkinsonHyperlegible,
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp,
                letterSpacing = 0.5.sp,
                maxLines = 1
            )
            if (trailingIconRes != null) {
                Spacer(modifier = Modifier.width(6.dp))
                Icon(
                    painter = painterResource(id = trailingIconRes),
                    contentDescription = null,
                    tint = fg,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}
