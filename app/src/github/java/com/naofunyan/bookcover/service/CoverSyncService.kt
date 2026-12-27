package com.naofunyan.bookcover.service

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.database.ContentObserver
import android.os.Build
import android.os.Environment
import android.os.FileObserver
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.naofunyan.bookcover.MainActivity
import com.naofunyan.bookcover.R
import com.naofunyan.bookcover.data.ActiveBook
import com.naofunyan.bookcover.data.BookQueryResult
import com.naofunyan.bookcover.data.KoReaderPatchManager
import com.naofunyan.bookcover.data.NeoReaderRepository
import com.naofunyan.bookcover.data.ReaderSource
import com.naofunyan.bookcover.data.ReaderSourceIds
import com.naofunyan.bookcover.data.ReaderSourceRegistry
import com.naofunyan.bookcover.localization.AppLocalization
import com.naofunyan.bookcover.pipeline.ScreensaverPipeline
import com.naofunyan.bookcover.preferences.SyncPreferences
import com.naofunyan.bookcover.storage.DirectFileStorageAccessor
import com.naofunyan.bookcover.storage.StorageAccessorFactory
import com.naofunyan.bookcover.telemetry.BatterySessionMonitor
import com.naofunyan.bookcover.telemetry.CrashReporter
import com.naofunyan.bookcover.writer.OnyxScreensaverNotifier
import com.naofunyan.bookcover.writer.ScreensaverWriter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.atomic.AtomicLong
import kotlin.time.Duration.Companion.milliseconds

/**
 * User-opt-in Foreground Service hosting the debounced ContentObserver on the Onyx Metadata
 * database and the ACTION_SCREEN_OFF standby broadcast receiver.
 * Ships only in the 'github' / 'fdroid' flavor.
 */
class CoverSyncService : Service() {

