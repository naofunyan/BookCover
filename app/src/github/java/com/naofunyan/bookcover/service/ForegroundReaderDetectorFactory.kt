package com.naofunyan.bookcover.service

import android.Manifest
import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Process
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object ForegroundReaderDetectorFactory {
    fun create(context: Context): ForegroundReaderDetector =
        UsageStatsForegroundReaderDetector(context.applicationContext)
}

internal class UsageStatsForegroundReaderDetector(
    private val context: Context
) : ForegroundReaderDetector {

    override val isSupportedOnFlavor: Boolean = true

    override fun hasUsageAccessPermission(): Boolean {
        return try {
            val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager ?: return false
            @Suppress("DEPRECATION")
            val mode = appOps.unsafeCheckOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                context.packageName
            )
            when (mode) {
                AppOpsManager.MODE_ALLOWED -> true
                AppOpsManager.MODE_DEFAULT ->
                    context.checkCallingOrSelfPermission(Manifest.permission.PACKAGE_USAGE_STATS) ==
                        PackageManager.PERMISSION_GRANTED
                else -> false
            }
        } catch (_: Exception) {
            false
        }
    }

    override suspend fun getLastForegroundReader(
        candidatePackages: Set<String>,
        lookbackWindowMillis: Long
    ): ForegroundReaderEvent? = withContext(Dispatchers.IO) {
        if (candidatePackages.isEmpty() || lookbackWindowMillis <= 0L || !hasUsageAccessPermission()) {
            return@withContext null
        }

        val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager
            ?: return@withContext null
        val endMillis = System.currentTimeMillis()
        val startMillis = (endMillis - lookbackWindowMillis).coerceAtLeast(0L)

        runCatching {
            val events = usm.queryEvents(startMillis, endMillis) ?: return@runCatching null
            val event = UsageEvents.Event()
            var latestEvent: ForegroundReaderEvent? = null
            while (events.hasNextEvent()) {
                if (!events.getNextEvent(event)) break
                val type = event.eventType
                val isForegroundResume = type == UsageEvents.Event.ACTIVITY_RESUMED
                if (isForegroundResume && event.packageName in candidatePackages) {
                    if (latestEvent == null || event.timeStamp >= latestEvent.timestampMillis) {
                        latestEvent = ForegroundReaderEvent(
                            packageName = event.packageName,
                            timestampMillis = event.timeStamp
                        )
                    }
                }
            }
            latestEvent
        }.getOrNull()
    }
}
