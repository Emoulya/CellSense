package com.cellsense.core.data.di

import com.cellsense.core.data.repository.DefaultSessionRepository
import com.cellsense.core.data.repository.DefaultSettingsRepository
import com.cellsense.core.data.repository.DefaultUsageRepository
import com.cellsense.core.data.repository.OfflineFirstBatteryRepository
import com.cellsense.core.domain.repository.BatteryTelemetryRepository
import com.cellsense.core.domain.repository.SessionRepository
import com.cellsense.core.domain.repository.SettingsRepository
import com.cellsense.core.domain.repository.UsageRepository
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class DataModule {

    @Binds
    @Singleton
    abstract fun bindBatteryTelemetryRepository(
        impl: OfflineFirstBatteryRepository,
    ): BatteryTelemetryRepository

    @Binds
    @Singleton
    abstract fun bindSessionRepository(
        impl: DefaultSessionRepository,
    ): SessionRepository

    @Binds
    @Singleton
    abstract fun bindUsageRepository(
        impl: DefaultUsageRepository,
    ): UsageRepository

    @Binds
    @Singleton
    abstract fun bindSettingsRepository(
        impl: DefaultSettingsRepository,
    ): SettingsRepository
}
