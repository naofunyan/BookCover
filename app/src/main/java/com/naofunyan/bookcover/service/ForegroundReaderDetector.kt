package com.naofunyan.bookcover.service

data class ForegroundReaderEvent(
    val packageName: String,
    val timestampMillis: Long
)

interface ForegroundReaderDetector {
    val isSupportedOnFlavor: Boolean
    fun hasUsageAccessPermission(): Boolean
    suspend fun getLastForegroundReader(
        candidatePackages: Set<String>,
        lookbackWindowMillis: Long = 6L * 60L * 60L * 1000L
    ): ForegroundReaderEvent?
}
