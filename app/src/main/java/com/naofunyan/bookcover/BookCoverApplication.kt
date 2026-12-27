package com.naofunyan.bookcover

import android.app.Application
import com.naofunyan.bookcover.preferences.SyncPreferences
import com.naofunyan.bookcover.service.AutoSyncControllerFactory
import com.naofunyan.bookcover.service.ForegroundReaderTracker
import com.naofunyan.bookcover.telemetry.CrashReporter

/**
 * Initializes flavor-aware anonymous crash reporting on startup (in both the main UI process
 * and the `:sync` background process) while respecting the user's Settings toggle, and arms
 * any lightweight flavor auto-sync observers.
 */
class BookCoverApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        val prefs = SyncPreferences(this)
        CrashReporter.syncEnabledState(this, prefs.isCrashReportingEnabled)
        val isSyncProcess = runCatching { getProcessName() }
            .getOrNull()
            ?.endsWith(":sync") == true
        if (!isSyncProcess) {
            ForegroundReaderTracker.syncState(this)
        }
        AutoSyncControllerFactory.create(this).onAppProcessCreated()
    }
}
