package com.booxcover.app.service

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.os.Build
import android.util.Log
import androidx.core.net.toUri
import com.booxcover.app.data.NeoReaderRepository
import com.booxcover.app.preferences.SyncPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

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

            val builder = JobInfo.Builder(JOB_ID, componentName)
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
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                builder.setPriority(JobInfo.PRIORITY_HIGH)
            }
            val jobInfo = builder.build()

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
    private var activeJob: Job? = null
    @Volatile
    private var stoppedBySystem: Boolean = false

    override fun onStartJob(params: JobParameters?): Boolean {
        val syncPrefs = SyncPreferences(applicationContext)
        if (!syncPrefs.isAppEnabled || !syncPrefs.isAutoSyncEnabled) {
            Log.d(TAG, "Auto-sync or app disabled; ignoring job trigger.")
            return false
        }

        // Ensure the in-process hot-path observer is armed now that the process is awake.
        PlayLiveAutoSyncObserver.ensureRunning(applicationContext)

        stoppedBySystem = false
        isJobRunning = true
        activeJob?.cancel()
        activeJob = serviceScope.launch {
            try {
                PlayLiveAutoSyncObserver.evaluateAndSync(
                    context = applicationContext,
                    triggerSource = "Auto-Sync (JobScheduler)",
                    allowProgressRefreshOnSameBook = true
                )
            } catch (e: Exception) {
                Log.w(TAG, "Play JobScheduler auto-sync failed: ${e.message}", e)
            } finally {
                isJobRunning = false
                if (!stoppedBySystem) {
                    // Finish the current job BEFORE re-arming with the same JOB_ID so JobScheduler
                    // does not treat schedule() as cancelling an in-flight job.
                    jobFinished(params, false)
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
}
