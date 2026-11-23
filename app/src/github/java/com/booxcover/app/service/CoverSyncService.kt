package com.booxcover.app.service

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.database.ContentObserver
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import com.booxcover.app.MainActivity
import com.booxcover.app.R
import com.booxcover.app.data.BookQueryResult
import com.booxcover.app.data.NeoReaderRepository
import com.booxcover.app.localization.AppLocalization
import com.booxcover.app.pipeline.HeadlessSyncResult
import com.booxcover.app.pipeline.ScreensaverPipeline
import com.booxcover.app.preferences.SyncPreferences
import com.booxcover.app.telemetry.BatterySessionMonitor
import com.booxcover.app.telemetry.CrashReporter
import com.booxcover.app.writer.OnyxScreensaverNotifier
import com.booxcover.app.writer.ScreensaverWriter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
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
        private const val ACTION_SYNC_STATE = "com.booxcover.app.service.ACTION_SYNC_STATE"
        private const val ACTION_SYNC_CRASH_REPORTING = "com.booxcover.app.service.ACTION_SYNC_CRASH_REPORTING"
        private const val EXTRA_LAST_UUID = "extra_last_uuid"
        private const val EXTRA_LAST_PROGRESS_SIG = "extra_last_progress_sig"
        private const val EXTRA_CRASH_REPORTING_ENABLED = "extra_crash_reporting_enabled"
        private const val SLEEP_EVENT_COALESCE_MS = 1500L
        const val NOTIFICATION_ID = 2001
        const val CHANNEL_ID = "booxcover_auto_sync"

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

        fun stop(context: Context) {
            val intent = Intent(context, CoverSyncService::class.java)
            context.stopService(intent)
        }
    }

    private val serviceScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val syncMutex = Mutex()
    private lateinit var syncPipeline: ScreensaverPipeline
    private lateinit var neoReaderRepository: NeoReaderRepository
    private lateinit var screensaverWriter: ScreensaverWriter
    private lateinit var debouncedTrigger: DebouncedSyncTrigger

    private var contentObserver: ContentObserver? = null
    private var statisticsObserver: ContentObserver? = null
    private var screenEventReceiver: BroadcastReceiver? = null
    private var lastSleepTriggerElapsedMs: Long = 0L
    @Volatile
    private var lastDreamRefreshedSyncTimestamp: Long = 0L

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
        lastDreamRefreshedSyncTimestamp = history.lastSyncedTimestampMillis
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

        registerContentObserver()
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
        }

        val prefs = SyncPreferences(this)
        if (!prefs.isAppEnabled) {
            Log.i(TAG, "BooxCover is turned OFF; stopping CoverSyncService.")
            stopSelf()
            return START_NOT_STICKY
        }

        // Refresh notification from latest sync history
        val history = prefs.loadSyncHistory()
        if (!history.lastSyncedBookTitle.isNullOrBlank()) {
            updateNotificationContent(history.lastSyncedBookTitle)
        }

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

        debouncedTrigger.cancel()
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
            } catch (_: Exception) {}
        }
    }

    private fun scheduleRevivalIfNeeded() {
        val prefs = SyncPreferences(this)
        if (!prefs.isAppEnabled || !prefs.isAutoSyncEnabled) return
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

    private fun registerContentObserver() {
        // 1. Observer for OnyxStatisticsModel (fires INSTANTLY right when any book is opened in NeoReader)
        try {
            val statsUri = NeoReaderRepository.STATS_URI_STRING.toUri()
            val statsObs = object : ContentObserver(Handler(Looper.getMainLooper())) {
                override fun onChange(selfChange: Boolean, uri: Uri?) {
                    super.onChange(selfChange, uri)
                    Log.d(TAG, "OnyxStatisticsModel onChange fired ($uri) - New book opened in NeoReader!")
                    debouncedTrigger.trigger()
                    followUpJob?.cancel()
                    followUpJob = serviceScope.launch {
                        delay(1000.milliseconds)
                        evaluateAndSync(triggerSource = "Auto-Sync (Stats Follow-up)")
                    }
                }
            }
            contentResolver.registerContentObserver(statsUri, true, statsObs)
            statisticsObserver = statsObs
            Log.d(TAG, "Successfully registered ContentObserver for $statsUri")
        } catch (e: Exception) {
            Log.w(TAG, "Failed to register OnyxStatisticsModel ContentObserver: ${e.message}")
        }

        // 2. Observer for Metadata database (fires on reading progress / exit)
        try {
            val uri = NeoReaderRepository.METADATA_URI_STRING.toUri()
            val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
                override fun onChange(selfChange: Boolean, uri: Uri?) {
                    super.onChange(selfChange, uri)
                    Log.d(TAG, "Metadata ContentObserver onChange fired for $uri")
                    debouncedTrigger.trigger()
                    // Secondary follow-up check in case OpenRequest fired first and
                    // OpenWithOptionsRequest (insertReaderOptions + saveMetadata) commits ~800ms later
                    followUpJob?.cancel()
                    followUpJob = serviceScope.launch {
                        delay(1200.milliseconds)
                        evaluateAndSync(triggerSource = "Auto-Sync (ContentObserver Follow-up)")
                    }
                }
            }
            contentResolver.registerContentObserver(uri, true, observer)
            contentObserver = observer
            Log.d(TAG, "Successfully registered ContentObserver for $uri")
        } catch (e: Exception) {
            Log.w(TAG, "Failed to register Metadata ContentObserver: ${e.message}")
        }
    }

    private fun registerScreenEventReceiver() {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                when (intent?.action) {
                    "com.onyx.kreader.action.UPDATE_TAB_DATA",
                    "com.onyx.kreader.action.DOCUMENT_ACTIVATED",
                    "com.onyx.kreader.action.DOCUMENT_CHANGED",
                    "com.onyx.kreader.action.DOCUMENT_SAVED",
                    "com.onyx.kreader.action.FORWARD_INTENT_TO_SERVICE_RESULT" -> {
                        Log.i(TAG, "NeoReader book event received (${intent.action}). Synchronizing active book...")
                        debouncedTrigger.trigger()
                        followUpJob?.cancel()
                        followUpJob = serviceScope.launch {
                            delay(650.milliseconds)
                            evaluateAndSync(triggerSource = "Auto-Sync (Broadcast Follow-up)")
                            delay(750.milliseconds)
                            evaluateAndSync(triggerSource = "Auto-Sync (Broadcast Follow-up)")
                        }
                    }
                    Intent.ACTION_SCREEN_OFF, "com.onyx.intent.action.ACTION_BEFORE_GOING_TO_SLEEP" -> {
                        val nowElapsed = SystemClock.elapsedRealtime()
                        if (nowElapsed - lastSleepTriggerElapsedMs < SLEEP_EVENT_COALESCE_MS) {
                            Log.d(TAG, "Coalescing duplicate sleep broadcast (${intent.action})")
                            return
                        }
                        lastSleepTriggerElapsedMs = nowElapsed
                        Log.i(TAG, "${intent.action} received. Acquiring WakeLock and synchronizing active book...")

                        val powerManager = getSystemService(PowerManager::class.java)
                        val wakeLock = powerManager?.newWakeLock(
                            PowerManager.PARTIAL_WAKE_LOCK,
                            "BooxCover:ScreenOffSync"
                        )?.apply {
                            setReferenceCounted(false)
                            acquire(10000L) // 10s safety timeout
                        }

                        serviceScope.launch {
                            try {
                                val didSync = evaluateAndSync(
                                    triggerSource = "Auto-Sync (Screen Off)",
                                    allowProgressRefreshOnSameBook = true
                                )

                                val latestSyncTs = SyncPreferences(this@CoverSyncService)
                                    .loadSyncHistory()
                                    .lastSyncedTimestampMillis
                                if (didSync || (latestSyncTs > 0L && latestSyncTs != lastDreamRefreshedSyncTimestamp)) {
                                    lastDreamRefreshedSyncTimestamp = latestSyncTs
                                    // If OnyxDaydreamService launched concurrently, give it 150ms to register
                                    // its dynamic receiver and re-pulse onyx_dream_refresh so the E-ink buffer redraws
                                    delay(150.milliseconds)
                                    sendBroadcast(Intent("onyx_dream_refresh"))
                                }
                            } catch (e: Exception) {
                                Log.e(TAG, "Error in screen off sync: ${e.message}", e)
                            } finally {
                                try {
                                    if (wakeLock?.isHeld == true) {
                                        wakeLock.release()
                                        Log.d(TAG, "WakeLock released after Screen Off sync")
                                    }
                                } catch (_: Exception) {}
                            }
                        }
                    }
                    Intent.ACTION_SCREEN_ON, Intent.ACTION_USER_PRESENT -> {
                        Log.i(TAG, "Device wake received (${intent.action}). Refreshing notification state...")
                        serviceScope.launch {
                            BatterySessionMonitor.syncPowerState(applicationContext)
                        }
                        val history = SyncPreferences(this@CoverSyncService).loadSyncHistory()
                        if (!history.lastSyncedBookTitle.isNullOrBlank()) {
                            updateNotificationContent(history.lastSyncedBookTitle)
                        }
                        // Re-trigger evaluation to catch any book change
                        debouncedTrigger.trigger()
                    }
                    Intent.ACTION_POWER_DISCONNECTED -> {
                        serviceScope.launch {
                            BatterySessionMonitor.syncPowerState(applicationContext, explicitPlugged = false)
                        }
                    }
                    Intent.ACTION_POWER_CONNECTED -> {
                        serviceScope.launch {
                            BatterySessionMonitor.syncPowerState(applicationContext, explicitPlugged = true)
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
        ContextCompat.registerReceiver(
            this,
            receiver,
            filter,
            ContextCompat.RECEIVER_EXPORTED
        )
        screenEventReceiver = receiver
    }

    private suspend fun evaluateAndSync(
        triggerSource: String,
        allowProgressRefreshOnSameBook: Boolean = false
    ): Boolean {
        return syncMutex.withLock {
            // Always resolve from the latest NeoReader "open document" event. Broadcast-supplied
            // path/uuid are NOT used: close/save events carry the previous book (caused 1-behind).
            val bookResult = neoReaderRepository.queryActiveBook()
            val book = (bookResult as? BookQueryResult.Success)?.book ?: return@withLock false

            // Immediately reflect active book in notification so it never lags behind
            updateNotificationContent(book.title)

            val prefs = SyncPreferences(this@CoverSyncService)
            val config = prefs.loadConfig()
            val history = prefs.loadSyncHistory()
            val effectiveLastUuid = lastProcessedUuid ?: history.lastSyncedBookUuid
            val effectiveLastProgressSig = lastProcessedProgressSignature ?: history.lastSyncedProgressSignature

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
                "evaluateAndSync: triggerSource=$triggerSource, book='${book.title}', uuid=${book.uuid}, lastProcessedUuid=$effectiveLastUuid, progressSig=$effectiveCurrentSig, shouldProcess=$shouldProcess"
            )

            if (!shouldProcess) {
                return@withLock false
            }

            val result = syncPipeline.executeHeadlessSync(
                neoReaderRepository = neoReaderRepository,
                triggerSource = triggerSource,
                skipIfAlreadyInSync = false,
                lastProcessedUuid = effectiveLastUuid,
                targetBook = book
            )

            when (result) {
                is HeadlessSyncResult.Synced -> {
                    Log.i(TAG, "Auto-sync successfully updated screensaver: ${result.book.title}")
                    lastProcessedUuid = result.book.uuid
                    lastProcessedProgressSignature = result.progressSignature ?: progressSigForBook
                    updateNotificationContent(result.book.title)
                    true
                }
                is HeadlessSyncResult.UnchangedUuid -> {
                    Log.d(TAG, "Auto-sync detected unchanged UUID: ${result.book.title}")
                    lastProcessedUuid = result.book.uuid
                    lastProcessedProgressSignature = progressSigForBook
                    updateNotificationContent(result.book.title)
                    false
                }
                is HeadlessSyncResult.Failure -> {
                    Log.w(TAG, "Auto-sync failed: ${result.reason}")
                    false
                }
                is HeadlessSyncResult.PermissionMissing -> {
                    Log.w(TAG, "Auto-sync permission missing: ${result.summary}")
                    false
                }
                is HeadlessSyncResult.NoActiveBook -> {
                    Log.d(TAG, "Auto-sync no active book: ${result.note}")
                    false
                }
                is HeadlessSyncResult.AppDisabled -> {
                    Log.i(TAG, "BooxCover is turned OFF; ignoring auto-sync trigger.")
                    false
                }
            }
        }
    }

    private fun startForegroundNotification() {
        createNotificationChannel()

        val notification = buildNotification(
            SyncPreferences(this).loadSyncHistory().lastSyncedBookTitle
        )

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

    private fun buildNotification(bookTitle: String?): Notification {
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

        val localized = AppLocalization.localizedContext(this)
        val contentText = if (!bookTitle.isNullOrBlank()) {
            localized.getString(R.string.notification_screensaver_book, bookTitle)
        } else {
            localized.getString(R.string.notification_active_text)
        }

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_qs_sync_cover)
            .setContentTitle(localized.getString(R.string.notification_title))
            .setContentText(contentText)
            .setContentIntent(pendingIntent)
            .setOngoing(false) // Non-persistent: user can dismiss
            .setSilent(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    private fun updateNotificationContent(bookTitle: String) {
        try {
            val notification = buildNotification(bookTitle)
            val manager = getSystemService(NotificationManager::class.java)
            manager?.notify(NOTIFICATION_ID, notification)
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
