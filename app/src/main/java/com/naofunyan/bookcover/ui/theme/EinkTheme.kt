package com.naofunyan.bookcover.ui.theme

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
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.naofunyan.bookcover.R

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
        weight = FontWeight.Medium,
        style = FontStyle.Normal,
        variationSettings = FontVariation.Settings(
            FontVariation.weight(520),
            FontVariation.Setting("slnt", 0f)
        )
    ),
    Font(
        resId = R.font.google_sans_flex,
        weight = FontWeight.SemiBold,
        style = FontStyle.Normal,
        variationSettings = FontVariation.Settings(
            FontVariation.weight(600),
            FontVariation.Setting("slnt", 0f)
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

private val DefaultTypography = Typography()
private val EinkTypography = Typography(
    displayLarge = DefaultTypography.displayLarge.copy(fontFamily = GoogleSansFlex),
    displayMedium = DefaultTypography.displayMedium.copy(fontFamily = GoogleSansFlex),
    displaySmall = DefaultTypography.displaySmall.copy(fontFamily = GoogleSansFlex),
    headlineLarge = DefaultTypography.headlineLarge.copy(fontFamily = GoogleSansFlex),
    headlineMedium = DefaultTypography.headlineMedium.copy(fontFamily = GoogleSansFlex),
    headlineSmall = DefaultTypography.headlineSmall.copy(fontFamily = GoogleSansFlex),
    titleLarge = DefaultTypography.titleLarge.copy(fontFamily = GoogleSansFlex),
    titleMedium = DefaultTypography.titleMedium.copy(fontFamily = GoogleSansFlex),
    titleSmall = DefaultTypography.titleSmall.copy(fontFamily = GoogleSansFlex),
    bodyLarge = DefaultTypography.bodyLarge.copy(fontFamily = GoogleSansFlex),
    bodyMedium = DefaultTypography.bodyMedium.copy(fontFamily = GoogleSansFlex),
    bodySmall = DefaultTypography.bodySmall.copy(fontFamily = GoogleSansFlex),
    labelLarge = DefaultTypography.labelLarge.copy(fontFamily = GoogleSansFlex),
    labelMedium = DefaultTypography.labelMedium.copy(fontFamily = GoogleSansFlex),
    labelSmall = DefaultTypography.labelSmall.copy(fontFamily = GoogleSansFlex)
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

/**
 * Standardized E-Ink typography scale (14.sp hard floor, 14–16.sp primary hierarchy).
 * Rendered at 1.0× fontScale so sizes stay consistent across 90%–125% user UI scale.
 */
object BooxTextSizes {
    val Caption = 13.sp
    val Control = 13.sp
    val FieldLabel = 14.sp
    val BodySecondary = 15.sp
    val Body = 15.sp
    val SectionHeader = 15.sp
    val Title = 16.sp
    val CoverCardHeader = 17.sp
    val PageHeader = 20.sp
    val HeroHeader = 23.sp
}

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
            // Keep 1.0x font scale so BooxTextSizes values render faithfully across UI scale presets
            fontScale = baseDensity.fontScale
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
                .semantics { heading() }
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
                fontFamily = GoogleSansFlex,
                fontWeight = FontWeight.Bold,
                fontSize = BooxTextSizes.SectionHeader,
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
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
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
            fontFamily = GoogleSansFlex,
            fontWeight = FontWeight.Bold,
            fontSize = BooxTextSizes.BodySecondary,
            letterSpacing = 0.4.sp,
            textAlign = TextAlign.Center,
            lineHeight = 19.sp,
            maxLines = 2,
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
    content: @Composable BoxScope.() -> Unit
) {
    Box(
        modifier = modifier.padding(end = shadowOffset, bottom = shadowOffset),
        propagateMinConstraints = true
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
    borderWidth: Dp = 2.dp
) {
    Box(
        modifier = modifier
            .size(buttonSize)
            .border(borderWidth, EinkBlack, RectangleShape)
            .background(EinkWhite, RectangleShape)
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            painter = painterResource(id = R.drawable.ic_close),
            contentDescription = stringResource(R.string.common_close),
            tint = EinkBlack,
            modifier = Modifier.size(iconSize)
        )
    }
}

/**
 * Compact brutalist action button (e.g. DONE, RETRY, CHECK AGAIN).
 */
@Composable
fun BrutalistActionButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    BrutalistShadowBox(
        modifier = modifier,
        shadowOffset = 2.dp
    ) {
        Row(
            modifier = Modifier
                .defaultMinSize(minHeight = 46.dp)
                .background(EinkWhite, RectangleShape)
                .border(2.dp, EinkBlack, RectangleShape)
                .clickable(role = Role.Button, onClick = onClick)
                .padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = text,
                color = EinkBlack,
                fontFamily = GoogleSansFlex,
                fontWeight = FontWeight.Bold,
                fontSize = BooxTextSizes.Control,
                letterSpacing = 0.5.sp,
                textAlign = TextAlign.Center,
                lineHeight = 17.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
