package com.cellsense.app.navigation

import androidx.activity.compose.BackHandler
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.EaseOut
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ShowChart
import androidx.compose.material.icons.automirrored.outlined.ShowChart
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Battery5Bar
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.Battery5Bar
import androidx.compose.material.icons.outlined.BatteryChargingFull
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import com.cellsense.core.designsystem.theme.CellSenseTheme
import kotlinx.coroutines.launch
import com.cellsense.feature.history.HistoryRoute as FeatureHistoryRoute
import com.cellsense.feature.home.HomeRoute
import com.cellsense.feature.metrics.ElectricCurrentRoute
import com.cellsense.feature.metrics.TemperatureRoute
import com.cellsense.feature.metrics.VoltageRoute
import com.cellsense.feature.metrics.WattageRoute
import com.cellsense.feature.sessions.DischargeRoute as FeatureDischargeRoute
import com.cellsense.feature.sessions.HealthRoute as FeatureHealthRoute
import com.cellsense.feature.settings.SettingsRoute as FeatureSettingsRoute
import com.cellsense.feature.usage.UsageRoute as FeatureUsageRoute
import com.cellsense.core.ui.R as UiR

internal enum class TopLevelTab(
    val route: CellSenseNavKey,
    val labelRes: Int,
) {
    HOME(HomeRoute, UiR.string.nav_home),
    HISTORY(HistoryRoute, UiR.string.nav_history),
    USAGE(UsageRoute, UiR.string.nav_usage),
    SETTINGS(SettingsRoute, UiR.string.nav_settings),
}

@Composable
fun CellSenseAppShell(
    isCharging: Boolean,
    modifier: Modifier = Modifier,
) {
    val backStack = rememberNavBackStack(HomeRoute)
    val pagerState = rememberPagerState(initialPage = 0, pageCount = { TopLevelTab.entries.size })
    val coroutineScope = rememberCoroutineScope()
    val reducedMotion = CellSenseTheme.isReducedMotion

    val currentKey = backStack.lastOrNull()
    val isTopLevel = currentKey == HomeRoute
    val colors = CellSenseTheme.colors
    val selectedTab = TopLevelTab.entries.getOrElse(pagerState.targetPage) { TopLevelTab.HOME }

    fun animateToTab(tab: TopLevelTab) {
        if (pagerState.currentPage == tab.ordinal) return
        coroutineScope.launch {
            if (reducedMotion) {
                pagerState.scrollToPage(tab.ordinal)
            } else {
                pagerState.animateScrollToPage(
                    page = tab.ordinal,
                    animationSpec = tween(
                        durationMillis = 320,
                        easing = FastOutSlowInEasing,
                    ),
                )
            }
        }
    }

    BackHandler(enabled = isTopLevel && pagerState.currentPage != 0) {
        animateToTab(TopLevelTab.HOME)
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = colors.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            if (isTopLevel) {
                CellSenseBottomNavBar(
                    selectedRoute = selectedTab.route,
                    isCharging = isCharging,
                    onTabSelected = { targetRoute ->
                        TopLevelTab.entries.firstOrNull { it.route == targetRoute }?.let(::animateToTab)
                    },
                )
            }
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter,
        ) {
            val detailDurationMs = if (reducedMotion) 0 else DETAIL_SLIDE_DURATION_MS
            NavDisplay(
                modifier = Modifier
                    .widthIn(max = 520.dp)
                    .fillMaxSize(),
                backStack = backStack,
                onBack = {
                    if (backStack.size > 1) {
                        backStack.removeAt(backStack.lastIndex)
                    }
                },
                transitionSpec = { detailPushTransform(detailDurationMs) },
                popTransitionSpec = { detailPopTransform(detailDurationMs) },
                predictivePopTransitionSpec = { _ -> detailPopTransform(detailDurationMs) },
                entryDecorators = listOf(
                    rememberSaveableStateHolderNavEntryDecorator(),
                    rememberViewModelStoreNavEntryDecorator(),
                ),
                entryProvider = entryProvider {
                    entry<HomeRoute> {
                        TopLevelTabsPager(
                            pagerState = pagerState,
                            homeContent = {
                                HomeRoute(
                                    onOpenTemperature = { backStack.add(TemperatureRoute) },
                                    onOpenVoltage = { backStack.add(VoltageRoute) },
                                    onOpenCurrent = { mode -> backStack.add(CurrentRoute(mode)) },
                                    onOpenWattage = { backStack.add(WattageRoute) },
                                    onOpenDischarge = { backStack.add(DischargeRoute()) },
                                    onOpenHealth = { backStack.add(HealthRoute) },
                                )
                            },
                            historyContent = { FeatureHistoryRoute() },
                            usageContent = { FeatureUsageRoute() },
                            settingsContent = { FeatureSettingsRoute() },
                        )
                    }
                    entry<HistoryRoute> {
                        FeatureHistoryRoute()
                    }
                    entry<UsageRoute> {
                        FeatureUsageRoute()
                    }
                    entry<SettingsRoute> {
                        FeatureSettingsRoute()
                    }
                    entry<VoltageRoute> {
                        VoltageRoute(
                            onBackClick = {
                                if (backStack.size > 1) backStack.removeAt(backStack.lastIndex)
                            },
                        )
                    }
                    entry<CurrentRoute> { key ->
                        ElectricCurrentRoute(
                            initialMode = key.initialMode,
                            onBackClick = {
                                if (backStack.size > 1) backStack.removeAt(backStack.lastIndex)
                            },
                            onOpenSettings = {
                                while (backStack.size > 1) {
                                    backStack.removeAt(backStack.lastIndex)
                                }
                                coroutineScope.launch {
                                    pagerState.scrollToPage(TopLevelTab.SETTINGS.ordinal)
                                }
                            },
                        )
                    }
                    entry<WattageRoute> {
                        WattageRoute(
                            onBackClick = {
                                if (backStack.size > 1) backStack.removeAt(backStack.lastIndex)
                            },
                        )
                    }
                    entry<TemperatureRoute> {
                        TemperatureRoute(
                            onBackClick = {
                                if (backStack.size > 1) backStack.removeAt(backStack.lastIndex)
                            },
                        )
                    }
                    entry<DischargeRoute> { key ->
                        FeatureDischargeRoute(
                            sessionId = key.sessionId,
                            onBackClick = {
                                if (backStack.size > 1) backStack.removeAt(backStack.lastIndex)
                            },
                        )
                    }
                    entry<HealthRoute> {
                        FeatureHealthRoute(
                            onBackClick = {
                                if (backStack.size > 1) backStack.removeAt(backStack.lastIndex)
                            },
                        )
                    }
                },
            )
        }
    }
}

