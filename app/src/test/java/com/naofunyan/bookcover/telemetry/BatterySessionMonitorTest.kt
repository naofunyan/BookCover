package com.naofunyan.bookcover.telemetry

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class BatterySessionMonitorTest {

    @Test
    fun `tracks unplugged cycle until recharge and calculates averages`() {
        var state = BatteryMonitorState()
        val t0 = 1_000_000_000L
        val twoHours = 2 * 3_600_000L

        // Plugged initially -> no active cycle
        state = BatterySessionMonitor.applyPowerTransition(state, isPlugged = true, batteryPct = 95, timestampMillis = t0)
        assertNull(state.activeCycle)
        assertEquals(0, state.completedCycles.size)

        // Unplugs at 95% -> starts active cycle
        state = BatterySessionMonitor.applyPowerTransition(
            state = state,
            isPlugged = false,
            batteryPct = 95,
            timestampMillis = t0,
            samplePssKb = 40_960,
            cpuDeltaMs = 120L
        )
        assertNotNull(state.activeCycle)
        assertEquals(95, state.activeCycle!!.startBatteryPct)

        // Mid-cycle sample after 1 hour at 93% with higher RAM
        state = BatterySessionMonitor.applyPowerTransition(
            state = state,
            isPlugged = false,
            batteryPct = 93,
            timestampMillis = t0 + (twoHours / 2),
            samplePssKb = 61_440,
            cpuDeltaMs = 200L
        )

        // Simulate 4 syncs on the active cycle
        state = state.copy(
            activeCycle = state.activeCycle!!.copy(
                syncExecutedCount = 4,
                syncSkippedCount = 2,
                totalSyncElapsedMs = 800L,
                maxSyncElapsedMs = 310L
            )
        )

        // Plugs back in after 2 hours at 91% -> completes cycle #1!
        state = BatterySessionMonitor.applyPowerTransition(
            state = state,
            isPlugged = true,
            batteryPct = 91,
            timestampMillis = t0 + twoHours
        )
        assertNull(state.activeCycle)
        assertEquals(1, state.completedCycles.size)

        val report = state.completedCycles.first()
        assertEquals(4, report.batteryDropPct())
        assertEquals(2.0, report.avgDrainPctPerHour(), 0.01)
        assertEquals(200.0, report.avgSyncElapsedMs(), 0.01)
        assertEquals(2.0, report.avgSyncsPerHour(), 0.01)
        assertEquals(50.0, report.avgPssMb(), 0.01)
        assertEquals(60.0, report.peakPssMb(), 0.01)
        assertEquals(320L, report.cpuTimeMsSum)
    }

    @Test
    fun `round trips monitor state serialization cleanly`() {
        val original = BatteryMonitorState(
            activeCycle = BatteryCycleReport(
                id = 100L,
                startTimeMillis = 100L,
                endTimeMillis = 5000L,
                startBatteryPct = 88,
                endBatteryPct = 84,
                syncExecutedCount = 3,
                syncSkippedCount = 1,
                totalSyncElapsedMs = 450L,
                maxSyncElapsedMs = 200L,
                totalPssKbSum = 100_000L,
                pssSampleCount = 2,
                peakPssKb = 55_000,
                cpuTimeMsSum = 900L
            ),
            completedCycles = listOf(
                BatteryCycleReport(
                    id = 10L,
                    startTimeMillis = 10L,
                    endTimeMillis = 90L,
                    startBatteryPct = 100,
                    endBatteryPct = 90,
                    syncExecutedCount = 10,
                    syncSkippedCount = 5,
                    totalSyncElapsedMs = 2000L,
                    maxSyncElapsedMs = 400L,
                    totalPssKbSum = 500_000L,
                    pssSampleCount = 10,
                    peakPssKb = 70_000,
                    cpuTimeMsSum = 1234L
                )
            )
        )
        val decoded = BatterySessionMonitor.deserializeState(BatterySessionMonitor.serializeState(original))
        assertEquals(original, decoded)
    }
}
