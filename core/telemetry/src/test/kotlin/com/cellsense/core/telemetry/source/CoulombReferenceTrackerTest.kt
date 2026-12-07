package com.cellsense.core.telemetry.source

import com.cellsense.core.common.math.OemCurrentNormalizer
import com.cellsense.core.model.ChargeStatus
import com.cellsense.core.model.DeviceCalibration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class CoulombReferenceTrackerTest {

    @Test
    fun `1-second ticks keep initial anchor across 10s window and retain reference during brief idle steps`() {
        val tracker = CoulombReferenceTracker()
        var chargeUah = 4_000_000L

        // Simulated 1s discharge ticks draining 125 uAh/s (-450 mA)
        for (sec in 0..9) {
            val ref = tracker.updateAndGetReferenceUa(
                chargeCounterUah = chargeUah,
                nowMs = sec * 1_000L,
                isActivelyCharging = false,
            )
            assertNull("Seconds 0..9 should wait for full 10s anchor window (sec=$sec)", ref)
            chargeUah -= 125L
        }

        // At 10s boundary: (3_998_750 - 4_000_000) / (10 / 3600) = -450_000 uA
        val firstComputed = tracker.updateAndGetReferenceUa(
            chargeCounterUah = chargeUah,
            nowMs = 10_000L,
            isActivelyCharging = false,
        )
        assertNotNull(firstComputed)
        assertEquals(-450_000L, firstComputed!!)

        // Non-Samsung device reporting rawCurrentNow = -450 (milliamps quirk) normalizes cleanly
        val normalized = OemCurrentNormalizer.normalize(
            rawCurrentNow = -450L,
            voltageMv = 3_950,
            status = ChargeStatus.DISCHARGING,
            isScreenOn = true,
            calibration = DeviceCalibration(),
            coulombDeltaReferenceUa = firstComputed,
            manufacturer = "Xiaomi",
            levelPercent = 70,
        )
        assertTrue(normalized.detectedMilliampsQuirk)
        assertEquals(-450_000L, normalized.currentUa)

        // Sub-10s ticks inside next window reuse cached ref instead of resetting anchor to null
        val cachedAt11s = tracker.updateAndGetReferenceUa(
            chargeCounterUah = chargeUah - 125L,
            nowMs = 11_000L,
            isActivelyCharging = false,
        )
        assertEquals(-450_000L, cachedAt11s)

        // Idle quantized 10s step (dq == 0) preserves fresh reference instead of collapsing scale 1000x
        val idleStepAt20s = tracker.updateAndGetReferenceUa(
            chargeCounterUah = chargeUah,
            nowMs = 20_000L,
            isActivelyCharging = false,
        )
        assertEquals(-450_000L, idleStepAt20s)
    }

    @Test
    fun `switching between discharging and charging resets coulomb reference anchor`() {
        val tracker = CoulombReferenceTracker()
        tracker.updateAndGetReferenceUa(3_000_000L, 0L, isActivelyCharging = false)
        val dischargeRef = tracker.updateAndGetReferenceUa(2_998_000L, 12_000L, isActivelyCharging = false)
        assertTrue(abs(dischargeRef!!) > 500_000L)

        // Plugging in resets old discharging anchor immediately
        val resetOnPlug = tracker.updateAndGetReferenceUa(2_998_000L, 13_000L, isActivelyCharging = true)
        assertNull(resetOnPlug)
    }
}
