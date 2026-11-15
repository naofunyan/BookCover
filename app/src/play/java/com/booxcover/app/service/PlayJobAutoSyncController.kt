package com.booxcover.app.service

import android.content.Context
import com.booxcover.app.preferences.SyncPreferences

/**
 * Google Play implementation of [AutoSyncController] backed by Android's
 * [ContentTriggerSyncJobService] (JobScheduler TriggerContentUri).
 */
class PlayJobAutoSyncController(private val context: Context) : AutoSyncController {

    override val isSupported: Boolean = true

    override val requiresNotificationPermission: Boolean = false

    override val isRunning: Boolean
        get() = ContentTriggerSyncJobService.isScheduled(context) || ContentTriggerSyncJobService.isJobRunning

    override val lastProcessedUuid: String?
        get() = ContentTriggerSyncJobService.lastProcessedUuid
            ?: SyncPreferences(context).loadSyncHistory().lastSyncedBookUuid

    override fun start() {
        val syncPrefs = SyncPreferences(context)
        syncPrefs.isAutoSyncEnabled = true
        if (syncPrefs.isAppEnabled) {
            ContentTriggerSyncJobService.schedule(context)
        }
    }

    override fun stop() {
        SyncPreferences(context).isAutoSyncEnabled = false
        ContentTriggerSyncJobService.cancel(context)
    }

    override fun pause() {
        ContentTriggerSyncJobService.cancel(context)
    }

    override fun updateLastProcessedUuid(uuid: String, progressSignature: String?) {
        ContentTriggerSyncJobService.lastProcessedUuid = uuid
        ContentTriggerSyncJobService.lastProcessedProgressSignature = progressSignature
    }

    override fun getStatusSummary(): String {
        val syncPrefs = SyncPreferences(context)
        val enabled = syncPrefs.isAutoSyncEnabled
        val scheduled = isRunning
        val lastUuid = lastProcessedUuid ?: "None"

        return buildString {
            appendLine("Auto-Sync Setting  : ${if (enabled) "ENABLED" else "DISABLED"}")
            appendLine("JobScheduler Watch : ${if (scheduled) "ARMED" else "STOPPED"}")
            append("Observer Last UUID : $lastUuid")
        }
    }
}
