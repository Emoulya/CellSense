package com.cellsense.feature.widget.data

import com.cellsense.core.common.math.HistoricalDrainRateCalculator
import com.cellsense.core.common.math.LttbDownsampler
import com.cellsense.core.common.math.RateAndLifeEstimator
import com.cellsense.core.domain.repository.BatteryHardwareSource
import com.cellsense.core.domain.repository.BatteryTelemetryRepository
import com.cellsense.core.domain.repository.SessionRepository
import com.cellsense.core.domain.repository.SettingsRepository
import com.cellsense.core.domain.repository.UsageRepository
import com.cellsense.core.model.AppLanguage
import com.cellsense.core.model.AppUsageDrain
import com.cellsense.core.model.BatteryHealthTier
import com.cellsense.core.model.BatterySnapshot
import com.cellsense.core.model.ChargeStatus
import com.cellsense.core.model.ChargingSession
import com.cellsense.core.model.DischargeSession
import com.cellsense.core.model.DrainTier
import com.cellsense.core.model.HealthSummary
import com.cellsense.core.model.PluggedType
import com.cellsense.core.model.SpeedTier
import com.cellsense.core.model.TelemetrySample
import com.cellsense.core.model.TemperatureUnit
import com.cellsense.core.model.TimeRange
import com.cellsense.core.model.UsageBucketKind
import com.cellsense.core.model.UserPreferences
import com.cellsense.feature.widget.model.WidgetBackgroundStyle
import com.cellsense.feature.widget.model.WidgetDashboardFooterMode
import com.cellsense.feature.widget.model.WidgetInstanceConfig
import com.cellsense.feature.widget.model.WidgetSparkPoint
import com.cellsense.feature.widget.model.WidgetThemeMode
import com.cellsense.feature.widget.model.WidgetTopAppItem
import com.cellsense.feature.widget.model.WidgetUiState
import com.cellsense.feature.widget.theme.WidgetThemeResolver
import kotlinx.coroutines.flow.first
import java.time.LocalDate
import kotlin.math.abs

data class SharedWidgetTelemetry(
    val snapshot: BatterySnapshot?,
    val prefs: UserPreferences,
    val samples: List<TelemetrySample>,
    val health: HealthSummary?,
    val latestCharging: ChargingSession?,
    val latestDischarge: DischargeSession?,
    val recentDischarges: List<DischargeSession>,
    val hasUsagePermission: Boolean,
    val todayApps: List<AppUsageDrain>,
    val loadedAtMs: Long,
)

object WidgetStateBuilder {

    const val STALE_THRESHOLD_MS = 5 * 60_000L
    private const val MAX_SPARKLINE_POINTS = 64

    suspend fun loadSharedTelemetry(
        telemetryRepository: BatteryTelemetryRepository,
        hardwareSource: BatteryHardwareSource,
        sessionRepository: SessionRepository,
        usageRepository: UsageRepository,
        settingsRepository: SettingsRepository,
        prefetchedSnapshot: BatterySnapshot? = null,
        nowMs: Long = System.currentTimeMillis(),
        todayEpochDay: Long = LocalDate.now().toEpochDay(),
    ): SharedWidgetTelemetry {
        val prefs = runCatching { settingsRepository.userPreferences.first() }
            .getOrDefault(UserPreferences())
        // Always prefer a fresh hardware read because OfflineFirstBatteryRepository.currentSnapshot
        // is only updated while an in-app UI subscriber is collecting liveSnapshot.
        val snapshot = prefetchedSnapshot
            ?: runCatching { hardwareSource.readCurrentSnapshot() }.getOrNull()
            ?: telemetryRepository.currentSnapshot

        val samples = runCatching {
            telemetryRepository.observeSamples(TimeRange.SIX_HOURS).first()
        }.getOrElse { telemetryRepository.getRecentRingSamples(TimeRange.SIX_HOURS) }

        val health = runCatching { sessionRepository.observeHealthSummary().first() }.getOrNull()
        val latestCharging = runCatching { sessionRepository.observeLatestChargingSession().first() }.getOrNull()
        val latestDischarge = runCatching { sessionRepository.observeLatestDischargeSession().first() }.getOrNull()
        val recentDischarges = runCatching { sessionRepository.observeRecentCompletedDischarges().first() }
            .getOrDefault(emptyList())
        val hasUsagePermission = runCatching { usageRepository.hasUsageAccessPermission() }.getOrDefault(false)
        val todayApps = if (hasUsagePermission) {
            runCatching { usageRepository.observeAppUsageBreakdownForDay(todayEpochDay).first() }
                .getOrDefault(emptyList())
        } else {
            emptyList()
        }

        return SharedWidgetTelemetry(
            snapshot = snapshot,
            prefs = prefs,
            samples = samples,
            health = health,
            latestCharging = latestCharging,
            latestDischarge = latestDischarge,
            recentDischarges = recentDischarges,
            hasUsagePermission = hasUsagePermission,
            todayApps = todayApps,
            loadedAtMs = nowMs,
        )
    }

