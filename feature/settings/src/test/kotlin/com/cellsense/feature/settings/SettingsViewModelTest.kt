package com.cellsense.feature.settings

import com.cellsense.core.domain.repository.SessionRepository
import com.cellsense.core.domain.repository.SettingsRepository
import com.cellsense.core.domain.repository.TelemetryMonitorController
import com.cellsense.core.domain.repository.UsageRepository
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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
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

            var usageGranted = false
            var batteryOptIgnored = false
            var notifGranted = false
            val usageRepo = mockk<UsageRepository> {
                every { hasUsageAccessPermission() } answers { usageGranted }
            }
            val monitorController = mockk<TelemetryMonitorController>(relaxed = true) {
                every { isIgnoringBatteryOptimizations() } answers { batteryOptIgnored }
                every { hasNotificationPermission() } answers { notifGranted }
            }

            val viewModel = SettingsViewModel(
                settingsRepository = repo,
                sessionRepository = sessionRepo,
                usageRepository = usageRepo,
                monitorController = monitorController,
                defaultDispatcher = testDispatcher,
            )

            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
            testScheduler.advanceUntilIdle()
            assertEquals(AppLanguage.ENGLISH, viewModel.uiState.value.preferences.language)
            assertEquals(4, viewModel.uiState.value.chargeSessionCount)
            assertFalse(viewModel.uiState.value.hasUsagePermission)
            assertFalse(viewModel.uiState.value.isIgnoringBatteryOptimizations)
            assertFalse(viewModel.uiState.value.hasNotificationPermission)

            usageGranted = true
            batteryOptIgnored = true
            notifGranted = true
            viewModel.refreshPermissions()
            viewModel.selectLanguage(AppLanguage.INDONESIAN)
            viewModel.selectTemperatureUnit(TemperatureUnit.FAHRENHEIT)
            viewModel.selectTheme(ThemePreference.DARK)
            viewModel.toggleBackgroundMonitor(false)
            viewModel.setDesignCapacityOverride(4_500)
            viewModel.selectDualCellMultiplier(2)
            viewModel.selectCurrentScaleMode(CurrentScaleMode.MILLIAMPS)
            viewModel.selectCurrentPolarityMode(CurrentPolarityMode.INVERTED)
            testScheduler.advanceUntilIdle()

            val updated = viewModel.uiState.value.preferences
            assertTrue(viewModel.uiState.value.hasUsagePermission)
            assertTrue(viewModel.uiState.value.isIgnoringBatteryOptimizations)
            assertTrue(viewModel.uiState.value.hasNotificationPermission)
            assertEquals(AppLanguage.INDONESIAN, updated.language)
            assertEquals(TemperatureUnit.FAHRENHEIT, updated.temperatureUnit)
            assertEquals(ThemePreference.DARK, updated.theme)
            assertEquals(false, updated.isBackgroundMonitorEnabled)
            assertEquals(4_500, updated.calibration.designCapacityOverrideMah)
            assertEquals(2, updated.calibration.dualCellMultiplier)
            assertEquals(CurrentScaleMode.MILLIAMPS, updated.calibration.currentScaleMode)
            assertEquals(CurrentPolarityMode.INVERTED, updated.calibration.currentPolarityMode)

            viewModel.clearChargeHistory()
            testScheduler.advanceUntilIdle()
            assertEquals(0, viewModel.uiState.value.chargeSessionCount)
            assertTrue(viewModel.uiState.value.pendingClearedMessage)
            viewModel.consumeClearedMessage()
            testScheduler.advanceUntilIdle()
            assertFalse(viewModel.uiState.value.pendingClearedMessage)

            coVerify { repo.setLanguage(AppLanguage.INDONESIAN) }
            coVerify { repo.setDesignCapacityOverride(4_500) }
            coVerify { sessionRepo.clearChargeHistory() }
        } finally {
            Dispatchers.resetMain()
        }
    }
}
