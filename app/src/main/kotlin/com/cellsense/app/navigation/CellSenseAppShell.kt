package com.cellsense.app.navigation

import androidx.activity.compose.BackHandler
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import com.cellsense.core.designsystem.icons.CellSenseIcons
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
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
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import com.cellsense.core.common.navigation.WidgetDeepLinkTarget
import com.cellsense.core.designsystem.theme.CellSenseMotion
import com.cellsense.core.designsystem.theme.CellSenseTheme
import com.cellsense.core.model.AppLanguage
import com.cellsense.core.model.CurrentDirectionMode
import com.cellsense.core.model.ThemePreference
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.sign
import com.cellsense.feature.history.HistoryRoute as FeatureHistoryRoute
import com.cellsense.feature.home.HomeRoute
import com.cellsense.feature.metrics.ElectricCurrentRoute
import com.cellsense.feature.metrics.TemperatureRoute
import com.cellsense.feature.metrics.VoltageRoute
import com.cellsense.feature.metrics.WattageRoute
import com.cellsense.feature.sessions.DischargeRoute as FeatureDischargeRoute
import com.cellsense.feature.sessions.HealthRoute as FeatureHealthRoute
import com.cellsense.feature.settings.SettingsRoute as FeatureSettingsRoute
import com.cellsense.feature.usage.AppUsageDetailRoute as FeatureAppUsageDetailRoute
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
    pendingDeepLinkTarget: WidgetDeepLinkTarget? = null,
    onDeepLinkConsumed: () -> Unit = {},
    onSelectLanguageOverride: ((AppLanguage) -> Unit)? = null,
    onSelectThemeOverride: ((ThemePreference) -> Unit)? = null,
) {
    val backStack = rememberNavBackStack(HomeRoute)
    val pagerState = rememberPagerState(initialPage = 0, pageCount = { TopLevelTab.entries.size })
    val coroutineScope = rememberCoroutineScope()
    val reducedMotion = CellSenseTheme.isReducedMotion
    val colors = CellSenseTheme.colors

    fun animateToTab(tab: TopLevelTab) {
        val current = pagerState.currentPage
        if (current == tab.ordinal) return
        coroutineScope.launch {
            if (reducedMotion) {
                pagerState.scrollToPage(tab.ordinal)
            } else {
                val distance = tab.ordinal - current
                if (abs(distance) > 1) {
                    pagerState.scrollToPage(tab.ordinal - distance.sign)
                }
                pagerState.animateScrollToPage(
                    page = tab.ordinal,
                    animationSpec = tween(
                        durationMillis = DETAIL_SLIDE_DURATION_MS,
                        easing = CellSenseMotion.EaseOut,
                    ),
                )
            }
        }
    }

    fun navigateTo(key: CellSenseNavKey) {
        if (backStack.lastOrNull() != key) {
            backStack.add(key)
        }
    }

    LaunchedEffect(pendingDeepLinkTarget) {
        val target = pendingDeepLinkTarget ?: return@LaunchedEffect
        while (backStack.size > 1) {
            backStack.removeAt(backStack.lastIndex)
        }
        when (target) {
            WidgetDeepLinkTarget.HOME -> pagerState.scrollToPage(TopLevelTab.HOME.ordinal)
            WidgetDeepLinkTarget.HISTORY -> pagerState.scrollToPage(TopLevelTab.HISTORY.ordinal)
            WidgetDeepLinkTarget.USAGE -> pagerState.scrollToPage(TopLevelTab.USAGE.ordinal)
            WidgetDeepLinkTarget.SETTINGS -> pagerState.scrollToPage(TopLevelTab.SETTINGS.ordinal)
            WidgetDeepLinkTarget.VOLTAGE -> navigateTo(VoltageRoute)
            WidgetDeepLinkTarget.CURRENT_CHARGING -> navigateTo(CurrentRoute(CurrentDirectionMode.CHARGING))
            WidgetDeepLinkTarget.CURRENT_DISCHARGING -> navigateTo(CurrentRoute(CurrentDirectionMode.DISCHARGING))
            WidgetDeepLinkTarget.WATTAGE -> navigateTo(WattageRoute)
            WidgetDeepLinkTarget.TEMPERATURE -> navigateTo(TemperatureRoute)
            WidgetDeepLinkTarget.DISCHARGE -> navigateTo(DischargeRoute())
            WidgetDeepLinkTarget.HEALTH -> navigateTo(HealthRoute)
        }
        onDeepLinkConsumed()
    }

    val latestIsCharging by rememberUpdatedState(isCharging)
    val latestOnSelectLanguage by rememberUpdatedState(onSelectLanguageOverride)
    val latestOnSelectTheme by rememberUpdatedState(onSelectThemeOverride)
    val hasLanguageOverride = onSelectLanguageOverride != null
    val hasThemeOverride = onSelectThemeOverride != null

    val detailDurationMs = if (reducedMotion) 0 else DETAIL_SLIDE_DURATION_MS
    val navEntryProvider = remember(backStack, hasLanguageOverride, hasThemeOverride) {
        entryProvider<NavKey> {
            entry<HomeRoute> {
                val canReturnToHome by remember {
                    derivedStateOf { pagerState.currentPage != 0 }
                }
                val isHomeVisible by remember {
                    derivedStateOf {
                        backStack.lastOrNull() == HomeRoute &&
                            pagerState.settledPage == TopLevelTab.HOME.ordinal
                    }
                }
                val isHistoryVisible by remember {
                    derivedStateOf {
                        backStack.lastOrNull() == HomeRoute &&
                            pagerState.settledPage == TopLevelTab.HISTORY.ordinal
                    }
                }
                val isUsageVisible by remember {
                    derivedStateOf {
                        backStack.lastOrNull() == HomeRoute &&
                            pagerState.settledPage == TopLevelTab.USAGE.ordinal
                    }
                }

                BackHandler(enabled = canReturnToHome) {
                    animateToTab(TopLevelTab.HOME)
                }

                Scaffold(
                    modifier = Modifier.fillMaxSize(),
                    containerColor = colors.background,
                    contentWindowInsets = WindowInsets(0, 0, 0, 0),
                    bottomBar = {
                        CellSenseBottomNavBar(
                            selectedRouteProvider = {
                                TopLevelTab.entries.getOrElse(pagerState.targetPage) { TopLevelTab.HOME }.route
                            },
                            isCharging = latestIsCharging,
                            onTabSelected = { targetRoute ->
                                TopLevelTab.entries.firstOrNull { it.route == targetRoute }?.let(::animateToTab)
                            },
                        )
                    },
                ) { innerPadding ->
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding),
                    ) {
                        TopLevelTabsPager(
                            pagerState = pagerState,
                            homeContent = {
                                HomeRoute(
                                    onOpenTemperature = { navigateTo(TemperatureRoute) },
                                    onOpenVoltage = { navigateTo(VoltageRoute) },
                                    onOpenCurrent = { mode -> navigateTo(CurrentRoute(mode)) },
                                    onOpenWattage = { navigateTo(WattageRoute) },
                                    onOpenDischarge = { navigateTo(DischargeRoute()) },
                                    onOpenHealth = { navigateTo(HealthRoute) },
                                    isVisible = isHomeVisible,
                                )
                            },
                            historyContent = { FeatureHistoryRoute(isVisible = isHistoryVisible) },
                            usageContent = {
                                FeatureUsageRoute(
                                    isVisible = isUsageVisible,
                                    onOpenAppDetail = { row, epochDay ->
                                        navigateTo(
                                            AppUsageDetailRoute(
                                                packageName = row.packageName,
                                                initialEpochDay = epochDay,
                                                appLabelHint = row.appLabel,
                                                bucketKindName = row.bucketKind.name,
                                            ),
                                        )
                                    },
                                )
                            },
                            settingsContent = {
                                FeatureSettingsRoute(
                                    onLanguageSelectedOverride = if (hasLanguageOverride) {
                                        { lang -> latestOnSelectLanguage?.invoke(lang) }
                                    } else {
                                        null
                                    },
                                    onThemeSelectedOverride = if (hasThemeOverride) {
                                        { theme -> latestOnSelectTheme?.invoke(theme) }
                                    } else {
                                        null
                                    },
                                )
                            },
                        )
                    }
                }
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
            entry<AppUsageDetailRoute> { key ->
                val isDetailVisible by remember {
                    derivedStateOf { backStack.lastOrNull() == key }
                }
                FeatureAppUsageDetailRoute(
                    packageName = key.packageName,
                    initialEpochDay = key.initialEpochDay,
                    appLabelHint = key.appLabelHint,
                    bucketKindName = key.bucketKindName,
                    isVisible = isDetailVisible,
                    onBackClick = {
                        if (backStack.size > 1) backStack.removeAt(backStack.lastIndex)
                    },
                )
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.background),
        contentAlignment = Alignment.TopCenter,
    ) {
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
            predictivePopTransitionSpec = { _ -> detailPredictivePopTransform(detailDurationMs) },
            entryDecorators = listOf(
                rememberSaveableStateHolderNavEntryDecorator(),
                rememberViewModelStoreNavEntryDecorator(),
            ),
            entryProvider = navEntryProvider,
        )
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
    var beyondPageCount by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        withFrameNanos {}
        delay(DETAIL_SLIDE_DURATION_MS.toLong())
        beyondPageCount = 1
    }

    HorizontalPager(
        state = pagerState,
        modifier = modifier.fillMaxSize(),
        beyondViewportPageCount = beyondPageCount,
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
    selectedRouteProvider: () -> CellSenseNavKey,
    isCharging: Boolean,
    onTabSelected: (CellSenseNavKey) -> Unit,
) {
    val colors = CellSenseTheme.colors
    val selectedRoute = selectedRouteProvider()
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
                .height(68.dp)
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TopLevelTab.entries.forEach { tab ->
                val isSelected = selectedRoute == tab.route
                val icon: ImageVector = when (tab) {
                    TopLevelTab.HOME -> when {
                        isSelected && isCharging -> CellSenseIcons.Filled.BatteryChargingFull
                        isSelected && !isCharging -> CellSenseIcons.Filled.Battery5Bar
                        !isSelected && isCharging -> CellSenseIcons.Outlined.BatteryChargingFull
                        else -> CellSenseIcons.Outlined.Battery5Bar
                    }
                    TopLevelTab.HISTORY -> if (isSelected) CellSenseIcons.AutoMirrored.Filled.ShowChart else CellSenseIcons.AutoMirrored.Outlined.ShowChart
                    TopLevelTab.USAGE -> if (isSelected) CellSenseIcons.Filled.BarChart else CellSenseIcons.Outlined.BarChart
                    TopLevelTab.SETTINGS -> if (isSelected) CellSenseIcons.Filled.Settings else CellSenseIcons.Outlined.Settings
                }
                val activeIndicatorColor = colors.surfaceRaised
                val activeIconTint = if (tab == TopLevelTab.HOME && isCharging) {
                    colors.charge
                } else if (tab == TopLevelTab.HOME) {
                    colors.discharge
                } else {
                    colors.onSurface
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
                            .width(56.dp)
                            .height(30.dp)
                            .clip(CellSenseTheme.shapes.control)
                            .background(if (isSelected) activeIndicatorColor else Color.Transparent)
                            .then(
                                if (isSelected) {
                                    Modifier.border(1.dp, colors.outline, CellSenseTheme.shapes.control)
                                } else {
                                    Modifier
                                },
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = if (isSelected) activeIconTint else colors.onSurfaceMuted,
                            modifier = Modifier.size(19.dp),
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

internal const val DETAIL_SLIDE_DURATION_MS = CellSenseMotion.DETAIL_SLIDE_MS

internal fun detailPushTransform(durationMs: Int): ContentTransform = ContentTransform(
    targetContentEnter = slideInHorizontally(
        animationSpec = tween(durationMillis = durationMs, easing = CellSenseMotion.EaseOut),
    ) { width -> width },
    initialContentExit = slideOutHorizontally(
        animationSpec = tween(durationMillis = durationMs, easing = CellSenseMotion.EaseOut),
    ) { width -> -width / 4 },
    targetContentZIndex = 1f,
)

internal fun detailPopTransform(durationMs: Int): ContentTransform = ContentTransform(
    targetContentEnter = slideInHorizontally(
        animationSpec = tween(durationMillis = durationMs, easing = CellSenseMotion.EaseOut),
    ) { width -> -width / 4 },
    initialContentExit = slideOutHorizontally(
        animationSpec = tween(durationMillis = durationMs, easing = CellSenseMotion.EaseOut),
    ) { width -> width },
    targetContentZIndex = 0f,
)

internal fun detailPredictivePopTransform(durationMs: Int): ContentTransform = ContentTransform(
    targetContentEnter = slideInHorizontally(
        animationSpec = tween(durationMillis = durationMs, easing = LinearEasing),
    ) { width -> -width / 4 },
    initialContentExit = slideOutHorizontally(
        animationSpec = tween(durationMillis = durationMs, easing = LinearEasing),
    ) { width -> width },
    targetContentZIndex = 0f,
)
