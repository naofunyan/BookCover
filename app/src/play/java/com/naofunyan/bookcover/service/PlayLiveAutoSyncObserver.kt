package com.naofunyan.bookcover.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.database.ContentObserver
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import androidx.core.content.ContextCompat
import com.naofunyan.bookcover.data.NeoReaderRepository
import com.naofunyan.bookcover.pipeline.ScreensaverPipeline
import com.naofunyan.bookcover.preferences.SyncPreferences
import com.naofunyan.bookcover.telemetry.BatterySessionMonitor
import com.naofunyan.bookcover.writer.ScreensaverWriter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.time.Duration.Companion.milliseconds

/**
 * Play-compliant in-process hot-path observer paired with [ContentTriggerSyncJobService].
 *
 * Uses NO Foreground Service, NO persistent notification, and NO extra permissions.
 * While the Play app process is alive in RAM (e.g., on Boox OS where Cached Apps Freezer is
 * disabled), this directly observes NeoReader's ContentProviders and standby/book broadcasts so
 * book switches still sync immediately even when Onyx's aggressive Thermal HAL latches
 * `THERMAL_STATUS_SEVERE` (level 3) and pauses OS `JobScheduler` jobs.
 *
 * [ContentTriggerSyncJobService] remains armed as the process-independent backup whenever Android
 * reclaims the cached process and thermal throttling clears.
 */
object PlayLiveAutoSyncObserver {

    private const val TAG = "PlayLiveAutoSync"

    private val observerScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val syncMutex = Mutex()
    private val lock = Any()

    @Volatile
    var isActive: Boolean = false
        private set

    @Volatile
    var lastProcessedUuid: String? = null

    @Volatile
    var lastProcessedProgressSignature: String? = null

    private var statsObserver: ContentObserver? = null
    private var metadataObserver: ContentObserver? = null
    private var eventReceiver: BroadcastReceiver? = null
    private var debouncedTrigger: DebouncedSyncTrigger? = null
    private var followUpJob: Job? = null
    private var lastSleepTriggerElapsedMs: Long = 0L
    @Volatile
    private var lastDreamRefreshedSyncTimestamp: Long = 0L

    fun updateProcessedState(uuid: String, progressSignature: String?) {
        lastProcessedUuid = uuid
        lastProcessedProgressSignature = progressSignature
    }

    fun ensureRunning(context: Context, triggerImmediateCheck: Boolean = false) {
        val appContext = context.applicationContext
        val prefs = SyncPreferences(appContext)
        if (!prefs.isAppEnabled || !prefs.isAutoSyncEnabled) {
            stop(appContext)
            return
        }

        val newlyStarted: Boolean
        synchronized(lock) {
            if (isActive) {
                newlyStarted = false
            } else {
                val history = prefs.loadSyncHistory()
                if (lastProcessedUuid == null) {
                    lastProcessedUuid = history.lastSyncedBookUuid
                }
                if (lastProcessedProgressSignature == null) {
                    lastProcessedProgressSignature = history.lastSyncedProgressSignature
                }
                if (lastDreamRefreshedSyncTimestamp == 0L) {
                    lastDreamRefreshedSyncTimestamp = history.lastSyncedTimestampMillis
                }

                debouncedTrigger = DebouncedSyncTrigger(
                    scope = observerScope,
                    debounceMs = 150L
                ) {
                    evaluateAndSync(
                        context = appContext,
                        triggerSource = "Auto-Sync (Play Live Observer)"
                    )
                }

                registerContentObserversLocked(appContext)
                registerEventReceiverLocked(appContext)
                isActive = true
                newlyStarted = true
                Log.i(TAG, "Play in-process live auto-sync observer started.")
            }
        }

        if (newlyStarted || triggerImmediateCheck) {
            debouncedTrigger?.trigger()
        }
    }

