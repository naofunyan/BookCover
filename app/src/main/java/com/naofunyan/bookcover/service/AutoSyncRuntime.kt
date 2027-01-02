package com.naofunyan.bookcover.service

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.database.ContentObserver
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.widget.Toast
import androidx.core.net.toUri
import com.naofunyan.bookcover.R
import com.naofunyan.bookcover.data.ActiveBook
import com.naofunyan.bookcover.data.ActiveBookResolver
import com.naofunyan.bookcover.data.BookQueryResult
import com.naofunyan.bookcover.data.NeoReaderRepository
import com.naofunyan.bookcover.data.ReaderSourceIds
import com.naofunyan.bookcover.hardware.DeviceProfileResolver
import com.naofunyan.bookcover.localization.AppLocalization
import com.naofunyan.bookcover.pipeline.HeadlessSyncResult
import com.naofunyan.bookcover.pipeline.PreviousCoverRestoreOutcome
import com.naofunyan.bookcover.pipeline.ScreensaverPipeline
import com.naofunyan.bookcover.preferences.HiddenBookBehavior
import com.naofunyan.bookcover.preferences.PrivacyExclusionMatcher
import com.naofunyan.bookcover.preferences.SyncPreferences
import com.naofunyan.bookcover.storage.StorageAccessor
import com.naofunyan.bookcover.writer.ScreensaverWriter
import kotlinx.coroutines.delay
import java.util.concurrent.atomic.AtomicLong
import kotlin.time.Duration.Companion.milliseconds

/**
 * Shared flavor-neutral helpers used across `CoverSyncService` (`github`/`fdroid`),
 * `PlayLiveAutoSyncObserver` (`play`), `BootCompletedReceiver`, `QuickSyncTileService`,
 * and `SyncTrampolineActivity`.
 */
internal object AutoSyncRuntime {

    const val SLEEP_EVENT_COALESCE_MS = 1500L
    const val SLEEP_FLUSH_WINDOW_MS = 4500L
    const val READING_PROGRESS_DEBOUNCE_MS = 250L
    const val APP_SWITCH_DEBOUNCE_MS = 350L
    const val SLEEP_OBSERVER_COALESCE_MS = 80L
    const val BEFORE_SLEEP_BROADCAST_MIN_INTERVAL_MS = 5_000L
    const val SLEEP_SAVE_BROADCAST_MIN_INTERVAL_MS = 2_000L
    const val BOOK_BROADCAST_MIN_INTERVAL_MS = 1_000L
    const val APP_SWITCH_BROADCAST_MIN_INTERVAL_MS = 500L
    val SLEEP_PROGRESS_FOLLOW_UP_DELAYS_MS = longArrayOf(450L, 1100L, 2000L)
    val READEST_SLEEP_PROGRESS_FOLLOW_UP_DELAYS_MS = longArrayOf(450L, 1100L, 2000L, 3100L, 4200L)

    fun resolveSleepFollowUpDelays(syncPrefs: SyncPreferences): LongArray =
        if (syncPrefs.isReaderSourceEnabled(ReaderSourceIds.READEST)) {
            READEST_SLEEP_PROGRESS_FOLLOW_UP_DELAYS_MS
        } else {
            SLEEP_PROGRESS_FOLLOW_UP_DELAYS_MS
        }
    const val ACTION_BEFORE_GOING_TO_SLEEP = "com.onyx.intent.action.ACTION_BEFORE_GOING_TO_SLEEP"
    const val ACTION_ONYX_SYSTEM_GOING_TO_SLEEP = "com.onyx.action.ONYX_SYSTEM_GOING_TO_SLEEP"
    const val ACTION_ONYX_DREAM_REFRESH = "onyx_dream_refresh"
    const val ACTION_DOCUMENT_SAVED = "com.onyx.kreader.action.DOCUMENT_SAVED"
    const val ACTION_ONYX_TOP_COMPONENT_CHANGE = "onyx.action.top.component.change"

    private val NEOREADER_BOOK_ACTIONS = setOf(
        "com.onyx.kreader.action.UPDATE_TAB_DATA",
        "com.onyx.kreader.action.DOCUMENT_ACTIVATED",
        "com.onyx.kreader.action.DOCUMENT_CHANGED",
        ACTION_DOCUMENT_SAVED,
        "com.onyx.kreader.action.FORWARD_INTENT_TO_SERVICE_RESULT"
    )

