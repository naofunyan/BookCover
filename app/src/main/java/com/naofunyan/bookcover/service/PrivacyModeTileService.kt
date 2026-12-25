package com.naofunyan.bookcover.service

import android.app.PendingIntent
import android.content.Context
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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.lang.ref.WeakReference

/**
 * Optional Privacy Mode Quick Settings Tile for the Onyx Boox Control Center.
 * Flips Privacy Mode directly over any reader app without opening BookCover:
 * - ON: writes the safe standby cover immediately on a persistent IO scope (fail-closed rollback on error).
 * - OFF: launches SyncTrampolineActivity so NeoReader flushes its active book to SQLite before restore.
 */
class PrivacyModeTileService : TileService() {

    companion object {
        private const val TAG = "PrivacyModeTile"
        const val TRIGGER_SOURCE = "Privacy Mode Tile"

        private val persistentTileScope = CoroutineScope(Dispatchers.Main + SupervisorJob())
        internal val clickRateLimiter = ExternalSyncRateLimiter(minIntervalMs = 1_000L)

        private fun showToast(appContext: Context, message: String, length: Int = Toast.LENGTH_SHORT) {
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
        // Do NOT cancel persistentTileScope: SystemUI unbinds shortly after onClick().
    }

    override fun onStartListening() {
        super.onStartListening()
        updateTileUi()
        try {
            val syncPrefs = SyncPreferences(applicationContext)
            val controller = AutoSyncControllerFactory.create(applicationContext)
            if (syncPrefs.isAppEnabled && syncPrefs.isAutoSyncEnabled && !controller.isRunning) {
                Log.i(TAG, "Privacy Tile Watchdog: Auto-Sync is enabled but service is stopped. Reviving...")
                controller.start()
            }
        } catch (e: Exception) {
            Log.w(TAG, "Privacy Tile Watchdog error: ${e.message}")
        }
    }

    override fun onClick() {
        super.onClick()
        val appContext = applicationContext
        val localized = AppLocalization.localizedContext(appContext)
        val syncPrefs = SyncPreferences(appContext)

        if (!syncPrefs.isAppEnabled) {
            applyTileState(
                state = Tile.STATE_INACTIVE,
                label = localized.getString(R.string.qs_privacy_tile_label),
                subtitle = localized.getString(R.string.qs_tile_off_subtitle)
            )
            showToast(appContext, localized.getString(R.string.toast_sync_app_off), Toast.LENGTH_LONG)
            openAppAndCollapse()
            return
        }

        try {
            val controller = AutoSyncControllerFactory.create(appContext)
            if (syncPrefs.isAutoSyncEnabled && !controller.isRunning) {
                controller.start()
            }
        } catch (_: Exception) {}

        if (!clickRateLimiter.tryAcquire()) return

        val nextEnabled = !syncPrefs.isPrivacyModeEnabled
        syncPrefs.isPrivacyModeEnabled = nextEnabled
        ExternalSyncStateSignal.notifyChanged(isPrivacySyncing = true)

        applyTileState(
            state = if (nextEnabled) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE,
            label = localized.getString(R.string.qs_privacy_tile_label),
            subtitle = localized.getString(
                if (nextEnabled) R.string.qs_privacy_tile_on_subtitle else R.string.qs_privacy_tile_off_subtitle
            )
        )
        BooxOptimizationLauncher.requestTileListeningStateRefresh(appContext)

        val tileRef = WeakReference(this)
        if (nextEnabled) {
            persistentTileScope.launch {
                try {
                    val result = ScreensaverPipeline(appContext).executeHeadlessSync(
                        triggerSource = TRIGGER_SOURCE,
                        skipIfAlreadyInSync = false
                    )
                    val tileService = tileRef.get()
                    when (result) {
                        is HeadlessSyncResult.PrivacyActive -> {
                            AutoSyncControllerFactory.create(appContext).updateLastProcessedUuid(
                                uuid = ScreensaverPipeline.PRIVACY_MODE_SYNC_UUID,
                                progressSignature = null
                            )
                            showToast(appContext, localized.getString(R.string.toast_privacy_mode_on), Toast.LENGTH_SHORT)
                        }
                        is HeadlessSyncResult.Failure,
                        is HeadlessSyncResult.PermissionMissing,
                        is HeadlessSyncResult.AppDisabled -> {
                            // Fail-closed rollback: never falsely claim standby is hidden.
                            syncPrefs.isPrivacyModeEnabled = false
                            tileService?.applyTileState(
                                state = Tile.STATE_INACTIVE,
                                label = localized.getString(R.string.qs_privacy_tile_label),
                                subtitle = localized.getString(R.string.qs_privacy_tile_off_subtitle)
                            )
                            BooxOptimizationLauncher.requestTileListeningStateRefresh(appContext)
                            val (toastMsg, toastLength) = AutoSyncRuntime.resolveHeadlessSyncFeedback(
                                appContext = appContext,
                                result = result,
                                notOwnerResId = R.string.toast_sync_overwrite_blocked
                            )
                            showToast(appContext, toastMsg, toastLength)
                            if (result is HeadlessSyncResult.PermissionMissing ||
                                (result is HeadlessSyncResult.Failure && result.isNotOwnerError)
                            ) {
                                tileService?.openAppAndCollapse()
                            }
                        }
                        is HeadlessSyncResult.Synced,
                        is HeadlessSyncResult.ExcludedKeepPrevious,
                        is HeadlessSyncResult.UnchangedUuid,
                        is HeadlessSyncResult.NoActiveBook -> {
                            tileService?.updateTileUi()
                        }
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "Unexpected error enabling privacy mode: ${e.javaClass.simpleName}")
                    Log.d(TAG, "Privacy tile enable error detail: ${e.message}", e)
                    syncPrefs.isPrivacyModeEnabled = false
                    tileRef.get()?.applyTileState(
                        state = Tile.STATE_INACTIVE,
                        label = localized.getString(R.string.qs_privacy_tile_label),
                        subtitle = localized.getString(R.string.qs_privacy_tile_off_subtitle)
                    )
                    BooxOptimizationLauncher.requestTileListeningStateRefresh(appContext)
                    showToast(
                        appContext,
                        localized.getString(R.string.toast_sync_error, e.message.orEmpty()),
                        Toast.LENGTH_LONG
                    )
                } finally {
                    ExternalSyncStateSignal.notifyChanged(isPrivacySyncing = false)
                }
            }
        } else {
            val trampolineIntent = Intent(this, SyncTrampolineActivity::class.java).apply {
                putExtra(SyncTrampolineActivity.EXTRA_TRIGGER_SOURCE, TRIGGER_SOURCE)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
            val launchedTrampoline = launchActivityAndCollapse(trampolineIntent, requestCode = 2)
            if (!launchedTrampoline) {
                persistentTileScope.launch {
                    try {
                        val result = ScreensaverPipeline(appContext).executeHeadlessSync(
                            triggerSource = TRIGGER_SOURCE,
                            skipIfAlreadyInSync = false
                        )
                        val (toastMsg, toastLength) = if (result is HeadlessSyncResult.NoActiveBook) {
                            localized.getString(R.string.toast_privacy_mode_off_waiting) to Toast.LENGTH_SHORT
                        } else {
                            AutoSyncRuntime.resolveHeadlessSyncFeedback(
                                appContext = appContext,
                                result = result,
                                notOwnerResId = R.string.toast_sync_overwrite_blocked
                            )
                        }
                        showToast(appContext, toastMsg, toastLength)
                    } catch (e: Exception) {
                        Log.e(TAG, "Unexpected error disabling privacy mode: ${e.javaClass.simpleName}")
                        showToast(
                            appContext,
                            localized.getString(R.string.toast_sync_error, e.message.orEmpty()),
                            Toast.LENGTH_LONG
                        )
                    } finally {
                        ExternalSyncStateSignal.notifyChanged(isPrivacySyncing = false)
                        BooxOptimizationLauncher.requestTileListeningStateRefresh(appContext)
                        tileRef.get()?.updateTileUi()
                    }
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
            tile.icon = Icon.createWithResource(this, R.drawable.ic_qs_privacy_mode)
            tile.updateTile()
        } catch (e: Exception) {
            Log.w(TAG, "Failed to update privacy tile state: ${e.message}")
        }
    }

    private fun updateTileUi() {
        if (qsTile == null) return
        val appContext = applicationContext
        val tileRef = WeakReference(this)
        persistentTileScope.launch {
            val (appEnabled, privacyEnabled) = withContext(Dispatchers.IO) {
                val syncPrefs = SyncPreferences(appContext)
                syncPrefs.isAppEnabled to syncPrefs.isPrivacyModeEnabled
            }
            val currentTile = tileRef.get()?.qsTile ?: return@launch
            val localized = AppLocalization.localizedContext(appContext)
            currentTile.icon = Icon.createWithResource(appContext, R.drawable.ic_qs_privacy_mode)
            currentTile.label = localized.getString(R.string.qs_privacy_tile_label)
            when {
                !appEnabled -> {
                    currentTile.state = Tile.STATE_INACTIVE
                    currentTile.subtitle = localized.getString(R.string.qs_tile_off_subtitle)
                }
                privacyEnabled -> {
                    currentTile.state = Tile.STATE_ACTIVE
                    currentTile.subtitle = localized.getString(R.string.qs_privacy_tile_on_subtitle)
                }
                else -> {
                    currentTile.state = Tile.STATE_INACTIVE
                    currentTile.subtitle = localized.getString(R.string.qs_privacy_tile_off_subtitle)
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
            putExtra(QuickSyncTileService.EXTRA_FROM_QS_TILE, true)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        launchActivityAndCollapse(intent, requestCode = 3, fallbackToStartActivity = true)
    }
}
