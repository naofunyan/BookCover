package com.naofunyan.bookcover.service

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.StatusBarManager
import android.content.ComponentName
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Icon
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.service.quicksettings.TileService
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import com.naofunyan.bookcover.R
import com.naofunyan.bookcover.localization.AppLocalization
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
     * Opens standard Android Application Details (App Info) screen for BookCover,
     * where the user can manage permissions, notifications, and Unrestricted battery access.
     */
    fun openAppDetails(context: Context): Boolean {
        return try {
            val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.fromParts("package", context.packageName, null)
            }
            startActivitySafe(context, intent)
            true
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Opens the Android 11+ All Files Access settings screen for BookCover (GitHub / F-Droid builds),
     * falling back to the global All Files Access list or showing a localized error toast.
     */
    fun openAllFilesAccessSettings(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return false
        try {
            val intent = Intent(
                Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                "package:${context.packageName}".toUri()
            )
            startActivitySafe(context, intent)
            return true
        } catch (_: Exception) {
            return try {
                startActivitySafe(context, Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
                true
            } catch (e: Exception) {
                val localized = AppLocalization.localizedContext(context)
                Toast.makeText(
                    localized,
                    localized.getString(R.string.toast_cannot_open_settings, e.message.orEmpty()),
                    Toast.LENGTH_SHORT
                ).show()
                false
            }
        }
    }

    /**
     * Prompts directly to exempt BookCover from battery optimization when the direct
     * permission is declared (GitHub / F-Droid builds), or opens BookCover's App Info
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
            }
            try {
                startActivitySafe(context, directIntent)
                return true
            } catch (_: Exception) {
                // Fall through to App Info / legacy list below
            }
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            return openAppDetails(context)
        }

        return try {
            val intent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
            startActivitySafe(context, intent)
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
        requestAddTile(
            context = context,
            tileServiceClass = QuickSyncTileService::class.java,
            iconResId = R.drawable.ic_qs_sync_cover,
            labelResId = R.string.qs_tile_label,
            successResId = R.string.tile_add_success,
            alreadyAddedResId = R.string.tile_add_already_added,
            legacyGuidanceResId = R.string.tile_add_legacy_guidance,
            onResult = onResult
        )
    }

    /**
     * Prompts the user to add the PrivacyModeTileService to the Boox Control Center / Quick Settings.
     * Uses StatusBarManager.requestAddTileService on Android 13+ (API 33+).
     */
    fun requestAddPrivacyQuickSettingsTile(
        context: Context,
        onResult: (success: Boolean, message: String) -> Unit
    ) {
        requestAddTile(
            context = context,
            tileServiceClass = PrivacyModeTileService::class.java,
            iconResId = R.drawable.ic_qs_privacy_mode,
            labelResId = R.string.qs_privacy_tile_label,
            successResId = R.string.privacy_tile_add_success,
            alreadyAddedResId = R.string.privacy_tile_add_already_added,
            legacyGuidanceResId = R.string.privacy_tile_add_legacy_guidance,
            onResult = onResult
        )
    }

    /**
     * Safely requests SystemUI to refresh both BookCover Quick Settings Tiles.
     */
    fun requestTileListeningStateRefresh(context: Context) {
        val appContext = context.applicationContext
        runCatching {
            TileService.requestListeningState(
                appContext,
                ComponentName(appContext, QuickSyncTileService::class.java)
            )
        }
        runCatching {
            TileService.requestListeningState(
                appContext,
                ComponentName(appContext, PrivacyModeTileService::class.java)
            )
        }
    }

    private fun requestAddTile(
        context: Context,
        tileServiceClass: Class<out TileService>,
        iconResId: Int,
        labelResId: Int,
        successResId: Int,
        alreadyAddedResId: Int,
        legacyGuidanceResId: Int,
        onResult: (success: Boolean, message: String) -> Unit
    ) {
        val localized = AppLocalization.localizedContext(context)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val statusBarManager = context.getSystemService(StatusBarManager::class.java)
            if (statusBarManager == null) {
                onResult(false, localized.getString(R.string.tile_add_unavailable))
                return
            }

            val tileComponent = ComponentName(context, tileServiceClass)
            val icon = Icon.createWithResource(context, iconResId)
            val label = localized.getString(labelResId)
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
                            onResult(true, localized.getString(successResId))
                        }
                        StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED -> {
                            onResult(true, localized.getString(alreadyAddedResId))
                        }
                        StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_NOT_ADDED -> {
                            onResult(false, localized.getString(R.string.tile_add_cancelled))
                        }
                        else -> {
                            onResult(false, localized.getString(R.string.tile_add_code, statusCode))
                        }
                    }
                }
            } catch (e: Exception) {
                onResult(false, localized.getString(R.string.tile_add_error, e.message.orEmpty()))
            }
        } else {
            onResult(
                false,
                localized.getString(legacyGuidanceResId)
            )
        }
    }

    /**
     * Opens Boox App Management (containing App Freeze) hosted inside Onyx's standalone
     * SettingContainerActivity so pressing Back returns cleanly to BookCover instead of the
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
     * Opens Android Usage Access settings so the user can optionally grant
     * PACKAGE_USAGE_STATS on GitHub / F-Droid builds for multi-reader tie-breaking.
     */
    fun openUsageAccessSettings(context: Context): Boolean {
        val candidates = listOf(
            Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).apply {
                data = Uri.fromParts("package", context.packageName, null)
            },
            Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)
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

    private fun findActivity(context: Context): Activity? {
        var current: Context? = context
        while (current is ContextWrapper) {
            if (current is Activity) return current
            current = current.baseContext
        }
        return null
    }

    private fun startActivitySafe(context: Context, intent: Intent) {
        val activity = findActivity(context)
        if (activity != null) {
            activity.startActivity(intent)
        } else {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
        }
    }

    internal fun tryStartActivity(context: Context, intent: Intent): Boolean {
        return try {
            val flags = if (intent.component != null) 0 else PackageManager.MATCH_DEFAULT_ONLY
            if (context.packageManager.resolveActivity(intent, flags) != null) {
                startActivitySafe(context, intent)
                true
            } else {
                false
            }
        } catch (_: Exception) {
            false
        }
    }
}
