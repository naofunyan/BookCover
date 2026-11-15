package com.booxcover.app.service

import android.app.ActivityManager
import android.content.Context
import com.booxcover.app.preferences.SyncPreferences

/**
 * Implementation of AutoSyncController for the 'github' / 'fdroid' flavor.
 * Controls the CoverSyncService lifecycle and queries live service state across processes.
 */
class GithubAutoSyncController(private val context: Context) : AutoSyncController {

    override val isSupported: Boolean = true

    override val requiresNotificationPermission: Boolean = true

    override val isRunning: Boolean
        get() {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            @Suppress("DEPRECATION")
            val isServiceActive = am?.getRunningServices(100)?.any {
                it.service.className == CoverSyncService::class.java.name
            } == true
            return isServiceActive || CoverSyncService.isServiceRunning
        }

    override val lastProcessedUuid: String?
        get() = CoverSyncService.lastProcessedUuid ?: SyncPreferences(context).loadSyncHistory().lastSyncedBookUuid

    override fun start() {
        val syncPrefs = SyncPreferences(context)
        syncPrefs.isAutoSyncEnabled = true
        if (syncPrefs.isAppEnabled) {
            CoverSyncService.start(context)
        }
    }

    override fun stop() {
        SyncPreferences(context).isAutoSyncEnabled = false
        CoverSyncService.stop(context)
    }

    override fun pause() {
        CoverSyncService.stop(context)
    }

    override fun updateLastProcessedUuid(uuid: String, progressSignature: String?) {
        CoverSyncService.lastProcessedUuid = uuid
        CoverSyncService.lastProcessedProgressSignature = progressSignature
    }

    override fun getStatusSummary(): String {
        val syncPrefs = SyncPreferences(context)
        val enabled = syncPrefs.isAutoSyncEnabled
        val running = isRunning
        val lastUuid = lastProcessedUuid ?: "None"

        return buildString {
            appendLine("Auto-Sync Setting : ${if (enabled) "ENABLED" else "DISABLED"}")
            appendLine("Foreground Service: ${if (running) "RUNNING" else "STOPPED"}")
            append("Observer Last UUID: $lastUuid")
        }
    }
}
