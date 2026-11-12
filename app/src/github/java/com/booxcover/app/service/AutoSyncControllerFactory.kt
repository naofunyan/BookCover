package com.booxcover.app.service

import android.content.Context

object AutoSyncControllerFactory {
    fun create(context: Context): AutoSyncController = GithubAutoSyncController(context.applicationContext)
}
