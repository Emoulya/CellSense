package com.cellsense.feature.sessions

import com.cellsense.core.domain.repository.BatteryTelemetryRepository
import com.cellsense.core.domain.repository.SessionRepository
import com.cellsense.core.domain.repository.SettingsRepository
import com.cellsense.core.domain.usecase.ObserveDischargeDetailUseCase
import com.cellsense.core.model.BatteryHealthTier
import com.cellsense.core.model.ChargeStatus
import com.cellsense.core.model.DischargeSession
import com.cellsense.core.model.HealthMeasurement
import com.cellsense.core.model.HealthSummary
import com.cellsense.core.model.TelemetrySample
import com.cellsense.core.model.ThermalCondition
import com.cellsense.core.model.UserPreferences
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SessionsViewModelTest {

    @Test
    fun `DischargeViewModel splits Screen On vs Off drain rates and builds series`() = runTest {
        val testDispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(testDispatcher)
        try {
            val session = DischargeSession(
                id = 7L,
                startTimeMs = 1_700_000_000_000L,
                endTimeMs = 1_700_007_800_000L, // 2h 10m
                startLevelPct = 75,
                endLevelPct = 61,
                usedMah = 640.0,
                avgTempC = 34.4,
                maxTempC = 36.2,
                screenOnDurationMs = 84 * 60_000L,
                screenOnUsedMah = 548.0,
                screenOnDropPct = 12,
                screenOffDurationMs = 46 * 60_000L,
                screenOffUsedMah = 92.0,
                screenOffDropPct = 2,
                isOngoing = false,
            )
            val samples = listOf(
                TelemetrySample(1L, session.startTimeMs, 75, 4050, -350_000L, -1400, 340, ChargeStatus.DISCHARGING, true),
                TelemetrySample(2L, session.endTimeMs, 61, 3910, -280_000L, -1100, 352, ChargeStatus.DISCHARGING, false),
            )
            val sessionRepo = mockk<SessionRepository> {
                every { observeDischargeSession(7L) } returns flowOf(session)
            }
            val telemetryRepo = mockk<BatteryTelemetryRepository> {
                every { observeSamplesBetween(session.startTimeMs, session.endTimeMs) } returns flowOf(samples)
            }
            val settingsRepo = mockk<SettingsRepository> {
                every { userPreferences } returns flowOf(UserPreferences())
            }

            val viewModel = DischargeViewModel(
                sessionId = 7L,
                observeDischargeDetail = ObserveDischargeDetailUseCase(sessionRepo, telemetryRepo),
                settingsRepository = settingsRepo,
                defaultDispatcher = testDispatcher,
            )

            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
            testScheduler.advanceUntilIdle()
            val state = viewModel.uiState.value
            assertTrue(state.hasSession)
            assertEquals(14, state.droppedPct)
            assertEquals(640, state.usedMah)
            assertEquals(12, state.screenOnDropPct)
            assertEquals(2, state.screenOffDropPct)
            assertEquals(2, state.levelPoints.size)
            assertEquals(2, state.tempPoints.size)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun `HealthViewModel maps Coulomb capacity summary and trend curve`() = runTest {
        val testDispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(testDispatcher)
        try {
            val trend = listOf(
                HealthMeasurement(1L, 1L, 1_700_000_000_000L, 4_600, 5_000, 92, 100, 45, 180),
                HealthMeasurement(2L, 2L, 1_700_600_000_000L, 4_550, 5_000, 91, 100, 50, 184),
            )
            val sessionRepo = mockk<SessionRepository> {
                every { observeHealthSummary() } returns flowOf(
                    HealthSummary(
                        estimatedCapacityMah = 4_550,
                        designCapacityMah = 5_000,
                        healthPercent = 91,
                        tier = BatteryHealthTier.GOOD,
                        chargeCycles = 184,
                        measuredAtPct = 100,
                        lastMeasuredTimeMs = 1_700_600_000_000L,
                        validSessionCount = 6,
                        reportedCondition = ThermalCondition.GOOD,
                        historyTrend = trend,
                    ),
                )
            }
            val settingsRepo = mockk<SettingsRepository> {
                every { userPreferences } returns flowOf(UserPreferences())
            }

            val viewModel = HealthViewModel(
                sessionRepository = sessionRepo,
                settingsRepository = settingsRepo,
                defaultDispatcher = testDispatcher,
            )

            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
            testScheduler.advanceUntilIdle()
            val state = viewModel.uiState.value
            assertEquals(91, state.healthPercent)
            assertEquals(BatteryHealthTier.GOOD, state.tier)
            assertEquals(4_550, state.estimatedCapacityMah)
            assertEquals(6, state.validSessionCount)
            assertEquals(2, state.trendPoints.size)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun `HealthViewModel exposes null healthPercent and calibration CTA when design capacity is unknown`() = runTest {
        val testDispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(testDispatcher)
        try {
            val sessionRepo = mockk<SessionRepository> {
                every { observeHealthSummary() } returns flowOf(
                    HealthSummary(
                        estimatedCapacityMah = null,
                        designCapacityMah = null,
                        healthPercent = null,
                        tier = BatteryHealthTier.CALIBRATING,
                        chargeCycles = 0,
                        measuredAtPct = 50,
                        lastMeasuredTimeMs = null,
                        validSessionCount = 0,
                        reportedCondition = ThermalCondition.GOOD,
                        historyTrend = emptyList(),
                    ),
                )
            }
            val settingsRepo = mockk<SettingsRepository> {
                every { userPreferences } returns flowOf(UserPreferences())
            }

            val viewModel = HealthViewModel(
                sessionRepository = sessionRepo,
                settingsRepository = settingsRepo,
                defaultDispatcher = testDispatcher,
            )

            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
            testScheduler.advanceUntilIdle()
            val state = viewModel.uiState.value
            assertNull(state.healthPercent)
            assertNull(state.designCapacityMah)
            assertEquals(BatteryHealthTier.CALIBRATING, state.tier)
            assertTrue(state.needsDesignCapacitySetup)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun `HealthViewModel excludes zero-percent health rows when design capacity is unknown`() = runTest {
        val testDispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(testDispatcher)
        try {
            val sessionRepo = mockk<SessionRepository> {
                every { observeHealthSummary() } returns flowOf(
                    HealthSummary(
                        estimatedCapacityMah = 4_550,
                        designCapacityMah = null,
                        healthPercent = null,
                        tier = BatteryHealthTier.CALIBRATING,
                        chargeCycles = 12,
                        measuredAtPct = 100,
                        lastMeasuredTimeMs = 1_700_600_000_000L,
                        validSessionCount = 2,
                        reportedCondition = ThermalCondition.GOOD,
                        historyTrend = listOf(
                            HealthMeasurement(1L, 1L, 1_700_000_000_000L, 4_500, 0, 0, 100, 70, 10),
                            HealthMeasurement(2L, 2L, 1_700_600_000_000L, 4_550, 0, 0, 100, 75, 12),
                        ),
                    ),
                )
            }
            val settingsRepo = mockk<SettingsRepository> {
                every { userPreferences } returns flowOf(UserPreferences())
            }

            val viewModel = HealthViewModel(
                sessionRepository = sessionRepo,
                settingsRepository = settingsRepo,
                defaultDispatcher = testDispatcher,
            )

            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
            testScheduler.advanceUntilIdle()
            val state = viewModel.uiState.value
            assertEquals(0, state.trendPoints.size)
            assertTrue(state.needsDesignCapacitySetup)
        } finally {
            Dispatchers.resetMain()
        }
    }
}