    private val BOOT_ACTIONS = setOf(
        Intent.ACTION_BOOT_COMPLETED,
        "android.intent.action.QUICKBOOT_POWERON",
        "com.htc.intent.action.QUICKBOOT_POWERON",
        Intent.ACTION_MY_PACKAGE_REPLACED
    )

    fun isBootAction(action: String?): Boolean = action != null && action in BOOT_ACTIONS

    fun isNeoReaderBookAction(action: String?): Boolean = action != null && action in NEOREADER_BOOK_ACTIONS

    fun isPreSleepAction(action: String?): Boolean =
        action == ACTION_BEFORE_GOING_TO_SLEEP || action == ACTION_ONYX_SYSTEM_GOING_TO_SLEEP

    fun isSleepAction(action: String?): Boolean =
        action == Intent.ACTION_SCREEN_OFF || isPreSleepAction(action)

    /**
     * Extracts the foreground package name from Onyx's `onyx.action.top.component.change` intent.
     * Supports `ComponentName` parcelables as well as stringified component formats.
     */
    fun extractTopComponentPackage(intent: Intent?): String? {
        val rawValue = runCatching {
            @Suppress("DEPRECATION")
            intent?.extras?.get("args_component")
        }.getOrNull() ?: return null

        return when (rawValue) {
            is ComponentName -> rawValue.packageName.takeIf { it.isNotBlank() }
            is String -> {
                val trimmed = rawValue.trim()
                val unwrapped = if (trimmed.startsWith("ComponentInfo{") && trimmed.endsWith("}")) {
                    trimmed.substring("ComponentInfo{".length, trimmed.length - 1).trim()
                } else {
                    trimmed
                }
                val slashIdx = unwrapped.indexOf('/')
                val pkg = if (slashIdx >= 0) unwrapped.substring(0, slashIdx) else unwrapped
                pkg.trim().takeIf { it.isNotBlank() }
            }
            else -> null
        }
    }

    fun isInSleepProgressWindow(
        isScreenInteractive: Boolean,
        nowElapsedMs: Long,
        lastSleepTriggerElapsedMs: Long
    ): Boolean {
        if (!isScreenInteractive) return true
        if (lastSleepTriggerElapsedMs <= 0L) return false
        return (nowElapsedMs - lastSleepTriggerElapsedMs) in 0L..SLEEP_FLUSH_WINDOW_MS
    }

    fun shouldCoalesceSleepEvent(
        action: String?,
        lastSleepAction: String?,
        nowElapsedMs: Long,
        lastSleepTriggerElapsedMs: Long,
        isSleepSyncActive: Boolean
    ): Boolean {
        if (isSleepSyncActive) return true
        if (action == null || action != lastSleepAction || lastSleepTriggerElapsedMs <= 0L) return false
        return (nowElapsedMs - lastSleepTriggerElapsedMs) in 0L until SLEEP_EVENT_COALESCE_MS
    }

    suspend fun runSleepProgressSync(
        shouldRunFollowUps: () -> Boolean,
        isStillSleeping: () -> Boolean,
        syncAttempt: suspend () -> Boolean,
        wasSyncedSinceSleepStart: () -> Boolean,
        followUpDelaysMs: LongArray = SLEEP_PROGRESS_FOLLOW_UP_DELAYS_MS
    ): Boolean {
        var didSync = syncAttempt()
        if (didSync || !shouldRunFollowUps()) {
            return didSync
        }

        var elapsed = 0L
        for (targetDelay in followUpDelaysMs) {
            val waitMs = (targetDelay - elapsed).coerceAtLeast(0L)
            if (waitMs > 0L) {
                delay(waitMs.milliseconds)
            }
            elapsed = targetDelay
            if (!isStillSleeping()) {
                return false
            }
            if (syncAttempt()) {
                didSync = true
                break
            }
            if (wasSyncedSinceSleepStart()) {
                break
            }
        }
        return didSync
    }

