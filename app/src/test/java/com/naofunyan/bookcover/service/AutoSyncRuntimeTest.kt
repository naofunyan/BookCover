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
}
