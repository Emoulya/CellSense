package com.cellsense.feature.widget.coordinator

import com.cellsense.core.model.BatterySnapshot
import com.cellsense.core.model.ChargeStatus
import com.cellsense.core.model.PluggedType
import com.cellsense.core.model.ThermalCondition
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetUpdateCoordinatorTest {

    @Test
    fun `shouldPushUpdate throttles regular ticks while screen is on`() {
        val snap = snapshot(ts = 20_000L, level = 70, status = ChargeStatus.DISCHARGING, screenOn = true)
        assertFalse(
            WidgetUpdateCoordinator.shouldPushUpdate(
                snapshot = snap,
                force = false,
                lastPushMs = 1_000L,
                lastLevelPct = 70,
                lastStatus = ChargeStatus.DISCHARGING,
                lastScreenOn = true,
            ),
        )
        assertTrue(
            WidgetUpdateCoordinator.shouldPushUpdate(
                snapshot = snap.copy(timestampMs = 46_000L),
                force = false,
                lastPushMs = 1_000L,
                lastLevelPct = 70,
                lastStatus = ChargeStatus.DISCHARGING,
                lastScreenOn = true,
            ),
        )
    }

    @Test
    fun `shouldPushUpdate suppresses ticks while screen is off except status change or force`() {
        val offSnap = snapshot(ts = 100_000L, level = 69, status = ChargeStatus.DISCHARGING, screenOn = false)
        assertFalse(
            WidgetUpdateCoordinator.shouldPushUpdate(
                snapshot = offSnap,
                force = false,
                lastPushMs = 1_000L,
                lastLevelPct = 70,
                lastStatus = ChargeStatus.DISCHARGING,
                lastScreenOn = false,
            ),
        )
        assertTrue(
            WidgetUpdateCoordinator.shouldPushUpdate(
                snapshot = offSnap.copy(status = ChargeStatus.CHARGING),
                force = false,
                lastPushMs = 1_000L,
                lastLevelPct = 70,
                lastStatus = ChargeStatus.DISCHARGING,
                lastScreenOn = false,
            ),
        )
        assertTrue(
            WidgetUpdateCoordinator.shouldPushUpdate(
                snapshot = offSnap,
                force = true,
                lastPushMs = 1_000L,
                lastLevelPct = 70,
                lastStatus = ChargeStatus.DISCHARGING,
                lastScreenOn = false,
            ),
        )
    }

    @Test
    fun `shouldPushUpdate triggers immediately on screen wake or level change`() {
        val wakeSnap = snapshot(ts = 5_000L, level = 70, status = ChargeStatus.DISCHARGING, screenOn = true)
        assertTrue(
            WidgetUpdateCoordinator.shouldPushUpdate(
                snapshot = wakeSnap,
                force = false,
                lastPushMs = 1_000L,
                lastLevelPct = 70,
                lastStatus = ChargeStatus.DISCHARGING,
                lastScreenOn = false,
            ),
        )
        assertTrue(
            WidgetUpdateCoordinator.shouldPushUpdate(
                snapshot = wakeSnap.copy(levelPercent = 69),
                force = false,
                lastPushMs = 1_000L,
                lastLevelPct = 70,
                lastStatus = ChargeStatus.DISCHARGING,
                lastScreenOn = true,
            ),
        )
    }

    private fun snapshot(
        ts: Long,
        level: Int,
        status: ChargeStatus,
        screenOn: Boolean,
    ) = BatterySnapshot(
        timestampMs = ts,
        levelPercent = level,
        voltageMv = 4_000,
        rawCurrentUa = -500_000L,
        normalizedCurrentUa = -500_000L,
        powerMw = -2_000,
        tempDeciC = 320,
        chargeCounterUah = 3_500_000L,
        energyCounterNwh = 0L,
        status = status,
        pluggedType = if (status == ChargeStatus.CHARGING) PluggedType.AC else PluggedType.NONE,
        healthCondition = ThermalCondition.GOOD,
        technology = "Li-poly",
        hardwareCycleCount = null,
        systemChargeTimeRemainingMs = null,
        isScreenOn = screenOn,
    )
}
