package com.naofunyan.bookcover.updates

import android.content.Context
import android.content.Intent
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Zero-permission no-op installer shipped in `play` and `fdroid` builds so store-managed
 * binaries never reference `PackageInstaller` or unknown-sources installation intents.
 */
object NoOpAppUpdateInstaller : AppUpdateInstaller {
    private val _state = MutableStateFlow<UpdateInstallState>(UpdateInstallState.Idle)
    private val _pendingConfirmIntent = MutableSharedFlow<Intent>(extraBufferCapacity = 0)

    override val isSupported: Boolean = false
    override val state: StateFlow<UpdateInstallState> = _state.asStateFlow()
    override val pendingConfirmIntent: SharedFlow<Intent> = _pendingConfirmIntent.asSharedFlow()

    override fun canRequestPackageInstalls(context: Context): Boolean = false
    override fun openUnknownSourcesSettings(context: Context): Boolean = false
    override fun startUpdate(context: Context, release: GithubReleaseInfo, localizedContext: Context) = Unit
    override fun cancel() = Unit
    override fun reset() = Unit
    override fun cleanupStaleFilesAndSessions(context: Context) = Unit
}

object AppUpdateInstallerFactory {
    fun create(): AppUpdateInstaller = NoOpAppUpdateInstaller
}
