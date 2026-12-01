package com.naofunyan.bookcover

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OnboardingInitialCoverTest {

    @Test
    fun `creates initial cover when cover file does not exist yet`() {
        assertTrue(
            shouldCreateInitialOnboardingCover(
                showOnboarding = true,
                hasActiveBook = true,
                activeBookUuid = "book-1",
                isCreatingStarterCover = false,
                starterCoverReady = false,
                fileExists = false,
                fileSizeBytes = 0L,
                lastSyncedBookUuid = null,
                lastSyncedTimestamp = 0L
            )
        )
    }

    @Test
    fun `skips recreating cover when starter cover was already ready across config relaunch`() {
        assertFalse(
            shouldCreateInitialOnboardingCover(
                showOnboarding = true,
                hasActiveBook = true,
                activeBookUuid = "book-1",
                isCreatingStarterCover = false,
                starterCoverReady = true,
                fileExists = true,
                fileSizeBytes = 1_234_567L,
                lastSyncedBookUuid = "book-1",
                lastSyncedTimestamp = 1_794_745_593_000L
            )
        )
    }

    @Test
    fun `skips recreating cover after cold restart when matching book cover is already on disk`() {
        assertFalse(
            shouldCreateInitialOnboardingCover(
                showOnboarding = true,
                hasActiveBook = true,
                activeBookUuid = "book-1",
                isCreatingStarterCover = false,
                starterCoverReady = false,
                fileExists = true,
                fileSizeBytes = 1_234_567L,
                lastSyncedBookUuid = "book-1",
                lastSyncedTimestamp = 1_794_745_593_000L
            )
        )
    }

    @Test
    fun `recreates cover when existing file is empty zero bytes`() {
        assertTrue(
            shouldCreateInitialOnboardingCover(
                showOnboarding = true,
                hasActiveBook = true,
                activeBookUuid = "book-1",
                isCreatingStarterCover = false,
                starterCoverReady = true,
                fileExists = true,
                fileSizeBytes = 0L,
                lastSyncedBookUuid = "book-1",
                lastSyncedTimestamp = 1_794_745_593_000L
            )
        )
    }

    @Test
    fun `creates cover when active book changed and starter flag is false`() {
        assertTrue(
            shouldCreateInitialOnboardingCover(
                showOnboarding = true,
                hasActiveBook = true,
                activeBookUuid = "book-2",
                isCreatingStarterCover = false,
                starterCoverReady = false,
                fileExists = true,
                fileSizeBytes = 1_234_567L,
                lastSyncedBookUuid = "book-1",
                lastSyncedTimestamp = 1_794_745_593_000L
            )
        )
    }

    @Test
    fun `skips when onboarding is hidden or no active book or already creating`() {
        assertFalse(
            shouldCreateInitialOnboardingCover(
                showOnboarding = false,
                hasActiveBook = true,
                activeBookUuid = "book-1",
                isCreatingStarterCover = false,
                starterCoverReady = false,
                fileExists = false,
                fileSizeBytes = 0L,
                lastSyncedBookUuid = null,
                lastSyncedTimestamp = 0L
            )
        )
        assertFalse(
            shouldCreateInitialOnboardingCover(
                showOnboarding = true,
                hasActiveBook = false,
                activeBookUuid = null,
                isCreatingStarterCover = false,
                starterCoverReady = false,
                fileExists = false,
                fileSizeBytes = 0L,
                lastSyncedBookUuid = null,
                lastSyncedTimestamp = 0L
            )
        )
        assertFalse(
            shouldCreateInitialOnboardingCover(
                showOnboarding = true,
                hasActiveBook = true,
                activeBookUuid = "book-1",
                isCreatingStarterCover = true,
                starterCoverReady = false,
                fileExists = false,
                fileSizeBytes = 0L,
                lastSyncedBookUuid = null,
                lastSyncedTimestamp = 0L
            )
        )
    }
}
