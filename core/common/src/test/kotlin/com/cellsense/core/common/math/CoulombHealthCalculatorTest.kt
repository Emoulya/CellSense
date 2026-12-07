package com.cellsense.core.common.math

import com.cellsense.core.model.BatteryHealthTier
import com.cellsense.core.model.HealthMeasurement
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CoulombHealthCalculatorTest {

    @Test
    fun `short charge session under 20 percent delta is rejected for health`() {
        val cap = CoulombHealthCalculator.computeSessionCapacityMah(
            startLevelPct = 50,
            endLevelPct = 65,
            startChargeCounterUah = 2_250_000L,
            endChargeCounterUah = 2_925_000L,
            integratedMahFallback = 675.0,
        )
        assertNull(cap)
    }

    @Test
    fun `valid charge session computes full cell capacity from charge counter`() {
        // 30% -> 80% (delta 50%) gained 2,275,000 uAh = 2,275 mAh -> 4,550 mAh full capacity
        val cap = CoulombHealthCalculator.computeSessionCapacityMah(
            startLevelPct = 30,
            endLevelPct = 80,
            startChargeCounterUah = 1_365_000L,
            endChargeCounterUah = 3_640_000L,
            integratedMahFallback = 0.0,
        )
        assertEquals(4_550, cap)
    }

    @Test
    fun `falls back to trapezoidal current integration when charge counter unsupported`() {
        val cap = CoulombHealthCalculator.computeSessionCapacityMah(
            startLevelPct = 20,
            endLevelPct = 70,
            startChargeCounterUah = 0L,
            endChargeCounterUah = 0L,
            integratedMahFallback = 2_200.0,
        )
        assertEquals(4_400, cap)
    }

    @Test
    fun `aggregateHealth weights recent full charge sessions and classifies Good`() {
        val measurements = listOf(
            HealthMeasurement(1, 1, 1_000L, 4_500, 5_000, 90, 85, 55, 180),
            HealthMeasurement(2, 2, 2_000L, 4_560, 5_000, 91, 100, 75, 181),
        )
        val res = CoulombHealthCalculator.aggregateHealth(
            measurements = measurements,
            designCapacityMah = 5_000,
            instantChargeCounterUah = 3_000_000L,
            currentLevelPct = 65,
        )
        assertEquals(91, res.healthPercent)
        assertEquals(4_542, res.estimatedCapacityMah)
        assertEquals(BatteryHealthTier.GOOD, CoulombHealthCalculator.classifyHealthTier(res.healthPercent, measurements.size))
    }

    @Test
    fun `aggregateHealth rejects single-point baseline below 30 percent SoC and returns null pct when design unknown`() {
        val lowSoc = CoulombHealthCalculator.aggregateHealth(
            measurements = emptyList(),
            designCapacityMah = 5_000,
            instantChargeCounterUah = 450_000L,
            currentLevelPct = 10,
        )
        assertNull(lowSoc.estimatedCapacityMah)
        assertNull(lowSoc.healthPercent)

        val validSocUnknownDesign = CoulombHealthCalculator.aggregateHealth(
            measurements = emptyList(),
            designCapacityMah = null,
            instantChargeCounterUah = 2_250_000L,
            currentLevelPct = 50,
        )
        assertEquals(4_500, validSocUnknownDesign.estimatedCapacityMah)
        assertNull(validSocUnknownDesign.healthPercent)
        assertEquals(
            BatteryHealthTier.CALIBRATING,
            CoulombHealthCalculator.classifyHealthTier(validSocUnknownDesign.healthPercent, validSessionCount = 0),
        )
    }
}