    fun buildAutoSyncEventIntentFilter(): IntentFilter = IntentFilter().apply {
        addAction(Intent.ACTION_SCREEN_OFF)
        addAction(ACTION_BEFORE_GOING_TO_SLEEP)
        addAction(ACTION_ONYX_SYSTEM_GOING_TO_SLEEP)
        addAction(Intent.ACTION_SCREEN_ON)
        addAction(Intent.ACTION_USER_PRESENT)
        addAction(Intent.ACTION_POWER_DISCONNECTED)
        addAction(Intent.ACTION_POWER_CONNECTED)
        addAction(ACTION_ONYX_TOP_COMPONENT_CHANGE)
        NEOREADER_BOOK_ACTIONS.forEach(::addAction)
    }

    fun registerNeoReaderObservers(
        context: Context,
        tag: String,
        onStatsChanged: (Uri?) -> Unit,
        onMetadataChanged: (Uri?) -> Unit
    ): Pair<ContentObserver?, ContentObserver?> {
        val mainHandler = Handler(Looper.getMainLooper())
        val resolver = context.contentResolver

        val statsObserver = try {
            val statsUri = NeoReaderRepository.STATS_URI_STRING.toUri()
            object : ContentObserver(mainHandler) {
                override fun onChange(selfChange: Boolean, uri: Uri?) {
                    super.onChange(selfChange, uri)
                    onStatsChanged(uri)
                }
            }.also { resolver.registerContentObserver(statsUri, true, it) }
        } catch (e: Exception) {
            Log.w(tag, "Failed to register OnyxStatisticsModel ContentObserver: ${e.message}")
            null
        }

        val metadataObserver = try {
            val metadataUri = NeoReaderRepository.METADATA_URI_STRING.toUri()
            object : ContentObserver(mainHandler) {
                override fun onChange(selfChange: Boolean, uri: Uri?) {
                    super.onChange(selfChange, uri)
                    onMetadataChanged(uri)
                }
            }.also { resolver.registerContentObserver(metadataUri, true, it) }
        } catch (e: Exception) {
            Log.w(tag, "Failed to register Metadata ContentObserver: ${e.message}")
            null
        }

        return statsObserver to metadataObserver
    }

    /**
     * Atomically claims [latestSyncTimestamp] before broadcasting `onyx_dream_refresh`.
     * When [didSync] is `true`, `ScreensaverPipeline.syncActiveBook` already dispatched
     * `onyx_dream_refresh`, so this advances [lastRefreshedTimestamp] and returns `false`
     * to prevent redundant broadcasts across concurrent sleep-window coroutines.
     * When [didSync] is `false`, returns `true` once if [latestSyncTimestamp] is newer
     * than [lastRefreshedTimestamp] (e.g. a cover updated while awake prior to sleep).
     */
    internal fun claimDreamRefreshTimestamp(
        didSync: Boolean,
        latestSyncTimestamp: Long,
        lastRefreshedTimestamp: AtomicLong
    ): Boolean {
        if (latestSyncTimestamp <= 0L) return false
        while (true) {
            val previous = lastRefreshedTimestamp.get()
            if (latestSyncTimestamp <= previous) {
                return false
            }
            if (lastRefreshedTimestamp.compareAndSet(previous, latestSyncTimestamp)) {
                return !didSync
            }
        }
    }

    /**
     * Broadcasts `onyx_dream_refresh` after a 150ms settle delay if a cover changed while awake
     * since [lastDreamRefreshedSyncTimestamp] and this caller did not just sync ([didSync] == false).
     * Returns `true` when a broadcast was sent.
     */
    suspend fun maybeBroadcastDreamRefresh(
        context: Context,
        didSync: Boolean,
        lastDreamRefreshedSyncTimestamp: AtomicLong
    ): Boolean {
        val latestSyncTs = SyncPreferences(context).loadSyncHistory().lastSyncedTimestampMillis
        if (claimDreamRefreshTimestamp(didSync, latestSyncTs, lastDreamRefreshedSyncTimestamp)) {
            delay(150.milliseconds)
            context.sendBroadcast(Intent(ACTION_ONYX_DREAM_REFRESH))
            return true
        }
        return false
    }

