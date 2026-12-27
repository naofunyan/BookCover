package com.naofunyan.bookcover.service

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
import com.naofunyan.bookcover.MainActivity
import com.naofunyan.bookcover.R
import com.naofunyan.bookcover.localization.AppLocalization
import com.naofunyan.bookcover.pipeline.HeadlessSyncResult
import com.naofunyan.bookcover.pipeline.ScreensaverPipeline
import com.naofunyan.bookcover.preferences.SyncPreferences
import com.naofunyan.bookcover.writer.ScreensaverWriter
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
        internal val clickRateLimiter = ExternalSyncRateLimiter(minIntervalMs = 2_000L)

        internal fun notifyTrampolineSyncFinished() {
            isSyncing = false
        }

        internal fun isSyncingForTest(): Boolean = isSyncing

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

    override fun onClick() {
        super.onClick()
        Log.i(TAG, "Quick Settings Tile clicked. isSyncing=$isSyncing")

        val appContext = applicationContext
        val localized = AppLocalization.localizedContext(appContext)
        val syncPrefs = SyncPreferences(appContext)
        if (!syncPrefs.isAppEnabled) {
            applyTileState(
                state = Tile.STATE_INACTIVE,
                label = localized.getString(R.string.qs_tile_off_label),
                subtitle = localized.getString(R.string.qs_tile_off_subtitle)
            )
            showToast(appContext, localized.getString(R.string.toast_sync_app_off), Toast.LENGTH_LONG)
            openAppAndCollapse()
            return
        }

        // Ensure background service is running if auto-sync is enabled
        try {
            val controller = AutoSyncControllerFactory.create(appContext)
            if (syncPrefs.isAutoSyncEnabled && !controller.isRunning) {
                controller.start()
            }
        } catch (_: Exception) {}

        if (isSyncing || !clickRateLimiter.tryAcquire()) return

        if (syncPrefs.isPrivacyModeEnabled) {
            applyTileState(
                state = Tile.STATE_INACTIVE,
                label = localized.getString(R.string.qs_tile_label),
                subtitle = localized.getString(R.string.qs_privacy_tile_on_subtitle)
            )
            showToast(appContext, localized.getString(R.string.toast_privacy_mode_on), Toast.LENGTH_SHORT)
            return
        }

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
                    val (toastMsg, toastLength) = AutoSyncRuntime.resolveHeadlessSyncFeedback(
                        appContext = appContext,
                        result = result,
                        notOwnerResId = R.string.toast_sync_overwrite_blocked
                    )
                    when (result) {
                        is HeadlessSyncResult.Synced -> {
                            tileService?.applyTileState(
                                state = Tile.STATE_ACTIVE,
                                label = localized.getString(R.string.qs_tile_synced_label),
                                subtitle = result.book.title
                            )
                        }
                        is HeadlessSyncResult.PrivacyActive -> {
                            tileService?.applyTileState(
                                state = Tile.STATE_INACTIVE,
                                label = localized.getString(R.string.qs_tile_label),
                                subtitle = localized.getString(R.string.qs_privacy_tile_on_subtitle)
                            )
                        }
                        is HeadlessSyncResult.ExcludedKeepPrevious -> {
                            tileService?.updateTileUi()
                        }
                        is HeadlessSyncResult.UnchangedUuid -> {
                            tileService?.applyTileState(
                                state = Tile.STATE_ACTIVE,
                                label = localized.getString(R.string.qs_tile_in_sync_label),
                                subtitle = result.book.title
                            )
                        }
                        is HeadlessSyncResult.PermissionMissing -> {
                            tileService?.applyTileState(
                                state = Tile.STATE_INACTIVE,
                                label = localized.getString(R.string.qs_tile_perm_label),
                                subtitle = localized.getString(R.string.qs_tile_perm_subtitle)
                            )
                            tileService?.openAppAndCollapse()
                        }
                        is HeadlessSyncResult.NoActiveBook -> {
                            tileService?.applyTileState(
                                state = Tile.STATE_INACTIVE,
                                label = localized.getString(R.string.qs_tile_no_book_label),
                                subtitle = localized.getString(R.string.qs_tile_no_book_subtitle)
                            )
                            tileService?.openAppAndCollapse()
                        }
                        is HeadlessSyncResult.AppDisabled -> {
                            tileService?.applyTileState(
                                state = Tile.STATE_INACTIVE,
                                label = localized.getString(R.string.qs_tile_off_label),
                                subtitle = localized.getString(R.string.qs_tile_off_subtitle)
                            )
                        }
                        is HeadlessSyncResult.Failure -> {
                            tileService?.applyTileState(
                                state = Tile.STATE_INACTIVE,
                                label = localized.getString(R.string.qs_tile_failed_label),
                                subtitle = result.reason
                            )
                            if (result.isNotOwnerError) {
                                tileService?.openAppAndCollapse()
                            }
                        }
                    }
                    showToast(appContext, toastMsg, toastLength)
                } catch (e: Exception) {
                    Log.e(TAG, "Unexpected error during tile sync: ${e.javaClass.simpleName}")
                    Log.d(TAG, "Tile sync error detail: ${e.message}", e)
                    showToast(appContext, localized.getString(R.string.toast_sync_error, e.message.orEmpty()), Toast.LENGTH_LONG)
                } finally {
                    isSyncing = false
                    ExternalSyncStateSignal.notifyChanged(isPrivacySyncing = false)
                    delay(2000.milliseconds)
                    tileRef.get()?.updateTileUi()
                }
            }
        } else {
            // Trampoline clears isSyncing immediately upon completion; keep a safety fallback reset.
            persistentTileScope.launch {
                delay(6000.milliseconds)
                if (isSyncing) {
                    isSyncing = false
                    tileRef.get()?.updateTileUi()
                }
            }
        }
    }

    private fun applyTileState(state: Int, label: String, subtitle: String?) {
        try {
            val tile = qsTile ?: return
            tile.state = state
            tile.label = label
            if (subtitle != null) {
                tile.subtitle = subtitle
            }
            tile.icon = Icon.createWithResource(this, R.drawable.ic_qs_sync_cover)
            tile.updateTile()
        } catch (e: Exception) {
            Log.w(TAG, "Failed to update tile state: ${e.message}")
        }
    }

    private fun updateTileUi() {
        if (qsTile == null) return
        val appContext = applicationContext
        val tileRef = WeakReference(this)

        if (isSyncing) {
            val localized = AppLocalization.localizedContext(appContext)
            applyTileState(
                state = Tile.STATE_ACTIVE,
                label = localized.getString(R.string.qs_tile_syncing_label),
                subtitle = localized.getString(R.string.qs_tile_syncing_subtitle)
            )
            return
        }

        persistentTileScope.launch {
            val snapshot = withContext(Dispatchers.IO) {
                val syncPrefs = SyncPreferences(appContext)
                val appEnabled = syncPrefs.isAppEnabled
                val privacyEnabled = syncPrefs.isPrivacyModeEnabled
                when {
                    !appEnabled -> Triple(false, false, null as String?) to false
                    privacyEnabled -> Triple(true, true, null as String?) to true
                    else -> {
                        val history = syncPrefs.loadSyncHistory()
                        val fileExists = ScreensaverWriter(appContext).inspectExistingScreensaverFile().exists
                        Triple(true, fileExists, history.lastSyncedBookTitle) to false
                    }
                }
            }
            val currentTile = tileRef.get()?.qsTile ?: return@launch
            if (isSyncing) return@launch
            val localized = AppLocalization.localizedContext(appContext)
            currentTile.icon = Icon.createWithResource(appContext, R.drawable.ic_qs_sync_cover)
            val (stateTriple, privacyEnabled) = snapshot
            val (appEnabled, fileExists, lastTitle) = stateTriple
            when {
                !appEnabled -> {
                    currentTile.state = Tile.STATE_INACTIVE
                    currentTile.label = localized.getString(R.string.qs_tile_off_label)
                    currentTile.subtitle = localized.getString(R.string.qs_tile_off_subtitle)
                }
                privacyEnabled -> {
                    currentTile.state = Tile.STATE_INACTIVE
                    currentTile.label = localized.getString(R.string.qs_tile_label)
                    currentTile.subtitle = localized.getString(R.string.qs_privacy_tile_on_subtitle)
                }
                else -> {
                    currentTile.state = if (fileExists) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
                    currentTile.label = localized.getString(R.string.qs_tile_label)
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
