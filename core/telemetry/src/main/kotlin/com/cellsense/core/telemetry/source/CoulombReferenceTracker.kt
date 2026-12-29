package com.cellsense.core.telemetry.source

/**
 * Computes a Coulomb-counter reference current (µA) over >= 10s charge-counter windows.
 * Uses monotonic time when provided so wall-clock adjustments cannot stall or corrupt windows.
 */
internal class CoulombReferenceTracker {
    private val lock = Any()
    private var anchorChargeCounterUah: Long = -1L
    private var anchorClockMs: Long = 0L
    private var lastIsCharging: Boolean? = null
    private var lastReferenceUa: Long? = null
    private var lastReferenceClockMs: Long = 0L

    fun updateAndGetReferenceUa(
        chargeCounterUah: Long,
        nowMs: Long,
        isActivelyCharging: Boolean,
        monotonicMs: Long = nowMs,
    ): Long? = synchronized(lock) {
        if (chargeCounterUah <= 0L) return null
        val clockMs = if (monotonicMs > 0L) monotonicMs else nowMs

        if (lastIsCharging != null && lastIsCharging != isActivelyCharging) {
            anchorChargeCounterUah = chargeCounterUah
            anchorClockMs = clockMs
            lastIsCharging = isActivelyCharging
            lastReferenceUa = null
            lastReferenceClockMs = 0L
            return null
        }
        lastIsCharging = isActivelyCharging

        if (anchorChargeCounterUah <= 0L || clockMs < anchorClockMs) {
            anchorChargeCounterUah = chargeCounterUah
            anchorClockMs = clockMs
            return null
        }

        val dtMs = clockMs - anchorClockMs
        if (dtMs < MIN_WINDOW_MS) {
            return freshLastReference(clockMs)
        }

        val dqUah = chargeCounterUah - anchorChargeCounterUah
        val dtHours = dtMs / 3_600_000.0
        anchorChargeCounterUah = chargeCounterUah
        anchorClockMs = clockMs

        if (dqUah != 0L && dtHours > 0.0) {
            val computed = (dqUah / dtHours).toLong()
            lastReferenceUa = computed
            lastReferenceClockMs = clockMs
            return computed
        }

        return freshLastReference(clockMs)
    }

    private fun freshLastReference(clockMs: Long): Long? =
        lastReferenceUa?.takeIf { (clockMs - lastReferenceClockMs) in 0L..REFERENCE_TTL_MS }

    companion object {
        internal const val MIN_WINDOW_MS = 10_000L
        internal const val REFERENCE_TTL_MS = 5 * 60_000L
    }
}
