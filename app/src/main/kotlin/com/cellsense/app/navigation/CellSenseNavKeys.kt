package com.cellsense.app.navigation

import androidx.navigation3.runtime.NavKey
import com.cellsense.core.model.CurrentDirectionMode
import kotlinx.serialization.Serializable

@Serializable
sealed interface CellSenseNavKey : NavKey

@Serializable
data object HomeRoute : CellSenseNavKey

@Serializable
data object HistoryRoute : CellSenseNavKey

@Serializable
data object UsageRoute : CellSenseNavKey

@Serializable
data object SettingsRoute : CellSenseNavKey

@Serializable
data object VoltageRoute : CellSenseNavKey

@Serializable
data class CurrentRoute(
    val initialMode: CurrentDirectionMode = CurrentDirectionMode.DISCHARGING,
) : CellSenseNavKey

@Serializable
data object WattageRoute : CellSenseNavKey

@Serializable
data object TemperatureRoute : CellSenseNavKey

@Serializable
data class DischargeRoute(
    val sessionId: Long? = null,
) : CellSenseNavKey

@Serializable
data object HealthRoute : CellSenseNavKey

@Serializable
data class AppUsageDetailRoute(
    val packageName: String,
    val initialEpochDay: Long? = null,
    val appLabelHint: String = "",
    val bucketKindName: String = "USER_APP",
) : CellSenseNavKey
