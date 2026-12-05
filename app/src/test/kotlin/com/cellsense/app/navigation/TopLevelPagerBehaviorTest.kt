package com.cellsense.app.navigation

import androidx.activity.ComponentActivity
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.Text
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.cellsense.core.designsystem.theme.CellSenseTheme
import com.cellsense.core.designsystem.theme.CellSenseThemeMode
import kotlinx.coroutines.launch
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class TopLevelPagerBehaviorTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun `horizontal swipe and bottom bar clicks transition sequentially across all four tabs`() {
        composeRule.setContent {
            CellSenseTheme(themeMode = CellSenseThemeMode.DARK, reducedMotionOverride = false) {
                val pagerState = rememberPagerState(initialPage = 0, pageCount = { TopLevelTab.entries.size })
                val scope = rememberCoroutineScope()
                val selectedTab = TopLevelTab.entries.getOrElse(pagerState.targetPage) { TopLevelTab.HOME }

                Column(modifier = Modifier.fillMaxSize()) {
                    TopLevelTabsPager(
                        pagerState = pagerState,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("top_level_pager"),
                        homeContent = {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Text("Page Home")
                            }
                        },
                        historyContent = {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Text("Page History")
                            }
                        },
                        usageContent = {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Text("Page Usage")
                            }
                        },
                        settingsContent = {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Text("Page Settings")
                            }
                        },
                    )
                    CellSenseBottomNavBar(
                        selectedRoute = selectedTab.route,
                        isCharging = true,
                        onTabSelected = { route ->
                            val target = TopLevelTab.entries.first { it.route == route }
                            scope.launch {
                                pagerState.animateScrollToPage(
                                    page = target.ordinal,
                                    animationSpec = tween(durationMillis = 320, easing = FastOutSlowInEasing),
                                )
                            }
                        },
                    )
                }
            }
        }

        // Start on Home, swipe left -> History -> Usage -> Settings
        composeRule.onNodeWithText("Page Home").assertIsDisplayed()

        composeRule.onNodeWithTag("top_level_pager").performTouchInput { swipeLeft() }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Page History").assertIsDisplayed()
        composeRule.onNodeWithText("History").assertIsSelected()

        composeRule.onNodeWithTag("top_level_pager").performTouchInput { swipeLeft() }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Page Usage").assertIsDisplayed()
        composeRule.onNodeWithText("Usage").assertIsSelected()

        composeRule.onNodeWithTag("top_level_pager").performTouchInput { swipeLeft() }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Page Settings").assertIsDisplayed()
        composeRule.onNodeWithText("Settings").assertIsSelected()

        // Swipe right continuously: Settings -> Usage -> History -> Home
        composeRule.onNodeWithTag("top_level_pager").performTouchInput { swipeRight() }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Page Usage").assertIsDisplayed()

        composeRule.onNodeWithTag("top_level_pager").performTouchInput { swipeRight() }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Page History").assertIsDisplayed()

        composeRule.onNodeWithTag("top_level_pager").performTouchInput { swipeRight() }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Page Home").assertIsDisplayed()

        // Bottom bar clicks animate smoothly forward and backward
        composeRule.onNodeWithText("Settings").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Page Settings").assertIsDisplayed()

        composeRule.onNodeWithText("Home").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Page Home").assertIsDisplayed()
    }
}
