package com.booxcover.app.service

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.util.Log
import androidx.core.net.toUri
import com.booxcover.app.data.BookQueryResult
import com.booxcover.app.data.NeoReaderRepository
import com.booxcover.app.pipeline.HeadlessSyncResult
import com.booxcover.app.pipeline.ScreensaverPipeline
import com.booxcover.app.preferences.SyncPreferences
import com.booxcover.app.writer.ScreensaverWriter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Google Play-compliant background auto-sync worker powered by Android JobScheduler
 * [JobInfo.Builder.addTriggerContentUri].
 *
 * Unlike CoverSyncService in the github/fdroid flavor, this requires neither
 * FOREGROUND_SERVICE_SPECIAL_USE nor a persistent notification: Android monitors Onyx's
 * NeoReader ContentProviders and wakes this job transiently when book metadata changes.
 */
class ContentTriggerSyncJobService : JobService() {

    companion object {
        private const val TAG = "ContentTriggerSyncJob"
        const val JOB_ID = 3001
        const val TRIGGER_UPDATE_DELAY_MS = 450L
        const val TRIGGER_MAX_DELAY_MS = 1500L

        @Volatile
        var isJobRunning: Boolean = false
            private set

        @Volatile
        var lastProcessedUuid: String? = null

        @Volatile
        var lastProcessedProgressSignature: String? = null

        fun schedule(context: Context): Boolean {
            val appContext = context.applicationContext
            val jobScheduler = appContext.getSystemService(JobScheduler::class.java) ?: return false
            val componentName = ComponentName(appContext, ContentTriggerSyncJobService::class.java)

            val jobInfo = JobInfo.Builder(JOB_ID, componentName)
                .addTriggerContentUri(
                    JobInfo.TriggerContentUri(
                        NeoReaderRepository.STATS_URI_STRING.toUri(),
                        JobInfo.TriggerContentUri.FLAG_NOTIFY_FOR_DESCENDANTS
                    )
                )
                .addTriggerContentUri(
                    JobInfo.TriggerContentUri(
                        NeoReaderRepository.METADATA_URI_STRING.toUri(),
                        JobInfo.TriggerContentUri.FLAG_NOTIFY_FOR_DESCENDANTS
                    )
                )
                .setTriggerContentUpdateDelay(TRIGGER_UPDATE_DELAY_MS)
                .setTriggerContentMaxDelay(TRIGGER_MAX_DELAY_MS)
                .build()

            val result = jobScheduler.schedule(jobInfo)
            val scheduled = result == JobScheduler.RESULT_SUCCESS
            Log.d(TAG, "Scheduled Play TriggerContentUri sync job: success=$scheduled")
            return scheduled
        }

        fun cancel(context: Context) {
            val appContext = context.applicationContext
            val jobScheduler = appContext.getSystemService(JobScheduler::class.java) ?: return
            jobScheduler.cancel(JOB_ID)
            Log.d(TAG, "Cancelled Play TriggerContentUri sync job.")
        }

        fun isScheduled(context: Context): Boolean {
            val appContext = context.applicationContext
            val jobScheduler = appContext.getSystemService(JobScheduler::class.java) ?: return false
            return jobScheduler.getPendingJob(JOB_ID) != null
        }
    }

    private val serviceScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val syncMutex = Mutex()
    private var activeJob: Job? = null
    @Volatile
    private var stoppedBySystem: Boolean = false

    override fun onStartJob(params: JobParameters?): Boolean {
        val syncPrefs = SyncPreferences(applicationContext)
        if (!syncPrefs.isAppEnabled || !syncPrefs.isAutoSyncEnabled) {
            Log.d(TAG, "Auto-sync or app disabled; ignoring job trigger.")
            return false
        }

        stoppedBySystem = false
        isJobRunning = true
        activeJob?.cancel()
        activeJob = serviceScope.launch {
            try {
                syncMutex.withLock {
                    evaluateAndSync()
                }
            } catch (e: Exception) {
                Log.w(TAG, "Play JobScheduler auto-sync failed: ${e.message}", e)
            } finally {
                isJobRunning = false
                // Finish the current job BEFORE re-arming with the same JOB_ID so JobScheduler
                // does not treat schedule() as cancelling an in-flight job.
                jobFinished(params, false)
                if (!stoppedBySystem) {
                    val latestPrefs = SyncPreferences(applicationContext)
                    if (latestPrefs.isAppEnabled && latestPrefs.isAutoSyncEnabled) {
                        schedule(applicationContext)
                    }
                }
            }
        }
        return true
    }

