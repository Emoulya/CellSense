package com.cellsense.feature.metrics

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cellsense.core.common.di.DefaultDispatcher
import com.cellsense.core.designsystem.components.ChartPoint
import com.cellsense.core.domain.usecase.ObserveLiveBatteryUseCase
import com.cellsense.core.domain.usecase.ObserveMetricWindowUseCase
import com.cellsense.core.model.BatterySnapshot
import com.cellsense.core.model.TelemetrySample
import com.cellsense.core.model.TimeRange
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject
import kotlin.math.abs
import kotlin.math.ceil

@Immutable
data class WattageUiState(
    val powerWatts: Float = 0f,
    val currentMa: Int = 0,
    val voltageMv: Int = 0,
    val isCharging: Boolean = false,
    val selectedRange: TimeRange = TimeRange.TEN_MIN,
    val points: ImmutableList<ChartPoint> = persistentListOf(),
    val yMaxWatts: Float = 10f,
    val avgWatts: Float = 0f,
    val minWatts: Float = 0f,
    val maxWatts: Float = 0f,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class WattageViewModel @Inject constructor(
    observeLiveBattery: ObserveLiveBatteryUseCase,
    private val observeMetricWindow: ObserveMetricWindowUseCase,
    @DefaultDispatcher private val defaultDispatcher: CoroutineDispatcher,
) : ViewModel() {

    private val selectedRange = MutableStateFlow(TimeRange.TEN_MIN)

    private val initialState: WattageUiState = observeLiveBattery.currentOrNull()?.let { snap ->
        buildState(
            snapshot = snap,
            samples = observeMetricWindow.recentRingSamples(TimeRange.TEN_MIN),
            range = TimeRange.TEN_MIN,
        )
    } ?: WattageUiState()

    val uiState: StateFlow<WattageUiState> = combine(
        observeLiveBattery(),
        selectedRange.flatMapLatest { range -> observeMetricWindow(range) },
        selectedRange,
    ) { snapshot, samples, range ->
        buildState(snapshot = snapshot, samples = samples, range = range)
    }
        .flowOn(defaultDispatcher)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(stopTimeoutMillis = 5_000L),
            initialValue = initialState,
        )

    private fun buildState(
        snapshot: BatterySnapshot,
        samples: List<TelemetrySample>,
        range: TimeRange,
    ): WattageUiState {
        val currentW = abs(snapshot.powerWatts)
        val chartPoints = MetricChartBuilder.buildWindowSeries(
            samples = samples,
            nowMs = snapshot.timestampMs,
            range = range,
            fallbackValue = currentW,
            valueSelector = { abs(it.powerWatts) },
        )
        val rawMax = maxOf(chartPoints.maxOfOrNull { it.yValue } ?: 0f, currentW)
        val yCeiling = (ceil(rawMax / 2f) * 2f).coerceAtLeast(10f)
        val stats = MetricChartBuilder.computeStatistics(samples) { abs(it.powerWatts).toDouble() }

        return WattageUiState(
            powerWatts = currentW,
            currentMa = snapshot.currentMa,
            voltageMv = snapshot.voltageMv,
            isCharging = snapshot.isActivelyCharging,
            selectedRange = range,
            points = chartPoints,
            yMaxWatts = yCeiling,
            avgWatts = stats?.average?.toFloat() ?: currentW,
            minWatts = stats?.minimum?.toFloat() ?: currentW,
            maxWatts = stats?.maximum?.toFloat() ?: currentW,
        )
    }

    fun selectRange(range: TimeRange) {
        selectedRange.value = range
    }
}
