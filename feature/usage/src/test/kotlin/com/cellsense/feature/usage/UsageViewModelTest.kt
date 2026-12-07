package com.cellsense.feature.usage

import com.cellsense.core.domain.repository.SettingsRepository
import com.cellsense.core.domain.repository.UsageRepository
import com.cellsense.core.domain.usecase.ObserveUsageDashboardUseCase
import com.cellsense.core.domain.usecase.ObserveUserPreferencesUseCase
import com.cellsense.core.model.AppUsageDrain
import com.cellsense.core.model.DailyScreenUsage
import com.cellsense.core.model.ScreenOnSource
import com.cellsense.core.model.UsageBucketKind
import com.cellsense.core.model.UsageSortMode
import com.cellsense.core.model.UserPreferences
import com.cellsense.core.ui.format.TelemetryFormatters
import io.mockk.coEvery
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.runs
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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

@OptIn(ExperimentalCoroutinesApi::class)
class UsageViewModelTest {

    @Test
    fun `UsageViewModel computes 7-day bars, sorts apps, expands list, and refreshes permission`() = runTest {
        val testDispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(testDispatcher)
        try {
            val today = LocalDate.now().toEpochDay()
            val daily = (6L downTo 0L).map { offset ->
                DailyScreenUsage(
                    epochDay = today - offset,
                    screenOnMs = (180L + offset * 10L) * 60_000L,
                    screenOffMs = 300 * 60_000L,
                    totalDrainMah = 1_500.0,
                )
            }
            val apps = (1..7).map { i ->
                AppUsageDrain(
                    epochDay = today,
                    packageName = "com.example.app$i",
                    appLabel = "App $i",
                    foregroundMs = (i * 15L) * 60_000L,
                    measuredMah = (800 - i * 80).toDouble(),
                    isSystemOrBackground = false,
                )
            }

            val yesterday = today - 1
            val yesterdayApps = listOf(
                AppUsageDrain(
                    epochDay = yesterday,
                    packageName = "com.example.yesterday",
                    appLabel = "Yesterday App",
                    foregroundMs = 45 * 60_000L,
                    measuredMah = 220.0,
                    isSystemOrBackground = false,
                ),
            )

            var permissionGranted = false
            val usageRepo = mockk<UsageRepository> {
                every { observeDailyScreenUsage(7) } returns flowOf(daily)
                every { observeAppUsageBreakdown(7) } returns flowOf(apps + yesterdayApps)
                every { observeAppUsageBreakdownForDay(today) } returns flowOf(apps)
                every { observeAppUsageBreakdownForDay(yesterday) } returns flowOf(yesterdayApps)
                every { observeAppUsageBreakdownForDay(match { it != today && it != yesterday }) } returns flowOf(emptyList())
                every { hasUsageAccessPermission() } answers { permissionGranted }
                coEvery { refreshSystemUsageSnapshot(any()) } just runs
            }
            val settingsRepo = mockk<SettingsRepository> {
                every { userPreferences } returns flowOf(UserPreferences())
            }

            val viewModel = UsageViewModel(
                observeUsageDashboard = ObserveUsageDashboardUseCase(usageRepo),
                observeUserPreferences = ObserveUserPreferencesUseCase(settingsRepo),
                defaultDispatcher = testDispatcher,
                ioDispatcher = testDispatcher,
            )

            val collectJob = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
            testScheduler.advanceUntilIdle()
            val initial = viewModel.uiState.value
            assertFalse(initial.hasUsagePermission)
            assertEquals(7, initial.dailyBars.size)
            assertEquals(UsagePeriodScope.SELECTED_DAY, initial.periodScope)
            assertEquals(5, initial.apps.size)
            assertEquals(7, initial.totalAppsCount)
            assertEquals("com.example.app1", initial.apps.first().packageName)
            assertEquals(today, initial.selectedEpochDay)

            viewModel.selectSortMode(UsageSortMode.BY_TIME)
            viewModel.toggleShowAllApps()
            permissionGranted = true
            viewModel.refreshPermission()
            testScheduler.advanceUntilIdle()

            val updated = viewModel.uiState.value
            assertTrue(updated.hasUsagePermission)
            assertEquals(UsageSortMode.BY_TIME, updated.sortMode)
            assertEquals(7, updated.apps.size)
            assertEquals("com.example.app7", updated.apps.first().packageName)

            // Tapping yesterday's bar updates App breakdown to yesterday
            viewModel.selectDay(5)
            testScheduler.advanceUntilIdle()
            assertEquals(1, viewModel.uiState.value.apps.size)
            assertEquals("com.example.yesterday", viewModel.uiState.value.apps.first().packageName)
            assertEquals(yesterday, viewModel.uiState.value.selectedEpochDay)

            // Toggling period scope to 7 days shows all 8 combined apps
            viewModel.togglePeriodScope()
            testScheduler.advanceUntilIdle()
            assertEquals(UsagePeriodScope.SEVEN_DAYS, viewModel.uiState.value.periodScope)
            assertEquals(null, viewModel.uiState.value.selectedEpochDay)
            assertEquals(8, viewModel.uiState.value.apps.size)

            collectJob.cancel()
            testScheduler.advanceTimeBy(5_001L)
            testScheduler.runCurrent()
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun `share denominator uses canonical screenOnMs, reports low coverage, and formats sub-minute as lt 1m`() = runTest {
        val testDispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(testDispatcher)
        try {
            val today = LocalDate.now().toEpochDay()
            // Total screenOn = 100m, screenOff = 100m, monitored = 100m (50% < 90% threshold!)
            val daily = listOf(
                DailyScreenUsage(
                    epochDay = today,
                    screenOnMs = 100 * 60_000L,
                    screenOffMs = 100 * 60_000L,
                    totalDrainMah = 400.0,
                    screenOnSource = ScreenOnSource.SYSTEM_EVENTS,
                    monitoredMs = 100 * 60_000L,
                ),
            )
            val apps = listOf(
                AppUsageDrain(today, "com.chrome", "Chrome", 50 * 60_000L, 200.0, false, estimatedMah = 200.0),
                AppUsageDrain(today, "com.tiny", "Tiny", 20_000L, 2.0, false, estimatedMah = 2.0),
                AppUsageDrain(today, "com.cellsense.screen_off_standby", "Screen-off & Standby", 0L, 198.0, true, bucketKind = UsageBucketKind.SCREEN_OFF_STANDBY),
            )

            val usageRepo = mockk<UsageRepository> {
                every { observeDailyScreenUsage(7) } returns flowOf(daily)
                every { observeAppUsageBreakdown(7) } returns flowOf(apps)
                every { observeAppUsageBreakdownForDay(today) } returns flowOf(apps)
                every { hasUsageAccessPermission() } returns true
                coEvery { refreshSystemUsageSnapshot(any()) } just runs
            }
            val settingsRepo = mockk<SettingsRepository> {
                every { userPreferences } returns flowOf(UserPreferences())
            }

            val viewModel = UsageViewModel(
                observeUsageDashboard = ObserveUsageDashboardUseCase(usageRepo),
                observeUserPreferences = ObserveUserPreferencesUseCase(settingsRepo),
                defaultDispatcher = testDispatcher,
                ioDispatcher = testDispatcher,
            )

            val collectJob = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
            testScheduler.advanceUntilIdle()
            val state = viewModel.uiState.value

            assertEquals(50, state.dataCoveragePercent)
            val chrome = state.apps.first { it.packageName == "com.chrome" }
            // Share must use canonical screenOnMs (50 / 100 = 50%), NOT sum(apps) (50 / 50.3 = 99%)
            assertEquals(50, chrome.screenSharePercent)
            assertEquals("<1 m", TelemetryFormatters.formatUsageDurationMillis(20_000L))

            collectJob.cancel()
            testScheduler.advanceTimeBy(5_001L)
            testScheduler.runCurrent()
        } finally {
            Dispatchers.resetMain()
        }
    }
}
