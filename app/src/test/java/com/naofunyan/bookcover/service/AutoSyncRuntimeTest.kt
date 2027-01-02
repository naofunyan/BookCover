package com.naofunyan.bookcover.service

import android.app.Application
import android.content.ComponentName
import android.content.Intent
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.atomic.AtomicLong

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
@OptIn(ExperimentalCoroutinesApi::class)
class AutoSyncRuntimeTest {

    @Test
    fun testIsInSleepProgressWindow() {
        assertTrue(
            "Non-interactive screen must always count as sleep window",
            AutoSyncRuntime.isInSleepProgressWindow(
                isScreenInteractive = false,
                nowElapsedMs = 10_000L,
                lastSleepTriggerElapsedMs = 0L
            )
        )
        assertFalse(
            "Interactive screen with no prior sleep trigger is not in sleep window",
            AutoSyncRuntime.isInSleepProgressWindow(
                isScreenInteractive = true,
                nowElapsedMs = 10_000L,
                lastSleepTriggerElapsedMs = 0L
            )
        )
        assertTrue(
            "Interactive screen shortly after ACTION_BEFORE_GOING_TO_SLEEP stays in sleep window",
            AutoSyncRuntime.isInSleepProgressWindow(
                isScreenInteractive = true,
                nowElapsedMs = 12_000L,
                lastSleepTriggerElapsedMs = 10_000L
            )
        )
        assertTrue(
            "Boundary of SLEEP_FLUSH_WINDOW_MS stays inclusive",
            AutoSyncRuntime.isInSleepProgressWindow(
                isScreenInteractive = true,
                nowElapsedMs = 10_000L + AutoSyncRuntime.SLEEP_FLUSH_WINDOW_MS,
                lastSleepTriggerElapsedMs = 10_000L
            )
        )
        assertFalse(
            "Expired sleep window must return false when interactive",
            AutoSyncRuntime.isInSleepProgressWindow(
                isScreenInteractive = true,
                nowElapsedMs = 10_000L + AutoSyncRuntime.SLEEP_FLUSH_WINDOW_MS + 1L,
                lastSleepTriggerElapsedMs = 10_000L
            )
        )
    }

    @Test
    fun testShouldCoalesceSleepEvent() {
        assertTrue(
            "Active sleep sync must coalesce additional sleep events",
            AutoSyncRuntime.shouldCoalesceSleepEvent(
                action = Intent.ACTION_SCREEN_OFF,
                lastSleepAction = AutoSyncRuntime.ACTION_BEFORE_GOING_TO_SLEEP,
                nowElapsedMs = 2_000L,
                lastSleepTriggerElapsedMs = 1_500L,
                isSleepSyncActive = true
            )
        )
        assertTrue(
            "Duplicate identical sleep action within coalesce window must be coalesced",
            AutoSyncRuntime.shouldCoalesceSleepEvent(
                action = Intent.ACTION_SCREEN_OFF,
                lastSleepAction = Intent.ACTION_SCREEN_OFF,
                nowElapsedMs = 2_000L,
                lastSleepTriggerElapsedMs = 1_500L,
                isSleepSyncActive = false
            )
        )
        assertFalse(
            "ACTION_SCREEN_OFF must not be dropped if ACTION_BEFORE_GOING_TO_SLEEP finished early",
            AutoSyncRuntime.shouldCoalesceSleepEvent(
                action = Intent.ACTION_SCREEN_OFF,
                lastSleepAction = AutoSyncRuntime.ACTION_BEFORE_GOING_TO_SLEEP,
                nowElapsedMs = 2_000L,
                lastSleepTriggerElapsedMs = 1_500L,
                isSleepSyncActive = false
            )
        )
        assertFalse(
            "Same action after coalesce window expires must be allowed",
            AutoSyncRuntime.shouldCoalesceSleepEvent(
                action = Intent.ACTION_SCREEN_OFF,
                lastSleepAction = Intent.ACTION_SCREEN_OFF,
                nowElapsedMs = 1_500L + AutoSyncRuntime.SLEEP_EVENT_COALESCE_MS,
                lastSleepTriggerElapsedMs = 1_500L,
                isSleepSyncActive = false
            )
        )
    }

    @Test
    fun testRunSleepProgressSyncImmediateSuccessMakesSingleAttempt() = runTest {
        var attempts = 0
        val startTime = testScheduler.currentTime
        val result = AutoSyncRuntime.runSleepProgressSync(
            shouldRunFollowUps = { true },
            isStillSleeping = { true },
            syncAttempt = {
                attempts++
                true
            },
            wasSyncedSinceSleepStart = { false }
        )
        assertTrue(result)
        assertEquals(1, attempts)
        assertEquals(0L, testScheduler.currentTime - startTime)
    }

    @Test
    fun testRunSleepProgressSyncRetriesAndSucceedsAt450ms() = runTest {
        var attempts = 0
        val result = AutoSyncRuntime.runSleepProgressSync(
            shouldRunFollowUps = { true },
            isStillSleeping = { true },
            syncAttempt = {
                attempts++
                attempts >= 2
            },
            wasSyncedSinceSleepStart = { false }
        )
        assertTrue(result)
        assertEquals(2, attempts)
        assertEquals(450L, testScheduler.currentTime)
    }

    @Test
    fun testRunSleepProgressSyncRetriesAndSucceedsAt2000ms() = runTest {
        var attempts = 0
        val result = AutoSyncRuntime.runSleepProgressSync(
            shouldRunFollowUps = { true },
            isStillSleeping = { true },
            syncAttempt = {
                attempts++
                attempts >= 4
            },
            wasSyncedSinceSleepStart = { false }
        )
        assertTrue(result)
        assertEquals(4, attempts)
        assertEquals(2000L, testScheduler.currentTime)
    }

    @Test
    fun testRunSleepProgressSyncAbortsWhenScreenWakesBeforeRetry() = runTest {
        var attempts = 0
        val result = AutoSyncRuntime.runSleepProgressSync(
            shouldRunFollowUps = { true },
            isStillSleeping = { false },
            syncAttempt = {
                attempts++
                false
            },
            wasSyncedSinceSleepStart = { false }
        )
        assertFalse(result)
        assertEquals(1, attempts)
        assertEquals(450L, testScheduler.currentTime)
    }

    @Test
    fun testRunSleepProgressSyncSkipsFollowUpsWhenOverlayDisabled() = runTest {
        var attempts = 0
        val result = AutoSyncRuntime.runSleepProgressSync(
            shouldRunFollowUps = { false },
            isStillSleeping = { true },
            syncAttempt = {
                attempts++
                false
            },
            wasSyncedSinceSleepStart = { false }
        )
        assertFalse(result)
        assertEquals(1, attempts)
        assertEquals(0L, testScheduler.currentTime)
    }

    @Test
    fun testRunSleepProgressSyncStopsEarlyWhenConcurrentObserverSynced() = runTest {
        var attempts = 0
        val result = AutoSyncRuntime.runSleepProgressSync(
            shouldRunFollowUps = { true },
            isStillSleeping = { true },
            syncAttempt = {
                attempts++
                false
            },
            wasSyncedSinceSleepStart = { attempts >= 2 }
        )
        assertFalse(result)
        assertEquals(2, attempts)
        assertEquals(450L, testScheduler.currentTime)
    }

