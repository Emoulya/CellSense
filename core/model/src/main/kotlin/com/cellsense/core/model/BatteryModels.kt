package com.cellsense.core.model

enum class ChargeStatus {
    CHARGING,
    DISCHARGING,
    FULL,
    NOT_CHARGING,
    UNKNOWN,
}

enum class PluggedType {
    NONE,
    AC,
    USB,
    WIRELESS,
    DOCK,
}

enum class ThermalCondition {
    GOOD,
    COLD,
    OVERHEAT,
    OVER_VOLTAGE,
    DEAD,
    FAILURE,
    UNKNOWN,
}

enum class BatteryHealthTier {
    GOOD,
    FAIR,
    POOR,
    CALIBRATING,
}

enum class CurrentScaleMode {
    AUTO,
    MICROAMPS,
    MILLIAMPS,
}

enum class CurrentPolarityMode {
    AUTO,
    STANDARD,
    INVERTED,
}

enum class ChargingStage {
    FAST,
    TAPER,
    TRICKLE,
}

enum class DischargeStage {
    ACTIVE,
    MIXED,
    STANDBY,
}

data class DeviceCalibration(
    val designCapacityOverrideMah: Int? = null,
    val detectedDesignCapacityMah: Int? = null,
    val dualCellMultiplier: Int = 1,
    val currentScaleMode: CurrentScaleMode = CurrentScaleMode.AUTO,
    val currentPolarityMode: CurrentPolarityMode = CurrentPolarityMode.AUTO,
) {
    /** Canonical user-configured or hardware-detected design capacity, or null if undetected. */
    val resolvedDesignCapacityMah: Int?
        get() = (designCapacityOverrideMah ?: detectedDesignCapacityMah)?.coerceIn(500, 20_000)

    /** Internal capacity baseline used strictly for estimation/sanity bounds, never displayed as health. */
    val estimationCapacityMah: Int
        get() = resolvedDesignCapacityMah ?: INTERNAL_ESTIMATION_CAPACITY_MAH

    companion object {
        const val INTERNAL_ESTIMATION_CAPACITY_MAH = 5_000
    }
}

data class UserPreferences(
    val language: AppLanguage = AppLanguage.ENGLISH,
    val temperatureUnit: TemperatureUnit = TemperatureUnit.CELSIUS,
    val theme: ThemePreference = ThemePreference.SYSTEM,
    val isBackgroundMonitorEnabled: Boolean = true,
    val calibration: DeviceCalibration = DeviceCalibration(),
)

data class BatterySnapshot(
    val timestampMs: Long,
    val levelPercent: Int,
    val voltageMv: Int,
    val rawCurrentUa: Long,
    val normalizedCurrentUa: Long,
    val powerMw: Int,
    val tempDeciC: Int,
    val chargeCounterUah: Long,
    val energyCounterNwh: Long,
    val status: ChargeStatus,
    val pluggedType: PluggedType,
    val healthCondition: ThermalCondition,
    val technology: String,
    val hardwareCycleCount: Int?,
    val systemChargeTimeRemainingMs: Long?,
    val isScreenOn: Boolean,
    val elapsedRealtimeMs: Long = 0L,
) {
    val currentMa: Int get() = (normalizedCurrentUa / 1_000L).toInt()
    val powerWatts: Float get() = powerMw / 1_000f
    val temperatureCelsius: Float get() = tempDeciC / 10f
    val isActivelyCharging: Boolean get() = status == ChargeStatus.CHARGING || status == ChargeStatus.FULL
}

data class TelemetrySample(
    val id: Long = 0L,
    val timestampMs: Long,
    val levelPercent: Int,
    val voltageMv: Int,
    val currentUa: Long,
    val powerMw: Int,
    val tempDeciC: Int,
    val status: ChargeStatus,
    val isScreenOn: Boolean,
    val resolutionTier: Int = 0,
) {
    val currentMa: Int get() = (currentUa / 1_000L).toInt()
    val powerWatts: Float get() = powerMw / 1_000f
    val temperatureCelsius: Float get() = tempDeciC / 10f
}

data class ChargingSession(
    val id: Long = 0L,
    val startTimeMs: Long,
    val endTimeMs: Long,
    val startLevelPct: Int,
    val endLevelPct: Int,
    val startChargeCounterUah: Long,
    val endChargeCounterUah: Long,
    val integratedMah: Double,
    val avgPowerWatts: Double,
    val peakPowerWatts: Double,
    val peakPowerLevelPct: Int,
    val maxTempC: Double,
    val peakTempLevelPct: Int,
    val pluggedType: PluggedType,
    val isValidForHealth: Boolean,
    val isOngoing: Boolean,
    val powerWeightedMs: Long = 0L,
) {
    val durationMs: Long get() = (endTimeMs - startTimeMs).coerceAtLeast(0L)
}

data class DischargeSession(
    val id: Long = 0L,
    val startTimeMs: Long,
    val endTimeMs: Long,
    val startLevelPct: Int,
    val endLevelPct: Int,
    val usedMah: Double,
    val avgTempC: Double,
    val maxTempC: Double,
    val screenOnDurationMs: Long,
    val screenOnUsedMah: Double,
    val screenOnDropPct: Int,
    val screenOffDurationMs: Long,
    val screenOffUsedMah: Double,
    val screenOffDropPct: Int,
    val isOngoing: Boolean,
    val tempWeightedMs: Long = 0L,
) {
    val durationMs: Long get() = (endTimeMs - startTimeMs).coerceAtLeast(0L)
    val droppedPct: Int get() = (startLevelPct - endLevelPct).coerceAtLeast(0)
}

