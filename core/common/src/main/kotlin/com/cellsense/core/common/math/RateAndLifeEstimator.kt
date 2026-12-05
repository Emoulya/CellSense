package com.cellsense.core.common.math

import com.cellsense.core.model.DrainTier
import com.cellsense.core.model.LiveRateEstimate
import com.cellsense.core.model.SpeedTier
import com.cellsense.core.model.TelemetrySample
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToLong

class EmaFilter(private val alpha: Double) {
    private var initialized = false
    var value: Double = 0.0
        private set

    fun update(sample: Double): Double {
        value = if (!initialized) {
            initialized = true
            sample
        } else {
            alpha * sample + (1.0 - alpha) * value
        }
        return value
    }

    fun reset() {
        initialized = false
        value = 0.0
    }
}

/**
 * Largest-Triangle-Three-Buckets downsampling algorithm for preserving chart peaks
 * and troughs while keeping DrawScope vertex count strictly bounded for 120fps rendering.
 */
object LttbDownsampler {

    data class Point(val x: Double, val y: Double)

    fun <T> downsample(
        items: List<T>,
        threshold: Int,
        xSelector: (T) -> Double,
        ySelector: (T) -> Double,
    ): List<T> {
        if (threshold < 3 || items.size <= threshold) return items

        val sampled = ArrayList<T>(threshold)
        val every = (items.size - 2).toDouble() / (threshold - 2)
        var a = 0
        sampled.add(items[a])

        for (i in 0 until threshold - 2) {
            val avgRangeStart = ((i + 1) * every).toInt() + 1
            val avgRangeEnd = (((i + 2) * every).toInt() + 1).coerceAtMost(items.size)
            val avgRangeLength = (avgRangeEnd - avgRangeStart).coerceAtLeast(1)

            var avgX = 0.0
            var avgY = 0.0
            for (j in avgRangeStart until avgRangeEnd) {
                avgX += xSelector(items[j])
                avgY += ySelector(items[j])
            }
            avgX /= avgRangeLength
            avgY /= avgRangeLength

            val rangeOffs = (i * every).toInt() + 1
            val rangeTo = ((i + 1) * every).toInt() + 1

            val pointAX = xSelector(items[a])
            val pointAY = ySelector(items[a])

            var maxArea = -1.0
            var nextA = rangeOffs
            for (j in rangeOffs until rangeTo.coerceAtMost(items.size)) {
                val area = abs(
                    (pointAX - avgX) * (ySelector(items[j]) - pointAY) -
                        (pointAX - xSelector(items[j])) * (avgY - pointAY),
                ) * 0.5
                if (area > maxArea) {
                    maxArea = area
                    nextA = j
                }
            }
            sampled.add(items[nextA])
            a = nextA
        }

        sampled.add(items.last())
        return sampled
    }
}

object RateAndLifeEstimator {

    private const val MAX_PLAUSIBLE_CHARGE_TIME_MS = 12 * 3_600_000L
    private const val MIN_PLAUSIBLE_CHARGE_TIME_MS = 60_000L
    private const val CV_TAPER_THRESHOLD_PCT = 80

    fun estimate(
        currentLevelPct: Int,
        currentMa: Int,
        powerWatts: Float,
        effectiveCapacityMah: Int,
        systemChargeTimeRemainingMs: Long?,
        recentSamples: List<TelemetrySample>,
        historicalScreenOnDrainPctPerHr: Double,
        historicalScreenOffDrainPctPerHr: Double,
    ): LiveRateEstimate {
        val capMah = effectiveCapacityMah.coerceAtLeast(500).toDouble()

        val instChargeRatePctPerMin = if (currentMa > 0) {
            ((currentMa / capMah) * 100.0 / 60.0).toFloat()
        } else {
            0f
        }
        val instDrainRatePctPerHr = if (currentMa < 0) {
            ((abs(currentMa) / capMah) * 100.0).toFloat()
        } else {
            computeRecentSlopePctPerHr(recentSamples) ?: historicalScreenOnDrainPctPerHr.toFloat()
        }

        val smoothedChargeMa = computeEffectiveChargeMa(currentMa, recentSamples)
        val effectiveChargeRatePctPerMin = if (smoothedChargeMa > 0.0) {
            (smoothedChargeMa / capMah) * 100.0 / 60.0
        } else {
            0.0
        }

        val physicsChargeTimeMs = computePhysicsTimeToFullMs(
            currentLevelPct = currentLevelPct,
            chargeRatePctPerMin = effectiveChargeRatePctPerMin,
        )

        val validSystemMs = systemChargeTimeRemainingMs?.takeIf { sysMs ->
            isSystemChargeTimePlausible(sysMs = sysMs, physicsMs = physicsChargeTimeMs)
        }

        val chargeTimeMs = when {
            currentLevelPct >= 100 -> null
            validSystemMs != null -> validSystemMs
            else -> physicsChargeTimeMs
        }

        val activeDrainHr = max(
            historicalScreenOnDrainPctPerHr,
            if (currentMa < 0) instDrainRatePctPerHr.toDouble() else 0.0,
        ).coerceIn(1.5, 45.0)
        val standbyDrainHr = historicalScreenOffDrainPctPerHr.coerceIn(0.4, 8.0)

        val blendedDrainHr = (activeDrainHr * 0.25 + standbyDrainHr * 0.75).coerceAtLeast(0.5)
        val totalLifeMs = ((currentLevelPct / blendedDrainHr) * 3_600_000.0).roundToLong()
        val screenOnLeftMs = ((currentLevelPct / activeDrainHr) * 3_600_000.0).roundToLong()

        val speedTier = when {
            powerWatts >= 14f -> SpeedTier.FAST
            powerWatts >= 5f -> SpeedTier.NORMAL
            else -> SpeedTier.SLOW
        }
        val drainTier = when {
            instDrainRatePctPerHr >= 12f -> DrainTier.HEAVY
            instDrainRatePctPerHr >= 6f -> DrainTier.MODERATE
            else -> DrainTier.STEADY
        }

        return LiveRateEstimate(
            chargeRatePctPerMin = instChargeRatePctPerMin,
            dischargeRatePctPerHour = instDrainRatePctPerHr,
            timeToFullMs = chargeTimeMs,
            estimatedTotalLifeMs = totalLifeMs,
            estimatedScreenOnLeftMs = screenOnLeftMs,
            chargingSpeedTier = speedTier,
            drainSpeedTier = drainTier,
        )
    }

