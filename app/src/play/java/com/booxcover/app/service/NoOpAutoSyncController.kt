package com.booxcover.app.service

/**
 * No-op implementation of AutoSyncController for the Google Play flavor.
 * Background Foreground Services and BOOT_COMPLETED are omitted to comply with Google Play policies.
 */
object NoOpAutoSyncController : AutoSyncController {
    override val isSupported: Boolean = false
    override val isRunning: Boolean = false
    override val lastProcessedUuid: String? = null

    override fun start() {}
    override fun stop() {}
    override fun pause() {}
    override fun updateLastProcessedUuid(uuid: String, progressSignature: String?) {}
    override fun getStatusSummary(): String = "Auto-sync service is omitted in Google Play flavor (Quick Settings Tile is recommended)."
}
