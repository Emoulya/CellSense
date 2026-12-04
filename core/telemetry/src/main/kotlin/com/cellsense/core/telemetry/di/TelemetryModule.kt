package com.cellsense.core.telemetry.di

import com.cellsense.core.domain.repository.BatteryHardwareSource
import com.cellsense.core.domain.repository.ForegroundAppSource
import com.cellsense.core.domain.repository.TelemetryMonitorController
import com.cellsense.core.telemetry.service.AndroidTelemetryMonitorController
import com.cellsense.core.telemetry.source.AndroidBatteryDataSource
import com.cellsense.core.telemetry.source.AndroidForegroundAppSource
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class TelemetryModule {

    @Binds
    @Singleton
    abstract fun bindBatteryHardwareSource(
        impl: AndroidBatteryDataSource,
    ): BatteryHardwareSource

    @Binds
    @Singleton
    abstract fun bindForegroundAppSource(
        impl: AndroidForegroundAppSource,
    ): ForegroundAppSource

    @Binds
    @Singleton
    abstract fun bindTelemetryMonitorController(
        impl: AndroidTelemetryMonitorController,
    ): TelemetryMonitorController
}
