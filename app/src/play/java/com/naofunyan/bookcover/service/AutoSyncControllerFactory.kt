package com.naofunyan.bookcover.service

import android.content.Context

object AutoSyncControllerFactory {
    fun create(context: Context): AutoSyncController =
        PlayJobAutoSyncController(context.applicationContext)
}
