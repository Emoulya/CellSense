package com.cellsense.feature.usage

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.cellsense.core.designsystem.components.DailyBarEntry
import com.cellsense.core.designsystem.theme.CellSenseTheme
import com.cellsense.core.designsystem.theme.CellSenseThemeMode
import com.cellsense.core.model.UsageBucketKind
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import com.github.takahirom.roborazzi.captureRoboImage
import kotlinx.collections.immutable.persistentListOf
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = RobolectricDeviceQualifiers.Pixel5)
class AppUsageDetailScreenshotTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun captureAppUsageDetailDark() {
        composeRule.setContent {
            CellSenseTheme(themeMode = CellSenseThemeMode.DARK, reducedMotionOverride = true) {
                AppUsageDetailScreen(
                    state = sampleAppUsageDetailPreviewState(),
                    onBackClick = {},
                    onSelectDay = {},
                    onSelectPeriodScope = {},
                    onSelectChartMetric = {},
                )
            }
        }
        composeRule.onRoot().captureRoboImage()
    }

    @Test
    fun captureAppUsageDetailLight() {
        composeRule.setContent {
            CellSenseTheme(themeMode = CellSenseThemeMode.LIGHT, reducedMotionOverride = true) {
                AppUsageDetailScreen(
                    state = sampleAppUsageDetailPreviewState(),
                    onBackClick = {},
                    onSelectDay = {},
                    onSelectPeriodScope = {},
                    onSelectChartMetric = {},
                )
            }
        }
        composeRule.onRoot().captureRoboImage()
    }

    @Test
    fun captureAppUsageDetailStandbyDark() {
        composeRule.setContent {
            CellSenseTheme(themeMode = CellSenseThemeMode.DARK, reducedMotionOverride = true) {
                AppUsageDetailScreen(
                    state = sampleAppUsageDetailPreviewState().copy(
                        packageName = "com.cellsense.screen_off_standby",
                        appLabel = "Screen-off & Standby",
                        bucketKind = UsageBucketKind.SCREEN_OFF_STANDBY,
                        isSystemBucket = true,
                        foregroundMs = 0L,
                        screenSharePercent = 0,
                        measuredMah = 96,
                        estimatedMah = 96,
                        isEstimated = false,
                        openedCount = 0,
                        lastUsed = LastUsedDisplayUi(),
                        drainInUseMa = 24,
                        drainInUsePctPerHrFormatted = "0.5",
                        drainRateStatus = AppDrainRateStatus.STANDBY_MEASURED,
                        drainTier = AppDrainTier.LIGHT,
                        drainRateMeasuredMs = 4 * 3_600_000L,
                        screenOffDurationMs = 4 * 3_600_000L,
                        deviceComparisonAvgMa = 32,
                        deltaVsDevicePct = -25,
                        chartMetric = AppDetailChartMetric.BATTERY_DRAIN,
                        dailyBars = persistentListOf(
                            DailyBarEntry("M", "Mon", "64 mAh", 0.45f),
                            DailyBarEntry("T", "Tue", "88 mAh", 0.62f),
                            DailyBarEntry("W", "Wed", "52 mAh", 0.37f),
                            DailyBarEntry("T", "Thu", "142 mAh", 1.0f),
                            DailyBarEntry("F", "Fri", "76 mAh", 0.54f),
                            DailyBarEntry("S", "Sat", "110 mAh", 0.77f),
                            DailyBarEntry("S", "Today", "96 mAh", 0.68f),
                        ),
                        barYAxisLabels = persistentListOf("142 mAh", "71 mAh", "0"),
                        chartHeroValue = "96 mAh",
                        chartSubtitleKind = AppDetailChartMetric.BATTERY_DRAIN,
                        chartSubtitleValue = "628 mAh",
                    ),
                    onBackClick = {},
                    onSelectDay = {},
                    onSelectPeriodScope = {},
                    onSelectChartMetric = {},
                )
            }
        }
        composeRule.onRoot().captureRoboImage()
    }
}
