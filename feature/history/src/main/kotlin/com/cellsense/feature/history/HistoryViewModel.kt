package com.cellsense.feature.history

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cellsense.core.common.di.DefaultDispatcher
import com.cellsense.core.common.math.SessionEnergyCalculator
import com.cellsense.core.designsystem.components.ChargingBand
import com.cellsense.core.designsystem.components.ChartPoint
import com.cellsense.core.domain.repository.SettingsRepository
import com.cellsense.core.domain.usecase.HistoryFeed
import com.cellsense.core.domain.usecase.ObserveHistoryFeedUseCase
import com.cellsense.core.model.HistoryMetric
import com.cellsense.core.model.HistoryRange
import com.cellsense.core.model.TelemetrySample
import com.cellsense.core.model.TemperatureUnit
import com.cellsense.core.ui.format.TelemetryFormatters
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import javax.inject.Inject
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class HistoryViewModel @Inject constructor(
    observeHistoryFeed: ObserveHistoryFeedUseCase,
    settingsRepository: SettingsRepository,
    @DefaultDispatcher private val defaultDispatcher: CoroutineDispatcher,
) : ViewModel() {

    private val selectedRange = MutableStateFlow(HistoryRange.SEVEN_DAYS)
    private val selectedMetric = MutableStateFlow(HistoryMetric.LEVEL)
    private val selectedPointIndex = MutableStateFlow<Int?>(null)
    private val showAllSessions = MutableStateFlow(false)
    private val isVisibleFlow = MutableStateFlow(true)
    @Volatile
    private var lastFeed: HistoryFeed? = null

    fun setVisible(visible: Boolean) {
        isVisibleFlow.value = visible
    }

    private data class ComputedHistoryBase(
        val uiState: HistoryUiState,
        val samples: List<TelemetrySample>,
        val metric: HistoryMetric,
        val tempUnit: TemperatureUnit,
        val tooltipFormatter: DateTimeFormatter,
        val zone: ZoneId,
    )

    private val activeFeedFlow = combine(
        selectedRange,
        isVisibleFlow,
        ::Pair,
    ).flatMapLatest { (range, isVisible) ->
        if (isVisible) {
            observeHistoryFeed(range).onEach { lastFeed = it }
        } else {
            flow { lastFeed?.let { emit(it) } }
        }
    }

    private val baseStateFlow = combine(
        activeFeedFlow,
        selectedRange,
        selectedMetric,
        settingsRepository.userPreferences,
    ) { feed, range, metric, prefs ->
        buildBaseUiState(
            feed = feed,
            range = range,
            metric = metric,
            tempUnit = prefs.temperatureUnit,
            languageTag = prefs.language.tag,
        )
    }.flowOn(defaultDispatcher)

    val uiState: StateFlow<HistoryUiState> = combine(
        baseStateFlow,
        selectedPointIndex,
        showAllSessions,
    ) { base, requestedIndex, expandAllSessions ->
        val activeIndex = if (base.uiState.points.isEmpty()) {
            null
        } else {
            (requestedIndex ?: base.uiState.points.lastIndex).coerceIn(0, base.uiState.points.lastIndex)
        }
        val activeSample = activeIndex?.let { base.samples.getOrNull(it) }
        val tooltipTime = activeSample?.let {
            base.tooltipFormatter.format(Instant.ofEpochMilli(it.timestampMs).atZone(base.zone))
        }.orEmpty()
        val tooltipValue = activeSample?.let {
            formatMetricPointValue(it, base.metric, base.tempUnit)
        }.orEmpty()
        base.uiState.copy(
            selectedIndex = activeIndex,
            tooltipTimeLabel = tooltipTime,
            tooltipValueLabel = tooltipValue,
            showAllSessions = expandAllSessions,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(stopTimeoutMillis = 5_000L),
        initialValue = HistoryUiState(),
    )

    fun selectRange(range: HistoryRange) {
        selectedPointIndex.value = null
        showAllSessions.value = false
        selectedRange.value = range
    }

    fun selectMetric(metric: HistoryMetric) {
        selectedMetric.value = metric
    }

    fun selectPoint(index: Int) {
        selectedPointIndex.value = index
    }

    fun toggleShowAllSessions() {
        showAllSessions.value = !showAllSessions.value
    }

    fun focusSession(targetFraction: Float) {
        val points = uiState.value.points
        if (points.isEmpty()) return
        var bestIdx = points.lastIndex
        var bestDist = Float.MAX_VALUE
        points.forEachIndexed { idx, pt ->
            val d = abs(pt.xFraction - targetFraction)
            if (d < bestDist) {
                bestDist = d
                bestIdx = idx
            }
        }
        selectedPointIndex.value = bestIdx
    }

    private fun buildBaseUiState(
        feed: HistoryFeed,
        range: HistoryRange,
        metric: HistoryMetric,
        tempUnit: TemperatureUnit,
        languageTag: String,
    ): ComputedHistoryBase {
        val locale = Locale.forLanguageTag(languageTag)
        val zone = ZoneId.systemDefault()
        val nowMs = maxOf(
            System.currentTimeMillis(),
            feed.samples.maxOfOrNull { it.timestampMs } ?: 0L,
            feed.sessions.maxOfOrNull { it.endTimeMs } ?: 0L,
        )
        val windowMs = range.days * 86_400_000L
        val startMs = nowMs - windowMs
        val span = windowMs.toFloat().coerceAtLeast(1f)

        val dayFmt = DateTimeFormatter.ofPattern("EEE", locale)
        val dateAxisFmt = DateTimeFormatter.ofPattern("d MMM", locale)
        val tooltipFmt = DateTimeFormatter.ofPattern("EEE HH:mm", locale)
        val sessionDateFmt = DateTimeFormatter.ofPattern("EEE d MMM", locale)
        val sessionTimeFmt = DateTimeFormatter.ofPattern("HH:mm", locale)

        val sortedSamples = feed.samples
            .filter { it.timestampMs in startMs..nowMs }
            .sortedBy { it.timestampMs }

        val points = sortedSamples.map { sample ->
            val x = ((sample.timestampMs - startMs) / span).coerceIn(0f, 1f)
            val y = selectMetricValue(sample, metric)
            ChartPoint(xFraction = x, yValue = y)
        }.toImmutableList()

        val sessionsInRange = feed.sessions
            .filter { it.endTimeMs >= startMs && it.startTimeMs <= nowMs }

        val bands = sessionsInRange
            .sortedBy { it.startTimeMs }
            .map { session ->
                val s = ((session.startTimeMs - startMs) / span).coerceIn(0f, 1f)
                val e = ((session.endTimeMs - startMs) / span).coerceIn(s, 1f)
                ChargingBand(startFraction = s, endFraction = e)
            }
            .toImmutableList()

        val xAxisCount = if (range == HistoryRange.SEVEN_DAYS) 7 else 5
        val xLabels = (0 until xAxisCount).map { idx ->
            val frac = if (xAxisCount == 1) 1f else idx.toFloat() / (xAxisCount - 1)
            val ts = startMs + (frac * windowMs).toLong()
            val zdt = Instant.ofEpochMilli(ts).atZone(zone)
            if (range == HistoryRange.SEVEN_DAYS) dayFmt.format(zdt) else dateAxisFmt.format(zdt)
        }.toImmutableList()

        val (yMin, yMax, yLabels) = computeYAxis(metric, tempUnit, points)

        val sessionUis = sessionsInRange
            .sortedByDescending { it.startTimeMs }
            .map { s ->
                val midTs = ((s.startTimeMs + s.endTimeMs) / 2L).coerceIn(startMs, nowMs)
                val targetFrac = ((midTs - startMs) / span).coerceIn(0f, 1f)
                val startClock = sessionTimeFmt.format(Instant.ofEpochMilli(s.startTimeMs).atZone(zone))
                val endClock = sessionTimeFmt.format(Instant.ofEpochMilli(s.endTimeMs).atZone(zone))
                HistoryChargingSessionUi(
                    id = s.id,
                    dateLabel = sessionDateFmt.format(Instant.ofEpochMilli(s.startTimeMs).atZone(zone)),
                    startLevelPct = s.startLevelPct,
                    endLevelPct = s.endLevelPct,
                    durationMs = s.durationMs,
                    avgPowerWatts = s.avgPowerWatts.toFloat(),
                    targetFraction = targetFrac,
                    timeWindowLabel = "$startClock → $endClock",
                    chargedMah = SessionEnergyCalculator.chargedMah(
                        startChargeCounterUah = s.startChargeCounterUah,
                        endChargeCounterUah = s.endChargeCounterUah,
                        integratedMahFallback = s.integratedMah,
                    ).toInt(),
                    peakPowerWatts = s.peakPowerWatts.toFloat(),
                    maxTempC = s.maxTempC.toFloat(),
                )
            }
            .toImmutableList()

        val validPowers = sessionsInRange.map { it.avgPowerWatts }.filter { it > 0.05 }
        val avgPower = if (validPowers.isNotEmpty()) {
            validPowers.average().toFloat()
        } else {
            val nonZeroPower = sortedSamples.map { abs(it.powerWatts) }.filter { it > 0.2f }
            if (nonZeroPower.isNotEmpty()) nonZeroPower.average().toFloat() else 0f
        }

        val avgTemp = if (sortedSamples.isNotEmpty()) {
            sortedSamples.map { it.temperatureCelsius }.average().toFloat()
        } else {
            0f
        }

        return ComputedHistoryBase(
            uiState = HistoryUiState(
                range = range,
                metric = metric,
                tempUnit = tempUnit,
                points = points,
                chargingBands = bands,
                xLabels = xLabels,
                yLabels = yLabels.toImmutableList(),
                yMin = yMin,
                yMax = yMax,
                chargeCount = sessionUis.size,
                avgPowerWatts = avgPower,
                avgTempCelsius = avgTemp,
                sessions = sessionUis,
            ),
            samples = sortedSamples,
            metric = metric,
            tempUnit = tempUnit,
            tooltipFormatter = tooltipFmt,
            zone = zone,
        )
    }

    private fun selectMetricValue(sample: TelemetrySample, metric: HistoryMetric): Float =
        when (metric) {
            HistoryMetric.LEVEL -> sample.levelPercent.toFloat()
            HistoryMetric.POWER -> abs(sample.powerWatts)
            HistoryMetric.TEMPERATURE -> sample.temperatureCelsius
        }

    private fun formatMetricPointValue(
        sample: TelemetrySample,
        metric: HistoryMetric,
        tempUnit: TemperatureUnit,
    ): String = when (metric) {
        HistoryMetric.LEVEL -> "${sample.levelPercent}%"
        HistoryMetric.POWER -> TelemetryFormatters.formatPowerWatts(abs(sample.powerWatts))
        HistoryMetric.TEMPERATURE -> TelemetryFormatters.formatTemperature(sample.temperatureCelsius, tempUnit)
    }

    private fun computeYAxis(
        metric: HistoryMetric,
        tempUnit: TemperatureUnit,
        points: List<ChartPoint>,
    ): Triple<Float, Float, List<String>> = when (metric) {
        HistoryMetric.LEVEL -> Triple(0f, 100f, listOf("100%", "50%", "0%"))
        HistoryMetric.POWER -> {
            val rawMax = points.maxOfOrNull { it.yValue } ?: 15f
            val ceiling = (ceil(rawMax / 5f) * 5f).coerceAtLeast(10f)
            val mid = ceiling / 2f
            Triple(
                0f,
                ceiling,
                listOf(
                    "${ceiling.toInt()} W",
                    "${mid.toInt()} W",
                    "0 W",
                ),
            )
        }
        HistoryMetric.TEMPERATURE -> {
            val rawMin = points.minOfOrNull { it.yValue } ?: 25f
            val rawMax = points.maxOfOrNull { it.yValue } ?: 40f
            val lower = floor(rawMin - 1f)
            var upper = ceil(rawMax + 1f)
            if (upper - lower < 6f) upper = lower + 6f
            val mid = (lower + upper) / 2f
            Triple(
                lower,
                upper,
                listOf(
                    TelemetryFormatters.formatTemperatureCompact(upper, tempUnit),
                    TelemetryFormatters.formatTemperatureCompact(mid, tempUnit),
                    TelemetryFormatters.formatTemperatureCompact(lower, tempUnit),
                ),
            )
        }
    }

    companion object {
        const val RECENT_SESSION_LIMIT = 5
    }
}
