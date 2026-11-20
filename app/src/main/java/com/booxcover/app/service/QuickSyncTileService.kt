package com.booxcover.app.service

import android.app.PendingIntent
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.util.Log
import android.widget.Toast
import com.booxcover.app.MainActivity
import com.booxcover.app.R
import com.booxcover.app.localization.AppLocalization
import com.booxcover.app.pipeline.HeadlessSyncResult
import com.booxcover.app.pipeline.ScreensaverPipeline
import com.booxcover.app.preferences.SyncPreferences
import com.booxcover.app.writer.ScreensaverWriter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.lang.ref.WeakReference
import kotlin.time.Duration.Companion.milliseconds

/**
 * Quick Settings Tile for the Onyx Boox Control Center.
 * Provides instantaneous 1-tap screensaver updates with zero background presence,
 * completely immune to Boox App Freezing.
 */
class QuickSyncTileService : TileService() {

    companion object {
        private const val TAG = "QuickSyncTile"
        const val EXTRA_FROM_QS_TILE = "extra_from_qs_tile"

        // Persistent scope that survives SystemUI unbinding/service destruction
        private val persistentTileScope = CoroutineScope(Dispatchers.Main + SupervisorJob())
        @Volatile private var isSyncing = false

        private fun showToast(appContext: android.content.Context, message: String, length: Int = Toast.LENGTH_SHORT) {
            Handler(Looper.getMainLooper()).post {
                try {
                    Toast.makeText(appContext, message, length).show()
                } catch (e: Exception) {
                    Log.w(TAG, "Failed to show toast: ${e.message}")
                }
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        // Do NOT cancel persistentTileScope here: SystemUI unbinds within milliseconds of onClick(),
        // so background disk I/O and cover rendering must be allowed to complete.
    }

    override fun onStartListening() {
        super.onStartListening()
        if (!isSyncing) {
            updateTileUi()
        }
        // Watchdog: If Auto-Sync is enabled in preferences but the background service was killed
        // (e.g. by Onyx Clear RAM or task cleaner), pulling down the shade immediately revives it.
        try {
            val syncPrefs = SyncPreferences(applicationContext)
            val controller = AutoSyncControllerFactory.create(applicationContext)
            if (syncPrefs.isAppEnabled && syncPrefs.isAutoSyncEnabled && !controller.isRunning) {
                Log.i(TAG, "Quick Settings Watchdog: Auto-Sync is enabled but service is stopped. Reviving...")
                controller.start()
            }
        } catch (e: Exception) {
            Log.w(TAG, "Quick Settings Watchdog error: ${e.message}")
        }
    }

    @Suppress("StartActivityAndCollapseDeprecated", "DEPRECATION")
    override fun onClick() {
        super.onClick()
        Log.i(TAG, "Quick Settings Tile clicked. isSyncing=$isSyncing")

        val localized = AppLocalization.localizedContext(applicationContext)
        val syncPrefs = SyncPreferences(applicationContext)
        if (!syncPrefs.isAppEnabled) {
            applyTileState(
                state = Tile.STATE_INACTIVE,
                label = localized.getString(R.string.qs_tile_off_label),
                subtitle = localized.getString(R.string.qs_tile_off_subtitle)
            )
            showToast(applicationContext, localized.getString(R.string.toast_sync_app_off), Toast.LENGTH_LONG)
            openAppAndCollapse()
            return
        }

        // Ensure background service is running if auto-sync is enabled
        try {
            val controller = AutoSyncControllerFactory.create(applicationContext)
            if (syncPrefs.isAutoSyncEnabled && !controller.isRunning) {
                controller.start()
            }
        } catch (_: Exception) {}

        if (isSyncing) return

        isSyncing = true
        applyTileState(
            state = Tile.STATE_ACTIVE,
            label = localized.getString(R.string.qs_tile_syncing_label),
            subtitle = localized.getString(R.string.qs_tile_syncing_subtitle)
        )

        // Launch invisible SyncTrampolineActivity to collapse shade & pause NeoReader
        // so NeoReader flushes its active book to SQLite before reading!
        val trampolineIntent = Intent(this, SyncTrampolineActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }

        val launchedTrampoline = launchActivityAndCollapse(trampolineIntent, requestCode = 0)

        val tileRef = WeakReference(this)
        val appContext = applicationContext

        if (!launchedTrampoline) {
            // Direct fallback in persistent scope if trampoline launch fails
            persistentTileScope.launch {
                try {
                    val pipeline = ScreensaverPipeline(appContext)
                    val result = pipeline.executeHeadlessSync(
                        triggerSource = "Quick Settings Tile",
                        skipIfAlreadyInSync = false
                    )

                    Log.i(TAG, "Headless sync finished with result: ${result::class.simpleName}")

                    val tileService = tileRef.get()
                    when (result) {
                        is HeadlessSyncResult.Synced -> {
                            AutoSyncControllerFactory.create(appContext).updateLastProcessedUuid(
                                uuid = result.book.uuid,
                                progressSignature = result.progressSignature
                            )
                            tileService?.applyTileState(
                                state = Tile.STATE_ACTIVE,
                                label = localized.getString(R.string.qs_tile_synced_label),
                                subtitle = result.book.title
                            )
                            showToast(appContext, localized.getString(R.string.toast_sync_updated, result.book.title))
                        }
                        is HeadlessSyncResult.UnchangedUuid -> {
                            tileService?.applyTileState(
                                state = Tile.STATE_ACTIVE,
                                label = localized.getString(R.string.qs_tile_in_sync_label),
                                subtitle = result.book.title
                            )
                            showToast(appContext, localized.getString(R.string.toast_sync_up_to_date, result.book.title))
                        }
                        is HeadlessSyncResult.PermissionMissing -> {
                            tileService?.applyTileState(
                                state = Tile.STATE_INACTIVE,
                                label = localized.getString(R.string.qs_tile_perm_label),
                                subtitle = localized.getString(R.string.qs_tile_perm_subtitle)
                            )
                            showToast(appContext, localized.getString(R.string.toast_sync_permission_required), Toast.LENGTH_LONG)
                            tileService?.openAppAndCollapse()
                        }
                        is HeadlessSyncResult.NoActiveBook -> {
                            tileService?.applyTileState(
                                state = Tile.STATE_INACTIVE,
                                label = localized.getString(R.string.qs_tile_no_book_label),
                                subtitle = localized.getString(R.string.qs_tile_no_book_subtitle)
                            )
                            showToast(appContext, localized.getString(R.string.toast_sync_no_active_book), Toast.LENGTH_LONG)
                            tileService?.openAppAndCollapse()
                        }
                        is HeadlessSyncResult.AppDisabled -> {
                            tileService?.applyTileState(
                                state = Tile.STATE_INACTIVE,
                                label = localized.getString(R.string.qs_tile_off_label),
                                subtitle = localized.getString(R.string.qs_tile_off_subtitle)
                            )
                            showToast(appContext, localized.getString(R.string.toast_sync_app_off), Toast.LENGTH_LONG)
                        }
                        is HeadlessSyncResult.Failure -> {
                            tileService?.applyTileState(
                                state = Tile.STATE_INACTIVE,
                                label = localized.getString(R.string.qs_tile_failed_label),
                                subtitle = result.reason
                            )
                            if (result.isNotOwnerError) {
                                showToast(appContext, localized.getString(R.string.toast_sync_overwrite_blocked), Toast.LENGTH_LONG)
                                tileService?.openAppAndCollapse()
                            } else {
                                showToast(appContext, localized.getString(R.string.toast_sync_failed, result.reason), Toast.LENGTH_LONG)
                            }
                        }
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "Unexpected error during tile sync", e)
                    showToast(appContext, localized.getString(R.string.toast_sync_error, e.message.orEmpty()), Toast.LENGTH_LONG)
                } finally {
                    isSyncing = false
                    delay(2000.milliseconds)
                    tileRef.get()?.updateTileUi()
                }
            }
        } else {
            // Trampoline runs in its own Activity; clear the debounce guard after a short cooldown.
            persistentTileScope.launch {
                delay(2000.milliseconds)
                isSyncing = false
                tileRef.get()?.updateTileUi()
            }
        }
    }

    private fun applyTileState(state: Int, label: String, subtitle: String?) {
        try {
            val tile = qsTile ?: return
            tile.state = state
            tile.label = label
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && subtitle != null) {
                tile.subtitle = subtitle
            }
            tile.icon = Icon.createWithResource(this, R.drawable.ic_qs_sync_cover)
            tile.updateTile()
        } catch (e: Exception) {
            Log.w(TAG, "Failed to update tile state: ${e.message}")
        }
    }

    private fun updateTileUi() {
        val tile = qsTile ?: return
        val appContext = applicationContext
        val tileRef = WeakReference(this)

        if (isSyncing) {
            val localized = AppLocalization.localizedContext(appContext)
            tile.icon = Icon.createWithResource(appContext, R.drawable.ic_qs_sync_cover)
            tile.state = Tile.STATE_ACTIVE
            tile.label = localized.getString(R.string.qs_tile_syncing_label)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                tile.subtitle = localized.getString(R.string.qs_tile_syncing_subtitle)
            }
            try {
                tile.updateTile()
            } catch (_: Exception) {}
            return
        }

        persistentTileScope.launch {
            val snapshot = withContext(Dispatchers.IO) {
                val syncPrefs = SyncPreferences(appContext)
                val appEnabled = syncPrefs.isAppEnabled
                if (!appEnabled) {
                    Triple(false, false, null as String?)
                } else {
                    val history = syncPrefs.loadSyncHistory()
                    val fileExists = ScreensaverWriter(appContext).inspectExistingScreensaverFile().exists
                    Triple(true, fileExists, history.lastSyncedBookTitle)
                }
            }
            val currentTile = tileRef.get()?.qsTile ?: return@launch
            if (isSyncing) return@launch
            val localized = AppLocalization.localizedContext(appContext)
            currentTile.icon = Icon.createWithResource(appContext, R.drawable.ic_qs_sync_cover)
            val (appEnabled, fileExists, lastTitle) = snapshot
            if (!appEnabled) {
                currentTile.state = Tile.STATE_INACTIVE
                currentTile.label = localized.getString(R.string.qs_tile_off_label)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    currentTile.subtitle = localized.getString(R.string.qs_tile_off_subtitle)
                }
            } else {
                currentTile.state = if (fileExists) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
                currentTile.label = localized.getString(R.string.qs_tile_label)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    currentTile.subtitle = lastTitle
                        ?: localized.getString(R.string.qs_tile_tap_to_update)
                }
            }
            try {
                currentTile.updateTile()
            } catch (_: Exception) {}
        }
    }

    @Suppress("StartActivityAndCollapseDeprecated", "DEPRECATION")
    private fun launchActivityAndCollapse(
        intent: Intent,
        requestCode: Int,
        fallbackToStartActivity: Boolean = false
    ): Boolean {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                val pendingIntent = PendingIntent.getActivity(
                    this,
                    requestCode,
                    intent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                startActivityAndCollapse(pendingIntent)
            } else {
                startActivityAndCollapse(intent)
            }
            true
        } catch (e: Exception) {
            Log.w(TAG, "Failed to launch activity via startActivityAndCollapse: ${e.message}")
            if (fallbackToStartActivity) {
                try {
                    startActivity(intent)
                    true
                } catch (_: Exception) {
                    false
                }
            } else {
                false
            }
        }
    }

    private fun openAppAndCollapse() {
        val intent = Intent(this, MainActivity::class.java).apply {
            putExtra(EXTRA_FROM_QS_TILE, true)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        launchActivityAndCollapse(intent, requestCode = 1, fallbackToStartActivity = true)
    }
}
