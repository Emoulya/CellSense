package com.cellsense.core.telemetry.engine

import com.cellsense.core.common.math.CoulombHealthCalculator
import com.cellsense.core.model.BatterySnapshot
import com.cellsense.core.model.ChargeStatus
import com.cellsense.core.model.ChargingSession
import com.cellsense.core.model.DeviceCalibration
import com.cellsense.core.model.DischargeSession
import com.cellsense.core.model.HealthMeasurement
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

        val rawDtMs = if (prev != null) snapshot.timestampMs - prev.timestampMs else 0L
        val dtMs = if (rawDtMs in 1L..300_000L) rawDtMs else 0L
        val intervalStartMs = if (prev != null && dtMs > 0L) prev.timestampMs else snapshot.timestampMs
        val wasScreenOn = prev?.isScreenOn ?: snapshot.isScreenOn
        val dtHours = dtMs / 3_600_000.0

        val avgCurrentMa = if (prev != null && dtMs > 0L) {
            ((abs(prev.normalizedCurrentUa) + abs(snapshot.normalizedCurrentUa)) / 2.0) / 1_000.0
        } else {
            abs(snapshot.normalizedCurrentUa) / 1_000.0
        }
        val stepMah = avgCurrentMa * dtHours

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
                    closedDischargeSession = closedDischarge,
                    intervalDrainMah = 0.0,
                    intervalDeltaMs = dtMs,
                    intervalStartMs = intervalStartMs,
                    intervalEndMs = snapshot.timestampMs,
                    wasScreenOn = wasScreenOn,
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
                closedDischargeSession = closedDischarge,
                healthMeasurement = fullMeasurement,
                intervalDrainMah = 0.0,
                intervalDeltaMs = dtMs,
                intervalStartMs = intervalStartMs,
                intervalEndMs = snapshot.timestampMs,
                wasScreenOn = wasScreenOn,
            )
        } else {
            // Discharging or Not Charging
            suppressChargingUntilDisconnect = false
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
                    usedMah = currentDischarge.usedMah + stepMah,
                    avgTempC = dischargeTempSumC / dischargeTempSamples,
                    maxTempC = maxOf(currentDischarge.maxTempC, snapshot.temperatureCelsius.toDouble()),
                    screenOnDurationMs = currentDischarge.screenOnDurationMs + addOnMs,
                    screenOnUsedMah = currentDischarge.screenOnUsedMah + addOnMah,
                    screenOnDropPct = currentDischarge.screenOnDropPct + addOnDrop,
                    screenOffDurationMs = currentDischarge.screenOffDurationMs + addOffMs,
                    screenOffUsedMah = currentDischarge.screenOffUsedMah + addOffMah,
                    screenOffDropPct = currentDischarge.screenOffDropPct + addOffDrop,
                )
            }
            activeDischarge = updatedDischarge

            return TransitionResult(
                closedChargingSession = closedCharging,
                updatedDischargeSession = updatedDischarge,
                healthMeasurement = healthFromClosed,
                intervalDrainMah = stepMah,
                intervalDeltaMs = dtMs,
                intervalStartMs = intervalStartMs,
                intervalEndMs = snapshot.timestampMs,
                wasScreenOn = wasScreenOn,
            )
        }
    }

    private fun buildHealthMeasurement(
        session: ChargingSession,
        snapshot: BatterySnapshot,
        calibration: DeviceCalibration,
    ): HealthMeasurement? {
        val measuredCap = CoulombHealthCalculator.computeSessionCapacityMah(
            startLevelPct = session.startLevelPct,
            endLevelPct = session.endLevelPct,
            startChargeCounterUah = session.startChargeCounterUah,
            endChargeCounterUah = session.endChargeCounterUah,
            integratedMahFallback = session.integratedMah,
        ) ?: return null

        val designCap = calibration.effectiveDesignCapacityMah
        val healthPct = ((measuredCap.toDouble() / designCap) * 100.0).toInt().coerceIn(1, 110)

        return HealthMeasurement(
            sessionId = session.id,
            timestampMs = snapshot.timestampMs,
            measuredCapMah = measuredCap,
            designCapMah = designCap,
            healthPercent = healthPct,
            measuredAtPct = session.endLevelPct,
            deltaSocPct = session.endLevelPct - session.startLevelPct,
            cycleCount = snapshot.hardwareCycleCount ?: 0,
        )
    }
}
