package com.booxcover.app.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Environment
import android.util.Log
import com.booxcover.app.preferences.SyncPreferences
import com.booxcover.app.writer.OnyxScreensaverNotifier
import com.booxcover.app.writer.ScreensaverWriter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Play-compliant boot & upgrade receiver that re-schedules [ContentTriggerSyncJobService]
 * via JobScheduler (TriggerContentUri jobs cannot use setPersisted(true)).
 *
 * Does not launch any Foreground Service, keeping full compatibility with Android 14/15 and
 * Google Play background execution policies.
 */
class BootCompletedReceiver : BroadcastReceiver() {

    companion object {
        private const val TAG = "PlayBootReceiver"
    }

    override fun onReceive(context: Context?, intent: Intent?) {
        if (context == null || intent == null) return

        val action = intent.action
        val isBootAction = action == Intent.ACTION_BOOT_COMPLETED
                || action == "android.intent.action.QUICKBOOT_POWERON"
                || action == "com.htc.intent.action.QUICKBOOT_POWERON"
                || action == Intent.ACTION_MY_PACKAGE_REPLACED

        if (!isBootAction) return

        val appContext = context.applicationContext
        val syncPrefs = SyncPreferences(appContext)
        if (!syncPrefs.isAppEnabled || !syncPrefs.isAutoSyncEnabled) {
            return
        }

        val scheduled = ContentTriggerSyncJobService.schedule(appContext)
        PlayLiveAutoSyncObserver.ensureRunning(appContext)
        Log.i(TAG, "Boot action $action received; re-armed Play TriggerContentUri job: scheduled=$scheduled")

        // Best-effort refresh of Onyx standby registration if storage is already mounted.
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                if (Environment.getExternalStorageState() == Environment.MEDIA_MOUNTED) {
                    val existing = ScreensaverWriter(appContext).inspectExistingScreensaverFile()
                    if (existing.exists && existing.fileSizeBytes > 0L) {
                        OnyxScreensaverNotifier.notifyScreensaverUpdated(
                            context = appContext,
                            filePath = existing.absolutePath,
                            register = true
                        )
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "Post-boot screensaver restore skipped: ${e.message}")
            } finally {
                try {
                    pendingResult?.finish()
                } catch (_: Exception) {}
            }
        }
    }
}