    fun stop(context: Context) {
        val appContext = context.applicationContext
        synchronized(lock) {
            if (!isActive && statsObserver == null && metadataObserver == null && eventReceiver == null) {
                return
            }
            statsObserver?.let { obs ->
                try {
                    appContext.contentResolver.unregisterContentObserver(obs)
                } catch (_: Exception) {}
            }
            statsObserver = null

            metadataObserver?.let { obs ->
                try {
                    appContext.contentResolver.unregisterContentObserver(obs)
                } catch (_: Exception) {}
            }
            metadataObserver = null

            eventReceiver?.let { receiver ->
                try {
                    appContext.unregisterReceiver(receiver)
                } catch (_: Exception) {}
            }
            eventReceiver = null

            debouncedTrigger?.cancel()
            debouncedTrigger = null
            followUpJob?.cancel()
            followUpJob = null
            isActive = false
            Log.i(TAG, "Play in-process live auto-sync observer stopped.")
        }
    }

    private fun scheduleFollowUps(appContext: Context, delaysMs: LongArray, triggerSource: String) {
        synchronized(lock) {
            if (!isActive) return
            followUpJob?.cancel()
            followUpJob = observerScope.launch {
                var elapsed = 0L
                for (targetDelay in delaysMs) {
                    val waitMs = (targetDelay - elapsed).coerceAtLeast(0L)
                    if (waitMs > 0L) {
                        delay(waitMs.milliseconds)
                    }
                    elapsed = targetDelay
                    evaluateAndSync(context = appContext, triggerSource = triggerSource)
                }
            }
        }
    }

    private fun registerContentObserversLocked(appContext: Context) {
        val (statsObs, metaObs) = AutoSyncRuntime.registerNeoReaderObservers(
            context = appContext,
            tag = TAG,
            onStatsChanged = { uri ->
                Log.d(TAG, "OnyxStatisticsModel onChange fired ($uri)")
                debouncedTrigger?.trigger()
                scheduleFollowUps(appContext, longArrayOf(650L, 1400L), "Auto-Sync (Play Live Stats Follow-up)")
            },
            onMetadataChanged = { uri ->
                Log.d(TAG, "Metadata onChange fired ($uri)")
                debouncedTrigger?.trigger()
                scheduleFollowUps(appContext, longArrayOf(650L, 1400L), "Auto-Sync (Play Live Metadata Follow-up)")
            }
        )
        statsObserver = statsObs
        metadataObserver = metaObs
    }