    override fun onStopJob(params: JobParameters?): Boolean {
        stoppedBySystem = true
        activeJob?.cancel()
        isJobRunning = false
        val syncPrefs = SyncPreferences(applicationContext)
        return syncPrefs.isAppEnabled && syncPrefs.isAutoSyncEnabled
    }

    override fun onDestroy() {
        super.onDestroy()
        isJobRunning = false
        serviceScope.cancel()
    }

    private suspend fun evaluateAndSync() {
        val syncPrefs = SyncPreferences(applicationContext)
        if (!syncPrefs.isAppEnabled || !syncPrefs.isAutoSyncEnabled) return

        val neoReaderRepository = NeoReaderRepository(applicationContext)
        val screensaverWriter = ScreensaverWriter(applicationContext)
        val syncPipeline = ScreensaverPipeline(
            context = applicationContext,
            syncPreferences = syncPrefs,
            screensaverWriter = screensaverWriter
        )

        val bookResult = neoReaderRepository.queryActiveBook()
        val book = (bookResult as? BookQueryResult.Success)?.book ?: return

        val history = syncPrefs.loadSyncHistory()
        val effectiveLastUuid = lastProcessedUuid ?: history.lastSyncedBookUuid
        val effectiveLastProgressSig = lastProcessedProgressSignature ?: history.lastSyncedProgressSignature
        val config = syncPrefs.loadConfig()
        val progressSigForBook = if (config.showProgressOverlay) {
            ScreensaverPipeline.computeProgressSignature(book.readingProgress, config)
        } else {
            null
        }

        val fileStatus = screensaverWriter.inspectExistingScreensaverFile()
        val shouldProcess = AutoSyncDeduplicator.shouldProcessBook(
            currentUuid = book.uuid,
            lastProcessedUuid = effectiveLastUuid,
            targetFileExists = fileStatus.exists,
            currentProgressSignature = progressSigForBook,
            lastProcessedProgressSignature = effectiveLastProgressSig
        )

        Log.d(
            TAG,
            "evaluateAndSync(Play Job): book='${book.title}', uuid=${book.uuid}, shouldProcess=$shouldProcess"
        )

        if (!shouldProcess) {
            lastProcessedUuid = book.uuid
            if (progressSigForBook != null) {
                lastProcessedProgressSignature = progressSigForBook
            }
            return
        }

        when (
            val result = syncPipeline.executeHeadlessSync(
                neoReaderRepository = neoReaderRepository,
                triggerSource = "Auto-Sync (JobScheduler)",
                skipIfAlreadyInSync = false,
                lastProcessedUuid = effectiveLastUuid,
                targetBook = book
            )
        ) {
            is HeadlessSyncResult.Synced -> {
                Log.i(TAG, "Play JobScheduler synced screensaver: ${result.book.title}")
                lastProcessedUuid = result.book.uuid
                lastProcessedProgressSignature = result.progressSignature ?: progressSigForBook
            }
            is HeadlessSyncResult.UnchangedUuid -> {
                lastProcessedUuid = result.book.uuid
                lastProcessedProgressSignature = progressSigForBook
            }
            is HeadlessSyncResult.Failure -> {
                Log.w(TAG, "Play JobScheduler sync failure: ${result.reason}")
            }
            is HeadlessSyncResult.PermissionMissing -> {
                Log.w(TAG, "Play JobScheduler permission missing: ${result.summary}")
            }
            is HeadlessSyncResult.NoActiveBook, HeadlessSyncResult.AppDisabled -> Unit
        }
    }
}