    companion object {
        private const val TAG = "CoverSyncService"
        private const val EXTRA_FROM_BOOT = "extra_from_boot"
        private const val ACTION_SYNC_STATE = "com.naofunyan.bookcover.service.ACTION_SYNC_STATE"
        private const val ACTION_SYNC_CRASH_REPORTING = "com.naofunyan.bookcover.service.ACTION_SYNC_CRASH_REPORTING"
        const val ACTION_SYNC_READER_SOURCES = "com.naofunyan.bookcover.service.ACTION_SYNC_READER_SOURCES"
        private const val EXTRA_LAST_UUID = "extra_last_uuid"
        private const val EXTRA_LAST_PROGRESS_SIG = "extra_last_progress_sig"
        private const val EXTRA_CRASH_REPORTING_ENABLED = "extra_crash_reporting_enabled"
        const val NOTIFICATION_ID = 2001
        const val CHANNEL_ID = "bookcover_auto_sync"

        @Volatile
        var isServiceRunning: Boolean = false
            private set

        @Volatile
        var lastProcessedUuid: String? = null

        @Volatile
        var lastProcessedProgressSignature: String? = null

        fun start(context: Context) {
            val intent = Intent(context, CoverSyncService::class.java)
            ContextCompat.startForegroundService(context, intent)
        }

        fun startFromBoot(context: Context) {
            val intent = Intent(context, CoverSyncService::class.java).apply {
                putExtra(EXTRA_FROM_BOOT, true)
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun syncProcessedState(context: Context, uuid: String, progressSignature: String?) {
            val intent = Intent(context, CoverSyncService::class.java).apply {
                action = ACTION_SYNC_STATE
                putExtra(EXTRA_LAST_UUID, uuid)
                putExtra(EXTRA_LAST_PROGRESS_SIG, progressSignature)
            }
            try {
                context.startService(intent)
            } catch (e: Exception) {
                Log.d(TAG, "Skipped cross-process sync state push: ${e.message}")
            }
        }

        fun syncCrashReporting(context: Context, enabled: Boolean) {
            val intent = Intent(context, CoverSyncService::class.java).apply {
                action = ACTION_SYNC_CRASH_REPORTING
                putExtra(EXTRA_CRASH_REPORTING_ENABLED, enabled)
            }
            try {
                context.startService(intent)
            } catch (e: Exception) {
                Log.d(TAG, "Skipped cross-process crash reporting push: ${e.message}")
            }
        }

        fun syncReaderSources(context: Context) {
            val intent = Intent(context, CoverSyncService::class.java).apply {
                action = ACTION_SYNC_READER_SOURCES
            }
            try {
                context.startService(intent)
            } catch (e: Exception) {
                Log.d(TAG, "Skipped cross-process reader sources push: ${e.message}")
            }
        }

        fun stop(context: Context) {
            val intent = Intent(context, CoverSyncService::class.java)
            context.stopService(intent)
        }
    }

    private val serviceScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val syncMutex = Mutex()
    private data class SourceDynamicObservers(
        val watchedDirs: Set<String>,
        val observers: List<FileObserver>
    )

    private lateinit var syncPipeline: ScreensaverPipeline
    private lateinit var neoReaderRepository: NeoReaderRepository
    private lateinit var screensaverWriter: ScreensaverWriter
    private lateinit var debouncedTrigger: DebouncedSyncTrigger
    private lateinit var readingProgressDebouncer: DebouncedSyncTrigger
    private lateinit var appSwitchDebouncer: DebouncedSyncTrigger
    private lateinit var sleepObserverDebouncer: DebouncedSyncTrigger

    private var contentObserver: ContentObserver? = null
    private var statisticsObserver: ContentObserver? = null
    private var screenEventReceiver: BroadcastReceiver? = null
    private val fileObservers = mutableListOf<FileObserver>()
    private val activeBookObserversBySource = mutableMapOf<String, SourceDynamicObservers>()
    private val fileObserverLock = Any()
    private var seedObserversJob: kotlinx.coroutines.Job? = null
    private var lastSleepTriggerElapsedMs: Long = 0L
    private var lastSleepAction: String? = null
    private val lastDreamRefreshedSyncTimestamp = AtomicLong(0L)
    @Volatile
    private var lastNotificationKey: String? = null
    internal val broadcastRateLimiter = AutoSyncBroadcastRateLimiter()

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        isServiceRunning = true

        // Must be called immediately in onCreate() to satisfy Android 12/13 foreground service rules
        startForegroundNotification()

        syncPipeline = ScreensaverPipeline(applicationContext)
        neoReaderRepository = NeoReaderRepository(applicationContext)
        screensaverWriter = ScreensaverWriter(applicationContext)

        val history = SyncPreferences(this).loadSyncHistory()
        if (lastProcessedUuid == null) {
            lastProcessedUuid = history.lastSyncedBookUuid
        }
        if (lastProcessedProgressSignature == null) {
            lastProcessedProgressSignature = history.lastSyncedProgressSignature
        }
        lastDreamRefreshedSyncTimestamp.set(history.lastSyncedTimestampMillis)
        serviceScope.launch {
            BatterySessionMonitor.syncPowerState(applicationContext)
        }

        // 150ms rapid debounce so cover is written to disk right when user opens the book
        debouncedTrigger = DebouncedSyncTrigger(
            scope = serviceScope,
            debounceMs = 150L
        ) {
            evaluateAndSync(triggerSource = "Auto-Sync (ContentObserver)")
        }

        // Debounced live progress sync during active reading so cover.png is updated before sleep
        readingProgressDebouncer = DebouncedSyncTrigger(
            scope = serviceScope,
            debounceMs = AutoSyncRuntime.READING_PROGRESS_DEBOUNCE_MS
        ) {
            val config = SyncPreferences(this@CoverSyncService).loadConfig()
            if (config.privacyModeEnabled || !config.showProgressOverlay) {
                return@DebouncedSyncTrigger
            }
            evaluateAndSync(
                triggerSource = "Auto-Sync (Reading Progress)",
                allowProgressRefreshOnSameBook = true
            )
        }

        // Coalesces foreground app switches on Boox OS so switching to KOReader/Librera syncs while awake
        appSwitchDebouncer = DebouncedSyncTrigger(
            scope = serviceScope,
            debounceMs = AutoSyncRuntime.APP_SWITCH_DEBOUNCE_MS
        ) {
            if (isInSleepProgressWindow() || !hasEnabledThirdPartySource()) {
                return@DebouncedSyncTrigger
            }
            evaluateAndSync(
                triggerSource = "Auto-Sync (App Switch)",
                allowProgressRefreshOnSameBook = true
            )
        }

        // Coalesces rapid bursts of OnyxStatisticsModel/Metadata changes when entering sleep
        sleepObserverDebouncer = DebouncedSyncTrigger(
            scope = serviceScope,
            debounceMs = AutoSyncRuntime.SLEEP_OBSERVER_COALESCE_MS
        ) {
            if (!isInSleepProgressWindow()) {
                return@DebouncedSyncTrigger
            }
            launchSleepProgressSync(
                triggerSource = "Auto-Sync (Screen Off Observer)",
                withFollowUps = false
            )
        }

        registerContentObserver()
        reloadFileObservers()
        registerScreenEventReceiver()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_SYNC_STATE -> {
                intent.getStringExtra(EXTRA_LAST_UUID)?.takeIf { it.isNotBlank() }?.let {
                    lastProcessedUuid = it
                }
                if (intent.hasExtra(EXTRA_LAST_PROGRESS_SIG)) {
                    lastProcessedProgressSignature = intent.getStringExtra(EXTRA_LAST_PROGRESS_SIG)
                }
                updateNotificationContent(SyncPreferences(this).loadSyncHistory().lastSyncedBookTitle)
                return START_STICKY
            }
            ACTION_SYNC_CRASH_REPORTING -> {
                val enabled = intent.getBooleanExtra(
                    EXTRA_CRASH_REPORTING_ENABLED,
                    SyncPreferences(this).isCrashReportingEnabled
                )
                CrashReporter.syncEnabledState(applicationContext, enabled)
                return START_STICKY
            }
            ACTION_SYNC_READER_SOURCES -> {
                reloadFileObservers()
                debouncedTrigger.trigger()
                readingProgressDebouncer.trigger()
                return START_STICKY
            }
        }

        val prefs = SyncPreferences(this)
        if (!prefs.isAppEnabled) {
            Log.i(TAG, "BookCover is turned OFF; stopping CoverSyncService.")
            stopSelf()
            return START_NOT_STICKY
        }

        // Refresh notification from latest sync history
        val history = prefs.loadSyncHistory()
        updateNotificationContent(history.lastSyncedBookTitle)

        val isFromBoot = intent?.getBooleanExtra(EXTRA_FROM_BOOT, false) == true
        if (isFromBoot) {
            serviceScope.launch {
                var attempts = 0
                while (Environment.getExternalStorageState() != Environment.MEDIA_MOUNTED && attempts < 30) {
                    delay(500.milliseconds)
                    attempts++
                }
                // Immediately restore Onyx MMKV screensaver registration if cover.png already exists on disk
                val existing = screensaverWriter.inspectExistingScreensaverFile()
                if (existing.exists && existing.fileSizeBytes > 0L) {
                    OnyxScreensaverNotifier.notifyScreensaverUpdated(applicationContext, existing.absolutePath, register = true)
                }
                // Force a fresh render & write if NeoReader has an active book (existing cover.png stays registered otherwise)
                lastProcessedUuid = null
                lastProcessedProgressSignature = null
                evaluateAndSync(
                    triggerSource = "Auto-Sync (Boot)",
                    allowProgressRefreshOnSameBook = true
                )
                // Re-broadcast after 5s once com.onyx finishes post-boot initialization
                delay(5000.milliseconds)
                val updated = screensaverWriter.inspectExistingScreensaverFile()
                if (updated.exists && updated.fileSizeBytes > 0L) {
                    OnyxScreensaverNotifier.notifyScreensaverUpdated(applicationContext, updated.absolutePath, register = true)
                }
            }
        } else {
            // Evaluate immediately on start in case active book changed while stopped
            debouncedTrigger.trigger()
            readingProgressDebouncer.trigger()
        }
        return START_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        super.onTaskRemoved(rootIntent)
        // CoverSyncService runs in isolated :sync process with stopWithTask="false", so removing
        // the UI task from Recents does not stop this service. Revival is handled in onDestroy().
        Log.i(TAG, "onTaskRemoved: app task removed from Recents. AutoSync enabled = ${SyncPreferences(this).isAutoSyncEnabled}")
    }

