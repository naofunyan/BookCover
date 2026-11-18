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
import kotlin.time.Duration.Companion.milliseconds

/**
 * Quick Settings Tile for the Onyx Boox Control Center.
 * Provides instantaneous 1-tap screensaver updates with zero background presence,
 * completely immune to Boox App Freezing.
 */
class QuickSyncTileService : TileService() {

    companion object {
        private const val TAG = "QuickSyncTile"
        const val EXTRA_HIGHLIGHT_CARD = "extra_highlight_card"
        const val CARD_PERMISSIONS = "permissions"
        const val CARD_ACTIVE_BOOK = "active_book"
        const val CARD_OUTPUT = "output"

        // Persistent scope that survives SystemUI unbinding/service destruction
        private val persistentTileScope = CoroutineScope(Dispatchers.Main + SupervisorJob())
        @Volatile private var isSyncing = false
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
            showToast(localized.getString(R.string.toast_sync_app_off), Toast.LENGTH_LONG)
            openAppAndCollapse(CARD_OUTPUT)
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

        var launchedTrampoline = false
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                val pendingIntent = PendingIntent.getActivity(
                    this,
                    0,
                    trampolineIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                startActivityAndCollapse(pendingIntent)
                launchedTrampoline = true
            } else {
                startActivityAndCollapse(trampolineIntent)
                launchedTrampoline = true
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to launch trampoline via startActivityAndCollapse: ${e.message}")
        }

        if (!launchedTrampoline) {
            // Direct fallback in persistent scope if trampoline launch fails
            persistentTileScope.launch {
                try {
                    val pipeline = ScreensaverPipeline(applicationContext)
                    val result = pipeline.executeHeadlessSync(
                        triggerSource = "Quick Settings Tile",
                        skipIfAlreadyInSync = false
                    )

                    Log.i(TAG, "Headless sync finished with result: ${result::class.simpleName}")

                    when (result) {
                        is HeadlessSyncResult.Synced -> {
                            AutoSyncControllerFactory.create(applicationContext).updateLastProcessedUuid(result.book.uuid)
                            applyTileState(
                                state = Tile.STATE_ACTIVE,
                                label = localized.getString(R.string.qs_tile_synced_label),
                                subtitle = result.book.title
                            )
                            showToast(localized.getString(R.string.toast_sync_updated, result.book.title))
                        }
                        is HeadlessSyncResult.UnchangedUuid -> {
                            applyTileState(
                                state = Tile.STATE_ACTIVE,
                                label = localized.getString(R.string.qs_tile_in_sync_label),
                                subtitle = result.book.title
                            )
                            showToast(localized.getString(R.string.toast_sync_up_to_date, result.book.title))
                        }
                        is HeadlessSyncResult.PermissionMissing -> {
                            applyTileState(
                                state = Tile.STATE_INACTIVE,
                                label = localized.getString(R.string.qs_tile_perm_label),
                                subtitle = localized.getString(R.string.qs_tile_perm_subtitle)
                            )
                            showToast(localized.getString(R.string.toast_sync_permission_required), Toast.LENGTH_LONG)
                            openAppAndCollapse(CARD_PERMISSIONS)
                        }
                        is HeadlessSyncResult.NoActiveBook -> {
                            applyTileState(
                                state = Tile.STATE_INACTIVE,
                                label = localized.getString(R.string.qs_tile_no_book_label),
                                subtitle = localized.getString(R.string.qs_tile_no_book_subtitle)
                            )
                            showToast(localized.getString(R.string.toast_sync_no_active_book), Toast.LENGTH_LONG)
                            openAppAndCollapse(CARD_ACTIVE_BOOK)
                        }
                        is HeadlessSyncResult.AppDisabled -> {
                            applyTileState(
                                state = Tile.STATE_INACTIVE,
                                label = localized.getString(R.string.qs_tile_off_label),
                                subtitle = localized.getString(R.string.qs_tile_off_subtitle)
                            )
                            showToast(localized.getString(R.string.toast_sync_app_off), Toast.LENGTH_LONG)
                        }
                        is HeadlessSyncResult.Failure -> {
                            applyTileState(
                                state = Tile.STATE_INACTIVE,
                                label = localized.getString(R.string.qs_tile_failed_label),
                                subtitle = result.reason
                            )
                            if (result.isNotOwnerError) {
                                showToast(localized.getString(R.string.toast_sync_overwrite_blocked), Toast.LENGTH_LONG)
                                openAppAndCollapse(CARD_OUTPUT)
                            } else {
                                showToast(localized.getString(R.string.toast_sync_failed, result.reason), Toast.LENGTH_LONG)
                            }
                        }
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "Unexpected error during tile sync", e)
                    showToast(localized.getString(R.string.toast_sync_error, e.message.orEmpty()), Toast.LENGTH_LONG)
                }
            }
        }

        // Reset tile UI to normal after 3.5 seconds
        persistentTileScope.launch {
            delay(3500.milliseconds)
            isSyncing = false
            updateTileUi()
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
        val localized = AppLocalization.localizedContext(this)

        tile.icon = Icon.createWithResource(this, R.drawable.ic_qs_sync_cover)

        if (isSyncing) {
            tile.state = Tile.STATE_ACTIVE
            tile.label = localized.getString(R.string.qs_tile_syncing_label)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                tile.subtitle = localized.getString(R.string.qs_tile_syncing_subtitle)
            }
        } else {
            val syncPrefs = SyncPreferences(this)
            if (!syncPrefs.isAppEnabled) {
                tile.state = Tile.STATE_INACTIVE
                tile.label = localized.getString(R.string.qs_tile_off_label)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    tile.subtitle = localized.getString(R.string.qs_tile_off_subtitle)
                }
            } else {
                val history = syncPrefs.loadSyncHistory()
                val writer = ScreensaverWriter(this)
                val fileStatus = writer.inspectExistingScreensaverFile()

                tile.state = if (fileStatus.exists) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
                tile.label = localized.getString(R.string.qs_tile_label)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    tile.subtitle = history.lastSyncedBookTitle
                        ?: localized.getString(R.string.qs_tile_tap_to_update)
                }
            }
        }

        try {
            tile.updateTile()
        } catch (_: Exception) {}
    }

    private fun showToast(message: String, length: Int = Toast.LENGTH_SHORT) {
        Handler(Looper.getMainLooper()).post {
            try {
                Toast.makeText(applicationContext, message, length).show()
            } catch (e: Exception) {
                Log.w(TAG, "Failed to show toast: ${e.message}")
            }
        }
    }

    @Suppress("StartActivityAndCollapseDeprecated", "DEPRECATION")
    private fun openAppAndCollapse(highlightCard: String) {
        val intent = Intent(this, MainActivity::class.java).apply {
            putExtra(EXTRA_HIGHLIGHT_CARD, highlightCard)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                val pendingIntent = PendingIntent.getActivity(
                    this,
                    0,
                    intent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                startActivityAndCollapse(pendingIntent)
            } else {
                startActivityAndCollapse(intent)
            }
        } catch (_: Exception) {
            try {
                startActivity(intent)
            } catch (_: Exception) {}
        }
    }
}