    @Test
    fun testResolveSleepFollowUpDelaysExtendsWindowWhenReadestEnabled() = runTest {
        val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<Application>()
        val prefs = com.naofunyan.bookcover.preferences.SyncPreferences(context)
        prefs.setReaderSourceEnabled(com.naofunyan.bookcover.data.ReaderSourceIds.READEST, false)
        assertTrue(
            AutoSyncRuntime.SLEEP_PROGRESS_FOLLOW_UP_DELAYS_MS.contentEquals(
                AutoSyncRuntime.resolveSleepFollowUpDelays(prefs)
            )
        )

        prefs.setReaderSourceEnabled(com.naofunyan.bookcover.data.ReaderSourceIds.READEST, true)
        val readestDelays = AutoSyncRuntime.resolveSleepFollowUpDelays(prefs)
        assertTrue(
            AutoSyncRuntime.READEST_SLEEP_PROGRESS_FOLLOW_UP_DELAYS_MS.contentEquals(readestDelays)
        )
        assertEquals(listOf(450L, 1100L, 2000L, 3100L, 4200L), readestDelays.toList())

        // Succeeds on attempt 5 (3100ms)
        var attempts5 = 0
        val res5 = AutoSyncRuntime.runSleepProgressSync(
            shouldRunFollowUps = { true },
            isStillSleeping = { true },
            syncAttempt = {
                attempts5++
                attempts5 >= 5
            },
            wasSyncedSinceSleepStart = { false },
            followUpDelaysMs = readestDelays
        )
        assertTrue(res5)
        assertEquals(5, attempts5)
        assertEquals(3100L, testScheduler.currentTime)

        // Succeeds on attempt 6 (4200ms)
        var attempts6 = 0
        val res6 = AutoSyncRuntime.runSleepProgressSync(
            shouldRunFollowUps = { true },
            isStillSleeping = { true },
            syncAttempt = {
                attempts6++
                attempts6 >= 6
            },
            wasSyncedSinceSleepStart = { false },
            followUpDelaysMs = readestDelays
        )
        assertTrue(res6)
        assertEquals(6, attempts6)
        assertEquals(3100L + 4200L, testScheduler.currentTime)

        // Still exits immediately at 0ms when attempt 1 succeeds
        var attempts1 = 0
        val start = testScheduler.currentTime
        val res1 = AutoSyncRuntime.runSleepProgressSync(
            shouldRunFollowUps = { true },
            isStillSleeping = { true },
            syncAttempt = {
                attempts1++
                true
            },
            wasSyncedSinceSleepStart = { false },
            followUpDelaysMs = readestDelays
        )
        assertTrue(res1)
        assertEquals(1, attempts1)
        assertEquals(0L, testScheduler.currentTime - start)
    }

    @Test
    fun testClaimDreamRefreshTimestampDeduplicatesAndPreventsRegression() {
        val lastRefreshed = AtomicLong(1000L)

        // When latestSyncTimestamp <= 0L, always returns false without mutating AtomicLong
        assertFalse(
            AutoSyncRuntime.claimDreamRefreshTimestamp(
                didSync = false,
                latestSyncTimestamp = 0L,
                lastRefreshedTimestamp = lastRefreshed
            )
        )
        assertFalse(
            AutoSyncRuntime.claimDreamRefreshTimestamp(
                didSync = true,
                latestSyncTimestamp = 0L,
                lastRefreshedTimestamp = lastRefreshed
            )
        )
        assertEquals(1000L, lastRefreshed.get())

        // Older timestamp must fail and not regress AtomicLong
        assertFalse(
            AutoSyncRuntime.claimDreamRefreshTimestamp(
                didSync = false,
                latestSyncTimestamp = 900L,
                lastRefreshedTimestamp = lastRefreshed
            )
        )
        assertEquals(1000L, lastRefreshed.get())

        // didSync = true advances AtomicLong (claiming it) and returns false because
        // ScreensaverPipeline.syncActiveBook already notified Onyx
        assertFalse(
            AutoSyncRuntime.claimDreamRefreshTimestamp(
                didSync = true,
                latestSyncTimestamp = 2000L,
                lastRefreshedTimestamp = lastRefreshed
            )
        )
        assertEquals(2000L, lastRefreshed.get())

        // Subsequent repeated/concurrent calls with the same timestamp return false
        assertFalse(
            AutoSyncRuntime.claimDreamRefreshTimestamp(
                didSync = false,
                latestSyncTimestamp = 2000L,
                lastRefreshedTimestamp = lastRefreshed
            )
        )

        // didSync = false with a newer timestamp (cover updated while awake) returns true once
        assertTrue(
            AutoSyncRuntime.claimDreamRefreshTimestamp(
                didSync = false,
                latestSyncTimestamp = 3000L,
                lastRefreshedTimestamp = lastRefreshed
            )
        )
        assertEquals(3000L, lastRefreshed.get())

        // Repeated call for 3000L returns false
        assertFalse(
            AutoSyncRuntime.claimDreamRefreshTimestamp(
                didSync = false,
                latestSyncTimestamp = 3000L,
                lastRefreshedTimestamp = lastRefreshed
            )
        )
        assertFalse(
            AutoSyncRuntime.claimDreamRefreshTimestamp(
                didSync = true,
                latestSyncTimestamp = 3000L,
                lastRefreshedTimestamp = lastRefreshed
            )
        )
        assertEquals(3000L, lastRefreshed.get())
    }

    @Test
    fun testAutoSyncBroadcastRateLimiterEnforcesPerActionCooldownsAndResetsCleanly() {
        var fakeNowMs = 10_000L
        val limiter = AutoSyncBroadcastRateLimiter(nowElapsedMs = { fakeNowMs })

        // ACTION_BEFORE_GOING_TO_SLEEP: 5_000ms cooldown
        assertTrue(limiter.tryAcquireBeforeSleep())
        fakeNowMs += 4_999L
        assertFalse(limiter.tryAcquireBeforeSleep())
        fakeNowMs += 1L
        assertTrue(limiter.tryAcquireBeforeSleep())

        // Sleep-window DOCUMENT_SAVED: 2_000ms cooldown
        assertTrue(limiter.tryAcquireSleepSave())
        fakeNowMs += 1_999L
        assertFalse(limiter.tryAcquireSleepSave())
        fakeNowMs += 1L
        assertTrue(limiter.tryAcquireSleepSave())

        // Awake book events: 1_000ms cooldown, DOCUMENT_SAVED independent from other actions
        assertTrue(limiter.tryAcquireBookAction(AutoSyncRuntime.ACTION_DOCUMENT_SAVED))
        assertTrue(limiter.tryAcquireBookAction("com.onyx.kreader.action.DOCUMENT_ACTIVATED"))
        assertFalse(limiter.tryAcquireBookAction(AutoSyncRuntime.ACTION_DOCUMENT_SAVED))
        assertFalse(limiter.tryAcquireBookAction("com.onyx.kreader.action.DOCUMENT_ACTIVATED"))
        fakeNowMs += 1_000L
        assertTrue(limiter.tryAcquireBookAction(AutoSyncRuntime.ACTION_DOCUMENT_SAVED))
        assertTrue(limiter.tryAcquireBookAction("com.onyx.kreader.action.DOCUMENT_ACTIVATED"))

        // App switch: 500ms cooldown
        assertTrue(limiter.tryAcquireAppSwitch())
        fakeNowMs += 499L
        assertFalse(limiter.tryAcquireAppSwitch())
        fakeNowMs += 1L
        assertTrue(limiter.tryAcquireAppSwitch())

        // reset() clears all cooldowns immediately
        assertFalse(limiter.tryAcquireBeforeSleep())
        assertFalse(limiter.tryAcquireSleepSave())
        assertFalse(limiter.tryAcquireBookAction(AutoSyncRuntime.ACTION_DOCUMENT_SAVED))
        assertFalse(limiter.tryAcquireAppSwitch())
        limiter.reset()
        assertTrue(limiter.tryAcquireBeforeSleep())
        assertTrue(limiter.tryAcquireSleepSave())
        assertTrue(limiter.tryAcquireBookAction(AutoSyncRuntime.ACTION_DOCUMENT_SAVED))
        assertTrue(limiter.tryAcquireAppSwitch())
    }

