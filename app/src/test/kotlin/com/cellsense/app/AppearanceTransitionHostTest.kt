package com.cellsense.app

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.ui.NavDisplay
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.cellsense.app.navigation.HomeRoute
import com.cellsense.core.designsystem.theme.CellSenseTheme
import com.cellsense.core.designsystem.theme.CellSenseThemeMode
import com.cellsense.core.model.AppLanguage
import com.cellsense.core.model.ThemePreference
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class AppearanceTransitionHostTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun `language and theme toggles never capture stale Frame-0 lambdas and always use expected bgDark or bgLight overlay`() {
        var languageState by mutableStateOf(AppLanguage.ENGLISH)
        var themeState by mutableStateOf(ThemePreference.DARK)
        var systemDarkState by mutableStateOf(true)
        var latestBarsDark = true

        composeRule.mainClock.autoAdvance = false

        composeRule.setContent {
            val darkTheme = when (themeState) {
                ThemePreference.SYSTEM -> systemDarkState
                ThemePreference.DARK -> true
                ThemePreference.LIGHT -> false
            }
            val themeMode = when (themeState) {
                ThemePreference.SYSTEM -> CellSenseThemeMode.SYSTEM
                ThemePreference.DARK -> CellSenseThemeMode.DARK
                ThemePreference.LIGHT -> CellSenseThemeMode.LIGHT
            }

            CellSenseTheme(themeMode = themeMode, reducedMotionOverride = false) {
                AppearanceTransitionHost(
                    currentLanguage = languageState,
                    currentTheme = themeState,
                    darkTheme = darkTheme,
                    systemDark = systemDarkState,
                    reducedMotion = false,
                    holdDurationMs = 200L,
                    onApplyLanguage = { languageState = it },
                    onApplyTheme = { themeState = it },
                    onEffectiveSystemBarsDarkChanged = { latestBarsDark = it },
                ) { requestLang, requestTheme ->
                    // Mimic CellSenseAppShell's remember(backStack) wrapper with rememberUpdatedState
                    val backStack = rememberNavBackStack(HomeRoute)
                    val latestReqLang by rememberUpdatedState(requestLang)
                    val latestReqTheme by rememberUpdatedState(requestTheme)
                    val provider = remember(backStack) {
                        entryProvider<NavKey> {
                            entry<HomeRoute> {
                                Column {
                                    Button(onClick = { latestReqLang(AppLanguage.ENGLISH) }) {
                                        Text("btn_en")
                                    }
                                    Button(onClick = { latestReqLang(AppLanguage.INDONESIAN) }) {
                                        Text("btn_id")
                                    }
                                    Button(onClick = { latestReqTheme(ThemePreference.SYSTEM) }) {
                                        Text("btn_sys")
                                    }
                                    Button(onClick = { latestReqTheme(ThemePreference.DARK) }) {
                                        Text("btn_dark")
                                    }
                                    Button(onClick = { latestReqTheme(ThemePreference.LIGHT) }) {
                                        Text("btn_light")
                                    }
                                }
                            }
                        }
                    }
                    NavDisplay(backStack = backStack, onBack = {}, entryProvider = provider)
                }
            }
        }

        // Simulate async DataStore updating preferences after Frame 0 while NavEntryProvider stays cached
        composeRule.runOnIdle {
            languageState = AppLanguage.INDONESIAN
            themeState = ThemePreference.LIGHT
        }
        composeRule.mainClock.advanceTimeByFrame()

        // 1. Tapping already-selected Indonesian in Light must NOT show any overlay
        composeRule.onNodeWithText("btn_id").performClick()
        composeRule.mainClock.advanceTimeBy(100L)
        assertEquals(0, composeRule.onAllNodesWithTag("transition_overlay_dark").fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodesWithTag("transition_overlay_light").fetchSemanticsNodes().size)

        // 2. Tapping already-selected Light must NOT show any overlay
        composeRule.onNodeWithText("btn_light").performClick()
        composeRule.mainClock.advanceTimeBy(100L)
        assertEquals(0, composeRule.onAllNodesWithTag("transition_overlay_light").fetchSemanticsNodes().size)

        // 3. Tapping English while in Light + Indonesian MUST show bgLight overlay & change language to English
        composeRule.onNodeWithText("btn_en").performClick()
        composeRule.mainClock.advanceTimeBy(250L)
        composeRule.onNodeWithTag("transition_overlay_light").assertIsDisplayed()
        composeRule.mainClock.advanceTimeBy(500L)
        composeRule.waitForIdle()
        assertEquals(AppLanguage.ENGLISH, languageState)
        assertEquals(0, composeRule.onAllNodesWithTag("transition_overlay_light").fetchSemanticsNodes().size)

        // 4. Tapping Dark while in Light MUST show bgDark overlay & change theme to Dark
        composeRule.onNodeWithText("btn_dark").performClick()
        composeRule.mainClock.advanceTimeBy(250L)
        composeRule.onNodeWithTag("transition_overlay_dark").assertIsDisplayed()
        assertEquals(true, latestBarsDark)
        composeRule.mainClock.advanceTimeBy(500L)
        composeRule.waitForIdle()
        assertEquals(ThemePreference.DARK, themeState)

        // 5. Tapping Light while in Dark MUST show bgLight overlay & change theme to Light
        composeRule.onNodeWithText("btn_light").performClick()
        composeRule.mainClock.advanceTimeBy(250L)
        composeRule.onNodeWithTag("transition_overlay_light").assertIsDisplayed()
        assertEquals(false, latestBarsDark)
        composeRule.mainClock.advanceTimeBy(500L)
        composeRule.waitForIdle()
        assertEquals(ThemePreference.LIGHT, themeState)

        // 6. Tapping System while in Light (and OS is Dark) MUST show bgDark overlay & change theme to SYSTEM
        composeRule.onNodeWithText("btn_sys").performClick()
        composeRule.mainClock.advanceTimeBy(250L)
        composeRule.onNodeWithTag("transition_overlay_dark").assertIsDisplayed()
        composeRule.mainClock.advanceTimeBy(500L)
        composeRule.waitForIdle()
        assertEquals(ThemePreference.SYSTEM, themeState)
    }
}
