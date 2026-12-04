package com.cellsense.feature.history

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cellsense.core.common.di.DefaultDispatcher
import com.cellsense.core.designsystem.components.ChargingBand
import com.cellsense.core.designsystem.components.ChartPoint
import com.cellsense.core.domain.usecase.HistoryFeed
import com.cellsense.core.domain.usecase.ObserveHistoryFeedUseCase
import com.cellsense.core.domain.usecase.ObserveUserPreferencesUseCase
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
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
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
    observeUserPreferences: ObserveUserPreferencesUseCase,
    @DefaultDispatcher private val defaultDispatcher: CoroutineDispatcher,
) : ViewModel() {

    val uiState: StateFlow<HistoryUiState> field = MutableStateFlow(HistoryUiState())

    private val selectedRange = MutableStateFlow(HistoryRange.SEVEN_DAYS)
    private val selectedMetric = MutableStateFlow(HistoryMetric.LEVEL)
    private val selectedPointIndex = MutableStateFlow<Int?>(null)

    init {
        val feedFlow = selectedRange.flatMapLatest { range ->
            observeHistoryFeed(range)
        }

        combine(
            feedFlow,
            selectedRange,
            selectedMetric,
            observeUserPreferences(),
            selectedPointIndex,
        ) { feed, range, metric, prefs, selectedIdx ->
            buildUiState(
                feed = feed,
                range = range,
                metric = metric,
                tempUnit = prefs.temperatureUnit,
                languageTag = prefs.language.tag,
                requestedIndex = selectedIdx,
            )
        }
            .flowOn(defaultDispatcher)
            .onEach { next -> uiState.value = next }
            .launchIn(viewModelScope)
    }

    fun selectRange(range: HistoryRange) {
        selectedPointIndex.value = null
        selectedRange.value = range
    }

    fun selectMetric(metric: HistoryMetric) {
        selectedMetric.value = metric
    }

    fun selectPoint(index: Int) {
        selectedPointIndex.value = index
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

    private fun buildUiState(
        feed: HistoryFeed,
        range: HistoryRange,
        metric: HistoryMetric,
        tempUnit: TemperatureUnit,
        languageTag: String,
        requestedIndex: Int?,
    ): HistoryUiState {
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

        val sortedSamples = feed.samples
            .filter { it.timestampMs in startMs..nowMs }
            .sortedBy { it.timestampMs }

        val points = sortedSamples.map { sample ->
            val x = ((sample.timestampMs - startMs) / span).coerceIn(0f, 1f)
            val y = selectMetricValue(sample, metric)
            ChartPoint(xFraction = x, yValue = y)
        }.toImmutableList()

        val pointMetas = sortedSamples.map { sample ->
            val instant = Instant.ofEpochMilli(sample.timestampMs).atZone(zone)
            val valStr = formatMetricPointValue(sample, metric, tempUnit)
            HistoryPointMeta(
                timeLabel = tooltipFmt.format(instant),
                valueLabel = valStr,
            )
        }.toImmutableList()

        val bands = feed.sessions
            .filter { it.endTimeMs >= startMs && it.startTimeMs <= nowMs }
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

        val activeIndex = if (points.isEmpty()) {
            null
        } else {
            (requestedIndex ?: points.lastIndex).coerceIn(0, points.lastIndex)
        }
        val activeMeta = activeIndex?.let { pointMetas.getOrNull(it) }

        val sessionUis = feed.sessions
            .sortedByDescending { it.startTimeMs }
            .map { s ->
                val startFrac = ((s.startTimeMs - startMs) / span).coerceIn(0f, 1f)
                HistoryChargingSessionUi(
                    id = s.id,
                    dateLabel = sessionDateFmt.format(Instant.ofEpochMilli(s.startTimeMs).atZone(zone)),
                    startLevelPct = s.startLevelPct,
                    endLevelPct = s.endLevelPct,
                    durationMs = s.durationMs,
                    avgPowerWatts = s.avgPowerWatts.toFloat(),
                    targetFraction = startFrac,
                )
            }
            .toImmutableList()

        val avgPower = if (feed.sessions.isNotEmpty()) {
            feed.sessions.map { it.avgPowerWatts }.average().toFloat()
        } else {
            val nonZeroPower = sortedSamples.map { abs(it.powerWatts) }.filter { it > 0.2f }
            if (nonZeroPower.isNotEmpty()) nonZeroPower.average().toFloat() else 0f
        }

        val avgTemp = if (sortedSamples.isNotEmpty()) {
            sortedSamples.map { it.temperatureCelsius }.average().toFloat()
        } else {
            0f
        }

        return HistoryUiState(
            range = range,
            metric = metric,
            tempUnit = tempUnit,
            points = points,
            pointMetas = pointMetas,
            chargingBands = bands,
            xLabels = xLabels,
            yLabels = yLabels.toImmutableList(),
            yMin = yMin,
            yMax = yMax,
            selectedIndex = activeIndex,
            tooltipTimeLabel = activeMeta?.timeLabel.orEmpty(),
            tooltipValueLabel = activeMeta?.valueLabel.orEmpty(),
            chargeCount = feed.sessions.size,
            avgPowerWatts = avgPower,
            avgTempCelsius = avgTemp,
            sessions = sessionUis,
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
}
