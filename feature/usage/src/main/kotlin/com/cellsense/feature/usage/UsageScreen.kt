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
import androidx.compose.foundation.layout.IntrinsicSize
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.outlined.AdminPanelSettings
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Smartphone
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cellsense.core.designsystem.components.DailyBarChart
import com.cellsense.core.designsystem.components.DailyBarEntry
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

    val overlineStyle = CellSenseTheme.typography.label.copy(
        fontSize = 11.sp,
        lineHeight = 14.sp,
        letterSpacing = 0.8.sp,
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
        // Overview + Scope Switch Header (aligned with History & Home)
        item(key = "header") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 16.dp, bottom = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = stringResource(UiR.string.usage_overview),
                        style = overlineStyle,
                        color = colors.onSurfaceMuted,
                        maxLines = 1,
                    )
                    Text(
                        text = stringResource(UiR.string.usage_title),
                        style = CellSenseTheme.typography.screenTitle.copy(
                            fontSize = 20.sp,
                            lineHeight = 26.sp,
                        ),
                        color = colors.onSurface,
                        maxLines = 2,
                        modifier = Modifier.sectionHeading(),
                    )
                }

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
            item(key = "permission_banner") {
                LabSurfaceCard(
                    modifier = Modifier.fillMaxWidth(),
                    showBorder = true,
                    contentPadding = 16.dp,
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(colors.discharge.copy(alpha = 0.14f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.AdminPanelSettings,
                                contentDescription = null,
                                tint = colors.discharge,
                                modifier = Modifier.size(20.dp),
                            )
                        }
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

        // Main Screen Activity Card (aligned with History Trend Analysis Card)
        item(key = "screen_on_summary") {
            val activeBar = state.dailyBars.getOrNull(state.selectedDayIndex)
            val heroValue = when {
                state.periodScope == UsagePeriodScope.SEVEN_DAYS && state.dailyAvgScreenOnMs > 0L ->
                    TelemetryFormatters.formatDurationMillis(state.dailyAvgScreenOnMs)
                activeBar != null -> activeBar.valueText
                state.dailyAvgScreenOnMs > 0L -> TelemetryFormatters.formatDurationMillis(state.dailyAvgScreenOnMs)
                else -> stringResource(UiR.string.not_available)
            }
            val avgText = if (state.dailyAvgScreenOnMs > 0L) {
                TelemetryFormatters.formatDurationMillis(state.dailyAvgScreenOnMs)
            } else {
                stringResource(UiR.string.not_available)
            }

            LabSurfaceCard(
                modifier = Modifier.fillMaxWidth(),
                showBorder = true,
                contentPadding = 16.dp,
            ) {
                // Card header + accent badge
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
                            text = stringResource(UiR.string.usage_screen_activity),
                            style = overlineStyle,
                            color = colors.onSurfaceMuted,
                            maxLines = 1,
                        )
                        Text(
                            text = stringResource(UiR.string.usage_screen_on_time),
                            style = CellSenseTheme.typography.sectionTitle,
                            color = colors.onSurface,
                            maxLines = 1,
                        )
                    }

                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(colors.discharge.copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Filled.BarChart,
                            contentDescription = null,
                            tint = colors.discharge,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Readout + Date Pill Chip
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
                            text = stringResource(UiR.string.usage_daily_avg_inline, avgText),
                            style = CellSenseTheme.typography.label,
                            color = colors.onSurfaceMuted,
                        )
                        Text(
                            text = heroValue,
                            style = CellSenseTheme.typography.readoutNumeral,
                            color = colors.discharge,
                        )
                    }

                    if (activeBar != null) {
                        Row(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(colors.background)
                                .border(1.dp, colors.outline, CircleShape)
                                .padding(horizontal = 10.dp, vertical = 6.dp),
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

                Spacer(modifier = Modifier.height(14.dp))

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

        // Day / Period Summary Cards (aligned with Home & History 3-column summary)
        item(key = "summary") {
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

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                val screenText = if (state.selectedScreenOnMs > 0L) {
                    TelemetryFormatters.formatDurationMillis(state.selectedScreenOnMs)
                } else {
                    stringResource(UiR.string.not_available)
                }
                UsageSummaryMetricCard(
                    icon = Icons.Outlined.Smartphone,
                    iconTint = colors.discharge,
                    value = screenText,
                    unit = "",
                    label = stringResource(UiR.string.usage_summary_screen_on),
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                )

                val hasDrain = state.selectedDrainMah > 0
                val drainValue = if (hasDrain) {
                    TelemetryFormatters.formatCapacityMah(state.selectedDrainMah, includeUnit = false)
                } else {
                    stringResource(UiR.string.not_available)
                }
                UsageSummaryMetricCard(
                    icon = Icons.Filled.Bolt,
                    iconTint = colors.charge,
                    value = drainValue,
                    unit = if (hasDrain) "mAh" else "",
                    label = stringResource(UiR.string.usage_summary_battery_used),
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                )

                UsageSummaryMetricCard(
                    icon = Icons.Outlined.Apps,
                    iconTint = colors.positive,
                    value = state.activeAppsCount.toString(),
                    unit = "",
                    label = stringResource(UiR.string.usage_summary_apps),
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                )
            }
            Spacer(modifier = Modifier.height(spacing.sectionGap))
        }

        // App Activity Breakdown Header
        item(key = "app_breakdown_header") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = stringResource(UiR.string.usage_app_activity),
                        style = overlineStyle,
                        color = colors.onSurfaceMuted,
                        maxLines = 1,
                    )
                    Text(
                        text = stringResource(UiR.string.usage_app_breakdown),
                        style = CellSenseTheme.typography.sectionTitle,
                        color = colors.onSurface,
                        maxLines = 2,
                        modifier = Modifier.sectionHeading(),
                    )
                }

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
            item(key = "apps_empty") {
                LabSurfaceCard(
                    modifier = Modifier.fillMaxWidth(),
                    showBorder = true,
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
            ) { _, row ->
                AppUsageBreakdownCard(
                    row = row,
                    sortMode = state.sortMode,
                    ioDispatcher = ioDispatcher,
                    modifier = Modifier.padding(bottom = 10.dp),
                )
            }

            if (state.totalAppsCount > UsageViewModel.COLLAPSED_APP_LIMIT) {
                item(key = "toggle_show_all") {
                    OutlinedButton(
                        onClick = onToggleShowAll,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp)
                            .defaultMinSize(minHeight = spacing.touchTarget),
                        shape = CellSenseTheme.shapes.chip,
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

        item(key = "bottom_spacer") {
            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}

@Composable
private fun UsageSummaryMetricCard(
    icon: ImageVector,
    iconTint: Color,
    value: String,
    unit: String,
    label: String,
    modifier: Modifier = Modifier,
) {
    val colors = CellSenseTheme.colors
    LabSurfaceCard(
        modifier = modifier,
        showBorder = true,
        contentPadding = 10.dp,
    ) {
        Box(
            modifier = Modifier
                .size(30.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(colors.background)
                .border(1.dp, colors.outline.copy(alpha = 0.65f), RoundedCornerShape(8.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(16.dp),
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        Row(
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Text(
                text = value,
                style = CellSenseTheme.typography.metricCompact.copy(fontSize = 18.sp),
                color = colors.onSurface,
                maxLines = 1,
            )
            if (unit.isNotBlank()) {
                Text(
                    text = unit,
                    style = CellSenseTheme.typography.label,
                    color = colors.onSurfaceMuted,
                    modifier = Modifier.padding(bottom = 1.dp),
                    maxLines = 1,
                )
            }
        }

        Spacer(modifier = Modifier.height(2.dp))

        Text(
            text = label,
            style = CellSenseTheme.typography.label.copy(
                fontSize = 11.sp,
                lineHeight = 14.sp,
            ),
            color = colors.onSurfaceMuted,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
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
    val displayTitle = if (row.isSystemOrBackground) {
        stringResource(UiR.string.usage_system_background)
    } else {
        row.appLabel
    }

    val durationText = TelemetryFormatters.formatDurationMillis(row.foregroundMs)
    val hasMeasuredMah = row.measuredMah > 0
    val mahText = if (hasMeasuredMah) {
        TelemetryFormatters.formatCapacityMah(row.measuredMah)
    } else {
        stringResource(UiR.string.not_available)
    }

    val subtitle = when {
        sortMode == UsageSortMode.BY_TIME && hasMeasuredMah ->
            "$mahText · ${row.screenSharePercent}%"
        row.screenSharePercent > 0 ->
            stringResource(UiR.string.usage_app_share_meta, durationText, row.screenSharePercent)
        else -> durationText
    }
    val primaryReadout = if (sortMode == UsageSortMode.BY_TIME) durationText else mahText
    val primaryColor = when {
        sortMode == UsageSortMode.BY_TIME -> colors.discharge
        hasMeasuredMah -> colors.discharge
        else -> colors.onSurfaceMuted
    }

    LabSurfaceCard(
        modifier = modifier.fillMaxWidth(),
        showBorder = true,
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
                    .clip(RoundedCornerShape(10.dp))
                    .background(colors.background)
                    .border(1.dp, colors.outline.copy(alpha = 0.65f), RoundedCornerShape(10.dp)),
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
                        imageVector = if (row.isSystemOrBackground) Icons.Outlined.Memory else Icons.Outlined.Apps,
                        contentDescription = null,
                        tint = if (row.isSystemOrBackground) colors.charge else colors.discharge,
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
                style = CellSenseTheme.typography.metricCompact.copy(fontSize = 18.sp),
                color = primaryColor,
                maxLines = 1,
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(5.dp)
                .clip(CircleShape)
                .background(colors.outline.copy(alpha = 0.65f)),
        ) {
            if (row.progressFraction > 0f) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(row.progressFraction.coerceIn(0.02f, 1f))
                        .fillMaxHeight()
                        .clip(CircleShape)
                        .background(colors.discharge),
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

@Preview(showBackground = true, backgroundColor = 0xFF0D1B24)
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
                    DailyBarEntry("Mon", "M", "3 h 18 m", 0.56f),
                    DailyBarEntry("Tue", "T", "4 h 45 m", 0.82f),
                    DailyBarEntry("Wed", "W", "3 h 52 m", 0.66f),
                    DailyBarEntry("Thu", "T", "5 h 48 m", 1.0f),
                    DailyBarEntry("Fri", "F", "4 h 10 m", 0.72f),
                    DailyBarEntry("Sat", "S", "5 h 20 m", 0.92f),
                    DailyBarEntry("Today", "S", "5 h 12 m", 0.90f),
                ),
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
