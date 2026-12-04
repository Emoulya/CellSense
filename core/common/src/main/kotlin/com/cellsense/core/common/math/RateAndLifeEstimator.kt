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

        // Instantaneous current-based rates (% per min charging, % per hr discharging)
        val instChargeRatePctPerMin = if (currentMa > 0) {
            ((currentMa / capMah) * 100.0 / 60.0).toFloat()
        } else {
            0f
        }
        val instDrainRatePctPerHr = if (currentMa < 0) {
            ((abs(currentMa) / capMah) * 100.0).toFloat()
        } else {
            // Smooth slope fallback from recent samples
            computeRecentSlopePctPerHr(recentSamples) ?: historicalScreenOnDrainPctPerHr.toFloat()
        }

        val chargeTimeMs = when {
            systemChargeTimeRemainingMs != null && systemChargeTimeRemainingMs > 0L -> systemChargeTimeRemainingMs
            instChargeRatePctPerMin > 0.02f && currentLevelPct < 100 -> {
                val remainingPct = (100 - currentLevelPct).toDouble()
                // Taper factor for CC/CV curve above 80%
                val taperFactor = if (currentLevelPct >= 80) 1.35 else 1.15
                ((remainingPct / instChargeRatePctPerMin) * taperFactor * 60_000.0).roundToLong()
            }
            else -> null
        }

        val activeDrainHr = max(
            historicalScreenOnDrainPctPerHr,
            if (currentMa < 0) instDrainRatePctPerHr.toDouble() else 0.0,
        ).coerceIn(1.5, 45.0)
        val standbyDrainHr = historicalScreenOffDrainPctPerHr.coerceIn(0.4, 8.0)

        // Blended daily mix assumption (25% screen-on, 75% standby) unless historical ratio overrides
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
