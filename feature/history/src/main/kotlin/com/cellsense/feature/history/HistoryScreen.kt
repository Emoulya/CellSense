package com.cellsense.feature.history

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ShowChart
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.outlined.Battery5Bar
import androidx.compose.material.icons.outlined.BatteryChargingFull
import androidx.compose.material.icons.outlined.DeviceThermostat
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cellsense.core.designsystem.components.ChargingBand
import com.cellsense.core.designsystem.components.ChartPoint
import com.cellsense.core.designsystem.components.HistoryBandChart
import com.cellsense.core.designsystem.components.LabSurfaceCard
import com.cellsense.core.designsystem.components.SegmentedPillBar
import com.cellsense.core.designsystem.theme.CellSenseTheme
import com.cellsense.core.designsystem.theme.CellSenseThemeMode
import com.cellsense.core.model.HistoryMetric
import com.cellsense.core.model.HistoryRange
import com.cellsense.core.model.TemperatureUnit
import com.cellsense.core.ui.accessibility.sectionHeading
import com.cellsense.core.ui.format.TelemetryFormatters
import kotlinx.collections.immutable.persistentListOf
import com.cellsense.core.ui.R as UiR

@Composable
fun HistoryRoute(
    modifier: Modifier = Modifier,
    viewModel: HistoryViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    HistoryScreen(
        state = state,
        onSelectRange = viewModel::selectRange,
        onSelectMetric = viewModel::selectMetric,
        onSelectPoint = viewModel::selectPoint,
        onSessionClick = viewModel::focusSession,
        onToggleShowAllSessions = viewModel::toggleShowAllSessions,
        modifier = modifier,
    )
}