    private fun computeEffectiveChargeMa(
        currentMa: Int,
        recentSamples: List<TelemetrySample>,
    ): Double {
        if (currentMa <= 0 && recentSamples.none { it.currentMa > 0 }) return 0.0
        val latestTs = recentSamples.maxOfOrNull { it.timestampMs }
            ?: return currentMa.coerceAtLeast(0).toDouble()

        val recentWindow = recentSamples.filter {
            it.timestampMs >= (latestTs - 30_000L) && it.currentMa > 50
        }
        if (recentWindow.isEmpty()) return currentMa.coerceAtLeast(0).toDouble()

        val tail10s = recentWindow.filter { it.timestampMs >= (latestTs - 10_000L) }
        val earlier = recentWindow.filter { it.timestampMs < (latestTs - 10_000L) }
        val windowAvg = when {
            tail10s.isNotEmpty() && earlier.isNotEmpty() -> {
                tail10s.map { it.currentMa.toDouble() }.average() * 0.65 +
                    earlier.map { it.currentMa.toDouble() }.average() * 0.35
            }
            else -> recentWindow.map { it.currentMa.toDouble() }.average()
        }

        return if (currentMa > 50) {
            (currentMa * 0.55) + (windowAvg * 0.45)
        } else {
            windowAvg
        }
    }

    private fun computePhysicsTimeToFullMs(
        currentLevelPct: Int,
        chargeRatePctPerMin: Double,
    ): Long? {
        if (currentLevelPct >= 100 || chargeRatePctPerMin <= 0.015) return null
        val totalMinutes = if (currentLevelPct < CV_TAPER_THRESHOLD_PCT) {
            val ccPct = (CV_TAPER_THRESHOLD_PCT - currentLevelPct).toDouble()
            val cvPct = (100 - CV_TAPER_THRESHOLD_PCT).toDouble()
            ((ccPct / chargeRatePctPerMin) * 1.05) + ((cvPct / chargeRatePctPerMin) * 1.45)
        } else {
            val remainingPct = (100 - currentLevelPct).toDouble()
            // Progressive CC/CV taper factor: 1.40x near 80% softening toward 1.15x near 99%.
            val taperFactor = 1.15 + ((remainingPct / 20.0) * 0.25)
            (remainingPct / chargeRatePctPerMin) * taperFactor
        }
        return (totalMinutes * 60_000.0)
            .roundToLong()
            .coerceIn(60_000L, MAX_PLAUSIBLE_CHARGE_TIME_MS)
    }

    private fun isSystemChargeTimePlausible(
        sysMs: Long,
        physicsMs: Long?,
    ): Boolean {
        if (sysMs !in MIN_PLAUSIBLE_CHARGE_TIME_MS..MAX_PLAUSIBLE_CHARGE_TIME_MS) return false
        if (physicsMs == null) return true
        val minBound = (physicsMs * 0.4).roundToLong().coerceAtLeast(MIN_PLAUSIBLE_CHARGE_TIME_MS)
        val maxBound = minOf((physicsMs * 2.2).roundToLong(), physicsMs + 45 * 60_000L)
        return sysMs in minBound..maxBound
    }

    private fun computeRecentSlopePctPerHr(samples: List<TelemetrySample>): Float? {
        if (samples.size < 2) return null
        val first = samples.first()
        val last = samples.last()
        val dtMs = last.timestampMs - first.timestampMs
        if (dtMs < 60_000L) return null
        val drop = (first.levelPercent - last.levelPercent).toFloat()
        if (drop <= 0f) return null
        return (drop / (dtMs / 3_600_000f))
    }
}
