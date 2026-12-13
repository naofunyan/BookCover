package com.naofunyan.bookcover.ui.theme

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BooxUiScaleTest {

    @Test
    fun `classifies Boox devices into 4 UI groups and scales`() {
        // Group 1 (< 480 dp): Picco (327 dp), Palma / P6 Pro (439 dp)
        val picco = BooxUiScale.resolveLayoutRules(rawWidthDp = 327f, rawHeightDp = 489f)
        assertEquals(BooxUiGroup.G1, picco.group)
        assertEquals(1.0f, picco.uiScale, 0.001f)

        val palma = BooxUiScale.resolveLayoutRules(rawWidthDp = 439f, rawHeightDp = 878f)
        assertEquals(BooxUiGroup.G1, palma.group)
        assertEquals(1.0f, palma.uiScale, 0.001f)

        // Group 2 (480–639 dp): Go 6 / Poke 5 / Darwin (572 dp)
        val go6 = BooxUiScale.resolveLayoutRules(rawWidthDp = 572f, rawHeightDp = 774f)
        assertEquals(BooxUiGroup.G2, go6.group)
        assertEquals(1.0f, go6.uiScale, 0.001f)

        // Group 3 (640–899 dp): Go 7 / Page (674 dp), Tab Mini C 7.8" (749 dp), Note Mini C 8.52" (819 dp)
        val go7 = BooxUiScale.resolveLayoutRules(rawWidthDp = 674f, rawHeightDp = 896f)
        assertEquals(BooxUiGroup.G3, go7.group)
        assertEquals(1.0f, go7.uiScale, 0.001f)

        val tabMiniC = BooxUiScale.resolveLayoutRules(rawWidthDp = 749f, rawHeightDp = 998f)
        assertEquals(BooxUiGroup.G3, tabMiniC.group)
        assertEquals(1.08f, tabMiniC.uiScale, 0.001f)
        assertEquals(580f, tabMiniC.singleColMaxDp, 0.001f)

        val noteMiniC = BooxUiScale.resolveLayoutRules(rawWidthDp = 819f, rawHeightDp = 1092f)
        assertEquals(BooxUiGroup.G3, noteMiniC.group)
        assertEquals(1.15f, noteMiniC.uiScale, 0.001f)

        // Group 4 (>= 900 dp): Note Air3 10.3" (990 dp), Note Air5 C 10.3" (992 dp),
        // Tab X 13.3" (1275 dp), Note Max 13.3" (1280 dp)
        val noteAir3 = BooxUiScale.resolveLayoutRules(rawWidthDp = 990f, rawHeightDp = 1320f)
        assertEquals(BooxUiGroup.G4, noteAir3.group)
        assertEquals(1.45f, noteAir3.uiScale, 0.001f)
        assertEquals(610f, noteAir3.singleColMaxDp, 0.001f)
        assertEquals(630f, noteAir3.step3MaxDp, 0.001f)

        val noteAir5C = BooxUiScale.resolveLayoutRules(rawWidthDp = 992f, rawHeightDp = 1322f)
        assertEquals(BooxUiGroup.G4, noteAir5C.group)
        assertEquals(1.45f, noteAir5C.uiScale, 0.001f)

        val tabX = BooxUiScale.resolveLayoutRules(rawWidthDp = 1275f, rawHeightDp = 1700f)
        assertEquals(BooxUiGroup.G4, tabX.group)
        assertEquals(1.85f, tabX.uiScale, 0.001f)

        val noteMax = BooxUiScale.resolveLayoutRules(rawWidthDp = 1280f, rawHeightDp = 1707f)
        assertEquals(BooxUiGroup.G4, noteMax.group)
        assertEquals(1.85f, noteMax.uiScale, 0.001f)
    }

    @Test
    fun `wide landscape uses two-column onboarding layouts for all flavors while portrait stays single-column`() {
        val portraitGo7 = BooxUiScale.resolveLayoutRules(rawWidthDp = 674f, rawHeightDp = 896f)
        assertFalse(portraitGo7.isLandscape)
        assertFalse(portraitGo7.isStep1TwoColumn(isPlayFlavor = true))
        assertFalse(portraitGo7.isStep1TwoColumn(isPlayFlavor = false))
        assertFalse(portraitGo7.isStep2TwoColumn())
        assertFalse(portraitGo7.isStep3TwoColumnGrid())

        val landscapeGo7 = BooxUiScale.resolveLayoutRules(rawWidthDp = 896f, rawHeightDp = 674f)
        assertTrue(landscapeGo7.isLandscape)
        assertTrue(landscapeGo7.isStep1TwoColumn(isPlayFlavor = true))
        assertTrue(landscapeGo7.isStep1TwoColumn(isPlayFlavor = false))
        assertTrue(landscapeGo7.isStep2TwoColumn())
        assertTrue(landscapeGo7.isStep3TwoColumnGrid())

        // Group 4 landscape scales 1322 / 1.45 ≈ 911.7 effective dp (>= 720 dp)
        val landscapeNoteAir5C = BooxUiScale.resolveLayoutRules(rawWidthDp = 1322f, rawHeightDp = 992f)
        assertTrue(landscapeNoteAir5C.isLandscape)
        assertTrue(landscapeNoteAir5C.isStep1TwoColumn(isPlayFlavor = true))
        assertTrue(landscapeNoteAir5C.isStep1TwoColumn(isPlayFlavor = false))
        assertTrue(landscapeNoteAir5C.isStep2TwoColumn())
        assertTrue(landscapeNoteAir5C.isStep3TwoColumnGrid())
        assertEquals(860f, landscapeNoteAir5C.maxOnboardingWidthDp(isAccessStage = true, isSyncStage = false, isPlayFlavor = true), 0.001f)
        assertEquals(860f, landscapeNoteAir5C.maxOnboardingWidthDp(isAccessStage = true, isSyncStage = false, isPlayFlavor = false), 0.001f)
        assertEquals(860f, landscapeNoteAir5C.maxOnboardingWidthDp(isAccessStage = false, isSyncStage = false, isPlayFlavor = false, isLinkStage = true), 0.001f)

        // Picco landscape is 489 dp (< 600 dp), stays single-column for all steps
        val landscapePicco = BooxUiScale.resolveLayoutRules(rawWidthDp = 489f, rawHeightDp = 327f)
        assertTrue(landscapePicco.isLandscape)
        assertFalse(landscapePicco.isStep1TwoColumn(isPlayFlavor = true))
        assertFalse(landscapePicco.isStep1TwoColumn(isPlayFlavor = false))
        assertFalse(landscapePicco.isStep2TwoColumn())
        assertFalse(landscapePicco.isStep3TwoColumnGrid())
    }

    @Test
    fun `step 3 expands container width in landscape and large slates`() {
        val landscapeGo6 = BooxUiScale.resolveLayoutRules(rawWidthDp = 774f, rawHeightDp = 572f)
        assertEquals(720f, landscapeGo6.step3MaxDp, 0.001f)
        assertEquals(640f, landscapeGo6.step3SubtextMaxDp, 0.001f)

        val landscapeGo7 = BooxUiScale.resolveLayoutRules(rawWidthDp = 896f, rawHeightDp = 674f)
        assertEquals(840f, landscapeGo7.step3MaxDp, 0.001f)
        assertEquals(640f, landscapeGo7.step3SubtextMaxDp, 0.001f)

        val portraitGo7 = BooxUiScale.resolveLayoutRules(rawWidthDp = 674f, rawHeightDp = 896f)
        assertEquals(540f, portraitGo7.step3MaxDp, 0.001f)
        assertEquals(540f, portraitGo7.step3SubtextMaxDp, 0.001f)

        val landscapeNoteMax = BooxUiScale.resolveLayoutRules(rawWidthDp = 1707f, rawHeightDp = 1280f)
        assertEquals(860f, landscapeNoteMax.step3MaxDp, 0.001f)
        assertEquals(640f, landscapeNoteMax.step3SubtextMaxDp, 0.001f)
    }

    @Test
    fun `user interface scale multiplies hardware uiScale across the app`() {
        val defaultGo7 = BooxUiScale.resolveLayoutRules(rawWidthDp = 674f, rawHeightDp = 896f, userScale = 1.0f)
        val largerGo7 = BooxUiScale.resolveLayoutRules(rawWidthDp = 674f, rawHeightDp = 896f, userScale = 1.25f)
        val smallerGo7 = BooxUiScale.resolveLayoutRules(rawWidthDp = 674f, rawHeightDp = 896f, userScale = 0.9f)

        assertEquals(1.0f, defaultGo7.uiScale, 0.001f)
        assertEquals(1.25f, largerGo7.uiScale, 0.001f)
        assertEquals(674f / 1.25f, largerGo7.effectiveWidthDp, 0.01f)
        assertEquals(0.9f, smallerGo7.uiScale, 0.001f)

        val largerNoteAir = BooxUiScale.resolveLayoutRules(rawWidthDp = 992f, rawHeightDp = 1322f, userScale = 1.15f)
        assertEquals(1.45f * 1.15f, largerNoteAir.uiScale, 0.001f)
    }
}
