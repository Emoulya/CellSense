package com.cellsense.core.common.math

import com.cellsense.core.model.ChargeStatus
import com.cellsense.core.model.TelemetrySample
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RateAndLifeEstimatorTest {

    @Test
    fun `rejects bogus OEM multi-day system charge time and uses physics taper estimate`() {
        val estimate = RateAndLifeEstimator.estimate(
            currentLevelPct = 83,
            currentMa = 1_967,
            powerWatts = 8.3f,
            effectiveCapacityMah = 4_911,
            // Corrupted Xiaomi/MTK microsecond value (~14 days 19 hours)
            systemChargeTimeRemainingMs = 1_278_000_000L,
            recentSamples = emptyList(),
            historicalScreenOnDrainPctPerHr = 8.5,
            historicalScreenOffDrainPctPerHr = 1.4,
        )

        val mins = (estimate.timeToFullMs ?: 0L) / 60_000L
        assertNotNull(estimate.timeToFullMs)
        assertTrue("Expected realistic ~30-40 min estimate, got $mins min", mins in 25L..45L)
    }

    @Test
    fun `accepts physically plausible system charge time estimate`() {
        val plausibleSystemMs = 35 * 60_000L
        val estimate = RateAndLifeEstimator.estimate(
            currentLevelPct = 72,
            currentMa = 2_350,
            powerWatts = 9.8f,
            effectiveCapacityMah = 4_550,
            systemChargeTimeRemainingMs = plausibleSystemMs,
            recentSamples = emptyList(),
            historicalScreenOnDrainPctPerHr = 8.5,
            historicalScreenOffDrainPctPerHr = 1.4,
        )

        assertEquals(plausibleSystemMs, estimate.timeToFullMs)
    }

    @Test
    fun `weights recent charging current samples and returns null when 100 percent`() {
        val now = 100_000L
        val samples = listOf(
            TelemetrySample(timestampMs = now - 25_000L, levelPercent = 82, voltageMv = 4200, currentUa = 400_000L, powerMw = 1700, tempDeciC = 340, status = ChargeStatus.CHARGING, isScreenOn = true),
            TelemetrySample(timestampMs = now - 5_000L, levelPercent = 82, voltageMv = 4220, currentUa = 2_000_000L, powerMw = 8400, tempDeciC = 345, status = ChargeStatus.CHARGING, isScreenOn = true),
        )
        val estimate = RateAndLifeEstimator.estimate(
            currentLevelPct = 83,
            currentMa = 2_000,
            powerWatts = 8.4f,
            effectiveCapacityMah = 5_000,
            systemChargeTimeRemainingMs = null,
            recentSamples = samples,
            historicalScreenOnDrainPctPerHr = 8.5,
            historicalScreenOffDrainPctPerHr = 1.4,
        )

        val mins = (estimate.timeToFullMs ?: 0L) / 60_000L
        assertTrue("Expected ~30-45 min, got $mins min", mins in 25L..45L)

        val fullEstimate = RateAndLifeEstimator.estimate(
            currentLevelPct = 100,
            currentMa = 150,
            powerWatts = 0.6f,
            effectiveCapacityMah = 5_000,
            systemChargeTimeRemainingMs = 600_000L,
            recentSamples = samples,
            historicalScreenOnDrainPctPerHr = 8.5,
            historicalScreenOffDrainPctPerHr = 1.4,
        )
        assertNull(fullEstimate.timeToFullMs)
    }
}