    fun buildFromShared(
        shared: SharedWidgetTelemetry,
        config: WidgetInstanceConfig,
        defaultFooterMode: WidgetDashboardFooterMode,
        isSystemDark: Boolean,
        nowMs: Long = shared.loadedAtMs,
    ): WidgetUiState = buildState(
        snapshot = shared.snapshot,
        prefs = shared.prefs,
        config = config,
        defaultFooterMode = defaultFooterMode,
        isSystemDark = isSystemDark,
        samples = shared.samples,
        health = shared.health,
        latestCharging = shared.latestCharging,
        latestDischarge = shared.latestDischarge,
        recentDischarges = shared.recentDischarges,
        hasUsagePermission = shared.hasUsagePermission,
        todayApps = shared.todayApps,
        nowMs = nowMs,
    )

    suspend fun loadState(
        telemetryRepository: BatteryTelemetryRepository,
        hardwareSource: BatteryHardwareSource,
        sessionRepository: SessionRepository,
        usageRepository: UsageRepository,
        settingsRepository: SettingsRepository,
        config: WidgetInstanceConfig,
        defaultFooterMode: WidgetDashboardFooterMode,
        isSystemDark: Boolean,
        nowMs: Long = System.currentTimeMillis(),
        todayEpochDay: Long = LocalDate.now().toEpochDay(),
    ): WidgetUiState {
        val shared = loadSharedTelemetry(
            telemetryRepository = telemetryRepository,
            hardwareSource = hardwareSource,
            sessionRepository = sessionRepository,
            usageRepository = usageRepository,
            settingsRepository = settingsRepository,
            nowMs = nowMs,
            todayEpochDay = todayEpochDay,
        )
        return buildFromShared(
            shared = shared,
            config = config,
            defaultFooterMode = defaultFooterMode,
            isSystemDark = isSystemDark,
            nowMs = nowMs,
        )
    }

