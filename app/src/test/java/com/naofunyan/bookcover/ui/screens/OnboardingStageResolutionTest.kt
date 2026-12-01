package com.naofunyan.bookcover.ui.screens

import org.junit.Assert.assertEquals
import org.junit.Test

class OnboardingStageResolutionTest {

    @Test
    fun missingPermissionAlwaysResetsToAccessEvenIfStep3WasSaved() {
        val stage = resolveInitialOnboardingStage(
            hasPermission = false,
            isPlayFlavor = false,
            savedStageName = OnboardingStage.SYNC.name,
            savedLinkConfirmed = true
        )
        assertEquals(OnboardingStage.ACCESS, stage)
    }

    @Test
    fun savedSyncWithConfirmedLinkResumesAtSyncAcrossAllFlavors() {
        assertEquals(
            OnboardingStage.SYNC,
            resolveInitialOnboardingStage(
                hasPermission = true,
                isPlayFlavor = false,
                savedStageName = OnboardingStage.SYNC.name,
                savedLinkConfirmed = true
            )
        )
        assertEquals(
            OnboardingStage.SYNC,
            resolveInitialOnboardingStage(
                hasPermission = true,
                isPlayFlavor = true,
                savedStageName = OnboardingStage.SYNC.name,
                savedLinkConfirmed = true
            )
        )
    }

    @Test
    fun savedSyncWithoutConfirmedLinkClampsToStep2() {
        val stage = resolveInitialOnboardingStage(
            hasPermission = true,
            isPlayFlavor = true,
            savedStageName = OnboardingStage.SYNC.name,
            savedLinkConfirmed = false
        )
        assertEquals(OnboardingStage.LINK_BOOX, stage)
    }

    @Test
    fun defaultInitialStageWhenUnsetFollowsFlavorRule() {
        assertEquals(
            OnboardingStage.LINK_BOOX,
            resolveInitialOnboardingStage(
                hasPermission = true,
                isPlayFlavor = false,
                savedStageName = null,
                savedLinkConfirmed = false
            )
        )
        assertEquals(
            OnboardingStage.ACCESS,
            resolveInitialOnboardingStage(
                hasPermission = true,
                isPlayFlavor = true,
                savedStageName = null,
                savedLinkConfirmed = false
            )
        )
    }
}
