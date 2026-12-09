package com.cellsense.core.telemetry.engine

import com.cellsense.core.model.BatterySnapshot
import com.cellsense.core.model.ChargeStatus
import com.cellsense.core.model.ChargingSession
import com.cellsense.core.model.DeviceCalibration
import com.cellsense.core.model.DischargeSession
import com.cellsense.core.model.PluggedType
import com.cellsense.core.model.ThermalCondition
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionStateMachineTest {

    private val calibration = DeviceCalibration(detectedDesignCapacityMah = 5_000)

    @Test
    fun `charging 30 to 80 percent produces valid health measurement on unplug`() {
        val sm = SessionStateMachine()

        val r1 = sm.onSnapshot(
            snapshot(
                ts = 0L,
                level = 30,
                currentUa = 2_000_000L,
                powerMw = 8_000,
                chargeCounterUah = 1_400_000L,
                status = ChargeStatus.CHARGING,
                isScreenOn = false,
            ),
            calibration,
        )
        assertNotNull(r1.updatedChargingSession)
        assertNull(r1.healthMeasurement)

        val r2 = sm.onSnapshot(
            snapshot(
                ts = 180_000L,
                level = 80,
                currentUa = 2_000_000L,
                powerMw = 8_400,
                chargeCounterUah = 3_675_000L,
                status = ChargeStatus.CHARGING,
                isScreenOn = false,
            ),
            calibration,
        )
        assertTrue(r2.updatedChargingSession?.isValidForHealth == true)

        val r3 = sm.onSnapshot(
            snapshot(
                ts = 240_000L,
                level = 80,
                currentUa = -500_000L,
                powerMw = -2_000,
                chargeCounterUah = 3_675_000L,
                status = ChargeStatus.DISCHARGING,
                isScreenOn = true,
            ),
            calibration,
        )
        assertNotNull(r3.closedChargingSession)
        assertNotNull(r3.healthMeasurement)
        assertEquals(4_550, r3.healthMeasurement?.measuredCapMah)
        assertEquals(91, r3.healthMeasurement?.healthPercent)
        assertNotNull(r3.updatedDischargeSession)
    }

    @Test
    fun `discharge session accurately splits screen-on and screen-off drain`() {
        val sm = SessionStateMachine()
        sm.onSnapshot(
            snapshot(0L, 75, -600_000L, -2_340, 3_400_000L, ChargeStatus.DISCHARGING, isScreenOn = true),
            calibration,
        )
        val onStep = sm.onSnapshot(
            snapshot(60_000L, 74, -600_000L, -2_340, 3_390_000L, ChargeStatus.DISCHARGING, isScreenOn = false),
            calibration,
        )
        assertEquals(60_000L, onStep.updatedDischargeSession?.screenOnDurationMs)
        assertEquals(1, onStep.updatedDischargeSession?.screenOnDropPct)
        assertEquals(0L, onStep.updatedDischargeSession?.screenOffDurationMs)

        val offStep = sm.onSnapshot(
            snapshot(120_000L, 74, -120_000L, -460, 3_388_000L, ChargeStatus.DISCHARGING, isScreenOn = false),
            calibration,
        )
        assertEquals(60_000L, offStep.updatedDischargeSession?.screenOffDurationMs)
        assertEquals(0, offStep.updatedDischargeSession?.screenOffDropPct)
    }

    @Test
    fun `clearOngoingChargingSession suppresses recreation until charger unplugs`() {
        val sm = SessionStateMachine()
        val initial = sm.onSnapshot(
            snapshot(0L, 50, 2_000_000L, 8_000, 2_500_000L, ChargeStatus.CHARGING, isScreenOn = true),
            calibration,
        )
        assertNotNull(initial.updatedChargingSession)

        sm.clearOngoingChargingSession()

        val whileStillPlugged = sm.onSnapshot(
            snapshot(10_000L, 51, 2_000_000L, 8_000, 2_520_000L, ChargeStatus.CHARGING, isScreenOn = true),
            calibration,
        )
        assertNull(whileStillPlugged.updatedChargingSession)

        sm.onSnapshot(
            snapshot(20_000L, 51, -500_000L, -2_000, 2_520_000L, ChargeStatus.DISCHARGING, isScreenOn = true),
            calibration,
        )
        val afterReplug = sm.onSnapshot(
            snapshot(30_000L, 51, 2_000_000L, 8_000, 2_525_000L, ChargeStatus.CHARGING, isScreenOn = true),
            calibration,
        )
        assertNotNull(afterReplug.updatedChargingSession)
    }

    @Test
    fun `isDrainMeasured is true only on battery discharge and false while plugged NOT_CHARGING`() {
        val sm = SessionStateMachine()
        sm.onSnapshot(
            snapshot(0L, 60, -500_000L, -2_000, 3_000_000L, ChargeStatus.DISCHARGING, isScreenOn = true),
            calibration,
        )
        val dischargeStep = sm.onSnapshot(
            snapshot(60_000L, 59, -500_000L, -2_000, 2_990_000L, ChargeStatus.DISCHARGING, isScreenOn = true),
            calibration,
        )
        assertTrue(dischargeStep.isDrainMeasured)
        assertTrue(dischargeStep.intervalDrainMah > 0.0)
        assertEquals(60_000L, dischargeStep.monitoredDeltaMs)

        // Plugged bypass-charging / hold (NOT_CHARGING + USB) must NOT pollute measured drain or foreground
        val pluggedHold = sm.onSnapshot(
            snapshot(
                ts = 120_000L,
                level = 59,
                currentUa = 0L,
                powerMw = 0,
                chargeCounterUah = 2_990_000L,
                status = ChargeStatus.NOT_CHARGING,
                isScreenOn = true,
                pluggedType = PluggedType.USB,
            ),
            calibration,
        )
        assertFalse(pluggedHold.isDrainMeasured)
        assertEquals(0.0, pluggedHold.intervalDrainMah, 0.0001)
    }

    @Test
    fun `bridges gaps over 5 minutes using chargeCounter delta when continuously off charger`() {
        val sm = SessionStateMachine()
        sm.onSnapshot(
            snapshot(0L, 80, -200_000L, -800, 4_000_000L, ChargeStatus.DISCHARGING, isScreenOn = false),
            calibration,
        )
        // 30-minute Doze sleep gap where 50 mAh was consumed cleanly on battery
        val wakeStep = sm.onSnapshot(
            snapshot(1_800_000L, 79, -150_000L, -600, 3_950_000L, ChargeStatus.DISCHARGING, isScreenOn = false),
            calibration,
        )
        assertTrue(wakeStep.isDrainMeasured)
        assertEquals(1_800_000L, wakeStep.intervalDeltaMs)
        assertEquals(1_800_000L, wakeStep.monitoredDeltaMs)
        assertEquals(50.0, wakeStep.intervalDrainMah, 0.01)
    }

    @Test
    fun `stale ongoing discharge session older than 12h is closed with original endTimeMs on restart`() {
        val oldEndMs = 1_000L
        val restartMs = oldEndMs + 48 * 3_600_000L // 2 days later
        val staleDischarge = DischargeSession(
            id = 5L,
            startTimeMs = 500L,
            endTimeMs = oldEndMs,
            startLevelPct = 80,
            endLevelPct = 40,
            usedMah = 1_900.0,
            avgTempC = 32.0,
            maxTempC = 35.0,
            screenOnDurationMs = 7_200_000L,
            screenOnUsedMah = 1_400.0,
            screenOnDropPct = 30,
            screenOffDurationMs = 10_000_000L,
            screenOffUsedMah = 500.0,
            screenOffDropPct = 10,
            isOngoing = true,
        )
        val sm = SessionStateMachine(initialDischargeSession = staleDischarge)

        val firstTick = sm.onSnapshot(
            snapshot(restartMs, 65, -400_000L, -1_500, 3_000_000L, ChargeStatus.DISCHARGING, isScreenOn = true),
            calibration,
        )

        val closed = firstTick.closedDischargeSession
        assertNotNull(closed)
        assertEquals(5L, closed!!.id)
        assertEquals(oldEndMs, closed.endTimeMs)
        assertFalse(closed.isOngoing)

        val fresh = firstTick.updatedDischargeSession
        assertNotNull(fresh)
        assertEquals(0L, fresh!!.id)
        assertEquals(restartMs, fresh.startTimeMs)
        assertEquals(65, fresh.startLevelPct)
    }

    @Test
    fun `stale ongoing charging session older than 12h keeps original endTimeMs when service restarts`() {
        val oldEndMs = 2_000L
        val restartMs = oldEndMs + 24 * 3_600_000L
        val staleCharge = ChargingSession(
            id = 9L,
            startTimeMs = 1_000L,
            endTimeMs = oldEndMs,
            startLevelPct = 30,
            endLevelPct = 85,
            startChargeCounterUah = 1_500_000L,
            endChargeCounterUah = 4_000_000L,
            integratedMah = 2_500.0,
            avgPowerWatts = 15.0,
            peakPowerWatts = 18.0,
            peakPowerLevelPct = 40,
            maxTempC = 36.0,
            peakTempLevelPct = 45,
            pluggedType = PluggedType.AC,
            isValidForHealth = true,
            isOngoing = true,
        )
        val sm = SessionStateMachine(initialChargingSession = staleCharge)

        val firstTick = sm.onSnapshot(
            snapshot(restartMs, 50, 2_000_000L, 8_000, 2_500_000L, ChargeStatus.CHARGING, isScreenOn = true),
            calibration,
        )

        val closed = firstTick.closedChargingSession
        assertNotNull(closed)
        assertEquals(9L, closed!!.id)
        assertEquals(oldEndMs, closed.endTimeMs)
        assertFalse(closed.isOngoing)

        val fresh = firstTick.updatedChargingSession
        assertNotNull(fresh)
        assertEquals(0L, fresh!!.id)
        assertEquals(restartMs, fresh.startTimeMs)
        val staleMeasurement = firstTick.healthMeasurement
        assertNotNull(staleMeasurement)
        assertEquals(oldEndMs, staleMeasurement!!.timestampMs)
        assertEquals(9L, staleMeasurement.sessionId)
    }

    @Test
    fun `overnight 8h discharge gap with higher restored level closes stale discharge at original endTimeMs`() {
        val oldEndMs = 1_000L
        val restartMs = oldEndMs + 8 * 3_600_000L
        val staleDischarge = DischargeSession(
            id = 12L,
            startTimeMs = 500L,
            endTimeMs = oldEndMs,
            startLevelPct = 95,
            endLevelPct = 60,
            usedMah = 1_750.0,
            avgTempC = 32.0,
            maxTempC = 34.0,
            screenOnDurationMs = 200L,
            screenOnUsedMah = 1_000.0,
            screenOnDropPct = 20,
            screenOffDurationMs = 300L,
            screenOffUsedMah = 750.0,
            screenOffDropPct = 15,
            isOngoing = true,
        )
        val sm = SessionStateMachine(initialDischargeSession = staleDischarge)

        val firstTick = sm.onSnapshot(
            snapshot(restartMs, 100, -400_000L, -1_600, 4_800_000L, ChargeStatus.DISCHARGING, isScreenOn = true),
            calibration,
        )

        val closed = firstTick.closedDischargeSession
        assertNotNull(closed)
        assertEquals(12L, closed!!.id)
        assertEquals(oldEndMs, closed.endTimeMs)
        assertFalse(closed.isOngoing)

        val fresh = firstTick.updatedDischargeSession
        assertNotNull(fresh)
        assertEquals(0L, fresh!!.id)
        assertEquals(restartMs, fresh.startTimeMs)
        assertEquals(100, fresh.startLevelPct)
    }

    @Test
    fun `8h charging gap followed by unplug closes charging at original endTimeMs and records health measurement`() {
        val oldEndMs = 5_000L
        val restartMs = oldEndMs + 8 * 3_600_000L
        val staleCharge = ChargingSession(
            id = 14L,
            startTimeMs = 1_000L,
            endTimeMs = oldEndMs,
            startLevelPct = 20,
            endLevelPct = 90,
            startChargeCounterUah = 1_000_000L,
            endChargeCounterUah = 4_500_000L,
            integratedMah = 3_500.0,
            avgPowerWatts = 15.0,
            peakPowerWatts = 18.0,
            peakPowerLevelPct = 35,
            maxTempC = 36.0,
            peakTempLevelPct = 50,
            pluggedType = PluggedType.AC,
            isValidForHealth = true,
            isOngoing = true,
        )
        val sm = SessionStateMachine(initialChargingSession = staleCharge)

        val firstTick = sm.onSnapshot(
            snapshot(restartMs, 88, -450_000L, -1_800, 4_400_000L, ChargeStatus.DISCHARGING, isScreenOn = true),
            calibration,
        )

        val closed = firstTick.closedChargingSession
        assertNotNull(closed)
        assertEquals(14L, closed!!.id)
        assertEquals(oldEndMs, closed.endTimeMs)
        assertFalse(closed.isOngoing)

        val measurement = firstTick.healthMeasurement
        assertNotNull(measurement)
        assertEquals(14L, measurement!!.sessionId)
        assertEquals(oldEndMs, measurement.timestampMs)
        assertEquals(5_000, measurement.measuredCapMah)

        val discharge = firstTick.updatedDischargeSession
        assertNotNull(discharge)
        assertEquals(restartMs, discharge!!.startTimeMs)
    }

    @Test
    fun `8h discharge gap followed by active charging closes stale discharge at original endTimeMs`() {
        val oldEndMs = 2_000L
        val restartMs = oldEndMs + 8 * 3_600_000L
        val staleDischarge = DischargeSession(
            id = 17L,
            startTimeMs = 1_000L,
            endTimeMs = oldEndMs,
            startLevelPct = 90,
            endLevelPct = 40,
            usedMah = 2_500.0,
            avgTempC = 33.0,
            maxTempC = 35.0,
            screenOnDurationMs = 500L,
            screenOnUsedMah = 1_500.0,
            screenOnDropPct = 30,
            screenOffDurationMs = 500L,
            screenOffUsedMah = 1_000.0,
            screenOffDropPct = 20,
            isOngoing = true,
        )
        val sm = SessionStateMachine(initialDischargeSession = staleDischarge)

        val firstTick = sm.onSnapshot(
            snapshot(restartMs, 42, 2_000_000L, 8_000, 2_100_000L, ChargeStatus.CHARGING, isScreenOn = true),
            calibration,
        )

        val closed = firstTick.closedDischargeSession
        assertNotNull(closed)
        assertEquals(17L, closed!!.id)
        assertEquals(oldEndMs, closed.endTimeMs)
        assertFalse(closed.isOngoing)
    }

    private fun snapshot(
        ts: Long,
        level: Int,
        currentUa: Long,
        powerMw: Int,
        chargeCounterUah: Long,
        status: ChargeStatus,
        isScreenOn: Boolean,
        pluggedType: PluggedType = if (status == ChargeStatus.CHARGING) PluggedType.AC else PluggedType.NONE,
    ) = BatterySnapshot(
        timestampMs = ts,
        levelPercent = level,
        voltageMv = 4_000,
        rawCurrentUa = currentUa,
        normalizedCurrentUa = currentUa,
        powerMw = powerMw,
        tempDeciC = 340,
        chargeCounterUah = chargeCounterUah,
        energyCounterNwh = 0L,
        status = status,
        pluggedType = pluggedType,
        healthCondition = ThermalCondition.GOOD,
        technology = "Li-poly",
        hardwareCycleCount = 184,
        systemChargeTimeRemainingMs = null,
        isScreenOn = isScreenOn,
    )
}
