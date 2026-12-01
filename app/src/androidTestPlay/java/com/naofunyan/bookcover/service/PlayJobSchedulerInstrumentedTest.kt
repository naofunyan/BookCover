package com.naofunyan.bookcover.service

import android.app.job.JobInfo
import android.app.job.JobScheduler
import android.content.Context
import android.os.Build
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.naofunyan.bookcover.data.NeoReaderRepository
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PlayJobSchedulerInstrumentedTest {

    private lateinit var context: Context
    private lateinit var jobScheduler: JobScheduler
    private var wasPreviouslyScheduled: Boolean = false

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        jobScheduler = context.getSystemService(JobScheduler::class.java)
        wasPreviouslyScheduled = ContentTriggerSyncJobService.isScheduled(context)
        ContentTriggerSyncJobService.cancel(context)
    }

    @After
    fun tearDown() {
        if (wasPreviouslyScheduled) {
            ContentTriggerSyncJobService.schedule(context)
        } else {
            ContentTriggerSyncJobService.cancel(context)
        }
    }

    @Test
    fun scheduleAndCancel_registersRealOsJob3001WithBothNeoReaderUrisAndHighPriority() {
        assertFalse(ContentTriggerSyncJobService.isScheduled(context))
        assertNull(jobScheduler.getPendingJob(ContentTriggerSyncJobService.JOB_ID))

        assertTrue(ContentTriggerSyncJobService.schedule(context))
        assertTrue(ContentTriggerSyncJobService.isScheduled(context))

        val pending = jobScheduler.getPendingJob(ContentTriggerSyncJobService.JOB_ID)
        assertNotNull("Expected real OS JobScheduler to return JobInfo for JOB_ID 3001", pending)
        assertEquals(ContentTriggerSyncJobService.JOB_ID, pending!!.id)
        assertEquals(ContentTriggerSyncJobService::class.java.name, pending.service.className)
        assertEquals(ContentTriggerSyncJobService.TRIGGER_UPDATE_DELAY_MS, pending.triggerContentUpdateDelay)
        assertEquals(ContentTriggerSyncJobService.TRIGGER_MAX_DELAY_MS, pending.triggerContentMaxDelay)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            assertEquals(JobInfo.PRIORITY_HIGH, pending.priority)
        }

        val uris = pending.triggerContentUris?.map { it.uri.toString() }.orEmpty()
        assertTrue("Expected OnyxStatisticsModel trigger URI in $uris", NeoReaderRepository.STATS_URI_STRING in uris)
        assertTrue("Expected Metadata trigger URI in $uris", NeoReaderRepository.METADATA_URI_STRING in uris)

        ContentTriggerSyncJobService.cancel(context)
        assertFalse(ContentTriggerSyncJobService.isScheduled(context))
        assertNull(jobScheduler.getPendingJob(ContentTriggerSyncJobService.JOB_ID))
    }
}
