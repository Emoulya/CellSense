package com.cellsense.feature.metrics

import com.cellsense.core.domain.repository.BatteryTelemetryRepository
import com.cellsense.core.domain.repository.SettingsRepository
import com.cellsense.core.domain.usecase.ObserveLiveBatteryUseCase
import com.cellsense.core.domain.usecase.ObserveMetricWindowUseCase
import com.cellsense.core.domain.usecase.ObserveUserPreferencesUseCase
import com.cellsense.core.model.BatterySnapshot
import com.cellsense.core.model.ChargeStatus
import com.cellsense.core.model.CurrentDirectionMode
import com.cellsense.core.model.MetricStatistics
import com.cellsense.core.model.PluggedType
import com.cellsense.core.model.TelemetrySample
import com.cellsense.core.model.TemperatureUnit
import com.cellsense.core.model.ThermalCondition
import com.cellsense.core.model.TimeRange
import com.cellsense.core.model.UserPreferences
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class MetricsViewModelsTest {

    private fun sampleSnapshot(
        status: ChargeStatus = ChargeStatus.CHARGING,
        currentUa: Long = 2_100_000L,
        tempDeciC: Int = 352,
    ) = BatterySnapshot(
        timestampMs = 600_000L,
        levelPercent = 65,
        voltageMv = 4_120,
        rawCurrentUa = currentUa,
        normalizedCurrentUa = currentUa,
        powerMw = 8_652,
        tempDeciC = tempDeciC,
        chargeCounterUah = 2_900_000L,
        energyCounterNwh = 0L,
        status = status,
        pluggedType = if (status == ChargeStatus.CHARGING) PluggedType.AC else PluggedType.NONE,
        healthCondition = ThermalCondition.GOOD,
        technology = "Li-poly",
        hardwareCycleCount = 120,
        systemChargeTimeRemainingMs = 20 * 60_000L,
        isScreenOn = true,
    )

    private fun telemetrySample(
        timestampMs: Long,
        status: ChargeStatus,
        currentUa: Long,
        tempDeciC: Int,
    ) = TelemetrySample(
        timestampMs = timestampMs,
        levelPercent = 65,
        voltageMv = 4_120,
        currentUa = currentUa,
        powerMw = 8_652,
        tempDeciC = tempDeciC,
        status = status,
        isScreenOn = true,
    )

    @Test
    fun `ElectricCurrentViewModel filters direction mode and switches sign`() = runTest {
        val testDispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(testDispatcher)
        try {
            val samples = listOf(
                telemetrySample(540_000L, ChargeStatus.CHARGING, 2_000_000L, 350),
                telemetrySample(570_000L, ChargeStatus.DISCHARGING, -450_000L, 340),
            )
            val telemetryRepo = mockk<BatteryTelemetryRepository> {
                every { liveSnapshot } returns MutableStateFlow(sampleSnapshot())
                every { observeSamples(any()) } returns flowOf(samples)
                coEvery { computeStatistics(any(), any()) } answers {
                    val list = firstArg<List<TelemetrySample>>()
                    val selector = secondArg<(TelemetrySample) -> Double>()
                    val values = list.map(selector)
                    MetricStatistics(values.average(), values.min(), values.max(), values.size)
                }
            }

            val viewModel = ElectricCurrentViewModel(
                initialMode = CurrentDirectionMode.CHARGING,
                observeLiveBattery = ObserveLiveBatteryUseCase(telemetryRepo),
                observeMetricWindow = ObserveMetricWindowUseCase(telemetryRepo),
                telemetryRepository = telemetryRepo,
                defaultDispatcher = testDispatcher,
            )

            testScheduler.advanceUntilIdle()
            assertEquals(CurrentDirectionMode.CHARGING, viewModel.uiState.value.mode)
            assertEquals(2_100, viewModel.uiState.value.currentMa)
            assertEquals(2_000, viewModel.uiState.value.avgMa)

            viewModel.selectMode(CurrentDirectionMode.DISCHARGING)
            viewModel.selectRange(TimeRange.ONE_HOUR)
            testScheduler.advanceUntilIdle()
            assertEquals(CurrentDirectionMode.DISCHARGING, viewModel.uiState.value.mode)
            assertEquals(TimeRange.ONE_HOUR, viewModel.uiState.value.selectedRange)
            assertEquals(-450, viewModel.uiState.value.currentMa)
            assertEquals(450, viewModel.uiState.value.avgMa)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun `TemperatureViewModel updates unit preference and range stats`() = runTest {
        val testDispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(testDispatcher)
        try {
            val samples = listOf(
                telemetrySample(540_000L, ChargeStatus.CHARGING, 2_000_000L, 330),
                telemetrySample(590_000L, ChargeStatus.CHARGING, 2_000_000L, 370),
            )
            val telemetryRepo = mockk<BatteryTelemetryRepository> {
                every { liveSnapshot } returns MutableStateFlow(sampleSnapshot(tempDeciC = 352))
                every { observeSamples(any()) } returns flowOf(samples)
                coEvery { computeStatistics(any(), any()) } answers {
                    val list = firstArg<List<TelemetrySample>>()
                    val selector = secondArg<(TelemetrySample) -> Double>()
                    val values = list.map(selector)
                    MetricStatistics(values.average(), values.min(), values.max(), values.size)
                }
            }
            val settingsRepo = mockk<SettingsRepository> {
                every { userPreferences } returns flowOf(UserPreferences(temperatureUnit = TemperatureUnit.FAHRENHEIT))
            }

            val viewModel = TemperatureViewModel(
                observeLiveBattery = ObserveLiveBatteryUseCase(telemetryRepo),
                observeUserPreferences = ObserveUserPreferencesUseCase(settingsRepo),
                observeMetricWindow = ObserveMetricWindowUseCase(telemetryRepo),
                telemetryRepository = telemetryRepo,
                defaultDispatcher = testDispatcher,
            )

            testScheduler.advanceUntilIdle()
            assertEquals(TemperatureUnit.FAHRENHEIT, viewModel.uiState.value.preferredUnit)
            assertEquals(35.2f, viewModel.uiState.value.tempCelsius, 0.01f)
            assertEquals(33.0f, viewModel.uiState.value.minCelsius, 0.01f)
            assertEquals(37.0f, viewModel.uiState.value.maxCelsius, 0.01f)

            viewModel.selectRange(TimeRange.SIX_HOURS)
            testScheduler.advanceUntilIdle()
            assertEquals(TimeRange.SIX_HOURS, viewModel.uiState.value.selectedRange)
        } finally {
            Dispatchers.resetMain()
        }
    }
}