@Composable
fun HistoryScreen(
    state: HistoryUiState,
    onSelectRange: (HistoryRange) -> Unit,
    onSelectMetric: (HistoryMetric) -> Unit,
    onSelectPoint: (Int) -> Unit,
    onSessionClick: (Float) -> Unit,
    modifier: Modifier = Modifier,
    onToggleShowAllSessions: () -> Unit = {},
) {
    val colors = CellSenseTheme.colors
    val spacing = CellSenseTheme.spacing

    val lineColor = when (state.metric) {
        HistoryMetric.LEVEL -> colors.discharge
        HistoryMetric.POWER -> colors.charge
        HistoryMetric.TEMPERATURE -> colors.positive
    }

    val rangeLabels = mapOf(
        HistoryRange.SEVEN_DAYS to stringResource(UiR.string.history_7_days),
        HistoryRange.ONE_MONTH to stringResource(UiR.string.history_1_month),
    )
    val metricLabels = mapOf(
        HistoryMetric.LEVEL to stringResource(UiR.string.history_metric_level),
        HistoryMetric.POWER to stringResource(UiR.string.history_metric_power),
        HistoryMetric.TEMPERATURE to stringResource(UiR.string.history_metric_temp),
    )

    val displayedSessions = remember(state.sessions, state.showAllSessions) {
        if (state.showAllSessions) {
            state.sessions
        } else {
            state.sessions.take(HistoryViewModel.RECENT_SESSION_LIMIT)
        }
    }

    val overlineStyle = CellSenseTheme.typography.label.copy(
        fontSize = 11.sp,
        lineHeight = 14.sp,
        letterSpacing = 0.8.sp,
    )

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(colors.background)
            .statusBarsPadding()
            .padding(horizontal = spacing.screenMargin),
    ) {
        // Overview + Period Toggle Header
        item(key = "overview_header") {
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
                        text = stringResource(UiR.string.history_overview),
                        style = overlineStyle,
                        color = colors.onSurfaceMuted,
                        maxLines = 1,
                    )
                    Text(
                        text = stringResource(UiR.string.history_activity_period),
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
                    options = HistoryRange.entries,
                    selectedOption = state.range,
                    onOptionSelected = onSelectRange,
                    labelProvider = { rangeLabels[it] ?: it.name },
                    horizontalPadding = 12.dp,
                    compactText = true,
                )
            }
        }

        // Main Trend Analysis Card
        item(key = "chart_card") {
            LabSurfaceCard(
                modifier = Modifier.fillMaxWidth(),
                showBorder = true,
                contentPadding = 16.dp,
            ) {
                // Card header row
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
                            text = stringResource(UiR.string.history_trend_analysis),
                            style = overlineStyle,
                            color = colors.onSurfaceMuted,
                            maxLines = 1,
                        )
                        Text(
                            text = stringResource(UiR.string.history_battery_activity),
                            style = CellSenseTheme.typography.sectionTitle,
                            color = colors.onSurface,
                            maxLines = 1,
                        )
                    }

                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(lineColor.copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ShowChart,
                            contentDescription = null,
                            tint = lineColor,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Selected reading & Timestamp pill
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
                            text = stringResource(UiR.string.history_selected_reading),
                            style = CellSenseTheme.typography.label,
                            color = colors.onSurfaceMuted,
                        )
                        Text(
                            text = state.tooltipValueLabel.ifBlank { stringResource(UiR.string.not_available) },
                            style = CellSenseTheme.typography.readoutNumeral,
                            color = lineColor,
                        )
                    }

                    if (state.tooltipTimeLabel.isNotBlank()) {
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
                                imageVector = Icons.Outlined.Schedule,
                                contentDescription = null,
                                tint = colors.onSurfaceMuted,
                                modifier = Modifier.size(14.dp),
                            )
                            Text(
                                text = state.tooltipTimeLabel,
                                style = CellSenseTheme.typography.labelStrong,
                                color = colors.onSurface,
                                maxLines = 1,
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Display Metric Pills
                Text(
                    text = stringResource(UiR.string.history_display_metric),
                    style = overlineStyle,
                    color = colors.onSurfaceMuted,
                    modifier = Modifier.padding(bottom = 8.dp),
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    HistoryMetric.entries.forEach { metric ->
                        val isSelected = metric == state.metric
                        val icon = when (metric) {
                            HistoryMetric.LEVEL -> Icons.Outlined.Battery5Bar
                            HistoryMetric.POWER -> Icons.Filled.Bolt
                            HistoryMetric.TEMPERATURE -> Icons.Outlined.DeviceThermostat
                        }
                        MetricSelectorChip(
                            label = metricLabels[metric] ?: metric.name,
                            icon = icon,
                            selected = isSelected,
                            onClick = { onSelectMetric(metric) },
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Charging legend caption
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(colors.chargeFill),
                    )
                    Text(
                        text = stringResource(UiR.string.history_amber_caption),
                        style = CellSenseTheme.typography.label,
                        color = colors.onSurfaceMuted,
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                if (state.points.isNotEmpty()) {
                    HistoryBandChart(
                        points = state.points,
                        chargingBands = state.chargingBands,
                        yMin = state.yMin,
                        yMax = state.yMax,
                        yLabels = state.yLabels,
                        xLabels = state.xLabels,
                        selectedIndex = state.selectedIndex,
                        onPointSelected = onSelectPoint,
                        lineColor = lineColor,
                        chargingBandColor = colors.chargeFill,
                        accessibilityLabel = stringResource(UiR.string.history_title),
                    )
                } else {
                    Text(
                        text = stringResource(UiR.string.history_empty_chart),
                        style = CellSenseTheme.typography.body,
                        color = colors.onSurfaceMuted,
                        modifier = Modifier.padding(vertical = 36.dp),
                    )
                }
            }
            Spacer(modifier = Modifier.height(spacing.sectionGap))
        }

        // Period Summary Section
        item(key = "summary") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(UiR.string.history_period_summary),
                    style = CellSenseTheme.typography.sectionTitle,
                    color = colors.onSurface,
                    modifier = Modifier.sectionHeading(),
                )
                Text(
                    text = stringResource(UiR.string.history_selected_range),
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
                SummaryMetricCard(
                    icon = Icons.Outlined.BatteryChargingFull,
                    iconTint = colors.charge,
                    value = state.chargeCount.toString(),
                    unit = "",
                    label = stringResource(UiR.string.history_charge_sessions),
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                )

                val hasPower = state.avgPowerWatts > 0.05f
                val avgPowerStr = if (hasPower) {
                    TelemetryFormatters.formatPowerWatts(state.avgPowerWatts, includeUnit = false)
                } else {
                    stringResource(UiR.string.not_available)
                }
                SummaryMetricCard(
                    icon = Icons.Filled.Bolt,
                    iconTint = colors.charge,
                    value = avgPowerStr,
                    unit = if (hasPower) "W" else "",
                    label = stringResource(UiR.string.history_avg_power),
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                )

                val hasTemp = state.avgTempCelsius > 0.5f
                val avgTempStr = if (hasTemp) {
                    TelemetryFormatters.formatTemperature(state.avgTempCelsius, state.tempUnit, includeUnit = false)
                } else {
                    stringResource(UiR.string.not_available)
                }
                val tempUnitSuffix = if (hasTemp) {
                    if (state.tempUnit == TemperatureUnit.FAHRENHEIT) "°F" else "°C"
                } else {
                    ""
                }
                SummaryMetricCard(
                    icon = Icons.Outlined.DeviceThermostat,
                    iconTint = colors.discharge,
                    value = avgTempStr,
                    unit = tempUnitSuffix,
                    label = stringResource(UiR.string.history_avg_temp),
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                )
            }
            Spacer(modifier = Modifier.height(spacing.sectionGap))
        }

        // Charging Sessions Header
        item(key = "sessions_header") {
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
                        text = stringResource(UiR.string.history_your_activity),
                        style = overlineStyle,
                        color = colors.onSurfaceMuted,
                        maxLines = 1,
                    )
                    Text(
                        text = stringResource(UiR.string.history_charging_sessions),
                        style = CellSenseTheme.typography.sectionTitle,
                        color = colors.onSurface,
                        modifier = Modifier.sectionHeading(),
                    )
                }

                if (state.sessions.isNotEmpty()) {
                    val badgeText = if (state.showAllSessions &&
                        state.sessions.size > HistoryViewModel.RECENT_SESSION_LIMIT
                    ) {
                        stringResource(UiR.string.history_show_all_badge, state.sessions.size)
                    } else {
                        stringResource(
                            UiR.string.history_recent_badge,
                            minOf(state.sessions.size, HistoryViewModel.RECENT_SESSION_LIMIT),
                        )
                    }
                    val canToggle = state.sessions.size > HistoryViewModel.RECENT_SESSION_LIMIT
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(colors.surface)
                            .border(1.dp, colors.outline, CircleShape)
                            .then(
                                if (canToggle) {
                                    Modifier.clickable(
                                        role = Role.Button,
                                        onClick = onToggleShowAllSessions,
                                    )
                                } else {
                                    Modifier
                                },
                            )
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = badgeText,
                            style = CellSenseTheme.typography.labelStrong,
                            color = colors.onSurfaceMuted,
                            maxLines = 1,
                        )
                    }
                }
            }
        }

        // Charging Sessions Cards
        if (displayedSessions.isEmpty()) {
            item(key = "sessions_empty") {
                LabSurfaceCard(
                    modifier = Modifier.fillMaxWidth(),
                    showBorder = true,
                    contentPadding = 16.dp,
                ) {
                    Text(
                        text = stringResource(UiR.string.history_no_sessions),
                        style = CellSenseTheme.typography.body,
                        color = colors.onSurfaceMuted,
                    )
                }
            }
        } else {
            itemsIndexed(
                items = displayedSessions,
                key = { idx, item -> "${item.id}_$idx" },
            ) { _, session ->
                ChargingSessionCard(
                    session = session,
                    onClick = { onSessionClick(session.targetFraction) },
                    modifier = Modifier.padding(bottom = 10.dp),
                )
            }
        }

        item(key = "bottom_spacer") {
            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}

