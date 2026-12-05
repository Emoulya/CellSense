package com.cellsense.feature.settings

import app.cash.turbine.test
import com.cellsense.core.domain.repository.SessionRepository
import com.cellsense.core.domain.repository.SettingsRepository
import com.cellsense.core.domain.usecase.ClearChargeHistoryUseCase
import com.cellsense.core.domain.usecase.ObserveChargeHistoryCountUseCase
import com.cellsense.core.domain.usecase.ObserveUserPreferencesUseCase
import com.cellsense.core.model.AppLanguage
import com.cellsense.core.model.CurrentPolarityMode
import com.cellsense.core.model.CurrentScaleMode
import com.cellsense.core.model.DeviceCalibration
import com.cellsense.core.model.TemperatureUnit
import com.cellsense.core.model.ThemePreference
import com.cellsense.core.model.UserPreferences
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SettingsViewModelTest {

    @Test
    fun `SettingsViewModel persists preference calibration changes and clears charge history`() = runTest {
        val testDispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(testDispatcher)
        try {
            val prefsFlow = MutableStateFlow(UserPreferences())
            val sessionCountFlow = MutableStateFlow(4)
            val repo = mockk<SettingsRepository> {
                every { userPreferences } returns prefsFlow
                coEvery { setLanguage(any()) } answers {
                    prefsFlow.value = prefsFlow.value.copy(language = firstArg())
                }
                coEvery { setTemperatureUnit(any()) } answers {
                    prefsFlow.value = prefsFlow.value.copy(temperatureUnit = firstArg())
                }
                coEvery { setTheme(any()) } answers {
                    prefsFlow.value = prefsFlow.value.copy(theme = firstArg())
                }
                coEvery { setBackgroundMonitorEnabled(any()) } answers {
                    prefsFlow.value = prefsFlow.value.copy(isBackgroundMonitorEnabled = firstArg())
                }
                coEvery { setDesignCapacityOverride(any()) } answers {
                    val cal: DeviceCalibration = prefsFlow.value.calibration
                    prefsFlow.value = prefsFlow.value.copy(calibration = cal.copy(designCapacityOverrideMah = firstArg()))
                }
                coEvery { setDualCellMultiplier(any()) } answers {
                    val cal: DeviceCalibration = prefsFlow.value.calibration
                    prefsFlow.value = prefsFlow.value.copy(calibration = cal.copy(dualCellMultiplier = firstArg()))
                }
                coEvery { setCurrentScaleMode(any()) } answers {
                    val cal: DeviceCalibration = prefsFlow.value.calibration
                    prefsFlow.value = prefsFlow.value.copy(calibration = cal.copy(currentScaleMode = firstArg()))
                }
                coEvery { setCurrentPolarityMode(any()) } answers {
                    val cal: DeviceCalibration = prefsFlow.value.calibration
                    prefsFlow.value = prefsFlow.value.copy(calibration = cal.copy(currentPolarityMode = firstArg()))
                }
            }
            val sessionRepo = mockk<SessionRepository> {
                every { observeChargingSessionCount() } returns sessionCountFlow
                coEvery { clearChargeHistory() } answers {
                    sessionCountFlow.value = 0
                }
            }

            val viewModel = SettingsViewModel(
                observeUserPreferences = ObserveUserPreferencesUseCase(repo),
                observeChargeHistoryCount = ObserveChargeHistoryCountUseCase(sessionRepo),
                clearChargeHistoryUseCase = ClearChargeHistoryUseCase(sessionRepo),
                settingsRepository = repo,
                defaultDispatcher = testDispatcher,
            )

            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
            testScheduler.advanceUntilIdle()
            assertEquals(AppLanguage.ENGLISH, viewModel.uiState.value.preferences.language)
            assertEquals(4, viewModel.uiState.value.chargeSessionCount)

            viewModel.selectLanguage(AppLanguage.INDONESIAN)
            viewModel.selectTemperatureUnit(TemperatureUnit.FAHRENHEIT)
            viewModel.selectTheme(ThemePreference.DARK)
            viewModel.toggleBackgroundMonitor(false)
            viewModel.setDesignCapacityOverride(4_500)
            viewModel.selectDualCellMultiplier(2)
            viewModel.selectCurrentScaleMode(CurrentScaleMode.MILLIAMPS)
            viewModel.selectCurrentPolarityMode(CurrentPolarityMode.INVERTED)
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
            testScheduler.advanceUntilIdle()

            val updated = viewModel.uiState.value.preferences
            assertEquals(AppLanguage.INDONESIAN, updated.language)
            assertEquals(TemperatureUnit.FAHRENHEIT, updated.temperatureUnit)
            assertEquals(ThemePreference.DARK, updated.theme)
            assertEquals(false, updated.isBackgroundMonitorEnabled)
            assertEquals(4_500, updated.calibration.designCapacityOverrideMah)
            assertEquals(2, updated.calibration.dualCellMultiplier)
            assertEquals(CurrentScaleMode.MILLIAMPS, updated.calibration.currentScaleMode)
            assertEquals(CurrentPolarityMode.INVERTED, updated.calibration.currentPolarityMode)

            viewModel.uiEvent.test {
                viewModel.clearChargeHistory()
                backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
            testScheduler.advanceUntilIdle()
                assertEquals(SettingsEvent.ChargeHistoryCleared, awaitItem())
                cancelAndIgnoreRemainingEvents()
            }
            assertEquals(0, viewModel.uiState.value.chargeSessionCount)

            coVerify { repo.setLanguage(AppLanguage.INDONESIAN) }
            coVerify { repo.setDesignCapacityOverride(4_500) }
            coVerify { sessionRepo.clearChargeHistory() }
        } finally {
            Dispatchers.resetMain()
        }
    }
}
