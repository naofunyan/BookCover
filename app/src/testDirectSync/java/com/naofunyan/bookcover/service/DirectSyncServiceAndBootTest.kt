package com.naofunyan.bookcover.service

import android.Manifest
import android.app.Application
import android.app.Service
import android.content.Context
import android.content.Intent
import androidx.core.content.edit
import androidx.core.net.toUri
import androidx.test.core.app.ApplicationProvider
import com.naofunyan.bookcover.MainActivity
import com.naofunyan.bookcover.data.NeoReaderRepository
import com.naofunyan.bookcover.preferences.SyncPreferences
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
import org.robolectric.shadows.ShadowPowerManager

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class DirectSyncServiceAndBootTest {

    private lateinit var app: Application
    private lateinit var context: Context
    private lateinit var prefs: SyncPreferences

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        context = app
        context.getSharedPreferences(SyncPreferences.PREFS_NAME, Context.MODE_PRIVATE)
            .edit(commit = true) { clear() }
        prefs = SyncPreferences(context)
        CoverSyncService.lastProcessedUuid = null
        CoverSyncService.lastProcessedProgressSignature = null
        BootCompletedReceiver.bootRateLimiter.reset()
        ShadowPowerManager.reset()
        Shadows.shadowOf(app).clearStartedServices()
    }

    @After
    fun tearDown() {
        ShadowPowerManager.reset()
        CoverSyncService.lastProcessedUuid = null
        CoverSyncService.lastProcessedProgressSignature = null
    }

    @Test
    fun coverSyncService_selfStopsWhenAppDisabled() {
        prefs.isAppEnabled = false
        val controller = Robolectric.buildService(CoverSyncService::class.java).create()
        val service = controller.get()

        val result = service.onStartCommand(Intent(context, CoverSyncService::class.java), 0, 1)
        assertEquals(Service.START_NOT_STICKY, result)
        assertTrue(Shadows.shadowOf(service).isStoppedBySelf)

        controller.destroy()
        assertFalse(CoverSyncService.isServiceRunning)
    }

    @Test
    fun coverSyncService_notificationIntentOpensNormalUiEvenWhenNaviBallQuickSyncEnabled() {
        prefs.isAppEnabled = true
        prefs.isNaviBallQuickSyncEnabled = true
        val controller = Robolectric.buildService(CoverSyncService::class.java).create()
        val service = controller.get()

        val notification = Shadows.shadowOf(service).lastForegroundNotification
        assertNotNull("Expected foreground notification", notification)
        val savedIntent = Shadows.shadowOf(notification.contentIntent).savedIntent
        assertEquals(Intent.ACTION_MAIN, savedIntent.action)
        assertTrue(savedIntent.hasCategory(Intent.CATEGORY_LAUNCHER))

        val activity = Robolectric.buildActivity(MainActivity::class.java).get()
        assertEquals(MainActivity.LaunchRoute.NORMAL, activity.resolveLaunchRoute(savedIntent))

        controller.destroy()
    }

    @Test
    fun coverSyncService_actionSyncStateUpdatesLastProcessedState() {
        prefs.isAppEnabled = true
        val controller = Robolectric.buildService(CoverSyncService::class.java).create()
        val service = controller.get()

        val stateIntent = Intent(context, CoverSyncService::class.java).apply {
            action = "com.naofunyan.bookcover.service.ACTION_SYNC_STATE"
            putExtra("extra_last_uuid", "book-uuid-99")
            putExtra("extra_last_progress_sig", "FOOTER:BOTTOM:PERCENT:64%:64")
        }
        val result = service.onStartCommand(stateIntent, 0, 1)
        assertEquals(Service.START_STICKY, result)
        assertEquals("book-uuid-99", CoverSyncService.lastProcessedUuid)
        assertEquals("FOOTER:BOTTOM:PERCENT:64%:64", CoverSyncService.lastProcessedProgressSignature)

        // Updating with null progress signature clears it
        val clearSigIntent = Intent(context, CoverSyncService::class.java).apply {
            action = "com.naofunyan.bookcover.service.ACTION_SYNC_STATE"
            putExtra("extra_last_uuid", "book-uuid-100")
            putExtra("extra_last_progress_sig", null as String?)
        }
        service.onStartCommand(clearSigIntent, 0, 2)
        assertEquals("book-uuid-100", CoverSyncService.lastProcessedUuid)
        assertNull(CoverSyncService.lastProcessedProgressSignature)

        controller.destroy()
    }

    @Test
    fun coverSyncService_registersAndUnregistersBothNeoReaderObservers() {
        prefs.isAppEnabled = true
        prefs.isAutoSyncEnabled = false
        val shadowResolver = Shadows.shadowOf(context.contentResolver)
        val statsUri = NeoReaderRepository.STATS_URI_STRING.toUri()
        val metadataUri = NeoReaderRepository.METADATA_URI_STRING.toUri()

        val controller = Robolectric.buildService(CoverSyncService::class.java).create()
        assertTrue(CoverSyncService.isServiceRunning)
        assertTrue(
            "Expected OnyxStatisticsModel observer registered",
            shadowResolver.getContentObservers(statsUri).isNotEmpty()
        )
        assertTrue(
            "Expected Metadata observer registered",
            shadowResolver.getContentObservers(metadataUri).isNotEmpty()
        )

        controller.destroy()
        assertFalse(CoverSyncService.isServiceRunning)
        assertTrue(
            "Expected OnyxStatisticsModel observer unregistered on destroy",
            shadowResolver.getContentObservers(statsUri).isEmpty()
        )
        assertTrue(
            "Expected Metadata observer unregistered on destroy",
            shadowResolver.getContentObservers(metadataUri).isEmpty()
        )
    }

    @Test
    fun coverSyncService_coalescesDuplicateScreenOffAndBeforeSleepBroadcasts() {
        prefs.isAppEnabled = true
        prefs.isAutoSyncEnabled = false
        val controller = Robolectric.buildService(CoverSyncService::class.java).create()

        // Advance past 1500ms from elapsedRealtime=0 so the first sleep trigger is accepted
        org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofSeconds(5))

        // First sleep broadcast acquires a WakeLock
        app.sendBroadcast(Intent("com.onyx.intent.action.ACTION_BEFORE_GOING_TO_SLEEP"))
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        val firstWakeLock = ShadowPowerManager.getLatestWakeLock()
        assertNotNull("Expected first sleep broadcast to acquire WakeLock", firstWakeLock)

        // Second duplicate sleep broadcast 200ms later (< 1500ms coalesce window) must be coalesced
        org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofMillis(200))
        app.sendBroadcast(Intent(Intent.ACTION_SCREEN_OFF))
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        assertTrue(
            "Expected duplicate sleep broadcast within 1500ms to be coalesced without creating a second WakeLock",
            ShadowPowerManager.getLatestWakeLock() === firstWakeLock
        )

        controller.destroy()
    }

    @Test
    fun coverSyncService_gatesDreamRefreshOnScreenOffUntilCoverChanges() {
        prefs.isAppEnabled = true
        prefs.isAutoSyncEnabled = false
        val shadowApp = Shadows.shadowOf(app)
        shadowApp.clearBroadcastIntents()
        fun dreamRefreshCount(): Int = runCatching {
            shadowApp.broadcastIntents.toList().count { it.action == "onyx_dream_refresh" }
        }.getOrDefault(0)

        val controller = Robolectric.buildService(CoverSyncService::class.java).create()
        org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofSeconds(5))

        // 1. Sleep with no cover ever synced -> no onyx_dream_refresh broadcast
        app.sendBroadcast(Intent(Intent.ACTION_SCREEN_OFF))
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        Thread.sleep(150L)
        assertEquals("Should not broadcast onyx_dream_refresh when no cover changed", 0, dreamRefreshCount())

        // 2. Record a new synced cover -> next screen-off broadcasts onyx_dream_refresh once
        prefs.recordSuccessfulSync(
            uuid = "book-1",
            title = "Dune",
            cacheKey = "key-1",
            timestampMillis = 1_700_000_001_000L,
            writeMethod = "Direct",
            mediaUri = null
        )
        org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofSeconds(5))
        app.sendBroadcast(Intent(Intent.ACTION_SCREEN_OFF))
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        val deadline = System.currentTimeMillis() + 2000L
        while (System.currentTimeMillis() < deadline && dreamRefreshCount() == 0) {
            Thread.sleep(15L)
        }
        assertEquals(
            "Expected exactly one onyx_dream_refresh after a new cover was written",
            1,
            dreamRefreshCount()
        )

        // 3. Repeated screen-off with the same unchanged cover -> no redundant E-Ink flash
        org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofSeconds(5))
        app.sendBroadcast(Intent(Intent.ACTION_SCREEN_OFF))
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        Thread.sleep(150L)
        assertEquals(
            "Should not re-broadcast onyx_dream_refresh when cover did not change since last sleep",
            1,
            dreamRefreshCount()
        )

        controller.destroy()
    }

    @Test
    @Config(sdk = [29])
    fun bootCompletedReceiver_enforcesActionAndPreferenceAndStorageGuards() {
        val receiver = BootCompletedReceiver()
        val shadowApp = Shadows.shadowOf(app)

        // 1. Non-boot action ignored even when everything is enabled
        prefs.isAppEnabled = true
        prefs.isAutoSyncEnabled = true
        shadowApp.grantPermissions(
            Manifest.permission.READ_EXTERNAL_STORAGE,
            Manifest.permission.WRITE_EXTERNAL_STORAGE
        )
        receiver.onReceive(context, Intent(Intent.ACTION_VIEW))
        assertNull(shadowApp.nextStartedService)

        // 2. Disabled auto-sync ignored
        prefs.isAutoSyncEnabled = false
        receiver.onReceive(context, Intent(Intent.ACTION_BOOT_COMPLETED))
        assertNull(shadowApp.nextStartedService)

        // 3. Missing storage permission ignored
        prefs.isAutoSyncEnabled = true
        shadowApp.denyPermissions(
            Manifest.permission.READ_EXTERNAL_STORAGE,
            Manifest.permission.WRITE_EXTERNAL_STORAGE
        )
        receiver.onReceive(context, Intent(Intent.ACTION_BOOT_COMPLETED))
        assertNull(shadowApp.nextStartedService)

        // 4. Disabled app ignored
        prefs.isAppEnabled = false
        shadowApp.grantPermissions(
            Manifest.permission.READ_EXTERNAL_STORAGE,
            Manifest.permission.WRITE_EXTERNAL_STORAGE
        )
        receiver.onReceive(context, Intent(Intent.ACTION_BOOT_COMPLETED))
        assertNull(shadowApp.nextStartedService)

        // 5. All guards satisfied => starts CoverSyncService with extra_from_boot=true
        prefs.isAppEnabled = true
        prefs.isAutoSyncEnabled = true
        shadowApp.grantPermissions(
            Manifest.permission.READ_EXTERNAL_STORAGE,
            Manifest.permission.WRITE_EXTERNAL_STORAGE
        )
        receiver.onReceive(context, Intent("android.intent.action.QUICKBOOT_POWERON"))
        val started = shadowApp.nextStartedService
        assertNotNull("Expected CoverSyncService to start on boot", started)
        assertEquals(CoverSyncService::class.java.name, started.component?.className)
        assertTrue(started.getBooleanExtra("extra_from_boot", false))

        // 6. Immediate duplicate QUICKBOOT_POWERON spam is rate-limited
        receiver.onReceive(context, Intent("com.htc.intent.action.QUICKBOOT_POWERON"))
        assertNull("Rapid duplicate boot broadcast must be rate-limited", shadowApp.nextStartedService)
    }

    @Test
    fun coverSyncService_actionSyncReaderSourcesReturnsStartStickyCleanly() {
        prefs.isAppEnabled = true
        val controller = Robolectric.buildService(CoverSyncService::class.java).create()
        val service = controller.get()

        val intent = Intent(context, CoverSyncService::class.java).apply {
            action = CoverSyncService.ACTION_SYNC_READER_SOURCES
        }
        val result = service.onStartCommand(intent, 0, 1)
        assertEquals(Service.START_STICKY, result)

        controller.destroy()
    }

    @Test
    fun coverSyncService_rateLimitsSpoofedBeforeSleepAndSleepSaveWhileKeepingOsScreenOffWorking() {
        prefs.isAppEnabled = true
        prefs.isAutoSyncEnabled = false
        val controller = Robolectric.buildService(CoverSyncService::class.java).create()
        val service = controller.get()

        org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofSeconds(10))

        fun waitUntilReleased(lock: android.os.PowerManager.WakeLock) {
            val deadline = System.currentTimeMillis() + 2_000L
            while (lock.isHeld && System.currentTimeMillis() < deadline) {
                Thread.sleep(10L)
            }
            Thread.sleep(30L)
        }

        // 1. First custom BEFORE_GOING_TO_SLEEP broadcast acquires a WakeLock
        app.sendBroadcast(Intent(AutoSyncRuntime.ACTION_BEFORE_GOING_TO_SLEEP))
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        val firstWakeLock = ShadowPowerManager.getLatestWakeLock()
        assertNotNull("Expected initial sleep broadcast to acquire WakeLock", firstWakeLock)

        // Advance 2s (past 1.5s coalesce, within 5s rate limit) -> rate-limited even after sleepSyncJob finishes
        waitUntilReleased(firstWakeLock)
        org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofMillis(2000))
        app.sendBroadcast(Intent(AutoSyncRuntime.ACTION_BEFORE_GOING_TO_SLEEP))
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        assertTrue(
            "Spoofed BEFORE_GOING_TO_SLEEP within 5s rate limit must NOT acquire a second WakeLock",
            ShadowPowerManager.getLatestWakeLock() === firstWakeLock
        )

        // 2. Rapid spoofed DOCUMENT_SAVED during sleep window: first succeeds, 2nd within 2s is rate-limited
        app.sendBroadcast(Intent(AutoSyncRuntime.ACTION_DOCUMENT_SAVED))
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        val saveWakeLock = ShadowPowerManager.getLatestWakeLock()
        assertNotNull(saveWakeLock)
        assertFalse("Expected first sleep-window save to acquire a WakeLock", saveWakeLock === firstWakeLock)
        waitUntilReleased(saveWakeLock)

        org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofMillis(500))
        app.sendBroadcast(Intent(AutoSyncRuntime.ACTION_DOCUMENT_SAVED))
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        assertTrue(
            "Rapid spoofed DOCUMENT_SAVED within 2s rate limit must NOT acquire another WakeLock",
            ShadowPowerManager.getLatestWakeLock() === saveWakeLock
        )

        // 3. OS-protected Intent.ACTION_SCREEN_OFF is NOT blocked by the BEFORE_GOING_TO_SLEEP rate limit
        service.broadcastRateLimiter.reset()
        org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofSeconds(1))
        app.sendBroadcast(Intent(AutoSyncRuntime.ACTION_BEFORE_GOING_TO_SLEEP))
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        val beforeSleepLock = ShadowPowerManager.getLatestWakeLock()
        assertFalse("Expected BEFORE_GOING_TO_SLEEP after reset to acquire a fresh WakeLock", beforeSleepLock === saveWakeLock)
        waitUntilReleased(beforeSleepLock)

        // Advance past 1500ms coalesce window (still < 5s BEFORE_SLEEP cooldown) and send OS ACTION_SCREEN_OFF
        org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofMillis(2000))
        app.sendBroadcast(Intent(Intent.ACTION_SCREEN_OFF))
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        val screenOffLock = ShadowPowerManager.getLatestWakeLock()
        assertFalse(
            "OS-protected ACTION_SCREEN_OFF after coalesce window must still acquire a WakeLock",
            screenOffLock === beforeSleepLock
        )
        waitUntilReleased(screenOffLock)

        controller.destroy()
    }
}
