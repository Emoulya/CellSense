package com.cellsense.feature.usage

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cellsense.core.common.di.DefaultDispatcher
import com.cellsense.core.common.di.IoDispatcher
import com.cellsense.core.designsystem.components.DailyBarEntry
import com.cellsense.core.domain.repository.SettingsRepository
import com.cellsense.core.domain.repository.UsageRepository
import com.cellsense.core.model.AppUsageDrain
import com.cellsense.core.model.AppUsageHistory
import com.cellsense.core.model.UsageBucketKind
import com.cellsense.core.ui.format.TelemetryFormatters
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import javax.inject.Inject
import kotlin.math.roundToInt

@HiltViewModel(assistedFactory = AppUsageDetailViewModel.Factory::class)
class AppUsageDetailViewModel @AssistedInject constructor(
    @Assisted("packageName") private val packageName: String,
    @Assisted("initialEpochDay") private val initialEpochDay: Long?,
    @Assisted("appLabelHint") private val appLabelHint: String,
    @Assisted("bucketKindName") private val bucketKindName: String,
    private val usageRepository: UsageRepository,
    settingsRepository: SettingsRepository,
    @DefaultDispatcher private val defaultDispatcher: CoroutineDispatcher,
    @IoDispatcher val ioDispatcher: CoroutineDispatcher,
) : ViewModel() {

    @AssistedFactory
    interface Factory {
        fun create(
            @Assisted("packageName") packageName: String,
            @Assisted("initialEpochDay") initialEpochDay: Long?,
            @Assisted("appLabelHint") appLabelHint: String,
            @Assisted("bucketKindName") bucketKindName: String,
        ): AppUsageDetailViewModel
    }

    private val initialBucket = runCatching { UsageBucketKind.valueOf(bucketKindName) }
        .getOrDefault(UsageBucketKind.USER_APP)

    private val periodScope = MutableStateFlow(
        if (initialEpochDay == null) UsagePeriodScope.SEVEN_DAYS else UsagePeriodScope.SELECTED_DAY,
    )
    private val selectedEpochDay = MutableStateFlow(initialEpochDay ?: LocalDate.now().toEpochDay())
    private val chartMetric = MutableStateFlow(
        if (initialBucket == UsageBucketKind.SCREEN_OFF_STANDBY) {
            AppDetailChartMetric.BATTERY_DRAIN
        } else {
            AppDetailChartMetric.SCREEN_TIME
        },
    )
    private val currentTodayEpochDay = MutableStateFlow(LocalDate.now().toEpochDay())
    private val hasUsagePermission = MutableStateFlow(usageRepository.hasUsageAccessPermission())
    private val clockNowMs = MutableStateFlow(System.currentTimeMillis())

    init {
        if (hasUsagePermission.value) {
            viewModelScope.launch {
                usageRepository.refreshSystemUsageSnapshot(days = 7)
            }
        }
    }

    val uiState: StateFlow<AppUsageDetailUiState> = combine(
        usageRepository.observeAppUsageHistory(packageName = packageName, days = 7),
        combine(periodScope, selectedEpochDay, chartMetric, ::Triple),
        combine(currentTodayEpochDay, hasUsagePermission, clockNowMs, ::Triple),
        settingsRepository.userPreferences,
    ) { history, (scope, reqEpochDay, metric), (todayEpochDay, permissionGranted, nowMs), prefs ->
        buildUiState(
            history = history,
            scope = scope,
            requestedEpochDay = reqEpochDay,
            chartMetric = metric,
            todayEpochDay = todayEpochDay,
            hasPermission = permissionGranted,
            nowMs = nowMs,
            designCapacityMah = prefs.calibration.resolvedDesignCapacityMah,
            languageTag = prefs.language.tag,
        )
    }
        .flowOn(defaultDispatcher)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(stopTimeoutMillis = 5_000L),
            initialValue = AppUsageDetailUiState(
                packageName = packageName,
                appLabel = appLabelHint.ifBlank { packageName },
                bucketKind = initialBucket,
                isSystemBucket = initialBucket != UsageBucketKind.USER_APP,
                periodScope = periodScope.value,
                selectedEpochDay = initialEpochDay,
                chartMetric = chartMetric.value,
                hasUsagePermission = hasUsagePermission.value,
            ),
        )

    fun selectDay(index: Int) {
        val clamped = index.coerceIn(0, 6)
        val anchorToday = currentTodayEpochDay.value
        selectedEpochDay.value = anchorToday - (6 - clamped)
        periodScope.value = UsagePeriodScope.SELECTED_DAY
    }

    fun selectPeriodScope(scope: UsagePeriodScope) {
        periodScope.value = scope
    }

    fun selectChartMetric(metric: AppDetailChartMetric) {
        chartMetric.value = metric
    }

    fun syncClockAndRefresh() {
        val now = System.currentTimeMillis()
        clockNowMs.value = now
        val nowToday = LocalDate.now().toEpochDay()
        if (currentTodayEpochDay.value != nowToday) {
            currentTodayEpochDay.value = nowToday
        }
        val granted = usageRepository.hasUsageAccessPermission()
        hasUsagePermission.value = granted
        if (granted) {
            viewModelScope.launch {
                usageRepository.refreshSystemUsageSnapshot(days = 7)
            }
        }
    }

    private fun buildUiState(
        history: AppUsageHistory,
        scope: UsagePeriodScope,
        requestedEpochDay: Long,
        chartMetric: AppDetailChartMetric,
        todayEpochDay: Long,
        hasPermission: Boolean,
        nowMs: Long,
        designCapacityMah: Int?,
        languageTag: String,
    ): AppUsageDetailUiState {
        val locale = Locale.forLanguageTag(languageTag)
        val zone = ZoneId.systemDefault()
        val today = LocalDate.ofEpochDay(todayEpochDay)
        val dateFmt = DateTimeFormatter.ofPattern("EEE, d MMM", locale)
        val clockFmt = DateTimeFormatter.ofPattern("HH:mm", locale)

        val bucketKind = if (history.bucketKind != UsageBucketKind.USER_APP || initialBucket == UsageBucketKind.USER_APP) {
            history.bucketKind
        } else {
            initialBucket
        }
        val isStandbyBucket = bucketKind == UsageBucketKind.SCREEN_OFF_STANDBY
        val isSystemBucket = bucketKind != UsageBucketKind.USER_APP
        val resolvedLabel = when {
            history.appLabel.isNotBlank() && history.appLabel != packageName -> history.appLabel
            appLabelHint.isNotBlank() -> appLabelHint
            else -> packageName
        }

        val days = history.days.takeLast(7)
        val selectedIdx = if (days.isEmpty()) {
            0
        } else {
            days.indexOfFirst { it.epochDay == requestedEpochDay }
                .takeIf { it >= 0 }
                ?: days.lastIndex
        }
        val selectedDayEntry = days.getOrNull(selectedIdx)
        val activeEpochDay = if (scope == UsagePeriodScope.SEVEN_DAYS) null else selectedDayEntry?.epochDay

        val activeDayFullLabel = selectedDayEntry?.let { entry ->
            val date = LocalDate.ofEpochDay(entry.epochDay)
            if (date == today) {
                if (languageTag == "id") "Hari ini" else "Today"
            } else {
                dateFmt.format(date)
            }
        } ?: ""

        val activeScopeCaption = if (scope == UsagePeriodScope.SEVEN_DAYS) {
            if (languageTag == "id") "7 hari terakhir" else "Last 7 days"
        } else {
            activeDayFullLabel
        }

        // Active scope usage metrics
        val activeUsage: AppUsageDrain? = if (scope == UsagePeriodScope.SEVEN_DAYS) {
            history.sevenDaySummary
        } else {
            selectedDayEntry?.appUsage
        }
        val foregroundMs = activeUsage?.foregroundMs ?: 0L
        val measuredFgMs = activeUsage?.measuredForegroundMs ?: 0L
        val chargingFgMs = if (isStandbyBucket) 0L else (foregroundMs - measuredFgMs).coerceAtLeast(0L)
        val screenOffMs = if (scope == UsagePeriodScope.SEVEN_DAYS) {
            history.sevenDayScreenOffMs
        } else {
            selectedDayEntry?.dayScreenOffMs ?: 0L
        }
        val denomScreenOnMs = if (scope == UsagePeriodScope.SEVEN_DAYS) {
            history.sevenDayScreenOnMs
        } else {
            selectedDayEntry?.dayScreenOnMs ?: 0L
        }

        val (sharePct, subOnePct) = if (!isStandbyBucket && denomScreenOnMs > 0L && foregroundMs > 0L) {
            val rawPct = (foregroundMs.toDouble() / denomScreenOnMs.toDouble()) * 100.0
            val rounded = rawPct.roundToInt().coerceIn(0, 100)
            rounded to (rounded == 0 && rawPct > 0.0)
        } else {
            0 to false
        }

        val isOutlier = activeUsage?.isOutlier == true
        val measuredMah = (activeUsage?.measuredMah ?: 0.0).roundToInt()
        val displayMahDouble = if (isOutlier) {
            activeUsage?.measuredMah ?: 0.0
        } else {
            maxOf(activeUsage?.estimatedMah ?: 0.0, activeUsage?.measuredMah ?: 0.0)
        }
        val displayMah = displayMahDouble.roundToInt()
        val isEstimated = !isOutlier && activeUsage?.isEstimated == true

        val scopeTotalDrainMah = if (scope == UsagePeriodScope.SEVEN_DAYS) {
            days.sumOf { it.dayTotalDrainMah }
        } else {
            selectedDayEntry?.dayTotalDrainMah ?: 0.0
        }
        val dayDrainSharePct = if (!isOutlier && scopeTotalDrainMah > 0.0 && displayMahDouble > 0.0) {
            ((displayMahDouble / scopeTotalDrainMah) * 100.0).roundToInt().coerceIn(0, 100)
        } else {
            0
        }

        // Opened & Last used
        val openedCount = if (isSystemBucket) 0 else (activeUsage?.launchCount ?: 0)
        val openedCarryover = !isSystemBucket && openedCount == 0 && foregroundMs > 0L
        val openedDailyAvg = if (!isSystemBucket && scope == UsagePeriodScope.SEVEN_DAYS && openedCount > 0) {
            val activeDays = days.count { (it.appUsage?.foregroundMs ?: 0L) > 0L || (it.appUsage?.launchCount ?: 0) > 0 }
                .coerceAtLeast(1)
            String.format(Locale.US, "%.1f", openedCount.toDouble() / activeDays.toDouble())
        } else {
            null
        }
        val lastUsedUi = if (isSystemBucket) {
            LastUsedDisplayUi()
        } else {
            buildLastUsedDisplay(
                lastUsedMs = activeUsage?.lastUsedMs,
                nowMs = nowMs,
                today = today,
                zone = zone,
                clockFmt = clockFmt,
                dateFmt = dateFmt,
            )
        }

        // Drain in use (or standby idle rate)
        val drainEval = evaluateDrainRate(
            isStandbyBucket = isStandbyBucket,
            activeUsage = activeUsage,
            sevenDaySummary = history.sevenDaySummary,
            scope = scope,
            foregroundMs = foregroundMs,
            measuredFgMs = measuredFgMs,
            screenOffMs = screenOffMs,
            sevenDayScreenOffMs = history.sevenDayScreenOffMs,
            designCapacityMah = designCapacityMah,
            deviceAvgMaRaw = if (isStandbyBucket) history.deviceScreenOffAvgMa else history.deviceScreenOnAvgMa,
        )

        // 7-day trend chart
        val chartData = buildChartData(
            days = days,
            selectedIdx = selectedIdx,
            scope = scope,
            chartMetric = chartMetric,
            today = today,
            languageTag = languageTag,
            dateFmt = dateFmt,
        )

        return AppUsageDetailUiState(
            packageName = packageName,
            appLabel = resolvedLabel,
            bucketKind = bucketKind,
            isSystemBucket = isSystemBucket,
            periodScope = scope,
            selectedDayIndex = selectedIdx,
            selectedEpochDay = activeEpochDay,
            activeScopeCaption = activeScopeCaption,
            hasUsagePermission = hasPermission,
            foregroundMs = foregroundMs,
            denominatorScreenOnMs = denomScreenOnMs,
            screenSharePercent = sharePct,
            isSubOnePercentShare = subOnePct,
            measuredMah = measuredMah,
            estimatedMah = displayMah,
            isEstimated = isEstimated,
            isOutlier = isOutlier,
            dayTotalDrainMah = scopeTotalDrainMah.roundToInt(),
            dayDrainSharePercent = dayDrainSharePct,
            openedCount = openedCount,
            openedFromMidnightCarryover = openedCarryover,
            openedDailyAvgFormatted = openedDailyAvg,
            lastUsed = lastUsedUi,
            drainInUseMa = drainEval.rateMa,
            drainInUsePctPerHrFormatted = drainEval.pctPerHrFormatted,
            drainRateStatus = drainEval.status,
            drainTier = drainEval.tier,
            drainRateMeasuredMs = drainEval.measuredWindowMs,
            measuredForegroundMs = measuredFgMs,
            chargingForegroundMs = chargingFgMs,
            screenOffDurationMs = screenOffMs,
            deviceComparisonAvgMa = drainEval.deviceAvgMa,
            deltaVsDevicePct = drainEval.deltaVsDevicePct,
            chartMetric = chartMetric,
            dailyBars = chartData.bars,
            barYAxisLabels = chartData.yAxisLabels,
            chartHeroValue = chartData.heroValue,
            chartSubtitleKind = chartMetric,
            chartSubtitleValue = chartData.subtitleValue,
            chartActiveDayLabel = activeDayFullLabel,
        )
    }

    private fun buildLastUsedDisplay(
        lastUsedMs: Long?,
        nowMs: Long,
        today: LocalDate,
        zone: ZoneId,
        clockFmt: DateTimeFormatter,
        dateFmt: DateTimeFormatter,
    ): LastUsedDisplayUi {
        if (lastUsedMs == null || lastUsedMs <= 0L) return LastUsedDisplayUi()
        val zdt = Instant.ofEpochMilli(lastUsedMs).atZone(zone)
        val clockStr = clockFmt.format(zdt)
        val usedDate = zdt.toLocalDate()
        val diffMs = (nowMs - lastUsedMs).coerceAtLeast(0L)

        return when {
            diffMs < 60_000L && usedDate >= today.minusDays(1) -> LastUsedDisplayUi(
                kind = LastUsedKind.JUST_NOW,
                lastUsedMs = lastUsedMs,
                clockText = clockStr,
            )
            diffMs < 3_600_000L && usedDate >= today.minusDays(1) -> LastUsedDisplayUi(
                kind = LastUsedKind.MINUTES_AGO,
                lastUsedMs = lastUsedMs,
                deltaUnits = (diffMs / 60_000L).toInt().coerceAtLeast(1),
                clockText = clockStr,
            )
            usedDate == today -> LastUsedDisplayUi(
                kind = LastUsedKind.HOURS_AGO_TODAY,
                lastUsedMs = lastUsedMs,
                deltaUnits = (diffMs / 3_600_000L).toInt().coerceAtLeast(1),
                clockText = clockStr,
            )
            usedDate == today.minusDays(1) -> LastUsedDisplayUi(
                kind = LastUsedKind.YESTERDAY,
                lastUsedMs = lastUsedMs,
                clockText = clockStr,
            )
            else -> LastUsedDisplayUi(
                kind = LastUsedKind.OLDER_DATE,
                lastUsedMs = lastUsedMs,
                clockText = clockStr,
                dateText = dateFmt.format(usedDate),
            )
        }
    }

    private data class DrainEvaluation(
        val rateMa: Int? = null,
        val pctPerHrFormatted: String? = null,
        val status: AppDrainRateStatus,
        val tier: AppDrainTier,
        val measuredWindowMs: Long = 0L,
        val deviceAvgMa: Int? = null,
        val deltaVsDevicePct: Int? = null,
    )

    private fun evaluateDrainRate(
        isStandbyBucket: Boolean,
        activeUsage: AppUsageDrain?,
        sevenDaySummary: AppUsageDrain?,
        scope: UsagePeriodScope,
        foregroundMs: Long,
        measuredFgMs: Long,
        screenOffMs: Long,
        sevenDayScreenOffMs: Long,
        designCapacityMah: Int?,
        deviceAvgMaRaw: Double?,
    ): DrainEvaluation {
        val deviceAvgMa = deviceAvgMaRaw?.roundToInt()?.takeIf { it > 0 }

        if (activeUsage?.isOutlier == true) {
            return DrainEvaluation(
                status = AppDrainRateStatus.OUTLIER,
                tier = AppDrainTier.UNAVAILABLE,
                measuredWindowMs = measuredFgMs,
                deviceAvgMa = deviceAvgMa,
            )
        }

        if (isStandbyBucket) {
            val activeStandbyMah = activeUsage?.measuredMah ?: 0.0
            val (targetMah, targetOffMs, isFallback) = when {
                screenOffMs >= MIN_RATE_WINDOW_MS && activeStandbyMah > 0.0 ->
                    Triple(activeStandbyMah, screenOffMs, false)
                scope == UsagePeriodScope.SELECTED_DAY &&
                    sevenDayScreenOffMs >= MIN_RATE_WINDOW_MS &&
                    (sevenDaySummary?.measuredMah ?: 0.0) > 0.0 ->
                    Triple(sevenDaySummary!!.measuredMah, sevenDayScreenOffMs, true)
                else -> return DrainEvaluation(
                    status = AppDrainRateStatus.CALIBRATING,
                    tier = AppDrainTier.UNAVAILABLE,
                    measuredWindowMs = screenOffMs,
                    deviceAvgMa = deviceAvgMa,
                )
            }
            val rateMa = targetMah / (targetOffMs / 3_600_000.0)
            val roundedMa = rateMa.roundToInt()
            val (tier, deltaPct) = classifyTier(roundedMa, deviceAvgMa)
            return DrainEvaluation(
                rateMa = roundedMa,
                pctPerHrFormatted = formatPctPerHr(rateMa, designCapacityMah),
                status = if (isFallback) AppDrainRateStatus.SEVEN_DAY_FALLBACK else AppDrainRateStatus.STANDBY_MEASURED,
                tier = tier,
                measuredWindowMs = targetOffMs,
                deviceAvgMa = deviceAvgMa,
                deltaVsDevicePct = deltaPct,
            )
        }

        val hasActiveRate = activeUsage != null &&
            !activeUsage.isOutlier &&
            measuredFgMs >= MIN_RATE_WINDOW_MS &&
            activeUsage.measuredMah > 0.0

        val has7dFallback = scope == UsagePeriodScope.SELECTED_DAY &&
            sevenDaySummary != null &&
            !sevenDaySummary.isOutlier &&
            sevenDaySummary.measuredForegroundMs >= MIN_RATE_WINDOW_MS &&
            sevenDaySummary.measuredMah > 0.0

        val (targetMah, targetMs, status) = when {
            hasActiveRate -> Triple(activeUsage!!.measuredMah, measuredFgMs, AppDrainRateStatus.MEASURED)
            has7dFallback -> Triple(sevenDaySummary!!.measuredMah, sevenDaySummary.measuredForegroundMs, AppDrainRateStatus.SEVEN_DAY_FALLBACK)
            foregroundMs > 0L && measuredFgMs == 0L -> return DrainEvaluation(
                status = AppDrainRateStatus.CHARGER_ONLY,
                tier = AppDrainTier.UNAVAILABLE,
                measuredWindowMs = 0L,
                deviceAvgMa = deviceAvgMa,
            )
            else -> return DrainEvaluation(
                status = AppDrainRateStatus.CALIBRATING,
                tier = AppDrainTier.UNAVAILABLE,
                measuredWindowMs = measuredFgMs,
                deviceAvgMa = deviceAvgMa,
            )
        }

        val rateMa = targetMah / (targetMs / 3_600_000.0)
        if (rateMa > MAX_VALID_RATE_MA) {
            return DrainEvaluation(
                status = AppDrainRateStatus.OUTLIER,
                tier = AppDrainTier.UNAVAILABLE,
                measuredWindowMs = targetMs,
                deviceAvgMa = deviceAvgMa,
            )
        }
        val roundedMa = rateMa.roundToInt()
        val (tier, deltaPct) = classifyTier(roundedMa, deviceAvgMa)
        return DrainEvaluation(
            rateMa = roundedMa,
            pctPerHrFormatted = formatPctPerHr(rateMa, designCapacityMah),
            status = status,
            tier = tier,
            measuredWindowMs = targetMs,
            deviceAvgMa = deviceAvgMa,
            deltaVsDevicePct = deltaPct,
        )
    }

    private fun formatPctPerHr(
        rateMa: Double,
        designCapacityMah: Int?,
    ): String? {
        val cap = designCapacityMah?.takeIf { it > 0 } ?: return null
        return String.format(Locale.US, "%.1f", (rateMa / cap.toDouble()) * 100.0)
    }

    private fun classifyTier(rateMa: Int, deviceAvgMa: Int?): Pair<AppDrainTier, Int?> {
        if (deviceAvgMa == null || deviceAvgMa <= 0) return AppDrainTier.TYPICAL to null
        val deltaPct = (((rateMa - deviceAvgMa).toDouble() / deviceAvgMa.toDouble()) * 100.0).roundToInt()
        val tier = when {
            deltaPct <= -15 -> AppDrainTier.LIGHT
            deltaPct >= 20 -> AppDrainTier.HEAVY
            else -> AppDrainTier.TYPICAL
        }
        return tier to deltaPct
    }

    private data class ChartRenderData(
        val bars: kotlinx.collections.immutable.ImmutableList<DailyBarEntry>,
        val yAxisLabels: kotlinx.collections.immutable.ImmutableList<String>,
        val heroValue: String,
        val subtitleValue: String,
    )

    private fun buildChartData(
        days: List<com.cellsense.core.model.DailyAppUsageDetail>,
        selectedIdx: Int,
        scope: UsagePeriodScope,
        chartMetric: AppDetailChartMetric,
        today: LocalDate,
        languageTag: String,
        dateFmt: DateTimeFormatter,
    ): ChartRenderData {
        val locale = Locale.forLanguageTag(languageTag)
        if (days.isEmpty()) {
            return ChartRenderData(
                bars = persistentListOf(),
                yAxisLabels = persistentListOf(),
                heroValue = "0 m",
                subtitleValue = "0 m",
            )
        }

        return when (chartMetric) {
            AppDetailChartMetric.SCREEN_TIME -> {
                val values = days.map { it.appUsage?.foregroundMs ?: 0L }
                val maxMs = values.maxOrNull()?.takeIf { it > 0L } ?: 0L
                val bars = days.mapIndexed { i, day ->
                    val date = LocalDate.ofEpochDay(day.epochDay)
                    val shortLabel = date.dayOfWeek.getDisplayName(TextStyle.NARROW, locale)
                    val dayLabel = if (date == today) {
                        if (languageTag == "id") "Hari ini" else "Today"
                    } else {
                        dateFmt.format(date)
                    }
                    val ms = values[i]
                    DailyBarEntry(
                        shortLabel = shortLabel,
                        dayLabel = dayLabel,
                        valueText = TelemetryFormatters.formatUsageDurationMillis(ms),
                        fraction = if (maxMs > 0L && ms > 0L) (ms.toFloat() / maxMs.toFloat()).coerceIn(0.03f, 1f) else 0f,
                    )
                }.toImmutableList()
                val yLabels = if (maxMs > 0L) {
                    persistentListOf(
                        TelemetryFormatters.formatDurationCompact(maxMs),
                        TelemetryFormatters.formatDurationCompact(maxMs / 2L),
                        "0",
                    )
                } else {
                    persistentListOf()
                }
                val activeDays = values.filter { it > 0L }
                val avgMs = if (activeDays.isNotEmpty()) activeDays.sum() / activeDays.size else 0L
                val hero = if (scope == UsagePeriodScope.SEVEN_DAYS) {
                    TelemetryFormatters.formatUsageDurationMillis(avgMs)
                } else {
                    bars.getOrNull(selectedIdx)?.valueText ?: "0 m"
                }
                ChartRenderData(
                    bars = bars,
                    yAxisLabels = yLabels,
                    heroValue = hero,
                    subtitleValue = TelemetryFormatters.formatUsageDurationMillis(avgMs),
                )
            }
            AppDetailChartMetric.BATTERY_DRAIN -> {
                val mahValues = days.map { detail ->
                    val app = detail.appUsage
                    when {
                        app == null -> 0.0
                        app.isOutlier -> app.measuredMah
                        else -> maxOf(app.estimatedMah, app.measuredMah)
                    }
                }
                val maxMah = mahValues.maxOrNull()?.takeIf { it > 0.0 } ?: 0.0
                val bars = days.mapIndexed { i, day ->
                    val date = LocalDate.ofEpochDay(day.epochDay)
                    val shortLabel = date.dayOfWeek.getDisplayName(TextStyle.NARROW, locale)
                    val dayLabel = if (date == today) {
                        if (languageTag == "id") "Hari ini" else "Today"
                    } else {
                        dateFmt.format(date)
                    }
                    val mah = mahValues[i]
                    val rounded = mah.roundToInt()
                    val isEst = day.appUsage?.isEstimated == true && rounded > 0
                    val valueStr = if (rounded > 0) {
                        val cap = TelemetryFormatters.formatCapacityMah(rounded)
                        if (isEst) "≈ $cap" else cap
                    } else {
                        "0 mAh"
                    }
                    DailyBarEntry(
                        shortLabel = shortLabel,
                        dayLabel = dayLabel,
                        valueText = valueStr,
                        fraction = if (maxMah > 0.0 && mah > 0.0) (mah.toFloat() / maxMah.toFloat()).coerceIn(0.03f, 1f) else 0f,
                    )
                }.toImmutableList()
                val yLabels = if (maxMah >= 1.0) {
                    persistentListOf(
                        "${maxMah.roundToInt()} mAh",
                        "${(maxMah / 2.0).roundToInt()} mAh",
                        "0",
                    )
                } else {
                    persistentListOf()
                }
                val total7dMah = mahValues.sum().roundToInt()
                val hero = if (scope == UsagePeriodScope.SEVEN_DAYS) {
                    TelemetryFormatters.formatCapacityMah(total7dMah)
                } else {
                    bars.getOrNull(selectedIdx)?.valueText ?: "0 mAh"
                }
                ChartRenderData(
                    bars = bars,
                    yAxisLabels = yLabels,
                    heroValue = hero,
                    subtitleValue = TelemetryFormatters.formatCapacityMah(total7dMah),
                )
            }
        }
    }

    companion object {
        const val MIN_RATE_WINDOW_MS = 5 * 60_000L
        private const val MAX_VALID_RATE_MA = com.cellsense.core.model.UsageAttributionLimits.OUTLIER_MAX_SCREEN_ON_MA
    }
}
