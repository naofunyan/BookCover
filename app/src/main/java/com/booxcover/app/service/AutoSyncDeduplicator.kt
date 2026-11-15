package com.booxcover.app.service

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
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
        lastProcessedProgressSignature: String? = null
    ): Boolean {
        if (currentUuid.isBlank()) return false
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
    private var job: Job? = null

    fun trigger() {
        job?.cancel()
        job = scope.launch {
            delay(debounceMs.milliseconds)
            onTrigger()
        }
    }

    fun cancel() {
        job?.cancel()
        job = null
    }
}
