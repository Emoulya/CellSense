package com.cellsense.feature.settings

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cellsense.core.common.di.DefaultDispatcher
import com.cellsense.core.domain.repository.SessionRepository
import com.cellsense.core.domain.repository.SettingsRepository
import com.cellsense.core.domain.repository.TelemetryMonitorController
import com.cellsense.core.domain.repository.UsageRepository
import com.cellsense.core.model.AppLanguage
import com.cellsense.core.model.CurrentPolarityMode
import com.cellsense.core.model.CurrentScaleMode
import com.cellsense.core.model.TemperatureUnit
import com.cellsense.core.model.ThemePreference
import com.cellsense.core.model.UserPreferences
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@Immutable
data class SettingsUiState(
    val preferences: UserPreferences = UserPreferences(),
    val chargeSessionCount: Int = 0,
    val hasUsagePermission: Boolean = false,
    val isIgnoringBatteryOptimizations: Boolean = true,
    val hasNotificationPermission: Boolean = true,
    val pendingClearedMessage: Boolean = false,
)

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val settingsRepository: SettingsRepository,
    private val sessionRepository: SessionRepository,
    private val usageRepository: UsageRepository,
    private val monitorController: TelemetryMonitorController,
    @DefaultDispatcher private val defaultDispatcher: CoroutineDispatcher,
) : ViewModel() {

    private val permissionStatus = MutableStateFlow(readPermissionStatus())
    private val pendingClearedMessage = MutableStateFlow(false)
    private var delayedRefreshJob: Job? = null

    val uiState: StateFlow<SettingsUiState> = combine(
        settingsRepository.userPreferences,
        sessionRepository.observeChargingSessionCount(),
        permissionStatus,
        pendingClearedMessage,
    ) { prefs, sessionCount, permissions, clearedPending ->
        SettingsUiState(
            preferences = prefs,
            chargeSessionCount = sessionCount,
            hasUsagePermission = permissions.usageGranted,
            isIgnoringBatteryOptimizations = permissions.ignoringBatteryOptimizations,
            hasNotificationPermission = permissions.notificationGranted,
            pendingClearedMessage = clearedPending,
        )
    }
        .flowOn(defaultDispatcher)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(stopTimeoutMillis = 5_000L),
            initialValue = SettingsUiState(
                hasUsagePermission = permissionStatus.value.usageGranted,
                isIgnoringBatteryOptimizations = permissionStatus.value.ignoringBatteryOptimizations,
                hasNotificationPermission = permissionStatus.value.notificationGranted,
            ),
        )

    fun refreshPermissions() {
        permissionStatus.value = readPermissionStatus()
        delayedRefreshJob?.cancel()
        delayedRefreshJob = viewModelScope.launch {
            delay(450L)
            permissionStatus.value = readPermissionStatus()
        }
    }

    private fun readPermissionStatus(): PermissionStatusSnapshot = PermissionStatusSnapshot(
        usageGranted = usageRepository.hasUsageAccessPermission(),
        ignoringBatteryOptimizations = monitorController.isIgnoringBatteryOptimizations(),
        notificationGranted = monitorController.hasNotificationPermission(),
    )

    private data class PermissionStatusSnapshot(
        val usageGranted: Boolean,
        val ignoringBatteryOptimizations: Boolean,
        val notificationGranted: Boolean,
    )

    fun selectLanguage(language: AppLanguage) {
        viewModelScope.launch { settingsRepository.setLanguage(language) }
    }

    fun selectTemperatureUnit(unit: TemperatureUnit) {
        viewModelScope.launch { settingsRepository.setTemperatureUnit(unit) }
    }

    fun selectTheme(theme: ThemePreference) {
        viewModelScope.launch { settingsRepository.setTheme(theme) }
    }

    fun toggleBackgroundMonitor(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setBackgroundMonitorEnabled(enabled) }
    }

    fun setDesignCapacityOverride(mah: Int?) {
        viewModelScope.launch { settingsRepository.setDesignCapacityOverride(mah) }
    }

    fun selectDualCellMultiplier(multiplier: Int) {
        viewModelScope.launch { settingsRepository.setDualCellMultiplier(multiplier) }
    }

    fun selectCurrentScaleMode(mode: CurrentScaleMode) {
        viewModelScope.launch { settingsRepository.setCurrentScaleMode(mode) }
    }

    fun selectCurrentPolarityMode(mode: CurrentPolarityMode) {
        viewModelScope.launch { settingsRepository.setCurrentPolarityMode(mode) }
    }

    fun clearChargeHistory() {
        viewModelScope.launch {
            sessionRepository.clearChargeHistory()
            pendingClearedMessage.value = true
        }
    }

    fun consumeClearedMessage() {
        pendingClearedMessage.value = false
    }
}