@Composable
private fun MetricSelectorChip(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = CellSenseTheme.colors
    Surface(
        onClick = onClick,
        modifier = modifier
            .defaultMinSize(minHeight = 32.dp)
            .semantics { this.selected = selected },
        shape = CircleShape,
        color = if (selected) colors.surfaceRaised else colors.background.copy(alpha = 0.45f),
        border = BorderStroke(
            width = 1.dp,
            color = if (selected) colors.outline else colors.outline.copy(alpha = 0.7f),
        ),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) colors.onSurface else colors.onSurfaceMuted,
                modifier = Modifier.size(14.dp),
            )
            Text(
                text = label,
                style = if (selected) CellSenseTheme.typography.labelStrong else CellSenseTheme.typography.label,
                color = if (selected) colors.onSurface else colors.onSurfaceMuted,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun SummaryMetricCard(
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
                style = CellSenseTheme.typography.metricNumeral,
                color = colors.onSurface,
                maxLines = 1,
            )
            if (unit.isNotBlank()) {
                Text(
                    text = unit,
                    style = CellSenseTheme.typography.label,
                    color = colors.onSurfaceMuted,
                    modifier = Modifier.padding(bottom = 2.dp),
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
private fun ChargingSessionCard(
    session: HistoryChargingSessionUi,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = CellSenseTheme.colors
    LabSurfaceCard(
        modifier = modifier.fillMaxWidth(),
        showBorder = true,
        onClick = onClick,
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
                Icon(
                    imageVector = Icons.Outlined.BatteryChargingFull,
                    contentDescription = null,
                    tint = colors.charge,
                    modifier = Modifier.size(18.dp),
                )
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = session.dateLabel,
                    style = CellSenseTheme.typography.bodyStrong,
                    color = colors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = stringResource(
                        UiR.string.history_session_meta,
                        TelemetryFormatters.formatDurationMillis(session.durationMs),
                        TelemetryFormatters.formatPowerWatts(session.avgPowerWatts),
                    ),
                    style = CellSenseTheme.typography.label,
                    color = colors.onSurfaceMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = "${session.startLevelPct}%",
                    style = CellSenseTheme.typography.metricCompact.copy(fontSize = 18.sp),
                    color = colors.charge,
                )
                Text(
                    text = "→",
                    style = CellSenseTheme.typography.unit,
                    color = colors.onSurfaceMuted,
                )
                Text(
                    text = "${session.endLevelPct}%",
                    style = CellSenseTheme.typography.metricCompact.copy(fontSize = 18.sp),
                    color = colors.charge,
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(5.dp)
                .clip(CircleShape)
                .background(colors.outline.copy(alpha = 0.65f)),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(session.chargeGainFraction)
                    .fillMaxHeight()
                    .clip(CircleShape)
                    .background(colors.chargeFill),
            )
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF0D1B24)
@Composable
private fun HistoryScreenPreview() {
    CellSenseTheme(themeMode = CellSenseThemeMode.DARK, reducedMotionOverride = true) {
        HistoryScreen(
            state = HistoryUiState(
                points = persistentListOf(
                    ChartPoint(0f, 62f),
                    ChartPoint(0.14f, 32f),
                    ChartPoint(0.22f, 100f),
                    ChartPoint(0.45f, 24f),
                    ChartPoint(0.55f, 95f),
                    ChartPoint(0.80f, 38f),
                    ChartPoint(0.90f, 100f),
                    ChartPoint(1f, 72f),
                ),
                chargingBands = persistentListOf(
                    ChargingBand(0.14f, 0.22f),
                    ChargingBand(0.45f, 0.55f),
                    ChargingBand(0.80f, 0.90f),
                ),
                xLabels = persistentListOf("Fri", "Sat", "Sun", "Mon", "Tue", "Wed", "Thu"),
                yLabels = persistentListOf("100%", "50%", "0%"),
                selectedIndex = 6,
                tooltipTimeLabel = "Thu 14:20",
                tooltipValueLabel = "72%",
                chargeCount = 14,
                avgPowerWatts = 11.2f,
                avgTempCelsius = 33.8f,
                sessions = persistentListOf(
                    HistoryChargingSessionUi(1L, "Thu 3 Dec", 32, 100, 72 * 60_000L, 12.4f, 0.8f),
                    HistoryChargingSessionUi(2L, "Wed 2 Dec", 18, 95, 58 * 60_000L, 14.1f, 0.45f),
                    HistoryChargingSessionUi(3L, "Tue 1 Dec", 41, 100, 49 * 60_000L, 11.8f, 0.35f),
                    HistoryChargingSessionUi(4L, "Mon 30 Nov", 24, 90, 52 * 60_000L, 10.6f, 0.25f),
                    HistoryChargingSessionUi(5L, "Sun 29 Nov", 15, 100, 84 * 60_000L, 11.9f, 0.15f),
                ),
            ),
            onSelectRange = {},
            onSelectMetric = {},
            onSelectPoint = {},
            onSessionClick = {},
            onToggleShowAllSessions = {},
        )
    }
}
