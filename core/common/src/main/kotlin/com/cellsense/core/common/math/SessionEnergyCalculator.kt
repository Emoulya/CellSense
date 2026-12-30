package com.cellsense.core.common.math

/**
 * Single source of truth for charged mAh across cycles, session summaries, and History UI.
 * Prefers the hardware Coulomb counter delta when valid; falls back to positive-only
 * integrated charging current only when counter readings are missing or unusable.
 */
object SessionEnergyCalculator {

    private const val MAX_PLAUSIBLE_SESSION_MAH = 25_000.0

    fun chargedMah(
        startChargeCounterUah: Long,
        endChargeCounterUah: Long,
        integratedMahFallback: Double,
    ): Double {
        if (startChargeCounterUah > 0L && endChargeCounterUah > 0L && endChargeCounterUah != startChargeCounterUah) {
            val counterMah = (endChargeCounterUah - startChargeCounterUah) / 1_000.0
            if (counterMah in -MAX_PLAUSIBLE_SESSION_MAH..MAX_PLAUSIBLE_SESSION_MAH) {
                return counterMah.coerceAtLeast(0.0)
            }
        }
        return integratedMahFallback.coerceIn(0.0, MAX_PLAUSIBLE_SESSION_MAH)
    }
}