    override fun onDestroy() {
        super.onDestroy()
        isServiceRunning = false

        statisticsObserver?.let { observer ->
            try {
                contentResolver.unregisterContentObserver(observer)
            } catch (_: Exception) {}
        }

        contentObserver?.let { observer ->
            try {
                contentResolver.unregisterContentObserver(observer)
            } catch (_: Exception) {}
        }

        screenEventReceiver?.let { receiver ->
            try {
                unregisterReceiver(receiver)
            } catch (_: Exception) {}
        }

        stopFileObservers()
        if (!SyncPreferences(this@CoverSyncService).isAppEnabled) {
            runCatching { SyncPreferences(this@CoverSyncService).clearObservedForegroundReader() }
        }

        debouncedTrigger.cancel()
        readingProgressDebouncer.cancel()
        appSwitchDebouncer.cancel()
        sleepObserverDebouncer.cancel()
        seedObserversJob?.cancel()
        followUpJob?.cancel()
        sleepSyncJob?.cancel()
        broadcastRateLimiter.reset()
        serviceScope.cancel()

        val prefs = SyncPreferences(this)
        val shouldStayRunning = prefs.isAppEnabled && prefs.isAutoSyncEnabled
        if (shouldStayRunning) {
            // Service was destroyed unexpectedly (e.g. killed by system or RAM manager)
            // while App & Auto-Sync are still enabled. Immediately schedule revival!
            Log.w(TAG, "CoverSyncService destroyed while Auto-Sync is enabled! Scheduling immediate revival...")
            scheduleRevivalIfNeeded()
        } else {
            // User turned off the app or intentionally disabled Auto-Sync, cleanly remove the notification
            try {
                val manager = getSystemService(NotificationManager::class.java)
                manager?.cancel(NOTIFICATION_ID)
                lastNotificationKey = null
            } catch (_: Exception) {}
        }
    }

