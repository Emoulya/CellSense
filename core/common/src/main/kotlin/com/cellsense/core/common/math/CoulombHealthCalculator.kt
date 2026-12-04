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
        designCapacityMah: Int,
        instantChargeCounterUah: Long,
        currentLevelPct: Int,
    ): Pair<Int, Int> {
        val valid = measurements.filter { it.deltaSocPct >= MIN_VALID_DELTA_SOC }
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
            val estCap = (weightedSum / totalWeight).roundToInt().coerceIn(500, 20_000)
            val pct = ((estCap.toDouble() / designCapacityMah.coerceAtLeast(1)) * 100.0)
                .roundToInt()
                .coerceIn(1, 110)
            return estCap to pct
        }

        // Baseline single-point estimate before user completes a 20%+ charge session
        if (instantChargeCounterUah > 0L && currentLevelPct in 5..100) {
            val baselineEst = ((instantChargeCounterUah / 1_000.0) / (currentLevelPct / 100.0))
                .roundToInt()
                .coerceIn(500, 20_000)
            val pct = ((baselineEst.toDouble() / designCapacityMah.coerceAtLeast(1)) * 100.0)
                .roundToInt()
                .coerceIn(1, 110)
            return baselineEst to pct
        }

        return designCapacityMah to 100
    }

    fun classifyHealthTier(
        healthPercent: Int,
        validSessionCount: Int,
    ): BatteryHealthTier = when {
        validSessionCount == 0 && healthPercent >= 99 -> BatteryHealthTier.CALIBRATING
        healthPercent >= 80 -> BatteryHealthTier.GOOD
        healthPercent >= 65 -> BatteryHealthTier.FAIR
        else -> BatteryHealthTier.POOR
    }

    fun isValidHealthSession(session: ChargingSession): Boolean =
        !session.isOngoing && (session.endLevelPct - session.startLevelPct) >= MIN_VALID_DELTA_SOC
}
