package com.cellsense.feature.history

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import com.cellsense.core.designsystem.icons.CellSenseIcons
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cellsense.core.designsystem.components.ChargingBand
import com.cellsense.core.designsystem.components.ChartPoint
import com.cellsense.core.designsystem.components.FilterChipRow
import com.cellsense.core.designsystem.components.HistoryBandChart
import com.cellsense.core.designsystem.components.LabKeyValueRow
import com.cellsense.core.designsystem.components.LabOutlineDivider
import com.cellsense.core.designsystem.components.LabStatColumn
import com.cellsense.core.designsystem.components.LabStatSummaryCard
import com.cellsense.core.designsystem.components.LabSurfaceCard
import com.cellsense.core.designsystem.components.SegmentedPillBar
import com.cellsense.core.designsystem.theme.CellSenseMotion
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
    isVisible: Boolean = true,
    viewModel: HistoryViewModel = hiltViewModel(),
) {
    LaunchedEffect(isVisible) {
        viewModel.setVisible(isVisible)
    }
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
    var expandedSessionId by rememberSaveable { mutableStateOf<Long?>(null) }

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

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(colors.background)
            .statusBarsPadding()
            .padding(horizontal = spacing.screenMargin),
    ) {
        // Unified Header Row + Period Toggle
        item(key = "overview_header", contentType = "header") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 16.dp, bottom = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(UiR.string.history_title),
                    style = CellSenseTheme.typography.screenTitle,
                    color = colors.onSurface,
                    maxLines = 1,
                    modifier = Modifier
                        .weight(1f)
                        .sectionHeading(),
                )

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

        // Main Interactive Trend Card
        item(key = "chart_card", contentType = "trend_card") {
            LabSurfaceCard(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = 16.dp,
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(UiR.string.history_battery_activity),
                        style = CellSenseTheme.typography.sectionTitle,
                        color = colors.onSurface,
                        maxLines = 1,
                    )

                    if (state.tooltipTimeLabel.isNotBlank()) {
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
                                imageVector = CellSenseIcons.Outlined.Schedule,
                                contentDescription = null,
                                tint = colors.onSurfaceMuted,
                                modifier = Modifier.size(13.dp),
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

                Spacer(modifier = Modifier.height(6.dp))

                Text(
                    text = state.tooltipValueLabel.ifBlank { stringResource(UiR.string.not_available) },
                    style = CellSenseTheme.typography.readoutNumeral,
                    color = lineColor,
                )

                Spacer(modifier = Modifier.height(12.dp))

                // Quiet text-only filter chips (ample room for Indonesian/English labels)
                FilterChipRow(
                    options = HistoryMetric.entries,
                    selectedOption = state.metric,
                    onOptionSelected = onSelectMetric,
                    labelProvider = { metricLabels[it] ?: it.name },
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                )

                Spacer(modifier = Modifier.height(12.dp))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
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

        // Unified 3-Column Period Summary Strip
        item(key = "summary", contentType = "summary_strip") {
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

            val hasPower = state.avgPowerWatts > 0.05f
            val avgPowerStr = if (hasPower) {
                TelemetryFormatters.formatPowerWatts(state.avgPowerWatts)
            } else {
                stringResource(UiR.string.not_available)
            }
            val hasTemp = state.avgTempCelsius > 0.5f
            val avgTempStr = if (hasTemp) {
                TelemetryFormatters.formatTemperature(state.avgTempCelsius, state.tempUnit)
            } else {
                stringResource(UiR.string.not_available)
            }

            LabStatSummaryCard(
                columns = listOf(
                    LabStatColumn(
                        label = stringResource(UiR.string.history_charge_sessions),
                        value = state.chargeCount.toString(),
                        valueColor = colors.charge,
                    ),
                    LabStatColumn(
                        label = stringResource(UiR.string.history_avg_power),
                        value = avgPowerStr,
                    ),
                    LabStatColumn(
                        label = stringResource(UiR.string.history_avg_temp),
                        value = avgTempStr,
                    ),
                ),
            )
            Spacer(modifier = Modifier.height(spacing.sectionGap))
        }

        // Charging Sessions Header
        item(key = "sessions_header", contentType = "sessions_header") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(UiR.string.history_charging_sessions),
                    style = CellSenseTheme.typography.sectionTitle,
                    color = colors.onSurface,
                    modifier = Modifier.sectionHeading(),
                )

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
                            .clip(CellSenseTheme.shapes.chip)
                            .background(colors.surface)
                            .border(1.dp, colors.outline, CellSenseTheme.shapes.chip)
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

        // Expandable Charging Session Cards (with local detail inspection & chart sync)
        if (displayedSessions.isEmpty()) {
            item(key = "sessions_empty", contentType = "empty_card") {
                LabSurfaceCard(
                    modifier = Modifier.fillMaxWidth(),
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
                contentType = { _, _ -> "session_item" },
            ) { _, session ->
                ChargingSessionCard(
                    session = session,
                    tempUnit = state.tempUnit,
                    expanded = expandedSessionId == session.id,
                    onClick = {
                        expandedSessionId = if (expandedSessionId == session.id) null else session.id
                        onSessionClick(session.targetFraction)
                    },
                    modifier = Modifier.padding(bottom = 10.dp),
                )
            }
        }

        item(key = "bottom_spacer", contentType = "spacer") {
            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}

@Composable
private fun ChargingSessionCard(
    session: HistoryChargingSessionUi,
    tempUnit: TemperatureUnit,
    expanded: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = CellSenseTheme.colors
    val reducedMotion = CellSenseTheme.isReducedMotion
    LabSurfaceCard(
        modifier = modifier
            .fillMaxWidth()
            .animateContentSize(
                animationSpec = tween(
                    durationMillis = if (reducedMotion) 0 else CellSenseMotion.TOGGLE_MS,
                    easing = CellSenseMotion.EaseOut,
                ),
            ),
        onClick = onClick,
        contentPadding = 0.dp,
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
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
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = "${session.startLevelPct}% → ${session.endLevelPct}%",
                        style = CellSenseTheme.typography.metricCompact,
                        color = colors.charge,
                        maxLines = 1,
                    )
                    Icon(
                        imageVector = if (expanded) CellSenseIcons.Outlined.ExpandLess else CellSenseIcons.Outlined.ExpandMore,
                        contentDescription = null,
                        tint = colors.onSurfaceMuted,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .clip(CellSenseTheme.shapes.pill)
                    .background(colors.outline),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(session.chargeGainFraction)
                        .fillMaxHeight()
                        .clip(CellSenseTheme.shapes.pill)
                        .background(colors.chargeFill),
                )
            }
        }

        if (expanded) {
            val detailRows = buildList {
                if (session.timeWindowLabel.isNotBlank()) {
                    add(Triple(stringResource(UiR.string.history_session_window), session.timeWindowLabel, null))
                }
                if (session.chargedMah > 0) {
                    add(Triple(stringResource(UiR.string.history_session_detail_gained), "+${TelemetryFormatters.formatCapacityMah(session.chargedMah)}", colors.charge))
                }
                if (session.peakPowerWatts > 0.1f) {
                    add(Triple(stringResource(UiR.string.history_session_peak_power), TelemetryFormatters.formatPowerWatts(session.peakPowerWatts), null))
                }
                if (session.maxTempC > 1f) {
                    add(Triple(stringResource(UiR.string.history_session_peak_temp), TelemetryFormatters.formatTemperature(session.maxTempC, tempUnit), null))
                }
            }
            if (detailRows.isNotEmpty()) {
                detailRows.forEach { (label, value, color) ->
                    LabOutlineDivider()
                    LabKeyValueRow(
                        label = label,
                        value = value,
                        valueColor = color,
                    )
                }
            }
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF0B0E14)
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
                    HistoryChargingSessionUi(1L, "Thu 3 Dec", 32, 100, 72 * 60_000L, 12.4f, 0.8f, "21:10 → 22:22", 3400, 18.2f, 37.1f),
                    HistoryChargingSessionUi(2L, "Wed 2 Dec", 18, 95, 58 * 60_000L, 14.1f, 0.45f, "19:02 → 20:00", 3850, 21.4f, 38.2f),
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
