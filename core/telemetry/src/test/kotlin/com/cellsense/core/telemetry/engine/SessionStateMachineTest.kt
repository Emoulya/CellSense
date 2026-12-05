package com.cellsense.core.telemetry.engine

import com.cellsense.core.model.BatterySnapshot
import com.cellsense.core.model.ChargeStatus
import com.cellsense.core.model.DeviceCalibration
import com.cellsense.core.model.PluggedType
import com.cellsense.core.model.ThermalCondition
import org.junit.Assert.assertEquals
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

    private fun snapshot(
        ts: Long,
        level: Int,
        currentUa: Long,
        powerMw: Int,
        chargeCounterUah: Long,
        status: ChargeStatus,
        isScreenOn: Boolean,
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
        pluggedType = if (status == ChargeStatus.CHARGING) PluggedType.AC else PluggedType.NONE,
        healthCondition = ThermalCondition.GOOD,
        technology = "Li-poly",
        hardwareCycleCount = 184,
        systemChargeTimeRemainingMs = null,
        isScreenOn = isScreenOn,
    )
}