@Composable
internal fun TopLevelTabsPager(
    pagerState: PagerState,
    homeContent: @Composable () -> Unit,
    historyContent: @Composable () -> Unit,
    usageContent: @Composable () -> Unit,
    settingsContent: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    HorizontalPager(
        state = pagerState,
        modifier = modifier.fillMaxSize(),
        beyondViewportPageCount = 1,
        key = { page -> TopLevelTab.entries[page].route.toString() },
    ) { page ->
        when (TopLevelTab.entries[page]) {
            TopLevelTab.HOME -> homeContent()
            TopLevelTab.HISTORY -> historyContent()
            TopLevelTab.USAGE -> usageContent()
            TopLevelTab.SETTINGS -> settingsContent()
        }
    }
}

@Composable
internal fun CellSenseBottomNavBar(
    selectedRoute: CellSenseNavKey,
    isCharging: Boolean,
    onTabSelected: (CellSenseNavKey) -> Unit,
) {
    val colors = CellSenseTheme.colors
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.surface)
            .navigationBarsPadding(),
    ) {
        HorizontalDivider(thickness = 1.dp, color = colors.outline)
        Row(
            modifier = Modifier
                .widthIn(max = 520.dp)
                .align(Alignment.CenterHorizontally)
                .fillMaxWidth()
                .height(80.dp)
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TopLevelTab.entries.forEach { tab ->
                val isSelected = selectedRoute == tab.route
                val pillColor = if (tab == TopLevelTab.HOME && !isCharging) {
                    colors.discharge
                } else {
                    colors.chargeFill
                }
                val activeIconTint = if (tab == TopLevelTab.HOME && !isCharging) {
                    colors.onDischarge
                } else {
                    colors.onCharge
                }
                val icon: ImageVector = when (tab) {
                    TopLevelTab.HOME -> when {
                        isSelected && isCharging -> Icons.Filled.BatteryChargingFull
                        isSelected && !isCharging -> Icons.Filled.Battery5Bar
                        !isSelected && isCharging -> Icons.Outlined.BatteryChargingFull
                        else -> Icons.Outlined.Battery5Bar
                    }
                    TopLevelTab.HISTORY -> if (isSelected) Icons.AutoMirrored.Filled.ShowChart else Icons.AutoMirrored.Outlined.ShowChart
                    TopLevelTab.USAGE -> if (isSelected) Icons.Filled.BarChart else Icons.Outlined.BarChart
                    TopLevelTab.SETTINGS -> if (isSelected) Icons.Filled.Settings else Icons.Outlined.Settings
                }
                val interactionSource = remember { MutableInteractionSource() }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 48.dp)
                        .clickable(
                            interactionSource = interactionSource,
                            indication = null,
                            role = Role.Tab,
                            onClick = { onTabSelected(tab.route) },
                        )
                        .semantics { selected = isSelected },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
                ) {
                    Box(
                        modifier = Modifier
                            .width(64.dp)
                            .height(32.dp)
                            .clip(CellSenseTheme.shapes.chip)
                            .background(if (isSelected) pillColor else Color.Transparent),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = if (isSelected) activeIconTint else colors.onSurfaceMuted,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    Text(
                        text = stringResource(tab.labelRes),
                        style = if (isSelected) CellSenseTheme.typography.labelStrong else CellSenseTheme.typography.label,
                        color = if (isSelected) colors.onSurface else colors.onSurfaceMuted,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

private const val DETAIL_SLIDE_DURATION_MS = 350

internal fun detailPushTransform(durationMs: Int): ContentTransform = ContentTransform(
    targetContentEnter = slideInHorizontally(
        animationSpec = tween(durationMillis = durationMs, easing = EaseOut),
    ) { width -> width },
    initialContentExit = slideOutHorizontally(
        animationSpec = tween(durationMillis = durationMs, easing = EaseOut),
    ) { width -> -width },
    targetContentZIndex = 1f,
)

internal fun detailPopTransform(durationMs: Int): ContentTransform = ContentTransform(
    targetContentEnter = slideInHorizontally(
        animationSpec = tween(durationMillis = durationMs, easing = EaseOut),
    ) { width -> -width },
    initialContentExit = slideOutHorizontally(
        animationSpec = tween(durationMillis = durationMs, easing = EaseOut),
    ) { width -> width },
    targetContentZIndex = 0f,
)
