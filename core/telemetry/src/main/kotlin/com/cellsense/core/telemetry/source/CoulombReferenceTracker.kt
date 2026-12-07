package com.cellsense.core.telemetry.source

/**
 * Computes a Coulomb-counter reference current (µA) over >= 10s charge-counter windows.
 * Keeps the baseline anchor fixed until >= 10s elapses, synchronizes concurrent callers,
 * and retains a short-lived fresh reference across sub-10s ticks and idle quantized steps.
 */
internal class CoulombReferenceTracker {
    private val lock = Any()
    private var anchorChargeCounterUah: Long = -1L
    private var anchorTimeMs: Long = 0L
    private var lastIsCharging: Boolean? = null
    private var lastReferenceUa: Long? = null
    private var lastReferenceTimeMs: Long = 0L

    fun updateAndGetReferenceUa(
        chargeCounterUah: Long,
        nowMs: Long,
        isActivelyCharging: Boolean,
    ): Long? = synchronized(lock) {
        if (chargeCounterUah <= 0L) return null

        if (lastIsCharging != null && lastIsCharging != isActivelyCharging) {
            anchorChargeCounterUah = chargeCounterUah
            anchorTimeMs = nowMs
            lastIsCharging = isActivelyCharging
            lastReferenceUa = null
            lastReferenceTimeMs = 0L
            return null
        }
        lastIsCharging = isActivelyCharging

        if (anchorChargeCounterUah <= 0L || nowMs < anchorTimeMs) {
            anchorChargeCounterUah = chargeCounterUah
            anchorTimeMs = nowMs
            return null
        }

        val dtMs = nowMs - anchorTimeMs
        if (dtMs < MIN_WINDOW_MS) {
            return freshLastReference(nowMs)
        }

        val dqUah = chargeCounterUah - anchorChargeCounterUah
        val dtHours = dtMs / 3_600_000.0
        anchorChargeCounterUah = chargeCounterUah
        anchorTimeMs = nowMs

        if (dqUah != 0L && dtHours > 0.0) {
            val computed = (dqUah / dtHours).toLong()
            lastReferenceUa = computed
            lastReferenceTimeMs = nowMs
            return computed
        }

        return freshLastReference(nowMs)
    }

    private fun freshLastReference(nowMs: Long): Long? =
        lastReferenceUa?.takeIf { (nowMs - lastReferenceTimeMs) in 0L..REFERENCE_TTL_MS }

    companion object {
        internal const val MIN_WINDOW_MS = 10_000L
        internal const val REFERENCE_TTL_MS = 5 * 60_000L
    }
}
