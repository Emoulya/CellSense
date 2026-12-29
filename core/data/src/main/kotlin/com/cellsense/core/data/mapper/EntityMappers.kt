package com.cellsense.core.data.mapper

import com.cellsense.core.database.entity.AppDrainDailyEntity
import com.cellsense.core.database.entity.ChargingSessionEntity
import com.cellsense.core.database.entity.DailyScreenUsageEntity
import com.cellsense.core.database.entity.DischargeSessionEntity
import com.cellsense.core.database.entity.HealthMeasurementEntity
import com.cellsense.core.database.entity.TelemetrySampleEntity
import com.cellsense.core.model.AppUsageDrain
import com.cellsense.core.model.ChargeStatus
import com.cellsense.core.model.ChargingSession
import com.cellsense.core.model.DailyScreenUsage
import com.cellsense.core.model.DischargeSession
import com.cellsense.core.model.HealthMeasurement
import com.cellsense.core.model.PluggedType
import com.cellsense.core.model.ScreenOnSource
import com.cellsense.core.model.TelemetrySample
import com.cellsense.core.model.UsageBucketKind

fun TelemetrySampleEntity.toDomain(): TelemetrySample = TelemetrySample(
    id = id,
    timestampMs = timestampMs,
    levelPercent = levelPercent,
    voltageMv = voltageMv,
    currentUa = currentUa,
    powerMw = powerMw,
    tempDeciC = tempDeciC,
    status = ChargeStatus.entries.firstOrNull { it.name == statusName } ?: ChargeStatus.UNKNOWN,
    isScreenOn = isScreenOn,
    resolutionTier = resolutionTier,
)

fun TelemetrySample.toEntity(): TelemetrySampleEntity = TelemetrySampleEntity(
    id = id,
    timestampMs = timestampMs,
    levelPercent = levelPercent,
    voltageMv = voltageMv,
    currentUa = currentUa,
    powerMw = powerMw,
    tempDeciC = tempDeciC,
    statusName = status.name,
    isScreenOn = isScreenOn,
    resolutionTier = resolutionTier,
)

fun ChargingSessionEntity.toDomain(): ChargingSession = ChargingSession(
    id = id,
    startTimeMs = startTimeMs,
    endTimeMs = endTimeMs,
    startLevelPct = startLevelPct,
    endLevelPct = endLevelPct,
    startChargeCounterUah = startChargeCounterUah,
    endChargeCounterUah = endChargeCounterUah,
    integratedMah = integratedMah,
    avgPowerWatts = avgPowerWatts,
    peakPowerWatts = peakPowerWatts,
    peakPowerLevelPct = peakPowerLevelPct,
    maxTempC = maxTempC,
    peakTempLevelPct = peakTempLevelPct,
    pluggedType = PluggedType.entries.firstOrNull { it.name == pluggedTypeName } ?: PluggedType.NONE,
    isValidForHealth = isValidForHealth,
    isOngoing = isOngoing,
    powerWeightedMs = powerWeightedMs,
)

fun ChargingSession.toEntity(): ChargingSessionEntity = ChargingSessionEntity(
    id = id,
    startTimeMs = startTimeMs,
    endTimeMs = endTimeMs,
    startLevelPct = startLevelPct,
    endLevelPct = endLevelPct,
    startChargeCounterUah = startChargeCounterUah,
    endChargeCounterUah = endChargeCounterUah,
    integratedMah = integratedMah,
    avgPowerWatts = avgPowerWatts,
    peakPowerWatts = peakPowerWatts,
    peakPowerLevelPct = peakPowerLevelPct,
    maxTempC = maxTempC,
    peakTempLevelPct = peakTempLevelPct,
    pluggedTypeName = pluggedType.name,
    isValidForHealth = isValidForHealth,
    isOngoing = isOngoing,
    powerWeightedMs = powerWeightedMs,
)

