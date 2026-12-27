package com.naofunyan.bookcover.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.database.ContentObserver
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import androidx.core.content.ContextCompat
import com.naofunyan.bookcover.data.KoReaderSource
import com.naofunyan.bookcover.data.NeoReaderRepository
import com.naofunyan.bookcover.data.ReaderSourceIds
import com.naofunyan.bookcover.data.ReaderSourceRegistry
import com.naofunyan.bookcover.data.ReadestSource
import com.naofunyan.bookcover.pipeline.ScreensaverPipeline
import com.naofunyan.bookcover.preferences.SyncPreferences
import com.naofunyan.bookcover.storage.FileStamp
import com.naofunyan.bookcover.storage.StorageAccessorFactory
import com.naofunyan.bookcover.telemetry.BatterySessionMonitor
import com.naofunyan.bookcover.writer.ScreensaverWriter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.coroutineContext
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
    private const val KOREADER_WATCH_FAST_POLL_MS = 600L
    private const val KOREADER_WATCH_STEADY_POLL_MS = 1500L
    private const val KOREADER_WATCH_FAST_WINDOW_MS = 60_000L
    private const val READEST_WATCH_FAST_POLL_MS = 350L
    private const val READEST_WATCH_STEADY_POLL_MS = 800L
    private const val READEST_WATCH_FAST_WINDOW_MS = 60_000L
    private const val READEST_SETTLE_DELAY_MS = 120L

    private data class KoReaderWatchSnapshot(
        val historyStamp: FileStamp,
        val settingsStamp: FileStamp,
        val sidecarStamp: FileStamp
    )

    private data class ReadestWatchSnapshot(
        val coverPath: String,
        val stamp: FileStamp
    )

    private val observerScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val syncMutex = Mutex()
    private val lock = Any()

    @Volatile
    var isActive: Boolean = false
        private set

    @Volatile
    internal var isKoReaderWatchActive: Boolean = false
        private set

    @Volatile
    internal var isReadestWatchActive: Boolean = false
        private set

    @Volatile
    var lastProcessedUuid: String? = null

    @Volatile
    var lastProcessedProgressSignature: String? = null

    @Volatile
    private var isKoReaderForeground: Boolean = false

    @Volatile
    private var isReadestForeground: Boolean = false

    @Volatile
    private var lastKnownKoReaderBookPath: String? = null

    @Volatile
    private var lastKnownReadestCoverPath: String? = null

    @Volatile
    private var lastObservedKoReaderSnapshot: KoReaderWatchSnapshot? = null

    @Volatile
    private var lastObservedReadestSnapshot: ReadestWatchSnapshot? = null

    private var statsObserver: ContentObserver? = null
    private var metadataObserver: ContentObserver? = null
    private var eventReceiver: BroadcastReceiver? = null
    private var debouncedTrigger: DebouncedSyncTrigger? = null
    private var readingProgressDebouncer: DebouncedSyncTrigger? = null
    private var appSwitchDebouncer: DebouncedSyncTrigger? = null
    private var sleepObserverDebouncer: DebouncedSyncTrigger? = null
    private var followUpJob: Job? = null
    private var sleepSyncJob: Job? = null
    private var koReaderWatchJob: Job? = null
    private var readestWatchJob: Job? = null
    private var koReaderFastPollUntilElapsedMs: Long = 0L
    private var readestFastPollUntilElapsedMs: Long = 0L
    private var lastSleepTriggerElapsedMs: Long = 0L
    private var lastSleepAction: String? = null
    private val lastDreamRefreshedSyncTimestamp = AtomicLong(0L)
    internal val broadcastRateLimiter = AutoSyncBroadcastRateLimiter()

    private fun hasEnabledThirdPartySource(prefs: SyncPreferences): Boolean =
        prefs.isReaderSourceEnabled(ReaderSourceIds.KOREADER) ||
            prefs.isReaderSourceEnabled(ReaderSourceIds.LIBRERA) ||
            prefs.isReaderSourceEnabled(ReaderSourceIds.READEST)

    private fun isInSleepProgressWindow(appContext: Context): Boolean {
        val isInteractive = appContext.getSystemService(PowerManager::class.java)?.isInteractive ?: true
        return AutoSyncRuntime.isInSleepProgressWindow(
            isScreenInteractive = isInteractive,
            nowElapsedMs = SystemClock.elapsedRealtime(),
            lastSleepTriggerElapsedMs = lastSleepTriggerElapsedMs
        )
    }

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
                lastDreamRefreshedSyncTimestamp.compareAndSet(0L, history.lastSyncedTimestampMillis)

                debouncedTrigger = DebouncedSyncTrigger(
                    scope = observerScope,
                    debounceMs = 150L
                ) {
                    evaluateAndSync(
                        context = appContext,
                        triggerSource = "Auto-Sync (Play Live Observer)"
                    )
                }

                readingProgressDebouncer = DebouncedSyncTrigger(
                    scope = observerScope,
                    debounceMs = AutoSyncRuntime.READING_PROGRESS_DEBOUNCE_MS
                ) {
                    val config = SyncPreferences(appContext).loadConfig()
                    if (config.privacyModeEnabled || !config.showProgressOverlay) {
                        return@DebouncedSyncTrigger
                    }
                    evaluateAndSync(
                        context = appContext,
                        triggerSource = "Auto-Sync (Play Reading Progress)",
                        allowProgressRefreshOnSameBook = true
                    )
                }

                appSwitchDebouncer = DebouncedSyncTrigger(
                    scope = observerScope,
                    debounceMs = AutoSyncRuntime.APP_SWITCH_DEBOUNCE_MS
                ) {
                    if (isInSleepProgressWindow(appContext)) {
                        return@DebouncedSyncTrigger
                    }
                    val prefs = SyncPreferences(appContext)
                    if (prefs.isPrivacyModeEnabled || !hasEnabledThirdPartySource(prefs)) {
                        return@DebouncedSyncTrigger
                    }
                    val synced = evaluateAndSync(
                        context = appContext,
                        triggerSource = "Auto-Sync (Play App Switch)",
                        allowProgressRefreshOnSameBook = true
                    )
                    if (!synced &&
                        !SyncPreferences(appContext).isPrivacyModeEnabled &&
                        !isInSleepProgressWindow(appContext) &&
                        !isKoReaderWatchActive &&
                        !isReadestWatchActive
                    ) {
                        scheduleFollowUps(
                            appContext = appContext,
                            delaysMs = longArrayOf(1200L, 2600L),
                            triggerSource = "Auto-Sync (Play App Switch Follow-up)",
                            allowProgressRefreshOnSameBook = true,
                            stopIfSynced = true
                        )
                    }
                }

                sleepObserverDebouncer = DebouncedSyncTrigger(
                    scope = observerScope,
                    debounceMs = AutoSyncRuntime.SLEEP_OBSERVER_COALESCE_MS
                ) {
                    if (!isInSleepProgressWindow(appContext)) {
                        return@DebouncedSyncTrigger
                    }
                    val didSync = evaluateAndSync(
                        context = appContext,
                        triggerSource = "Auto-Sync (Play Screen Off Observer)",
                        allowProgressRefreshOnSameBook = true
                    )
                    AutoSyncRuntime.maybeBroadcastDreamRefresh(
                        context = appContext,
                        didSync = didSync,
                        lastDreamRefreshedSyncTimestamp = lastDreamRefreshedSyncTimestamp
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
            readingProgressDebouncer?.trigger()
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

            debouncedTrigger?.cancelAll()
            debouncedTrigger = null
            readingProgressDebouncer?.cancelAll()
            readingProgressDebouncer = null
            appSwitchDebouncer?.cancelAll()
            appSwitchDebouncer = null
            sleepObserverDebouncer?.cancelAll()
            sleepObserverDebouncer = null
            followUpJob?.cancel()
            followUpJob = null
            sleepSyncJob?.cancel()
            sleepSyncJob = null
            koReaderWatchJob?.cancel()
            koReaderWatchJob = null
            isKoReaderWatchActive = false
            isKoReaderForeground = false
            lastKnownKoReaderBookPath = null
            lastObservedKoReaderSnapshot = null
            koReaderFastPollUntilElapsedMs = 0L
            readestWatchJob?.cancel()
            readestWatchJob = null
            isReadestWatchActive = false
            isReadestForeground = false
            lastKnownReadestCoverPath = null
            lastObservedReadestSnapshot = null
            readestFastPollUntilElapsedMs = 0L
            lastSleepTriggerElapsedMs = 0L
            lastSleepAction = null
            broadcastRateLimiter.reset()
            if (!ForegroundReaderTracker.isActive) {
                runCatching { SyncPreferences(appContext).clearObservedForegroundReader() }
            }
            isActive = false
            Log.i(TAG, "Play in-process live auto-sync observer stopped.")
        }
    }

    private fun scheduleFollowUps(
        appContext: Context,
        delaysMs: LongArray,
        triggerSource: String,
        allowProgressRefreshOnSameBook: Boolean = false,
        stopIfSynced: Boolean = false
    ) {
        synchronized(lock) {
            if (!isActive || SyncPreferences(appContext).isPrivacyModeEnabled) return
            followUpJob?.cancel()
            followUpJob = observerScope.launch {
                var elapsed = 0L
                for (targetDelay in delaysMs) {
                    val waitMs = (targetDelay - elapsed).coerceAtLeast(0L)
                    if (waitMs > 0L) {
                        delay(waitMs.milliseconds)
                    }
                    elapsed = targetDelay
                    if (stopIfSynced && isInSleepProgressWindow(appContext)) {
                        return@launch
                    }
                    val didSync = evaluateAndSync(
                        context = appContext,
                        triggerSource = triggerSource,
                        allowProgressRefreshOnSameBook = allowProgressRefreshOnSameBook
                    )
                    if (didSync && stopIfSynced) {
                        break
                    }
                }
            }
        }
    }

    private fun updateKoReaderForegroundState(appContext: Context, topPackage: String?) {
        if (topPackage == null) return
        if (topPackage in KoReaderSource.PACKAGE_NAMES) {
            isKoReaderForeground = true
            koReaderFastPollUntilElapsedMs = SystemClock.elapsedRealtime() + KOREADER_WATCH_FAST_WINDOW_MS
            if (!isInSleepProgressWindow(appContext)) {
                startKoReaderForegroundWatch(appContext)
            }
        } else {
            isKoReaderForeground = false
            stopKoReaderForegroundWatch()
        }
    }

    private fun startKoReaderForegroundWatch(appContext: Context) {
        val prefs = SyncPreferences(appContext)
        if (!prefs.isAppEnabled ||
            !prefs.isAutoSyncEnabled ||
            prefs.isPrivacyModeEnabled ||
            !prefs.isReaderSourceEnabled(ReaderSourceIds.KOREADER)
        ) {
            return
        }

        synchronized(lock) {
            if (!isActive || koReaderWatchJob?.isActive == true) {
                return
            }
            isKoReaderWatchActive = true
            koReaderWatchJob = observerScope.launch {
                val selfJob = coroutineContext[Job]
                try {
                    val storageAccessor = StorageAccessorFactory.create(appContext)
                    val koReaderRoot = KoReaderSource.resolveRootDir(
                        SyncPreferences(appContext).getReaderCustomFolderPath(ReaderSourceIds.KOREADER)
                    )
                    if (!storageAccessor.isPathCoveredByGrant(koReaderRoot)) {
                        return@launch
                    }

                    var cachedBookPathForSidecar: String? = null
                    var cachedExistingSidecarPath: String? = null

                    fun readSnapshot(): KoReaderWatchSnapshot {
                        val currentBookPath = lastKnownKoReaderBookPath
                        if (currentBookPath != cachedBookPathForSidecar) {
                            cachedBookPathForSidecar = currentBookPath
                            cachedExistingSidecarPath = if (!currentBookPath.isNullOrBlank()) {
                                val normalizedBookPath = KoReaderSource.normalizeStoragePath(currentBookPath)
                                KoReaderSource.buildSidecarCandidatePaths(koReaderRoot, normalizedBookPath)
                                    .firstOrNull { candidate ->
                                        if (!storageAccessor.isPathCoveredByGrant(candidate)) {
                                            false
                                        } else {
                                            val stamp = storageAccessor.getFileStamp(candidate)
                                            stamp.lastModifiedMillis > 0L || stamp.sizeBytes > 0L
                                        }
                                    }
                            } else {
                                null
                            }
                        }

                        val historyStamp = storageAccessor.getFileStamp("$koReaderRoot/history.lua")
                        val settingsStamp = storageAccessor.getFileStamp("$koReaderRoot/settings.reader.lua")
                        val sidecarStamp = cachedExistingSidecarPath?.let(storageAccessor::getFileStamp) ?: FileStamp()
                        return KoReaderWatchSnapshot(
                            historyStamp = historyStamp,
                            settingsStamp = settingsStamp,
                            sidecarStamp = sidecarStamp
                        )
                    }

                    val initialSnapshot = readSnapshot()
                    val previousSnapshot = lastObservedKoReaderSnapshot
                    if (previousSnapshot != null && initialSnapshot != previousSnapshot) {
                        lastObservedKoReaderSnapshot = initialSnapshot
                        observerScope.launch {
                            evaluateAndSync(
                                context = appContext,
                                triggerSource = "Auto-Sync (Play KOReader Watch)",
                                allowProgressRefreshOnSameBook = true
                            )
                        }
                    } else {
                        lastObservedKoReaderSnapshot = initialSnapshot
                    }

                    while (isActive && isKoReaderForeground && !isInSleepProgressWindow(appContext)) {
                        val pollDelayMs = if (SystemClock.elapsedRealtime() < koReaderFastPollUntilElapsedMs) {
                            KOREADER_WATCH_FAST_POLL_MS
                        } else {
                            KOREADER_WATCH_STEADY_POLL_MS
                        }
                        delay(pollDelayMs.milliseconds)

                        if (!isActive || !isKoReaderForeground || isInSleepProgressWindow(appContext)) {
                            break
                        }
                        val latestPrefs = SyncPreferences(appContext)
                        if (!latestPrefs.isAppEnabled ||
                            !latestPrefs.isAutoSyncEnabled ||
                            latestPrefs.isPrivacyModeEnabled ||
                            !latestPrefs.isReaderSourceEnabled(ReaderSourceIds.KOREADER)
                        ) {
                            break
                        }

                        val currentSnapshot = readSnapshot()
                        if (currentSnapshot != lastObservedKoReaderSnapshot) {
                            lastObservedKoReaderSnapshot = currentSnapshot
                            koReaderFastPollUntilElapsedMs =
                                SystemClock.elapsedRealtime() + KOREADER_WATCH_FAST_WINDOW_MS
                            observerScope.launch {
                                evaluateAndSync(
                                    context = appContext,
                                    triggerSource = "Auto-Sync (Play KOReader Watch)",
                                    allowProgressRefreshOnSameBook = true
                                )
                            }
                        }
                    }
                } finally {
                    synchronized(lock) {
                        if (koReaderWatchJob === selfJob) {
                            koReaderWatchJob = null
                            isKoReaderWatchActive = false
                        }
                    }
                }
            }
        }
    }

    private fun stopKoReaderForegroundWatch() {
        synchronized(lock) {
            koReaderWatchJob?.cancel()
            koReaderWatchJob = null
            isKoReaderWatchActive = false
        }
    }

    private fun updateReadestForegroundState(appContext: Context, topPackage: String?) {
        if (topPackage == null) return
        if (topPackage in ReadestSource.PACKAGE_NAMES) {
            isReadestForeground = true
            readestFastPollUntilElapsedMs = SystemClock.elapsedRealtime() + READEST_WATCH_FAST_WINDOW_MS
            if (!isInSleepProgressWindow(appContext)) {
                startReadestForegroundWatch(appContext)
            }
        } else {
            isReadestForeground = false
            stopReadestForegroundWatch()
        }
    }

    private fun startReadestForegroundWatch(appContext: Context) {
        val prefs = SyncPreferences(appContext)
        if (!prefs.isAppEnabled ||
            !prefs.isAutoSyncEnabled ||
            prefs.isPrivacyModeEnabled ||
            !prefs.isReaderSourceEnabled(ReaderSourceIds.READEST)
        ) {
            return
        }

        synchronized(lock) {
            if (!isActive || readestWatchJob?.isActive == true) {
                return
            }
            isReadestWatchActive = true
            readestWatchJob = observerScope.launch {
                val selfJob = coroutineContext[Job]
                try {
                    val storageAccessor = StorageAccessorFactory.create(appContext)
                    var discoveredPath: String? = null

                    val initialCustomFolder = SyncPreferences(appContext)
                        .getReaderCustomFolderPath(ReaderSourceIds.READEST)
                    if (initialCustomFolder.isNullOrBlank() && storageAccessor.hasStoragePermission()) {
                        discoveredPath = ReadestSource.resolveCoverCandidate(
                            storageAccessor,
                            null,
                            forceDeepScan = false
                        )?.coverPath
                        if (discoveredPath != null) {
                            lastKnownReadestCoverPath = discoveredPath
                        }
                    }

                    fun resolveWatchTargets(customFolder: String?, knownDiscoveredPath: String?): List<String> {
                        if (!customFolder.isNullOrBlank()) {
                            val rootDir = ReadestSource.resolveRootDir(customFolder)
                            return if (storageAccessor.isPathCoveredByGrant(rootDir)) {
                                listOf(ReadestSource.resolveCoverPath(customFolder))
                            } else {
                                emptyList()
                            }
                        }
                        if (!storageAccessor.hasStoragePermission()) {
                            return emptyList()
                        }
                        val seen = LinkedHashSet<String>()
                        val targets = mutableListOf<String>()
                        fun addTarget(rawPath: String?) {
                            if (rawPath.isNullOrBlank()) return
                            val normalized = if (rawPath.endsWith("/${ReadestSource.COVER_FILE_NAME}", ignoreCase = true)) {
                                rawPath
                            } else {
                                "${ReadestSource.resolveRootDir(rawPath)}/${ReadestSource.COVER_FILE_NAME}"
                            }
                            if (storageAccessor.isPathCoveredByGrant(normalized) &&
                                seen.add(normalized.lowercase())
                            ) {
                                targets.add(normalized)
                            }
                        }
                        addTarget(knownDiscoveredPath)
                        addTarget(lastKnownReadestCoverPath)
                        addTarget(ReadestSource.DEFAULT_DATA_FOLDER)
                        for (root in storageAccessor.getGrantedRootPaths()) {
                            addTarget(root)
                            addTarget("${ReadestSource.resolveRootDir(root)}/Readest")
                        }
                        return targets
                    }

                    // Strictly O(1) polling via getDirectFileStamp — never fall back to DocumentFile.findFile()
                    fun readBestSnapshot(targets: List<String>): ReadestWatchSnapshot {
                        var best: ReadestWatchSnapshot? = null
                        for (path in targets) {
                            val stamp = storageAccessor.getDirectFileStamp(path) ?: continue
                            if (stamp.lastModifiedMillis <= 0L && stamp.sizeBytes <= 0L) continue
                            val candidate = ReadestWatchSnapshot(coverPath = path, stamp = stamp)
                            if (best == null ||
                                candidate.stamp.lastModifiedMillis > best.stamp.lastModifiedMillis ||
                                (candidate.stamp.lastModifiedMillis == best.stamp.lastModifiedMillis &&
                                    candidate.stamp.sizeBytes > best.stamp.sizeBytes)
                            ) {
                                best = candidate
                            }
                        }
                        return best ?: ReadestWatchSnapshot(targets.first(), FileStamp())
                    }

                    val initialTargets = resolveWatchTargets(initialCustomFolder, discoveredPath)
                    if (initialTargets.isEmpty()) {
                        return@launch
                    }

                    val initialSnapshot = readBestSnapshot(initialTargets)
                    val previousSnapshot = lastObservedReadestSnapshot
                    if (previousSnapshot != null &&
                        initialSnapshot != previousSnapshot &&
                        initialSnapshot.stamp.sizeBytes > 0L
                    ) {
                        lastObservedReadestSnapshot = initialSnapshot
                        lastKnownReadestCoverPath = initialSnapshot.coverPath
                        observerScope.launch {
                            evaluateAndSync(
                                context = appContext,
                                triggerSource = "Auto-Sync (Play Readest Watch)",
                                allowProgressRefreshOnSameBook = true
                            )
                        }
                    } else {
                        lastObservedReadestSnapshot = initialSnapshot
                        if (initialSnapshot.stamp.sizeBytes > 0L) {
                            lastKnownReadestCoverPath = initialSnapshot.coverPath
                        }
                    }

                    while (isActive && isReadestForeground && !isInSleepProgressWindow(appContext)) {
                        val pollDelayMs = if (SystemClock.elapsedRealtime() < readestFastPollUntilElapsedMs) {
                            READEST_WATCH_FAST_POLL_MS
                        } else {
                            READEST_WATCH_STEADY_POLL_MS
                        }
                        delay(pollDelayMs.milliseconds)

                        if (!isActive || !isReadestForeground || isInSleepProgressWindow(appContext)) {
                            break
                        }
                        val latestPrefs = SyncPreferences(appContext)
                        if (!latestPrefs.isAppEnabled ||
                            !latestPrefs.isAutoSyncEnabled ||
                            latestPrefs.isPrivacyModeEnabled ||
                            !latestPrefs.isReaderSourceEnabled(ReaderSourceIds.READEST)
                        ) {
                            break
                        }

                        val latestCustomFolder = latestPrefs.getReaderCustomFolderPath(ReaderSourceIds.READEST)
                        val targets = resolveWatchTargets(latestCustomFolder, discoveredPath)
                        if (targets.isEmpty()) {
                            break
                        }
                        val currentSnapshot = readBestSnapshot(targets)
                        val prev = lastObservedReadestSnapshot
                        if (prev == null) {
                            lastObservedReadestSnapshot = currentSnapshot
                            continue
                        }
                        if (currentSnapshot != prev) {
                            if (currentSnapshot.stamp.sizeBytes > 0L) {
                                // Settle guard for Readest's in-place overwrite
                                delay(READEST_SETTLE_DELAY_MS.milliseconds)
                                val settled1 = storageAccessor.getDirectFileStamp(currentSnapshot.coverPath)
                                    ?: FileStamp()
                                val finalStamp = if (settled1 != currentSnapshot.stamp) {
                                    delay(READEST_SETTLE_DELAY_MS.milliseconds)
                                    storageAccessor.getDirectFileStamp(currentSnapshot.coverPath) ?: FileStamp()
                                } else {
                                    settled1
                                }
                                lastObservedReadestSnapshot = ReadestWatchSnapshot(currentSnapshot.coverPath, finalStamp)
                                readestFastPollUntilElapsedMs =
                                    SystemClock.elapsedRealtime() + READEST_WATCH_FAST_WINDOW_MS
                                if (finalStamp.sizeBytes > 0L) {
                                    lastKnownReadestCoverPath = currentSnapshot.coverPath
                                    observerScope.launch {
                                        evaluateAndSync(
                                            context = appContext,
                                            triggerSource = "Auto-Sync (Play Readest Watch)",
                                            allowProgressRefreshOnSameBook = true
                                        )
                                    }
                                }
                            } else {
                                lastObservedReadestSnapshot = currentSnapshot
                            }
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "Readest foreground watch error: ${e.javaClass.simpleName}")
                } finally {
                    synchronized(lock) {
                        if (readestWatchJob === selfJob) {
                            readestWatchJob = null
                            isReadestWatchActive = false
                        }
                    }
                }
            }
        }
    }

    private fun stopReadestForegroundWatch() {
        synchronized(lock) {
            readestWatchJob?.cancel()
            readestWatchJob = null
            isReadestWatchActive = false
        }
    }

    private fun registerContentObserversLocked(appContext: Context) {
        val (statsObs, metaObs) = AutoSyncRuntime.registerNeoReaderObservers(
            context = appContext,
            tag = TAG,
            onStatsChanged = { uri ->
                Log.d(TAG, "OnyxStatisticsModel onChange fired ($uri)")
                if (isInSleepProgressWindow(appContext)) {
                    sleepObserverDebouncer?.trigger()
                } else {
                    debouncedTrigger?.trigger()
                    readingProgressDebouncer?.trigger()
                    scheduleFollowUps(appContext, longArrayOf(650L, 1400L), "Auto-Sync (Play Live Stats Follow-up)")
                }
            },
            onMetadataChanged = { uri ->
                Log.d(TAG, "Metadata onChange fired ($uri)")
                if (isInSleepProgressWindow(appContext)) {
                    sleepObserverDebouncer?.trigger()
                } else {
                    debouncedTrigger?.trigger()
                    readingProgressDebouncer?.trigger()
                    scheduleFollowUps(appContext, longArrayOf(650L, 1400L), "Auto-Sync (Play Live Metadata Follow-up)")
                }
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
                        if (isInSleepProgressWindow(appContext) && action == AutoSyncRuntime.ACTION_DOCUMENT_SAVED) {
                            if (!broadcastRateLimiter.tryAcquireSleepSave()) {
                                Log.d(TAG, "Rate-limiting rapid Play sleep-save broadcast")
                                return
                            }
                            // Screen is turning off or in sleep flush window: hold goAsync() and skip debounce
                            val pendingResult = goAsync()
                            observerScope.launch {
                                try {
                                    val didSync = evaluateAndSync(
                                        context = appContext,
                                        triggerSource = "Auto-Sync (Play Screen Off Save)",
                                        allowProgressRefreshOnSameBook = true
                                    )
                                    AutoSyncRuntime.maybeBroadcastDreamRefresh(
                                        context = appContext,
                                        didSync = didSync,
                                        lastDreamRefreshedSyncTimestamp = lastDreamRefreshedSyncTimestamp
                                    )
                                } catch (ce: kotlinx.coroutines.CancellationException) {
                                    throw ce
                                } catch (e: Exception) {
                                    Log.w(TAG, "Play screen-off save sync failed: ${e.javaClass.simpleName}")
                                    Log.d(TAG, "Play screen-off save sync error detail: ${e.message}")
                                } finally {
                                    try {
                                        pendingResult?.finish()
                                    } catch (_: Exception) {}
                                }
                            }
                        } else {
                            if (!broadcastRateLimiter.tryAcquireBookAction(action)) {
                                Log.d(TAG, "Rate-limiting rapid Play NeoReader book broadcast ($action)")
                                return
                            }
                            debouncedTrigger?.trigger()
                            readingProgressDebouncer?.trigger()
                            if (action == AutoSyncRuntime.ACTION_DOCUMENT_SAVED) {
                                readingProgressDebouncer?.trigger()
                            }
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
                        if (AutoSyncRuntime.isPreSleepAction(action) &&
                            !broadcastRateLimiter.tryAcquireBeforeSleep()
                        ) {
                            Log.d(TAG, "Rate-limiting rapid Play pre-sleep broadcast ($action)")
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
                            return
                        }
                        lastSleepTriggerElapsedMs = nowElapsed
                        lastSleepAction = action
                        readingProgressDebouncer?.cancel()
                        appSwitchDebouncer?.cancel()
                        stopKoReaderForegroundWatch()
                        stopReadestForegroundWatch()
                        val sleepStartWallMs = System.currentTimeMillis()
                        val pendingResult = goAsync()
                        sleepSyncJob = observerScope.launch {
                            try {
                                val didSync = AutoSyncRuntime.runSleepProgressSync(
                                    shouldRunFollowUps = {
                                        val prefs = SyncPreferences(appContext)
                                        val config = prefs.loadConfig()
                                        !config.privacyModeEnabled &&
                                            (config.showProgressOverlay || hasEnabledThirdPartySource(prefs))
                                    },
                                    isStillSleeping = { isInSleepProgressWindow(appContext) },
                                    syncAttempt = {
                                        evaluateAndSync(
                                            context = appContext,
                                            triggerSource = "Auto-Sync (Play Screen Off)",
                                            allowProgressRefreshOnSameBook = true
                                        )
                                    },
                                    wasSyncedSinceSleepStart = {
                                        SyncPreferences(appContext)
                                            .loadSyncHistory()
                                            .lastSyncedTimestampMillis >= sleepStartWallMs
                                    },
                                    followUpDelaysMs = AutoSyncRuntime.resolveSleepFollowUpDelays(
                                        SyncPreferences(appContext)
                                    )
                                )
                                if (didSync) {
                                    // If cover.png finished writing mid-sleep transition, nudge OnyxDaydreamService once settled
                                    delay(350.milliseconds)
                                    if (isInSleepProgressWindow(appContext)) {
                                        appContext.sendBroadcast(Intent(AutoSyncRuntime.ACTION_ONYX_DREAM_REFRESH))
                                    }
                                }
                                AutoSyncRuntime.maybeBroadcastDreamRefresh(
                                    context = appContext,
                                    didSync = didSync,
                                    lastDreamRefreshedSyncTimestamp = lastDreamRefreshedSyncTimestamp
                                )
                            } catch (ce: kotlinx.coroutines.CancellationException) {
                                throw ce
                            } catch (e: Exception) {
                                Log.w(TAG, "Play screen-off sync failed: ${e.javaClass.simpleName}")
                                Log.d(TAG, "Play screen-off sync error detail: ${e.message}")
                            } finally {
                                try {
                                    pendingResult?.finish()
                                } catch (_: Exception) {}
                            }
                        }
                    }
                    action == Intent.ACTION_SCREEN_ON || action == Intent.ACTION_USER_PRESENT -> {
                        sleepObserverDebouncer?.cancel()
                        sleepSyncJob?.cancel()
                        sleepSyncJob = null
                        lastSleepTriggerElapsedMs = 0L
                        lastSleepAction = null
                        broadcastRateLimiter.resetBeforeSleep()
                        if (isKoReaderForeground) {
                            startKoReaderForegroundWatch(appContext)
                        }
                        if (isReadestForeground) {
                            startReadestForegroundWatch(appContext)
                        }
                        observerScope.launch {
                            BatterySessionMonitor.syncPowerState(appContext)
                        }
                        debouncedTrigger?.trigger()
                        readingProgressDebouncer?.trigger()
                    }
                    action == AutoSyncRuntime.ACTION_ONYX_TOP_COMPONENT_CHANGE -> {
                        val topPackage = AutoSyncRuntime.extractTopComponentPackage(intent)
                        val isKnownReader = topPackage != null && topPackage in ReaderSourceRegistry.KNOWN_READER_PACKAGES
                        if (isKnownReader) {
                            SyncPreferences(appContext).recordObservedForegroundReader(topPackage)
                        }
                        updateKoReaderForegroundState(
                            appContext = appContext,
                            topPackage = topPackage
                        )
                        updateReadestForegroundState(
                            appContext = appContext,
                            topPackage = topPackage
                        )
                        val acquired = if (isKnownReader) {
                            broadcastRateLimiter.tryAcquireReaderForegroundSwitch()
                        } else {
                            broadcastRateLimiter.tryAcquireAppSwitch()
                        }
                        if (!isInSleepProgressWindow(appContext) && acquired) {
                            appSwitchDebouncer?.trigger()
                        }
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
            val storageAccessor = StorageAccessorFactory.create(appContext)
            val resolver = ReaderSourceRegistry.createResolver(
                context = appContext,
                syncPreferences = syncPrefs,
                neoReaderRepository = neoReaderRepository
            )
            val screensaverWriter = ScreensaverWriter(appContext)
            val syncPipeline = ScreensaverPipeline(
                context = appContext,
                syncPreferences = syncPrefs,
                screensaverWriter = screensaverWriter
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
                    if (book.sourceId == ReaderSourceIds.KOREADER && book.nativeAbsolutePath.isNotBlank()) {
                        lastKnownKoReaderBookPath = book.nativeAbsolutePath
                    } else if (book.sourceId == ReaderSourceIds.READEST) {
                        val coverPath = book.coverImagePath?.takeIf { it.isNotBlank() }
                            ?: book.nativeAbsolutePath.takeIf { it.isNotBlank() }
                        if (coverPath != null) {
                            lastKnownReadestCoverPath = coverPath
                        }
                    }
                },
                onProcessedStateUpdated = ::updateProcessedState,
                updateProcessedStateOnSkip = true
            )
        }
    }
}
