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
 * Screen-On vs Screen-Off drain partitioning, and Coulomb-counter health measurement generation.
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
    private var chargingPowerSamples = 0
    private var chargingPowerSumWatts = 0.0
    private var dischargeTempSamples = 0
    private var dischargeTempSumC = 0.0
    private var fullHealthRecordedForSession = false
    private var suppressChargingUntilDisconnect = false

    fun clearOngoingChargingSession() {
        activeCharging = null
        chargingPowerSamples = 0
        chargingPowerSumWatts = 0.0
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
                    chargingPowerSamples = 0
                    chargingPowerSumWatts = 0.0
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
                    dischargeTempSamples = 0
                    dischargeTempSumC = 0.0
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

        val rawDtMs = if (prev != null) snapshot.timestampMs - prev.timestampMs else 0L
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

        val avgCurrentMa = if (prev != null && isNormalStep) {
            ((abs(prev.normalizedCurrentUa) + abs(snapshot.normalizedCurrentUa)) / 2.0) / 1_000.0
        } else {
            abs(snapshot.normalizedCurrentUa) / 1_000.0
        }
        val stepMah = bridgedGapMah ?: if (isNormalStep) avgCurrentMa * dtHours else 0.0

        if (snapshot.isActivelyCharging) {
            var closedDischarge: DischargeSession? = null
            activeDischarge?.let { ongoing ->
                closedDischarge = ongoing.copy(
                    endTimeMs = snapshot.timestampMs,
                    isOngoing = false,
                )
                activeDischarge = null
                dischargeTempSamples = 0
                dischargeTempSumC = 0.0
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

            val currentCharging = activeCharging
            val updatedCharging = if (currentCharging == null) {
                chargingPowerSamples = 1
                chargingPowerSumWatts = abs(snapshot.powerWatts).toDouble()
                fullHealthRecordedForSession = false
                ChargingSession(
                    startTimeMs = snapshot.timestampMs,
                    endTimeMs = snapshot.timestampMs,
                    startLevelPct = snapshot.levelPercent,
                    endLevelPct = snapshot.levelPercent,
                    startChargeCounterUah = snapshot.chargeCounterUah,
                    endChargeCounterUah = snapshot.chargeCounterUah,
                    integratedMah = 0.0,
                    avgPowerWatts = abs(snapshot.powerWatts).toDouble(),
                    peakPowerWatts = abs(snapshot.powerWatts).toDouble(),
                    peakPowerLevelPct = snapshot.levelPercent,
                    maxTempC = snapshot.temperatureCelsius.toDouble(),
                    peakTempLevelPct = snapshot.levelPercent,
                    pluggedType = snapshot.pluggedType,
                    isValidForHealth = false,
                    isOngoing = true,
                )
            } else {
                chargingPowerSamples += 1
                chargingPowerSumWatts += abs(snapshot.powerWatts).toDouble()
                val curPowerW = abs(snapshot.powerWatts).toDouble()
                val curTempC = snapshot.temperatureCelsius.toDouble()
                val newPeakPower = if (curPowerW >= currentCharging.peakPowerWatts) curPowerW else currentCharging.peakPowerWatts
                val newPeakPowerLvl = if (curPowerW >= currentCharging.peakPowerWatts) snapshot.levelPercent else currentCharging.peakPowerLevelPct
                val newMaxTemp = if (curTempC >= currentCharging.maxTempC) curTempC else currentCharging.maxTempC
                val newPeakTempLvl = if (curTempC >= currentCharging.maxTempC) snapshot.levelPercent else currentCharging.peakTempLevelPct
                val endQ = if (snapshot.chargeCounterUah > 0L) snapshot.chargeCounterUah else currentCharging.endChargeCounterUah

                currentCharging.copy(
                    endTimeMs = snapshot.timestampMs,
                    endLevelPct = maxOf(currentCharging.endLevelPct, snapshot.levelPercent),
                    endChargeCounterUah = endQ,
                    integratedMah = currentCharging.integratedMah + stepMah,
                    avgPowerWatts = chargingPowerSumWatts / chargingPowerSamples,
                    peakPowerWatts = newPeakPower,
                    peakPowerLevelPct = newPeakPowerLvl,
                    maxTempC = newMaxTemp,
                    peakTempLevelPct = newPeakTempLvl,
                    pluggedType = snapshot.pluggedType,
                    isValidForHealth = (maxOf(currentCharging.endLevelPct, snapshot.levelPercent) - currentCharging.startLevelPct) >=
                        CoulombHealthCalculator.MIN_VALID_DELTA_SOC,
                )
            }
            activeCharging = updatedCharging

            // Emit health measurement once upon reaching 100% if session spans >= 20%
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
        } else {
            // Discharging or Not Charging
            suppressChargingUntilDisconnect = false
            val isPureBatteryDischarge = snapshot.status == ChargeStatus.DISCHARGING &&
                snapshot.pluggedType == PluggedType.NONE &&
                dtMs > 0L
            val effectiveDrainMah = if (isPureBatteryDischarge) stepMah else 0.0
            var closedCharging: ChargingSession? = null
            var healthFromClosed: HealthMeasurement? = null
            activeCharging?.let { ongoing ->
                val finished = ongoing.copy(
                    endTimeMs = snapshot.timestampMs,
                    isOngoing = false,
                )
                closedCharging = finished
                if (!fullHealthRecordedForSession && finished.isValidForHealth) {
                    healthFromClosed = buildHealthMeasurement(finished, snapshot, calibration)
                }
                activeCharging = null
                chargingPowerSamples = 0
                chargingPowerSumWatts = 0.0
                fullHealthRecordedForSession = false
            }

            val currentDischarge = activeDischarge
            val levelDrop = if (prev != null && prev.levelPercent > snapshot.levelPercent) {
                prev.levelPercent - snapshot.levelPercent
            } else {
                0
            }

            val updatedDischarge = if (currentDischarge == null) {
                dischargeTempSamples = 1
                dischargeTempSumC = snapshot.temperatureCelsius.toDouble()
                DischargeSession(
                    startTimeMs = snapshot.timestampMs,
                    endTimeMs = snapshot.timestampMs,
                    startLevelPct = snapshot.levelPercent,
                    endLevelPct = snapshot.levelPercent,
                    usedMah = 0.0,
                    avgTempC = snapshot.temperatureCelsius.toDouble(),
                    maxTempC = snapshot.temperatureCelsius.toDouble(),
                    screenOnDurationMs = 0L,
                    screenOnUsedMah = 0.0,
                    screenOnDropPct = 0,
                    screenOffDurationMs = 0L,
                    screenOffUsedMah = 0.0,
                    screenOffDropPct = 0,
                    isOngoing = true,
                )
            } else {
                dischargeTempSamples += 1
                dischargeTempSumC += snapshot.temperatureCelsius.toDouble()
                val screenOn = prev?.isScreenOn ?: snapshot.isScreenOn
                val addOnMs = if (screenOn) dtMs else 0L
                val addOffMs = if (!screenOn) dtMs else 0L
                val addOnMah = if (screenOn) stepMah else 0.0
                val addOffMah = if (!screenOn) stepMah else 0.0
                val addOnDrop = if (screenOn) levelDrop else 0
                val addOffDrop = if (!screenOn) levelDrop else 0

                currentDischarge.copy(
                    endTimeMs = snapshot.timestampMs,
                    endLevelPct = minOf(currentDischarge.endLevelPct, snapshot.levelPercent),
                    usedMah = currentDischarge.usedMah + effectiveDrainMah,
                    avgTempC = dischargeTempSumC / dischargeTempSamples,
                    maxTempC = maxOf(currentDischarge.maxTempC, snapshot.temperatureCelsius.toDouble()),
                    screenOnDurationMs = currentDischarge.screenOnDurationMs + addOnMs,
                    screenOnUsedMah = currentDischarge.screenOnUsedMah + (if (screenOn) effectiveDrainMah else 0.0),
                    screenOnDropPct = currentDischarge.screenOnDropPct + addOnDrop,
                    screenOffDurationMs = currentDischarge.screenOffDurationMs + addOffMs,
                    screenOffUsedMah = currentDischarge.screenOffUsedMah + (if (!screenOn) effectiveDrainMah else 0.0),
                    screenOffDropPct = currentDischarge.screenOffDropPct + addOffDrop,
                )
            }
            activeDischarge = updatedDischarge

            return TransitionResult(
                closedChargingSession = closedCharging ?: staleClosedCharging,
                updatedDischargeSession = updatedDischarge,
                closedDischargeSession = staleClosedDischarge,
                healthMeasurement = healthFromClosed ?: staleHealthMeasurement,
                intervalDrainMah = effectiveDrainMah,
                intervalDeltaMs = dtMs,
                intervalStartMs = intervalStartMs,
                intervalEndMs = snapshot.timestampMs,
                wasScreenOn = wasScreenOn,
                isDrainMeasured = isPureBatteryDischarge,
                monitoredDeltaMs = dtMs,
            )
        }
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
