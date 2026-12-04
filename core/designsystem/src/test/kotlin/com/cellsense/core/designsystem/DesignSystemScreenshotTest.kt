package com.cellsense.core.designsystem

import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.cellsense.core.designsystem.components.ChartAreaFillStyle
import com.cellsense.core.designsystem.components.ChartAxisPosition
import com.cellsense.core.designsystem.components.ChartPoint
import com.cellsense.core.designsystem.components.ExpressiveSegmentedPillRow
import com.cellsense.core.designsystem.components.LabLineChart
import com.cellsense.core.designsystem.components.LabStatColumn
import com.cellsense.core.designsystem.components.LabStatSummaryCard
import com.cellsense.core.designsystem.components.LabSurfaceCard
import com.cellsense.core.designsystem.components.SegmentedBatteryGauge
import com.cellsense.core.designsystem.components.ThermalGradientScaleBar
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
class DesignSystemScreenshotTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun captureDesignSystemDarkAndLight() {
        composeRule.setContent {
            CellSenseTheme(themeMode = CellSenseThemeMode.DARK, reducedMotionOverride = true) {
                DesignSystemShowcase()
            }
        }
        composeRule.onRoot().captureRoboImage()
    }

    @Test
    fun captureDesignSystemLight() {
        composeRule.setContent {
            CellSenseTheme(themeMode = CellSenseThemeMode.LIGHT, reducedMotionOverride = true) {
                DesignSystemShowcase()
            }
        }
        composeRule.onRoot().captureRoboImage()
    }

    @Composable
    private fun DesignSystemShowcase() {
        val colors = CellSenseTheme.colors
        Column(
            modifier = Modifier
                .background(colors.background)
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            SegmentedBatteryGauge(
                levelPercent = 72f,
                fillColor = colors.chargeFill,
                accessibilityLabel = "72%",
            )
            ExpressiveSegmentedPillRow(
                options = listOf("1m", "10m", "1h", "6h"),
                selectedOption = "10m",
                onOptionSelected = {},
                labelProvider = { it },
            )
            LabSurfaceCard {
                LabLineChart(
                    points = persistentListOf(
                        ChartPoint(0f, 4.10f),
                        ChartPoint(0.4f, 4.10f),
                        ChartPoint(0.7f, 4.02f),
                        ChartPoint(1f, 4.02f),
                    ),
                    yMin = 3.9f,
                    yMax = 4.15f,
                    yLabels = persistentListOf("4.1V", "4.0V", "3.9V"),
                    xLabels = persistentListOf("9m", "6m", "3m", "0m"),
                    lineColor = colors.charge,
                    yAxisPosition = ChartAxisPosition.RIGHT,
                    areaFillStyle = ChartAreaFillStyle.NONE,
                    endpointBadgeText = "4.02 V",
                    accessibilityLabel = "Voltage chart",
                )
            }
            LabStatSummaryCard(
                columns = listOf(
                    LabStatColumn("Average", "4,052 mV"),
                    LabStatColumn("Minimum", "3,980 mV"),
                    LabStatColumn("Maximum", "4,110 mV"),
                ),
            )
            ThermalGradientScaleBar(
                tempCelsius = 34.6f,
                minLabel = "0°",
                maxLabel = "50°",
                accessibilityLabel = "34.6 Celsius",
            )
        }
    }
}
