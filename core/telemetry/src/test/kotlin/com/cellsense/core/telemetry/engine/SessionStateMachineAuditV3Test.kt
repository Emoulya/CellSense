package com.cellsense.core.telemetry.engine

import com.cellsense.core.model.BatterySnapshot
import com.cellsense.core.model.ChargeStatus
import com.cellsense.core.model.ChargingSession
import com.cellsense.core.model.DeviceCalibration
import com.cellsense.core.model.PluggedType
import com.cellsense.core.model.ThermalCondition
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class SessionStateMachineAuditV3Test {

    private val cal = DeviceCalibration(detectedDesignCapacityMah = 5_000)

    @Test
    fun `plugged not charging closes active discharge and keeps monitored usage time with zero drain`() {
        val sm = SessionStateMachine()
        // Establish an active battery discharge session first
        sm.onSnapshot(
            snap(ts = 1_000L, elapsed = 1_000L, level = 81, currentUa = -250_000L, status = ChargeStatus.DISCHARGING, plugged = PluggedType.NONE),
            cal,
        )
        // Plug in above charge limit (NOT_CHARGING on AC)
        val res1 = sm.onSnapshot(
            snap(ts = 61_000L, elapsed = 61_000L, level = 80, currentUa = 0L, status = ChargeStatus.NOT_CHARGING, plugged = PluggedType.AC),
            cal,
        )
        val res2 = sm.onSnapshot(
            snap(ts = 121_000L, elapsed = 121_000L, level = 80, currentUa = -50_000L, status = ChargeStatus.NOT_CHARGING, plugged = PluggedType.AC),
            cal,
        )
        assertNotNull(res1.closedDischargeSession)
        assertFalse(res1.closedDischargeSession!!.isOngoing)
        assertNull(res1.updatedDischargeSession)
        assertNull(res2.updatedDischargeSession)
        assertEquals(60_000L, res2.intervalDeltaMs)
        assertEquals(60_000L, res2.monitoredDeltaMs)
        assertFalse(res2.isDrainMeasured)
        assertEquals(0.0, res2.intervalDrainMah, 0.0001)
    }

    @Test
    fun `time spent at FULL does not dilute average charging power`() {
        val sm = SessionStateMachine()
        var elapsed = 1_000L
        // 1 hour of active charging at 20 W (12 steps of 5 min each)
        sm.onSnapshot(
            snap(ts = elapsed, elapsed = elapsed, level = 60, currentUa = 5_000_000L, powerMw = 20_000, status = ChargeStatus.CHARGING, plugged = PluggedType.AC),
            cal,
        )
        repeat(12) {
            elapsed += 300_000L
            sm.onSnapshot(
                snap(ts = elapsed, elapsed = elapsed, level = 99, currentUa = 5_000_000L, powerMw = 20_000, status = ChargeStatus.CHARGING, plugged = PluggedType.AC),
                cal,
            )
        }
        // Leave plugged at FULL (0 W) for 7 hours (84 steps of 5 min)
        var lastResult: SessionStateMachine.TransitionResult? = null
        repeat(84) {
            elapsed += 300_000L
            lastResult = sm.onSnapshot(
                snap(ts = elapsed, elapsed = elapsed, level = 100, currentUa = 0L, powerMw = 0, status = ChargeStatus.FULL, plugged = PluggedType.AC),
                cal,
            )
        }
        val session = lastResult!!.updatedChargingSession!!
        assertEquals(20.0, session.avgPowerWatts, 0.01)
        assertEquals(3_600_000L, session.powerWeightedMs)
    }

    @Test
    fun `time weighted charging average persists across service restart`() {
        val prior = ChargingSession(
            id = 7L,
            startTimeMs = 0L,
            endTimeMs = 2_400_000L, // 40 min
            startLevelPct = 20,
            endLevelPct = 80,
            startChargeCounterUah = 1_000_000L,
            endChargeCounterUah = 4_000_000L,
            integratedMah = 3_000.0,
            avgPowerWatts = 30.0,
            peakPowerWatts = 35.0,
            peakPowerLevelPct = 35,
            maxTempC = 38.0,
            peakTempLevelPct = 60,
            pluggedType = PluggedType.AC,
            isValidForHealth = true,
            isOngoing = true,
            powerWeightedMs = 2_400_000L,
        )
        val sm = SessionStateMachine(initialChargingSession = prior)
        sm.onSnapshot(
            snap(ts = 2_410_000L, elapsed = 2_410_000L, level = 80, currentUa = 750_000L, powerMw = 3_000, status = ChargeStatus.CHARGING, plugged = PluggedType.AC),
            cal,
        )
        val res = sm.onSnapshot(
            snap(ts = 2_470_000L, elapsed = 2_470_000L, level = 81, currentUa = 750_000L, powerMw = 3_000, status = ChargeStatus.CHARGING, plugged = PluggedType.AC),
            cal,
        )
        val updated = res.updatedChargingSession!!
        // (30 * 2_400_000 + 3 * 60_000) / 2_460_000 = 29.34 W (NOT 3.0 W!)
        assertEquals(29.34, updated.avgPowerWatts, 0.1)
    }

    @Test
    fun `first reading after unplug excludes prior charger current`() {
        val sm = SessionStateMachine()
        sm.onSnapshot(
            snap(ts = 1_000L, elapsed = 1_000L, level = 70, currentUa = 4_000_000L, powerMw = 16_000, status = ChargeStatus.CHARGING, plugged = PluggedType.AC),
            cal,
        )
        val unplugRes = sm.onSnapshot(
            snap(ts = 61_000L, elapsed = 61_000L, level = 70, currentUa = -400_000L, powerMw = -1_600, status = ChargeStatus.DISCHARGING, plugged = PluggedType.NONE),
            cal,
        )
        assertEquals(0.0, unplugRes.intervalDrainMah, 0.0001)
        assertEquals(0L, unplugRes.monitoredDeltaMs)

        // Next pure discharge tick integrates accurately
        val nextRes = sm.onSnapshot(
            snap(ts = 121_000L, elapsed = 121_000L, level = 70, currentUa = -400_000L, powerMw = -1_600, status = ChargeStatus.DISCHARGING, plugged = PluggedType.NONE),
            cal,
        )
        // 400 mA * (60s / 3600s) = 6.6667 mAh
        assertEquals(6.6667, nextRes.intervalDrainMah, 0.01)
    }

    @Test
    fun `negative current while plugged charging adds zero to integratedMah`() {
        val sm = SessionStateMachine()
        sm.onSnapshot(
            snap(ts = 1_000L, elapsed = 1_000L, level = 50, currentUa = -500_000L, powerMw = -2_000, status = ChargeStatus.CHARGING, plugged = PluggedType.USB),
            cal,
        )
        val res = sm.onSnapshot(
            snap(ts = 61_000L, elapsed = 61_000L, level = 50, currentUa = -500_000L, powerMw = -2_000, status = ChargeStatus.CHARGING, plugged = PluggedType.USB),
            cal,
        )
        assertEquals(0.0, res.updatedChargingSession!!.integratedMah, 0.0001)
    }

    @Test
    fun `monotonic elapsedRealtime prevents wall clock rollback from breaking intervals`() {
        val sm = SessionStateMachine()
        sm.onSnapshot(
            snap(ts = 1_000_000L, elapsed = 10_000L, level = 80, currentUa = -600_000L, powerMw = -2_400, status = ChargeStatus.DISCHARGING, plugged = PluggedType.NONE),
            cal,
        )
        // Wall clock jumped backward by 10 minutes, but elapsedRealtime moved forward by 60s.
        val res = sm.onSnapshot(
            snap(ts = 400_000L, elapsed = 70_000L, level = 80, currentUa = -600_000L, powerMw = -2_400, status = ChargeStatus.DISCHARGING, plugged = PluggedType.NONE),
            cal,
        )
        assertEquals(60_000L, res.intervalDeltaMs)
        assertEquals(10.0, res.intervalDrainMah, 0.01)
    }

    private fun snap(
        ts: Long,
        elapsed: Long,
        level: Int,
        currentUa: Long,
        powerMw: Int = 0,
        status: ChargeStatus,
        plugged: PluggedType,
    ) = BatterySnapshot(
        timestampMs = ts,
        levelPercent = level,
        voltageMv = 4_000,
        rawCurrentUa = currentUa,
        normalizedCurrentUa = currentUa,
        powerMw = powerMw,
        tempDeciC = 330,
        chargeCounterUah = 3_500_000L,
        energyCounterNwh = 0L,
        status = status,
        pluggedType = plugged,
        healthCondition = ThermalCondition.GOOD,
        technology = "Li-poly",
        hardwareCycleCount = null,
        systemChargeTimeRemainingMs = null,
        isScreenOn = true,
        elapsedRealtimeMs = elapsed,
    )
}
