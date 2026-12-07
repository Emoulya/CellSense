package com.cellsense.core.domain.repository

import com.cellsense.core.model.AppLanguage
import com.cellsense.core.model.AppUsageDrain
import com.cellsense.core.model.AppUsageHistory
import com.cellsense.core.model.BatterySnapshot
import com.cellsense.core.model.ChargingSession
import com.cellsense.core.model.CurrentPolarityMode
import com.cellsense.core.model.CurrentScaleMode
import com.cellsense.core.model.DailyScreenUsage
import com.cellsense.core.model.DischargeSession
import com.cellsense.core.model.ForegroundUsageSlice
import com.cellsense.core.model.HealthMeasurement
import com.cellsense.core.model.HealthSummary
import com.cellsense.core.model.HistoryRange
import com.cellsense.core.model.MetricStatistics
import com.cellsense.core.model.SystemDailyUsageSummary
import com.cellsense.core.model.TelemetrySample
import com.cellsense.core.model.TemperatureUnit
import com.cellsense.core.model.ThemePreference
import com.cellsense.core.model.TimeRange
import com.cellsense.core.model.UserPreferences
import kotlinx.coroutines.flow.Flow

interface BatteryHardwareSource {
    fun observeLiveSnapshots(samplingIntervalMs: Flow<Long>): Flow<BatterySnapshot>
    suspend fun readCurrentSnapshot(): BatterySnapshot
    suspend fun detectDesignCapacityMah(): Int?
}

interface ForegroundAppSource {
    fun hasUsageAccess(): Boolean
    suspend fun getCurrentForegroundApp(): Pair<String, String>?
    suspend fun getForegroundSlices(
        startMs: Long,
        endMs: Long,
        isScreenOn: Boolean,
    ): List<ForegroundUsageSlice> = emptyList()

    suspend fun querySystemUsageForDays(
        epochDays: List<Long>,
    ): Map<Long, SystemDailyUsageSummary> = emptyMap()
}

interface TelemetryMonitorController {
    fun setUiActive(isActive: Boolean)
    fun syncMonitoringPreference(enabled: Boolean)
}

interface BatteryTelemetryRepository {
    val liveSnapshot: Flow<BatterySnapshot>
    val currentSnapshot: BatterySnapshot? get() = null
    fun getRecentRingSamples(timeRange: TimeRange): List<TelemetrySample> = emptyList()
    fun observeSamples(timeRange: TimeRange): Flow<List<TelemetrySample>>
    fun observeHistorySamples(historyRange: HistoryRange): Flow<List<TelemetrySample>>
    fun observeSamplesBetween(startMs: Long, endMs: Long): Flow<List<TelemetrySample>>
    suspend fun persistSamples(samples: List<TelemetrySample>)
    suspend fun computeStatistics(samples: List<TelemetrySample>, valueSelector: (TelemetrySample) -> Double): MetricStatistics
}

interface SessionRepository {
    val chargeHistoryEpoch: Flow<Long>
    fun observeLatestChargingSession(): Flow<ChargingSession?>
    fun observeChargingSessions(historyRange: HistoryRange): Flow<List<ChargingSession>>
    fun observeChargingSessionCount(): Flow<Int>
    fun observeLatestDischargeSession(): Flow<DischargeSession?>
    fun observeDischargeSession(sessionId: Long?): Flow<DischargeSession?>
    fun observeRecentCompletedDischarges(): Flow<List<DischargeSession>>
    fun observeHealthSummary(): Flow<HealthSummary>

    suspend fun getOngoingChargingSession(): ChargingSession?
    suspend fun saveChargingSession(session: ChargingSession): Long
    suspend fun clearChargeHistory()
    suspend fun getOngoingDischargeSession(): DischargeSession?
    suspend fun saveDischargeSession(session: DischargeSession): Long
    suspend fun saveHealthMeasurement(measurement: HealthMeasurement): Long
}

interface UsageRepository {
    fun observeDailyScreenUsage(days: Int = 7): Flow<List<DailyScreenUsage>>
    fun observeAppUsageBreakdown(days: Int = 7): Flow<List<AppUsageDrain>>
    fun observeAppUsageBreakdownForDay(epochDay: Long): Flow<List<AppUsageDrain>> =
        observeAppUsageBreakdown(days = 7)
    fun observeAppUsageHistory(packageName: String, days: Int = 7): Flow<AppUsageHistory> =
        kotlinx.coroutines.flow.flowOf(
            AppUsageHistory(
                packageName = packageName,
                appLabel = packageName,
                bucketKind = com.cellsense.core.model.UsageBucketKind.USER_APP,
                days = emptyList(),
                sevenDaySummary = null,
                sevenDayScreenOnMs = 0L,
                sevenDayScreenOffMs = 0L,
                deviceScreenOnAvgMa = null,
                deviceScreenOffAvgMa = null,
            ),
        )
    fun hasUsageAccessPermission(): Boolean
    suspend fun refreshSystemUsageSnapshot(days: Int = 7) {}
    suspend fun recordUsageSlices(
        slices: List<ForegroundUsageSlice>,
        totalDrainMah: Double,
        monitoredDeltaMs: Long = 0L,
    ) {}
    suspend fun flushUsageBuffer() {}
    suspend fun recordUsageInterval(
        epochDay: Long,
        deltaMs: Long,
        isScreenOn: Boolean,
        drainMah: Double,
        foregroundPackage: String?,
        foregroundLabel: String?,
    )
}

interface SettingsRepository {
    val userPreferences: Flow<UserPreferences>
    suspend fun setLanguage(language: AppLanguage)
    suspend fun setTemperatureUnit(unit: TemperatureUnit)
    suspend fun setTheme(theme: ThemePreference)
    suspend fun setBackgroundMonitorEnabled(enabled: Boolean)
    suspend fun setDesignCapacityOverride(mah: Int?)
    suspend fun setDetectedDesignCapacity(mah: Int)
    suspend fun setDualCellMultiplier(multiplier: Int)
    suspend fun setCurrentScaleMode(mode: CurrentScaleMode)
    suspend fun setCurrentPolarityMode(mode: CurrentPolarityMode)
}
