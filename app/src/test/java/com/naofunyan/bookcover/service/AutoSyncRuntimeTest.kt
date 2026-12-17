package com.naofunyan.bookcover.service

import android.app.Application
import android.content.ComponentName
import android.content.Intent
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.atomic.AtomicLong

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
@OptIn(ExperimentalCoroutinesApi::class)
class AutoSyncRuntimeTest {

    @Test
    fun testIsInSleepProgressWindow() {
        assertTrue(
            "Non-interactive screen must always count as sleep window",
            AutoSyncRuntime.isInSleepProgressWindow(
                isScreenInteractive = false,
                nowElapsedMs = 10_000L,
                lastSleepTriggerElapsedMs = 0L
            )
        )
        assertFalse(
            "Interactive screen with no prior sleep trigger is not in sleep window",
            AutoSyncRuntime.isInSleepProgressWindow(
                isScreenInteractive = true,
                nowElapsedMs = 10_000L,
                lastSleepTriggerElapsedMs = 0L
            )
        )
        assertTrue(
            "Interactive screen shortly after ACTION_BEFORE_GOING_TO_SLEEP stays in sleep window",
            AutoSyncRuntime.isInSleepProgressWindow(
                isScreenInteractive = true,
                nowElapsedMs = 12_000L,
                lastSleepTriggerElapsedMs = 10_000L
            )
        )
        assertTrue(
            "Boundary of SLEEP_FLUSH_WINDOW_MS stays inclusive",
            AutoSyncRuntime.isInSleepProgressWindow(
                isScreenInteractive = true,
                nowElapsedMs = 10_000L + AutoSyncRuntime.SLEEP_FLUSH_WINDOW_MS,
                lastSleepTriggerElapsedMs = 10_000L
            )
        )
        assertFalse(
            "Expired sleep window must return false when interactive",
            AutoSyncRuntime.isInSleepProgressWindow(
                isScreenInteractive = true,
                nowElapsedMs = 10_000L + AutoSyncRuntime.SLEEP_FLUSH_WINDOW_MS + 1L,
                lastSleepTriggerElapsedMs = 10_000L
            )
        )
    }

    @Test
    fun testShouldCoalesceSleepEvent() {
        assertTrue(
            "Active sleep sync must coalesce additional sleep events",
            AutoSyncRuntime.shouldCoalesceSleepEvent(
                action = Intent.ACTION_SCREEN_OFF,
                lastSleepAction = AutoSyncRuntime.ACTION_BEFORE_GOING_TO_SLEEP,
                nowElapsedMs = 2_000L,
                lastSleepTriggerElapsedMs = 1_500L,
                isSleepSyncActive = true
            )
        )
        assertTrue(
            "Duplicate identical sleep action within coalesce window must be coalesced",
            AutoSyncRuntime.shouldCoalesceSleepEvent(
                action = Intent.ACTION_SCREEN_OFF,
                lastSleepAction = Intent.ACTION_SCREEN_OFF,
                nowElapsedMs = 2_000L,
                lastSleepTriggerElapsedMs = 1_500L,
                isSleepSyncActive = false
            )
        )
        assertFalse(
            "ACTION_SCREEN_OFF must not be dropped if ACTION_BEFORE_GOING_TO_SLEEP finished early",
            AutoSyncRuntime.shouldCoalesceSleepEvent(
                action = Intent.ACTION_SCREEN_OFF,
                lastSleepAction = AutoSyncRuntime.ACTION_BEFORE_GOING_TO_SLEEP,
                nowElapsedMs = 2_000L,
                lastSleepTriggerElapsedMs = 1_500L,
                isSleepSyncActive = false
            )
        )
        assertFalse(
            "Same action after coalesce window expires must be allowed",
            AutoSyncRuntime.shouldCoalesceSleepEvent(
                action = Intent.ACTION_SCREEN_OFF,
                lastSleepAction = Intent.ACTION_SCREEN_OFF,
                nowElapsedMs = 1_500L + AutoSyncRuntime.SLEEP_EVENT_COALESCE_MS,
                lastSleepTriggerElapsedMs = 1_500L,
                isSleepSyncActive = false
            )
        )
    }

