package com.cellsense.core.common.math

import org.junit.Assert.assertEquals
import org.junit.Test

class SessionEnergyCalculatorTest {

    @Test
    fun `prefers valid charge counter delta over integrated fallback`() {
        val result = SessionEnergyCalculator.chargedMah(
            startChargeCounterUah = 1_000_000L,
            endChargeCounterUah = 2_500_000L,
            integratedMahFallback = 3_200.0,
        )
        assertEquals(1_500.0, result, 0.001)
    }

    @Test
    fun `falling charge counter clamps to zero instead of falling back to integratedMah`() {
        assertEquals(
            0.0,
            SessionEnergyCalculator.chargedMah(
                startChargeCounterUah = 3_000_000L,
                endChargeCounterUah = 2_500_000L,
                integratedMahFallback = 499.0,
            ),
            0.001,
        )
    }

    @Test
    fun `falls back to integratedMah when charge counter is missing or unchanged`() {
        assertEquals(
            820.0,
            SessionEnergyCalculator.chargedMah(
                startChargeCounterUah = 0L,
                endChargeCounterUah = 0L,
                integratedMahFallback = 820.0,
            ),
            0.001,
        )
        assertEquals(
            640.0,
            SessionEnergyCalculator.chargedMah(
                startChargeCounterUah = 3_000_000L,
                endChargeCounterUah = 3_000_000L,
                integratedMahFallback = 640.0,
            ),
            0.001,
        )
    }

    @Test
    fun `clamps negative fallback to zero`() {
        assertEquals(
            0.0,
            SessionEnergyCalculator.chargedMah(
                startChargeCounterUah = 0L,
                endChargeCounterUah = 0L,
                integratedMahFallback = -120.0,
            ),
            0.001,
        )
    }
}
