package com.naofunyan.bookcover.service

import android.os.SystemClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicLong
import kotlin.time.Duration.Companion.milliseconds

object AutoSyncDeduplicator {

    /**
     * Determines whether an active book requires screensaver processing.
     * Returns false when:
     * - uuid is blank
     * - currentUuid == lastProcessedUuid AND target screensaver file already exists on disk
     *   AND progress signature is either null (progress overlay disabled) or unchanged.
     *
     * Returns true when:
     * - currentUuid != lastProcessedUuid (user switched books)
     * - lastProcessedUuid is null (initial sync)
     * - target screensaver file does not exist (re-generation required)
     * - currentProgressSignature != null && currentProgressSignature != lastProcessedProgressSignature
     */
    fun shouldProcessBook(
        currentUuid: String,
        lastProcessedUuid: String?,
        targetFileExists: Boolean,
        currentProgressSignature: String? = null,
        lastProcessedProgressSignature: String? = null,
        forceReprocess: Boolean = false
    ): Boolean {
        if (currentUuid.isBlank()) return false
        if (forceReprocess) return true
        if (lastProcessedUuid == null) return true
        if (!targetFileExists) return true
        if (currentUuid != lastProcessedUuid) return true
        return currentProgressSignature != null &&
            currentProgressSignature != lastProcessedProgressSignature
    }
}

/**
 * Coalesces rapid trigger bursts (e.g. ContentObserver onChange calls during book openings)
 * into a single debounced execution.
 */
class DebouncedSyncTrigger(
    private val scope: CoroutineScope,
    private val debounceMs: Long = 500L,
    private val onTrigger: suspend () -> Unit
) {
    private var timerJob: Job? = null
    private var executionJob: Job? = null

    fun trigger() {
        timerJob?.cancel()
        timerJob = scope.launch {
            delay(debounceMs.milliseconds)
            timerJob = null
            executionJob = scope.launch {
                onTrigger()
            }
        }
    }

    fun cancel() {
        timerJob?.cancel()
        timerJob = null
    }

    fun cancelAll() {
        timerJob?.cancel()
        timerJob = null
        executionJob?.cancel()
        executionJob = null
    }
}

/**
 * Thread-safe monotonic cooldown limiter used to prevent rapid repeated external sync triggers
 * (e.g., crafted intents to exported activities/receivers or rapid tile taps).
 */
class ExternalSyncRateLimiter(
    private val minIntervalMs: Long = 2_000L,
    private val nowElapsedMs: () -> Long = {
        try {
            SystemClock.elapsedRealtime()
        } catch (_: Throwable) {
            System.nanoTime() / 1_000_000L
        }
    }
) {
    private val lastAllowedMs = AtomicLong(Long.MIN_VALUE)

    fun tryAcquire(): Boolean {
        val now = nowElapsedMs()
        while (true) {
            val prev = lastAllowedMs.get()
            if (prev != Long.MIN_VALUE && now - prev < minIntervalMs) {
                return false
            }
            if (lastAllowedMs.compareAndSet(prev, now)) {
                return true
            }
        }
    }

    internal fun reset() {
        lastAllowedMs.set(Long.MIN_VALUE)
    }
}