    /**
     * Evaluates the currently active book across enabled reader sources against deduplication
     * state and executes a headless sync if needed. Callers hold their own `syncMutex`.
     */
    suspend fun evaluateAndSyncLocked(
        tag: String,
        syncPrefs: SyncPreferences,
        storageAccessor: StorageAccessor,
        activeBookResolver: ActiveBookResolver,
        neoReaderRepository: NeoReaderRepository,
        screensaverWriter: ScreensaverWriter,
        syncPipeline: ScreensaverPipeline,
        triggerSource: String,
        allowProgressRefreshOnSameBook: Boolean,
        lastProcessedUuid: String?,
        lastProcessedProgressSignature: String?,
        onActiveBookResolved: (ActiveBook) -> Unit = {},
        onProcessedStateUpdated: (uuid: String, progressSignature: String?) -> Unit,
        onBookSyncedOrUnchanged: (ActiveBook) -> Unit = {},
        updateProcessedStateOnSkip: Boolean = false,
        isColorEink: Boolean = DeviceProfileResolver.detectColorEinkPanel(Build.MODEL, Build.DEVICE)
    ): Boolean {
        val config = syncPrefs.loadConfig()
        if (config.privacyModeEnabled) {
            val currentConfigFingerprint = ScreensaverPipeline.computeRenderConfigFingerprint(config, isColorEink)
            val history = syncPrefs.loadSyncHistory()
            val fileStatus = screensaverWriter.inspectExistingScreensaverFile()
            if (history.lastSyncedBookUuid == ScreensaverPipeline.PRIVACY_MODE_SYNC_UUID &&
                history.lastSyncedConfigFingerprint == currentConfigFingerprint &&
                fileStatus.exists &&
                fileStatus.fileSizeBytes > 0L
            ) {
                if (lastProcessedUuid != ScreensaverPipeline.PRIVACY_MODE_SYNC_UUID) {
                    onProcessedStateUpdated(ScreensaverPipeline.PRIVACY_MODE_SYNC_UUID, null)
                }
                return false
            }
            return when (
                val result = syncPipeline.executeHeadlessSync(
                    storageAccessor = storageAccessor,
                    neoReaderRepository = neoReaderRepository,
                    triggerSource = triggerSource,
                    skipIfAlreadyInSync = true
                )
            ) {
                is HeadlessSyncResult.PrivacyActive -> {
                    onProcessedStateUpdated(ScreensaverPipeline.PRIVACY_MODE_SYNC_UUID, null)
                    result.wasUpdated
                }
                is HeadlessSyncResult.Failure -> {
                    Log.w(tag, "$triggerSource privacy sync failed (notOwner=${result.isNotOwnerError})")
                    Log.d(tag, "$triggerSource privacy sync failure detail: ${result.reason}")
                    false
                }
                is HeadlessSyncResult.PermissionMissing -> {
                    Log.w(tag, "$triggerSource privacy sync permission missing")
                    false
                }
                is HeadlessSyncResult.AppDisabled -> {
                    Log.i(tag, "BookCover is turned OFF; ignoring auto-sync trigger.")
                    false
                }
                is HeadlessSyncResult.Synced,
                is HeadlessSyncResult.ExcludedKeepPrevious,
                is HeadlessSyncResult.UnchangedUuid,
                is HeadlessSyncResult.NoActiveBook -> false
            }
        }

        val bookResult = activeBookResolver.resolveActiveBook(storageAccessor)
        val book = (bookResult as? BookQueryResult.Success)?.book ?: return false

        val history = syncPrefs.loadSyncHistory()
        val currentConfigFingerprint = ScreensaverPipeline.computeRenderConfigFingerprint(config, isColorEink)
        val fileStatus = screensaverWriter.inspectExistingScreensaverFile()

        val exclusion = PrivacyExclusionMatcher.match(book, config.privacyExclusions)
        if (exclusion != null) {
            if (config.privacyExclusions.hiddenBookBehavior == HiddenBookBehavior.KEEP_PREVIOUS_COVER) {
                val lastUuid = history.lastSyncedBookUuid
                if (lastUuid == ScreensaverPipeline.PRIVACY_MODE_SYNC_UUID || lastUuid == book.uuid) {
                    val restored = syncPipeline.restorePreviousBookCover(
                        config = config,
                        currentBook = book,
                        triggerSource = triggerSource
                    )
                    if (restored is PreviousCoverRestoreOutcome.Success) {
                        onProcessedStateUpdated(restored.snapshot.uuid, restored.snapshot.progressSignature)
                        return true
                    }
                    if (restored is PreviousCoverRestoreOutcome.Unavailable && lastUuid == book.uuid) {
                        syncPipeline.executeHeadlessSync(
                            storageAccessor = storageAccessor,
                            neoReaderRepository = neoReaderRepository,
                            triggerSource = triggerSource,
                            skipIfAlreadyInSync = false,
                            targetBook = book,
                            activeBookResolver = activeBookResolver
                        )
                        val updatedHistory = syncPrefs.loadSyncHistory()
                        if (updatedHistory.lastSyncedBookUuid != lastUuid) {
                            onProcessedStateUpdated(
                                updatedHistory.lastSyncedBookUuid ?: ScreensaverPipeline.PRIVACY_MODE_SYNC_UUID,
                                updatedHistory.lastSyncedProgressSignature
                            )
                            return true
                        }
                    }
                }
                return false
            }
            if (history.lastSyncedBookUuid == ScreensaverPipeline.PRIVACY_MODE_SYNC_UUID &&
                history.lastSyncedConfigFingerprint == currentConfigFingerprint &&
                fileStatus.exists &&
                fileStatus.fileSizeBytes > 0L
            ) {
                if (lastProcessedUuid != ScreensaverPipeline.PRIVACY_MODE_SYNC_UUID) {
                    onProcessedStateUpdated(ScreensaverPipeline.PRIVACY_MODE_SYNC_UUID, null)
                }
                return false
            }
            return when (
                val result = syncPipeline.executeHeadlessSync(
                    storageAccessor = storageAccessor,
                    neoReaderRepository = neoReaderRepository,
                    triggerSource = triggerSource,
                    skipIfAlreadyInSync = true,
                    targetBook = book,
                    activeBookResolver = activeBookResolver
                )
            ) {
                is HeadlessSyncResult.PrivacyActive -> {
                    onProcessedStateUpdated(ScreensaverPipeline.PRIVACY_MODE_SYNC_UUID, null)
                    result.wasUpdated
                }
                is HeadlessSyncResult.Failure -> {
                    Log.w(tag, "$triggerSource excluded privacy sync failed (notOwner=${result.isNotOwnerError})")
                    Log.d(tag, "$triggerSource excluded privacy sync failure detail: ${result.reason}")
                    false
                }
                is HeadlessSyncResult.PermissionMissing -> {
                    Log.w(tag, "$triggerSource excluded privacy sync permission missing")
                    false
                }
                is HeadlessSyncResult.AppDisabled,
                is HeadlessSyncResult.ExcludedKeepPrevious,
                is HeadlessSyncResult.Synced,
                is HeadlessSyncResult.UnchangedUuid,
                is HeadlessSyncResult.NoActiveBook -> false
            }
        }

        onActiveBookResolved(book)

        val effectiveLastUuid = lastProcessedUuid ?: history.lastSyncedBookUuid
        val effectiveLastProgressSig = lastProcessedProgressSignature ?: history.lastSyncedProgressSignature

        val boundSidecar = history.lastSyncedSidecarPath.orEmpty()
        val boundSidecarChanged = if (boundSidecar.isNotBlank()) {
            val stamp = storageAccessor.getDirectFileStamp(boundSidecar)
            stamp == null ||
                stamp.lastModifiedMillis != history.lastSyncedSidecarLastModified ||
                stamp.sizeBytes != history.lastSyncedSidecarSize
        } else {
            false
        }
        val effectiveForceFallback = book.sourceId != ReaderSourceIds.READEST &&
            syncPrefs.isForceFallbackCover(book.uuid)
        val effectiveCoverPageIndex = if (effectiveForceFallback) {
            null
        } else {
            syncPrefs.getCoverPageIndex(book.uuid)
        }
        val bookConfigFingerprint = ScreensaverPipeline.computeBookConfigFingerprint(
            config = config,
            isColorEink = isColorEink,
            coverPageIndex = effectiveCoverPageIndex,
            forceFallbackForBook = effectiveForceFallback
        )
        val configChanged = bookConfigFingerprint != history.lastSyncedConfigFingerprint
        val forceReprocess = configChanged || boundSidecarChanged

        val progressSigForBook = if (config.showProgressOverlay) {
            val effectiveLang = AppLocalization.resolveEffectiveLanguageCode(syncPrefs.selectedLanguageCode)
            ScreensaverPipeline.computeProgressSignature(book.readingProgress, config, effectiveLang)
        } else {
            null
        }
        val effectiveCurrentSig = if (allowProgressRefreshOnSameBook) progressSigForBook else null

        val shouldProcess = AutoSyncDeduplicator.shouldProcessBook(
            currentUuid = book.uuid,
            lastProcessedUuid = effectiveLastUuid,
            targetFileExists = fileStatus.exists && fileStatus.fileSizeBytes > 0L,
            currentProgressSignature = effectiveCurrentSig,
            lastProcessedProgressSignature = effectiveLastProgressSig,
            forceReprocess = forceReprocess
        )

        Log.d(
            tag,
            "evaluateAndSync($triggerSource): book='${book.title}', uuid=${book.uuid}, shouldProcess=$shouldProcess, forceReprocess=$forceReprocess"
        )

        if (!shouldProcess) {
            if (updateProcessedStateOnSkip) {
                onProcessedStateUpdated(book.uuid, effectiveCurrentSig ?: effectiveLastProgressSig)
            }
            return false
        }

        return when (
            val result = syncPipeline.executeHeadlessSync(
                storageAccessor = storageAccessor,
                neoReaderRepository = neoReaderRepository,
                triggerSource = triggerSource,
                skipIfAlreadyInSync = false,
                lastProcessedUuid = if (forceReprocess) null else effectiveLastUuid,
                targetBook = book,
                activeBookResolver = activeBookResolver
            )
        ) {
            is HeadlessSyncResult.Synced -> {
                Log.i(tag, "$triggerSource synced screensaver")
                onProcessedStateUpdated(result.book.uuid, result.progressSignature ?: progressSigForBook)
                onBookSyncedOrUnchanged(result.book)
                true
            }
            is HeadlessSyncResult.PrivacyActive -> {
                onProcessedStateUpdated(ScreensaverPipeline.PRIVACY_MODE_SYNC_UUID, null)
                result.wasUpdated
            }
            is HeadlessSyncResult.ExcludedKeepPrevious -> {
                Log.d(tag, "$triggerSource excluded book kept previous cover: ${result.book.title}")
                false
            }
            is HeadlessSyncResult.UnchangedUuid -> {
                Log.d(tag, "$triggerSource detected unchanged UUID: ${result.book.title}")
                onProcessedStateUpdated(result.book.uuid, progressSigForBook)
                onBookSyncedOrUnchanged(result.book)
                false
            }
            is HeadlessSyncResult.Failure -> {
                Log.w(tag, "$triggerSource sync failed (notOwner=${result.isNotOwnerError})")
                Log.d(tag, "$triggerSource sync failure detail: ${result.reason}")
                false
            }
            is HeadlessSyncResult.PermissionMissing -> {
                Log.w(tag, "$triggerSource permission missing (storage access required)")
                Log.d(tag, "$triggerSource permission missing detail: ${result.summary}")
                false
            }
            is HeadlessSyncResult.NoActiveBook -> {
                Log.d(tag, "$triggerSource no active book: ${result.note}")
                false
            }
            is HeadlessSyncResult.AppDisabled -> {
                Log.i(tag, "BookCover is turned OFF; ignoring auto-sync trigger.")
                false
            }
        }
    }

