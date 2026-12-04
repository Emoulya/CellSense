package com.cellsense.feature.metrics

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cellsense.core.common.di.DefaultDispatcher
import com.cellsense.core.designsystem.components.ChartPoint
import com.cellsense.core.domain.repository.BatteryTelemetryRepository
import com.cellsense.core.domain.usecase.ObserveLiveBatteryUseCase
import com.cellsense.core.domain.usecase.ObserveMetricWindowUseCase
import com.cellsense.core.model.TimeRange
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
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

@HiltViewModel
class VoltageViewModel @Inject constructor(
    observeLiveBattery: ObserveLiveBatteryUseCase,
    private val observeMetricWindow: ObserveMetricWindowUseCase,
    private val telemetryRepository: BatteryTelemetryRepository,
    @DefaultDispatcher private val defaultDispatcher: CoroutineDispatcher,
) : ViewModel() {

    val uiState: StateFlow<VoltageUiState> field = MutableStateFlow(VoltageUiState())
    private val selectedRange = MutableStateFlow(TimeRange.TEN_MIN)

    init {
        val samplesFlow = selectedRange.flatMapLatest { range ->
            observeMetricWindow(range)
        }

        combine(
            observeLiveBattery(),
            samplesFlow,
            selectedRange,
        ) { snapshot, samples, range ->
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
            val stats = if (samples.isNotEmpty()) {
                telemetryRepository.computeStatistics(samples) { it.voltageMv.toDouble() }
            } else {
                null
            }

            VoltageUiState(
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
            .flowOn(defaultDispatcher)
            .onEach { uiState.value = it }
            .launchIn(viewModelScope)
    }

    fun selectRange(range: TimeRange) {
        selectedRange.value = range
    }
}
