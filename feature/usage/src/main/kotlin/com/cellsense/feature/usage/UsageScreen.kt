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
import androidx.compose.foundation.border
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
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cellsense.core.designsystem.components.DailyBarChart
import com.cellsense.core.designsystem.components.DailyBarEntry
import com.cellsense.core.designsystem.components.LabStatColumn
import com.cellsense.core.designsystem.components.LabStatSummaryCard
import com.cellsense.core.designsystem.components.LabSurfaceCard
import com.cellsense.core.designsystem.components.SegmentedPillBar
import com.cellsense.core.designsystem.theme.CellSenseTheme
import com.cellsense.core.designsystem.theme.CellSenseThemeMode
import com.cellsense.core.model.UsageBucketKind
import com.cellsense.core.model.UsageSortMode
import com.cellsense.core.ui.accessibility.sectionHeading
import com.cellsense.core.ui.format.TelemetryFormatters
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import com.cellsense.core.ui.R as UiR

@Composable
fun UsageRoute(
    modifier: Modifier = Modifier,
    isVisible: Boolean = true,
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

    LaunchedEffect(isVisible) {
        if (!isVisible) return@LaunchedEffect
        while (true) {
            viewModel.syncClockAndRefresh()
            delay(30_000L)
        }
    }

    UsageScreen(
        state = state,
        onSelectDay = viewModel::selectDay,
        onSelectSortMode = viewModel::selectSortMode,
        onSelectPeriodScope = viewModel::selectPeriodScope,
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
    onSelectPeriodScope: (UsagePeriodScope) -> Unit = {},
    ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    val colors = CellSenseTheme.colors
    val spacing = CellSenseTheme.spacing

    val scopeLabels = mapOf(
        UsagePeriodScope.SELECTED_DAY to stringResource(UiR.string.usage_scope_daily),
        UsagePeriodScope.SEVEN_DAYS to stringResource(UiR.string.usage_scope_all),
    )
    val sortLabels = mapOf(
        UsageSortMode.BY_BATTERY to stringResource(UiR.string.usage_sort_battery),
        UsageSortMode.BY_TIME to stringResource(UiR.string.usage_sort_time),
    )

    val activeScopeCaption = if (state.periodScope == UsagePeriodScope.SEVEN_DAYS) {
        stringResource(UiR.string.usage_scope_7_days)
    } else {
        state.selectedDayLabel.ifBlank { stringResource(UiR.string.usage_today) }
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(colors.background)
            .statusBarsPadding()
            .padding(horizontal = spacing.screenMargin),
    ) {
        // Unified Header Row + Period Scope Switch
        item(key = "header", contentType = "header") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 16.dp, bottom = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(UiR.string.usage_title),
                    style = CellSenseTheme.typography.screenTitle,
                    color = colors.onSurface,
                    maxLines = 1,
                    modifier = Modifier
                        .weight(1f)
                        .sectionHeading(),
                )

                SegmentedPillBar(
                    options = UsagePeriodScope.entries,
                    selectedOption = state.periodScope,
                    onOptionSelected = onSelectPeriodScope,
                    labelProvider = { scopeLabels[it] ?: it.name },
                    horizontalPadding = 12.dp,
                    compactText = true,
                )
            }
        }

        if (!state.hasUsagePermission) {
            item(key = "permission_banner", contentType = "permission_banner") {
                LabSurfaceCard(
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = 16.dp,
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
                        Button(
                            onClick = onGrantUsageAccessClick,
                            modifier = Modifier
                                .padding(top = 4.dp)
                                .defaultMinSize(minHeight = spacing.touchTarget),
                            shape = CellSenseTheme.shapes.control,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = colors.discharge,
                                contentColor = colors.onDischarge,
                            ),
                        ) {
                            Text(
                                text = stringResource(UiR.string.usage_grant_access),
                                style = CellSenseTheme.typography.unitStrong,
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(spacing.sectionGap))
            }
        }

        // Main Screen Time Card + Y-Axis Scale Bar Chart
        item(key = "screen_on_summary", contentType = "screen_chart") {
            val activeBar = state.dailyBars.getOrNull(state.selectedDayIndex)
            val heroValue = when {
                state.periodScope == UsagePeriodScope.SEVEN_DAYS && state.dailyAvgScreenOnMs > 0L ->
                    TelemetryFormatters.formatUsageDurationMillis(state.dailyAvgScreenOnMs)
                activeBar != null -> activeBar.valueText
                state.dailyAvgScreenOnMs > 0L -> TelemetryFormatters.formatUsageDurationMillis(state.dailyAvgScreenOnMs)
                else -> stringResource(UiR.string.not_available)
            }
            val avgText = if (state.dailyAvgScreenOnMs > 0L) {
                TelemetryFormatters.formatUsageDurationMillis(state.dailyAvgScreenOnMs)
            } else {
                stringResource(UiR.string.not_available)
            }
            val total7dText = if (state.sevenDayTotalScreenOnMs > 0L) {
                TelemetryFormatters.formatUsageDurationMillis(state.sevenDayTotalScreenOnMs)
            } else {
                stringResource(UiR.string.not_available)
            }
            val chartSubtitle = if (state.periodScope == UsagePeriodScope.SEVEN_DAYS) {
                stringResource(UiR.string.usage_7d_total_inline, total7dText)
            } else {
                stringResource(UiR.string.usage_daily_avg_inline, avgText)
            }

            LabSurfaceCard(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = 16.dp,
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = stringResource(UiR.string.usage_screen_on_time),
                            style = CellSenseTheme.typography.sectionTitle,
                            color = colors.onSurface,
                            maxLines = 1,
                        )
                        Text(
                            text = chartSubtitle,
                            style = CellSenseTheme.typography.label,
                            color = colors.onSurfaceMuted,
                        )
                    }

                    if (activeBar != null) {
                        Row(
                            modifier = Modifier
                                .clip(CellSenseTheme.shapes.chip)
                                .background(colors.surfaceRaised)
                                .border(1.dp, colors.outline, CellSenseTheme.shapes.chip)
                                .padding(horizontal = 10.dp, vertical = 5.dp),
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.CalendarToday,
                                contentDescription = null,
                                tint = colors.onSurfaceMuted,
                                modifier = Modifier.size(13.dp),
                            )
                            Text(
                                text = activeScopeCaption,
                                style = CellSenseTheme.typography.labelStrong,
                                color = colors.onSurface,
                                maxLines = 1,
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                Text(
                    text = heroValue,
                    style = CellSenseTheme.typography.readoutNumeral,
                    color = colors.discharge,
                )

                Spacer(modifier = Modifier.height(14.dp))

                if (state.dailyBars.isNotEmpty()) {
                    DailyBarChart(
                        entries = state.dailyBars,
                        selectedIndex = state.selectedDayIndex,
                        onBarSelected = onSelectDay,
                        barColor = colors.discharge,
                        yAxisLabels = state.barYAxisLabels,
                    )
                }
            }
            Spacer(modifier = Modifier.height(spacing.sectionGap))
        }

        // Unified 3-Column Day / Period Summary Strip
        item(key = "summary", contentType = "summary_strip") {
            val summaryTitle = if (state.periodScope == UsagePeriodScope.SEVEN_DAYS) {
                stringResource(UiR.string.usage_period_summary)
            } else {
                stringResource(UiR.string.usage_day_summary)
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = summaryTitle,
                    style = CellSenseTheme.typography.sectionTitle,
                    color = colors.onSurface,
                    modifier = Modifier.sectionHeading(),
                )
                Text(
                    text = activeScopeCaption,
                    style = CellSenseTheme.typography.label,
                    color = colors.onSurfaceMuted,
                )
            }

            val screenText = if (state.selectedScreenOnMs > 0L) {
                TelemetryFormatters.formatUsageDurationMillis(state.selectedScreenOnMs)
            } else {
                stringResource(UiR.string.not_available)
            }
            val drainText = if (state.selectedDrainMah > 0) {
                TelemetryFormatters.formatCapacityMah(state.selectedDrainMah)
            } else {
                stringResource(UiR.string.not_available)
            }

            LabStatSummaryCard(
                columns = listOf(
                    LabStatColumn(
                        label = stringResource(UiR.string.usage_summary_screen_on),
                        value = screenText,
                        valueColor = colors.discharge,
                    ),
                    LabStatColumn(
                        label = stringResource(UiR.string.usage_summary_battery_used),
                        value = drainText,
                    ),
                    LabStatColumn(
                        label = stringResource(UiR.string.usage_summary_apps),
                        value = state.activeAppsCount.toString(),
                    ),
                ),
            )
            state.dataCoveragePercent?.let { coveragePct ->
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = stringResource(UiR.string.usage_coverage_warning, coveragePct),
                    style = CellSenseTheme.typography.label,
                    color = colors.charge,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(CellSenseTheme.shapes.chip)
                        .background(colors.surface)
                        .border(1.dp, colors.outline, CellSenseTheme.shapes.chip)
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                )
            }
            Spacer(modifier = Modifier.height(spacing.sectionGap))
        }

        // App Activity Breakdown Header
        item(key = "app_breakdown_header", contentType = "apps_header") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(UiR.string.usage_app_breakdown),
                    style = CellSenseTheme.typography.sectionTitle,
                    color = colors.onSurface,
                    maxLines = 2,
                    modifier = Modifier
                        .weight(1f)
                        .sectionHeading(),
                )

                SegmentedPillBar(
                    options = UsageSortMode.entries,
                    selectedOption = state.sortMode,
                    onOptionSelected = onSelectSortMode,
                    labelProvider = { sortLabels[it] ?: it.name },
                    horizontalPadding = 10.dp,
                    compactText = true,
                )
            }
        }

        if (state.apps.isEmpty()) {
            item(key = "apps_empty", contentType = "empty_card") {
                LabSurfaceCard(
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = 16.dp,
                ) {
                    Text(
                        text = stringResource(UiR.string.usage_no_apps),
                        style = CellSenseTheme.typography.body,
                        color = colors.onSurfaceMuted,
                    )
                }
            }
        } else {
            itemsIndexed(
                items = state.apps,
                key = { _, item -> item.packageName },
                contentType = { _, _ -> "app_row" },
            ) { _, row ->
                AppUsageBreakdownCard(
                    row = row,
                    sortMode = state.sortMode,
                    ioDispatcher = ioDispatcher,
                    modifier = Modifier.padding(bottom = 10.dp),
                )
            }

            if (state.totalAppsCount > UsageViewModel.COLLAPSED_APP_LIMIT) {
                item(key = "toggle_show_all", contentType = "toggle_button") {
                    OutlinedButton(
                        onClick = onToggleShowAll,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp)
                            .defaultMinSize(minHeight = spacing.touchTarget),
                        shape = CellSenseTheme.shapes.control,
                        border = BorderStroke(1.dp, colors.outline),
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = colors.discharge,
                        ),
                    ) {
                        Text(
                            text = if (state.showAllApps) {
                                stringResource(UiR.string.usage_show_less)
                            } else {
                                stringResource(UiR.string.usage_show_all_count, state.totalAppsCount)
                            },
                            style = CellSenseTheme.typography.unitStrong,
                        )
                    }
                }
            }
        }

        item(key = "bottom_spacer", contentType = "spacer") {
            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}

