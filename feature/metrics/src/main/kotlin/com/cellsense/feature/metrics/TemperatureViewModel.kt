package com.cellsense.feature.metrics

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cellsense.core.common.di.DefaultDispatcher
import com.cellsense.core.designsystem.components.ChartPoint
import com.cellsense.core.domain.repository.BatteryTelemetryRepository
import com.cellsense.core.domain.usecase.ObserveLiveBatteryUseCase
import com.cellsense.core.domain.usecase.ObserveMetricWindowUseCase
import com.cellsense.core.domain.usecase.ObserveUserPreferencesUseCase
import com.cellsense.core.model.TemperatureUnit
import com.cellsense.core.model.ThermalCondition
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

@Immutable
data class TemperatureUiState(
    val tempCelsius: Float = 25f,
    val preferredUnit: TemperatureUnit = TemperatureUnit.CELSIUS,
    val condition: ThermalCondition = ThermalCondition.GOOD,
    val technology: String = "Li-poly",
    val selectedRange: TimeRange = TimeRange.TEN_MIN,
    val points: ImmutableList<ChartPoint> = persistentListOf(),
    val yMinC: Float = 30f,
    val yMaxC: Float = 36f,
    val avgCelsius: Float = 25f,
    val minCelsius: Float = 25f,
    val maxCelsius: Float = 25f,
)

@HiltViewModel
class TemperatureViewModel @Inject constructor(
    observeLiveBattery: ObserveLiveBatteryUseCase,
    observeUserPreferences: ObserveUserPreferencesUseCase,
    private val observeMetricWindow: ObserveMetricWindowUseCase,
    private val telemetryRepository: BatteryTelemetryRepository,
    @DefaultDispatcher private val defaultDispatcher: CoroutineDispatcher,
) : ViewModel() {

    val uiState: StateFlow<TemperatureUiState> field = MutableStateFlow(TemperatureUiState())
    private val selectedRange = MutableStateFlow(TimeRange.TEN_MIN)

    init {
        val samplesFlow = selectedRange.flatMapLatest { range ->
            observeMetricWindow(range)
        }

        combine(
            observeLiveBattery(),
            observeUserPreferences(),
            samplesFlow,
            selectedRange,
        ) { snapshot, prefs, samples, range ->
            val currentC = snapshot.temperatureCelsius
            val points = MetricChartBuilder.buildWindowSeries(
                samples = samples,
                nowMs = snapshot.timestampMs,
                range = range,
                fallbackValue = currentC,
                valueSelector = { it.temperatureCelsius },
            )
            val (yMin, yMax) = MetricChartBuilder.computeBounds(
                points = points,
                minSpan = 2f,
                clampMinZero = false,
                stepSize = 1f,
            )

            val stats = if (samples.isNotEmpty()) {
                telemetryRepository.computeStatistics(samples) { it.temperatureCelsius.toDouble() }
            } else {
                null
            }

            TemperatureUiState(
                tempCelsius = currentC,
                preferredUnit = prefs.temperatureUnit,
                condition = snapshot.healthCondition,
                technology = snapshot.technology,
                selectedRange = range,
                points = points,
                yMinC = yMin,
                yMaxC = yMax,
                avgCelsius = stats?.average?.toFloat() ?: currentC,
                minCelsius = stats?.minimum?.toFloat() ?: currentC,
                maxCelsius = stats?.maximum?.toFloat() ?: currentC,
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
