package com.cellsense.core.designsystem

import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.test.assertRangeInfoEquals
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.cellsense.core.designsystem.components.SegmentedBatteryGauge
import com.cellsense.core.designsystem.theme.CellSenseTheme
import com.cellsense.core.designsystem.theme.CellSenseThemeMode
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class SegmentedBatteryGaugeTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun `charging gauge advances wave animation cleanly without losing progress semantics`() {
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            CellSenseTheme(themeMode = CellSenseThemeMode.DARK, reducedMotionOverride = false) {
                SegmentedBatteryGauge(
                    levelPercent = 72f,
                    fillColor = CellSenseTheme.colors.chargeFill,
                    accessibilityLabel = "72%",
                    isCharging = true,
                )
            }
        }

        composeRule.mainClock.advanceTimeBy(450L)
        composeRule.mainClock.advanceTimeBy(950L)
        composeRule.onNodeWithContentDescription("72%")
            .assertRangeInfoEquals(ProgressBarRangeInfo(72f, 0f..100f, 20))
    }
}
