package com.cellsense.feature.home

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.cellsense.core.designsystem.theme.CellSenseTheme
import com.cellsense.core.designsystem.theme.CellSenseThemeMode
import com.cellsense.core.model.ChargeStatus
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class HomeScreenBehaviorTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun `battery optimization alert card invokes fix and dismiss callbacks`() {
        var fixCalls = 0
        var dismissCalls = 0
        composeRule.setContent {
            CellSenseTheme(themeMode = CellSenseThemeMode.DARK, reducedMotionOverride = true) {
                HomeScreen(
                    state = HomeUiState(
                        isLoading = false,
                        showBatteryOptimizationAlert = true,
                        isIgnoringBatteryOptimizations = false,
                        levelPercent = 72,
                        status = ChargeStatus.DISCHARGING,
                    ),
                    onTemperatureClick = {},
                    onVoltageClick = {},
                    onCurrentClick = {},
                    onWattageClick = {},
                    onDischargeClick = {},
                    onHealthClick = {},
                    onConfigureBatteryOptimizationClick = { fixCalls += 1 },
                    onDismissBatteryOptimizationAlert = { dismissCalls += 1 },
                )
            }
        }

        composeRule.onNodeWithText("Unrestricted battery recommended").assertIsDisplayed()
        composeRule.onNodeWithText("Fix now").assertIsDisplayed().performClick()
        composeRule.onNodeWithText("Later").assertIsDisplayed().performClick()

        assertEquals(1, fixCalls)
        assertEquals(1, dismissCalls)
    }

    @Test
    fun `battery optimization alert card is hidden when disabled in state`() {
        composeRule.setContent {
            CellSenseTheme(themeMode = CellSenseThemeMode.DARK, reducedMotionOverride = true) {
                HomeScreen(
                    state = HomeUiState(
                        isLoading = false,
                        showBatteryOptimizationAlert = false,
                        isIgnoringBatteryOptimizations = true,
                        levelPercent = 72,
                        status = ChargeStatus.DISCHARGING,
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

        composeRule.onNodeWithText("Unrestricted battery recommended").assertDoesNotExist()
    }
}
