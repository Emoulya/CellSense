package com.cellsense.core.data.repository

import com.cellsense.core.common.di.IoDispatcher
import com.cellsense.core.datastore.PreferencesDataSource
import com.cellsense.core.domain.repository.SessionRepository
import com.cellsense.core.domain.repository.SettingsRepository
import com.cellsense.core.domain.repository.TelemetryMonitorController
import com.cellsense.core.domain.repository.WidgetRefreshReason
import com.cellsense.core.domain.repository.WidgetRefresher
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
class DefaultSettingsRepository internal constructor(
    private val preferencesDataSource: PreferencesDataSource,
    private val monitorController: TelemetryMonitorController,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
    private val widgetRefresher: WidgetRefresher = WidgetRefresher.NoOp,
    private val sessionRepository: SessionRepository? = null,
) : SettingsRepository {

    @Inject
    constructor(
        preferencesDataSource: PreferencesDataSource,
        monitorController: TelemetryMonitorController,
        widgetRefresher: WidgetRefresher,
        sessionRepository: SessionRepository,
        @IoDispatcher ioDispatcher: CoroutineDispatcher,
    ) : this(
        preferencesDataSource,
        monitorController,
        ioDispatcher,
        widgetRefresher,
        sessionRepository,
    )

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
        widgetRefresher.refreshAll(WidgetRefreshReason.PREFERENCES_CHANGED)
    }

    override suspend fun setTemperatureUnit(unit: TemperatureUnit) = withContext(ioDispatcher) {
        preferencesDataSource.setTemperatureUnit(unit)
        widgetRefresher.refreshAll(WidgetRefreshReason.PREFERENCES_CHANGED)
    }

    override suspend fun setTheme(theme: ThemePreference) = withContext(ioDispatcher) {
        preferencesDataSource.setTheme(theme)
        widgetRefresher.refreshAll(WidgetRefreshReason.PREFERENCES_CHANGED)
    }

    override suspend fun setBackgroundMonitorEnabled(enabled: Boolean) = withContext(ioDispatcher) {
        preferencesDataSource.setBackgroundMonitorEnabled(enabled)
        if (enabled) {
            preferencesDataSource.setBatteryOptimizationAlertDismissed(false)
        } else {
            sessionRepository?.closeOngoingSessions()
        }
        monitorController.syncMonitoringPreference(enabled)
        widgetRefresher.refreshAll(WidgetRefreshReason.PREFERENCES_CHANGED)
    }

    override suspend fun setDesignCapacityOverride(mah: Int?) = withContext(ioDispatcher) {
        preferencesDataSource.setDesignCapacityOverride(mah)
        widgetRefresher.refreshAll(WidgetRefreshReason.PREFERENCES_CHANGED)
    }

    override suspend fun setDualCellMultiplier(multiplier: Int) = withContext(ioDispatcher) {
        preferencesDataSource.setDualCellMultiplier(multiplier)
        widgetRefresher.refreshAll(WidgetRefreshReason.PREFERENCES_CHANGED)
    }

    override suspend fun setCurrentScaleMode(mode: CurrentScaleMode) = withContext(ioDispatcher) {
        preferencesDataSource.setCurrentScaleMode(mode)
        widgetRefresher.refreshAll(WidgetRefreshReason.PREFERENCES_CHANGED)
    }

    override suspend fun setCurrentPolarityMode(mode: CurrentPolarityMode) = withContext(ioDispatcher) {
        preferencesDataSource.setCurrentPolarityMode(mode)
        widgetRefresher.refreshAll(WidgetRefreshReason.PREFERENCES_CHANGED)
    }
}
