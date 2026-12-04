package com.cellsense.core.common.math

import com.cellsense.core.model.ChargeStatus
import com.cellsense.core.model.CurrentPolarityMode
import com.cellsense.core.model.CurrentScaleMode
import com.cellsense.core.model.DeviceCalibration
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Normalizes OEM-specific BatteryManager current quirks:
 * 1. Filters Android sentinel invalid values (Int.MIN_VALUE / Long.MIN_VALUE).
 * 2. Detects milliamps-reported-as-microamps (Samsung HAL quirk or Coulomb-delta proven) vs true microamps.
 * 3. Enforces canonical polarity (+ charging, - discharging) when firmware inverts signs.
 * 4. Applies dual-cell multiplier for series dual-cell charging hardware.
 */
object OemCurrentNormalizer {

    data class NormalizedElectricalReading(
        val currentUa: Long,
        val powerMw: Int,
        val detectedMilliampsQuirk: Boolean,
    )

    fun normalize(
        rawCurrentNow: Long,
        voltageMv: Int,
        status: ChargeStatus,
        isScreenOn: Boolean,
        calibration: DeviceCalibration,
        coulombDeltaReferenceUa: Long? = null,
        manufacturer: String = "",
        levelPercent: Int = 50,
    ): NormalizedElectricalReading {
        if (rawCurrentNow == Long.MIN_VALUE || rawCurrentNow == Int.MIN_VALUE.toLong() || rawCurrentNow == 0L) {
            return NormalizedElectricalReading(
                currentUa = 0L,
                powerMw = 0,
                detectedMilliampsQuirk = false,
            )
        }

        val absRaw = abs(rawCurrentNow)
        val isMilliampsQuirk = when (calibration.currentScaleMode) {
            CurrentScaleMode.MILLIAMPS -> true
            CurrentScaleMode.MICROAMPS -> false
            CurrentScaleMode.AUTO -> detectMilliampsQuirk(
                absRaw = absRaw,
                status = status,
                isScreenOn = isScreenOn,
                coulombDeltaReferenceUa = coulombDeltaReferenceUa,
                manufacturer = manufacturer,
                levelPercent = levelPercent,
            )
        }

        val scaledUa = if (isMilliampsQuirk) rawCurrentNow * 1_000L else rawCurrentNow
        val multipliedUa = scaledUa * calibration.dualCellMultiplier.coerceIn(1, 2)

        val signedUa = when (calibration.currentPolarityMode) {
            CurrentPolarityMode.STANDARD -> multipliedUa
            CurrentPolarityMode.INVERTED -> -multipliedUa
            CurrentPolarityMode.AUTO -> normalizePolarity(multipliedUa, status)
        }

        val clampedVoltageMv = voltageMv.coerceIn(0, 20_000)
        val powerMw = ((clampedVoltageMv.toLong() * signedUa) / 1_000_000.0).roundToInt()

        return NormalizedElectricalReading(
            currentUa = signedUa,
            powerMw = powerMw,
            detectedMilliampsQuirk = isMilliampsQuirk,
        )
    }

    private fun detectMilliampsQuirk(
        absRaw: Long,
        status: ChargeStatus,
        isScreenOn: Boolean,
        coulombDeltaReferenceUa: Long?,
        manufacturer: String,
        levelPercent: Int,
    ): Boolean {
        if (coulombDeltaReferenceUa != null && abs(coulombDeltaReferenceUa) > 80_000L && absRaw in 1L..10_000L) {
            val ratio = abs(coulombDeltaReferenceUa).toDouble() / absRaw.toDouble()
            if (ratio > 200.0) return true
        }
        // Avoid scaling down genuine low trickle current near 100% (e.g. 10 mA = 10,000 uA)
        if (status == ChargeStatus.FULL || (status == ChargeStatus.CHARGING && levelPercent >= 97)) {
            return false
        }
        val isSamsung = manufacturer.equals("samsung", ignoreCase = true)
        val isActiveLoad = isScreenOn || status == ChargeStatus.CHARGING
        return isSamsung && isActiveLoad && absRaw in 10L..6_000L
    }

    private fun normalizePolarity(
        currentUa: Long,
        status: ChargeStatus,
    ): Long = when (status) {
        ChargeStatus.CHARGING -> abs(currentUa)
        ChargeStatus.DISCHARGING -> -abs(currentUa)
        else -> currentUa
    }
}
