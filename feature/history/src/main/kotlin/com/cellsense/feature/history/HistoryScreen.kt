package com.cellsense.feature.history

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cellsense.core.designsystem.components.ChargingBand
import com.cellsense.core.designsystem.components.ChartPoint
import com.cellsense.core.designsystem.components.FilterChipRow
import com.cellsense.core.designsystem.components.HistoryBandChart
import com.cellsense.core.designsystem.components.LabOutlineDivider
import com.cellsense.core.designsystem.components.LabSurfaceCard
import com.cellsense.core.designsystem.components.SegmentedPillBar
import com.cellsense.core.designsystem.theme.CellSenseTheme
import com.cellsense.core.designsystem.theme.CellSenseThemeMode
import com.cellsense.core.model.HistoryMetric
import com.cellsense.core.model.HistoryRange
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

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(colors.background)
            .statusBarsPadding()
            .padding(horizontal = spacing.screenMargin),
    ) {
        item(key = "header") {
            Text(
                text = stringResource(UiR.string.history_title),
                style = CellSenseTheme.typography.screenTitle,
                color = colors.onSurface,
                modifier = Modifier
                    .padding(top = 20.dp, bottom = 16.dp)
                    .sectionHeading(),
            )
        }

        item(key = "controls") {
            Column(verticalArrangement = Arrangement.spacedBy(spacing.itemGap)) {
                SegmentedPillBar(
                    options = HistoryRange.entries,
                    selectedOption = state.range,
                    onOptionSelected = onSelectRange,
                    labelProvider = { rangeLabels[it] ?: it.name },
                )

                FilterChipRow(
                    options = HistoryMetric.entries,
                    selectedOption = state.metric,
                    onOptionSelected = onSelectMetric,
                    labelProvider = { metricLabels[it] ?: it.name },
                )
            }
            Spacer(modifier = Modifier.height(spacing.sectionGap))
        }

        item(key = "chart_card") {
            LabSurfaceCard(
                modifier = Modifier.fillMaxWidth(),
                showBorder = false,
                contentPadding = 16.dp,
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(UiR.string.history_amber_caption),
                        style = CellSenseTheme.typography.label,
                        color = colors.onSurfaceMuted,
                    )

                    if (state.tooltipValueLabel.isNotBlank()) {
                        Row(
                            modifier = Modifier
                                .clip(CellSenseTheme.shapes.tile)
                                .background(colors.surfaceRaised)
                                .padding(horizontal = 10.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = state.tooltipTimeLabel,
                                style = CellSenseTheme.typography.label,
                                color = colors.onSurfaceMuted,
                            )
                            Text(
                                text = state.tooltipValueLabel,
                                style = CellSenseTheme.typography.unitStrong,
                                color = lineColor,
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(spacing.itemGap))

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

        item(key = "summary") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing.itemGap),
            ) {
                PeriodSummaryColumn(
                    value = state.chargeCount.toString(),
                    unit = stringResource(UiR.string.history_sessions_unit, state.chargeCount)
                        .removePrefix(state.chargeCount.toString())
                        .trim(),
                    label = stringResource(UiR.string.history_charges),
                    valueColor = colors.onSurface,
                    modifier = Modifier.weight(1f),
                )

                val avgPowerStr = if (state.avgPowerWatts > 0.05f) {
                    TelemetryFormatters.formatPowerWatts(state.avgPowerWatts, includeUnit = false)
                } else {
                    stringResource(UiR.string.not_available)
                }
                PeriodSummaryColumn(
                    value = avgPowerStr,
                    unit = if (state.avgPowerWatts > 0.05f) "W" else "",
                    label = stringResource(UiR.string.history_avg_power),
                    valueColor = colors.charge,
                    modifier = Modifier.weight(1f),
                )

                val avgTempStr = if (state.avgTempCelsius > 0.5f) {
                    TelemetryFormatters.formatTemperature(state.avgTempCelsius, state.tempUnit, includeUnit = false)
                } else {
                    stringResource(UiR.string.not_available)
                }
                PeriodSummaryColumn(
                    value = avgTempStr,
                    unit = if (state.avgTempCelsius > 0.5f) {
                        if (state.tempUnit == com.cellsense.core.model.TemperatureUnit.FAHRENHEIT) "°F" else "°C"
                    } else {
                        ""
                    },
                    label = stringResource(UiR.string.history_avg_temp),
                    valueColor = colors.onSurface,
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(modifier = Modifier.height(spacing.sectionGap))
        }

        item(key = "sessions_header") {
            Text(
                text = stringResource(UiR.string.history_charging_sessions),
                style = CellSenseTheme.typography.sectionTitle,
                color = colors.onSurface,
                modifier = Modifier
                    .padding(bottom = 8.dp)
                    .sectionHeading(),
            )
        }

        if (state.sessions.isEmpty()) {
            item(key = "sessions_empty") {
                LabOutlineDivider()
                Text(
                    text = stringResource(UiR.string.history_no_sessions),
                    style = CellSenseTheme.typography.body,
                    color = colors.onSurfaceMuted,
                    modifier = Modifier.padding(vertical = 20.dp),
                )
                LabOutlineDivider()
            }
        } else {
            itemsIndexed(
                items = state.sessions,
                key = { idx, item -> "${item.id}_$idx" },
            ) { index, session ->
                if (index == 0) {
                    LabOutlineDivider()
                }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onSessionClick(session.targetFraction) }
                        .padding(vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = session.dateLabel,
                            style = CellSenseTheme.typography.body,
                            color = colors.onSurface,
                        )
                        Text(
                            text = "${session.startLevelPct}% → ${session.endLevelPct}%",
                            style = CellSenseTheme.typography.metricNumeral,
                            color = colors.charge,
                        )
                    }
                    Text(
                        text = stringResource(
                            UiR.string.history_session_meta,
                            TelemetryFormatters.formatDurationMillis(session.durationMs),
                            TelemetryFormatters.formatPowerWatts(session.avgPowerWatts),
                        ),
                        style = CellSenseTheme.typography.label,
                        color = colors.onSurfaceMuted,
                    )
                }
                LabOutlineDivider()
            }
        }

        item(key = "bottom_spacer") {
            Spacer(modifier = Modifier.height(28.dp))
        }
    }
}

@Composable
private fun PeriodSummaryColumn(
    value: String,
    unit: String,
    label: String,
    valueColor: androidx.compose.ui.graphics.Color,
    modifier: Modifier = Modifier,
) {
    val colors = CellSenseTheme.colors
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Row(
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = value,
                style = CellSenseTheme.typography.metricNumeral,
                color = valueColor,
            )
            if (unit.isNotBlank()) {
                Text(
                    text = unit,
                    style = CellSenseTheme.typography.unit,
                    color = colors.onSurfaceMuted,
                    modifier = Modifier.padding(bottom = 2.dp),
                )
            }
        }
        Text(
            text = label,
            style = CellSenseTheme.typography.label,
            color = colors.onSurfaceMuted,
        )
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
                ),
            ),
            onSelectRange = {},
            onSelectMetric = {},
            onSelectPoint = {},
            onSessionClick = {},
        )
    }
}
