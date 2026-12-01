package com.naofunyan.bookcover.updates

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import androidx.core.net.toUri
import com.naofunyan.bookcover.BuildConfig
import com.naofunyan.bookcover.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.Locale

/**
 * GitHub-only in-app updater that downloads the official release APK into app-private cache,
 * verifies its SHA-256 digest against `checksums-sha256.txt` plus APK package/version/signature
 * metadata, streams it into Android's [PackageInstaller.Session], and immediately deletes the
 * temporary APK file from cache.
 */
object GithubAppUpdateInstaller : AppUpdateInstaller {

    private const val TAG = "GithubAppUpdater"
    private const val UPDATES_CACHE_DIR = "updates"
    private const val MAX_REDIRECTS = 3
    private const val CONNECT_TIMEOUT_MS = 10_000
    private const val READ_TIMEOUT_MS = 20_000
    private const val PROGRESS_STEP_PERCENT = 5
    private const val PROGRESS_STEP_INTERVAL_MS = 500L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _state = MutableStateFlow<UpdateInstallState>(UpdateInstallState.Idle)
    private val _pendingConfirmIntent = MutableSharedFlow<Intent>(extraBufferCapacity = 1)

    override val isSupported: Boolean = true
    override val state: StateFlow<UpdateInstallState> = _state.asStateFlow()
    override val pendingConfirmIntent: SharedFlow<Intent> = _pendingConfirmIntent.asSharedFlow()

    @Volatile
    private var activeJob: Job? = null

    @Volatile
    private var activeConnection: HttpURLConnection? = null

    @Volatile
    private var activeSessionId: Int? = null

    override fun canRequestPackageInstalls(context: Context): Boolean {
        return try {
            context.packageManager.canRequestPackageInstalls()
        } catch (_: Exception) {
            false
        }
    }