    @Test
    fun testRunSleepProgressSyncImmediateSuccessMakesSingleAttempt() = runTest {
        var attempts = 0
        val startTime = testScheduler.currentTime
        val result = AutoSyncRuntime.runSleepProgressSync(
            shouldRunFollowUps = { true },
            isStillSleeping = { true },
            syncAttempt = {
                attempts++
                true
            },
            wasSyncedSinceSleepStart = { false }
        )
        assertTrue(result)
        assertEquals(1, attempts)
        assertEquals(0L, testScheduler.currentTime - startTime)
    }

    @Test
    fun testRunSleepProgressSyncRetriesAndSucceedsAt450ms() = runTest {
        var attempts = 0
        val result = AutoSyncRuntime.runSleepProgressSync(
            shouldRunFollowUps = { true },
            isStillSleeping = { true },
            syncAttempt = {
                attempts++
                attempts >= 2
            },
            wasSyncedSinceSleepStart = { false }
        )
        assertTrue(result)
        assertEquals(2, attempts)
        assertEquals(450L, testScheduler.currentTime)
    }

    @Test
    fun testRunSleepProgressSyncRetriesAndSucceedsAt2000ms() = runTest {
        var attempts = 0
        val result = AutoSyncRuntime.runSleepProgressSync(
            shouldRunFollowUps = { true },
            isStillSleeping = { true },
            syncAttempt = {
                attempts++
                attempts >= 4
            },
            wasSyncedSinceSleepStart = { false }
        )
        assertTrue(result)
        assertEquals(4, attempts)
        assertEquals(2000L, testScheduler.currentTime)
    }

    @Test
    fun testRunSleepProgressSyncAbortsWhenScreenWakesBeforeRetry() = runTest {
        var attempts = 0
        val result = AutoSyncRuntime.runSleepProgressSync(
            shouldRunFollowUps = { true },
            isStillSleeping = { false },
            syncAttempt = {
                attempts++
                false
            },
            wasSyncedSinceSleepStart = { false }
        )
        assertFalse(result)
        assertEquals(1, attempts)
        assertEquals(450L, testScheduler.currentTime)
    }

    @Test
    fun testRunSleepProgressSyncSkipsFollowUpsWhenOverlayDisabled() = runTest {
        var attempts = 0
        val result = AutoSyncRuntime.runSleepProgressSync(
            shouldRunFollowUps = { false },
            isStillSleeping = { true },
            syncAttempt = {
                attempts++
                false
            },
            wasSyncedSinceSleepStart = { false }
        )
        assertFalse(result)
        assertEquals(1, attempts)
        assertEquals(0L, testScheduler.currentTime)
    }

    @Test
    fun testRunSleepProgressSyncStopsEarlyWhenConcurrentObserverSynced() = runTest {
        var attempts = 0
        val result = AutoSyncRuntime.runSleepProgressSync(
            shouldRunFollowUps = { true },
            isStillSleeping = { true },
            syncAttempt = {
                attempts++
                false
            },
            wasSyncedSinceSleepStart = { attempts >= 2 }
        )
        assertFalse(result)
        assertEquals(2, attempts)
        assertEquals(450L, testScheduler.currentTime)
    }

