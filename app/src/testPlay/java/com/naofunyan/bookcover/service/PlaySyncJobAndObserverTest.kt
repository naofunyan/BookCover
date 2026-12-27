package com.naofunyan.bookcover.service

import android.app.Application
import android.app.job.JobInfo
import android.app.job.JobScheduler
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.provider.DocumentsContract
import androidx.core.content.edit
import androidx.core.net.toUri
import androidx.test.core.app.ApplicationProvider
import com.naofunyan.bookcover.data.NeoReaderRepository
import com.naofunyan.bookcover.data.ReaderSourceIds
import com.naofunyan.bookcover.preferences.SyncPreferences
import com.naofunyan.bookcover.storage.SafStorageAccessor
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class PlaySyncJobAndObserverTest {

    private lateinit var app: Application
    private lateinit var context: Context
    private lateinit var prefs: SyncPreferences
    private lateinit var jobScheduler: JobScheduler

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        context = app
        context.getSharedPreferences(SyncPreferences.PREFS_NAME, Context.MODE_PRIVATE)
            .edit(commit = true) { clear() }
        prefs = SyncPreferences(context)
        jobScheduler = context.getSystemService(JobScheduler::class.java)
        ContentTriggerSyncJobService.cancel(context)
        PlayLiveAutoSyncObserver.stop(context)
        PlayLiveAutoSyncObserver.lastProcessedUuid = null
        PlayLiveAutoSyncObserver.lastProcessedProgressSignature = null
        Shadows.shadowOf(app).clearStartedServices()
    }

    @After
    fun tearDown() {
        ContentTriggerSyncJobService.cancel(context)
        PlayLiveAutoSyncObserver.stop(context)
        ForegroundReaderTracker.stop(context, clearObserved = true)
        PlayLiveAutoSyncObserver.lastProcessedUuid = null
        PlayLiveAutoSyncObserver.lastProcessedProgressSignature = null
    }

    @Test
    fun scheduleAndCancel_configuresJob3001WithBothNeoReaderUrisAndHighPriority() {
        assertFalse(ContentTriggerSyncJobService.isScheduled(context))

        assertTrue(ContentTriggerSyncJobService.schedule(context))
        assertTrue(ContentTriggerSyncJobService.isScheduled(context))

        val jobInfo = jobScheduler.getPendingJob(ContentTriggerSyncJobService.JOB_ID)
        assertNotNull(jobInfo)
        assertEquals(ContentTriggerSyncJobService.JOB_ID, jobInfo!!.id)
        assertEquals(ContentTriggerSyncJobService::class.java.name, jobInfo.service.className)
        assertEquals(JobInfo.PRIORITY_HIGH, jobInfo.priority)
        assertEquals(ContentTriggerSyncJobService.TRIGGER_UPDATE_DELAY_MS, jobInfo.triggerContentUpdateDelay)
        assertEquals(ContentTriggerSyncJobService.TRIGGER_MAX_DELAY_MS, jobInfo.triggerContentMaxDelay)

        val uris = jobInfo.triggerContentUris?.map { it.uri.toString() }.orEmpty()
        assertTrue("Expected STATS_URI_STRING in trigger URIs: $uris", NeoReaderRepository.STATS_URI_STRING in uris)
        assertTrue("Expected METADATA_URI_STRING in trigger URIs: $uris", NeoReaderRepository.METADATA_URI_STRING in uris)

        ContentTriggerSyncJobService.cancel(context)
        assertFalse(ContentTriggerSyncJobService.isScheduled(context))
        assertNull(jobScheduler.getPendingJob(ContentTriggerSyncJobService.JOB_ID))
    }

    @Test
    fun contentTriggerSyncJobService_ignoresWhenDisabledAndRearmsWhenEnabled() {
        val controller = Robolectric.buildService(ContentTriggerSyncJobService::class.java).create()
        val service = controller.get()

        // Disabled => onStartJob returns false and does not arm live observer
        prefs.isAppEnabled = true
        prefs.isAutoSyncEnabled = false
        assertFalse(service.onStartJob(null))
        assertFalse(PlayLiveAutoSyncObserver.isActive)
        assertFalse(service.onStopJob(null))

        // Enabled => onStartJob returns true, arms PlayLiveAutoSyncObserver, finishes, and re-arms JOB_ID=3001
        prefs.isAppEnabled = true
        prefs.isAutoSyncEnabled = true
        assertFalse(ContentTriggerSyncJobService.isScheduled(context))

        assertTrue(service.onStartJob(null))
        assertTrue("Expected PlayLiveAutoSyncObserver to be armed by job start", PlayLiveAutoSyncObserver.isActive)

        // Wait briefly for IO coroutine to finish and re-arm the TriggerContentUri job
        val deadline = System.currentTimeMillis() + 1500L
        while (System.currentTimeMillis() < deadline && !ContentTriggerSyncJobService.isScheduled(context)) {
            Thread.sleep(10L)
        }
        assertTrue("Expected JobScheduler job 3001 to be re-armed after job completion", ContentTriggerSyncJobService.isScheduled(context))
        assertTrue(service.onStopJob(null))

        controller.destroy()
    }

    @Test
    fun playLiveAutoSyncObserver_lifecycleAndSharedProcessedState() {
        val shadowResolver = Shadows.shadowOf(context.contentResolver)
        val statsUri = NeoReaderRepository.STATS_URI_STRING.toUri()
        val metadataUri = NeoReaderRepository.METADATA_URI_STRING.toUri()

        // Does not start when auto-sync is OFF
        prefs.isAppEnabled = true
        prefs.isAutoSyncEnabled = false
        PlayLiveAutoSyncObserver.ensureRunning(context)
        assertFalse(PlayLiveAutoSyncObserver.isActive)

        // Starts and registers both ContentObservers when enabled + auto-sync ON
        prefs.isAutoSyncEnabled = true
        PlayLiveAutoSyncObserver.ensureRunning(context)
        assertTrue(PlayLiveAutoSyncObserver.isActive)
        assertTrue(shadowResolver.getContentObservers(statsUri).isNotEmpty())
        assertTrue(shadowResolver.getContentObservers(metadataUri).isNotEmpty())

        // Shared processed state updates on PlayLiveAutoSyncObserver
        PlayLiveAutoSyncObserver.updateProcessedState("play-book-7", "EDGE_BAR:BOTTOM:45")
        assertEquals("play-book-7", PlayLiveAutoSyncObserver.lastProcessedUuid)
        assertEquals("EDGE_BAR:BOTTOM:45", PlayLiveAutoSyncObserver.lastProcessedProgressSignature)

        // Stop cleans up observers and marks inactive
        PlayLiveAutoSyncObserver.stop(context)
        assertFalse(PlayLiveAutoSyncObserver.isActive)
        assertTrue(shadowResolver.getContentObservers(statsUri).isEmpty())
        assertTrue(shadowResolver.getContentObservers(metadataUri).isEmpty())
    }

    @Test
    fun playLiveAutoSyncObserver_gatesDreamRefreshOnScreenOffUntilCoverChanges() {
        prefs.isAppEnabled = true
        prefs.isAutoSyncEnabled = true
        val shadowApp = Shadows.shadowOf(app)
        shadowApp.clearBroadcastIntents()
        fun dreamRefreshCount(): Int = runCatching {
            shadowApp.broadcastIntents.toList().count { it.action == "onyx_dream_refresh" }
        }.getOrDefault(0)

        PlayLiveAutoSyncObserver.ensureRunning(context)
        assertTrue(PlayLiveAutoSyncObserver.isActive)
        org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofSeconds(5))

        // 1. Sleep with no cover synced -> no onyx_dream_refresh
        app.sendBroadcast(Intent(Intent.ACTION_SCREEN_OFF))
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        Thread.sleep(150L)
        assertEquals(0, dreamRefreshCount())

        // 2. Record a new synced cover -> next screen-off broadcasts onyx_dream_refresh once
        prefs.recordSuccessfulSync(
            uuid = "play-book-1",
            title = "Foundation",
            cacheKey = "play-key-1",
            timestampMillis = 1_700_000_002_000L,
            writeMethod = "MediaStore",
            mediaUri = "content://media/external/images/media/1"
        )
        org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofSeconds(5))
        app.sendBroadcast(Intent(Intent.ACTION_SCREEN_OFF))
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        val deadline = System.currentTimeMillis() + 2000L
        while (System.currentTimeMillis() < deadline && dreamRefreshCount() == 0) {
            Thread.sleep(15L)
        }
        assertEquals(1, dreamRefreshCount())

        // 3. Repeated sleep with unchanged cover -> no redundant broadcast
        org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofSeconds(5))
        app.sendBroadcast(Intent(Intent.ACTION_SCREEN_OFF))
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        Thread.sleep(150L)
        assertEquals(1, dreamRefreshCount())
    }

    @Test
    fun playBootReceiver_rearmsJobAndLiveObserverWithoutStartingAnyForegroundService() {
        val receiver = BootCompletedReceiver()
        val shadowApp = Shadows.shadowOf(app)

        // Non-boot action ignored
        prefs.isAppEnabled = true
        prefs.isAutoSyncEnabled = true
        receiver.onReceive(context, Intent(Intent.ACTION_VIEW))
        assertFalse(ContentTriggerSyncJobService.isScheduled(context))
        assertFalse(PlayLiveAutoSyncObserver.isActive)

        // Disabled auto-sync ignored
        prefs.isAutoSyncEnabled = false
        receiver.onReceive(context, Intent(Intent.ACTION_BOOT_COMPLETED))
        assertFalse(ContentTriggerSyncJobService.isScheduled(context))
        assertFalse(PlayLiveAutoSyncObserver.isActive)

        // Enabled + QUICKBOOT_POWERON => arms JobScheduler + PlayLiveAutoSyncObserver, ZERO started services
        prefs.isAutoSyncEnabled = true
        receiver.onReceive(context, Intent("android.intent.action.QUICKBOOT_POWERON"))
        assertTrue(ContentTriggerSyncJobService.isScheduled(context))
        assertTrue(PlayLiveAutoSyncObserver.isActive)
        assertNull("Play flavor must NEVER start any Foreground Service on boot", shadowApp.nextStartedService)

        // MY_PACKAGE_REPLACED also re-arms cleanly
        ContentTriggerSyncJobService.cancel(context)
        PlayLiveAutoSyncObserver.stop(context)
        receiver.onReceive(context, Intent(Intent.ACTION_MY_PACKAGE_REPLACED))
        assertTrue(ContentTriggerSyncJobService.isScheduled(context))
        assertTrue(PlayLiveAutoSyncObserver.isActive)
        assertNull(shadowApp.nextStartedService)
    }

    @Test
    fun playLiveAutoSyncObserver_rateLimitsSpoofedBeforeSleepAndResetsOnStop() {
        prefs.isAppEnabled = true
        prefs.isAutoSyncEnabled = true
        PlayLiveAutoSyncObserver.ensureRunning(context)
        assertTrue(PlayLiveAutoSyncObserver.isActive)

        org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofSeconds(10))

        // First BEFORE_GOING_TO_SLEEP passes and consumes the 5s BEFORE_SLEEP bucket
        app.sendBroadcast(Intent(AutoSyncRuntime.ACTION_BEFORE_GOING_TO_SLEEP))
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        assertFalse(
            "Expected BEFORE_GOING_TO_SLEEP cooldown bucket to be consumed",
            PlayLiveAutoSyncObserver.broadcastRateLimiter.tryAcquireBeforeSleep()
        )

        // Stopping PlayLiveAutoSyncObserver resets its broadcast rate limiter cleanly
        PlayLiveAutoSyncObserver.stop(context)
        assertTrue(
            "Expected broadcastRateLimiter to reset on stop()",
            PlayLiveAutoSyncObserver.broadcastRateLimiter.tryAcquireBeforeSleep()
        )
    }

    @Test
    fun playLiveAutoSyncObserver_resetsBeforeSleepRateLimiterOnScreenOn() {
        prefs.isAppEnabled = true
        prefs.isAutoSyncEnabled = true
        PlayLiveAutoSyncObserver.ensureRunning(context)
        assertTrue(PlayLiveAutoSyncObserver.isActive)

        org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofSeconds(10))

        app.sendBroadcast(Intent(AutoSyncRuntime.ACTION_BEFORE_GOING_TO_SLEEP))
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        assertFalse(
            "Expected BEFORE_GOING_TO_SLEEP cooldown bucket to be consumed",
            PlayLiveAutoSyncObserver.broadcastRateLimiter.tryAcquireBeforeSleep()
        )

        app.sendBroadcast(Intent(Intent.ACTION_SCREEN_ON))
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        assertTrue(
            "Expected ACTION_SCREEN_ON to reset BEFORE_SLEEP cooldown bucket for next lock cycle",
            PlayLiveAutoSyncObserver.broadcastRateLimiter.tryAcquireBeforeSleep()
        )
    }

    @Test
    fun playLiveAutoSyncObserver_rateLimitsSystemGoingToSleepAndManagesKoReaderWatchLifecycle() {
        val koReaderTreeUri = DocumentsContract.buildTreeDocumentUri(
            "com.android.externalstorage.documents",
            "primary:koreader"
        )
        context.getSharedPreferences(SafStorageAccessor.PREFS_NAME, Context.MODE_PRIVATE)
            .edit(commit = true) { clear() }
        val safAccessor = SafStorageAccessor(context)
        context.contentResolver.takePersistableUriPermission(
            koReaderTreeUri,
            Intent.FLAG_GRANT_READ_URI_PERMISSION
        )
        safAccessor.addTreeUri(koReaderTreeUri)

        prefs.isAppEnabled = true
        prefs.isAutoSyncEnabled = true
        prefs.setReaderSourceEnabled(ReaderSourceIds.KOREADER, true)
        PlayLiveAutoSyncObserver.ensureRunning(context)
        assertTrue(PlayLiveAutoSyncObserver.isActive)
        assertFalse(PlayLiveAutoSyncObserver.isKoReaderWatchActive)

        // Switching to KOReader starts foreground watch
        app.sendBroadcast(
            Intent(AutoSyncRuntime.ACTION_ONYX_TOP_COMPONENT_CHANGE).apply {
                putExtra(
                    "args_component",
                    ComponentName("org.koreader.launcher", "org.koreader.launcher.MainActivity")
                )
            }
        )
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        assertTrue(
            "Expected KOReader foreground watch to activate on KOReader top component change",
            PlayLiveAutoSyncObserver.isKoReaderWatchActive
        )

        // Switching away stops foreground watch
        app.sendBroadcast(
            Intent(AutoSyncRuntime.ACTION_ONYX_TOP_COMPONENT_CHANGE).apply {
                putExtra("args_component", ComponentName("com.onyx", "com.onyx.StartupActivity"))
            }
        )
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        assertFalse(
            "Expected KOReader foreground watch to stop when leaving KOReader",
            PlayLiveAutoSyncObserver.isKoReaderWatchActive
        )

        // Switching back to KOReader restarts watch, and ONYX_SYSTEM_GOING_TO_SLEEP stops it & consumes pre-sleep cooldown
        org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofSeconds(10))
        app.sendBroadcast(
            Intent(AutoSyncRuntime.ACTION_ONYX_TOP_COMPONENT_CHANGE).apply {
                putExtra(
                    "args_component",
                    ComponentName("org.koreader.launcher", "org.koreader.launcher.MainActivity")
                )
            }
        )
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        assertTrue(PlayLiveAutoSyncObserver.isKoReaderWatchActive)

        app.sendBroadcast(Intent(AutoSyncRuntime.ACTION_ONYX_SYSTEM_GOING_TO_SLEEP))
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        assertFalse(
            "Expected KOReader foreground watch to stop on ONYX_SYSTEM_GOING_TO_SLEEP",
            PlayLiveAutoSyncObserver.isKoReaderWatchActive
        )
        assertFalse(
            "Expected ONYX_SYSTEM_GOING_TO_SLEEP to consume BEFORE_SLEEP cooldown bucket",
            PlayLiveAutoSyncObserver.broadcastRateLimiter.tryAcquireBeforeSleep()
        )
    }

    @Test
    fun playLiveAutoSyncObserver_managesReadestWatchLifecycle() {
        val picturesTreeUri = DocumentsContract.buildTreeDocumentUri(
            SafStorageAccessor.EXTERNAL_STORAGE_AUTHORITY,
            "primary:Pictures"
        )
        context.getSharedPreferences(SafStorageAccessor.PREFS_NAME, Context.MODE_PRIVATE)
            .edit(commit = true) { clear() }
        val safAccessor = SafStorageAccessor(context)
        context.contentResolver.takePersistableUriPermission(
            picturesTreeUri,
            Intent.FLAG_GRANT_READ_URI_PERMISSION
        )
        safAccessor.addTreeUri(picturesTreeUri)

        prefs.isAppEnabled = true
        prefs.isAutoSyncEnabled = true
        prefs.setReaderSourceEnabled(ReaderSourceIds.READEST, true)
        PlayLiveAutoSyncObserver.ensureRunning(context)
        assertTrue(PlayLiveAutoSyncObserver.isActive)
        assertFalse(PlayLiveAutoSyncObserver.isReadestWatchActive)

        // Switching to Readest starts foreground watch
        app.sendBroadcast(
            Intent(AutoSyncRuntime.ACTION_ONYX_TOP_COMPONENT_CHANGE).apply {
                putExtra(
                    "args_component",
                    ComponentName("com.bilingify.readest", "com.bilingify.readest.MainActivity")
                )
            }
        )
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        assertTrue(
            "Expected Readest foreground watch to activate on Readest top component change",
            PlayLiveAutoSyncObserver.isReadestWatchActive
        )

        // Switching away stops Readest foreground watch
        app.sendBroadcast(
            Intent(AutoSyncRuntime.ACTION_ONYX_TOP_COMPONENT_CHANGE).apply {
                putExtra("args_component", ComponentName("com.onyx", "com.onyx.StartupActivity"))
            }
        )
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        assertFalse(
            "Expected Readest foreground watch to stop when leaving Readest",
            PlayLiveAutoSyncObserver.isReadestWatchActive
        )

        // Switching back restarts watch, and ONYX_SYSTEM_GOING_TO_SLEEP stops it
        org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofSeconds(10))
        app.sendBroadcast(
            Intent(AutoSyncRuntime.ACTION_ONYX_TOP_COMPONENT_CHANGE).apply {
                putExtra(
                    "args_component",
                    ComponentName("com.bilingify.readest", "com.bilingify.readest.MainActivity")
                )
            }
        )
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        assertTrue(PlayLiveAutoSyncObserver.isReadestWatchActive)

        app.sendBroadcast(Intent(AutoSyncRuntime.ACTION_ONYX_SYSTEM_GOING_TO_SLEEP))
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        assertFalse(
            "Expected Readest foreground watch to stop on ONYX_SYSTEM_GOING_TO_SLEEP",
            PlayLiveAutoSyncObserver.isReadestWatchActive
        )

        PlayLiveAutoSyncObserver.stop(context)
        assertFalse(PlayLiveAutoSyncObserver.isReadestWatchActive)
    }

    @Test
    fun playLiveAutoSyncObserver_recordsObservedReaderIgnoresNonReadersAndDoesNotStarveReaderSwitch() {
        prefs.isAppEnabled = true
        prefs.isAutoSyncEnabled = true
        prefs.setReaderSourceEnabled(ReaderSourceIds.READEST, true)
        PlayLiveAutoSyncObserver.ensureRunning(context)
        assertTrue(PlayLiveAutoSyncObserver.isActive)
        assertNull(prefs.loadObservedForegroundReader())

        // 1. Launcher broadcast consumes appSwitchLimiter, must NOT record observed reader
        app.sendBroadcast(
            Intent(AutoSyncRuntime.ACTION_ONYX_TOP_COMPONENT_CHANGE).apply {
                putExtra("args_component", ComponentName("com.onyx", "com.onyx.StartupActivity"))
            }
        )
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        assertNull(prefs.loadObservedForegroundReader())
        assertFalse(
            "Expected Launcher broadcast to consume appSwitchLimiter",
            PlayLiveAutoSyncObserver.broadcastRateLimiter.tryAcquireAppSwitch()
        )

        // 2. Immediate Readest switch (inside 500ms cooldown!) must still record & acquire reader limiter
        app.sendBroadcast(
            Intent(AutoSyncRuntime.ACTION_ONYX_TOP_COMPONENT_CHANGE).apply {
                putExtra(
                    "args_component",
                    ComponentName("com.bilingify.readest", "com.bilingify.readest.MainActivity")
                )
            }
        )
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        assertEquals("com.bilingify.readest", prefs.loadObservedForegroundReader()?.packageName)
        assertFalse(
            "Expected Readest broadcast to consume readerForegroundSwitchLimiter independently",
            PlayLiveAutoSyncObserver.broadcastRateLimiter.tryAcquireReaderForegroundSwitch()
        )

        // 3. DreamActivity and BookCover UI must NOT overwrite observed reader
        app.sendBroadcast(
            Intent(AutoSyncRuntime.ACTION_ONYX_TOP_COMPONENT_CHANGE).apply {
                putExtra("args_component", ComponentName("com.onyx", "android.service.dreams.DreamActivity"))
            }
        )
        app.sendBroadcast(
            Intent(AutoSyncRuntime.ACTION_ONYX_TOP_COMPONENT_CHANGE).apply {
                putExtra(
                    "args_component",
                    ComponentName("com.naofunyan.bookcover", "com.naofunyan.bookcover.MainActivity")
                )
            }
        )
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        assertEquals("com.bilingify.readest", prefs.loadObservedForegroundReader()?.packageName)

        // 4. Stopping observer clears stale observed foreground reader
        PlayLiveAutoSyncObserver.stop(context)
        assertNull(prefs.loadObservedForegroundReader())
    }

    @Test
    fun playLiveAutoSyncObserver_activatesReadestWatchWhenOnlyBookFolderIsGranted() {
        val booksTreeUri = DocumentsContract.buildTreeDocumentUri(
            SafStorageAccessor.EXTERNAL_STORAGE_AUTHORITY,
            "primary:Books"
        )
        context.getSharedPreferences(SafStorageAccessor.PREFS_NAME, Context.MODE_PRIVATE)
            .edit(commit = true) { clear() }
        val safAccessor = SafStorageAccessor(context)
        context.contentResolver.takePersistableUriPermission(
            booksTreeUri,
            Intent.FLAG_GRANT_READ_URI_PERMISSION
        )
        safAccessor.addTreeUri(booksTreeUri)

        prefs.isAppEnabled = true
        prefs.isAutoSyncEnabled = true
        prefs.setReaderSourceEnabled(ReaderSourceIds.READEST, true)
        PlayLiveAutoSyncObserver.ensureRunning(context)
        assertTrue(PlayLiveAutoSyncObserver.isActive)
        assertFalse(PlayLiveAutoSyncObserver.isReadestWatchActive)

        app.sendBroadcast(
            Intent(AutoSyncRuntime.ACTION_ONYX_TOP_COMPONENT_CHANGE).apply {
                putExtra(
                    "args_component",
                    ComponentName("com.bilingify.readest", "com.bilingify.readest.MainActivity")
                )
            }
        )
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        assertTrue(
            "Expected Readest watch to activate using granted book folder without /Pictures",
            PlayLiveAutoSyncObserver.isReadestWatchActive
        )

        PlayLiveAutoSyncObserver.stop(context)
        assertFalse(PlayLiveAutoSyncObserver.isReadestWatchActive)
    }

    @Test
    fun playLiveAutoSyncObserver_stopPreservesObservedReaderWhileForegroundTrackerIsActive() {
        prefs.isAppEnabled = true
        prefs.isAutoSyncEnabled = true
        ForegroundReaderTracker.start(context)
        PlayLiveAutoSyncObserver.ensureRunning(context)

        prefs.recordObservedForegroundReader("com.bilingify.readest", synchronous = true)
        PlayLiveAutoSyncObserver.stop(context)

        assertEquals(
            "Observed foreground reader must stay intact while ForegroundReaderTracker is active",
            "com.bilingify.readest",
            prefs.loadObservedForegroundReader()?.packageName
        )
    }
}
