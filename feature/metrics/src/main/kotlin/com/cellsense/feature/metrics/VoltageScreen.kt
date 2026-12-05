package com.cellsense.feature.metrics

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cellsense.core.designsystem.components.ChartAreaFillStyle
import com.cellsense.core.designsystem.components.ChartAxisPosition
import com.cellsense.core.designsystem.components.ChartPoint
import com.cellsense.core.designsystem.components.ExpressiveSegmentedPillRow
import com.cellsense.core.designsystem.components.LabDetailTopBar
import com.cellsense.core.designsystem.components.LabEducationalCard
import com.cellsense.core.designsystem.components.LabKeyValueRow
import com.cellsense.core.designsystem.components.LabLineChart
import com.cellsense.core.designsystem.components.LabStatColumn
import com.cellsense.core.designsystem.components.LabStatSummaryCard
import com.cellsense.core.designsystem.components.LabSurfaceCard
import com.cellsense.core.designsystem.theme.CellSenseTheme
import com.cellsense.core.designsystem.theme.CellSenseThemeMode
import com.cellsense.core.model.TimeRange
import com.cellsense.core.ui.format.TelemetryFormatters
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import java.util.Locale
import com.cellsense.core.ui.R as UiR

@Composable
fun VoltageRoute(
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: VoltageViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    VoltageScreen(
        state = state,
        onBackClick = onBackClick,
        onSelectRange = viewModel::selectRange,
        modifier = modifier,
    )
}

@Composable
fun VoltageScreen(
    state: VoltageUiState,
    onBackClick: () -> Unit,
    onSelectRange: (TimeRange) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = CellSenseTheme.colors
    val spacing = CellSenseTheme.spacing
    val lineColor = if (state.isCharging) colors.charge else colors.discharge

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.background)
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .navigationBarsPadding()
            .padding(horizontal = spacing.detailMargin)
            .padding(bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(spacing.detailSectionGap),
    ) {
        LabDetailTopBar(
            title = stringResource(UiR.string.voltage_title),
            onBackClick = onBackClick,
            backContentDescription = stringResource(UiR.string.cd_back_home),
        )

        // Hero Voltage Value
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    imageVector = Icons.Filled.Bolt,
                    contentDescription = null,
                    tint = colors.charge,
                    modifier = Modifier.size(20.dp),
                )
                Row(
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = TelemetryFormatters.formatVoltageMv(state.voltageMv).removeSuffix(" mV"),
                        style = CellSenseTheme.typography.readoutNumeral,
                        color = colors.onSurface,
                    )
                    Text(
                        text = "mV",
                        style = CellSenseTheme.typography.unit,
                        color = colors.onSurface,
                        modifier = Modifier.padding(bottom = 4.dp),
                    )
                }
            }
            Text(
                text = TelemetryFormatters.formatVoltageVWithUnit(state.voltageMv),
                style = CellSenseTheme.typography.body,
                color = colors.onSurfaceMuted,
                modifier = Modifier.padding(start = 26.dp),
            )
        }

        // Line Chart Card
        LabSurfaceCard(
            modifier = Modifier.fillMaxWidth(),
            showBorder = false,
            contentPadding = 16.dp,
        ) {
            val yLabels = remember(state.yMinV, state.yMaxV) {
                (0..4).map { idx ->
                    val v = state.yMaxV - (idx / 4f) * (state.yMaxV - state.yMinV)
                    String.format(Locale.US, "%.1fV", v)
                }.toImmutableList()
            }
            val xLabels = remember(state.selectedRange) {
                MetricChartBuilder.xAxisLabels(state.selectedRange, isTenMinNineStart = true)
            }

            LabLineChart(
                points = state.points,
                yMin = state.yMinV,
                yMax = state.yMaxV,
                yLabels = yLabels,
                xLabels = xLabels,
                lineColor = lineColor,
                yAxisPosition = ChartAxisPosition.RIGHT,
                areaFillStyle = ChartAreaFillStyle.NONE,
                endpointBadgeText = TelemetryFormatters.formatVoltageVWithUnit(state.voltageMv),
                chartHeight = 196.dp,
                accessibilityLabel = stringResource(UiR.string.voltage_title),
            )
        }

        // Time Range Selector
        val rangeLabels = mapOf(
            TimeRange.ONE_MIN to stringResource(UiR.string.range_1m),
            TimeRange.TEN_MIN to stringResource(UiR.string.range_10m),
            TimeRange.ONE_HOUR to stringResource(UiR.string.range_1h),
            TimeRange.SIX_HOURS to stringResource(UiR.string.range_6h),
        )
        ExpressiveSegmentedPillRow(
            options = TimeRange.entries,
            selectedOption = state.selectedRange,
            onOptionSelected = onSelectRange,
            labelProvider = { rangeLabels[it] ?: it.label },
        )

        // Summary Statistics
        LabStatSummaryCard(
            columns = listOf(
                LabStatColumn(
                    label = stringResource(UiR.string.stat_average),
                    value = TelemetryFormatters.formatVoltageMv(state.avgMv),
                ),
                LabStatColumn(
                    label = stringResource(UiR.string.stat_minimum),
                    value = TelemetryFormatters.formatVoltageMv(state.minMv),
                ),
                LabStatColumn(
                    label = stringResource(UiR.string.stat_maximum),
                    value = TelemetryFormatters.formatVoltageMv(state.maxMv),
                ),
            ),
        )

        // Single-Row Detail Card
        LabSurfaceCard(
            modifier = Modifier.fillMaxWidth(),
            showBorder = false,
            contentPadding = 0.dp,
        ) {
            LabKeyValueRow(
                label = stringResource(UiR.string.voltage_cell_row),
                value = TelemetryFormatters.formatVoltageMv(state.voltageMv),
            )
        }

        // Educational Card
        LabEducationalCard(
            body = stringResource(UiR.string.voltage_edu_body),
        )
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF0D1B24)
@Composable
private fun VoltageScreenPreview() {
    CellSenseTheme(themeMode = CellSenseThemeMode.DARK, reducedMotionOverride = true) {
        VoltageScreen(
            state = VoltageUiState(
                voltageMv = 4020,
                isCharging = true,
                points = persistentListOf(
                    ChartPoint(0f, 4.10f),
                    ChartPoint(0.4f, 4.10f),
                    ChartPoint(0.7f, 4.02f),
                    ChartPoint(1f, 4.02f),
                ),
                avgMv = 4052,
                minMv = 3980,
                maxMv = 4110,
            ),
            onBackClick = {},
            onSelectRange = {},
        )
    }
}
