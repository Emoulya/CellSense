package com.cellsense.feature.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cellsense.core.common.di.DefaultDispatcher
import com.cellsense.core.common.math.EmaFilter
import com.cellsense.core.common.math.HistoricalDrainRateCalculator
import com.cellsense.core.common.math.LttbDownsampler
import com.cellsense.core.common.math.RateAndLifeEstimator
import com.cellsense.core.designsystem.components.ChartPoint
import com.cellsense.core.domain.repository.BatteryTelemetryRepository
import com.cellsense.core.domain.repository.SessionRepository
import com.cellsense.core.domain.repository.SettingsRepository
import com.cellsense.core.domain.repository.TelemetryMonitorController
import com.cellsense.core.model.BatterySnapshot
import com.cellsense.core.model.ChargeStatus
import com.cellsense.core.model.ChargingSession
import com.cellsense.core.model.DischargeSession
import com.cellsense.core.model.HealthSummary
import com.cellsense.core.model.TelemetrySample
import com.cellsense.core.model.TimeRange
import com.cellsense.core.model.UserPreferences
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import javax.inject.Inject
import kotlin.math.abs
import kotlin.math.ceil

@HiltViewModel
class HomeViewModel @Inject constructor(
    telemetryRepository: BatteryTelemetryRepository,
    private val settingsRepository: SettingsRepository,
    sessionRepository: SessionRepository,
    private val monitorController: TelemetryMonitorController,
    @DefaultDispatcher private val defaultDispatcher: CoroutineDispatcher,
) : ViewModel() {

    private val chargeRateEma = EmaFilter(alpha = 0.25)
    private val drainRateEma = EmaFilter(alpha = 0.25)
    private val timeToFullEma = EmaFilter(alpha = 0.30)
    private var lastIsChargingState: Boolean? = null
    private val timeFormatter = DateTimeFormatter.ofPattern("HH:mm")
    private val isIgnoringBatteryOpt = MutableStateFlow(monitorController.isIgnoringBatteryOptimizations())
    private var delayedRefreshJob: Job? = null

    private val initialState: HomeUiState = telemetryRepository.currentSnapshot?.let { snap ->
        buildUiState(
            snapshot = snap,
            prefs = UserPreferences(),
            isIgnoringBatteryOptimizations = isIgnoringBatteryOpt.value,
            hasDismissedBatteryAlert = false,
            health = HealthSummary(
                estimatedCapacityMah = null,
                designCapacityMah = null,
                healthPercent = null,
                tier = com.cellsense.core.model.BatteryHealthTier.CALIBRATING,
                chargeCycles = 0,
                measuredAtPct = snap.levelPercent,
                lastMeasuredTimeMs = null,
                validSessionCount = 0,
                reportedCondition = snap.healthCondition,
                historyTrend = emptyList(),
            ),
            bundle = SessionBundle(
                latestCharging = null,
                latestDischarge = null,
                recentDischarges = emptyList(),
                samples = telemetryRepository.getRecentRingSamples(TimeRange.SIX_HOURS),
            ),
        )
    } ?: HomeUiState()

    val uiState: StateFlow<HomeUiState> = run {
        val baseFlow = combine(
            telemetryRepository.liveSnapshot,
            settingsRepository.userPreferences,
            sessionRepository.observeHealthSummary(),
            isIgnoringBatteryOpt,
            settingsRepository.hasDismissedBatteryOptimizationAlert,
        ) { snapshot, prefs, health, ignoringBatteryOpt, alertDismissed ->
            HomeBaseInput(
                snapshot = snapshot,
                prefs = prefs,
                health = health,
                isIgnoringBatteryOptimizations = ignoringBatteryOpt,
                hasDismissedBatteryAlert = alertDismissed,
            )
        }

        val sessionFlow = combine(
            sessionRepository.observeLatestChargingSession(),
            sessionRepository.observeLatestDischargeSession(),
            sessionRepository.observeRecentCompletedDischarges(),
            telemetryRepository.observeSamples(TimeRange.SIX_HOURS),
        ) { charging, discharge, recentDischarges, samples ->
            SessionBundle(charging, discharge, recentDischarges, samples)
        }

        combine(baseFlow, sessionFlow) { base, bundle ->
            buildUiState(
                snapshot = base.snapshot,
                prefs = base.prefs,
                health = base.health,
                bundle = bundle,
                isIgnoringBatteryOptimizations = base.isIgnoringBatteryOptimizations,
                hasDismissedBatteryAlert = base.hasDismissedBatteryAlert,
            )
        }
            .flowOn(defaultDispatcher)
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(stopTimeoutMillis = 5_000L),
                initialValue = initialState,
            )
    }

    fun refreshBatteryOptimizationStatus() {
        syncBatteryOptimizationSnapshot()
        delayedRefreshJob?.cancel()
        delayedRefreshJob = viewModelScope.launch {
            delay(450L)
            syncBatteryOptimizationSnapshot()
        }
    }

    private fun syncBatteryOptimizationSnapshot() {
        val ignoring = monitorController.isIgnoringBatteryOptimizations()
        isIgnoringBatteryOpt.value = ignoring
        if (ignoring) {
            viewModelScope.launch {
                if (settingsRepository.hasDismissedBatteryOptimizationAlert.first()) {
                    settingsRepository.setBatteryOptimizationAlertDismissed(false)
                }
            }
        }
    }

    fun dismissBatteryOptimizationAlert() {
        viewModelScope.launch {
            settingsRepository.setBatteryOptimizationAlertDismissed(true)
        }
    }

    private fun buildUiState(
        snapshot: BatterySnapshot,
        prefs: UserPreferences,
        health: HealthSummary,
        bundle: SessionBundle,
        isIgnoringBatteryOptimizations: Boolean,
        hasDismissedBatteryAlert: Boolean,
    ): HomeUiState {
        val historicalRates = HistoricalDrainRateCalculator.compute(bundle.recentDischarges)
        val avgOnRate = historicalRates.screenOnPctPerHr
        val avgOffRate = historicalRates.screenOffPctPerHr

        val rawEstimate = RateAndLifeEstimator.estimate(
            currentLevelPct = snapshot.levelPercent,
            currentMa = snapshot.currentMa,
            powerWatts = abs(snapshot.powerWatts),
            effectiveCapacityMah = health.estimatedCapacityMah ?: prefs.calibration.estimationCapacityMah,
            systemChargeTimeRemainingMs = snapshot.systemChargeTimeRemainingMs,
            recentSamples = bundle.samples.takeLast(60),
            historicalScreenOnDrainPctPerHr = avgOnRate,
            historicalScreenOffDrainPctPerHr = avgOffRate,
        )

        val isCharging = snapshot.isActivelyCharging
        if (lastIsChargingState != null && lastIsChargingState != isCharging) {
            chargeRateEma.reset()
            drainRateEma.reset()
            timeToFullEma.reset()
        }
        lastIsChargingState = isCharging

        val smoothedChargeRate = if (isCharging && rawEstimate.chargeRatePctPerMin > 0f) {
            chargeRateEma.update(rawEstimate.chargeRatePctPerMin.toDouble()).toFloat()
        } else {
            rawEstimate.chargeRatePctPerMin
        }
        val smoothedDrainRate = if (!isCharging && rawEstimate.dischargeRatePctPerHour > 0f) {
            drainRateEma.update(rawEstimate.dischargeRatePctPerHour.toDouble()).toFloat()
        } else {
            rawEstimate.dischargeRatePctPerHour
        }
        val smoothedTimeToFullMs = if (isCharging && snapshot.status != ChargeStatus.FULL && rawEstimate.timeToFullMs != null) {
            timeToFullEma.update(rawEstimate.timeToFullMs!!.toDouble()).toLong()
        } else {
            rawEstimate.timeToFullMs
        }
        val activeStartMs = if (isCharging) {
            bundle.latestCharging?.startTimeMs ?: (snapshot.timestampMs - 60_000L)
        } else {
            bundle.latestDischarge?.startTimeMs ?: (snapshot.timestampMs - 60_000L)
        }
        val activeEndMs = if (isCharging) {
            bundle.latestCharging?.endTimeMs ?: snapshot.timestampMs
        } else {
            bundle.latestDischarge?.endTimeMs ?: snapshot.timestampMs
        }
        val isSessionLive = prefs.isBackgroundMonitorEnabled &&
            (if (isCharging) bundle.latestCharging?.isOngoing == true else bundle.latestDischarge?.isOngoing == true) &&
            (snapshot.timestampMs - activeEndMs) in 0L..ACTIVE_SESSION_MAX_AGE_MS
        val effectiveEndMs = if (isSessionLive) snapshot.timestampMs else activeEndMs
        val durationMs = (effectiveEndMs - activeStartMs).coerceAtLeast(0L)

        val sessionSamples = bundle.samples.filter {
            it.timestampMs >= activeStartMs &&
                (if (isCharging) it.status == ChargeStatus.CHARGING || it.status == ChargeStatus.FULL else it.status != ChargeStatus.CHARGING)
        }

        val (levelPoints, projectedTail, levelMaxW) = buildPowerByLevel(
            isCharging = isCharging,
            currentLevel = snapshot.levelPercent,
            currentWatts = abs(snapshot.powerWatts),
            sessionSamples = sessionSamples,
        )

        val (profilePowerPts, profileTempPts, profilePowerMaxW) = buildProfileCurves(
            sessionSamples = sessionSamples,
            snapshot = snapshot,
        )

        val peakPowerSample = sessionSamples.maxByOrNull { abs(it.powerWatts) }
        val peakPowerW = peakPowerSample?.let { abs(it.powerWatts) }
            ?: bundle.latestCharging?.peakPowerWatts?.toFloat()
            ?: abs(snapshot.powerWatts)
        val peakPowerLvl = peakPowerSample?.levelPercent
            ?: bundle.latestCharging?.peakPowerLevelPct
            ?: snapshot.levelPercent

        val avgSessionPowerW = if (sessionSamples.isNotEmpty()) {
            sessionSamples.map { abs(it.powerWatts).toDouble() }.average().toFloat()
        } else {
            abs(snapshot.powerWatts)
        }
        val screenOnSessionSamples = sessionSamples.filter { it.isScreenOn }
        val screenOnAvgW = if (screenOnSessionSamples.isNotEmpty()) {
            screenOnSessionSamples.map { abs(it.powerWatts).toDouble() }.average().toFloat()
        } else {
            avgSessionPowerW
        }

        val peakTempSample = sessionSamples.maxByOrNull { it.temperatureCelsius }
        val peakTempC = peakTempSample?.temperatureCelsius ?: snapshot.temperatureCelsius
        val peakTempLvl = peakTempSample?.levelPercent ?: snapshot.levelPercent

        val minTempC = ((sessionSamples.minOfOrNull { it.temperatureCelsius } ?: snapshot.temperatureCelsius) - 3f)
            .coerceAtMost(25f)
        val maxTempC = ((sessionSamples.maxOfOrNull { it.temperatureCelsius } ?: snapshot.temperatureCelsius) + 3f)
            .coerceAtLeast(40f)

        val startClockLabel = Instant.ofEpochMilli(activeStartMs)
            .atZone(ZoneId.systemDefault())
            .format(timeFormatter)
        val midLabel = if (durationMs >= 120_000L) {
            val halfMin = (durationMs / 2L / 60_000L).coerceAtLeast(1L)
            if (halfMin >= 60L) "+${halfMin / 60L} hr" else "+$halfMin min"
        } else {
            ""
        }
        val effectiveEndLevelPct = if (isSessionLive) {
            snapshot.levelPercent
        } else {
            (if (isCharging) bundle.latestCharging?.endLevelPct else bundle.latestDischarge?.endLevelPct)
                ?: snapshot.levelPercent
        }
        val levelDelta = if (isCharging) {
            (effectiveEndLevelPct - (bundle.latestCharging?.startLevelPct ?: effectiveEndLevelPct)).coerceAtLeast(0)
        } else {
            -((bundle.latestDischarge?.startLevelPct ?: effectiveEndLevelPct) - effectiveEndLevelPct).coerceAtLeast(0)
        }

        val showBatteryAlert = prefs.isBackgroundMonitorEnabled &&
            !isIgnoringBatteryOptimizations &&
            !hasDismissedBatteryAlert

        return HomeUiState(
            isLoading = false,
            showBatteryOptimizationAlert = showBatteryAlert,
            isIgnoringBatteryOptimizations = isIgnoringBatteryOptimizations,
            levelPercent = snapshot.levelPercent,
            status = snapshot.status,
            isCharging = isCharging,
            isFull = snapshot.status == ChargeStatus.FULL,
            temperatureUnit = prefs.temperatureUnit,
            temperatureCelsius = snapshot.temperatureCelsius,
            voltageMv = snapshot.voltageMv,
            currentMa = snapshot.currentMa,
            powerWatts = abs(snapshot.powerWatts),
            chargeRatePctPerMin = smoothedChargeRate,
            drainRatePctPerHour = smoothedDrainRate,
            speedTier = rawEstimate.chargingSpeedTier,
            drainTier = rawEstimate.drainSpeedTier,
            timeToFullMs = smoothedTimeToFullMs,
            estimatedTotalLifeMs = rawEstimate.estimatedTotalLifeMs,
            estimatedScreenOnLeftMs = rawEstimate.estimatedScreenOnLeftMs,
            healthPercent = health.healthPercent,
            healthTier = health.tier,
            estimatedCapMah = health.estimatedCapacityMah,
            designCapMah = health.designCapacityMah,
            needsDesignCapacitySetup = health.designCapacityMah == null,
            powerByLevelPoints = levelPoints,
            powerByLevelProjectedTail = projectedTail,
            powerByLevelMaxWatts = levelMaxW,
            peakPowerWatts = peakPowerW,
            peakPowerLevelPct = peakPowerLvl,
            avgPowerWatts = avgSessionPowerW,
            screenOnAvgPowerWatts = screenOnAvgW,
            profilePowerPoints = profilePowerPts,
            profileTempPoints = profileTempPts,
            profilePowerMaxWatts = profilePowerMaxW,
            profileTempMinC = minTempC,
            profileTempMaxC = maxTempC,
            profilePeakTempC = peakTempC,
            profilePeakTempLevelPct = peakTempLvl,
            profileStartTimeLabel = startClockLabel,
            profileMidTimeLabel = midLabel,
            profileDurationMs = durationMs,
            profileAvgWatts = avgSessionPowerW,
            profileLevelDeltaPct = levelDelta,
        )
    }

    private fun buildPowerByLevel(
        isCharging: Boolean,
        currentLevel: Int,
        currentWatts: Float,
        sessionSamples: List<TelemetrySample>,
    ): Triple<ImmutableList<ChartPoint>, ImmutableList<ChartPoint>, Float> {
        val byLevel = sessionSamples
            .groupBy { it.levelPercent }
            .mapValues { (_, list) -> list.map { abs(it.powerWatts).toDouble() }.average().toFloat() }
            .toMutableMap()
        byLevel[currentLevel] = currentWatts

        val solidPoints = if (isCharging) {
            byLevel.entries
                .filter { it.key <= currentLevel }
                .sortedBy { it.key }
                .map { ChartPoint(xFraction = it.key / 100f, yValue = it.value) }
        } else {
            byLevel.entries
                .filter { it.key >= currentLevel }
                .sortedByDescending { it.key }
                .map { ChartPoint(xFraction = (100 - it.key) / 100f, yValue = it.value) }
        }

        val tail = if (isCharging && currentLevel < 100) {
            val startX = currentLevel / 100f
            val midLevel = ((currentLevel + 100) / 2f).coerceAtLeast(currentLevel.toFloat())
            val midWatts = if (midLevel >= 80f) currentWatts * 0.55f else currentWatts * 0.85f
            persistentListOf(
                ChartPoint(startX, currentWatts),
                ChartPoint(midLevel / 100f, midWatts),
                ChartPoint(1.0f, (currentWatts * 0.15f).coerceAtMost(2.0f)),
            )
        } else if (!isCharging && currentLevel > 0) {
            val startX = (100 - currentLevel) / 100f
            val midX = (startX + 1.0f) / 2f
            persistentListOf(
                ChartPoint(startX, currentWatts),
                ChartPoint(midX, currentWatts),
                ChartPoint(1.0f, currentWatts),
            )
        } else {
            persistentListOf()
        }

        val rawMax = maxOf(
            solidPoints.maxOfOrNull { it.yValue } ?: 0f,
            tail.maxOfOrNull { it.yValue } ?: 0f,
            currentWatts,
        )
        val axisCeiling = if (isCharging) {
            (ceil(rawMax / 10f) * 10f).coerceAtLeast(20f)
        } else {
            (ceil(rawMax / 4f) * 4f).coerceAtLeast(8f)
        }

        val finalSolid = if (solidPoints.size == 1) {
            val pt = solidPoints.first()
            persistentListOf(pt, pt)
        } else {
            solidPoints.toImmutableList()
        }

        return Triple(finalSolid, tail, axisCeiling)
    }

    private fun buildProfileCurves(
        sessionSamples: List<TelemetrySample>,
        snapshot: BatterySnapshot,
    ): Triple<ImmutableList<ChartPoint>, ImmutableList<ChartPoint>, Float> {
        val base = if (sessionSamples.size >= 2) {
            LttbDownsampler.downsample(
                items = sessionSamples,
                threshold = 48,
                xSelector = { it.timestampMs.toDouble() },
                ySelector = { abs(it.powerWatts).toDouble() },
            )
        } else {
            val single = TelemetrySample(
                timestampMs = snapshot.timestampMs,
                levelPercent = snapshot.levelPercent,
                voltageMv = snapshot.voltageMv,
                currentUa = snapshot.normalizedCurrentUa,
                powerMw = snapshot.powerMw,
                tempDeciC = snapshot.tempDeciC,
                status = snapshot.status,
                isScreenOn = snapshot.isScreenOn,
            )
            listOf(single, single.copy(timestampMs = snapshot.timestampMs + 1_000L))
        }

        val startTs = base.first().timestampMs
        val span = (base.last().timestampMs - startTs).coerceAtLeast(1L).toFloat()

        val powerPts = base.map {
            ChartPoint(
                xFraction = ((it.timestampMs - startTs) / span).coerceIn(0f, 1f),
                yValue = abs(it.powerWatts),
            )
        }.toImmutableList()

        val tempPts = base.map {
            ChartPoint(
                xFraction = ((it.timestampMs - startTs) / span).coerceIn(0f, 1f),
                yValue = it.temperatureCelsius,
            )
        }.toImmutableList()

        val maxW = powerPts.maxOfOrNull { it.yValue } ?: abs(snapshot.powerWatts)
        val ceilingW = if (snapshot.isActivelyCharging) {
            (ceil(maxW / 10f) * 10f).coerceAtLeast(20f)
        } else {
            (ceil(maxW / 4f) * 4f).coerceAtLeast(8f)
        }
        return Triple(powerPts, tempPts, ceilingW)
    }

    private data class HomeBaseInput(
        val snapshot: BatterySnapshot,
        val prefs: UserPreferences,
        val health: HealthSummary,
        val isIgnoringBatteryOptimizations: Boolean,
        val hasDismissedBatteryAlert: Boolean,
    )

    private data class SessionBundle(
        val latestCharging: ChargingSession?,
        val latestDischarge: DischargeSession?,
        val recentDischarges: List<DischargeSession>,
        val samples: List<TelemetrySample>,
    )

    companion object {
        private const val ACTIVE_SESSION_MAX_AGE_MS = 10 * 60_000L
    }
}
