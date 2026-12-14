package com.cellsense.feature.settings

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.cellsense.core.designsystem.theme.CellSenseTheme
import com.cellsense.core.designsystem.theme.CellSenseThemeMode
import com.cellsense.core.model.UserPreferences
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class SettingsScreenBehaviorTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun `clicking Clear charge history opens confirmation dialog and triggers callback`() {
        var clearedCalls = 0
        composeRule.setContent {
            CellSenseTheme(themeMode = CellSenseThemeMode.DARK, reducedMotionOverride = true) {
                SettingsScreen(
                    state = SettingsUiState(preferences = UserPreferences(), chargeSessionCount = 6),
                    onSelectLanguage = {},
                    onSelectTemperatureUnit = {},
                    onSelectTheme = {},
                    onToggleBackgroundMonitor = {},
                    onSetDesignCapacityOverride = {},
                    onSelectDualCellMultiplier = {},
                    onSelectCurrentScaleMode = {},
                    onSelectCurrentPolarityMode = {},
                    onClearChargeHistory = { clearedCalls += 1 },
                )
            }
        }

        composeRule.onNodeWithText("Clear charge history").performScrollTo().performClick()
        composeRule.onNodeWithText("Clear charge history?").assertIsDisplayed()
        composeRule.onNodeWithText("Clear").performClick()

        assertEquals(1, clearedCalls)
    }

    @Test
    fun `when chargeSessionCount is zero clicking Clear charge history is disabled`() {
        var clearedCalls = 0
        composeRule.setContent {
            CellSenseTheme(themeMode = CellSenseThemeMode.DARK, reducedMotionOverride = true) {
                SettingsScreen(
                    state = SettingsUiState(preferences = UserPreferences(), chargeSessionCount = 0),
                    onSelectLanguage = {},
                    onSelectTemperatureUnit = {},
                    onSelectTheme = {},
                    onToggleBackgroundMonitor = {},
                    onSetDesignCapacityOverride = {},
                    onSelectDualCellMultiplier = {},
                    onSelectCurrentScaleMode = {},
                    onSelectCurrentPolarityMode = {},
                    onClearChargeHistory = { clearedCalls += 1 },
                )
            }
        }

        composeRule.onNodeWithText("No saved sessions").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Clear charge history").performClick()
        composeRule.onNodeWithText("Clear charge history?").assertDoesNotExist()
        assertEquals(0, clearedCalls)
    }

    @Test
    fun `telemetry and access shows battery optimization and notification statuses and handles clicks`() {
        var batteryClicks = 0
        var notificationClicks = 0
        composeRule.setContent {
            CellSenseTheme(themeMode = CellSenseThemeMode.DARK, reducedMotionOverride = true) {
                SettingsScreen(
                    state = SettingsUiState(
                        preferences = UserPreferences(),
                        hasUsagePermission = true,
                        isIgnoringBatteryOptimizations = false,
                        hasNotificationPermission = false,
                    ),
                    onSelectLanguage = {},
                    onSelectTemperatureUnit = {},
                    onSelectTheme = {},
                    onToggleBackgroundMonitor = {},
                    onSetDesignCapacityOverride = {},
                    onSelectDualCellMultiplier = {},
                    onSelectCurrentScaleMode = {},
                    onSelectCurrentPolarityMode = {},
                    onBatteryOptimizationClick = { batteryClicks += 1 },
                    onNotificationPermissionClick = { notificationClicks += 1 },
                )
            }
        }

        composeRule.onNodeWithText("Background battery").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Configure").assertIsDisplayed().performClick()
        composeRule.onNodeWithText("Notification permission").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Allow").assertIsDisplayed().performClick()

        assertEquals(1, batteryClicks)
        assertEquals(1, notificationClicks)
    }
}
