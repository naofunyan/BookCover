package com.booxcover.app.service

import android.app.Activity
import android.os.Bundle
import android.util.Log
import android.widget.Toast
import com.booxcover.app.pipeline.ScreensaverPipeline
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
        const val EXTRA_TRIGGER_SOURCE = "extra_trigger_source"
    }

    private val activityScope = CoroutineScope(Dispatchers.Main + SupervisorJob())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val triggerSource = intent.getStringExtra(EXTRA_TRIGGER_SOURCE) ?: "Quick Settings Tile"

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

                val (toastMsg, toastLength) = AutoSyncRuntime.resolveHeadlessSyncFeedback(
                    appContext = applicationContext,
                    result = result
                )
                Toast.makeText(applicationContext, toastMsg, toastLength).show()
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
