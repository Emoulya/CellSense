package com.cellsense.feature.usage

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.provider.Settings
import android.util.LruCache
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AdminPanelSettings
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cellsense.core.designsystem.components.DailyBarChart
import com.cellsense.core.designsystem.components.DailyBarEntry
import com.cellsense.core.designsystem.components.LabOutlineDivider
import com.cellsense.core.designsystem.components.LabSurfaceCard
import com.cellsense.core.designsystem.components.SegmentedPillBar
import com.cellsense.core.designsystem.theme.CellSenseTheme
import com.cellsense.core.designsystem.theme.CellSenseThemeMode
import com.cellsense.core.model.UsageSortMode
import com.cellsense.core.ui.accessibility.sectionHeading
import com.cellsense.core.ui.format.TelemetryFormatters
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.cellsense.core.ui.R as UiR

@Composable
fun UsageRoute(
    modifier: Modifier = Modifier,
    viewModel: UsageViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var skipInitialResume by remember { mutableStateOf(true) }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        if (skipInitialResume) {
            skipInitialResume = false
        } else {
            viewModel.refreshPermission()
        }
    }

    UsageScreen(
        state = state,
        onSelectDay = viewModel::selectDay,
        onSelectSortMode = viewModel::selectSortMode,
        onTogglePeriodScope = viewModel::togglePeriodScope,
        onToggleShowAll = viewModel::toggleShowAllApps,
        onGrantUsageAccessClick = { openUsageAccessSettings(context) },
        ioDispatcher = viewModel.ioDispatcher,
        modifier = modifier,
    )
}

