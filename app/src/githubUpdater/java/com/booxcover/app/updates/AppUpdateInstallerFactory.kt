package com.booxcover.app.updates

object AppUpdateInstallerFactory {
    fun create(): AppUpdateInstaller = GithubAppUpdateInstaller
}
