package com.cellsense.core.common.math

import com.cellsense.core.model.BatteryHealthTier
import com.cellsense.core.model.ChargeStatus
import com.cellsense.core.model.DeviceCalibration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class AuditV3GuardsTest {

    @Test
    fun `low trickle current near full does not trigger mA quirk even with stale Coulomb reference`() {
        val result = OemCurrentNormalizer.normalize(
            rawCurrentNow = 2L,
            voltageMv = 4_350,
            status = ChargeStatus.CHARGING,
            isScreenOn = true,
            calibration = DeviceCalibration(),
            coulombDeltaReferenceUa = 500_000L,
            manufacturer = "Xiaomi",
            levelPercent = 98,
            rememberedMilliampsQuirk = false,
        )
        assertFalse(result.detectedMilliampsQuirk)
        assertFalse(result.provedByCoulomb)
        assertEquals(2L, result.currentUa)
    }

    @Test
    fun `out of range charge counter returns null calibrating instead of clamping to poor health`() {
        val result = CoulombHealthCalculator.aggregateHealth(
            measurements = emptyList(),
            designCapacityMah = 5_000,
            instantChargeCounterUah = 4_000L, // mAh mistakenly reported as uAh -> 4 mAh
            currentLevelPct = 80,
        )
        assertNull(result.estimatedCapacityMah)
        assertNull(result.healthPercent)
        assertEquals(
            BatteryHealthTier.CALIBRATING,
            CoulombHealthCalculator.classifyHealthTier(result.healthPercent, validSessionCount = 0),
        )
    }
}
