package com.cellsense.feature.settings

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.cellsense.core.designsystem.theme.CellSenseTheme
import com.cellsense.core.designsystem.theme.CellSenseThemeMode
import com.cellsense.core.model.DeviceCalibration
import com.cellsense.core.model.UserPreferences
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = RobolectricDeviceQualifiers.Pixel5)
class SettingsScreenshotTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun captureSettingsDark() {
        composeRule.setContent {
            CellSenseTheme(themeMode = CellSenseThemeMode.DARK, reducedMotionOverride = true) {
                SettingsScreen(
                    state = SettingsUiState(
                        preferences = UserPreferences(calibration = DeviceCalibration(detectedDesignCapacityMah = 5_000)),
                        chargeSessionCount = 6,
                        hasUsagePermission = true,
                    ),
                    onSelectLanguage = {},
                    onSelectTemperatureUnit = {},
                    onSelectTheme = {},
                    onToggleBackgroundMonitor = {},
                    onSetDesignCapacityOverride = {},
                    onSelectDualCellMultiplier = {},
                    onSelectCurrentScaleMode = {},
                    onSelectCurrentPolarityMode = {},
                    onClearChargeHistory = {},
                )
            }
        }
        composeRule.onRoot().captureRoboImage()
    }

    @Test
    fun captureSettingsLight() {
        composeRule.setContent {
            CellSenseTheme(themeMode = CellSenseThemeMode.LIGHT, reducedMotionOverride = true) {
                SettingsScreen(
                    state = SettingsUiState(
                        preferences = UserPreferences(calibration = DeviceCalibration(detectedDesignCapacityMah = 5_000)),
                        chargeSessionCount = 6,
                        hasUsagePermission = true,
                    ),
                    onSelectLanguage = {},
                    onSelectTemperatureUnit = {},
                    onSelectTheme = {},
                    onToggleBackgroundMonitor = {},
                    onSetDesignCapacityOverride = {},
                    onSelectDualCellMultiplier = {},
                    onSelectCurrentScaleMode = {},
                    onSelectCurrentPolarityMode = {},
                    onClearChargeHistory = {},
                )
            }
        }
        composeRule.onRoot().captureRoboImage()
    }
}
