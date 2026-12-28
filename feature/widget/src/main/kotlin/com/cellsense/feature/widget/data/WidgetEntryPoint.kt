package com.cellsense.feature.widget.data

import com.cellsense.core.common.di.IoDispatcher
import com.cellsense.core.domain.repository.BatteryHardwareSource
import com.cellsense.core.domain.repository.BatteryTelemetryRepository
import com.cellsense.core.domain.repository.SessionRepository
import com.cellsense.core.domain.repository.SettingsRepository
import com.cellsense.core.domain.repository.UsageRepository
import com.cellsense.feature.widget.coordinator.WidgetUpdateCoordinator
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineDispatcher

@EntryPoint
@InstallIn(SingletonComponent::class)
interface CellSenseWidgetEntryPoint {
    fun telemetryRepository(): BatteryTelemetryRepository
    fun hardwareSource(): BatteryHardwareSource
    fun sessionRepository(): SessionRepository
    fun usageRepository(): UsageRepository
    fun settingsRepository(): SettingsRepository
    fun widgetPreferencesStore(): WidgetPreferencesStore
    fun widgetUpdateCoordinator(): WidgetUpdateCoordinator

    @IoDispatcher
    fun ioDispatcher(): CoroutineDispatcher
}
