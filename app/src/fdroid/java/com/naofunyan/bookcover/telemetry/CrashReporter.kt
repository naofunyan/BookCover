package com.naofunyan.bookcover.telemetry

import android.content.Context

/**
 * No-op crash reporter for the F-Droid flavor so it remains 100% offline with zero trackers.
 */
object CrashReporter {
    const val isSupported: Boolean = false

    fun syncEnabledState(context: Context, enabled: Boolean) = Unit
}
