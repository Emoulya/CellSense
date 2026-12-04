package com.cellsense.feature.metrics

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.cellsense.core.designsystem.components.ChartPoint
import com.cellsense.core.designsystem.theme.CellSenseTheme
import com.cellsense.core.designsystem.theme.CellSenseThemeMode
import com.cellsense.core.model.CurrentDirectionMode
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
class MetricsScreenshotTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun captureVoltageDark() {
        composeRule.setContent {
            CellSenseTheme(themeMode = CellSenseThemeMode.DARK, reducedMotionOverride = true) {
                VoltageScreen(
                    state = VoltageUiState(
                        voltageMv = 4020,
                        isCharging = true,
                        points = persistentListOf(
                            ChartPoint(0f, 4.10f),
                            ChartPoint(0.4f, 4.10f),
                            ChartPoint(0.7f, 4.02f),
                            ChartPoint(1f, 4.02f),
                        ),
                        avgMv = 4052,
                        minMv = 3980,
                        maxMv = 4110,
                    ),
                    onBackClick = {},
                    onSelectRange = {},
                )
            }
        }
        composeRule.onRoot().captureRoboImage()
    }

    @Test
    fun captureElectricCurrentDark() {
        composeRule.setContent {
            CellSenseTheme(themeMode = CellSenseThemeMode.DARK, reducedMotionOverride = true) {
                ElectricCurrentScreen(
                    state = ElectricCurrentUiState(
                        mode = CurrentDirectionMode.DISCHARGING,
                        currentMa = -680,
                        powerWatts = 2.7f,
                        voltageMv = 3980,
                        points = persistentListOf(
                            ChartPoint(0f, 520f),
                            ChartPoint(0.3f, 1180f),
                            ChartPoint(0.6f, 890f),
                            ChartPoint(1f, 680f),
                        ),
                        avgMa = 712,
                        minMa = 410,
                        maxMa = 1340,
                    ),
                    onBackClick = {},
                    onOpenSettings = {},
                    onSelectMode = {},
                    onSelectRange = {},
                )
            }
        }
        composeRule.onRoot().captureRoboImage()
    }

    @Test
    fun captureWattageDark() {
        composeRule.setContent {
            CellSenseTheme(themeMode = CellSenseThemeMode.DARK, reducedMotionOverride = true) {
                WattageScreen(
                    state = WattageUiState(
                        powerWatts = 9.8f,
                        currentMa = 2350,
                        voltageMv = 4180,
                        isCharging = true,
                        points = persistentListOf(
                            ChartPoint(0f, 9.0f),
                            ChartPoint(0.4f, 9.6f),
                            ChartPoint(0.7f, 8.9f),
                            ChartPoint(1f, 9.8f),
                        ),
                        avgWatts = 10.1f,
                        minWatts = 9.4f,
                        maxWatts = 11.2f,
                    ),
                    onBackClick = {},
                    onSelectRange = {},
                )
            }
        }
        composeRule.onRoot().captureRoboImage()
    }

    @Test
    fun captureTemperatureDark() {
        composeRule.setContent {
            CellSenseTheme(themeMode = CellSenseThemeMode.DARK, reducedMotionOverride = true) {
                TemperatureScreen(
                    state = TemperatureUiState(
                        tempCelsius = 34.6f,
                        points = persistentListOf(
                            ChartPoint(0f, 33.4f),
                            ChartPoint(0.28f, 33.8f),
                            ChartPoint(0.56f, 34.2f),
                            ChartPoint(0.82f, 34.6f),
                            ChartPoint(1f, 34.6f),
                        ),
                        avgCelsius = 34.1f,
                        minCelsius = 33.4f,
                        maxCelsius = 34.8f,
                    ),
                    onBackClick = {},
                    onSelectRange = {},
                )
            }
        }
        composeRule.onRoot().captureRoboImage()
    }
}