    fun buildState(
        snapshot: BatterySnapshot?,
        prefs: UserPreferences,
        config: WidgetInstanceConfig,
        defaultFooterMode: WidgetDashboardFooterMode,
        isSystemDark: Boolean,
        samples: List<TelemetrySample>,
        health: HealthSummary?,
        latestCharging: ChargingSession?,
        latestDischarge: DischargeSession?,
        recentDischarges: List<DischargeSession>,
        hasUsagePermission: Boolean,
        todayApps: List<AppUsageDrain>,
        nowMs: Long = System.currentTimeMillis(),
    ): WidgetUiState {
        val resolvedDark = WidgetThemeResolver.resolveIsDark(
            widgetThemeMode = config.themeMode,
            appThemePreference = prefs.theme,
            isSystemDark = isSystemDark,
        )
        val resolvedFooter = config.footerMode ?: defaultFooterMode
        val safeSnap = snapshot ?: return WidgetUiState(
            temperatureUnit = prefs.temperatureUnit,
            language = prefs.language,
            themeMode = config.themeMode,
            backgroundStyle = config.backgroundStyle,
            footerMode = resolvedFooter,
            isDarkTheme = resolvedDark,
            isMonitorEnabled = prefs.isBackgroundMonitorEnabled,
            isStale = true,
            hasUsagePermission = hasUsagePermission,
        )

        val ageMs = (nowMs - safeSnap.timestampMs).coerceAtLeast(0L)
        val isStale = !prefs.isBackgroundMonitorEnabled || ageMs > STALE_THRESHOLD_MS

        val historicalRates = HistoricalDrainRateCalculator.compute(recentDischarges)
        val effectiveCapacityMah = health?.estimatedCapacityMah
            ?: prefs.calibration.estimationCapacityMah
        val rate = RateAndLifeEstimator.estimate(
            currentLevelPct = safeSnap.levelPercent,
            currentMa = safeSnap.currentMa,
            powerWatts = safeSnap.powerWatts,
            effectiveCapacityMah = effectiveCapacityMah,
            systemChargeTimeRemainingMs = safeSnap.systemChargeTimeRemainingMs,
            recentSamples = samples.takeLast(60),
            historicalScreenOnDrainPctPerHr = historicalRates.screenOnPctPerHr,
            historicalScreenOffDrainPctPerHr = historicalRates.screenOffPctPerHr,
        )

        val trendPoints = buildSparkPoints(samples)
        val trendAvgWatts = if (trendPoints.isNotEmpty()) {
            trendPoints.map { abs(it.powerWatts).toDouble() }.average().toFloat()
        } else {
            abs(safeSnap.powerWatts)
        }
        val trendPeakTempC = trendPoints.maxOfOrNull { it.tempCelsius } ?: safeSnap.temperatureCelsius

        val topApps = selectTopDrainApps(todayApps)

        return WidgetUiState(
            levelPercent = safeSnap.levelPercent.coerceIn(0, 100),
            status = safeSnap.status,
            isCharging = safeSnap.isActivelyCharging,
            isFull = safeSnap.status == ChargeStatus.FULL,
            voltageMv = safeSnap.voltageMv,
            currentMa = safeSnap.currentMa,
            powerWatts = safeSnap.powerWatts,
            temperatureCelsius = safeSnap.temperatureCelsius,
            temperatureUnit = prefs.temperatureUnit,
            language = prefs.language,
            themeMode = config.themeMode,
            backgroundStyle = config.backgroundStyle,
            footerMode = resolvedFooter,
            isDarkTheme = resolvedDark,
            isMonitorEnabled = prefs.isBackgroundMonitorEnabled,
            isStale = isStale,
            ageMinutes = ageMs / 60_000L,
            lastUpdatedMs = safeSnap.timestampMs,
            chargeRatePctPerMin = rate.chargeRatePctPerMin,
            drainRatePctPerHour = rate.dischargeRatePctPerHour,
            speedTier = rate.chargingSpeedTier,
            drainTier = rate.drainSpeedTier,
            timeToFullMs = rate.timeToFullMs,
            estimatedTotalLifeMs = rate.estimatedTotalLifeMs,
            estimatedScreenOnLeftMs = rate.estimatedScreenOnLeftMs,
            healthPercent = health?.healthPercent,
            healthTier = health?.tier ?: BatteryHealthTier.CALIBRATING,
            estimatedCapMah = health?.estimatedCapacityMah,
            designCapMah = health?.designCapacityMah ?: prefs.calibration.resolvedDesignCapacityMah,
            chargeCycles = health?.chargeCycles ?: 0,
            validSessionCount = health?.validSessionCount ?: 0,
            latestChargingSession = latestCharging,
            latestDischargeSession = latestDischarge,
            trendPoints = trendPoints,
            trendAvgWatts = trendAvgWatts,
            trendPeakTempC = trendPeakTempC,
            hasUsagePermission = hasUsagePermission,
            topDrainApps = topApps,
        )
    }

    fun selectTopDrainApps(apps: List<AppUsageDrain>): List<WidgetTopAppItem> {
        val candidates = apps.filter {
            !it.isOutlier &&
                it.bucketKind == UsageBucketKind.USER_APP &&
                (it.estimatedMah > 0.0 || it.measuredMah > 0.0 || it.foregroundMs > 0L)
        }
        val sorted = candidates.sortedWith(
            compareByDescending<AppUsageDrain> { maxOf(it.estimatedMah, it.measuredMah) }
                .thenByDescending { it.foregroundMs },
        ).take(3)
        val totalMax = sorted.maxOfOrNull { maxOf(it.estimatedMah, it.measuredMah) }?.takeIf { it > 0.0 }
            ?: sorted.maxOfOrNull { it.foregroundMs.toDouble() }?.takeIf { it > 0.0 }
            ?: 1.0

        return sorted.map { app ->
            val drainMah = maxOf(app.estimatedMah, app.measuredMah)
            val fraction = if (drainMah > 0.0) {
                (drainMah / totalMax).toFloat().coerceIn(0.08f, 1f)
            } else {
                (app.foregroundMs.toDouble() / totalMax).toFloat().coerceIn(0.08f, 1f)
            }
            WidgetTopAppItem(
                packageName = app.packageName,
                appLabel = app.appLabel.ifBlank { app.packageName.substringAfterLast('.') },
                drainMah = drainMah,
                foregroundMs = app.foregroundMs,
                shareFraction = fraction,
                isOutlier = app.isOutlier,
            )
        }
    }

