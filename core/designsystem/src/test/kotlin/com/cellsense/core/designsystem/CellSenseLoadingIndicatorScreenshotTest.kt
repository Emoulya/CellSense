package com.cellsense.core.designsystem

import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.cellsense.core.designsystem.components.CellSenseLoadingIndicator
import com.cellsense.core.designsystem.theme.CellSenseTheme
import com.cellsense.core.designsystem.theme.CellSenseThemeMode
import com.cellsense.core.designsystem.theme.DarkCellSenseColors
import com.cellsense.core.designsystem.theme.LightCellSenseColors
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
class CellSenseLoadingIndicatorScreenshotTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun captureLoaderBgDarkPulsePeak() {
        composeRule.setContent {
            CellSenseTheme(themeMode = CellSenseThemeMode.DARK, reducedMotionOverride = true) {
                Box(
                    modifier = Modifier
                        .size(220.dp)
                        .background(DarkCellSenseColors.background),
                    contentAlignment = Alignment.Center,
                ) {
                    CellSenseLoadingIndicator(
                        isDarkBackdrop = true,
                        accessibilityLabel = "Loading",
                        animate = false,
                        staticProgress = 0.52f,
                    )
                }
            }
        }
        composeRule.onRoot().captureRoboImage()
    }

    @Test
    fun captureLoaderBgLightPulsePeak() {
        composeRule.setContent {
            CellSenseTheme(themeMode = CellSenseThemeMode.LIGHT, reducedMotionOverride = true) {
                Box(
                    modifier = Modifier
                        .size(220.dp)
                        .background(LightCellSenseColors.background),
                    contentAlignment = Alignment.Center,
                ) {
                    CellSenseLoadingIndicator(
                        isDarkBackdrop = false,
                        accessibilityLabel = "Loading",
                        animate = false,
                        staticProgress = 0.52f,
                    )
                }
            }
        }
        composeRule.onRoot().captureRoboImage()
    }
}
