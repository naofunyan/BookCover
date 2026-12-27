package com.naofunyan.bookcover.service

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.time.Duration.Companion.milliseconds

@OptIn(ExperimentalCoroutinesApi::class)
class AutoSyncDeduplicatorTest {

    @Test
    fun testSameUuidWithExistingTargetFileIsSuppressed() {
        val sameUuid = "92ff6f6da4744c49b73cbba9913fb78c"
        val shouldProcess = AutoSyncDeduplicator.shouldProcessBook(
            currentUuid = sameUuid,
            lastProcessedUuid = sameUuid,
            targetFileExists = true
        )
        assertFalse("Page-turn writes with unchanged UUID must be suppressed", shouldProcess)
    }

    @Test
    fun testSameUuidWithMissingTargetFileRequiresProcessing() {
        val sameUuid = "92ff6f6da4744c49b73cbba9913fb78c"
        val shouldProcess = AutoSyncDeduplicator.shouldProcessBook(
            currentUuid = sameUuid,
            lastProcessedUuid = sameUuid,
            targetFileExists = false
        )
        assertTrue("Missing cover.png must trigger processing even if UUID matches", shouldProcess)
    }

    @Test
    fun testDifferentUuidTriggersProcessing() {
        val oldUuid = "book_111"
        val newUuid = "book_222"
        val shouldProcess = AutoSyncDeduplicator.shouldProcessBook(
            currentUuid = newUuid,
            lastProcessedUuid = oldUuid,
            targetFileExists = true
        )
        assertTrue("Book switch must trigger processing", shouldProcess)
    }

    @Test
    fun testNullLastProcessedUuidTriggersProcessing() {
        val shouldProcess = AutoSyncDeduplicator.shouldProcessBook(
            currentUuid = "first_book_uuid",
            lastProcessedUuid = null,
            targetFileExists = true
        )
        assertTrue("Initial run without prior UUID must trigger processing", shouldProcess)
    }

    @Test
    fun testSameUuidWithProgressChangeOrUnchanged() {
        val uuid = "92ff6f6da4744c49b73cbba9913fb78c"
        assertFalse(
            "Same UUID with unchanged progress signature must be suppressed",
            AutoSyncDeduplicator.shouldProcessBook(
                currentUuid = uuid,
                lastProcessedUuid = uuid,
                targetFileExists = true,
                currentProgressSignature = "CORNER_PILL:PERCENT:17%:17",
                lastProcessedProgressSignature = "CORNER_PILL:PERCENT:17%:17"
            )
        )
        assertTrue(
            "Same UUID with updated progress signature must trigger processing",
            AutoSyncDeduplicator.shouldProcessBook(
                currentUuid = uuid,
                lastProcessedUuid = uuid,
                targetFileExists = true,
                currentProgressSignature = "CORNER_PILL:PERCENT:18%:18",
                lastProcessedProgressSignature = "CORNER_PILL:PERCENT:17%:17"
            )
        )
    }

    @Test
    fun testBlankUuidIsSuppressed() {
        assertFalse(
            "Empty UUID must be suppressed",
            AutoSyncDeduplicator.shouldProcessBook("", "last_uuid", true)
        )
        assertFalse(
            "Whitespace-only UUID must be suppressed",
            AutoSyncDeduplicator.shouldProcessBook("   ", "last_uuid", true)
        )
    }

    @Test
    fun testForceReprocessOverridesSameUuidDeduplication() {
        val uuid = "92ff6f6da4744c49b73cbba9913fb78c"
        assertTrue(
            AutoSyncDeduplicator.shouldProcessBook(
                currentUuid = uuid,
                lastProcessedUuid = uuid,
                targetFileExists = true,
                forceReprocess = true
            )
        )
        assertFalse(
            AutoSyncDeduplicator.shouldProcessBook(
                currentUuid = "",
                lastProcessedUuid = uuid,
                targetFileExists = true,
                forceReprocess = true
            )
        )
    }

    @Test
    fun testDebouncedSyncTriggerCoalescesRapidBursts() = runTest {
        val testDispatcher = StandardTestDispatcher(testScheduler)
        val testScope = TestScope(testDispatcher)

        var executionCount = 0
        val debouncer = DebouncedSyncTrigger(
            scope = testScope,
            debounceMs = 500L
        ) {
            executionCount++
        }

        // Trigger 5 times in rapid succession (every 100ms)
        debouncer.trigger()
        testScheduler.advanceTimeBy(100)
        debouncer.trigger()
        testScheduler.advanceTimeBy(100)
        debouncer.trigger()
        testScheduler.advanceTimeBy(100)
        debouncer.trigger()
        testScheduler.advanceTimeBy(100)
        debouncer.trigger()

        assertEquals("No execution should occur before debounce window completes", 0, executionCount)

        // Advance 499ms (1ms before expiration)
        testScheduler.advanceTimeBy(499)
        assertEquals("Still no execution before 500ms elapsed since last trigger", 0, executionCount)

        // Advance final 2ms past 500ms
        testScheduler.advanceTimeBy(2)
        assertEquals("Exactly 1 execution must occur for the coalesced burst", 1, executionCount)
    }

    @Test
    fun testDebouncedSyncTriggerCancel() = runTest {
        val testDispatcher = StandardTestDispatcher(testScheduler)
        val testScope = TestScope(testDispatcher)

        var executionCount = 0
        val debouncer = DebouncedSyncTrigger(
            scope = testScope,
            debounceMs = 500L
        ) {
            executionCount++
        }

        debouncer.trigger()
        testScheduler.advanceTimeBy(200)
        debouncer.cancel()
        testScheduler.advanceTimeBy(600)

        assertEquals("Cancelled trigger must not execute", 0, executionCount)
    }

    @Test
    fun testDebouncedSyncTriggerDoesNotCancelInFlightExecutionOnCancelOrRetrigger() = runTest {
        val testDispatcher = StandardTestDispatcher(testScheduler)
        val testScope = TestScope(testDispatcher)

        var startedCount = 0
        var completedCount = 0
        val debouncer = DebouncedSyncTrigger(
            scope = testScope,
            debounceMs = 200L
        ) {
            startedCount++
            delay(300.milliseconds)
            completedCount++
        }

        // Start execution and suspend mid-flight
        debouncer.trigger()
        testScheduler.advanceTimeBy(200)
        testScheduler.runCurrent()
        assertEquals(1, startedCount)
        assertEquals(0, completedCount)

        // cancel() must NOT abort an already-running execution
        debouncer.cancel()
        testScheduler.advanceTimeBy(300)
        testScheduler.runCurrent()
        assertEquals(1, completedCount)

        // Starting a second execution, retriggering cancels only the pending timer, not in-flight work
        debouncer.trigger()
        testScheduler.advanceTimeBy(200)
        testScheduler.runCurrent()
        assertEquals(2, startedCount)
        assertEquals(1, completedCount)

        debouncer.cancelAll()
        testScheduler.advanceTimeBy(400)
        testScheduler.runCurrent()
        assertEquals("cancelAll() must cancel the in-flight execution", 1, completedCount)
    }
}
