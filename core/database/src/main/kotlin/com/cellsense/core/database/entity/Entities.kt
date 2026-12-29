package com.cellsense.core.database.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "telemetry_samples",
    indices = [
        Index(value = ["resolutionTier", "timestampMs"]),
        Index(value = ["timestampMs"]),
    ],
)
data class TelemetrySampleEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val timestampMs: Long,
    val levelPercent: Int,
    val voltageMv: Int,
    val currentUa: Long,
    val powerMw: Int,
    val tempDeciC: Int,
    val statusName: String,
    val isScreenOn: Boolean,
    val resolutionTier: Int,
)

@Entity(
    tableName = "charging_sessions",
    indices = [
        Index(value = ["startTimeMs"]),
        Index(value = ["isOngoing"]),
    ],
)
data class ChargingSessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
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
    val pluggedTypeName: String,
    val isValidForHealth: Boolean,
    val isOngoing: Boolean,
    val powerWeightedMs: Long = 0L,
)

@Entity(
    tableName = "discharge_sessions",
    indices = [
        Index(value = ["startTimeMs"]),
        Index(value = ["isOngoing"]),
    ],
)
data class DischargeSessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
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
)

@Entity(
    tableName = "health_measurements",
    indices = [
        Index(value = ["timestampMs"]),
    ],
)
data class HealthMeasurementEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val sessionId: Long,
    val timestampMs: Long,
    val measuredCapMah: Int,
    val designCapMah: Int,
    val healthPercent: Int,
    val measuredAtPct: Int,
    val deltaSocPct: Int,
    val cycleCount: Int,
)

@Entity(tableName = "daily_screen_usage")
data class DailyScreenUsageEntity(
    @PrimaryKey val epochDay: Long,
    val screenOnMs: Long,
    val screenOffMs: Long,
    val totalDrainMah: Double,
    val screenOnSource: Int = 0,
    val monitoredMs: Long = 0L,
)

@Entity(
    tableName = "app_drain_daily",
    primaryKeys = ["epochDay", "packageName"],
    indices = [Index(value = ["epochDay"])],
)
data class AppDrainDailyEntity(
    val epochDay: Long,
    val packageName: String,
    val appLabel: String,
    val foregroundMs: Long,
    val measuredMah: Double,
    val isSystemOrBackground: Boolean,
    val measuredForegroundMs: Long = 0L,
    val launchCount: Int = 0,
    val lastUsedMs: Long? = null,
    val attributionVersion: Int = 1,
)
