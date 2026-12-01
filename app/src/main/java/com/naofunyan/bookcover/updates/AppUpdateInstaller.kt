package com.naofunyan.bookcover.updates

import android.content.Context
import android.content.Intent
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow

sealed class UpdateInstallState {
    data object Idle : UpdateInstallState()
    data object NeedsInstallPermission : UpdateInstallState()
    data class Downloading(
        val downloadedBytes: Long,
        val totalBytes: Long,
        val progressPercent: Int // -1 when totalBytes is unknown, otherwise 0..100
    ) : UpdateInstallState()
    data object Verifying : UpdateInstallState()
    data object StagingInstall : UpdateInstallState()
    data object WaitingForUserConfirmation : UpdateInstallState()
    data class Error(val message: String) : UpdateInstallState()

    val isInProgress: Boolean
        get() = this is Downloading || this is Verifying || this is StagingInstall
}

/**
 * Flavor-isolated in-app APK updater contract.
 * Implemented only in `src/githubUpdater`; `play` and `fdroid` ship a zero-permission no-op stub.
 */
interface AppUpdateInstaller {
    val isSupported: Boolean
    val state: StateFlow<UpdateInstallState>
    val pendingConfirmIntent: SharedFlow<Intent>

    fun canRequestPackageInstalls(context: Context): Boolean
    fun openUnknownSourcesSettings(context: Context): Boolean
    fun startUpdate(context: Context, release: GithubReleaseInfo, localizedContext: Context)
    fun cancel()
    fun reset()
    fun cleanupStaleFilesAndSessions(context: Context)
}