    @Test
    fun testAutoSyncBroadcastRateLimiterResetBeforeSleepOnlyClearsPreSleepBucket() {
        val fakeNowMs = 10_000L
        val limiter = AutoSyncBroadcastRateLimiter(nowElapsedMs = { fakeNowMs })

        assertTrue(limiter.tryAcquireBeforeSleep())
        assertTrue(limiter.tryAcquireSleepSave())
        assertFalse(limiter.tryAcquireBeforeSleep())
        assertFalse(limiter.tryAcquireSleepSave())

        limiter.resetBeforeSleep()

        assertTrue(limiter.tryAcquireBeforeSleep())
        assertFalse(limiter.tryAcquireSleepSave())
    }

    @Test
    fun testSleepActionRecognizesSystemGoingToSleepAndIncludesInIntentFilter() {
        assertTrue(AutoSyncRuntime.isPreSleepAction(AutoSyncRuntime.ACTION_BEFORE_GOING_TO_SLEEP))
        assertTrue(AutoSyncRuntime.isPreSleepAction(AutoSyncRuntime.ACTION_ONYX_SYSTEM_GOING_TO_SLEEP))
        assertFalse(AutoSyncRuntime.isPreSleepAction(Intent.ACTION_SCREEN_OFF))

        assertTrue(AutoSyncRuntime.isSleepAction(Intent.ACTION_SCREEN_OFF))
        assertTrue(AutoSyncRuntime.isSleepAction(AutoSyncRuntime.ACTION_BEFORE_GOING_TO_SLEEP))
        assertTrue(AutoSyncRuntime.isSleepAction(AutoSyncRuntime.ACTION_ONYX_SYSTEM_GOING_TO_SLEEP))
        assertFalse(AutoSyncRuntime.isSleepAction(Intent.ACTION_SCREEN_ON))

        val filter = AutoSyncRuntime.buildAutoSyncEventIntentFilter()
        assertTrue(filter.hasAction(AutoSyncRuntime.ACTION_ONYX_SYSTEM_GOING_TO_SLEEP))
        assertTrue(filter.hasAction(AutoSyncRuntime.ACTION_BEFORE_GOING_TO_SLEEP))
        assertTrue(filter.hasAction(Intent.ACTION_SCREEN_OFF))
    }

    @Test
    fun testExtractTopComponentPackageHandlesComponentNameAndStrings() {
        val componentIntent = Intent(AutoSyncRuntime.ACTION_ONYX_TOP_COMPONENT_CHANGE).apply {
            putExtra("args_component", ComponentName("org.koreader.launcher", "org.koreader.launcher.MainActivity"))
        }
        assertEquals("org.koreader.launcher", AutoSyncRuntime.extractTopComponentPackage(componentIntent))

        val wrappedStringIntent = Intent(AutoSyncRuntime.ACTION_ONYX_TOP_COMPONENT_CHANGE).apply {
            putExtra("args_component", "ComponentInfo{org.koreader.launcher/org.koreader.launcher.MainActivity}")
        }
        assertEquals("org.koreader.launcher", AutoSyncRuntime.extractTopComponentPackage(wrappedStringIntent))

        val slashStringIntent = Intent(AutoSyncRuntime.ACTION_ONYX_TOP_COMPONENT_CHANGE).apply {
            putExtra("args_component", "org.koreader.launcher/.MainActivity")
        }
        assertEquals("org.koreader.launcher", AutoSyncRuntime.extractTopComponentPackage(slashStringIntent))

        val emptyIntent = Intent(AutoSyncRuntime.ACTION_ONYX_TOP_COMPONENT_CHANGE)
        assertNull(AutoSyncRuntime.extractTopComponentPackage(emptyIntent))
        assertNull(AutoSyncRuntime.extractTopComponentPackage(null))
    }

