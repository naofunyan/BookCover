package com.naofunyan.bookcover.service

import android.app.Activity
import android.os.Bundle
import android.util.Log
import android.widget.Toast
import com.naofunyan.bookcover.pipeline.ScreensaverPipeline
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean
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
        private const val DEFAULT_TRIGGER_SOURCE = "Quick Settings Tile"
        private val ALLOWED_TRIGGER_SOURCES = setOf(DEFAULT_TRIGGER_SOURCE, "NaviBall")

        private val syncInFlight = AtomicBoolean(false)
        internal val syncRateLimiter = ExternalSyncRateLimiter(minIntervalMs = 2_000L)

        internal fun sanitizeTriggerSource(raw: String?): String {
            return if (raw != null && raw in ALLOWED_TRIGGER_SOURCES) raw else DEFAULT_TRIGGER_SOURCE
        }
    }

    private val activityScope = CoroutineScope(Dispatchers.Main + SupervisorJob())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val rawTrigger = runCatching { intent?.getStringExtra(EXTRA_TRIGGER_SOURCE) }.getOrNull()
        val triggerSource = sanitizeTriggerSource(rawTrigger)

        if (!syncInFlight.compareAndSet(false, true)) {
            Log.d(TAG, "Ignoring concurrent trampoline sync trigger")
            finishQuietly()
            return
        }
        if (!syncRateLimiter.tryAcquire()) {
            syncInFlight.set(false)
            Log.d(TAG, "Rate-limiting rapid trampoline sync trigger")
            finishQuietly()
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

                val (toastMsg, toastLength) = AutoSyncRuntime.resolveHeadlessSyncFeedback(
                    appContext = applicationContext,
                    result = result
                )
                Toast.makeText(applicationContext, toastMsg, toastLength).show()
            } catch (e: Exception) {
                Log.e(TAG, "Error in trampoline sync: ${e.javaClass.simpleName}")
                Log.d(TAG, "Trampoline sync error detail: ${e.message}", e)
            } finally {
                syncInFlight.set(false)
                finishQuietly()
            }
        }
    }

    private fun finishQuietly() {
        finish()
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
    }
}
