package com.naofunyan.bookcover.service

import android.app.ActivityManager
import android.content.Context
import com.naofunyan.bookcover.preferences.SyncPreferences

/**
 * Implementation of AutoSyncController for the 'github' / 'fdroid' flavor.
 * Controls the CoverSyncService lifecycle and queries live service state across processes.
 */
class GithubAutoSyncController(private val context: Context) : AutoSyncController {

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
        SyncPreferences(context).recordProcessedBookState(uuid, progressSignature)
        CoverSyncService.lastProcessedUuid = uuid
        CoverSyncService.lastProcessedProgressSignature = progressSignature
        if (isRunning) {
            CoverSyncService.syncProcessedState(context, uuid, progressSignature)
        }
    }

    override fun syncCrashReportingState(enabled: Boolean) {
        if (isRunning) {
            CoverSyncService.syncCrashReporting(context, enabled)
        }
    }

    override fun syncReaderSourcesChanged() {
        if (isRunning) {
            CoverSyncService.syncReaderSources(context)
        }
    }
}
