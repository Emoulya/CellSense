package com.cellsense.feature.home

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.cellsense.core.designsystem.components.ChartPoint
import com.cellsense.core.designsystem.theme.CellSenseTheme
import com.cellsense.core.designsystem.theme.CellSenseThemeMode
import com.cellsense.core.model.BatteryHealthTier
import com.cellsense.core.model.ChargeStatus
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
class HomeScreenshotTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun captureHomeChargingDark() {
        composeRule.setContent {
            CellSenseTheme(themeMode = CellSenseThemeMode.DARK, reducedMotionOverride = true) {
                HomeScreen(
                    state = sampleChargingState(),
                    onTemperatureClick = {},
                    onVoltageClick = {},
                    onCurrentClick = {},
                    onWattageClick = {},
                    onDischargeClick = {},
                    onHealthClick = {},
                )
            }
        }
        composeRule.onRoot().captureRoboImage()
    }

    @Test
    fun captureHomeDischargingDark() {
        composeRule.setContent {
            CellSenseTheme(themeMode = CellSenseThemeMode.DARK, reducedMotionOverride = true) {
                HomeScreen(
                    state = sampleDischargingState(),
                    onTemperatureClick = {},
                    onVoltageClick = {},
                    onCurrentClick = {},
                    onWattageClick = {},
                    onDischargeClick = {},
                    onHealthClick = {},
                )
            }
        }
        composeRule.onRoot().captureRoboImage()
    }

    @Test
    fun captureHomeFullDark() {
        composeRule.setContent {
            CellSenseTheme(themeMode = CellSenseThemeMode.DARK, reducedMotionOverride = true) {
                HomeScreen(
                    state = sampleChargingState().copy(
                        levelPercent = 100,
                        isFull = true,
                        status = ChargeStatus.FULL,
                        currentMa = 40,
                        powerWatts = 0.2f,
                        timeToFullMs = null,
                    ),
                    onTemperatureClick = {},
                    onVoltageClick = {},
                    onCurrentClick = {},
                    onWattageClick = {},
                    onDischargeClick = {},
                    onHealthClick = {},
                )
            }
        }
        composeRule.onRoot().captureRoboImage()
    }

    private fun sampleChargingState() = HomeUiState(
        isLoading = false,
        levelPercent = 72,
        status = ChargeStatus.CHARGING,
        isCharging = true,
        temperatureCelsius = 34.6f,
        voltageMv = 4180,
        currentMa = 2350,
        powerWatts = 9.8f,
        chargeRatePctPerMin = 0.8f,
        timeToFullMs = 35 * 60_000L,
        estimatedTotalLifeMs = 30 * 3_600_000L,
        estimatedScreenOnLeftMs = 460 * 60_000L,
        healthPercent = 91,
        healthTier = BatteryHealthTier.GOOD,
        estimatedCapMah = 4550,
        designCapMah = 5000,
        powerByLevelPoints = persistentListOf(
            ChartPoint(0f, 11f),
            ChartPoint(0.35f, 18.2f),
            ChartPoint(0.72f, 9.8f),
        ),
        powerByLevelProjectedTail = persistentListOf(
            ChartPoint(0.72f, 9.8f),
            ChartPoint(1f, 1.5f),
        ),
        peakPowerWatts = 18.2f,
        peakPowerLevelPct = 35,
        profilePowerPoints = persistentListOf(
            ChartPoint(0f, 12f),
            ChartPoint(0.35f, 18.2f),
            ChartPoint(1f, 9.8f),
        ),
        profileTempPoints = persistentListOf(
            ChartPoint(0f, 29f),
            ChartPoint(0.35f, 38.4f),
            ChartPoint(1f, 34.6f),
        ),
        profilePeakTempC = 38.4f,
        profilePeakTempLevelPct = 35,
        profileStartTimeLabel = "21:42",
        profileMidTimeLabel = "+25 min",
        profileDurationMs = 48 * 60_000L,
        profileAvgWatts = 11.4f,
    )

    private fun sampleDischargingState() = HomeUiState(
        isLoading = false,
        levelPercent = 58,
        status = ChargeStatus.DISCHARGING,
        isCharging = false,
        temperatureCelsius = 31.8f,
        voltageMv = 3890,
        currentMa = -680,
        powerWatts = 2.6f,
        drainRatePctPerHour = 4.2f,
        estimatedTotalLifeMs = 26 * 3_600_000L,
        estimatedScreenOnLeftMs = 375 * 60_000L,
        healthPercent = 91,
        healthTier = BatteryHealthTier.GOOD,
        estimatedCapMah = 4550,
        designCapMah = 5000,
        powerByLevelPoints = persistentListOf(
            ChartPoint(0f, 3.6f),
            ChartPoint(0.22f, 3.2f),
            ChartPoint(0.42f, 2.6f),
        ),
        powerByLevelProjectedTail = persistentListOf(
            ChartPoint(0.42f, 2.6f),
            ChartPoint(1f, 2.1f),
        ),
        powerByLevelMaxWatts = 8f,
        avgPowerWatts = 2.9f,
        screenOnAvgPowerWatts = 3.4f,
        profilePowerPoints = persistentListOf(
            ChartPoint(0f, 4.1f),
            ChartPoint(0.5f, 2.8f),
            ChartPoint(1f, 2.6f),
        ),
        profileTempPoints = persistentListOf(
            ChartPoint(0f, 32.1f),
            ChartPoint(0.5f, 31.6f),
            ChartPoint(1f, 31.8f),
        ),
        profilePowerMaxWatts = 8f,
        profileStartTimeLabel = "14:15",
        profileMidTimeLabel = "+2 hr",
        profileDurationMs = 222 * 60_000L,
        profileLevelDeltaPct = -19,
    )
}
