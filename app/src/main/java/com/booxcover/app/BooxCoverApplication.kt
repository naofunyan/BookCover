package com.booxcover.app

import android.app.Application
import com.booxcover.app.preferences.SyncPreferences
import com.booxcover.app.service.AutoSyncControllerFactory
import com.booxcover.app.telemetry.CrashReporter

/**
 * Initializes flavor-aware anonymous crash reporting on startup (in both the main UI process
 * and the `:sync` background process) while respecting the user's Settings toggle, and arms
 * any lightweight flavor auto-sync observers.
 */
class BooxCoverApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        val prefs = SyncPreferences(this)
        CrashReporter.syncEnabledState(this, prefs.isCrashReportingEnabled)
        AutoSyncControllerFactory.create(this).onAppProcessCreated()
    }
}
