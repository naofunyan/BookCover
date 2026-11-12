package com.booxcover.app.service

import android.app.StatusBarManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.core.content.ContextCompat
import com.booxcover.app.R
import java.util.concurrent.Executor

object BooxOptimizationLauncher {

    /**
     * Checks if the app is whitelisted from battery optimization.
     */
    fun isIgnoringBatteryOptimizations(context: Context): Boolean {
        val powerManager = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return false
        return powerManager.isIgnoringBatteryOptimizations(context.packageName)
    }

    /**
     * Opens standard Android Application Details (App Info) screen for BooxCover,
     * where the user can manage permissions, notifications, and Unrestricted battery access.
     */
    fun openAppDetails(context: Context): Boolean {
        return try {
            val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.fromParts("package", context.packageName, null)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Opens the native Onyx Boox System Settings screen if available on Onyx firmware.
     */
    @Suppress("unused")
    fun openBooxSettings(context: Context): Boolean {
        return try {
            val componentIntent = Intent().apply {
                component = ComponentName("com.onyx", "com.onyx.common.setting.ui.SettingsActivity")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (context.packageManager.resolveActivity(componentIntent, 0) != null) {
                context.startActivity(componentIntent)
                return true
            }
            false
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Opens the system Battery Optimization whitelist screen.
     */
    fun openBatteryOptimizationSettings(context: Context): Boolean {
        return try {
            val intent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        } catch (_: Exception) {
            // Fall back to opening app info
            openAppDetails(context)
        }
    }

    /**
     * Prompts the user to add the QuickSyncTileService to the Boox Control Center / Quick Settings.
     * Uses StatusBarManager.requestAddTileService on Android 13+ (API 33+).
     */
    fun requestAddQuickSettingsTile(
        context: Context,
        onResult: (success: Boolean, message: String) -> Unit
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val statusBarManager = context.getSystemService(StatusBarManager::class.java)
            if (statusBarManager == null) {
                onResult(false, "StatusBarManager is not available on this device.")
                return
            }

            val tileComponent = ComponentName(context, QuickSyncTileService::class.java)
            val icon = Icon.createWithResource(context, R.drawable.ic_qs_sync_cover)
            val label = context.getString(R.string.qs_tile_label)
            val executor: Executor = ContextCompat.getMainExecutor(context)

            try {
                statusBarManager.requestAddTileService(
                    tileComponent,
                    label,
                    icon,
                    executor
                ) { statusCode ->
                    when (statusCode) {
                        StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED -> {
                            onResult(true, "Tile added to Control Center successfully!")
                        }
                        StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED -> {
                            onResult(true, "Tile is already present in your Control Center.")
                        }
                        StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_NOT_ADDED -> {
                            onResult(false, "Tile addition was cancelled or not supported.")
                        }
                        else -> {
                            onResult(false, "Tile request completed with code: $statusCode")
                        }
                    }
                }
            } catch (e: Exception) {
                onResult(false, "Could not request tile: ${e.message}")
            }
        } else {
            onResult(
                false,
                "On Android 12 and below, swipe down the Boox Control Center, tap the Edit/Pencil icon, and drag 'Sync Cover' into your active tiles."
            )
        }
    }
}