    private fun registerEventReceiverLocked(appContext: Context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                val action = intent?.action
                when {
                    AutoSyncRuntime.isNeoReaderBookAction(action) -> {
                        Log.d(TAG, "NeoReader broadcast received ($action)")
                        val isScreenInteractive =
                            appContext.getSystemService(PowerManager::class.java)?.isInteractive ?: true
                        if (!isScreenInteractive && action == AutoSyncRuntime.ACTION_DOCUMENT_SAVED) {
                            // Screen is already turning off: hold goAsync() and skip 150ms debounce to finish cleanly
                            val pendingResult = goAsync()
                            observerScope.launch {
                                try {
                                    val didSync = evaluateAndSync(
                                        context = appContext,
                                        triggerSource = "Auto-Sync (Play Screen Off Save)",
                                        allowProgressRefreshOnSameBook = true
                                    )
                                    lastDreamRefreshedSyncTimestamp = AutoSyncRuntime.maybeBroadcastDreamRefresh(
                                        context = appContext,
                                        didSync = didSync,
                                        lastDreamRefreshedSyncTimestamp = lastDreamRefreshedSyncTimestamp
                                    )
                                } catch (e: Exception) {
                                    Log.w(TAG, "Play screen-off save sync failed: ${e.message}")
                                } finally {
                                    try {
                                        pendingResult?.finish()
                                    } catch (_: Exception) {}
                                }
                            }
                        } else {
                            debouncedTrigger?.trigger()
                            // NeoReader often commits its SQLite open-event 300-1000ms after UPDATE_TAB_DATA;
                            // staged follow-ups ensure cover.png is written BEFORE the user presses Power.
                            scheduleFollowUps(
                                appContext,
                                longArrayOf(650L, 1400L),
                                "Auto-Sync (Play Broadcast Follow-up)"
                            )
                        }
                    }
                    AutoSyncRuntime.isSleepAction(action) -> {
                        val nowElapsed = SystemClock.elapsedRealtime()
                        if (nowElapsed - lastSleepTriggerElapsedMs < AutoSyncRuntime.SLEEP_EVENT_COALESCE_MS) {
                            return
                        }
                        lastSleepTriggerElapsedMs = nowElapsed
                        val pendingResult = goAsync()
                        observerScope.launch {
                            try {
                                val didSync = evaluateAndSync(
                                    context = appContext,
                                    triggerSource = "Auto-Sync (Play Screen Off)",
                                    allowProgressRefreshOnSameBook = true
                                )
                                lastDreamRefreshedSyncTimestamp = AutoSyncRuntime.maybeBroadcastDreamRefresh(
                                    context = appContext,
                                    didSync = didSync,
                                    lastDreamRefreshedSyncTimestamp = lastDreamRefreshedSyncTimestamp
                                )
                            } catch (e: Exception) {
                                Log.w(TAG, "Play screen-off sync failed: ${e.message}")
                            } finally {
                                try {
                                    pendingResult?.finish()
                                } catch (_: Exception) {}
                            }
                        }
                    }
                    action == Intent.ACTION_SCREEN_ON || action == Intent.ACTION_USER_PRESENT -> {
                        observerScope.launch {
                            BatterySessionMonitor.syncPowerState(appContext)
                        }
                        debouncedTrigger?.trigger()
                    }
                    action == Intent.ACTION_POWER_DISCONNECTED -> {
                        observerScope.launch {
                            BatterySessionMonitor.syncPowerState(appContext, explicitPlugged = false)
                        }
                    }
                    action == Intent.ACTION_POWER_CONNECTED -> {
                        observerScope.launch {
                            BatterySessionMonitor.syncPowerState(appContext, explicitPlugged = true)
                        }
                    }
                }
            }
        }

        try {
            ContextCompat.registerReceiver(
                appContext,
                receiver,
                AutoSyncRuntime.buildAutoSyncEventIntentFilter(),
                ContextCompat.RECEIVER_EXPORTED
            )
            eventReceiver = receiver
        } catch (e: Exception) {
            Log.w(TAG, "Failed to register Play event receiver: ${e.message}")
        }
    }

    /**
     * Shared synchronized sync entry point used by both [PlayLiveAutoSyncObserver] and
     * [ContentTriggerSyncJobService] so concurrent triggers never race or double-write `cover.png`.
     * Returns `true` when `cover.png` was actually updated.
     */
    suspend fun evaluateAndSync(
        context: Context,
        triggerSource: String,
        allowProgressRefreshOnSameBook: Boolean = false
    ): Boolean {
        val appContext = context.applicationContext
        return syncMutex.withLock {
            val syncPrefs = SyncPreferences(appContext)
            if (!syncPrefs.isAppEnabled || !syncPrefs.isAutoSyncEnabled) {
                return@withLock false
            }

            val neoReaderRepository = NeoReaderRepository(appContext)
            val screensaverWriter = ScreensaverWriter(appContext)
            val syncPipeline = ScreensaverPipeline(
                context = appContext,
                syncPreferences = syncPrefs,
                screensaverWriter = screensaverWriter
            )

            AutoSyncRuntime.evaluateAndSyncLocked(
                tag = TAG,
                syncPrefs = syncPrefs,
                neoReaderRepository = neoReaderRepository,
                screensaverWriter = screensaverWriter,
                syncPipeline = syncPipeline,
                triggerSource = triggerSource,
                allowProgressRefreshOnSameBook = allowProgressRefreshOnSameBook,
                lastProcessedUuid = lastProcessedUuid,
                lastProcessedProgressSignature = lastProcessedProgressSignature,
                onProcessedStateUpdated = ::updateProcessedState,
                updateProcessedStateOnSkip = true
            )
        }
    }
}
