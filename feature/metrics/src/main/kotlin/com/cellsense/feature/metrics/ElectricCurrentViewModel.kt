package com.cellsense.feature.metrics

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cellsense.core.common.di.DefaultDispatcher
import com.cellsense.core.designsystem.components.ChartPoint
import com.cellsense.core.domain.usecase.ObserveLiveBatteryUseCase
import com.cellsense.core.domain.usecase.ObserveMetricWindowUseCase
import com.cellsense.core.model.BatterySnapshot
import com.cellsense.core.model.ChargeStatus
import com.cellsense.core.model.CurrentDirectionMode
import com.cellsense.core.model.TelemetrySample
import com.cellsense.core.model.TimeRange
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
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
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.roundToInt

@Immutable
data class ElectricCurrentUiState(
    val mode: CurrentDirectionMode = CurrentDirectionMode.DISCHARGING,
    val selectedRange: TimeRange = TimeRange.TEN_MIN,
    val currentMa: Int = 0,
    val powerWatts: Float = 0f,
    val voltageMv: Int = 0,
    val points: ImmutableList<ChartPoint> = persistentListOf(),
    val yMaxMa: Float = 2000f,
    val avgMa: Int = 0,
    val minMa: Int = 0,
    val maxMa: Int = 0,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel(assistedFactory = ElectricCurrentViewModel.Factory::class)
class ElectricCurrentViewModel @AssistedInject constructor(
    @Assisted initialMode: CurrentDirectionMode,
    observeLiveBattery: ObserveLiveBatteryUseCase,
    private val observeMetricWindow: ObserveMetricWindowUseCase,
    @DefaultDispatcher private val defaultDispatcher: CoroutineDispatcher,
) : ViewModel() {

    @AssistedFactory
    interface Factory {
        fun create(initialMode: CurrentDirectionMode): ElectricCurrentViewModel
    }

    private val selectedMode = MutableStateFlow(initialMode)
    private val selectedRange = MutableStateFlow(TimeRange.TEN_MIN)

    private val initialState: ElectricCurrentUiState = observeLiveBattery.currentOrNull()?.let { snap ->
        buildState(
            snapshot = snap,
            samples = observeMetricWindow.recentRingSamples(TimeRange.TEN_MIN),
            mode = initialMode,
            range = TimeRange.TEN_MIN,
        )
    } ?: ElectricCurrentUiState(mode = initialMode)

    val uiState: StateFlow<ElectricCurrentUiState> = combine(
        observeLiveBattery(),
        selectedRange.flatMapLatest { range -> observeMetricWindow(range) },
        selectedMode,
        selectedRange,
    ) { snapshot, samples, mode, range ->
        buildState(snapshot = snapshot, samples = samples, mode = mode, range = range)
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
        mode: CurrentDirectionMode,
        range: TimeRange,
    ): ElectricCurrentUiState {
        val modeSamples = samples.filter { s ->
            when (mode) {
                CurrentDirectionMode.CHARGING -> s.status == ChargeStatus.CHARGING || s.status == ChargeStatus.FULL || s.currentUa > 0L
                CurrentDirectionMode.DISCHARGING -> s.status == ChargeStatus.DISCHARGING || s.currentUa < 0L
            }
        }

        val fallbackAbsMa = if ((mode == CurrentDirectionMode.CHARGING && snapshot.isActivelyCharging) ||
            (mode == CurrentDirectionMode.DISCHARGING && !snapshot.isActivelyCharging)
        ) {
            abs(snapshot.currentMa).toFloat()
        } else {
            modeSamples.lastOrNull()?.let { abs(it.currentMa).toFloat() } ?: 0f
        }

        val points = MetricChartBuilder.buildWindowSeries(
            samples = modeSamples,
            nowMs = snapshot.timestampMs,
            range = range,
            fallbackValue = fallbackAbsMa,
            valueSelector = { abs(it.currentMa).toFloat() },
        )

        val rawMax = maxOf(points.maxOfOrNull { it.yValue } ?: 0f, fallbackAbsMa)
        val yCeiling = (ceil(rawMax / 500f) * 500f).coerceAtLeast(
            if (mode == CurrentDirectionMode.CHARGING) 3000f else 2000f,
        )

        val stats = MetricChartBuilder.computeStatistics(modeSamples) { abs(it.currentMa).toDouble() }
        val displayMa = if (mode == CurrentDirectionMode.CHARGING) {
            abs(fallbackAbsMa.roundToInt())
        } else {
            -abs(fallbackAbsMa.roundToInt())
        }

        return ElectricCurrentUiState(
            mode = mode,
            selectedRange = range,
            currentMa = displayMa,
            powerWatts = abs(snapshot.powerWatts),
            voltageMv = snapshot.voltageMv,
            points = points,
            yMaxMa = yCeiling,
            avgMa = stats?.average?.roundToInt() ?: abs(displayMa),
            minMa = stats?.minimum?.roundToInt() ?: abs(displayMa),
            maxMa = stats?.maximum?.roundToInt() ?: abs(displayMa),
        )
    }

    fun selectMode(mode: CurrentDirectionMode) {
        selectedMode.value = mode
    }

    fun selectRange(range: TimeRange) {
        selectedRange.value = range
    }
}
