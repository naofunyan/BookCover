package com.booxcover.app.writer

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import android.widget.Toast
import com.booxcover.app.R
import com.booxcover.app.localization.AppLocalization

object BooxScreensaverLauncher {

    private fun findActivity(context: Context): Activity? {
        var current: Context? = context
        while (current is ContextWrapper) {
            if (current is Activity) return current
            current = current.baseContext
        }
        return null
    }

    /**
     * Attempts to launch the native Onyx Boox Screensaver settings activity, falling back
     * to the standard Android DREAM/Display settings or showing a guidance toast.
     */
    fun openScreensaverSettings(context: Context): Boolean {
        val pm = context.packageManager
        val activity = findActivity(context)
        val candidateIntents = listOf(
            Intent(Intent.ACTION_SET_WALLPAPER).setClassName("com.onyx", "com.onyx.common.screen.ui.WallpaperActivity"),
            Intent().setClassName("com.onyx", "com.onyx.common.screen.ui.WallpaperActivity"),
            Intent().setClassName("com.onyx", "com.onyx.android.sdk.ui.activity.ScreensaverActivity"),
            Intent().setClassName("com.onyx.EasyLauncher", "com.onyx.EasyLauncher.activity.ScreensaverActivity"),
            Intent("android.settings.DREAM_SETTINGS"),
            Intent(Settings.ACTION_DISPLAY_SETTINGS),
            Intent(Settings.ACTION_SETTINGS)
        )
        for (intent in candidateIntents) {
            try {
                val flags = if (intent.component != null) 0 else PackageManager.MATCH_DEFAULT_ONLY
                if (pm.resolveActivity(intent, flags) != null) {
                    if (activity != null) {
                        activity.startActivity(intent)
                    } else {
                        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        context.startActivity(intent)
                    }
                    return true
                }
            } catch (_: Exception) {}
        }
        val targetPath = ScreensaverWriter.DISPLAY_RELATIVE_PATH
        val localized = AppLocalization.localizedContext(context)
        Toast.makeText(
            localized,
            localized.getString(R.string.screensaver_launcher_fallback, targetPath),
            Toast.LENGTH_LONG
        ).show()
        return false
    }
}