    @Test
    fun testEvaluateAndSyncLocked_reprocessesOnConfigFingerprintOrBoundSidecarChange() = runTest {
        val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<Application>()
        context.getSharedPreferences(
            com.naofunyan.bookcover.preferences.SyncPreferences.PREFS_NAME,
            android.content.Context.MODE_PRIVATE
        ).edit().clear().commit()

        val prefs = com.naofunyan.bookcover.preferences.SyncPreferences(context)
        val writer = com.naofunyan.bookcover.writer.ScreensaverWriter(context, isPlayFlavor = false)
        val pipeline = com.naofunyan.bookcover.pipeline.ScreensaverPipeline(context, syncPreferences = prefs, screensaverWriter = writer)
        val coverFile = com.naofunyan.bookcover.writer.ScreensaverWriter.getPrimaryOnyxScreensaverFile().apply {
            parentFile?.mkdirs()
            writeBytes(byteArrayOf(1, 2, 3, 4))
        }
        val tempDir = java.io.File(context.cacheDir, "autosync_runtime_test").apply {
            deleteRecursively()
            mkdirs()
        }
        val bookFile = java.io.File(tempDir, "Book.epub").apply { writeBytes(byteArrayOf(10, 20)) }
        val sidecarFile = java.io.File(tempDir, "Book.jpg")
        val baos = java.io.ByteArrayOutputStream()
        com.naofunyan.bookcover.writer.ScreensaverWriter.encodeRgbStripsToPng(40, 60, baos) { _, rows, dest ->
            dest.fill(android.graphics.Color.rgb(60, 90, 120), 0, 40 * rows)
        }
        sidecarFile.writeBytes(baos.toByteArray())

        val storage = object : com.naofunyan.bookcover.storage.StorageAccessor {
            override val flavorName: String = "test"
            override fun hasStoragePermission(): Boolean = true
            override fun isPathCoveredByGrant(path: String): Boolean = true
            override fun listChildren(dirPath: String): List<com.naofunyan.bookcover.storage.StorageEntry> {
                val d = java.io.File(dirPath)
                if (!d.isDirectory) return emptyList()
                return d.listFiles().orEmpty().map { f ->
                    com.naofunyan.bookcover.storage.StorageEntry(
                        name = f.name,
                        absolutePath = f.absolutePath,
                        isDirectory = f.isDirectory,
                        sizeBytes = if (f.isFile) f.length() else 0L,
                        lastModifiedMillis = f.lastModified()
                    )
                }
            }
            override fun getPermissionSummary(): String = "Granted"
            override fun openParcelFileDescriptor(path: String): android.os.ParcelFileDescriptor? =
                java.io.File(path).takeIf { it.isFile }?.let {
                    android.os.ParcelFileDescriptor.open(it, android.os.ParcelFileDescriptor.MODE_READ_ONLY)
                }
            override fun openInputStream(path: String): java.io.InputStream? =
                java.io.File(path).takeIf { it.isFile }?.let { java.io.FileInputStream(it) }
            override fun resolveDirectFile(path: String): java.io.File? = java.io.File(path).takeIf { it.isFile }
            override fun probeFileAccess(path: String): com.naofunyan.bookcover.storage.FileProbeResult =
                com.naofunyan.bookcover.storage.FileProbeResult(true, 0L, true, "ok")
        }

        val book = com.naofunyan.bookcover.data.ActiveBook(
            uuid = "uuid-autosync-v12",
            title = "Auto Book",
            authors = "Author",
            nativeAbsolutePath = bookFile.absolutePath,
            lastAccessMillis = bookFile.lastModified(),
            extension = "epub",
            querySyntaxUsed = "Test"
        )
        val source = object : com.naofunyan.bookcover.data.ReaderSource {
            override val id: String = com.naofunyan.bookcover.data.ReaderSourceIds.NEOREADER
            override val displayName: String = "NeoReader"
            override val candidatePackages: List<String> = emptyList()
            override val defaultDataFolders: List<String> = emptyList()
            override val supportsAutoTriggerOnPlay: Boolean = true
            override suspend fun inspectAvailability(
                storageAccessor: com.naofunyan.bookcover.storage.StorageAccessor,
                customFolderPath: String?
            ) = com.naofunyan.bookcover.data.ReaderSourceAvailability.READY
            override suspend fun queryCurrentBook(
                storageAccessor: com.naofunyan.bookcover.storage.StorageAccessor,
                customFolderPath: String?
            ) = com.naofunyan.bookcover.data.BookQueryResult.Success(book)
        }
        val fakeForegroundDetector = object : ForegroundReaderDetector {
            override val isSupportedOnFlavor: Boolean = false
            override fun hasUsageAccessPermission(): Boolean = false
            override suspend fun getLastForegroundReader(
                candidatePackages: Set<String>,
                lookbackWindowMillis: Long
            ): ForegroundReaderEvent? = null
        }
        val resolver = com.naofunyan.bookcover.data.ActiveBookResolver(
            sources = listOf(source),
            syncPreferences = prefs,
            foregroundDetector = fakeForegroundDetector
        )
        val neoRepo = com.naofunyan.bookcover.data.NeoReaderRepository(context)

        try {
            // Seed v1.1.0-style history with null configFingerprint and same UUID -> triggers forceReprocess
            prefs.recordSuccessfulSync(
                uuid = book.uuid,
                title = book.title,
                cacheKey = "legacy-key",
                timestampMillis = 1_700_000_000_000L,
                writeMethod = "Direct",
                mediaUri = null,
                configFingerprint = null
            )
            val upgraded = AutoSyncRuntime.evaluateAndSyncLocked(
                tag = "Test",
                syncPrefs = prefs,
                storageAccessor = storage,
                activeBookResolver = resolver,
                neoReaderRepository = neoRepo,
                screensaverWriter = writer,
                syncPipeline = pipeline,
                triggerSource = "Test Upgrade",
                allowProgressRefreshOnSameBook = false,
                lastProcessedUuid = book.uuid,
                lastProcessedProgressSignature = null,
                onProcessedStateUpdated = { _, _ -> },
                isColorEink = false
            )
            assertTrue("Missing configFingerprint must force reprocess on upgrade", upgraded)
            assertEquals(sidecarFile.absolutePath, prefs.loadSyncHistory().lastSyncedSidecarPath)

            // Same config & unchanged sidecar -> skipped in O(1)
            val unchanged = AutoSyncRuntime.evaluateAndSyncLocked(
                tag = "Test",
                syncPrefs = prefs,
                storageAccessor = storage,
                activeBookResolver = resolver,
                neoReaderRepository = neoRepo,
                screensaverWriter = writer,
                syncPipeline = pipeline,
                triggerSource = "Test Unchanged",
                allowProgressRefreshOnSameBook = false,
                lastProcessedUuid = book.uuid,
                lastProcessedProgressSignature = null,
                onProcessedStateUpdated = { _, _ -> },
                isColorEink = false
            )
            assertFalse("Unchanged config and sidecar must skip sync", unchanged)

            // Toggling E-Ink enhancement forces reprocess
            prefs.isEinkEnhancementEnabled = false
            val afterToggle = AutoSyncRuntime.evaluateAndSyncLocked(
                tag = "Test",
                syncPrefs = prefs,
                storageAccessor = storage,
                activeBookResolver = resolver,
                neoReaderRepository = neoRepo,
                screensaverWriter = writer,
                syncPipeline = pipeline,
                triggerSource = "Test Toggle",
                allowProgressRefreshOnSameBook = false,
                lastProcessedUuid = book.uuid,
                lastProcessedProgressSignature = null,
                onProcessedStateUpdated = { _, _ -> },
                isColorEink = false
            )
            assertTrue("Toggling E-Ink enhancement must force reprocess", afterToggle)

            // Deleting bound sidecar forces reprocess
            assertTrue(sidecarFile.delete())
            val afterSidecarDelete = AutoSyncRuntime.evaluateAndSyncLocked(
                tag = "Test",
                syncPrefs = prefs,
                storageAccessor = storage,
                activeBookResolver = resolver,
                neoReaderRepository = neoRepo,
                screensaverWriter = writer,
                syncPipeline = pipeline,
                triggerSource = "Test Sidecar Delete",
                allowProgressRefreshOnSameBook = false,
                lastProcessedUuid = book.uuid,
                lastProcessedProgressSignature = null,
                onProcessedStateUpdated = { _, _ -> },
                isColorEink = false
            )
            assertTrue("Deleting bound sidecar must force reprocess", afterSidecarDelete)
            assertNull(prefs.loadSyncHistory().lastSyncedSidecarPath)
        } finally {
            coverFile.delete()
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun evaluateAndSyncLocked_privacyModeSkipsReaderQueriesAndDiskWrites_andRestoresWhenOff() = runTest {
        val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<Application>()
        val prefs = com.naofunyan.bookcover.preferences.SyncPreferences(context)
        prefs.isAppEnabled = true
        prefs.isPrivacyModeEnabled = true
        val writer = com.naofunyan.bookcover.writer.ScreensaverWriter(context, isPlayFlavor = false)
        val pipeline = com.naofunyan.bookcover.pipeline.ScreensaverPipeline(
            context = context,
            syncPreferences = prefs,
            screensaverWriter = writer
        )
        val tempDir = java.io.File(context.cacheDir, "privacy_autosync_${System.nanoTime()}").apply { mkdirs() }
        val bookFile = java.io.File(tempDir, "book.epub").apply {
            writeBytes(byteArrayOf(0x50, 0x4B, 0x03, 0x04))
        }
        var readerQueryCount = 0
        val storage = object : com.naofunyan.bookcover.storage.StorageAccessor {
            override val flavorName: String = "github"
            override fun hasStoragePermission(): Boolean = true
            override fun isPathCoveredByGrant(path: String): Boolean = true
            override fun getPermissionSummary(): String = "Granted"
            override fun listChildren(dirPath: String): List<com.naofunyan.bookcover.storage.StorageEntry> = emptyList()
            override fun openParcelFileDescriptor(path: String): android.os.ParcelFileDescriptor? = null
            override fun openInputStream(path: String): java.io.InputStream? = null
            override fun resolveDirectFile(path: String): java.io.File? = java.io.File(path).takeIf { it.isFile }
            override fun probeFileAccess(path: String): com.naofunyan.bookcover.storage.FileProbeResult =
                com.naofunyan.bookcover.storage.FileProbeResult(true, 0L, true, "ok")
        }
        val book = com.naofunyan.bookcover.data.ActiveBook(
            uuid = "uuid-privacy-restore",
            title = "Secret Book",
            authors = "Author",
            nativeAbsolutePath = bookFile.absolutePath,
            lastAccessMillis = bookFile.lastModified(),
            extension = "epub",
            querySyntaxUsed = "Test"
        )
        val source = object : com.naofunyan.bookcover.data.ReaderSource {
            override val id: String = com.naofunyan.bookcover.data.ReaderSourceIds.NEOREADER
            override val displayName: String = "NeoReader"
            override val candidatePackages: List<String> = emptyList()
            override val defaultDataFolders: List<String> = emptyList()
            override val supportsAutoTriggerOnPlay: Boolean = true
            override suspend fun inspectAvailability(
                storageAccessor: com.naofunyan.bookcover.storage.StorageAccessor,
                customFolderPath: String?
            ) = com.naofunyan.bookcover.data.ReaderSourceAvailability.READY
            override suspend fun queryCurrentBook(
                storageAccessor: com.naofunyan.bookcover.storage.StorageAccessor,
                customFolderPath: String?
            ): com.naofunyan.bookcover.data.BookQueryResult {
                readerQueryCount++
                return com.naofunyan.bookcover.data.BookQueryResult.Success(book)
            }
        }
        val fakeForegroundDetector = object : ForegroundReaderDetector {
            override val isSupportedOnFlavor: Boolean = false
            override fun hasUsageAccessPermission(): Boolean = false
            override suspend fun getLastForegroundReader(
                candidatePackages: Set<String>,
                lookbackWindowMillis: Long
            ): ForegroundReaderEvent? = null
        }
        val resolver = com.naofunyan.bookcover.data.ActiveBookResolver(
            sources = listOf(source),
            syncPreferences = prefs,
            foregroundDetector = fakeForegroundDetector
        )
        val neoRepo = com.naofunyan.bookcover.data.NeoReaderRepository(context)
        val coverFile = java.io.File(writer.inspectExistingScreensaverFile().absolutePath)

        try {
            // First run while Privacy Mode is ON writes minimal standby with 0 reader queries
            val firstWrite = AutoSyncRuntime.evaluateAndSyncLocked(
                tag = "Test",
                syncPrefs = prefs,
                storageAccessor = storage,
                activeBookResolver = resolver,
                neoReaderRepository = neoRepo,
                screensaverWriter = writer,
                syncPipeline = pipeline,
                triggerSource = "Test Privacy On",
                allowProgressRefreshOnSameBook = true,
                lastProcessedUuid = null,
                lastProcessedProgressSignature = null,
                onProcessedStateUpdated = { _, _ -> },
                isColorEink = false
            )
            assertTrue(firstWrite)
            assertEquals(0, readerQueryCount)
            assertEquals(
                com.naofunyan.bookcover.pipeline.ScreensaverPipeline.PRIVACY_MODE_SYNC_UUID,
                prefs.loadSyncHistory().lastSyncedBookUuid
            )
            val mtimeAfterPrivacyWrite = coverFile.lastModified()

            // Subsequent auto-sync while Privacy Mode stays ON performs 0 reader queries and 0 disk writes
            var hydratedUuid: String? = null
            val skipped = AutoSyncRuntime.evaluateAndSyncLocked(
                tag = "Test",
                syncPrefs = prefs,
                storageAccessor = storage,
                activeBookResolver = resolver,
                neoReaderRepository = neoRepo,
                screensaverWriter = writer,
                syncPipeline = pipeline,
                triggerSource = "Test Privacy Skip",
                allowProgressRefreshOnSameBook = true,
                lastProcessedUuid = null,
                lastProcessedProgressSignature = null,
                onProcessedStateUpdated = { uuid, _ -> hydratedUuid = uuid },
                isColorEink = false
            )
            assertFalse(skipped)
            assertEquals(0, readerQueryCount)
            assertEquals(mtimeAfterPrivacyWrite, coverFile.lastModified())
            assertEquals(
                com.naofunyan.bookcover.pipeline.ScreensaverPipeline.PRIVACY_MODE_SYNC_UUID,
                hydratedUuid
            )

            // Turning Privacy Mode OFF immediately queries reader and restores the book cover
            prefs.isPrivacyModeEnabled = false
            val restored = AutoSyncRuntime.evaluateAndSyncLocked(
                tag = "Test",
                syncPrefs = prefs,
                storageAccessor = storage,
                activeBookResolver = resolver,
                neoReaderRepository = neoRepo,
                screensaverWriter = writer,
                syncPipeline = pipeline,
                triggerSource = "Test Privacy Off",
                allowProgressRefreshOnSameBook = false,
                lastProcessedUuid = com.naofunyan.bookcover.pipeline.ScreensaverPipeline.PRIVACY_MODE_SYNC_UUID,
                lastProcessedProgressSignature = null,
                onProcessedStateUpdated = { _, _ -> },
                isColorEink = false
            )
            assertTrue(restored)
            assertTrue(readerQueryCount > 0)
            assertEquals(book.uuid, prefs.loadSyncHistory().lastSyncedBookUuid)

            // Verify resolveHeadlessSyncFeedback handles PrivacyActive (Privacy Mode ON vs excluded book)
            val (msgOn, _) = AutoSyncRuntime.resolveHeadlessSyncFeedback(
                appContext = context,
                result = com.naofunyan.bookcover.pipeline.HeadlessSyncResult.PrivacyActive(wasUpdated = true)
            )
            assertEquals(context.getString(com.naofunyan.bookcover.R.string.toast_privacy_mode_on), msgOn)

            val (msgKept, _) = AutoSyncRuntime.resolveHeadlessSyncFeedback(
                appContext = context,
                result = com.naofunyan.bookcover.pipeline.HeadlessSyncResult.PrivacyActive(wasUpdated = false)
            )
            assertEquals(context.getString(com.naofunyan.bookcover.R.string.toast_privacy_mode_on), msgKept)

            val (msgExcludedUpdated, _) = AutoSyncRuntime.resolveHeadlessSyncFeedback(
                appContext = context,
                result = com.naofunyan.bookcover.pipeline.HeadlessSyncResult.PrivacyActive(
                    wasUpdated = true,
                    isExcludedBook = true
                )
            )
            assertEquals(
                context.getString(com.naofunyan.bookcover.R.string.toast_privacy_excluded_hidden),
                msgExcludedUpdated
            )

            val (msgExcludedKept, _) = AutoSyncRuntime.resolveHeadlessSyncFeedback(
                appContext = context,
                result = com.naofunyan.bookcover.pipeline.HeadlessSyncResult.PrivacyActive(
                    wasUpdated = false,
                    isExcludedBook = true
                )
            )
            assertEquals(
                context.getString(com.naofunyan.bookcover.R.string.toast_privacy_excluded_hidden),
                msgExcludedKept
            )
        } finally {
            coverFile.delete()
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun evaluateAndSyncLocked_respectsExclusionsUnderBothBehaviors() = kotlinx.coroutines.runBlocking {
        val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        val prefs = com.naofunyan.bookcover.preferences.SyncPreferences(context)
        val tempDir = kotlin.io.path.createTempDirectory("bookcover_exclusions_").toFile()
        val bookFile = java.io.File(tempDir, "WorkReport.pdf").apply {
            writeBytes(byteArrayOf(1, 2, 3, 4))
        }
        val writer = com.naofunyan.bookcover.writer.ScreensaverWriter(context)
        val pipeline = com.naofunyan.bookcover.pipeline.ScreensaverPipeline(context)
        val coverFile = java.io.File(writer.inspectExistingScreensaverFile().absolutePath)

        prefs.isAppEnabled = true
        prefs.isPrivacyModeEnabled = false
        prefs.setFallbackMode(com.naofunyan.bookcover.preferences.FallbackMode.TYPOGRAPHIC_COVER)
        prefs.setIgnoredFormatEnabled(com.naofunyan.bookcover.preferences.IgnoredFormatGroup.PDF, true)
        prefs.setHiddenBookBehavior(com.naofunyan.bookcover.preferences.HiddenBookBehavior.PRIVACY_COVER)

        val storage = object : com.naofunyan.bookcover.storage.StorageAccessor {
            override val flavorName: String = "github"
            override fun hasStoragePermission(): Boolean = true
            override fun isPathCoveredByGrant(path: String): Boolean = true
            override fun getPermissionSummary(): String = "Granted"
            override fun listChildren(dirPath: String): List<com.naofunyan.bookcover.storage.StorageEntry> = emptyList()
            override fun openParcelFileDescriptor(path: String): android.os.ParcelFileDescriptor? = null
            override fun openInputStream(path: String): java.io.InputStream? = null
            override fun resolveDirectFile(path: String): java.io.File? = java.io.File(path).takeIf { it.isFile }
            override fun probeFileAccess(path: String): com.naofunyan.bookcover.storage.FileProbeResult =
                com.naofunyan.bookcover.storage.FileProbeResult(true, 4L, true, "ok")
        }
        val excludedBook = com.naofunyan.bookcover.data.ActiveBook(
            uuid = "uuid-work-pdf-auto",
            title = "Work Report",
            authors = "Corp",
            nativeAbsolutePath = bookFile.absolutePath,
            lastAccessMillis = bookFile.lastModified(),
            extension = "pdf",
            querySyntaxUsed = "Test"
        )
        val source = object : com.naofunyan.bookcover.data.ReaderSource {
            override val id: String = com.naofunyan.bookcover.data.ReaderSourceIds.NEOREADER
            override val displayName: String = "NeoReader"
            override val candidatePackages: List<String> = emptyList()
            override val defaultDataFolders: List<String> = emptyList()
            override val supportsAutoTriggerOnPlay: Boolean = true
            override suspend fun inspectAvailability(
                storageAccessor: com.naofunyan.bookcover.storage.StorageAccessor,
                customFolderPath: String?
            ) = com.naofunyan.bookcover.data.ReaderSourceAvailability.READY
            override suspend fun queryCurrentBook(
                storageAccessor: com.naofunyan.bookcover.storage.StorageAccessor,
                customFolderPath: String?
            ) = com.naofunyan.bookcover.data.BookQueryResult.Success(excludedBook)
        }
        val fakeForegroundDetector = object : ForegroundReaderDetector {
            override val isSupportedOnFlavor: Boolean = false
            override fun hasUsageAccessPermission(): Boolean = false
            override suspend fun getLastForegroundReader(
                candidatePackages: Set<String>,
                lookbackWindowMillis: Long
            ): ForegroundReaderEvent? = null
        }
        val resolver = com.naofunyan.bookcover.data.ActiveBookResolver(
            sources = listOf(source),
            syncPreferences = prefs,
            foregroundDetector = fakeForegroundDetector
        )
        val neoRepo = com.naofunyan.bookcover.data.NeoReaderRepository(context)

        try {
            // 1. PRIVACY_COVER writes standby cover once, then fast-skips
            val firstWrite = AutoSyncRuntime.evaluateAndSyncLocked(
                tag = "Test",
                syncPrefs = prefs,
                storageAccessor = storage,
                activeBookResolver = resolver,
                neoReaderRepository = neoRepo,
                screensaverWriter = writer,
                syncPipeline = pipeline,
                triggerSource = "Test Excluded Privacy",
                allowProgressRefreshOnSameBook = false,
                lastProcessedUuid = null,
                lastProcessedProgressSignature = null,
                onProcessedStateUpdated = { _, _ -> },
                isColorEink = false
            )
            assertTrue(firstWrite)
            assertEquals(
                com.naofunyan.bookcover.pipeline.ScreensaverPipeline.PRIVACY_MODE_SYNC_UUID,
                prefs.loadSyncHistory().lastSyncedBookUuid
            )
            val mtimeAfterFirst = coverFile.lastModified()

            val skippedWrite = AutoSyncRuntime.evaluateAndSyncLocked(
                tag = "Test",
                syncPrefs = prefs,
                storageAccessor = storage,
                activeBookResolver = resolver,
                neoReaderRepository = neoRepo,
                screensaverWriter = writer,
                syncPipeline = pipeline,
                triggerSource = "Test Excluded Skip",
                allowProgressRefreshOnSameBook = false,
                lastProcessedUuid = null,
                lastProcessedProgressSignature = null,
                onProcessedStateUpdated = { _, _ -> },
                isColorEink = false
            )
            assertFalse(skippedWrite)
            assertEquals(mtimeAfterFirst, coverFile.lastModified())

            // 2. KEEP_PREVIOUS_COVER does zero writes
            prefs.setHiddenBookBehavior(com.naofunyan.bookcover.preferences.HiddenBookBehavior.KEEP_PREVIOUS_COVER)
            val keptWrite = AutoSyncRuntime.evaluateAndSyncLocked(
                tag = "Test",
                syncPrefs = prefs,
                storageAccessor = storage,
                activeBookResolver = resolver,
                neoReaderRepository = neoRepo,
                screensaverWriter = writer,
                syncPipeline = pipeline,
                triggerSource = "Test Excluded Keep",
                allowProgressRefreshOnSameBook = false,
                lastProcessedUuid = null,
                lastProcessedProgressSignature = null,
                onProcessedStateUpdated = { _, _ -> },
                isColorEink = false
            )
            assertFalse(keptWrite)
            assertEquals(mtimeAfterFirst, coverFile.lastModified())

            val (keptMsg, _) = AutoSyncRuntime.resolveHeadlessSyncFeedback(
                appContext = context,
                result = com.naofunyan.bookcover.pipeline.HeadlessSyncResult.ExcludedKeepPrevious(excludedBook)
            )
            assertEquals(
                context.getString(com.naofunyan.bookcover.R.string.toast_privacy_excluded_kept_previous),
                keptMsg
            )
        } finally {
            coverFile.delete()
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun evaluateAndSyncLocked_reprocessesWhenPerBookCoverPageOrForceFallbackChanges() = runTest {
        val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<Application>()
        context.getSharedPreferences(
            com.naofunyan.bookcover.preferences.SyncPreferences.PREFS_NAME,
            android.content.Context.MODE_PRIVATE
        ).edit().clear().commit()

        val prefs = com.naofunyan.bookcover.preferences.SyncPreferences(context)
        val writer = com.naofunyan.bookcover.writer.ScreensaverWriter(context, isPlayFlavor = false)
        val pipeline = com.naofunyan.bookcover.pipeline.ScreensaverPipeline(
            context = context,
            syncPreferences = prefs,
            screensaverWriter = writer
        )
        val tempDir = java.io.File(context.cacheDir, "autosync_perbook_${System.nanoTime()}").apply { mkdirs() }
        val cbzFile = java.io.File(tempDir, "Manga.cbz")
        java.util.zip.ZipOutputStream(java.io.FileOutputStream(cbzFile)).use { zos ->
            listOf(
                "001.png" to android.graphics.Color.RED,
                "002.png" to android.graphics.Color.GREEN,
                "003.png" to android.graphics.Color.BLUE
            ).forEach { (name, color) ->
                val baos = java.io.ByteArrayOutputStream()
                com.naofunyan.bookcover.writer.ScreensaverWriter.encodeRgbStripsToPng(40, 60, baos) { _, rows, dest ->
                    dest.fill(color, 0, 40 * rows)
                }
                zos.putNextEntry(java.util.zip.ZipEntry(name))
                zos.write(baos.toByteArray())
                zos.closeEntry()
            }
        }
        val coverFile = com.naofunyan.bookcover.writer.ScreensaverWriter.getPrimaryOnyxScreensaverFile()
        val storage = object : com.naofunyan.bookcover.storage.StorageAccessor {
            override val flavorName: String = "test"
            override fun hasStoragePermission(): Boolean = true
            override fun isPathCoveredByGrant(path: String): Boolean = true
            override fun listChildren(dirPath: String): List<com.naofunyan.bookcover.storage.StorageEntry> = emptyList()
            override fun getPermissionSummary(): String = "Granted"
            override fun openParcelFileDescriptor(path: String): android.os.ParcelFileDescriptor? =
                java.io.File(path).takeIf { it.isFile }?.let {
                    android.os.ParcelFileDescriptor.open(it, android.os.ParcelFileDescriptor.MODE_READ_ONLY)
                }
            override fun openInputStream(path: String): java.io.InputStream? =
                java.io.File(path).takeIf { it.isFile }?.let { java.io.FileInputStream(it) }
            override fun resolveDirectFile(path: String): java.io.File? = java.io.File(path).takeIf { it.isFile }
            override fun probeFileAccess(path: String): com.naofunyan.bookcover.storage.FileProbeResult =
                com.naofunyan.bookcover.storage.FileProbeResult(true, cbzFile.length(), true, "ok")
        }
        val book = com.naofunyan.bookcover.data.ActiveBook(
            uuid = "uuid-cbz-autosync",
            title = "Manga Vol. 1",
            authors = "Author",
            nativeAbsolutePath = cbzFile.absolutePath,
            lastAccessMillis = cbzFile.lastModified(),
            extension = "cbz",
            querySyntaxUsed = "Test"
        )
        val source = object : com.naofunyan.bookcover.data.ReaderSource {
            override val id: String = com.naofunyan.bookcover.data.ReaderSourceIds.NEOREADER
            override val displayName: String = "NeoReader"
            override val candidatePackages: List<String> = emptyList()
            override val defaultDataFolders: List<String> = emptyList()
            override val supportsAutoTriggerOnPlay: Boolean = true
            override suspend fun inspectAvailability(
                storageAccessor: com.naofunyan.bookcover.storage.StorageAccessor,
                customFolderPath: String?
            ) = com.naofunyan.bookcover.data.ReaderSourceAvailability.READY
            override suspend fun queryCurrentBook(
                storageAccessor: com.naofunyan.bookcover.storage.StorageAccessor,
                customFolderPath: String?
            ) = com.naofunyan.bookcover.data.BookQueryResult.Success(book)
        }
        val resolver = com.naofunyan.bookcover.data.ActiveBookResolver(
            sources = listOf(source),
            syncPreferences = prefs,
            foregroundDetector = object : ForegroundReaderDetector {
                override val isSupportedOnFlavor: Boolean = false
                override fun hasUsageAccessPermission(): Boolean = false
                override suspend fun getLastForegroundReader(
                    candidatePackages: Set<String>,
                    lookbackWindowMillis: Long
                ): ForegroundReaderEvent? = null
            }
        )
        val neoRepo = com.naofunyan.bookcover.data.NeoReaderRepository(context)

        try {
            // 1. Initial sync writes page 0
            assertTrue(
                AutoSyncRuntime.evaluateAndSyncLocked(
                    tag = "Test",
                    syncPrefs = prefs,
                    storageAccessor = storage,
                    activeBookResolver = resolver,
                    neoReaderRepository = neoRepo,
                    screensaverWriter = writer,
                    syncPipeline = pipeline,
                    triggerSource = "Test Initial",
                    allowProgressRefreshOnSameBook = false,
                    lastProcessedUuid = null,
                    lastProcessedProgressSignature = null,
                    onProcessedStateUpdated = { _, _ -> },
                    isColorEink = false
                )
            )
            // Unchanged skips in O(1)
            assertFalse(
                AutoSyncRuntime.evaluateAndSyncLocked(
                    tag = "Test",
                    syncPrefs = prefs,
                    storageAccessor = storage,
                    activeBookResolver = resolver,
                    neoReaderRepository = neoRepo,
                    screensaverWriter = writer,
                    syncPipeline = pipeline,
                    triggerSource = "Test Unchanged 1",
                    allowProgressRefreshOnSameBook = false,
                    lastProcessedUuid = book.uuid,
                    lastProcessedProgressSignature = null,
                    onProcessedStateUpdated = { _, _ -> },
                    isColorEink = false
                )
            )

            // 2. Setting per-book cover_page_<uuid> = 2 forces reprocess on next sleep
            prefs.setCoverPageIndex(book.uuid, 2)
            assertTrue(
                "Changing cover_page_<uuid> must trigger background sleep sync",
                AutoSyncRuntime.evaluateAndSyncLocked(
                    tag = "Test",
                    syncPrefs = prefs,
                    storageAccessor = storage,
                    activeBookResolver = resolver,
                    neoReaderRepository = neoRepo,
                    screensaverWriter = writer,
                    syncPipeline = pipeline,
                    triggerSource = "Test Cover Page Change",
                    allowProgressRefreshOnSameBook = false,
                    lastProcessedUuid = book.uuid,
                    lastProcessedProgressSignature = null,
                    onProcessedStateUpdated = { _, _ -> },
                    isColorEink = false
                )
            )
            assertTrue(prefs.loadSyncHistory().lastSyncedConfigFingerprint.orEmpty().endsWith("|page=2"))
            assertFalse(
                AutoSyncRuntime.evaluateAndSyncLocked(
                    tag = "Test",
                    syncPrefs = prefs,
                    storageAccessor = storage,
                    activeBookResolver = resolver,
                    neoReaderRepository = neoRepo,
                    screensaverWriter = writer,
                    syncPipeline = pipeline,
                    triggerSource = "Test Unchanged 2",
                    allowProgressRefreshOnSameBook = false,
                    lastProcessedUuid = book.uuid,
                    lastProcessedProgressSignature = null,
                    onProcessedStateUpdated = { _, _ -> },
                    isColorEink = false
                )
            )

            // 3. Setting per-book force_fallback_<uuid> = true forces reprocess
            prefs.setForceFallbackCover(book.uuid, true)
            assertTrue(
                "Enabling force_fallback_<uuid> must trigger background sleep sync",
                AutoSyncRuntime.evaluateAndSyncLocked(
                    tag = "Test",
                    syncPrefs = prefs,
                    storageAccessor = storage,
                    activeBookResolver = resolver,
                    neoReaderRepository = neoRepo,
                    screensaverWriter = writer,
                    syncPipeline = pipeline,
                    triggerSource = "Test Force Fallback On",
                    allowProgressRefreshOnSameBook = false,
                    lastProcessedUuid = book.uuid,
                    lastProcessedProgressSignature = null,
                    onProcessedStateUpdated = { _, _ -> },
                    isColorEink = false
                )
            )
            assertTrue(prefs.loadSyncHistory().lastSyncedConfigFingerprint.orEmpty().endsWith("|forceFb=1"))
            assertFalse(
                AutoSyncRuntime.evaluateAndSyncLocked(
                    tag = "Test",
                    syncPrefs = prefs,
                    storageAccessor = storage,
                    activeBookResolver = resolver,
                    neoReaderRepository = neoRepo,
                    screensaverWriter = writer,
                    syncPipeline = pipeline,
                    triggerSource = "Test Unchanged 3",
                    allowProgressRefreshOnSameBook = false,
                    lastProcessedUuid = book.uuid,
                    lastProcessedProgressSignature = null,
                    onProcessedStateUpdated = { _, _ -> },
                    isColorEink = false
                )
            )

            // 4. Clearing force_fallback_<uuid> restores page 2 on next sleep
            prefs.setForceFallbackCover(book.uuid, false)
            assertTrue(
                "Clearing force_fallback_<uuid> must restore cover on sleep",
                AutoSyncRuntime.evaluateAndSyncLocked(
                    tag = "Test",
                    syncPrefs = prefs,
                    storageAccessor = storage,
                    activeBookResolver = resolver,
                    neoReaderRepository = neoRepo,
                    screensaverWriter = writer,
                    syncPipeline = pipeline,
                    triggerSource = "Test Force Fallback Off",
                    allowProgressRefreshOnSameBook = false,
                    lastProcessedUuid = book.uuid,
                    lastProcessedProgressSignature = null,
                    onProcessedStateUpdated = { _, _ -> },
                    isColorEink = false
                )
            )
            assertTrue(prefs.loadSyncHistory().lastSyncedConfigFingerprint.orEmpty().endsWith("|page=2"))
        } finally {
            coverFile.delete()
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun evaluateAndSyncLocked_readestBookIgnoresForceFallbackOverride() = runTest {
        val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        val prefs = com.naofunyan.bookcover.preferences.SyncPreferences(context)
        prefs.isAppEnabled = true
        prefs.setShowProgressOverlay(false)
        prefs.setReaderSourceEnabled(com.naofunyan.bookcover.data.ReaderSourceIds.READEST, true)

        val tempDir = java.io.File(context.cacheDir, "readest_guard_${System.nanoTime()}").apply { mkdirs() }
        val coverPng = java.io.File(tempDir, "readest_cover.png").apply {
            val baos = java.io.ByteArrayOutputStream()
            com.naofunyan.bookcover.writer.ScreensaverWriter.encodeRgbStripsToPng(80, 120, baos) { _, rows, dest ->
                dest.fill(android.graphics.Color.BLUE, 0, 80 * rows)
            }
            writeBytes(baos.toByteArray())
        }
        val readestBook = com.naofunyan.bookcover.data.ActiveBook(
            uuid = "${com.naofunyan.bookcover.data.ReaderSourceIds.READEST}:doc-1",
            title = "Readest Book",
            authors = "Author",
            nativeAbsolutePath = "",
            lastAccessMillis = coverPng.lastModified(),
            extension = "epub",
            querySyntaxUsed = "Test",
            sourceId = com.naofunyan.bookcover.data.ReaderSourceIds.READEST,
            coverImagePath = coverPng.absolutePath
        )

        val storage = object : com.naofunyan.bookcover.storage.StorageAccessor {
            override val flavorName: String = "github"
            override fun hasStoragePermission(): Boolean = true
            override fun isPathCoveredByGrant(path: String): Boolean = true
            override fun listChildren(dirPath: String): List<com.naofunyan.bookcover.storage.StorageEntry> = emptyList()
            override fun getPermissionSummary(): String = "Granted"
            override fun openParcelFileDescriptor(path: String): android.os.ParcelFileDescriptor? = null
            override fun openInputStream(path: String): java.io.InputStream? =
                java.io.File(path).takeIf { it.isFile }?.let { java.io.FileInputStream(it) }
            override fun resolveDirectFile(path: String): java.io.File? = java.io.File(path).takeIf { it.isFile }
            override fun probeFileAccess(path: String): com.naofunyan.bookcover.storage.FileProbeResult =
                com.naofunyan.bookcover.storage.FileProbeResult(true, coverPng.length(), true, "ok")
        }
        val writer = com.naofunyan.bookcover.writer.ScreensaverWriter(context)
        val coverFile = com.naofunyan.bookcover.writer.ScreensaverWriter.getPrimaryOnyxScreensaverFile()
        val pipeline = com.naofunyan.bookcover.pipeline.ScreensaverPipeline(
            context = context,
            syncPreferences = prefs,
            screensaverWriter = writer
        )
        val readestSource = object : com.naofunyan.bookcover.data.ReaderSource {
            override val id: String = com.naofunyan.bookcover.data.ReaderSourceIds.READEST
            override val displayName: String = "Readest"
            override val candidatePackages: List<String> = emptyList()
            override val defaultDataFolders: List<String> = emptyList()
            override val supportsAutoTriggerOnPlay: Boolean = true
            override suspend fun inspectAvailability(
                storageAccessor: com.naofunyan.bookcover.storage.StorageAccessor,
                customFolderPath: String?
            ) = com.naofunyan.bookcover.data.ReaderSourceAvailability.READY
            override suspend fun queryCurrentBook(
                storageAccessor: com.naofunyan.bookcover.storage.StorageAccessor,
                customFolderPath: String?
            ) = com.naofunyan.bookcover.data.BookQueryResult.Success(readestBook)
        }
        val resolver = com.naofunyan.bookcover.data.ActiveBookResolver(
            sources = listOf(readestSource),
            syncPreferences = prefs,
            foregroundDetector = object : ForegroundReaderDetector {
                override val isSupportedOnFlavor: Boolean = false
                override fun hasUsageAccessPermission(): Boolean = false
                override suspend fun getLastForegroundReader(
                    candidatePackages: Set<String>,
                    lookbackWindowMillis: Long
                ): ForegroundReaderEvent? = null
            }
        )
        val neoRepo = com.naofunyan.bookcover.data.NeoReaderRepository(context)

        try {
            assertTrue(
                AutoSyncRuntime.evaluateAndSyncLocked(
                    tag = "Test",
                    syncPrefs = prefs,
                    storageAccessor = storage,
                    activeBookResolver = resolver,
                    neoReaderRepository = neoRepo,
                    screensaverWriter = writer,
                    syncPipeline = pipeline,
                    triggerSource = "Test Readest Initial",
                    allowProgressRefreshOnSameBook = false,
                    lastProcessedUuid = null,
                    lastProcessedProgressSignature = null,
                    onProcessedStateUpdated = { _, _ -> },
                    isColorEink = false
                )
            )
            assertFalse(prefs.loadSyncHistory().lastSyncedConfigFingerprint.orEmpty().contains("|forceFb=1"))

            // Even if force_fallback_<uuid> is set for a Readest UUID, sleep sync ignores it and stays skipped
            prefs.setForceFallbackCover(readestBook.uuid, true)
            assertFalse(
                "Readest book must ignore force_fallback_<uuid> during background sleep evaluation",
                AutoSyncRuntime.evaluateAndSyncLocked(
                    tag = "Test",
                    syncPrefs = prefs,
                    storageAccessor = storage,
                    activeBookResolver = resolver,
                    neoReaderRepository = neoRepo,
                    screensaverWriter = writer,
                    syncPipeline = pipeline,
                    triggerSource = "Test Readest ForceFb Ignored",
                    allowProgressRefreshOnSameBook = false,
                    lastProcessedUuid = readestBook.uuid,
                    lastProcessedProgressSignature = null,
                    onProcessedStateUpdated = { _, _ -> },
                    isColorEink = false
                )
            )
        } finally {
            coverFile.delete()
            tempDir.deleteRecursively()
        }
    }
}
