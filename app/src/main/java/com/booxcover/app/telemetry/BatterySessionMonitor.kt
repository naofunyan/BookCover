package com.booxcover.app.telemetry

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Debug
import android.os.PowerManager
import android.os.Process
import android.util.Log
import com.booxcover.app.preferences.SyncPreferences
import java.io.File
import java.io.RandomAccessFile
import java.util.Locale
import kotlin.math.abs

data class BatteryCycleReport(
    val id: Long,
    val startTimeMillis: Long,
    val endTimeMillis: Long,
    val startBatteryPct: Int,
    val endBatteryPct: Int,
    val syncExecutedCount: Int,
    val syncSkippedCount: Int,
    val totalSyncElapsedMs: Long,
    val maxSyncElapsedMs: Long,
    val totalPssKbSum: Long,
    val pssSampleCount: Int,
    val peakPssKb: Int,
    val cpuTimeMsSum: Long
) {
    fun durationMillis(nowMillis: Long = System.currentTimeMillis()): Long {
        val effectiveEnd = if (endTimeMillis > startTimeMillis) endTimeMillis else nowMillis
        return (effectiveEnd - startTimeMillis).coerceAtLeast(0L)
    }

    fun batteryDropPct(): Int = (startBatteryPct - endBatteryPct).coerceAtLeast(0)

    fun avgDrainPctPerHour(nowMillis: Long = System.currentTimeMillis()): Double {
        val hours = durationMillis(nowMillis) / 3_600_000.0
        return if (hours >= 0.01) batteryDropPct() / hours else 0.0
    }

    fun avgSyncElapsedMs(): Double =
        if (syncExecutedCount > 0) totalSyncElapsedMs.toDouble() / syncExecutedCount else 0.0

    fun avgSyncsPerHour(nowMillis: Long = System.currentTimeMillis()): Double {
        val hours = durationMillis(nowMillis) / 3_600_000.0
        return if (hours >= 0.01) syncExecutedCount / hours else 0.0
    }

    fun avgPssMb(): Double =
        if (pssSampleCount > 0) (totalPssKbSum.toDouble() / pssSampleCount) / 1024.0 else 0.0

    fun peakPssMb(): Double = peakPssKb / 1024.0
}

data class BatteryMonitorState(
    val activeCycle: BatteryCycleReport? = null,
    val completedCycles: List<BatteryCycleReport> = emptyList()
)

data class LiveResourceSnapshot(
    val batteryPct: Int,
    val isPlugged: Boolean,
    val currentDrawMa: Int?,
    val isPowerSaveMode: Boolean,
    val isBatteryWhitelisted: Boolean,
    val uiProcessPssMb: Double,
    val syncServiceAlive: Boolean,
    val syncProcessPssMb: Double?,
    val jvmHeapUsedMb: Double,
    val jvmHeapMaxMb: Double,
    val nativeHeapMb: Double,
    val processCpuMs: Long,
    val cacheSizeKb: Long,
    val filesSizeKb: Long,
    val thermalStatus: Int = -1,
    val thermalStatusLabel: String = "N/A"
)

object BatterySessionMonitor {

    private const val TAG = "BatterySessionMonitor"
    private const val STATE_FILE_NAME = "battery_monitor_state.txt"
    private const val MAX_COMPLETED_CYCLES = 5
    private val fileLock = Any()

    private fun logWarn(msg: String) {
        try {
            Log.w(TAG, msg)
        } catch (_: Throwable) {}
    }

    // In-process baseline for delta CPU accounting across long-lived processes
    private var lastProcessCpuSampleMs: Long? = null

    private fun safeProcessCpuMs(): Long = try {
        Process.getElapsedCpuTime()
    } catch (_: Throwable) {
        0L
    }

    private fun safeMyPid(): Int = try {
        Process.myPid()
    } catch (_: Throwable) {
        0
    }

