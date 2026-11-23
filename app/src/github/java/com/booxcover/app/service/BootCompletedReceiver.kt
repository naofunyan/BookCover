package com.booxcover.app.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.booxcover.app.preferences.SyncPreferences
import com.booxcover.app.storage.DirectFileStorageAccessor

/**
 * Restarts CoverSyncService after device reboot or app upgrade if the user has
 * explicitly enabled automatic background synchronization.
 * Ships only in the 'github' / 'fdroid' flavor.
 */
class BootCompletedReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context?, intent: Intent?) {
        if (context == null || intent == null) return

        val action = intent.action
        val isBootAction = action == Intent.ACTION_BOOT_COMPLETED
                || action == "android.intent.action.QUICKBOOT_POWERON"
                || action == "com.htc.intent.action.QUICKBOOT_POWERON"
                || action == Intent.ACTION_MY_PACKAGE_REPLACED

        if (isBootAction) {
            val syncPrefs = SyncPreferences(context)
            val storageAccessor = DirectFileStorageAccessor(context)

            if (syncPrefs.isAppEnabled && syncPrefs.isAutoSyncEnabled && storageAccessor.hasStoragePermission()) {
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
