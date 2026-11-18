package com.booxcover.app.ui.theme

import androidx.compose.runtime.staticCompositionLocalOf

/**
 * UI sizing groups derived from physical Boox e-reader viewport metrics in portrait dp.
 *
 * Boox firmware configures display density near the panel's physical PPI (207–300 DPI),
 * which causes large 10.3" and 13.3" panels to report 990–1280 portrait dp. Grouping and
 * applying [BooxUiLayoutRules.uiScale] ensures controls and typography remain legible across every Boox device.
 */
enum class BooxUiGroup(val label: String) {
    /** < 480 dp portrait width (e.g., Picco, Palma, Palma 2, P6 Pro) */
    G1("Group 1 · Compact / Phone"),

    /** 480–639 dp portrait width (e.g., Go 6, Poke 5, Poke 4 Lite, Darwin) */
    G2("Group 2 · Pocket 6\""),

    /** 640–899 dp portrait width (e.g., Go 7 / Page 7", Tab Mini C 7.8", Note Mini C 8.52") */
    G3("Group 3 · Mini Tablet 7\"–8.5\""),

    /** >= 900 dp portrait width (e.g., Go 10.3 / Note Air 10.3", Tab X / Note Max 13.3") */
    G4("Group 4 · Large Slate 10.3\"–13.3\"")
}

data class BooxUiLayoutRules(
    val group: BooxUiGroup,
    val uiScale: Float,
    val rawPortraitWidthDp: Float,
    val effectiveWidthDp: Float,
    val effectiveHeightDp: Float,
    val isLandscape: Boolean,
    val isCompactHeader: Boolean,
    val singleColMaxDp: Float,
    val step1TwoColMaxDp: Float,
    val step3MaxDp: Float,
    val step3SubtextMaxDp: Float,
    val step3TwoCardGrid: Boolean
) {
    fun isStep1TwoColumn(isPlayFlavor: Boolean): Boolean =
        isPlayFlavor && isLandscape && effectiveWidthDp >= 720f

    fun maxOnboardingWidthDp(
        isAccessStage: Boolean,
        isSyncStage: Boolean,
        isPlayFlavor: Boolean
    ): Float = when {
        isSyncStage -> step3MaxDp
        isAccessStage && isStep1TwoColumn(isPlayFlavor) -> step1TwoColMaxDp
        else -> singleColMaxDp
    }
}

object BooxUiScale {

    fun classifyGroup(rawPortraitWidthDp: Float): BooxUiGroup = when {
        rawPortraitWidthDp < 480f -> BooxUiGroup.G1
        rawPortraitWidthDp < 640f -> BooxUiGroup.G2
        rawPortraitWidthDp < 900f -> BooxUiGroup.G3
        else -> BooxUiGroup.G4
    }

    fun computeUiScale(
        rawPortraitWidthDp: Float,
        group: BooxUiGroup = classifyGroup(rawPortraitWidthDp)
    ): Float = when (group) {
        BooxUiGroup.G1, BooxUiGroup.G2 -> 1.0f
        BooxUiGroup.G3 -> when {
            rawPortraitWidthDp >= 800f -> 1.15f
            rawPortraitWidthDp >= 740f -> 1.08f
            else -> 1.0f
        }
        BooxUiGroup.G4 -> when {
            rawPortraitWidthDp >= 1200f -> 1.85f
            else -> 1.45f
        }
    }

    fun resolveLayoutRules(
        rawWidthDp: Float,
        rawHeightDp: Float,
        userScale: Float = 1.0f
    ): BooxUiLayoutRules {
        val safeRawW = rawWidthDp.coerceAtLeast(1f)
        val safeRawH = rawHeightDp.coerceAtLeast(1f)
        val rawPortraitWidthDp = minOf(safeRawW, safeRawH)
        val group = classifyGroup(rawPortraitWidthDp)
        val baseUiScale = computeUiScale(rawPortraitWidthDp, group)
        val clampedUserScale = userScale.coerceIn(0.75f, 1.5f)
        val uiScale = baseUiScale * clampedUserScale
        val effectiveWidthDp = safeRawW / uiScale
        val effectiveHeightDp = safeRawH / uiScale
        return resolveForEffectiveViewport(
            group = group,
            uiScale = uiScale,
            rawPortraitWidthDp = rawPortraitWidthDp,
            effectiveWidthDp = effectiveWidthDp,
            effectiveHeightDp = effectiveHeightDp
        )
    }

    fun resolveForEffectiveViewport(
        group: BooxUiGroup,
        uiScale: Float,
        rawPortraitWidthDp: Float,
        effectiveWidthDp: Float,
        effectiveHeightDp: Float
    ): BooxUiLayoutRules {
        val safeW = effectiveWidthDp.coerceAtLeast(1f)
        val safeH = effectiveHeightDp.coerceAtLeast(1f)
        val isLandscape = safeW > safeH
        val isCompactHeader = safeW < 480f

        val singleColMaxDp = when (group) {
            BooxUiGroup.G1 -> if (isLandscape) 500f else 420f
            BooxUiGroup.G2 -> 520f
            BooxUiGroup.G3 -> if (rawPortraitWidthDp >= 740f) 580f else 540f
            BooxUiGroup.G4 -> 610f
        }

        val step1TwoColMaxDp = when (group) {
            BooxUiGroup.G1, BooxUiGroup.G2 -> 720f
            BooxUiGroup.G3 -> 840f
            BooxUiGroup.G4 -> 860f
        }

        val step3MaxDp = when (group) {
            BooxUiGroup.G1 -> if (isLandscape) {
                if (safeW >= 760f) 760f else 500f
            } else {
                420f
            }
            BooxUiGroup.G2 -> if (isLandscape) 720f else 520f
            BooxUiGroup.G3 -> if (isLandscape) {
                840f
            } else if (rawPortraitWidthDp >= 740f) {
                600f
            } else {
                540f
            }
            BooxUiGroup.G4 -> if (isLandscape) 860f else 630f
        }

        val step3SubtextMaxDp = if (step3MaxDp >= 700f) 640f else 540f
        val step3TwoCardGrid = safeW >= 460f

        return BooxUiLayoutRules(
            group = group,
            uiScale = uiScale,
            rawPortraitWidthDp = rawPortraitWidthDp,
            effectiveWidthDp = safeW,
            effectiveHeightDp = safeH,
            isLandscape = isLandscape,
            isCompactHeader = isCompactHeader,
            singleColMaxDp = singleColMaxDp,
            step1TwoColMaxDp = step1TwoColMaxDp,
            step3MaxDp = step3MaxDp,
            step3SubtextMaxDp = step3SubtextMaxDp,
            step3TwoCardGrid = step3TwoCardGrid
        )
    }
}

val LocalBooxUiProfile = staticCompositionLocalOf {
    BooxUiScale.resolveLayoutRules(rawWidthDp = 411f, rawHeightDp = 891f)
}
