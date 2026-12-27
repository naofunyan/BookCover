package com.naofunyan.bookcover.service

import android.app.Activity
import android.os.Bundle
import android.util.Log
import android.widget.Toast
import com.naofunyan.bookcover.R
import com.naofunyan.bookcover.data.ActiveBookResolver
import com.naofunyan.bookcover.data.KoReaderSource
import com.naofunyan.bookcover.data.LibreraSource
import com.naofunyan.bookcover.data.ReaderSourceIds
import com.naofunyan.bookcover.data.ReadestSource
import com.naofunyan.bookcover.localization.AppLocalization
import com.naofunyan.bookcover.pipeline.HeadlessSyncResult
import com.naofunyan.bookcover.pipeline.ScreensaverPipeline
import com.naofunyan.bookcover.preferences.SyncPreferences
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
        const val TRIGGER_PRIVACY_MODE_TILE = PrivacyModeTileService.TRIGGER_SOURCE
        private val ALLOWED_TRIGGER_SOURCES = setOf(DEFAULT_TRIGGER_SOURCE, "NaviBall", TRIGGER_PRIVACY_MODE_TILE)

        private val syncInFlight = AtomicBoolean(false)
        internal val syncRateLimiter = ExternalSyncRateLimiter(minIntervalMs = 2_000L)

        internal fun sanitizeTriggerSource(raw: String?): String {
            return if (raw != null && raw in ALLOWED_TRIGGER_SOURCES) raw else DEFAULT_TRIGGER_SOURCE
        }

        internal fun resolvePreSyncDelayMs(
            syncPreferences: SyncPreferences,
            nowMillis: Long = System.currentTimeMillis()
        ): Long {
            if (!syncPreferences.isAppEnabled || syncPreferences.isPrivacyModeEnabled) {
                return 0L
            }
            val observed = syncPreferences.loadObservedForegroundReader()
            if (observed != null &&
                (nowMillis - observed.timestampMillis) in 0L..ActiveBookResolver.DEFAULT_OBSERVED_FOREGROUND_RECENCY_WINDOW_MS
            ) {
                if (observed.packageName in ReadestSource.PACKAGE_NAMES) {
                    return 0L
                }
                if (observed.packageName in KoReaderSource.PACKAGE_NAMES ||
                    observed.packageName in LibreraSource.PACKAGE_NAMES
                ) {
                    return 250L
                }
            }
            if (!syncPreferences.isReaderSourceEnabled(ReaderSourceIds.NEOREADER)) {
                return if (syncPreferences.isReaderSourceEnabled(ReaderSourceIds.KOREADER) ||
                    syncPreferences.isReaderSourceEnabled(ReaderSourceIds.LIBRERA)
                ) {
                    250L
                } else {
                    0L
                }
            }
            return 450L
        }
    }

    private val activityScope = CoroutineScope(Dispatchers.Main + SupervisorJob())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val rawTrigger = runCatching { intent?.getStringExtra(EXTRA_TRIGGER_SOURCE) }.getOrNull()
        val triggerSource = sanitizeTriggerSource(rawTrigger)

        if (!syncInFlight.compareAndSet(false, true)) {
            Log.d(TAG, "Ignoring concurrent trampoline sync trigger")
            QuickSyncTileService.notifyTrampolineSyncFinished()
            ExternalSyncStateSignal.notifyChanged(isPrivacySyncing = false)
            finishQuietly()
            return
        }
        if (triggerSource != TRIGGER_PRIVACY_MODE_TILE && !syncRateLimiter.tryAcquire()) {
            syncInFlight.set(false)
            Log.d(TAG, "Rate-limiting rapid trampoline sync trigger")
            QuickSyncTileService.notifyTrampolineSyncFinished()
            ExternalSyncStateSignal.notifyChanged(isPrivacySyncing = false)
            finishQuietly()
            return
        }

        activityScope.launch {
            try {
                // NeoReader flushes active book metadata to SQLite in Activity.onPause() (~274ms-350ms),
                // while Readest does not flush on pause and needs no artificial wait.
                val preDelayMs = resolvePreSyncDelayMs(SyncPreferences(applicationContext))
                if (preDelayMs > 0L) {
                    delay(preDelayMs.milliseconds)
                }

                val pipeline = ScreensaverPipeline(applicationContext)
                val result = pipeline.executeHeadlessSync(
                    triggerSource = triggerSource,
                    skipIfAlreadyInSync = false
                )

                Log.i(TAG, "Trampoline sync completed with result: ${result::class.simpleName}")
                QuickSyncTileService.notifyTrampolineSyncFinished()
                BooxOptimizationLauncher.requestTileListeningStateRefresh(applicationContext)

                val (toastMsg, toastLength) = if (triggerSource == TRIGGER_PRIVACY_MODE_TILE &&
                    result is HeadlessSyncResult.NoActiveBook
                ) {
                    val localized = AppLocalization.localizedContext(applicationContext)
                    localized.getString(R.string.toast_privacy_mode_off_waiting) to Toast.LENGTH_SHORT
                } else {
                    AutoSyncRuntime.resolveHeadlessSyncFeedback(
                        appContext = applicationContext,
                        result = result
                    )
                }
                Toast.makeText(applicationContext, toastMsg, toastLength).show()
            } catch (e: Exception) {
                Log.e(TAG, "Error in trampoline sync: ${e.javaClass.simpleName}")
                Log.d(TAG, "Trampoline sync error detail: ${e.message}", e)
            } finally {
                syncInFlight.set(false)
                QuickSyncTileService.notifyTrampolineSyncFinished()
                BooxOptimizationLauncher.requestTileListeningStateRefresh(applicationContext)
                ExternalSyncStateSignal.notifyChanged(isPrivacySyncing = false)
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