    private inline fun <T> withCrossProcessLock(context: Context, block: () -> T): T = synchronized(fileLock) {
        val lockFile = try {
            File(context.filesDir, "$STATE_FILE_NAME.lock")
        } catch (_: Exception) {
            null
        }
        val raf = try {
            lockFile?.let {
                it.parentFile?.mkdirs()
                RandomAccessFile(it, "rw")
            }
        } catch (_: Exception) {
            null
        }
        val channelLock = try {
            raf?.channel?.lock()
        } catch (_: Exception) {
            null
        }
        try {
            block()
        } finally {
            try {
                channelLock?.release()
            } catch (_: Exception) {}
            try {
                raf?.close()
            } catch (_: Exception) {}
        }
    }

    private fun readStateFileUnlocked(context: Context): BatteryMonitorState {
        val file = File(context.filesDir, STATE_FILE_NAME)
        if (!file.exists()) return BatteryMonitorState()
        return try {
            deserializeState(file.readText())
        } catch (_: Exception) {
            BatteryMonitorState()
        }
    }

    fun isEnabled(context: Context): Boolean = try {
        SyncPreferences(context.applicationContext ?: context).isBatteryMonitorEnabled
    } catch (_: Throwable) {
        false
    }

    fun resetAll(context: Context) = withCrossProcessLock(context) {
        val file = File(context.filesDir, STATE_FILE_NAME)
        if (file.exists()) {
            file.delete()
        }
    }

    fun syncPowerState(
        context: Context,
        explicitPlugged: Boolean? = null,
        includeProcessSample: Boolean = true
    ): BatteryMonitorState {
        if (!isEnabled(context)) return BatteryMonitorState()

        val batteryStatus = readBatteryStatus(context)
        val isPlugged = explicitPlugged ?: batteryStatus.first
        val batteryPct = batteryStatus.second
        val now = System.currentTimeMillis()

        val pssKb = if (includeProcessSample && !isPlugged) readCurrentProcessPssKb(context) else null
        val cpuDelta = if (includeProcessSample && !isPlugged) sampleProcessCpuDeltaMs() else 0L

        return updateState(context) { current ->
            applyPowerTransition(
                state = current,
                isPlugged = isPlugged,
                batteryPct = batteryPct,
                timestampMillis = now,
                samplePssKb = pssKb,
                cpuDeltaMs = cpuDelta
            )
        }
    }

    fun recordSyncExecution(
        context: Context,
        elapsedMs: Long,
        cpuDeltaMs: Long,
        isSkipped: Boolean
    ) {
        if (!isEnabled(context)) return

        val (isPlugged, batteryPct) = readBatteryStatus(context)
        val now = System.currentTimeMillis()
        val pssKb = if (!isPlugged) readCurrentProcessPssKb(context) else null
        // Consume process CPU clock baseline so later idle delta doesn't double-count this sync
        lastProcessCpuSampleMs = safeProcessCpuMs()

        updateState(context) { current ->
            val afterPower = applyPowerTransition(
                state = current,
                isPlugged = isPlugged,
                batteryPct = batteryPct,
                timestampMillis = now,
                samplePssKb = pssKb,
                cpuDeltaMs = 0L
            )
            val active = afterPower.activeCycle ?: return@updateState afterPower
            val updated = active.copy(
                endBatteryPct = batteryPct,
                endTimeMillis = now,
                syncExecutedCount = if (isSkipped) active.syncExecutedCount else active.syncExecutedCount + 1,
                syncSkippedCount = if (isSkipped) active.syncSkippedCount + 1 else active.syncSkippedCount,
                totalSyncElapsedMs = if (isSkipped) active.totalSyncElapsedMs else active.totalSyncElapsedMs + elapsedMs.coerceAtLeast(0L),
                maxSyncElapsedMs = if (isSkipped) active.maxSyncElapsedMs else maxOf(active.maxSyncElapsedMs, elapsedMs.coerceAtLeast(0L)),
                cpuTimeMsSum = active.cpuTimeMsSum + cpuDeltaMs.coerceAtLeast(0L)
            )
            afterPower.copy(activeCycle = updated)
        }
    }

