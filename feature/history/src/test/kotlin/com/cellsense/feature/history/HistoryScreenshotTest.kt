package com.cellsense.feature.history

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.cellsense.core.designsystem.components.ChargingBand
import com.cellsense.core.designsystem.components.ChartPoint
import com.cellsense.core.designsystem.theme.CellSenseTheme
import com.cellsense.core.designsystem.theme.CellSenseThemeMode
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
class HistoryScreenshotTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private fun sampleState() = HistoryUiState(
        points = persistentListOf(
            ChartPoint(0f, 62f),
            ChartPoint(0.14f, 32f),
            ChartPoint(0.22f, 100f),
            ChartPoint(0.45f, 24f),
            ChartPoint(0.55f, 95f),
            ChartPoint(0.80f, 38f),
            ChartPoint(0.90f, 100f),
            ChartPoint(1f, 72f),
        ),
        chargingBands = persistentListOf(
            ChargingBand(0.14f, 0.22f),
            ChargingBand(0.45f, 0.55f),
            ChargingBand(0.80f, 0.90f),
        ),
        xLabels = persistentListOf("Fri", "Sat", "Sun", "Mon", "Tue", "Wed", "Thu"),
        yLabels = persistentListOf("100%", "50%", "0%"),
        selectedIndex = 6,
        tooltipTimeLabel = "Thu 14:20",
        tooltipValueLabel = "72%",
        chargeCount = 14,
        avgPowerWatts = 11.2f,
        avgTempCelsius = 33.8f,
        sessions = persistentListOf(
            HistoryChargingSessionUi(1L, "Thu 3 Dec", 32, 100, 72 * 60_000L, 12.4f, 0.8f),
            HistoryChargingSessionUi(2L, "Wed 2 Dec", 18, 95, 58 * 60_000L, 14.1f, 0.45f),
            HistoryChargingSessionUi(3L, "Tue 1 Dec", 41, 100, 49 * 60_000L, 11.8f, 0.35f),
            HistoryChargingSessionUi(4L, "Mon 30 Nov", 24, 90, 52 * 60_000L, 10.6f, 0.25f),
            HistoryChargingSessionUi(5L, "Sun 29 Nov", 15, 100, 84 * 60_000L, 11.9f, 0.15f),
        ),
    )

    @Test
    fun captureHistoryDark() {
        composeRule.setContent {
            CellSenseTheme(themeMode = CellSenseThemeMode.DARK, reducedMotionOverride = true) {
                HistoryScreen(
                    state = sampleState(),
                    onSelectRange = {},
                    onSelectMetric = {},
                    onSelectPoint = {},
                    onSessionClick = {},
                )
            }
        }
        composeRule.onRoot().captureRoboImage()
    }

    @Test
    fun captureHistoryLight() {
        composeRule.setContent {
            CellSenseTheme(themeMode = CellSenseThemeMode.LIGHT, reducedMotionOverride = true) {
                HistoryScreen(
                    state = sampleState(),
                    onSelectRange = {},
                    onSelectMetric = {},
                    onSelectPoint = {},
                    onSessionClick = {},
                )
            }
        }
        composeRule.onRoot().captureRoboImage()
    }
}
