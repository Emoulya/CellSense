package com.cellsense.feature.metrics

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cellsense.core.designsystem.components.ChartPoint
import com.cellsense.core.domain.repository.BatteryTelemetryRepository
import com.cellsense.core.model.BatterySnapshot
import com.cellsense.core.model.MetricStatistics
import com.cellsense.core.model.TelemetrySample
import com.cellsense.core.model.TimeRange
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlin.math.ceil
import kotlin.math.floor

internal object MetricChartBuilder {

    fun buildWindowSeries(
        samples: List<TelemetrySample>,
        nowMs: Long,
        range: TimeRange,
        fallbackValue: Float,
        valueSelector: (TelemetrySample) -> Float,
    ): ImmutableList<ChartPoint> {
        val windowStart = nowMs - range.durationMs
        val span = range.durationMs.toFloat().coerceAtLeast(1f)
        val filtered = samples
            .filter { it.timestampMs in windowStart..nowMs }
            .sortedBy { it.timestampMs }

        if (filtered.isEmpty()) {
            return persistentListOf(
                ChartPoint(0.96f, fallbackValue),
                ChartPoint(1.0f, fallbackValue),
            )
        }
        if (filtered.size == 1) {
            val pt = filtered.first()
            val x = ((pt.timestampMs - windowStart) / span).coerceIn(0f, 0.98f)
            val v = valueSelector(pt)
            return persistentListOf(
                ChartPoint(x, v),
                ChartPoint(1.0f, fallbackValue),
            )
        }
        return filtered.map { s ->
            ChartPoint(
                xFraction = ((s.timestampMs - windowStart) / span).coerceIn(0f, 1f),
                yValue = valueSelector(s),
            )
        }.toImmutableList()
    }

    fun computeBounds(
        points: List<ChartPoint>,
        minSpan: Float,
        clampMinZero: Boolean = false,
        stepSize: Float = 1f,
    ): Pair<Float, Float> {
        if (points.isEmpty()) return 0f to minSpan
        val rawMin = points.minOf { it.yValue }
        val rawMax = points.maxOf { it.yValue }
        val pad = ((rawMax - rawMin) * 0.15f).coerceAtLeast(minSpan * 0.25f)
        var lower = floor(((rawMin - pad) / stepSize)) * stepSize
        if (clampMinZero) lower = lower.coerceAtLeast(0f)
        var upper = ceil(((rawMax + pad) / stepSize)) * stepSize
        if (upper - lower < minSpan) {
            upper = lower + minSpan
        }
        return lower to upper
    }

    fun xAxisLabels(
        range: TimeRange,
        isTenMinNineStart: Boolean = false,
        indonesianHours: Boolean = false,
    ): ImmutableList<String> {
        val hSuffix = if (indonesianHours) "j" else "h"
        return when (range) {
            TimeRange.ONE_MIN -> persistentListOf("60s", "50s", "40s", "30s", "20s", "10s", "0s")
            TimeRange.TEN_MIN -> if (isTenMinNineStart) {
                persistentListOf("9m", "8m", "6m", "4m", "3m", "1m", "0m")
            } else {
                persistentListOf("10m", "8m", "6m", "5m", "3m", "1m", "0m")
            }
            TimeRange.ONE_HOUR -> persistentListOf("60m", "50m", "40m", "30m", "20m", "10m", "0m")
            TimeRange.SIX_HOURS -> persistentListOf(
                "6$hSuffix",
                "5$hSuffix",
                "4$hSuffix",
                "3$hSuffix",
                "2$hSuffix",
                "1$hSuffix",
                "0$hSuffix",
            )
        }
    }

    inline fun computeStatistics(
        samples: List<TelemetrySample>,
        valueSelector: (TelemetrySample) -> Double,
    ): MetricStatistics? {
        if (samples.isEmpty()) return null
        var sum = 0.0
        var minVal = Double.POSITIVE_INFINITY
        var maxVal = Double.NEGATIVE_INFINITY
        samples.forEach { sample ->
            val v = valueSelector(sample)
            sum += v
            if (v < minVal) minVal = v
            if (v > maxVal) maxVal = v
        }
        return MetricStatistics(
            average = sum / samples.size,
            minimum = minVal,
            maximum = maxVal,
            sampleCount = samples.size,
        )
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    fun <State> createWindowStateFlow(
        viewModel: ViewModel,
        telemetryRepository: BatteryTelemetryRepository,
        defaultDispatcher: CoroutineDispatcher,
        selectedRange: MutableStateFlow<TimeRange>,
        emptyFallback: State,
        transform: (BatterySnapshot, List<TelemetrySample>, TimeRange) -> State,
    ): StateFlow<State> = createWindowStateFlow(
        viewModel = viewModel,
        telemetryRepository = telemetryRepository,
        defaultDispatcher = defaultDispatcher,
        selectedRange = selectedRange,
        extraFlow = flowOf(Unit),
        initialExtra = Unit,
        emptyFallback = emptyFallback,
        transform = { snapshot, samples, range, _ -> transform(snapshot, samples, range) },
    )

    @OptIn(ExperimentalCoroutinesApi::class)
    fun <Extra, State> createWindowStateFlow(
        viewModel: ViewModel,
        telemetryRepository: BatteryTelemetryRepository,
        defaultDispatcher: CoroutineDispatcher,
        selectedRange: MutableStateFlow<TimeRange>,
        extraFlow: Flow<Extra>,
        initialExtra: Extra,
        emptyFallback: State,
        transform: (BatterySnapshot, List<TelemetrySample>, TimeRange, Extra) -> State,
    ): StateFlow<State> {
        val initial = telemetryRepository.currentSnapshot?.let { snap ->
            transform(
                snap,
                telemetryRepository.getRecentRingSamples(TimeRange.TEN_MIN),
                TimeRange.TEN_MIN,
                initialExtra,
            )
        } ?: emptyFallback

        return combine(
            telemetryRepository.liveSnapshot,
            selectedRange.flatMapLatest { range -> telemetryRepository.observeSamples(range) },
            selectedRange,
            extraFlow,
        ) { snapshot, samples, range, extra ->
            transform(snapshot, samples, range, extra)
        }
            .flowOn(defaultDispatcher)
            .stateIn(
                scope = viewModel.viewModelScope,
                started = SharingStarted.WhileSubscribed(stopTimeoutMillis = 5_000L),
                initialValue = initial,
            )
    }
}
