package com.cellsense.feature.home

import androidx.compose.runtime.Immutable
import com.cellsense.core.designsystem.components.ChartPoint
import com.cellsense.core.model.BatteryHealthTier
import com.cellsense.core.model.ChargeStatus
import com.cellsense.core.model.CurrentDirectionMode
import com.cellsense.core.model.DrainTier
import com.cellsense.core.model.SpeedTier
import com.cellsense.core.model.TemperatureUnit
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf

@Immutable
data class HomeUiState(
    val isLoading: Boolean = true,
    val levelPercent: Int = 0,
    val status: ChargeStatus = ChargeStatus.UNKNOWN,
    val isCharging: Boolean = false,
    val isFull: Boolean = false,
    val temperatureUnit: TemperatureUnit = TemperatureUnit.CELSIUS,
    val temperatureCelsius: Float = 25f,
    val voltageMv: Int = 0,
    val currentMa: Int = 0,
    val powerWatts: Float = 0f,
    val chargeRatePctPerMin: Float = 0f,
    val drainRatePctPerHour: Float = 0f,
    val speedTier: SpeedTier = SpeedTier.NORMAL,
    val drainTier: DrainTier = DrainTier.STEADY,
    val timeToFullMs: Long? = null,
    val estimatedTotalLifeMs: Long? = null,
    val estimatedScreenOnLeftMs: Long? = null,
    val healthPercent: Int = 100,
    val healthTier: BatteryHealthTier = BatteryHealthTier.CALIBRATING,
    val estimatedCapMah: Int = 5000,
    val designCapMah: Int = 5000,
    val powerByLevelPoints: ImmutableList<ChartPoint> = persistentListOf(),
    val powerByLevelProjectedTail: ImmutableList<ChartPoint> = persistentListOf(),
    val powerByLevelMaxWatts: Float = 20f,
    val peakPowerWatts: Float = 0f,
    val peakPowerLevelPct: Int = 0,
    val avgPowerWatts: Float = 0f,
    val screenOnAvgPowerWatts: Float = 0f,
    val profilePowerPoints: ImmutableList<ChartPoint> = persistentListOf(),
    val profileTempPoints: ImmutableList<ChartPoint> = persistentListOf(),
    val profilePowerMaxWatts: Float = 20f,
    val profileTempMinC: Float = 25f,
    val profileTempMaxC: Float = 40f,
    val profilePeakTempC: Float = 25f,
    val profilePeakTempLevelPct: Int = 0,
    val profileStartTimeLabel: String = "--:--",
    val profileMidTimeLabel: String = "",
    val profileDurationMs: Long = 0L,
    val profileAvgWatts: Float = 0f,
    val profileLevelDeltaPct: Int = 0,
)

sealed interface HomeEvent {
    data object OpenTemperature : HomeEvent
    data object OpenVoltage : HomeEvent
    data class OpenCurrent(val mode: CurrentDirectionMode) : HomeEvent
    data object OpenWattage : HomeEvent
    data object OpenDischarge : HomeEvent
    data object OpenHealth : HomeEvent
}
