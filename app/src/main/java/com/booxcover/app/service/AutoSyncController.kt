package com.booxcover.app.service

/**
 * Flavor-neutral controller interface for managing the optional background Auto-Sync service.
 * In the 'github' flavor, this communicates directly with CoverSyncService.
 * In the 'play' flavor, this is a no-op implementation ensuring zero Play policy conflicts.
 */
interface AutoSyncController {

    /**
     * Whether background auto-sync via Foreground Service is supported in this build flavor.
     * True for 'github' / 'fdroid' flavor, false for 'play' flavor.
     */
    val isSupported: Boolean

    /**
     * Whether the background sync service is currently active and running.
     */
    val isRunning: Boolean

    /**
     * Last book UUID processed by sync triggers.
     */
    val lastProcessedUuid: String?

    /**
     * Starts the auto-sync background foreground service (if supported).
     */
    fun start()

    /**
     * Stops the auto-sync background foreground service (if supported).
     */
    fun stop()

    /**
     * Updates the in-memory last processed book UUID to suppress redundant triggers.
     */
    fun updateLastProcessedUuid(uuid: String)

    /**
     * Returns a human-readable telemetry status string for UI display.
     */
    fun getStatusSummary(): String
}
