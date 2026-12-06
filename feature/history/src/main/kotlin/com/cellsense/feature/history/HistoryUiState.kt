package com.cellsense.feature.history

import androidx.compose.runtime.Immutable
import com.cellsense.core.designsystem.components.ChargingBand
import com.cellsense.core.designsystem.components.ChartPoint
import com.cellsense.core.model.HistoryMetric
import com.cellsense.core.model.HistoryRange
import com.cellsense.core.model.TemperatureUnit
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf

@Immutable
data class HistoryPointMeta(
    val timeLabel: String,
    val valueLabel: String,
)

@Immutable
data class HistoryChargingSessionUi(
    val id: Long,
    val dateLabel: String,
    val startLevelPct: Int,
    val endLevelPct: Int,
    val durationMs: Long,
    val avgPowerWatts: Float,
    val targetFraction: Float,
    val timeWindowLabel: String = "",
    val chargedMah: Int = 0,
    val peakPowerWatts: Float = 0f,
    val maxTempC: Float = 0f,
) {
    val chargeGainFraction: Float
        get() = ((endLevelPct - startLevelPct).coerceIn(4, 100)) / 100f
}

@Immutable
data class HistoryUiState(
    val range: HistoryRange = HistoryRange.SEVEN_DAYS,
    val metric: HistoryMetric = HistoryMetric.LEVEL,
    val tempUnit: TemperatureUnit = TemperatureUnit.CELSIUS,
    val points: ImmutableList<ChartPoint> = persistentListOf(),
    val pointMetas: ImmutableList<HistoryPointMeta> = persistentListOf(),
    val chargingBands: ImmutableList<ChargingBand> = persistentListOf(),
    val xLabels: ImmutableList<String> = persistentListOf(),
    val yLabels: ImmutableList<String> = persistentListOf(),
    val yMin: Float = 0f,
    val yMax: Float = 100f,
    val selectedIndex: Int? = null,
    val tooltipTimeLabel: String = "",
    val tooltipValueLabel: String = "",
    val chargeCount: Int = 0,
    val avgPowerWatts: Float = 0f,
    val avgTempCelsius: Float = 0f,
    val sessions: ImmutableList<HistoryChargingSessionUi> = persistentListOf(),
    val showAllSessions: Boolean = false,
)
