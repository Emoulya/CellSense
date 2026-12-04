package com.cellsense.feature.sessions

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.cellsense.core.designsystem.components.ChartPoint
import com.cellsense.core.designsystem.theme.CellSenseTheme
import com.cellsense.core.designsystem.theme.CellSenseThemeMode
import com.cellsense.core.model.BatteryHealthTier
import com.cellsense.core.model.ThermalCondition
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
class SessionsScreenshotTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private fun dischargeState() = DischargeUiState(
        hasSession = true,
        startDateLabel = "Dec 4",
        startTimeLabel = "18:36",
        endTimeLabel = "20:47",
        durationMs = 130 * 60_000L,
        droppedPct = 14,
        usedMah = 640,
        avgDrainPctPerHr = 6.5f,
        avgDrainMa = 295,
        maxTempCelsius = 36.2f,
        avgTempCelsius = 34.4f,
        screenOnDurationMs = 84 * 60_000L,
        screenOnDropPct = 12,
        screenOnUsedMah = 548,
        screenOnPctPerHr = 8.6f,
        screenOnMa = 391,
        screenOffDurationMs = 46 * 60_000L,
        screenOffDropPct = 2,
        screenOffUsedMah = 92,
        screenOffPctPerHr = 2.6f,
        screenOffMa = 120,
        levelPoints = persistentListOf(
            ChartPoint(0f, 75f),
            ChartPoint(0.4f, 70f),
            ChartPoint(0.75f, 65f),
            ChartPoint(1f, 61f),
        ),
        levelYMin = 60f,
        levelYMax = 75f,
        levelYLabels = persistentListOf("75%", "70%", "65%", "60%"),
        tempPoints = persistentListOf(
            ChartPoint(0f, 34.4f),
            ChartPoint(0.35f, 35.8f),
            ChartPoint(0.75f, 34.8f),
            ChartPoint(1f, 35.1f),
        ),
        tempYMin = 34f,
        tempYMax = 36f,
        tempYLabels = persistentListOf("36 °C", "34 °C"),
        xAxisEndLabel = "2 h 10 m",
    )

    private fun healthState() = HealthUiState(
        healthPercent = 91,
        tier = BatteryHealthTier.GOOD,
        estimatedCapacityMah = 4_550,
        designCapacityMah = 5_000,
        chargeCycles = 184,
        measuredAtPct = 100,
        lastMeasuredLabel = "4 Dec, 22:10",
        reportedCondition = ThermalCondition.GOOD,
        validSessionCount = 6,
    )

    @Test
    fun captureDischargeDark() {
        composeRule.setContent {
            CellSenseTheme(themeMode = CellSenseThemeMode.DARK, reducedMotionOverride = true) {
                DischargeScreen(state = dischargeState(), onBackClick = {})
            }
        }
        composeRule.onRoot().captureRoboImage()
    }

    @Test
    fun captureDischargeLight() {
        composeRule.setContent {
            CellSenseTheme(themeMode = CellSenseThemeMode.LIGHT, reducedMotionOverride = true) {
                DischargeScreen(state = dischargeState(), onBackClick = {})
            }
        }
        composeRule.onRoot().captureRoboImage()
    }

    @Test
    fun captureHealthDark() {
        composeRule.setContent {
            CellSenseTheme(themeMode = CellSenseThemeMode.DARK, reducedMotionOverride = true) {
                HealthScreen(state = healthState(), onBackClick = {})
            }
        }
        composeRule.onRoot().captureRoboImage()
    }

    @Test
    fun captureHealthLight() {
        composeRule.setContent {
            CellSenseTheme(themeMode = CellSenseThemeMode.LIGHT, reducedMotionOverride = true) {
                HealthScreen(state = healthState(), onBackClick = {})
            }
        }
        composeRule.onRoot().captureRoboImage()
    }
}
