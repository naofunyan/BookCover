package com.booxcover.app.service

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.StatusBarManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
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
     * Prompts directly to exempt BooxCover from battery optimization when the direct
     * permission is declared (GitHub / F-Droid builds), or opens BooxCover's App Info
     * (App battery usage -> Unrestricted) on Android 12+ where the global Battery
     * optimization list hides third-party apps.
     */
    @SuppressLint("BatteryLife")
    fun openBatteryOptimizationSettings(context: Context): Boolean {
        val hasDirectPermission = context.packageManager.checkPermission(
            Manifest.permission.REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
            context.packageName
        ) == PackageManager.PERMISSION_GRANTED

        if (hasDirectPermission && !isIgnoringBatteryOptimizations(context)) {
            val directIntent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                data = Uri.fromParts("package", context.packageName, null)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            try {
                context.startActivity(directIntent)
                return true
            } catch (_: Exception) {
                // Fall through to App Info / legacy list below
            }
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            return openAppDetails(context)
        }

        return try {
            val intent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        } catch (_: Exception) {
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

    /**
     * Opens Boox App Management (containing App Freeze) hosted inside Onyx's standalone
     * SettingContainerActivity so pressing Back returns cleanly to BooxCover instead of the
     * Boox Home Launcher. Falls back to the generic action, legacy AppManagementActivity,
     * or standard Android App Info.
     */
    fun openBooxAppManagement(context: Context): Boolean {
        val candidates = listOf(
            Intent("com.onyx.app.freeze.page").setClassName(
                "com.onyx",
                "com.onyx.common.setting.ui.SettingContainerActivity"
            ),
            Intent("com.onyx.app.freeze.page"),
            Intent("onyx.settings.action.application"),
            Intent("onyx.settings.action.app.management")
        )
        for (candidate in candidates) {
            if (tryStartActivity(context, candidate)) {
                return true
            }
        }
        return openAppDetails(context)
    }

    /**
     * Opens Boox NaviBall Settings directly (verified exported on Onyx firmware).
     */
    fun openNaviBallSettings(context: Context): Boolean {
        val candidates = listOf(
            Intent().setClassName(
                "com.onyx.floatingbutton",
                "com.onyx.floatingbutton.FloatButtonSettingActivity"
            ),
            Intent("android.service.quicksettings.action.QS_TILE_PREFERENCES").apply {
                setPackage("com.onyx.floatingbutton")
            }
        )
        for (candidate in candidates) {
            if (tryStartActivity(context, candidate)) {
                return true
            }
        }
        return false
    }

    private fun tryStartActivity(context: Context, intent: Intent): Boolean {
        return try {
            if (context !is Activity) {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (intent.resolveActivity(context.packageManager) != null) {
                context.startActivity(intent)
                true
            } else {
                false
            }
        } catch (_: Exception) {
            false
        }
    }
}