@Composable
fun UsageScreen(
    state: UsageUiState,
    onSelectDay: (Int) -> Unit,
    onSelectSortMode: (UsageSortMode) -> Unit,
    onToggleShowAll: () -> Unit,
    onGrantUsageAccessClick: () -> Unit,
    modifier: Modifier = Modifier,
    onTogglePeriodScope: () -> Unit = {},
    ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    val colors = CellSenseTheme.colors
    val spacing = CellSenseTheme.spacing

    val sortLabels = mapOf(
        UsageSortMode.BY_BATTERY to stringResource(UiR.string.usage_sort_battery),
        UsageSortMode.BY_TIME to stringResource(UiR.string.usage_sort_time),
    )

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(colors.background)
            .statusBarsPadding()
            .padding(horizontal = spacing.screenMargin),
    ) {
        item(key = "header") {
            Text(
                text = stringResource(UiR.string.usage_title),
                style = CellSenseTheme.typography.screenTitle,
                color = colors.onSurface,
                modifier = Modifier
                    .padding(top = 20.dp, bottom = 16.dp)
                    .sectionHeading(),
            )
        }

        if (!state.hasUsagePermission) {
            item(key = "permission_banner") {
                LabSurfaceCard(
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = 16.dp,
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.AdminPanelSettings,
                            contentDescription = null,
                            tint = colors.discharge,
                            modifier = Modifier.size(22.dp),
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = stringResource(UiR.string.usage_permission_title),
                                style = CellSenseTheme.typography.sectionTitle,
                                color = colors.onSurface,
                            )
                            Text(
                                text = stringResource(UiR.string.usage_permission_body),
                                style = CellSenseTheme.typography.body,
                                color = colors.onSurfaceMuted,
                            )
                            OutlinedButton(
                                onClick = onGrantUsageAccessClick,
                                modifier = Modifier
                                    .padding(top = 4.dp)
                                    .defaultMinSize(minHeight = spacing.touchTarget),
                                shape = CellSenseTheme.shapes.chip,
                                border = BorderStroke(1.dp, colors.discharge),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    contentColor = colors.discharge,
                                ),
                            ) {
                                Text(
                                    text = stringResource(UiR.string.usage_grant_access),
                                    style = CellSenseTheme.typography.unitStrong,
                                )
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(spacing.sectionGap))
            }
        }

        item(key = "screen_on_summary") {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = stringResource(UiR.string.usage_daily_avg),
                    style = CellSenseTheme.typography.label,
                    color = colors.onSurfaceMuted,
                )
                Text(
                    text = if (state.dailyAvgScreenOnMs > 0L) {
                        TelemetryFormatters.formatDurationMillis(state.dailyAvgScreenOnMs)
                    } else {
                        stringResource(UiR.string.not_available)
                    },
                    style = CellSenseTheme.typography.metricNumeral,
                    color = colors.onSurface,
                )
            }
            Spacer(modifier = Modifier.height(spacing.itemGap))

            LabSurfaceCard(
                modifier = Modifier.fillMaxWidth(),
                showBorder = false,
                contentPadding = 16.dp,
            ) {
                val activeBar = state.dailyBars.getOrNull(state.selectedDayIndex)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(UiR.string.usage_screen_on_time),
                        style = CellSenseTheme.typography.label,
                        color = colors.onSurfaceMuted,
                    )
                    if (activeBar != null) {
                        Row(
                            modifier = Modifier
                                .clip(CellSenseTheme.shapes.tile)
                                .background(colors.surfaceRaised)
                                .padding(horizontal = 10.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = activeBar.dayLabel,
                                style = CellSenseTheme.typography.label,
                                color = colors.onSurfaceMuted,
                            )
                            Text(
                                text = activeBar.valueText,
                                style = CellSenseTheme.typography.unitStrong,
                                color = colors.discharge,
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(spacing.itemGap))

                if (state.dailyBars.isNotEmpty()) {
                    DailyBarChart(
                        entries = state.dailyBars,
                        selectedIndex = state.selectedDayIndex,
                        onBarSelected = onSelectDay,
                        barColor = colors.discharge,
                    )
                }
            }
            Spacer(modifier = Modifier.height(spacing.sectionGap))
        }

        item(key = "app_breakdown_header") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = spacing.itemGap),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = stringResource(UiR.string.usage_app_breakdown),
                        style = CellSenseTheme.typography.sectionTitle,
                        color = colors.onSurface,
                        maxLines = 2,
                        modifier = Modifier.sectionHeading(),
                    )
                    val scopeText = if (state.periodScope == UsagePeriodScope.SEVEN_DAYS) {
                        stringResource(UiR.string.usage_scope_7_days)
                    } else {
                        state.selectedDayLabel.ifBlank { stringResource(UiR.string.usage_today) }
                    }
                    Text(
                        text = scopeText,
                        style = CellSenseTheme.typography.labelStrong,
                        color = colors.discharge,
                        modifier = Modifier
                            .clip(CellSenseTheme.shapes.tile)
                            .clickable(role = Role.Button, onClick = onTogglePeriodScope)
                            .padding(vertical = 2.dp),
                    )
                }
                SegmentedPillBar(
                    options = UsageSortMode.entries,
                    selectedOption = state.sortMode,
                    onOptionSelected = onSelectSortMode,
                    labelProvider = { sortLabels[it] ?: it.name },
                    pillHeight = 28.dp,
                    horizontalPadding = 10.dp,
                    compactText = true,
                )
            }
        }

        if (state.apps.isEmpty()) {
            item(key = "apps_empty") {
                LabOutlineDivider()
                Text(
                    text = stringResource(UiR.string.usage_no_apps),
                    style = CellSenseTheme.typography.body,
                    color = colors.onSurfaceMuted,
                    modifier = Modifier.padding(vertical = 20.dp),
                )
                LabOutlineDivider()
            }
        } else {
            itemsIndexed(
                items = state.apps,
                key = { _, item -> item.packageName },
            ) { index, row ->
                if (index == 0) {
                    LabOutlineDivider()
                }
                AppUsageBreakdownRow(row = row, ioDispatcher = ioDispatcher)
                LabOutlineDivider()
            }

            if (state.totalAppsCount > UsageViewModel.COLLAPSED_APP_LIMIT) {
                item(key = "toggle_show_all") {
                    TextButton(
                        onClick = onToggleShowAll,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 6.dp)
                            .defaultMinSize(minHeight = spacing.touchTarget),
                    ) {
                        Text(
                            text = stringResource(
                                if (state.showAllApps) UiR.string.usage_show_less else UiR.string.usage_show_all_apps,
                            ),
                            style = CellSenseTheme.typography.unitStrong,
                            color = colors.discharge,
                        )
                    }
                }
            }
        }

        item(key = "bottom_spacer") {
            Spacer(modifier = Modifier.height(28.dp))
        }
    }
}

