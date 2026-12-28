package com.cellsense.core.domain.repository

import com.cellsense.core.model.BatterySnapshot

enum class WidgetRefreshReason {
    TELEMETRY_TICK,
    POWER_STATE_CHANGED,
    SCREEN_ON,
    PREFERENCES_CHANGED,
    SESSION_CLOSED,
    MANUAL_ACTION,
}

interface WidgetRefresher {
    suspend fun refreshAll(reason: WidgetRefreshReason)

    suspend fun onTelemetrySnapshot(
        snapshot: BatterySnapshot,
        force: Boolean = false,
    )

    object NoOp : WidgetRefresher {
        override suspend fun refreshAll(reason: WidgetRefreshReason) = Unit
        override suspend fun onTelemetrySnapshot(snapshot: BatterySnapshot, force: Boolean) = Unit
    }
}
