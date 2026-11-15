package com.booxcover.app.service

/**
 * Flavor-neutral controller interface for managing the optional background Auto-Sync service.
 * In the 'github' flavor, this communicates directly with CoverSyncService.
 * In the 'play' flavor, this is a no-op implementation ensuring zero Play policy conflicts.
 */
interface AutoSyncController {

    /**
     * Whether background auto-sync is supported in this build flavor
     * (Foreground Service on 'github'/'fdroid', JobScheduler TriggerContentUri on 'play').
     */
    val isSupported: Boolean

    /**
     * Whether starting background auto-sync displays an ongoing notification and therefore
     * requires POST_NOTIFICATIONS on Android 13+.
     */
    val requiresNotificationPermission: Boolean
        get() = false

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
     * Stops the auto-sync background foreground service (if supported) and clears auto-sync preference.
     */
    fun stop()

    /**
     * Temporarily pauses the running foreground service without clearing the auto-sync preference.
     */
    fun pause()

    /**
     * Updates the in-memory last processed book UUID and optional progress signature to suppress redundant triggers.
     */
    fun updateLastProcessedUuid(uuid: String, progressSignature: String? = null)

    /**
     * Returns a human-readable telemetry status string for UI display.
     */
    fun getStatusSummary(): String
}
