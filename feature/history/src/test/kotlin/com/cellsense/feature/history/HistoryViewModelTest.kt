package com.cellsense.feature.history

import com.cellsense.core.domain.repository.BatteryTelemetryRepository
import com.cellsense.core.domain.repository.SessionRepository
import com.cellsense.core.domain.repository.SettingsRepository
import com.cellsense.core.domain.usecase.ObserveHistoryFeedUseCase
import com.cellsense.core.model.ChargeStatus
import com.cellsense.core.model.ChargingSession
import com.cellsense.core.model.HistoryMetric
import com.cellsense.core.model.HistoryRange
import com.cellsense.core.model.PluggedType
import com.cellsense.core.model.TelemetrySample
import com.cellsense.core.model.TemperatureUnit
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
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class HistoryViewModelTest {

    @Test
    fun `HistoryViewModel builds charging bands, switches metrics, and updates tooltip selection`() = runTest {
        val testDispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(testDispatcher)
        try {
            val now = System.currentTimeMillis()
            val samples = listOf(
                TelemetrySample(1L, now - 3 * 86_400_000L, 45, 3900, 1_500_000L, 10_000, 340, ChargeStatus.CHARGING, true),
                TelemetrySample(2L, now - 2 * 86_400_000L, 95, 4250, -500_000L, -2_000, 320, ChargeStatus.DISCHARGING, true),
                TelemetrySample(3L, now - 1 * 86_400_000L, 72, 4100, 2_000_000L, 12_500, 355, ChargeStatus.CHARGING, false),
            )
            val sessions = listOf(
                ChargingSession(
                    id = 10L,
                    startTimeMs = now - 3 * 86_400_000L,
                    endTimeMs = now - 3 * 86_400_000L + 3_600_000L,
                    startLevelPct = 20,
                    endLevelPct = 95,
                    startChargeCounterUah = 1_000_000L,
                    endChargeCounterUah = 4_000_000L,
                    integratedMah = 3_000.0,
                    avgPowerWatts = 12.0,
                    peakPowerWatts = 18.0,
                    peakPowerLevelPct = 40,
                    maxTempC = 36.0,
                    peakTempLevelPct = 65,
                    pluggedType = PluggedType.AC,
                    isValidForHealth = true,
                    isOngoing = false,
                ),
            )

            val telemetryRepo = mockk<BatteryTelemetryRepository> {
                every { observeHistorySamples(HistoryRange.SEVEN_DAYS) } returns flowOf(samples)
                every { observeHistorySamples(HistoryRange.ONE_MONTH) } returns flowOf(samples)
            }
            val sessionRepo = mockk<SessionRepository> {
                every { observeChargingSessions(HistoryRange.SEVEN_DAYS) } returns flowOf(sessions)
                every { observeChargingSessions(HistoryRange.ONE_MONTH) } returns flowOf(sessions)
            }
            val settingsRepo = mockk<SettingsRepository> {
                every { userPreferences } returns flowOf(UserPreferences(temperatureUnit = TemperatureUnit.CELSIUS))
            }

            val viewModel = HistoryViewModel(
                observeHistoryFeed = ObserveHistoryFeedUseCase(telemetryRepo, sessionRepo),
                settingsRepository = settingsRepo,
                defaultDispatcher = testDispatcher,
            )

            val collectJob = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
            testScheduler.advanceUntilIdle()
            val initial = viewModel.uiState.value
            assertEquals(HistoryRange.SEVEN_DAYS, initial.range)
            assertEquals(HistoryMetric.LEVEL, initial.metric)
            assertEquals(3, initial.points.size)
            assertEquals(1, initial.chargingBands.size)
            assertEquals(1, initial.chargeCount)
            assertEquals(12.0f, initial.avgPowerWatts, 0.01f)
            assertEquals("72%", initial.tooltipValueLabel)

            viewModel.selectMetric(HistoryMetric.POWER)
            viewModel.selectPoint(0)
            testScheduler.advanceUntilIdle()
            assertEquals(HistoryMetric.POWER, viewModel.uiState.value.metric)
            assertEquals("10.0 W", viewModel.uiState.value.tooltipValueLabel)

            viewModel.selectRange(HistoryRange.ONE_MONTH)
            testScheduler.advanceUntilIdle()
            assertEquals(HistoryRange.ONE_MONTH, viewModel.uiState.value.range)
            assertTrue(viewModel.uiState.value.xLabels.size == 5)

            viewModel.toggleShowAllSessions()
            testScheduler.advanceUntilIdle()
            assertTrue(viewModel.uiState.value.showAllSessions)

            collectJob.cancel()
            testScheduler.advanceTimeBy(5_001L)
            testScheduler.runCurrent()
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun `HistoryViewModel pauses history feed collection while hidden and resumes when visible`() = runTest {
        val testDispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(testDispatcher)
        try {
            val now = System.currentTimeMillis()
            val sampleA = TelemetrySample(1L, now - 60_000L, 50, 3900, 1_000_000L, 5_000, 320, ChargeStatus.CHARGING, true)
            val sampleB = TelemetrySample(2L, now, 55, 3950, 1_100_000L, 5_500, 325, ChargeStatus.CHARGING, true)

            val feedFlow = kotlinx.coroutines.flow.MutableSharedFlow<List<TelemetrySample>>(replay = 1)
            feedFlow.tryEmit(listOf(sampleA))
            var activeSubscribers = 0

            val telemetryRepo = mockk<BatteryTelemetryRepository> {
                every { observeHistorySamples(HistoryRange.SEVEN_DAYS) } returns kotlinx.coroutines.flow.flow {
                    activeSubscribers += 1
                    try {
                        feedFlow.collect { emit(it) }
                    } finally {
                        activeSubscribers -= 1
                    }
                }
            }
            val sessionRepo = mockk<SessionRepository> {
                every { observeChargingSessions(HistoryRange.SEVEN_DAYS) } returns flowOf(emptyList())
            }
            val settingsRepo = mockk<SettingsRepository> {
                every { userPreferences } returns flowOf(UserPreferences(temperatureUnit = TemperatureUnit.CELSIUS))
            }

            val viewModel = HistoryViewModel(
                observeHistoryFeed = ObserveHistoryFeedUseCase(telemetryRepo, sessionRepo),
                settingsRepository = settingsRepo,
                defaultDispatcher = testDispatcher,
            )

            val collectJob = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
            testScheduler.advanceUntilIdle()
            assertEquals(1, activeSubscribers)
            assertEquals(1, viewModel.uiState.value.points.size)

            viewModel.setVisible(false)
            testScheduler.advanceUntilIdle()
            assertEquals(0, activeSubscribers)
            assertEquals(1, viewModel.uiState.value.points.size)

            feedFlow.emit(listOf(sampleA, sampleB))
            testScheduler.advanceUntilIdle()
            assertEquals(1, viewModel.uiState.value.points.size)

            viewModel.setVisible(true)
            testScheduler.advanceUntilIdle()
            assertEquals(1, activeSubscribers)
            assertEquals(2, viewModel.uiState.value.points.size)

            collectJob.cancel()
            testScheduler.advanceTimeBy(5_001L)
            testScheduler.runCurrent()
        } finally {
            Dispatchers.resetMain()
        }
    }
}