    private fun scheduleRevivalIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            !BooxOptimizationLauncher.isIgnoringBatteryOptimizations(this)
        ) {
            Log.w(TAG, "Skipping revival alarm (ServiceDestroyed) on Android 12+ without battery whitelist to avoid FGS start crash")
            return
        }
        try {
            val restartIntent = Intent(applicationContext, CoverSyncService::class.java).apply {
                setPackage(packageName)
            }
            val pendingIntent = PendingIntent.getForegroundService(
                applicationContext,
                2002,
                restartIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val alarmManager = getSystemService(AlarmManager::class.java)
            alarmManager?.set(
                AlarmManager.ELAPSED_REALTIME_WAKEUP,
                SystemClock.elapsedRealtime() + 1000L,
                pendingIntent
            )
            Log.d(TAG, "Armed revival alarm (ServiceDestroyed) for 1000ms from now")
        } catch (e: Exception) {
            Log.w(TAG, "Failed to schedule revival alarm (ServiceDestroyed): ${e.message}")
        }
    }

    private var followUpJob: kotlinx.coroutines.Job? = null
    private var sleepSyncJob: kotlinx.coroutines.Job? = null

    private fun isInSleepProgressWindow(): Boolean {
        val isInteractive = getSystemService(PowerManager::class.java)?.isInteractive ?: true
        return AutoSyncRuntime.isInSleepProgressWindow(
            isScreenInteractive = isInteractive,
            nowElapsedMs = SystemClock.elapsedRealtime(),
            lastSleepTriggerElapsedMs = lastSleepTriggerElapsedMs
        )
    }

    private fun launchSleepProgressSync(
        triggerSource: String,
        withFollowUps: Boolean
    ) {
        val powerManager = getSystemService(PowerManager::class.java)
        val wakeLock = powerManager?.newWakeLock(
            PowerManager.PARTIAL_WAKE_LOCK,
            "BookCover:ScreenOffSync"
        )?.apply {
            setReferenceCounted(false)
            acquire(10000L) // 10s safety timeout
        }

        val sleepStartWallMs = System.currentTimeMillis()
        val launchedJob = serviceScope.launch {
            try {
                val didSync = if (withFollowUps) {
                    val followUpSynced = AutoSyncRuntime.runSleepProgressSync(
                        shouldRunFollowUps = {
                            val config = SyncPreferences(this@CoverSyncService).loadConfig()
                            !config.privacyModeEnabled &&
                                (config.showProgressOverlay || hasEnabledThirdPartySource())
                        },
                        isStillSleeping = { isInSleepProgressWindow() },
                        syncAttempt = {
                            evaluateAndSync(
                                triggerSource = triggerSource,
                                allowProgressRefreshOnSameBook = true
                            )
                        },
                        wasSyncedSinceSleepStart = {
                            SyncPreferences(this@CoverSyncService)
                                .loadSyncHistory()
                                .lastSyncedTimestampMillis >= sleepStartWallMs
                        },
                        followUpDelaysMs = AutoSyncRuntime.resolveSleepFollowUpDelays(
                            SyncPreferences(this@CoverSyncService)
                        )
                    )
                    if (followUpSynced) {
                        delay(350.milliseconds)
                        if (isInSleepProgressWindow()) {
                            sendBroadcast(Intent(AutoSyncRuntime.ACTION_ONYX_DREAM_REFRESH))
                        }
                    }
                    followUpSynced
                } else {
                    evaluateAndSync(
                        triggerSource = triggerSource,
                        allowProgressRefreshOnSameBook = true
                    )
                }
                AutoSyncRuntime.maybeBroadcastDreamRefresh(
                    context = this@CoverSyncService,
                    didSync = didSync,
                    lastDreamRefreshedSyncTimestamp = lastDreamRefreshedSyncTimestamp
                )
            } catch (ce: kotlinx.coroutines.CancellationException) {
                throw ce
            } catch (e: Exception) {
                Log.e(TAG, "Error in screen off sync ($triggerSource): ${e.javaClass.simpleName}")
                Log.d(TAG, "Screen off sync error detail ($triggerSource): ${e.message}", e)
            } finally {
                try {
                    if (wakeLock?.isHeld == true) {
                        wakeLock.release()
                        Log.d(TAG, "WakeLock released after Screen Off sync ($triggerSource)")
                    }
                } catch (_: Exception) {}
            }
        }
        if (withFollowUps) {
            sleepSyncJob = launchedJob
        }
    }

    private fun registerContentObserver() {
        val (statsObs, metaObs) = AutoSyncRuntime.registerNeoReaderObservers(
            context = this,
            tag = TAG,
            onStatsChanged = { uri ->
                Log.d(TAG, "OnyxStatisticsModel onChange fired ($uri)")
                if (isInSleepProgressWindow()) {
                    sleepObserverDebouncer.trigger()
                } else {
                    debouncedTrigger.trigger()
                    readingProgressDebouncer.trigger()
                    followUpJob?.cancel()
                    followUpJob = serviceScope.launch {
                        delay(1000.milliseconds)
                        evaluateAndSync(triggerSource = "Auto-Sync (Stats Follow-up)")
                    }
                }
            },
            onMetadataChanged = { uri ->
                Log.d(TAG, "Metadata ContentObserver onChange fired for $uri")
                if (isInSleepProgressWindow()) {
                    sleepObserverDebouncer.trigger()
                } else {
                    debouncedTrigger.trigger()
                    readingProgressDebouncer.trigger()
                    // Secondary follow-up check in case OpenRequest fired first and
                    // OpenWithOptionsRequest (insertReaderOptions + saveMetadata) commits ~800ms later
                    followUpJob?.cancel()
                    followUpJob = serviceScope.launch {
                        delay(1200.milliseconds)
                        evaluateAndSync(triggerSource = "Auto-Sync (ContentObserver Follow-up)")
                    }
                }
            }
        )
        statisticsObserver = statsObs
        contentObserver = metaObs
    }

    private fun registerScreenEventReceiver() {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                val action = intent?.action
                when {
                    AutoSyncRuntime.isNeoReaderBookAction(action) -> {
                        if (action == AutoSyncRuntime.ACTION_DOCUMENT_SAVED && isInSleepProgressWindow()) {
                            if (!broadcastRateLimiter.tryAcquireSleepSave()) {
                                Log.d(TAG, "Rate-limiting rapid sleep-save broadcast")
                                return
                            }
                            Log.i(TAG, "NeoReader DOCUMENT_SAVED during sleep window; refreshing progress immediately...")
                            launchSleepProgressSync(
                                triggerSource = "Auto-Sync (Screen Off Save)",
                                withFollowUps = false
                            )
                        } else {
                            if (!broadcastRateLimiter.tryAcquireBookAction(action)) {
                                Log.d(TAG, "Rate-limiting rapid NeoReader book broadcast ($action)")
                                return
                            }
                            Log.i(TAG, "NeoReader book event received ($action). Synchronizing active book...")
                            debouncedTrigger.trigger()
                            if (action == AutoSyncRuntime.ACTION_DOCUMENT_SAVED) {
                                readingProgressDebouncer.trigger()
                            }
                            followUpJob?.cancel()
                            followUpJob = serviceScope.launch {
                                delay(650.milliseconds)
                                evaluateAndSync(triggerSource = "Auto-Sync (Broadcast Follow-up)")
                                delay(750.milliseconds)
                                evaluateAndSync(triggerSource = "Auto-Sync (Broadcast Follow-up)")
                            }
                        }
                    }
                    AutoSyncRuntime.isSleepAction(action) -> {
                        if (AutoSyncRuntime.isPreSleepAction(action) &&
                            !broadcastRateLimiter.tryAcquireBeforeSleep()
                        ) {
                            Log.d(TAG, "Rate-limiting rapid pre-sleep broadcast ($action)")
                            return
                        }
                        val nowElapsed = SystemClock.elapsedRealtime()
                        if (AutoSyncRuntime.shouldCoalesceSleepEvent(
                                action = action,
                                lastSleepAction = lastSleepAction,
                                nowElapsedMs = nowElapsed,
                                lastSleepTriggerElapsedMs = lastSleepTriggerElapsedMs,
                                isSleepSyncActive = sleepSyncJob?.isActive == true
                            )
                        ) {
                            Log.d(TAG, "Coalescing duplicate sleep broadcast ($action)")
                            return
                        }
                        lastSleepTriggerElapsedMs = nowElapsed
                        lastSleepAction = action
                        readingProgressDebouncer.cancel()
                        appSwitchDebouncer.cancel()
                        Log.i(TAG, "$action received. Acquiring WakeLock and synchronizing active book...")
                        launchSleepProgressSync(
                            triggerSource = "Auto-Sync (Screen Off)",
                            withFollowUps = true
                        )
                    }
                    action == Intent.ACTION_SCREEN_ON || action == Intent.ACTION_USER_PRESENT -> {
                        Log.i(TAG, "Device wake received ($action). Refreshing notification state...")
                        sleepObserverDebouncer.cancel()
                        sleepSyncJob?.cancel()
                        sleepSyncJob = null
                        lastSleepTriggerElapsedMs = 0L
                        lastSleepAction = null
                        broadcastRateLimiter.resetBeforeSleep()
                        serviceScope.launch {
                            BatterySessionMonitor.syncPowerState(applicationContext)
                        }
                        val history = SyncPreferences(this@CoverSyncService).loadSyncHistory()
                        if (!history.lastSyncedBookTitle.isNullOrBlank()) {
                            updateNotificationContent(history.lastSyncedBookTitle)
                        }
                        reloadFileObservers()
                        // Re-trigger evaluation to catch any book change or late progress flush
                        debouncedTrigger.trigger()
                        readingProgressDebouncer.trigger()
                    }
                    action == AutoSyncRuntime.ACTION_ONYX_TOP_COMPONENT_CHANGE -> {
                        val topPackage = AutoSyncRuntime.extractTopComponentPackage(intent)
                        val isKnownReader = topPackage != null && topPackage in ReaderSourceRegistry.KNOWN_READER_PACKAGES
                        if (isKnownReader) {
                            val observedAt = System.currentTimeMillis()
                            val syncPrefs = SyncPreferences(this@CoverSyncService)
                            syncPrefs.recordObservedForegroundReader(
                                packageName = topPackage,
                                timestampMillis = observedAt,
                                synchronous = false
                            )
                            serviceScope.launch {
                                syncPrefs.recordObservedForegroundReader(
                                    packageName = topPackage,
                                    timestampMillis = observedAt,
                                    synchronous = true
                                )
                            }
                        }
                        val acquired = if (isKnownReader) {
                            broadcastRateLimiter.tryAcquireReaderForegroundSwitch()
                        } else {
                            broadcastRateLimiter.tryAcquireAppSwitch()
                        }
                        if (!isInSleepProgressWindow() &&
                            hasEnabledThirdPartySource() &&
                            acquired
                        ) {
                            appSwitchDebouncer.trigger()
                        }
                    }
                    action == Intent.ACTION_POWER_DISCONNECTED -> {
                        serviceScope.launch {
                            BatterySessionMonitor.syncPowerState(applicationContext, explicitPlugged = false)
                        }
                    }
                    action == Intent.ACTION_POWER_CONNECTED -> {
                        serviceScope.launch {
                            BatterySessionMonitor.syncPowerState(applicationContext, explicitPlugged = true)
                        }
                    }
                }
            }
        }
        ContextCompat.registerReceiver(
            this,
            receiver,
            AutoSyncRuntime.buildAutoSyncEventIntentFilter(),
            ContextCompat.RECEIVER_EXPORTED
        )
        screenEventReceiver = receiver
    }

    private fun hasEnabledThirdPartySource(): Boolean {
        val prefs = SyncPreferences(this)
        return ReaderSourceRegistry
            .createDefaultSources(applicationContext, neoReaderRepository)
            .any { it.id != ReaderSourceIds.NEOREADER && prefs.isReaderSourceEnabled(it.id) }
    }

    private fun onThirdPartyFileChanged(dirName: String, fileName: String) {
        Log.d(TAG, "Third-party reader file changed: $dirName/$fileName")
        if (isInSleepProgressWindow()) {
            sleepObserverDebouncer.trigger()
        } else {
            debouncedTrigger.trigger()
            readingProgressDebouncer.trigger()
        }
    }

    private fun startFileObserver(
        dir: java.io.File,
        spec: com.naofunyan.bookcover.data.WatchedDirectorySpec,
        failureLabel: String
    ): FileObserver? {
        val observer = object : FileObserver(dir, CLOSE_WRITE or MOVED_TO) {
            override fun onEvent(event: Int, path: String?) {
                if (path != null && spec.fileNameFilter(path)) {
                    onThirdPartyFileChanged(dir.name, path)
                }
            }
        }
        return runCatching {
            observer.startWatching()
            observer
        }.onFailure { e ->
            Log.w(TAG, "Failed to start $failureLabel (${e.javaClass.simpleName})")
            Log.d(TAG, "Failed to start $failureLabel on ${dir.absolutePath}: ${e.message}")
        }.getOrNull()
    }

    private fun reloadFileObservers() {
        stopFileObservers()
        val prefs = SyncPreferences(this)
        val enabledThirdPartySources = ReaderSourceRegistry
            .createDefaultSources(applicationContext, neoReaderRepository)
            .filter { it.id != ReaderSourceIds.NEOREADER && prefs.isReaderSourceEnabled(it.id) }
        if (enabledThirdPartySources.isEmpty()) return

        val directStorage = DirectFileStorageAccessor(applicationContext)
        if (!directStorage.hasStoragePermission()) return

        if (prefs.isReaderSourceEnabled(ReaderSourceIds.KOREADER)) {
            KoReaderPatchManager.ensurePatchInstalled(
                directStorage,
                prefs.getReaderCustomFolderPath(ReaderSourceIds.KOREADER)
            )
        }

        val newObservers = mutableListOf<FileObserver>()
        for (source in enabledThirdPartySources) {
            val customFolder = prefs.getReaderCustomFolderPath(source.id)
            for (spec in source.watchedDirectories(customFolder)) {
                val dir = directStorage.resolveAllowedReadableDir(spec.directoryPath) ?: continue
                startFileObserver(dir, spec, "FileObserver")?.let { newObservers.add(it) }
            }
        }
        if (newObservers.isNotEmpty()) {
            synchronized(fileObserverLock) {
                fileObservers.addAll(newObservers)
            }
        }

        if (!prefs.isPrivacyModeEnabled) {
            seedObserversJob = serviceScope.launch {
                seedThirdPartyActiveBookObservers(enabledThirdPartySources, directStorage, prefs)
            }
        }
    }

    private suspend fun seedThirdPartyActiveBookObservers(
        sources: List<ReaderSource>,
        directStorage: DirectFileStorageAccessor,
        prefs: SyncPreferences
    ) {
        for (source in sources) {
            val customFolder = prefs.getReaderCustomFolderPath(source.id)
            val result = runCatching {
                source.queryCurrentBook(directStorage, customFolder)
            }.getOrNull()
            val book = (result as? BookQueryResult.Success)?.book ?: continue
            updateActiveBookFileObservers(book)
        }
    }

    private fun updateActiveBookFileObservers(book: ActiveBook) {
        if (book.sourceId == ReaderSourceIds.NEOREADER) {
            return
        }
        val prefs = SyncPreferences(this)
        if (!prefs.isReaderSourceEnabled(book.sourceId)) {
            stopDynamicObserversForSource(book.sourceId)
            return
        }
        val source = ReaderSourceRegistry
            .createDefaultSources(applicationContext, neoReaderRepository)
            .firstOrNull { it.id == book.sourceId }
        if (source == null) {
            stopDynamicObserversForSource(book.sourceId)
            return
        }
        val directStorage = DirectFileStorageAccessor(applicationContext)
        if (!directStorage.hasStoragePermission()) {
            stopDynamicObserversForSource(book.sourceId)
            return
        }

        val customFolder = prefs.getReaderCustomFolderPath(source.id)
        val resolvedPairs = source.activeBookWatchedDirectories(book, customFolder)
            .mapNotNull { spec ->
                val dir = directStorage.resolveAllowedReadableDir(spec.directoryPath) ?: return@mapNotNull null
                dir to spec
            }
        val desiredDirPaths = resolvedPairs.map { it.first.canonicalPath }.toSet()

        synchronized(fileObserverLock) {
            if (activeBookObserversBySource[book.sourceId]?.watchedDirs == desiredDirPaths) {
                return
            }
        }

        stopDynamicObserversForSource(book.sourceId)
        if (resolvedPairs.isEmpty()) return

        val newObservers = mutableListOf<FileObserver>()
        val startedDirs = mutableSetOf<String>()
        for ((dir, spec) in resolvedPairs) {
            startFileObserver(dir, spec, "active-book FileObserver")?.let { observer ->
                newObservers.add(observer)
                startedDirs.add(dir.canonicalPath)
            }
        }
        if (newObservers.isNotEmpty()) {
            synchronized(fileObserverLock) {
                activeBookObserversBySource[book.sourceId] = SourceDynamicObservers(
                    watchedDirs = startedDirs,
                    observers = newObservers
                )
            }
        }
    }

    private fun stopDynamicObserversForSource(sourceId: String) {
        val removed = synchronized(fileObserverLock) {
            activeBookObserversBySource.remove(sourceId)
        } ?: return
        removed.observers.forEach { observer ->
            runCatching { observer.stopWatching() }
        }
    }

    private fun stopActiveBookFileObservers() {
        val toStop: List<FileObserver>
        synchronized(fileObserverLock) {
            toStop = activeBookObserversBySource.values.flatMap { it.observers }
            activeBookObserversBySource.clear()
        }
        toStop.forEach { observer ->
            runCatching { observer.stopWatching() }
        }
    }

    private fun stopFileObservers() {
        seedObserversJob?.cancel()
        seedObserversJob = null
        val toStop: List<FileObserver>
        synchronized(fileObserverLock) {
            toStop = fileObservers.toList()
            fileObservers.clear()
        }
        toStop.forEach { observer ->
            runCatching { observer.stopWatching() }
        }
        stopActiveBookFileObservers()
    }

    private suspend fun evaluateAndSync(
        triggerSource: String,
        allowProgressRefreshOnSameBook: Boolean = false
    ): Boolean = syncMutex.withLock {
        val syncPrefs = SyncPreferences(this@CoverSyncService)
        val storageAccessor = StorageAccessorFactory.create(applicationContext)
        val resolver = ReaderSourceRegistry.createResolver(
            context = applicationContext,
            syncPreferences = syncPrefs,
            neoReaderRepository = neoReaderRepository
        )
        AutoSyncRuntime.evaluateAndSyncLocked(
            tag = TAG,
            syncPrefs = syncPrefs,
            storageAccessor = storageAccessor,
            activeBookResolver = resolver,
            neoReaderRepository = neoReaderRepository,
            screensaverWriter = screensaverWriter,
            syncPipeline = syncPipeline,
            triggerSource = triggerSource,
            allowProgressRefreshOnSameBook = allowProgressRefreshOnSameBook,
            lastProcessedUuid = lastProcessedUuid,
            lastProcessedProgressSignature = lastProcessedProgressSignature,
            onActiveBookResolved = { book ->
                updateNotificationContent(book.title)
                updateActiveBookFileObservers(book)
            },
            onProcessedStateUpdated = { uuid, sig ->
                lastProcessedUuid = uuid
                lastProcessedProgressSignature = sig
            },
            onBookSyncedOrUnchanged = { book -> updateNotificationContent(book.title) }
        )
    }

    private fun startForegroundNotification() {
        createNotificationChannel()

        val initialBookTitle = SyncPreferences(this).loadSyncHistory().lastSyncedBookTitle
        val (title, text) = resolveNotificationContent(initialBookTitle)
        lastNotificationKey = "$title\u0000$text"
        val notification = buildNotification(title, text)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun resolveNotificationContent(bookTitle: String?): Pair<String, String> {
        val localized = AppLocalization.localizedContext(this)
        val syncPrefs = SyncPreferences(this)
        val isPrivacyCoverSynced = syncPrefs.isPrivacyModeEnabled ||
            syncPrefs.loadSyncHistory().lastSyncedBookUuid == ScreensaverPipeline.PRIVACY_MODE_SYNC_UUID
        val title = localized.getString(R.string.notification_title)
        val contentText = when {
            isPrivacyCoverSynced ->
                localized.getString(R.string.privacy_mode_title)
            !bookTitle.isNullOrBlank() ->
                localized.getString(R.string.notification_screensaver_book, bookTitle)
            else ->
                localized.getString(R.string.notification_active_text)
        }
        return title to contentText
    }

    private fun buildNotification(title: String, contentText: String): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            action = Intent.ACTION_MAIN
            addCategory(Intent.CATEGORY_LAUNCHER)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_qs_sync_cover)
            .setContentTitle(title)
            .setContentText(contentText)
            .setContentIntent(pendingIntent)
            .setOngoing(false) // Non-persistent: user can dismiss
            .setSilent(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    private fun updateNotificationContent(bookTitle: String?) {
        try {
            val (title, text) = resolveNotificationContent(bookTitle)
            val key = "$title\u0000$text"
            if (key == lastNotificationKey) return
            val notification = buildNotification(title, text)
            val manager = getSystemService(NotificationManager::class.java)
            manager?.notify(NOTIFICATION_ID, notification)
            lastNotificationKey = key
        } catch (e: Exception) {
            Log.w(TAG, "Failed to update notification: ${e.message}")
        }
    }

    private fun createNotificationChannel() {
        val localized = AppLocalization.localizedContext(this)
        val channel = NotificationChannel(
            CHANNEL_ID,
            localized.getString(R.string.notification_channel_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = localized.getString(R.string.notification_channel_desc)
            enableLights(false)
            enableVibration(false)
            setShowBadge(false)
        }
        val manager = getSystemService(NotificationManager::class.java)
        manager?.createNotificationChannel(channel)
    }
}
