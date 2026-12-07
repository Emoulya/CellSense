package com.cellsense.feature.metrics

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import com.cellsense.core.common.di.DefaultDispatcher
import com.cellsense.core.designsystem.components.ChartPoint
import com.cellsense.core.domain.repository.BatteryTelemetryRepository
import com.cellsense.core.domain.repository.SettingsRepository
import com.cellsense.core.model.BatterySnapshot
import com.cellsense.core.model.TelemetrySample
import com.cellsense.core.model.TemperatureUnit
import com.cellsense.core.model.ThermalCondition
import com.cellsense.core.model.TimeRange
import com.cellsense.core.model.UserPreferences
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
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
    telemetryRepository: BatteryTelemetryRepository,
    settingsRepository: SettingsRepository,
    @DefaultDispatcher defaultDispatcher: CoroutineDispatcher,
) : ViewModel() {

    private val selectedRange = MutableStateFlow(TimeRange.TEN_MIN)

    val uiState: StateFlow<TemperatureUiState> = MetricChartBuilder.createWindowStateFlow(
        viewModel = this,
        telemetryRepository = telemetryRepository,
        defaultDispatcher = defaultDispatcher,
        selectedRange = selectedRange,
        extraFlow = settingsRepository.userPreferences,
        initialExtra = UserPreferences(),
        emptyFallback = TemperatureUiState(),
        transform = ::buildState,
    )

    private fun buildState(
        snapshot: BatterySnapshot,
        samples: List<TelemetrySample>,
        range: TimeRange,
        prefs: UserPreferences,
    ): TemperatureUiState {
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
        val stats = MetricChartBuilder.computeStatistics(samples) { it.temperatureCelsius.toDouble() }

        return TemperatureUiState(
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

    fun selectRange(range: TimeRange) {
        selectedRange.value = range
    }
}