    fun captureLiveResourceSnapshot(context: Context): LiveResourceSnapshot {
        val (isPlugged, batteryPct) = readBatteryStatus(context)
        val bm = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
        val rawCurrent = try {
            bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW)
        } catch (_: Exception) {
            null
        }
        val currentMa = rawCurrent?.takeIf { it != Int.MIN_VALUE }?.let { raw ->
            // Some HALs report microamps (uA) and some report milliamps (mA)
            if (abs(raw) >= 10_000) raw / 1000 else raw
        }

        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        val isPowerSave = pm?.isPowerSaveMode == true
        val isWhitelisted = pm?.isIgnoringBatteryOptimizations(context.packageName) == true
        val thermalStatus = if (pm != null) {
            try {
                pm.currentThermalStatus
            } catch (_: Exception) {
                -1
            }
        } else {
            -1
        }
        val thermalLabel = when (thermalStatus) {
            PowerManager.THERMAL_STATUS_NONE -> "NONE (0)"
            PowerManager.THERMAL_STATUS_LIGHT -> "LIGHT (1)"
            PowerManager.THERMAL_STATUS_MODERATE -> "MODERATE (2)"
            PowerManager.THERMAL_STATUS_SEVERE -> "SEVERE (3) [OS pauses JobScheduler]"
            PowerManager.THERMAL_STATUS_CRITICAL -> "CRITICAL (4) [OS pauses JobScheduler]"
            PowerManager.THERMAL_STATUS_EMERGENCY -> "EMERGENCY (5)"
            PowerManager.THERMAL_STATUS_SHUTDOWN -> "SHUTDOWN (6)"
            else -> "N/A"
        }

        var uiPssMb = 0.0
        var syncAlive = false
        var syncPssMb: Double? = null

        try {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            val procs = am?.runningAppProcesses.orEmpty().filter {
                it.processName == context.packageName || it.processName == "${context.packageName}:sync"
            }
            if (procs.isNotEmpty() && am != null) {
                val pids = procs.map { it.pid }.toIntArray()
                val infos = am.getProcessMemoryInfo(pids)
                procs.forEachIndexed { idx, proc ->
                    val pssMb = (infos.getOrNull(idx)?.totalPss ?: 0) / 1024.0
                    if (proc.processName == context.packageName) {
                        uiPssMb = pssMb
                    } else if (proc.processName == "${context.packageName}:sync") {
                        syncAlive = true
                        syncPssMb = pssMb
                    }
                }
            }
        } catch (_: Exception) {}

        val runtime = Runtime.getRuntime()
        val heapUsedMb = (runtime.totalMemory() - runtime.freeMemory()) / (1024.0 * 1024.0)
        val heapMaxMb = runtime.maxMemory() / (1024.0 * 1024.0)
        val nativeHeapMb = Debug.getNativeHeapAllocatedSize() / (1024.0 * 1024.0)
        val processCpuMs = safeProcessCpuMs()
        val cacheKb = folderSizeBytes(context.cacheDir) / 1024L
        val filesKb = folderSizeBytes(context.filesDir) / 1024L

