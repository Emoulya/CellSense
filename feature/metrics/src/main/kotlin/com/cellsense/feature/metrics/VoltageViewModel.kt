package com.cellsense.feature.metrics

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import com.cellsense.core.common.di.DefaultDispatcher
import com.cellsense.core.designsystem.components.ChartPoint
import com.cellsense.core.domain.repository.BatteryTelemetryRepository
import com.cellsense.core.model.BatterySnapshot
import com.cellsense.core.model.TelemetrySample
import com.cellsense.core.model.TimeRange
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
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
    telemetryRepository: BatteryTelemetryRepository,
    @DefaultDispatcher defaultDispatcher: CoroutineDispatcher,
) : ViewModel() {

    private val selectedRange = MutableStateFlow(TimeRange.TEN_MIN)

    val uiState: StateFlow<VoltageUiState> = MetricChartBuilder.createWindowStateFlow(
        viewModel = this,
        telemetryRepository = telemetryRepository,
        defaultDispatcher = defaultDispatcher,
        selectedRange = selectedRange,
        emptyFallback = VoltageUiState(),
        transform = ::buildState,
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
