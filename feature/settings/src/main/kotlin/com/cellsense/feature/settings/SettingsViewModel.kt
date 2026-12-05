package com.cellsense.feature.settings

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cellsense.core.common.di.DefaultDispatcher
import com.cellsense.core.domain.repository.SettingsRepository
import com.cellsense.core.domain.usecase.ClearChargeHistoryUseCase
import com.cellsense.core.domain.usecase.ObserveChargeHistoryCountUseCase
import com.cellsense.core.domain.usecase.ObserveUserPreferencesUseCase
import com.cellsense.core.model.AppLanguage
import com.cellsense.core.model.CurrentPolarityMode
import com.cellsense.core.model.CurrentScaleMode
import com.cellsense.core.model.TemperatureUnit
import com.cellsense.core.model.ThemePreference
import com.cellsense.core.model.UserPreferences
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import javax.inject.Inject

@Immutable
data class SettingsUiState(
    val preferences: UserPreferences = UserPreferences(),
    val chargeSessionCount: Int = 0,
    val versionName: String = "1.0.0",
)

sealed interface SettingsEvent {
    data object ChargeHistoryCleared : SettingsEvent
}

@HiltViewModel
class SettingsViewModel @Inject constructor(
    observeUserPreferences: ObserveUserPreferencesUseCase,
    observeChargeHistoryCount: ObserveChargeHistoryCountUseCase,
    private val clearChargeHistoryUseCase: ClearChargeHistoryUseCase,
    private val settingsRepository: SettingsRepository,
    @DefaultDispatcher private val defaultDispatcher: CoroutineDispatcher,
) : ViewModel() {

    val uiState: StateFlow<SettingsUiState> field = MutableStateFlow(SettingsUiState())

    val uiEvent: SharedFlow<SettingsEvent> field = MutableSharedFlow(
        replay = 0,
        extraBufferCapacity = 1,
    )

    init {
        combine(
            observeUserPreferences(),
            observeChargeHistoryCount(),
        ) { prefs, sessionCount ->
            SettingsUiState(
                preferences = prefs,
                chargeSessionCount = sessionCount,
                versionName = uiState.value.versionName,
            )
        }
            .flowOn(defaultDispatcher)
            .onEach { next -> uiState.value = next }
            .launchIn(viewModelScope)
    }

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
            clearChargeHistoryUseCase()
            uiEvent.tryEmit(SettingsEvent.ChargeHistoryCleared)
        }
    }
}
