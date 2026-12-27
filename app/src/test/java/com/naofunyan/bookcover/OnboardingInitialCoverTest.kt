package com.naofunyan.bookcover

import com.naofunyan.bookcover.ui.screens.isOnboardingCoverReady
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

    @Test
    fun `isOnboardingCoverReady rejects missing or empty files even when initial ready flag is true`() {
        assertFalse(
            isOnboardingCoverReady(
                isNotOwnerConflict = false,
                starterError = null,
                isInitialCoverReady = true,
                fileExists = false,
                fileSizeBytes = 0L
            )
        )
        assertFalse(
            isOnboardingCoverReady(
                isNotOwnerConflict = false,
                starterError = null,
                isInitialCoverReady = true,
                fileExists = true,
                fileSizeBytes = 0L
            )
        )
    }

    @Test
    fun `isOnboardingCoverReady rejects active starter errors and ownership conflicts`() {
        assertFalse(
            isOnboardingCoverReady(
                isNotOwnerConflict = false,
                starterError = "Outside granted storage folders",
                isInitialCoverReady = true,
                fileExists = true,
                fileSizeBytes = 245_760L
            )
        )
        assertFalse(
            isOnboardingCoverReady(
                isNotOwnerConflict = true,
                starterError = null,
                isInitialCoverReady = true,
                fileExists = true,
                fileSizeBytes = 245_760L
            )
        )
    }

    @Test
    fun `isOnboardingCoverReady returns true only when non-empty file exists without error or conflict`() {
        assertTrue(
            isOnboardingCoverReady(
                isNotOwnerConflict = false,
                starterError = null,
                isInitialCoverReady = true,
                fileExists = true,
                fileSizeBytes = 245_760L
            )
        )
        assertTrue(
            isOnboardingCoverReady(
                isNotOwnerConflict = false,
                starterError = null,
                isInitialCoverReady = false,
                fileExists = true,
                fileSizeBytes = 1024L
            )
        )
    }
}
