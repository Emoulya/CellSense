package com.cellsense.core.common.math

import com.cellsense.core.model.DischargeSession
import org.junit.Assert.assertEquals
import org.junit.Test

class HistoricalDrainRateCalculatorTest {

    @Test
    fun `returns defaults when no qualifying discharge sessions exist`() {
        val rates = HistoricalDrainRateCalculator.compute(emptyList())
        assertEquals(HistoricalDrainRateCalculator.DEFAULT_SCREEN_ON_PCT_PER_HR, rates.screenOnPctPerHr, 0.001)
        assertEquals(HistoricalDrainRateCalculator.DEFAULT_SCREEN_OFF_PCT_PER_HR, rates.screenOffPctPerHr, 0.001)
    }

    @Test
    fun `computes duration weighted average instead of unweighted session average`() {
        val shortHeavy = session(
            onMs = 10 * 60_000L, // 1/6 hr, 5% -> 30%/hr
            onDrop = 5,
            offMs = 30 * 60_000L, // 0.5 hr, 1% -> 2%/hr
            offDrop = 1,
        )
        val longLight = session(
            onMs = 2 * 3_600_000L, // 2 hr, 16% -> 8%/hr
            onDrop = 16,
            offMs = 4 * 3_600_000L, // 4 hr, 4% -> 1%/hr
            offDrop = 4,
        )
        val rates = HistoricalDrainRateCalculator.compute(listOf(shortHeavy, longLight))
        // Weighted on = (5 + 16) / (2 + 1/6) = 21 / 2.1666... = 9.69%/hr (not unweighted 19%/hr!)
        assertEquals(21.0 / (2.0 + 1.0 / 6.0), rates.screenOnPctPerHr, 0.01)
        // Weighted off = (1 + 4) / 4.5 = 1.11%/hr
        assertEquals(5.0 / 4.5, rates.screenOffPctPerHr, 0.01)
    }

    @Test
    fun `clamps extreme rates and includes zero drop standby duration`() {
        val extremeOn = session(onMs = 10 * 60_000L, onDrop = 20, offMs = 60 * 60_000L, offDrop = 0)
        val normalOff = session(onMs = 0L, onDrop = 0, offMs = 60 * 60_000L, offDrop = 2)
        val rates = HistoricalDrainRateCalculator.compute(listOf(extremeOn, normalOff))
        assertEquals(40.0, rates.screenOnPctPerHr, 0.001)
        // 2% over 2h = 1.0%/hr
        assertEquals(1.0, rates.screenOffPctPerHr, 0.001)
    }

    private fun session(onMs: Long, onDrop: Int, offMs: Long, offDrop: Int) = DischargeSession(
        id = 1L,
        startTimeMs = 0L,
        endTimeMs = onMs + offMs,
        startLevelPct = 80,
        endLevelPct = 80 - onDrop - offDrop,
        usedMah = 500.0,
        avgTempC = 30.0,
        maxTempC = 33.0,
        screenOnDurationMs = onMs,
        screenOnUsedMah = 400.0,
        screenOnDropPct = onDrop,
        screenOffDurationMs = offMs,
        screenOffUsedMah = 100.0,
        screenOffDropPct = offDrop,
        isOngoing = false,
    )
}
