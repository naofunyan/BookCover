package com.naofunyan.bookcover.service

import android.content.Context

object ForegroundReaderDetectorFactory {
    fun create(@Suppress("UNUSED_PARAMETER") context: Context): ForegroundReaderDetector =
        UnsupportedForegroundReaderDetector
}

private object UnsupportedForegroundReaderDetector : ForegroundReaderDetector {
    override val isSupportedOnFlavor: Boolean = false

    override fun hasUsageAccessPermission(): Boolean = false

    override suspend fun getLastForegroundReader(
        candidatePackages: Set<String>,
        lookbackWindowMillis: Long
    ): ForegroundReaderEvent? = null
}
