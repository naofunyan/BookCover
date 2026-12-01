package com.naofunyan.bookcover.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.naofunyan.bookcover.preferences.SyncPreferences
import com.naofunyan.bookcover.storage.DirectFileStorageAccessor
import com.naofunyan.bookcover.updates.AppUpdateInstallerFactory

/**
 * Restarts CoverSyncService after device reboot or app upgrade if the user has
 * explicitly enabled automatic background synchronization.
 * Ships only in the 'github' / 'fdroid' flavor.
 */
class BootCompletedReceiver : BroadcastReceiver() {

    companion object {
        internal val bootRateLimiter = ExternalSyncRateLimiter(minIntervalMs = 10_000L)
    }

    override fun onReceive(context: Context?, intent: Intent?) {
        if (context == null || intent == null) return

        val action = intent.action
        if (action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            runCatching {
                AppUpdateInstallerFactory.create().cleanupStaleFilesAndSessions(context.applicationContext)
            }
        }
        if (AutoSyncRuntime.isBootAction(action)) {
            if (CoverSyncService.isServiceRunning) return
            val syncPrefs = SyncPreferences(context)
            val storageAccessor = DirectFileStorageAccessor(context)

            if (syncPrefs.isAppEnabled && syncPrefs.isAutoSyncEnabled && storageAccessor.hasStoragePermission()) {
                if (!bootRateLimiter.tryAcquire()) return
                Log.i("BootCompletedReceiver", "Boot action $action received; starting CoverSyncService in :sync process")
                val pendingResult = goAsync()
                try {
                    CoverSyncService.startFromBoot(context)
                } catch (e: Exception) {
                    Log.e("BootCompletedReceiver", "Failed to start CoverSyncService on boot: ${e.message}", e)
                }
                // Hold receiver lifecycle active until CoverSyncService.onCreate() calls startForeground()
                Handler(Looper.getMainLooper()).postDelayed({
                    try {
                        pendingResult?.finish()
                    } catch (_: Exception) {}
                }, 2000L)
            }
        }
    }
}
