package com.cellsense.core.data.repository

import com.cellsense.core.common.di.IoDispatcher
import com.cellsense.core.datastore.PreferencesDataSource
import com.cellsense.core.domain.repository.SettingsRepository
import com.cellsense.core.domain.repository.TelemetryMonitorController
import com.cellsense.core.model.AppLanguage
import com.cellsense.core.model.CurrentPolarityMode
import com.cellsense.core.model.CurrentScaleMode
import com.cellsense.core.model.TemperatureUnit
import com.cellsense.core.model.ThemePreference
import com.cellsense.core.model.UserPreferences
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class DefaultSettingsRepository @Inject constructor(
    private val preferencesDataSource: PreferencesDataSource,
    private val monitorController: TelemetryMonitorController,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) : SettingsRepository {

    override val userPreferences: Flow<UserPreferences> = preferencesDataSource.userPreferences
    override val hasRequestedNotificationPermission: Flow<Boolean> =
        preferencesDataSource.hasRequestedNotificationPermission
    override val hasDismissedBatteryOptimizationAlert: Flow<Boolean> =
        preferencesDataSource.hasDismissedBatteryOptimizationAlert

    override suspend fun markNotificationPermissionRequested() = withContext(ioDispatcher) {
        preferencesDataSource.markNotificationPermissionRequested()
    }

    override suspend fun setBatteryOptimizationAlertDismissed(dismissed: Boolean) = withContext(ioDispatcher) {
        preferencesDataSource.setBatteryOptimizationAlertDismissed(dismissed)
    }

    override suspend fun setLanguage(language: AppLanguage) = withContext(ioDispatcher) {
        preferencesDataSource.setLanguage(language)
    }

    override suspend fun setTemperatureUnit(unit: TemperatureUnit) = withContext(ioDispatcher) {
        preferencesDataSource.setTemperatureUnit(unit)
    }

    override suspend fun setTheme(theme: ThemePreference) = withContext(ioDispatcher) {
        preferencesDataSource.setTheme(theme)
    }

    override suspend fun setBackgroundMonitorEnabled(enabled: Boolean) = withContext(ioDispatcher) {
        preferencesDataSource.setBackgroundMonitorEnabled(enabled)
        if (enabled) {
            preferencesDataSource.setBatteryOptimizationAlertDismissed(false)
        }
        monitorController.syncMonitoringPreference(enabled)
    }

    override suspend fun setDesignCapacityOverride(mah: Int?) = withContext(ioDispatcher) {
        preferencesDataSource.setDesignCapacityOverride(mah)
    }

    override suspend fun setDualCellMultiplier(multiplier: Int) = withContext(ioDispatcher) {
        preferencesDataSource.setDualCellMultiplier(multiplier)
    }

    override suspend fun setCurrentScaleMode(mode: CurrentScaleMode) = withContext(ioDispatcher) {
        preferencesDataSource.setCurrentScaleMode(mode)
    }

    override suspend fun setCurrentPolarityMode(mode: CurrentPolarityMode) = withContext(ioDispatcher) {
        preferencesDataSource.setCurrentPolarityMode(mode)
    }
}
