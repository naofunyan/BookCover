package com.naofunyan.bookcover.updates

import android.app.Application
import android.content.Intent
import android.content.pm.PackageInstaller
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class GithubAppUpdateInstallerTest {

    private lateinit var context: Application

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        GithubAppUpdateInstaller.reset()
    }

    @After
    fun tearDown() {
        GithubAppUpdateInstaller.reset()
    }

    @Test
    fun `cleanupStaleFilesAndSessions removes leftover downloaded APKs in cacheDir updates`() {
        val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
        val staleApk = File(updatesDir, "bookcover-update-stale.apk.tmp").apply {
            writeBytes(byteArrayOf(1, 2, 3, 4))
        }
        assertTrue(staleApk.exists())

        GithubAppUpdateInstaller.cleanupStaleFilesAndSessions(context)

        assertFalse("Stale APK must be deleted", staleApk.exists())
        assertFalse("Empty updates cache directory should be removed", updatesDir.exists())
    }

    @Test
    fun `startUpdate enters NeedsInstallPermission when unknown sources permission is missing`() {
        Shadows.shadowOf(context.packageManager).setCanRequestPackageInstalls(false)
        val release = GithubReleaseInfo(
            tagName = "v1.2.0",
            releaseUrl = "https://github.com/naofunyan/BookCover/releases/tag/v1.2.0",
            apkAssetName = "BookCover-v1.2.0-github.apk",
            apkDownloadUrl = "https://github.com/naofunyan/BookCover/releases/download/v1.2.0/BookCover-v1.2.0-github.apk",
            apkSizeBytes = 4_200_000L,
            checksumUrl = "https://github.com/naofunyan/BookCover/releases/download/v1.2.0/checksums-sha256.txt"
        )

        GithubAppUpdateInstaller.startUpdate(context, release, context)

        assertEquals(UpdateInstallState.NeedsInstallPermission, GithubAppUpdateInstaller.state.value)
    }

    @Test
    fun `startUpdate reports error when release lacks verifiable github apk or checksum`() {
        Shadows.shadowOf(context.packageManager).setCanRequestPackageInstalls(true)
        val release = GithubReleaseInfo(
            tagName = "v1.2.0",
            releaseUrl = "https://github.com/naofunyan/BookCover/releases/tag/v1.2.0"
        )

        GithubAppUpdateInstaller.startUpdate(context, release, context)

        assertTrue(GithubAppUpdateInstaller.state.value is UpdateInstallState.Error)
    }

    @Test
    fun `UpdateInstallResultReceiver handles user confirmation, user abort, and failure`() = runTest {
        val receiver = UpdateInstallResultReceiver()

        // 1. STATUS_PENDING_USER_ACTION emits confirm intent for foreground Activity
        var receivedConfirmIntent: Intent? = null
        val collector = launch {
            receivedConfirmIntent = GithubAppUpdateInstaller.pendingConfirmIntent.first()
        }
        testScheduler.runCurrent()

        val confirmPayload = Intent("android.content.pm.action.CONFIRM_INSTALL")
        val pendingBroadcast = Intent(UpdateInstallResultReceiver.ACTION_INSTALL_RESULT).apply {
            putExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_PENDING_USER_ACTION)
            putExtra(Intent.EXTRA_INTENT, confirmPayload)
        }
        receiver.onReceive(context, pendingBroadcast)
        testScheduler.runCurrent()
        collector.cancel()

        assertEquals(UpdateInstallState.WaitingForUserConfirmation, GithubAppUpdateInstaller.state.value)
        assertEquals("android.content.pm.action.CONFIRM_INSTALL", receivedConfirmIntent?.action)

        // 2. User taps Cancel -> STATUS_FAILURE_ABORTED resets silently to Idle
        val abortBroadcast = Intent(UpdateInstallResultReceiver.ACTION_INSTALL_RESULT).apply {
            putExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE_ABORTED)
        }
        receiver.onReceive(context, abortBroadcast)
        assertEquals(UpdateInstallState.Idle, GithubAppUpdateInstaller.state.value)

        // 3. Real failure -> Error state & cache cleaned
        val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
        val leftover = File(updatesDir, "leftover.apk.tmp").apply { writeText("x") }
        val failBroadcast = Intent(UpdateInstallResultReceiver.ACTION_INSTALL_RESULT).apply {
            putExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE_CONFLICT)
            putExtra(PackageInstaller.EXTRA_STATUS_MESSAGE, "INSTALL_FAILED_UPDATE_INCOMPATIBLE")
        }
        receiver.onReceive(context, failBroadcast)
        val err = GithubAppUpdateInstaller.state.value as UpdateInstallState.Error
        assertTrue(err.message.contains("INSTALL_FAILED_UPDATE_INCOMPATIBLE"))
        assertFalse(leftover.exists())
    }
}