@Composable
private fun AppUsageBreakdownRow(
    row: UsageAppRowUi,
    ioDispatcher: CoroutineDispatcher,
) {
    val colors = CellSenseTheme.colors
    val iconBitmap = rememberAppIconBitmap(
        packageName = row.packageName,
        isSystemOrBackground = row.isSystemOrBackground,
        ioDispatcher = ioDispatcher,
    )
    val displayTitle = if (row.isSystemOrBackground) {
        stringResource(UiR.string.usage_system_background)
    } else {
        row.appLabel
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CellSenseTheme.shapes.tile)
                .background(colors.surface),
            contentAlignment = Alignment.Center,
        ) {
            if (iconBitmap != null) {
                Image(
                    bitmap = iconBitmap,
                    contentDescription = null,
                    modifier = Modifier.size(26.dp),
                )
            } else {
                Icon(
                    imageVector = if (row.isSystemOrBackground) Icons.Outlined.Memory else Icons.Outlined.Apps,
                    contentDescription = null,
                    tint = colors.discharge,
                    modifier = Modifier.size(22.dp),
                )
            }
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = displayTitle,
                    style = CellSenseTheme.typography.body,
                    color = colors.onSurface,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = TelemetryFormatters.formatDurationMillis(row.foregroundMs),
                        style = CellSenseTheme.typography.label,
                        color = colors.onSurfaceMuted,
                    )
                    val hasMeasuredMah = row.measuredMah > 0
                    Text(
                        text = if (hasMeasuredMah) {
                            TelemetryFormatters.formatCapacityMah(row.measuredMah)
                        } else {
                            stringResource(UiR.string.not_available)
                        },
                        style = if (hasMeasuredMah) CellSenseTheme.typography.unitStrong else CellSenseTheme.typography.label,
                        color = if (hasMeasuredMah) colors.discharge else colors.onSurfaceMuted,
                    )
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .clip(CellSenseTheme.shapes.chip)
                    .background(colors.surface),
            ) {
                if (row.progressFraction > 0f) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(row.progressFraction.coerceIn(0.02f, 1f))
                            .fillMaxHeight()
                            .clip(CellSenseTheme.shapes.chip)
                            .background(colors.discharge),
                    )
                }
            }
        }
    }
}

private object AppIconBitmapCache {
    private val cache = LruCache<String, ImageBitmap>(64)

    fun get(packageName: String): ImageBitmap? = cache.get(packageName)

    fun put(packageName: String, bitmap: ImageBitmap) {
        cache.put(packageName, bitmap)
    }
}

@Composable
private fun rememberAppIconBitmap(
    packageName: String,
    isSystemOrBackground: Boolean,
    ioDispatcher: CoroutineDispatcher,
): ImageBitmap? {
    val context = LocalContext.current
    val cached = remember(packageName, isSystemOrBackground) {
        if (isSystemOrBackground) null else AppIconBitmapCache.get(packageName)
    }
    val bitmap by produceState<ImageBitmap?>(initialValue = cached, packageName, isSystemOrBackground) {
        if (isSystemOrBackground) {
            value = null
            return@produceState
        }
        AppIconBitmapCache.get(packageName)?.let { hit ->
            value = hit
            return@produceState
        }
        val loaded = withContext(ioDispatcher) {
            runCatching {
                val drawable = context.packageManager.getApplicationIcon(packageName)
                val sizePx = 72
                val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(bmp)
                drawable.setBounds(0, 0, sizePx, sizePx)
                drawable.draw(canvas)
                bmp.asImageBitmap()
            }.getOrNull()
        }
        if (loaded != null) {
            AppIconBitmapCache.put(packageName, loaded)
        }
        value = loaded
    }
    return bitmap
}

private fun openUsageAccessSettings(context: Context) {
    val usageIntent = Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    runCatching {
        context.startActivity(usageIntent)
    }.onFailure {
        runCatching {
            context.startActivity(
                Intent(Settings.ACTION_SETTINGS).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                },
            )
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF0D1B24)
@Composable
private fun UsageScreenPreview() {
    CellSenseTheme(themeMode = CellSenseThemeMode.DARK, reducedMotionOverride = true) {
        UsageScreen(
            state = UsageUiState(
                dailyAvgScreenOnMs = 278 * 60_000L,
                dailyBars = persistentListOf(
                    DailyBarEntry("Mon", "M", "3 h 18 m", 0.56f),
                    DailyBarEntry("Tue", "T", "4 h 45 m", 0.82f),
                    DailyBarEntry("Wed", "W", "3 h 52 m", 0.66f),
                    DailyBarEntry("Thu", "T", "5 h 48 m", 1.0f),
                    DailyBarEntry("Fri", "F", "4 h 10 m", 0.72f),
                    DailyBarEntry("Sat", "S", "5 h 20 m", 0.92f),
                    DailyBarEntry("Today", "S", "5 h 12 m", 0.90f),
                ),
                selectedDayIndex = 6,
                hasUsagePermission = true,
                apps = persistentListOf(
                    UsageAppRowUi("com.google.android.youtube", "YouTube", 112 * 60_000L, 420, 1f, false),
                    UsageAppRowUi("com.instagram.android", "Instagram", 78 * 60_000L, 301, 0.72f, false),
                    UsageAppRowUi("com.android.chrome", "Chrome", 41 * 60_000L, 118, 0.28f, false),
                    UsageAppRowUi("com.cellsense.system", "System & Background", 180 * 60_000L, 96, 0.23f, true),
                ),
                totalAppsCount = 4,
            ),
            onSelectDay = {},
            onSelectSortMode = {},
            onToggleShowAll = {},
            onGrantUsageAccessClick = {},
        )
    }
}
