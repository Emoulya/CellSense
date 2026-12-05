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
import kotlin.math.roundToInt

@Immutable
data class VoltageUiState(
    val voltageMv: Int = 0,
    val isCharging: Boolean = false,
    val selectedRange: TimeRange = TimeRange.TEN_MIN,
    val points: ImmutableList<ChartPoint> = persistentListOf(),
    val yMinV: Float = 3.7f,
    val yMaxV: Float = 4.3f,
    val avgMv: Int = 0,
    val minMv: Int = 0,
    val maxMv: Int = 0,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class VoltageViewModel @Inject constructor(
    observeLiveBattery: ObserveLiveBatteryUseCase,
    private val observeMetricWindow: ObserveMetricWindowUseCase,
    @DefaultDispatcher private val defaultDispatcher: CoroutineDispatcher,
) : ViewModel() {

    private val selectedRange = MutableStateFlow(TimeRange.TEN_MIN)

    private val initialState: VoltageUiState = observeLiveBattery.currentOrNull()?.let { snap ->
        buildState(
            snapshot = snap,
            samples = observeMetricWindow.recentRingSamples(TimeRange.TEN_MIN),
            range = TimeRange.TEN_MIN,
        )
    } ?: VoltageUiState()

    val uiState: StateFlow<VoltageUiState> = combine(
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
    ): VoltageUiState {
        val currentV = snapshot.voltageMv / 1_000f
        val chartPoints = MetricChartBuilder.buildWindowSeries(
            samples = samples,
            nowMs = snapshot.timestampMs,
            range = range,
            fallbackValue = currentV,
            valueSelector = { it.voltageMv / 1_000f },
        )
        val (yMin, yMax) = MetricChartBuilder.computeBounds(
            points = chartPoints,
            minSpan = 0.25f,
            clampMinZero = false,
            stepSize = 0.05f,
        )
        val stats = MetricChartBuilder.computeStatistics(samples) { it.voltageMv.toDouble() }

        return VoltageUiState(
            voltageMv = snapshot.voltageMv,
            isCharging = snapshot.isActivelyCharging,
            selectedRange = range,
            points = chartPoints,
            yMinV = yMin,
            yMaxV = yMax,
            avgMv = stats?.average?.roundToInt() ?: snapshot.voltageMv,
            minMv = stats?.minimum?.roundToInt() ?: snapshot.voltageMv,
            maxMv = stats?.maximum?.roundToInt() ?: snapshot.voltageMv,
        )
    }

    fun selectRange(range: TimeRange) {
        selectedRange.value = range
    }
}
