package com.cellsense.feature.home

import app.cash.turbine.test
import com.cellsense.core.domain.repository.BatteryTelemetryRepository
import com.cellsense.core.domain.repository.SessionRepository
import com.cellsense.core.domain.repository.SettingsRepository
import com.cellsense.core.domain.repository.TelemetryMonitorController
import com.cellsense.core.model.BatteryHealthTier
import com.cellsense.core.model.BatterySnapshot
import com.cellsense.core.model.ChargeStatus
import com.cellsense.core.model.CurrentDirectionMode
import com.cellsense.core.model.DischargeSession
import com.cellsense.core.model.HealthSummary
import com.cellsense.core.model.PluggedType
import com.cellsense.core.model.ThermalCondition
import com.cellsense.core.model.TimeRange
import com.cellsense.core.model.UserPreferences
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModelTest {

    @Test
    fun `uiState reflects live charging telemetry and emits metric navigation events`() = runTest {
        val testDispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(testDispatcher)
        try {

        val liveFlow = MutableStateFlow(
            BatterySnapshot(
                timestampMs = 100_000L,
                levelPercent = 72,
                voltageMv = 4_180,
                rawCurrentUa = 2_350_000L,
                normalizedCurrentUa = 2_350_000L,
                powerMw = 9_823,
                tempDeciC = 346,
                chargeCounterUah = 3_276_000L,
                energyCounterNwh = 0L,
                status = ChargeStatus.CHARGING,
                pluggedType = PluggedType.AC,
                healthCondition = ThermalCondition.GOOD,
                technology = "Li-poly",
                hardwareCycleCount = 184,
                systemChargeTimeRemainingMs = 35 * 60_000L,
                isScreenOn = true,
            ),
        )

        val telemetryRepo = mockk<BatteryTelemetryRepository> {
            every { liveSnapshot } returns liveFlow
            every { currentSnapshot } returns null
            every { getRecentRingSamples(any()) } returns emptyList()
            every { observeSamples(TimeRange.SIX_HOURS) } returns flowOf(emptyList())
        }
        val sessionRepo = mockk<SessionRepository> {
            every { observeLatestChargingSession() } returns flowOf(null)
            every { observeLatestDischargeSession() } returns flowOf(null)
            every { observeRecentCompletedDischarges() } returns flowOf(emptyList())
            every { observeHealthSummary() } returns flowOf(
                HealthSummary(
                    estimatedCapacityMah = 4_550,
                    designCapacityMah = 5_000,
                    healthPercent = 91,
                    tier = BatteryHealthTier.GOOD,
                    chargeCycles = 184,
                    measuredAtPct = 100,
                    lastMeasuredTimeMs = 90_000L,
                    validSessionCount = 4,
                    reportedCondition = ThermalCondition.GOOD,
                    historyTrend = emptyList(),
                ),
            )
        }
        val settingsRepo = mockk<SettingsRepository> {
            every { userPreferences } returns flowOf(UserPreferences())
            every { hasDismissedBatteryOptimizationAlert } returns flowOf(false)
        }
        val monitorController = mockk<TelemetryMonitorController>(relaxed = true) {
            every { isIgnoringBatteryOptimizations() } returns true
        }

        val viewModel = HomeViewModel(
            telemetryRepository = telemetryRepo,
            settingsRepository = settingsRepo,
            sessionRepository = sessionRepo,
            monitorController = monitorController,
            defaultDispatcher = testDispatcher,
        )

        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
        testScheduler.advanceUntilIdle()
        val state = viewModel.uiState.value
        assertEquals(72, state.levelPercent)
        assertTrue(state.isCharging)
        assertEquals(4_180, state.voltageMv)
        assertEquals(2_350, state.currentMa)
        assertEquals(91, state.healthPercent)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun `uiState flags needsDesignCapacitySetup when design capacity is unknown`() = runTest {
        val testDispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(testDispatcher)
        try {
            val liveFlow = MutableStateFlow(
                BatterySnapshot(
                    timestampMs = 100_000L,
                    levelPercent = 65,
                    voltageMv = 3_950,
                    rawCurrentUa = -500_000L,
                    normalizedCurrentUa = -500_000L,
                    powerMw = -1_975,
                    tempDeciC = 320,
                    chargeCounterUah = 2_800_000L,
                    energyCounterNwh = 0L,
                    status = ChargeStatus.DISCHARGING,
                    pluggedType = PluggedType.NONE,
                    healthCondition = ThermalCondition.GOOD,
                    technology = "Li-poly",
                    hardwareCycleCount = null,
                    systemChargeTimeRemainingMs = null,
                    isScreenOn = true,
                ),
            )
            val telemetryRepo = mockk<BatteryTelemetryRepository> {
                every { liveSnapshot } returns liveFlow
                every { currentSnapshot } returns null
                every { getRecentRingSamples(any()) } returns emptyList()
                every { observeSamples(TimeRange.SIX_HOURS) } returns flowOf(emptyList())
            }
            val sessionRepo = mockk<SessionRepository> {
                every { observeLatestChargingSession() } returns flowOf(null)
                every { observeLatestDischargeSession() } returns flowOf(null)
                every { observeRecentCompletedDischarges() } returns flowOf(emptyList())
                every { observeHealthSummary() } returns flowOf(
                    HealthSummary(
                        estimatedCapacityMah = 4_300,
                        designCapacityMah = null,
                        healthPercent = null,
                        tier = BatteryHealthTier.CALIBRATING,
                        chargeCycles = 0,
                        measuredAtPct = 65,
                        lastMeasuredTimeMs = null,
                        validSessionCount = 0,
                        reportedCondition = ThermalCondition.GOOD,
                        historyTrend = emptyList(),
                    ),
                )
            }
            val settingsRepo = mockk<SettingsRepository> {
                every { userPreferences } returns flowOf(UserPreferences())
                every { hasDismissedBatteryOptimizationAlert } returns flowOf(false)
            }
            val monitorController = mockk<TelemetryMonitorController>(relaxed = true) {
                every { isIgnoringBatteryOptimizations() } returns true
            }

            val viewModel = HomeViewModel(
                telemetryRepository = telemetryRepo,
                settingsRepository = settingsRepo,
                sessionRepository = sessionRepo,
                monitorController = monitorController,
                defaultDispatcher = testDispatcher,
            )

            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
            testScheduler.advanceUntilIdle()
            val state = viewModel.uiState.value
            assertNull(state.healthPercent)
            assertNull(state.designCapMah)
            assertEquals(BatteryHealthTier.CALIBRATING, state.healthTier)
            assertTrue(state.needsDesignCapacitySetup)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun `battery optimization alert reacts to monitor state, dismiss action, and resume refresh`() = runTest {
        val testDispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(testDispatcher)
        try {
            val prefsFlow = MutableStateFlow(UserPreferences(isBackgroundMonitorEnabled = true))
            val dismissedFlow = MutableStateFlow(false)
            var ignoringBatteryOpt = false

            val snapshot = BatterySnapshot(
                timestampMs = 100_000L,
                levelPercent = 65,
                voltageMv = 3_950,
                rawCurrentUa = -500_000L,
                normalizedCurrentUa = -500_000L,
                powerMw = -1_975,
                tempDeciC = 320,
                chargeCounterUah = 2_800_000L,
                energyCounterNwh = 0L,
                status = ChargeStatus.DISCHARGING,
                pluggedType = PluggedType.NONE,
                healthCondition = ThermalCondition.GOOD,
                technology = "Li-poly",
                hardwareCycleCount = null,
                systemChargeTimeRemainingMs = null,
                isScreenOn = true,
            )
            val telemetryRepo = mockk<BatteryTelemetryRepository> {
                every { liveSnapshot } returns MutableStateFlow(snapshot)
                every { currentSnapshot } returns null
                every { getRecentRingSamples(any()) } returns emptyList()
                every { observeSamples(TimeRange.SIX_HOURS) } returns flowOf(emptyList())
            }
            val sessionRepo = mockk<SessionRepository> {
                every { observeLatestChargingSession() } returns flowOf(null)
                every { observeLatestDischargeSession() } returns flowOf(null)
                every { observeRecentCompletedDischarges() } returns flowOf(emptyList())
                every { observeHealthSummary() } returns flowOf(
                    HealthSummary(
                        estimatedCapacityMah = 4_500,
                        designCapacityMah = 5_000,
                        healthPercent = 90,
                        tier = BatteryHealthTier.GOOD,
                        chargeCycles = 12,
                        measuredAtPct = 65,
                        lastMeasuredTimeMs = 90_000L,
                        validSessionCount = 2,
                        reportedCondition = ThermalCondition.GOOD,
                        historyTrend = emptyList(),
                    ),
                )
            }
            val settingsRepo = mockk<SettingsRepository> {
                every { userPreferences } returns prefsFlow
                every { hasDismissedBatteryOptimizationAlert } returns dismissedFlow
                coEvery { setBatteryOptimizationAlertDismissed(any()) } answers {
                    dismissedFlow.value = firstArg()
                }
            }
            val monitorController = mockk<TelemetryMonitorController>(relaxed = true) {
                every { isIgnoringBatteryOptimizations() } answers { ignoringBatteryOpt }
            }

            val viewModel = HomeViewModel(
                telemetryRepository = telemetryRepo,
                settingsRepository = settingsRepo,
                sessionRepository = sessionRepo,
                monitorController = monitorController,
                defaultDispatcher = testDispatcher,
            )

            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
            testScheduler.advanceUntilIdle()
            assertTrue(viewModel.uiState.value.showBatteryOptimizationAlert)
            assertFalse(viewModel.uiState.value.isIgnoringBatteryOptimizations)

            // Disabling background monitoring hides alert
            prefsFlow.value = UserPreferences(isBackgroundMonitorEnabled = false)
            testScheduler.advanceUntilIdle()
            assertFalse(viewModel.uiState.value.showBatteryOptimizationAlert)

            // Re-enabling shows alert again, then dismissing hides it
            prefsFlow.value = UserPreferences(isBackgroundMonitorEnabled = true)
            testScheduler.advanceUntilIdle()
            assertTrue(viewModel.uiState.value.showBatteryOptimizationAlert)

            viewModel.dismissBatteryOptimizationAlert()
            testScheduler.advanceUntilIdle()
            assertFalse(viewModel.uiState.value.showBatteryOptimizationAlert)

            // When OS restriction is lifted on resume, dismiss flag resets
            ignoringBatteryOpt = true
            viewModel.refreshBatteryOptimizationStatus()
            testScheduler.advanceUntilIdle()
            assertTrue(viewModel.uiState.value.isIgnoringBatteryOptimizations)
            assertFalse(viewModel.uiState.value.showBatteryOptimizationAlert)
            coVerify { settingsRepo.setBatteryOptimizationAlertDismissed(false) }
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun `inactive session uses stored endLevelPct for levelDelta instead of current battery level`() = runTest {
        val testDispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(testDispatcher)
        try {
            val snapshot = BatterySnapshot(
                timestampMs = 10_000_000L,
                levelPercent = 25,
                voltageMv = 3_750,
                rawCurrentUa = -400_000L,
                normalizedCurrentUa = -400_000L,
                powerMw = -1_500,
                tempDeciC = 320,
                chargeCounterUah = 1_250_000L,
                energyCounterNwh = 0L,
                status = ChargeStatus.DISCHARGING,
                pluggedType = PluggedType.NONE,
                healthCondition = ThermalCondition.GOOD,
                technology = "Li-poly",
                hardwareCycleCount = null,
                systemChargeTimeRemainingMs = null,
                isScreenOn = true,
            )
            val staleDischarge = DischargeSession(
                id = 5L,
                startTimeMs = 1_000_000L,
                endTimeMs = 2_000_000L,
                startLevelPct = 90,
                endLevelPct = 60,
                usedMah = 1_500.0,
                avgTempC = 33.0,
                maxTempC = 36.0,
                screenOnDurationMs = 600_000L,
                screenOnUsedMah = 1_000.0,
                screenOnDropPct = 20,
                screenOffDurationMs = 400_000L,
                screenOffUsedMah = 500.0,
                screenOffDropPct = 10,
                isOngoing = false,
            )
            val telemetryRepo = mockk<BatteryTelemetryRepository> {
                every { liveSnapshot } returns MutableStateFlow(snapshot)
                every { currentSnapshot } returns null
                every { getRecentRingSamples(any()) } returns emptyList()
                every { observeSamples(TimeRange.SIX_HOURS) } returns flowOf(emptyList())
            }
            val sessionRepo = mockk<SessionRepository> {
                every { observeLatestChargingSession() } returns flowOf(null)
                every { observeLatestDischargeSession() } returns flowOf(staleDischarge)
                every { observeRecentCompletedDischarges() } returns flowOf(emptyList())
                every { observeHealthSummary() } returns flowOf(
                    HealthSummary(
                        estimatedCapacityMah = 4_800,
                        designCapacityMah = 5_000,
                        healthPercent = 96,
                        tier = BatteryHealthTier.GOOD,
                        chargeCycles = 50,
                        measuredAtPct = 100,
                        lastMeasuredTimeMs = 1_000_000L,
                        validSessionCount = 5,
                        reportedCondition = ThermalCondition.GOOD,
                        historyTrend = emptyList(),
                    ),
                )
            }
            val settingsRepo = mockk<SettingsRepository> {
                every { userPreferences } returns flowOf(UserPreferences(isBackgroundMonitorEnabled = false))
                every { hasDismissedBatteryOptimizationAlert } returns flowOf(false)
            }
            val monitorController = mockk<TelemetryMonitorController>(relaxed = true) {
                every { isIgnoringBatteryOptimizations() } returns true
            }

            val viewModel = HomeViewModel(
                telemetryRepository = telemetryRepo,
                settingsRepository = settingsRepo,
                sessionRepository = sessionRepo,
                monitorController = monitorController,
                defaultDispatcher = testDispatcher,
            )

            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
            testScheduler.advanceUntilIdle()

            // Session dropped from 90% -> 60% (-30%), NOT 90% -> 25% (-65%)
            assertEquals(-30, viewModel.uiState.value.profileLevelDeltaPct)
            assertEquals(1_000_000L, viewModel.uiState.value.profileDurationMs)
        } finally {
            Dispatchers.resetMain()
        }
    }
}