        return LiveResourceSnapshot(
            batteryPct = batteryPct,
            isPlugged = isPlugged,
            currentDrawMa = currentMa,
            isPowerSaveMode = isPowerSave,
            isBatteryWhitelisted = isWhitelisted,
            uiProcessPssMb = uiPssMb,
            syncServiceAlive = syncAlive,
            syncProcessPssMb = syncPssMb,
            jvmHeapUsedMb = heapUsedMb,
            jvmHeapMaxMb = heapMaxMb,
            nativeHeapMb = nativeHeapMb,
            processCpuMs = processCpuMs,
            cacheSizeKb = cacheKb,
            filesSizeKb = filesKb,
            thermalStatus = thermalStatus,
            thermalStatusLabel = thermalLabel
        )
    }

    internal fun applyPowerTransition(
        state: BatteryMonitorState,
        isPlugged: Boolean,
        batteryPct: Int,
        timestampMillis: Long,
        samplePssKb: Int? = null,
        cpuDeltaMs: Long = 0L
    ): BatteryMonitorState {
        val safeBattery = batteryPct.coerceIn(0, 100)
        val active = state.activeCycle

        if (isPlugged) {
            // Unplugged -> Recharging transition finalizes the active cycle into completed history
            if (active != null) {
                val finalized = active.copy(
                    endTimeMillis = maxOf(active.endTimeMillis, timestampMillis),
                    endBatteryPct = safeBattery
                )
                val updatedHistory = (listOf(finalized) + state.completedCycles).take(MAX_COMPLETED_CYCLES)
                return BatteryMonitorState(activeCycle = null, completedCycles = updatedHistory)
            }
            return state
        }

        // Unplugged state
        if (active == null) {
            val initialPssSum = samplePssKb?.toLong()?.coerceAtLeast(0L) ?: 0L
            val initialSamples = if (samplePssKb != null && samplePssKb > 0) 1 else 0
            val started = BatteryCycleReport(
                id = timestampMillis,
                startTimeMillis = timestampMillis,
                endTimeMillis = timestampMillis,
                startBatteryPct = safeBattery,
                endBatteryPct = safeBattery,
                syncExecutedCount = 0,
                syncSkippedCount = 0,
                totalSyncElapsedMs = 0L,
                maxSyncElapsedMs = 0L,
                totalPssKbSum = initialPssSum,
                pssSampleCount = initialSamples,
                peakPssKb = samplePssKb?.coerceAtLeast(0) ?: 0,
                cpuTimeMsSum = cpuDeltaMs.coerceAtLeast(0L)
            )
            return state.copy(activeCycle = started)
        }

        val addPss = samplePssKb?.takeIf { it > 0 }?.toLong() ?: 0L
        val addSample = if (samplePssKb != null && samplePssKb > 0) 1 else 0
        val updatedActive = active.copy(
            endTimeMillis = maxOf(active.endTimeMillis, timestampMillis),
            endBatteryPct = safeBattery,
            totalPssKbSum = active.totalPssKbSum + addPss,
            pssSampleCount = active.pssSampleCount + addSample,
            peakPssKb = maxOf(active.peakPssKb, samplePssKb ?: 0),
            cpuTimeMsSum = active.cpuTimeMsSum + cpuDeltaMs.coerceAtLeast(0L)
        )
        return state.copy(activeCycle = updatedActive)
    }

    internal fun serializeState(state: BatteryMonitorState): String = buildString {
        state.activeCycle?.let { c ->
            appendLine("A|${encodeReport(c)}")
        }
        state.completedCycles.forEach { c ->
            appendLine("C|${encodeReport(c)}")
        }
    }

    internal fun deserializeState(raw: String): BatteryMonitorState {
        var active: BatteryCycleReport? = null
        val completed = mutableListOf<BatteryCycleReport>()
        raw.lineSequence().forEach { line ->
            val trimmed = line.trim()
            if (trimmed.isEmpty()) return@forEach
            val parts = trimmed.split('|')
            if (parts.size < 14) return@forEach
            val report = decodeReport(parts.drop(1)) ?: return@forEach
            when (parts[0]) {
                "A" -> active = report
                "C" -> completed.add(report)
            }
        }
        return BatteryMonitorState(
            activeCycle = active,
            completedCycles = completed.take(MAX_COMPLETED_CYCLES)
        )
    }

    private fun encodeReport(c: BatteryCycleReport): String = listOf(
        c.id,
        c.startTimeMillis,
        c.endTimeMillis,
        c.startBatteryPct,
        c.endBatteryPct,
        c.syncExecutedCount,
        c.syncSkippedCount,
        c.totalSyncElapsedMs,
        c.maxSyncElapsedMs,
        c.totalPssKbSum,
        c.pssSampleCount,
        c.peakPssKb,
        c.cpuTimeMsSum
    ).joinToString("|")

    private fun decodeReport(fields: List<String>): BatteryCycleReport? {
        if (fields.size < 13) return null
        return BatteryCycleReport(
            id = fields[0].toLongOrNull() ?: return null,
            startTimeMillis = fields[1].toLongOrNull() ?: return null,
            endTimeMillis = fields[2].toLongOrNull() ?: return null,
            startBatteryPct = fields[3].toIntOrNull() ?: return null,
            endBatteryPct = fields[4].toIntOrNull() ?: return null,
            syncExecutedCount = fields[5].toIntOrNull() ?: 0,
            syncSkippedCount = fields[6].toIntOrNull() ?: 0,
            totalSyncElapsedMs = fields[7].toLongOrNull() ?: 0L,
            maxSyncElapsedMs = fields[8].toLongOrNull() ?: 0L,
            totalPssKbSum = fields[9].toLongOrNull() ?: 0L,
            pssSampleCount = fields[10].toIntOrNull() ?: 0,
            peakPssKb = fields[11].toIntOrNull() ?: 0,
            cpuTimeMsSum = fields[12].toLongOrNull() ?: 0L
        )
    }

    private fun updateState(
        context: Context,
        transform: (BatteryMonitorState) -> BatteryMonitorState
    ): BatteryMonitorState = withCrossProcessLock(context) {
        val current = readStateFileUnlocked(context)
        val next = transform(current)
        if (next != current) {
            try {
                val target = File(context.filesDir, STATE_FILE_NAME)
                val tmp = File(context.filesDir, "$STATE_FILE_NAME.${safeMyPid()}.tmp")
                val serialized = serializeState(next)
                tmp.writeText(serialized)
                if (!tmp.renameTo(target)) {
                    target.writeText(serialized)
                    tmp.delete()
                }
            } catch (e: Exception) {
                logWarn("Failed to persist battery monitor state: ${e.javaClass.simpleName}")
            }
        }
        next
    }

    private fun readBatteryStatus(context: Context): Pair<Boolean, Int> {
        val bm = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
        val sticky = try {
            context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        } catch (_: Exception) {
            null
        }
        val plugged = (sticky?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0) != 0
        val level = sticky?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = sticky?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val pctFromIntent = if (level >= 0 && scale > 0) ((level * 100f) / scale).toInt() else -1
        val pctFromManager = try {
            bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: -1
        } catch (_: Exception) {
            -1
        }
        val pct = (if (pctFromManager in 1..100) pctFromManager else pctFromIntent).coerceIn(0, 100)
        return plugged to pct
    }

    private fun readCurrentProcessPssKb(context: Context): Int? {
        return try {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return null
            val info = am.getProcessMemoryInfo(intArrayOf(Process.myPid())).firstOrNull() ?: return null
            info.totalPss.takeIf { it > 0 }
        } catch (_: Exception) {
            null
        }
    }

    private fun sampleProcessCpuDeltaMs(): Long {
        val current = safeProcessCpuMs()
        val previous = lastProcessCpuSampleMs
        lastProcessCpuSampleMs = current
        return if (previous == null) 0L else (current - previous).coerceAtLeast(0L)
    }

    private fun folderSizeBytes(dir: File?): Long {
        if (dir == null || !dir.exists()) return 0L
        if (dir.isFile) return dir.length()
        var total = 0L
        dir.listFiles()?.forEach { child ->
            total += if (child.isDirectory) folderSizeBytes(child) else child.length()
        }
        return total
    }

    fun formatDuration(durationMillis: Long): String {
        val totalMinutes = (durationMillis / 60_000L).coerceAtLeast(0L)
        val hours = totalMinutes / 60L
        val mins = totalMinutes % 60L
        return if (hours > 0L) {
            String.format(Locale.US, "%dh %02dm", hours, mins)
        } else {
            val secs = ((durationMillis % 60_000L) / 1000L).coerceAtLeast(0L)
            if (mins > 0L) String.format(Locale.US, "%dm %02ds", mins, secs) else "${secs}s"
        }
    }
}
