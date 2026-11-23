package com.booxcover.app.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.database.ContentObserver
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import com.booxcover.app.data.BookQueryResult
import com.booxcover.app.data.NeoReaderRepository
import com.booxcover.app.pipeline.HeadlessSyncResult
import com.booxcover.app.pipeline.ScreensaverPipeline
import com.booxcover.app.preferences.SyncPreferences
import com.booxcover.app.telemetry.BatterySessionMonitor
import com.booxcover.app.writer.ScreensaverWriter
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
    private const val SLEEP_EVENT_COALESCE_MS = 1500L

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
        ContentTriggerSyncJobService.lastProcessedUuid = uuid
        ContentTriggerSyncJobService.lastProcessedProgressSignature = progressSignature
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
        val mainHandler = Handler(Looper.getMainLooper())

        try {
            val statsUri = NeoReaderRepository.STATS_URI_STRING.toUri()
            val obs = object : ContentObserver(mainHandler) {
                override fun onChange(selfChange: Boolean, uri: Uri?) {
                    super.onChange(selfChange, uri)
                    Log.d(TAG, "OnyxStatisticsModel onChange fired ($uri)")
                    debouncedTrigger?.trigger()
                    scheduleFollowUps(appContext, longArrayOf(650L, 1400L), "Auto-Sync (Play Live Stats Follow-up)")
                }
            }
            appContext.contentResolver.registerContentObserver(statsUri, true, obs)
            statsObserver = obs
        } catch (e: Exception) {
            Log.w(TAG, "Failed to register OnyxStatisticsModel ContentObserver: ${e.message}")
        }

        try {
            val metadataUri = NeoReaderRepository.METADATA_URI_STRING.toUri()
            val obs = object : ContentObserver(mainHandler) {
                override fun onChange(selfChange: Boolean, uri: Uri?) {
                    super.onChange(selfChange, uri)
                    Log.d(TAG, "Metadata onChange fired ($uri)")
                    debouncedTrigger?.trigger()
                    scheduleFollowUps(appContext, longArrayOf(650L, 1400L), "Auto-Sync (Play Live Metadata Follow-up)")
                }
            }
            appContext.contentResolver.registerContentObserver(metadataUri, true, obs)
            metadataObserver = obs
        } catch (e: Exception) {
            Log.w(TAG, "Failed to register Metadata ContentObserver: ${e.message}")
        }
    }

    private fun registerEventReceiverLocked(appContext: Context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                when (intent?.action) {
                    "com.onyx.kreader.action.UPDATE_TAB_DATA",
                    "com.onyx.kreader.action.DOCUMENT_ACTIVATED",
                    "com.onyx.kreader.action.DOCUMENT_CHANGED",
                    "com.onyx.kreader.action.DOCUMENT_SAVED",
                    "com.onyx.kreader.action.FORWARD_INTENT_TO_SERVICE_RESULT" -> {
                        Log.d(TAG, "NeoReader broadcast received (${intent.action})")
                        val isScreenInteractive =
                            appContext.getSystemService(PowerManager::class.java)?.isInteractive ?: true
                        if (!isScreenInteractive && intent.action == "com.onyx.kreader.action.DOCUMENT_SAVED") {
                            // Screen is already turning off: hold goAsync() and skip 150ms debounce to finish cleanly
                            val pendingResult = goAsync()
                            observerScope.launch {
                                try {
                                    val didSync = evaluateAndSync(
                                        context = appContext,
                                        triggerSource = "Auto-Sync (Play Screen Off Save)",
                                        allowProgressRefreshOnSameBook = true
                                    )
                                    maybeBroadcastDreamRefresh(appContext, didSync)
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
                    Intent.ACTION_SCREEN_OFF, "com.onyx.intent.action.ACTION_BEFORE_GOING_TO_SLEEP" -> {
                        val nowElapsed = SystemClock.elapsedRealtime()
                        if (nowElapsed - lastSleepTriggerElapsedMs < SLEEP_EVENT_COALESCE_MS) {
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
                                maybeBroadcastDreamRefresh(appContext, didSync)
                            } catch (e: Exception) {
                                Log.w(TAG, "Play screen-off sync failed: ${e.message}")
                            } finally {
                                try {
                                    pendingResult?.finish()
                                } catch (_: Exception) {}
                            }
                        }
                    }
                    Intent.ACTION_SCREEN_ON, Intent.ACTION_USER_PRESENT -> {
                        observerScope.launch {
                            BatterySessionMonitor.syncPowerState(appContext)
                        }
                        debouncedTrigger?.trigger()
                    }
                    Intent.ACTION_POWER_DISCONNECTED -> {
                        observerScope.launch {
                            BatterySessionMonitor.syncPowerState(appContext, explicitPlugged = false)
                        }
                    }
                    Intent.ACTION_POWER_CONNECTED -> {
                        observerScope.launch {
                            BatterySessionMonitor.syncPowerState(appContext, explicitPlugged = true)
                        }
                    }
                }
            }
        }

        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction("com.onyx.intent.action.ACTION_BEFORE_GOING_TO_SLEEP")
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
            addAction(Intent.ACTION_POWER_DISCONNECTED)
            addAction(Intent.ACTION_POWER_CONNECTED)
            addAction("com.onyx.kreader.action.UPDATE_TAB_DATA")
            addAction("com.onyx.kreader.action.DOCUMENT_ACTIVATED")
            addAction("com.onyx.kreader.action.DOCUMENT_CHANGED")
            addAction("com.onyx.kreader.action.DOCUMENT_SAVED")
            addAction("com.onyx.kreader.action.FORWARD_INTENT_TO_SERVICE_RESULT")
        }

        try {
            ContextCompat.registerReceiver(
                appContext,
                receiver,
                filter,
                ContextCompat.RECEIVER_EXPORTED
            )
            eventReceiver = receiver
        } catch (e: Exception) {
            Log.w(TAG, "Failed to register Play event receiver: ${e.message}")
        }
    }

    private suspend fun maybeBroadcastDreamRefresh(appContext: Context, didSync: Boolean) {
        val latestSyncTs = SyncPreferences(appContext).loadSyncHistory().lastSyncedTimestampMillis
        if (didSync || (latestSyncTs > 0L && latestSyncTs != lastDreamRefreshedSyncTimestamp)) {
            lastDreamRefreshedSyncTimestamp = latestSyncTs
            delay(150.milliseconds)
            appContext.sendBroadcast(Intent("onyx_dream_refresh"))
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

            val bookResult = neoReaderRepository.queryActiveBook()
            val book = (bookResult as? BookQueryResult.Success)?.book ?: return@withLock false

            val history = syncPrefs.loadSyncHistory()
            val effectiveLastUuid = lastProcessedUuid
                ?: ContentTriggerSyncJobService.lastProcessedUuid
                ?: history.lastSyncedBookUuid
            val effectiveLastProgressSig = lastProcessedProgressSignature
                ?: ContentTriggerSyncJobService.lastProcessedProgressSignature
                ?: history.lastSyncedProgressSignature

            val config = syncPrefs.loadConfig()
            val progressSigForBook = if (config.showProgressOverlay) {
                ScreensaverPipeline.computeProgressSignature(book.readingProgress, config)
            } else {
                null
            }
            val effectiveCurrentSig = if (allowProgressRefreshOnSameBook) progressSigForBook else null

            val fileStatus = screensaverWriter.inspectExistingScreensaverFile()
            val shouldProcess = AutoSyncDeduplicator.shouldProcessBook(
                currentUuid = book.uuid,
                lastProcessedUuid = effectiveLastUuid,
                targetFileExists = fileStatus.exists && fileStatus.fileSizeBytes > 0L,
                currentProgressSignature = effectiveCurrentSig,
                lastProcessedProgressSignature = effectiveLastProgressSig
            )

            Log.d(
                TAG,
                "evaluateAndSync($triggerSource): book='${book.title}', uuid=${book.uuid}, shouldProcess=$shouldProcess"
            )

            if (!shouldProcess) {
                updateProcessedState(book.uuid, effectiveCurrentSig ?: effectiveLastProgressSig)
                return@withLock false
            }

            when (
                val result = syncPipeline.executeHeadlessSync(
                    neoReaderRepository = neoReaderRepository,
                    triggerSource = triggerSource,
                    skipIfAlreadyInSync = false,
                    lastProcessedUuid = effectiveLastUuid,
                    targetBook = book
                )
            ) {
                is HeadlessSyncResult.Synced -> {
                    Log.i(TAG, "$triggerSource synced screensaver: ${result.book.title}")
                    updateProcessedState(result.book.uuid, result.progressSignature ?: progressSigForBook)
                    true
                }
                is HeadlessSyncResult.UnchangedUuid -> {
                    updateProcessedState(result.book.uuid, progressSigForBook)
                    false
                }
                is HeadlessSyncResult.Failure -> {
                    Log.w(TAG, "$triggerSource sync failure: ${result.reason}")
                    false
                }
                is HeadlessSyncResult.PermissionMissing -> {
                    Log.w(TAG, "$triggerSource permission missing: ${result.summary}")
                    false
                }
                is HeadlessSyncResult.NoActiveBook, HeadlessSyncResult.AppDisabled -> false
            }
        }
    }
}
