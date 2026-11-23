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
        get() = (ContentTriggerSyncJobService.isScheduled(context) || ContentTriggerSyncJobService.isJobRunning) &&
            PlayLiveAutoSyncObserver.isActive

    override fun onAppProcessCreated() {
        val syncPrefs = SyncPreferences(context)
        if (syncPrefs.isAppEnabled && syncPrefs.isAutoSyncEnabled) {
            if (!ContentTriggerSyncJobService.isScheduled(context)) {
                ContentTriggerSyncJobService.schedule(context)
            }
            PlayLiveAutoSyncObserver.ensureRunning(context)
        }
    }

    override fun start() {
        val syncPrefs = SyncPreferences(context)
        syncPrefs.isAutoSyncEnabled = true
        if (syncPrefs.isAppEnabled) {
            ContentTriggerSyncJobService.schedule(context)
            PlayLiveAutoSyncObserver.ensureRunning(context, triggerImmediateCheck = true)
        }
    }

    override fun stop() {
        SyncPreferences(context).isAutoSyncEnabled = false
        ContentTriggerSyncJobService.cancel(context)
        PlayLiveAutoSyncObserver.stop(context)
    }

    override fun pause() {
        ContentTriggerSyncJobService.cancel(context)
        PlayLiveAutoSyncObserver.stop(context)
    }

    override fun updateLastProcessedUuid(uuid: String, progressSignature: String?) {
        SyncPreferences(context).recordProcessedBookState(uuid, progressSignature)
        PlayLiveAutoSyncObserver.updateProcessedState(uuid, progressSignature)
    }
}
