package com.naofunyan.bookcover.updates

object AppUpdateInstallerFactory {
    fun create(): AppUpdateInstaller = GithubAppUpdateInstaller
}