    private fun buildSparkPoints(samples: List<TelemetrySample>): List<WidgetSparkPoint> {
        if (samples.isEmpty()) return emptyList()
        val ordered = samples.sortedBy { it.timestampMs }
        val downsampled = LttbDownsampler.downsample(
            items = ordered,
            threshold = MAX_SPARKLINE_POINTS,
            xSelector = { it.timestampMs.toDouble() },
            ySelector = { abs(it.powerMw).toDouble() + it.levelPercent * 100.0 },
        )
        return downsampled.map { sample ->
            WidgetSparkPoint(
                timestampMs = sample.timestampMs,
                powerWatts = abs(sample.powerWatts),
                levelPercent = sample.levelPercent,
                tempCelsius = sample.temperatureCelsius,
                isCharging = sample.status == ChargeStatus.CHARGING || sample.status == ChargeStatus.FULL,
            )
        }
    }

    fun samplePreviewState(
        footerMode: WidgetDashboardFooterMode,
        isDark: Boolean,
        backgroundStyle: WidgetBackgroundStyle = WidgetBackgroundStyle.SOLID,
        themeMode: WidgetThemeMode = WidgetThemeMode.FOLLOW_APP,
        language: AppLanguage = AppLanguage.ENGLISH,
        temperatureUnit: TemperatureUnit = TemperatureUnit.CELSIUS,
    ): WidgetUiState {
        val now = 1_760_000_000_000L
        val mockTrend = List(24) { idx ->
            val watts = 12f + ((idx % 7) * 1.4f) - (if (idx > 18) (idx - 18) * 1.1f else 0f)
            WidgetSparkPoint(
                timestampMs = now - (24 - idx) * 600_000L,
                powerWatts = watts.coerceAtLeast(1.8f),
                levelPercent = (42 + idx).coerceAtMost(72),
                tempCelsius = 30.5f + ((idx % 6) * 0.8f),
                isCharging = true,
            )
        }
        return WidgetUiState(
            levelPercent = 72,
            status = ChargeStatus.CHARGING,
            isCharging = true,
            isFull = false,
            voltageMv = 4_120,
            currentMa = 3_840,
            powerWatts = 15.8f,
            temperatureCelsius = 34.6f,
            temperatureUnit = temperatureUnit,
            language = language,
            themeMode = themeMode,
            backgroundStyle = backgroundStyle,
            footerMode = footerMode,
            isDarkTheme = isDark,
            isMonitorEnabled = true,
            isStale = false,
            ageMinutes = 0L,
            lastUpdatedMs = now,
            chargeRatePctPerMin = 1.4f,
            drainRatePctPerHour = 6.2f,
            speedTier = SpeedTier.FAST,
            drainTier = DrainTier.MODERATE,
            timeToFullMs = 24 * 60_000L,
            estimatedTotalLifeMs = 8 * 3_600_000L + 12 * 60_000L,
            estimatedScreenOnLeftMs = 5 * 3_600_000L,
            healthPercent = 94,
            healthTier = BatteryHealthTier.GOOD,
            estimatedCapMah = 4_700,
            designCapMah = 5_000,
            chargeCycles = 128,
            validSessionCount = 9,
            latestChargingSession = ChargingSession(
                id = 1L,
                startTimeMs = now - 38 * 60_000L,
                endTimeMs = now,
                startLevelPct = 28,
                endLevelPct = 72,
                startChargeCounterUah = 1_400_000L,
                endChargeCounterUah = 3_600_000L,
                integratedMah = 2_180.0,
                avgPowerWatts = 16.4,
                peakPowerWatts = 24.8,
                peakPowerLevelPct = 36,
                maxTempC = 36.2,
                peakTempLevelPct = 49,
                pluggedType = PluggedType.AC,
                isValidForHealth = true,
                isOngoing = true,
            ),
            latestDischargeSession = DischargeSession(
                id = 1L,
                startTimeMs = now - 4 * 3_600_000L,
                endTimeMs = now - 38 * 60_000L,
                startLevelPct = 86,
                endLevelPct = 28,
                usedMah = 2_820.0,
                avgTempC = 31.8,
                maxTempC = 35.4,
                screenOnDurationMs = 2 * 3_600_000L + 10 * 60_000L,
                screenOnUsedMah = 2_150.0,
                screenOnDropPct = 44,
                screenOffDurationMs = 1 * 3_600_000L + 12 * 60_000L,
                screenOffUsedMah = 670.0,
                screenOffDropPct = 14,
                isOngoing = false,
            ),
            trendPoints = mockTrend,
            trendAvgWatts = 15.2f,
            trendPeakTempC = 36.2f,
            hasUsagePermission = true,
            topDrainApps = listOf(
                WidgetTopAppItem("com.example.video", "Video", 268.0, 52 * 60_000L, 1.0f),
                WidgetTopAppItem("com.example.browser", "Browser", 192.0, 39 * 60_000L, 0.72f),
                WidgetTopAppItem("com.example.chat", "Messages", 118.0, 28 * 60_000L, 0.44f),
            ),
        )
    }
}