    override fun openUnknownSourcesSettings(context: Context): Boolean {
        return try {
            val intent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                "package:${context.packageName}".toUri()
            ).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        } catch (e: Exception) {
            Log.w(TAG, "Unable to open unknown sources settings: ${e.message}")
            false
        }
    }

    override fun startUpdate(context: Context, release: GithubReleaseInfo, localizedContext: Context) {
        val appContext = context.applicationContext
        if (activeJob?.isActive == true) return

        if (!release.supportsInAppUpdate) {
            _state.value = UpdateInstallState.Error(
                localizedContext.getString(R.string.update_install_error_no_asset)
            )
            return
        }

        if (!canRequestPackageInstalls(appContext)) {
            _state.value = UpdateInstallState.NeedsInstallPermission
            return
        }

        val apkName = release.apkAssetName!!
        val apkUrl = release.apkDownloadUrl!!
        val checksumUrl = release.checksumUrl!!

        activeJob = scope.launch {
            var tempApkFile: File? = null
            try {
                // Sweep any stale files or abandoned sessions before starting fresh.
                deleteUpdatesCacheDir(appContext)
                abandonStaleSessions(appContext, keepSessionId = null)

                _state.value = UpdateInstallState.Downloading(
                    downloadedBytes = 0L,
                    totalBytes = release.apkSizeBytes,
                    progressPercent = if (release.apkSizeBytes > 0L) 0 else -1
                )

                val updatesDir = File(appContext.cacheDir, UPDATES_CACHE_DIR).apply { mkdirs() }
                tempApkFile = File(updatesDir, "bookcover-update-${System.currentTimeMillis()}.apk.tmp")

                val actualSha256 = downloadApkAndComputeSha256(
                    initialUrl = apkUrl,
                    targetFile = tempApkFile,
                    expectedSizeHint = release.apkSizeBytes,
                    localizedContext = localizedContext
                )

                _state.value = UpdateInstallState.Verifying

                val checksumsText = downloadChecksumsText(
                    initialUrl = checksumUrl,
                    localizedContext = localizedContext
                )
                val expectedSha256 = GithubUpdateChecker.parseChecksumForAsset(checksumsText, apkName)
                    ?: throw UpdateVerificationException(
                        reasonCode = "CHECKSUM_MISSING",
                        message = localizedContext.getString(R.string.update_install_error_checksum_missing)
                    )

                if (!actualSha256.equals(expectedSha256, ignoreCase = true)) {
                    throw UpdateVerificationException(
                        reasonCode = "CHECKSUM_MISMATCH",
                        message = localizedContext.getString(R.string.update_install_error_checksum_mismatch)
                    )
                }

                verifyArchiveMetadataAndSignature(
                    context = appContext,
                    apkFile = tempApkFile,
                    localizedContext = localizedContext
                )

                _state.value = UpdateInstallState.StagingInstall
                stageAndCommitSession(appContext, tempApkFile)
            } catch (e: CancellationException) {
                _state.value = UpdateInstallState.Idle
                throw e
            } catch (e: UpdateVerificationException) {
                Log.w(TAG, "In-app update rejected by verification gate: ${e.reasonCode}")
                _state.value = UpdateInstallState.Error(e.message.orEmpty())
            } catch (e: Exception) {
                Log.w(TAG, "In-app update failed: ${e.message}", e)
                val fallback = localizedContext.getString(R.string.update_install_error_generic)
                _state.value = UpdateInstallState.Error(e.message?.takeIf { it.isNotBlank() } ?: fallback)
            } finally {
                activeConnection = null
                // Always delete the downloaded APK immediately once streamed into PackageInstaller
                // or on any failure/cancellation so zero temporary APKs remain on disk.
                tempApkFile?.let { file ->
                    runCatching { file.delete() }
                }
                deleteEmptyUpdatesCacheDir(appContext)
            }
        }
    }

    override fun cancel() {
        val job = activeJob
        activeJob = null
        runCatching { activeConnection?.disconnect() }
        activeConnection = null
        job?.cancel()
        if (_state.value.isInProgress || _state.value is UpdateInstallState.NeedsInstallPermission) {
            _state.value = UpdateInstallState.Idle
        }
    }

    override fun reset() {
        if (activeJob?.isActive == true) {
            cancel()
        }
        _state.value = UpdateInstallState.Idle
    }

    override fun cleanupStaleFilesAndSessions(context: Context) {
        val appContext = context.applicationContext
        if (activeJob?.isActive == true) return
        deleteUpdatesCacheDir(appContext)
        abandonStaleSessions(appContext, keepSessionId = activeSessionId)
    }

    internal fun onInstallConfirmationRequired(context: Context, confirmIntent: Intent) {
        _state.value = UpdateInstallState.WaitingForUserConfirmation
        val emitted = _pendingConfirmIntent.tryEmit(confirmIntent)
        if (!emitted || _pendingConfirmIntent.subscriptionCount.value == 0) {
            // Fallback when UI collector is temporarily detached.
            try {
                val launchIntent = Intent(confirmIntent).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(launchIntent)
            } catch (e: Exception) {
                Log.w(TAG, "Unable to launch PackageInstaller confirmation directly: ${e.message}")
            }
        }
    }

    internal fun onInstallSucceeded(context: Context) {
        activeSessionId = null
        _state.value = UpdateInstallState.Idle
        deleteUpdatesCacheDir(context.applicationContext)
    }

    internal fun onInstallCancelledByUser() {
        activeSessionId = null
        _state.value = UpdateInstallState.Idle
    }

    internal fun onInstallFailed(context: Context, message: String) {
        activeSessionId = null
        _state.value = UpdateInstallState.Error(message)
        deleteUpdatesCacheDir(context.applicationContext)
    }

    private suspend fun openValidatedConnection(
        initialUrl: String,
        localizedContext: Context
    ): HttpURLConnection = withContext(Dispatchers.IO) {
        var currentUrl = GithubUpdateChecker.sanitizeAssetDownloadUrl(initialUrl)
            ?: throw UpdateVerificationException(
                reasonCode = "UNTRUSTED_URL",
                message = localizedContext.getString(R.string.update_install_error_untrusted_url)
            )

        repeat(MAX_REDIRECTS + 1) {
            if (!currentCoroutineContext().isActive) throw CancellationException()
            val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                instanceFollowRedirects = false
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                setRequestProperty("User-Agent", "BookCover/${BuildConfig.VERSION_NAME}")
                setRequestProperty("Accept", "application/octet-stream")
            }
            activeConnection = conn
            val code = conn.responseCode
            if (code in 300..399) {
                val location = conn.getHeaderField("Location")?.trim()
                conn.disconnect()
                activeConnection = null
                if (location.isNullOrEmpty() || !GithubUpdateChecker.isAllowedAssetRedirectUrl(location)) {
                    throw UpdateVerificationException(
                        reasonCode = "UNTRUSTED_URL",
                        message = localizedContext.getString(R.string.update_install_error_untrusted_url)
                    )
                }
                currentUrl = location
                return@repeat
            }
            if (code !in 200..299) {
                conn.disconnect()
                activeConnection = null
                throw IOException(localizedContext.getString(R.string.update_error_http, code))
            }
            return@withContext conn
        }
        throw IOException(localizedContext.getString(R.string.update_install_error_untrusted_url))
    }

    private suspend fun downloadApkAndComputeSha256(
        initialUrl: String,
        targetFile: File,
        expectedSizeHint: Long,
        localizedContext: Context
    ): String {
        val conn = openValidatedConnection(initialUrl, localizedContext)
        try {
            val contentLength = conn.contentLengthLong
            if (contentLength > GithubUpdateChecker.MAX_APK_BYTES) {
                throw UpdateVerificationException(
                    reasonCode = "TOO_LARGE",
                    message = localizedContext.getString(R.string.update_install_error_too_large)
                )
            }
            val effectiveTotal = when {
                contentLength > 0L -> contentLength
                expectedSizeHint > 0L -> expectedSizeHint
                else -> -1L
            }

            val digest = MessageDigest.getInstance("SHA-256")
            val buffer = ByteArray(16 * 1024)
            var downloaded = 0L
            var lastEmittedPercent = -1
            var lastEmittedTimeMs = 0L

            conn.inputStream.use { input ->
                FileOutputStream(targetFile).use { output ->
                    while (true) {
                        if (!currentCoroutineContext().isActive) {
                            throw CancellationException()
                        }
                        val read = input.read(buffer)
                        if (read <= 0) break
                        downloaded += read
                        if (downloaded > GithubUpdateChecker.MAX_APK_BYTES) {
                            throw UpdateVerificationException(
                                reasonCode = "TOO_LARGE",
                                message = localizedContext.getString(R.string.update_install_error_too_large)
                            )
                        }
                        output.write(buffer, 0, read)
                        digest.update(buffer, 0, read)

                        val percent = if (effectiveTotal > 0L) {
                            ((downloaded * 100L) / effectiveTotal).toInt().coerceIn(0, 100)
                        } else {
                            -1
                        }
                        val nowMs = SystemClock.elapsedRealtime()
                        val shouldEmit = when {
                            percent == 100 && lastEmittedPercent != 100 -> true
                            percent >= 0 && (percent - lastEmittedPercent >= PROGRESS_STEP_PERCENT) -> true
                            nowMs - lastEmittedTimeMs >= PROGRESS_STEP_INTERVAL_MS -> true
                            else -> false
                        }
                        if (shouldEmit) {
                            lastEmittedPercent = percent
                            lastEmittedTimeMs = nowMs
                            _state.value = UpdateInstallState.Downloading(
                                downloadedBytes = downloaded,
                                totalBytes = effectiveTotal.coerceAtLeast(0L),
                                progressPercent = percent
                            )
                        }
                    }
                    output.flush()
                }
            }

            if (downloaded <= 0L) {
                throw IOException(localizedContext.getString(R.string.update_install_error_generic))
            }
            _state.value = UpdateInstallState.Downloading(
                downloadedBytes = downloaded,
                totalBytes = downloaded,
                progressPercent = 100
            )
            return digest.digest().toLowerHex()
        } finally {
            conn.disconnect()
            activeConnection = null
        }
    }

    private suspend fun downloadChecksumsText(
        initialUrl: String,
        localizedContext: Context
    ): String {
        val conn = openValidatedConnection(initialUrl, localizedContext)
        try {
            return conn.inputStream.use {
                GithubUpdateChecker.readBoundedUtf8(it, GithubUpdateChecker.MAX_CHECKSUMS_BYTES)
            }
        } finally {
            conn.disconnect()
            activeConnection = null
        }
    }

    private fun verifyArchiveMetadataAndSignature(
        context: Context,
        apkFile: File,
        localizedContext: Context
    ) {
        val pm = context.packageManager
        val archiveInfo = getArchivePackageInfo(pm, apkFile.absolutePath)
            ?: throw UpdateVerificationException(
                reasonCode = "INVALID_APK",
                message = localizedContext.getString(R.string.update_install_error_invalid_apk)
            )

        if (archiveInfo.packageName != context.packageName) {
            throw UpdateVerificationException(
                reasonCode = "INVALID_APK",
                message = localizedContext.getString(R.string.update_install_error_invalid_apk)
            )
        }

        val installedInfo = getInstalledPackageInfo(pm, context.packageName)
            ?: throw UpdateVerificationException(
                reasonCode = "SIGNATURE_MISMATCH",
                message = localizedContext.getString(R.string.update_install_error_signature_mismatch)
            )

        if (archiveInfo.longVersionCode < installedInfo.longVersionCode) {
            throw UpdateVerificationException(
                reasonCode = "DOWNGRADE_BLOCKED",
                message = localizedContext.getString(R.string.update_install_error_downgrade)
            )
        }

        val installedCerts = extractSigningCertSha256s(installedInfo)
        val archiveCerts = extractSigningCertSha256s(archiveInfo)
        if (installedCerts.isEmpty() || archiveCerts.isEmpty() || archiveCerts.none { it in installedCerts }) {
            throw UpdateVerificationException(
                reasonCode = "SIGNATURE_MISMATCH",
                message = localizedContext.getString(R.string.update_install_error_signature_mismatch)
            )
        }
    }

    // Compiled strictly in the `github` flavor (`src/githubUpdater`); `play` and `fdroid` ship NoOpAppUpdateInstaller.
    @SuppressLint("RequestInstallPackagesPolicy")
    private fun stageAndCommitSession(context: Context, apkFile: File) {
        val installer = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(context.packageName)
            setSize(apkFile.length())
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_REQUIRED)
            }
        }

        var sessionId = -1
        var session: PackageInstaller.Session? = null
        try {
            sessionId = installer.createSession(params)
            activeSessionId = sessionId
            session = installer.openSession(sessionId)

            FileInputStream(apkFile).use { input ->
                session.openWrite("base.apk", 0L, apkFile.length()).use { output ->
                    val buffer = ByteArray(16 * 1024)
                    while (true) {
                        val n = input.read(buffer)
                        if (n <= 0) break
                        output.write(buffer, 0, n)
                    }
                    session.fsync(output)
                }
            }

            val callbackIntent = Intent(context, UpdateInstallResultReceiver::class.java).apply {
                action = UpdateInstallResultReceiver.ACTION_INSTALL_RESULT
                putExtra(UpdateInstallResultReceiver.EXTRA_SESSION_ID, sessionId)
            }
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
            val pendingIntent = PendingIntent.getBroadcast(context, sessionId, callbackIntent, flags)

            session.commit(pendingIntent.intentSender)
            session.close()
            session = null
            _state.value = UpdateInstallState.WaitingForUserConfirmation
        } catch (e: Exception) {
            runCatching { session?.abandon() }
            runCatching { session?.close() }
            if (sessionId != -1) {
                runCatching { installer.abandonSession(sessionId) }
            }
            activeSessionId = null
            throw e
        }
    }

    @Suppress("DEPRECATION")
    private fun getArchivePackageInfo(pm: PackageManager, apkPath: String): PackageInfo? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageArchiveInfo(
                apkPath,
                PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong())
            )
        } else {
            pm.getPackageArchiveInfo(apkPath, PackageManager.GET_SIGNING_CERTIFICATES)
        }
    }

    @Suppress("DEPRECATION")
    private fun getInstalledPackageInfo(pm: PackageManager, packageName: String): PackageInfo? {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(
                    packageName,
                    PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong())
                )
            } else {
                pm.getPackageInfo(packageName, PackageManager.GET_SIGNING_CERTIFICATES)
            }
        } catch (_: Exception) {
            null
        }
    }

    internal fun extractSigningCertSha256s(packageInfo: PackageInfo): Set<String> {
        val signingInfo = packageInfo.signingInfo ?: return emptySet()
        val signers = if (signingInfo.hasMultipleSigners()) {
            signingInfo.apkContentsSigners
        } else {
            signingInfo.signingCertificateHistory
        } ?: return emptySet()

        val digest = MessageDigest.getInstance("SHA-256")
        return signers.map { sig ->
            digest.reset()
            digest.digest(sig.toByteArray()).toLowerHex()
        }.toSet()
    }

    private fun deleteUpdatesCacheDir(context: Context) {
        val dir = File(context.cacheDir, UPDATES_CACHE_DIR)
        if (!dir.exists()) return
        runCatching {
            dir.listFiles()?.forEach { child ->
                runCatching { child.deleteRecursively() }
            }
            dir.delete()
        }
    }

    private fun deleteEmptyUpdatesCacheDir(context: Context) {
        val dir = File(context.cacheDir, UPDATES_CACHE_DIR)
        if (dir.exists() && dir.listFiles().isNullOrEmpty()) {
            runCatching { dir.delete() }
        }
    }

    private fun abandonStaleSessions(context: Context, keepSessionId: Int?) {
        val installer = runCatching { context.packageManager.packageInstaller }.getOrNull() ?: return
        val sessions = runCatching { installer.mySessions }.getOrNull() ?: return
        for (info in sessions) {
            if (keepSessionId != null && info.sessionId == keepSessionId) continue
            runCatching { installer.abandonSession(info.sessionId) }
        }
    }

    private fun ByteArray.toLowerHex(): String =
        joinToString(separator = "") { b -> String.format(Locale.ROOT, "%02x", b.toInt() and 0xFF) }

    private class UpdateVerificationException(val reasonCode: String, message: String) : Exception(message)
}
