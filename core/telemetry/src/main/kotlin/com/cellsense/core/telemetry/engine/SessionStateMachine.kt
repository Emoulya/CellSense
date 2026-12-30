package com.cellsense.core.telemetry.engine

import com.cellsense.core.common.math.CoulombHealthCalculator
import com.cellsense.core.model.BatterySnapshot
import com.cellsense.core.model.ChargeStatus
import com.cellsense.core.model.ChargingSession
import com.cellsense.core.model.DeviceCalibration
import com.cellsense.core.model.DischargeSession
import com.cellsense.core.model.HealthMeasurement
import com.cellsense.core.model.PluggedType
import kotlin.math.abs

/**
 * Deterministic state machine tracking continuous ChargingSession and DischargeSession windows,
 * Screen-On vs Screen-Off drain partitioning, time-weighted averages, and Coulomb-counter
 * health measurement generation.
 */
class SessionStateMachine(
    private val initialChargingSession: ChargingSession? = null,
    private val initialDischargeSession: DischargeSession? = null,
) {
    data class TransitionResult(
        val updatedChargingSession: ChargingSession? = null,
        val closedChargingSession: ChargingSession? = null,
        val updatedDischargeSession: DischargeSession? = null,
        val closedDischargeSession: DischargeSession? = null,
        val healthMeasurement: HealthMeasurement? = null,
        val intervalDrainMah: Double = 0.0,
        val intervalDeltaMs: Long = 0L,
        val intervalStartMs: Long = 0L,
        val intervalEndMs: Long = 0L,
        val wasScreenOn: Boolean = false,
        val isDrainMeasured: Boolean = false,
        val monitoredDeltaMs: Long = 0L,
    )

    private var activeCharging: ChargingSession? = initialChargingSession
    private var activeDischarge: DischargeSession? = initialDischargeSession
    private var previousSnapshot: BatterySnapshot? = null
    private var fullHealthRecordedForSession = false
    private var suppressChargingUntilDisconnect = false

    fun clearOngoingChargingSession() {
        activeCharging = null
        fullHealthRecordedForSession = false
        if (previousSnapshot?.isActivelyCharging == true) {
            suppressChargingUntilDisconnect = true
        }
    }

    fun attachChargingSessionId(id: Long) {
        if (id > 0L) {
            activeCharging = activeCharging?.copy(id = id)
        }
    }

    fun attachDischargeSessionId(id: Long) {
        if (id > 0L) {
            activeDischarge = activeDischarge?.copy(id = id)
        }
    }

    fun onSnapshot(
        snapshot: BatterySnapshot,
        calibration: DeviceCalibration,
    ): TransitionResult {
        val prev = previousSnapshot
        previousSnapshot = snapshot

        var staleClosedCharging: ChargingSession? = null
        var staleClosedDischarge: DischargeSession? = null
        if (prev == null) {
            activeCharging?.let { ongoing ->
                val gap = snapshot.timestampMs - ongoing.endTimeMs
                val isBrokenContinuity = gap > MAX_INTEGRATION_GAP_MS &&
                    (!snapshot.isActivelyCharging || snapshot.levelPercent + 1 < ongoing.endLevelPct)
                if (gap > MAX_BRIDGED_GAP_MS || gap < 0L || isBrokenContinuity) {
                    staleClosedCharging = ongoing.copy(isOngoing = false)
                    activeCharging = null
                    fullHealthRecordedForSession = false
                }
            }
            activeDischarge?.let { ongoing ->
                val gap = snapshot.timestampMs - ongoing.endTimeMs
                val isBrokenContinuity = gap > MAX_INTEGRATION_GAP_MS &&
                    (snapshot.isActivelyCharging || snapshot.levelPercent > ongoing.endLevelPct + 1)
                if (gap > MAX_BRIDGED_GAP_MS || gap < 0L || isBrokenContinuity) {
                    staleClosedDischarge = ongoing.copy(isOngoing = false)
                    activeDischarge = null
                }
            }
        }
        val staleHealthMeasurement = staleClosedCharging?.let { stale ->
            if (stale.isValidForHealth || (stale.endLevelPct - stale.startLevelPct) >= CoulombHealthCalculator.MIN_VALID_DELTA_SOC) {
                buildHealthMeasurement(
                    session = stale,
                    snapshot = snapshot,
                    calibration = calibration,
                    measurementTimeMs = stale.endTimeMs,
                )
            } else {
                null
            }
        }

        val rawDtMs = if (prev != null) computeRawDtMs(prev, snapshot) else 0L
        val isNormalStep = rawDtMs in 1L..MAX_INTEGRATION_GAP_MS
        val bridgedGapMah = if (!isNormalStep) {
            bridgeLongGapDrainMah(prev, snapshot, rawDtMs, calibration)
        } else {
            null
        }
        val dtMs = when {
            isNormalStep -> rawDtMs
            bridgedGapMah != null -> rawDtMs
            else -> 0L
        }
        val intervalStartMs = if (prev != null && dtMs > 0L) prev.timestampMs else snapshot.timestampMs
        val wasScreenOn = prev?.isScreenOn ?: snapshot.isScreenOn
        val dtHours = dtMs / 3_600_000.0

        val isPureBatteryDischarge = snapshot.status == ChargeStatus.DISCHARGING &&
            snapshot.pluggedType == PluggedType.NONE
        val prevWasPureDischarge = prev != null &&
            prev.status == ChargeStatus.DISCHARGING &&
            prev.pluggedType == PluggedType.NONE

        if (snapshot.isActivelyCharging) {
            var closedDischarge: DischargeSession? = null
            activeDischarge?.let { ongoing ->
                closedDischarge = ongoing.copy(
                    endTimeMs = snapshot.timestampMs,
                    isOngoing = false,
                )
                activeDischarge = null
            }

            if (suppressChargingUntilDisconnect) {
                return TransitionResult(
                    closedChargingSession = staleClosedCharging,
                    closedDischargeSession = closedDischarge ?: staleClosedDischarge,
                    healthMeasurement = staleHealthMeasurement,
                    intervalDrainMah = 0.0,
                    intervalDeltaMs = dtMs,
                    intervalStartMs = intervalStartMs,
                    intervalEndMs = snapshot.timestampMs,
                    wasScreenOn = wasScreenOn,
                    isDrainMeasured = false,
                    monitoredDeltaMs = dtMs,
                )
            }

            val curPowerW = abs(snapshot.powerWatts).toDouble()
            val curTempC = snapshot.temperatureCelsius.toDouble()
            val chargeStepMah = when {
                isNormalStep && prev != null && prev.isActivelyCharging -> {
                    val prevPos = prev.normalizedCurrentUa.coerceAtLeast(0L)
                    val curPos = snapshot.normalizedCurrentUa.coerceAtLeast(0L)
                    (((prevPos + curPos) / 2.0) / 1_000.0) * dtHours
                }
                isNormalStep -> (snapshot.normalizedCurrentUa.coerceAtLeast(0L) / 1_000.0) * dtHours
                else -> 0.0
            }

            val isChargingPowerActive = snapshot.status == ChargeStatus.CHARGING
            val currentCharging = activeCharging
            val updatedCharging = if (currentCharging == null) {
                fullHealthRecordedForSession = false
                ChargingSession(
                    startTimeMs = snapshot.timestampMs,
                    endTimeMs = snapshot.timestampMs,
                    startLevelPct = snapshot.levelPercent,
                    endLevelPct = snapshot.levelPercent,
                    startChargeCounterUah = snapshot.chargeCounterUah,
                    endChargeCounterUah = snapshot.chargeCounterUah,
                    integratedMah = 0.0,
                    avgPowerWatts = if (isChargingPowerActive) curPowerW else 0.0,
                    peakPowerWatts = if (isChargingPowerActive) curPowerW else 0.0,
                    peakPowerLevelPct = snapshot.levelPercent,
                    maxTempC = curTempC,
                    peakTempLevelPct = snapshot.levelPercent,
                    pluggedType = snapshot.pluggedType,
                    isValidForHealth = false,
                    isOngoing = true,
                    powerWeightedMs = 0L,
                )
            } else {
                val prevWeightMs = if (currentCharging.powerWeightedMs > 0L) {
                    currentCharging.powerWeightedMs
                } else {
                    currentCharging.durationMs
                }
                // Exclude time spent idle at FULL so hours sitting at 100% never dilute charging power.
                val addedWeightMs = if (isNormalStep && isChargingPowerActive) dtMs else 0L
                val stepAvgPower = if (prev != null && isNormalStep && prev.status == ChargeStatus.CHARGING) {
                    (abs(prev.powerWatts).toDouble() + curPowerW) / 2.0
                } else {
                    curPowerW
                }
                val newWeightMs = prevWeightMs + addedWeightMs
                val newAvgPower = if (addedWeightMs > 0L && newWeightMs > 0L) {
                    ((currentCharging.avgPowerWatts * prevWeightMs) + (stepAvgPower * addedWeightMs)) / newWeightMs
                } else {
                    currentCharging.avgPowerWatts
                }

                val newPeakPower = if (curPowerW >= currentCharging.peakPowerWatts) curPowerW else currentCharging.peakPowerWatts
                val newPeakPowerLvl = if (curPowerW >= currentCharging.peakPowerWatts) snapshot.levelPercent else currentCharging.peakPowerLevelPct
                val newMaxTemp = if (curTempC >= currentCharging.maxTempC) curTempC else currentCharging.maxTempC
                val newPeakTempLvl = if (curTempC >= currentCharging.maxTempC) snapshot.levelPercent else currentCharging.peakTempLevelPct
                val endQ = if (snapshot.chargeCounterUah > 0L) snapshot.chargeCounterUah else currentCharging.endChargeCounterUah

                currentCharging.copy(
                    endTimeMs = snapshot.timestampMs,
                    endLevelPct = maxOf(currentCharging.endLevelPct, snapshot.levelPercent),
                    endChargeCounterUah = endQ,
                    integratedMah = currentCharging.integratedMah + chargeStepMah,
                    avgPowerWatts = newAvgPower,
                    peakPowerWatts = newPeakPower,
                    peakPowerLevelPct = newPeakPowerLvl,
                    maxTempC = newMaxTemp,
                    peakTempLevelPct = newPeakTempLvl,
                    pluggedType = snapshot.pluggedType,
                    isValidForHealth = (maxOf(currentCharging.endLevelPct, snapshot.levelPercent) - currentCharging.startLevelPct) >=
                        CoulombHealthCalculator.MIN_VALID_DELTA_SOC,
                    powerWeightedMs = newWeightMs,
                )
            }
            activeCharging = updatedCharging

            val fullMeasurement = if (
                snapshot.status == ChargeStatus.FULL &&
                !fullHealthRecordedForSession &&
                updatedCharging.isValidForHealth
            ) {
                buildHealthMeasurement(updatedCharging, snapshot, calibration)?.also {
                    fullHealthRecordedForSession = true
                }
            } else {
                null
            }

            return TransitionResult(
                updatedChargingSession = updatedCharging,
                closedChargingSession = staleClosedCharging,
                closedDischargeSession = closedDischarge ?: staleClosedDischarge,
                healthMeasurement = fullMeasurement ?: staleHealthMeasurement,
                intervalDrainMah = 0.0,
                intervalDeltaMs = dtMs,
                intervalStartMs = intervalStartMs,
                intervalEndMs = snapshot.timestampMs,
                wasScreenOn = wasScreenOn,
                isDrainMeasured = false,
                monitoredDeltaMs = dtMs,
            )
        } else if (isPureBatteryDischarge) {
            suppressChargingUntilDisconnect = false
            val (closedCharging, healthFromClosed) = closeActiveChargingIfPresent(
                snapshot = snapshot,
                calibration = calibration,
            )

            // Only integrate drain when both endpoints are genuinely unplugged and discharging
            // so charger current never leaks into the first tick after unplugging.
            val effectiveDrainMah = when {
                bridgedGapMah != null -> bridgedGapMah
                isNormalStep && prevWasPureDischarge -> {
                    val avgCurrentMa = ((abs(prev.normalizedCurrentUa) + abs(snapshot.normalizedCurrentUa)) / 2.0) / 1_000.0
                    avgCurrentMa * dtHours
                }
                else -> 0.0
            }
            val effectiveDischargeDtMs = if (bridgedGapMah != null || (isNormalStep && prevWasPureDischarge)) dtMs else 0L

            val levelDrop = if (prevWasPureDischarge && prev.levelPercent > snapshot.levelPercent) {
                prev.levelPercent - snapshot.levelPercent
            } else {
                0
            }

            val curTempC = snapshot.temperatureCelsius.toDouble()
            val currentDischarge = activeDischarge
            val updatedDischarge = if (currentDischarge == null) {
                DischargeSession(
                    startTimeMs = snapshot.timestampMs,
                    endTimeMs = snapshot.timestampMs,
                    startLevelPct = snapshot.levelPercent,
                    endLevelPct = snapshot.levelPercent,
                    usedMah = 0.0,
                    avgTempC = curTempC,
                    maxTempC = curTempC,
                    screenOnDurationMs = 0L,
                    screenOnUsedMah = 0.0,
                    screenOnDropPct = 0,
                    screenOffDurationMs = 0L,
                    screenOffUsedMah = 0.0,
                    screenOffDropPct = 0,
                    isOngoing = true,
                    tempWeightedMs = 0L,
                )
            } else {
                val prevWeightMs = if (currentDischarge.tempWeightedMs > 0L) {
                    currentDischarge.tempWeightedMs
                } else {
                    currentDischarge.durationMs
                }
                val stepAvgTemp = if (prevWasPureDischarge && isNormalStep) {
                    (prev.temperatureCelsius.toDouble() + curTempC) / 2.0
                } else {
                    curTempC
                }
                val newWeightMs = prevWeightMs + effectiveDischargeDtMs
                val newAvgTemp = if (newWeightMs > 0L) {
                    ((currentDischarge.avgTempC * prevWeightMs) + (stepAvgTemp * effectiveDischargeDtMs)) / newWeightMs
                } else {
                    curTempC
                }

                val screenOn = prev?.isScreenOn ?: snapshot.isScreenOn
                val addOnMs = if (screenOn) effectiveDischargeDtMs else 0L
                val addOffMs = if (!screenOn) effectiveDischargeDtMs else 0L

                currentDischarge.copy(
                    endTimeMs = snapshot.timestampMs,
                    endLevelPct = minOf(currentDischarge.endLevelPct, snapshot.levelPercent),
                    usedMah = currentDischarge.usedMah + effectiveDrainMah,
                    avgTempC = newAvgTemp,
                    maxTempC = maxOf(currentDischarge.maxTempC, curTempC),
                    screenOnDurationMs = currentDischarge.screenOnDurationMs + addOnMs,
                    screenOnUsedMah = currentDischarge.screenOnUsedMah + (if (screenOn) effectiveDrainMah else 0.0),
                    screenOnDropPct = currentDischarge.screenOnDropPct + (if (screenOn) levelDrop else 0),
                    screenOffDurationMs = currentDischarge.screenOffDurationMs + addOffMs,
                    screenOffUsedMah = currentDischarge.screenOffUsedMah + (if (!screenOn) effectiveDrainMah else 0.0),
                    screenOffDropPct = currentDischarge.screenOffDropPct + (if (!screenOn) levelDrop else 0),
                    tempWeightedMs = newWeightMs,
                )
            }
            activeDischarge = updatedDischarge

            return TransitionResult(
                closedChargingSession = closedCharging ?: staleClosedCharging,
                updatedDischargeSession = updatedDischarge,
                closedDischargeSession = staleClosedDischarge,
                healthMeasurement = healthFromClosed ?: staleHealthMeasurement,
                intervalDrainMah = effectiveDrainMah,
                intervalDeltaMs = effectiveDischargeDtMs,
                intervalStartMs = intervalStartMs,
                intervalEndMs = snapshot.timestampMs,
                wasScreenOn = wasScreenOn,
                isDrainMeasured = effectiveDischargeDtMs > 0L,
                monitoredDeltaMs = effectiveDischargeDtMs,
            )
        } else {
            // Plugged-in idle (e.g. NOT_CHARGING at an 80% charge limit) or unknown status:
            // close active discharge so wall-powered hours never dilute drain rate, while still
            // passing monitored time with zero drain so screen-on usage isn't lost.
            if (snapshot.pluggedType == PluggedType.NONE) {
                suppressChargingUntilDisconnect = false
            }
            val shouldCloseDischarge = snapshot.pluggedType != PluggedType.NONE ||
                snapshot.status == ChargeStatus.NOT_CHARGING
            val closedDischarge = if (shouldCloseDischarge) {
                activeDischarge?.let { ongoing ->
                    ongoing.copy(
                        endTimeMs = snapshot.timestampMs,
                        isOngoing = false,
                    ).also { activeDischarge = null }
                }
            } else {
                null
            }
            val (closedCharging, healthFromClosed) = closeActiveChargingIfPresent(
                snapshot = snapshot,
                calibration = calibration,
            )
            val monitoredMs = if (isNormalStep) dtMs else 0L
            return TransitionResult(
                closedChargingSession = closedCharging ?: staleClosedCharging,
                closedDischargeSession = closedDischarge ?: staleClosedDischarge,
                healthMeasurement = healthFromClosed ?: staleHealthMeasurement,
                intervalDrainMah = 0.0,
                intervalDeltaMs = monitoredMs,
                intervalStartMs = intervalStartMs,
                intervalEndMs = snapshot.timestampMs,
                wasScreenOn = wasScreenOn,
                isDrainMeasured = false,
                monitoredDeltaMs = monitoredMs,
            )
        }
    }

    private fun closeActiveChargingIfPresent(
        snapshot: BatterySnapshot,
        calibration: DeviceCalibration,
    ): Pair<ChargingSession?, HealthMeasurement?> {
        val ongoing = activeCharging ?: return null to null
        val finished = ongoing.copy(
            endTimeMs = snapshot.timestampMs,
            isOngoing = false,
        )
        val health = if (!fullHealthRecordedForSession && finished.isValidForHealth) {
            buildHealthMeasurement(finished, snapshot, calibration)
        } else {
            null
        }
        activeCharging = null
        fullHealthRecordedForSession = false
        return finished to health
    }

    private fun computeRawDtMs(
        prev: BatterySnapshot,
        current: BatterySnapshot,
    ): Long = if (prev.elapsedRealtimeMs > 0L && current.elapsedRealtimeMs > 0L) {
        current.elapsedRealtimeMs - prev.elapsedRealtimeMs
    } else {
        current.timestampMs - prev.timestampMs
    }

    /**
     * Recovers energy consumed across >5 min background gaps (Doze / OEM kill) using Coulomb
     * counter delta when hardware remained strictly off-charger without level recovery.
     */
    private fun bridgeLongGapDrainMah(
        prev: BatterySnapshot?,
        current: BatterySnapshot,
        rawDtMs: Long,
        calibration: DeviceCalibration,
    ): Double? {
        if (prev == null || rawDtMs !in (MAX_INTEGRATION_GAP_MS + 1L)..MAX_BRIDGED_GAP_MS) return null
        val bothOffCharger = !prev.isActivelyCharging &&
            !current.isActivelyCharging &&
            prev.pluggedType == PluggedType.NONE &&
            current.pluggedType == PluggedType.NONE &&
            prev.status == ChargeStatus.DISCHARGING &&
            current.status == ChargeStatus.DISCHARGING
        if (!bothOffCharger) return null
        if (current.levelPercent > prev.levelPercent) return null
        if (prev.chargeCounterUah <= 0L || current.chargeCounterUah <= 0L) return null
        val dqUah = prev.chargeCounterUah - current.chargeCounterUah
        if (dqUah <= 0L) return null
        val gapMah = dqUah / 1_000.0
        val maxPlausibleDropPct = (prev.levelPercent - current.levelPercent + 3).coerceIn(3, 100)
        val maxPlausibleMah = (maxPlausibleDropPct / 100.0) * calibration.estimationCapacityMah
        return gapMah.takeIf { it <= maxPlausibleMah }
    }

    companion object {
        private const val MAX_INTEGRATION_GAP_MS = 300_000L
        private const val MAX_BRIDGED_GAP_MS = 12 * 3_600_000L
    }

    private fun buildHealthMeasurement(
        session: ChargingSession,
        snapshot: BatterySnapshot,
        calibration: DeviceCalibration,
        measurementTimeMs: Long = snapshot.timestampMs,
    ): HealthMeasurement? {
        val measuredCap = CoulombHealthCalculator.computeSessionCapacityMah(
            startLevelPct = session.startLevelPct,
            endLevelPct = session.endLevelPct,
            startChargeCounterUah = session.startChargeCounterUah,
            endChargeCounterUah = session.endChargeCounterUah,
            integratedMahFallback = session.integratedMah,
        ) ?: return null

        val designCap = calibration.resolvedDesignCapacityMah ?: 0
        val healthPct = if (designCap > 0) {
            ((measuredCap.toDouble() / designCap) * 100.0).toInt().coerceIn(1, 110)
        } else {
            0
        }

        return HealthMeasurement(
            sessionId = session.id,
            timestampMs = measurementTimeMs,
            measuredCapMah = measuredCap,
            designCapMah = designCap,
            healthPercent = healthPct,
            measuredAtPct = session.endLevelPct,
            deltaSocPct = session.endLevelPct - session.startLevelPct,
            cycleCount = snapshot.hardwareCycleCount ?: 0,
        )
    }
}
