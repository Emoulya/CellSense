package com.cellsense.core.common.math

import com.cellsense.core.model.DischargeSession

/**
 * Shared duration-weighted historical drain rate estimator (% per hour) used consistently
 * by both HomeViewModel and home-screen widgets.
 */
object HistoricalDrainRateCalculator {

    const val MIN_SCREEN_ON_DURATION_MS = 300_000L
    const val MIN_SCREEN_OFF_DURATION_MS = 600_000L
    const val DEFAULT_SCREEN_ON_PCT_PER_HR = 8.5
    const val DEFAULT_SCREEN_OFF_PCT_PER_HR = 1.4
    private const val MIN_SCREEN_ON_HOURS = 0.1
    private const val MIN_SCREEN_OFF_HOURS = 0.2

    data class Rates(
        val screenOnPctPerHr: Double,
        val screenOffPctPerHr: Double,
    )

    fun compute(recentDischarges: List<DischargeSession>): Rates {
        var onHours = 0.0
        var onDrop = 0.0
        var offHours = 0.0
        var offDrop = 0.0

        recentDischarges.forEach { session ->
            if (session.screenOnDurationMs >= MIN_SCREEN_ON_DURATION_MS && session.screenOnDropPct >= 0) {
                onHours += session.screenOnDurationMs / 3_600_000.0
                onDrop += session.screenOnDropPct
            }
            if (session.screenOffDurationMs >= MIN_SCREEN_OFF_DURATION_MS && session.screenOffDropPct >= 0) {
                offHours += session.screenOffDurationMs / 3_600_000.0
                offDrop += session.screenOffDropPct
            }
        }

        val onRate = if (onHours >= MIN_SCREEN_ON_HOURS && onDrop > 0.0) {
            (onDrop / onHours).coerceIn(2.0, 40.0)
        } else {
            DEFAULT_SCREEN_ON_PCT_PER_HR
        }
        val offRate = if (offHours >= MIN_SCREEN_OFF_HOURS && offDrop > 0.0) {
            (offDrop / offHours).coerceIn(0.4, 8.0)
        } else {
            DEFAULT_SCREEN_OFF_PCT_PER_HR
        }

        return Rates(
            screenOnPctPerHr = onRate,
            screenOffPctPerHr = offRate,
        )
    }
}