fun DischargeSessionEntity.toDomain(): DischargeSession = DischargeSession(
    id = id,
    startTimeMs = startTimeMs,
    endTimeMs = endTimeMs,
    startLevelPct = startLevelPct,
    endLevelPct = endLevelPct,
    usedMah = usedMah,
    avgTempC = avgTempC,
    maxTempC = maxTempC,
    screenOnDurationMs = screenOnDurationMs,
    screenOnUsedMah = screenOnUsedMah,
    screenOnDropPct = screenOnDropPct,
    screenOffDurationMs = screenOffDurationMs,
    screenOffUsedMah = screenOffUsedMah,
    screenOffDropPct = screenOffDropPct,
    isOngoing = isOngoing,
    tempWeightedMs = tempWeightedMs,
)

fun DischargeSession.toEntity(): DischargeSessionEntity = DischargeSessionEntity(
    id = id,
    startTimeMs = startTimeMs,
    endTimeMs = endTimeMs,
    startLevelPct = startLevelPct,
    endLevelPct = endLevelPct,
    usedMah = usedMah,
    avgTempC = avgTempC,
    maxTempC = maxTempC,
    screenOnDurationMs = screenOnDurationMs,
    screenOnUsedMah = screenOnUsedMah,
    screenOnDropPct = screenOnDropPct,
    screenOffDurationMs = screenOffDurationMs,
    screenOffUsedMah = screenOffUsedMah,
    screenOffDropPct = screenOffDropPct,
    isOngoing = isOngoing,
    tempWeightedMs = tempWeightedMs,
)

fun HealthMeasurementEntity.toDomain(): HealthMeasurement = HealthMeasurement(
    id = id,
    sessionId = sessionId,
    timestampMs = timestampMs,
    measuredCapMah = measuredCapMah,
    designCapMah = designCapMah,
    healthPercent = healthPercent,
    measuredAtPct = measuredAtPct,
    deltaSocPct = deltaSocPct,
    cycleCount = cycleCount,
)

fun HealthMeasurement.toEntity(): HealthMeasurementEntity = HealthMeasurementEntity(
    id = id,
    sessionId = sessionId,
    timestampMs = timestampMs,
    measuredCapMah = measuredCapMah,
    designCapMah = designCapMah,
    healthPercent = healthPercent,
    measuredAtPct = measuredAtPct,
    deltaSocPct = deltaSocPct,
    cycleCount = cycleCount,
)

fun DailyScreenUsageEntity.toDomain(): DailyScreenUsage = DailyScreenUsage(
    epochDay = epochDay,
    screenOnMs = screenOnMs,
    screenOffMs = screenOffMs,
    totalDrainMah = totalDrainMah,
    screenOnSource = ScreenOnSource.fromCode(screenOnSource),
    monitoredMs = monitoredMs,
)

fun AppDrainDailyEntity.toDomain(): AppUsageDrain = AppUsageDrain(
    epochDay = epochDay,
    packageName = packageName,
    appLabel = appLabel,
    foregroundMs = foregroundMs,
    measuredMah = measuredMah,
    isSystemOrBackground = isSystemOrBackground,
    measuredForegroundMs = measuredForegroundMs,
    launchCount = launchCount,
    lastUsedMs = lastUsedMs,
    attributionVersion = attributionVersion,
    bucketKind = resolveBucketKind(packageName, isSystemOrBackground),
)

private fun resolveBucketKind(packageName: String, isSystemOrBackground: Boolean): UsageBucketKind = when (packageName) {
    "com.cellsense.screen_off_standby" -> UsageBucketKind.SCREEN_OFF_STANDBY
    "com.cellsense.system_launcher" -> UsageBucketKind.SYSTEM_LAUNCHER
    "com.cellsense.system_background" -> UsageBucketKind.LEGACY_SYSTEM_BACKGROUND
    else -> if (isSystemOrBackground) UsageBucketKind.SYSTEM_LAUNCHER else UsageBucketKind.USER_APP
}
