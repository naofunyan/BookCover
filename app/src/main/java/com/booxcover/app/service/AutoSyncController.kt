package com.booxcover.app.service

/**
 * Flavor-neutral controller interface for managing the optional background Auto-Sync service.
 * In the 'github'/'fdroid' flavors, this communicates with CoverSyncService.
 * In the 'play' flavor, this manages ContentTriggerSyncJobService via JobScheduler.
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
     * Starts the auto-sync background service (if supported).
     */
    fun start()

    /**
     * Stops the auto-sync background service (if supported) and clears auto-sync preference.
     */
    fun stop()

    /**
     * Temporarily pauses the running auto-sync service without clearing the auto-sync preference.
     */
    fun pause()

    /**
     * Updates the last processed book UUID and optional progress signature to suppress redundant triggers.
     */
    fun updateLastProcessedUuid(uuid: String, progressSignature: String? = null)

    /**
     * Propagates crash-reporting toggle changes to any running isolated background process.
     */
    fun syncCrashReportingState(enabled: Boolean) {}

    /**
     * Called from [com.booxcover.app.BooxCoverApplication.onCreate] to re-arm any lightweight
     * in-process auto-sync observers (e.g., Play flavor hot-path observer) without launching a FGS.
     */
    fun onAppProcessCreated() {}
}
