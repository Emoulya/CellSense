package com.cellsense.core.common.math

import com.cellsense.core.model.BatteryHealthTier
import com.cellsense.core.model.ChargingSession
import com.cellsense.core.model.HealthMeasurement
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Computes genuine local battery capacity health using fuel-gauge Coulomb counting
 * (BATTERY_PROPERTY_CHARGE_COUNTER) with trapezoidal current integration fallback.
 */
object CoulombHealthCalculator {

    const val MIN_VALID_DELTA_SOC = 20
    const val MIN_BASELINE_SOC = 30

    data class HealthAggregationResult(
        val estimatedCapacityMah: Int?,
        val healthPercent: Int?,
    )

    fun computeSessionCapacityMah(
        startLevelPct: Int,
        endLevelPct: Int,
        startChargeCounterUah: Long,
        endChargeCounterUah: Long,
        integratedMahFallback: Double,
    ): Int? {
        val deltaSoc = endLevelPct - startLevelPct
        if (deltaSoc < MIN_VALID_DELTA_SOC) return null

        val deltaMahFromCounter = if (startChargeCounterUah > 0L && endChargeCounterUah > startChargeCounterUah) {
            (endChargeCounterUah - startChargeCounterUah) / 1_000.0
        } else {
            0.0
        }

        val effectiveDeltaMah = when {
            deltaMahFromCounter > 50.0 -> deltaMahFromCounter
            integratedMahFallback > 50.0 -> integratedMahFallback
            else -> return null
        }

        val estimatedFullMah = (effectiveDeltaMah / (deltaSoc / 100.0)).roundToInt()
        return estimatedFullMah.takeIf { it in 500..20_000 }
    }

    fun aggregateHealth(
        measurements: List<HealthMeasurement>,
        designCapacityMah: Int?,
        instantChargeCounterUah: Long,
        currentLevelPct: Int,
    ): HealthAggregationResult {
        val valid = measurements.filter { it.deltaSocPct >= MIN_VALID_DELTA_SOC }
        val resolvedDesign = designCapacityMah?.takeIf { it in 500..20_000 }

        if (valid.isNotEmpty()) {
            var weightedSum = 0.0
            var totalWeight = 0.0
            valid.takeLast(15).forEachIndexed { index, m ->
                val recencyWeight = 1.0 + (index * 0.15)
                val spanWeight = m.deltaSocPct / 100.0
                val fullChargeBonus = if (m.measuredAtPct >= 98) 1.5 else 1.0
                val weight = recencyWeight * spanWeight * fullChargeBonus
                weightedSum += m.measuredCapMah * weight
                totalWeight += weight
            }
            val estCap = (weightedSum / totalWeight).roundToInt().takeIf { it in 500..20_000 }
                ?: return HealthAggregationResult(estimatedCapacityMah = null, healthPercent = null)
            val pct = resolvedDesign?.let { design ->
                ((estCap.toDouble() / design) * 100.0).roundToInt().coerceIn(1, 110)
            }
            return HealthAggregationResult(
                estimatedCapacityMah = estCap,
                healthPercent = pct,
            )
        }

        // Baseline single-point estimate only from >= 30% SoC to limit integer rounding error.
        // Reject out-of-range values instead of clamping them into a misleading Poor health score.
        if (instantChargeCounterUah > 0L && currentLevelPct in MIN_BASELINE_SOC..100) {
            val baselineEst = ((instantChargeCounterUah / 1_000.0) / (currentLevelPct / 100.0))
                .roundToInt()
                .takeIf { it in 500..20_000 }
                ?: return HealthAggregationResult(estimatedCapacityMah = null, healthPercent = null)
            val pct = resolvedDesign?.let { design ->
                ((baselineEst.toDouble() / design) * 100.0).roundToInt().coerceIn(1, 110)
            }
            return HealthAggregationResult(
                estimatedCapacityMah = baselineEst,
                healthPercent = pct,
            )
        }

        return HealthAggregationResult(
            estimatedCapacityMah = null,
            healthPercent = null,
        )
    }

    fun classifyHealthTier(
        healthPercent: Int?,
        validSessionCount: Int,
    ): BatteryHealthTier = when {
        healthPercent == null -> BatteryHealthTier.CALIBRATING
        validSessionCount == 0 && healthPercent >= 99 -> BatteryHealthTier.CALIBRATING
        healthPercent >= 80 -> BatteryHealthTier.GOOD
        healthPercent >= 65 -> BatteryHealthTier.FAIR
        else -> BatteryHealthTier.POOR
    }

    fun isValidHealthSession(session: ChargingSession): Boolean =
        !session.isOngoing && (session.endLevelPct - session.startLevelPct) >= MIN_VALID_DELTA_SOC
}
