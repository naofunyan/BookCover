package com.booxcover.app

import android.app.Application
import com.booxcover.app.preferences.SyncPreferences
import com.booxcover.app.telemetry.CrashReporter

/**
 * Initializes flavor-aware anonymous crash reporting on startup (in both the main UI process
 * and the `:sync` background process) while respecting the user's Settings toggle.
 */
class BooxCoverApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        val prefs = SyncPreferences(this)
        CrashReporter.syncEnabledState(this, prefs.isCrashReportingEnabled)
    }
}
