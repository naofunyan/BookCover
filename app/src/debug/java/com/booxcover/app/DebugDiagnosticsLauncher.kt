package com.booxcover.app

import android.content.Context
import android.content.Intent

internal object DebugDiagnosticsLauncher {
    const val isAvailable: Boolean = true
    fun launch(context: Context) {
        context.startActivity(Intent(context, LegacyUiActivity::class.java))
    }
}