data class HealthMeasurement(
    val id: Long = 0L,
    val sessionId: Long,
    val timestampMs: Long,
    val measuredCapMah: Int,
    val designCapMah: Int,
    val healthPercent: Int,
    val measuredAtPct: Int,
    val deltaSocPct: Int,
    val cycleCount: Int,
)

data class HealthSummary(
    val estimatedCapacityMah: Int?,
    val designCapacityMah: Int?,
    val healthPercent: Int?,
    val tier: BatteryHealthTier,
    val chargeCycles: Int,
    val measuredAtPct: Int,
    val lastMeasuredTimeMs: Long?,
    val validSessionCount: Int,
    val reportedCondition: ThermalCondition,
    val historyTrend: List<HealthMeasurement>,
)

data class PowerByLevelPoint(
    val levelPercent: Int,
    val powerWatts: Float,
    val tempCelsius: Float,
)

enum class ScreenOnSource(val code: Int) {
    SERVICE_TICKS(0),
    SYSTEM_EVENTS(1),
    ;

    companion object {
        const val FINALIZED_SYSTEM_EVENTS_CODE = 2

        fun fromCode(code: Int): ScreenOnSource = when (code) {
            SYSTEM_EVENTS.code, FINALIZED_SYSTEM_EVENTS_CODE -> SYSTEM_EVENTS
            else -> SERVICE_TICKS
        }
    }
}

enum class UsageBucketKind {
    USER_APP,
    SYSTEM_LAUNCHER,
    SCREEN_OFF_STANDBY,
    LEGACY_SYSTEM_BACKGROUND,
}

data class DailyScreenUsage(
    val epochDay: Long,
    val screenOnMs: Long,
    val screenOffMs: Long,
    val totalDrainMah: Double,
    val screenOnSource: ScreenOnSource = ScreenOnSource.SERVICE_TICKS,
    val monitoredMs: Long = 0L,
)

data class AppUsageDrain(
    val epochDay: Long,
    val packageName: String,
    val appLabel: String,
    val foregroundMs: Long,
    val measuredMah: Double,
    val isSystemOrBackground: Boolean = false,
    val measuredForegroundMs: Long = 0L,
    val estimatedMah: Double = measuredMah,
    val isEstimated: Boolean = false,
    val isOutlier: Boolean = false,
    val launchCount: Int = 0,
    val lastUsedMs: Long? = null,
    val attributionVersion: Int = 2,
    val bucketKind: UsageBucketKind = if (isSystemOrBackground) {
        UsageBucketKind.LEGACY_SYSTEM_BACKGROUND
    } else {
        UsageBucketKind.USER_APP
    },
)

data class ForegroundUsageSlice(
    val epochDay: Long,
    val packageName: String?,
    val appLabel: String?,
    val durationMs: Long,
    val isScreenOn: Boolean,
    val isDrainMeasured: Boolean = true,
    val isLauncherOrSystemOverlay: Boolean = false,
)

data class SystemAppForegroundUsage(
    val packageName: String,
    val appLabel: String,
    val foregroundMs: Long,
    val launchCount: Int = 0,
    val lastUsedMs: Long? = null,
)

data class SystemDailyUsageSummary(
    val epochDay: Long,
    val screenOnMs: Long,
    val apps: List<SystemAppForegroundUsage>,
    val launcherScreenOnMs: Long = 0L,
    val unattributedScreenOnMs: Long = 0L,
    val lastEventTimestampMs: Long = 0L,
)

data class DailyAppUsageDetail(
    val epochDay: Long,
    val appUsage: AppUsageDrain?,
    val dayScreenOnMs: Long,
    val dayScreenOffMs: Long,
    val dayTotalDrainMah: Double,
)

data class AppUsageHistory(
    val packageName: String,
    val appLabel: String,
    val bucketKind: UsageBucketKind,
    val days: List<DailyAppUsageDetail>,
    val sevenDaySummary: AppUsageDrain?,
    val sevenDayScreenOnMs: Long,
    val sevenDayScreenOffMs: Long,
    val deviceScreenOnAvgMa: Double?,
    val deviceScreenOffAvgMa: Double?,
)

data class MetricStatistics(
    val average: Double,
    val minimum: Double,
    val maximum: Double,
    val sampleCount: Int,
)

data class LiveRateEstimate(
    val chargeRatePctPerMin: Float,
    val dischargeRatePctPerHour: Float,
    val timeToFullMs: Long?,
    val estimatedTotalLifeMs: Long?,
    val estimatedScreenOnLeftMs: Long?,
    val chargingSpeedTier: SpeedTier,
    val drainSpeedTier: DrainTier,
)

enum class SpeedTier {
    FAST,
    NORMAL,
    SLOW,
}

object UsageAttributionLimits {
    const val OUTLIER_MAX_SCREEN_ON_MA = 4_000.0
}

enum class DrainTier {
    STEADY,
    MODERATE,
    HEAVY,
}