@Composable
private fun AppUsageBreakdownCard(
    row: UsageAppRowUi,
    sortMode: UsageSortMode,
    ioDispatcher: CoroutineDispatcher,
    modifier: Modifier = Modifier,
) {
    val colors = CellSenseTheme.colors
    val iconBitmap = rememberAppIconBitmap(
        packageName = row.packageName,
        isSystemOrBackground = row.isSystemOrBackground,
        ioDispatcher = ioDispatcher,
    )
    val displayTitle = when (row.bucketKind) {
        UsageBucketKind.SCREEN_OFF_STANDBY -> stringResource(UiR.string.usage_screen_off_standby)
        UsageBucketKind.SYSTEM_LAUNCHER -> stringResource(UiR.string.usage_system_launcher)
        UsageBucketKind.LEGACY_SYSTEM_BACKGROUND -> stringResource(UiR.string.usage_system_background)
        UsageBucketKind.USER_APP -> row.appLabel
    }

    val isStandbyBucket = row.bucketKind == UsageBucketKind.SCREEN_OFF_STANDBY
    val durationText = TelemetryFormatters.formatUsageDurationMillis(row.foregroundMs)
    val effectiveMah = if (row.isEstimated) row.estimatedMah else row.measuredMah
    val hasDisplayMah = !row.isOutlier && effectiveMah > 0
    val formattedMah = if (hasDisplayMah) {
        TelemetryFormatters.formatCapacityMah(effectiveMah)
    } else {
        stringResource(UiR.string.not_available)
    }
    val measuredMahText = TelemetryFormatters.formatCapacityMah(row.measuredMah)

    val subtitle = when {
        isStandbyBucket -> stringResource(UiR.string.usage_standby_meta)
        row.isOutlier -> if (row.screenSharePercent > 0) {
            stringResource(UiR.string.usage_app_share_meta, durationText, row.screenSharePercent)
        } else {
            durationText
        }
        sortMode == UsageSortMode.BY_TIME && hasDisplayMah -> {
            val mahLabel = if (row.isEstimated) {
                stringResource(UiR.string.usage_est_prefix, formattedMah)
            } else {
                formattedMah
            }
            "$mahLabel · ${row.screenSharePercent}%"
        }
        row.isEstimated && row.measuredMah > 0 ->
            stringResource(UiR.string.usage_app_measured_sub, durationText, row.screenSharePercent, measuredMahText)
        row.isEstimated ->
            stringResource(UiR.string.usage_app_share_est_meta, durationText, row.screenSharePercent)
        row.screenSharePercent > 0 ->
            stringResource(UiR.string.usage_app_share_meta, durationText, row.screenSharePercent)
        else -> durationText
    }

    val primaryReadout = when {
        row.isOutlier && sortMode == UsageSortMode.BY_BATTERY -> stringResource(UiR.string.usage_outlier_badge)
        sortMode == UsageSortMode.BY_TIME && !isStandbyBucket -> durationText
        row.isEstimated && hasDisplayMah -> stringResource(UiR.string.usage_est_prefix, formattedMah)
        else -> formattedMah
    }
    val primaryColor = when {
        row.isOutlier -> colors.negative
        sortMode == UsageSortMode.BY_TIME && !isStandbyBucket -> colors.discharge
        hasDisplayMah && isStandbyBucket -> colors.onSurfaceMuted
        hasDisplayMah -> colors.discharge
        else -> colors.onSurfaceMuted
    }
    val barColor = when {
        row.isOutlier -> colors.negative.copy(alpha = 0.45f)
        isStandbyBucket -> colors.onSurfaceMuted
        row.bucketKind == UsageBucketKind.SYSTEM_LAUNCHER || row.isSystemOrBackground -> colors.charge
        else -> colors.discharge
    }

    LabSurfaceCard(
        modifier = modifier.fillMaxWidth(),
        contentPadding = 14.dp,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CellSenseTheme.shapes.control)
                    .background(colors.background)
                    .border(1.dp, colors.outline, CellSenseTheme.shapes.control),
                contentAlignment = Alignment.Center,
            ) {
                if (iconBitmap != null) {
                    Image(
                        bitmap = iconBitmap,
                        contentDescription = null,
                        modifier = Modifier.size(22.dp),
                    )
                } else {
                    Icon(
                        imageVector = when (row.bucketKind) {
                            UsageBucketKind.SCREEN_OFF_STANDBY -> Icons.Outlined.DarkMode
                            UsageBucketKind.SYSTEM_LAUNCHER,
                            UsageBucketKind.LEGACY_SYSTEM_BACKGROUND -> Icons.Outlined.Memory
                            UsageBucketKind.USER_APP -> Icons.Outlined.Apps
                        },
                        contentDescription = null,
                        tint = when (row.bucketKind) {
                            UsageBucketKind.SCREEN_OFF_STANDBY -> colors.onSurfaceMuted
                            UsageBucketKind.SYSTEM_LAUNCHER,
                            UsageBucketKind.LEGACY_SYSTEM_BACKGROUND -> colors.charge
                            UsageBucketKind.USER_APP -> colors.discharge
                        },
                        modifier = Modifier.size(18.dp),
                    )
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = displayTitle,
                    style = CellSenseTheme.typography.bodyStrong,
                    color = colors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = subtitle,
                    style = CellSenseTheme.typography.label,
                    color = colors.onSurfaceMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Text(
                text = primaryReadout,
                style = CellSenseTheme.typography.metricCompact,
                color = primaryColor,
                maxLines = 1,
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(4.dp)
                .clip(CellSenseTheme.shapes.pill)
                .background(colors.outline),
        ) {
            if (row.progressFraction > 0f && !row.isOutlier) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(row.progressFraction.coerceIn(0.02f, 1f))
                        .fillMaxHeight()
                        .clip(CellSenseTheme.shapes.pill)
                        .background(barColor),
                )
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
    runCatching { context.startActivity(usageIntent) }.onFailure {
        val fallback = Intent(Settings.ACTION_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(fallback)
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF0B0E14)
@Composable
private fun UsageScreenPreview() {
    CellSenseTheme(themeMode = CellSenseThemeMode.DARK, reducedMotionOverride = true) {
        UsageScreen(
            state = UsageUiState(
                dailyAvgScreenOnMs = 278 * 60_000L,
                selectedScreenOnMs = 312 * 60_000L,
                selectedDrainMah = 935,
                activeAppsCount = 3,
                dailyBars = persistentListOf(
                    DailyBarEntry("M", "Mon", "3 h 18 m", 0.56f),
                    DailyBarEntry("T", "Tue", "4 h 45 m", 0.82f),
                    DailyBarEntry("W", "Wed", "3 h 52 m", 0.66f),
                    DailyBarEntry("T", "Thu", "5 h 48 m", 1.0f),
                    DailyBarEntry("F", "Fri", "4 h 10 m", 0.72f),
                    DailyBarEntry("S", "Sat", "5 h 20 m", 0.92f),
                    DailyBarEntry("S", "Today", "5 h 12 m", 0.90f),
                ),
                barYAxisLabels = persistentListOf("5h 48m", "2h 54m", "0"),
                selectedDayIndex = 6,
                selectedDayLabel = "Today",
                hasUsagePermission = true,
                apps = persistentListOf(
                    UsageAppRowUi("com.google.android.youtube", "YouTube", 112 * 60_000L, 420, 1f, false, 36),
                    UsageAppRowUi("com.instagram.android", "Instagram", 78 * 60_000L, 301, 0.72f, false, 25),
                    UsageAppRowUi("com.android.chrome", "Chrome", 41 * 60_000L, 118, 0.28f, false, 13),
                    UsageAppRowUi("com.cellsense.system", "System & Background", 18 * 60_000L, 96, 0.23f, true, 6),
                ),
                totalAppsCount = 4,
            ),
            onSelectDay = {},
            onSelectSortMode = {},
            onSelectPeriodScope = {},
            onToggleShowAll = {},
            onGrantUsageAccessClick = {},
        )
    }
}
