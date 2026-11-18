package com.booxcover.app.service

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.util.Log
import android.widget.Toast
import com.booxcover.app.R
import com.booxcover.app.localization.AppLocalization
import com.booxcover.app.pipeline.HeadlessSyncResult
import com.booxcover.app.pipeline.ScreensaverPipeline
import com.booxcover.app.writer.OnyxScreensaverNotifier
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.milliseconds

/**
 * Invisible, transient Activity launched by [QuickSyncTileService].
 *
 * CRITICAL PURPOSE ON ONYX BOOX DEVICES:
 * NeoReader holds its active book metadata in memory and ONLY commits 'lastAccess' to the Onyx
 * ContentProvider when its Activity pauses (onPause).
 * By launching this transient transparent Activity, Android's ActivityManager immediately pauses
 * NeoReader, guaranteeing that NeoReader commits the currently viewed book to SQLite.
 * This ensures that QuickSyncTileService captures the user's active reading material on the VERY FIRST tap!
 */
class SyncTrampolineActivity : Activity() {

    companion object {
        private const val TAG = "SyncTrampoline"
        const val EXTRA_SHOW_TOAST = "extra_show_toast"
        const val EXTRA_TRIGGER_SOURCE = "extra_trigger_source"
        const val EXTRA_FLUSH_ONLY = "extra_flush_only"
    }

    private val activityScope = CoroutineScope(Dispatchers.Main + SupervisorJob())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val isFlushOnly = intent.getBooleanExtra(EXTRA_FLUSH_ONLY, false)
        val showToast = intent.getBooleanExtra(EXTRA_SHOW_TOAST, true)
        val isNaviBallLaunch = intent.action == Intent.ACTION_MAIN && intent.getStringExtra(EXTRA_TRIGGER_SOURCE) == null
        val triggerSource = intent.getStringExtra(EXTRA_TRIGGER_SOURCE)
            ?: if (isNaviBallLaunch) "NaviBall" else "Quick Settings Tile"

        if (isFlushOnly) {
            Log.d(TAG, "SyncTrampolineActivity launched for FLUSH_ONLY (pausing NeoReader)")
            activityScope.launch {
                // Wait 250ms for NeoReader's onPause() -> onDocumentDeactivated (31ms) SQLite write to finish
                delay(250.milliseconds)
                finish()
            }
            return
        }

        activityScope.launch {
            try {
                // Wait 450ms for NeoReader's onPause() SQLite write transaction to commit.
                // On ARM Cortex-A53 (Boox Go Color 7), NeoReader takes 274ms - 350ms to finish
                // writing the active book record to SQLite in Activity.onPause().
                delay(450.milliseconds)

                val pipeline = ScreensaverPipeline(applicationContext)
                val result = pipeline.executeHeadlessSync(
                    triggerSource = triggerSource,
                    skipIfAlreadyInSync = false
                )

                Log.i(TAG, "Trampoline sync completed with result: ${result::class.simpleName}")

                if (showToast) {
                    val localized = AppLocalization.localizedContext(applicationContext)
                    when (result) {
                        is HeadlessSyncResult.Synced -> {
                            AutoSyncControllerFactory.create(applicationContext).updateLastProcessedUuid(result.book.uuid)
                            OnyxScreensaverNotifier.notifyScreensaverUpdated(applicationContext, result.filePath)
                            Toast.makeText(
                                applicationContext,
                                localized.getString(R.string.toast_sync_updated, result.book.title),
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                        is HeadlessSyncResult.UnchangedUuid -> {
                            Toast.makeText(
                                applicationContext,
                                localized.getString(R.string.toast_sync_up_to_date, result.book.title),
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                        is HeadlessSyncResult.PermissionMissing -> {
                            Toast.makeText(
                                applicationContext,
                                localized.getString(R.string.toast_sync_permission_required),
                                Toast.LENGTH_LONG
                            ).show()
                        }
                        is HeadlessSyncResult.NoActiveBook -> {
                            Toast.makeText(
                                applicationContext,
                                localized.getString(R.string.toast_sync_no_active_book),
                                Toast.LENGTH_LONG
                            ).show()
                        }
                        is HeadlessSyncResult.AppDisabled -> {
                            Toast.makeText(
                                applicationContext,
                                localized.getString(R.string.toast_sync_app_off),
                                Toast.LENGTH_LONG
                            ).show()
                        }
                        is HeadlessSyncResult.Failure -> {
                            if (result.isNotOwnerError) {
                                Toast.makeText(
                                    applicationContext,
                                    localized.getString(R.string.toast_sync_overwrite_blocked_app),
                                    Toast.LENGTH_LONG
                                ).show()
                            } else {
                                Toast.makeText(
                                    applicationContext,
                                    localized.getString(R.string.toast_sync_failed, result.reason),
                                    Toast.LENGTH_LONG
                                ).show()
                            }
                        }
                    }
                } else if (result is HeadlessSyncResult.Synced) {
                    AutoSyncControllerFactory.create(applicationContext).updateLastProcessedUuid(result.book.uuid)
                    OnyxScreensaverNotifier.notifyScreensaverUpdated(applicationContext, result.filePath)
                }
            } catch (e: Exception) {
                Log.e(TAG, "Error in trampoline sync: ${e.message}", e)
            } finally {
                finish()
                @Suppress("DEPRECATION")
                overridePendingTransition(0, 0)
            }
        }
    }
}