    /**
     * Resolves the localized Toast message + duration for a [HeadlessSyncResult] and updates
     * `AutoSyncController.updateLastProcessedUuid(...)` on success.
     */
    fun resolveHeadlessSyncFeedback(
        appContext: Context,
        result: HeadlessSyncResult,
        notOwnerResId: Int = R.string.toast_sync_overwrite_blocked_app
    ): Pair<String, Int> {
        val localized = AppLocalization.localizedContext(appContext)
        return when (result) {
            is HeadlessSyncResult.Synced -> {
                AutoSyncControllerFactory.create(appContext).updateLastProcessedUuid(
                    uuid = result.book.uuid,
                    progressSignature = result.progressSignature
                )
                localized.getString(R.string.toast_sync_updated, result.book.title) to Toast.LENGTH_SHORT
            }
            is HeadlessSyncResult.PrivacyActive -> {
                AutoSyncControllerFactory.create(appContext).updateLastProcessedUuid(
                    uuid = ScreensaverPipeline.PRIVACY_MODE_SYNC_UUID,
                    progressSignature = null
                )
                val msgRes = if (result.isExcludedBook) {
                    R.string.toast_privacy_excluded_hidden
                } else {
                    R.string.toast_privacy_mode_on
                }
                localized.getString(msgRes) to Toast.LENGTH_SHORT
            }
            is HeadlessSyncResult.ExcludedKeepPrevious ->
                localized.getString(R.string.toast_privacy_excluded_kept_previous) to Toast.LENGTH_SHORT
            is HeadlessSyncResult.UnchangedUuid ->
                localized.getString(R.string.toast_sync_up_to_date, result.book.title) to Toast.LENGTH_SHORT
            is HeadlessSyncResult.PermissionMissing ->
                localized.getString(R.string.toast_sync_permission_required) to Toast.LENGTH_LONG
            is HeadlessSyncResult.NoActiveBook ->
                localized.getString(R.string.toast_sync_no_active_book) to Toast.LENGTH_LONG
            is HeadlessSyncResult.AppDisabled ->
                localized.getString(R.string.toast_sync_app_off) to Toast.LENGTH_LONG
            is HeadlessSyncResult.Failure -> {
                val msg = if (result.isNotOwnerError) {
                    localized.getString(notOwnerResId)
                } else {
                    localized.getString(R.string.toast_sync_failed, result.reason)
                }
                msg to Toast.LENGTH_LONG
            }
        }
    }
}