    @Test
    fun testClaimDreamRefreshTimestampDeduplicatesAndPreventsRegression() {
        val lastRefreshed = AtomicLong(1000L)

        // When latestSyncTimestamp <= 0L, always returns false without mutating AtomicLong
        assertFalse(
            AutoSyncRuntime.claimDreamRefreshTimestamp(
                didSync = false,
                latestSyncTimestamp = 0L,
                lastRefreshedTimestamp = lastRefreshed
            )
        )
        assertFalse(
            AutoSyncRuntime.claimDreamRefreshTimestamp(
                didSync = true,
                latestSyncTimestamp = 0L,
                lastRefreshedTimestamp = lastRefreshed
            )
        )
        assertEquals(1000L, lastRefreshed.get())

        // Older timestamp must fail and not regress AtomicLong
        assertFalse(
            AutoSyncRuntime.claimDreamRefreshTimestamp(
                didSync = false,
                latestSyncTimestamp = 900L,
                lastRefreshedTimestamp = lastRefreshed
            )
        )
        assertEquals(1000L, lastRefreshed.get())

        // didSync = true advances AtomicLong (claiming it) and returns false because
        // ScreensaverPipeline.syncActiveBook already notified Onyx
        assertFalse(
            AutoSyncRuntime.claimDreamRefreshTimestamp(
                didSync = true,
                latestSyncTimestamp = 2000L,
                lastRefreshedTimestamp = lastRefreshed
            )
        )
        assertEquals(2000L, lastRefreshed.get())

        // Subsequent repeated/concurrent calls with the same timestamp return false
        assertFalse(
            AutoSyncRuntime.claimDreamRefreshTimestamp(
                didSync = false,
                latestSyncTimestamp = 2000L,
                lastRefreshedTimestamp = lastRefreshed
            )
        )

        // didSync = false with a newer timestamp (cover updated while awake) returns true once
        assertTrue(
            AutoSyncRuntime.claimDreamRefreshTimestamp(
                didSync = false,
                latestSyncTimestamp = 3000L,
                lastRefreshedTimestamp = lastRefreshed
            )
        )
        assertEquals(3000L, lastRefreshed.get())

        // Repeated call for 3000L returns false
        assertFalse(
            AutoSyncRuntime.claimDreamRefreshTimestamp(
                didSync = false,
                latestSyncTimestamp = 3000L,
                lastRefreshedTimestamp = lastRefreshed
            )
        )
        assertFalse(
            AutoSyncRuntime.claimDreamRefreshTimestamp(
                didSync = true,
                latestSyncTimestamp = 3000L,
                lastRefreshedTimestamp = lastRefreshed
            )
        )
        assertEquals(3000L, lastRefreshed.get())
    }

    @Test
    fun testAutoSyncBroadcastRateLimiterEnforcesPerActionCooldownsAndResetsCleanly() {
        var fakeNowMs = 10_000L
        val limiter = AutoSyncBroadcastRateLimiter(nowElapsedMs = { fakeNowMs })

        // ACTION_BEFORE_GOING_TO_SLEEP: 5_000ms cooldown
        assertTrue(limiter.tryAcquireBeforeSleep())
        fakeNowMs += 4_999L
        assertFalse(limiter.tryAcquireBeforeSleep())
        fakeNowMs += 1L
        assertTrue(limiter.tryAcquireBeforeSleep())

        // Sleep-window DOCUMENT_SAVED: 2_000ms cooldown
        assertTrue(limiter.tryAcquireSleepSave())
        fakeNowMs += 1_999L
        assertFalse(limiter.tryAcquireSleepSave())
        fakeNowMs += 1L
        assertTrue(limiter.tryAcquireSleepSave())

        // Awake book events: 1_000ms cooldown, DOCUMENT_SAVED independent from other actions
        assertTrue(limiter.tryAcquireBookAction(AutoSyncRuntime.ACTION_DOCUMENT_SAVED))
        assertTrue(limiter.tryAcquireBookAction("com.onyx.kreader.action.DOCUMENT_ACTIVATED"))
        assertFalse(limiter.tryAcquireBookAction(AutoSyncRuntime.ACTION_DOCUMENT_SAVED))
        assertFalse(limiter.tryAcquireBookAction("com.onyx.kreader.action.DOCUMENT_ACTIVATED"))
        fakeNowMs += 1_000L
        assertTrue(limiter.tryAcquireBookAction(AutoSyncRuntime.ACTION_DOCUMENT_SAVED))
        assertTrue(limiter.tryAcquireBookAction("com.onyx.kreader.action.DOCUMENT_ACTIVATED"))

        // App switch: 500ms cooldown
        assertTrue(limiter.tryAcquireAppSwitch())
        fakeNowMs += 499L
        assertFalse(limiter.tryAcquireAppSwitch())
        fakeNowMs += 1L
        assertTrue(limiter.tryAcquireAppSwitch())

        // reset() clears all cooldowns immediately
        assertFalse(limiter.tryAcquireBeforeSleep())
        assertFalse(limiter.tryAcquireSleepSave())
        assertFalse(limiter.tryAcquireBookAction(AutoSyncRuntime.ACTION_DOCUMENT_SAVED))
        assertFalse(limiter.tryAcquireAppSwitch())
        limiter.reset()
        assertTrue(limiter.tryAcquireBeforeSleep())
        assertTrue(limiter.tryAcquireSleepSave())
        assertTrue(limiter.tryAcquireBookAction(AutoSyncRuntime.ACTION_DOCUMENT_SAVED))
        assertTrue(limiter.tryAcquireAppSwitch())
    }

