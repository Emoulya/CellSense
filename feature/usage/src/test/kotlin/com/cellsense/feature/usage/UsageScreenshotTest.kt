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
class UsageScreenshotTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private fun sampleState(hasPermission: Boolean) = UsageUiState(
        dailyAvgScreenOnMs = 278 * 60_000L,
        selectedScreenOnMs = 312 * 60_000L,
        selectedDrainMah = 935,
        activeAppsCount = 3,
        dailyBars = persistentListOf(
            DailyBarEntry("M", "Mon", "3 h 18 m", 0.56f),
            DailyBarEntry("T", "Tue", "4 h 45 m", 0.82f),
            DailyBarEntry("W", "Wed", "3 h 52 m", 0.66f),
            DailyBarEntry("T", "Thu", "5 h 48 m", 1.0f),
            DailyBarEntry("F", "Fri", "4 h 10 m", 0.72f),
            DailyBarEntry("S", "Sat", "5 h 20 m", 0.92f),
            DailyBarEntry("S", "Today", "5 h 12 m", 0.90f),
        ),
        selectedDayIndex = 6,
        barYAxisLabels = persistentListOf("5h 48m", "2h 54m", "0"),
        selectedDayLabel = "Today",
        hasUsagePermission = hasPermission,
        apps = persistentListOf(
            UsageAppRowUi("com.google.android.youtube", "YouTube", 112 * 60_000L, 420, 1f, false, 36, estimatedMah = 420, bucketKind = UsageBucketKind.USER_APP),
            UsageAppRowUi("com.instagram.android", "Instagram", 78 * 60_000L, 190, 0.72f, false, 25, estimatedMah = 301, isEstimated = true, bucketKind = UsageBucketKind.USER_APP),
            UsageAppRowUi("com.android.chrome", "Chrome", 41 * 60_000L, 118, 0.28f, false, 13, estimatedMah = 118, bucketKind = UsageBucketKind.USER_APP),
            UsageAppRowUi("com.cellsense.system_launcher", "System & Launcher", 18 * 60_000L, 42, 0.10f, true, 6, estimatedMah = 42, bucketKind = UsageBucketKind.SYSTEM_LAUNCHER),
            UsageAppRowUi("com.cellsense.screen_off_standby", "Screen-off & Standby", 0L, 96, 0.23f, true, 0, estimatedMah = 96, bucketKind = UsageBucketKind.SCREEN_OFF_STANDBY),
        ),
        totalAppsCount = 5,
    )

    @Test
    fun captureUsageDark() {
        composeRule.setContent {
            CellSenseTheme(themeMode = CellSenseThemeMode.DARK, reducedMotionOverride = true) {
                UsageScreen(
                    state = sampleState(hasPermission = true),
                    onSelectDay = {},
                    onSelectSortMode = {},
                    onToggleShowAll = {},
                    onGrantUsageAccessClick = {},
                )
            }
        }
        composeRule.onRoot().captureRoboImage()
    }

    @Test
    fun captureUsagePermissionPromptDark() {
        composeRule.setContent {
            CellSenseTheme(themeMode = CellSenseThemeMode.DARK, reducedMotionOverride = true) {
                UsageScreen(
                    state = sampleState(hasPermission = false),
                    onSelectDay = {},
                    onSelectSortMode = {},
                    onToggleShowAll = {},
                    onGrantUsageAccessClick = {},
                )
            }
        }
        composeRule.onRoot().captureRoboImage()
    }

    @Test
    fun captureUsageLight() {
        composeRule.setContent {
            CellSenseTheme(themeMode = CellSenseThemeMode.LIGHT, reducedMotionOverride = true) {
                UsageScreen(
                    state = sampleState(hasPermission = true),
                    onSelectDay = {},
                    onSelectSortMode = {},
                    onToggleShowAll = {},
                    onGrantUsageAccessClick = {},
                )
            }
        }
        composeRule.onRoot().captureRoboImage()
    }
}