/**
 * Per-action cooldown limiter guarding `RECEIVER_EXPORTED` dynamic broadcast receivers
 * against rapid third-party broadcast spoofing / WakeLock abuse while keeping OS-protected
 * broadcasts (such as `Intent.ACTION_SCREEN_OFF`) unthrottled by rate limits.
 */
internal class AutoSyncBroadcastRateLimiter(
    nowElapsedMs: () -> Long = {
        try {
            android.os.SystemClock.elapsedRealtime()
        } catch (_: Throwable) {
            System.nanoTime() / 1_000_000L
        }
    }
) {
    private val beforeSleepLimiter = ExternalSyncRateLimiter(
        minIntervalMs = AutoSyncRuntime.BEFORE_SLEEP_BROADCAST_MIN_INTERVAL_MS,
        nowElapsedMs = nowElapsedMs
    )
    private val sleepSaveLimiter = ExternalSyncRateLimiter(
        minIntervalMs = AutoSyncRuntime.SLEEP_SAVE_BROADCAST_MIN_INTERVAL_MS,
        nowElapsedMs = nowElapsedMs
    )
    private val documentSavedLimiter = ExternalSyncRateLimiter(
        minIntervalMs = AutoSyncRuntime.BOOK_BROADCAST_MIN_INTERVAL_MS,
        nowElapsedMs = nowElapsedMs
    )
    private val bookEventLimiter = ExternalSyncRateLimiter(
        minIntervalMs = AutoSyncRuntime.BOOK_BROADCAST_MIN_INTERVAL_MS,
        nowElapsedMs = nowElapsedMs
    )
    private val appSwitchLimiter = ExternalSyncRateLimiter(
        minIntervalMs = AutoSyncRuntime.APP_SWITCH_BROADCAST_MIN_INTERVAL_MS,
        nowElapsedMs = nowElapsedMs
    )
    private val readerForegroundSwitchLimiter = ExternalSyncRateLimiter(
        minIntervalMs = AutoSyncRuntime.APP_SWITCH_BROADCAST_MIN_INTERVAL_MS,
        nowElapsedMs = nowElapsedMs
    )

    fun tryAcquireBeforeSleep(): Boolean = beforeSleepLimiter.tryAcquire()

    fun resetBeforeSleep() {
        beforeSleepLimiter.reset()
    }

    fun tryAcquireSleepSave(): Boolean = sleepSaveLimiter.tryAcquire()

    fun tryAcquireBookAction(action: String?): Boolean =
        if (action == AutoSyncRuntime.ACTION_DOCUMENT_SAVED) {
            documentSavedLimiter.tryAcquire()
        } else {
            bookEventLimiter.tryAcquire()
        }

    fun tryAcquireAppSwitch(): Boolean = appSwitchLimiter.tryAcquire()

    fun tryAcquireReaderForegroundSwitch(): Boolean = readerForegroundSwitchLimiter.tryAcquire()

    fun reset() {
        beforeSleepLimiter.reset()
        sleepSaveLimiter.reset()
        documentSavedLimiter.reset()
        bookEventLimiter.reset()
        appSwitchLimiter.reset()
        readerForegroundSwitchLimiter.reset()
    }
}