    @Test
    fun testSleepActionRecognizesSystemGoingToSleepAndIncludesInIntentFilter() {
        assertTrue(AutoSyncRuntime.isPreSleepAction(AutoSyncRuntime.ACTION_BEFORE_GOING_TO_SLEEP))
        assertTrue(AutoSyncRuntime.isPreSleepAction(AutoSyncRuntime.ACTION_ONYX_SYSTEM_GOING_TO_SLEEP))
        assertFalse(AutoSyncRuntime.isPreSleepAction(Intent.ACTION_SCREEN_OFF))

        assertTrue(AutoSyncRuntime.isSleepAction(Intent.ACTION_SCREEN_OFF))
        assertTrue(AutoSyncRuntime.isSleepAction(AutoSyncRuntime.ACTION_BEFORE_GOING_TO_SLEEP))
        assertTrue(AutoSyncRuntime.isSleepAction(AutoSyncRuntime.ACTION_ONYX_SYSTEM_GOING_TO_SLEEP))
        assertFalse(AutoSyncRuntime.isSleepAction(Intent.ACTION_SCREEN_ON))

        val filter = AutoSyncRuntime.buildAutoSyncEventIntentFilter()
        assertTrue(filter.hasAction(AutoSyncRuntime.ACTION_ONYX_SYSTEM_GOING_TO_SLEEP))
        assertTrue(filter.hasAction(AutoSyncRuntime.ACTION_BEFORE_GOING_TO_SLEEP))
        assertTrue(filter.hasAction(Intent.ACTION_SCREEN_OFF))
    }

    @Test
    fun testExtractTopComponentPackageHandlesComponentNameAndStrings() {
        val componentIntent = Intent(AutoSyncRuntime.ACTION_ONYX_TOP_COMPONENT_CHANGE).apply {
            putExtra("args_component", ComponentName("org.koreader.launcher", "org.koreader.launcher.MainActivity"))
        }
        assertEquals("org.koreader.launcher", AutoSyncRuntime.extractTopComponentPackage(componentIntent))

        val wrappedStringIntent = Intent(AutoSyncRuntime.ACTION_ONYX_TOP_COMPONENT_CHANGE).apply {
            putExtra("args_component", "ComponentInfo{org.koreader.launcher/org.koreader.launcher.MainActivity}")
        }
        assertEquals("org.koreader.launcher", AutoSyncRuntime.extractTopComponentPackage(wrappedStringIntent))

        val slashStringIntent = Intent(AutoSyncRuntime.ACTION_ONYX_TOP_COMPONENT_CHANGE).apply {
            putExtra("args_component", "org.koreader.launcher/.MainActivity")
        }
        assertEquals("org.koreader.launcher", AutoSyncRuntime.extractTopComponentPackage(slashStringIntent))

        val emptyIntent = Intent(AutoSyncRuntime.ACTION_ONYX_TOP_COMPONENT_CHANGE)
        assertNull(AutoSyncRuntime.extractTopComponentPackage(emptyIntent))
        assertNull(AutoSyncRuntime.extractTopComponentPackage(null))
    }
}
