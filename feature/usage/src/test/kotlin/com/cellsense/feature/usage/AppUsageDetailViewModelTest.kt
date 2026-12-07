package com.cellsense.feature.usage

import com.cellsense.core.domain.repository.SettingsRepository
import com.cellsense.core.domain.repository.UsageRepository
import com.cellsense.core.domain.usecase.ObserveAppUsageDetailUseCase
import com.cellsense.core.domain.usecase.ObserveUserPreferencesUseCase
import com.cellsense.core.model.AppUsageDrain
import com.cellsense.core.model.AppUsageHistory
import com.cellsense.core.model.DailyAppUsageDetail
import com.cellsense.core.model.DeviceCalibration
import com.cellsense.core.model.UsageBucketKind
import com.cellsense.core.model.UserPreferences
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

@OptIn(ExperimentalCoroutinesApi::class)
class AppUsageDetailViewModelTest {

    @Test
    fun `user app detail computes all 6 metrics, toggles 7d trend metric, and switches days`() = runTest {
        val testDispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(testDispatcher)
        try {
            val today = LocalDate.now().toEpochDay()
            val yesterday = today - 1L
            val nowMs = System.currentTimeMillis()

            val todayUsage = AppUsageDrain(
                epochDay = today,
                packageName = "com.google.android.youtube",
                appLabel = "YouTube",
                foregroundMs = 60 * 60_000L,
                measuredMah = 250.0,
                isSystemOrBackground = false,
                measuredForegroundMs = 30 * 60_000L,
                estimatedMah = 500.0,
                isEstimated = true,
                launchCount = 8,
                lastUsedMs = nowMs - 10 * 60_000L,
                bucketKind = UsageBucketKind.USER_APP,
            )
            // Yesterday: only 2 min measured (< 5m window) so fallback should use 7-day rate
            val yesterdayUsage = AppUsageDrain(
                epochDay = yesterday,
                packageName = "com.google.android.youtube",
                appLabel = "YouTube",
                foregroundMs = 20 * 60_000L,
                measuredMah = 12.0,
                isSystemOrBackground = false,
                measuredForegroundMs = 2 * 60_000L,
                estimatedMah = 133.0,
                isEstimated = true,
                launchCount = 3,
                lastUsedMs = nowMs - 86_400_000L,
                bucketKind = UsageBucketKind.USER_APP,
            )
            val sevenDayAgg = AppUsageDrain(
                epochDay = today,
                packageName = "com.google.android.youtube",
                appLabel = "YouTube",
                foregroundMs = 80 * 60_000L,
                measuredMah = 262.0,
                isSystemOrBackground = false,
                measuredForegroundMs = 32 * 60_000L,
                estimatedMah = 655.0,
                isEstimated = true,
                launchCount = 11,
                lastUsedMs = nowMs - 10 * 60_000L,
                bucketKind = UsageBucketKind.USER_APP,
            )

            val days = (6L downTo 0L).map { offset ->
                val day = today - offset
                when (day) {
                    today -> DailyAppUsageDetail(day, todayUsage, 120 * 60_000L, 180 * 60_000L, 900.0)
                    yesterday -> DailyAppUsageDetail(day, yesterdayUsage, 100 * 60_000L, 120 * 60_000L, 500.0)
                    else -> DailyAppUsageDetail(day, null, 60 * 60_000L, 60 * 60_000L, 300.0)
                }
            }

            val history = AppUsageHistory(
                packageName = "com.google.android.youtube",
                appLabel = "YouTube",
                bucketKind = UsageBucketKind.USER_APP,
                days = days,
                sevenDaySummary = sevenDayAgg,
                sevenDayScreenOnMs = 520 * 60_000L,
                sevenDayScreenOffMs = 600 * 60_000L,
                deviceScreenOnAvgMa = 400.0,
                deviceScreenOffAvgMa = 40.0,
            )

            val usageRepo = mockk<UsageRepository> {
                every { observeAppUsageHistory("com.google.android.youtube", 7) } returns flowOf(history)
                every { hasUsageAccessPermission() } returns true
                coEvery { refreshSystemUsageSnapshot(any()) } just runs
            }
            val settingsRepo = mockk<SettingsRepository> {
                every { userPreferences } returns flowOf(
                    UserPreferences(calibration = DeviceCalibration(detectedDesignCapacityMah = 5_000)),
                )
            }

            val viewModel = AppUsageDetailViewModel(
                packageName = "com.google.android.youtube",
                initialEpochDay = today,
                appLabelHint = "YouTube",
                bucketKindName = UsageBucketKind.USER_APP.name,
                observeAppUsageDetail = ObserveAppUsageDetailUseCase(usageRepo),
                observeUserPreferences = ObserveUserPreferencesUseCase(settingsRepo),
                defaultDispatcher = testDispatcher,
                ioDispatcher = testDispatcher,
            )

            val collectJob = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
                viewModel.uiState.collect {}
            }
            testScheduler.advanceUntilIdle()

            val todayState = viewModel.uiState.value
            assertEquals("YouTube", todayState.appLabel)
            assertEquals(60 * 60_000L, todayState.foregroundMs)
            assertEquals(50, todayState.screenSharePercent)
            assertEquals(500, todayState.estimatedMah)
            assertEquals(250, todayState.measuredMah)
            assertTrue(todayState.isEstimated)
            assertEquals(8, todayState.openedCount)
            assertEquals(LastUsedKind.MINUTES_AGO, todayState.lastUsed.kind)
            assertEquals(10, todayState.lastUsed.deltaUnits)
            // 250 mAh / 0.5h = 500 mA -> 500 / 5000 = 10.0%/h, +25% vs 400 mA device avg
            assertEquals(500, todayState.drainInUseMa)
            assertEquals("10.0", todayState.drainInUsePctPerHrFormatted)
            assertEquals(AppDrainRateStatus.MEASURED, todayState.drainRateStatus)
            assertEquals(AppDrainTier.HEAVY, todayState.drainTier)
            assertEquals(25, todayState.deltaVsDevicePct)
            assertEquals(30 * 60_000L, todayState.chargingForegroundMs)
            assertEquals(7, todayState.dailyBars.size)
            assertEquals(AppDetailChartMetric.SCREEN_TIME, todayState.chartMetric)

            // Switch chart metric to battery drain
            viewModel.selectChartMetric(AppDetailChartMetric.BATTERY_DRAIN)
            testScheduler.advanceUntilIdle()
            assertEquals(AppDetailChartMetric.BATTERY_DRAIN, viewModel.uiState.value.chartMetric)
            assertTrue(viewModel.uiState.value.barYAxisLabels.first().endsWith("mAh"))

            // Tap yesterday bar -> falls back to 7d average drain rate since yesterday measured < 5m
            viewModel.selectDay(5)
            testScheduler.advanceUntilIdle()
            val yestState = viewModel.uiState.value
            assertEquals(yesterday, yestState.selectedEpochDay)
            assertEquals(3, yestState.openedCount)
            assertEquals(AppDrainRateStatus.SEVEN_DAY_FALLBACK, yestState.drainRateStatus)

            // Toggle to 7-day scope
            viewModel.selectPeriodScope(UsagePeriodScope.SEVEN_DAYS)
            testScheduler.advanceUntilIdle()
            val sevenState = viewModel.uiState.value
            assertEquals(UsagePeriodScope.SEVEN_DAYS, sevenState.periodScope)
            assertNull(sevenState.selectedEpochDay)
            assertEquals(80 * 60_000L, sevenState.foregroundMs)
            assertEquals(11, sevenState.openedCount)
            assertEquals("5.5", sevenState.openedDailyAvgFormatted)

            collectJob.cancel()
            testScheduler.advanceTimeBy(5_001L)
            testScheduler.runCurrent()
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun `standby bucket defaults chart to battery and outlier or charger-only states behave honestly`() = runTest {
        val testDispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(testDispatcher)
        try {
            val today = LocalDate.now().toEpochDay()
            val standbyUsage = AppUsageDrain(
                epochDay = today,
                packageName = "com.cellsense.screen_off_standby",
                appLabel = "Screen-off & Standby",
                foregroundMs = 0L,
                measuredMah = 120.0,
                isSystemOrBackground = true,
                bucketKind = UsageBucketKind.SCREEN_OFF_STANDBY,
            )
            val standbyHistory = AppUsageHistory(
                packageName = "com.cellsense.screen_off_standby",
                appLabel = "Screen-off & Standby",
                bucketKind = UsageBucketKind.SCREEN_OFF_STANDBY,
                days = listOf(DailyAppUsageDetail(today, standbyUsage, 60 * 60_000L, 4 * 3_600_000L, 400.0)),
                sevenDaySummary = standbyUsage,
                sevenDayScreenOnMs = 60 * 60_000L,
                sevenDayScreenOffMs = 4 * 3_600_000L,
                deviceScreenOnAvgMa = 350.0,
                deviceScreenOffAvgMa = 40.0,
            )

            val outlierUsage = AppUsageDrain(
                epochDay = today,
                packageName = "id.co.bri.brimo",
                appLabel = "BRImo",
                foregroundMs = 60_000L,
                measuredMah = 41.0,
                measuredForegroundMs = 60_000L,
                estimatedMah = 0.0,
                isOutlier = true,
                launchCount = 1,
                bucketKind = UsageBucketKind.USER_APP,
            )
            val outlierHistory = AppUsageHistory(
                packageName = "id.co.bri.brimo",
                appLabel = "BRImo",
                bucketKind = UsageBucketKind.USER_APP,
                days = listOf(DailyAppUsageDetail(today, outlierUsage, 60 * 60_000L, 60 * 60_000L, 200.0)),
                sevenDaySummary = outlierUsage,
                sevenDayScreenOnMs = 60 * 60_000L,
                sevenDayScreenOffMs = 60 * 60_000L,
                deviceScreenOnAvgMa = 350.0,
                deviceScreenOffAvgMa = 40.0,
            )

            val usageRepo = mockk<UsageRepository> {
                every { observeAppUsageHistory("com.cellsense.screen_off_standby", 7) } returns flowOf(standbyHistory)
                every { observeAppUsageHistory("id.co.bri.brimo", 7) } returns flowOf(outlierHistory)
                every { hasUsageAccessPermission() } returns true
                coEvery { refreshSystemUsageSnapshot(any()) } just runs
            }
            val settingsRepo = mockk<SettingsRepository> {
                every { userPreferences } returns flowOf(UserPreferences())
            }

            val standbyVm = AppUsageDetailViewModel(
                packageName = "com.cellsense.screen_off_standby",
                initialEpochDay = today,
                appLabelHint = "Screen-off & Standby",
                bucketKindName = UsageBucketKind.SCREEN_OFF_STANDBY.name,
                observeAppUsageDetail = ObserveAppUsageDetailUseCase(usageRepo),
                observeUserPreferences = ObserveUserPreferencesUseCase(settingsRepo),
                defaultDispatcher = testDispatcher,
                ioDispatcher = testDispatcher,
            )
            val job1 = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { standbyVm.uiState.collect {} }
            testScheduler.advanceUntilIdle()

            val sb = standbyVm.uiState.value
            assertTrue(sb.isSystemBucket)
            assertEquals(AppDetailChartMetric.BATTERY_DRAIN, sb.chartMetric)
            assertEquals(AppDrainRateStatus.STANDBY_MEASURED, sb.drainRateStatus)
            // 120 mAh / 4h screen off = 30 mA -> -25% vs 40 mA standby avg -> LIGHT
            assertEquals(30, sb.drainInUseMa)
            assertEquals(AppDrainTier.LIGHT, sb.drainTier)
            assertEquals(LastUsedKind.NONE, sb.lastUsed.kind)
            assertFalse(sb.openedFromMidnightCarryover)
            job1.cancel()

            val outlierVm = AppUsageDetailViewModel(
                packageName = "id.co.bri.brimo",
                initialEpochDay = today,
                appLabelHint = "BRImo",
                bucketKindName = UsageBucketKind.USER_APP.name,
                observeAppUsageDetail = ObserveAppUsageDetailUseCase(usageRepo),
                observeUserPreferences = ObserveUserPreferencesUseCase(settingsRepo),
                defaultDispatcher = testDispatcher,
                ioDispatcher = testDispatcher,
            )
            val job2 = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { outlierVm.uiState.collect {} }
            testScheduler.advanceUntilIdle()

            val out = outlierVm.uiState.value
            assertTrue(out.isOutlier)
            assertEquals(AppDrainRateStatus.OUTLIER, out.drainRateStatus)
            assertNull(out.drainInUseMa)
            assertEquals(0, out.estimatedMah)
            job2.cancel()

            testScheduler.advanceTimeBy(5_001L)
            testScheduler.runCurrent()
        } finally {
            Dispatchers.resetMain()
        }
    }
}
